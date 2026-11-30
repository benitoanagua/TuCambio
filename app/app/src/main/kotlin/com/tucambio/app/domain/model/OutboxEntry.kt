package com.tucambio.app.domain.model

/**
 * Entrada del outbox de sincronización por comandos (PR-31/ADR-004).
 * Durable en Room; el dispatcher la envía al backend con la misma
 * `idempotencyKey`. El servidor es autoridad: un SENT local nunca implica
 * que el servidor aceptó el hecho — solo que el comando fue entregado.
 */
data class OutboxEntry(
    val id: String,
    val commandType: String,
    val endpoint: String,
    val payloadJson: String,
    val idempotencyKey: String,
    val organizationId: String?,
    val status: OutboxStatus,
    val attempts: Int,
    val lastError: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

enum class OutboxStatus(val label: String) {
    PENDING("Pendiente"),
    SENT("Enviado"),
    /** Fallo permanente (4xx u org revocada): requiere revisión, no reintento. */
    FAILED("Fallido"),
}
