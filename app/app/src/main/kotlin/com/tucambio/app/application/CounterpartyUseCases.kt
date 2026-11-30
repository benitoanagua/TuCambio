package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import kotlinx.coroutines.flow.Flow

/**
 * Contrapartes comerciales (ADR-007): catálogo de sucursales, casas y
 * socios. Solo la administración las gestiona; los saldos se derivan de los
 * movimientos en `CajaUseCases.counterpartySummary` y nunca se editan.
 */
class CounterpartyUseCases(
    private val counterparties: CounterpartyRepository,
    private val audit: AuditRepository,
) {

    fun observeCounterparties(): Flow<List<Counterparty>> =
        counterparties.observeCounterparties()
    suspend fun list() = counterparties.counterparties()
    suspend fun get(id: String) = counterparties.counterparty(id)

    suspend fun upsert(
        actor: UserProfile,
        counterparty: Counterparty,
    ): Counterparty {
        actor.require(Capability.ADMINISTRAR)
        require(counterparty.name.isNotBlank()) { "La contraparte requiere nombre" }
        if (counterparty.parentId != null) {
            val parent = counterparties.counterparty(counterparty.parentId)
            require(parent != null && parent.active) {
                "La contraparte padre no existe o está inactiva"
            }
            // Solo CASA/SOCIO cuelgan de una SUCURSAL; SUCURSAL no tiene padre
            // de contraparte (cuelga de la organización).
            require(counterparty.kind != CounterpartyKind.SUCURSAL) {
                "Una sucursal no puede tener contraparte padre"
            }
        }
        counterparties.upsertCounterparty(counterparty)
        audit.audit("Counterparty", counterparty.id, "COUNTERPARTY_SAVED", actor,
            "${counterparty.kind.name} ${counterparty.name} active=${counterparty.active}")
        return counterparty
    }

    suspend fun setActive(actor: UserProfile, id: String, active: Boolean): Counterparty {
        actor.require(Capability.ADMINISTRAR)
        val current = counterparties.counterparty(id) ?: error("Contraparte inexistente")
        val updated = current.copy(active = active)
        counterparties.upsertCounterparty(updated)
        audit.audit("Counterparty", id,
            if (active) "COUNTERPARTY_ACTIVATED" else "COUNTERPARTY_DEACTIVATED", actor)
        return updated
    }
}
