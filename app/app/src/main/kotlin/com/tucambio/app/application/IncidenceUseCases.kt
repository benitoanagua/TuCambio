package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import kotlinx.coroutines.flow.Flow

/** Incidencias: ciclo ABIERTA → EN_REVISION → RESUELTA | DESCARTADA. */
class IncidenceUseCases(
    private val incidences: IncidenceRepository,
    private val audit: AuditRepository,
) {

    fun observeIncidences(): Flow<List<Incidence>> = incidences.observeIncidences()
    suspend fun incidences() = incidences.incidences()
    suspend fun openFor(entityType: String, entityId: String) =
        incidences.openIncidencesFor(entityType, entityId)

    suspend fun create(
        actor: UserProfile,
        type: IncidenceType,
        entityType: String,
        entityId: String,
        description: String,
    ): Incidence {
        require(description.isNotBlank()) { "La incidencia requiere descripción" }
        val inc = Incidence(
            id = Ids.newId("inc"), type = type, entityType = entityType, entityId = entityId,
            description = description, status = IncidenceStatus.ABIERTA, resolution = null,
            createdBy = actor.id, createdAt = System.currentTimeMillis(),
            resolvedBy = null, resolvedAt = null,
        )
        incidences.upsertIncidence(inc)
        audit.audit("Incidence", inc.id, "INCIDENCE_CREATED", actor, "${type.label}: $description")
        return inc
    }

    suspend fun transition(actor: UserProfile, id: String, target: IncidenceStatus, resolution: String?): Incidence {
        val inc = incidences.incidences().firstOrNull { it.id == id } ?: error("Incidencia inexistente")
        require(inc.canTransitionTo(target)) {
            "Transición inválida: ${inc.status.label} → ${target.label}"
        }
        if (target == IncidenceStatus.RESUELTA) {
            require(!resolution.isNullOrBlank()) { "La resolución requiere detalle" }
        }
        // D07/ADR-008: las incidencias de pago/diferencia solo las resuelve
        // OPERACIONES/ADMIN (VERIFICAR) con motivo auditado.
        if (inc.type in OperationUseCases.PAYMENT_OR_DIFFERENCE_TYPES) {
            actor.require(Capability.VERIFICAR)
        }
        val updated = inc.copy(
            status = target,
            resolution = resolution?.takeIf { it.isNotBlank() } ?: inc.resolution,
            resolvedBy = if (target == IncidenceStatus.RESUELTA || target == IncidenceStatus.DESCARTADA) actor.id else inc.resolvedBy,
            resolvedAt = if (target == IncidenceStatus.RESUELTA || target == IncidenceStatus.DESCARTADA) System.currentTimeMillis() else inc.resolvedAt,
        )
        incidences.upsertIncidence(updated)
        audit.audit("Incidence", id, "INCIDENCE_${target.name}", actor, resolution)
        return updated
    }
}
