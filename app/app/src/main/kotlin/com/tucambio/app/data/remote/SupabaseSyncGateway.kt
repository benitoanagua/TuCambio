package com.tucambio.app.data.remote

import com.tucambio.app.application.SendOutcome
import com.tucambio.app.domain.model.MembershipStatus
import com.tucambio.app.domain.model.Organization
import com.tucambio.app.domain.model.OrganizationMembership
import com.tucambio.app.domain.model.OrganizationStatus
import com.tucambio.app.domain.model.OutboxEntry
import com.tucambio.app.domain.repository.OrganizationRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Gateway REST mínimo hacia Supabase (RPC `my_tenant_memberships`) y el
 * backend TuCambio (`/api/v1/tenants/{tenantId}/...`).
 *
 * - Solo usa la anon key de Supabase y el access token de la sesión del
 *   usuario; nunca `service_role`.
 * - El backend es autoridad sobre los hechos compartidos: un 2xx marca el
 *   comando como entregado, no necesariamente aplicado con efecto local.
 */
class SupabaseSyncGateway(
    private val projectUrl: String,
    private val apiBaseUrl: String,
    private val anonKey: String,
) {
    private val json = Json { ignoreUnknownKeys = true }

    val configured: Boolean
        get() = projectUrl.startsWith("https://") &&
            apiBaseUrl.startsWith("http") && anonKey.isNotBlank()

    /**
     * Envía un comando del outbox al endpoint del tenant. La ruta se toma
     * de la entrada (se generó con paridad de DTOs); se valida que sea una
     * ruta relativa segura para no poder salir del prefijo del tenant.
     */
    suspend fun sendCommand(
        entry: OutboxEntry,
        organizationId: String,
        accessToken: String,
    ): SendOutcome = withContext(Dispatchers.IO) {
        require(entry.endpoint.matches(Regex("[A-Za-z0-9/_-]+"))) {
            "Endpoint de comando inválido"
        }
        val url = "${apiBaseUrl.trimEnd('/')}/api/v1/tenants/$organizationId/${entry.endpoint}"
        try {
            val (status, body) = http(
                method = "POST",
                url = url,
                bearer = accessToken,
                apikey = null,
                body = entry.payloadJson,
                idempotencyKey = entry.idempotencyKey,
            )
            when {
                status in 200..299 -> {
                    // FinancialCommandResponse(resourceId, replayed, ...):
                    // el resourceId alimenta remote_id_map (ADR-017), también
                    // cuando la respuesta es un replay idempotente.
                    val resourceId = runCatching {
                        json.parseToJsonElement(body).jsonObject["resourceId"]
                            ?.jsonPrimitive?.content
                    }.getOrNull()
                    SendOutcome.Accepted(resourceId)
                }
                status in 400..499 -> SendOutcome.Permanent("HTTP $status: ${body.take(300)}")
                else -> SendOutcome.Transient("HTTP $status: ${body.take(300)}")
            }
        } catch (e: IOException) {
            SendOutcome.Transient(e.message ?: "error de red")
        }
    }

    /** Membresías del usuario autenticado (todos los estados) vía RPC. */
    suspend fun fetchMemberships(accessToken: String): List<RemoteMembershipRow>? =
        withContext(Dispatchers.IO) {
            try {
                val (status, body) = http(
                    method = "POST",
                    url = "${projectUrl.trimEnd('/')}/rest/v1/rpc/my_tenant_memberships",
                    bearer = accessToken,
                    apikey = anonKey,
                    body = "{}",
                )
                if (status !in 200..299) return@withContext null
                val array = json.parseToJsonElement(body).jsonArray
                array.mapNotNull { el ->
                    val o = el.jsonObject
                    RemoteMembershipRow(
                        membershipId = o.str("membership_id"),
                        tenantId = o.str("tenant_id"),
                        tenantName = o.str("tenant_name"),
                        tenantSlug = o.str("tenant_slug"),
                        tenantStatus = runCatching {
                            OrganizationStatus.valueOf(o.str("tenant_status").uppercase())
                        }.getOrNull() ?: return@mapNotNull null,
                        membershipStatus = runCatching {
                            MembershipStatus.valueOf(o.str("membership_status").uppercase())
                        }.getOrNull() ?: return@mapNotNull null,
                        joinedAt = o.str("joined_at"),
                    )
                }
            } catch (e: Exception) {
                null
            }
        }

    /** Verificación remota puntual: la fila del tenant debe estar ACTIVE/ACTIVE. */
    suspend fun verifyMembership(
        remoteUserId: String,
        organizationId: String,
        accessToken: String,
        sessionUserId: String?,
    ): Boolean {
        // La RPC solo devuelve membresías del usuario autenticado; exigir
        // que la sesión coincida con la identidad remota vinculada al perfil.
        if (sessionUserId != null && sessionUserId != remoteUserId) return false
        val rows = fetchMemberships(accessToken) ?: return false
        return rows.any {
            it.tenantId.equals(organizationId, ignoreCase = true) &&
                it.membershipStatus == MembershipStatus.ACTIVE &&
                it.tenantStatus == OrganizationStatus.ACTIVE
        }
    }

    /**
     * Sincroniza la caché local de organizaciones/membresías con la respuesta
     * de la RPC: upsert de lo devuelto y borrado de membresías del usuario
     * que ya no aparecen (revocadas en servidor). Solo toca filas del
     * `remoteUserId` consultado.
     */
    suspend fun syncMembershipCache(
        remoteUserId: String,
        accessToken: String,
        repo: OrganizationRepository,
    ): Boolean {
        val rows = fetchMemberships(accessToken) ?: return false
        val now = System.currentTimeMillis()
        val seenMembershipIds = mutableSetOf<String>()
        for (row in rows) {
            repo.upsertOrganization(
                Organization(row.tenantId, row.tenantName, row.tenantSlug, row.tenantStatus, now)
            )
            val joinedAt = runCatching {
                java.time.Instant.parse(row.joinedAt).toEpochMilli()
            }.getOrDefault(now)
            repo.upsertMembership(
                OrganizationMembership(
                    id = row.membershipId,
                    organizationId = row.tenantId,
                    remoteUserId = remoteUserId,
                    status = row.membershipStatus,
                    joinedAt = joinedAt,
                    syncedAt = now,
                )
            )
            seenMembershipIds += row.membershipId
        }
        repo.membershipsFor(remoteUserId)
            .filter { it.id !in seenMembershipIds }
            .forEach { repo.deleteMembership(it.id) }
        return true
    }

    private fun JsonObject.str(key: String): String =
        this[key]?.jsonPrimitive?.content ?: ""

    private fun http(
        method: String,
        url: String,
        bearer: String,
        apikey: String?,
        body: String?,
        idempotencyKey: String? = null,
    ): Pair<Int, String> {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 5_000
        connection.readTimeout = 10_000
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("Authorization", "Bearer $bearer")
        apikey?.let { connection.setRequestProperty("apikey", it) }
        idempotencyKey?.let { connection.setRequestProperty("Idempotency-Key", it) }
        if (body != null) {
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            connection.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
        }
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val payload = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            return status to payload
        } finally {
            connection.disconnect()
        }
    }
}

data class RemoteMembershipRow(
    val membershipId: String,
    val tenantId: String,
    val tenantName: String,
    val tenantSlug: String,
    val tenantStatus: OrganizationStatus,
    val membershipStatus: MembershipStatus,
    val joinedAt: String,
)
