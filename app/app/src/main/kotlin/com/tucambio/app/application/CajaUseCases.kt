package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Caja: saldos derivados del libro de movimientos CONFIRMADOS (nunca un
 * número editable), ajustes contables trazables y cierres de caja.
 *
 * Regla: no se puede modificar un saldo sin registrar el movimiento
 * correspondiente — los ajustes crean un Movement kind=AJUSTE CONFIRMADO.
 */
class CajaUseCases(
    private val movements: MovementRepository,
    private val caja: CajaRepository,
    private val catalog: CatalogRepository,
    private val audit: AuditRepository,
    private val notifications: NotificationRepository,
) {

    fun observeClosings(): Flow<List<CajaClosing>> = caja.observeClosings()
    suspend fun closings() = caja.closings()
    suspend fun balances() = movements.balancesByCurrency()
    suspend fun movements() = movements.movements()

    /**
     * Ajuste contable: registra un movimiento AJUSTE ya CONFIRMADO con
     * motivo obligatorio. INGRESO aumenta el saldo, EGRESO lo disminuye.
     */
    suspend fun registerAdjustment(
        actor: UserProfile,
        currencyCode: String,
        amount: Money,
        direction: MovementDirection,
        reason: String,
        idempotencyKey: String? = null,
    ): Movement {
        actor.require(Capability.ADMINISTRAR)
        require(reason.isNotBlank()) { "El ajuste requiere motivo" }
        require(amount.isPositive()) { "El monto debe ser positivo" }
        require(amount.currencyCode == Currency.codeOf(currencyCode)) { "Moneda inconsistente" }

        idempotencyKey?.let { movements.findByIdempotencyKey(it)?.let { m -> return m } }

        val movement = Movement(
            id = Ids.newId("mov"),
            currencyCode = amount.currencyCode,
            amount = amount,
            direction = direction,
            effectiveAt = System.currentTimeMillis(),
            institution = "Ajuste contable",
            reference = null,
            accountLabel = null,
            operationId = null,
            operationRole = null,
            status = MovementStatus.CONFIRMADO,
            verifiedAt = System.currentTimeMillis(),
            verifiedBy = actor.id,
            notes = "AJUSTE: $reason",
            createdBy = actor.id,
            createdAt = System.currentTimeMillis(),
            idempotencyKey = idempotencyKey,
            kind = MovementKind.AJUSTE,
        )
        movements.upsertMovement(movement)
        audit.audit("Movement", movement.id, "BALANCE_ADJUSTMENT", actor,
            "${direction.label} ${amount.toPlainString()} ${amount.currencyCode} — $reason")
        notifications.notify("Ajuste registrado",
            "${direction.label} ${amount.toPlainString()} ${amount.currencyCode}: $reason")
        return movement
    }

    /** Cierre de caja: congela los saldos actuales por moneda. */
    suspend fun closeCaja(actor: UserProfile, note: String?): CajaClosing {
        actor.require(Capability.ADMINISTRAR)
        val balances = movements.balancesByCurrency()
        // Formato "CODE=amount;CODE=amount" — legible y sin dependencias.
        val snapshot = balances.entries.joinToString(";") { (code, value) ->
            "$code=${value.setScale(8, RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString()}"
        }
        val closing = CajaClosing(
            id = Ids.newId("caja"),
            closedBy = actor.id,
            closedAt = System.currentTimeMillis(),
            balancesSnapshot = snapshot,
            note = note?.takeIf { it.isNotBlank() },
        )
        caja.upsertClosing(closing)
        audit.audit("CajaClosing", closing.id, "CAJA_CLOSED", actor,
            "balances=${balances.keys.joinToString()}")
        return closing
    }

    /** Reporte de movimientos filtrado (para historial/reportes). */
    suspend fun reportMovements(
        currencyCode: String?,
        operationId: String?,
        onlyConfirmed: Boolean,
    ): List<Movement> = movements.movements().filter { m ->
        (currencyCode == null || m.currencyCode == currencyCode) &&
            (operationId == null || m.operationId == operationId) &&
            (!onlyConfirmed || m.status == MovementStatus.CONFIRMADO)
    }.sortedByDescending { it.effectiveAt }
}
