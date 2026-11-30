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
    private val noteUC: OperationNoteUseCases,
    private val outbox: OutboxRecorder? = null,
    private val txRunner: suspend (suspend () -> Unit) -> Unit = { it() },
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
            recordSettlementCommands(actor, existing, movement, includePayment = batchId == null)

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
        recordSettlementCommands(actor, payout, movement, includePayment = batchId == null)
        audit.audit("Operation", operationId, "PAYOUT_REGISTERED", actor,
            "amount=${amount.toPlainString()} ${amount.currencyCode} ref=${reference ?: "-"}")
        audit.audit("Payout", payout.id, "PAYOUT_CREATED", actor, "op=$operationId")
        notifications.notify("Pago registrado",
            "${op.id}: pago de ${amount.toPlainString()} ${amount.currencyCode}", "Operation", operationId)
        noteUC.systemNote(operationId,
            "Pago de liquidación registrado: ${amount.toPlainString()} ${amount.currencyCode} " +
                "ref=${reference?.takeIf { it.isNotBlank() } ?: "-"} inst=${institution?.takeIf { it.isNotBlank() } ?: "-"}")
        return payout
    }

    /**
     * ADR-023: encola los comandos remotos del pago — el movimiento de
     * destino (create + associate) y el registro del pago — en la misma
     * transacción que los cambios locales. El servidor valida el pago
     * contra el movimiento declarado; las dependencias garantizan el orden.
     */
    private suspend fun recordSettlementCommands(
        actor: UserProfile,
        payout: PayoutRecord,
        movement: Movement,
        includePayment: Boolean = true,
    ) {
        txRunner {
            outbox?.record(actor, SyncPayloads.createMovement(movement))
            outbox?.record(actor, SyncPayloads.associateMovement(movement, MovementOperationRole.DESTINO))
            // En un lote el pago remoto es el comando único
            // pay-settlement-batch (ADR-024): no se encola pay-settlement
            // por ítem o el servidor rechazaría el segundo por duplicado.
            if (includePayment) {
                outbox?.record(actor, SyncPayloads.paySettlement(payout, movement))
            }
        }
    }

    /**
     * Sugerencia de lote según la preferencia del actor (D09/ADR-010):
     * - POR_DEPOSITO (defecto): solo la operación indicada.
     * - DIARIA: todas las operaciones EN_LIQUIDACION del mismo dueño, del
     *   mismo día civil local, misma moneda destino y mismo destino de pago.
     * La sugerencia es una conveniencia editable; nunca cambia montos.
     */
    suspend fun suggestBatchFor(
        actor: UserProfile,
        operationId: String,
        now: Long = System.currentTimeMillis(),
    ): List<Operation> {
        val anchor = operations.operation(operationId) ?: error("Operación inexistente")
        if (actor.payoutPreference != PayoutPreference.DIARIA) return listOf(anchor)
        val dayStart = now - (now % 86_400_000L)
        val dayEnd = dayStart + 86_400_000L
        return operations.operationsByStatus(setOf(OperationStatus.EN_LIQUIDACION))
            .filter {
                it.ownerId == anchor.ownerId &&
                    it.targetCurrencyCode == anchor.targetCurrencyCode &&
                    it.destinationId == anchor.destinationId &&
                    it.createdAt in dayStart until dayEnd
            }
            .sortedBy { it.createdAt }
    }

    // ── Lotes ─────────────────────────────────────────────────────────

    suspend fun createBatch(
        actor: UserProfile,
        operationIds: List<String>,
        note: String?,
    ): SettlementBatch {
        actor.require(Capability.LIQUIDAR)
        require(operationIds.isNotEmpty()) { "El lote requiere operaciones" }
        require(operationIds.distinct().size == operationIds.size) {
            "El lote no puede contener operaciones duplicadas"
        }
        val selectedOperations = operationIds.map { id ->
            operations.operation(id) ?: error("Operación inexistente: $id")
        }
        require(selectedOperations.all { it.status == OperationStatus.EN_LIQUIDACION }) {
            "Todas las operaciones del lote deben estar EN_LIQUIDACION"
        }
        val currencyCode = selectedOperations.first().targetCurrencyCode
        require(selectedOperations.all { it.targetCurrencyCode == currencyCode }) {
            "Todas las operaciones del lote deben compartir moneda de destino"
        }
        val destinationId = selectedOperations.first().destinationId
            ?: error("Todas las operaciones deben tener un destino de liquidación")
        require(selectedOperations.all { it.destinationId == destinationId }) {
            "Todas las operaciones del lote deben compartir destino de liquidación"
        }
        require(selectedOperations.all {
            it.finalTargetAmount != null && it.finalTargetAmount.currencyCode == currencyCode
        }) { "Todas las operaciones deben tener un monto final en la moneda de destino" }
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
     * Procesa el lote con UN pago externo único (PR-08): el operador
     * captura institución, referencia, fecha e importe total; el importe
     * debe igualar exactamente la suma de los `finalTargetAmount` de las
     * operaciones. Por cada operación se registra su PayoutRecord y el
     * movimiento de destino DECLARADO (misma referencia externa), de modo
     * que `confirmReceipt` sigue exigiendo el destino CONFIRMADO.
     *
     * Idempotente: las claves por ítem derivan de `payment.idempotencyKey`;
     * un reintento tras interrupción reutiliza los pagos ya registrados y
     * solo procesa los ítems pendientes. Los errores son por ítem.
     */
    suspend fun processBatch(
        actor: UserProfile,
        batchId: String,
        payment: BatchPayment,
    ): SettlementBatch {
        actor.require(Capability.LIQUIDAR)
        require(payment.paidAt <= System.currentTimeMillis() + 60_000) {
            "La fecha de pago no puede ser futura"
        }
        val batch = settlements.batch(batchId) ?: error("Lote inexistente")

        if (batch.status == SettlementBatchStatus.COMPLETADO ||
            batch.status == SettlementBatchStatus.COMPLETADO_CON_ERRORES) {
            // Reintento idempotente: si todos los ítems ya están liquidados,
            // el lote está hecho; si no, el pago no cubrió todo y se rechaza.
            val items = settlements.itemsForBatch(batchId)
            require(items.all { it.status == SettlementBatchItemStatus.LIQUIDADA }) {
                "El lote ya fue procesado; revisa los ítems con error antes de reintentar"
            }
            return batch
        }
        require(batch.status == SettlementBatchStatus.CREADO ||
            batch.status == SettlementBatchStatus.PROCESANDO) {
            "El lote no admite procesamiento en estado ${batch.status.label}"
        }

        val items = settlements.itemsForBatch(batchId).associateBy { it.operationId }
        val ops = batch.operationIds.map { id ->
            operations.operation(id) ?: error("Operación inexistente: $id")
        }
        val pending = ops.filter { items[it.id]?.status != SettlementBatchItemStatus.LIQUIDADA }
        require(pending.isNotEmpty()) { "El lote no tiene ítems pendientes" }

        // Total del pago externo = suma exacta de los montos finales pendientes.
        val expectedTotal = pending.map { op ->
            op.finalTargetAmount
                ?: error("La operación ${op.id} no tiene monto final calculado")
        }.reduce { acc, m -> acc + m }
        // compareTo: la igualdad monetaria no depende de la escala tecleada.
        require(payment.amount.currencyCode == expectedTotal.currencyCode &&
            payment.amount.compareTo(expectedTotal) == 0) {
            "El pago ${payment.amount.toPlainString()} ${payment.amount.currencyCode} " +
                "no coincide con el total del lote ${expectedTotal.toPlainString()} " +
                "${expectedTotal.currencyCode}"
        }

        settlements.upsertBatch(batch.copy(status = SettlementBatchStatus.PROCESANDO))
        var errors = 0
        val now = System.currentTimeMillis()
        val paidItems = mutableListOf<Pair<PayoutRecord, Operation>>()
        for (op in pending) {
            val item = items.getValue(op.id)
            try {
                val payout = registerPayout(
                    actor = actor,
                    operationId = op.id,
                    amount = op.finalTargetAmount!!,
                    paidAt = payment.paidAt,
                    reference = payment.reference,
                    institution = payment.institution,
                    idempotencyKey = "${payment.idempotencyKey}:${op.id}",
                    batchId = batch.id,
                )
                // registerPayout deja la operación con destinationMovementId;
                // el comando de lote lo necesita para las dependencias.
                paidItems += payout to (operations.operation(op.id) ?: op)
                settlements.upsertItem(item.copy(
                    status = SettlementBatchItemStatus.LIQUIDADA,
                    error = null, processedAt = now,
                ))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                errors++
                settlements.upsertItem(item.copy(
                    status = SettlementBatchItemStatus.ERROR,
                    error = e.message?.take(300), processedAt = now,
                ))
            }
        }

        // ADR-024: un único comando remoto pay-settlement-batch por el
        // pago externo del lote, con los ítems liquidados en local. Los
        // ítems con error no viajan (su pago individual sí puede
        // encolarse luego de forma individual si se corrige).
        if (paidItems.isNotEmpty()) {
            SyncPayloads.paySettlementBatch(
                batch, paidItems.map { it.first }, paidItems.map { it.second },
            )?.let { command -> txRunner { outbox?.record(actor, command) } }
        }

        val finalItems = settlements.itemsForBatch(batchId)
        val hasErrors = finalItems.any {
            it.status == SettlementBatchItemStatus.ERROR ||
                it.status == SettlementBatchItemStatus.PENDIENTE
        }
        val done = batch.copy(
            status = if (hasErrors) SettlementBatchStatus.COMPLETADO_CON_ERRORES
                else SettlementBatchStatus.COMPLETADO,
            processedAt = now,
        )
        settlements.upsertBatch(done)
        audit.audit("SettlementBatch", batch.id, "BATCH_PROCESSED", actor,
            "payment=${payment.amount.toPlainString()} ${payment.amount.currencyCode} " +
                "ref=${payment.reference} items=${finalItems.size} errors=$errors")
        notifications.notify(
            if (hasErrors) "Lote completado con errores" else "Lote completado",
            "${batch.id}: ${finalItems.count { it.status == SettlementBatchItemStatus.LIQUIDADA }} " +
                "pagos de ${payment.amount.toPlainString()} ${payment.amount.currencyCode}",
            "SettlementBatch", batch.id)
        return done
    }

}
