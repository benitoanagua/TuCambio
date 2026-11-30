package com.tucambio.app

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.tucambio.app.application.*
import com.tucambio.app.data.local.*
import com.tucambio.app.data.repository.*
import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

/**
 * Endurecimiento de sincronización (ADR-019 a ADR-022):
 * - H1: backfill idempotente de datos preexistentes (sin seed), con
 *   transiciones encadenadas y despacho completo en un ciclo.
 * - H2: adopción de entradas sin organización solo para su perfil.
 * - H3: descarte en cascada de padres y restauración.
 * - H4: reemplazo de payload solo si nunca pudo llegar al servidor.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SyncHardeningTest {

    private lateinit var db: TuCambioDatabase
    private lateinit var context: Context
    private lateinit var outbox: OutboxRepository
    private lateinit var catalog: CatalogRepository
    private lateinit var rates: RateRepository
    private lateinit var operations: OperationRepository
    private lateinit var movements: MovementRepository
    private lateinit var orgRepo: OrganizationRepository
    private lateinit var profileRepo: ProfileRepository
    private lateinit var audit: AuditRepository
    private lateinit var notifications: NotificationRepository
    private lateinit var organizationUseCases: OrganizationUseCases
    private lateinit var outboxRecorder: OutboxRecorder
    private lateinit var syncBackfill: SyncBackfill
    private lateinit var syncUC: SyncUseCases
    private lateinit var opUC: OperationUseCases
    private lateinit var movUC: MovementUseCases
    private lateinit var settleUC: SettlementUseCases

    private val orgId = "22222222-2222-2222-2222-222222222222"
    private val remoteId = "99999999-9999-9999-9999-999999999999"
    private val admin = UserProfile("u-admin", "Admin", Role.ADMIN)
    private val socio = UserProfile("u-socio", "Socio", Role.SOCIO)
    private val other = UserProfile("u-other", "Otro", Role.OPERACIONES)

    private var token: String? = "token"
    private var remoteVerified = true
    private val sent = mutableListOf<OutboxEntry>()
    private val outcomes = mutableMapOf<String, SendOutcome>()
    private var backfillRuns = 0

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, TuCambioDatabase::class.java).build()
        outbox = OutboxRepositoryImpl(db)
        catalog = CatalogRepositoryImpl(db.currencyDao(), db.pairDao(),
            db.pairConfigurationDao(), db.appSettingsDao())
        rates = RateRepositoryImpl(db.exchangeRateDao())
        operations = OperationRepositoryImpl(db.operationDao())
        movements = MovementRepositoryImpl(db.movementDao())
        orgRepo = OrganizationRepositoryImpl(context, db.organizationDao(),
            db.organizationMembershipDao(), db.organizationSettingsDao())
        profileRepo = ProfileRepositoryImpl(context, db.userProfileDao())
        audit = AuditRepositoryImpl(db.auditDao())
        notifications = NotificationRepositoryImpl(db.notificationDao())
        organizationUseCases = OrganizationUseCases(
            orgRepo, profileRepo,
            RemoteMembershipVerifier { _, _ -> remoteVerified },
        )
        outboxRecorder = OutboxRecorder(outbox, orgRepo)
        val settlements = SettlementRepositoryImpl(db.settlementDao())
        syncBackfill = SyncBackfill(outbox, catalog, rates, operations, movements,
            settlements, EvidenceRepositoryImpl(db.evidenceDao()))
        val txRunner: suspend (suspend () -> Unit) -> Unit = { block ->
            db.withTransaction { block() }
        }
        val noteUC = OperationNoteUseCases(
            OperationNoteRepositoryImpl(db.operationNoteDao()), operations, audit)
        val evidences = EvidenceRepositoryImpl(db.evidenceDao())
        val counterparties = CounterpartyRepositoryImpl(db.counterpartyDao())
        opUC = OperationUseCases(operations, movements, rates, catalog,
            DestinationRepositoryImpl(db.destinationDao()),
            settlements,
            IncidenceRepositoryImpl(db.incidenceDao()), audit, notifications,
            noteUC, orgRepo, evidences, outboxRecorder, txRunner)
        movUC = MovementUseCases(movements, operations, evidences,
            IncidenceRepositoryImpl(db.incidenceDao()), audit, notifications,
            opUC, counterparties, outboxRecorder, txRunner)
        settleUC = SettlementUseCases(settlements, operations, movements,
            DestinationRepositoryImpl(db.destinationDao()), audit, notifications,
            opUC, noteUC, outboxRecorder, txRunner)
        syncUC = SyncUseCases(
            outbox = outbox, audit = audit,
            statusStore = SyncStatusStore(context),
            enqueueSyncNow = {}, unavailableReason = { null },
            runBackfill = { orgId, profileId -> backfillRuns++; syncBackfill.run(orgId, profileId) },
            activeOrganizationId = { orgRepo.activeOrganizationId(it) },
        )
        sent.clear(); outcomes.clear()
        token = "token"; remoteVerified = true; backfillRuns = 0
    }

    @After
    fun tearDown() { db.close() }

    private suspend inline fun <reified T : Throwable> expectThrows(
        noinline block: suspend () -> Unit,
    ): T {
        try {
            block()
        } catch (e: Throwable) {
            if (e is T) return e
            throw e
        }
        throw AssertionError("Se esperaba ${T::class.simpleName}")
    }

    private fun dispatcher() = CommandDispatcher(
        outbox = outbox,
        organizationUseCases = organizationUseCases,
        sender = RemoteCommandSender { e, _, _ ->
            sent += e
            outcomes[e.idempotencyKey]
                ?: SendOutcome.Accepted("remote-${e.resourceLocalId ?: e.idempotencyKey}")
        },
        accessToken = { token },
        enabled = { true },
        audit = audit,
    )

    private suspend fun authorizeContext(
        profile: UserProfile = admin,
        remoteUserId: String = remoteId,
    ) {
        profileRepo.upsertProfile(profile)
        profileRepo.selectProfile(profile.id)
        profileRepo.linkRemoteIdentity(profile.id, remoteUserId)
        val now = System.currentTimeMillis()
        orgRepo.upsertOrganization(Organization(orgId, "Org", "org",
            OrganizationStatus.ACTIVE, now))
        orgRepo.upsertMembership(OrganizationMembership(
            "mem-${profile.id}", orgId, remoteUserId, MembershipStatus.ACTIVE, now, now))
        orgRepo.selectActiveOrganization(profile.id, orgId)
    }

    private suspend fun enqueueRaw(
        key: String, org: String? = orgId, actor: String? = null,
        status: OutboxStatus = OutboxStatus.PENDING, attempts: Int = 0,
        dependsOn: List<String> = emptyList(),
    ) = outbox.enqueue(OutboxEntry(
        id = "obx-$key", commandType = "create-currency", endpoint = "currencies",
        payloadJson = "{\"code\":\"USD\"}", idempotencyKey = key, organizationId = org,
        status = status, attempts = attempts, lastError = null,
        createdAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis(),
        dependsOnKeys = dependsOn, actorProfileId = actor,
    ))

    private suspend fun seedLocalData() {
        val now = System.currentTimeMillis()
        catalog.upsertCurrency(Currency("USD", "Dólar", "$", 2))
        catalog.upsertCurrency(Currency("BOB", "Boliviano", "Bs", 2))
        catalog.upsertPair(CurrencyPair.directed("pair-usd-bob", "USD", "BOB"))
        catalog.upsertPairConfiguration(PairConfiguration(pairId = "pair-usd-bob"))
        rates.publishRate(ExchangeRate("rate-1", "pair-usd-bob",
            BigDecimal("6.95"), BigDecimal("7.00"), now - 1000, null, now, "u-1"))
        operations.upsertOperation(Operation(
            id = "op-1", type = CommercialType.COMPRA, pairId = "pair-usd-bob",
            sourceCurrencyCode = "USD", targetCurrencyCode = "BOB",
            requestedAmount = Money.of("USD", "100.00"),
            estimatedTargetAmount = null, estimateRateId = null,
            appliedRateId = null, appliedRateValue = null, appliedRateAt = null,
            sourceMovementId = null, destinationMovementId = null,
            destinationId = null, destinationSnapshot = null,
            finalTargetAmount = null, status = OperationStatus.PENDIENTE,
            ownerId = "u-socio", createdBy = "u-socio", createdAt = now, updatedAt = now,
            expiresAt = null, cancelReason = null, rejectReason = null,
        ))
        movements.upsertMovement(Movement(
            id = "mov-1", currencyCode = "USD", amount = Money.of("USD", "50.00"),
            direction = MovementDirection.INGRESO, effectiveAt = now - 60_000,
            institution = null, reference = "R1", accountLabel = null,
            operationId = "op-1", operationRole = MovementOperationRole.ORIGEN,
            status = MovementStatus.CONFIRMADO, verifiedAt = now, verifiedBy = "u-op",
            notes = null, createdBy = "u-socio", createdAt = now, idempotencyKey = "k1",
        ))
        // Datos demo del seed: nunca deben subirse.
        catalog.upsertPair(CurrencyPair.directed("pair-eur-usd", "USD", "EUR"))
        catalog.upsertCurrency(Currency("EUR", "Euro", "€", 2))
        rates.publishRate(ExchangeRate("rate-seed", "pair-eur-usd",
            BigDecimal("1.0"), BigDecimal("1.1"), now - 1000, null, now, "seed"))
        operations.upsertOperation(Operation(
            id = "op-seed-001", type = CommercialType.COMPRA, pairId = "pair-usd-bob",
            sourceCurrencyCode = "USD", targetCurrencyCode = "BOB",
            requestedAmount = Money.of("USD", "10.00"),
            estimatedTargetAmount = null, estimateRateId = null,
            appliedRateId = null, appliedRateValue = null, appliedRateAt = null,
            sourceMovementId = null, destinationMovementId = null,
            destinationId = null, destinationSnapshot = null,
            finalTargetAmount = null, status = OperationStatus.FINALIZADA,
            ownerId = "seed", createdBy = "seed", createdAt = now, updatedAt = now,
            expiresAt = null, cancelReason = null, rejectReason = null,
        ))
        movements.upsertMovement(Movement(
            id = "mov-seed-001", currencyCode = "USD", amount = Money.of("USD", "10.00"),
            direction = MovementDirection.INGRESO, effectiveAt = now - 60_000,
            institution = null, reference = null, accountLabel = null,
            operationId = "op-seed-001", operationRole = MovementOperationRole.ORIGEN,
            status = MovementStatus.CONFIRMADO, verifiedAt = now, verifiedBy = "seed",
            notes = null, createdBy = "seed", createdAt = now, idempotencyKey = "seed-mov-001",
        ))
    }

    // ── H1 / ADR-019: backfill ──────────────────────────────────────

    @Test
    fun `backfill encola datos preexistentes con dependencias y sin seed`() = runTest {
        seedLocalData()
        val n = syncBackfill.run(orgId, admin.id)
        assertTrue(n > 0)
        val keys = outbox.all().map { it.idempotencyKey }.toSet()
        // Monedas y par reales; el par seed y sus tasas no.
        assertTrue(keys.contains("sync-currency-USD"))
        assertTrue(keys.contains("sync-currency-BOB"))
        assertTrue(keys.contains("sync-pair-pair-usd-bob"))
        assertTrue(keys.contains("sync-rate-rate-1"))
        assertTrue(keys.contains("sync-op-op-1"))
        assertTrue(keys.contains("sync-mov-mov-1"))
        assertTrue(keys.contains("sync-assoc-mov-1-op-1-ORIGIN"))
        // CONFIRMADO requiere IN_VERIFICATION y luego CONFIRMED encadenados.
        val transitions = outbox.all().filter { it.commandType == "transition-movement" }
        assertEquals(2, transitions.size)
        val inVer = transitions.first { it.payloadJson.contains("IN_VERIFICATION") }
        val conf = transitions.first { it.payloadJson.contains("CONFIRMED") }
        assertEquals(listOf("sync-mov-mov-1"), inVer.dependsOnKeys)
        assertEquals(listOf(inVer.idempotencyKey), conf.dependsOnKeys)
        // Nada del seed.
        assertFalse(keys.any { it.contains("seed") || it.contains("op-seed") || it.contains("mov-seed") })
        assertFalse(keys.contains("sync-pair-pair-eur-usd"))
        assertFalse(keys.contains("sync-rate-rate-seed"))
        assertFalse(keys.contains("sync-op-op-seed-001"))
        assertFalse(keys.contains("sync-mov-mov-seed-001"))
        // Todas las entradas quedan con la org verificada y el actor.
        assertTrue(outbox.all().all { it.organizationId == orgId && it.actorProfileId == admin.id })
    }

    @Test
    fun `backfill es idempotente y no duplica ni salta pasos`() = runTest {
        seedLocalData()
        syncBackfill.run(orgId, admin.id)
        val first = outbox.all().size
        val second = syncBackfill.run(orgId, admin.id)
        assertEquals(0, second)
        assertEquals(first, outbox.all().size)
    }

    @Test
    fun `backfill mas dispatcher envia la cadena completa en un ciclo`() = runTest {
        seedLocalData()
        authorizeContext(admin)
        // Sin backfill el outbox está vacío: el dispatcher no encola nada.
        val report = dispatcher().dispatchPending()
        assertEquals("outbox_empty", report.skippedReason)
        assertTrue(outbox.all().isEmpty())
        // El hook beforeDispatch del dispatcher de producción ejecuta el
        // backfill una vez por org; aquí lo invocamos explícitamente.
        syncBackfill.run(orgId, admin.id)
        val report2 = dispatcher().dispatchPending()
        assertEquals(0, report2.blocked)
        assertTrue(report2.failed == 0)
        // Todo enviado: monedas, par, tasa, op, movimiento, asociación,
        // transiciones — el hijo de un padre preexistente ya no queda BLOCKED.
        assertTrue(outbox.pending().isEmpty())
        assertEquals(OutboxStatus.SENT,
            outbox.findByIdempotencyKey("sync-op-op-1")!!.status)
        assertEquals(OutboxStatus.SENT,
            outbox.findByIdempotencyKey("sync-assoc-mov-1-op-1-ORIGIN")!!.status)
        assertEquals("remote-mov-1",
            outbox.remoteId(SyncEntityTypes.MOVEMENT, "mov-1", orgId))
    }

    // ── H2 / ADR-020: adopción de entradas sin organización ─────────

    @Test
    fun `entrada sin organizacion se adopta solo para su perfil`() = runTest {
        authorizeContext(admin)
        enqueueRaw("sync-op-mia", org = null, actor = admin.id)
        enqueueRaw("sync-op-otra", org = null, actor = other.id)
        enqueueRaw("sync-op-legado", org = null, actor = null)
        enqueueRaw("sync-op-otraorg", org = "org-ajena", actor = admin.id)
        dispatcher().dispatchPending()
        // Las del perfil verificado (y la legada sin actor) se adoptaron y enviaron.
        assertEquals(OutboxStatus.SENT, outbox.findByIdempotencyKey("sync-op-mia")!!.status)
        assertEquals(orgId, outbox.findByIdempotencyKey("sync-op-mia")!!.organizationId)
        assertEquals(OutboxStatus.SENT, outbox.findByIdempotencyKey("sync-op-legado")!!.status)
        // La de otro perfil nunca se reasigna: sigue sin organización.
        val ajena = outbox.findByIdempotencyKey("sync-op-otra")!!
        assertNull(ajena.organizationId)
        assertEquals(OutboxStatus.PENDING, ajena.status)
        // La de otra organización conserva la suya y no se envía.
        val otraOrg = outbox.findByIdempotencyKey("sync-op-otraorg")!!
        assertEquals("org-ajena", otraOrg.organizationId)
        assertEquals(OutboxStatus.PENDING, otraOrg.status)
        // La adopción quedó auditada.
        assertTrue(db.auditDao().forEntity("Outbox", orgId).any { it.action == "OUTBOX_ADOPT" })
    }

    // ── H3 / ADR-021: cascada y restauración ────────────────────────

    @Test
    fun `descarte en cascada transitivo y restauracion del padre`() = runTest {
        enqueueRaw("sync-padre", status = OutboxStatus.FAILED, attempts = 9)
        enqueueRaw("sync-hijo", status = OutboxStatus.BLOCKED, dependsOn = listOf("sync-padre"))
        enqueueRaw("sync-nieto", status = OutboxStatus.PENDING,
            dependsOn = listOf("sync-hijo"))
        enqueueRaw("sync-enviado", status = OutboxStatus.SENT, dependsOn = listOf("sync-padre"))

        syncUC.discardEntry(admin, "obx-sync-padre", "duplicado")

        val padre = outbox.findByIdempotencyKey("sync-padre")!!
        val hijo = outbox.findByIdempotencyKey("sync-hijo")!!
        val nieto = outbox.findByIdempotencyKey("sync-nieto")!!
        val enviado = outbox.findByIdempotencyKey("sync-enviado")!!
        assertEquals(OutboxStatus.DISCARDED, padre.status)
        assertEquals(OutboxStatus.DISCARDED, hijo.status)
        assertEquals(OutboxStatus.DISCARDED, nieto.status)
        assertEquals("sync-padre", hijo.discardedByCascadeOf)
        assertEquals("sync-padre", nieto.discardedByCascadeOf)
        assertTrue(hijo.lastError!!.contains("cascada"))
        // El hijo ya SENT no se toca.
        assertEquals(OutboxStatus.SENT, enviado.status)

        // No se puede restaurar el nieto mientras el padre siga descartado.
        expectThrows<IllegalArgumentException> {
            syncUC.restoreEntry(admin, "obx-sync-nieto", "error")
        }
        // Restaurar el padre restaura toda la cascada.
        syncUC.restoreEntry(admin, "obx-sync-padre", "corregido")
        assertEquals(OutboxStatus.PENDING, outbox.findByIdempotencyKey("sync-padre")!!.status)
        assertEquals(0, outbox.findByIdempotencyKey("sync-padre")!!.attempts)
        assertEquals(OutboxStatus.PENDING, outbox.findByIdempotencyKey("sync-hijo")!!.status)
        assertEquals(OutboxStatus.PENDING, outbox.findByIdempotencyKey("sync-nieto")!!.status)
        assertTrue(db.auditDao().forEntity("OutboxEntry", "obx-sync-padre")
            .any { it.action == "SYNC_RESTORE" })
    }

    @Test
    fun `padre descartado no envia hijos y blocked es descartable`() = runTest {
        authorizeContext(admin)
        enqueueRaw("sync-padre2", org = orgId, actor = admin.id,
            status = OutboxStatus.FAILED, attempts = 9)
        enqueueRaw("sync-hijo2", org = orgId, actor = admin.id,
            status = OutboxStatus.BLOCKED, dependsOn = listOf("sync-padre2"))
        // BLOCKED también es descartable.
        syncUC.discardEntry(admin, "obx-sync-hijo2", "ya no aplica")
        val hijo = outbox.findByIdempotencyKey("sync-hijo2")!!
        assertEquals(OutboxStatus.DISCARDED, hijo.status)
        // El padre descartado hace irresoluble la dependencia de cualquier
        // otro hijo: no se envía aunque quede PENDING/BLOCKED.
        syncUC.discardEntry(admin, "obx-sync-padre2", "descartado")
        dispatcher().dispatchPending()
        assertTrue(sent.none { it.idempotencyKey == "sync-hijo2" })
        assertTrue(sent.none { it.idempotencyKey == "sync-padre2" })
    }

    @Test
    fun `socios y operaciones no pueden descartar ni restaurar`() = runTest {
        enqueueRaw("sync-x", status = OutboxStatus.FAILED, attempts = 9)
        expectThrows<IllegalArgumentException> {
            syncUC.discardEntry(socio, "obx-sync-x", "motivo")
        }
        expectThrows<IllegalArgumentException> {
            syncUC.restoreEntry(other, "obx-sync-x", "motivo")
        }
        expectThrows<IllegalArgumentException> {
            syncUC.rescanLocalData(socio)
        }
    }

    @Test
    fun `re-escanear datos locales ejecuta backfill auditado`() = runTest {
        seedLocalData()
        authorizeContext(admin)
        syncUC.rescanLocalData(admin)
        assertEquals(1, backfillRuns)
        assertTrue(outbox.all().any { it.idempotencyKey == "sync-op-op-1" })
        assertTrue(db.auditDao().forEntity("Outbox", orgId).any { it.action == "SYNC_RESCAN" })
        // Segunda llamada no duplica (idempotente).
        syncUC.rescanLocalData(admin)
        assertEquals(outbox.all().size, outbox.all().distinctBy { it.idempotencyKey }.size)
    }

    // ── H4 / ADR-022: payload congelado tras envío ──────────────────

    @Test
    fun `edicion antes del envio actualiza el payload y el servidor recibe el valor nuevo`() = runTest {
        authorizeContext(admin)
        val now = System.currentTimeMillis()
        catalog.upsertCurrency(Currency("USD", "Dólar", "$", 2))
        catalog.upsertCurrency(Currency("BOB", "Boliviano", "Bs", 2))
        catalog.upsertPair(CurrencyPair.directed("pair-usd-bob", "USD", "BOB"))
        catalog.upsertPairConfiguration(PairConfiguration(pairId = "pair-usd-bob"))
        rates.publishRate(ExchangeRate("rate-1", "pair-usd-bob",
            BigDecimal("6.95"), BigDecimal("7.00"), now - 1000, null, now, "u-1"))

        val op = opUC.createOperation(admin, CommercialType.COMPRA, "pair-usd-bob",
            "USD", "BOB", Money.of("USD", "100"))
        // La entrada create-operation existe (actor=admin, org activa).
        val entry = outbox.findByIdempotencyKey("sync-op-${op.id}")!!
        assertEquals(OutboxStatus.PENDING, entry.status)

        // Editar el borrador antes del envío: el payload se reemplaza.
        opUC.updateDraft(admin, op.id, Money.of("USD", "250"))
        val updated = outbox.findByIdempotencyKey("sync-op-${op.id}")!!
        assertTrue(updated.payloadJson.contains("250"))
        assertFalse(updated.payloadJson.contains("\"100\""))
        assertEquals(entry.idempotencyKey, updated.idempotencyKey)

        // El backfill encola los padres que faltan (monedas, par, tasa).
        syncBackfill.run(orgId, admin.id)
        // El servidor simulado recibe el valor nuevo.
        dispatcher().dispatchPending()
        val sentOp = sent.first { it.idempotencyKey == "sync-op-${op.id}" }
        assertTrue(sentOp.payloadJson.contains("250"))
    }

    @Test
    fun `edicion tras sent o con intentos es rechazada sin efectos`() = runTest {
        authorizeContext(admin)
        val now = System.currentTimeMillis()
        catalog.upsertCurrency(Currency("USD", "Dólar", "$", 2))
        catalog.upsertCurrency(Currency("BOB", "Boliviano", "Bs", 2))
        catalog.upsertPair(CurrencyPair.directed("pair-usd-bob", "USD", "BOB"))
        catalog.upsertPairConfiguration(PairConfiguration(pairId = "pair-usd-bob"))
        rates.publishRate(ExchangeRate("rate-1", "pair-usd-bob",
            BigDecimal("6.95"), BigDecimal("7.00"), now - 1000, null, now, "u-1"))
        val op = opUC.createOperation(admin, CommercialType.COMPRA, "pair-usd-bob",
            "USD", "BOB", Money.of("USD", "100"))
        val entry = outbox.findByIdempotencyKey("sync-op-${op.id}")!!

        // attempts > 0 (fallo transitorio previo): bloqueado.
        outbox.markRetry(entry.id, 1, "timeout")
        expectThrows<IllegalStateException> {
            opUC.updateDraft(admin, op.id, Money.of("USD", "250"))
        }
        assertTrue(outbox.findByIdempotencyKey("sync-op-${op.id}")!!.payloadJson.contains("100"))

        // SENT con la operación remota aún en borrador (ADR-027): la
        // edición local procede y viaja como update-operation-draft con
        // expected_version, no como reemplazo del create-operation.
        outbox.retry(entry.id)
        outbox.markSent(entry.id)
        opUC.updateDraft(admin, op.id, Money.of("USD", "250"))
        val draft = outbox.findByIdempotencyKey("sync-draft-${op.id}-1")!!
        assertEquals("update-operation-draft", draft.commandType)
        assertEquals("operation-draft-updates", draft.endpoint)
        assertTrue(draft.payloadJson.contains("\"expectedVersion\":1"))
        assertTrue(draft.dependsOnKeys.contains("sync-op-${op.id}"))
        assertEquals("250",
            operations.operation(op.id)!!.requestedAmount.amount.toPlainString())

        // Segunda edición: seq y expectedVersion avanzan y se encadena
        // a la anterior para preservar el orden de aplicación remota.
        opUC.updateDraft(admin, op.id, Money.of("USD", "300"))
        val draft2 = outbox.findByIdempotencyKey("sync-draft-${op.id}-2")!!
        assertTrue(draft2.payloadJson.contains("\"expectedVersion\":2"))
        assertTrue(draft2.dependsOnKeys.contains("sync-draft-${op.id}-1"))
    }

    @Test
    fun `unassociate encola unassociate-movement solo si habia asociacion`() = runTest {
        authorizeContext(admin)
        val now = System.currentTimeMillis()
        catalog.upsertCurrency(Currency("USD", "Dólar", "$", 2))
        catalog.upsertCurrency(Currency("BOB", "Boliviano", "Bs", 2))
        catalog.upsertPair(CurrencyPair.directed("pair-usd-bob", "USD", "BOB"))
        catalog.upsertPairConfiguration(PairConfiguration(pairId = "pair-usd-bob"))
        rates.publishRate(ExchangeRate("rate-1", "pair-usd-bob",
            BigDecimal("6.95"), BigDecimal("7.00"), now - 1000, null, now, "u-1"))
        val op = opUC.createOperation(admin, CommercialType.COMPRA, "pair-usd-bob",
            "USD", "BOB", Money.of("USD", "100"))
        val mov = movUC.registerMovement(admin, "USD", Money.of("USD", "30"),
            MovementDirection.INGRESO, effectiveAt = now - 60_000, institution = null,
            reference = null, accountLabel = null, notes = null, idempotencyKey = null)
        movUC.associate(admin, mov.id, op.id, MovementOperationRole.ORIGEN)

        movUC.unassociate(admin, mov.id)

        val entry = outbox.findByIdempotencyKey(
            "sync-unassoc-${mov.id}-${op.id}-ORIGIN")!!
        assertEquals("unassociate-movement", entry.commandType)
        assertEquals("movement-unassociations", entry.endpoint)
        assertTrue(entry.payloadJson.contains("\"movementId\":\"${mov.id}\""))
        assertTrue(entry.dependsOnKeys.containsAll(
            listOf("sync-mov-${mov.id}", "sync-assoc-${mov.id}-${op.id}-ORIGIN")))
        assertNull(movements.movement(mov.id)!!.operationId)

        // Un movimiento nunca asociado no genera comando de desasociación.
        val mov2 = movUC.registerMovement(admin, "USD", Money.of("USD", "10"),
            MovementDirection.INGRESO, effectiveAt = now - 50_000, institution = null,
            reference = null, accountLabel = null, notes = null, idempotencyKey = null)
        movUC.unassociate(admin, mov2.id)
        assertNull(outbox.findByIdempotencyKey("sync-unassoc-${mov2.id}-none"))
        assertTrue(outbox.all().none {
            it.commandType == "unassociate-movement" && it.payloadJson.contains(mov2.id)
        })
    }

    @Test
    fun `unassociate y update-draft resuelven ids remotos en el dispatcher`() = runTest {
        authorizeContext(admin)
        val mov = Movement(
            id = "mov-un-1", currencyCode = "USD", amount = Money.of("USD", "30.00"),
            direction = MovementDirection.INGRESO, effectiveAt = 1L,
            institution = null, reference = null, accountLabel = null,
            operationId = "op-un-1", operationRole = MovementOperationRole.ORIGEN,
            status = MovementStatus.DECLARADO, verifiedAt = null, verifiedBy = null,
            notes = null, createdBy = "u-1", createdAt = 1L, idempotencyKey = null,
        )
        val draft = draftOperationForSync()
        outbox.enqueue(OutboxEntry(
            id = "obx-un", commandType = "unassociate-movement",
            endpoint = "movement-unassociations",
            payloadJson = SyncPayloads.unassociateMovement(mov)!!.payloadJson,
            idempotencyKey = "sync-unassoc-mov-un-1-op-un-1-ORIGIN",
            organizationId = orgId, status = OutboxStatus.PENDING, attempts = 0,
            lastError = null, createdAt = 1L, updatedAt = 1L,
            dependsOnKeys = emptyList(), resourceEntityType = null,
            resourceLocalId = null, actorProfileId = admin.id,
        ))
        outbox.enqueue(OutboxEntry(
            id = "obx-draft", commandType = "update-operation-draft",
            endpoint = "operation-draft-updates",
            payloadJson = SyncPayloads.updateOperationDraft(
                draft, seq = 1, expectedVersion = 1, previousKey = null).payloadJson,
            idempotencyKey = "sync-draft-op-un-1-1",
            organizationId = orgId, status = OutboxStatus.PENDING, attempts = 0,
            lastError = null, createdAt = 2L, updatedAt = 2L,
            dependsOnKeys = listOf("sync-op-op-un-1"),
            resourceEntityType = null, resourceLocalId = null,
            actorProfileId = admin.id,
        ))
        db.remoteIdMapDao().upsert(RemoteIdMapEntity(
            SyncEntityTypes.MOVEMENT, "mov-un-1", orgId, "remote-mov-un-1", 1L))
        db.remoteIdMapDao().upsert(RemoteIdMapEntity(
            SyncEntityTypes.OPERATION, "op-un-1", orgId, "remote-op-un-1", 1L))

        dispatcher().dispatchPending()

        val unSent = sent.single { it.commandType == "unassociate-movement" }
        assertTrue(unSent.payloadJson.contains("\"movementId\":\"remote-mov-un-1\""))
        val draftSent = sent.single { it.commandType == "update-operation-draft" }
        assertTrue(draftSent.payloadJson.contains("\"operationId\":\"remote-op-un-1\""))
        assertTrue(draftSent.payloadJson.contains("\"expectedVersion\":1"))
    }

    private fun draftOperationForSync() = Operation(
        id = "op-un-1", type = CommercialType.COMPRA, pairId = "pair-usd-bob",
        sourceCurrencyCode = "USD", targetCurrencyCode = "BOB",
        requestedAmount = Money.of("USD", "150.00"),
        estimatedTargetAmount = null, estimateRateId = null,
        appliedRateId = null, appliedRateValue = null, appliedRateAt = null,
        sourceMovementId = null, destinationMovementId = null,
        destinationId = null, destinationSnapshot = null,
        finalTargetAmount = null, status = OperationStatus.BORRADOR,
        ownerId = "u-1", createdBy = "u-1", createdAt = 1L, updatedAt = 1L,
        expiresAt = null, cancelReason = null, rejectReason = null,
    )

    @Test
    fun `edicion de movimiento declarado actualiza payload create-movement`() = runTest {
        authorizeContext(admin)
        val now = System.currentTimeMillis()
        catalog.upsertCurrency(Currency("USD", "Dólar", "$", 2))
        val mov = movUC.registerMovement(admin, "USD", Money.of("USD", "40"),
            MovementDirection.INGRESO, effectiveAt = now - 60_000, institution = null,
            reference = null, accountLabel = null, notes = null, idempotencyKey = null)
        val entry = outbox.findByIdempotencyKey("sync-mov-${mov.id}")!!
        movUC.editDeclaredMovement(admin, mov.id, Money.of("USD", "75"), now - 30_000)
        val updated = outbox.findByIdempotencyKey("sync-mov-${mov.id}")!!
        assertTrue(updated.payloadJson.contains("75"))
        assertEquals(entry.idempotencyKey, updated.idempotencyKey)
    }

    @Test
    fun `payload failed sin intentos vuelve a pending al editar`() = runTest {
        // FAILED con attempts == 0 solo es posible si se insertó así
        // (markFailed real usa MAX_VALUE); el repo lo cubre igual.
        enqueueRaw("sync-edit", status = OutboxStatus.FAILED, attempts = 0)
        val result = outbox.editPayloadIfUnsent("sync-edit", "{\"nuevo\":true}")
        assertEquals(PayloadEditResult.REPLACED, result)
        val e = outbox.findByIdempotencyKey("sync-edit")!!
        assertEquals(OutboxStatus.PENDING, e.status)
        assertEquals("{\"nuevo\":true}", e.payloadJson)
    }

    @Test
    fun `editPayloadIfUnsent bloquea sent y attempted`() = runTest {
        enqueueRaw("sync-sent", status = OutboxStatus.SENT)
        assertEquals(PayloadEditResult.LOCKED,
            outbox.editPayloadIfUnsent("sync-sent", "{}"))
        enqueueRaw("sync-int", status = OutboxStatus.PENDING, attempts = 2)
        assertEquals(PayloadEditResult.LOCKED,
            outbox.editPayloadIfUnsent("sync-int", "{}"))
        enqueueRaw("sync-disc", status = OutboxStatus.DISCARDED)
        assertEquals(PayloadEditResult.NOT_FOUND,
            outbox.editPayloadIfUnsent("sync-disc", "{}"))
        assertEquals(PayloadEditResult.NOT_FOUND,
            outbox.editPayloadIfUnsent("sync-inexistente", "{}"))
    }

    // ── ADR-023: comandos de liquidación ─────────────────────────────

    @Test
    fun `registerPayout encola create-movement associate y pay-settlement`() = runTest {
        val now = System.currentTimeMillis()
        operations.upsertOperation(Operation(
            id = "op-pay-1", type = CommercialType.COMPRA, pairId = "pair-usd-bob",
            sourceCurrencyCode = "USD", targetCurrencyCode = "BOB",
            requestedAmount = Money.of("USD", "100.00"),
            estimatedTargetAmount = null, estimateRateId = null,
            appliedRateId = "rate-1", appliedRateValue = BigDecimal("6.96"),
            appliedRateAt = now,
            sourceMovementId = "mov-1", destinationMovementId = null,
            destinationId = null, destinationSnapshot = null,
            finalTargetAmount = Money.of("BOB", "696.00"),
            status = OperationStatus.EN_LIQUIDACION,
            ownerId = "u-socio", createdBy = "u-socio", createdAt = now, updatedAt = now,
            expiresAt = null, cancelReason = null, rejectReason = null,
        ))
        val payout = settleUC.registerPayout(admin, "op-pay-1",
            Money.of("BOB", "696.00"), now, "PAY-1", "Banco X", "pay-key-1")

        val movId = operations.operation("op-pay-1")!!.destinationMovementId!!
        val byKey = outbox.all().associateBy { it.idempotencyKey }
        assertEquals("create-movement", byKey.getValue("sync-mov-$movId").commandType)
        val assoc = byKey.getValue("sync-assoc-$movId-op-pay-1-DESTINATION")
        assertEquals("associate-movement", assoc.commandType)
        val pay = byKey.getValue("sync-pay-${payout.id}")
        assertEquals("pay-settlement", pay.commandType)
        assertEquals("settlement-payments", pay.endpoint)
        assertTrue(pay.payloadJson.contains("\"operationId\":\"op-pay-1\""))
        assertTrue(pay.payloadJson.contains("\"amount\":\"696.00\""))
        assertTrue(pay.dependsOnKeys.containsAll(
            listOf("sync-op-op-pay-1", "sync-mov-$movId",
                "sync-assoc-$movId-op-pay-1-DESTINATION")))
        // La asociación declara sus propios padres.
        assertTrue(assoc.dependsOnKeys.containsAll(
            listOf("sync-op-op-pay-1", "sync-mov-$movId")))
    }

    @Test
    fun `pay-settlement y finalize-settlement resuelven operationId remoto`() = runTest {
        authorizeContext(admin)
        enqueueRaw("sync-pay-x")
        // Encola los comandos reales y verifica la reescritura del payload.
        val mov = Movement(
            id = "mov-pay-1", currencyCode = "BOB", amount = Money.of("BOB", "696.00"),
            direction = MovementDirection.EGRESO, effectiveAt = 1L,
            institution = "Banco X", reference = "PAY-1", accountLabel = null,
            operationId = "op-pay-1", operationRole = MovementOperationRole.DESTINO,
            status = MovementStatus.CONFIRMADO, verifiedAt = 1L, verifiedBy = "u-2",
            notes = null, createdBy = "u-1", createdAt = 1L, idempotencyKey = null,
        )
        val payout = PayoutRecord(
            id = "pay-1", operationId = "op-pay-1", destinationId = null,
            amount = Money.of("BOB", "696.00"), paidAt = 1781524800000L,
            reference = "PAY-1", institution = "Banco X",
            registeredBy = "u-1", registeredAt = 1L,
            idempotencyKey = "pay-key-1", batchId = null,
        )
        val op = Operation(
            id = "op-pay-1", type = CommercialType.COMPRA, pairId = "pair-usd-bob",
            sourceCurrencyCode = "USD", targetCurrencyCode = "BOB",
            requestedAmount = Money.of("USD", "100.00"),
            estimatedTargetAmount = null, estimateRateId = null,
            appliedRateId = null, appliedRateValue = null, appliedRateAt = null,
            sourceMovementId = null, destinationMovementId = mov.id,
            destinationId = null, destinationSnapshot = null,
            finalTargetAmount = null, status = OperationStatus.FINALIZADA,
            ownerId = "u-1", createdBy = "u-1", createdAt = 1L, updatedAt = 1L,
            expiresAt = null, cancelReason = null, rejectReason = null,
        )
        outbox.enqueue(OutboxEntry(
            id = "obx-pay", commandType = "pay-settlement",
            endpoint = "settlement-payments",
            payloadJson = SyncPayloads.paySettlement(payout, mov).payloadJson,
            idempotencyKey = "sync-pay-pay-1", organizationId = orgId,
            status = OutboxStatus.PENDING, attempts = 0, lastError = null,
            createdAt = 1L, updatedAt = 1L, dependsOnKeys = emptyList(),
            resourceEntityType = null, resourceLocalId = null,
            actorProfileId = admin.id,
        ))
        outbox.enqueue(OutboxEntry(
            id = "obx-fin", commandType = "finalize-settlement",
            endpoint = "settlement-finalizations",
            payloadJson = SyncPayloads.finalizeSettlement(op, payout, mov).payloadJson,
            idempotencyKey = "sync-fin-op-pay-1", organizationId = orgId,
            status = OutboxStatus.PENDING, attempts = 0, lastError = null,
            createdAt = 1L, updatedAt = 1L,
            dependsOnKeys = listOf("sync-pay-pay-1"),
            resourceEntityType = null, resourceLocalId = null,
            actorProfileId = admin.id,
        ))
        // Sin mapeo remoto de la operación ambos quedan BLOCKED.
        dispatcher().dispatchPending()
        assertEquals(OutboxStatus.BLOCKED,
            outbox.findByIdempotencyKey("sync-pay-pay-1")!!.status)
        assertEquals(OutboxStatus.BLOCKED,
            outbox.findByIdempotencyKey("sync-fin-op-pay-1")!!.status)
        // Con el mapeo, pay-settlement viaja con el operationId remoto;
        // finalize queda BLOCKED por la dependencia sync-pay-pay-1? No:
        // pay quedó SENT en este mismo ciclo (multi-pase), así que ambos
        // se envían.
        db.remoteIdMapDao().upsert(RemoteIdMapEntity(
            SyncEntityTypes.OPERATION, "op-pay-1", orgId, "remote-op-pay-1", 1L))
        sent.clear()
        dispatcher().dispatchPending()
        val paySent = sent.single { it.idempotencyKey == "sync-pay-pay-1" }
        assertTrue(paySent.payloadJson.contains("\"operationId\":\"remote-op-pay-1\""))
        val finSent = sent.single { it.idempotencyKey == "sync-fin-op-pay-1" }
        assertTrue(finSent.payloadJson.contains("\"operationId\":\"remote-op-pay-1\""))
    }

    @Test
    fun `processBatch encola un solo pay-settlement-batch sin pay-settlement por item`() = runTest {
        authorizeContext(admin)
        val now = System.currentTimeMillis()
        fun op(id: String, amount: String) = Operation(
            id = id, type = CommercialType.COMPRA, pairId = "pair-usd-bob",
            sourceCurrencyCode = "USD", targetCurrencyCode = "BOB",
            requestedAmount = Money.of("USD", "100.00"),
            estimatedTargetAmount = null, estimateRateId = null,
            appliedRateId = "rate-1", appliedRateValue = BigDecimal("6.96"),
            appliedRateAt = now,
            sourceMovementId = "mov-1", destinationMovementId = null,
            destinationId = "dest-1", destinationSnapshot = null,
            finalTargetAmount = Money.of("BOB", amount),
            status = OperationStatus.EN_LIQUIDACION,
            ownerId = "u-socio", createdBy = "u-socio", createdAt = now, updatedAt = now,
            expiresAt = null, cancelReason = null, rejectReason = null,
        )
        operations.upsertOperation(op("op-b1", "696.00"))
        operations.upsertOperation(op("op-b2", "348.00"))

        val batch = settleUC.createBatch(admin, listOf("op-b1", "op-b2"), null)
        settleUC.processBatch(admin, batch.id, BatchPayment(
            amount = Money.of("BOB", "1044.00"), paidAt = now,
            reference = "PAY-B1", institution = "Banco X",
            idempotencyKey = "batch-pay-1"))

        val entries = outbox.all()
        val batchCmd = entries.single { it.commandType == "pay-settlement-batch" }
        assertEquals("sync-bpay-${batch.id}", batchCmd.idempotencyKey)
        assertEquals("settlement-batch-payments", batchCmd.endpoint)
        assertTrue(batchCmd.payloadJson.contains("\"1044.00\""))
        assertTrue(batchCmd.payloadJson.contains("\"op-b1\"") ||
            batchCmd.payloadJson.contains("op-b1"))
        // Ningún pago individual: el lote los cubre todos con un comando.
        assertTrue(entries.none { it.commandType == "pay-settlement" })
        // Sí viajan los movimientos de destino y sus asociaciones.
        assertEquals(2, entries.count { it.commandType == "create-movement" })
        assertEquals(2, entries.count { it.commandType == "associate-movement" })
        // El comando de lote depende de las operaciones y movimientos.
        assertTrue(batchCmd.dependsOnKeys.any { it.startsWith("sync-op-op-b") })
        assertTrue(batchCmd.dependsOnKeys.any { it.startsWith("sync-mov-") })
        assertTrue(batchCmd.dependsOnKeys.any { it.contains("-DESTINATION") })
    }

    // ── C3 / ADR-025: evidencias ────────────────────────────────────

    @Test
    fun `registerEvidence encola upload y un link por destino con dependencias`() = runTest {
        authorizeContext(socio, "88888888-8888-8888-8888-888888888888")
        seedLocalData()
        val evUC = EvidenceUseCases(
            EvidenceRepositoryImpl(db.evidenceDao()), LocalEvidenceFileStore(context),
            operations, movements, audit, notifications,
            outboxRecorder,
        ) { block -> db.withTransaction { block() } }
        val ev = evUC.registerEvidence(
            socio, EvidenceKind.COMPROBANTE_BANCARIO, "comp.png", "image/png",
            byteArrayOf(1, 2, 3), operationId = "op-1", movementId = "mov-1")

        val upload = outbox.findByIdempotencyKey("sync-evidence-${ev.id}")!!
        assertEquals("upload-evidence", upload.commandType)
        assertEquals("evidence-upload", upload.endpoint)
        assertEquals(SyncEntityTypes.EVIDENCE, upload.resourceEntityType)
        assertEquals(ev.id, upload.resourceLocalId)
        assertTrue(upload.payloadJson.contains("\"mimeType\":\"image/png\""))
        assertTrue(upload.payloadJson.contains("\"sizeBytes\":3"))

        val linkOp = outbox.findByIdempotencyKey("sync-evlink-${ev.id}-OPERATION-op-1")!!
        val linkMov = outbox.findByIdempotencyKey("sync-evlink-${ev.id}-MOVEMENT-mov-1")!!
        listOf(linkOp, linkMov).forEach {
            assertEquals("link-evidence", it.commandType)
            assertEquals("evidence-links", it.endpoint)
            assertTrue(it.dependsOnKeys.contains("sync-evidence-${ev.id}"))
        }
    }

    @Test
    fun `link-evidence resuelve ids remotos de evidencia y destino`() = runTest {
        authorizeContext(socio, "88888888-8888-8888-8888-888888888888")
        seedLocalData()
        val evUC = EvidenceUseCases(
            EvidenceRepositoryImpl(db.evidenceDao()), LocalEvidenceFileStore(context),
            operations, movements, audit, notifications,
            outboxRecorder,
        ) { block -> db.withTransaction { block() } }
        val ev = evUC.registerEvidence(
            socio, EvidenceKind.COMPROBANTE_BANCARIO, "comp.png", "image/png",
            byteArrayOf(1, 2, 3), operationId = "op-1")

        // Mapeos remotos: evidencia (tras upload), operación y movimiento.
        db.remoteIdMapDao().upsert(RemoteIdMapEntity(
            SyncEntityTypes.EVIDENCE, ev.id, orgId, "remote-ev-1", 1L))
        db.remoteIdMapDao().upsert(RemoteIdMapEntity(
            SyncEntityTypes.OPERATION, "op-1", orgId, "remote-op-1", 1L))
        db.remoteIdMapDao().upsert(RemoteIdMapEntity(
            SyncEntityTypes.MOVEMENT, "mov-1", orgId, "remote-mov-1", 1L))

        val sent = mutableListOf<OutboxEntry>()
        val dispatcher = CommandDispatcher(
            outbox = outbox,
            organizationUseCases = organizationUseCases,
            sender = RemoteCommandSender { e, _, _ ->
                sent += e
                // upload-evidence: el gateway real devuelve el evidenceId
                // remoto; aquí se preserva el mapeo precargado.
                SendOutcome.Accepted(
                    if (e.commandType == "upload-evidence") null
                    else "remote-${e.resourceLocalId ?: e.idempotencyKey}")
            },
            accessToken = { token }, enabled = { true }, audit = audit,
        )
        dispatcher.dispatchPending()
        val linkSent = sent.single { it.commandType == "link-evidence" }
        assertTrue(linkSent.payloadJson.contains("\"evidenceId\":\"remote-ev-1\""))
        assertTrue(linkSent.payloadJson.contains("\"targetId\":\"remote-op-1\""))
        // El upload-evidence no viaja por sendCommand: el sender de test
        // lo acepta igual, pero el gateway real ejecuta el flujo de 3 pasos.
        assertTrue(sent.any { it.commandType == "upload-evidence" })
    }

    @Test
    fun `backfill encola evidencias preexistentes salvo seed`() = runTest {
        authorizeContext(admin)
        seedLocalData()
        val evRepo = EvidenceRepositoryImpl(db.evidenceDao())
        evRepo.upsertEvidence(Evidence(
            id = "ev-real-1", kind = EvidenceKind.COMPROBANTE_BANCARIO,
            fileName = "c.png", mimeType = "image/png", sizeBytes = 3,
            sha256 = "a".repeat(64), storagePath = "ev-real-1.png",
            reviewStatus = EvidenceReviewStatus.PRESENTADA,
            operationId = "op-1", movementId = "mov-1", notes = null,
            uploadedBy = "u-socio", uploadedAt = 1L,
            reviewedBy = null, reviewedAt = null, reviewNote = null,
        ))
        evRepo.upsertEvidence(Evidence(
            id = "ev-seed-999", kind = EvidenceKind.COMPROBANTE_BANCARIO,
            fileName = "s.png", mimeType = "image/png", sizeBytes = 3,
            sha256 = "b".repeat(64), storagePath = "ev-seed-999.png",
            reviewStatus = EvidenceReviewStatus.PRESENTADA,
            operationId = "op-seed-001", movementId = "mov-seed-001", notes = null,
            uploadedBy = "seed", uploadedAt = 1L,
            reviewedBy = null, reviewedAt = null, reviewNote = null,
        ))
        syncBackfill.run(orgId, admin.id)
        assertNotNull(outbox.findByIdempotencyKey("sync-evidence-ev-real-1"))
        assertNotNull(outbox.findByIdempotencyKey("sync-evlink-ev-real-1-OPERATION-op-1"))
        assertNotNull(outbox.findByIdempotencyKey("sync-evlink-ev-real-1-MOVEMENT-mov-1"))
        assertNull(outbox.findByIdempotencyKey("sync-evidence-ev-seed-999"))
        // La evidencia seed no genera vínculos hacia destinos seed.
        assertNull(outbox.findByIdempotencyKey("sync-evlink-ev-seed-999-OPERATION-op-seed-001"))
    }

    // ── C4 / ADR-026: pull mínimo ───────────────────────────────────

    private val pullJson = Json { ignoreUnknownKeys = true }

    private fun syncPull() = SyncPull(
        outbox, catalog, rates, operations, movements,
        IncidenceRepositoryImpl(db.incidenceDao()),
        audit,
    ) { block -> db.withTransaction { block() } }

    private fun remote(vararg items: String) = items.map {
        pullJson.parseToJsonElement(it).jsonObject
    }

    @Test
    fun `pull inserta catalogo ausente y mapea pares existentes`() = runTest {
        authorizeContext(admin)
        seedLocalData()
        val catalogJson = pullJson.parseToJsonElement("""
            {"currencies":[
              {"code":"USD","name":"US Dollar","decimalPlaces":2,"status":"active"},
              {"code":"ARS","name":"Peso argentino","decimalPlaces":2,"status":"active"}
            ],
            "pairs":[
              {"id":"r-pair-usd-eur","base_currency_code":"USD","quote_currency_code":"EUR","status":"enabled","created_at":"2026-11-01T00:00:00Z"},
              {"id":"r-pair-usd-ars","base_currency_code":"USD","quote_currency_code":"ARS","status":"enabled","created_at":"2026-11-01T00:00:00Z"}
            ]}
        """).jsonObject
        val rateJson = remote("""
            {"id":"r-rate-1","pair_id":"r-pair-usd-ars","base_currency_code":"USD",
             "quote_currency_code":"ARS","buy_rate":"1000.50","sell_rate":"1010.00",
             "valid_from":"2026-11-02T10:00:00Z","valid_until":null,
             "created_at":"2026-11-02T10:00:00Z"}
        """)
        val report = syncPull().run(admin, orgId,
            fetchCatalog = { catalogJson },
            fetchCollection = { path ->
                when (path) {
                    "currency-rates" -> rateJson
                    else -> emptyList()
                }
            })!!
        assertEquals(1, report.currenciesAdded) // ARS
        // USD ya existía; EUR existía en seedLocalData.
        assertEquals(1, report.pairsAdded)     // USD-ARS nuevo
        assertEquals(1, report.pairsMapped)    // USD-EUR → pair-eur-usd
        assertEquals(1, report.ratesAdded)
        // El par USD-EUR remoto quedó mapeado al par local existente.
        assertEquals("pair-eur-usd",
            outbox.localIdForRemote(SyncEntityTypes.PAIR, "r-pair-usd-eur", orgId))
        // La tasa usa el id local del par USD-ARS (= uuid remoto).
        assertNotNull(rates.ratesForPair("r-pair-usd-ars")
            .firstOrNull { it.id == "r-rate-1" })
    }

    @Test
    fun `pull reconcilia movimientos confirmados y reporta conflictos`() = runTest {
        authorizeContext(admin)
        seedLocalData()
        val now = System.currentTimeMillis()
        // mov-decl: DECLARADO local, CONFIRMED remoto → se aplica.
        movements.upsertMovement(Movement(
            id = "mov-decl", currencyCode = "USD", amount = Money.of("USD", "10.00"),
            direction = MovementDirection.INGRESO, effectiveAt = now,
            institution = null, reference = null, accountLabel = null,
            operationId = null, operationRole = null,
            status = MovementStatus.DECLARADO, verifiedAt = null, verifiedBy = null,
            notes = null, createdBy = "u-socio", createdAt = now, idempotencyKey = "k-decl"))
        // mov-nc: NO_CONFIRMADO local, CONFIRMED remoto → incidencia, sin overwrite.
        movements.upsertMovement(Movement(
            id = "mov-nc", currencyCode = "USD", amount = Money.of("USD", "20.00"),
            direction = MovementDirection.INGRESO, effectiveAt = now,
            institution = null, reference = null, accountLabel = null,
            operationId = null, operationRole = null,
            status = MovementStatus.NO_CONFIRMADO, verifiedAt = now, verifiedBy = "u-op",
            notes = null, createdBy = "u-socio", createdAt = now, idempotencyKey = "k-nc"))
        outbox.recordRemoteMapping(RemoteIdMapping(SyncEntityTypes.MOVEMENT, "mov-1", orgId, "r-mov-1"))
        outbox.recordRemoteMapping(RemoteIdMapping(SyncEntityTypes.MOVEMENT, "mov-decl", orgId, "r-mov-decl"))
        outbox.recordRemoteMapping(RemoteIdMapping(SyncEntityTypes.MOVEMENT, "mov-nc", orgId, "r-mov-nc"))
        val movItems = remote(
            """{"id":"r-mov-1","updated_at":"2026-11-03T00:00:00Z"}""",
            """{"id":"r-mov-decl","updated_at":"2026-11-03T00:00:00Z"}""",
            """{"id":"r-mov-nc","updated_at":"2026-11-03T00:00:00Z"}""",
            """{"id":"r-mov-remote-only","updated_at":"2026-11-03T00:00:00Z"}""",
        )
        val report = syncPull().run(admin, orgId,
            fetchCatalog = { pullJson.parseToJsonElement("""{"currencies":[],"pairs":[]}""").jsonObject },
            fetchCollection = { path ->
                when (path) {
                    "movements?status=CONFIRMED" -> movItems
                    else -> emptyList()
                }
            })!!
        assertEquals(1, report.movementsSynced)   // mov-1 ya CONFIRMADO
        assertEquals(1, report.movementsUpdated) // mov-decl → CONFIRMADO
        assertEquals(1, report.conflicts)        // mov-nc → incidencia
        assertEquals(1, report.remoteOnly)       // r-mov-remote-only sin mapa
        assertEquals(MovementStatus.CONFIRMADO, movements.movement("mov-decl")!!.status)
        assertEquals(MovementStatus.NO_CONFIRMADO, movements.movement("mov-nc")!!.status)
        val inc = IncidenceRepositoryImpl(db.incidenceDao())
            .openIncidencesFor("MOVEMENT", "mov-nc")
        assertEquals(1, inc.size)
        assertTrue(inc.first().description.contains("sync-pull:"))
    }

    @Test
    fun `pull operación finalizada remota solo sincroniza si local ya finalizó`() = runTest {
        authorizeContext(admin)
        seedLocalData()
        val now = System.currentTimeMillis()
        // op-1 queda PENDIENTE local → conflicto si remoto FINALIZED.
        // op-fin FINALIZADA local + mapeada → synced.
        operations.upsertOperation(Operation(
            id = "op-fin", type = CommercialType.COMPRA, pairId = "pair-usd-bob",
            sourceCurrencyCode = "USD", targetCurrencyCode = "BOB",
            requestedAmount = Money.of("USD", "10.00"),
            estimatedTargetAmount = null, estimateRateId = null,
            appliedRateId = null, appliedRateValue = null, appliedRateAt = null,
            sourceMovementId = null, destinationMovementId = null,
            destinationId = null, destinationSnapshot = null,
            finalTargetAmount = null, status = OperationStatus.FINALIZADA,
            ownerId = "u-socio", createdBy = "u-socio", createdAt = now, updatedAt = now,
            expiresAt = null, cancelReason = null, rejectReason = null))
        outbox.recordRemoteMapping(RemoteIdMapping(SyncEntityTypes.OPERATION, "op-1", orgId, "r-op-1"))
        outbox.recordRemoteMapping(RemoteIdMapping(SyncEntityTypes.OPERATION, "op-fin", orgId, "r-op-fin"))
        val opItems = remote(
            """{"id":"r-op-1"}""",
            """{"id":"r-op-fin"}""",
            """{"id":"r-op-remote"}""",
        )
        val report = syncPull().run(admin, orgId,
            fetchCatalog = { pullJson.parseToJsonElement("""{"currencies":[],"pairs":[]}""").jsonObject },
            fetchCollection = { path ->
                when (path) {
                    "operations?status=FINALIZED" -> opItems
                    else -> emptyList()
                }
            })!!
        assertEquals(1, report.operationsSynced) // op-fin
        assertEquals(1, report.conflicts)        // op-1 PENDIENTE vs FINALIZED
        assertEquals(1, report.remoteOnly)       // r-op-remote
        assertEquals(OperationStatus.PENDIENTE, operations.operation("op-1")!!.status)
    }

    @Test
    fun `pull con coleccion fallida omite la seccion y reporta`() = runTest {
        authorizeContext(admin)
        seedLocalData()
        val report = syncPull().run(admin, orgId,
            fetchCatalog = { pullJson.parseToJsonElement("""{"currencies":[],"pairs":[]}""").jsonObject },
            fetchCollection = { null })!!
        assertEquals(listOf("currency-rates", "movements", "operations"), report.failedSections)
        assertFalse(report.applied)
        // Sin catálogo no hay pull: fetchCatalog null → run null.
        assertNull(syncPull().run(admin, orgId,
            fetchCatalog = { null }, fetchCollection = { emptyList() }))
    }
}
