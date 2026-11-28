package com.tucambio.app

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.tucambio.app.data.local.MIGRATION_1_2
import com.tucambio.app.data.local.MIGRATION_2_3
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifica las migraciones Room 1→2 y 2→3 sobre una base SQLite real:
 * la 1→2 conserva filas al añadir la ventana de depósitos y la 2→3
 * instala los triggers append-only de `audit_events` sin perder eventos.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MigrationTest {

    private lateinit var context: Context
    private var handle: MigrationDb.Handle? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        handle?.close()
    }

    private fun openDatabase(name: String): SupportSQLiteDatabase {
        val h = MigrationDb.open(context, name)
        handle = h
        return h.writableDatabase
    }

    @Test
    fun `migracion 1 a 2 conserva configuraciones y anade ventana`() {
        val db = openDatabase("mig12.db")
        db.execSQL(
            """
            CREATE TABLE pair_configurations (
                pairId TEXT NOT NULL PRIMARY KEY,
                enabled INTEGER NOT NULL,
                buyEnabled INTEGER NOT NULL,
                sellEnabled INTEGER NOT NULL,
                rateIntervalMinutes INTEGER NOT NULL,
                minAmount TEXT,
                maxAmount TEXT
            )
            """.trimIndent()
        )
        db.execSQL(
            "INSERT INTO pair_configurations VALUES ('pair-usd-bob', 1, 1, 0, 60, 'USD=10', 'USD=5000')"
        )

        MIGRATION_1_2.migrate(db)

        val columns = db.query("PRAGMA table_info(pair_configurations)").use { c ->
            generateSequence { if (c.moveToNext()) c.getString(1) else null }.toList()
        }
        assertTrue(
            columns.containsAll(
                listOf("depositWindowStartMinute", "depositWindowEndMinute", "depositWindowTimeZone")
            )
        )

        db.query(
            "SELECT pairId, enabled, minAmount, maxAmount, depositWindowStartMinute FROM pair_configurations"
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("pair-usd-bob", c.getString(0))
            assertEquals(1, c.getInt(1))
            assertEquals("USD=10", c.getString(2))
            assertEquals("USD=5000", c.getString(3))
            assertTrue(c.isNull(4))
        }
    }

    @Test
    fun `migracion 2 a 3 preserva eventos e instala triggers append only`() {
        val db = openDatabase("mig23.db")
        db.execSQL(
            """
            CREATE TABLE audit_events (
                id TEXT NOT NULL PRIMARY KEY,
                entityType TEXT NOT NULL,
                entityId TEXT NOT NULL,
                action TEXT NOT NULL,
                actorId TEXT NOT NULL,
                actorRole TEXT NOT NULL,
                `at` INTEGER NOT NULL,
                detail TEXT,
                correlationId TEXT
            )
            """.trimIndent()
        )
        db.execSQL(
            "INSERT INTO audit_events VALUES ('evt-1', 'Operation', 'op-1', 'CREATED', 'admin', 'ADMIN', 1000, NULL, NULL)"
        )

        MIGRATION_2_3.migrate(db)

        // INSERT sigue permitido tras la migración.
        db.execSQL(
            "INSERT INTO audit_events VALUES ('evt-2', 'Operation', 'op-1', 'APPROVED', 'ops', 'OPERACIONES', 2000, NULL, NULL)"
        )

        try {
            db.execSQL("UPDATE audit_events SET action = 'TAMPERED' WHERE id = 'evt-1'")
            fail("el trigger debe impedir UPDATE sobre audit_events")
        } catch (_: android.database.sqlite.SQLiteConstraintException) { }

        try {
            db.execSQL("DELETE FROM audit_events WHERE id = 'evt-1'")
            fail("el trigger debe impedir DELETE sobre audit_events")
        } catch (_: android.database.sqlite.SQLiteConstraintException) { }

        db.query("SELECT id, action FROM audit_events ORDER BY `at`").use { c ->
            assertEquals(2, c.count)
            assertTrue(c.moveToFirst())
            assertEquals("evt-1", c.getString(0))
            assertEquals("CREATED", c.getString(1))
        }
    }
}
