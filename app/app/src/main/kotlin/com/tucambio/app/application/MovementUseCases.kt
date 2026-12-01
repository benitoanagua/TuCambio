package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import com.tucambio.app.domain.service.EffectiveInstant
import com.tucambio.app.domain.service.PaymentVerificationRequest
import com.tucambio.app.domain.service.PaymentVerificationResult
import com.tucambio.app.domain.service.PaymentVerifierFactory
import kotlinx.coroutines.flow.Flow

/**
 * Movimientos: registro de hechos externos, asociación con operaciones,
 * verificación y lectura para conciliación.
 *
 * Reglas: un movimiento puede existir sin operación (spec §6); la
 * asociación exige rol ORIGEN/DESTINO y no puede estar CONFIRMADO; un
 * movimiento CONFIRMADO es inmutable (INV05); la misma evidencia no puede
 * confirmar dos movimientos (spec §14 → incidencia).
 */
class MovementUseCases(
    private val movements: MovementRepository,
    private val operations: OperationRepository,
    private val evidences: EvidenceRepository,
    private val incidences: IncidenceRepository,
    private val audit: AuditRepository,
    private val notifications: NotificationRepository,
    private val operationUseCases: OperationUseCases,
    private val counterparties: CounterpartyRepository,
    private val outbox: OutboxRecorder? = null,
    private val txRunner: suspend (suspend () -> Unit) -> Unit = { it() },
    private val destinations: DestinationRepository? = null,
    private val paymentVerifierFactory: PaymentVerifierFactory? = null,
) {

    fun observeMovements(): Flow<List<Movement>> = movements.observeMovements()
    fun observeMovement(id: String): Flow<Movement?> = movements.observeMovement(id)
    fun observeUnassociated(): Flow<List<Movement>> = movements.observeUnassociatedMovements()

    suspend fun movement(id: String): Movement? = movements.movement(id)
    suspend fun movementsForOperation(operationId: String) = movements.movementsForOperation(operationId)
    suspend fun unassociatedMovements() = movements.unassociatedMovements()
    suspend fun balancesByCurrency() = movements.balancesByCurrency()

    // ── Registro ──────────────────────────────────────────────────────

    suspend fun registerMovement(
        actor: UserProfile,
        currencyCode: String,
        amount: Money,
        direction: MovementDirection,
        effectiveAt: Long,
        institution: String?,
        reference: String?,
        accountLabel: String?,
        notes: String?,
        idempotencyKey: String? = null,
        effectiveZoneId: String? = null,
        counterpartyName: String? = null,
        counterpartyId: String? = null,
    ): Movement {
        actor.require(Capability.OPERAR)
        require(amount.isPositive()) { "El monto debe ser positivo" }
        require(amount.currencyCode == Currency.codeOf(currencyCode)) {
            "La moneda del movimiento no coincide con el monto"
        }
        require(effectiveAt > 0) { "El instante efectivo es obligatorio" }
        require(effectiveAt <= System.currentTimeMillis() + 60_000) {
            "El instante efectivo no puede ser futuro"
        }
        val effectiveZone = effectiveZoneId?.let { id ->
            EffectiveInstant.zoneOrNull(id)?.id
                ?: throw IllegalArgumentException("Zona horaria IANA inválida: $id")
        }

        if (counterpartyId != null) {
            require(counterparties.counterparty(counterpartyId)?.active == true) {
                "La contraparte seleccionada no existe o está inactiva"
            }
        }

        idempotencyKey?.let { key ->
            movements.findByIdempotencyKey(key)?.let { existing ->
                require(
                    existing.currencyCode == amount.currencyCode &&
                        existing.amount == amount &&
                        existing.direction == direction &&
                        existing.effectiveAt == effectiveAt &&
                        existing.effectiveZone == effectiveZone &&
                        existing.institution == institution?.takeIf { it.isNotBlank() } &&
                        existing.reference == reference?.takeIf { it.isNotBlank() } &&
                        existing.accountLabel == accountLabel?.takeIf { it.isNotBlank() } &&
                        existing.notes == notes?.takeIf { it.isNotBlank() } &&
                        existing.counterpartyName == counterpartyName?.takeIf { it.isNotBlank() } &&
                        existing.counterpartyId == counterpartyId &&
                        existing.createdBy == actor.id
                ) {
                    "La clave de idempotencia ya fue utilizada con otro contenido"
                }
                return existing
            }
        }

        val movement = Movement(
            id = Ids.newId("mov"),
            currencyCode = amount.currencyCode,
            amount = amount,
            direction = direction,
            effectiveAt = effectiveAt,
            effectiveZone = effectiveZone,
            institution = institution?.takeIf { it.isNotBlank() },
            reference = reference?.takeIf { it.isNotBlank() },
            accountLabel = accountLabel?.takeIf { it.isNotBlank() },
            operationId = null,
            operationRole = null,
            status = MovementStatus.DECLARADO,
            verifiedAt = null,
            verifiedBy = null,
            notes = notes?.takeIf { it.isNotBlank() },
            createdBy = actor.id,
            createdAt = System.currentTimeMillis(),
            idempotencyKey = idempotencyKey,
            kind = MovementKind.EXTERNO,
            counterpartyName = counterpartyName?.takeIf { it.isNotBlank() },
            counterpartyId = counterpartyId,
        )
        txRunner {
            movements.upsertMovement(movement)
            outbox?.record(actor, SyncPayloads.createMovement(movement))
        }
        audit.audit("Movement", movement.id, "MOVEMENT_REGISTERED", actor,
            "${direction.label} ${amount.toPlainString()} ${amount.currencyCode}")
        return movement
    }

    /**
     * Permite corregir importe/fecha declarados antes de la verificación.
     * Una vez confirmado el movimiento, el hecho externo es inmutable.
     */
    suspend fun editDeclaredMovement(
        actor: UserProfile,
        movementId: String,
        amount: Money,
        effectiveAt: Long,
        effectiveZoneId: String? = null,
        counterpartyName: String? = null,
        counterpartyId: String? = null,
    ): Movement {
        actor.require(Capability.OPERAR)
        val movement = movements.movement(movementId) ?: error("Movimiento inexistente")
        require(movement.status == MovementStatus.DECLARADO && movement.verifiedAt == null) {
            "Solo se puede editar un movimiento declarado y aún no verificado"
        }
        require(amount.isPositive()) { "El monto debe ser positivo" }
        require(amount.currencyCode == movement.currencyCode) { "No se puede cambiar la moneda del movimiento" }
        require(effectiveAt > 0 && effectiveAt <= System.currentTimeMillis() + 60_000) {
            "La fecha efectiva es inválida o futura"
        }
        val effectiveZone = effectiveZoneId?.let { id ->
            EffectiveInstant.zoneOrNull(id)?.id
                ?: throw IllegalArgumentException("Zona horaria IANA inválida: $id")
        }
        if (counterpartyId != null) {
            require(counterparties.counterparty(counterpartyId)?.active == true) {
                "La contraparte seleccionada no existe o está inactiva"
            }
        }
        val updated = movement.copy(
            amount = amount, effectiveAt = effectiveAt, effectiveZone = effectiveZone,
            counterpartyName = counterpartyName?.takeIf { it.isNotBlank() } ?: movement.counterpartyName,
            counterpartyId = counterpartyId ?: movement.counterpartyId,
        )
        txRunner {
            // ADR-022: misma regla que en operaciones — el payload
            // create-movement solo se reemplaza si nunca pudo enviarse.
            if (outbox?.replacePayloadIfUnsent(SyncPayloads.createMovement(updated)) ==
                PayloadEditResult.LOCKED
            ) {
                throw IllegalStateException(
                    "El movimiento ya fue enviado al servidor: " +
                        "el servidor es la autoridad sobre este hecho"
                )
            }
            movements.upsertMovement(updated)
        }
        audit.audit("Movement", movementId, "MOVEMENT_DECLARATION_EDITED", actor,
            "amount=${amount.toPlainString()} ${amount.currencyCode} effectiveAt=${effectiveAt} zone=${effectiveZone ?: "-"}")
        return updated
    }

    // ── Asociación ────────────────────────────────────────────────────

    suspend fun associate(
        actor: UserProfile,
        movementId: String,
        operationId: String,
        role: MovementOperationRole,
    ): Movement {
        actor.require(Capability.OPERAR)
        val movement = movements.movement(movementId) ?: error("Movimiento inexistente")
        val operation = operations.operation(operationId) ?: error("Operación inexistente")
        require(movement.canAssociate()) {
            "El movimiento ya está asociado o confirmado y no puede modificarse"
        }
        require(!operation.isTerminal) { "La operación está cerrada" }
        actor.requireOperationOwnership(operation)
        require(movement.currencyCode == operation.sourceCurrencyCode && role == MovementOperationRole.ORIGEN ||
            movement.currencyCode == operation.targetCurrencyCode && role == MovementOperationRole.DESTINO) {
            "La moneda del movimiento no corresponde al rol ${role.label} de la operación"
        }
        // Un movimiento solo puede ocupar un rol por operación; un rol ORIGEN
        // no admite dos movimientos origen distintos.
        val existing = movements.movementsForOperation(operationId)
        require(existing.none { it.operationRole == role && it.id != movementId && it.status != MovementStatus.NO_CONFIRMADO }) {
            "La operación ya tiene un movimiento ${role.label} activo"
        }

        val updated = movement.copy(
            operationId = operationId,
            operationRole = role,
        )
        txRunner {
            movements.upsertMovement(updated)
            outbox?.record(actor, SyncPayloads.associateMovement(updated, role))
        }
        audit.audit("Movement", movementId, "MOVEMENT_ASSOCIATED", actor,
            "op=$operationId role=${role.label}")
        audit.audit("Operation", operationId, "MOVEMENT_LINKED", actor, "mov=$movementId role=${role.label}")
        return updated
    }

    suspend fun unassociate(actor: UserProfile, movementId: String): Movement {
        actor.require(Capability.OPERAR)
        val movement = movements.movement(movementId) ?: error("Movimiento inexistente")
        require(movement.canBeModified) { "Un movimiento confirmado no puede desasociarse" }
        movement.operationId?.let { opId ->
            operations.operation(opId)?.let { actor.requireOperationOwnership(it) }
        }
        val updated = movement.copy(operationId = null, operationRole = null)
        txRunner {
            movements.upsertMovement(updated)
            // ADR-027: la desasociación también es un hecho remoto; se
            // encola con el movimiento pre-desasociación (rol y operación
            // que el servidor debe desvincular). Sin asociación local no
            // hay comando que enviar.
            SyncPayloads.unassociateMovement(movement)
                ?.let { outbox?.record(actor, it) }
        }
        audit.audit("Movement", movementId, "MOVEMENT_UNASSOCIATED", actor)
        return updated
    }

    // ── Verificación ──────────────────────────────────────────────────

    suspend fun setVerification(
        actor: UserProfile,
        movementId: String,
        status: MovementStatus,
    ): Movement {
        actor.require(Capability.VERIFICAR)
        require(status == MovementStatus.EN_VERIFICACION || status == MovementStatus.CONFIRMADO ||
            status == MovementStatus.NO_CONFIRMADO || status == MovementStatus.DECLARADO) {
            "Estado de verificación inválido"
        }
        val movement = movements.movement(movementId) ?: error("Movimiento inexistente")
        require(movement.canTransitionTo(status)) {
            "Transición inválida: ${movement.status.label} → ${status.label}"
        }

        // Detección de comprobante duplicado (spec §14): si se confirma un
        // movimiento cuya evidencia ya confirmó otro movimiento → incidencia.
        if (status == MovementStatus.CONFIRMADO) {
            val evList = evidences.evidencesForMovement(movementId)
            val usedElsewhere = evList.any { ev ->
                evidences.confirmedMovementIdsUsingSha256(ev.sha256)
                    .any { it != movementId }
            }
            if (usedElsewhere) {
                val inc = Incidence(
                    id = Ids.newId("inc"), type = IncidenceType.COMPROBANTE_DUPLICADO,
                    entityType = "Movement", entityId = movementId,
                    description = "La evidencia adjunta ya fue utilizada para confirmar otro movimiento",
                    status = IncidenceStatus.ABIERTA, resolution = null,
                    createdBy = actor.id, createdAt = System.currentTimeMillis(),
                    resolvedBy = null, resolvedAt = null,
                )
                incidences.upsertIncidence(inc)
                audit.audit("Movement", movementId, "INCIDENCE_RAISED", actor,
                    "type=${inc.type.name} inc=${inc.id}")
                notifications.notify("Comprobante duplicado",
                    "${movementId}: la evidencia ya confirmó otro movimiento", "Movement", movementId)
            }
        }

        val now = System.currentTimeMillis()
        val updated = movement.copy(
            status = status,
            verifiedAt = if (status == MovementStatus.CONFIRMADO) now else movement.verifiedAt,
            verifiedBy = if (status == MovementStatus.CONFIRMADO) actor.id else movement.verifiedBy,
        )
        txRunner {
            movements.upsertMovement(updated)
            // DECLARADO no tiene transición remota: transitionMovement
            // devuelve null y no se encola comando (ADR-017).
            SyncPayloads.transitionMovement(updated, status)
                ?.let { outbox?.record(actor, it) }
        }
        audit.audit("Movement", movementId, "MOVEMENT_${status.name}", actor, "prev=${movement.status.name}")

        // ADR-039: al entrar en verificación se evalúa con el PaymentVerifier
        // configurado para el método del destino (manual por defecto). El
        // verificador nunca confirma: su resultado solo informa y notifica.
        if (status == MovementStatus.EN_VERIFICACION && paymentVerifierFactory != null) {
            val destination = movement.operationId
                ?.let { operations.operation(it) }?.destinationId
                ?.let { destinations?.destination(it) }
            val verifier = paymentVerifierFactory.resolve(destination?.verificationMethod)
            val result = verifier.verify(PaymentVerificationRequest(destination, movement))
            audit.audit("Movement", movementId, "PAYMENT_VERIFICATION_EVALUATED", actor,
                "method=${verifier.method.name} result=${result::class.simpleName}")
            if (result == PaymentVerificationResult.RequiresManualReview) {
                notifications.notify("Verificación manual requerida",
                    "${movement.amount.toPlainString()} ${movement.amount.currencyCode} requiere revisión humana",
                    "Movement", movementId)
            }
        }

        if (status == MovementStatus.CONFIRMADO) {
            notifications.notify("Movimiento confirmado",
                "${movement.amount.toPlainString()} ${movement.amount.currencyCode} verificado", "Movement", movementId)
            operationUseCases.onSourceMovementConfirmed(updated)
            // ADR-038: si el movimiento tiene contraparte con límite de
            // crédito, la exposición en contra puede generar incidencia.
            CreditLimitGuard.checkAfterConfirm(
                counterparties, movements, incidences, notifications, updated)
        }
        return updated
    }
}
