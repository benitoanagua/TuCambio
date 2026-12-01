package com.tucambio.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Protege la bitácora de auditoría incluso ante escrituras SQL fuera del DAO. */
private fun installAuditImmutability(database: SupportSQLiteDatabase) {
    database.execSQL("""
        CREATE TRIGGER IF NOT EXISTS audit_events_no_update
        BEFORE UPDATE ON audit_events
        BEGIN
            SELECT RAISE(ABORT, 'audit_events is append-only');
        END
    """.trimIndent())
    database.execSQL("""
        CREATE TRIGGER IF NOT EXISTS audit_events_no_delete
        BEFORE DELETE ON audit_events
        BEGIN
            SELECT RAISE(ABORT, 'audit_events is append-only');
        END
    """.trimIndent())
}

/** Triggers append-only del hilo de notas (tabla creada en v8). */
private fun installNotesImmutability(database: SupportSQLiteDatabase) {
    database.execSQL("""
        CREATE TRIGGER IF NOT EXISTS operation_notes_no_update
        BEFORE UPDATE ON operation_notes
        BEGIN
            SELECT RAISE(ABORT, 'operation_notes is append-only');
        END
    """.trimIndent())
    database.execSQL("""
        CREATE TRIGGER IF NOT EXISTS operation_notes_no_delete
        BEFORE DELETE ON operation_notes
        BEGIN
            SELECT RAISE(ABORT, 'operation_notes is append-only');
        END
    """.trimIndent())
}

/** Reinstala la protección al crear/abrir la base local. */
val AUDIT_IMMUTABILITY_CALLBACK = object : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        installAuditImmutability(db)
        installNotesImmutability(db)
    }

    override fun onOpen(db: SupportSQLiteDatabase) {
        installAuditImmutability(db)
        installNotesImmutability(db)
    }
}

/** Conserva los datos existentes al añadir la configuración opcional de ventana. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE pair_configurations ADD COLUMN depositWindowStartMinute INTEGER")
        db.execSQL("ALTER TABLE pair_configurations ADD COLUMN depositWindowEndMinute INTEGER")
        db.execSQL("ALTER TABLE pair_configurations ADD COLUMN depositWindowTimeZone TEXT")
    }
}


/** Añade triggers SQLite para que la auditoría sea realmente append-only. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        installAuditImmutability(db)
    }
}

/** Registra la zona IANA usada para interpretar el instante efectivo del movimiento. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE movements ADD COLUMN effectiveZone TEXT")
    }
}

/** Versión optimista e idempotencia de creación en operaciones (PR-05/PR-06). */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE operations ADD COLUMN version INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE operations ADD COLUMN idempotencyKey TEXT")
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS index_operations_idempotencyKey " +
                "ON operations(idempotencyKey)"
        )
    }
}

/**
 * Expiración configurable sin valor por defecto (PR-09 / D04 pendiente):
 * `operationExpirationHours` pasa a nullable; null = sin expiración.
 * Se reconstruye la tabla de un solo registro conservando los valores
 * ya configurados (no se puede alterar el NOT NULL en SQLite).
 */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE app_settings_new (" +
                "`key` TEXT NOT NULL, roundingModeName TEXT NOT NULL, " +
                "operationExpirationHours INTEGER, seedCompleted INTEGER NOT NULL, " +
                "PRIMARY KEY(`key`))"
        )
        db.execSQL(
            "INSERT INTO app_settings_new (`key`, roundingModeName, " +
                "operationExpirationHours, seedCompleted) " +
                "SELECT `key`, roundingModeName, operationExpirationHours, seedCompleted " +
                "FROM app_settings"
        )
        db.execSQL("DROP TABLE app_settings")
        db.execSQL("ALTER TABLE app_settings_new RENAME TO app_settings")
    }
}

/** Captura del destino confirmado al finalizar la operación (PR-07). */
val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE operations ADD COLUMN destinationConfirmedAt INTEGER")
        db.execSQL("ALTER TABLE operations ADD COLUMN destinationConfirmedAmount TEXT")
    }
}

/** Hilo de notas append-only por operación y ordenante en movimientos (PR-11). */
val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS operation_notes (" +
                "id TEXT NOT NULL PRIMARY KEY, operationId TEXT NOT NULL, " +
                "authorId TEXT NOT NULL, authorRole TEXT NOT NULL, " +
                "kind TEXT NOT NULL, body TEXT NOT NULL, createdAt INTEGER NOT NULL)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_operation_notes_operationId ON operation_notes(operationId)")
        db.execSQL("ALTER TABLE movements ADD COLUMN counterpartyName TEXT")
        installNotesImmutability(db)
    }
}

/** Dirección de canal, propiedad/predeterminado de destinos y canal de depósito (PR-13/PR-14). */
val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE destinations ADD COLUMN direction TEXT NOT NULL DEFAULT 'PAGO'")
        db.execSQL("ALTER TABLE destinations ADD COLUMN ownerId TEXT")
        db.execSQL("ALTER TABLE destinations ADD COLUMN isDefault INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE operations ADD COLUMN depositDestinationId TEXT")
        db.execSQL("ALTER TABLE operations ADD COLUMN depositDestinationSnapshot TEXT")
    }
}

/** Cierre de caja con período, totales, fuerza y reapertura (PR-17/G-CAJ-02). */
val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE caja_closings ADD COLUMN periodStart INTEGER")
        db.execSQL("ALTER TABLE caja_closings ADD COLUMN totalsSnapshot TEXT")
        db.execSQL("ALTER TABLE caja_closings ADD COLUMN forceReason TEXT")
        db.execSQL("ALTER TABLE caja_closings ADD COLUMN reopenedAt INTEGER")
        db.execSQL("ALTER TABLE caja_closings ADD COLUMN reopenedBy TEXT")
        db.execSQL("ALTER TABLE caja_closings ADD COLUMN reopenReason TEXT")
    }
}

/** Hora configurable de cierre de caja en ajustes (G-ADM-01/D10). */
val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE app_settings ADD COLUMN cajaClosingTimeMinutes INTEGER")
    }
}

/** Perfiles de usuario locales con estado activo y PIN hasheado (PR-21/G-IDP-02). */
val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS user_profiles (" +
                "id TEXT NOT NULL PRIMARY KEY, displayName TEXT NOT NULL, " +
                "role TEXT NOT NULL, active INTEGER NOT NULL, pinHash TEXT, " +
                "createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)"
        )
    }
}

/**
 * Organizaciones remotas (tenants) y membresías cacheadas (D02).
 * La identidad remota perfil↔auth.users vive en ProfileRepository
 * (ADR-005); la selección de organización activa en DataStore.
 */
val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS organizations (" +
                "id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, slug TEXT NOT NULL, " +
                "status TEXT NOT NULL, syncedAt INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS organization_memberships (" +
                "id TEXT NOT NULL PRIMARY KEY, organizationId TEXT NOT NULL, " +
                "remoteUserId TEXT NOT NULL, status TEXT NOT NULL, " +
                "joinedAt INTEGER NOT NULL, syncedAt INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_organization_memberships_remoteUserId " +
                "ON organization_memberships(remoteUserId)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_organization_memberships_organizationId " +
                "ON organization_memberships(organizationId)"
        )
    }
}

/**
 * Contrapartes (ADR-007), autorización de terceros en operaciones (D08),
 * preferencia de liquidación en perfiles (D09) y configuración por
 * organización (D04/ADR-013).
 */
val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS counterparties (" +
                "id TEXT NOT NULL PRIMARY KEY, organizationId TEXT, " +
                "name TEXT NOT NULL, kind TEXT NOT NULL, parentId TEXT, " +
                "active INTEGER NOT NULL, createdBy TEXT NOT NULL, " +
                "createdAt INTEGER NOT NULL)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_counterparties_parentId ON counterparties(parentId)")
        db.execSQL("ALTER TABLE movements ADD COLUMN counterpartyId TEXT")
        db.execSQL("ALTER TABLE destinations ADD COLUMN thirdParty INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE operations ADD COLUMN thirdPartyDestinationId TEXT")
        db.execSQL("ALTER TABLE operations ADD COLUMN thirdPartyDeclaredBy TEXT")
        db.execSQL("ALTER TABLE operations ADD COLUMN thirdPartyDeclaredAt INTEGER")
        db.execSQL("ALTER TABLE operations ADD COLUMN thirdPartyDeclaredReason TEXT")
        db.execSQL("ALTER TABLE operations ADD COLUMN thirdPartyApprovedBy TEXT")
        db.execSQL("ALTER TABLE operations ADD COLUMN thirdPartyApprovedAt INTEGER")
        db.execSQL("ALTER TABLE operations ADD COLUMN thirdPartyRejectionReason TEXT")
        db.execSQL("ALTER TABLE user_profiles ADD COLUMN payoutPreference TEXT NOT NULL DEFAULT 'POR_DEPOSITO'")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS organization_settings (" +
                "organizationId TEXT NOT NULL PRIMARY KEY, operationTtlHours INTEGER)"
        )
    }
}

/** Outbox durable de comandos de sincronización (PR-31/ADR-004). */
val MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS outbox_entries (" +
                "id TEXT NOT NULL PRIMARY KEY, commandType TEXT NOT NULL, " +
                "endpoint TEXT NOT NULL, payloadJson TEXT NOT NULL, " +
                "idempotencyKey TEXT NOT NULL, organizationId TEXT, " +
                "status TEXT NOT NULL, attempts INTEGER NOT NULL, " +
                "lastError TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_outbox_entries_status ON outbox_entries(status)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_outbox_entries_organizationId ON outbox_entries(organizationId)")
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS index_outbox_entries_idempotencyKey " +
                "ON outbox_entries(idempotencyKey)"
        )
    }
}

/**
 * Dependencias del outbox y mapeo de ids locales → remotos (ADR-017):
 * `dependsOnKeys` (JSON array de idempotencyKey padre), referencia del
 * recurso materializado por cada create-*, estados BLOCKED/DISCARDED
 * (sin columna nueva: status es TEXT) y tabla `remote_id_map` aislada
 * por organización.
 */
val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE outbox_entries ADD COLUMN dependsOnKeys TEXT")
        db.execSQL("ALTER TABLE outbox_entries ADD COLUMN resourceEntityType TEXT")
        db.execSQL("ALTER TABLE outbox_entries ADD COLUMN resourceLocalId TEXT")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS remote_id_map (" +
                "entityType TEXT NOT NULL, localId TEXT NOT NULL, " +
                "organizationId TEXT NOT NULL, remoteId TEXT NOT NULL, " +
                "createdAt INTEGER NOT NULL, " +
                "PRIMARY KEY(entityType, localId, organizationId))"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_remote_id_map_organizationId " +
                "ON remote_id_map(organizationId)"
        )
    }
}

/**
 * Endurecimiento de sincronización (ADR-019 a ADR-022): perfil originador
 * para la adopción de entradas sin organización y traza del padre que
 * descartó una entrada en cascada. `status` sigue siendo TEXT, sin columna
 * nueva para los estados.
 */
val MIGRATION_16_17 = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE outbox_entries ADD COLUMN actorProfileId TEXT")
        db.execSQL("ALTER TABLE outbox_entries ADD COLUMN discardedByCascadeOf TEXT")
    }
}

/**
 * Ventana de gracia de reapertura de caja (spec 11/13, ADR-011): el cierre
 * congela `reopenWindowEndsAt` al crearse y la configuración guarda los
 * minutos configurables por ADMIN (defecto 30).
 */
val MIGRATION_17_18 = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE app_settings ADD COLUMN cajaReopenWindowMinutes INTEGER")
        db.execSQL("ALTER TABLE caja_closings ADD COLUMN reopenWindowEndsAt INTEGER")
        db.execSQL("UPDATE app_settings SET cajaReopenWindowMinutes = 30 WHERE `key` = 'app'")
    }
}

/**
 * Límite de crédito por contraparte y moneda (ADR-038): tabla nueva,
 * sin datos que migrar.
 */
val MIGRATION_18_19 = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS counterparty_credit_limits (" +
                "counterpartyId TEXT NOT NULL, currencyCode TEXT NOT NULL, " +
                "limitAmount TEXT NOT NULL, updatedBy TEXT NOT NULL, " +
                "updatedAt INTEGER NOT NULL, " +
                "PRIMARY KEY (counterpartyId, currencyCode))"
        )
    }
}

/**
 * Cambio de contraseña obligatorio en el primer ingreso con Supabase
 * Auth (ADR-041): bandera por perfil; los perfiles existentes quedan
 * en false (ya operaban con su credencial).
 */
val MIGRATION_19_20 = object : Migration(19, 20) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE user_profiles ADD COLUMN passwordChangeRequired " +
                "INTEGER NOT NULL DEFAULT 0"
        )
    }
}

/**
 * Capacidad mensual por canal/destino (ADR-044): columna aditiva en
 * `destinations`; null conserva el comportamiento actual (sin límite).
 */
val MIGRATION_20_21 = object : Migration(20, 21) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE destinations ADD COLUMN monthlyLimitAmount TEXT")
    }
}

@Database(
    entities = [
        CurrencyEntity::class,
        CurrencyPairEntity::class,
        PairConfigurationEntity::class,
        AppSettingsEntity::class,
        ExchangeRateEntity::class,
        OperationEntity::class,
        MovementEntity::class,
        EvidenceEntity::class,
        DestinationEntity::class,
        IncidenceEntity::class,
        AuditEventEntity::class,
        SettlementBatchEntity::class,
        SettlementBatchItemEntity::class,
        PayoutEntity::class,
        NotificationEntity::class,
        CajaClosingEntity::class,
        OperationNoteEntity::class,
        UserProfileEntity::class,
        OrganizationEntity::class,
        OrganizationMembershipEntity::class,
        CounterpartyEntity::class,
        CounterpartyCreditLimitEntity::class,
        OrganizationSettingsEntity::class,
        OutboxEntryEntity::class,
        RemoteIdMapEntity::class,
    ],
    version = 21,
    exportSchema = true,
)


abstract class TuCambioDatabase : RoomDatabase() {
    abstract fun currencyDao(): CurrencyDao
    abstract fun pairDao(): PairDao
    abstract fun pairConfigurationDao(): PairConfigurationDao
    abstract fun appSettingsDao(): AppSettingsDao
    abstract fun exchangeRateDao(): ExchangeRateDao
    abstract fun operationDao(): OperationDao
    abstract fun movementDao(): MovementDao
    abstract fun evidenceDao(): EvidenceDao
    abstract fun destinationDao(): DestinationDao
    abstract fun incidenceDao(): IncidenceDao
    abstract fun auditDao(): AuditDao
    abstract fun settlementDao(): SettlementDao
    abstract fun notificationDao(): NotificationDao
    abstract fun operationNoteDao(): OperationNoteDao
    abstract fun cajaClosingDao(): CajaClosingDao
    abstract fun userProfileDao(): UserProfileDao
    abstract fun organizationDao(): OrganizationDao
    abstract fun organizationMembershipDao(): OrganizationMembershipDao
    abstract fun counterpartyDao(): CounterpartyDao
    abstract fun organizationSettingsDao(): OrganizationSettingsDao
    abstract fun outboxDao(): OutboxDao
    abstract fun remoteIdMapDao(): RemoteIdMapDao
}
