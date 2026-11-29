package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow

/**
 * Liquidaciones individuales y por lote.
 *
 * "Ejecutar" una liquidación en TuCambio NO mueve dinero: registra el pago
 * externo declarado (PayoutRecord) y el movimiento de destino (EGRESO en la
 * moneda destino). El socio confirma la recepción para finalizar (spec §32).
 *
 * Lotes: cada ítem se procesa de forma independiente; un error no afecta a
 * los demás y los reintentos son idempotentes por clave.
 */
class SettlementUseCases(
    private val settlements: SettlementRepository,
    private val operations: OperationRepository,
    private val movements: MovementRepository,
    private val destinations: DestinationRepository,
    private val audit: AuditRepository,
    private val notifications: NotificationRepository,
    private val operationUseCases: OperationUseCases,
) {

    fun observeBatches(): Flow<List<SettlementBatch>> = settlements.observeBatches()
    suspend fun batches() = settlements.batches()
    suspend fun batch(id: String) = settlements.batch(id)
    suspend fun itemsForBatch(batchId: String) = settlements.itemsForBatch(batchId)
    suspend fun payouts() = settlements.payouts()
    suspend fun payoutsForOperation(operationId: String) = settlements.payoutsForOperation(operationId)

    /**
     * Registra el pago de destino de una operación EN_LIQUIDACION.
     * Crea el PayoutRecord y el Movimiento DESTINO (EGRESO) en estado
     * DECLARADO para verificación. Idempotente por `idempotencyKey`.
     */
    suspend fun registerPayout(
        actor: UserProfile,
        operationId: String,
        amount: Money,
        paidAt: Long,
        reference: String?,
        institution: String?,
        idempotencyKey: String,
        batchId: String? = null,
    ): PayoutRecord {
        actor.require(Capability.LIQUIDAR)
        require(idempotencyKey.isNotBlank()) { "Se requiere clave de idempotencia" }
        require(!institution.isNullOrBlank()) { "La institución del pago es obligatoria" }
        require(!reference.isNullOrBlank()) { "La referencia del pago es obligatoria" }

        settlements.findPayoutByIdempotencyKey(idempotencyKey)?.let { existing ->
            require(
                existing.operationId == operationId &&
                    existing.amount == amount &&
                    existing.paidAt == paidAt &&
                    existing.reference == reference?.takeIf { it.isNotBlank() } &&
                    existing.institution == institution?.takeIf { it.isNotBlank() } &&
                    existing.registeredBy == actor.id &&
                    existing.batchId == batchId
            ) {
                "La clave de idempotencia ya fue utilizada con otro contenido"
            }

            // Recupera efectos secundarios si el proceso cayó después de guardar el payout.
            val op = operations.operation(operationId) ?: error("Operación inexistente")
            val movementKey = "payout-$idempotencyKey"
            val persistedMovement = movements.findByIdempotencyKey(movementKey)
            val movement = persistedMovement ?: Movement(
                id = Ids.newId("mov"),
                currencyCode = existing.amount.currencyCode,
                amount = existing.amount,
                direction = MovementDirection.EGRESO,
                effectiveAt = existing.paidAt,
                institution = existing.institution ?: op.destinationSnapshot?.let {
                    Destination.parseSnapshot(it)["institution"]
                },
                reference = existing.reference,
                accountLabel = null,
                operationId = operationId,
                operationRole = MovementOperationRole.DESTINO,
                status = MovementStatus.DECLARADO,
                verifiedAt = null,
                verifiedBy = null,
                notes = "Pago de liquidación ${existing.id}",
                createdBy = existing.registeredBy,
                createdAt = existing.registeredAt,
                idempotencyKey = movementKey,
                kind = MovementKind.EXTERNO,
            )
            if (persistedMovement == null) movements.upsertMovement(movement)
            require(
                movement.operationId == operationId &&
                    movement.operationRole == MovementOperationRole.DESTINO &&
                    movement.amount == existing.amount &&
                    movement.idempotencyKey == movementKey
            ) { "El movimiento asociado a la clave de idempotencia no coincide con el pago" }
            require(op.destinationMovementId == null || op.destinationMovementId == movement.id) {
                "La operación ya referencia otro movimiento de destino"
            }
            if (op.destinationMovementId != movement.id) {
                operations.upsertOperation(op.copy(
                    destinationMovementId = movement.id,
                    updatedAt = System.currentTimeMillis(),
                ))
            }

            val operationEvents = audit.eventsFor("Operation", operationId)
            if (operationEvents.none { it.action == "PAYOUT_REGISTERED" }) {
                audit.audit("Operation", operationId, "PAYOUT_REGISTERED", actor,
                    "amount=${existing.amount.toPlainString()} ${existing.amount.currencyCode} ref=${existing.reference ?: "-"}")
            }
            val payoutEvents = audit.eventsFor("Payout", existing.id)
            if (payoutEvents.none { it.action == "PAYOUT_CREATED" }) {
                audit.audit("Payout", existing.id, "PAYOUT_CREATED", actor, "op=$operationId")
            }
            return existing
        }

        val op = operations.operation(operationId) ?: error("Operación inexistente")
        require(op.status == OperationStatus.EN_LIQUIDACION) {
            "La operación debe estar en liquidación (estado actual: ${op.status.label})"
        }
        val expected = op.finalTargetAmount
            ?: error("La operación no tiene monto final calculado")
        require(amount == expected) {
            "El pago ${amount.toPlainString()} ${amount.currencyCode} no coincide con el monto final ${expected.toPlainString()} ${expected.currencyCode}"
        }
        require(amount.currencyCode == op.targetCurrencyCode) {
            "La moneda del pago debe ser ${op.targetCurrencyCode}"
        }
        require(paidAt <= System.currentTimeMillis() + 60_000) { "La fecha de pago no puede ser futura" }

        val payout = PayoutRecord(
            id = Ids.newId("pay"),
            operationId = operationId,
            destinationId = op.destinationId,
            amount = amount,
            paidAt = paidAt,
            reference = reference?.takeIf { it.isNotBlank() },
            institution = institution?.takeIf { it.isNotBlank() },
            registeredBy = actor.id,
            registeredAt = System.currentTimeMillis(),
            idempotencyKey = idempotencyKey,
            batchId = batchId,
        )
        settlements.upsertPayout(payout)

        // Movimiento de destino: hecho externo EGRESO en moneda destino.
        val movement = Movement(
            id = Ids.newId("mov"),
            currencyCode = amount.currencyCode,
            amount = amount,
            direction = MovementDirection.EGRESO,
            effectiveAt = paidAt,
            institution = institution?.takeIf { it.isNotBlank() } ?: op.destinationSnapshot?.let {
                Destination.parseSnapshot(it)["institution"]
            },
            reference = reference?.takeIf { it.isNotBlank() },
            accountLabel = null,
            operationId = operationId,
            operationRole = MovementOperationRole.DESTINO,
            status = MovementStatus.DECLARADO,
            verifiedAt = null,
            verifiedBy = null,
            notes = "Pago de liquidación ${payout.id}",
            createdBy = actor.id,
            createdAt = System.currentTimeMillis(),
            idempotencyKey = "payout-$idempotencyKey",
            kind = MovementKind.EXTERNO,
        )
        movements.upsertMovement(movement)
        operations.upsertOperation(
            op.copy(destinationMovementId = movement.id, updatedAt = System.currentTimeMillis())
        )
        audit.audit("Operation", operationId, "PAYOUT_REGISTERED", actor,
            "amount=${amount.toPlainString()} ${amount.currencyCode} ref=${reference ?: "-"}")
        audit.audit("Payout", payout.id, "PAYOUT_CREATED", actor, "op=$operationId")
        notifications.notify("Pago registrado",
            "${op.id}: pago de ${amount.toPlainString()} ${amount.currencyCode}", "Operation", operationId)
        return payout
    }

    // ── Lotes ─────────────────────────────────────────────────────────

    suspend fun createBatch(
        actor: UserProfile,
        operationIds: List<String>,
        note: String?,
    ): SettlementBatch {
        actor.require(Capability.LIQUIDAR)
        require(operationIds.isNotEmpty()) { "El lote requiere operaciones" }
        val batch = SettlementBatch(
            id = Ids.newId("batch"),
            operationIds = operationIds.distinct(),
            status = SettlementBatchStatus.CREADO,
            createdBy = actor.id,
            createdAt = System.currentTimeMillis(),
            processedAt = null,
            note = note?.takeIf { it.isNotBlank() },
        )
        settlements.upsertBatch(batch)
        for (opId in batch.operationIds) {
            settlements.upsertItem(
                SettlementBatchItem(
                    batchId = batch.id, operationId = opId,
                    status = SettlementBatchItemStatus.PENDIENTE, error = null,
                    processedAt = null, idempotencyKey = "${batch.id}-$opId",
                )
            )
        }
        audit.audit("SettlementBatch", batch.id, "BATCH_CREATED", actor,
            "ops=${batch.operationIds.size}")
        return batch
    }

    /**
     * Procesa un lote: para cada operación EN_LIQUIDACION registra el pago
     * por el monto final. Errores parciales quedan en el ítem; el lote
     * termina COMPLETADO o COMPLETADO_CON_ERRORES. Reintentar es seguro:
     * los ítems ya liquidados se omiten por idempotencia.
     */
    suspend fun processBatch(actor: UserProfile, batchId: String): SettlementBatch {
        actor.require(Capability.LIQUIDAR)
        val batch = settlements.batch(batchId) ?: error("Lote inexistente")
        require(batch.status == SettlementBatchStatus.CREADO ||
            batch.status == SettlementBatchStatus.PROCESANDO ||
            batch.status == SettlementBatchStatus.COMPLETADO_CON_ERRORES) {
            "El lote no puede procesarse desde ${batch.status.label}"
        }
        if (batch.status != SettlementBatchStatus.PROCESANDO) {
            settlements.upsertBatch(batch.copy(status = SettlementBatchStatus.PROCESANDO))
        }

        // Completa ítems que pudieran faltar si el proceso murió durante la creación del lote.
        val persistedItems = settlements.itemsForBatch(batchId)
        val persistedOperationIds = persistedItems.mapTo(mutableSetOf()) { it.operationId }
        batch.operationIds.filterNot { it in persistedOperationIds }.forEach { operationId ->
            settlements.upsertItem(
                SettlementBatchItem(
                    batchId = batch.id,
                    operationId = operationId,
                    status = SettlementBatchItemStatus.PENDIENTE,
                    error = null,
                    processedAt = null,
                    idempotencyKey = "${batch.id}-$operationId",
                )
            )
        }

        var errors = 0
        for (item in settlements.itemsForBatch(batchId)) {
            if (item.status == SettlementBatchItemStatus.LIQUIDADA ||
                item.status == SettlementBatchItemStatus.OMITIDA) continue
            try {
                val op = operations.operation(item.operationId)
                    ?: throw IllegalStateException("Operación inexistente")
                if (op.status != OperationStatus.EN_LIQUIDACION) {
                    throw IllegalStateException("Estado ${op.status.label} no permite pago")
                }
                val amount = op.finalTargetAmount
                    ?: throw IllegalStateException("Sin monto final calculado")
                val previousPayout = settlements.findPayoutByIdempotencyKey(item.idempotencyKey)
                registerPayout(
                    actor = actor,
                    operationId = op.id,
                    amount = amount,
                    paidAt = previousPayout?.paidAt ?: System.currentTimeMillis(),
                    reference = if (previousPayout != null) previousPayout.reference
                    else "LOTE-${batch.id.take(8)}",
                    institution = if (previousPayout != null) previousPayout.institution
                    else op.destinationSnapshot?.let { Destination.parseSnapshot(it)["institution"] },
                    idempotencyKey = item.idempotencyKey,
                    batchId = batch.id,
                )
                settlements.upsertItem(
                    item.copy(status = SettlementBatchItemStatus.LIQUIDADA,
                        processedAt = System.currentTimeMillis())
                )
            } catch (cancelled: CancellationException) {
                // La cancelación deja el lote en PROCESANDO para poder reanudarlo después.
                throw cancelled
            } catch (e: Exception) {
                errors++
                settlements.upsertItem(
                    item.copy(status = SettlementBatchItemStatus.ERROR,
                        error = e.message, processedAt = System.currentTimeMillis())
                )
            }
        }

        val finalStatus = if (errors == 0) SettlementBatchStatus.COMPLETADO
        else SettlementBatchStatus.COMPLETADO_CON_ERRORES
        val done = batch.copy(status = finalStatus, processedAt = System.currentTimeMillis())
        settlements.upsertBatch(done)
        audit.audit("SettlementBatch", batchId, "BATCH_PROCESSED", actor,
            "status=${finalStatus.name} errors=$errors")
        return done
    }
}
