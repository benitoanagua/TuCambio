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

    /**
     * Límite de crédito por contraparte y moneda (ADR-038): `null` elimina
     * el límite. La exposición se mide como saldo "en contra"
     * (confirmedOut − confirmedIn) y la alerta es una incidencia, nunca
     * un bloqueo del movimiento.
     */
    suspend fun creditLimits(): List<CounterpartyCreditLimit> =
        counterparties.creditLimits()

    suspend fun setCreditLimit(
        actor: UserProfile,
        counterpartyId: String,
        currencyCode: String,
        limit: Money?,
    ) {
        actor.require(Capability.ADMINISTRAR)
        val cp = counterparties.counterparty(counterpartyId) ?: error("Contraparte inexistente")
        require(cp.active) { "La contraparte está inactiva" }
        val code = Currency.codeOf(currencyCode)
        if (limit == null) {
            counterparties.deleteCreditLimit(counterpartyId, code)
            audit.audit("Counterparty", counterpartyId, "CREDIT_LIMIT_REMOVED", actor, code)
            return
        }
        require(limit.isPositive()) { "El límite debe ser positivo" }
        require(limit.currencyCode == code) { "La moneda del límite no coincide" }
        counterparties.upsertCreditLimit(CounterpartyCreditLimit(
            counterpartyId = counterpartyId,
            currencyCode = code,
            limitAmount = limit.amount,
            updatedBy = actor.id,
            updatedAt = System.currentTimeMillis(),
        ))
        audit.audit("Counterparty", counterpartyId, "CREDIT_LIMIT_SET", actor,
            "$code=${limit.toPlainString()}")
    }
}
