package com.tucambio.app.application

import com.tucambio.app.domain.model.OutboxEntry
import com.tucambio.app.domain.model.OutboxStatus
import com.tucambio.app.domain.model.RemoteIdMapping
import com.tucambio.app.domain.model.UserProfile
import com.tucambio.app.domain.repository.AuditRepository
import com.tucambio.app.domain.repository.OutboxRepository
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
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
    /** Auditoría de la adopción de entradas sin organización (ADR-020). */
    private val audit: AuditRepository? = null,
    /**
     * Hook tras verificar la organización (ADR-019): el contenedor decide
     * si ejecuta el backfill inicial (una vez por org, marca en
     * SyncStatusStore) antes del despacho.
     */
    private val beforeDispatch: (suspend (organizationId: String, profile: UserProfile) -> Unit)? = null,
) {
    suspend fun dispatchPending(): DispatchReport {
        if (!enabled()) return DispatchReport(0, 0, 0, skippedReason = "sync_not_configured")
        val profile = organizationUseCases.currentProfile()
            ?: return DispatchReport(0, 0, 0, skippedReason = "no_local_profile")

        val org = try {
            organizationUseCases.requireSharedContext(profile)
        } catch (e: RemoteAuthorizationUnavailableException) {
            return DispatchReport(0, 0, 0, skippedReason = "remote_authorization_unavailable")
        }
        val token = accessToken()
            ?: return DispatchReport(0, 0, 0, skippedReason = "no_remote_session")

        // ADR-020: las entradas encoladas sin organización se adoptan para
        // la organización verificada de su perfil (o del perfil legado);
        // nunca se reasignan entradas con otra organización.
        val adopted = outbox.adoptUnassigned(profile.id, org.id)
        if (adopted > 0) {
            audit?.audit("Outbox", org.id, "OUTBOX_ADOPT", profile,
                "entradas adoptadas=$adopted")
        }

        // ADR-019: backfill inicial una sola vez por organización verificada.
        beforeDispatch?.invoke(org.id, profile)

        // ADR-017/orden: pases múltiples acotados — un hijo evaluado antes
        // que su padre en el mismo pase se reevalúa en el siguiente.
        // El chequeo de vacío va aquí: el backfill (ADR-019) puede haber
        // encolado entradas aunque el outbox empezara vacío.
        val candidates = outbox.pending().filter { it.organizationId == org.id }
        if (candidates.isEmpty()) {
            return DispatchReport(0, 0, 0, skippedReason = "outbox_empty")
        }
        val attempted = mutableSetOf<String>()
        val blockedIds = mutableSetOf<String>()
        var sent = 0
        var failed = 0
        var retried = 0
        passes@ for (pass in 0 until MAX_DISPATCH_PASSES) {
            var progress = false
            for (entry in candidates) {
                if (entry.id in attempted) continue

                // 1) Dependencias declaradas al encolar (ADR-017).
                //    Un padre DISCARDED es dependencia irresoluble (ADR-021):
                //    el hijo no se envía; la cascada de descarte lo retira.
                val unmet = entry.dependsOnKeys.firstNotNullOfOrNull { key ->
                    outbox.findByIdempotencyKey(key)
                        ?.takeIf { it.status != OutboxStatus.SENT }
                        ?.let { key }
                }
                if (unmet != null) {
                    val parent = outbox.findByIdempotencyKey(unmet)
                    val reason = if (parent?.status == OutboxStatus.DISCARDED) {
                        "dependencia descartada: $unmet"
                    } else {
                        "dependencia pendiente: $unmet"
                    }
                    markBlockedOnce(entry.id, reason)
                    blockedIds += entry.id
                    continue
                }

                // 2) Resolución de referencias locales → remotas.
                val resolved = resolveReferences(entry, org.id)
                if (resolved == null) {
                    markBlockedOnce(entry.id, "dependencia pendiente: referencia sin id remoto")
                    blockedIds += entry.id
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
                        attempted += entry.id
                        blockedIds -= entry.id
                        sent++
                        progress = true
                    }
                    is SendOutcome.Permanent -> {
                        outbox.markFailed(entry.id, outcome.detail)
                        attempted += entry.id
                        blockedIds -= entry.id
                        failed++
                        progress = true
                    }
                    is SendOutcome.Transient -> {
                        outbox.markRetry(entry.id, entry.attempts + 1, outcome.detail)
                        attempted += entry.id
                        blockedIds -= entry.id
                        retried++
                        progress = true
                    }
                }
            }
            // Sin envíos/fallos/reintentos en el pase no hay progreso
            // posible: las entradas BLOCKED restantes esperan al padre.
            if (!progress) break@passes
        }
        return DispatchReport(sent, failed, retried, blockedIds.size, null)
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
            "pay-settlement", "finalize-settlement", "update-operation-draft" -> {
                // Referencian la operación por `operationId` local.
                val obj = runCatching {
                    Json.parseToJsonElement(entry.payloadJson).jsonObject
                }.getOrNull() ?: return null
                val localOp = obj["operationId"]?.jsonPrimitive?.content ?: return null
                val remoteOp = remote(SyncEntityTypes.OPERATION, localOp) ?: return null
                entry.copy(payloadJson = JsonObject(
                    obj.toMutableMap().apply { put("operationId", JsonPrimitive(remoteOp)) }
                ).toString())
            }
            "pay-settlement-batch" -> {
                // `operationIds` es un array de ids locales de operación.
                val obj = runCatching {
                    Json.parseToJsonElement(entry.payloadJson).jsonObject
                }.getOrNull() ?: return null
                val ids = obj["operationIds"]?.jsonArray ?: return null
                val resolved = mutableListOf<JsonElement>()
                for (el in ids) {
                    val local = el.jsonPrimitive.content
                    val remoteOp = remote(SyncEntityTypes.OPERATION, local) ?: return null
                    resolved += JsonPrimitive(remoteOp)
                }
                entry.copy(payloadJson = JsonObject(
                    obj.toMutableMap().apply {
                        put("operationIds", JsonArray(resolved))
                    }
                ).toString())
            }
            "link-evidence" -> {
                // evidenceId y targetId viajan como ids locales; el tipo
                // de destino decide qué mapeo remoto aplicar.
                val obj = runCatching {
                    Json.parseToJsonElement(entry.payloadJson).jsonObject
                }.getOrNull() ?: return null
                val localEvidence = obj["evidenceId"]?.jsonPrimitive?.content ?: return null
                val remoteEvidence = remote(SyncEntityTypes.EVIDENCE, localEvidence) ?: return null
                val localTarget = obj["targetId"]?.jsonPrimitive?.content ?: return null
                val targetType = obj["targetType"]?.jsonPrimitive?.content ?: return null
                val targetEntity = when (targetType) {
                    "OPERATION" -> SyncEntityTypes.OPERATION
                    "MOVEMENT" -> SyncEntityTypes.MOVEMENT
                    else -> return null
                }
                val remoteTarget = remote(targetEntity, localTarget) ?: return null
                entry.copy(payloadJson = JsonObject(
                    obj.toMutableMap().apply {
                        put("evidenceId", JsonPrimitive(remoteEvidence))
                        put("targetId", JsonPrimitive(remoteTarget))
                    }
                ).toString())
            }
            "unassociate-movement" -> {
                // Referencia el movimiento por `movementId` local (ADR-027).
                val obj = runCatching {
                    Json.parseToJsonElement(entry.payloadJson).jsonObject
                }.getOrNull() ?: return null
                val localMov = obj["movementId"]?.jsonPrimitive?.content ?: return null
                val remoteMov = remote(SyncEntityTypes.MOVEMENT, localMov) ?: return null
                entry.copy(payloadJson = JsonObject(
                    obj.toMutableMap().apply { put("movementId", JsonPrimitive(remoteMov)) }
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

    companion object {
        /** Pases máximos de despacho por ciclo (cadena de dependencias). */
        const val MAX_DISPATCH_PASSES = 16
    }
}
