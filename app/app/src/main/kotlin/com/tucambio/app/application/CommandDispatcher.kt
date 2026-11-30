package com.tucambio.app.application

import com.tucambio.app.domain.model.OutboxEntry
import com.tucambio.app.domain.repository.OutboxRepository

/** Resultado de entregar un comando al servidor. */
sealed interface SendOutcome {
    /** 2xx: el servidor aceptó el comando (autoridad sobre el hecho compartido). */
    data object Accepted : SendOutcome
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
    val skippedReason: String?,
) {
    val attempted: Boolean get() = skippedReason == null
}

/**
 * Dispatcher del outbox (PR-31/ADR-004). Fail-closed en cada nivel:
 *
 * 1. Sin configuración remota (`enabled() == false`) no hace nada.
 * 2. Sin perfil local o sin entradas pendientes, no hace nada.
 * 3. `requireSharedContext` exige identidad remota vinculada + membresía
 *    ACTIVE en caché + confirmación del `RemoteMembershipVerifier`
 *    (servidor). Si falla, TODO el lote queda pendiente — nunca se marca
 *    enviado sin confirmación.
 * 4. Sin access token de sesión, no se envía nada.
 * 5. Solo se envían entradas cuya `organizationId` coincide con la org
 *    verificada; el resto permanece pendiente.
 * 6. 2xx → SENT; 4xx → FAILED (no reintenta); red/5xx → PENDING con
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
        if (!enabled()) return DispatchReport(0, 0, 0, "sync_not_configured")
        val profile = organizationUseCases.currentProfile()
            ?: return DispatchReport(0, 0, 0, "no_local_profile")
        val pending = outbox.pending()
        if (pending.isEmpty()) return DispatchReport(0, 0, 0, "outbox_empty")

        val org = try {
            organizationUseCases.requireSharedContext(profile)
        } catch (e: RemoteAuthorizationUnavailableException) {
            return DispatchReport(0, 0, 0, "remote_authorization_unavailable")
        }
        val token = accessToken()
            ?: return DispatchReport(0, 0, 0, "no_remote_session")

        var sent = 0
        var failed = 0
        var retried = 0
        for (entry in pending.filter { it.organizationId == org.id }) {
            when (val outcome = sender.send(entry, org.id, token)) {
                SendOutcome.Accepted -> {
                    outbox.markSent(entry.id)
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
        return DispatchReport(sent, failed, retried, null)
    }
}
