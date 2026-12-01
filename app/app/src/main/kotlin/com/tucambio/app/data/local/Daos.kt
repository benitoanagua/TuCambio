package com.tucambio.app.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

// ── Catálogo ─────────────────────────────────────────────────────────

@Dao
interface CurrencyDao {
    @Query("SELECT * FROM currencies ORDER BY code") fun observeAll(): Flow<List<CurrencyEntity>>
    @Query("SELECT * FROM currencies ORDER BY code") suspend fun all(): List<CurrencyEntity>
    @Query("SELECT * FROM currencies WHERE code = :code") suspend fun byCode(code: String): CurrencyEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(entity: CurrencyEntity)
    @Query("UPDATE currencies SET enabled = :enabled WHERE code = :code") suspend fun setEnabled(code: String, enabled: Boolean)
}

@Dao
interface PairDao {
    @Query("SELECT * FROM currency_pairs ORDER BY baseCurrencyCode, quoteCurrencyCode") fun observeAll(): Flow<List<CurrencyPairEntity>>
    @Query("SELECT * FROM currency_pairs ORDER BY baseCurrencyCode, quoteCurrencyCode") suspend fun all(): List<CurrencyPairEntity>
    @Query("SELECT * FROM currency_pairs WHERE id = :id") suspend fun byId(id: String): CurrencyPairEntity?
    @Query("SELECT * FROM currency_pairs WHERE (baseCurrencyCode = :a AND quoteCurrencyCode = :b) OR (baseCurrencyCode = :b AND quoteCurrencyCode = :a) LIMIT 1")
    suspend fun byCurrencies(a: String, b: String): CurrencyPairEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(entity: CurrencyPairEntity)
    @Query("UPDATE currency_pairs SET enabled = :enabled WHERE id = :id") suspend fun setEnabled(id: String, enabled: Boolean)
}

@Dao
interface PairConfigurationDao {
    @Query("SELECT * FROM pair_configurations") fun observeAll(): Flow<List<PairConfigurationEntity>>
    @Query("SELECT * FROM pair_configurations") suspend fun all(): List<PairConfigurationEntity>
    @Query("SELECT * FROM pair_configurations WHERE pairId = :pairId") suspend fun byPair(pairId: String): PairConfigurationEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(entity: PairConfigurationEntity)
}

@Dao
interface AppSettingsDao {
    @Query("SELECT * FROM app_settings WHERE `key` = 'app'") fun observe(): Flow<AppSettingsEntity?>
    @Query("SELECT * FROM app_settings WHERE `key` = 'app'") suspend fun get(): AppSettingsEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(entity: AppSettingsEntity)
}

// ── Tasas ────────────────────────────────────────────────────────────

@Dao
interface ExchangeRateDao {
    @Query("SELECT * FROM exchange_rates WHERE pairId = :pairId ORDER BY validFrom DESC") fun observeForPair(pairId: String): Flow<List<ExchangeRateEntity>>
    @Query("SELECT * FROM exchange_rates WHERE pairId = :pairId ORDER BY validFrom DESC") suspend fun forPair(pairId: String): List<ExchangeRateEntity>
    @Query("SELECT * FROM exchange_rates WHERE pairId = :pairId AND validFrom <= :instant AND (validUntil IS NULL OR validUntil > :instant) ORDER BY validFrom DESC LIMIT 1")
    suspend fun at(pairId: String, instant: Long): ExchangeRateEntity?
    @Query("SELECT * FROM exchange_rates WHERE pairId = :pairId AND validUntil IS NULL") suspend fun openForPair(pairId: String): List<ExchangeRateEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(entity: ExchangeRateEntity)
    @Query("UPDATE exchange_rates SET validUntil = :validUntil WHERE id = :id") suspend fun closeWindow(id: String, validUntil: Long)
    @Transaction
    suspend fun publish(newRate: ExchangeRateEntity, closeOpen: Boolean = true) {
        if (closeOpen) {
            for (open in openForPair(newRate.pairId)) {
                closeWindow(open.id, newRate.validFrom)
            }
        }
        upsert(newRate)
    }
}

// ── Operaciones ──────────────────────────────────────────────────────

@Dao
interface OperationDao {
    @Query("SELECT * FROM operations ORDER BY createdAt DESC") fun observeAll(): Flow<List<OperationEntity>>
    @Query("SELECT * FROM operations WHERE id = :id") fun observeById(id: String): Flow<OperationEntity?>
    @Query("SELECT * FROM operations ORDER BY createdAt DESC") suspend fun all(): List<OperationEntity>
    @Query("SELECT * FROM operations WHERE id = :id") suspend fun byId(id: String): OperationEntity?
    @Query("SELECT * FROM operations WHERE status IN (:statuses)") suspend fun byStatuses(statuses: List<String>): List<OperationEntity>
    @Query("SELECT * FROM operations WHERE ownerId = :ownerId") suspend fun forOwner(ownerId: String): List<OperationEntity>
    @Query("SELECT * FROM operations WHERE idempotencyKey = :key LIMIT 1") suspend fun byIdempotencyKey(key: String): OperationEntity?
    @Query("SELECT * FROM operations WHERE appliedRateId = :rateId") suspend fun usingRate(rateId: String): List<OperationEntity>
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(entity: OperationEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(entity: OperationEntity)
}

// ── Movimientos ──────────────────────────────────────────────────────

@Dao
interface MovementDao {
    @Query("SELECT * FROM movements ORDER BY effectiveAt DESC") fun observeAll(): Flow<List<MovementEntity>>
    @Query("SELECT * FROM movements WHERE id = :id") fun observeById(id: String): Flow<MovementEntity?>
    @Query("SELECT * FROM movements ORDER BY effectiveAt DESC") suspend fun all(): List<MovementEntity>
    @Query("SELECT * FROM movements WHERE id = :id") suspend fun byId(id: String): MovementEntity?
    @Query("SELECT * FROM movements WHERE operationId = :operationId ORDER BY effectiveAt") suspend fun forOperation(operationId: String): List<MovementEntity>
    @Query("SELECT * FROM movements WHERE operationId IS NULL") suspend fun unassociated(): List<MovementEntity>
    @Query("SELECT * FROM movements WHERE operationId IS NULL ORDER BY effectiveAt DESC") fun observeUnassociated(): Flow<List<MovementEntity>>
    @Query("SELECT * FROM movements WHERE idempotencyKey = :key LIMIT 1") suspend fun byIdempotencyKey(key: String): MovementEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(entity: MovementEntity)

    // Los saldos se calculan en Kotlin con BigDecimal (exactitud monetaria);
    // SQLite REAL no es aceptable para dinero.
    @Query("SELECT * FROM movements WHERE status = 'CONFIRMADO'")
    suspend fun confirmed(): List<MovementEntity>
}

// ── Evidencias ───────────────────────────────────────────────────────

@Dao
interface EvidenceDao {
    @Query("SELECT * FROM evidences ORDER BY uploadedAt DESC") fun observeAll(): Flow<List<EvidenceEntity>>
    @Query("SELECT * FROM evidences WHERE id = :id") fun observeById(id: String): Flow<EvidenceEntity?>
    @Query("SELECT * FROM evidences ORDER BY uploadedAt DESC") suspend fun all(): List<EvidenceEntity>
    @Query("SELECT * FROM evidences WHERE id = :id") suspend fun byId(id: String): EvidenceEntity?
    @Query("SELECT * FROM evidences WHERE operationId = :operationId") suspend fun forOperation(operationId: String): List<EvidenceEntity>
    @Query("SELECT * FROM evidences WHERE movementId = :movementId") suspend fun forMovement(movementId: String): List<EvidenceEntity>
    @Query("SELECT * FROM evidences WHERE sha256 = :sha256") suspend fun bySha256(sha256: String): List<EvidenceEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(entity: EvidenceEntity)

    @Query("""
        SELECT DISTINCT e.movementId FROM evidences e
        JOIN movements m ON m.id = e.movementId
        WHERE e.sha256 = :sha256 AND m.status = 'CONFIRMADO'
    """)
    suspend fun confirmedMovementIdsWithSha256(sha256: String): List<String?>
}

// ── Destinos ─────────────────────────────────────────────────────────

@Dao
interface DestinationDao {
    @Query("SELECT * FROM destinations ORDER BY label") fun observeAll(): Flow<List<DestinationEntity>>
    @Query("SELECT * FROM destinations ORDER BY label") suspend fun all(): List<DestinationEntity>
    @Query("SELECT * FROM destinations WHERE id = :id") suspend fun byId(id: String): DestinationEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(entity: DestinationEntity)
}

// ── Incidencias ──────────────────────────────────────────────────────

@Dao
interface IncidenceDao {
    @Query("SELECT * FROM incidences ORDER BY createdAt DESC") fun observeAll(): Flow<List<IncidenceEntity>>
    @Query("SELECT * FROM incidences ORDER BY createdAt DESC") suspend fun all(): List<IncidenceEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(entity: IncidenceEntity)
}

// ── Auditoría ────────────────────────────────────────────────────────

@Dao
interface AuditDao {
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun append(entity: AuditEventEntity)
    @Query("SELECT * FROM audit_events WHERE entityType = :type AND entityId = :id ORDER BY at") fun observeFor(type: String, id: String): Flow<List<AuditEventEntity>>
    @Query("SELECT * FROM audit_events WHERE entityType = :type AND entityId = :id ORDER BY at") suspend fun forEntity(type: String, id: String): List<AuditEventEntity>
    @Query("SELECT COUNT(*) FROM audit_events WHERE actorId = :actorId")
    suspend fun countByActor(actorId: String): Int
}

// ── Liquidaciones ────────────────────────────────────────────────────

@Dao
interface SettlementDao {
    @Query("SELECT * FROM settlement_batches ORDER BY createdAt DESC") fun observeAll(): Flow<List<SettlementBatchEntity>>
    @Query("SELECT * FROM settlement_batches ORDER BY createdAt DESC") suspend fun all(): List<SettlementBatchEntity>
    @Query("SELECT * FROM settlement_batches WHERE id = :id") suspend fun batchById(id: String): SettlementBatchEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertBatch(entity: SettlementBatchEntity)

    @Query("SELECT * FROM settlement_batch_items WHERE batchId = :batchId") suspend fun itemsFor(batchId: String): List<SettlementBatchItemEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertItem(entity: SettlementBatchItemEntity)
    @Query("SELECT * FROM settlement_batch_items WHERE idempotencyKey = :key LIMIT 1") suspend fun itemByKey(key: String): SettlementBatchItemEntity?

    @Query("SELECT * FROM payouts ORDER BY registeredAt DESC") suspend fun allPayouts(): List<PayoutEntity>
    @Query("SELECT * FROM payouts WHERE operationId = :operationId") suspend fun payoutsForOperation(operationId: String): List<PayoutEntity>
    @Query("SELECT * FROM payouts WHERE idempotencyKey = :key LIMIT 1") suspend fun payoutByKey(key: String): PayoutEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertPayout(entity: PayoutEntity)
}

// ── Notificaciones / caja ────────────────────────────────────────────

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notifications ORDER BY createdAt DESC") fun observeAll(): Flow<List<NotificationEntity>>
    @Query("SELECT * FROM notifications ORDER BY createdAt DESC") suspend fun all(): List<NotificationEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(entity: NotificationEntity)
    @Query("UPDATE notifications SET read = 1 WHERE id = :id") suspend fun markRead(id: String)
    @Query("UPDATE notifications SET read = 1") suspend fun markAllRead()
}

@Dao
interface CajaClosingDao {
    @Query("SELECT * FROM caja_closings ORDER BY closedAt DESC") fun observeAll(): Flow<List<CajaClosingEntity>>
    @Query("SELECT * FROM caja_closings ORDER BY closedAt DESC") suspend fun all(): List<CajaClosingEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(entity: CajaClosingEntity)
}

// ── Notas de operación (append-only) ─────────────────────────────────

@Dao
interface OperationNoteDao {
    @Query("SELECT * FROM operation_notes WHERE operationId = :operationId ORDER BY createdAt, id")
    fun observeForOperation(operationId: String): Flow<List<OperationNoteEntity>>
    @Query("SELECT * FROM operation_notes WHERE operationId = :operationId ORDER BY createdAt, id")
    suspend fun forOperation(operationId: String): List<OperationNoteEntity>
    // Solo inserción: el hilo es append-only, sin update ni delete.
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(entity: OperationNoteEntity)
}

@Dao
interface UserProfileDao {
    @Query("SELECT * FROM user_profiles ORDER BY createdAt")
    fun observeAll(): Flow<List<UserProfileEntity>>
    @Query("SELECT * FROM user_profiles ORDER BY createdAt")
    suspend fun all(): List<UserProfileEntity>
    @Query("SELECT * FROM user_profiles WHERE id = :id")
    suspend fun byId(id: String): UserProfileEntity?
    @Query("SELECT COUNT(*) FROM user_profiles")
    suspend fun count(): Int
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: UserProfileEntity)
    @Query("DELETE FROM user_profiles WHERE id = :id")
    suspend fun delete(id: String)
}

// ── Organización remota y membresías (D02) ───────────────────────────

@Dao
interface OrganizationDao {
    @Query("SELECT * FROM organizations ORDER BY name")
    fun observeAll(): Flow<List<OrganizationEntity>>
    @Query("SELECT * FROM organizations")
    suspend fun all(): List<OrganizationEntity>
    @Query("SELECT * FROM organizations WHERE id = :id")
    suspend fun byId(id: String): OrganizationEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: OrganizationEntity)
}

@Dao
interface OrganizationMembershipDao {
    @Query("SELECT * FROM organization_memberships WHERE remoteUserId = :remoteUserId ORDER BY organizationId")
    fun observeForUser(remoteUserId: String): Flow<List<OrganizationMembershipEntity>>
    @Query("SELECT * FROM organization_memberships WHERE remoteUserId = :remoteUserId")
    suspend fun forUser(remoteUserId: String): List<OrganizationMembershipEntity>
    @Query("SELECT * FROM organization_memberships WHERE organizationId = :organizationId AND remoteUserId = :remoteUserId")
    suspend fun forOrgAndUser(organizationId: String, remoteUserId: String): OrganizationMembershipEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: OrganizationMembershipEntity)
    @Query("DELETE FROM organization_memberships WHERE id = :id")
    suspend fun delete(id: String)
}

// ── Contrapartes y configuración por organización ────────────────────

@Dao
interface CounterpartyDao {
    @Query("SELECT * FROM counterparties ORDER BY name")
    fun observeAll(): Flow<List<CounterpartyEntity>>
    @Query("SELECT * FROM counterparties ORDER BY name")
    suspend fun all(): List<CounterpartyEntity>
    @Query("SELECT * FROM counterparties WHERE id = :id")
    suspend fun byId(id: String): CounterpartyEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CounterpartyEntity)
    @Query("SELECT * FROM counterparty_credit_limits")
    suspend fun allCreditLimits(): List<CounterpartyCreditLimitEntity>
    @Query("SELECT * FROM counterparty_credit_limits WHERE counterpartyId = :counterpartyId AND currencyCode = :currencyCode")
    suspend fun creditLimit(counterpartyId: String, currencyCode: String): CounterpartyCreditLimitEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCreditLimit(entity: CounterpartyCreditLimitEntity)
    @Query("DELETE FROM counterparty_credit_limits WHERE counterpartyId = :counterpartyId AND currencyCode = :currencyCode")
    suspend fun deleteCreditLimit(counterpartyId: String, currencyCode: String)
}

@Dao
interface OrganizationSettingsDao {
    @Query("SELECT * FROM organization_settings WHERE organizationId = :organizationId")
    suspend fun byOrg(organizationId: String): OrganizationSettingsEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: OrganizationSettingsEntity)
}

// ── Outbox de sincronización ─────────────────────────────────────────

@Dao
interface OutboxDao {
    /** PENDING y BLOCKED son evaluables en cada despacho (ADR-017). */
    @Query("SELECT * FROM outbox_entries WHERE status IN ('PENDING','BLOCKED') ORDER BY createdAt")
    suspend fun pending(): List<OutboxEntryEntity>
    @Query("SELECT * FROM outbox_entries WHERE status IN ('PENDING','BLOCKED') AND organizationId = :orgId ORDER BY createdAt")
    suspend fun pendingForOrg(orgId: String): List<OutboxEntryEntity>
    @Query("SELECT * FROM outbox_entries ORDER BY createdAt")
    suspend fun all(): List<OutboxEntryEntity>
    @Query("SELECT * FROM outbox_entries ORDER BY createdAt")
    fun observeAll(): kotlinx.coroutines.flow.Flow<List<OutboxEntryEntity>>
    @Query("SELECT * FROM outbox_entries WHERE idempotencyKey = :key LIMIT 1")
    suspend fun byIdempotencyKey(key: String): OutboxEntryEntity?
    @Query("SELECT * FROM outbox_entries WHERE id = :id")
    suspend fun byId(id: String): OutboxEntryEntity?
    /** Hijos que declaran la clave de idempotencia dada como dependencia (ADR-017). */
    @Query("SELECT * FROM outbox_entries WHERE dependsOnKeys LIKE :pattern")
    suspend fun dependingOn(pattern: String): List<OutboxEntryEntity>
    /** Solo inserción: el outbox es append-only; el estado se actualiza por update acotado. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: OutboxEntryEntity)
    @Query("UPDATE outbox_entries SET status = :status, attempts = :attempts, lastError = :lastError, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateState(id: String, status: String, attempts: Int, lastError: String?, updatedAt: Long)
    /** ADR-020: adopta entradas sin organización del perfil verificado o legadas sin actor. Devuelve el conteo. */
    @Query(
        "UPDATE outbox_entries SET organizationId = :orgId, updatedAt = :updatedAt " +
            "WHERE organizationId IS NULL AND (actorProfileId = :actorProfileId OR actorProfileId IS NULL)"
    )
    suspend fun adoptUnassigned(orgId: String, actorProfileId: String, updatedAt: Long): Int
    /** ADR-022: reemplaza el payload conservando la clave de idempotencia. */
    @Query("UPDATE outbox_entries SET payloadJson = :payloadJson, status = :status, lastError = NULL, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updatePayload(id: String, payloadJson: String, status: String, updatedAt: Long)
    /** ADR-021: descarte en cascada con referencia al padre que la originó. */
    @Query("UPDATE outbox_entries SET status = 'DISCARDED', lastError = :lastError, discardedByCascadeOf = :cascadeOfKey, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markCascadeDiscarded(id: String, lastError: String, cascadeOfKey: String, updatedAt: Long)
    /** ADR-021: restaura una entrada descartada (manual o en cascada). */
    @Query("UPDATE outbox_entries SET status = 'PENDING', attempts = 0, lastError = NULL, discardedByCascadeOf = NULL, updatedAt = :updatedAt WHERE id = :id")
    suspend fun restoreDiscarded(id: String, updatedAt: Long)
}

// ── Mapa de ids locales → remotos (ADR-017) ──────────────────────────

@Dao
interface RemoteIdMapDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: RemoteIdMapEntity)
    @Query("SELECT * FROM remote_id_map WHERE entityType = :entityType AND localId = :localId AND organizationId = :organizationId")
    suspend fun find(entityType: String, localId: String, organizationId: String): RemoteIdMapEntity?
    @Query("SELECT * FROM remote_id_map WHERE entityType = :entityType AND remoteId = :remoteId AND organizationId = :organizationId")
    suspend fun findByRemote(entityType: String, remoteId: String, organizationId: String): RemoteIdMapEntity?
    @Query("SELECT COUNT(*) FROM remote_id_map")
    suspend fun count(): Int
}
