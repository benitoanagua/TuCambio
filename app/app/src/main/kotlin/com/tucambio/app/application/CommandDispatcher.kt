package com.tucambio.app.application

import com.tucambio.app.domain.model.OutboxEntry
import com.tucambio.app.domain.model.OutboxStatus
import com.tucambio.app.domain.model.RemoteIdMapping
import com.tucambio.app.domain.repository.OutboxRepository
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Resultado de entregar un comando al servidor. */
sealed interface SendOutcome {
    /**
     * 2xx: el servidor aceptó el comando (autoridad sobre el hecho
     * compartido). `resourceId` es el id remoto del recurso creado cuando
     * el comando es un create-* (también en respuestas `replayed`).
     */
    data class Accepted(val resourceId: String? = null) : SendOutcome
    /** 4xx u otro rechazo definitivo: no reintentar; requiere revisión. */
    data class Permanent(val detail: String) : SendOutcome
    /** Red, timeout o 5xx: reintentar con backoff del worker. */
    data class Transient(val detail: String) : SendOutcome
}

fun interface RemoteCommandSender {
    suspend fun send(entry: OutboxEntry, organizationId: String, accessToken: String): SendOutcome
}

data class DispatchReport(
    val dispatched: Int,
    val failed: Int,
    val retried: Int,
    val blocked: Int = 0,
    val skippedReason: String?,
) {
    val attempted: Boolean get() = skippedReason == null
}

/**
 * Dispatcher del outbox (PR-31/ADR-004, dependencias e ids en ADR-017).
 * Fail-closed en cada nivel:
 *
 * 1. Sin configuración remota (`enabled() == false`) no hace nada.
 * 2. Sin perfil local o sin entradas evaluables, no hace nada.
 * 3. `requireSharedContext` exige identidad remota vinculada + membresía
 *    ACTIVE en caché + confirmación del `RemoteMembershipVerifier`
 *    (servidor). Si falla, TODO el lote queda pendiente — nunca se marca
 *    enviado sin confirmación.
 * 4. Sin access token de sesión, no se envía nada.
 * 5. Solo se envían entradas cuya `organizationId` coincide con la org
 *    verificada; el resto permanece pendiente.
 * 6. Dependencias (`dependsOnKeys`, ADR-017): si un comando padre no está
 *    SENT — PENDING, BLOCKED o FAILED — la entrada queda BLOCKED con
 *    `lastError = "dependencia pendiente: <clave>"` y no se envía. Cuando
 *    el padre se marca SENT (incluso tras reintento), el hijo se desbloquea
 *    en el siguiente despacho.
 * 7. Referencias: los ids locales de `pairId`, `operationId`, `movementId`
 *    y el segmento del endpoint de transitions se reemplazan por los ids
 *    remotos de `remote_id_map`. Si falta el mapeo del padre, la entrada
 *    queda BLOCKED (nunca se envía un id local al servidor).
 * 8. 2xx → SENT + mapeo local→remoto en la misma transacción cuando el
 *    comando materializa un recurso y la respuesta trae `resourceId`
 *    (también con `replayed=true`); 4xx → FAILED; red/5xx → PENDING con
 *    `attempts+1` y `lastError` (el backoff lo aplica WorkManager).
 *
 * No hay last-write-wins: el servidor decide el estado de los hechos
 * compartidos; el outbox solo registra entrega.
 */
class CommandDispatcher(
    private val outbox: OutboxRepository,
    private val organizationUseCases: OrganizationUseCases,
    private val sender: RemoteCommandSender,
    private val accessToken: suspend () -> String?,
    private val enabled: () -> Boolean,
) {
    suspend fun dispatchPending(): DispatchReport {
        if (!enabled()) return DispatchReport(0, 0, 0, skippedReason = "sync_not_configured")
        val profile = organizationUseCases.currentProfile()
            ?: return DispatchReport(0, 0, 0, skippedReason = "no_local_profile")
        val pending = outbox.pending()
        if (pending.isEmpty()) return DispatchReport(0, 0, 0, skippedReason = "outbox_empty")

        val org = try {
            organizationUseCases.requireSharedContext(profile)
        } catch (e: RemoteAuthorizationUnavailableException) {
            return DispatchReport(0, 0, 0, skippedReason = "remote_authorization_unavailable")
        }
        val token = accessToken()
            ?: return DispatchReport(0, 0, 0, skippedReason = "no_remote_session")

        var sent = 0
        var failed = 0
        var retried = 0
        var blocked = 0
        for (entry in pending.filter { it.organizationId == org.id }) {
            // 1) Dependencias declaradas al encolar (ADR-017).
            val unmet = entry.dependsOnKeys.firstNotNullOfOrNull { key ->
                outbox.findByIdempotencyKey(key)
                    ?.takeIf { it.status != OutboxStatus.SENT }
                    ?.let { key }
            }
            if (unmet != null) {
                markBlockedOnce(entry.id, "dependencia pendiente: $unmet")
                blocked++
                continue
            }

            // 2) Resolución de referencias locales → remotas.
            val resolved = resolveReferences(entry, org.id)
            if (resolved == null) {
                markBlockedOnce(entry.id, "dependencia pendiente: referencia sin id remoto")
                blocked++
                continue
            }

            // 3) Entrega.
            when (val outcome = sender.send(resolved, org.id, token)) {
                is SendOutcome.Accepted -> {
                    val mapping = outcome.resourceId?.let { remote ->
                        val type = entry.resourceEntityType
                        val local = entry.resourceLocalId
                        if (type != null && local != null && entry.organizationId != null) {
                            RemoteIdMapping(type, local, entry.organizationId, remote)
                        } else null
                    }
                    outbox.markSent(entry.id, mapping)
                    sent++
                }
                is SendOutcome.Permanent -> {
                    outbox.markFailed(entry.id, outcome.detail)
                    failed++
                }
                is SendOutcome.Transient -> {
                    outbox.markRetry(entry.id, entry.attempts + 1, outcome.detail)
                    retried++
                }
            }
        }
        return DispatchReport(sent, failed, retried, blocked, null)
    }

    private suspend fun markBlockedOnce(id: String, reason: String) {
        val current = outbox.all().firstOrNull { it.id == id }
        if (current?.status != OutboxStatus.BLOCKED || current.lastError != reason) {
            outbox.markBlocked(id, reason)
        }
    }

    /**
     * Sustituye los ids locales del payload/endpoint por los remotos de
     * `remote_id_map`. Devuelve null cuando falta algún mapeo: la entrada
     * queda BLOCKED y nunca se envía un id local al servidor.
     */
    private suspend fun resolveReferences(entry: OutboxEntry, organizationId: String): OutboxEntry? {
        suspend fun remote(type: String, localId: String): String? =
            outbox.remoteId(type, localId, organizationId)

        return when (entry.commandType) {
            "create-currency-rate", "create-operation" -> {
                val obj = runCatching {
                    Json.parseToJsonElement(entry.payloadJson).jsonObject
                }.getOrNull() ?: return null
                val localPair = obj["pairId"]?.jsonPrimitive?.content ?: return null
                val remotePair = remote(SyncEntityTypes.PAIR, localPair) ?: return null
                entry.copy(payloadJson = JsonObject(
                    obj.toMutableMap().apply { put("pairId", JsonPrimitive(remotePair)) }
                ).toString())
            }
            "associate-movement" -> {
                val obj = runCatching {
                    Json.parseToJsonElement(entry.payloadJson).jsonObject
                }.getOrNull() ?: return null
                val localOp = obj["operationId"]?.jsonPrimitive?.content ?: return null
                val localMov = obj["movementId"]?.jsonPrimitive?.content ?: return null
                val remoteOp = remote(SyncEntityTypes.OPERATION, localOp) ?: return null
                val remoteMov = remote(SyncEntityTypes.MOVEMENT, localMov) ?: return null
                entry.copy(payloadJson = JsonObject(
                    obj.toMutableMap().apply {
                        put("operationId", JsonPrimitive(remoteOp))
                        put("movementId", JsonPrimitive(remoteMov))
                    }
                ).toString())
            }
            "transition-movement" -> {
                // Endpoint "movements/{movementId}/transitions".
                val segments = entry.endpoint.split("/")
                if (segments.size != 3 || segments[0] != "movements" || segments[2] != "transitions") {
                    return null
                }
                val remoteMov = remote(SyncEntityTypes.MOVEMENT, segments[1]) ?: return null
                entry.copy(endpoint = "movements/$remoteMov/transitions")
            }
            else -> entry
        }
    }
}
