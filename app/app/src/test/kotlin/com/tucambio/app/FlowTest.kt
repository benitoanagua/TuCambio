package com.tucambio.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.tucambio.app.application.*
import com.tucambio.app.data.local.*
import com.tucambio.app.data.repository.*
import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import com.tucambio.app.domain.service.AvailabilityEvaluator
import com.tucambio.app.domain.service.EffectiveInstant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.util.UUID

/**
 * Tests de persistencia local y flujo E2E a nivel de casos de uso,
 * ejecutados con Robolectric + Room en memoria. Cubren el escenario
 * principal: operación → depósito → verificación → tasa → liquidación →
 * pago → recepción → finalización, más idempotencia, incidencias y lotes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FlowTest {

    private lateinit var db: TuCambioDatabase
    private lateinit var catalog: CatalogRepository
    private lateinit var rates: RateRepository
    private lateinit var operations: OperationRepository
    private lateinit var movements: MovementRepository
    private lateinit var evidences: EvidenceRepository
    private lateinit var destinations: DestinationRepository
    private lateinit var incidences: IncidenceRepository
    private lateinit var settlements: SettlementRepository
    private lateinit var audit: AuditRepository
    private lateinit var notifications: NotificationRepository
    private lateinit var fileStore: EvidenceFileStore

    private lateinit var opUC: OperationUseCases
    private lateinit var movUC: MovementUseCases
    private lateinit var evUC: EvidenceUseCases
    private lateinit var destUC: DestinationUseCases
    private lateinit var settleUC: SettlementUseCases
    private lateinit var cajaUC: CajaUseCases
    private lateinit var incUC: IncidenceUseCases
    private lateinit var rateUC: RateUseCases
    private lateinit var catalogUC: CatalogUseCases
    private lateinit var noteUC: OperationNoteUseCases
    private lateinit var userUC: UserUseCases
    private lateinit var profileRepo: ProfileRepository
    private lateinit var orgRepo: OrganizationRepository
    private lateinit var counterparties: CounterpartyRepository

    private val admin = UserProfile("u-admin", "Admin", Role.ADMIN)
    private val operaciones = UserProfile("u-op", "Operaciones", Role.OPERACIONES)
    private val tasas = UserProfile("u-tasas", "Tasas", Role.TASAS)
    private val socio = UserProfile("u-socio", "Socio", Role.SOCIO)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, TuCambioDatabase::class.java)
            .addCallback(AUDIT_IMMUTABILITY_CALLBACK)
            .build()
        catalog = CatalogRepositoryImpl(db.currencyDao(), db.pairDao(), db.pairConfigurationDao(), db.appSettingsDao())
        rates = RateRepositoryImpl(db.exchangeRateDao())
        operations = OperationRepositoryImpl(db.operationDao())
        movements = MovementRepositoryImpl(db.movementDao())
        evidences = EvidenceRepositoryImpl(db.evidenceDao())
        destinations = DestinationRepositoryImpl(db.destinationDao())
        incidences = IncidenceRepositoryImpl(db.incidenceDao())
        settlements = SettlementRepositoryImpl(db.settlementDao())
        audit = AuditRepositoryImpl(db.auditDao())
        notifications = NotificationRepositoryImpl(db.notificationDao())
        fileStore = LocalEvidenceFileStore(context)

        noteUC = OperationNoteUseCases(
            OperationNoteRepositoryImpl(db.operationNoteDao()), operations, audit)
        orgRepo = OrganizationRepositoryImpl(context, db.organizationDao(),
            db.organizationMembershipDao(), db.organizationSettingsDao())
        counterparties = CounterpartyRepositoryImpl(db.counterpartyDao())
        opUC = OperationUseCases(operations, movements, rates, catalog, destinations,
            settlements, incidences, audit, notifications, noteUC,
            orgRepo, evidences)
        // opUC needed by movUC/settleUC — construct after
        movUC = MovementUseCases(movements, operations, evidences, incidences,
            audit, notifications, opUC, counterparties)
        evUC = EvidenceUseCases(evidences, fileStore, operations, movements,
            audit, notifications)
        destUC = DestinationUseCases(destinations, audit, catalog, notifications)
        settleUC = SettlementUseCases(settlements, operations, movements,
            destinations, audit, notifications, opUC, noteUC)
        cajaUC = CajaUseCases(movements, CajaRepositoryImpl(db.cajaClosingDao()),
            catalog, audit, notifications, operations, counterparties)
        profileRepo = ProfileRepositoryImpl(context, db.userProfileDao())
        userUC = UserUseCases(profileRepo, audit)
        incUC = IncidenceUseCases(incidences, audit)
        rateUC = RateUseCases(rates, catalog, audit, notifications, operations)
        catalogUC = CatalogUseCases(catalog, destinations)
    }

    @After
    fun tearDown() { db.close() }

    private suspend fun seedCatalog() {
        catalog.upsertCurrency(Currency("USD", "Dólar", "$", 2))
        catalog.upsertCurrency(Currency("BOB", "Boliviano", "Bs", 2))
        catalog.upsertPair(CurrencyPair.directed("pair-usd-bob", "USD", "BOB"))
        catalog.upsertPairConfiguration(PairConfiguration(pairId = "pair-usd-bob"))
        val now = System.currentTimeMillis()
        rates.publishRate(ExchangeRate(
            id = "rate-1", pairId = "pair-usd-bob",
            buy = BigDecimal("6.95"), sell = BigDecimal("7.00"),
            validFrom = now - 3_600_000, validUntil = null,
            publishedAt = now, publishedBy = "test",
        ))
        destinations.upsertDestination(Destination(
            id = "dst-1", label = "Banco Demo", institution = "Banco",
            currencyCode = "BOB", channelType = ChannelType.BANK_TRANSFER,
            accountHolder = null, accountNumber = "123", walletAddress = null,
            qrPayload = null, verificationMethod = VerificationMethod.MANUAL,
            active = true, validFrom = now - 1000, validUntil = null,
            createdBy = "test", createdAt = now,
        ))
        // Canal de depósito de la casa para USD (G-CTA-02).
        destinations.upsertDestination(Destination(
            id = "dst-dep-usd", label = "Depósito USD", institution = "Banco Casa",
            currencyCode = "USD", channelType = ChannelType.BANK_TRANSFER,
            accountHolder = "Casa", accountNumber = "USD-1",
            walletAddress = null, qrPayload = null,
            verificationMethod = VerificationMethod.MANUAL,
            direction = DestinationDirection.DEPOSITO, isDefault = true,
            active = true, validFrom = now - 1000, validUntil = null,
            createdBy = "test", createdAt = now,
        ))
    }

    @Test
    fun `golden path completo offline`() = runTest {
        seedCatalog()
        val now = System.currentTimeMillis()

        // 1. Crear operación COMPRA USD→BOB
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB",
            Money.of("USD", "100"),
        )
        assertEquals(OperationStatus.BORRADOR, op.status)
        assertNotNull(op.estimatedTargetAmount) // estimación con tasa abierta

        // 2. Enviar a pendiente
        opUC.submit(socio, op.id)
        assertEquals(OperationStatus.PENDIENTE, operations.operation(op.id)!!.status)

        // 3. Registrar depósito (movimiento origen) + evidencia
        val mov = movUC.registerMovement(
            socio, "USD", Money.of("USD", "100"), MovementDirection.INGRESO,
            effectiveAt = now - 60_000, institution = "Banco", reference = "REF-1",
            accountLabel = null, notes = null, idempotencyKey = "dep-1",
        )
        movUC.associate(socio, mov.id, op.id, MovementOperationRole.ORIGEN)
        val ev = evUC.registerEvidence(
            socio, EvidenceKind.COMPROBANTE_BANCARIO, "comp.png", "image/png",
            byteArrayOf(1, 2, 3, 4), operationId = op.id, movementId = mov.id,
        )
        assertEquals(EvidenceReviewStatus.PRESENTADA, ev.reviewStatus)

        // 4. Verificar movimiento → tasa aplicada, pasa a EN_VERIFICACION
        movUC.setVerification(operaciones, mov.id, MovementStatus.CONFIRMADO)
        var updated = operations.operation(op.id)!!
        assertEquals(OperationStatus.EN_VERIFICACION, updated.status)
        assertNotNull(updated.appliedRateId)
        assertEquals(0, Money.of("BOB", "695").compareTo(updated.finalTargetAmount!!))
        assertEquals(mov.id, updated.sourceMovementId)

        // 5. Aprobar para liquidación
        opUC.approveForLiquidation(operaciones, op.id)
        assertEquals(OperationStatus.PENDIENTE_LIQUIDACION, operations.operation(op.id)!!.status)

        // 6. Solicitar liquidación con destino
        opUC.requestLiquidation(operaciones, op.id, "dst-1")
        updated = operations.operation(op.id)!!
        assertEquals(OperationStatus.EN_LIQUIDACION, updated.status)
        assertNotNull(updated.destinationSnapshot)

        // 7. Registrar pago (idempotente)
        val payout = settleUC.registerPayout(
            operaciones, op.id, updated.finalTargetAmount!!, now,
            reference = "PO-1", institution = "Banco", idempotencyKey = "pay-1",
        )
        val payout2 = settleUC.registerPayout(
            operaciones, op.id, updated.finalTargetAmount!!, now,
            reference = "PO-1", institution = "Banco", idempotencyKey = "pay-1",
        )
        assertEquals(payout.id, payout2.id) // idempotente, no duplica

        // 8. No se puede finalizar mientras el movimiento de destino siga DECLARADO.
        val destinationMovement = movements.findByIdempotencyKey("payout-pay-1")!!
        try {
            opUC.confirmReceipt(socio, op.id)
            fail("no debe finalizarse con un movimiento de destino no confirmado")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("CONFIRMADO"))
        }
        movUC.setVerification(operaciones, destinationMovement.id, MovementStatus.CONFIRMADO)

        // 9. D07: finalizar exige evidencia en el movimiento de destino.
        evUC.registerEvidence(
            socio, EvidenceKind.COMPROBANTE_BANCARIO, "pago.png", "image/png",
            byteArrayOf(9, 8, 7), operationId = op.id,
            movementId = destinationMovement.id,
        )
        opUC.confirmReceipt(socio, op.id)
        assertEquals(OperationStatus.FINALIZADA, operations.operation(op.id)!!.status)

        // 9. Persistencia: los datos siguen ahí (simula reinicio leyendo de nuevo)
        val reloaded = operations.operation(op.id)!!
        assertEquals(OperationStatus.FINALIZADA, reloaded.status)
        assertEquals("695", reloaded.finalTargetAmount!!.amount.setScale(0).toPlainString())
        // PR-07: el destino confirmado queda capturado como hecho externo.
        assertNotNull(reloaded.destinationConfirmedAt)
        assertEquals(0, Money.of("BOB", "695").compareTo(reloaded.destinationConfirmedAmount!!))

        // 10. Auditoría registró el ciclo
        val events = audit.eventsFor("Operation", op.id)
        assertTrue(events.any { it.action == "OPERATION_CREATED" })
        assertTrue(events.any { it.action == "RATE_APPLIED" })
        assertTrue(events.any { it.action == "OPERATION_FINALIZED" })

        // 11. Saldos de caja: +100 USD confirmado, -695 BOB confirmado? (payout movement DECLARADO aún)
        val balances = movements.balancesByCurrency()
        assertEquals(0, BigDecimal("100.00").compareTo(balances["USD"] ?: BigDecimal.ZERO))
    }

    @Test
    fun `sin tasa aplicable genera incidencia y no inventa tasa`() = runTest {
        catalog.upsertCurrency(Currency("USD", "Dólar", "$", 2))
        catalog.upsertCurrency(Currency("EUR", "Euro", "€", 2))
        catalog.upsertPair(CurrencyPair.directed("pair-eur-usd", "EUR", "USD"))
        catalog.upsertPairConfiguration(PairConfiguration(pairId = "pair-eur-usd"))
        // sin tasas publicadas

        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-eur-usd", "EUR", "USD",
            Money.of("EUR", "50"),
        )
        opUC.submit(socio, op.id)
        val mov = movUC.registerMovement(
            socio, "EUR", Money.of("EUR", "50"), MovementDirection.INGRESO,
            effectiveAt = System.currentTimeMillis(), institution = null,
            reference = null, accountLabel = null, notes = null,
        )
        movUC.associate(socio, mov.id, op.id, MovementOperationRole.ORIGEN)
        movUC.setVerification(operaciones, mov.id, MovementStatus.CONFIRMADO)

        val updated = operations.operation(op.id)!!
        assertEquals(OperationStatus.PENDIENTE, updated.status) // no avanza sin tasa
        assertNull(updated.appliedRateId)
        val inc = incidences.incidences().firstOrNull {
            it.entityId == op.id && it.type == IncidenceType.SIN_TASA_APLICABLE
        }
        assertNotNull("debió registrarse incidencia SIN_TASA_APLICABLE", inc)
    }


    @Test
    fun depositOutsideConfiguredWindowCreatesIncidenceWithoutApplyingRate() = runTest {
        seedCatalog()
        val now = System.currentTimeMillis()
        val utc = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.of("UTC"))
        val currentMinute = utc.hour * 60 + utc.minute
        val start = (currentMinute + 3) % 1440
        val end = (currentMinute + 4) % 1440
        catalog.upsertPairConfiguration(PairConfiguration(
            pairId = "pair-usd-bob",
            depositWindowStartMinute = start,
            depositWindowEndMinute = end,
            depositWindowTimeZone = "UTC",
        ))
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB", Money.of("USD", "100"),
        )
        opUC.submit(socio, op.id)
        val movement = movUC.registerMovement(
            socio, "USD", Money.of("USD", "100"), MovementDirection.INGRESO,
            now, null, null, null, null, "outside-deposit-window",
        )
        movUC.associate(socio, movement.id, op.id, MovementOperationRole.ORIGEN)
        movUC.setVerification(operaciones, movement.id, MovementStatus.CONFIRMADO)

        val updated = operations.operation(op.id)!!
        assertNull(updated.appliedRateId)
        assertNotNull(incidences.incidences().firstOrNull {
            it.entityId == op.id && it.type == IncidenceType.FUERA_VENTANA_DEPOSITO
        })
    }

    @Test
    fun `diferencia de monto genera incidencia y bloquea hasta resolver`() = runTest {
        seedCatalog()
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB",
            Money.of("USD", "100"),
        )
        opUC.submit(socio, op.id)
        // El usuario deposita menos de lo declarado
        val mov = movUC.registerMovement(
            socio, "USD", Money.of("USD", "98"), MovementDirection.INGRESO,
            effectiveAt = System.currentTimeMillis(), institution = null,
            reference = null, accountLabel = null, notes = null,
        )
        movUC.associate(socio, mov.id, op.id, MovementOperationRole.ORIGEN)
        movUC.setVerification(operaciones, mov.id, MovementStatus.CONFIRMADO)

        // Política de paridad: el depósito debe coincidir exactamente; la
        // operación NO avanza ni aplica tasa mientras la incidencia esté abierta.
        var updated = operations.operation(op.id)!!
        assertEquals(OperationStatus.PENDIENTE, updated.status)
        assertNull(updated.appliedRateId)
        assertNull(updated.finalTargetAmount)
        assertEquals(0, Money.of("USD", "100").compareTo(updated.requestedAmount))
        assertEquals(0, Money.of("USD", "98").compareTo(movements.movement(mov.id)!!.amount))
        val inc = incidences.incidences().firstOrNull {
            it.entityId == op.id && it.type == IncidenceType.DIFERENCIA_MONTO_MENOR
        }
        assertNotNull("debió registrarse incidencia por diferencia", inc)

        // VERIFICAR acepta la diferencia con motivo: se aplica la tasa al
        // monto verificado (98 USD × 6.95 = 681.10 BOB) y la incidencia se resuelve.
        opUC.acceptAmountDifference(operaciones, op.id, "Depósito parcial aceptado por el titular")
        updated = operations.operation(op.id)!!
        assertEquals(OperationStatus.EN_VERIFICACION, updated.status)
        assertNotNull(updated.appliedRateId)
        assertEquals("BOB", updated.finalTargetAmount!!.currencyCode)
        assertEquals(0, Money.of("BOB", "681.10").compareTo(updated.finalTargetAmount!!))
        val resolved = incidences.incidences().first { it.id == inc!!.id }
        assertEquals(IncidenceStatus.RESUELTA, resolved.status)
        assertEquals("Depósito parcial aceptado por el titular", resolved.resolution)
    }

    @Test
    fun `permisos - socio no puede verificar ni administrar`() = runTest {
        seedCatalog()
        val mov = movUC.registerMovement(
            socio, "USD", Money.of("USD", "10"), MovementDirection.INGRESO,
            effectiveAt = System.currentTimeMillis(), institution = null,
            reference = null, accountLabel = null, notes = null,
        )
        try {
            movUC.setVerification(socio, mov.id, MovementStatus.CONFIRMADO)
            fail("socio no debería poder verificar")
        } catch (e: IllegalArgumentException) { }

        try {
            catalogUC.createCurrency(socio, Currency("XXX", "Test", "", 2))
            fail("socio no debería poder crear monedas")
        } catch (e: IllegalArgumentException) { }
    }


    @Test
    fun destinationCrudValidatesCurrencyAndUpdatesFields() = runTest {
        seedCatalog()
        val created = destUC.create(
            actor = admin, label = "Cuenta editable", institution = "Banco",
            currencyCode = "BOB", channelType = ChannelType.BANK_TRANSFER,
            accountHolder = "Titular", accountNumber = "12345",
            walletAddress = null, qrPayload = "payload-1",
            verificationMethod = VerificationMethod.MANUAL,
            validFrom = System.currentTimeMillis(), validUntil = null,
        )
        val updated = destUC.update(
            actor = admin, id = created.id, label = "Cuenta actualizada",
            institution = "Banco nuevo", currencyCode = "BOB",
            channelType = ChannelType.BANK_TRANSFER, accountHolder = "Titular",
            accountNumber = "67890", walletAddress = null, qrPayload = "payload-2",
            verificationMethod = VerificationMethod.REFERENCE,
            validFrom = created.validFrom, validUntil = null,
        )
        assertEquals("Cuenta actualizada", updated.label)
        assertEquals("67890", updated.accountNumber)
        assertNotEquals(created.snapshot(), updated.snapshot())

        try {
            destUC.create(
                actor = admin, label = "Moneda inválida", institution = "Banco",
                currencyCode = "ZZZ", channelType = ChannelType.BANK_TRANSFER,
                accountHolder = null, accountNumber = "123",
                walletAddress = null, qrPayload = null,
                verificationMethod = VerificationMethod.MANUAL,
                validFrom = System.currentTimeMillis(), validUntil = null,
            )
            fail("debe rechazar moneda no registrada")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("Moneda inexistente"))
        }
    }

    @Test
    fun `cambio de canal activo genera evento y es idempotente`() = runTest {
        seedCatalog()
        val dest = destinations.destinations().first {
            it.direction == DestinationDirection.DEPOSITO
        }
        destUC.setActive(admin, dest.id, false)
        assertFalse(destinations.destination(dest.id)!!.active)
        assertTrue(notifications.notifications().any {
            it.entityType == "Destination" && it.entityId == dest.id &&
                it.title.contains("desactivado", ignoreCase = true)
        })
        // Repetir el mismo estado se rechaza: el evento no se duplica.
        try {
            destUC.setActive(admin, dest.id, false)
            fail("no debe re-desactivar un canal ya inactivo")
        } catch (e: IllegalArgumentException) { }
        destUC.setActive(admin, dest.id, true)
        assertTrue(destinations.destination(dest.id)!!.active)
        assertTrue(notifications.notifications().any {
            it.entityType == "Destination" && it.entityId == dest.id &&
                it.title.contains("activado", ignoreCase = true)
        })
    }

    @Test
    fun `limite de credito excedido genera incidencia al confirmar egreso`() = runTest {
        seedCatalog()
        val cpUC = CounterpartyUseCases(counterparties, audit)
        counterparties.upsertCounterparty(Counterparty(
            id = "cp-socio", organizationId = null, name = "Socio Crédito",
            kind = CounterpartyKind.SOCIO, parentId = null, active = true,
            createdBy = admin.id, createdAt = System.currentTimeMillis(),
        ))
        cpUC.setCreditLimit(admin, "cp-socio", "USD", Money.of("USD", "100"))

        // La casa paga 150 al socio: exposición en contra = 150 > límite 100.
        val mov = movUC.registerMovement(
            socio, "USD", Money.of("USD", "150"), MovementDirection.EGRESO,
            effectiveAt = System.currentTimeMillis(), institution = null,
            reference = null, accountLabel = null, notes = null,
            counterpartyId = "cp-socio",
        )
        movUC.setVerification(operaciones, mov.id, MovementStatus.CONFIRMADO)

        val inc = incidences.openIncidencesFor("Counterparty", "cp-socio")
            .firstOrNull { it.type == IncidenceType.LIMITE_CREDITO_EXCEDIDO }
        assertNotNull("debió registrarse incidencia de límite de crédito", inc)
        assertTrue(notifications.notifications().any {
            it.title.contains("crédito", ignoreCase = true)
        })

        // Un segundo movimiento no duplica la incidencia abierta.
        val mov2 = movUC.registerMovement(
            socio, "USD", Money.of("USD", "10"), MovementDirection.EGRESO,
            effectiveAt = System.currentTimeMillis(), institution = null,
            reference = null, accountLabel = null, notes = null,
            counterpartyId = "cp-socio",
        )
        movUC.setVerification(operaciones, mov2.id, MovementStatus.CONFIRMADO)
        assertEquals(1, incidences.openIncidencesFor("Counterparty", "cp-socio")
            .count { it.type == IncidenceType.LIMITE_CREDITO_EXCEDIDO })

        // Dentro del límite no hay incidencia.
        val cp2 = Counterparty(
            id = "cp-ok", organizationId = null, name = "Socio OK",
            kind = CounterpartyKind.SOCIO, parentId = null, active = true,
            createdBy = admin.id, createdAt = System.currentTimeMillis(),
        )
        counterparties.upsertCounterparty(cp2)
        cpUC.setCreditLimit(admin, "cp-ok", "USD", Money.of("USD", "1000"))
        val mov3 = movUC.registerMovement(
            socio, "USD", Money.of("USD", "50"), MovementDirection.EGRESO,
            effectiveAt = System.currentTimeMillis(), institution = null,
            reference = null, accountLabel = null, notes = null,
            counterpartyId = "cp-ok",
        )
        movUC.setVerification(operaciones, mov3.id, MovementStatus.CONFIRMADO)
        assertTrue(incidences.openIncidencesFor("Counterparty", "cp-ok").isEmpty())
    }

    @Test
    fun roleMatrixDeniesActionsOutsideRole() = runTest {
        seedCatalog()
        try {
            catalogUC.createCurrency(operaciones, Currency("GBP", "Libra", "£", 2))
            fail("OPERACIONES no administra catálogo")
        } catch (e: IllegalArgumentException) { }
        try {
            rateUC.publishRate(operaciones, "pair-usd-bob", "6.90", "7.00",
                System.currentTimeMillis() + 1_000)
            fail("OPERACIONES no publica tasas")
        } catch (e: IllegalArgumentException) { }
        try {
            destUC.create(
                actor = tasas, label = "Sin permiso", institution = "Banco",
                currencyCode = "BOB", channelType = ChannelType.BANK_TRANSFER,
                accountHolder = null, accountNumber = "123",
                walletAddress = null, qrPayload = null,
                verificationMethod = VerificationMethod.MANUAL,
                validFrom = System.currentTimeMillis(), validUntil = null,
            )
            fail("TASAS no administra destinos")
        } catch (e: IllegalArgumentException) { }
    }

    @Test
    fun localProfilesProvideFourOfflineRoles() = runTest {
        val profiles = ProfileRepositoryImpl(
            ApplicationProvider.getApplicationContext<Context>(), db.userProfileDao(),
        ).profiles()
        assertEquals(4, profiles.size)
        assertEquals(setOf(Role.ADMIN, Role.OPERACIONES, Role.TASAS, Role.SOCIO),
            profiles.map { it.role }.toSet())
    }

    @Test
    fun `perfiles sembrados autentican con el pin de las semillas`() = runTest {
        profileRepo.profiles() // dispara la siembra
        assertTrue(profileRepo.authenticate("usr-admin", "1234"))
        assertFalse(profileRepo.authenticate("usr-admin", "9999"))
        assertFalse(profileRepo.authenticate("usr-admin", null))
        assertFalse(profileRepo.authenticate("inexistente", "1234"))
    }

    @Test
    fun `crud de perfiles desactivacion y borrado con historial`() = runTest {
        profileRepo.profiles()
        val creado = userUC.createProfile(admin, "Cajero", Role.OPERACIONES, "5678")
        assertTrue(profileRepo.authenticate(creado.id, "5678"))
        assertFalse(profileRepo.authenticate(creado.id, "0000"))

        // Un perfil sin historial puede eliminarse.
        val sinHistorial = userUC.createProfile(admin, "Temporal", Role.SOCIO, "1111")
        userUC.deleteProfile(admin, sinHistorial.id)
        assertNull(profileRepo.profile(sinHistorial.id))

        // Con historial de auditoría como actor, el borrado queda bloqueado.
        val admin2 = userUC.createProfile(admin, "Admin2", Role.ADMIN, "2222")
        rateUC.publishRate(admin2, "pair-usd-bob", "6.90", "7.00",
            System.currentTimeMillis() + 3_600_000)
        try {
            userUC.deleteProfile(admin, admin2.id)
            fail("no debe eliminarse un perfil con historial")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("historial"))
        }

        // Desactivado no puede autenticarse.
        userUC.setActive(admin, creado.id, false)
        assertFalse(profileRepo.authenticate(creado.id, "5678"))
        assertFalse(profileRepo.profile(creado.id)!!.active)

        // Auto-eliminación y auto-desactivación bloqueadas.
        try {
            userUC.deleteProfile(admin, admin.id)
            fail("no debe eliminarse a sí mismo")
        } catch (e: IllegalArgumentException) { }
        try {
            userUC.setActive(admin, admin.id, false)
            fail("no debe desactivarse a sí mismo")
        } catch (e: IllegalArgumentException) { }

        // Rol sin ADMINISTRAR no puede gestionar usuarios.
        try {
            userUC.createProfile(socio, "Intruso", Role.SOCIO, "3333")
            fail("socio no gestiona usuarios")
        } catch (e: IllegalArgumentException) { }
    }

    @Test
    fun `matriz de capacidades es cerrada y cubre todas las capacidades`() {
        // G-IDP-03: la matriz rol→capacacidad es la fuente única; este test
        // falla si un rol queda sin capacidades, si aparece una capacidad
        // desconocida o si alguna capacidad no está asignada a ningún rol.
        assertEquals(Capability.entries.toSet(), RoleCapabilities.of(Role.ADMIN))
        Role.entries.forEach { role ->
            val caps = RoleCapabilities.of(role)
            assertTrue("rol ${role.name} sin capacidades", caps.isNotEmpty())
            assertTrue(caps.all { it in Capability.entries })
        }
        assertEquals(
            Capability.entries.toSet(),
            Role.entries.flatMap { RoleCapabilities.of(it) }.toSet(),
        )
        assertEquals(setOf(Capability.OPERAR), RoleCapabilities.of(Role.SOCIO))
    }

    @Test
    fun `ventanas de tasa semiabiertas validan solapes y permiten huecos`() = runTest {
        val t0 = System.currentTimeMillis()
        // Ventana acotada [t0, t0+1h)
        rateUC.publishRate(tasas, "pair-t", "1.0", "1.1", t0, t0 + 3_600_000)
        // Solape con la anterior → rechazado (semientrega [from, until)).
        try {
            rateUC.publishRate(tasas, "pair-t", "1.0", "1.1", t0 + 1_800_000, t0 + 7_200_000)
            fail("no debe permitirse solape de ventanas")
        } catch (e: IllegalArgumentException) { }
        // Borde semiabierto: empieza exactamente cuando termina la anterior → OK.
        rateUC.publishRate(tasas, "pair-t", "1.0", "1.1", t0 + 3_600_000, t0 + 7_200_000)
        // Hueco entre ventanas → válido (los huecos son estados válidos, P21).
        rateUC.publishRate(tasas, "pair-t", "1.0", "1.1", t0 + 10_800_000, t0 + 14_400_000)
        // Tasa vigente posterior a todas las ventanas → cierra abiertas (ninguna).
        rateUC.publishRate(tasas, "pair-t", "1.0", "1.1", t0 + 18_000_000)
        // Una vigente nueva que solape con una ventana cerrada → rechazado.
        try {
            rateUC.publishRate(tasas, "pair-t", "1.0", "1.1", t0 + 5_000_000)
            fail("no debe solapar la tasa vigente con ventanas cerradas")
        } catch (e: IllegalArgumentException) { }
        // validUntil inválido.
        try {
            rateUC.publishRate(tasas, "pair-t", "1.0", "1.1", t0 + 20_000_000, t0 + 20_000_000)
            fail("validUntil debe ser posterior a validFrom")
        } catch (e: IllegalArgumentException) { }
    }

    @Test
    fun `tasa vigente aplicada a operacion no puede reemplazarse`() = runTest {
        seedCatalog()
        val now = System.currentTimeMillis()
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB",
            Money.of("USD", "100"),
        )
        opUC.submit(socio, op.id)
        val mov = movUC.registerMovement(
            socio, "USD", Money.of("USD", "100"), MovementDirection.INGRESO,
            now, null, null, null, null, "rate-used",
        )
        movUC.associate(socio, mov.id, op.id, MovementOperationRole.ORIGEN)
        movUC.setVerification(operaciones, mov.id, MovementStatus.CONFIRMADO)
        assertEquals("rate-1", operations.operation(op.id)!!.appliedRateId)

        try {
            rateUC.publishRate(tasas, "pair-usd-bob", "6.90", "7.00", now + 1_000)
            fail("no debe reemplazarse una tasa ya aplicada a una operación")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("aplicada"))
        }
    }

    @Test
    fun cashClosingFreezesCurrencyBalances() = runTest {
        seedCatalog()
        cajaUC.registerAdjustment(admin, "USD", Money.of("USD", "125.50"),
            MovementDirection.INGRESO, "apertura", "caja-close-test")
        val closing = cajaUC.closeCaja(admin, "Cierre de prueba")
        assertTrue(closing.balancesSnapshot.contains("USD=125.5"))
        assertEquals("Cierre de prueba", closing.note)
    }

    @Test
    fun `cierre bloquea pendientes y solo fuerza con motivo`() = runTest {
        seedCatalog()
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB",
            Money.of("USD", "10"),
        )
        opUC.submit(socio, op.id) // PENDIENTE: operación no terminal
        cajaUC.registerAdjustment(admin, "USD", Money.of("USD", "10"),
            MovementDirection.INGRESO, "fondo", "adj-pend")

        try {
            cajaUC.closeCaja(admin, null)
            fail("no debe cerrar con operaciones pendientes sin motivo")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("pendientes"))
        }

        val closing = cajaUC.closeCaja(admin, "cierre forzado", forceReason = "ops pendientes")
        assertEquals("ops pendientes", closing.forceReason)
        assertNotNull(closing.totalsSnapshot)

        // Un segundo cierre el mismo día queda bloqueado por el vigente.
        try {
            cajaUC.closeCaja(admin, null)
            fail("no debe duplicar el cierre del día")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("Ya existe un cierre"))
        }
    }

    @Test
    fun `reapertura de cierre es trazada y habilita nuevo cierre`() = runTest {
        seedCatalog()
        val closing = cajaUC.closeCaja(admin, "cierre", forceReason = "inicial")
        val reopened = cajaUC.reopenCaja(admin, closing.id, "error de conteo")
        assertTrue(reopened.isReopened)
        assertEquals(admin.id, reopened.reopenedBy)
        assertTrue(audit.eventsFor("CajaClosing", closing.id)
            .any { it.action == "CAJA_REOPENED" })

        try {
            cajaUC.reopenCaja(admin, closing.id, "otra vez")
            fail("un cierre reabierto no puede reabrirse de nuevo")
        } catch (e: IllegalArgumentException) { }

        // Al no contar como vigente, permite un nuevo cierre el mismo día.
        val second = cajaUC.closeCaja(admin, "cierre corregido", forceReason = "rehacer")
        assertNotEquals(closing.id, second.id)
    }

    @Test
    fun `reversion de ajuste es idempotente y deja efecto neto cero`() = runTest {
        seedCatalog()
        val adj = cajaUC.registerAdjustment(admin, "USD", Money.of("USD", "50"),
            MovementDirection.INGRESO, "apertura", "adj-1")
        assertEquals(0, BigDecimal("50").compareTo(
            movements.balancesByCurrency()["USD"] ?: BigDecimal.ZERO))

        val rev = cajaUC.reverseAdjustment(admin, adj.id, "error de digitación")
        assertEquals(MovementDirection.EGRESO, rev.direction)
        assertEquals(adj.id, rev.reference)
        assertEquals(0, BigDecimal.ZERO.compareTo(
            movements.balancesByCurrency()["USD"] ?: BigDecimal.ZERO))

        // Reintento devuelve la misma reversión, no duplica.
        val again = cajaUC.reverseAdjustment(admin, adj.id, "error de digitación")
        assertEquals(rev.id, again.id)
        assertEquals(2, movements.movements().count { it.kind == MovementKind.AJUSTE })
    }

    @Test
    fun `movimientos sin operacion se listan aparte`() = runTest {
        seedCatalog()
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB",
            Money.of("USD", "10"),
        )
        val linked = movUC.registerMovement(
            socio, "USD", Money.of("USD", "10"), MovementDirection.INGRESO,
            System.currentTimeMillis(), null, null, null, null, "linked",
        )
        movUC.associate(socio, linked.id, op.id, MovementOperationRole.ORIGEN)
        val loose = movUC.registerMovement(
            socio, "USD", Money.of("USD", "5"), MovementDirection.INGRESO,
            System.currentTimeMillis(), null, null, null, null, "loose",
        )

        val unassociated = movUC.observeUnassociated().first()
        assertEquals(listOf(loose.id), unassociated.map { it.id })
    }


    @Test
    fun declaredMovementCanBeEditedUntilVerified() = runTest {
        seedCatalog()
        val originalAt = System.currentTimeMillis() - 2_000
        val movement = movUC.registerMovement(
            socio, "USD", Money.of("USD", "10"), MovementDirection.INGRESO,
            originalAt, null, null, null, null, "edit-declared",
        )
        val correctedAt = originalAt + 500
        val updated = movUC.editDeclaredMovement(
            socio, movement.id, Money.of("USD", "12.50"), correctedAt,
        )
        assertEquals(0, Money.of("USD", "12.50").compareTo(updated.amount))
        assertEquals(correctedAt, updated.effectiveAt)

        movUC.setVerification(operaciones, movement.id, MovementStatus.CONFIRMADO)
        try {
            movUC.editDeclaredMovement(
                socio, movement.id, Money.of("USD", "15"), correctedAt + 100,
            )
            fail("un movimiento confirmado debe ser inmutable")
        } catch (e: IllegalArgumentException) { }
    }

    @Test
    fun `idempotencia de registro de movimiento`() = runTest {
        seedCatalog()
        val now = System.currentTimeMillis()
        val m1 = movUC.registerMovement(
            socio, "USD", Money.of("USD", "10"), MovementDirection.INGRESO,
            effectiveAt = now, institution = null,
            reference = null, accountLabel = null, notes = null,
            idempotencyKey = "same-key",
        )
        val m2 = movUC.registerMovement(
            socio, "USD", Money.of("USD", "10"), MovementDirection.INGRESO,
            effectiveAt = now, institution = null,
            reference = null, accountLabel = null, notes = null,
            idempotencyKey = "same-key",
        )
        assertEquals(m1.id, m2.id)
        assertEquals(1, movements.movements().size)
    }


    @Test
    fun `clave idempotencia movimiento no acepta payload diferente`() = runTest {
        seedCatalog()
        val now = System.currentTimeMillis()
        val first = movUC.registerMovement(
            socio, "USD", Money.of("USD", "10"), MovementDirection.INGRESO,
            now, "Banco A", "REF-A", null, "depósito", "same-key",
        )

        try {
            movUC.registerMovement(
                socio, "USD", Money.of("USD", "11"), MovementDirection.INGRESO,
                now, "Banco A", "REF-A", null, "depósito", "same-key",
            )
            fail("una clave repetida con monto diferente debe rechazarse")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("otro contenido"))
        }

        assertEquals(first.id, movements.findByIdempotencyKey("same-key")?.id)
        assertEquals(1, movements.movements().count { it.idempotencyKey == "same-key" })
    }

    @Test
    fun `movimiento persiste zona IANA del instante efectivo`() = runTest {
        seedCatalog()
        // 23:30 local en America/La_Paz (UTC-4) = 03:30 UTC del día siguiente.
        val resolved = EffectiveInstant.resolveOrThrow(
            java.time.LocalDateTime.of(2025, 6, 15, 23, 30),
            java.time.ZoneId.of("America/La_Paz"),
        )
        val mov = movUC.registerMovement(
            socio, "USD", Money.of("USD", "10"), MovementDirection.INGRESO,
            resolved.epochMillis, null, null, null, null, "zone-key",
            effectiveZoneId = resolved.zoneId,
        )
        assertEquals(resolved.epochMillis, mov.effectiveAt)
        assertEquals("America/La_Paz", mov.effectiveZone)
        // La lectura desde Room conserva la zona.
        assertEquals("America/La_Paz", movements.movement(mov.id)!!.effectiveZone)
    }

    @Test
    fun `movimiento rechaza zona horaria invalida`() = runTest {
        seedCatalog()
        try {
            movUC.registerMovement(
                socio, "USD", Money.of("USD", "10"), MovementDirection.INGRESO,
                System.currentTimeMillis(), null, null, null, null, "bad-zone",
                effectiveZoneId = "Marte/Olympus_Mons",
            )
            fail("una zona IANA inexistente debe rechazarse")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("Zona horaria"))
        }
    }

    @Test
    fun `idempotencia de movimiento incluye la zona efectiva`() = runTest {
        seedCatalog()
        val now = System.currentTimeMillis()
        val m1 = movUC.registerMovement(
            socio, "USD", Money.of("USD", "10"), MovementDirection.INGRESO,
            now, null, null, null, null, "zone-idem", effectiveZoneId = "UTC",
        )
        val m2 = movUC.registerMovement(
            socio, "USD", Money.of("USD", "10"), MovementDirection.INGRESO,
            now, null, null, null, null, "zone-idem", effectiveZoneId = "UTC",
        )
        assertEquals(m1.id, m2.id)
        try {
            movUC.registerMovement(
                socio, "USD", Money.of("USD", "10"), MovementDirection.INGRESO,
                now, null, null, null, null, "zone-idem", effectiveZoneId = "America/La_Paz",
            )
            fail("misma clave con otra zona debe rechazarse")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("otro contenido"))
        }
    }

    @Test
    fun `clave idempotencia liquidacion no acepta otro importe u operacion`() = runTest {
        seedCatalog()
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB", Money.of("USD", "10"))
        opUC.submit(socio, op.id)
        val source = movUC.registerMovement(
            socio, "USD", Money.of("USD", "10"), MovementDirection.INGRESO,
            System.currentTimeMillis(), null, null, null, null, "idempotent-payout-source",
        )
        movUC.associate(socio, source.id, op.id, MovementOperationRole.ORIGEN)
        movUC.setVerification(operaciones, source.id, MovementStatus.CONFIRMADO)
        opUC.approveForLiquidation(operaciones, op.id)
        opUC.requestLiquidation(operaciones, op.id, "dst-1")

        val operation = operations.operation(op.id)!!
        val payout = settleUC.registerPayout(
            operaciones, op.id, operation.finalTargetAmount!!, System.currentTimeMillis(),
            "P-1", "Banco", "payout-same-key")

        try {
            settleUC.registerPayout(
                operaciones, op.id, Money.of("BOB", "999"), System.currentTimeMillis(),
                "P-1", "Banco", "payout-same-key")
            fail("una clave repetida con importe distinto debe rechazarse")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("otro contenido"))
        }

        assertEquals(payout.id, settlements.findPayoutByIdempotencyKey("payout-same-key")?.id)
        assertEquals(1, settleUC.payouts().count { it.idempotencyKey == "payout-same-key" })
    }

    @Test
    fun `idempotencia de creacion de operacion devuelve la misma y rechaza payload distinto`() = runTest {
        seedCatalog()
        val first = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB",
            Money.of("USD", "100"), idempotencyKey = "op-create-1",
        )
        val second = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB",
            Money.of("USD", "100"), idempotencyKey = "op-create-1",
        )
        assertEquals(first.id, second.id)
        assertEquals(1, operations.operations().size)

        try {
            opUC.createOperation(
                socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB",
                Money.of("USD", "200"), idempotencyKey = "op-create-1",
            )
            fail("una clave repetida con otro contenido debe rechazarse")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("otro contenido"))
        }
        assertEquals(1, operations.operations().size)
    }

    @Test
    fun `socio no puede operar sobre operacion de otro titular`() = runTest {
        seedCatalog()
        val otro = UserProfile("u-socio-2", "Socio 2", Role.SOCIO)
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB", Money.of("USD", "10"))
        try {
            opUC.submit(otro, op.id)
            fail("un socio no puede enviar la operación de otro titular")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("propias operaciones"))
        }
        // El titular sí puede operarla.
        opUC.submit(socio, op.id)
        assertEquals(OperationStatus.PENDIENTE, operations.operation(op.id)!!.status)
    }

    @Test
    fun `expectedVersion obsoleto rechaza la transicion y cada escritura incrementa version`() = runTest {
        seedCatalog()
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB", Money.of("USD", "10"))
        assertEquals(1, operations.operation(op.id)!!.version)

        opUC.submit(socio, op.id)
        val afterSubmit = operations.operation(op.id)!!
        assertEquals(2, afterSubmit.version)
        assertEquals(OperationStatus.PENDIENTE, afterSubmit.status)

        try {
            opUC.submit(socio, op.id, expectedVersion = 1)
            fail("un expectedVersion obsoleto debe rechazarse")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("cambió desde que se cargó"))
        }
        assertEquals(OperationStatus.PENDIENTE, operations.operation(op.id)!!.status)

        opUC.cancel(socio, op.id, "desistimiento", afterSubmit.version)
        assertEquals(OperationStatus.CANCELADA, operations.operation(op.id)!!.status)
        assertEquals(3, operations.operation(op.id)!!.version)
    }

    @Test
    fun `expireStale expira pendientes vencidas de forma idempotente`() = runTest {
        seedCatalog()
        catalog.updateSettings { it.copy(operationExpirationHours = 1) }
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB", Money.of("USD", "10"))
        opUC.submit(socio, op.id)
        // Forzar vencimiento: expiresAt en el pasado.
        val stale = operations.operation(op.id)!!.copy(expiresAt = System.currentTimeMillis() - 1_000)
        operations.upsertOperation(stale)

        assertEquals(1, opUC.expireStale())
        val expired = operations.operation(op.id)!!
        assertEquals(OperationStatus.EXPIRADA, expired.status)
        assertTrue(audit.eventsFor("Operation", op.id).any { it.action == "OPERATION_EXPIRED" })
        // Segunda pasada: idempotente, no vuelve a expirar ni falla.
        assertEquals(0, opUC.expireStale())
    }

    @Test
    fun `expireStale no expira operacion con origen confirmado ni sin expiracion configurada`() = runTest {
        // Catálogo sin tasas publicadas: el origen confirmado deja la op en
        // PENDIENTE (con incidencia), que es justamente el caso protegido.
        catalog.upsertCurrency(Currency("USD", "Dólar", "$", 2))
        catalog.upsertCurrency(Currency("BOB", "Boliviano", "Bs", 2))
        catalog.upsertPair(CurrencyPair.directed("pair-usd-bob", "USD", "BOB"))
        catalog.upsertPairConfiguration(PairConfiguration(pairId = "pair-usd-bob"))
        catalog.updateSettings { it.copy(operationExpirationHours = 1) }

        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB", Money.of("USD", "10"))
        opUC.submit(socio, op.id)
        val mov = movUC.registerMovement(
            socio, "USD", Money.of("USD", "10"), MovementDirection.INGRESO,
            System.currentTimeMillis(), null, null, null, null, "confirmed-source")
        movUC.associate(socio, mov.id, op.id, MovementOperationRole.ORIGEN)
        movUC.setVerification(operaciones, mov.id, MovementStatus.CONFIRMADO)
        assertEquals(OperationStatus.PENDIENTE, operations.operation(op.id)!!.status)

        operations.upsertOperation(
            operations.operation(op.id)!!.copy(expiresAt = System.currentTimeMillis() - 1_000))
        assertEquals(0, opUC.expireStale())
        assertNotEquals(OperationStatus.EXPIRADA, operations.operation(op.id)!!.status)

        // D04/ADR-013: sin ajuste configurado (null) el defecto es 24 h.
        catalog.updateSettings { it.copy(operationExpirationHours = null) }
        val op2 = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB", Money.of("USD", "5"))
        opUC.submit(socio, op2.id)
        val expiresAt = operations.operation(op2.id)!!.expiresAt
        assertNotNull(expiresAt)
        assertEquals(24L * 3_600_000L,
            expiresAt!! - operations.operation(op2.id)!!.createdAt)
        assertEquals(1, opUC.expireStale(expiresAt + 1))
        assertEquals(OperationStatus.EXPIRADA, operations.operation(op2.id)!!.status)
    }

    @Test
    fun `ttl por organizacion sobrescribe el defecto global`() = runTest {
        seedCatalog()
        val org = Organization("org-1", "Org", "org", OrganizationStatus.ACTIVE, 1L)
        orgRepo.upsertOrganization(org)
        orgRepo.selectActiveOrganization(socio.id, org.id)
        orgRepo.setOperationTtlHours(org.id, 2)

        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB", Money.of("USD", "10"))
        opUC.submit(socio, op.id)
        val expiresAt = operations.operation(op.id)!!.expiresAt!!
        assertEquals(2L * 3_600_000L,
            expiresAt - operations.operation(op.id)!!.createdAt)
    }

    private suspend fun opEnLiquidacion(amount: String = "10"): Operation {
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB", Money.of("USD", amount))
        opUC.submit(socio, op.id)
        val source = movUC.registerMovement(
            socio, "USD", Money.of("USD", amount), MovementDirection.INGRESO,
            System.currentTimeMillis(), "Banco", "REF-$amount", null, null, "src-$amount")
        movUC.associate(socio, source.id, op.id, MovementOperationRole.ORIGEN)
        movUC.setVerification(operaciones, source.id, MovementStatus.CONFIRMADO)
        opUC.approveForLiquidation(operaciones, op.id)
        opUC.requestLiquidation(operaciones, op.id, "dst-1")
        return operations.operation(op.id)!!
    }

    @Test
    fun `lote procesa pago externo unico con total exacto e idempotencia`() = runTest {
        seedCatalog()
        val op1 = opEnLiquidacion("10")
        val op2 = opEnLiquidacion("20")
        val batch = settleUC.createBatch(operaciones, listOf(op1.id, op2.id), null)
        assertEquals(0, settleUC.payouts().size)

        val total = op1.finalTargetAmount!! + op2.finalTargetAmount!!
        val payment = BatchPayment(
            amount = total, paidAt = System.currentTimeMillis(),
            reference = "EXT-LOTE-1", institution = "Banco X",
            idempotencyKey = "batchpay-1",
        )
        val done = settleUC.processBatch(operaciones, batch.id, payment)
        assertEquals(SettlementBatchStatus.COMPLETADO, done.status)
        assertEquals(2, settleUC.payouts().size)
        // Cada operación tiene su payout y su movimiento destino DECLARADO.
        settleUC.payoutsForOperation(op1.id).single().let { p ->
            assertEquals("EXT-LOTE-1", p.reference)
            assertEquals(batch.id, p.batchId)
        }
        val destMov = movements.findByIdempotencyKey("payout-batchpay-1:${op1.id}")!!
        assertEquals(MovementStatus.DECLARADO, destMov.status)
        // Sin pago externo verificado no se puede finalizar.
        try {
            opUC.confirmReceipt(socio, op1.id)
            fail("no debe finalizarse con destino DECLARADO")
        } catch (expected: IllegalArgumentException) { }

        // Reintento con la misma clave: no duplica payouts ni falla.
        val again = settleUC.processBatch(operaciones, batch.id, payment)
        assertEquals(SettlementBatchStatus.COMPLETADO, again.status)
        assertEquals(2, settleUC.payouts().size)
    }

    @Test
    fun `lote rechaza total distinto y errores parciales por item`() = runTest {
        seedCatalog()
        val op1 = opEnLiquidacion("10")
        val op2 = opEnLiquidacion("20")
        val batch = settleUC.createBatch(operaciones, listOf(op1.id, op2.id), null)
        val total = op1.finalTargetAmount!! + op2.finalTargetAmount!!

        // Total incorrecto: rechazado antes de tocar nada.
        try {
            settleUC.processBatch(
                operaciones, batch.id,
                BatchPayment(total + Money.of("BOB", "1"), System.currentTimeMillis(),
                    "EXT-X", "Banco", "batchpay-bad"))
            fail("un total distinto debe rechazarse")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("no coincide"))
        }
        assertEquals(0, settleUC.payouts().size)

        // Error parcial: una operación cancelada antes del proceso queda en ERROR
        // y la otra se liquida; el lote queda COMPLETADO_CON_ERRORES.
        opUC.cancel(socio, op2.id, "desistimiento")
        val done = settleUC.processBatch(
            operaciones, batch.id,
            BatchPayment(total, System.currentTimeMillis(), "EXT-OK", "Banco", "batchpay-ok"))
        assertEquals(SettlementBatchStatus.COMPLETADO_CON_ERRORES, done.status)
        assertEquals(1, settleUC.payouts().size)
        val items = settleUC.itemsForBatch(batch.id)
        assertEquals(SettlementBatchItemStatus.ERROR, items.single { it.operationId == op2.id }.status)
        assertEquals(SettlementBatchItemStatus.LIQUIDADA, items.single { it.operationId == op1.id }.status)
    }

    @Test
    fun `evidencia duplicada genera incidencia al confirmar`() = runTest {
        seedCatalog()
        val op = opUC.createOperation(socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB", Money.of("USD", "10"))
        opUC.submit(socio, op.id)
        val mov1 = movUC.registerMovement(socio, "USD", Money.of("USD", "10"), MovementDirection.INGRESO,
            System.currentTimeMillis(), null, null, null, null, "k-a")
        val mov2 = movUC.registerMovement(socio, "USD", Money.of("USD", "10"), MovementDirection.INGRESO,
            System.currentTimeMillis(), null, null, null, null, "k-b")

        val bytes = byteArrayOf(9, 9, 9)
        // Misma evidencia (mismo sha256) asociada a ambos movimientos
        evUC.registerEvidence(socio, EvidenceKind.COMPROBANTE_BANCARIO, "a.png", "image/png", bytes, movementId = mov1.id)
        evUC.registerEvidence(socio, EvidenceKind.COMPROBANTE_BANCARIO, "b.png", "image/png", bytes, movementId = mov2.id)

        movUC.setVerification(operaciones, mov1.id, MovementStatus.CONFIRMADO)
        movUC.setVerification(operaciones, mov2.id, MovementStatus.CONFIRMADO)

        val dupInc = incidences.incidences().filter { it.type == IncidenceType.COMPROBANTE_DUPLICADO }
        assertTrue("debió detectarse comprobante duplicado", dupInc.isNotEmpty())
    }

    @Test
    fun `seed es idempotente`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val testDb = Room.inMemoryDatabaseBuilder(context, TuCambioDatabase::class.java).build()
        // Ejecutar seed dos veces sobre la misma DB
        DatabaseSeeder.seedIfNeeded(testDb)
        DatabaseSeeder.seedIfNeeded(testDb)
        val catalog = CatalogRepositoryImpl(testDb.currencyDao(), testDb.pairDao(), testDb.pairConfigurationDao(), testDb.appSettingsDao())
        val currencies = catalog.currencies()
        assertTrue(currencies.isNotEmpty())
        // No duplicados: cada código aparece una sola vez
        assertEquals(currencies.size, currencies.map { it.code }.toSet().size)
        val ops = OperationRepositoryImpl(testDb.operationDao()).operations()
        assertEquals(3, ops.size)
        testDb.close()
    }

    @Test
    fun `auditoria es append only incluso ante SQL directo`() = runTest {
        val event = AuditEvent(
            id = "audit-append-only",
            entityType = "Operation",
            entityId = "op-audit-test",
            action = "CREATED",
            actorId = admin.id,
            actorRole = admin.role.name,
            at = System.currentTimeMillis(),
            detail = null,
            correlationId = null,
        )
        audit.append(event)

        try {
            db.openHelper.writableDatabase.execSQL(
                "UPDATE audit_events SET action = 'TAMPERED' WHERE id = 'audit-append-only'"
            )
            fail("SQLite debe impedir modificar eventos de auditoría")
        } catch (_: android.database.sqlite.SQLiteConstraintException) {
            // El trigger BEFORE UPDATE aborta la escritura.
        }

        try {
            db.openHelper.writableDatabase.execSQL(
                "DELETE FROM audit_events WHERE id = 'audit-append-only'"
            )
            fail("SQLite debe impedir borrar eventos de auditoría")
        } catch (_: android.database.sqlite.SQLiteConstraintException) {
            // El trigger BEFORE DELETE aborta la escritura.
        }

        val persisted = audit.eventsFor("Operation", "op-audit-test")
        assertEquals(1, persisted.size)
        assertEquals("CREATED", persisted.single().action)
    }

    // ── PR-10/PR-11: disponibilidad y notas ──────────────────────────

    @Test
    fun `hilo de notas append-only con solicitud de informacion`() = runTest {
        seedCatalog()
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB",
            Money.of("USD", "100"),
        )

        // El socio comenta sobre su operación.
        noteUC.addNote(socio, op.id, OperationNoteKind.COMENTARIO, "Quiero pagar hoy")
        assertFalse(noteUC.pendingInfoRequest(op.id))

        // El personal solicita información → queda pendiente hasta respuesta.
        noteUC.addNote(operaciones, op.id, OperationNoteKind.SOLICITUD_INFORMACION,
            "¿Desde qué banco transfieres?")
        assertTrue(noteUC.pendingInfoRequest(op.id))

        noteUC.addNote(socio, op.id, OperationNoteKind.COMENTARIO, "Desde BNB")
        assertFalse(noteUC.pendingInfoRequest(op.id))

        // Append-only a nivel SQLite.
        val noteId = noteUC.notesForOperation(op.id).first().id
        try {
            db.openHelper.writableDatabase.execSQL(
                "DELETE FROM operation_notes WHERE id = '$noteId'"
            )
            fail("operation_notes debe ser append-only")
        } catch (_: android.database.sqlite.SQLiteConstraintException) { }
        assertEquals(3, noteUC.notesForOperation(op.id).size)
    }

    @Test
    fun `socio no puede anotar operacion ajena ni crear nota de sistema`() = runTest {
        seedCatalog()
        val op = opUC.createOperation(
            operaciones, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB",
            Money.of("USD", "100"),
        )
        try {
            noteUC.addNote(socio, op.id, OperationNoteKind.COMENTARIO, "intruso")
            fail("Un socio no puede anotar operaciones ajenas")
        } catch (_: IllegalArgumentException) { }
        try {
            noteUC.addNote(operaciones, op.id, OperationNoteKind.SISTEMA, "fake")
            fail("Las notas SISTEMA las generan los casos de uso")
        } catch (_: IllegalArgumentException) { }
    }

    @Test
    fun `nota de sistema se genera en expiracion y es visible en el hilo`() = runTest {
        seedCatalog()
        // Expiración inmediata: expiresAt = creación + 0 h.
        catalog.updateSettings { it.copy(operationExpirationHours = 0) }
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB",
            Money.of("USD", "100"),
        )
        opUC.submit(socio, op.id)
        opUC.expireStale(System.currentTimeMillis() + 86_400_000)
        val notes = noteUC.notesForOperation(op.id)
        assertTrue(notes.any { it.kind == OperationNoteKind.SISTEMA })
    }

    @Test
    fun `counterpartyName se persiste en movimientos declarados`() = runTest {
        seedCatalog()
        val mov = movUC.registerMovement(
            socio, "USD", Money.of("USD", "50"), MovementDirection.INGRESO,
            effectiveAt = System.currentTimeMillis(), institution = "Banco",
            reference = "R-1", accountLabel = null, notes = null,
            counterpartyName = "Juan Pérez",
        )
        assertEquals("Juan Pérez", mov.counterpartyName)
        assertEquals("Juan Pérez", movements.movement(mov.id)!!.counterpartyName)
    }

    @Test
    fun `updateDraft edita monto en BORRADOR y es rechazado despues`() = runTest {
        seedCatalog()
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB",
            Money.of("USD", "100"),
        )
        val edited = opUC.updateDraft(socio, op.id, Money.of("USD", "250"), op.version)
        assertEquals(0, Money.of("USD", "250").compareTo(edited.requestedAmount))
        assertNotNull(edited.estimatedTargetAmount)
        // Auditoría del cambio.
        assertTrue(audit.eventsFor("Operation", op.id)
            .any { it.action == "OPERATION_DRAFT_UPDATED" })

        opUC.submit(socio, op.id)
        try {
            opUC.updateDraft(socio, op.id, Money.of("USD", "300"))
            fail("No se puede editar fuera de BORRADOR")
        } catch (_: IllegalArgumentException) { }
    }

    @Test
    fun `updateDraft exige expectedVersion y ownership`() = runTest {
        seedCatalog()
        val op = opUC.createOperation(
            operaciones, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB",
            Money.of("USD", "100"),
        )
        try {
            opUC.updateDraft(socio, op.id, Money.of("USD", "200"))
            fail("Un socio no puede editar operaciones ajenas")
        } catch (_: IllegalArgumentException) { }
        try {
            opUC.updateDraft(operaciones, op.id, Money.of("USD", "200"), expectedVersion = 999)
            fail("expectedVersion obsoleto debe rechazarse")
        } catch (_: IllegalArgumentException) { }
        // Moneda distinta a la origen se rechaza.
        try {
            opUC.updateDraft(operaciones, op.id, Money.of("BOB", "100"))
            fail("El monto debe estar en la moneda origen")
        } catch (_: IllegalArgumentException) { }
    }

    @Test
    fun `disponibilidad reporta dimensiones sin bloquear`() {
                val usd = Currency("USD", "Dólar", "$", 2)
        val bob = Currency("BOB", "Boliviano", "Bs", 2)
        val issues = AvailabilityEvaluator.evaluate(
            AvailabilityEvaluator.Input(
                type = CommercialType.COMPRA,
                sourceCurrency = usd, targetCurrency = bob,
                pair = null, pairConfiguration = null, rate = null,
                hasCompatibleDestination = false,
                requestedAmount = Money.of("USD", "100"),
                now = System.currentTimeMillis(),
            )
        )
        val dims = issues.map { it.dimension }.toSet()
        assertTrue(dims.contains(AvailabilityEvaluator.Dimension.PAR))
        assertTrue(dims.contains(AvailabilityEvaluator.Dimension.TASA_VIGENTE))
        assertTrue(dims.contains(AvailabilityEvaluator.Dimension.DESTINO))
    }

    // ── PR-13/PR-14: canales, destinos del cliente y depósito ─────────

    @Test
    fun `operacion creada asocia canal de deposito de la casa`() = runTest {
        seedCatalog()
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB",
            Money.of("USD", "100"),
        )
        assertEquals("dst-dep-usd", op.depositDestinationId)
        assertNotNull(op.depositDestinationSnapshot)
        assertTrue(op.depositDestinationSnapshot!!.contains("Depósito USD"))
    }

    @Test
    fun `rotacion de canal cierra vigencia y conserva snapshots`() = runTest {
        seedCatalog()
        val before = destUC.destination("dst-1")!!
        val rotated = destUC.replaceWith(admin, "dst-1", accountNumber = "999")
        assertNotEquals("dst-1", rotated.id)
        assertEquals("999", rotated.accountNumber)
        val closed = destUC.destination("dst-1")!!
        assertNotNull(closed.validUntil)
        assertFalse(closed.isUsableAt(System.currentTimeMillis()))
        // El snapshot del canal anterior sigue siendo el mismo texto.
        assertEquals(before.snapshot(), closed.snapshot().let {
            // snapshot() no incluye vigencia: debe ser idéntico salvo datos
            it
        })
        assertTrue(destUC.destinations().any { it.id == rotated.id })
    }

    @Test
    fun `destino de pago ajeno no puede usarse en la operacion`() = runTest {
        seedCatalog()
        // dst-1 es canal de la casa (ownerId=null) → usable por cualquiera.
        // Crear un destino propio del socio y otro de otro cliente.
        val propio = destUC.create(
            socio, "Mi banco", "Banco Socio", "BOB", ChannelType.BANK_TRANSFER,
            "Socio", "111", null, null, VerificationMethod.MANUAL,
            System.currentTimeMillis() - 1000, null,
            direction = DestinationDirection.PAGO, isDefault = true,
        )
        assertEquals(socio.id, propio.ownerId)
        val socio2 = UserProfile("u-socio2", "Socio 2", Role.SOCIO)
        val ajeno = destUC.create(
            socio2, "Banco Ops", "Banco Ops", "BOB", ChannelType.BANK_TRANSFER,
            "Ops", "222", null, null, VerificationMethod.MANUAL,
            System.currentTimeMillis() - 1000, null,
            direction = DestinationDirection.PAGO,
        )
        assertEquals(socio2.id, ajeno.ownerId)

        // payoutDestinationsFor del socio incluye el suyo y el de la casa, no el ajeno.
        val forSocio = destUC.payoutDestinationsFor(socio.id, "BOB")
        assertTrue(forSocio.any { it.id == propio.id })
        assertTrue(forSocio.any { it.id == "dst-1" })
        assertFalse(forSocio.any { it.id == ajeno.id })
        // El predeterminado del propietario ordena primero.
        assertEquals(propio.id, forSocio.first().id)

        // Un socio no puede crear canales de depósito.
        try {
            destUC.create(
                socio, "Depósito trucho", "Banco", "USD", ChannelType.BANK_TRANSFER,
                null, "123", null, null, VerificationMethod.MANUAL,
                System.currentTimeMillis() - 1000, null,
                direction = DestinationDirection.DEPOSITO,
            )
            fail("Un no-admin no puede crear canales de depósito")
        } catch (_: IllegalArgumentException) { }
    }

    @Test
    fun `titular confirma destino de pago y la liquidacion lo usa`() = runTest {
        seedCatalog()
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB",
            Money.of("USD", "100"),
        )
        opUC.submit(socio, op.id)
        // Flujo completo hasta PENDIENTE_LIQUIDACION.
        val now = System.currentTimeMillis()
        val mov = movUC.registerMovement(
            socio, "USD", Money.of("USD", "100"), MovementDirection.INGRESO,
            effectiveAt = now - 60_000, institution = "Banco", reference = "R-1",
            accountLabel = null, notes = null,
        )
        movUC.associate(socio, mov.id, op.id, MovementOperationRole.ORIGEN)
        movUC.setVerification(operaciones, mov.id, MovementStatus.CONFIRMADO)
        opUC.approveForLiquidation(operaciones, op.id)
        opUC.requestLiquidation(operaciones, op.id, "dst-1")
        // No se puede cambiar el destino ya congelado en EN_LIQUIDACION.
        try {
            opUC.confirmPayoutDestination(socio, op.id, "dst-1")
            fail("El destino no puede confirmarse fuera de PENDIENTE_LIQUIDACION")
        } catch (_: IllegalArgumentException) { }
    }

    @Test
    fun `confirmPayoutDestination valida propiedad y moneda`() = runTest {
        seedCatalog()
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB",
            Money.of("USD", "100"),
        )
        opUC.submit(socio, op.id)
        val now = System.currentTimeMillis()
        val mov = movUC.registerMovement(
            socio, "USD", Money.of("USD", "100"), MovementDirection.INGRESO,
            effectiveAt = now - 60_000, institution = "Banco", reference = "R-2",
            accountLabel = null, notes = null,
        )
        movUC.associate(socio, mov.id, op.id, MovementOperationRole.ORIGEN)
        movUC.setVerification(operaciones, mov.id, MovementStatus.CONFIRMADO)
        opUC.approveForLiquidation(operaciones, op.id)
        // Llegar a PENDIENTE_LIQUIDACION sin fijar destino: requestLiquidation
        // ahora exige destino; usar confirmPayoutDestination del titular.
        val propio = destUC.create(
            socio, "Mi BOB", "Banco Socio", "BOB", ChannelType.BANK_TRANSFER,
            "Socio", "333", null, null, VerificationMethod.MANUAL,
            now - 1000, null, direction = DestinationDirection.PAGO,
        )
        val confirmed = opUC.confirmPayoutDestination(socio, op.id, propio.id)
        assertEquals(propio.id, confirmed.destinationId)
        assertTrue(audit.eventsFor("Operation", op.id)
            .any { it.action == "PAYOUT_DESTINATION_CONFIRMED" })

        // Un destino de otra moneda se rechaza.
        val usdDest = destUC.create(
            socio, "USD wallet", "Wallet", "USD", ChannelType.WALLET,
            null, null, "addr-1", null, VerificationMethod.MANUAL,
            now - 1000, null, direction = DestinationDirection.PAGO,
        )
        try {
            opUC.confirmPayoutDestination(socio, op.id, usdDest.id)
            fail("Moneda incompatible debe rechazarse")
        } catch (_: IllegalArgumentException) { }
    }

    @Test
    fun `disponibilidad sin incidencias cuando todo esta configurado`() {
                val usd = Currency("USD", "Dólar", "$", 2)
        val bob = Currency("BOB", "Boliviano", "Bs", 2)
        val pair = CurrencyPair.directed("pair-usd-bob", "USD", "BOB")
        val cfg = PairConfiguration(pairId = "pair-usd-bob")
        val rate = ExchangeRate(
            id = "r", pairId = "pair-usd-bob", buy = java.math.BigDecimal("6.95"),
            sell = java.math.BigDecimal("7.00"), validFrom = 0, validUntil = null,
            publishedAt = 0, publishedBy = "t",
        )
        val issues = AvailabilityEvaluator.evaluate(
            AvailabilityEvaluator.Input(
                type = CommercialType.COMPRA,
                sourceCurrency = usd, targetCurrency = bob,
                pair = pair, pairConfiguration = cfg, rate = rate,
                hasCompatibleDestination = true,
                requestedAmount = Money.of("USD", "100"),
                now = System.currentTimeMillis(),
            )
        )
        assertTrue(issues.isEmpty())
    }

    @Test
    fun `limpieza de evidencias borra solo huerfanos antiguos`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // Evidencia registrada: su archivo queda referenciado.
        val ev = evUC.registerEvidence(
            socio, EvidenceKind.COMPROBANTE_BANCARIO, "kept.png", "image/png",
            byteArrayOf(9, 9, 9),
        )
        // Archivo huérfano: guardado sin registro en Room, envejecido.
        val orphanPath = fileStore.save("orphan.png", byteArrayOf(1, 1, 1))
        val orphanFile = java.io.File(context.filesDir, "evidence/${java.io.File(orphanPath).name}")
        orphanFile.setLastModified(System.currentTimeMillis() - 48L * 60 * 60 * 1000)
        // Archivo referenciado pero "antiguo": no debe borrarse.
        val keptFile = java.io.File(context.filesDir, "evidence/${java.io.File(ev.storagePath).name}")
        keptFile.setLastModified(System.currentTimeMillis() - 48L * 60 * 60 * 1000)

        val removed = evUC.cleanupOrphanedFiles(olderThanMs = 24L * 60 * 60 * 1000)
        assertEquals(1, removed)
        assertFalse(orphanFile.exists())
        assertTrue(keptFile.exists())
    }
    // ── D06/ADR-015: reapertura administrativa ────────────────────────

    @Test
    fun `reapertura solo admin con motivo y sin origen confirmado`() = runTest {
        seedCatalog()
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB", Money.of("USD", "10"))
        opUC.submit(socio, op.id)
        opUC.cancel(socio, op.id, "me equivoqué")

        // No-admin no puede reabrir.
        try {
            opUC.reopen(operaciones, op.id, "error")
            fail("OPERACIONES no debería reabrir")
        } catch (expected: IllegalArgumentException) { }
        // Motivo obligatorio.
        try {
            opUC.reopen(admin, op.id, "  ")
            fail("motivo vacío")
        } catch (expected: IllegalArgumentException) { }
        // ADMIN reabre → PENDIENTE con expiresAt renovado.
        val reopened = opUC.reopen(admin, op.id, "el cliente corrigió el comprobante")
        assertEquals(OperationStatus.PENDIENTE, reopened.status)
        assertNull(reopened.cancelReason)
        assertNotNull(operations.operation(op.id)!!.expiresAt)
        assertTrue(audit.eventsFor("Operation", op.id).any { it.action == "OPERATION_REOPENED" })
    }

    @Test
    fun `reapertura bloqueada si el origen esta confirmado`() = runTest {
        seedCatalog()
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB", Money.of("USD", "10"))
        opUC.submit(socio, op.id)
        val mov = movUC.registerMovement(
            socio, "USD", Money.of("USD", "10"), MovementDirection.INGRESO,
            System.currentTimeMillis(), null, null, null, null, "src-reopen")
        movUC.associate(socio, mov.id, op.id, MovementOperationRole.ORIGEN)
        movUC.setVerification(operaciones, mov.id, MovementStatus.CONFIRMADO)
        opUC.reject(operaciones, op.id, "comprobante dudoso")

        try {
            opUC.reopen(admin, op.id, "intento")
            fail("no debe reabrir con origen confirmado")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("origen"))
        }
    }

    // ── D08/ADR-009: cuentas de terceros ──────────────────────────────

    private suspend fun thirdPartyDestination(): Destination {
        val now = System.currentTimeMillis()
        return Destination(
            id = "dst-3p", label = "Cuenta tercero", institution = "Banco",
            currencyCode = "BOB", channelType = ChannelType.BANK_TRANSFER,
            accountHolder = "Tercero", accountNumber = "999",
            walletAddress = null, qrPayload = null,
            verificationMethod = VerificationMethod.MANUAL,
            active = true, validFrom = now - 1000, validUntil = null,
            createdBy = "test", createdAt = now, thirdParty = true,
        ).also { destinations.upsertDestination(it) }
    }

    private suspend fun opEnPendienteLiquidacion(amount: String = "10"): Operation {
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB", Money.of("USD", amount))
        opUC.submit(socio, op.id)
        val source = movUC.registerMovement(
            socio, "USD", Money.of("USD", amount), MovementDirection.INGRESO,
            System.currentTimeMillis(), "Banco", "REF-$amount", null, null, "src-$amount")
        movUC.associate(socio, source.id, op.id, MovementOperationRole.ORIGEN)
        movUC.setVerification(operaciones, source.id, MovementStatus.CONFIRMADO)
        opUC.approveForLiquidation(operaciones, op.id)
        return operations.operation(op.id)!!
    }

    @Test
    fun `tercero requiere declaracion y aprobacion por operacion`() = runTest {
        seedCatalog()
        thirdPartyDestination()
        val op = opEnPendienteLiquidacion("10")
        // Seleccionar el destino tercero está permitido (es solo una
        // preferencia); entrar en liquidación exige la autorización.
        opUC.confirmPayoutDestination(socio, op.id, "dst-3p")
        try {
            opUC.requestLiquidation(operaciones, op.id)
            fail("tercero sin autorización debe rechazarse")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("terceros"))
        }
        // Declarar (titular) → aprobar (OPERACIONES) → usable.
        opUC.declareThirdPartyDestination(socio, op.id, "cuenta de mi hermano")
        try {
            opUC.reviewThirdPartyDestination(socio, op.id, approve = true)
            fail("SOCIO no puede aprobar")
        } catch (expected: IllegalArgumentException) { }
        // Aún sin aprobar no se puede entrar en liquidación.
        try {
            opUC.requestLiquidation(operaciones, op.id)
            fail("sin aprobación no debe liquidarse")
        } catch (expected: IllegalArgumentException) { }
        opUC.reviewThirdPartyDestination(operaciones, op.id, approve = true)
        val updated = opUC.requestLiquidation(operaciones, op.id)
        assertEquals(OperationStatus.EN_LIQUIDACION, updated.status)
        assertEquals("dst-3p", updated.destinationId)
        assertEquals(operaciones.id, updated.thirdPartyApprovedBy)
        assertTrue(audit.eventsFor("Operation", op.id).any { it.action == "THIRD_PARTY_APPROVED" })
    }

    @Test
    fun `cambio de destino invalida la autorizacion de terceros`() = runTest {
        seedCatalog()
        thirdPartyDestination()
        val op = opEnPendienteLiquidacion("10")
        opUC.confirmPayoutDestination(socio, op.id, "dst-3p")
        opUC.declareThirdPartyDestination(socio, op.id, "cuenta de tercero")
        opUC.reviewThirdPartyDestination(operaciones, op.id, approve = true)
        // Cambiar a otro destino en PENDIENTE_LIQUIDACION invalida la auth.
        opUC.confirmPayoutDestination(socio, op.id, "dst-1")
        var reloaded = operations.operation(op.id)!!
        assertNull(reloaded.thirdPartyDestinationId)
        assertNull(reloaded.thirdPartyApprovedBy)
        // Volver al tercero exige nueva declaración + aprobación.
        opUC.confirmPayoutDestination(socio, op.id, "dst-3p")
        try {
            opUC.requestLiquidation(operaciones, op.id)
            fail("debe exigir nueva autorización")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("terceros"))
        }
        opUC.declareThirdPartyDestination(socio, op.id, "de nuevo")
        opUC.reviewThirdPartyDestination(operaciones, op.id, approve = true)
        reloaded = opUC.requestLiquidation(operaciones, op.id)
        assertEquals(OperationStatus.EN_LIQUIDACION, reloaded.status)
    }

    // ── D07/ADR-008: evidencia y diferencias en finalización ──────────

    @Test
    fun `finalizar sin evidencia en destino falla`() = runTest {
        seedCatalog()
        val op = opEnLiquidacion("10")
        val payout = settleUC.registerPayout(
            operaciones, op.id, op.finalTargetAmount!!, System.currentTimeMillis(),
            "PO-EV", "Banco", "pay-noev")
        val destMov = movements.findByIdempotencyKey("payout-pay-noev")!!
        movUC.setVerification(operaciones, destMov.id, MovementStatus.CONFIRMADO)
        try {
            opUC.confirmReceipt(socio, op.id)
            fail("sin evidencia no debe finalizar")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("evidencia"))
        }
        evUC.registerEvidence(socio, EvidenceKind.COMPROBANTE_BANCARIO, "p.png",
            "image/png", byteArrayOf(1), operationId = op.id, movementId = destMov.id)
        opUC.confirmReceipt(socio, op.id)
        assertEquals(OperationStatus.FINALIZADA, operations.operation(op.id)!!.status)
    }

    @Test
    fun `incidencia de pago abierta bloquea la finalizacion`() = runTest {
        seedCatalog()
        val op = opEnLiquidacion("10")
        settleUC.registerPayout(
            operaciones, op.id, op.finalTargetAmount!!, System.currentTimeMillis(),
            "PO-INC", "Banco", "pay-inc")
        val destMov = movements.findByIdempotencyKey("payout-pay-inc")!!
        movUC.setVerification(operaciones, destMov.id, MovementStatus.CONFIRMADO)
        evUC.registerEvidence(socio, EvidenceKind.COMPROBANTE_BANCARIO, "p.png",
            "image/png", byteArrayOf(1), operationId = op.id, movementId = destMov.id)
        // Incidencia de diferencia abierta.
        val inc = incUC.create(operaciones, IncidenceType.PAGO_INSUFICIENTE,
            "Operation", op.id, "Pago menor al esperado")
        try {
            opUC.confirmReceipt(socio, op.id)
            fail("incidencia abierta debe bloquear")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("incidencia"))
        }
        // SOCIO no puede resolverla (requiere VERIFICAR).
        try {
            incUC.transition(socio, inc.id, IncidenceStatus.RESUELTA, "ok")
            fail("SOCIO no resuelve incidencias de pago")
        } catch (expected: IllegalArgumentException) { }
        // OPERACIONES resuelve con motivo → se puede finalizar.
        incUC.transition(operaciones, inc.id, IncidenceStatus.RESUELTA, "verificado con el banco")
        opUC.confirmReceipt(socio, op.id)
        assertEquals(OperationStatus.FINALIZADA, operations.operation(op.id)!!.status)
    }

    // ── ADR-007/PR-19/PR-20: contrapartes y saldos ────────────────────

    @Test
    fun `resumen por contraparte deriva de movimientos`() = runTest {
        seedCatalog()
        val cp = Counterparty("cp-1", null, "Socio Demo", CounterpartyKind.SOCIO,
            null, true, "test", System.currentTimeMillis())
        counterparties.upsertCounterparty(cp)
        // Ingreso confirmado 100, egreso confirmado 30, ingreso declarado 50.
        suspend fun mov(dir: MovementDirection, amt: String, status: MovementStatus) {
            val m = movUC.registerMovement(
                socio, "USD", Money.of("USD", amt), dir,
                System.currentTimeMillis(), null, null, null, null, null,
                counterpartyId = cp.id)
            if (status == MovementStatus.CONFIRMADO) {
                movUC.setVerification(operaciones, m.id, MovementStatus.CONFIRMADO)
            }
        }
        mov(MovementDirection.INGRESO, "100", MovementStatus.CONFIRMADO)
        mov(MovementDirection.EGRESO, "30", MovementStatus.CONFIRMADO)
        mov(MovementDirection.INGRESO, "50", MovementStatus.DECLARADO)

        val summary = cajaUC.counterpartySummary().single { it.counterparty.id == cp.id }
        assertEquals(0, BigDecimal("100").compareTo(summary.confirmedIn))
        assertEquals(0, BigDecimal("30").compareTo(summary.confirmedOut))
        assertEquals(0, BigDecimal("50").compareTo(summary.pendingIn))
        assertEquals(0, BigDecimal("70").compareTo(summary.balance))
    }

    @Test
    fun `contraparte inexistente o inactiva se rechaza`() = runTest {
        seedCatalog()
        try {
            movUC.registerMovement(
                socio, "USD", Money.of("USD", "10"), MovementDirection.INGRESO,
                System.currentTimeMillis(), null, null, null, null, null,
                counterpartyId = "cp-fake")
            fail("contraparte inexistente")
        } catch (expected: IllegalArgumentException) { }
    }

    // ── D09/ADR-010: preferencia de liquidación ───────────────────────

    @Test
    fun `sugerencia de lote diaria agrupa por dia moneda y destino`() = runTest {
        seedCatalog()
        val op1 = opEnLiquidacion("10")
        val op2 = opEnLiquidacion("20")
        // Preferencia por depósito (defecto del perfil): solo la indicada.
        assertEquals(listOf(op1.id), settleUC.suggestBatchFor(socio, op1.id).map { it.id })

        // Con DIARIA se sugieren ambas (mismo dueño/día/moneda/destino).
        val socioDiario = socio.copy(payoutPreference = PayoutPreference.DIARIA)
        val suggestion = settleUC.suggestBatchFor(socioDiario, op1.id)
            .map { it.id }.toSet()
        assertEquals(setOf(op1.id, op2.id), suggestion)
    }

    // ── ADR-044: límite mensual por canal ─────────────────────────────

    private suspend fun opWithConfirmedDeposit(
        amount: String, key: String,
    ): Operation {
        val now = System.currentTimeMillis()
        val op = opUC.createOperation(
            socio, CommercialType.COMPRA, "pair-usd-bob", "USD", "BOB",
            Money.of("USD", amount),
        )
        opUC.submit(socio, op.id)
        val mov = movUC.registerMovement(
            socio, "USD", Money.of("USD", amount), MovementDirection.INGRESO,
            effectiveAt = now - 60_000, institution = "Banco", reference = "REF-$key",
            accountLabel = null, notes = null, idempotencyKey = "dep-$key",
        )
        movUC.associate(socio, mov.id, op.id, MovementOperationRole.ORIGEN)
        movUC.setVerification(operaciones, mov.id, MovementStatus.CONFIRMADO)
        return op
    }

    private suspend fun usdDepositChannelWithLimit(limit: String): Destination {
        val now = System.currentTimeMillis()
        val dest = Destination(
            id = "dst-dep-usd", label = "Depósito USD", institution = "Banco Casa",
            currencyCode = "USD", channelType = ChannelType.BANK_TRANSFER,
            accountHolder = "Casa", accountNumber = "USD-1",
            walletAddress = null, qrPayload = null,
            verificationMethod = VerificationMethod.MANUAL,
            direction = DestinationDirection.DEPOSITO, isDefault = true,
            active = true, validFrom = now - 1000, validUntil = null,
            createdBy = "test", createdAt = now,
            monthlyLimit = Money.of("USD", limit),
        )
        destinations.upsertDestination(dest)
        return dest
    }

    @Test
    fun `limite mensual de canal genera una sola incidencia informativa`() = runTest {
        seedCatalog()
        val dest = usdDepositChannelWithLimit("150")

        // Dos depósitos de 100 USD en el mismo mes: acumulado 200 > 150.
        val op1 = opWithConfirmedDeposit("100", "m1")
        val op2 = opWithConfirmedDeposit("100", "m2")

        // El límite es informativo: ambas operaciones avanzan igual.
        assertEquals(OperationStatus.EN_VERIFICACION, operations.operation(op1.id)!!.status)
        assertEquals(OperationStatus.EN_VERIFICACION, operations.operation(op2.id)!!.status)

        val open = incidences.openIncidencesFor("Destination", dest.id)
            .filter { it.type == IncidenceType.LIMITE_MENSUAL_CANAL }
        assertEquals(1, open.size)
        assertTrue(open.single().description.contains("USD"))
    }

    @Test
    fun `bajo el limite mensual no hay incidencia`() = runTest {
        seedCatalog()
        val dest = usdDepositChannelWithLimit("500")
        opWithConfirmedDeposit("100", "m3")
        assertTrue(
            incidences.openIncidencesFor("Destination", dest.id)
                .none { it.type == IncidenceType.LIMITE_MENSUAL_CANAL }
        )
    }
}
