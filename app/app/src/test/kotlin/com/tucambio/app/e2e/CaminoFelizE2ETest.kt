package com.tucambio.app.e2e

import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.semantics.Role as UiRole
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.filterToOne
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
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Camino feliz completo del flujo principal con rol ADMIN (tiene todas
 * las capacidades): selección de perfil → operación → movimiento de
 * origen → verificación → tasa → liquidación → pago → recepción → caja.
 *
 * La UI se conduce con Compose UI test; el estado se verifica en Room
 * (estado final de la operación, movimientos, payout y outbox). Las
 * capturas de cada paso las graba [FlowRecorder] como evidencia de UX.
 */
class CaminoFelizE2ETest : E2eTestBase() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** Click sobre la tarjeta de perfil aunque quede bajo el fold (Columna con scroll). */
    private fun clickProfile(name: String) {
        composeTestRule.onNode(hasText(name) and hasClickAction())
            .performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun nav(label: String) {
        composeTestRule.onNode(hasText(label) and hasClickAction()).performClick()
    }

    private fun button(label: String) {
        ensureVisible(composeTestRule, label)
        composeTestRule.onAllNodesWithText(label)
            .filterToOne(hasClickAction()).performClick()
    }

    private fun textField(index: Int): androidx.compose.ui.test.SemanticsNodeInteraction {
        ensureTextFieldVisible(composeTestRule)
        return composeTestRule.onAllNodes(hasSetTextAction())[index]
    }

    /** Tile seleccionable cuyo texto está fusionado con el rol RadioButton (ADR-046). */
    private fun option(text: String) {
        uiOption(composeTestRule, text)
    }

    private fun waitFor(condition: () -> Boolean, what: String) {
        composeTestRule.waitUntil(15_000) { condition() }
        assertTrue("Timeout esperando: $what", condition())
    }

    private fun operations() = runBlocking {
        container.operationRepository.operations()
    }

    private fun operation(id: String) = runBlocking {
        container.operationRepository.operation(id)
    }

    private fun movements() = runBlocking {
        container.movementRepository.movements()
    }

    @Test
    fun `ciclo completo de operacion de compra usd bob`() {
        mountApp(composeTestRule)
        composeTestRule.waitUntil(10_000) { vm.themeMode.value == ThemeMode.LIGHT }

        // ── 1. Selección de perfil ──────────────────────────────────
        composeTestRule.onNodeWithText("Administrador local").assertExists()
        capture(composeTestRule, "ciclo-operacion", "admin", 1,
            "Selector de perfil", "Los 4 perfiles semilla están activos")
        clickProfile("Administrador local")
        capture(composeTestRule, "ciclo-operacion", "admin", 2,
            "PIN local", "En debug el PIN puede quedar vacío")
        button("Entrar")
        waitFor({ vm.profile.value != null }, "perfil seleccionado")

        // ── 2. Home del administrador ───────────────────────────────
        waitFor({ composeTestRule.onAllNodesWithText("Pendientes", substring = true)
            .fetchSemanticsNodes().isNotEmpty() }, "home administrador compuesto")
        composeTestRule.waitForIdle()
        capture(composeTestRule, "ciclo-operacion", "admin", 3,
            "Home administrador", "Métricas y accesos por capacidad")
        vm.setThemeMode(ThemeMode.DARK)
        composeTestRule.waitUntil(5_000) { vm.themeMode.value == ThemeMode.DARK }
        composeTestRule.waitForIdle()
        capture(composeTestRule, "ciclo-operacion", "admin", 3,
            "Home administrador", "Variante oscura del paso clave", dark = true)
        vm.setThemeMode(ThemeMode.LIGHT)
        composeTestRule.waitUntil(5_000) { vm.themeMode.value == ThemeMode.LIGHT }

        // ── ADR-045: la barra inferior tiene máximo 5 destinos; cada
        // icono proviene de TcIcons (verificado en BottomNavIconsTest).
        val bottomLabels = setOf("Inicio", "Operaciones", "Movimientos", "Caja", "Más")
        val bottomTabs = composeTestRule.onAllNodes(
            SemanticsMatcher.expectValue(SemanticsProperties.Role, UiRole.Tab)
        ).fetchSemanticsNodes().count { node ->
            node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                .any { it in bottomLabels }
        }
        assertTrue("La barra inferior no puede superar 5 destinos (ADR-045)", bottomTabs <= 5)
        assertEquals("El admin ve los 5 destinos de la barra", 5, bottomTabs)

        // ── 3. Crear operación (compra USD→BOB por 100) ──────────────
        nav("Operaciones")
        capture(composeTestRule, "ciclo-operacion", "admin", 4,
            "Lista de operaciones vacía", "Estado vacío sin operaciones")
        composeTestRule.onNode(hasText("Nueva operación") and hasClickAction()).performClick()
        capture(composeTestRule, "ciclo-operacion", "admin", 5,
            "Formulario de operación", "Tipo, par y monto")

        option("USD / BOB")
        textField(0).performTextInput("100")
        composeTestRule.waitUntil(10_000) {
            composeTestRule.onAllNodesWithText("Estimación:", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        capture(composeTestRule, "ciclo-operacion", "admin", 6,
            "Estimación calculada", "Estimación visible antes de crear")

        button("Crear operación")
        waitFor({ operations().size == 1 }, "operación creada")
        val op = operations().single()
        assertEquals(OperationStatus.BORRADOR, op.status)
        capture(composeTestRule, "ciclo-operacion", "admin", 7,
            "Operación en borrador", "La operación queda en BORRADOR")

        // ── 4. Enviar a pendiente ───────────────────────────────────
        ensureVisible(composeTestRule, "100 USD")
        composeTestRule.onNode(hasText("100 USD") and hasClickAction()).performClick()
        button("Enviar a pendiente")
        waitFor({ operation(op.id)?.status == OperationStatus.PENDIENTE },
            "operación pendiente")
        capture(composeTestRule, "ciclo-operacion", "admin", 8,
            "Operación pendiente", "Esperando movimiento de origen")

        // ── 5. Registrar movimiento de origen y verificarlo ──────────
        nav("Movimientos")
        capture(composeTestRule, "ciclo-operacion", "admin", 9,
            "Movimientos vacíos", "Sin movimientos todavía")
        composeTestRule.onNode(hasText("Registrar movimiento") and hasClickAction()).performClick()
        capture(composeTestRule, "ciclo-operacion", "admin", 10,
            "Formulario de movimiento", "Moneda, monto, dirección y datos")

        // Moneda USD e INGRESO ya vienen seleccionados por defecto.
        textField(0).performTextInput("100")
        button("Registrar")
        waitFor({ movements().size == 1 }, "movimiento registrado")
        val sourceMovement = movements().single()
        capture(composeTestRule, "ciclo-operacion", "admin", 11,
            "Movimiento declarado", "Movimiento USD INGRESO sin asociar")

        ensureVisible(composeTestRule, "100 USD")

        composeTestRule.onNode(hasText("100 USD") and hasClickAction()).performClick()
        button("Asociar a operación")
        waitFor({ composeTestRule.onAllNodesWithText("Asociar movimiento", substring = true)
            .fetchSemanticsNodes().isNotEmpty() }, "diálogo de asociación")
        capture(composeTestRule, "ciclo-operacion", "admin", 12,
            "Asociar a operación", "Candidatas ORIGEN en USD")
        composeTestRule.onNode(hasText("Pendiente", substring = true) and hasClickAction())
            .performClick()
        button("Asociar")
        waitFor({ runBlocking {
            container.movementRepository.movement(sourceMovement.id)?.operationId == op.id
        } }, "movimiento asociado")
        button("Confirmar movimiento")
        waitFor({ runBlocking {
            container.movementRepository.movement(sourceMovement.id)?.status == MovementStatus.CONFIRMADO
        } }, "movimiento confirmado")
        waitFor({ operation(op.id)?.status == OperationStatus.EN_VERIFICACION },
            "operación en verificación")
        capture(composeTestRule, "ciclo-operacion", "admin", 13,
            "Movimiento confirmado", "El origen confirmado mueve la operación a verificación")

        // ── 6. Verificación → aprobación para liquidación ───────────
        button("Ver operación")
        waitFor({ operation(op.id)?.status == OperationStatus.EN_VERIFICACION },
            "detalle EN_VERIFICACION")
        capture(composeTestRule, "ciclo-operacion", "admin", 14,
            "Operación en verificación", "Acciones de revisión visibles")
        button("Aprobar para liquidación")
        waitFor({ operation(op.id)?.status == OperationStatus.PENDIENTE_LIQUIDACION },
            "aprobada para liquidación")

        // ── 7. Destino de pago y solicitud de liquidación ───────────
        button("Confirmar destino de pago")
        capture(composeTestRule, "ciclo-operacion", "admin", 15,
            "Selector de destino", "Destino BOB disponible")
        composeTestRule.onAllNodesWithText("Banco E2E", substring = true)
            .filterToOne(hasClickAction()).performClick()
        waitFor({ operation(op.id)?.destinationId == payoutDestination.id },
            "destino confirmado")
        button("Solicitar liquidación")
        composeTestRule.onAllNodesWithText("Banco E2E", substring = true)
            .filterToOne(hasClickAction()).performClick()
        waitFor({ operation(op.id)?.status == OperationStatus.EN_LIQUIDACION },
            "en liquidación")
        capture(composeTestRule, "ciclo-operacion", "admin", 16,
            "Operación en liquidación", "Destino congelado en snapshot")

        // ── 8. Pago de destino ──────────────────────────────────────
        // ADR-045: Liquidaciones ya no está en la barra; se entra por Más → Gestión.
        // uiNavAction usa la acción semántica: la tarjeta puede quedar en el borde del fold.
        nav("Más")
        uiNavAction(composeTestRule, "Liquidaciones")
        capture(composeTestRule, "ciclo-operacion", "admin", 17,
            "Liquidaciones", "Operación elegible para pago")
        composeTestRule.onAllNodesWithText("Pagar")
            .filterToOne(hasClickAction()).performClick()
        capture(composeTestRule, "ciclo-operacion", "admin", 18,
            "Registrar pago", "Importe igual al monto final")
        // Diálogo de pago: monto ya precargado; completar referencia e institución.
        composeTestRule.onAllNodes(hasSetTextAction()).let { fields ->
            fields[1].performTextInput("PAY-E2E-001")
            fields[2].performTextInput("Banco Demo")
        }
        button("Registrar pago")
        waitFor({ runBlocking {
            container.settlementRepository.payoutsForOperation(op.id).size == 1
        } }, "payout registrado")

        // ── 9. Verificar destino + evidencia + recepción ────────────
        val destMovement = runBlocking {
            container.movementRepository.movementsForOperation(op.id)
                .single { it.operationRole == MovementOperationRole.DESTINO }
        }
        // Evidencia del pago (el picker de archivos no es conducible en
        // Robolectric; el caso de uso es el mismo que usa la UI).
        runBlocking {
            container.evidenceUseCases.registerEvidence(
                actor = vm.profile.value!!,
                kind = EvidenceKind.COMPROBANTE_BANCARIO,
                fileName = "pago-e2e.png", mimeType = "image/png",
                bytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3),
                movementId = destMovement.id,
            )
        }

        nav("Movimientos")
        // La pestaña restaura su back stack: detalle de operación y de
        // movimiento quedaron apilados; dos «atrás» llegan a la lista.
        pressBack(composeTestRule)
        pressBack(composeTestRule)
        ensureVisible(composeTestRule, "Egreso", substring = true)
        composeTestRule.onNode(hasText("Egreso", substring = true) and hasClickAction())
            .performClick()
        waitFor({ vm.movements.value.any { it.id == destMovement.id } },
            "detalle destino")
        // La evidencia del pago es el movimiento de destino en DECLARADO:
        // se muestra en su detalle antes de capturar (paso 19).
        ensureVisible(composeTestRule, "Declarado")
        capture(composeTestRule, "ciclo-operacion", "admin", 19,
            "Pago registrado", "Movimiento de destino creado DECLARADO")
        button("Confirmar movimiento")
        waitFor({ runBlocking {
            container.movementRepository.movement(destMovement.id)?.status == MovementStatus.CONFIRMADO
        } }, "destino confirmado")

        button("Ver operación")
        waitFor({ operation(op.id)?.status == OperationStatus.EN_LIQUIDACION },
            "detalle para recepción")
        capture(composeTestRule, "ciclo-operacion", "admin", 20,
            "Listo para confirmar recepción", "Pago y destino verificados")
        button("Confirmar recepción")
        waitFor({ operation(op.id)?.status == OperationStatus.FINALIZADA },
            "operación finalizada")
        capture(composeTestRule, "ciclo-operacion", "admin", 21,
            "Operación finalizada", "Ciclo completo USD→BOB cerrado")

        // ── 10. Caja ────────────────────────────────────────────────
        nav("Caja")
        composeTestRule.waitForIdle()
        capture(composeTestRule, "ciclo-operacion", "admin", 22,
            "Caja", "Saldos por moneda tras el ciclo")
        val finalOp = operation(op.id)!!
        assertEquals(OperationStatus.FINALIZADA, finalOp.status)
        assertNotNull(finalOp.destinationConfirmedAt)
    }
}
