package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import java.util.UUID

object Ids {
    fun newId(prefix: String): String = "$prefix-${UUID.randomUUID()}"
}

/** Guardia de capacidad: lanza si el actor no tiene el permiso requerido. */
fun UserProfile.require(capability: Capability) {
    require(can(capability)) { "El perfil ${role.label} no tiene capacidad: ${capability.label}" }
}

/**
 * G-OPS-01: un SOCIO solo opera sobre operaciones de las que es titular.
 * Los roles de gestión (OPERACIONES/TASAS/ADMIN) no están restringidos.
 */
fun UserProfile.requireOperationOwnership(operation: Operation) {
    if (role == Role.SOCIO) {
        require(operation.ownerId == id) {
            "Un socio solo puede operar sobre sus propias operaciones"
        }
    }
}

/** Redondeo según la política configurada en ajustes. */
fun AppSettings.rounding(): java.math.RoundingMode =
    runCatching { java.math.RoundingMode.valueOf(roundingModeName) }
        .getOrDefault(java.math.RoundingMode.HALF_EVEN)

/** Registra un evento de auditoría de forma uniforme. */
suspend fun AuditRepository.audit(
    entityType: String,
    entityId: String,
    action: String,
    actor: UserProfile,
    detail: String? = null,
    correlationId: String? = null,
) {
    append(
        AuditEvent(
            id = Ids.newId("evt"),
            entityType = entityType,
            entityId = entityId,
            action = action,
            actorId = actor.id,
            actorRole = actor.role.name,
            at = System.currentTimeMillis(),
            detail = detail,
            correlationId = correlationId,
        )
    )
}

suspend fun NotificationRepository.notify(
    title: String,
    body: String,
    entityType: String? = null,
    entityId: String? = null,
) {
    upsert(
        NotificationEntry(
            id = Ids.newId("ntf"),
            title = title,
            body = body,
            entityType = entityType,
            entityId = entityId,
            createdAt = System.currentTimeMillis(),
        )
    )
}
