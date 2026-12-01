package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import com.tucambio.app.domain.service.AvailabilityEvaluator
import com.tucambio.app.domain.service.ExchangeCalculator
import java.math.BigDecimal
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneOffset
import kotlinx.coroutines.flow.Flow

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
    private val noteUC: OperationNoteUseCases,
    private val organizations: OrganizationRepository,
    private val evidences: EvidenceRepository,
    private val outbox: OutboxRecorder? = null,
    private val txRunner: suspend (suspend () -> Unit) -> Unit = { it() },
) {

    fun observeOperations(): Flow<List<Operation>> = operations.observeOperations()
    fun observeOperation(id: String): Flow<Operation?> = operations.observeOperation(id)

    suspend fun operation(id: String): Operation? = operations.operation(id)

    /**
     * Disponibilidad por dimensión para una operación candidata (G-MON-04).
     * No bloquea: devuelve las razones visibles para que la UI avise.
     */
    suspend fun checkAvailability(
        type: CommercialType,
        pairId: String,
        sourceCurrencyCode: String,
        targetCurrencyCode: String,
        requestedAmount: Money?,
        now: Long = System.currentTimeMillis(),
        actorId: String? = null,
    ): List<AvailabilityEvaluator.Issue> {
        val pair = catalog.pair(pairId)
        return AvailabilityEvaluator.evaluate(
            AvailabilityEvaluator.Input(
                type = type,
                sourceCurrency = catalog.currency(sourceCurrencyCode),
                targetCurrency = catalog.currency(targetCurrencyCode),
                pair = pair,
                pairConfiguration = pairId.let { catalog.pairConfiguration(it) },
                rate = pairId.let { rates.rateAt(it, now) },
                hasCompatibleDestination = destinations
                    .usableDestinationsFor(targetCurrencyCode, now)
                    .any {
                        it.direction == DestinationDirection.PAGO &&
                            (it.ownerId == null || it.ownerId == actorId)
                    },
                requestedAmount = requestedAmount,
                now = now,
            )
        )
    }

    // ── Creación ──────────────────────────────────────────────────────

    suspend fun createOperation(
        actor: UserProfile,
        type: CommercialType,
        pairId: String,
        sourceCurrencyCode: String,
        targetCurrencyCode: String,
        requestedAmount: Money,
        idempotencyKey: String? = null,
    ): Operation {
        actor.require(Capability.OPERAR)
        require(requestedAmount.isPositive()) { "El monto debe ser positivo" }

        // Idempotencia de creación (G-OPS-03): misma clave + mismo contenido
        // devuelve la operación existente; contenido distinto se rechaza.
        idempotencyKey?.takeIf { it.isNotBlank() }?.let { key ->
            operations.findByIdempotencyKey(key)?.let { existing ->
                require(
                    existing.type == type &&
                        existing.pairId == pairId &&
                        existing.sourceCurrencyCode == sourceCurrencyCode &&
                        existing.targetCurrencyCode == targetCurrencyCode &&
                        existing.requestedAmount == requestedAmount &&
                        existing.ownerId == actor.id
                ) {
                    "La clave de idempotencia ya fue utilizada con otro contenido"
                }
                return existing
            }
        }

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
        // D04/ADR-013: TTL por organización (override local) → ajuste global
        // → defecto 24 h. La organización activa es preferencia local.
        val activeOrgId = organizations.activeOrganizationId(actor.id)
        val ttlHours = activeOrgId?.let { organizations.operationTtlHours(it) }
            ?: appSettings.operationExpirationHours ?: DEFAULT_OPERATION_TTL_HOURS
        val rounding = appSettings.rounding()
        val targetDecimals = catalog.currency(targetCurrencyCode)?.decimalPlaces ?: 2
        val openRate = rates.rateAt(pairId, System.currentTimeMillis())
        val estimate = openRate?.let {
            ExchangeCalculator.convert(requestedAmount, pair, it, targetDecimals, rounding)
        }

        val now = System.currentTimeMillis()
        // Canal de depósito de la casa compatible con la moneda origen
        // (G-CTA-02): se congela snapshot al crear para que el cliente sepa
        // dónde depositar aunque el canal rote después.
        val depositChannel = destinations
            .usableDestinationsFor(sourceCurrencyCode, now)
            .filter {
                it.direction == DestinationDirection.DEPOSITO && it.ownerId == null
            }
            .sortedWith(compareByDescending<Destination> { it.isDefault }.thenBy { it.label })
            .firstOrNull()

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
            expiresAt = now + ttlHours * 3_600_000L,
            cancelReason = null,
            rejectReason = null,
            idempotencyKey = idempotencyKey?.takeIf { it.isNotBlank() },
            depositDestinationId = depositChannel?.id,
            depositDestinationSnapshot = depositChannel?.snapshot(),
        )
        try {
            txRunner {
                operations.upsertOperation(op)
                outbox?.record(actor, SyncPayloads.createOperation(op))
            }
        } catch (e: android.database.sqlite.SQLiteConstraintException) {
            // Carrera improbable: otro hilo insertó la misma clave entre la
            // comprobación y el alta. Se devuelve la operación ganadora.
            idempotencyKey?.let { key ->
                operations.findByIdempotencyKey(key)?.let { return it }
            }
            throw e
        }
        audit.audit("Operation", op.id, "OPERATION_CREATED", actor,
            "${type.label} ${requestedAmount.toPlainString()} ${sourceCurrencyCode}→$targetCurrencyCode")
        notifications.notify("Operación creada",
            "${op.id}: ${type.label} ${requestedAmount.toPlainString()} $sourceCurrencyCode → $targetCurrencyCode",
            "Operation", op.id)
        return op
    }

    /**
     * Edición de datos declarados de la operación en BORRADOR (G-OPS-04/PR-12).
     * Solo el monto solicitado; el resto del contexto (par, tipo, monedas) es
     * inmutable tras la creación. Recalcula la estimación con la tasa abierta.
     * Rechazada en cualquier otro estado y auditada.
     */
    suspend fun updateDraft(
        actor: UserProfile,
        operationId: String,
        requestedAmount: Money? = null,
        expectedVersion: Int? = null,
    ): Operation {
        actor.require(Capability.OPERAR)
        val op = operations.operation(operationId) ?: error("Operación inexistente")
        require(op.status == OperationStatus.BORRADOR) {
            "Solo se puede editar una operación en borrador (${op.status.label})"
        }
        requireExpectedVersion(op, expectedVersion)
        requireOwnership(actor, op)
        if (requestedAmount == null) return op
        require(requestedAmount.isPositive()) { "El monto debe ser positivo" }
        require(requestedAmount.currencyCode == op.sourceCurrencyCode) {
            "El monto debe estar expresado en ${op.sourceCurrencyCode}"
        }

        val cfg = catalog.pairConfiguration(op.pairId)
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

        val appSettings = catalog.settings()
        val rounding = appSettings.rounding()
        val targetDecimals = catalog.currency(op.targetCurrencyCode)?.decimalPlaces ?: 2
        val estimate = rates.rateAt(op.pairId, System.currentTimeMillis())?.let {
            ExchangeCalculator.convert(
                requestedAmount, catalog.pair(op.pairId)!!, it, targetDecimals, rounding,
            )
        }

        val updated = op.copy(
            requestedAmount = requestedAmount,
            estimatedTargetAmount = estimate,
            updatedAt = System.currentTimeMillis(),
        )
        txRunner {
            // ADR-022: si el create-operation ya está encolado, el payload
            // debe reflejar la edición; si ya pudo llegar al servidor la
            // edición se rechaza (el servidor es la autoridad).
            // ADR-027: excepción acotada — si el create-operation está SENT
            // pero la operación remota sigue siendo borrador (PENDING, sin
            // movimientos ni tasa), la edición viaja como comando
            // update-operation-draft con expected_version; si el servidor
            // ya la hizo avanzar, el comando es rechazado y queda FAILED.
            if (outbox?.replacePayloadIfUnsent(SyncPayloads.createOperation(updated)) ==
                PayloadEditResult.LOCKED
            ) {
                val recorder = outbox
                if (recorder?.entryStatus("sync-op-${op.id}") == OutboxStatus.SENT) {
                    val ctx = recorder.draftEditContext(op.id)
                    recorder.record(actor, SyncPayloads.updateOperationDraft(
                        updated, ctx.seq, ctx.expectedVersion, ctx.previousKey))
                } else {
                    throw IllegalStateException(
                        "La operación ya fue enviada al servidor: " +
                            "el servidor es la autoridad sobre este hecho"
                    )
                }
            }
            operations.upsertOperation(updated)
        }
        audit.audit("Operation", op.id, "OPERATION_DRAFT_UPDATED", actor,
            "amount=${requestedAmount.toPlainString()} ${requestedAmount.currencyCode}")
        return operations.operation(op.id) ?: updated
    }

    // ── Transiciones ──────────────────────────────────────────────────

    private suspend fun transition(
        op: Operation,
        target: OperationStatus,
        actor: UserProfile,
        capability: Capability,
        action: String,
        detail: String? = null,
        expectedVersion: Int? = null,
        mutate: (Operation) -> Operation = { it },
    ): Operation {
        actor.require(capability)
        requireExpectedVersion(op, expectedVersion)
        requireOwnership(actor, op)
        require(op.canTransitionTo(target)) {
            "Transición inválida: ${op.status.label} → ${target.label}"
        }
        val updated = mutate(op.copy(status = target, updatedAt = System.currentTimeMillis()))
        operations.upsertOperation(updated)
        audit.audit("Operation", op.id, action, actor, detail ?: "${op.status.label} → ${target.label}")
        notifications.notify("Operación ${target.label.lowercase()}",
            "${op.id}: ${op.status.label} → ${target.label}", "Operation", op.id)
        // Devuelve el estado persistido (la versión optimista la incrementa el repositorio).
        return operations.operation(op.id) ?: updated
    }

    /**
     * Un SOCIO solo puede operar sobre sus propias operaciones (G-OPS-01).
     * Los roles de gestión (OPERACIONES/TASAS/ADMIN) operan sobre cualquiera.
     */
    private fun requireOwnership(actor: UserProfile, op: Operation) {
        actor.requireOperationOwnership(op)
    }

    /** Rechaza escrituras sobre un contexto obsoleto (expected_version). */
    private fun requireExpectedVersion(op: Operation, expectedVersion: Int?) {
        if (expectedVersion != null) {
            require(op.version == expectedVersion) {
                "La operación cambió desde que se cargó (versión ${op.version}); recarga e inténtalo de nuevo"
            }
        }
    }

    /** BORRADOR → PENDIENTE. */
    suspend fun submit(actor: UserProfile, operationId: String, expectedVersion: Int? = null): Operation {
        val op = operations.operation(operationId) ?: error("Operación inexistente")
        return transition(op, OperationStatus.PENDIENTE, actor, Capability.OPERAR,
            "OPERATION_SUBMITTED", expectedVersion = expectedVersion)
    }

    suspend fun cancel(
        actor: UserProfile, operationId: String, reason: String, expectedVersion: Int? = null,
    ): Operation {
        val op = operations.operation(operationId) ?: error("Operación inexistente")
        require(reason.isNotBlank()) { "La cancelación requiere motivo" }
        val cancelled = transition(op, OperationStatus.CANCELADA, actor, Capability.OPERAR,
            "OPERATION_CANCELLED", reason, expectedVersion) { it.copy(cancelReason = reason) }
        noteUC.systemNote(operationId,
            "Operación cancelada por ${actor.displayName}: $reason")
        return cancelled
    }

    /** EN_VERIFICACION → PENDIENTE_LIQUIDACION (aprueba el verificador). */
    suspend fun approveForLiquidation(
        actor: UserProfile, operationId: String, expectedVersion: Int? = null,
    ): Operation {
        val op = operations.operation(operationId) ?: error("Operación inexistente")
        require(op.appliedRateId != null) {
            "No se puede liquidar sin tasa aplicada al movimiento de origen verificado"
        }
        val approved = transition(op, OperationStatus.PENDIENTE_LIQUIDACION, actor,
            Capability.VERIFICAR, "OPERATION_APPROVED", expectedVersion = expectedVersion)
        noteUC.systemNote(operationId,
            "Operación aprobada para liquidación por ${actor.displayName}")
        return approved
    }

    /**
     * Reapertura administrativa (D06/ADR-015): solo ADMIN, con motivo,
     * únicamente desde RECHAZADA/CANCELADA y solo si el movimiento de
     * origen NO está CONFIRMADO. La operación vuelve a PENDIENTE con
     * expiresAt recalculado; el motivo queda auditado y en notas.
     */
    suspend fun reopen(
        actor: UserProfile,
        operationId: String,
        reason: String,
        expectedVersion: Int? = null,
    ): Operation {
        actor.require(Capability.ADMINISTRAR)
        require(reason.isNotBlank()) { "La reapertura requiere motivo" }
        val op = operations.operation(operationId) ?: error("Operación inexistente")
        requireExpectedVersion(op, expectedVersion)
        require(op.status == OperationStatus.RECHAZADA || op.status == OperationStatus.CANCELADA) {
            "Solo se puede reabrir una operación rechazada o cancelada (${op.status.label})"
        }
        val sourceConfirmed = movements.movementsForOperation(op.id).any {
            it.operationRole == MovementOperationRole.ORIGEN &&
                it.status == MovementStatus.CONFIRMADO
        }
        require(!sourceConfirmed) {
            "No se puede reabrir: el movimiento de origen ya está confirmado"
        }
        val appSettings = catalog.settings()
        val activeOrgId = organizations.activeOrganizationId(op.ownerId)
        val ttlHours = activeOrgId?.let { organizations.operationTtlHours(it) }
            ?: appSettings.operationExpirationHours ?: DEFAULT_OPERATION_TTL_HOURS
        val now = System.currentTimeMillis()
        val updated = op.copy(
            status = OperationStatus.PENDIENTE,
            cancelReason = null,
            rejectReason = null,
            expiresAt = now + ttlHours * 3_600_000L,
            updatedAt = now,
        )
        operations.upsertOperation(updated)
        audit.audit("Operation", op.id, "OPERATION_REOPENED", actor,
            "from=${op.status.name} reason=$reason")
        noteUC.systemNote(op.id, "Operación reabierta por ${actor.displayName}: $reason")
        notifications.notify("Operación reabierta",
            "${op.id}: ${op.status.label} → Pendiente", "Operation", op.id)
        return operations.operation(op.id) ?: updated
    }

    /** EN_VERIFICACION → RECHAZADA (requiere motivo). */
    suspend fun reject(
        actor: UserProfile, operationId: String, reason: String, expectedVersion: Int? = null,
    ): Operation {
        val op = operations.operation(operationId) ?: error("Operación inexistente")
        require(reason.isNotBlank()) { "El rechazo requiere motivo" }
        val rejected = transition(op, OperationStatus.RECHAZADA, actor, Capability.VERIFICAR,
            "OPERATION_REJECTED", reason, expectedVersion) { it.copy(rejectReason = reason) }
        noteUC.systemNote(operationId, "Operación rechazada: $reason")
        return rejected
    }

    // ── Efectos de la verificación de movimientos ─────────────────────

    /**
     * Invocado cuando un movimiento queda CONFIRMADO.
     * ORIGEN en operación PENDIENTE: el depósito debe coincidir exactamente
     * en monto y moneda con lo solicitado (política de paridad adoptada de
     * Tu-Pago-App, registrada en el ADR de paridad de políticas); si difiere
     * se registra incidencia y la operación NO avanza hasta que VERIFICAR la
     * resuelva con [acceptAmountDifference]. Con coincidencia exacta se
     * resuelve la tasa por instante efectivo; sin tasa → incidencia
     * SIN_TASA_APLICABLE (INV12).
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

        // Política de paridad: el depósito debe coincidir exactamente en
        // monto y moneda. Money.equals compara por valor y moneda, así que
        // una moneda distinta también cuenta como diferencia.
        if (movement.amount != op.requestedAmount) {
            val incType = if (
                movement.amount.currencyCode == op.requestedAmount.currencyCode &&
                movement.amount.amount < op.requestedAmount.amount
            ) IncidenceType.DIFERENCIA_MONTO_MENOR else IncidenceType.DIFERENCIA_MONTO_MAYOR
            val inc = Incidence(
                id = Ids.newId("inc"),
                type = incType,
                entityType = "Operation", entityId = op.id,
                description = "Monto verificado ${movement.amount.toPlainString()} ${movement.amount.currencyCode} difiere del solicitado ${op.requestedAmount.toPlainString()} ${op.requestedAmount.currencyCode}; la operación queda en espera hasta resolver la incidencia",
                status = IncidenceStatus.ABIERTA, resolution = null,
                createdBy = "system", createdAt = System.currentTimeMillis(),
                resolvedBy = null, resolvedAt = null,
            )
            incidences.upsertIncidence(inc)
            audit.audit("Operation", op.id, "INCIDENCE_RAISED", systemActor(),
                "type=${incType.name} inc=${inc.id}")
            notifications.notify("Diferencia de monto",
                "${op.id}: el depósito no coincide con lo solicitado; resolver la incidencia", "Operation", op.id)
            return
        }

        applyRateAndAdvance(op, movement, pair)
    }

    /**
     * Resuelve una diferencia de monto aceptando el monto real verificado
     * (VERIFICAR, con motivo). La incidencia abierta de diferencia queda
     * RESUELTA y la operación aplica la tasa al monto verificado, pasando a
     * EN_VERIFICACION. Si la operación fue rechazada entretanto, falla.
     */
    suspend fun acceptAmountDifference(
        actor: UserProfile,
        operationId: String,
        reason: String,
    ): Operation {
        actor.require(Capability.VERIFICAR)
        require(reason.isNotBlank()) { "El motivo de aceptación es obligatorio" }
        val op = operations.operation(operationId) ?: error("Operación inexistente")
        require(op.status == OperationStatus.PENDIENTE) {
            "Solo se puede aceptar la diferencia de una operación pendiente"
        }
        val open = incidences.openIncidencesFor("Operation", op.id)
            .firstOrNull {
                it.type == IncidenceType.DIFERENCIA_MONTO_MENOR ||
                    it.type == IncidenceType.DIFERENCIA_MONTO_MAYOR
            }
            ?: error("La operación no tiene una diferencia de monto abierta")
        val movement = movements.movementsForOperation(op.id)
            .firstOrNull {
                it.operationRole == MovementOperationRole.ORIGEN &&
                    it.status == MovementStatus.CONFIRMADO
            }
            ?: error("No hay movimiento origen confirmado para la operación")

        val now = System.currentTimeMillis()
        incidences.upsertIncidence(
            open.copy(
                status = IncidenceStatus.RESUELTA,
                resolution = reason,
                resolvedBy = actor.id,
                resolvedAt = now,
            )
        )
        audit.audit("Operation", op.id, "INCIDENCE_RESOLVED", actor,
            "inc=${open.id} resolution=$reason")
        audit.audit("Operation", op.id, "AMOUNT_DIFFERENCE_ACCEPTED", actor,
            "verified=${movement.amount.toPlainString()} ${movement.amount.currencyCode}")

        applyRateAndAdvance(op, movement, catalog.pair(op.pairId) ?: error("Par inexistente: ${op.pairId}"))
        return operations.operation(op.id) ?: op
    }

    /**
     * Resuelve la tasa vigente en el instante efectivo del movimiento y
     * aplica el cálculo final. Sin tasa → incidencia SIN_TASA_APLICABLE.
     */
    private suspend fun applyRateAndAdvance(
        op: Operation,
        movement: Movement,
        pair: CurrencyPair,
    ) {
        // P19: depósito durante suspensión del canal → incidencia, no se
        // aplica tasa ni se avanza la operación.
        if (!pair.enabled) {
            incidences.upsertIncidence(
                Incidence(
                    id = Ids.newId("inc"), type = IncidenceType.CANAL_NO_DISPONIBLE,
                    entityType = "Operation", entityId = op.id,
                    description = "El par ${pair.canonicalKey} está suspendido; el depósito no puede liquidarse hasta reactivarlo",
                    status = IncidenceStatus.ABIERTA, resolution = null,
                    createdBy = "system", createdAt = System.currentTimeMillis(),
                    resolvedBy = null, resolvedAt = null,
                )
            )
            audit.audit("Operation", op.id, "CHANNEL_SUSPENDED", systemActor(),
                "pair=${pair.canonicalKey}")
            notifications.notify("Canal suspendido",
                "${op.id}: el par ${pair.canonicalKey} está suspendido", "Operation", op.id)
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
            notifications.notify("Sin tasa aplicable",
                "${op.id}: no hay tasa para el instante del depósito", "Operation", op.id)
            return
        }

        val rounding = catalog.settings().rounding()
        val targetDecimals = catalog.currency(op.targetCurrencyCode)?.decimalPlaces ?: 2
        val finalAmount = ExchangeCalculator.convert(
            movement.amount, pair, rate, targetDecimals, rounding
        )
        val appliedRateValue = if (op.type == CommercialType.COMPRA) rate.buy else rate.sell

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
            noteUC.systemNote(op.id,
                "Origen verificado: tasa ${rate.id} aplicada; monto final " +
                    "${finalAmount.toPlainString()} ${finalAmount.currencyCode}")
        }
        checkMonthlyChannelLimit(op, movement)
    }

    /**
     * ADR-044: capacidad mensual del canal de depósito. Al aplicarse la
     * tasa se acumulan los movimientos ORIGEN confirmados del mismo canal,
     * moneda y mes (UTC del instante efectivo); superar `monthlyLimit`
     * genera una incidencia informativa — nunca bloquea el hecho.
     */
    private suspend fun checkMonthlyChannelLimit(op: Operation, movement: Movement) {
        val destId = op.depositDestinationId ?: return
        val dest = destinations.destination(destId) ?: return
        val limit = dest.monthlyLimit ?: return
        if (limit.currencyCode != movement.amount.currencyCode) return

        val month = YearMonth.from(
            Instant.ofEpochMilli(movement.effectiveAt).atZone(ZoneOffset.UTC)
        )
        val monthStart = month.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val monthEnd = month.plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC)
            .toInstant().toEpochMilli()
        val monthKey = month.toString()

        var total = BigDecimal.ZERO
        for (m in movements.movements()) {
            if (m.status != MovementStatus.CONFIRMADO ||
                m.operationRole != MovementOperationRole.ORIGEN ||
                m.currencyCode != movement.amount.currencyCode ||
                m.effectiveAt < monthStart || m.effectiveAt >= monthEnd
            ) continue
            val owner = m.operationId?.let { operations.operation(it) } ?: continue
            if (owner.depositDestinationId == destId) total += m.amount.amount
        }
        if (total <= limit.amount) return

        val alreadyOpen = incidences.openIncidencesFor("Destination", destId).any {
            it.type == IncidenceType.LIMITE_MENSUAL_CANAL && it.description.startsWith(monthKey)
        }
        if (alreadyOpen) return

        val inc = Incidence(
            id = Ids.newId("inc"), type = IncidenceType.LIMITE_MENSUAL_CANAL,
            entityType = "Destination", entityId = destId,
            description = "$monthKey: el acumulado ${total.toPlainString()} " +
                "${movement.amount.currencyCode} supera el límite mensual " +
                "${limit.toPlainString()} de ${dest.label}",
            status = IncidenceStatus.ABIERTA, resolution = null,
            createdBy = "system", createdAt = System.currentTimeMillis(),
            resolvedBy = null, resolvedAt = null,
        )
        incidences.upsertIncidence(inc)
        audit.audit("Destination", destId, "INCIDENCE_RAISED", systemActor(),
            "type=${inc.type.name} inc=${inc.id} op=${op.id}")
        notifications.notify("Límite mensual de canal excedido",
            "${dest.label}: acumulado $monthKey por encima del límite", "Destination", destId)
    }

    // ── Liquidación ───────────────────────────────────────────────────

    /**
     * El titular (o gestión) confirma o cambia el destino de pago mientras la
     * operación está PENDIENTE_LIQUIDACION (G-LIQ-03). El destino debe ser de
     * pago, vigente, de la moneda destino y del propietario o de la casa.
     * El cambio queda auditado y el snapshot se actualiza.
     */
    suspend fun confirmPayoutDestination(
        actor: UserProfile,
        operationId: String,
        destinationId: String,
        expectedVersion: Int? = null,
    ): Operation {
        val op = operations.operation(operationId) ?: error("Operación inexistente")
        require(op.status == OperationStatus.PENDIENTE_LIQUIDACION) {
            "El destino de pago solo puede confirmarse en pendiente de liquidación"
        }
        requireExpectedVersion(op, expectedVersion)
        requireOwnership(actor, op)
        val destination = usablePayoutDestination(destinationId, op)
        val previous = op.destinationId
        val destinationChanged = previous != destination.id
        val updated = op.copy(
            destinationId = destination.id,
            destinationSnapshot = destination.snapshot(),
            // D08/ADR-009: cambiar de destino invalida la autorización de
            // terceros previa; exige nueva declaración + aprobación.
            thirdPartyDestinationId = if (destinationChanged) null else op.thirdPartyDestinationId,
            thirdPartyDeclaredBy = if (destinationChanged) null else op.thirdPartyDeclaredBy,
            thirdPartyDeclaredAt = if (destinationChanged) null else op.thirdPartyDeclaredAt,
            thirdPartyDeclaredReason = if (destinationChanged) null else op.thirdPartyDeclaredReason,
            thirdPartyApprovedBy = if (destinationChanged) null else op.thirdPartyApprovedBy,
            thirdPartyApprovedAt = if (destinationChanged) null else op.thirdPartyApprovedAt,
            thirdPartyRejectionReason = if (destinationChanged) null else op.thirdPartyRejectionReason,
            updatedAt = System.currentTimeMillis(),
        )
        operations.upsertOperation(updated)
        audit.audit("Operation", op.id,
            if (previous == null) "PAYOUT_DESTINATION_CONFIRMED" else "PAYOUT_DESTINATION_CHANGED",
            actor, "dest=${destination.id} prev=${previous ?: "-"}")
        noteUC.systemNote(operationId,
            "Destino de pago ${if (previous == null) "confirmado" else "cambiado"}: " +
                "${destination.label} (${destination.institution})")
        return operations.operation(op.id) ?: updated
    }

    private suspend fun usablePayoutDestination(destinationId: String, op: Operation): Destination {
        val destination = destinations.destination(destinationId) ?: error("Destino inexistente")
        require(destination.direction == DestinationDirection.PAGO) {
            "El canal ${destination.label} no es un destino de pago"
        }
        require(destination.isUsableAt(System.currentTimeMillis())) { "El destino no está vigente" }
        require(destination.currencyCode == op.targetCurrencyCode) {
            "El destino ${destination.label} no soporta ${op.targetCurrencyCode}"
        }
        require(destination.ownerId == null || destination.ownerId == op.ownerId) {
            "El destino ${destination.label} pertenece a otro cliente"
        }
        return destination
    }

    /**
     * D08/ADR-009: un destino marcado como cuenta de terceros solo es usable
     * si la operación tiene autorización vigente para ESE destino
     * (declaración del titular + aprobación de VERIFICAR, sin rechazo).
     */
    private fun requireThirdPartyAuthorized(op: Operation, destinationId: String) {
        require(
            op.thirdPartyDestinationId == destinationId &&
                op.thirdPartyDeclaredBy != null &&
                op.thirdPartyApprovedBy != null &&
                op.thirdPartyRejectionReason == null
        ) {
            "El destino es una cuenta de terceros: requiere declaración del " +
                "titular y aprobación de operaciones para esta operación"
        }
    }

    /**
     * El titular declara que el destino de pago elegido es una cuenta de
     * terceros (D08). Solo el dueño de la operación; requiere que el destino
     * esté marcado `thirdParty` y ya seleccionado para la operación.
     */
    suspend fun declareThirdPartyDestination(
        actor: UserProfile,
        operationId: String,
        reason: String,
        expectedVersion: Int? = null,
    ): Operation {
        actor.require(Capability.OPERAR)
        require(reason.isNotBlank()) { "La declaración de cuenta de terceros requiere motivo" }
        val op = operations.operation(operationId) ?: error("Operación inexistente")
        requireExpectedVersion(op, expectedVersion)
        requireOwnership(actor, op)
        require(op.status == OperationStatus.PENDIENTE_LIQUIDACION ||
            op.status == OperationStatus.EN_LIQUIDACION) {
            "La declaración de terceros solo aplica en liquidación"
        }
        val destinationId = op.destinationId
            ?: error("Primero confirma el destino de pago de la operación")
        val destination = destinations.destination(destinationId)
            ?: error("Destino inexistente")
        require(destination.thirdParty) {
            "El destino ${destination.label} no está marcado como cuenta de terceros"
        }
        val now = System.currentTimeMillis()
        val updated = op.copy(
            thirdPartyDestinationId = destinationId,
            thirdPartyDeclaredBy = actor.id,
            thirdPartyDeclaredAt = now,
            thirdPartyDeclaredReason = reason.trim(),
            thirdPartyApprovedBy = null,
            thirdPartyApprovedAt = null,
            thirdPartyRejectionReason = null,
            updatedAt = now,
        )
        operations.upsertOperation(updated)
        audit.audit("Operation", op.id, "THIRD_PARTY_DECLARED", actor,
            "dest=$destinationId reason=${reason.trim()}")
        noteUC.systemNote(op.id,
            "Declaración de cuenta de terceros para ${destination.label}: ${reason.trim()}")
        return operations.operation(op.id) ?: updated
    }

    /**
     * OPERACIONES/ADMIN aprueba o rechaza la declaración de cuenta de
     * terceros (D08). La aprobación queda auditada; el rechazo exige motivo
     * y deja la autorización inservible hasta una nueva declaración.
     */
    suspend fun reviewThirdPartyDestination(
        actor: UserProfile,
        operationId: String,
        approve: Boolean,
        rejectionReason: String? = null,
        expectedVersion: Int? = null,
    ): Operation {
        actor.require(Capability.VERIFICAR)
        val op = operations.operation(operationId) ?: error("Operación inexistente")
        requireExpectedVersion(op, expectedVersion)
        require(op.thirdPartyDeclaredBy != null && op.thirdPartyDestinationId != null) {
            "La operación no tiene una declaración de cuenta de terceros pendiente"
        }
        require(op.thirdPartyApprovedBy == null && op.thirdPartyRejectionReason == null) {
            "La declaración ya fue revisada"
        }
        if (!approve) {
            require(!rejectionReason.isNullOrBlank()) {
                "El rechazo de cuenta de terceros requiere motivo"
            }
        }
        val now = System.currentTimeMillis()
        val updated = op.copy(
            thirdPartyApprovedBy = if (approve) actor.id else null,
            thirdPartyApprovedAt = if (approve) now else null,
            thirdPartyRejectionReason = if (approve) null else rejectionReason!!.trim(),
            updatedAt = now,
        )
        operations.upsertOperation(updated)
        audit.audit("Operation", op.id,
            if (approve) "THIRD_PARTY_APPROVED" else "THIRD_PARTY_REJECTED", actor,
            "dest=${op.thirdPartyDestinationId} ${rejectionReason?.trim() ?: ""}")
        noteUC.systemNote(op.id,
            if (approve) "Cuenta de terceros aprobada por ${actor.displayName}"
            else "Cuenta de terceros rechazada por ${actor.displayName}: ${rejectionReason!!.trim()}")
        return operations.operation(op.id) ?: updated
    }

    /**
     * PENDIENTE_LIQUIDACION → EN_LIQUIDACION: congela snapshot del destino.
     * Si el titular ya confirmó un destino (confirmPayoutDestination), se usa
     * ese; si no, se exige `destinationId` y se valida igual.
     */
    suspend fun requestLiquidation(
        actor: UserProfile,
        operationId: String,
        destinationId: String? = null,
        expectedVersion: Int? = null,
    ): Operation {
        actor.require(Capability.LIQUIDAR)
        val op = operations.operation(operationId) ?: error("Operación inexistente")
        val confirmedId = op.destinationId
        val destination = if (confirmedId != null) {
            usablePayoutDestination(confirmedId, op)
        } else {
            val id = destinationId ?: error("Debe indicarse un destino de pago")
            usablePayoutDestination(id, op)
        }
        // D08/ADR-009: entrar en liquidación con una cuenta de terceros
        // exige autorización vigente (declaración + aprobación).
        if (destination.thirdParty) {
            requireThirdPartyAuthorized(op, destination.id)
        }
        val destinationChanged = confirmedId != null && confirmedId != destination.id
        val updated = transition(op, OperationStatus.EN_LIQUIDACION, actor, Capability.LIQUIDAR,
            "LIQUIDATION_REQUESTED", expectedVersion = expectedVersion) {
            it.copy(
                destinationId = destination.id,
                destinationSnapshot = destination.snapshot(),
                // D08/ADR-009: destino distinto invalida la autorización previa.
                thirdPartyDestinationId = if (destinationChanged) null else it.thirdPartyDestinationId,
                thirdPartyDeclaredBy = if (destinationChanged) null else it.thirdPartyDeclaredBy,
                thirdPartyDeclaredAt = if (destinationChanged) null else it.thirdPartyDeclaredAt,
                thirdPartyDeclaredReason = if (destinationChanged) null else it.thirdPartyDeclaredReason,
                thirdPartyApprovedBy = if (destinationChanged) null else it.thirdPartyApprovedBy,
                thirdPartyApprovedAt = if (destinationChanged) null else it.thirdPartyApprovedAt,
                thirdPartyRejectionReason = if (destinationChanged) null else it.thirdPartyRejectionReason,
            )
        }
        noteUC.systemNote(operationId,
            "Liquidación solicitada con destino ${destination.label} (${destination.institution})")
        return updated
    }

    /** Owner confirma recepción → FINALIZADA. Requiere un payout registrado. */
    suspend fun confirmReceipt(
        actor: UserProfile, operationId: String, expectedVersion: Int? = null,
    ): Operation {
        val op = operations.operation(operationId) ?: error("Operación inexistente")
        requireExpectedVersion(op, expectedVersion)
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
        // D07/ADR-008: evidencia mínima — el movimiento de destino debe tener
        // al menos una evidencia registrada para poder finalizar.
        val evidenceCount = evidences.evidencesForMovement(destinationMovement.id).size
        require(evidenceCount > 0) {
            "No se puede finalizar: el movimiento de destino no tiene evidencia asociada"
        }
        // D07/ADR-008: diferencias de importe → incidencia abierta bloquea la
        // finalización hasta que OPERACIONES la resuelva con motivo auditado.
        val blocking = incidences.openIncidencesFor("Operation", operationId)
            .filter {
                it.type in PAYMENT_OR_DIFFERENCE_TYPES
            }
        require(blocking.isEmpty()) {
            "No se puede finalizar: hay ${blocking.size} incidencia(s) de pago/diferencia " +
                "abiertas; OPERACIONES debe resolverlas con motivo"
        }
        // Captura del hecho externo verificado (PR-07, como el servidor).
        // ADR-023: en la misma transacción se encola finalize-settlement,
        // que el servidor solo acepta con el destino CONFIRMED y el pago
        // registrado (la evidencia mínima sigue siendo regla local hasta
        // la sincronización de evidencias).
        txRunner {
            transition(op, OperationStatus.FINALIZADA, actor, Capability.OPERAR,
                "OPERATION_FINALIZED", expectedVersion = expectedVersion) {
                it.copy(
                    destinationConfirmedAt = System.currentTimeMillis(),
                    destinationConfirmedAmount = destinationMovement.amount,
                )
            }
            outbox?.record(actor, SyncPayloads.finalizeSettlement(op, payout, destinationMovement))
        }
        noteUC.systemNote(operationId,
            "Operación finalizada: recepción confirmada por ${actor.displayName} " +
                "por ${payout.amount.toPlainString()} ${payout.amount.currencyCode}")
        return operations.operation(op.id) ?: op
    }

    /**
     * Expira operaciones pendientes vencidas (G-OPS-02). Idempotente: los
     * estados terminales no admiten nuevas transiciones. No expira una
     * operación cuyo movimiento de origen ya está CONFIRMADO (validada en
     * curso). Devuelve cuántas operaciones expiraron en esta pasada.
     */
    suspend fun expireStale(now: Long = System.currentTimeMillis()): Int {
        val candidates = operations.operationsByStatus(
            setOf(OperationStatus.PENDIENTE, OperationStatus.PENDIENTE_LIQUIDACION)
        ).filter { it.expiresAt != null && it.expiresAt!! <= now }

        var expired = 0
        for (op in candidates) {
            // Una operación con origen confirmado ya está validada en curso:
            // no se expira aunque expiresAt haya vencido (pendiente de tasa
            // o de paso a liquidación).
            val hasConfirmedSource = movements.movementsForOperation(op.id).any {
                it.operationRole == MovementOperationRole.ORIGEN &&
                    it.status == MovementStatus.CONFIRMADO
            }
            if (hasConfirmedSource) continue
            try {
                transition(op, OperationStatus.EXPIRADA, systemActor(), Capability.OPERAR,
                    "OPERATION_EXPIRED", "Expirada por vencimiento de expiresAt")
                noteUC.systemNote(op.id, "Operación expirada por vencimiento de expiresAt")
                expired++
            } catch (_: IllegalArgumentException) {
                // Carrera: la operación ya transicionó a un estado terminal.
            }
        }
        return expired
    }

    private fun systemActor() = UserProfile("system", "Sistema", Role.OPERACIONES)

    companion object {
        /** D04/ADR-013: defecto global de expiración cuando nada lo configura. */
        const val DEFAULT_OPERATION_TTL_HOURS = 24L

        /** D07/ADR-008: incidencias de pago/diferencia que bloquean la finalización. */
        val PAYMENT_OR_DIFFERENCE_TYPES = setOf(
            IncidenceType.PAGO_INSUFICIENTE,
            IncidenceType.PAGO_EXCESIVO,
            IncidenceType.DIFERENCIA_MONTO_MENOR,
            IncidenceType.DIFERENCIA_MONTO_MAYOR,
        )
    }
}
