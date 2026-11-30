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
    /** ADR-019: ejecuta el backfill idempotente para una organización. */
    private val runBackfill: suspend (organizationId: String, profileId: String) -> Unit = { _, _ -> },
    /** Organización activa del perfil (para el re-escaneo manual). */
    private val activeOrganizationId: suspend (profileId: String) -> String? = { null },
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

    /**
     * Descarte auditado en cascada (ADR-021): acepta FAILED y BLOCKED,
     * marca DISCARDED la entrada y, de forma transitiva, todos los
     * comandos que dependen de ella (salvo los ya SENT: el servidor ya
     * los recibió y no se puede "desenviar"). Nunca borra entradas ni el
     * cambio local.
     */
    suspend fun discardEntry(actor: UserProfile, entryId: String, reason: String) {
        requireActor(actor); requireAdmin(actor)
        require(reason.isNotBlank()) { "El descarte requiere un motivo" }
        val entry = outbox.byId(entryId) ?: error("Entrada de sincronización inexistente")
        require(entry.status == OutboxStatus.FAILED || entry.status == OutboxStatus.BLOCKED) {
            "Solo se descartan entradas fallidas o bloqueadas"
        }
        val cascade = cascadeDescendants(entry.idempotencyKey)
        outbox.markDiscarded(entry.id, reason.trim())
        audit.audit("OutboxEntry", entry.id, "SYNC_DISCARD", actor,
            "${entry.commandType} key=${entry.idempotencyKey} motivo=${reason.trim()} " +
                "cascada=${cascade.size}")
        cascade.forEach { child ->
            outbox.markDiscardedCascade(
                child.id,
                "descartada por cascada: ${entry.idempotencyKey}",
                entry.idempotencyKey,
            )
            audit.audit("OutboxEntry", child.id, "SYNC_DISCARD", actor,
                "${child.commandType} key=${child.idempotencyKey} " +
                    "cascada de ${entry.idempotencyKey}")
        }
    }

    /**
     * Hijos que dependen directa o transitivamente de la clave dada.
     * No incluye SENT (ya entregados) ni DISCARDED (ya retirados).
     */
    private suspend fun cascadeDescendants(rootKey: String): List<OutboxEntry> {
        val all = outbox.all()
        val result = mutableListOf<OutboxEntry>()
        val seen = mutableSetOf(rootKey)
        val queue = ArrayDeque(listOf(rootKey))
        while (queue.isNotEmpty()) {
            val key = queue.removeFirst()
            all.filter { child ->
                child.idempotencyKey !in seen &&
                    child.dependsOnKeys.contains(key) &&
                    child.status != OutboxStatus.SENT &&
                    child.status != OutboxStatus.DISCARDED
            }.forEach { child ->
                seen += child.idempotencyKey
                result += child
                queue += child.idempotencyKey
            }
        }
        return result
    }

    /**
     * Restauración auditada (ADR-021): DISCARDED → PENDING con attempts=0.
     * Rechaza si la entrada fue descartada en cascada de un padre que
     * sigue DISCARDED (hay que restaurar el padre primero). Al restaurar
     * una entrada, también restaura los hijos que fueron descartados en
     * cascada de ella.
     */
    suspend fun restoreEntry(actor: UserProfile, entryId: String, reason: String) {
        requireActor(actor); requireAdmin(actor)
        require(reason.isNotBlank()) { "La restauración requiere un motivo" }
        val entry = outbox.byId(entryId) ?: error("Entrada de sincronización inexistente")
        require(entry.status == OutboxStatus.DISCARDED) {
            "Solo se restauran entradas descartadas"
        }
        val cascadeOf = entry.discardedByCascadeOf
        if (cascadeOf != null) {
            val parent = outbox.findByIdempotencyKey(cascadeOf)
            require(parent?.status != OutboxStatus.DISCARDED) {
                "No se puede restaurar: el comando padre $cascadeOf sigue descartado; " +
                    "restaura primero el padre"
            }
        }
        // `discardedByCascadeOf` apunta a la raíz del descarte, así que
        // los descendientes directos e indirectos comparten la misma
        // marca: restaurar la raíz restaura toda la cascada.
        val cascadeChildren = outbox.all().filter {
            it.discardedByCascadeOf == entry.idempotencyKey &&
                it.status == OutboxStatus.DISCARDED
        }
        outbox.restoreDiscarded(entry.id)
        cascadeChildren.forEach { child ->
            outbox.restoreDiscarded(child.id)
            audit.audit("OutboxEntry", child.id, "SYNC_RESTORE", actor,
                "${child.commandType} key=${child.idempotencyKey} cascada de ${entry.idempotencyKey}")
        }
        audit.audit("OutboxEntry", entry.id, "SYNC_RESTORE", actor,
            "${entry.commandType} key=${entry.idempotencyKey} motivo=${reason.trim()} " +
                "restauradas=${cascadeChildren.size + 1}")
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

    /**
     * ADR-019: "Re-escanear datos locales" — vuelve a ejecutar el backfill
     * idempotente sobre la organización activa del actor y marca la org
     * como re-escaneada. Solo ADMIN, auditado.
     */
    suspend fun rescanLocalData(actor: UserProfile) {
        requireActor(actor); requireAdmin(actor)
        val orgId = activeOrganizationId(actor.id)
            ?: error("No hay organización activa para re-escanear")
        runBackfill(orgId, actor.id)
        statusStore.markBackfillDone(orgId)
        audit.audit("Outbox", orgId, "SYNC_RESCAN", actor,
            "re-escaneo de datos locales solicitado")
    }
}
