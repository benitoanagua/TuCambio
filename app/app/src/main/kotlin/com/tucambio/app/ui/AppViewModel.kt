package com.tucambio.app.ui

import android.content.res.Resources
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tucambio.app.R
import com.tucambio.app.TuCambioApplication
import com.tucambio.app.di.AppContainer
import com.tucambio.app.domain.model.*
import com.tucambio.app.ui.theme.ThemeMode
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

/** ViewModel único de la app local: expone flujos y acciones de los casos de uso. */
class AppViewModel(val container: AppContainer, private val res: Resources) : ViewModel() {

    private val _profile = MutableStateFlow<UserProfile?>(null)
    val profile: StateFlow<UserProfile?> = _profile

    private val _message = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val message: SharedFlow<String> = _message

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    private val _rates = MutableStateFlow<List<ExchangeRate>>(emptyList())
    val rates: StateFlow<List<ExchangeRate>> = _rates

    private val _evidenceFile = MutableStateFlow<ByteArray?>(null)
    val evidenceFile: StateFlow<ByteArray?> = _evidenceFile

    private val _sharedImage = MutableStateFlow<SharedImage?>(null)
    val sharedImage: StateFlow<SharedImage?> = _sharedImage

    init {
        viewModelScope.launch {
            container.profileRepository.selectedProfileId().let { id ->
                _profile.value = container.profileRepository.profiles()
                    .firstOrNull { it.id == id && it.active }
            }
        }
    }

    /**
     * Selección de perfil con autenticación local por PIN.
     * En builds debug se permite seleccionar sin PIN (herramienta de
     * desarrollo); en release el PIN es obligatorio y debe coincidir.
     */
    fun selectProfile(profile: UserProfile, pin: String? = null) {
        viewModelScope.launch {
            val ok = if (com.tucambio.app.BuildConfig.DEBUG && pin.isNullOrBlank()) {
                true
            } else {
                container.authPort.authenticateOffline(profile.id, pin)
            }
            if (ok) {
                container.profileRepository.selectProfile(profile.id)
                _profile.value = container.profileRepository.profile(profile.id)
                    ?.takeIf { it.active } ?: profile
            } else {
                _message.tryEmit(res.getString(R.string.pin_incorrecto_o_inactivo))
            }
        }
    }

    fun linkRemoteAccount(email: String, password: String, onLinked: (String) -> Unit) {
        val localProfile = _profile.value ?: return
        viewModelScope.launch {
            try {
                val remote = container.authPort.signInRemote(email, password)
                container.authPort.linkRemoteIdentity(localProfile.id, remote.userId)
                _profile.value = container.profileRepository.profile(localProfile.id)
                    ?: localProfile
                onLinked(remote.userId)
                _message.tryEmit(res.getString(R.string.cuenta_supabase_vinculada))
            } catch (e: Exception) {
                container.crashReporter.record(e, "auth.remote-link")
                _message.tryEmit(e.message ?: res.getString(R.string.no_se_pudo_vincular_cuenta_remota))
            }
        }
    }

    /**
     * ADR-041: cambio de contraseña obligatorio tras vincular la cuenta
     * Supabase (credencial inicial). Al éxito limpia la bandera del perfil.
     */
    fun changeRemotePassword(newPassword: String, confirm: String, onDone: () -> Unit) {
        val p = _profile.value ?: return
        viewModelScope.launch {
            try {
                require(newPassword == confirm) { res.getString(R.string.las_contrasenas_no_coinciden) }
                container.authPort.changeRemotePassword(newPassword)
                container.profileRepository.upsertProfile(
                    p.copy(passwordChangeRequired = false))
                _profile.value = container.profileRepository.profile(p.id) ?: p
                onDone()
                _message.tryEmit(res.getString(R.string.contrasena_actualizada))
            } catch (e: Exception) {
                container.crashReporter.record(e, "auth.change-password")
                _message.tryEmit(e.message ?: res.getString(R.string.no_se_pudo_cambiar_contrasena))
            }
        }
    }

    suspend fun remoteIdentityForCurrentProfile(): String? =
        _profile.value?.let { container.authPort.remoteIdentityFor(it.id) }

    fun logout() {
        viewModelScope.launch {
            container.profileRepository.selectProfile(null)
            _profile.value = null
        }
    }

    /** Ejecuta una acción reportando errores por [message]. */
    fun run(block: suspend AppViewModel.() -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            try {
                this@AppViewModel.block()
            } catch (e: Exception) {
                container.crashReporter.record(e, "ui")
                _message.tryEmit(e.message ?: res.getString(R.string.error_inesperado))
            } finally {
                _busy.value = false
            }
        }
    }

    fun notify(text: String) { _message.tryEmit(text) }

    // ── Flujos ─────────────────────────────────────────────────────────
    val currencies = container.catalogRepository.observeCurrencies()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val pairs = container.catalogRepository.observePairs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val pairConfigs = container.catalogRepository.observePairConfigurations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val settings = container.catalogRepository.observeSettings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())
    val operations = container.operationRepository.observeOperations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val movements = container.movementRepository.observeMovements()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val evidences = container.evidenceRepository.observeEvidences()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val destinations = container.destinationRepository.observeDestinations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val incidences = container.incidenceRepository.observeIncidences()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val batches = container.settlementRepository.observeBatches()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val notificationsFlow = container.notificationRepository.observeNotifications()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val closings = container.cajaRepository.observeClosings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val unassociatedMovementsFlow = container.movementRepository.observeUnassociatedMovements()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun loadRates(pairId: String) {
        viewModelScope.launch {
            _rates.value = container.rateRepository.ratesForPair(pairId)
        }
    }

    fun loadEvidenceFile(evidence: Evidence) {
        viewModelScope.launch {
            _evidenceFile.value = runCatching {
                container.evidenceFileStore.read(evidence.storagePath)
            }.getOrNull()
        }
    }

    /** Imagen recibida por ACTION_SEND pendiente de registrar como evidencia. */
    fun offerSharedImage(image: SharedImage) { _sharedImage.value = image }
    fun clearSharedImage() { _sharedImage.value = null }

    suspend fun balances() = container.movementRepository.balancesByCurrency()
    suspend fun unassociatedMovements() = container.movementRepository.unassociatedMovements()
    suspend fun payouts() = container.settlementRepository.payouts()
    suspend fun eventsFor(type: String, id: String) = container.auditRepository.eventsFor(type, id)
    suspend fun movementsForOperation(id: String) = container.movementRepository.movementsForOperation(id)
    suspend fun evidencesForOperation(id: String) = container.evidenceRepository.evidencesForOperation(id)
    suspend fun evidencesForMovement(id: String) = container.evidenceRepository.evidencesForMovement(id)
    suspend fun itemsForBatch(id: String) = container.settlementRepository.itemsForBatch(id)
    suspend fun usableDestinations(currency: String, ownerId: String? = null) =
        container.destinationUseCases.payoutDestinationsFor(
            ownerId ?: "", currency, System.currentTimeMillis(),
        ).ifEmpty {
            // Sin propietario conocido: solo canales de la casa.
            container.destinationRepository.usableDestinationsFor(
                currency, System.currentTimeMillis(),
            ).filter {
                it.direction == com.tucambio.app.domain.model.DestinationDirection.PAGO &&
                    it.ownerId == null
            }
        }

    /** Resumen de tasa vigente para la tarjeta compartible. */
    suspend fun rateSummaryForCurrency(code: String): String? {
        val now = System.currentTimeMillis()
        val pair = container.catalogRepository.pairs()
            .firstOrNull { it.enabled && it.contains(code) } ?: return null
        val rate = container.rateRepository.rateAt(pair.id, now) ?: return null
        return "Tasa ${pair.baseCurrencyCode}/${pair.quoteCurrencyCode}: " +
            "compra ${rate.buy.toPlainString()} · venta ${rate.sell.toPlainString()}"
    }

    /** Tasas vigentes por par habilitado, para el Home por rol. */
    suspend fun currentRatesByPair(): List<Pair<com.tucambio.app.domain.model.CurrencyPair,
        com.tucambio.app.domain.model.ExchangeRate>> {
        val now = System.currentTimeMillis()
        return container.catalogRepository.pairs()
            .filter { it.enabled }
            .mapNotNull { p -> container.rateRepository.rateAt(p.id, now)?.let { p to it } }
    }

    // ── Acciones ───────────────────────────────────────────────────────
    val catalogUC get() = container.catalogUseCases
    val rateUC get() = container.rateUseCases
    val opUC get() = container.operationUseCases
    val movUC get() = container.movementUseCases
    val evUC get() = container.evidenceUseCases
    val destUC get() = container.destinationUseCases
    val settleUC get() = container.settlementUseCases
    val cajaUC get() = container.cajaUseCases
    val incUC get() = container.incidenceUseCases
    val noteUC get() = container.operationNoteUseCases
    val profilesRepo get() = container.profileRepository
    val userUC get() = container.userUseCases
    val profilesFlow = container.profileRepository.observeProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val notificationsRepo get() = container.notificationRepository

    // ── D02: organización remota ────────────────────────────────────
    val orgUC get() = container.organizationUseCases
    val organizationsFlow = container.organizationRepository.observeOrganizations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun membershipsFlow(remoteUserId: String) =
        container.organizationRepository.observeMemberships(remoteUserId)
    fun activeOrgIdFlow(profileId: String) =
        container.organizationRepository.observeActiveOrganizationId(profileId)

    // ── ADR-007: contrapartes ───────────────────────────────────────
    val counterpartyUC get() = container.counterpartyUseCases
    val counterpartiesFlow = container.counterpartyRepository.observeCounterparties()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // ── UI / ADR-018: sincronización ──────────────────────────
    val syncUC get() = container.syncUseCases
    val syncEntriesFlow = container.outboxRepository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val syncLastReportFlow = container.syncStatusStore.observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val syncUnavailableReason: String? get() = container.syncUnavailableReason()

    /** Detalle técnico de la sincronización inactiva (variables de entorno, Auth). */
    val syncUnavailableDetail: String? get() = container.syncUnavailableDetail()

    // Preferencia de tema persistida: sin valor guardado → DARK,
    // el modo primario del sistema de diseño.
    val themeMode: StateFlow<ThemeMode> = container.themePreferenceStore.observe()
        .map { name -> ThemeMode.entries.firstOrNull { it.name == name } ?: ThemeMode.DARK }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.DARK)

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { container.themePreferenceStore.set(mode.name) }
    }

    fun retrySyncEntry(entryId: String) = run {
        profile.value?.let { syncUC.retryEntry(it, entryId); notify(res.getString(R.string.reintento_programado)) }
    }
    fun retryAllSyncFailed() = run {
        profile.value?.let { syncUC.retryAllFailed(it); notify(res.getString(R.string.reintentos_programados)) }
    }
    fun discardSyncEntry(entryId: String, reason: String) = run {
        profile.value?.let { syncUC.discardEntry(it, entryId, reason); notify(res.getString(R.string.comando_descartado)) }
    }
    fun syncNow() = run {
        profile.value?.let { me ->
            syncUC.syncNow(me)?.let { notify(it) } ?: notify(res.getString(R.string.sincronizacion_programada))
        }
    }
    fun restoreSyncEntry(entryId: String, reason: String) = run {
        profile.value?.let { syncUC.restoreEntry(it, entryId, reason); notify(res.getString(R.string.comando_restaurado)) }
    }
    fun rescanSyncData() = run {
        profile.value?.let { syncUC.rescanLocalData(it); notify(res.getString(R.string.reescaneo_datos_locales_programado)) }
    }

    companion object {
        fun factory(container: AppContainer, res: Resources) = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                AppViewModel(container, res) as T
        }
    }
}

@Composable
fun appViewModel(): AppViewModel {
    val context = LocalContext.current
    val app = context.applicationContext as TuCambioApplication
    return viewModel(factory = AppViewModel.factory(app.container, context.resources))
}
