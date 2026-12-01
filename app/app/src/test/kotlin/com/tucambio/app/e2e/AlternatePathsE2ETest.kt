package com.tucambio.app.e2e

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.tucambio.app.domain.model.*
import com.tucambio.app.ui.theme.ThemeMode
import java.math.BigDecimal
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Caminos alternativos críticos del flujo principal:
 * 1. Operación pendiente que expira por vencimiento.
 * 2. Evidencia observada con motivo (ciclo de revisión).
 * 3. Sync offline: los comandos quedan pendientes sin configuración.
 */
class AlternatePathsE2ETest : E2eTestBase() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** Click sobre la tarjeta de perfil aunque quede bajo el fold (Columna con scroll). */
    private fun clickProfile(name: String) {
        composeTestRule.onNode(hasText(name) and hasClickAction())
            .performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun loginAdmin() {
        clickProfile("Administrador local")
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

    private fun waitFor(condition: () -> Boolean, what: String) {
        composeTestRule.waitUntil(15_000) { condition() }
        org.junit.Assert.assertTrue("Timeout esperando: $what", condition())
    }

    /** Crea y envía una operación USD→BOB directamente por casos de uso. */
    private suspend fun seedPendingOperation(amount: String = "80"): Operation {
        val actor = profileFor(Role.ADMIN)
        val pair = container.catalogRepository.pairs().first { it.id == "pair-usd-bob" }
        val op = container.operationUseCases.createOperation(
            actor = actor,
            type = CommercialType.COMPRA,
            pairId = pair.id,
            sourceCurrencyCode = "USD",
            targetCurrencyCode = "BOB",
            requestedAmount = Money.of("USD", BigDecimal(amount)),
        )
        return container.operationUseCases.submit(actor, op.id)
    }

    @Test
    fun `operacion pendiente expira y queda terminal`() {
        // Semilla: operación PENDIENTE con expiresAt ya vencido.
        val submitted = runBlocking { seedPendingOperation() }
        runBlocking {
            val stale = submitted.copy(expiresAt = System.currentTimeMillis() - 1_000)
            container.operationRepository.upsertOperation(stale)
            container.operationUseCases.expireStale()
        }
        val expired = runBlocking {
            container.operationRepository.operation(submitted.id)!!
        }
        assertEquals(OperationStatus.EXPIRADA, expired.status)

        mountApp(composeTestRule)
        composeTestRule.waitUntil(10_000) { vm.themeMode.value == ThemeMode.LIGHT }
        loginAdmin()
        waitFor({ vm.profile.value != null }, "login admin")

        nav("Operaciones")
        waitFor({ runBlocking {
            container.operationRepository.operations().isNotEmpty()
        } }, "operación listada")
        composeTestRule.waitForIdle()
        capture(composeTestRule, "operacion-expirada", "admin", 1,
            "Lista con operación expirada", "Estado EXPIRADA visible")

        ensureVisible(composeTestRule, "80 USD")

        composeTestRule.onNode(hasText("80 USD") and hasClickAction()).performClick()
        composeTestRule.waitForIdle()
        capture(composeTestRule, "operacion-expirada", "admin", 2,
            "Detalle expirada", "Estado terminal sin acciones")
        // EXPIRADA es terminal: no ofrece transiciones.
        assertTrue(composeTestRule.onAllNodesWithText("Enviar a pendiente").fetchSemanticsNodes().isEmpty())
        assertTrue(composeTestRule.onAllNodesWithText("Confirmar recepción").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `evidencia observada requiere motivo y queda registrada`() {
        val op = runBlocking {
            val actor = profileFor(Role.ADMIN)
            val pair = container.catalogRepository.pairs().first { it.id == "pair-usd-bob" }
            container.operationUseCases.createOperation(
                actor = actor,
                type = CommercialType.COMPRA,
                pairId = pair.id,
                sourceCurrencyCode = "USD",
                targetCurrencyCode = "BOB",
                requestedAmount = Money.of("USD", BigDecimal("30")),
            )
        }
        val evidence = runBlocking {
            val actor = profileFor(Role.ADMIN)
            val ev = container.evidenceUseCases.registerEvidence(
                actor = actor,
                kind = EvidenceKind.COMPROBANTE_BANCARIO,
                fileName = "comprobante-e2e.png",
                mimeType = "image/png",
                bytes = byteArrayOf(1, 2, 3, 4, 5),
                operationId = op.id,
            )
            container.evidenceUseCases.review(
                actor = actor, evidenceId = ev.id,
                target = EvidenceReviewStatus.OBSERVADA,
                note = "Monto no coincide con lo declarado",
            )
        }
        assertEquals(EvidenceReviewStatus.OBSERVADA, evidence.reviewStatus)

        mountApp(composeTestRule)
        composeTestRule.waitUntil(10_000) { vm.themeMode.value == ThemeMode.LIGHT }
        loginAdmin()
        waitFor({ vm.profile.value != null }, "login admin")

        nav("Operaciones")
        composeTestRule.waitForIdle()
        ensureVisible(composeTestRule, "30 USD")
        composeTestRule.onNode(hasText("30 USD") and hasClickAction()).performClick()
        waitFor({ vm.evidences.value.any { it.id == evidence.id } },
            "evidencia cargada en detalle")
        composeTestRule.waitForIdle()
        // El estado OBSERVADA puede quedar bajo el fold: hacer scroll
        // hasta él ANTES de capturar para que la evidencia lo muestre.
        ensureVisible(composeTestRule, "Observada")
        capture(composeTestRule, "evidencia-observada", "admin", 1,
            "Detalle con evidencia observada", "ReviewStatus OBSERVADA con motivo")
        assertTrue(composeTestRule.onAllNodesWithText("Observada")
            .fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun `sync offline mantiene comandos pendientes`() {
        // Operación enviada → comandos en outbox; sin gateway configurado
        // el dispatcher no envía nada.
        val op = runBlocking { seedPendingOperation() }
        val report = runBlocking { container.commandSync() }
        assertEquals("sync_not_configured", report.skippedReason)
        val entries = runBlocking { container.outboxRepository.all() }
        assertTrue(entries.isNotEmpty())
        assertTrue(entries.all { it.status == OutboxStatus.PENDING })

        mountApp(composeTestRule)
        composeTestRule.waitUntil(10_000) { vm.themeMode.value == ThemeMode.LIGHT }
        loginAdmin()
        waitFor({ vm.profile.value != null }, "login admin")

        nav("Más")
        // La lista de *Más* es LazyColumn: el ítem puede quedar bajo el fold.
        composeTestRule.onNode(hasScrollToIndexAction())
            .performScrollToNode(hasText("Sincronización"))
        button("Sincronización")
        waitFor({ vm.syncEntriesFlow.value.isNotEmpty() }, "outbox cargado")
        composeTestRule.waitForIdle()
        capture(composeTestRule, "sync-offline", "admin", 1,
            "Estado de sincronización", "Comandos pendientes, sync inactiva")
        composeTestRule.onNodeWithText("Inactiva:", substring = true).assertExists()
        composeTestRule.onNodeWithText("Pendientes", substring = true).assertExists()
    }
}
