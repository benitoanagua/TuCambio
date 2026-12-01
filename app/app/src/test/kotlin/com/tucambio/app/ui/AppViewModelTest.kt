package com.tucambio.app.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tucambio.app.di.AppContainer
import com.tucambio.app.domain.model.*
import com.tucambio.app.ui.theme.ThemeMode
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

/**
 * ViewModel único de la app sobre el contenedor de dependencias real con
 * Room en archivo (sandbox Robolectric) y DataStore locales. Sin red:
 * `BuildConfig.SUPABASE_*` está vacío en tests, así que el gateway remoto
 * queda deshabilitado y todo el flujo es offline.
 *
 * Room y DataStore ejecutan sus suspensiones en ejecutores reales, por lo
 * que [settle] alterna el avance del scheduler de test con esperas cortas
 * de tiempo real; no se usan delays virtuales ni esperas fijas largas.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppViewModelTest {

    private lateinit var context: Context
    private lateinit var container: AppContainer
    private val dispatcher = StandardTestDispatcher()

    private companion object {
        const val TEST_DB = "tucambio-viewmodel-test.db"
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        context = ApplicationProvider.getApplicationContext()
        // Aísla cada test con una base propia: "tucambio.db" la usa la
        // Application (que siembra datos demo en debug) y los DataStore son
        // singletons por proceso, por eso nunca se asume su estado inicial.
        context.deleteDatabase(TEST_DB)
        container = AppContainer(context, TEST_DB)
        // El DataStore de selección es singleton por proceso: reset explícito
        // frente a tests previos (de esta clase u otras del mismo sandbox).
        kotlinx.coroutines.runBlocking {
            container.profileRepository.selectProfile(null)
        }
    }

    @After
    fun tearDown() {
        container.database.close()
        Dispatchers.resetMain()
    }

    private fun viewModel() = AppViewModel(container, context.resources)

    /**
     * Avanza el scheduler de test y cede tiempo real para que los
     * ejecutores de Room/DataStore completen y reanuden las corrutinas.
     */
    private fun TestScope.settle() {
        repeat(30) {
            advanceUntilIdle()
            Thread.sleep(15)
        }
        advanceUntilIdle()
    }

    private suspend fun seedCatalog() {
        val now = System.currentTimeMillis()
        container.catalogRepository.upsertCurrency(Currency("USD", "Dólar", "$", 2))
        container.catalogRepository.upsertCurrency(Currency("BOB", "Boliviano", "Bs", 2))
        container.catalogRepository.upsertPair(CurrencyPair.directed("pair-usd-bob", "USD", "BOB"))
        container.catalogRepository.upsertPairConfiguration(PairConfiguration(pairId = "pair-usd-bob"))
        container.rateRepository.publishRate(ExchangeRate(
            id = "rate-1", pairId = "pair-usd-bob",
            buy = BigDecimal("6.95"), sell = BigDecimal("7.00"),
            validFrom = now - 3_600_000, validUntil = null,
            publishedAt = now, publishedBy = "test",
        ))
    }

    @Test
    fun `initial state has no profile and is not busy`() = runTest(dispatcher) {
        val vm = viewModel()
        settle()
        assertNull(vm.profile.value)
        assertFalse(vm.busy.value)
        assertTrue(vm.rates.value.isEmpty())
    }

    @Test
    fun `selectProfile without pin selects active profile in debug builds`() = runTest(dispatcher) {
        val vm = viewModel()
        settle() // init: profiles() siembra los 4 perfiles semilla
        val profile = container.profileRepository.profiles().first { it.role == Role.ADMIN }
        vm.selectProfile(profile)
        settle()
        assertEquals(profile.id, vm.profile.value?.id)
        assertEquals(profile.id, container.profileRepository.selectedProfileId())
    }

    @Test
    fun `selectProfile with correct pin authenticates`() = runTest(dispatcher) {
        val vm = viewModel()
        settle()
        val profile = container.profileRepository.profiles().first { it.role == Role.SOCIO }
        vm.selectProfile(profile, "1234")
        settle()
        assertEquals(profile.id, vm.profile.value?.id)
    }

    @Test
    fun `selectProfile with wrong pin emits message and keeps profile null`() = runTest(dispatcher) {
        val vm = viewModel()
        settle()
        val messages = mutableListOf<String>()
        val collector = launch { vm.message.collect { messages.add(it) } }
        val profile = container.profileRepository.profiles().first { it.role == Role.OPERACIONES }
        vm.selectProfile(profile, "0000")
        settle()
        collector.cancel()
        assertNull(vm.profile.value)
        assertTrue(messages.any { it.contains("PIN") })
    }

    @Test
    fun `logout clears selected profile`() = runTest(dispatcher) {
        val vm = viewModel()
        settle()
        val profile = container.profileRepository.profiles().first()
        vm.selectProfile(profile)
        settle()
        assertNotNull(vm.profile.value)
        vm.logout()
        settle()
        assertNull(vm.profile.value)
        assertNull(container.profileRepository.selectedProfileId())
    }

    @Test
    fun `run reports failure through message and resets busy`() = runTest(dispatcher) {
        val vm = viewModel()
        settle()
        val messages = mutableListOf<String>()
        val collector = launch { vm.message.collect { messages.add(it) } }
        vm.run { throw IllegalStateException("fallo simulado") }
        settle()
        collector.cancel()
        assertFalse(vm.busy.value)
        assertTrue(messages.any { it.contains("fallo simulado") })
    }

    @Test
    fun `run completes successfully without message`() = runTest(dispatcher) {
        val vm = viewModel()
        settle()
        val messages = mutableListOf<String>()
        val collector = launch { vm.message.collect { messages.add(it) } }
        var executed = false
        vm.run { executed = true }
        settle()
        collector.cancel()
        assertTrue(executed)
        assertFalse(vm.busy.value)
        assertTrue(messages.isEmpty())
    }

    @Test
    fun `loadRates populates rates state`() = runTest(dispatcher) {
        seedCatalog()
        val vm = viewModel()
        settle()
        vm.loadRates("pair-usd-bob")
        settle()
        assertEquals(1, vm.rates.value.size)
        assertEquals(0, BigDecimal("6.95").compareTo(vm.rates.value.first().buy))
    }

    @Test
    fun `rateSummaryForCurrency returns formatted summary for enabled pair`() = runTest(dispatcher) {
        seedCatalog()
        val vm = viewModel()
        val summary = vm.rateSummaryForCurrency("USD")
        assertNotNull("summary nula para USD", summary)
        assertTrue("summary inesperada: $summary", summary!!.contains("USD/BOB"))
        assertTrue(summary.contains("6.95"))
        assertTrue(summary.contains("7.00"))
    }

    @Test
    fun `rateSummaryForCurrency returns null without rate`() = runTest(dispatcher) {
        val vm = viewModel()
        assertNull(vm.rateSummaryForCurrency("USD"))
    }

    @Test
    fun `currencies state flow emits seeded catalog`() = runTest(dispatcher) {
        seedCatalog()
        val vm = viewModel()
        // stateIn(WhileSubscribed) solo emite tras suscriptor: drop(1) salta
        // el valor inicial y espera la emisión real del repositorio.
        val emission = async(start = CoroutineStart.UNDISPATCHED) {
            vm.currencies.drop(1).first()
        }
        settle()
        val currencies = emission.await()
        assertTrue(currencies.any { it.code == "USD" })
        assertTrue(currencies.any { it.code == "BOB" })
    }

    @Test
    fun `setThemeMode persists preference`() = runTest(dispatcher) {
        val vm = viewModel()
        settle()
        vm.setThemeMode(ThemeMode.LIGHT)
        settle()
        assertEquals(ThemeMode.LIGHT, vm.themeMode.value)
        assertEquals(ThemeMode.LIGHT.name,
            container.themePreferenceStore.observe().first())
        vm.setThemeMode(ThemeMode.SYSTEM)
        settle()
        assertEquals(ThemeMode.SYSTEM, vm.themeMode.value)
    }
}
