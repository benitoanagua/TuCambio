package com.tucambio.app.e2e

import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.semantics.Role as UiRole
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import com.tucambio.app.domain.model.*
import com.tucambio.app.ui.theme.ThemeMode
import java.math.BigDecimal
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Escenarios reales de operación rescatados de la app origen, conducidos
 * por la UI real (Robolectric + Compose UI test) sobre Room en memoria.
 * Cubre: canal inhabilitado, transferencia tardía sin tasa, confirmaciones
 * repetidas, comprobante sin remitente declarado y liquidación de VENTA
 * pagando en la moneda del QR del destino.
 */
class EscenariosOperacionE2ETest : E2eTestBase() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val rule get() = composeTestRule

    // ── Helpers locales (mismo estilo que el resto de la suite) ────────

    private fun openPendingOperation(displayAmount: String) {
        ensureVisible(rule, displayAmount)
        rule.onNode(hasText(displayAmount) and hasClickAction()).performClick()
    }

    /**
     * La pestaña Operaciones restaura su back stack: tras crear la
     * operación el detalle suele quedar abierto. Si en cambio se
     * restauró la lista (botón «Nueva operación» visible), abre el
     * detalle desde la tarjeta.
     */
    private fun ensureOperationDetailOpen(displayAmount: String) {
        rule.waitForIdle()
        if (rule.onAllNodesWithText("Nueva operación")
                .fetchSemanticsNodes().isNotEmpty()
        ) {
            openPendingOperation(displayAmount)
        }
    }

    private fun submitOperationToPending() {
        uiButton(rule, "Enviar a pendiente")
    }

    private fun registerSourceMovementUi(amount: String, currencyRow: String? = null) {
        uiNav(rule, "Movimientos")
        rule.onNode(hasText("Registrar movimiento") and hasClickAction()).performClick()
        if (currencyRow != null) uiRadioNearText(rule, currencyRow)
        uiTextField(rule, 0).performTextInput(amount)
        uiButton(rule, "Registrar")
    }

    private fun associateAndConfirm(displayAmount: String) {
        // El movimiento puede llegar por use case (p. ej. transferencia
        // tardía): esperar a que la lista lo componga antes de buscarlo.
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText(displayAmount).fetchSemanticsNodes().isNotEmpty()
        }
        ensureVisible(rule, displayAmount)
        rule.onNode(hasText(displayAmount) and hasClickAction()).performClick()
        uiButton(rule, "Asociar a operación")
        uiAwait(rule, {
            rule.onAllNodesWithText("Asociar movimiento", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }, "diálogo de asociación")
        rule.onNode(hasText("Pendiente", substring = true) and hasClickAction())
            .performClick()
        uiButton(rule, "Asociar")
        uiAwait(rule, {
            runBlocking { allMovements().any { it.operationId != null } }
        }, "movimiento asociado")
        uiButton(rule, "Confirmar movimiento")
    }

    /** Crea una operación por UI y la deja PENDIENTE. Devuelve la operación. */
    private fun createPendingOperation(
        typeChip: String?,
        displayAmount: String,
        inputAmount: String,
    ): Operation {
        uiNav(rule, "Operaciones")
        rule.onNode(hasText("Nueva operación") and hasClickAction()).performClick()
        if (typeChip != null) {
            ensureVisible(rule, typeChip)
            rule.onNode(hasText(typeChip) and hasClickAction()).performClick()
        }
        uiOption(rule, "USD / BOB")
        uiTextField(rule, 0).performTextInput(inputAmount)
        uiAwait(rule, {
            rule.onAllNodesWithText("Estimación:", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }, "estimación")
        uiButton(rule, "Crear operación")
        uiAwait(rule, { allOperations().isNotEmpty() }, "operación creada")
        val op = allOperations().single()
        openPendingOperation(displayAmount)
        submitOperationToPending()
        uiAwait(rule, {
            operationById(op.id)?.status == OperationStatus.PENDIENTE
        }, "operación pendiente")
        return op
    }

    // ── Escenarios ─────────────────────────────────────────────────────

    @Test
    fun `deposito con canal inhabilitado genera incidencia y no avanza`() {
        mountApp(rule)
        rule.waitUntil(10_000) { vm.themeMode.value == ThemeMode.LIGHT }
        uiLogin(rule, "Administrador local")
        uiAwait(rule, { vm.profile.value != null }, "login admin")

        val op = createPendingOperation(null, "100 USD", "100")
        registerSourceMovementUi("100")
        uiAwait(rule, { allMovements().size == 1 }, "movimiento registrado")

        // Se suspende el par ANTES de confirmar el depósito (P19/ADR-035).
        runBlocking {
            container.catalogUseCases.setPairEnabled(vm.profile.value!!, "pair-usd-bob", false)
        }

        associateAndConfirm("100 USD")
        uiAwait(rule, {
            movementById(allMovements().single().id)?.status == MovementStatus.CONFIRMADO
        }, "movimiento confirmado")

        val after = operationById(op.id)!!
        assertEquals(OperationStatus.PENDIENTE, after.status)
        assertNull(after.appliedRateId)
        uiAwait(rule, {
            allIncidences().any {
                it.entityId == op.id && it.type == IncidenceType.CANAL_NO_DISPONIBLE
            }
        }, "incidencia CANAL_NO_DISPONIBLE")
        // La incidencia vive en el detalle de la operación: navegar y
        // hacer scroll hasta ella antes de capturar.
        uiNav(rule, "Operaciones")
        ensureOperationDetailOpen("100 USD")
        ensureVisible(rule, "Canal no disponible", substring = true)
        capture(rule, "canal-inhabilitado", "admin", 1,
            "Depósito con canal suspendido", "Incidencia CANAL_NO_DISPONIBLE, operación no avanza")
    }

    @Test
    fun `transferencia tardia sin tasa aplicable genera incidencia`() {
        mountApp(rule)
        rule.waitUntil(10_000) { vm.themeMode.value == ThemeMode.LIGHT }
        uiLogin(rule, "Administrador local")
        uiAwait(rule, { vm.profile.value != null }, "login admin")

        val op = createPendingOperation(null, "100 USD", "100")

        // Transferencia tardía: el hecho ocurrió hace 3 días, fuera de la
        // ventana de la tasa vigente sembrada (P20/ADR-035).
        val admin = vm.profile.value!!
        runBlocking {
            container.movementUseCases.registerMovement(
                actor = admin,
                currencyCode = "USD",
                amount = Money("USD", BigDecimal("100")),
                direction = MovementDirection.INGRESO,
                effectiveAt = System.currentTimeMillis() - 3L * 86_400_000,
                institution = "Banco Tardío",
                reference = "REF-TAURD-1",
                accountLabel = null,
                notes = "transferencia tardía",
            )
        }

        uiNav(rule, "Movimientos")
        associateAndConfirm("100 USD")
        uiAwait(rule, {
            movementById(allMovements().single().id)?.status == MovementStatus.CONFIRMADO
        }, "movimiento confirmado")

        val after = operationById(op.id)!!
        assertEquals(OperationStatus.PENDIENTE, after.status)
        assertNull(after.appliedRateId)
        uiAwait(rule, {
            allIncidences().any {
                it.entityId == op.id && it.type == IncidenceType.SIN_TASA_APLICABLE
            }
        }, "incidencia SIN_TASA_APLICABLE")
        uiNav(rule, "Operaciones")
        ensureOperationDetailOpen("100 USD")
        ensureVisible(rule, "Sin tasa aplicable", substring = true)
        capture(rule, "transferencia-tardia", "admin", 1,
            "Depósito sin tasa aplicable", "Incidencia SIN_TASA_APLICABLE, sin tasa inventada")
    }

    @Test
    fun `confirmaciones repetidas no duplican efectos`() {
        mountApp(rule)
        rule.waitUntil(10_000) { vm.themeMode.value == ThemeMode.LIGHT }
        uiLogin(rule, "Administrador local")
        uiAwait(rule, { vm.profile.value != null }, "login admin")

        val op = createPendingOperation(null, "100 USD", "100")
        registerSourceMovementUi("100")
        associateAndConfirm("100 USD")
        val mov = allMovements().single()
        uiAwait(rule, {
            movementById(mov.id)?.status == MovementStatus.CONFIRMADO &&
                operationById(op.id)?.status == OperationStatus.EN_VERIFICACION
        }, "operación en verificación")

        // Reintento de la misma confirmación: la FSM la rechaza y no se
        // duplica ningún efecto (movimiento, incidencia ni avance).
        val admin = vm.profile.value!!
        val retry = runCatching {
            runBlocking {
                container.movementUseCases.setVerification(admin, mov.id, MovementStatus.CONFIRMADO)
            }
        }
        assertTrue("la segunda confirmación debe ser rechazada", retry.isFailure)

        assertEquals(1, allMovements().size)
        assertEquals(OperationStatus.EN_VERIFICACION, operationById(op.id)?.status)
        assertTrue(allIncidences().none { it.entityId == mov.id })

        // Registro repetido con la misma clave de idempotencia devuelve el
        // mismo movimiento en lugar de duplicarlo.
        val idem = runBlocking {
            container.movementUseCases.registerMovement(
                actor = admin,
                currencyCode = "USD",
                amount = Money("USD", BigDecimal("100")),
                direction = MovementDirection.INGRESO,
                effectiveAt = mov.effectiveAt,
                institution = mov.institution,
                reference = mov.reference,
                accountLabel = mov.accountLabel,
                notes = mov.notes,
                idempotencyKey = "e2e-idem-1",
            )
        }
        val idem2 = runBlocking {
            container.movementUseCases.registerMovement(
                actor = admin,
                currencyCode = "USD",
                amount = Money("USD", BigDecimal("100")),
                direction = MovementDirection.INGRESO,
                effectiveAt = mov.effectiveAt,
                institution = mov.institution,
                reference = mov.reference,
                accountLabel = mov.accountLabel,
                notes = mov.notes,
                idempotencyKey = "e2e-idem-1",
            )
        }
        assertEquals(idem.id, idem2.id)
        // La evidencia del reintento es el estado de la operación:
        // sigue EN_VERIFICACION, sin duplicados.
        uiNav(rule, "Operaciones")
        ensureOperationDetailOpen("100 USD")
        ensureVisible(rule, "En verificación", substring = true)
        capture(rule, "confirmaciones-repetidas", "admin", 1,
            "Reintentos idempotentes", "Operación sigue EN_VERIFICACION, sin duplicados")
    }

    @Test
    fun `comprobante sin remitente muestra aviso condicional`() {
        mountApp(rule)
        rule.waitUntil(10_000) { vm.themeMode.value == ThemeMode.LIGHT }
        uiLogin(rule, "Administrador local")
        uiAwait(rule, { vm.profile.value != null }, "login admin")

        // Evidencia de imagen sin nombre de remitente (el OCR no lo trae).
        val admin = vm.profile.value!!
        runBlocking {
            container.evidenceUseCases.registerEvidence(
                actor = admin,
                kind = EvidenceKind.COMPROBANTE_BANCARIO,
                fileName = "sin-remitente.png",
                mimeType = "image/png",
                bytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 9, 9, 9),
            )
        }

        uiNav(rule, "Más")
        ensureVisible(rule, "Evidencias")
        rule.onNode(hasText("Evidencias") and hasClickAction()).performClick()
        ensureVisible(rule, "sin-remitente.png")
        capture(rule, "comprobante-sin-remitente", "admin", 1,
            "Evidencia presentada", "Comprobante recibido, pendiente de revisión")

        uiButton(rule, "Reconocer texto (OCR)")
        // En Robolectric el OCR real no produce texto: el fixture es una
        // imagen inválida (cabecera PNG de 9 bytes) y no hay Play
        // Services. La UI deja el campo editable y vacío tras el fallo
        // recuperable; se escribe el texto "reconocido" para ejercer la
        // regla condicional del remitente.
        uiAwait(rule, {
            rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
        }, "campo OCR editable")
        // Esperar a que el fallo de decodificación se procese: si se
        // escribe antes, el handler lo sobrescribe con "" al fallar.
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("No se pudo decodificar la imagen")
                .fetchSemanticsNodes().isNotEmpty()
        }
        ensureVisible(rule, "Texto OCR", substring = true)
        rule.onAllNodes(hasSetTextAction())[0]
            .performTextInput("TRANSFERENCIA 150 BOB ENTIDAD DEMO")
        // El snackbar de error no debe salir en la captura.
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("No se pudo decodificar la imagen")
                .fetchSemanticsNodes().isEmpty()
        }
        ensureVisible(rule, "no declara remitente", substring = true)
        capture(rule, "comprobante-sin-remitente", "admin", 2,
            "OCR sin remitente", "Aviso condicional de remitente ausente")
        rule.onNode(hasText("no declara remitente", substring = true))
            .assertExists()
    }

    @Test
    fun `liquidacion de venta paga en la moneda del qr del destino`() {
        // Destino de pago USD con QR que declara su moneda (M16).
        val now = System.currentTimeMillis()
        runBlocking {
            container.destinationRepository.upsertDestination(Destination(
                id = "dst-e2e-usd", label = "Banco USD E2E", institution = "Banco Demo USD",
                currencyCode = "USD", channelType = ChannelType.BANK_TRANSFER,
                accountHolder = "TuCambio E2E USD", accountNumber = "USD-000-111",
                walletAddress = null, qrPayload = "USD-QR-E2E-001",
                verificationMethod = VerificationMethod.MANUAL,
                direction = DestinationDirection.PAGO,
                active = true, validFrom = now - 86_400_000, validUntil = null,
                createdBy = "e2e", createdAt = now,
            ))
        }

        mountApp(rule)
        rule.waitUntil(10_000) { vm.themeMode.value == ThemeMode.LIGHT }
        uiLogin(rule, "Administrador local")
        uiAwait(rule, { vm.profile.value != null }, "login admin")

        // VENTA: el cliente entrega BOB (quote) y recibe USD (base).
        val op = createPendingOperation("Venta", "700 BOB", "700")
        assertEquals(CommercialType.VENTA, op.type)
        assertEquals("USD", op.targetCurrencyCode)

        registerSourceMovementUi("700", "BOB — Boliviano")
        uiAwait(rule, { allMovements().size == 1 }, "movimiento BOB registrado")
        associateAndConfirm("700 BOB")
        uiAwait(rule, {
            operationById(op.id)?.status == OperationStatus.EN_VERIFICACION
        }, "operación en verificación")

        uiButton(rule, "Ver operación")
        uiButton(rule, "Aprobar para liquidación")
        uiAwait(rule, {
            operationById(op.id)?.status == OperationStatus.PENDIENTE_LIQUIDACION
        }, "aprobada")
        uiButton(rule, "Confirmar destino de pago")
        ensureVisible(rule, "Banco USD E2E", substring = true)
        capture(rule, "venta-liquidacion", "admin", 1,
            "Selector de destino USD", "Solo destinos USD elegibles para la venta")
        rule.onAllNodesWithText("Banco USD E2E", substring = true)
            .filterToOne(hasClickAction()).performClick()
        uiAwait(rule, {
            operationById(op.id)?.destinationId == "dst-e2e-usd"
        }, "destino USD confirmado")
        uiButton(rule, "Solicitar liquidación")
        ensureVisible(rule, "Banco USD E2E", substring = true)
        rule.onAllNodesWithText("Banco USD E2E", substring = true)
            .filterToOne(hasClickAction()).performClick()
        uiAwait(rule, {
            operationById(op.id)?.status == OperationStatus.EN_LIQUIDACION
        }, "en liquidación")

        // ADR-045: Liquidaciones se alcanza por Más → Gestión.
        uiNav(rule, "Más")
        uiNavAction(rule, "Liquidaciones")
        rule.onAllNodesWithText("Pagar").filterToOne(hasClickAction()).performClick()
        // Diálogo de pago: monto precargado en USD; referencia e institución.
        rule.onAllNodes(hasSetTextAction()).let { fields ->
            fields[1].performTextInput("PAY-USD-E2E-001")
            fields[2].performTextInput("Banco Demo USD")
        }
        uiButton(rule, "Registrar pago")
        uiAwait(rule, {
            runBlocking { container.settlementRepository.payoutsForOperation(op.id).size == 1 }
        }, "payout registrado")

        val payout = runBlocking { container.settlementRepository.payoutsForOperation(op.id).single() }
        assertEquals("USD", payout.amount.currencyCode)

        // Evidencia del pago y verificación del movimiento de destino.
        val destMovement = runBlocking {
            container.movementRepository.movementsForOperation(op.id)
                .single { it.operationRole == MovementOperationRole.DESTINO }
        }
        runBlocking {
            container.evidenceUseCases.registerEvidence(
                actor = vm.profile.value!!,
                kind = EvidenceKind.COMPROBANTE_BANCARIO,
                fileName = "pago-venta-e2e.png", mimeType = "image/png",
                bytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 7, 7, 7),
                movementId = destMovement.id,
            )
        }
        assertEquals("USD", destMovement.currencyCode)

        uiNav(rule, "Movimientos")
        pressBack(rule)
        pressBack(rule)
        ensureVisible(rule, "Egreso", substring = true)
        rule.onNode(hasText("Egreso", substring = true) and hasClickAction()).performClick()
        uiButton(rule, "Confirmar movimiento")
        uiAwait(rule, {
            movementById(destMovement.id)?.status == MovementStatus.CONFIRMADO
        }, "destino confirmado")

        uiButton(rule, "Ver operación")
        uiButton(rule, "Confirmar recepción")
        uiAwait(rule, {
            operationById(op.id)?.status == OperationStatus.FINALIZADA
        }, "operación finalizada")

        val final = operationById(op.id)!!
        assertEquals(OperationStatus.FINALIZADA, final.status)
        assertEquals("USD", final.targetCurrencyCode)
        assertEquals("USD", final.finalTargetAmount?.currencyCode)
        // El snapshot del destino conserva el QR que declara su moneda.
        assertTrue(final.destinationSnapshot?.contains("USD-QR-E2E-001") == true)
        assertTrue(final.destinationSnapshot?.contains("USD") == true)
        capture(rule, "venta-liquidacion", "admin", 2,
            "Venta finalizada en USD", "Pago en la moneda del QR del destino")
    }
}
