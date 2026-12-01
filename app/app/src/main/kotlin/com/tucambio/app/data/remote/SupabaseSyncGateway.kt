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
     * de la entrada (se generó según el contrato de comandos); se valida que sea una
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

    /**
     * ADR-025: flujo de tres pasos para `upload-evidence` —
     * 1) POST /tenants/{t}/evidence con la declaración (`mimeType`,
     *    `sizeBytes`) → `EvidenceUploadGrant` con URL firmada;
     * 2) PUT de los bytes locales a la URL firmada;
     * 3) POST /tenants/{t}/evidence/{id}/complete, que verifica
     *    tamaño/MIME/SHA-256 en servidor y deja el objeto `available`.
     *
     * Cualquier fallo devuelve `Permanent` (FAILED en outbox): una
     * subida incompleta nunca se marca como enviada. Reintentar exige
     * restaurar la entrada, lo que repite el flujo completo — el
     * `evidenceId` remoto puede cambiar entre intentos (el servidor no
     * deduplica la declaración) y `remote_id_map` conserva el último.
     */
    suspend fun sendEvidenceUpload(
        entry: OutboxEntry,
        organizationId: String,
        accessToken: String,
        evidenceBytes: suspend (localId: String) -> ByteArray?,
    ): SendOutcome = withContext(Dispatchers.IO) {
        val localId = entry.resourceLocalId
        val bytes = localId?.let { runCatching { evidenceBytes(it) }.getOrNull() }
        if (localId == null || bytes == null) {
            return@withContext SendOutcome.Permanent("evidence_bytes_unavailable")
        }
        val base = "${apiBaseUrl.trimEnd('/')}/api/v1/tenants/$organizationId"
        try {
            val (declareStatus, declareBody) = http(
                method = "POST", url = "$base/evidence", bearer = accessToken,
                apikey = null, body = entry.payloadJson, idempotencyKey = entry.idempotencyKey,
            )
            if (declareStatus !in 200..299) {
                return@withContext SendOutcome.Permanent(
                    "evidence_declare_http_$declareStatus: ${declareBody.take(200)}")
            }
            val grant = runCatching {
                json.parseToJsonElement(declareBody).jsonObject
            }.getOrNull()
                ?: return@withContext SendOutcome.Permanent("evidence_declare_invalid_response")
            val remoteId = grant["evidenceId"]?.jsonPrimitive?.content
            val uploadUrl = grant["uploadUrl"]?.jsonPrimitive?.content
            val contentType = grant["contentType"]?.jsonPrimitive?.content
            if (remoteId == null || uploadUrl == null || contentType == null) {
                return@withContext SendOutcome.Permanent("evidence_grant_incomplete")
            }
            val maxSize = grant["maxSizeBytes"]?.jsonPrimitive?.content?.toLongOrNull()
            if (maxSize != null && bytes.size.toLong() > maxSize) {
                return@withContext SendOutcome.Permanent("evidence_too_large")
            }
            val (putStatus, _) = httpBytes("PUT", uploadUrl, bytes, contentType)
            if (putStatus !in 200..299) {
                return@withContext SendOutcome.Permanent("evidence_put_http_$putStatus")
            }
            val (completeStatus, completeBody) = http(
                method = "POST", url = "$base/evidence/$remoteId/complete",
                bearer = accessToken, apikey = null, body = "{}",
                idempotencyKey = entry.idempotencyKey,
            )
            if (completeStatus !in 200..299) {
                return@withContext SendOutcome.Permanent(
                    "evidence_complete_http_$completeStatus: ${completeBody.take(200)}")
            }
            SendOutcome.Accepted(remoteId)
        } catch (e: IOException) {
            SendOutcome.Permanent("evidence_upload_failed: ${e.message}")
        }
    }

    /**
     * ADR-026: GET del catálogo del tenant (`/catalog`). Devuelve null
     * ante cualquier no-2xx o error de red — el pull es best-effort y
     * nunca rompe el ciclo de sync.
     */
    suspend fun fetchCatalog(
        organizationId: String,
        accessToken: String,
    ): JsonObject? = withContext(Dispatchers.IO) {
        try {
            val (status, body) = http(
                method = "GET",
                url = "${apiBaseUrl.trimEnd('/')}/api/v1/tenants/$organizationId/catalog",
                bearer = accessToken, apikey = null, body = null,
            )
            if (status !in 200..299) return@withContext null
            json.parseToJsonElement(body) as? JsonObject
        } catch (e: Exception) {
            null
        }
    }

    /**
     * ADR-026: GET paginado de una colección de lectura
     * (`currency-rates`, `operations`, `movements`; `path` puede llevar
     * query propia, p.ej. `operations?status=FINALIZED`). Recorre
     * páginas de 100 hasta agotar `total` o `maxPages`. null = fallo.
     */
    suspend fun fetchCollection(
        path: String,
        organizationId: String,
        accessToken: String,
        maxPages: Int = 10,
    ): List<JsonObject>? = withContext(Dispatchers.IO) {
        val items = mutableListOf<JsonObject>()
        var offset = 0
        try {
            repeat(maxPages) {
                val sep = if (path.contains('?')) "&" else "?"
                val url = "${apiBaseUrl.trimEnd('/')}/api/v1/tenants/$organizationId/" +
                    "$path${sep}pageSize=100&offset=$offset"
                val (status, body) = http(
                    method = "GET", url = url, bearer = accessToken,
                    apikey = null, body = null,
                )
                if (status !in 200..299) return@withContext null
                val page = json.parseToJsonElement(body).jsonObject["items"]?.jsonArray
                    ?: return@withContext items
                page.mapNotNull { it as? JsonObject }.forEach { items += it }
                val total = json.parseToJsonElement(body).jsonObject["total"]
                    ?.jsonPrimitive?.content?.toIntOrNull()
                offset += 100
                if (page.size < 100 || (total != null && offset >= total)) {
                    return@withContext items
                }
            }
            items
        } catch (e: Exception) {
            null
        }
    }

    /** PUT binario a la URL firmada de Storage (sin cabeceras de auth). */
    private fun httpBytes(
        method: String,
        url: String,
        bytes: ByteArray,
        contentType: String,
    ): Pair<Int, String> {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 10_000
        connection.readTimeout = 60_000
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("Content-Type", contentType)
        connection.doOutput = true
        try {
            connection.outputStream.use { it.write(bytes) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val payload = stream?.bufferedReader(StandardCharsets.UTF_8)
                ?.use { it.readText() }.orEmpty()
            return status to payload
        } finally {
            connection.disconnect()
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
