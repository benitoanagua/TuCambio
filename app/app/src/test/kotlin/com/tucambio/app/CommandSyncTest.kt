package com.tucambio.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.tucambio.app.application.*
import com.tucambio.app.data.local.*
import com.tucambio.app.data.repository.*
import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * PR-31: outbox durable + dispatcher fail-closed.
 * Cubre: encolado idempotente, rechazo de payload distinto con misma clave,
 * no-despatch sin configuración, bloqueo por membresía revocada y
 * reintento sin duplicar entradas.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CommandSyncTest {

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
    private var sendOutcome: SendOutcome = SendOutcome.Accepted()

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
        sent.clear()
        remoteVerified = true
        token = "token"
        sendOutcome = SendOutcome.Accepted()
    }

    @After
    fun tearDown() { db.close() }

    private fun entry(
        key: String = "sync-op-op-1",
        org: String? = orgId,
        payload: String = """{"code":"USD","name":"US Dollar","decimalPlaces":2}""",
    ) = OutboxEntry(
        id = "obx-$key", commandType = "create-currency",
        endpoint = "currencies", payloadJson = payload,
        idempotencyKey = key, organizationId = org,
        status = OutboxStatus.PENDING, attempts = 0, lastError = null,
        createdAt = 1L, updatedAt = 1L,
    )

    private fun dispatcher(enabled: Boolean = true) = CommandDispatcher(
        outbox = outbox,
        organizationUseCases = organizationUseCases,
        sender = RemoteCommandSender { e, _, _ ->
            sent += e
            sendOutcome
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

    @Test
    fun `enqueue es idempotente por clave y rechaza payload distinto`() = runTest {
        outbox.enqueue(entry())
        // Misma clave + mismo contenido → devuelve la existente, no duplica.
        val again = outbox.enqueue(entry())
        assertEquals("obx-sync-op-op-1", again.id)
        assertEquals(1, outbox.pending().size)
        // Misma clave + payload distinto → rechazo explícito.
        try {
            outbox.enqueue(entry(payload = """{"requestedAmount":"999"}"""))
            fail("Se esperaba rechazo por clave de idempotencia reutilizada")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("idempotencia"))
        }
        assertEquals(1, outbox.pending().size)
    }

    @Test
    fun `sin configuracion no se despacha y el outbox queda intacto`() = runTest {
        authorizeContext()
        outbox.enqueue(entry())
        val report = dispatcher(enabled = false).dispatchPending()
        assertEquals("sync_not_configured", report.skippedReason)
        assertTrue(sent.isEmpty())
        assertEquals(1, outbox.pending().size)
    }

    @Test
    fun `sin sesión remota no se despacha nada`() = runTest {
        authorizeContext()
        outbox.enqueue(entry())
        token = null
        val report = dispatcher().dispatchPending()
        assertEquals("no_remote_session", report.skippedReason)
        assertTrue(sent.isEmpty())
        assertEquals(OutboxStatus.PENDING, outbox.pending().single().status)
    }

    @Test
    fun `membresia revocada bloquea todo el lote`() = runTest {
        authorizeContext()
        outbox.enqueue(entry(key = "k1"))
        outbox.enqueue(entry(key = "k2"))
        remoteVerified = false // el servidor ya no confirma la membresía
        val report = dispatcher().dispatchPending()
        assertEquals("remote_authorization_unavailable", report.skippedReason)
        assertTrue(sent.isEmpty())
        assertEquals(2, outbox.pending().size)
    }

    @Test
    fun `despacho marca sent y no reintenta el mismo comando`() = runTest {
        authorizeContext()
        outbox.enqueue(entry())
        val first = dispatcher().dispatchPending()
        assertEquals(1, first.dispatched)
        assertTrue(outbox.pending().isEmpty())
        // Segundo despacho: nada pendiente → no vuelve a enviar.
        val second = dispatcher().dispatchPending()
        assertEquals("outbox_empty", second.skippedReason)
        assertEquals(1, sent.size)
    }

    @Test
    fun `fallo transitorio reintenta sin duplicar y 4xx marca failed`() = runTest {
        authorizeContext()
        outbox.enqueue(entry(key = "k-net"))
        outbox.enqueue(entry(key = "k-4xx"))
        sendOutcome = SendOutcome.Transient("timeout")
        val r1 = dispatcher().dispatchPending()
        assertEquals(2, r1.retried)
        assertEquals(2, outbox.pending().size)
        assertEquals(1, outbox.pending().first { it.idempotencyKey == "k-net" }.attempts)
        // Reintento con mismo comando: el sender recibe la MISMA entrada
        // (mismo idempotencyKey), nunca una duplicada.
        sendOutcome = SendOutcome.Permanent("HTTP 422")
        dispatcher().dispatchPending()
        assertTrue(outbox.pending().isEmpty())
        // Cada entrada se envió exactamente 2 veces (1 transitorio + 1
        // permanente); el reintento reutiliza la misma idempotencyKey,
        // nunca crea una entrada duplicada.
        assertEquals(2, sent.count { it.idempotencyKey == "k-net" })
        assertEquals(2, sent.count { it.idempotencyKey == "k-4xx" })
    }

    @Test
    fun `entradas de otra organizacion no se envian`() = runTest {
        authorizeContext()
        outbox.enqueue(entry(key = "k-mia", org = orgId))
        outbox.enqueue(entry(key = "k-ajena", org = "33333333-3333-3333-3333-333333333333"))
        dispatcher().dispatchPending()
        assertEquals(listOf("k-mia"), sent.map { it.idempotencyKey })
        assertEquals(1, outbox.pending().size)
        assertEquals("k-ajena", outbox.pending().single().idempotencyKey)
    }
}
