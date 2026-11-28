package com.tucambio.app.domain.model

/**
 * Evento de auditoría append-only (spec §34–35). Permite reconstruir
 * quién, qué, cuándo, sobre qué y por qué.
 */
data class AuditEvent(
    val id: String,
    val entityType: String,
    val entityId: String,
    val action: String,
    val actorId: String,
    val actorRole: String,
    val at: Long,
    val detail: String?,
    val correlationId: String?,
)
