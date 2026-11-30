package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.OrganizationRepository
import com.tucambio.app.domain.repository.OutboxRepository
import com.tucambio.app.domain.repository.PayloadEditResult
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * Comandos de sincronización con paridad real en el backend (PR-31):
 * create-currency, create-currency-pair, create-currency-rate,
 * create-operation, create-movement, associate-movement,
 * transition-movement. El payload replica los DTO de
 * `backend/.../FinancialCommands.kt` y el contrato queda fijado por
 * `docs/migration/vectors/sync-contract.json` (ver SyncContractTest).
 *
 * Los enums se traducen de forma explícita (nunca `enum.name`): el
 * servidor acepta `movement_role ∈ {ORIGIN, DESTINATION}` y
 * `target_status ∈ {IN_VERIFICATION, CONFIRMED, NOT_CONFIRMED}`
 * (supabase/migrations/20261109000700 y 20261109000900). El estado local
 * DECLARADO no tiene transición remota: es el estado inicial que crea
 * `create-movement`, por lo que `transitionMovement` devuelve null y no
 * se encola comando (ADR-017).
 *
 * Los ids que el servidor exige como UUID se resuelven en el dispatcher
 * a partir de `remote_id_map` (ADR-017): aquí se persiste el id LOCAL en
 * el payload y las dependencias se declaran como `dependsOnKeys`.
 */
data class SyncCommand(
    val commandType: String,
    val endpoint: String,
    val payloadJson: String,
    val idempotencyKey: String,
    /** idempotencyKey de comandos padre que deben estar SENT antes de enviar (ADR-017). */
    val dependsOnKeys: List<String> = emptyList(),
    /** Tipo de recurso local que un create-* materializa (ver SyncEntityTypes). */
    val resourceEntityType: String? = null,
    /** Id local de ese recurso; con el `resourceId` remoto forma el mapeo. */
    val resourceLocalId: String? = null,
)

/** Tipos de recurso registrados en `remote_id_map` (ADR-017). */
object SyncEntityTypes {
    const val CURRENCY = "CURRENCY"
    const val PAIR = "PAIR"
    const val RATE = "RATE"
    const val OPERATION = "OPERATION"
    const val MOVEMENT = "MOVEMENT"
    const val EVIDENCE = "EVIDENCE"
}

object SyncPayloads {

    /** Rol de asociación local → valor del contrato remoto. */
    fun remoteMovementRole(role: MovementOperationRole): String = when (role) {
        MovementOperationRole.ORIGEN -> "ORIGIN"
        MovementOperationRole.DESTINO -> "DESTINATION"
    }

    /**
     * Estado local → target_status remoto. DECLARADO no es un target
     * válido (es el estado inicial creado por create-movement): devuelve
     * null y el llamador no debe encolar comando.
     */
    fun remoteTargetStatus(status: MovementStatus): String? = when (status) {
        MovementStatus.EN_VERIFICACION -> "IN_VERIFICATION"
        MovementStatus.CONFIRMADO -> "CONFIRMED"
        MovementStatus.NO_CONFIRMADO -> "NOT_CONFIRMED"
        MovementStatus.DECLARADO -> null
    }

    fun createCurrency(c: Currency) = SyncCommand(
        "create-currency", "currencies",
        buildJsonObject {
            put("code", c.code); put("name", c.name); put("decimalPlaces", c.decimalPlaces)
        }.toString(),
        "sync-currency-${c.code}",
        resourceEntityType = SyncEntityTypes.CURRENCY,
        resourceLocalId = c.code,
    )

    fun createCurrencyPair(pair: CurrencyPair) = SyncCommand(
        "create-currency-pair", "currency-pairs",
        buildJsonObject {
            put("baseCurrencyCode", pair.baseCurrencyCode)
            put("quoteCurrencyCode", pair.quoteCurrencyCode)
        }.toString(),
        "sync-pair-${pair.id}",
        dependsOnKeys = listOf(
            "sync-currency-${pair.baseCurrencyCode}",
            "sync-currency-${pair.quoteCurrencyCode}",
        ),
        resourceEntityType = SyncEntityTypes.PAIR,
        resourceLocalId = pair.id,
    )

    fun createCurrencyRate(rate: ExchangeRate) = SyncCommand(
        "create-currency-rate", "currency-rates",
        buildJsonObject {
            put("pairId", rate.pairId)
            put("buyRate", rate.buy.toPlainString())
            put("sellRate", rate.sell.toPlainString())
            put("validFrom", java.time.Instant.ofEpochMilli(rate.validFrom).toString())
            rate.validUntil?.let { put("validUntil", java.time.Instant.ofEpochMilli(it).toString()) }
        }.toString(),
        "sync-rate-${rate.id}",
        dependsOnKeys = listOf("sync-pair-${rate.pairId}"),
        resourceEntityType = SyncEntityTypes.RATE,
        resourceLocalId = rate.id,
    )

    fun createOperation(op: Operation) = SyncCommand(
        "create-operation", "operations",
        buildJsonObject {
            put("pairId", op.pairId)
            put("sourceCurrencyCode", op.sourceCurrencyCode)
            put("targetCurrencyCode", op.targetCurrencyCode)
            put("requestedAmount", op.requestedAmount.amount.toPlainString())
        }.toString(),
        "sync-op-${op.id}",
        dependsOnKeys = listOf("sync-pair-${op.pairId}"),
        resourceEntityType = SyncEntityTypes.OPERATION,
        resourceLocalId = op.id,
    )

    fun createMovement(m: Movement) = SyncCommand(
        "create-movement", "movements",
        buildJsonObject {
            put("currencyCode", m.currencyCode)
            put("amount", m.amount.amount.toPlainString())
            put("effectiveAt", java.time.Instant.ofEpochMilli(m.effectiveAt).toString())
            m.reference?.let { put("externalReference", it) }
            m.notes?.let { put("description", it) }
        }.toString(),
        "sync-mov-${m.id}",
        resourceEntityType = SyncEntityTypes.MOVEMENT,
        resourceLocalId = m.id,
    )

    fun associateMovement(m: Movement, role: MovementOperationRole) = SyncCommand(
        "associate-movement", "movement-associations",
        buildJsonObject {
            put("operationId", m.operationId!!)
            put("movementId", m.id)
            put("movementRole", remoteMovementRole(role))
        }.toString(),
        "sync-assoc-${m.id}-${m.operationId}-${remoteMovementRole(role)}",
        dependsOnKeys = listOf("sync-op-${m.operationId}", "sync-mov-${m.id}"),
    )

    /**
     * Transición de estado remoto. Devuelve null cuando el estado local no
     * tiene equivalente remoto (DECLARADO): en ese caso no se encola nada.
     * La clave es determinista por movimiento+estado: el payload solo
     * contiene `targetStatus`, así que una segunda transición al mismo
     * estado remoto es un replay idempotente, no un comando distinto.
     */
    fun transitionMovement(m: Movement, targetStatus: MovementStatus): SyncCommand? {
        val remote = remoteTargetStatus(targetStatus) ?: return null
        return SyncCommand(
            "transition-movement", "movements/${m.id}/transitions",
            buildJsonObject { put("targetStatus", remote) }.toString(),
            "sync-trans-${m.id}-$remote",
            dependsOnKeys = listOf("sync-mov-${m.id}"),
        )
    }

    /**
     * Pago de destino (ADR-023): registra el PayoutRecord remoto. El
     * movimiento de destino ya viaja por create-movement +
     * associate-movement; este comando exige que ambos estén SENT.
     * El servidor valida importe/moneda contra ese movimiento declarado.
     */
    fun paySettlement(payout: PayoutRecord, movement: Movement): SyncCommand = SyncCommand(
        "pay-settlement", "settlement-payments",
        buildJsonObject {
            put("operationId", payout.operationId)
            put("amount", payout.amount.amount.toPlainString())
            put("paidAt", java.time.Instant.ofEpochMilli(payout.paidAt).toString())
            payout.reference?.let { put("reference", it) }
            payout.institution?.let { put("institution", it) }
        }.toString(),
        "sync-pay-${payout.id}",
        dependsOnKeys = listOf(
            "sync-op-${payout.operationId}",
            "sync-mov-${movement.id}",
            "sync-assoc-${movement.id}-${payout.operationId}-DESTINATION",
        ),
    )

    /**
     * Finalización de la operación (ADR-023): el servidor exige el pago
     * registrado y el movimiento de destino CONFIRMED con importe y
     * moneda coincidentes. Depende del pago y de la transición CONFIRMED
     * del movimiento de destino.
     */
    fun finalizeSettlement(
        op: Operation,
        payout: PayoutRecord,
        destinationMovement: Movement,
    ): SyncCommand {
        // En un lote el pago remoto es pay-settlement-batch (ADR-024): la
        // finalización depende del comando de lote, no de un pay-settlement
        // por ítem (que no existe para payouts con batchId).
        val paymentKey = payout.batchId?.let { "sync-bpay-$it" }
            ?: "sync-pay-${payout.id}"
        return SyncCommand(
            "finalize-settlement", "settlement-finalizations",
            buildJsonObject { put("operationId", op.id) }.toString(),
            "sync-fin-${op.id}",
            dependsOnKeys = listOf(
                paymentKey,
                "sync-trans-${destinationMovement.id}-CONFIRMED",
            ),
        )
    }

    /**
     * Pago externo único de un lote (ADR-024): un solo hecho bancario por
     * `Σ` de los pagos por operación. El servidor reparte creando una
     * fila `settlement_payments` por operación pendiente con `batch_id`;
     * nunca pagos sintéticos. `payouts`/`operations` deben contener solo
     * los ítems efectivamente liquidados en local (los que tienen su
     * movimiento de destino); los ítems con error local no viajan en el
     * comando y quedan como divergencia visible, no como pago remoto.
     * Devuelve null si no hay nada que enviar o las monedas difieren.
     */
    fun paySettlementBatch(
        batch: SettlementBatch,
        payouts: List<PayoutRecord>,
        operations: List<Operation>,
    ): SyncCommand? {
        if (payouts.isEmpty()) return null
        val currency = payouts.first().amount.currencyCode
        if (payouts.any { it.amount.currencyCode != currency }) return null
        val opsById = operations.associateBy { it.id }
        val deps = mutableListOf<String>()
        for (p in payouts) {
            val op = opsById[p.operationId] ?: return null
            val movId = op.destinationMovementId ?: return null
            deps += "sync-op-${op.id}"
            deps += "sync-mov-$movId"
            deps += "sync-assoc-$movId-${op.id}-DESTINATION"
        }
        val total = payouts.map { it.amount }.reduce { a, b -> a + b }
        return SyncCommand(
            "pay-settlement-batch", "settlement-batch-payments",
            buildJsonObject {
                putJsonArray("operationIds") {
                    payouts.forEach { add(kotlinx.serialization.json.JsonPrimitive(it.operationId)) }
                }
                put("amount", total.amount.toPlainString())
                put("currencyCode", currency)
                put("paidAt",
                    java.time.Instant.ofEpochMilli(payouts.first().paidAt).toString())
                payouts.first().reference?.let { put("reference", it) }
                payouts.first().institution?.let { put("institution", it) }
            }.toString(),
            "sync-bpay-${batch.id}",
            dependsOnKeys = deps,
        )
    }

    /**
     * Desasociación remota (ADR-027): espejo de `unassociate` local. Solo
     * se encola cuando el movimiento tenía asociación local (el servidor
     * rechaza desasociar un movimiento no asociado). Depende del
     * create-movement y del associate-movement que la originó: si la
     * asociación nunca llegó al servidor, el servidor es la autoridad y
     * el comando falla de forma visible, nunca en silencio.
     */
    fun unassociateMovement(m: Movement): SyncCommand? {
        val opId = m.operationId ?: return null
        val role = m.operationRole ?: return null
        return SyncCommand(
            "unassociate-movement", "movement-unassociations",
            buildJsonObject { put("movementId", m.id) }.toString(),
            "sync-unassoc-${m.id}-$opId-${remoteMovementRole(role)}",
            dependsOnKeys = listOf(
                "sync-mov-${m.id}",
                "sync-assoc-${m.id}-$opId-${remoteMovementRole(role)}",
            ),
        )
    }

    /**
     * Edición de borrador remoto (ADR-027): solo se encola cuando el
     * create-operation ya está SENT pero la operación local sigue en
     * BORRADOR. `expectedVersion` es la versión remota esperada
     * (1 + ediciones de borrador vivas previas) y `seq` desambigua la
     * clave de idempotencia por edición. Si el servidor ya hizo avanzar
     * la operación (movimientos, tasa, liquidación), el comando es
     * rechazado con conflicto y queda FAILED visible — nunca
     * last-write-wins.
     */
    fun updateOperationDraft(
        op: Operation,
        seq: Int,
        expectedVersion: Int,
        previousKey: String?,
    ): SyncCommand = SyncCommand(
        "update-operation-draft", "operation-draft-updates",
        buildJsonObject {
            put("operationId", op.id)
            put("requestedAmount", op.requestedAmount.amount.toPlainString())
            put("expectedVersion", expectedVersion)
        }.toString(),
        "sync-draft-${op.id}-$seq",
        dependsOnKeys = listOfNotNull("sync-op-${op.id}", previousKey),
    )

    /**
     * Subida de evidencia (ADR-025): NO es un comando JSON — el gateway
     * ejecuta el flujo de tres pasos del backend (POST /evidence → PUT a
     * la URL firmada → POST /evidence/{id}/complete) y solo marca SENT si
     * el servidor dejó el objeto `available`. El payload es la
     * declaración que consume `CreateEvidenceRequest`; los bytes se leen
     * localmente por `resourceLocalId` en el momento del envío, nunca se
     * transportan en el outbox. Un fallo de subida deja la entrada en
     * FAILED/reintento, nunca SENT.
     */
    fun uploadEvidence(evidence: Evidence): SyncCommand = SyncCommand(
        "upload-evidence", "evidence-upload",
        buildJsonObject {
            put("mimeType", evidence.mimeType)
            put("sizeBytes", evidence.sizeBytes)
        }.toString(),
        "sync-evidence-${evidence.id}",
        resourceEntityType = SyncEntityTypes.EVIDENCE,
        resourceLocalId = evidence.id,
    )

    /**
     * Vínculo evidencia→hecho financiero (ADR-025): comando JSON normal
     * hacia `evidence-links` (`command_link_financial_evidence`,append-only
     * en servidor). Exige la evidencia `available` remota, así que depende
     * de `sync-evidence-{id}`; el `evidenceId`/`targetId` locales se
     * resuelven a remotos en el dispatcher. La app permite evidencia con
     * operación Y movimiento: se encola un vínculo por destino.
     */
    fun linkEvidence(
        evidence: Evidence,
        targetType: String,
        targetId: String,
    ): SyncCommand = SyncCommand(
        "link-evidence", "evidence-links",
        buildJsonObject {
            put("evidenceId", evidence.id)
            put("targetType", targetType)
            put("targetId", targetId)
        }.toString(),
        "sync-evlink-${evidence.id}-$targetType-$targetId",
        dependsOnKeys = listOf("sync-evidence-${evidence.id}"),
    )
}

/**
 * Encola comandos en el outbox dentro de la transacción del cambio local.
 * La `organizationId` se resuelve de la organización activa del actor en
 * el momento del encolado; null = quedará pendiente hasta que exista
 * contexto (el dispatcher solo envía entradas de la org verificada).
 */
class OutboxRecorder(
    private val outbox: OutboxRepository,
    private val organizations: OrganizationRepository,
) {
    suspend fun record(actor: UserProfile, command: SyncCommand) {
        // Idempotente por clave: si el comando ya fue encolado (p.ej. la
        // edición posterior de un movimiento ya sincronizado), no se
        // duplica ni se lanza — el servidor conserva su versión.
        if (outbox.findByIdempotencyKey(command.idempotencyKey) != null) return
        val orgId = organizations.activeOrganizationId(actor.id)
        val now = System.currentTimeMillis()
        outbox.enqueue(
            OutboxEntry(
                id = Ids.newId("obx"),
                commandType = command.commandType,
                endpoint = command.endpoint,
                payloadJson = command.payloadJson,
                idempotencyKey = command.idempotencyKey,
                organizationId = orgId,
                status = OutboxStatus.PENDING,
                attempts = 0,
                lastError = null,
                createdAt = now,
                updatedAt = now,
                dependsOnKeys = command.dependsOnKeys,
                resourceEntityType = command.resourceEntityType,
                resourceLocalId = command.resourceLocalId,
                actorProfileId = actor.id,
            )
        )
    }

    /**
     * ADR-022: si ya existe una entrada para la clave del comando, intenta
     * reemplazar su payload solo cuando nunca pudo llegar al servidor.
     * Devuelve el resultado para que el caso de uso decida si la edición
     * local procede o se rechaza.
     */
    suspend fun replacePayloadIfUnsent(command: SyncCommand): PayloadEditResult =
        outbox.editPayloadIfUnsent(command.idempotencyKey, command.payloadJson)

    /** Estado actual de una entrada del outbox por su clave de idempotencia. */
    suspend fun entryStatus(idempotencyKey: String): OutboxStatus? =
        outbox.findByIdempotencyKey(idempotencyKey)?.status

    /**
     * ADR-027: contexto para encolar `update-operation-draft`.
     * - `seq`: total de comandos de borrador jamás encolados + 1 (único
     *   aunque los descartados reutilicen numeración).
     * - `expectedVersion`: 1 + comandos vivos (no DISCARDED); si uno
     *   queda FAILED, las ediciones siguientes fallan por versión en el
     *   servidor de forma visible — nunca se reescribe en silencio.
     * - `previousKey`: clave del último comando de borrador vivo, para
     *   encadenar el orden de envío.
     */
    suspend fun draftEditContext(operationId: String): DraftEditContext {
        val prefix = "sync-draft-$operationId-"
        val entries = outbox.all().filter {
            it.commandType == "update-operation-draft" &&
                it.idempotencyKey.startsWith(prefix)
        }
        val live = entries.filter { it.status != OutboxStatus.DISCARDED }
        val lastLive = live.maxByOrNull { it.createdAt }
        return DraftEditContext(
            seq = entries.size + 1,
            expectedVersion = live.size + 1,
            previousKey = lastLive?.idempotencyKey,
        )
    }
}

data class DraftEditContext(
    val seq: Int,
    val expectedVersion: Int,
    val previousKey: String?,
)
