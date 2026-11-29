package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import com.tucambio.app.domain.service.ExchangeCalculator
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal

/**
 * Casos de uso del ciclo de vida de la Operación.
 *
 * Reglas clave:
 * - Crear una operación NO confirma que entró dinero.
 * - La tasa se aplica cuando el movimiento de ORIGEN queda CONFIRMADO,
 *   usando su instante efectivo (spec §17). Sin tasa → incidencia, nunca
 *   se inventa una (INV12).
 * - Las diferencias de monto generan INCIDENCIA; el monto no se ajusta
 *   silenciosamente (spec §23, P01/P02 pendientes).
 * - Las transiciones son las del modelo simplificado (spec §29).
 */
class OperationUseCases(
    private val operations: OperationRepository,
    private val movements: MovementRepository,
    private val rates: RateRepository,
    private val catalog: CatalogRepository,
    private val destinations: DestinationRepository,
    private val settlements: SettlementRepository,
    private val incidences: IncidenceRepository,
    private val audit: AuditRepository,
    private val notifications: NotificationRepository,
) {

    fun observeOperations(): Flow<List<Operation>> = operations.observeOperations()
    fun observeOperation(id: String): Flow<Operation?> = operations.observeOperation(id)

    suspend fun operation(id: String): Operation? = operations.operation(id)

    // ── Creación ──────────────────────────────────────────────────────

    suspend fun createOperation(
        actor: UserProfile,
        type: CommercialType,
        pairId: String,
        sourceCurrencyCode: String,
        targetCurrencyCode: String,
        requestedAmount: Money,
    ): Operation {
        actor.require(Capability.OPERAR)
        require(requestedAmount.isPositive()) { "El monto debe ser positivo" }

        val pair = catalog.pair(pairId) ?: error("Par inexistente: $pairId")
        require(pair.enabled) { "El par ${pair.canonicalKey} está deshabilitado" }
        require(pair.contains(sourceCurrencyCode) && pair.contains(targetCurrencyCode)) {
            "Las monedas deben pertenecer al par ${pair.canonicalKey}"
        }
        require(sourceCurrencyCode != targetCurrencyCode) { "Origen y destino deben diferir" }

        // Convención: COMPRA = base→quote, VENTA = quote→base.
        val expectedSource = when (type) {
            CommercialType.COMPRA -> pair.baseCurrencyCode
            CommercialType.VENTA -> pair.quoteCurrencyCode
        }
        require(sourceCurrencyCode == expectedSource) {
            "Para tipo ${type.label} la moneda origen debe ser $expectedSource en este par"
        }

        val cfg = catalog.pairConfiguration(pairId)
        val directionEnabled = when (type) {
            CommercialType.COMPRA -> cfg?.buyEnabled != false
            CommercialType.VENTA -> cfg?.sellEnabled != false
        }
        require(directionEnabled) { "La dirección ${type.label} está deshabilitada para este par" }

        for (code in listOf(sourceCurrencyCode, targetCurrencyCode)) {
            val c = catalog.currency(code) ?: error("Moneda inexistente: $code")
            require(c.enabled) { "La moneda ${c.code} está deshabilitada" }
        }

        cfg?.minOperationAmount?.let {
            require(requestedAmount >= it) {
                "El monto es menor al mínimo configurado (${it.toPlainString()} ${it.currencyCode})"
            }
        }
        cfg?.maxOperationAmount?.let {
            require(requestedAmount <= it) {
                "El monto supera el máximo configurado (${it.toPlainString()} ${it.currencyCode})"
            }
        }

        // Estimación con la tasa abierta actual (no vinculante, spec §20).
        val appSettings = catalog.settings()
        val rounding = appSettings.rounding()
        val targetDecimals = catalog.currency(targetCurrencyCode)?.decimalPlaces ?: 2
        val openRate = rates.rateAt(pairId, System.currentTimeMillis())
        val estimate = openRate?.let {
            ExchangeCalculator.convert(requestedAmount, pair, it, targetDecimals, rounding)
        }

        val now = System.currentTimeMillis()
        val op = Operation(
            id = Ids.newId("op"),
            type = type,
            pairId = pairId,
            sourceCurrencyCode = sourceCurrencyCode,
            targetCurrencyCode = targetCurrencyCode,
            requestedAmount = requestedAmount,
            estimatedTargetAmount = estimate,
            estimateRateId = openRate?.id,
            appliedRateId = null,
            appliedRateValue = null,
            appliedRateAt = null,
            sourceMovementId = null,
            destinationMovementId = null,
            destinationId = null,
            destinationSnapshot = null,
            finalTargetAmount = null,
            status = OperationStatus.BORRADOR,
            ownerId = actor.id,
            createdBy = actor.id,
            createdAt = now,
            updatedAt = now,
            expiresAt = now + appSettings.operationExpirationHours * 3_600_000L,
            cancelReason = null,
            rejectReason = null,
        )
        operations.upsertOperation(op)
        audit.audit("Operation", op.id, "OPERATION_CREATED", actor,
            "${type.label} ${requestedAmount.toPlainString()} ${sourceCurrencyCode}→$targetCurrencyCode")
        notifications.notify("Operación creada",
            "${op.id}: ${type.label} ${requestedAmount.toPlainString()} $sourceCurrencyCode → $targetCurrencyCode",
            "Operation", op.id)
        return op
    }

    // ── Transiciones ──────────────────────────────────────────────────

    private suspend fun transition(
        op: Operation,
        target: OperationStatus,
        actor: UserProfile,
        capability: Capability,
        action: String,
        detail: String? = null,
        mutate: (Operation) -> Operation = { it },
    ): Operation {
        actor.require(capability)
        require(op.canTransitionTo(target)) {
            "Transición inválida: ${op.status.label} → ${target.label}"
        }
        val updated = mutate(op.copy(status = target, updatedAt = System.currentTimeMillis()))
        operations.upsertOperation(updated)
        audit.audit("Operation", op.id, action, actor, detail ?: "${op.status.label} → ${target.label}")
        notifications.notify("Operación ${target.label.lowercase()}",
            "${op.id}: ${op.status.label} → ${target.label}", "Operation", op.id)
        return updated
    }

    /** BORRADOR → PENDIENTE. */
    suspend fun submit(actor: UserProfile, operationId: String): Operation {
        val op = operations.operation(operationId) ?: error("Operación inexistente")
        return transition(op, OperationStatus.PENDIENTE, actor, Capability.OPERAR, "OPERATION_SUBMITTED")
    }

    suspend fun cancel(actor: UserProfile, operationId: String, reason: String): Operation {
        val op = operations.operation(operationId) ?: error("Operación inexistente")
        require(reason.isNotBlank()) { "La cancelación requiere motivo" }
        return transition(op, OperationStatus.CANCELADA, actor, Capability.OPERAR,
            "OPERATION_CANCELLED", reason) { it.copy(cancelReason = reason) }
    }

    /** EN_VERIFICACION → PENDIENTE_LIQUIDACION (aprueba el verificador). */
    suspend fun approveForLiquidation(actor: UserProfile, operationId: String): Operation {
        val op = operations.operation(operationId) ?: error("Operación inexistente")
        require(op.appliedRateId != null) {
            "No se puede liquidar sin tasa aplicada al movimiento de origen verificado"
        }
        return transition(op, OperationStatus.PENDIENTE_LIQUIDACION, actor,
            Capability.VERIFICAR, "OPERATION_APPROVED")
    }

    /** EN_VERIFICACION → RECHAZADA (requiere motivo). */
    suspend fun reject(actor: UserProfile, operationId: String, reason: String): Operation {
        val op = operations.operation(operationId) ?: error("Operación inexistente")
        require(reason.isNotBlank()) { "El rechazo requiere motivo" }
        return transition(op, OperationStatus.RECHAZADA, actor, Capability.VERIFICAR,
            "OPERATION_REJECTED", reason) { it.copy(rejectReason = reason) }
    }

    // ── Efectos de la verificación de movimientos ─────────────────────

    /**
     * Invocado cuando un movimiento queda CONFIRMADO.
     * ORIGEN en operación PENDIENTE: resuelve tasa por instante efectivo,
     * calcula monto final, registra diferencias como incidencia y pasa a
     * EN_VERIFICACION. Sin tasa → incidencia SIN_TASA_APLICABLE (INV12).
     */
    suspend fun onSourceMovementConfirmed(movement: Movement) {
        val operationId = movement.operationId ?: return
        if (movement.operationRole != MovementOperationRole.ORIGEN) return
        val op = operations.operation(operationId) ?: return
        if (op.status != OperationStatus.PENDIENTE && op.status != OperationStatus.EN_VERIFICACION) return

        val pair = catalog.pair(op.pairId) ?: return
        val pairConfiguration = catalog.pairConfiguration(op.pairId)
        if (pairConfiguration?.isWithinDepositWindow(movement.effectiveAt) == false) {
            incidences.upsertIncidence(
                Incidence(
                    id = Ids.newId("inc"),
                    type = IncidenceType.FUERA_VENTANA_DEPOSITO,
                    entityType = "Operation", entityId = op.id,
                    description = "El depósito ocurrió fuera de la ventana configurada para ${pair.canonicalKey}",
                    status = IncidenceStatus.ABIERTA, resolution = null,
                    createdBy = "system", createdAt = System.currentTimeMillis(),
                    resolvedBy = null, resolvedAt = null,
                )
            )
            audit.audit("Operation", op.id, "DEPOSIT_OUTSIDE_WINDOW", systemActor(),
                "effectiveAt=${movement.effectiveAt}")
            notifications.notify("Depósito fuera de ventana",
                "${op.id}: el movimiento fue confirmado, pero no se aplicó tasa", "Operation", op.id)
            return
        }
        val rate = rates.rateAt(op.pairId, movement.effectiveAt)
        if (rate == null) {
            incidences.upsertIncidence(
                Incidence(
                    id = Ids.newId("inc"), type = IncidenceType.SIN_TASA_APLICABLE,
                    entityType = "Operation", entityId = op.id,
                    description = "No existe tasa aplicable para ${pair.canonicalKey} en el instante efectivo del movimiento",
                    status = IncidenceStatus.ABIERTA, resolution = null,
                    createdBy = "system", createdAt = System.currentTimeMillis(),
                    resolvedBy = null, resolvedAt = null,
                )
            )
            audit.audit("Operation", op.id, "RATE_MISSING", systemActor(),
                "instant=${movement.effectiveAt}")
            return
        }

        val rounding = catalog.settings().rounding()
        val targetDecimals = catalog.currency(op.targetCurrencyCode)?.decimalPlaces ?: 2
        val finalAmount = ExchangeCalculator.convert(
            movement.amount, pair, rate, targetDecimals, rounding
        )
        val appliedRateValue = if (op.type == CommercialType.COMPRA) rate.buy else rate.sell

        if (movement.amount != op.requestedAmount) {
            val diff = movement.amount.amount.subtract(op.requestedAmount.amount)
            incidences.upsertIncidence(
                Incidence(
                    id = Ids.newId("inc"),
                    type = if (diff < BigDecimal.ZERO) IncidenceType.DIFERENCIA_MONTO_MENOR
                    else IncidenceType.DIFERENCIA_MONTO_MAYOR,
                    entityType = "Operation", entityId = op.id,
                    description = "Monto verificado ${movement.amount.toPlainString()} ${movement.amount.currencyCode} difiere del solicitado ${op.requestedAmount.toPlainString()} ${op.requestedAmount.currencyCode}",
                    status = IncidenceStatus.ABIERTA, resolution = null,
                    createdBy = "system", createdAt = System.currentTimeMillis(),
                    resolvedBy = null, resolvedAt = null,
                )
            )
        }

        val movingToReview = op.status == OperationStatus.PENDIENTE
        val updated = op.copy(
            status = if (movingToReview) OperationStatus.EN_VERIFICACION else op.status,
            appliedRateId = rate.id,
            appliedRateValue = appliedRateValue,
            appliedRateAt = movement.effectiveAt,
            sourceMovementId = movement.id,
            finalTargetAmount = finalAmount,
            updatedAt = System.currentTimeMillis(),
        )
        operations.upsertOperation(updated)
        audit.audit("Operation", op.id, "RATE_APPLIED", systemActor(),
            "rate=${rate.id} value=$appliedRateValue final=${finalAmount.toPlainString()} ${finalAmount.currencyCode}")
        if (movingToReview) {
            notifications.notify("Operación en verificación",
                "${op.id}: origen verificado, tasa aplicada", "Operation", op.id)
        }
    }

    // ── Liquidación ───────────────────────────────────────────────────

    /** PENDIENTE_LIQUIDACION → EN_LIQUIDACION: congela snapshot del destino. */
    suspend fun requestLiquidation(
        actor: UserProfile,
        operationId: String,
        destinationId: String,
    ): Operation {
        actor.require(Capability.LIQUIDAR)
        val op = operations.operation(operationId) ?: error("Operación inexistente")
        val destination = destinations.destination(destinationId) ?: error("Destino inexistente")
        require(destination.isUsableAt(System.currentTimeMillis())) { "El destino no está vigente" }
        require(destination.currencyCode == op.targetCurrencyCode) {
            "El destino ${destination.label} no soporta ${op.targetCurrencyCode}"
        }
        return transition(op, OperationStatus.EN_LIQUIDACION, actor, Capability.LIQUIDAR,
            "LIQUIDATION_REQUESTED") {
            it.copy(destinationId = destination.id, destinationSnapshot = destination.snapshot())
        }
    }

    /** Owner confirma recepción → FINALIZADA. Requiere un payout registrado. */
    suspend fun confirmReceipt(actor: UserProfile, operationId: String): Operation {
        val op = operations.operation(operationId) ?: error("Operación inexistente")
        require(op.ownerId == actor.id || actor.can(Capability.ADMINISTRAR)) {
            "Solo el titular de la operación puede confirmar la recepción"
        }
        require(op.status == OperationStatus.EN_LIQUIDACION) {
            "La operación debe estar en liquidación"
        }
        val payouts = settlements.payoutsForOperation(operationId)
        require(payouts.size == 1) {
            "La operación debe tener exactamente un pago de destino registrado"
        }
        val payout = payouts.single()
        require(!payout.institution.isNullOrBlank() && !payout.reference.isNullOrBlank()) {
            "El pago debe incluir institución y referencia"
        }
        val destinationMovementId = op.destinationMovementId
            ?: error("No hay movimiento de destino asociado al pago")
        val destinationMovement = movements.movement(destinationMovementId)
            ?: error("El movimiento de destino asociado no existe")
        require(
            destinationMovement.operationId == operationId &&
                destinationMovement.operationRole == MovementOperationRole.DESTINO &&
                destinationMovement.direction == MovementDirection.EGRESO
        ) { "El movimiento asociado no corresponde al destino de esta operación" }
        require(destinationMovement.status == MovementStatus.CONFIRMADO) {
            "El movimiento de destino debe estar CONFIRMADO antes de finalizar"
        }
        require(
            destinationMovement.amount == payout.amount &&
                payout.amount == op.finalTargetAmount &&
                payout.amount.currencyCode == op.targetCurrencyCode
        ) { "El importe confirmado del destino no coincide con el pago de la operación" }
        return transition(op, OperationStatus.FINALIZADA, actor, Capability.OPERAR,
            "OPERATION_FINALIZED")
    }

    private fun systemActor() = UserProfile("system", "Sistema", Role.OPERACIONES)
}
