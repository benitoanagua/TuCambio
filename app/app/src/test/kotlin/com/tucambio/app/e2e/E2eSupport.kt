package com.tucambio.app.e2e

import android.content.Context
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.printToString
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.lifecycle.viewModelScope
import com.github.takahirom.roborazzi.captureRoboImage
import com.tucambio.app.di.AppContainer
import com.tucambio.app.domain.model.*
import com.tucambio.app.ui.AppViewModel
import com.tucambio.app.ui.TuCambioApp
import com.tucambio.app.ui.theme.ThemeMode
import java.io.File
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Base de la suite E2E de flujos (`com.tucambio.app.e2e`): monta la app
 * real (`TuCambioApp` + `NavGraph`) con un `AppContainer` sobre Room en
 * memoria y una semilla de catálogo determinista. Sin emulador: Robolectric
 * + Compose UI test; las capturas de UX las produce [FlowRecorder] bajo
 * `build/outputs/e2e-screens/` (evidencia, nunca baseline de regresión).
 *
 * `Dispatchers.setMain(Unconfined)` hace que los `viewModelScope` de la app
 * avancen de forma determinista con `waitForIdle`/`waitUntil` del compose
 * test rule; Room y DataStore siguen en sus propios ejecutores reales.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
abstract class E2eTestBase {

    protected lateinit var context: Context
    protected lateinit var container: AppContainer
    protected lateinit var vm: AppViewModel

    /** Destino de pago BOB sembrado para los flujos de liquidación. */
    protected lateinit var payoutDestination: Destination

    @OptIn(ExperimentalCoroutinesApi::class)
    @Before
    fun e2eSetUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        context = androidx.test.core.app.ApplicationProvider.getApplicationContext()
        container = AppContainer(context, ":memory:")
        // El DataStore de selección de perfil persiste entre tests del
        // sandbox: se limpia para que cada test arranque en el selector.
        runBlocking { container.profileRepository.selectProfile(null) }
        vm = AppViewModel(container, context.resources)
        payoutDestination = seedCatalog()
        // profiles() dispara ensureDefaults(): en la app real la siembra
        // ocurre en Application.onCreate, que no aplica a este contenedor.
        runBlocking { container.profileRepository.profiles() }
        // Tema claro por defecto en las capturas (la app arranca en oscuro
        // cuando no hay preferencia guardada).
        vm.setThemeMode(ThemeMode.LIGHT)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @After
    fun e2eTearDown() {
        // Los stateIn(WhileSubscribed) del ViewModel siguen colectando Room
        // ~5 s tras la última suscripción: sin cancelar el scope, el flujo
        // de incidencias explota contra la BD ya cerrada y la excepción se
        // filtra al siguiente test.
        runCatching { vm.viewModelScope.cancel() }
        runCatching { container.database.close() }
        Dispatchers.resetMain()
    }

    /**
     * Catálogo mínimo y determinista: USD/BOB, un par, una tasa vigente y
     * un destino de pago. Timestamps relativos a `now` (la app no admite
     * reloj inyectado; las aserciones no dependen del instante exacto).
     */
    private fun seedCatalog(): Destination {
        val now = System.currentTimeMillis()
        runBlocking {
            container.catalogRepository.upsertCurrency(Currency("USD", "Dólar", "$", 2))
            container.catalogRepository.upsertCurrency(Currency("BOB", "Boliviano", "Bs", 2))
            container.catalogRepository.upsertPair(CurrencyPair.directed("pair-usd-bob", "USD", "BOB"))
            container.catalogRepository.upsertPairConfiguration(PairConfiguration(pairId = "pair-usd-bob"))
            container.rateRepository.publishRate(ExchangeRate(
                id = "rate-e2e-1", pairId = "pair-usd-bob",
                buy = BigDecimal("6.95"), sell = BigDecimal("7.00"),
                validFrom = now - 3_600_000, validUntil = null,
                publishedAt = now, publishedBy = "e2e",
            ))
        }
        val destination = Destination(
            id = "dst-e2e-bob", label = "Banco E2E", institution = "Banco Demo",
            currencyCode = "BOB", channelType = ChannelType.BANK_TRANSFER,
            accountHolder = "TuCambio E2E", accountNumber = "BOB-000-222",
            walletAddress = null, qrPayload = null,
            verificationMethod = VerificationMethod.MANUAL,
            active = true, validFrom = now - 86_400_000, validUntil = null,
            createdBy = "e2e", createdAt = now,
        )
        runBlocking { container.destinationRepository.upsertDestination(destination) }
        return destination
    }

    /** Monta la app completa con el ViewModel del contenedor de test. */
    protected fun mountApp(rule: ComposeContentTestRule) {
        rule.setContent {
            TuCambioApp(container = container, viewModel = vm)
        }
    }

    /** Perfil local por defecto según rol (los 4 semilla tienen PIN 1234; en debug el PIN puede ir vacío). */
    protected suspend fun profileIdFor(role: Role): String =
        container.profileRepository.profiles().first { it.role == role }.id

    protected suspend fun profileFor(role: Role): UserProfile =
        container.profileRepository.profiles().first { it.role == role }

    /**
     * Si el texto no está compuesto (bajo el fold de una LazyColumn),
     * hace scroll en la lista hasta él. Las pantallas principales son
     * LazyColumn y el viewport de Robolectric es pequeño (320×470).
     */
    protected fun ensureVisible(
        rule: ComposeContentTestRule,
        text: String,
        substring: Boolean = false,
    ) {
        // Con substring=true el texto puede formar parte de un texto
        // compuesto (p. ej. "Egreso · Movimiento externo · fecha").
        val placed = rule.onAllNodesWithText(text, substring = substring)
            .fetchSemanticsNodes()
            .any { it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f }
        if (!placed &&
            rule.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().isNotEmpty()
        ) {
            rule.onNode(hasScrollToIndexAction())
                .performScrollToNode(hasText(text, substring = substring))
            // El scroll es animado: sin idle los ítems recién compuestos
            // pueden reportar bounds vacíos y sus clicks caen en una
            // instancia que LazyColumn dispone al terminar el scroll.
            rule.waitForIdle()
        }
    }

    /** Igual que [ensureVisible] pero para campos de texto. */
    protected fun ensureTextFieldVisible(rule: ComposeContentTestRule) {
        if (rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty() &&
            rule.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().isNotEmpty()
        ) {
            rule.onNode(hasScrollToIndexAction())
                .performScrollToNode(hasSetTextAction())
            rule.waitForIdle()
        }
    }

    /**
     * Botón atrás del sistema. La barra inferior restaura el back stack
     * de la pestaña (`saveState`/`restoreState`), así que volver a una
     * pestaña puede reaparecer en una pantalla de detalle apilada; las
     * pruebas usan esto para descender hasta la raíz de la pestaña.
     */
    protected fun pressBack(rule: ComposeContentTestRule) {
        rule.waitForIdle()
        val activity = (rule as? AndroidComposeTestRule<*, *>)?.activity
            ?: error("pressBack requiere AndroidComposeTestRule")
        activity.onBackPressedDispatcher.onBackPressed()
        rule.waitForIdle()
    }

    // ── Helpers de conducción UI compartidos por la suite E2E ─────────
    // Nombres con prefijo `ui` para no colisionar con helpers privados
    // que cada clase de prueba ya define.

    /** Click sobre la tarjeta de perfil aunque quede bajo el fold. */
    protected fun uiClickProfile(rule: ComposeContentTestRule, name: String) {
        rule.onNode(hasText(name) and hasClickAction())
            .performSemanticsAction(SemanticsActions.OnClick)
    }

    protected fun uiLogin(rule: ComposeContentTestRule, profileName: String) {
        uiClickProfile(rule, profileName)
        rule.onAllNodesWithText("Entrar").filterToOne(hasClickAction()).performClick()
    }

    protected fun uiNav(rule: ComposeContentTestRule, label: String) {
        rule.onNode(hasText(label) and hasClickAction()).performClick()
    }

    /**
     * Click por acción semántica (sin inyección de toque): para tarjetas
     * de listas (p. ej. Gestión en *Más*) que pueden quedar en el borde
     * del fold y cuyo centro queda bajo la barra inferior.
     */
    protected fun uiNavAction(rule: ComposeContentTestRule, label: String) {
        rule.onNode(hasText(label) and hasClickAction())
            .performSemanticsAction(SemanticsActions.OnClick)
    }

    protected fun uiButton(rule: ComposeContentTestRule, label: String) {
        ensureVisible(rule, label)
        rule.onAllNodesWithText(label)
            .filterToOne(hasClickAction()).performClick()
    }

    protected fun uiTextField(rule: ComposeContentTestRule, index: Int): androidx.compose.ui.test.SemanticsNodeInteraction {
        ensureTextFieldVisible(rule)
        return rule.onAllNodes(hasSetTextAction())[index]
    }

    /**
     * Opción de selección exclusiva (ADR-046: `TcSelectableTile` fusiona
     * texto, rol RadioButton y click en un solo nodo semántico).
     */
    protected fun uiOption(rule: ComposeContentTestRule, text: String) {
        ensureVisible(rule, text)
        rule.onNode(
            hasText(text) and
                SemanticsMatcher.expectValue(
                    SemanticsProperties.Role,
                    androidx.compose.ui.semantics.Role.RadioButton,
                )
        ).performClick()
    }

    /**
     * RadioButton cuya posición vertical está más cerca del texto dado.
     * Necesario cuando varios RadioButton comparten ancestro semántico y
     * `hasAnySibling` no los distingue (p. ej. la lista de monedas).
     */
    protected fun uiRadioNearText(rule: ComposeContentTestRule, text: String) {
        val textCenterY = rule.onAllNodesWithText(text, substring = true)
            .fetchSemanticsNodes().first().boundsInRoot.center.y
        val matcher = SemanticsMatcher.expectValue(
            SemanticsProperties.Role,
            androidx.compose.ui.semantics.Role.RadioButton,
        ) and hasClickAction()
        val radios = rule.onAllNodes(matcher).fetchSemanticsNodes()
        val idx = radios.indices.minByOrNull {
            kotlin.math.abs(radios[it].boundsInRoot.center.y - textCenterY)
        } ?: error("Sin RadioButton cerca de '$text'")
        rule.onAllNodes(matcher)[idx].performClick()
    }

    protected fun uiAwait(rule: ComposeContentTestRule, condition: () -> Boolean, what: String) {
        rule.waitUntil(15_000) { condition() }
        org.junit.Assert.assertTrue("Timeout esperando: $what", condition())
    }

    protected fun allOperations() = runBlocking { container.operationRepository.operations() }
    protected fun operationById(id: String) = runBlocking { container.operationRepository.operation(id) }
    protected fun allMovements() = runBlocking { container.movementRepository.movements() }
    protected fun movementById(id: String) = runBlocking { container.movementRepository.movement(id) }
    protected fun allIncidences() = runBlocking { container.incidenceRepository.incidences() }

    /** Captura la raíz de la UI en el paso actual del flujo. */
    protected fun capture(
        rule: ComposeContentTestRule,
        flow: String,
        role: String,
        step: Int,
        title: String,
        assertion: String,
        dark: Boolean = false,
    ) {
        FlowRecorder(rule, flow, role).capture(title, assertion, dark, explicitStep = step)
    }
}

/**
 * Grabador de capturas de flujo: una imagen por paso bajo
 * `build/outputs/e2e-screens/<flujo>/<rol>/NN-<titulo>.png` más un sidecar
 * `.json` con metadatos para la galería (`e2eGallery`). Las imágenes son
 * evidencia de UX generada en cada ejecución; no se comparan ni se
 * versionan (ver ADR de estrategia E2E).
 */
class FlowRecorder(
    private val rule: ComposeContentTestRule,
    private val flow: String,
    private val role: String,
) {
    private val baseDir = File("build/outputs/e2e-screens")
    private var step = 0

    fun capture(
        title: String,
        assertion: String,
        dark: Boolean = false,
        explicitStep: Int? = null,
    ) {
        step = explicitStep ?: (step + 1)
        val slug = title.lowercase()
            .replace(Regex("[^a-z0-9áéíóúñ]+"), "-")
            .trim('-')
            .take(40)
        val dir = File(baseDir, "$flow/$role").apply { mkdirs() }

        rule.waitForIdle()
        // Puede haber más de un root de semántica: los AlertDialog viven en
        // una ventana propia. Se captura la ventana principal (mayor área)
        // y cada diálogo adicional como imagen extra del mismo paso.
        val interactions = rule.onAllNodes(isRoot())
        val count = interactions.fetchSemanticsNodes().size
        val order = (0 until count).sortedByDescending { i ->
            val b = interactions[i].fetchSemanticsNode().boundsInRoot
            b.width * b.height
        }
        val files = mutableListOf<String>()
        // Volcado semántico junto a cada captura: el árbol de semántica
        // (no fusionado) permite verificar con `rg` qué texto/estado
        // muestra realmente la pantalla, sin depender de visión ni OCR.
        val unmerged = rule.onAllNodes(isRoot(), useUnmergedTree = true)
        val unmergedCount = unmerged.fetchSemanticsNodes().size
        val unmergedOrder = (0 until unmergedCount).sortedByDescending { i ->
            val b = unmerged[i].fetchSemanticsNode().boundsInRoot
            b.width * b.height
        }
        order.forEachIndexed { rank, idx ->
            val base = if (rank == 0) "%02d-%s%s".format(step, slug, if (dark) "-dark" else "")
                else "%02d-%s%s-r%d".format(step, slug, if (dark) "-dark" else "", rank + 1)
            val png = File(dir, "$base.png")
            interactions[idx].captureRoboImage(png)
            files += "$base.png"
            // El orden de las raíces no fusionadas puede diferir del de
            // las fusionadas; se vuelca la raíz de mayor área primero.
            unmergedOrder.getOrNull(rank)?.let { uidx ->
                File(dir, "$base.txt").writeText(unmerged[uidx].printToString())
            }
        }

        File(dir, "%02d-%s%s.json".format(step, slug, if (dark) "-dark" else "")).writeText(
            """{"flow":"$flow","role":"$role","step":$step,"title":"${esc(title)}",""" +
                """"assertion":"${esc(assertion)}","theme":"${if (dark) "dark" else "light"}",""" +
                """"files":${files.joinToString(",", "[", "]") { "\"$it\"" }}}""",
        )
    }

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
}
