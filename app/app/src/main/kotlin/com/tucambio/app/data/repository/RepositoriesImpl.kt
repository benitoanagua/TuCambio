package com.tucambio.app.data.repository

import androidx.room.withTransaction
import com.tucambio.app.data.local.*
import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import java.math.RoundingMode

class CatalogRepositoryImpl(
    private val currencyDao: CurrencyDao,
    private val pairDao: PairDao,
    private val pairConfigDao: PairConfigurationDao,
    private val settingsDao: AppSettingsDao,
) : CatalogRepository {

    override fun observeCurrencies() = currencyDao.observeAll().map { l -> l.map { it.toDomain() } }
    override suspend fun currencies() = currencyDao.all().map { it.toDomain() }
    override suspend fun currency(code: String) = currencyDao.byCode(Currency.codeOf(code))?.toDomain()
    override suspend fun upsertCurrency(currency: Currency) = currencyDao.upsert(currency.toEntity())
    override suspend fun setCurrencyEnabled(code: String, enabled: Boolean) =
        currencyDao.setEnabled(Currency.codeOf(code), enabled)

    override fun observePairs() = pairDao.observeAll().map { l -> l.map { it.toDomain() } }
    override suspend fun pairs() = pairDao.all().map { it.toDomain() }
    override suspend fun pair(id: String) = pairDao.byId(id)?.toDomain()
    override suspend fun pairByCurrencies(first: String, second: String) =
        pairDao.byCurrencies(Currency.codeOf(first), Currency.codeOf(second))?.toDomain()
    override suspend fun upsertPair(pair: CurrencyPair) = pairDao.upsert(pair.toEntity())
    override suspend fun setPairEnabled(id: String, enabled: Boolean) = pairDao.setEnabled(id, enabled)

    override fun observePairConfigurations() =
        pairConfigDao.observeAll().map { l -> l.map { it.toDomain() } }
    override suspend fun pairConfigurations() =
        pairConfigDao.all().map { it.toDomain() }
    override suspend fun pairConfiguration(pairId: String) =
        pairConfigDao.byPair(pairId)?.toDomain()
    override suspend fun upsertPairConfiguration(config: PairConfiguration) =
        pairConfigDao.upsert(config.toEntity())

    override fun observeSettings(): Flow<AppSettings> =
        settingsDao.observe().map { it?.toDomain() ?: AppSettings() }
    override suspend fun settings() = settingsDao.get()?.toDomain() ?: AppSettings()
    override suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        settingsDao.upsert(transform(settings()).toEntity())
    }
}

class RateRepositoryImpl(private val dao: ExchangeRateDao) : RateRepository {
    override fun observeRates(pairId: String) = dao.observeForPair(pairId).map { l -> l.map { it.toDomain() } }
    override suspend fun ratesForPair(pairId: String) = dao.forPair(pairId).map { it.toDomain() }
    override suspend fun rateAt(pairId: String, instant: Long) = dao.at(pairId, instant)?.toDomain()
    override suspend fun publishRate(rate: ExchangeRate, closeOpenWindows: Boolean) =
        dao.publish(rate.toEntity(), closeOpenWindows)
}

class OperationRepositoryImpl(private val dao: OperationDao) : OperationRepository {
    override fun observeOperations() = dao.observeAll().map { l -> l.map { it.toDomain() } }
    override fun observeOperation(id: String) = dao.observeById(id).map { it?.toDomain() }
    override suspend fun operations() = dao.all().map { it.toDomain() }
    override suspend fun operation(id: String) = dao.byId(id)?.toDomain()
    override suspend fun upsertOperation(operation: Operation) {
        // La versión optimista la gestiona la persistencia: cada escritura
        // incrementa el contador para detectar contexto obsoleto.
        val current = dao.byId(operation.id)
        val next = if (current == null) {
            operation.copy(version = 1)
        } else {
            operation.copy(version = current.version + 1)
        }
        // Las altas nuevas usan ABORT: un idempotencyKey duplicado nunca debe
        // reemplazar (borrar) la operación original.
        if (current == null) dao.insert(next.toEntity()) else dao.upsert(next.toEntity())
    }
    override suspend fun operationsByStatus(statuses: Set<OperationStatus>) =
        dao.byStatuses(statuses.map { it.name }).map { it.toDomain() }
    override suspend fun operationsForOwner(ownerId: String) =
        dao.forOwner(ownerId).map { it.toDomain() }
    override suspend fun findByIdempotencyKey(key: String) =
        dao.byIdempotencyKey(key)?.toDomain()
    override suspend fun operationsUsingRate(rateId: String) =
        dao.usingRate(rateId).map { it.toDomain() }
    override suspend fun countOperations() = dao.all().size.toLong()
}

class MovementRepositoryImpl(private val dao: MovementDao) : MovementRepository {
    override fun observeMovements() = dao.observeAll().map { l -> l.map { it.toDomain() } }
    override fun observeUnassociatedMovements() =
        dao.observeUnassociated().map { l -> l.map { it.toDomain() } }
    override fun observeMovement(id: String) = dao.observeById(id).map { it?.toDomain() }
    override suspend fun movements() = dao.all().map { it.toDomain() }
    override suspend fun movement(id: String) = dao.byId(id)?.toDomain()
    override suspend fun movementsForOperation(operationId: String) =
        dao.forOperation(operationId).map { it.toDomain() }
    override suspend fun unassociatedMovements() = dao.unassociated().map { it.toDomain() }
    override suspend fun upsertMovement(movement: Movement) = dao.upsert(movement.toEntity())
    override suspend fun findByIdempotencyKey(key: String) = dao.byIdempotencyKey(key)?.toDomain()

    override suspend fun balancesByCurrency(): Map<String, BigDecimal> {
        val result = mutableMapOf<String, BigDecimal>()
        for (entity in dao.confirmed()) {
            val m = entity.toDomain()
            val signed = if (m.direction == MovementDirection.INGRESO) m.amount.amount else m.amount.amount.negate()
            result[m.currencyCode] = (result[m.currencyCode] ?: BigDecimal.ZERO).add(signed)
        }
        return result
    }
}

class EvidenceRepositoryImpl(private val dao: EvidenceDao) : EvidenceRepository {
    override fun observeEvidences() = dao.observeAll().map { l -> l.map { it.toDomain() } }
    override fun observeEvidence(id: String) = dao.observeById(id).map { it?.toDomain() }
    override suspend fun evidences() = dao.all().map { it.toDomain() }
    override suspend fun evidence(id: String) = dao.byId(id)?.toDomain()
    override suspend fun evidencesForOperation(operationId: String) =
        dao.forOperation(operationId).map { it.toDomain() }
    override suspend fun evidencesForMovement(movementId: String) =
        dao.forMovement(movementId).map { it.toDomain() }
    override suspend fun upsertEvidence(evidence: Evidence) = dao.upsert(evidence.toEntity())
    override suspend fun findBySha256(sha256: String) = dao.bySha256(sha256).map { it.toDomain() }
    override suspend fun confirmedMovementIdsUsingSha256(sha256: String) =
        dao.confirmedMovementIdsWithSha256(sha256).filterNotNull().toSet()
}

class DestinationRepositoryImpl(private val dao: DestinationDao) : DestinationRepository {
    override fun observeDestinations() = dao.observeAll().map { l -> l.map { it.toDomain() } }
    override suspend fun destinations() = dao.all().map { it.toDomain() }
    override suspend fun destination(id: String) = dao.byId(id)?.toDomain()
    override suspend fun upsertDestination(destination: Destination) = dao.upsert(destination.toEntity())
    override suspend fun usableDestinationsFor(currencyCode: String, instant: Long) =
        dao.all().map { it.toDomain() }
            .filter { it.currencyCode == Currency.codeOf(currencyCode) && it.isUsableAt(instant) }
}

class IncidenceRepositoryImpl(private val dao: IncidenceDao) : IncidenceRepository {
    override fun observeIncidences() = dao.observeAll().map { l -> l.map { it.toDomain() } }
    override suspend fun incidences() = dao.all().map { it.toDomain() }
    override suspend fun openIncidencesFor(entityType: String, entityId: String) =
        dao.all().map { it.toDomain() }
            .filter { it.entityType == entityType && it.entityId == entityId && it.status != IncidenceStatus.RESUELTA && it.status != IncidenceStatus.DESCARTADA }
    override suspend fun upsertIncidence(incidence: Incidence) = dao.upsert(incidence.toEntity())
}

class SettlementRepositoryImpl(private val dao: SettlementDao) : SettlementRepository {
    override fun observeBatches() = dao.observeAll().map { l -> l.map { it.toDomain() } }
    override suspend fun batches() = dao.all().map { it.toDomain() }
    override suspend fun batch(id: String) = dao.batchById(id)?.toDomain()
    override suspend fun upsertBatch(batch: SettlementBatch) = dao.upsertBatch(batch.toEntity())
    override suspend fun itemsForBatch(batchId: String) = dao.itemsFor(batchId).map { it.toDomain() }
    override suspend fun upsertItem(item: SettlementBatchItem) = dao.upsertItem(item.toEntity())
    override suspend fun findItemByIdempotencyKey(key: String) = dao.itemByKey(key)?.toDomain()
    override suspend fun payoutsForOperation(operationId: String) =
        dao.payoutsForOperation(operationId).map { it.toDomain() }
    override suspend fun findPayoutByIdempotencyKey(key: String) = dao.payoutByKey(key)?.toDomain()
    override suspend fun upsertPayout(payout: PayoutRecord) = dao.upsertPayout(payout.toEntity())
    override suspend fun payouts() = dao.allPayouts().map { it.toDomain() }
}

class AuditRepositoryImpl(private val dao: AuditDao) : AuditRepository {
    override suspend fun append(event: AuditEvent) = dao.append(event.toEntity())
    override fun observeEvents(entityType: String, entityId: String) =
        dao.observeFor(entityType, entityId).map { l -> l.map { it.toDomain() } }
    override suspend fun eventsFor(entityType: String, entityId: String) =
        dao.forEntity(entityType, entityId).map { it.toDomain() }
    override suspend fun hasActorHistory(actorId: String) = dao.countByActor(actorId) > 0
}

class NotificationRepositoryImpl(private val dao: NotificationDao) : NotificationRepository {
    /** Publicador opcional de notificaciones del sistema (G-AUX-01). */
    var systemPoster: ((NotificationEntry) -> Unit)? = null
    override fun observeNotifications() = dao.observeAll().map { l -> l.map { it.toDomain() } }
    override suspend fun notifications() = dao.all().map { it.toDomain() }
    override suspend fun upsert(notification: NotificationEntry) {
        dao.upsert(notification.toEntity())
        runCatching { systemPoster?.invoke(notification) }
    }
    override suspend fun markRead(id: String) = dao.markRead(id)
    override suspend fun markAllRead() = dao.markAllRead()
}

class CajaRepositoryImpl(private val dao: CajaClosingDao) : CajaRepository {
    override fun observeClosings() = dao.observeAll().map { l -> l.map { it.toDomain() } }
    override suspend fun closings() = dao.all().map { it.toDomain() }
    override suspend fun upsertClosing(closing: CajaClosing) = dao.upsert(closing.toEntity())
}

class OperationNoteRepositoryImpl(private val dao: OperationNoteDao) : OperationNoteRepository {
    override fun observeNotesForOperation(operationId: String) =
        dao.observeForOperation(operationId).map { l -> l.map { it.toDomain() } }
    override suspend fun notesForOperation(operationId: String) =
        dao.forOperation(operationId).map { it.toDomain() }
    override suspend fun addNote(note: OperationNote) = dao.insert(note.toEntity())
}

class CounterpartyRepositoryImpl(private val dao: CounterpartyDao) : CounterpartyRepository {
    override fun observeCounterparties() =
        dao.observeAll().map { l -> l.map { it.toDomain() } }
    override suspend fun counterparties() = dao.all().map { it.toDomain() }
    override suspend fun counterparty(id: String) = dao.byId(id)?.toDomain()
    override suspend fun upsertCounterparty(counterparty: Counterparty) =
        dao.upsert(counterparty.toEntity())
    override suspend fun creditLimits() = dao.allCreditLimits().map { it.toDomain() }
    override suspend fun creditLimit(counterpartyId: String, currencyCode: String) =
        dao.creditLimit(counterpartyId, currencyCode)?.toDomain()
    override suspend fun upsertCreditLimit(limit: CounterpartyCreditLimit) =
        dao.upsertCreditLimit(limit.toEntity())
    override suspend fun deleteCreditLimit(counterpartyId: String, currencyCode: String) =
        dao.deleteCreditLimit(counterpartyId, currencyCode)
}

class OutboxRepositoryImpl(
    private val db: TuCambioDatabase,
) : OutboxRepository {
    private val dao get() = db.outboxDao()
    private val remoteIdDao get() = db.remoteIdMapDao()

    override suspend fun pending() = dao.pending().map { it.toDomain() }
    override suspend fun pendingForOrganization(organizationId: String) =
        dao.pendingForOrg(organizationId).map { it.toDomain() }
    override fun observeAll(): Flow<List<OutboxEntry>> =
        dao.observeAll().map { l -> l.map { it.toDomain() } }
    override suspend fun all() = dao.all().map { it.toDomain() }
    override suspend fun byId(id: String) = dao.byId(id)?.toDomain()
    override suspend fun findByIdempotencyKey(key: String) =
        dao.byIdempotencyKey(key)?.toDomain()
    override suspend fun entriesDependingOn(idempotencyKey: String) =
        dao.dependingOn("%\"$idempotencyKey\"%").map { it.toDomain() }
    override suspend fun remoteId(entityType: String, localId: String, organizationId: String) =
        remoteIdDao.find(entityType, localId, organizationId)?.remoteId
    override suspend fun localIdForRemote(entityType: String, remoteId: String, organizationId: String) =
        remoteIdDao.findByRemote(entityType, remoteId, organizationId)?.localId
    override suspend fun recordRemoteMapping(mapping: RemoteIdMapping) =
        remoteIdDao.upsert(mapping.toEntity())

    override suspend fun enqueue(entry: OutboxEntry): OutboxEntry {
        require(entry.idempotencyKey.isNotBlank()) { "El comando requiere clave de idempotencia" }
        dao.byIdempotencyKey(entry.idempotencyKey)?.let { existing ->
            require(
                existing.commandType == entry.commandType &&
                    existing.endpoint == entry.endpoint &&
                    existing.payloadJson == entry.payloadJson &&
                    existing.organizationId == entry.organizationId
            ) { "La clave de idempotencia ya fue utilizada con otro contenido" }
            return existing.toDomain()
        }
        dao.insert(entry.toEntity())
        return entry
    }

    override suspend fun markSent(id: String, remoteMapping: RemoteIdMapping?) {
        val entry = dao.byId(id) ?: return
        db.withTransaction {
            dao.updateState(id, OutboxStatus.SENT.name,
                entry.attempts, null, System.currentTimeMillis())
            if (remoteMapping != null) {
                remoteIdDao.upsert(remoteMapping.toEntity())
            }
        }
    }

    override suspend fun markRetry(id: String, attempts: Int, lastError: String?) =
        dao.updateState(id, OutboxStatus.PENDING.name, attempts, lastError?.take(500), System.currentTimeMillis())

    override suspend fun markFailed(id: String, lastError: String?) =
        dao.updateState(id, OutboxStatus.FAILED.name, Int.MAX_VALUE, lastError?.take(500), System.currentTimeMillis())

    override suspend fun markBlocked(id: String, lastError: String?) =
        dao.updateState(id, OutboxStatus.BLOCKED.name,
            dao.byId(id)?.attempts ?: 0, lastError?.take(500), System.currentTimeMillis())

    override suspend fun markDiscarded(id: String, reason: String) =
        dao.updateState(id, OutboxStatus.DISCARDED.name,
            Int.MAX_VALUE, reason.take(500), System.currentTimeMillis())

    override suspend fun markDiscardedCascade(id: String, reason: String, cascadeOfKey: String) =
        dao.markCascadeDiscarded(id, reason.take(500), cascadeOfKey, System.currentTimeMillis())

    override suspend fun restoreDiscarded(id: String) =
        dao.restoreDiscarded(id, System.currentTimeMillis())

    override suspend fun adoptUnassigned(actorProfileId: String, organizationId: String): Int =
        dao.adoptUnassigned(organizationId, actorProfileId, System.currentTimeMillis())

    override suspend fun editPayloadIfUnsent(idempotencyKey: String, newPayloadJson: String): PayloadEditResult {
        val entry = dao.byIdempotencyKey(idempotencyKey) ?: return PayloadEditResult.NOT_FOUND
        // DISCARDED nunca se enviará: equivale a "sin entrada" para la
        // edición local (el cambio queda solo local, como antes del envío).
        if (entry.status == OutboxStatus.DISCARDED.name) return PayloadEditResult.NOT_FOUND
        val editable = entry.status in setOf(
            OutboxStatus.PENDING.name, OutboxStatus.BLOCKED.name, OutboxStatus.FAILED.name,
        ) && entry.attempts == 0
        if (!editable) return PayloadEditResult.LOCKED
        dao.updatePayload(
            entry.id, newPayloadJson,
            if (entry.status == OutboxStatus.FAILED.name) OutboxStatus.PENDING.name else entry.status,
            System.currentTimeMillis(),
        )
        return PayloadEditResult.REPLACED
    }

    override suspend fun retry(id: String) =
        dao.updateState(id, OutboxStatus.PENDING.name, 0, null, System.currentTimeMillis())

    override suspend fun unblockDependents(idempotencyKey: String) {
        entriesDependingOn(idempotencyKey)
            .filter { it.status == OutboxStatus.BLOCKED }
            .forEach { retry(it.id) }
    }
}
