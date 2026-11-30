package com.tucambio.app.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tucambio.app.application.DispatchReport
import com.tucambio.app.ui.theme.ThemeMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

/**
 * Persistencia local de las preferencias DataStore (tema, estado de sync,
 * marca de backfill) bajo Robolectric, sin emulador ni red.
 *
 * Los DataStore son singletons por proceso dentro del sandbox de Robolectric:
 * ningún test asume el estado inicial, siempre escribe antes de leer y usa
 * claves únicas por prueba.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DataStoreStoresTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `theme preference round-trips between modes`() = runTest {
        val store = ThemePreferenceStore(context)
        store.set(ThemeMode.LIGHT.name)
        assertEquals(ThemeMode.LIGHT.name, store.observe().first())
        store.set(ThemeMode.SYSTEM.name)
        assertEquals(ThemeMode.SYSTEM.name, store.observe().first())
        store.set(ThemeMode.DARK.name)
        assertEquals(ThemeMode.DARK.name, store.observe().first())
    }

    @Test
    fun `sync status store persists last dispatch report`() = runTest {
        val store = SyncStatusStore(context)

        store.save(DispatchReport(
            dispatched = 3, failed = 1, retried = 2, blocked = 1,
            skippedReason = null,
        ))
        val report = store.observe().first()!!
        assertEquals(3, report.dispatched)
        assertEquals(1, report.failed)
        assertEquals(2, report.retried)
        assertEquals(1, report.blocked)
        assertNull(report.skippedReason)
        assertTrue(report.at > 0)

        // Un informe "skipped" limpia los contadores y guarda el motivo.
        store.save(DispatchReport(
            dispatched = 0, failed = 0, retried = 0,
            skippedReason = "sync_not_configured",
        ))
        val skipped = store.observe().first()!!
        assertEquals("sync_not_configured", skipped.skippedReason)
        assertEquals(0, skipped.dispatched)
    }

    @Test
    fun `backfill mark is per-organization`() = runTest {
        val store = SyncStatusStore(context)
        val orgA = "org-ds-${UUID.randomUUID()}"
        val orgB = "org-ds-${UUID.randomUUID()}"
        assertNull(store.backfillDoneAt(orgA))
        assertNull(store.backfillDoneAt(orgB))

        store.markBackfillDone(orgA)
        assertNotNull(store.backfillDoneAt(orgA))
        assertNull(store.backfillDoneAt(orgB))
    }
}
