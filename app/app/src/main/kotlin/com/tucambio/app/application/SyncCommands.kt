package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.OrganizationRepository
import com.tucambio.app.domain.repository.OutboxRepository
import com.tucambio.app.domain.repository.PayloadEditResult
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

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
     */
    fun transitionMovement(m: Movement, targetStatus: MovementStatus, seq: Long): SyncCommand? {
        val remote = remoteTargetStatus(targetStatus) ?: return null
        return SyncCommand(
            "transition-movement", "movements/${m.id}/transitions",
            buildJsonObject { put("targetStatus", remote) }.toString(),
            "sync-trans-${m.id}-$remote-$seq",
            dependsOnKeys = listOf("sync-mov-${m.id}"),
        )
    }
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
}
