package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.OrganizationRepository
import com.tucambio.app.domain.repository.OutboxRepository
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Comandos de sincronización con paridad real en el backend (PR-31):
 * create-currency, create-currency-pair, create-currency-rate,
 * create-operation, create-movement, associate-movement,
 * transition-movement. El payload replica los DTO de
 * `backend/.../FinancialCommands.kt`; los ids de recurso que el servidor
 * exige como UUID se envían tal cual — el mapeo de ids locales a ids del
 * servidor es una limitación documentada (ver ADR-004).
 */
data class SyncCommand(
    val commandType: String,
    val endpoint: String,
    val payloadJson: String,
    val idempotencyKey: String,
)

object SyncPayloads {

    fun createCurrency(c: Currency) = SyncCommand(
        "create-currency", "currencies",
        buildJsonObject {
            put("code", c.code); put("name", c.name); put("decimalPlaces", c.decimalPlaces)
        }.toString(),
        "sync-currency-${c.code}",
    )

    fun createCurrencyPair(base: String, quote: String) = SyncCommand(
        "create-currency-pair", "currency-pairs",
        buildJsonObject {
            put("baseCurrencyCode", base); put("quoteCurrencyCode", quote)
        }.toString(),
        "sync-pair-$base-$quote",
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
    )

    fun associateMovement(m: Movement, role: MovementOperationRole) = SyncCommand(
        "associate-movement", "movement-associations",
        buildJsonObject {
            put("operationId", m.operationId!!)
            put("movementId", m.id)
            put("movementRole", role.name)
        }.toString(),
        "sync-assoc-${m.id}-${m.operationId}-$role",
        // movementRole serializa como enum name; el servidor espera el rol.
    )

    fun transitionMovement(movementId: String, targetStatus: MovementStatus, seq: Long) = SyncCommand(
        "transition-movement", "movements/$movementId/transitions",
        buildJsonObject { put("targetStatus", targetStatus.name) }.toString(),
        "sync-trans-$movementId-${targetStatus.name}-$seq",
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
            )
        )
    }
}
