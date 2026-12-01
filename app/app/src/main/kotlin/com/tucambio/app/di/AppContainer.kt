package com.tucambio.app.di

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import com.tucambio.app.BuildConfig
import com.tucambio.app.application.*
import com.tucambio.app.data.local.*
import com.tucambio.app.work.CommandSyncScheduler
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
import com.tucambio.app.data.remote.SupabaseSyncGateway
import com.tucambio.app.data.repository.*
import com.tucambio.app.domain.repository.*
import com.tucambio.app.domain.service.PaymentVerifierFactory

/** Contenedor de dependencias manual (sin Hilt): offline-first, una sola fuente. */
class AppContainer(context: Context, databaseName: String = "tucambio.db") {

    val appContext: Context = context.applicationContext

    val database: TuCambioDatabase = (
        if (databaseName == ":memory:") {
            Room.inMemoryDatabaseBuilder(context.applicationContext, TuCambioDatabase::class.java)
        } else {
            Room.databaseBuilder(context.applicationContext, TuCambioDatabase::class.java, databaseName)
        }
        ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21)
        .addCallback(AUDIT_IMMUTABILITY_CALLBACK)
        .build()

    // Repositories
    val catalogRepository: CatalogRepository = CatalogRepositoryImpl(
        database.currencyDao(), database.pairDao(),
        database.pairConfigurationDao(), database.appSettingsDao(),
    )
    val rateRepository: RateRepository = RateRepositoryImpl(database.exchangeRateDao())
    val operationRepository: OperationRepository = OperationRepositoryImpl(database.operationDao())
    val movementRepository: MovementRepository = MovementRepositoryImpl(database.movementDao())
    val evidenceRepository: EvidenceRepository = EvidenceRepositoryImpl(database.evidenceDao())
    val destinationRepository: DestinationRepository =
        DestinationRepositoryImpl(database.destinationDao())
    val incidenceRepository: IncidenceRepository =
        IncidenceRepositoryImpl(database.incidenceDao())
    val settlementRepository: SettlementRepository =
        SettlementRepositoryImpl(database.settlementDao())
    val auditRepository: AuditRepository = AuditRepositoryImpl(database.auditDao())
    val notificationRepository: NotificationRepository =
        NotificationRepositoryImpl(database.notificationDao()).also { repo ->
            repo.systemPoster = { entry ->
                com.tucambio.app.notify.SystemNotifier.post(appContext, entry)
            }
        }
    val cajaRepository: CajaRepository = CajaRepositoryImpl(database.cajaClosingDao())
    val profileRepository: ProfileRepository =
        ProfileRepositoryImpl(context, database.userProfileDao())
    /** D01: acceso local y sesión Supabase separados detrás de AuthPort. */
    val authPort: com.tucambio.app.application.AuthPort =
        com.tucambio.app.application.OfflineFirstAuthPort(
            profileRepository,
            if (BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank())
                com.tucambio.app.data.auth.SupabaseAuthHttpProvider(appContext, BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_ANON_KEY)
            else null,
        )
    val evidenceFileStore: EvidenceFileStore = LocalEvidenceFileStore(context)
    val operationNoteRepository: OperationNoteRepository =
        OperationNoteRepositoryImpl(database.operationNoteDao())

    /** D02: caché local de organizaciones/membresías + preferencia de org activa. */
    val organizationRepository: OrganizationRepository = OrganizationRepositoryImpl(
        context, database.organizationDao(), database.organizationMembershipDao(),
        database.organizationSettingsDao(),
    )

    /** ADR-007: catálogo de contrapartes (sucursales, casas, socios). */
    val counterpartyRepository: CounterpartyRepository =
        CounterpartyRepositoryImpl(database.counterpartyDao())

    /** Registro local rotativo de errores. */
    val errorLog = com.tucambio.app.log.LocalErrorLog.forContext(appContext)
    /** ADR-041: puerto de reporte de errores; local por defecto, sin SDK propietario. */
    val crashReporter: com.tucambio.app.application.CrashReporter =
        com.tucambio.app.application.LocalCrashReporter(errorLog)

    /** Outbox durable de comandos; el encolado ocurre en la misma transacción que el cambio local. */
    val outboxRepository: OutboxRepository = OutboxRepositoryImpl(database)
    private val txRunner: suspend (suspend () -> Unit) -> Unit = { block ->
        database.withTransaction { block() }
    }
    val outboxRecorder = OutboxRecorder(outboxRepository, organizationRepository)

    /** Selección local de verificador; sin proveedores remotos ni confirmación automática. */
    val paymentVerifierFactory = PaymentVerifierFactory()

    // Use cases
    val catalogUseCases = CatalogUseCases(catalogRepository, destinationRepository, outboxRecorder, txRunner)
    val rateUseCases = RateUseCases(rateRepository, catalogRepository, auditRepository, notificationRepository, operationRepository, outboxRecorder, txRunner)
    val operationNoteUseCases = OperationNoteUseCases(
        operationNoteRepository, operationRepository, auditRepository,
    )
    val operationUseCases = OperationUseCases(
        operationRepository, movementRepository, rateRepository, catalogRepository,
        destinationRepository, settlementRepository, incidenceRepository,
        auditRepository, notificationRepository, operationNoteUseCases,
        organizationRepository, evidenceRepository, outboxRecorder, txRunner,
    )
    val movementUseCases = MovementUseCases(
        movementRepository, operationRepository, evidenceRepository, incidenceRepository,
        auditRepository, notificationRepository, operationUseCases,
        counterpartyRepository, outboxRecorder, txRunner,
        destinationRepository, paymentVerifierFactory,
    )
    val evidenceUseCases = EvidenceUseCases(
        evidenceRepository, evidenceFileStore, operationRepository, movementRepository,
        auditRepository, notificationRepository, outboxRecorder, txRunner,
    )
    val destinationUseCases = DestinationUseCases(destinationRepository, auditRepository, catalogRepository, notificationRepository)
    val settlementUseCases = SettlementUseCases(
        settlementRepository, operationRepository, movementRepository,
        destinationRepository, auditRepository, notificationRepository, operationUseCases,
        operationNoteUseCases, outboxRecorder, txRunner,
    )
    val cajaUseCases = CajaUseCases(
        movementRepository, cajaRepository, catalogRepository, auditRepository, notificationRepository,
        operationRepository, counterpartyRepository,
    )
    val counterpartyUseCases = CounterpartyUseCases(counterpartyRepository, auditRepository)
    val incidenceUseCases = IncidenceUseCases(incidenceRepository, auditRepository)
    val userUseCases = UserUseCases(profileRepository, auditRepository)

    /**
     * D02: contexto de organización. Con gateway configurado el verificador
     * consulta `my_tenant_memberships` en Supabase en cada despacho
     * (fail-closed ante cualquier duda); sin configuración queda DenyAll.
     */
    val supabaseSyncGateway: SupabaseSyncGateway? =
        if (BuildConfig.SUPABASE_URL.isNotBlank() &&
            BuildConfig.SUPABASE_ANON_KEY.isNotBlank() &&
            BuildConfig.API_BASE_URL.isNotBlank()
        ) SupabaseSyncGateway(
            BuildConfig.SUPABASE_URL, BuildConfig.API_BASE_URL, BuildConfig.SUPABASE_ANON_KEY,
        ) else null

    val organizationUseCases = OrganizationUseCases(
        organizationRepository, profileRepository,
        remoteVerifier = supabaseSyncGateway?.let { gateway ->
            RemoteMembershipVerifier { remoteUserId, organizationId ->
                val token = authPort.currentAccessToken() ?: return@RemoteMembershipVerifier false
                val sessionUser = authPort.currentRemoteIdentity()?.userId
                gateway.verifyMembership(remoteUserId, organizationId, token, sessionUser)
            }
        } ?: DenyAllRemoteMembershipVerifier,
    )

    /** Dispatcher del outbox; fail-closed sin config, sesión o membresía. */
    val commandDispatcher = CommandDispatcher(
        outboxRepository,
        organizationUseCases,
        sender = RemoteCommandSender { entry, organizationId, token ->
            val gateway = supabaseSyncGateway
                ?: return@RemoteCommandSender SendOutcome.Transient("sync_not_configured")
            if (entry.commandType == "upload-evidence") {
                // ADR-025: los bytes se leen del almacenamiento local en
                // el momento del envío; nunca viajan en el payload.
                gateway.sendEvidenceUpload(entry, organizationId, token) { localId ->
                    evidenceRepository.evidence(localId)
                        ?.let { evidenceFileStore.read(it.storagePath) }
                }
            } else {
                gateway.sendCommand(entry, organizationId, token)
            }
        },
        accessToken = { authPort.currentAccessToken() },
        enabled = {
            supabaseSyncGateway?.configured == true && authPort.remoteAuthAvailable
        },
        audit = auditRepository,
        // ADR-019: backfill inicial una sola vez por organización
        // verificada; "Re-escanear datos locales" lo repite a demanda.
        beforeDispatch = { orgId, profile ->
            if (syncStatusStore.backfillDoneAt(orgId) == null) {
                syncBackfill.run(orgId, profile.id)
                syncStatusStore.markBackfillDone(orgId)
            }
        },
    )

    /**
     * Motivo de inactividad de la sincronización en lenguaje legible
     * (null = disponible); compartido por UI y casos de uso. El detalle
     * técnico (variables de entorno, estado de Auth) va en
     * [syncUnavailableDetail] y la UI lo muestra colapsado.
     */
    fun syncUnavailableReason(): String? = when {
        supabaseSyncGateway?.configured != true -> "Sincronización no configurada"
        !authPort.remoteAuthAvailable -> "Sesión remota no disponible"
        else -> null
    }

    /** Detalle técnico del motivo de inactividad (nunca visible por defecto). */
    fun syncUnavailableDetail(): String? = when {
        supabaseSyncGateway?.configured != true ->
            "Faltan SUPABASE_URL, SUPABASE_ANON_KEY o API_BASE_URL"
        !authPort.remoteAuthAvailable -> "Supabase Auth no está configurado"
        else -> null
    }

    /** ADR-019: backfill idempotente de datos preexistentes por organización. */
    val syncBackfill = SyncBackfill(
        outboxRepository, catalogRepository, rateRepository,
        operationRepository, movementRepository, settlementRepository,
        evidenceRepository,
    )

    /** ADR-026: pull mínimo de solo lectura (catálogo, tasas, estados confirmados). */
    val syncPull = SyncPull(
        outboxRepository, catalogRepository, rateRepository,
        operationRepository, movementRepository,
        incidenceRepository, auditRepository, notificationRepository, txRunner,
    )

    /** ADR-018: último DispatchReport para la pantalla de sincronización. */
    val syncStatusStore = SyncStatusStore(appContext)

    /** Preferencia de tema claro/oscuro/sistema (ADR-028). */
    val themePreferenceStore = ThemePreferenceStore(appContext)

    /** UI: casos de uso de la pantalla "Sincronización". */
    val syncUseCases = SyncUseCases(
        outboxRepository, auditRepository, syncStatusStore,
        enqueueSyncNow = { CommandSyncScheduler.runNow(appContext) },
        unavailableReason = ::syncUnavailableReason,
        runBackfill = { orgId, profileId -> syncBackfill.run(orgId, profileId) },
        activeOrganizationId = { organizationRepository.activeOrganizationId(it) },
    )

    /**
     * Punto de entrada del worker: refresca sesión y caché de membresías
     * antes de despachar. Sin red/configuración devuelve un informe skipped
     * sin tocar el outbox.
     */
    suspend fun commandSync(): com.tucambio.app.application.DispatchReport {
        val report = dispatchSync()
        syncStatusStore.save(report)
        runPullSafely()
        return report
    }

    /**
     * ADR-026: pull de solo lectura tras el despacho. Best-effort: sin
     * gateway, sesión, perfil o contexto verificado simplemente no corre;
     * un fallo de red en una colección se omite dentro de SyncPull.
     */
    private suspend fun runPullSafely() {
        val gateway = supabaseSyncGateway ?: return
        if (!gateway.configured || !authPort.remoteAuthAvailable) return
        val profile = organizationUseCases.currentProfile() ?: return
        val org = try {
            organizationUseCases.requireSharedContext(profile)
        } catch (e: RemoteAuthorizationUnavailableException) {
            return
        }
        val token = authPort.currentAccessToken() ?: return
        runCatching {
            syncPull.run(
                actor = profile,
                organizationId = org.id,
                fetchCatalog = { gateway.fetchCatalog(org.id, token) },
                fetchCollection = { path -> gateway.fetchCollection(path, org.id, token) },
            )
        }
    }

    private suspend fun dispatchSync(): com.tucambio.app.application.DispatchReport {
        val gateway = supabaseSyncGateway ?: return commandDispatcher.dispatchPending()
        // Refrescar la caché de membresías si hay sesión remota y perfil
        // vinculado; el dispatcher exige requireSharedContext después.
        val profile = organizationUseCases.currentProfile()
        if (profile != null && authPort.remoteAuthAvailable) {
            val remoteId = remoteIdForProfile(profile.id)
            val token = authPort.currentAccessToken()
                ?: authPort.refreshRemoteSession()?.let { authPort.currentAccessToken() }
            if (remoteId != null && token != null) {
                gateway.syncMembershipCache(remoteId, token, organizationRepository)
            }
        }
        return commandDispatcher.dispatchPending()
    }

    private suspend fun remoteIdForProfile(profileId: String) =
        profileRepository.remoteIdentityFor(profileId)

    /** Los datos ficticios solo se cargan en builds debug; release inicia vacío. */
    fun seed() {
        if (BuildConfig.DEBUG) DatabaseSeeder.launch(appContext, database)
    }
}
