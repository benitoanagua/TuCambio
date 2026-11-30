package com.tucambio.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.tucambio.app.application.*
import com.tucambio.app.data.local.*
import com.tucambio.app.data.repository.*
import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

/**
 * PR-31/ADR-017: dependencias del outbox y mapeo de ids local→remoto.
 * Cubre: mapeo persistido tras éxito y replayed, resolución de referencias
 * en rate/operation/associate/transition, hijo BLOCKED con padre sin
 * sincronizar o FAILED, desbloqueo tras reintento del padre, aislamiento
 * por organización y ausencia de duplicados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CommandSyncDependencyTest {

    private lateinit var db: TuCambioDatabase
    private lateinit var outbox: OutboxRepository
    private lateinit var orgRepo: OrganizationRepository
    private lateinit var profileRepo: ProfileRepository
    private lateinit var organizationUseCases: OrganizationUseCases

    private val remoteId = "11111111-1111-1111-1111-111111111111"
    private val orgId = "22222222-2222-2222-2222-222222222222"
    private val profile = UserProfile("u-1", "Socio", Role.SOCIO)

    private var remoteVerified = true
    private var token: String? = "token"
    private val sent = mutableListOf<OutboxEntry>()
    private val outcomes = mutableMapOf<String, SendOutcome>()
    private var clock = 0L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, TuCambioDatabase::class.java).build()
        outbox = OutboxRepositoryImpl(db)
        orgRepo = OrganizationRepositoryImpl(context, db.organizationDao(),
            db.organizationMembershipDao(), db.organizationSettingsDao())
        profileRepo = ProfileRepositoryImpl(context, db.userProfileDao())
        organizationUseCases = OrganizationUseCases(
            orgRepo, profileRepo,
            RemoteMembershipVerifier { _, _ -> remoteVerified },
        )
        sent.clear(); outcomes.clear()
        remoteVerified = true; token = "token"; clock = 0L
    }

    @After
    fun tearDown() { db.close() }

    private fun dispatcher(enabled: Boolean = true) = CommandDispatcher(
        outbox = outbox,
        organizationUseCases = organizationUseCases,
        sender = RemoteCommandSender { e, _, _ ->
            sent += e
            outcomes[e.idempotencyKey]
                ?: SendOutcome.Accepted("remote-${e.resourceLocalId ?: e.idempotencyKey}")
        },
        accessToken = { token },
        enabled = { enabled },
    )

    private suspend fun authorizeContext() {
        profileRepo.upsertProfile(profile)
        profileRepo.selectProfile(profile.id)
        profileRepo.linkRemoteIdentity(profile.id, remoteId)
        val now = System.currentTimeMillis()
        orgRepo.upsertOrganization(Organization(orgId, "Org", "org", OrganizationStatus.ACTIVE, now))
        orgRepo.upsertMembership(OrganizationMembership(
            "mem-1", orgId, remoteId, MembershipStatus.ACTIVE, now, now))
        orgRepo.selectActiveOrganization(profile.id, orgId)
    }

    private suspend fun enqueue(cmd: SyncCommand, org: String? = orgId) {
        clock++
        outbox.enqueue(OutboxEntry(
            id = "obx-${cmd.idempotencyKey}",
            commandType = cmd.commandType, endpoint = cmd.endpoint,
            payloadJson = cmd.payloadJson, idempotencyKey = cmd.idempotencyKey,
            organizationId = org, status = OutboxStatus.PENDING, attempts = 0,
            lastError = null, createdAt = clock, updatedAt = clock,
            dependsOnKeys = cmd.dependsOnKeys,
            resourceEntityType = cmd.resourceEntityType,
            resourceLocalId = cmd.resourceLocalId,
        ))
    }

    private val pair = CurrencyPair.directed("pair-1", "USD", "BOB")
    private val rate = ExchangeRate("rate-1", "pair-1", BigDecimal("6.91"),
        BigDecimal("6.96"), 1796040000000L, null, 1L, "u-1")
    private val operation = Operation(
        id = "op-1", type = CommercialType.COMPRA, pairId = "pair-1",
        sourceCurrencyCode = "USD", targetCurrencyCode = "BOB",
        requestedAmount = Money.of("USD", "100.00"),
        estimatedTargetAmount = null, estimateRateId = null,
        appliedRateId = null, appliedRateValue = null, appliedRateAt = null,
        sourceMovementId = null, destinationMovementId = null,
        destinationId = null, destinationSnapshot = null,
        finalTargetAmount = null, status = OperationStatus.PENDIENTE,
        ownerId = "u-1", createdBy = "u-1", createdAt = 1L, updatedAt = 1L,
        expiresAt = null, cancelReason = null, rejectReason = null,
    )
    private val movement = Movement(
        id = "mov-1", currencyCode = "USD", amount = Money.of("USD", "50.00"),
        direction = MovementDirection.INGRESO, effectiveAt = 1796032800000L,
        institution = null, reference = "REF-1", accountLabel = null,
        operationId = "op-1", operationRole = MovementOperationRole.ORIGEN,
        status = MovementStatus.DECLARADO, verifiedAt = null, verifiedBy = null,
        notes = null, createdBy = "u-1", createdAt = 1L, idempotencyKey = null,
    )

    @Test
    fun `exito y replayed persisten el mapeo local a remoto`() = runTest {
        authorizeContext()
        // La operación depende del par: se encola y envía primero.
        enqueue(SyncPayloads.createCurrencyPair(pair))
        enqueue(SyncPayloads.createOperation(operation))
        dispatcher().dispatchPending()
        assertEquals("remote-op-1",
            outbox.remoteId(SyncEntityTypes.OPERATION, "op-1", orgId))
        // Una segunda entrega "replayed" del mismo recurso no duplica el mapa.
        outbox.markSent("obx-sync-op-op-1",
            RemoteIdMapping(SyncEntityTypes.OPERATION, "op-1", orgId, "remote-op-1"))
        assertEquals(2, db.remoteIdMapDao().count()) // par + operación
    }

    @Test
    fun `las referencias salen con ids remotos en rate operation associate y transition`() = runTest {
        authorizeContext()
        enqueue(SyncPayloads.createCurrencyPair(pair))
        enqueue(SyncPayloads.createCurrencyRate(rate))
        enqueue(SyncPayloads.createOperation(operation))
        enqueue(SyncPayloads.createMovement(movement))
        enqueue(SyncPayloads.associateMovement(movement, MovementOperationRole.ORIGEN))
        enqueue(SyncPayloads.transitionMovement(movement, MovementStatus.CONFIRMADO, 1L)!!)
        dispatcher().dispatchPending()

        val byKey = sent.associateBy { it.idempotencyKey }
        // create-* enviados con ids locales en payload (se resuelven al
        // materializar el recurso remoto, no al crear el comando).
        assertTrue(byKey.containsKey("sync-pair-pair-1"))
        assertTrue(byKey.containsKey("sync-mov-mov-1"))
        // Tasa y operación viajan con el pairId remoto.
        val rateSent = byKey.getValue("sync-rate-rate-1")
        assertTrue(rateSent.payloadJson, rateSent.payloadJson.contains("\"pairId\":\"remote-pair-1\""))
        val opSent = byKey.getValue("sync-op-op-1")
        assertTrue(opSent.payloadJson, opSent.payloadJson.contains("\"pairId\":\"remote-pair-1\""))
        // Asociación con operationId/movementId remotos.
        val assocSent = byKey.getValue("sync-assoc-mov-1-op-1-ORIGIN")
        assertTrue(assocSent.payloadJson, assocSent.payloadJson.contains("\"operationId\":\"remote-op-1\""))
        assertTrue(assocSent.payloadJson, assocSent.payloadJson.contains("\"movementId\":\"remote-mov-1\""))
        // Transición con el movementId remoto en el endpoint.
        val transSent = byKey.getValue("sync-trans-mov-1-CONFIRMED-1")
        assertEquals("movements/remote-mov-1/transitions", transSent.endpoint)
        assertEquals(6, sent.size)
        assertTrue(outbox.pending().isEmpty())
    }

    @Test
    fun `hijo queda BLOCKED si el padre no esta enviado ni existe`() = runTest {
        authorizeContext()
        // Dependencia declarada pero el comando padre nunca se encoló.
        enqueue(SyncPayloads.createOperation(operation.copy(pairId = "pair-huerfano")))
        dispatcher().dispatchPending()
        val entry = outbox.all().single()
        assertEquals(OutboxStatus.BLOCKED, entry.status)
        assertTrue(entry.lastError!!.contains("dependencia pendiente"))
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `dependencia PENDING bloquea al hijo aunque el createdAt sea menor`() = runTest {
        authorizeContext()
        // Hijo encolado ANTES que el padre (createdAt menor): el orden por
        // dependencias prima sobre el orden de llegada.
        enqueue(SyncPayloads.createCurrencyRate(rate))
        enqueue(SyncPayloads.createCurrencyPair(pair))
        dispatcher().dispatchPending()
        val rateEntry = outbox.findByIdempotencyKey("sync-rate-rate-1")!!
        assertEquals(OutboxStatus.BLOCKED, rateEntry.status)
        assertTrue(rateEntry.lastError!!.contains("sync-pair-pair-1"))
        // El padre sí se envió.
        assertEquals(listOf("sync-pair-pair-1"), sent.map { it.idempotencyKey })
        // En el siguiente despacho el hijo se desbloquea y envía.
        dispatcher().dispatchPending()
        assertEquals("remote-rate-1",
            outbox.remoteId(SyncEntityTypes.RATE, "rate-1", orgId))
    }

    @Test
    fun `padre FAILED bloquea hijos y el reintento exitoso los desbloquea`() = runTest {
        authorizeContext()
        enqueue(SyncPayloads.createCurrency(Currency("USD", "Dólar", "$", 2)))
        val child = SyncPayloads.createCurrencyPair(pair)
        enqueue(child)
        outcomes["sync-currency-USD"] = SendOutcome.Permanent("HTTP 422")
        val r1 = dispatcher().dispatchPending()
        assertEquals(1, r1.failed)
        assertEquals(1, r1.blocked)
        val parent = outbox.findByIdempotencyKey("sync-currency-USD")!!
        assertEquals(OutboxStatus.FAILED, parent.status)
        val blocked = outbox.findByIdempotencyKey("sync-pair-pair-1")!!
        assertEquals(OutboxStatus.BLOCKED, blocked.status)
        assertTrue(sent.map { it.idempotencyKey } == listOf("sync-currency-USD"))

        // Reintento manual del padre (como hace SyncUseCases.retry) +
        // desbloqueo de hijos; el siguiente despacho los envía en orden.
        outbox.retry(parent.id)
        outbox.unblockDependents("sync-currency-USD")
        outcomes.remove("sync-currency-USD")
        val r2 = dispatcher().dispatchPending()
        // USD reintentada + par desbloqueado (su otra dependencia de moneda
        // no existe en el outbox, luego no bloquea).
        assertEquals(2, r2.dispatched)
        assertTrue(outbox.pending().isEmpty())
    }

    @Test
    fun `el mapeo no se mezcla entre organizaciones`() = runTest {
        authorizeContext()
        enqueue(SyncPayloads.createCurrencyPair(pair))
        enqueue(SyncPayloads.createOperation(operation), org = orgId)
        dispatcher().dispatchPending()
        assertEquals("remote-op-1", outbox.remoteId("OPERATION", "op-1", orgId))
        // La misma pareja (tipo, localId) en otra organización no resuelve.
        assertNull(outbox.remoteId("OPERATION", "op-1", "33333333-3333-3333-3333-333333333333"))
        // Una operación de otra org que referencie op-1 queda BLOCKED.
        enqueue(SyncPayloads.createCurrencyRate(rate.copy(id = "rate-9", pairId = "op-1")),
            org = "33333333-3333-3333-3333-333333333333")
        dispatcher().dispatchPending()
        // La entrada de la otra org ni siquiera se evalúa (org verificada es orgId).
        assertEquals(OutboxStatus.PENDING,
            outbox.findByIdempotencyKey("sync-rate-rate-9")!!.status)
        assertTrue(sent.none { it.idempotencyKey == "sync-rate-rate-9" })
    }

    @Test
    fun `sin red ni configuracion nada cambia en dependencias ni mapeo`() = runTest {
        authorizeContext()
        enqueue(SyncPayloads.createOperation(operation))
        enqueue(SyncPayloads.createCurrencyRate(rate))
        val report = dispatcher(enabled = false).dispatchPending()
        assertEquals("sync_not_configured", report.skippedReason)
        assertTrue(sent.isEmpty())
        assertTrue(db.remoteIdMapDao().count() == 0)
        assertTrue(outbox.pending().all { it.status == OutboxStatus.PENDING })
    }
}
