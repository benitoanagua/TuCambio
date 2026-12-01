package com.tucambio.app.e2e

import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.semantics.Role as UiRole
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import com.tucambio.app.domain.model.*
import com.tucambio.app.ui.theme.ThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Flujos por rol: el SOCIO recorre su parte del ciclo (opera pero no
 * verifica) y el rol TASAS publica una nueva tasa vigente.
 */
class RolesFlowE2ETest : E2eTestBase() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** Click sobre la tarjeta de perfil aunque quede bajo el fold (Columna con scroll). */
    private fun clickProfile(name: String) {
        composeTestRule.onNode(hasText(name) and hasClickAction())
            .performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun login(profileName: String) {
        clickProfile(profileName)
        composeTestRule.onAllNodesWithText("Entrar")
            .filterToOne(hasClickAction()).performClick()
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

    private fun waitFor(condition: () -> Boolean, what: String) {
        composeTestRule.waitUntil(15_000) { condition() }
        org.junit.Assert.assertTrue("Timeout esperando: $what", condition())
    }

    @Test
    fun `socio crea operacion y declara movimiento sin poder verificar`() {
        mountApp(composeTestRule)
        composeTestRule.waitUntil(10_000) { vm.themeMode.value == ThemeMode.LIGHT }

        // ── Login SOCIO ─────────────────────────────────────────────
        composeTestRule.onNodeWithText("Socio local").assertExists()
        capture(composeTestRule, "socio-operacion", "socio", 1,
            "Selector de perfil", "Solo ve sus capacidades (OPERAR)")
        login("Socio local")
        waitFor({ vm.profile.value?.role == Role.SOCIO }, "login socio")

        // ── Crear y enviar operación propia ─────────────────────────
        waitFor({ composeTestRule.onAllNodesWithText("6.95", substring = true)
            .fetchSemanticsNodes().isNotEmpty() }, "tasas vigentes en home")
        composeTestRule.waitForIdle()
        capture(composeTestRule, "socio-operacion", "socio", 2,
            "Home socio", "Accesos limitados a operar")
        nav("Operaciones")
        composeTestRule.onNode(hasText("Nueva operación") and hasClickAction()).performClick()
        uiOption(composeTestRule, "USD / BOB")
        textField(0).performTextInput("50")
        composeTestRule.waitForIdle()
        button("Crear operación")
        waitFor({ runBlocking {
            container.operationRepository.operations().size == 1
        } }, "operación creada")
        val op = runBlocking { container.operationRepository.operations().single() }
        capture(composeTestRule, "socio-operacion", "socio", 3,
            "Operación en borrador", "El socio crea su operación")

        ensureVisible(composeTestRule, "50 USD")

        composeTestRule.onNode(hasText("50 USD") and hasClickAction()).performClick()
        button("Enviar a pendiente")
        waitFor({ runBlocking {
            container.operationRepository.operation(op.id)?.status == OperationStatus.PENDIENTE
        } }, "operación pendiente")
        capture(composeTestRule, "socio-operacion", "socio", 4,
            "Operación pendiente", "Enviada a verificación del equipo")

        // ── Declarar y asociar el movimiento de origen ──────────────
        nav("Movimientos")
        composeTestRule.onNode(hasText("Registrar movimiento") and hasClickAction()).performClick()
        // Moneda USD e INGRESO ya vienen seleccionados por defecto.
        textField(0).performTextInput("50")
        button("Registrar")
        waitFor({ runBlocking {
            container.movementRepository.movements().size == 1
        } }, "movimiento registrado")
        val movement = runBlocking { container.movementRepository.movements().single() }

        ensureVisible(composeTestRule, "50 USD")

        composeTestRule.onNode(hasText("50 USD") and hasClickAction()).performClick()
        button("Asociar a operación")
        waitFor({ composeTestRule.onAllNodesWithText("Asociar movimiento", substring = true)
            .fetchSemanticsNodes().isNotEmpty() }, "diálogo de asociación")
        composeTestRule.onNode(hasText("Pendiente", substring = true) and hasClickAction())
            .performClick()
        button("Asociar")
        waitFor({ runBlocking {
            container.movementRepository.movement(movement.id)?.operationId == op.id
        } }, "movimiento asociado")

        // El socio no tiene VERIFICAR: la UI no ofrece la acción y el
        // movimiento queda DECLARADO (la verificación es del equipo).
        assertTrue(composeTestRule.onAllNodesWithText("Confirmar movimiento")
            .fetchSemanticsNodes().isEmpty())
        waitFor({ runBlocking {
            container.movementRepository.movement(movement.id)?.status == MovementStatus.DECLARADO &&
                container.operationRepository.operation(op.id)?.status == OperationStatus.PENDIENTE
        } }, "movimiento declarado sin verificar")
        capture(composeTestRule, "socio-operacion", "socio", 5,
            "Movimiento declarado", "Sin VERIFICAR la UI no ofrece confirmar")
    }

    @Test
    fun `tasas publica nueva tasa vigente`() {
        mountApp(composeTestRule)
        composeTestRule.waitUntil(10_000) { vm.themeMode.value == ThemeMode.LIGHT }

        // ── Login TASAS ─────────────────────────────────────────────
        login("Tasas local")
        waitFor({ vm.profile.value?.role == Role.TASAS }, "login tasas")

        // ── Pantalla de tasas ───────────────────────────────────────
        // ADR-045: Tasas se alcanza por Más → Gestión.
        // uiNavAction usa la acción semántica: la tarjeta puede quedar en el borde del fold.
        nav("Más")
        uiNavAction(composeTestRule, "Tasas")
        waitFor({ vm.rates.value.isNotEmpty() }, "tasas cargadas")
        composeTestRule.waitForIdle()
        capture(composeTestRule, "tasas-publicacion", "tasas", 1,
            "Historial de tasas", "Tasa vigente USD→BOB sembrada")

        // ── Publicar nueva tasa ─────────────────────────────────────
        // El botón es el último ítem del LazyColumn: puede quedar bajo el fold.
        composeTestRule.onNode(hasScrollToIndexAction())
            .performScrollToNode(hasText("Publicar nueva tasa"))
        button("Publicar nueva tasa")
        capture(composeTestRule, "tasas-publicacion", "tasas", 2,
            "Formulario de publicación", "Compra y venta del par")
        textField(0).performTextInput("7.10")
        textField(1).performTextInput("7.20")
        button("Publicar")
        waitFor({ runBlocking {
            val all = container.rateRepository.ratesForPair("pair-usd-bob")
            all.size == 2 && all.count { it.validUntil == null } == 1
        } }, "nueva tasa vigente")
        composeTestRule.waitForIdle()
        capture(composeTestRule, "tasas-publicacion", "tasas", 3,
            "Tasa publicada", "La nueva ventana cierra la anterior")

        val rates = runBlocking { container.rateRepository.ratesForPair("pair-usd-bob") }
        assertEquals(2, rates.size)
        assertTrue(rates.count { it.validUntil == null } == 1)
    }
}
