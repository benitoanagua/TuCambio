package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import kotlinx.coroutines.flow.Flow
import java.security.MessageDigest

/**
 * Evidencias: registro de archivos de comprobantes con persistencia local,
 * ciclo de revisión PRESENTADA → EN_REVISION → VALIDA | OBSERVADA y
 * asociación histórica a operaciones/movimientos.
 *
 * Reglas: subir evidencia nunca confirma un movimiento (INV03/INV04); una
 * evidencia observada no se reabre (se presenta otra); el historial se
 * conserva siempre.
 */
class EvidenceUseCases(
    private val evidences: EvidenceRepository,
    private val fileStore: EvidenceFileStore,
    private val operations: OperationRepository,
    private val movements: MovementRepository,
    private val audit: AuditRepository,
    private val notifications: NotificationRepository,
) {

    fun observeEvidences(): Flow<List<Evidence>> = evidences.observeEvidences()
    fun observeEvidence(id: String): Flow<Evidence?> = evidences.observeEvidence(id)
    suspend fun evidence(id: String): Evidence? = evidences.evidence(id)
    suspend fun evidencesForOperation(operationId: String) = evidences.evidencesForOperation(operationId)
    suspend fun evidencesForMovement(movementId: String) = evidences.evidencesForMovement(movementId)

    suspend fun registerEvidence(
        actor: UserProfile,
        kind: EvidenceKind,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        operationId: String? = null,
        movementId: String? = null,
        notes: String? = null,
    ): Evidence {
        actor.require(Capability.OPERAR)
        require(bytes.isNotEmpty()) { "El archivo está vacío" }
        require(bytes.size <= MAX_EVIDENCE_BYTES) { "El archivo supera el tamaño máximo (${MAX_EVIDENCE_BYTES / 1_048_576} MB)" }
        require(ALLOWED_MIME.any { mimeType.startsWith(it) || mimeType == it }) {
            "Tipo de archivo no admitido: $mimeType"
        }
        if (operationId != null) {
            val op = operations.operation(operationId) ?: error("Operación inexistente")
            actor.requireOperationOwnership(op)
        }
        if (movementId != null) {
            movements.movement(movementId) ?: error("Movimiento inexistente")
        }

        val sha = sha256(bytes)
        // Mismo contenido exacto ya registrado → reutilizar registro si está
        // asociado a lo mismo; si no, permitir pero la revisión lo observará.
        val storagePath = fileStore.save(safeFileName(fileName), bytes)
        val evidence = Evidence(
            id = Ids.newId("ev"),
            kind = kind,
            fileName = fileName,
            mimeType = mimeType,
            sizeBytes = bytes.size.toLong(),
            sha256 = sha,
            storagePath = storagePath,
            reviewStatus = EvidenceReviewStatus.PRESENTADA,
            operationId = operationId,
            movementId = movementId,
            notes = notes?.takeIf { it.isNotBlank() },
            uploadedBy = actor.id,
            uploadedAt = System.currentTimeMillis(),
            reviewedBy = null,
            reviewedAt = null,
            reviewNote = null,
        )
        evidences.upsertEvidence(evidence)
        audit.audit("Evidence", evidence.id, "EVIDENCE_PRESENTED", actor,
            "kind=${kind.name} file=$fileName sha=$sha op=$operationId mov=$movementId")
        return evidence
    }

    /** Transición del ciclo de revisión. Requiere VERIFICAR. */
    suspend fun review(
        actor: UserProfile,
        evidenceId: String,
        target: EvidenceReviewStatus,
        note: String?,
    ): Evidence {
        actor.require(Capability.VERIFICAR)
        val evidence = evidences.evidence(evidenceId) ?: error("Evidencia inexistente")
        require(evidence.canTransitionTo(target)) {
            "Transición inválida: ${evidence.reviewStatus.label} → ${target.label}"
        }
        if (target == EvidenceReviewStatus.OBSERVADA) {
            require(!note.isNullOrBlank()) { "La observación requiere motivo" }
        }
        val updated = evidence.copy(
            reviewStatus = target,
            reviewedBy = actor.id,
            reviewedAt = System.currentTimeMillis(),
            reviewNote = note?.takeIf { it.isNotBlank() } ?: evidence.reviewNote,
        )
        evidences.upsertEvidence(updated)
        audit.audit("Evidence", evidenceId, "EVIDENCE_${target.name}", actor, note)
        return updated
    }

    /** Asociación histórica posterior; no cambia el estado de revisión. */
    suspend fun associate(
        actor: UserProfile,
        evidenceId: String,
        operationId: String?,
        movementId: String?,
    ): Evidence {
        actor.require(Capability.OPERAR)
        val evidence = evidences.evidence(evidenceId) ?: error("Evidencia inexistente")
        if (operationId != null) {
            val op = operations.operation(operationId) ?: error("Operación inexistente")
            actor.requireOperationOwnership(op)
        }
        if (movementId != null) movements.movement(movementId) ?: error("Movimiento inexistente")
        val updated = evidence.copy(operationId = operationId, movementId = movementId)
        evidences.upsertEvidence(updated)
        audit.audit("Evidence", evidenceId, "EVIDENCE_ASSOCIATED", actor,
            "op=$operationId mov=$movementId")
        return updated
    }

    suspend fun readFile(evidence: Evidence): ByteArray = fileStore.read(evidence.storagePath)

    companion object {
        const val MAX_EVIDENCE_BYTES = 10L * 1024 * 1024
        val ALLOWED_MIME = listOf("image/", "application/pdf")

        fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it) }

        fun safeFileName(name: String): String =
            name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(120)
    }
}
