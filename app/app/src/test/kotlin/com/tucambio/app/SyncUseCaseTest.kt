package com.tucambio.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.tucambio.app.application.SyncUseCases
import com.tucambio.app.data.local.SyncStatusStore
import com.tucambio.app.data.local.TuCambioDatabase
import com.tucambio.app.data.repository.AuditRepositoryImpl
import com.tucambio.app.data.repository.OutboxRepositoryImpl
import com.tucambio.app.domain.model.OutboxEntry
import com.tucambio.app.domain.model.OutboxStatus
import com.tucambio.app.domain.model.Role
import com.tucambio.app.domain.model.UserProfile
import com.tucambio.app.domain.repository.OutboxRepository
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ADR-018: permisos, auditoría y ciclo de vida de las acciones manuales
 * de la pantalla de sincronización (reintentar / reintentar todos /
 * descartar / sincronizar ahora).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SyncUseCaseTest {

    private lateinit var db: TuCambioDatabase
    private lateinit var outbox: OutboxRepository
    private lateinit var context: Context

    private val admin = UserProfile("admin", "Admin", Role.ADMIN)
    private val ops = UserProfile("ops", "Ops", Role.OPERACIONES)
    private val socio = UserProfile("socio", "Socio", Role.SOCIO)

    private var syncNowCalls = 0
    private var unavailable: String? = null

    private lateinit var uc: SyncUseCases

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, TuCambioDatabase::class.java).build()
        outbox = OutboxRepositoryImpl(db)
        syncNowCalls = 0
        unavailable = null
        uc = SyncUseCases(
            outbox = outbox,
            audit = AuditRepositoryImpl(db.auditDao()),
            statusStore = SyncStatusStore(context),
            enqueueSyncNow = { syncNowCalls++ },
            unavailableReason = { unavailable },
        )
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

    private suspend fun entry(
        id: String,
        status: OutboxStatus,
        attempts: Int = 3,
        key: String = "sync-$id",
        dependsOn: List<String> = emptyList(),
    ) = outbox.enqueue(OutboxEntry(
        id = id, commandType = "create-operation", endpoint = "operations",
        payloadJson = "{}", idempotencyKey = key, organizationId = "org-1",
        status = status, attempts = attempts, lastError = "boom",
        createdAt = 1L, updatedAt = 1L, dependsOnKeys = dependsOn,
        resourceEntityType = "OPERATION", resourceLocalId = "op-1",
    ))

    @Test
    fun `socio no puede ver ni actuar sobre la sincronizacion`() = runTest {
        assertFalse(uc.canView(socio))
        assertFalse(uc.canAct(socio))
        entry("e1", OutboxStatus.FAILED)
        expectThrows<IllegalArgumentException> { uc.retryEntry(socio, "e1") }
        expectThrows<IllegalArgumentException> { uc.syncNow(socio) }
    }

    @Test
    fun `operaciones puede leer pero no ejecutar acciones`() = runTest {
        assertTrue(uc.canView(ops))
        assertFalse(uc.canAct(ops))
        entry("e1", OutboxStatus.FAILED)
        expectThrows<IllegalArgumentException> { uc.retryEntry(ops, "e1") }
        expectThrows<IllegalArgumentException> { uc.discardEntry(ops, "e1", "motivo") }
    }

    @Test
    fun `reintentar resetea intentos y desbloquea hijos auditado`() = runTest {
        entry("padre", OutboxStatus.FAILED, attempts = 5, key = "sync-padre")
        entry("hijo", OutboxStatus.BLOCKED, attempts = 0, key = "sync-hijo",
            dependsOn = listOf("sync-padre"))
        uc.retryEntry(admin, "padre")
        val padre = outbox.byId("padre")!!
        assertEquals(OutboxStatus.PENDING, padre.status)
        assertEquals(0, padre.attempts)
        assertEquals(OutboxStatus.PENDING, outbox.byId("hijo")!!.status)
        val events = db.auditDao().forEntity("OutboxEntry", "padre")
        assertTrue(events.any { it.action == "SYNC_RETRY" && it.actorId == "admin" })
    }

    @Test
    fun `reintentar todos los fallidos deja el resto intacto`() = runTest {
        entry("f1", OutboxStatus.FAILED, key = "sync-f1")
        entry("f2", OutboxStatus.FAILED, key = "sync-f2")
        entry("ok", OutboxStatus.SENT, key = "sync-ok")
        entry("pend", OutboxStatus.PENDING, key = "sync-pend")
        uc.retryAllFailed(admin)
        assertEquals(OutboxStatus.PENDING, outbox.byId("f1")!!.status)
        assertEquals(OutboxStatus.PENDING, outbox.byId("f2")!!.status)
        assertEquals(OutboxStatus.SENT, outbox.byId("ok")!!.status)
        assertEquals(OutboxStatus.PENDING, outbox.byId("pend")!!.status)
        assertEquals(2,
            db.auditDao().forEntity("OutboxEntry", "f1").count { it.action == "SYNC_RETRY" } +
                db.auditDao().forEntity("OutboxEntry", "f2").count { it.action == "SYNC_RETRY" })
    }

    @Test
    fun `descartar exige motivo y estado fallido`() = runTest {
        entry("f1", OutboxStatus.FAILED)
        entry("p1", OutboxStatus.PENDING)
        expectThrows<IllegalArgumentException> { uc.discardEntry(admin, "f1", "  ") }
        expectThrows<IllegalArgumentException> { uc.discardEntry(admin, "p1", "motivo") }
        uc.discardEntry(admin, "f1", "duplicado en servidor")
        val e = outbox.byId("f1")!!
        assertEquals(OutboxStatus.DISCARDED, e.status)
        assertTrue(e.lastError!!.contains("duplicado en servidor"))
        val events = db.auditDao().forEntity("OutboxEntry", "f1")
        assertTrue(events.any { it.action == "SYNC_DISCARD" && it.actorId == "admin" })
    }

    @Test
    fun `sincronizar ahora encola work o devuelve el motivo`() = runTest {
        unavailable = "Sincronización no configurada"
        assertEquals("Sincronización no configurada", uc.syncNow(admin))
        assertEquals(0, syncNowCalls)
        unavailable = null
        assertNull(uc.syncNow(admin))
        assertEquals(1, syncNowCalls)
        val events = db.auditDao().forEntity("Outbox", "sync")
        assertTrue(events.any { it.action == "SYNC_NOW" })
    }
}
