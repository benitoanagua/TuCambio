package com.tucambio.app.di

import android.content.Context
import androidx.room.Room
import com.tucambio.app.BuildConfig
import com.tucambio.app.application.*
import com.tucambio.app.data.local.*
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
import com.tucambio.app.data.repository.*
import com.tucambio.app.domain.repository.*
import com.tucambio.app.domain.service.PaymentVerifierFactory

/** Contenedor de dependencias manual (sin Hilt): offline-first, una sola fuente. */
class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext

    val database: TuCambioDatabase = Room.databaseBuilder(
        context.applicationContext,
        TuCambioDatabase::class.java,
        "tucambio.db",
    ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13)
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
        database.remoteIdentityDao(),
    )

    /** G-AUX-04: registro local rotativo de errores. */
    val errorLog = com.tucambio.app.log.LocalErrorLog.forContext(appContext)

    /** PR-30: selección local de verificador; sin proveedores remotos ni confirmación automática. */
    val paymentVerifierFactory = PaymentVerifierFactory()

    // Use cases
    val catalogUseCases = CatalogUseCases(catalogRepository, destinationRepository)
    val rateUseCases = RateUseCases(rateRepository, catalogRepository, auditRepository, notificationRepository, operationRepository)
    val operationNoteUseCases = OperationNoteUseCases(
        operationNoteRepository, operationRepository, auditRepository,
    )
    val operationUseCases = OperationUseCases(
        operationRepository, movementRepository, rateRepository, catalogRepository,
        destinationRepository, settlementRepository, incidenceRepository,
        auditRepository, notificationRepository, operationNoteUseCases,
    )
    val movementUseCases = MovementUseCases(
        movementRepository, operationRepository, evidenceRepository, incidenceRepository,
        auditRepository, notificationRepository, operationUseCases,
    )
    val evidenceUseCases = EvidenceUseCases(
        evidenceRepository, evidenceFileStore, operationRepository, movementRepository,
        auditRepository, notificationRepository,
    )
    val destinationUseCases = DestinationUseCases(destinationRepository, auditRepository, catalogRepository)
    val settlementUseCases = SettlementUseCases(
        settlementRepository, operationRepository, movementRepository,
        destinationRepository, auditRepository, notificationRepository, operationUseCases,
        operationNoteUseCases,
    )
    val cajaUseCases = CajaUseCases(
        movementRepository, cajaRepository, catalogRepository, auditRepository, notificationRepository,
        operationRepository,
    )
    val incidenceUseCases = IncidenceUseCases(incidenceRepository, auditRepository)
    val userUseCases = UserUseCases(profileRepository, auditRepository)

    /**
     * D02: contexto de organización. El verificador remoto es fail-closed
     * (niega todo) hasta que exista el adaptador que consulte al servidor;
     * ninguna operación compartida puede despacharse mientras tanto.
     */
    val organizationUseCases = OrganizationUseCases(
        organizationRepository, profileRepository, DenyAllRemoteMembershipVerifier,
    )

    /** Los datos ficticios solo se cargan en builds debug; release inicia vacío. */
    fun seed() {
        if (BuildConfig.DEBUG) DatabaseSeeder.launch(appContext, database)
    }
}
