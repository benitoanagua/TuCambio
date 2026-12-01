package com.tucambio.app

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.tucambio.app.data.local.MIGRATION_1_2
import com.tucambio.app.data.local.MIGRATION_2_3
import com.tucambio.app.data.local.MIGRATION_3_4
import com.tucambio.app.data.local.MIGRATION_4_5
import com.tucambio.app.data.local.MIGRATION_5_6
import com.tucambio.app.data.local.MIGRATION_6_7
import com.tucambio.app.data.local.MIGRATION_7_8
import com.tucambio.app.data.local.MIGRATION_8_9
import com.tucambio.app.data.local.MIGRATION_9_10
import com.tucambio.app.data.local.MIGRATION_10_11
import com.tucambio.app.data.local.MIGRATION_11_12
import com.tucambio.app.data.local.MIGRATION_12_13
import com.tucambio.app.data.local.MIGRATION_13_14
import com.tucambio.app.data.local.MIGRATION_14_15
import com.tucambio.app.data.local.MIGRATION_15_16
import com.tucambio.app.data.local.MIGRATION_16_17
import com.tucambio.app.data.local.MIGRATION_17_18
import com.tucambio.app.data.local.MIGRATION_18_19
import com.tucambio.app.data.local.MIGRATION_19_20
import com.tucambio.app.data.local.MIGRATION_20_21
import com.tucambio.app.data.local.MIGRATION_17_18
import com.tucambio.app.data.local.TuCambioDatabase
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Gate PR-01: valida las migraciones Room reales desde los esquemas
 * versionados (v1→v20 completa y casos puntuales v3→v20 … v16→v20) usando
 * `MigrationTestHelper` sobre los esquemas JSON exportados en
 * `app/schemas/` (expuestos como assets). A diferencia de MigrationTest,
 * que ejercita el SQL de cada migración de forma aislada, aquí Room crea
 * la base en la versión antigua a partir del esquema versionado, aplica
 * las migraciones registradas y valida el esquema final contra las
 * entidades actuales.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoomSchemaMigrationTest {

    @get:Rule
    val migrationHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        TuCambioDatabase::class.java,
    )

    private fun seedV1Data(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL(
            "INSERT INTO pair_configurations (pairId, enabled, buyEnabled, sellEnabled, " +
                "rateIntervalMinutes, minAmount, maxAmount) " +
                "VALUES ('pair-usd-bob', 1, 1, 0, 60, 'USD=10', 'USD=5000')"
        )
        db.execSQL(
            "INSERT INTO audit_events (id, entityType, entityId, action, actorId, actorRole, `at`, detail, correlationId) " +
                "VALUES ('evt-seed', 'Operation', 'op-1', 'CREATED', 'admin', 'ADMIN', 1000, NULL, NULL)"
        )
    }

    private fun assertMigratedState(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        // La fila anterior a la migración se conserva y la ventana quedó disponible.
        db.query(
            "SELECT pairId, enabled, minAmount, depositWindowTimeZone FROM pair_configurations"
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("pair-usd-bob", c.getString(0))
            assertEquals(1, c.getInt(1))
            assertEquals("USD=10", c.getString(2))
            assertTrue(c.isNull(3))
        }

        // El evento de auditoría sobrevivió y los triggers append-only están activos.
        db.query("SELECT id, action FROM audit_events").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("evt-seed", c.getString(0))
            assertEquals("CREATED", c.getString(1))
        }
        try {
            db.execSQL("UPDATE audit_events SET action = 'TAMPERED' WHERE id = 'evt-seed'")
            fail("audit_events debe seguir siendo append-only tras migrar")
        } catch (_: android.database.sqlite.SQLiteConstraintException) { }
        try {
            db.execSQL("DELETE FROM audit_events WHERE id = 'evt-seed'")
            fail("audit_events debe seguir siendo append-only tras migrar")
        } catch (_: android.database.sqlite.SQLiteConstraintException) { }
    }

    @Test
    fun `migracion real v1 a v13 conserva datos y valida esquema`() {
        val oldDb = migrationHelper.createDatabase("schema-v1.db", 1)
        seedV1Data(oldDb)
        migrationHelper.closeWhenFinished(oldDb)

        val migrated = migrationHelper.runMigrationsAndValidate(
            "schema-v1.db", 21, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21,
        )
        try {
            assertMigratedState(migrated)
        } finally {
            migrated.close()
        }
    }

    @Test
    fun `migracion real v3 a v13 anade zona efectiva conservando movimientos`() {
        val oldDb = migrationHelper.createDatabase("schema-v3.db", 3)
        oldDb.execSQL(
            "INSERT INTO movements (id, currencyCode, amount, direction, effectiveAt, institution, " +
                "reference, accountLabel, operationId, operationRole, status, verifiedAt, verifiedBy, " +
                "notes, createdBy, createdAt, idempotencyKey, kind) " +
                "VALUES ('mov-1', 'USD', '100.00', 'INGRESO', 1700000000000, 'Banco', 'REF-1', NULL, " +
                "NULL, NULL, 'DECLARADO', NULL, NULL, NULL, 'usr', 1700000000000, 'key-1', 'EXTERNO')"
        )
        migrationHelper.closeWhenFinished(oldDb)

        val migrated = migrationHelper.runMigrationsAndValidate(
            "schema-v3.db", 21, true, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21,
        )
        try {
            migrated.query(
                "SELECT id, effectiveAt, effectiveZone FROM movements WHERE id = 'mov-1'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("mov-1", c.getString(0))
                assertEquals(1700000000000L, c.getLong(1))
                assertTrue(c.isNull(2))
            }
        } finally {
            migrated.close()
        }
    }

    @Test
    fun `migracion real v4 a v13 anade version e idempotencia de operaciones`() {
        val oldDb = migrationHelper.createDatabase("schema-v4.db", 4)
        oldDb.execSQL(
            "INSERT INTO operations (id, type, pairId, sourceCurrencyCode, " +
                "targetCurrencyCode, requestedAmount, status, ownerId, createdBy, " +
                "createdAt, updatedAt) " +
                "VALUES ('op-1', 'COMPRA', 'pair-usd-bob', 'USD', 'BOB', " +
                "'USD=100.00', 'BORRADOR', 'usr', 'usr', 1700000000000, 1700000000000)"
        )
        migrationHelper.closeWhenFinished(oldDb)

        val migrated = migrationHelper.runMigrationsAndValidate(
            "schema-v4.db", 21, true, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21,
        )
        try {
            migrated.query(
                "SELECT id, version, idempotencyKey FROM operations WHERE id = 'op-1'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("op-1", c.getString(0))
                assertEquals(1, c.getInt(1))
                assertTrue(c.isNull(2))
            }
            // El índice único de idempotencyKey rechaza duplicados.
            migrated.execSQL(
                "INSERT INTO operations (id, type, pairId, sourceCurrencyCode, " +
                    "targetCurrencyCode, requestedAmount, status, ownerId, createdBy, " +
                    "createdAt, updatedAt, version, idempotencyKey) " +
                    "VALUES ('op-key', 'COMPRA', 'pair-usd-bob', 'USD', 'BOB', " +
                    "'USD=100.00', 'BORRADOR', 'usr', 'usr', 1700000000000, 1700000000000, " +
                    "1, 'dup-key')"
            )
            try {
                migrated.execSQL(
                    "INSERT INTO operations (id, type, pairId, sourceCurrencyCode, " +
                        "targetCurrencyCode, requestedAmount, status, ownerId, createdBy, " +
                        "createdAt, updatedAt, version, idempotencyKey) " +
                        "VALUES ('op-2', 'COMPRA', 'pair-usd-bob', 'USD', 'BOB', " +
                        "'USD=50.00', 'BORRADOR', 'usr', 'usr', 1700000000000, " +
                        "1700000000000, 1, 'dup-key')"
                )
                fail("idempotencyKey duplicado debe violar el índice único")
            } catch (_: android.database.sqlite.SQLiteConstraintException) { }
        } finally {
            migrated.close()
        }
    }

    @Test
    fun `migracion real v5 a v13 hace nullable la expiracion conservando ajustes`() {
        val oldDb = migrationHelper.createDatabase("schema-v5.db", 5)
        oldDb.execSQL(
            "INSERT INTO app_settings (`key`, roundingModeName, " +
                "operationExpirationHours, seedCompleted) " +
                "VALUES ('app', 'HALF_EVEN', 48, 1)"
        )
        migrationHelper.closeWhenFinished(oldDb)

        val migrated = migrationHelper.runMigrationsAndValidate(
            "schema-v5.db", 21, true, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21,
        )
        try {
            migrated.query(
                "SELECT roundingModeName, operationExpirationHours, seedCompleted " +
                    "FROM app_settings WHERE `key` = 'app'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("HALF_EVEN", c.getString(0))
                assertEquals(48L, c.getLong(1))
                assertEquals(1, c.getInt(2))
            }
            // La columna admite NULL tras la migración.
            migrated.execSQL(
                "UPDATE app_settings SET operationExpirationHours = NULL WHERE `key` = 'app'"
            )
            migrated.query(
                "SELECT operationExpirationHours FROM app_settings WHERE `key` = 'app'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertTrue(c.isNull(0))
            }
        } finally {
            migrated.close()
        }
    }

    @Test
    fun `migracion real v6 a v13 anade captura de destino confirmado`() {
        val oldDb = migrationHelper.createDatabase("schema-v6.db", 6)
        oldDb.execSQL(
            "INSERT INTO operations (id, type, pairId, sourceCurrencyCode, " +
                "targetCurrencyCode, requestedAmount, status, ownerId, createdBy, " +
                "createdAt, updatedAt, version) " +
                "VALUES ('op-6', 'COMPRA', 'pair-usd-bob', 'USD', 'BOB', " +
                "'USD=100.00', 'FINALIZADA', 'usr', 'usr', 1700000000000, 1700000000000, 3)"
        )
        migrationHelper.closeWhenFinished(oldDb)

        val migrated = migrationHelper.runMigrationsAndValidate(
            "schema-v6.db", 21, true, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21,
        )
        try {
            migrated.query(
                "SELECT destinationConfirmedAt, destinationConfirmedAmount, version " +
                    "FROM operations WHERE id = 'op-6'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertTrue(c.isNull(0))
                assertTrue(c.isNull(1))
                assertEquals(3, c.getInt(2))
            }
            migrated.execSQL(
                "UPDATE operations SET destinationConfirmedAt = 1700000100000, " +
                    "destinationConfirmedAmount = 'BOB=695.00' WHERE id = 'op-6'"
            )
            migrated.query(
                "SELECT destinationConfirmedAmount FROM operations WHERE id = 'op-6'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("BOB=695.00", c.getString(0))
            }
        } finally {
            migrated.close()
        }
    }

    @Test
    fun `migracion real v7 a v13 crea notas y counterpartyName conservando movimientos`() {
        val oldDb = migrationHelper.createDatabase("schema-v7.db", 7)
        oldDb.execSQL(
            "INSERT INTO movements (id, currencyCode, amount, direction, effectiveAt, " +
                "institution, reference, accountLabel, operationId, operationRole, status, " +
                "verifiedAt, verifiedBy, notes, createdBy, createdAt, idempotencyKey, kind, " +
                "effectiveZone) " +
                "VALUES ('mov-7', 'USD', '100.00', 'INGRESO', 1700000000000, 'Banco', 'REF-7', " +
                "NULL, NULL, NULL, 'DECLARADO', NULL, NULL, NULL, 'usr', 1700000000000, " +
                "'key-7', 'EXTERNO', 'America/La_Paz')"
        )
        migrationHelper.closeWhenFinished(oldDb)

        val migrated = migrationHelper.runMigrationsAndValidate(
            "schema-v7.db", 21, true, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21,
        )
        try {
            // Movimientos conservados; counterpartyName existe y admite NULL.
            migrated.query(
                "SELECT id, counterpartyName FROM movements WHERE id = 'mov-7'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("mov-7", c.getString(0))
                assertTrue(c.isNull(1))
            }
            migrated.execSQL(
                "UPDATE movements SET counterpartyName = 'Juan Pérez' WHERE id = 'mov-7'"
            )
            // La tabla de notas existe, es append-only por trigger y acepta inserts.
            migrated.execSQL(
                "INSERT INTO operation_notes (id, operationId, authorId, authorRole, kind, " +
                    "body, createdAt) VALUES ('note-1', 'op-1', 'usr', 'SOCIO', 'COMENTARIO', " +
                    "'Hola', 1700000000000)"
            )
            migrated.query(
                "SELECT body FROM operation_notes WHERE id = 'note-1'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Hola", c.getString(0))
            }
            try {
                migrated.execSQL("DELETE FROM operation_notes WHERE id = 'note-1'")
                fail("operation_notes debe ser append-only")
            } catch (_: android.database.sqlite.SQLiteConstraintException) { }
        } finally {
            migrated.close()
        }
    }

    @Test
    fun `migracion real v8 a v13 anade direccion de canal y deposito conservando datos`() {
        val oldDb = migrationHelper.createDatabase("schema-v8.db", 8)
        oldDb.execSQL(
            "INSERT INTO destinations (id, label, institution, currencyCode, channelType, " +
                "accountHolder, accountNumber, walletAddress, qrPayload, verificationMethod, " +
                "active, validFrom, validUntil, createdBy, createdAt) " +
                "VALUES ('dst-8', 'Banco', 'Banco X', 'BOB', 'BANK_TRANSFER', NULL, '123', " +
                "NULL, NULL, 'MANUAL', 1, 1700000000000, NULL, 'admin', 1700000000000)"
        )
        oldDb.execSQL(
            "INSERT INTO operations (id, type, pairId, sourceCurrencyCode, targetCurrencyCode, " +
                "requestedAmount, status, ownerId, createdBy, createdAt, updatedAt, version) " +
                "VALUES ('op-8', 'COMPRA', 'pair-usd-bob', 'USD', 'BOB', 'USD=100.00', " +
                "'BORRADOR', 'usr', 'usr', 1700000000000, 1700000000000, 1)"
        )
        migrationHelper.closeWhenFinished(oldDb)

        val migrated = migrationHelper.runMigrationsAndValidate(
            "schema-v8.db", 21, true, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21,
        )
        try {
            migrated.query(
                "SELECT direction, ownerId, isDefault FROM destinations WHERE id = 'dst-8'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("PAGO", c.getString(0))
                assertTrue(c.isNull(1))
                assertEquals(0, c.getInt(2))
            }
            migrated.query(
                "SELECT depositDestinationId, depositDestinationSnapshot FROM operations " +
                    "WHERE id = 'op-8'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertTrue(c.isNull(0))
                assertTrue(c.isNull(1))
            }
        } finally {
            migrated.close()
        }
    }

    @Test
    fun `migracion real v9 a v13 anade periodo y reapertura de cierres`() {
        val oldDb = migrationHelper.createDatabase("schema-v9.db", 9)
        oldDb.execSQL(
            "INSERT INTO caja_closings (id, closedBy, closedAt, balancesSnapshot, note) " +
                "VALUES ('caja-9', 'admin', 1700000000000, 'USD=10', NULL)"
        )
        migrationHelper.closeWhenFinished(oldDb)

        val migrated = migrationHelper.runMigrationsAndValidate(
            "schema-v9.db", 21, true, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21,
        )
        try {
            migrated.query(
                "SELECT balancesSnapshot, periodStart, totalsSnapshot, reopenedAt " +
                    "FROM caja_closings WHERE id = 'caja-9'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("USD=10", c.getString(0))
                assertTrue(c.isNull(1))
                assertTrue(c.isNull(2))
                assertTrue(c.isNull(3))
            }
            migrated.execSQL(
                "UPDATE caja_closings SET reopenedAt = 1700000100000, " +
                    "reopenedBy = 'admin', reopenReason = 'error' WHERE id = 'caja-9'"
            )
            migrated.query(
                "SELECT reopenReason FROM caja_closings WHERE id = 'caja-9'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("error", c.getString(0))
            }
        } finally {
            migrated.close()
        }
    }

    @Test
    fun `migracion real v10 a v13 crea user_profiles`() {
        val oldDb = migrationHelper.createDatabase("schema-v10.db", 10)
        migrationHelper.closeWhenFinished(oldDb)

        val migrated = migrationHelper.runMigrationsAndValidate(
            "schema-v10.db", 21, true, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21,
        )
        try {
            migrated.execSQL(
                "INSERT INTO user_profiles (id, displayName, role, active, pinHash, " +
                    "createdAt, updatedAt) VALUES ('u1', 'Admin', 'ADMIN', 1, 's\$h', 1, 1)"
            )
            migrated.query(
                "SELECT displayName, role, active FROM user_profiles WHERE id = 'u1'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Admin", c.getString(0))
                assertEquals("ADMIN", c.getString(1))
                assertEquals(1, c.getInt(2))
            }
        } finally {
            migrated.close()
        }
    }

    @Test
    fun `migracion real v11 a v13 anade hora de cierre de caja`() {
        val oldDb = migrationHelper.createDatabase("schema-v11.db", 11)
        oldDb.execSQL(
            "INSERT INTO app_settings (`key`, roundingModeName, operationExpirationHours, " +
                "seedCompleted) VALUES ('app', 'HALF_EVEN', 24, 1)"
        )
        migrationHelper.closeWhenFinished(oldDb)

        val migrated = migrationHelper.runMigrationsAndValidate(
            "schema-v11.db", 21, true, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21,
        )
        try {
            migrated.query(
                "SELECT roundingModeName, operationExpirationHours, cajaClosingTimeMinutes " +
                    "FROM app_settings WHERE `key` = 'app'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("HALF_EVEN", c.getString(0))
                assertEquals(24L, c.getLong(1))
                assertTrue(c.isNull(2))
            }
        } finally {
            migrated.close()
        }
    }

    @Test
    fun `migracion real v12 a v13 crea tablas de organizacion y membresias`() {
        val oldDb = migrationHelper.createDatabase("schema-v12.db", 12)
        oldDb.execSQL(
            "INSERT INTO user_profiles (id, displayName, role, active, pinHash, " +
                "createdAt, updatedAt) VALUES ('u12', 'Socio', 'SOCIO', 1, NULL, 1, 1)"
        )
        migrationHelper.closeWhenFinished(oldDb)

        val migrated = migrationHelper.runMigrationsAndValidate(
            "schema-v12.db", 21, true, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21,
        )
        try {
            // Las tablas D02 existen y admiten escritura/lectura.
            // (La identidad remota perfil↔auth.users vive en ProfileRepository,
            // no en Room — ver ADR-005/ADR-006.)
            migrated.execSQL(
                "INSERT INTO organizations (id, name, slug, status, syncedAt) " +
                    "VALUES ('org-1', 'Casa Central', 'casa-central', 'ACTIVE', 1700000000000)"
            )
            migrated.execSQL(
                "INSERT INTO organization_memberships (id, organizationId, remoteUserId, " +
                    "status, joinedAt, syncedAt) VALUES ('m-1', 'org-1', " +
                    "'11111111-1111-1111-1111-111111111111', 'ACTIVE', 1700000000000, " +
                    "1700000000000)"
            )
            migrated.query(
                "SELECT m.status, o.status FROM organization_memberships m " +
                    "JOIN organizations o ON o.id = m.organizationId WHERE m.id = 'm-1'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("ACTIVE", c.getString(0))
                assertEquals("ACTIVE", c.getString(1))
            }
            // El perfil local preexistente se conserva.
            migrated.query(
                "SELECT displayName FROM user_profiles WHERE id = 'u12'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Socio", c.getString(0))
            }
        } finally {
            migrated.close()
        }
    }

    @Test
    fun `migracion real v14 a v17 crea contrapartes ajustes outbox y mapa remoto`() {
        val oldDb = migrationHelper.createDatabase("schema-v14.db", 14)
        migrationHelper.closeWhenFinished(oldDb)

        val migrated = migrationHelper.runMigrationsAndValidate(
            "schema-v14.db", 21, true, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21,
        )
        try {
            migrated.execSQL(
                "INSERT INTO counterparties (id, organizationId, name, kind, parentId, " +
                    "active, createdBy, createdAt) VALUES ('cp-1', 'org-1', 'Casa Norte', " +
                    "'SUCURSAL', NULL, 1, 'u1', 1700000000000)"
            )
            migrated.execSQL(
                "INSERT INTO organization_settings (organizationId, operationTtlHours) " +
                    "VALUES ('org-1', 48)"
            )
            migrated.execSQL(
                "INSERT INTO outbox_entries (id, commandType, endpoint, payloadJson, " +
                    "idempotencyKey, organizationId, status, attempts, lastError, " +
                    "createdAt, updatedAt) VALUES ('obx-1', 'create-operation', " +
                    "'operations', '{}', 'sync-op-1', 'org-1', 'PENDING', 0, NULL, " +
                    "1700000000000, 1700000000000)"
            )
            migrated.query(
                "SELECT operationTtlHours FROM organization_settings WHERE organizationId = 'org-1'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(48L, c.getLong(0))
            }
            migrated.query(
                "SELECT status, idempotencyKey FROM outbox_entries WHERE id = 'obx-1'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("PENDING", c.getString(0))
                assertEquals("sync-op-1", c.getString(1))
            }
        } finally {
            migrated.close()
        }
    }

    @Test
    fun `migracion real v15 a v17 anade dependencias outbox y remote_id_map`() {
        val oldDb = migrationHelper.createDatabase("schema-v15.db", 15)
        oldDb.execSQL(
            "INSERT INTO outbox_entries (id, commandType, endpoint, payloadJson, " +
                "idempotencyKey, organizationId, status, attempts, lastError, " +
                "createdAt, updatedAt) VALUES ('obx-15', 'create-operation', " +
                "'operations', '{}', 'sync-op-15', 'org-1', 'PENDING', 0, NULL, " +
                "1700000000000, 1700000000000)"
        )
        migrationHelper.closeWhenFinished(oldDb)

        val migrated = migrationHelper.runMigrationsAndValidate(
            "schema-v15.db", 21, true, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21,
        )
        try {
            // La entrada preexistente conserva sus datos y admite las
            // columnas nuevas (dependencias y referencia de recurso).
            migrated.execSQL(
                "UPDATE outbox_entries SET dependsOnKeys = '[\"sync-pair-p1\"]', " +
                    "resourceEntityType = 'OPERATION', resourceLocalId = 'op-15' " +
                    "WHERE id = 'obx-15'"
            )
            migrated.query(
                "SELECT status, dependsOnKeys, resourceEntityType, resourceLocalId " +
                    "FROM outbox_entries WHERE id = 'obx-15'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("PENDING", c.getString(0))
                assertEquals("[\"sync-pair-p1\"]", c.getString(1))
                assertEquals("OPERATION", c.getString(2))
                assertEquals("op-15", c.getString(3))
            }
            // remote_id_map existe con PK compuesta y admite escritura.
            migrated.execSQL(
                "INSERT INTO remote_id_map (entityType, localId, organizationId, " +
                    "remoteId, createdAt) VALUES ('PAIR', 'pair-1', 'org-1', " +
                    "'11111111-1111-1111-1111-111111111111', 1700000000000)"
            )
            migrated.query(
                "SELECT remoteId FROM remote_id_map WHERE entityType = 'PAIR' " +
                    "AND localId = 'pair-1' AND organizationId = 'org-1'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("11111111-1111-1111-1111-111111111111", c.getString(0))
            }
        } finally {
            migrated.close()
        }
    }

    @Test
    fun `migracion real v16 a v17 anade actor y marca de cascada al outbox`() {
        val oldDb = migrationHelper.createDatabase("schema-v16.db", 16)
        oldDb.execSQL(
            "INSERT INTO outbox_entries (id, commandType, endpoint, payloadJson, " +
                "idempotencyKey, organizationId, status, attempts, lastError, " +
                "createdAt, updatedAt, dependsOnKeys, resourceEntityType, " +
                "resourceLocalId) VALUES ('obx-16', 'create-operation', 'operations', " +
                "'{}', 'sync-op-16', NULL, 'PENDING', 0, NULL, 1700000000000, " +
                "1700000000000, NULL, 'OPERATION', 'op-16')"
        )
        migrationHelper.closeWhenFinished(oldDb)

        val migrated = migrationHelper.runMigrationsAndValidate(
            "schema-v16.db", 21, true, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21,
        )
        try {
            // La entrada legada conserva sus datos; las columnas nuevas
            // quedan NULL y admiten escritura.
            migrated.query(
                "SELECT status, organizationId, actorProfileId, discardedByCascadeOf " +
                    "FROM outbox_entries WHERE id = 'obx-16'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("PENDING", c.getString(0))
                assertTrue(c.isNull(1))
                assertTrue(c.isNull(2))
                assertTrue(c.isNull(3))
            }
            migrated.execSQL(
                "UPDATE outbox_entries SET actorProfileId = 'u-1', " +
                    "discardedByCascadeOf = 'sync-op-15' WHERE id = 'obx-16'"
            )
            migrated.query(
                "SELECT actorProfileId, discardedByCascadeOf FROM outbox_entries " +
                    "WHERE id = 'obx-16'"
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("u-1", c.getString(0))
                assertEquals("sync-op-15", c.getString(1))
            }
        } finally {
            migrated.close()
        }
    }
}
