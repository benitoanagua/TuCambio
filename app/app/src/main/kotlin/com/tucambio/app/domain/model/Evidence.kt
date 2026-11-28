package com.tucambio.app.domain.model

/**
 * Evidencia: prueba documental de un hecho (spec §8–14).
 *
 * Ciclo de revisión independiente del movimiento: PRESENTADA → EN_REVISION
 * → VALIDA | OBSERVADA. Una evidencia VALIDADA no se modifica ni se borra;
 * la corrección es presentar otra evidencia (historial conservado).
 * El archivo se almacena localmente; `sha256` permite detectar reutilización.
 */
data class Evidence(
    val id: String,
    val kind: EvidenceKind,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    /** Ruta relativa dentro del almacenamiento privado de evidencias. */
    val storagePath: String,
    val reviewStatus: EvidenceReviewStatus,
    val operationId: String?,
    val movementId: String?,
    val notes: String?,
    val uploadedBy: String,
    val uploadedAt: Long,
    val reviewedBy: String?,
    val reviewedAt: Long?,
    val reviewNote: String?,
) {
    init {
        require(sizeBytes > 0) { "La evidencia no puede estar vacía" }
        require(sha256.matches(Regex("^[a-f0-9]{64}$"))) { "SHA-256 inválido" }
    }

    fun canTransitionTo(target: EvidenceReviewStatus): Boolean = when (reviewStatus) {
        EvidenceReviewStatus.PRESENTADA -> target in setOf(
            EvidenceReviewStatus.EN_REVISION, EvidenceReviewStatus.OBSERVADA
        )
        EvidenceReviewStatus.EN_REVISION -> target in setOf(
            EvidenceReviewStatus.VALIDA, EvidenceReviewStatus.OBSERVADA
        )
        EvidenceReviewStatus.VALIDA, EvidenceReviewStatus.OBSERVADA -> false
    }
}

enum class EvidenceKind(val label: String) {
    COMPROBANTE_BANCARIO("Comprobante bancario"),
    COMPROBANTE_QR("Comprobante QR"),
    CAPTURA("Captura"),
    DOCUMENTO("Documento"),
    OTRO("Otro"),
}

enum class EvidenceReviewStatus(val label: String) {
    PRESENTADA("Presentada"),
    EN_REVISION("En revisión"),
    VALIDA("Válida"),
    OBSERVADA("Observada"),
}
