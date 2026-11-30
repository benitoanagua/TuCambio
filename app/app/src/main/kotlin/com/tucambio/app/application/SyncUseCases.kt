package com.tucambio.app.application

import com.tucambio.app.domain.model.OutboxEntry
import com.tucambio.app.domain.model.OutboxStatus
import com.tucambio.app.domain.model.UserProfile
import com.tucambio.app.domain.repository.AuditRepository
import com.tucambio.app.domain.repository.OutboxRepository
import com.tucambio.app.data.local.SyncStatusStore
import kotlinx.coroutines.flow.Flow

/**
 * Casos de uso de la pantalla "Sincronización" (PR-31 UI / ADR-018).
 *
 * - Lectura: cualquier perfil con `VER_SINCRONIZACION` (ADMIN, OPERACIONES).
 * - Acciones: solo `ADMINISTRAR` (ADMIN), siempre auditadas.
 * - "Reintentar" solo aplica a FAILED o BLOCKED: vuelve a PENDING con
 *   attempts=0 y devuelve a PENDING los hijos BLOCKED que dependen de su
 *   clave; el dispatcher vuelve a evaluar dependencias y referencias.
 * - "Descartar" exige motivo, marca DISCARDED y nunca borra la entrada ni
 *   el cambio local.
 * - "Sincronizar ahora" encola un OneTimeWork del CommandSyncWorker;
 *   si la sincronización no está configurada devuelve el motivo.
 */
class SyncUseCases(
    private val outbox: OutboxRepository,
    private val audit: AuditRepository,
    private val statusStore: SyncStatusStore,
    private val enqueueSyncNow: () -> Unit,
    /** null = sincronización disponible; texto = motivo de inactividad. */
    private val unavailableReason: () -> String?,
) {
    fun entries(): Flow<List<OutboxEntry>> = outbox.observeAll()
    fun lastReport(): Flow<SyncStatusStore.LastReport?> = statusStore.observe()

    /** Conteos por estado para el resumen de la pantalla. */
    fun summarize(entries: List<OutboxEntry>): Map<OutboxStatus, Int> =
        OutboxStatus.entries.associateWith { status -> entries.count { it.status == status } }

    /** true si el actor puede ver la pantalla (capacidad de lectura). */
    fun canView(actor: UserProfile): Boolean = actor.can(com.tucambio.app.domain.model.Capability.VER_SINCRONIZACION)
    fun canAct(actor: UserProfile): Boolean = actor.can(com.tucambio.app.domain.model.Capability.ADMINISTRAR)

    private fun requireActor(actor: UserProfile) {
        require(canView(actor)) { "Tu perfil no puede consultar la sincronización" }
    }
    private fun requireAdmin(actor: UserProfile) {
        require(canAct(actor)) { "Solo ADMIN puede gestionar la sincronización" }
    }

    /** Reintento manual de una entrada FAILED o BLOCKED. */
    suspend fun retryEntry(actor: UserProfile, entryId: String) {
        requireActor(actor); requireAdmin(actor)
        val entry = outbox.byId(entryId) ?: error("Entrada de sincronización inexistente")
        require(entry.status == OutboxStatus.FAILED || entry.status == OutboxStatus.BLOCKED) {
            "Solo se reintentan entradas fallidas o bloqueadas"
        }
        outbox.retry(entry.id)
        outbox.unblockDependents(entry.idempotencyKey)
        audit.audit("OutboxEntry", entry.id, "SYNC_RETRY", actor,
            "${entry.commandType} key=${entry.idempotencyKey}")
    }

    /** Reintento de todas las entradas FAILED (y desbloqueo de sus hijos). */
    suspend fun retryAllFailed(actor: UserProfile) {
        requireActor(actor); requireAdmin(actor)
        outbox.all().filter { it.status == OutboxStatus.FAILED }.forEach { entry ->
            outbox.retry(entry.id)
            outbox.unblockDependents(entry.idempotencyKey)
            audit.audit("OutboxEntry", entry.id, "SYNC_RETRY", actor,
                "${entry.commandType} key=${entry.idempotencyKey} (reintento masivo)")
        }
    }

    /** Descarte auditado: conserva la entrada y el cambio local. */
    suspend fun discardEntry(actor: UserProfile, entryId: String, reason: String) {
        requireActor(actor); requireAdmin(actor)
        require(reason.isNotBlank()) { "El descarte requiere un motivo" }
        val entry = outbox.byId(entryId) ?: error("Entrada de sincronización inexistente")
        require(entry.status == OutboxStatus.FAILED) {
            "Solo se descartan entradas fallidas"
        }
        outbox.markDiscarded(entry.id, reason.trim())
        audit.audit("OutboxEntry", entry.id, "SYNC_DISCARD", actor,
            "${entry.commandType} key=${entry.idempotencyKey} motivo=${reason.trim()}")
    }

    /**
     * Encola un OneTimeWork del dispatcher. Devuelve null si se programó
     * o el motivo por el que no se ejecutó (sin configuración).
     */
    suspend fun syncNow(actor: UserProfile): String? {
        requireActor(actor); requireAdmin(actor)
        unavailableReason()?.let { return it }
        enqueueSyncNow()
        audit.audit("Outbox", "sync", "SYNC_NOW", actor, "sincronización manual solicitada")
        return null
    }
}
