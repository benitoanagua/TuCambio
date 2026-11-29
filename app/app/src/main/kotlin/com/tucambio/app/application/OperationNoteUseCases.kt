package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import kotlinx.coroutines.flow.Flow

/**
 * Hilo de notas por operación (G-OPS-06/PR-11, D12: solo texto).
 *
 * - Append-only: solo se insertan notas; la corrección es una nota nueva.
 * - Un SOCIO solo nota sobre sus propias operaciones (G-OPS-01).
 * - SOLICITUD_INFORMACION la crea el personal y queda pendiente de
 *   respuesta del titular hasta que este comente.
 * - Las notas SISTEMA solo las generan los casos de uso.
 */
class OperationNoteUseCases(
    private val notes: OperationNoteRepository,
    private val operations: OperationRepository,
    private val audit: AuditRepository,
) {

    fun observeForOperation(operationId: String): Flow<List<OperationNote>> =
        notes.observeNotesForOperation(operationId)

    suspend fun notesForOperation(operationId: String): List<OperationNote> =
        notes.notesForOperation(operationId)

    /** ¿Hay una solicitud de información sin respuesta del titular? */
    suspend fun pendingInfoRequest(operationId: String): Boolean {
        val thread = notes.notesForOperation(operationId)
        val lastRequest = thread.lastOrNull { it.kind == OperationNoteKind.SOLICITUD_INFORMACION }
            ?: return false
        val ownerId = operations.operation(operationId)?.ownerId ?: return false
        return thread.none {
            it.createdAt > lastRequest.createdAt &&
                it.authorId == ownerId &&
                it.kind == OperationNoteKind.COMENTARIO
        }
    }

    suspend fun addNote(
        actor: UserProfile,
        operationId: String,
        kind: OperationNoteKind,
        body: String,
    ): OperationNote {
        actor.require(Capability.OPERAR)
        require(kind != OperationNoteKind.SISTEMA) { "Las notas de sistema las generan los casos de uso" }
        val op = operations.operation(operationId) ?: error("Operación inexistente")
        actor.requireOperationOwnership(op)
        val note = OperationNote(
            id = Ids.newId("note"),
            operationId = operationId,
            authorId = actor.id,
            authorRole = actor.role.name,
            kind = kind,
            body = body.trim(),
            createdAt = System.currentTimeMillis(),
        )
        notes.addNote(note)
        audit.audit("Operation", operationId, "OPERATION_NOTE_ADDED", actor,
            "kind=${kind.name} note=${note.id}")
        return note
    }

    /** Nota generada por el sistema; no requiere actor ni ownership. */
    suspend fun systemNote(
        operationId: String,
        body: String,
        kind: OperationNoteKind = OperationNoteKind.SISTEMA,
    ): OperationNote {
        require(kind == OperationNoteKind.SISTEMA || kind == OperationNoteKind.OBSERVACION) {
            "Las notas de sistema solo pueden ser SISTEMA u OBSERVACION"
        }
        val system = UserProfile("system", "Sistema", Role.OPERACIONES)
        val note = OperationNote(
            id = Ids.newId("note"),
            operationId = operationId,
            authorId = system.id,
            authorRole = system.role.name,
            kind = kind,
            body = body.trim(),
            createdAt = System.currentTimeMillis(),
        )
        notes.addNote(note)
        audit.audit("Operation", operationId, "OPERATION_NOTE_SYSTEM", system,
            "kind=${kind.name} note=${note.id}")
        return note
    }
}
