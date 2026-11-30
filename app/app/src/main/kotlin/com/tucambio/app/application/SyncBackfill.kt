package com.tucambio.app.application

import com.tucambio.app.data.local.SeedMarkers
import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Backfill idempotente de sincronización inicial (ADR-019, H1).
 *
 * Encola en el outbox los datos preexistentes que nunca pasaron por el
 * `OutboxRecorder` (creados antes de activar la sincronización o por
 * flujos que no registran comandos): monedas, pares, tasas, operaciones,
 * movimientos, asociaciones movimiento↔operación y las transiciones de
 * movimiento necesarias para alcanzar su estado actual.
 *
 * Reglas:
 * - Se ejecuta solo con la organización verificada (la llama el
 *   dispatcher tras `requireSharedContext` o la acción ADMIN de
 *   re-escaneo); las entradas se crean ya con esa `organizationId`.
 * - Idempotente por `idempotencyKey`: si la clave ya existe en el outbox
 *   (cualquier estado, incluido DISCARDED) no se vuelve a encolar. Para
 *   transiciones se comparan los `targetStatus` ya presentes por
 *   movimiento, de modo que nunca se duplican ni se saltan pasos.
 * - Los datos demo del seed (`SeedMarkers`) no se suben; un padre demo
 *   solo se encola cuando un registro real depende de él (p.ej. una
 *   operación real sobre un par del seed).
 * - No inventa comandos: las operaciones se crean siempre en su estado
 *   inicial remoto y su progresión llega por los movimientos.
 */
class SyncBackfill(
    private val outbox: OutboxRepository,
    private val catalog: CatalogRepository,
    private val rates: RateRepository,
    private val operations: OperationRepository,
    private val movements: MovementRepository,
    private val settlements: SettlementRepository,
    private val evidences: EvidenceRepository,
) {

    /**
     * Encola lo que falte para [organizationId]. Devuelve el número de
     * entradas nuevas creadas (las ya existentes no cuentan).
     */
    suspend fun run(organizationId: String, actorProfileId: String): Int {
        val now = System.currentTimeMillis()
        // Estado actual del outbox: dedupe por clave y por transición.
        val allEntries = outbox.all()
        val byKey = allEntries.associateBy { it.idempotencyKey }.toMutableMap()
        val transitionEntriesByMovement = allEntries
            .filter { it.commandType == "transition-movement" && it.status != OutboxStatus.DISCARDED }
            .groupBy({ it.endpoint.removePrefix("movements/").removeSuffix("/transitions") }) { it }
            .mapValues { it.value.toMutableList() }
            .toMutableMap()
        fun transitionTarget(entry: OutboxEntry): String? = runCatching {
            Json.parseToJsonElement(entry.payloadJson).jsonObject["targetStatus"]
                ?.jsonPrimitive?.content
        }.getOrNull()
        var enqueued = 0

        suspend fun enqueue(command: SyncCommand?): Boolean {
            if (command == null || byKey.containsKey(command.idempotencyKey)) return false
            val entry = OutboxEntry(
                id = Ids.newId("obx"),
                commandType = command.commandType,
                endpoint = command.endpoint,
                payloadJson = command.payloadJson,
                idempotencyKey = command.idempotencyKey,
                organizationId = organizationId,
                status = OutboxStatus.PENDING,
                attempts = 0,
                lastError = null,
                createdAt = now,
                updatedAt = now,
                dependsOnKeys = command.dependsOnKeys,
                resourceEntityType = command.resourceEntityType,
                resourceLocalId = command.resourceLocalId,
                actorProfileId = actorProfileId,
            )
            byKey[command.idempotencyKey] = outbox.enqueue(entry)
            enqueued++
            return true
        }

        // ── Movimientos reales (los del seed nunca se suben) ──
        val realMovements = movements.movements().filter { !it.isSeed() }
        val realOpsById = operations.operations()
            .filter { !it.isSeed() }
            .associateBy { it.id }
        // Operaciones padre de movimientos reales (una op seed referenciada
        // por un movimiento real sí se necesita como padre remoto).
        val neededOps = realOpsById + realMovements
            .mapNotNull { it.operationId }
            .mapNotNull { opId -> operations.operation(opId) }
            .filter { !realOpsById.containsKey(it.id) }
            .associateBy { it.id }
        val opsToSync = realOpsById + neededOps

        // Pares y tasas: los pares seed solo se encolan si una operación o
        // tasa real los referencia.
        val ratesByPair = mutableMapOf<String, List<ExchangeRate>>()
        val neededPairIds = linkedSetOf<String>()
        opsToSync.values.forEach { neededPairIds += it.pairId }
        // Tasas reales de todos los pares: sus pairId también exige el par.
        catalog.pairs().forEach { pair ->
            ratesByPair[pair.id] = rates.ratesForPair(pair.id)
                .filter { it.publishedBy != SeedMarkers.RATE_PUBLISHED_BY }
            if (ratesByPair[pair.id]!!.isNotEmpty()) neededPairIds += pair.id
        }
        val pairsToSync = catalog.pairs().filter { pair ->
            pair.id in neededPairIds || !SeedMarkers.PAIR_IDS.contains(pair.id)
        }
        // Monedas: las del seed solo si un par a sincronizar las usa.
        val neededCodes = pairsToSync.flatMap { listOf(it.baseCurrencyCode, it.quoteCurrencyCode) }
            .toSet()
        val currenciesToSync = catalog.currencies().filter { c ->
            !SeedMarkers.CURRENCY_CODES.contains(c.code) || c.code in neededCodes
        }

        currenciesToSync.forEach { enqueue(SyncPayloads.createCurrency(it)) }
        pairsToSync.forEach { enqueue(SyncPayloads.createCurrencyPair(it)) }
        pairsToSync.forEach { pair ->
            ratesByPair[pair.id].orEmpty().forEach { enqueue(SyncPayloads.createCurrencyRate(it)) }
        }
        opsToSync.values.forEach { enqueue(SyncPayloads.createOperation(it)) }
        realMovements.forEach { enqueue(SyncPayloads.createMovement(it)) }

        suspend fun enqueueTransitions(m: Movement) {
            // Pasos remotos requeridos para el estado local actual, en orden.
            val required = when (m.status) {
                MovementStatus.DECLARADO -> emptyList()
                MovementStatus.EN_VERIFICACION -> listOf("IN_VERIFICATION")
                MovementStatus.CONFIRMADO -> listOf("IN_VERIFICATION", "CONFIRMED")
                MovementStatus.NO_CONFIRMADO -> listOf("IN_VERIFICATION", "NOT_CONFIRMED")
            }
            val covered = transitionEntriesByMovement[m.id].orEmpty()
                .mapNotNull { transitionTarget(it) }
                .toMutableSet()
            var previousKey: String? = null
            required.forEach { remote ->
                if (remote in covered) {
                    // El paso ya existe: su clave encadena el siguiente paso.
                    previousKey = transitionEntriesByMovement[m.id].orEmpty()
                        .firstOrNull { transitionTarget(it) == remote }?.idempotencyKey
                        ?: previousKey
                    return@forEach
                }
                val localStatus = when (remote) {
                    "IN_VERIFICATION" -> MovementStatus.EN_VERIFICACION
                    "CONFIRMED" -> MovementStatus.CONFIRMADO
                    else -> MovementStatus.NO_CONFIRMADO
                }
                val command = SyncPayloads.transitionMovement(m, localStatus)
                    ?: return@forEach
                val deps = listOfNotNull(previousKey ?: "sync-mov-${m.id}")
                val chained = command.copy(dependsOnKeys = deps)
                if (enqueue(chained)) {
                    covered += remote
                    previousKey = chained.idempotencyKey
                    // Registra el paso recién encolado para el encadenado
                    // de los siguientes pasos del mismo movimiento.
                    transitionEntriesByMovement.getOrPut(m.id) { mutableListOf() }
                        .add(
                            OutboxEntry(
                                id = chained.idempotencyKey, commandType = chained.commandType,
                                endpoint = chained.endpoint, payloadJson = chained.payloadJson,
                                idempotencyKey = chained.idempotencyKey,
                                organizationId = organizationId, status = OutboxStatus.PENDING,
                                attempts = 0, lastError = null, createdAt = now, updatedAt = now,
                                dependsOnKeys = chained.dependsOnKeys,
                            )
                        )
                }
            }
        }

        // Asociaciones y transiciones por movimiento real.
        realMovements.forEach { m ->
            val opId = m.operationId
            val role = m.operationRole
            if (opId != null && role != null && opsToSync.containsKey(opId)) {
                enqueue(SyncPayloads.associateMovement(m, role))
            }
            enqueueTransitions(m)
        }

        // Pagos de destino y finalizaciones preexistentes (ADR-023/024).
        // El create/associate del movimiento ya quedó cubierto arriba;
        // aquí solo se encolan pay-settlement (individuales),
        // pay-settlement-batch (lotes, un solo comando por lote) y, si la
        // operación está FINALIZADA, finalize-settlement.
        val allPayouts = settlements.payouts()
        val batchesById = settlements.batches().associateBy { it.id }
        allPayouts.filter { it.batchId == null }.forEach { payout ->
            val op = operations.operation(payout.operationId)
                ?.takeIf { !it.isSeed() } ?: return@forEach
            val mov = movements.movement(op.destinationMovementId ?: "")
                ?.takeIf { !it.isSeed() } ?: return@forEach
            enqueue(SyncPayloads.paySettlement(payout, mov))
            if (op.status == OperationStatus.FINALIZADA) {
                enqueue(SyncPayloads.finalizeSettlement(op, payout, mov))
            }
        }
        // Lotes: un comando por lote con los ítems no-seed. Los payouts de
        // lote no encolan pay-settlement individual (el batch los cubre).
        allPayouts.filter { it.batchId != null }
            .groupBy { it.batchId!! }
            .forEach { (batchId, payouts) ->
                val batch = batchesById[batchId] ?: return@forEach
                val items = payouts.mapNotNull { payout ->
                    val op = operations.operation(payout.operationId)
                        ?.takeIf { !it.isSeed() } ?: return@mapNotNull null
                    payout to op
                }
                if (items.isEmpty()) return@forEach
                SyncPayloads.paySettlementBatch(
                    batch, items.map { it.first }, items.map { it.second },
                )?.let { enqueue(it) }
                items.forEach { (payout, op) ->
                    if (op.status == OperationStatus.FINALIZADA) {
                        val mov = movements.movement(op.destinationMovementId ?: "")
                            ?.takeIf { !it.isSeed() } ?: return@forEach
                        enqueue(SyncPayloads.finalizeSettlement(op, payout, mov))
                    }
                }
            }

        // Evidencias preexistentes (ADR-025): subida + vínculos. Los
        // destinos seed no generan vínculo remoto (nunca se subirían).
        evidences.evidences().forEach { evidence ->
            if (evidence.id.startsWith(SeedMarkers.EVIDENCE_ID_PREFIX)) return@forEach
            enqueue(SyncPayloads.uploadEvidence(evidence))
            evidence.operationId
                ?.takeIf { opId -> operations.operation(opId)?.isSeed() == false }
                ?.let { enqueue(SyncPayloads.linkEvidence(evidence, "OPERATION", it)) }
            evidence.movementId
                ?.takeIf { movId -> movements.movement(movId)?.isSeed() == false }
                ?.let { enqueue(SyncPayloads.linkEvidence(evidence, "MOVEMENT", it)) }
        }
        return enqueued
    }

    private fun Movement.isSeed() =
        id.startsWith(SeedMarkers.MOVEMENT_ID_PREFIX) ||
            idempotencyKey?.startsWith(SeedMarkers.MOVEMENT_KEY_PREFIX) == true

    private fun Operation.isSeed() = id.startsWith(SeedMarkers.OPERATION_ID_PREFIX)
}
