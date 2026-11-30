package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import com.tucambio.app.domain.service.ExchangeCalculator
import kotlinx.coroutines.flow.Flow
import java.math.RoundingMode
import java.util.UUID

// ───────────────────────────── Catálogo ─────────────────────────────

class CatalogUseCases(
    private val catalog: CatalogRepository,
    private val destinations: DestinationRepository,
    private val outbox: OutboxRecorder? = null,
    private val txRunner: suspend (suspend () -> Unit) -> Unit = { it() },
) {

    fun currencies(): Flow<List<Currency>> = catalog.observeCurrencies()
    fun pairs(): Flow<List<CurrencyPair>> = catalog.observePairs()
    fun pairConfigurations(): Flow<List<PairConfiguration>> = catalog.observePairConfigurations()
    fun settings(): Flow<AppSettings> = catalog.observeSettings()

    suspend fun currency(code: String): Currency? = catalog.currency(Currency.codeOf(code))

    suspend fun createCurrency(actor: UserProfile, currency: Currency) {
        actor.require(Capability.ADMINISTRAR)
        txRunner {
            catalog.upsertCurrency(currency)
            outbox?.record(actor, SyncPayloads.createCurrency(currency))
        }
    }

    suspend fun setCurrencyEnabled(actor: UserProfile, code: String, enabled: Boolean) {
        actor.require(Capability.ADMINISTRAR)
        catalog.setCurrencyEnabled(Currency.codeOf(code), enabled)
    }

    suspend fun createPair(actor: UserProfile, base: String, quote: String) {
        actor.require(Capability.ADMINISTRAR)
        val pair = CurrencyPair.directed(Ids.newId("pair"), base, quote)
        txRunner {
            catalog.upsertPair(pair)
            catalog.upsertPairConfiguration(PairConfiguration(pairId = pair.id))
            outbox?.record(actor, SyncPayloads.createCurrencyPair(pair.baseCurrencyCode, pair.quoteCurrencyCode))
        }
    }

    /**
     * Habilitar un par exige un canal de depósito activo y vigente para la
     * moneda base (G-ADM-01): sin canal compatible no hay forma real de
     * recibir el depósito que la operación necesita.
     */
    private suspend fun requireDepositChannel(baseCurrencyCode: String) {
        val now = System.currentTimeMillis()
        val hasChannel = destinations.usableDestinationsFor(baseCurrencyCode, now)
            .any { it.direction == DestinationDirection.DEPOSITO }
        require(hasChannel) {
            "No hay canal de depósito activo para $baseCurrencyCode; " +
                "configúralo antes de habilitar el par"
        }
    }

    suspend fun setPairEnabled(actor: UserProfile, pairId: String, enabled: Boolean) {
        actor.require(Capability.ADMINISTRAR)
        if (enabled) {
            val pair = catalog.pair(pairId) ?: error("Par inexistente: $pairId")
            requireDepositChannel(pair.baseCurrencyCode)
        }
        catalog.setPairEnabled(pairId, enabled)
        catalog.pairConfiguration(pairId)?.let {
            catalog.upsertPairConfiguration(it.copy(enabled = enabled))
        }
    }

    suspend fun updatePairConfiguration(actor: UserProfile, config: PairConfiguration) {
        actor.require(Capability.ADMINISTRAR)
        val pair = catalog.pair(config.pairId) ?: error("Par inexistente: ${config.pairId}")
        require(config.rateIntervalMinutes > 0) { "El intervalo de tasa debe ser positivo" }
        val previous = catalog.pairConfiguration(config.pairId)
        if (config.enabled && previous?.enabled != true) {
            requireDepositChannel(pair.baseCurrencyCode)
        }
        catalog.upsertPairConfiguration(config)
    }

    suspend fun updateSettings(actor: UserProfile, transform: (AppSettings) -> AppSettings) {
        actor.require(Capability.ADMINISTRAR)
        catalog.updateSettings(transform)
    }
}

// ───────────────────────────── Tasas ─────────────────────────────

class RateUseCases(
    private val rates: RateRepository,
    private val catalog: CatalogRepository,
    private val audit: AuditRepository,
    private val notifications: NotificationRepository,
    private val operations: OperationRepository,
    private val outbox: OutboxRecorder? = null,
    private val txRunner: suspend (suspend () -> Unit) -> Unit = { it() },
) {

    fun ratesForPair(pairId: String): Flow<List<ExchangeRate>> = rates.observeRates(pairId)

    /**
     * Publica una tasa (G-MON-02/03, alineado con el servidor):
     * - Ventanas semiabiertas `[validFrom, validUntil)`; `validUntil = null`
     *   es la tasa vigente y cierra las ventanas abiertas previas.
     * - Solapes prohibidos contra TODAS las ventanas del par; los huecos
     *   son estados válidos (P21, igual que en el servidor).
     * - Una ventana abierta ya aplicada a operaciones no puede cerrarse.
     */
    suspend fun publishRate(
        actor: UserProfile,
        pairId: String,
        buy: String,
        sell: String,
        validFrom: Long,
        validUntil: Long? = null,
    ): ExchangeRate {
        actor.require(Capability.GESTIONAR_TASAS)
        val buyBd = java.math.BigDecimal(buy.trim())
        val sellBd = java.math.BigDecimal(sell.trim())
        require(buyBd > java.math.BigDecimal.ZERO && sellBd > java.math.BigDecimal.ZERO) {
            "Las tasas deben ser positivas"
        }
        require(validFrom > 0) { "Vigencia inválida" }
        require(validUntil == null || validUntil > validFrom) {
            "El fin de vigencia debe ser posterior al inicio"
        }

        val existing = rates.ratesForPair(pairId)
        val newEnd = validUntil ?: Long.MAX_VALUE
        val isCurrent = validUntil == null

        fun overlaps(from: Long, until: Long, otherFrom: Long, otherUntil: Long?) =
            otherFrom < until && from < (otherUntil ?: Long.MAX_VALUE)

        if (isCurrent) {
            // Tasa vigente: todas las ventanas abiertas deben empezar antes
            // (se cerrarán en validFrom) y ninguna ventana cerrada puede solapar.
            val open = existing.filter { it.validUntil == null }
            require(open.all { it.validFrom < validFrom }) {
                "No se puede publicar una tasa en el pasado de la vigente"
            }
            // El servidor prohíbe cerrar una ventana aplicada a operaciones.
            val usedOpen = open.filter { w ->
                operations.operationsUsingRate(w.id).isNotEmpty()
            }
            require(usedOpen.isEmpty()) {
                "La tasa vigente ya fue aplicada a operaciones y no puede reemplazarse"
            }
            require(existing.none { it.validUntil != null &&
                overlaps(validFrom, newEnd, it.validFrom, it.validUntil) }) {
                "La nueva ventana de tasa se solapa con una existente"
            }
        } else {
            // Ventana acotada: no toca las abiertas; solape contra todas.
            require(existing.none {
                overlaps(validFrom, newEnd, it.validFrom, it.validUntil)
            }) {
                "La ventana de tasa se solapa con una existente"
            }
        }

        val rate = ExchangeRate(
            id = Ids.newId("rate"),
            pairId = pairId,
            buy = buyBd,
            sell = sellBd,
            validFrom = validFrom,
            validUntil = validUntil,
            publishedAt = System.currentTimeMillis(),
            publishedBy = actor.id,
        )
        txRunner {
            rates.publishRate(rate, closeOpenWindows = isCurrent)
            outbox?.record(actor, SyncPayloads.createCurrencyRate(rate))
        }
        audit.audit("ExchangeRate", rate.id, "RATE_PUBLISHED", actor, "pair=$pairId buy=$buy sell=$sell")
        notifications.notify("Tasa publicada", "Nueva tasa para el par $pairId")
        return rate
    }

    /** Tasa aplicable en un instante; null si no existe (spec §19: no se inventa). */
    suspend fun rateAt(pairId: String, instant: Long): ExchangeRate? = rates.rateAt(pairId, instant)

    /** Estimación previa para la calculadora: usa la tasa abierta actual. */
    suspend fun estimate(
        pair: CurrencyPair,
        source: Money,
        roundingMode: RoundingMode,
        decimalPlacesOf: suspend (String) -> Int,
    ): Pair<Money, ExchangeRate>? {
        val now = System.currentTimeMillis()
        val rate = rates.rateAt(pair.id, now) ?: return null
        val targetCode = pair.other(source.currencyCode)
        val converted = com.tucambio.app.domain.service.ExchangeCalculator.convert(
            source, pair, rate, decimalPlacesOf(targetCode), roundingMode
        )
        return converted to rate
    }
}
