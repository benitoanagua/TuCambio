package com.tucambio.app.domain.model

/**
 * Nota del hilo de una operación (G-OPS-06/PR-11, D12: solo texto, sin
 * adjuntos). Append-only: nunca se edita ni se borra; la corrección es una
 * nota nueva.
 *
 * - COMENTARIO: texto libre del titular o del personal.
 * - SOLICITUD_INFORMACION: el personal pide datos al cliente; queda
 *   "pendiente de respuesta" hasta que el titular comente.
 * - OBSERVACION: nota del personal visible para el titular.
 * - SISTEMA: generada por casos de uso (pagos, expiraciones, rechazos).
 */
data class OperationNote(
    val id: String,
    val operationId: String,
    val authorId: String,
    val authorRole: String,
    val kind: OperationNoteKind,
    val body: String,
    val createdAt: Long,
) {
    init {
        require(body.isNotBlank()) { "La nota requiere texto" }
        require(body.length <= MAX_BODY) { "La nota supera $MAX_BODY caracteres" }
    }

    companion object {
        const val MAX_BODY = 2000
    }
}

enum class OperationNoteKind(val label: String) {
    COMENTARIO("Comentario"),
    SOLICITUD_INFORMACION("Solicitud de información"),
    OBSERVACION("Observación"),
    SISTEMA("Sistema"),
}
