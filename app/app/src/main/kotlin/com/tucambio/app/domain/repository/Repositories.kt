package com.tucambio.app.domain.repository

import com.tucambio.app.domain.model.*
import kotlinx.coroutines.flow.Flow

/** Catálogo de monedas, pares y su configuración. */
interface CatalogRepository {
    fun observeCurrencies(): Flow<List<Currency>>
    suspend fun currencies(): List<Currency>
    suspend fun currency(code: String): Currency?
    suspend fun upsertCurrency(currency: Currency)
    suspend fun setCurrencyEnabled(code: String, enabled: Boolean)

    fun observePairs(): Flow<List<CurrencyPair>>
    suspend fun pairs(): List<CurrencyPair>
    suspend fun pair(id: String): CurrencyPair?
    suspend fun pairByCurrencies(first: String, second: String): CurrencyPair?
    suspend fun upsertPair(pair: CurrencyPair)
    suspend fun setPairEnabled(id: String, enabled: Boolean)

    fun observePairConfigurations(): Flow<List<PairConfiguration>>
    suspend fun pairConfigurations(): List<PairConfiguration>
    suspend fun pairConfiguration(pairId: String): PairConfiguration?
    suspend fun upsertPairConfiguration(config: PairConfiguration)

    fun observeSettings(): Flow<AppSettings>
    suspend fun settings(): AppSettings
    suspend fun updateSettings(transform: (AppSettings) -> AppSettings)
}

/** Tasas históricas inmutables. */
interface RateRepository {
    fun observeRates(pairId: String): Flow<List<ExchangeRate>>
    suspend fun ratesForPair(pairId: String): List<ExchangeRate>
    suspend fun rateAt(pairId: String, instant: Long): ExchangeRate?
    /**
     * Publica una tasa nueva. Si [closeOpenWindows] es true cierra las
     * ventanas abiertas del par en `validFrom` (tasa vigente nueva);
     * si es false inserta una ventana acotada sin tocar las abiertas.
     * Atómico.
     */
    suspend fun publishRate(rate: ExchangeRate, closeOpenWindows: Boolean = true)
}

/** Operaciones. */
interface OperationRepository {
    fun observeOperations(): Flow<List<Operation>>
    fun observeOperation(id: String): Flow<Operation?>
    suspend fun operations(): List<Operation>
    suspend fun operation(id: String): Operation?
    suspend fun upsertOperation(operation: Operation)
    /** Operaciones que ya aplicaron esta tasa (la ventana no puede cerrarse). */
    suspend fun operationsUsingRate(rateId: String): List<Operation>
    suspend fun operationsByStatus(statuses: Set<OperationStatus>): List<Operation>
    suspend fun operationsForOwner(ownerId: String): List<Operation>
    suspend fun findByIdempotencyKey(key: String): Operation?
    /** Conteo de operaciones con idempotency key (operaciones usan id propio UUID). */
    suspend fun countOperations(): Long
}

/** Movimientos (libro de hechos externos + ajustes). */
interface MovementRepository {
    fun observeMovements(): Flow<List<Movement>>
    fun observeUnassociatedMovements(): Flow<List<Movement>>
    fun observeMovement(id: String): Flow<Movement?>
    suspend fun movements(): List<Movement>
    suspend fun movement(id: String): Movement?
    suspend fun movementsForOperation(operationId: String): List<Movement>
    suspend fun unassociatedMovements(): List<Movement>
    suspend fun upsertMovement(movement: Movement)
    /** Saldos por moneda: suma de INGRESO - EGRESO de movimientos CONFIRMADOS. */
    suspend fun balancesByCurrency(): Map<String, java.math.BigDecimal>
    suspend fun findByIdempotencyKey(key: String): Movement?
}

/** Evidencias documentales. */
interface EvidenceRepository {
    fun observeEvidences(): Flow<List<Evidence>>
    fun observeEvidence(id: String): Flow<Evidence?>
    suspend fun evidences(): List<Evidence>
    suspend fun evidence(id: String): Evidence?
    suspend fun evidencesForOperation(operationId: String): List<Evidence>
    suspend fun evidencesForMovement(movementId: String): List<Evidence>
    suspend fun upsertEvidence(evidence: Evidence)
    suspend fun findBySha256(sha256: String): List<Evidence>
    suspend fun confirmedMovementIdsUsingSha256(sha256: String): Set<String>
}

/** Canales/destinos de pago. */
interface DestinationRepository {
    fun observeDestinations(): Flow<List<Destination>>
    suspend fun destinations(): List<Destination>
    suspend fun destination(id: String): Destination?
    suspend fun upsertDestination(destination: Destination)
    suspend fun usableDestinationsFor(currencyCode: String, instant: Long): List<Destination>
}

/** Incidencias. */
interface IncidenceRepository {
    fun observeIncidences(): Flow<List<Incidence>>
    suspend fun incidences(): List<Incidence>
    suspend fun openIncidencesFor(entityType: String, entityId: String): List<Incidence>
    suspend fun upsertIncidence(incidence: Incidence)
}

/** Lotes y payouts de liquidación. */
interface SettlementRepository {
    fun observeBatches(): Flow<List<SettlementBatch>>
    suspend fun batches(): List<SettlementBatch>
    suspend fun batch(id: String): SettlementBatch?
    suspend fun upsertBatch(batch: SettlementBatch)
    suspend fun itemsForBatch(batchId: String): List<SettlementBatchItem>
    suspend fun upsertItem(item: SettlementBatchItem)
    suspend fun findItemByIdempotencyKey(key: String): SettlementBatchItem?
    suspend fun payoutsForOperation(operationId: String): List<PayoutRecord>
    suspend fun findPayoutByIdempotencyKey(key: String): PayoutRecord?
    suspend fun upsertPayout(payout: PayoutRecord)
    suspend fun payouts(): List<PayoutRecord>
}

/** Auditoría append-only. */
interface AuditRepository {
    suspend fun append(event: AuditEvent)
    fun observeEvents(entityType: String, entityId: String): Flow<List<AuditEvent>>
    suspend fun eventsFor(entityType: String, entityId: String): List<AuditEvent>
    /** true si el actor tiene eventos de auditoría (historial irreversible). */
    suspend fun hasActorHistory(actorId: String): Boolean
}

/** Notificaciones locales. */
interface NotificationRepository {
    fun observeNotifications(): Flow<List<NotificationEntry>>
    suspend fun notifications(): List<NotificationEntry>
    suspend fun upsert(notification: NotificationEntry)
    suspend fun markRead(id: String)
    suspend fun markAllRead()
}

/** Cierres de caja. */
interface CajaRepository {
    fun observeClosings(): Flow<List<CajaClosing>>
    suspend fun closings(): List<CajaClosing>
    suspend fun upsertClosing(closing: CajaClosing)
}

/** Notas del hilo de una operación. Append-only: solo inserción. */
interface OperationNoteRepository {
    fun observeNotesForOperation(operationId: String): Flow<List<OperationNote>>
    suspend fun notesForOperation(operationId: String): List<OperationNote>
    suspend fun addNote(note: OperationNote)
}

/** Almacenamiento local de archivos de evidencia (privado, offline). */
interface EvidenceFileStore {
    /** Persiste bytes y devuelve la ruta relativa de almacenamiento. */
    suspend fun save(fileName: String, bytes: ByteArray): String
    suspend fun read(storagePath: String): ByteArray
    suspend fun delete(storagePath: String)
    /**
     * G-EVI-03: nombres de archivos almacenados que no están referenciados
     * por ninguna evidencia y cuya última modificación es anterior a
     * `olderThanMs`. Solo se reportan huérfanos antiguos para no borrar un
     * archivo recién guardado antes de su registro en Room.
     */
    suspend fun orphanedFiles(referenced: Set<String>, olderThanMs: Long): List<String>
}

/** Perfiles de usuario locales persistidos (identidad local, PR-21). */
interface ProfileRepository {
    fun observeSelectedProfileId(): Flow<String?>
    suspend fun selectedProfileId(): String?
    suspend fun selectProfile(id: String?)
    fun observeProfiles(): Flow<List<UserProfile>>
    suspend fun profiles(): List<UserProfile>
    suspend fun profile(id: String): UserProfile?
    suspend fun upsertProfile(profile: UserProfile)
    suspend fun deleteProfile(id: String)
    /** PIN local: perfil activo + PIN configurado y coincidente. */
    suspend fun authenticate(profileId: String, pin: String?): Boolean
    /** Vínculo explícito de identidad Auth; no concede permisos de tenant. */
    suspend fun linkRemoteIdentity(profileId: String, remoteUserId: String)
    suspend fun remoteIdentityFor(profileId: String): String?
    fun observeRemoteIdentity(profileId: String): Flow<String?>
    /** Desvincula la identidad remota del perfil (no borra la sesión remota). */
    suspend fun unlinkRemoteIdentity(profileId: String)
}

/**
 * Organizaciones remotas (tenants) y membresías cacheadas localmente (D02).
 * La caché es una copia de lectura: la autoridad es siempre el servidor.
 * La selección de organización activa es preferencia local, no permiso.
 */
interface OrganizationRepository {
    fun observeOrganizations(): Flow<List<Organization>>
    suspend fun organizations(): List<Organization>
    suspend fun organization(id: String): Organization?
    suspend fun upsertOrganization(organization: Organization)

    fun observeMemberships(remoteUserId: String): Flow<List<OrganizationMembership>>
    suspend fun membershipsFor(remoteUserId: String): List<OrganizationMembership>
    suspend fun membership(organizationId: String, remoteUserId: String): OrganizationMembership?
    suspend fun upsertMembership(membership: OrganizationMembership)
    suspend fun deleteMembership(id: String)

    /** Organización activa seleccionada por perfil (preferencia local). */
    fun observeActiveOrganizationId(profileId: String): Flow<String?>
    suspend fun activeOrganizationId(profileId: String): String?
    suspend fun selectActiveOrganization(profileId: String, organizationId: String?)

    /**
     * Configuración local por organización (ADR-013): horas de expiración de
     * operaciones. null = hereda el defecto global de AppSettings (24 h).
     * No es caché remota: la sincronización de membresías no la toca.
     */
    suspend fun operationTtlHours(organizationId: String): Long?
    suspend fun setOperationTtlHours(organizationId: String, hours: Long?)
}

/** Contrapartes comerciales: sucursales, casas y socios (ADR-007). */
interface CounterpartyRepository {
    fun observeCounterparties(): Flow<List<Counterparty>>
    suspend fun counterparties(): List<Counterparty>
    suspend fun counterparty(id: String): Counterparty?
    suspend fun upsertCounterparty(counterparty: Counterparty)
    suspend fun creditLimits(): List<CounterpartyCreditLimit>
    suspend fun creditLimit(counterpartyId: String, currencyCode: String): CounterpartyCreditLimit?
    suspend fun upsertCreditLimit(limit: CounterpartyCreditLimit)
    suspend fun deleteCreditLimit(counterpartyId: String, currencyCode: String)
}

/**
 * Outbox durable de comandos (PR-31/ADR-004): encolado en la misma
 * transacción que el cambio local; el dispatcher los envía al backend.
 */
interface OutboxRepository {
    /** Entradas evaluables por el dispatcher: PENDING y BLOCKED, por createdAt. */
    suspend fun pending(): List<OutboxEntry>
    suspend fun pendingForOrganization(organizationId: String): List<OutboxEntry>
    fun observeAll(): Flow<List<OutboxEntry>>
    suspend fun all(): List<OutboxEntry>
    suspend fun byId(id: String): OutboxEntry?
    suspend fun findByIdempotencyKey(key: String): OutboxEntry?
    /** Entradas que declaran `idempotencyKey` como dependencia (ADR-017). */
    suspend fun entriesDependingOn(idempotencyKey: String): List<OutboxEntry>
    /** Id remoto confirmado por el servidor para (entityType, localId, org); null si no existe. */
    suspend fun remoteId(entityType: String, localId: String, organizationId: String): String?
    /** Id local registrado para (entityType, remoteId, org); null si no existe (ADR-026 pull). */
    suspend fun localIdForRemote(entityType: String, remoteId: String, organizationId: String): String?
    /** Persiste un mapeo local→remoto (usado por el pull, ADR-026). */
    suspend fun recordRemoteMapping(mapping: RemoteIdMapping)
    /**
     * Encola un comando. Si la clave ya existe con distinto payload/tipo,
     * lanza IllegalArgumentException (nunca sobrescribe ni duplica).
     */
    suspend fun enqueue(entry: OutboxEntry): OutboxEntry
    /**
     * Marca SENT y, si el comando materializó un recurso y el servidor
     * devolvió `resourceId`, persiste el mapeo local→remoto en la misma
     * transacción (ADR-017). `remoteMapping` nulo = solo cambia el estado.
     */
    suspend fun markSent(id: String, remoteMapping: RemoteIdMapping? = null)
    suspend fun markRetry(id: String, attempts: Int, lastError: String?)
    suspend fun markFailed(id: String, lastError: String?)
    /** Dependencia aún no satisfecha: no se reintenta como fallo, se reevalúa. */
    suspend fun markBlocked(id: String, lastError: String?)
    /** Descarte manual auditado: conserva la entrada y el cambio local. */
    suspend fun markDiscarded(id: String, reason: String)
    /** ADR-021: descarte en cascada con la clave del padre que la originó. */
    suspend fun markDiscardedCascade(id: String, reason: String, cascadeOfKey: String)
    /** ADR-021: restaura una entrada DISCARDED a PENDING con attempts=0. */
    suspend fun restoreDiscarded(id: String)
    /** ADR-020: adopta entradas sin organización del perfil verificado (o legadas sin actor). Devuelve el conteo. */
    suspend fun adoptUnassigned(actorProfileId: String, organizationId: String): Int
    /**
     * ADR-022: reemplaza el payload solo si la entrada nunca llegó al
     * servidor (PENDING/BLOCKED/FAILED con attempts == 0; FAILED vuelve a
     * PENDING). La clave de idempotencia no cambia.
     */
    suspend fun editPayloadIfUnsent(idempotencyKey: String, newPayloadJson: String): PayloadEditResult
    /** Reintento manual: vuelve a PENDING con attempts=0. */
    suspend fun retry(id: String)
    /** Devuelve a PENDING los hijos BLOCKED que dependen de la clave dada. */
    suspend fun unblockDependents(idempotencyKey: String)
}

/** Resultado de intentar reemplazar el payload de una entrada del outbox (ADR-022). */
enum class PayloadEditResult {
    /** Payload reemplazado (o FAILED devuelto a PENDING). */
    REPLACED,
    /** No existe entrada con esa clave: la edición local procede sin tocar el outbox. */
    NOT_FOUND,
    /** SENT o attempts > 0: el servidor pudo haber recibido el comando. */
    LOCKED,
}
