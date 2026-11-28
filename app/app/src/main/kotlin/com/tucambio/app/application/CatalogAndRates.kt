package com.tucambio.app.application

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.repository.*
import com.tucambio.app.domain.service.ExchangeCalculator
import kotlinx.coroutines.flow.Flow
import java.math.RoundingMode
import java.util.UUID

// ───────────────────────────── Catálogo ─────────────────────────────

class CatalogUseCases(private val catalog: CatalogRepository) {

    fun currencies(): Flow<List<Currency>> = catalog.observeCurrencies()
    fun pairs(): Flow<List<CurrencyPair>> = catalog.observePairs()
    fun pairConfigurations(): Flow<List<PairConfiguration>> = catalog.observePairConfigurations()
    fun settings(): Flow<AppSettings> = catalog.observeSettings()

    suspend fun currency(code: String): Currency? = catalog.currency(Currency.codeOf(code))

    suspend fun createCurrency(actor: UserProfile, currency: Currency) {
        actor.require(Capability.ADMINISTRAR)
        catalog.upsertCurrency(currency)
    }

    suspend fun setCurrencyEnabled(actor: UserProfile, code: String, enabled: Boolean) {
        actor.require(Capability.ADMINISTRAR)
        catalog.setCurrencyEnabled(Currency.codeOf(code), enabled)
    }

    suspend fun createPair(actor: UserProfile, base: String, quote: String) {
        actor.require(Capability.ADMINISTRAR)
        val pair = CurrencyPair.directed(Ids.newId("pair"), base, quote)
        catalog.upsertPair(pair)
        catalog.upsertPairConfiguration(PairConfiguration(pairId = pair.id))
    }

    suspend fun setPairEnabled(actor: UserProfile, pairId: String, enabled: Boolean) {
        actor.require(Capability.ADMINISTRAR)
        catalog.setPairEnabled(pairId, enabled)
        catalog.pairConfiguration(pairId)?.let {
            catalog.upsertPairConfiguration(it.copy(enabled = enabled))
        }
    }

    suspend fun updatePairConfiguration(actor: UserProfile, config: PairConfiguration) {
        actor.require(Capability.ADMINISTRAR)
        catalog.pair(config.pairId) ?: error("Par inexistente: ${config.pairId}")
        require(config.rateIntervalMinutes > 0) { "El intervalo de tasa debe ser positivo" }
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
) {

    fun ratesForPair(pairId: String): Flow<List<ExchangeRate>> = rates.observeRates(pairId)

    suspend fun publishRate(
        actor: UserProfile,
        pairId: String,
        buy: String,
        sell: String,
        validFrom: Long,
    ): ExchangeRate {
        actor.require(Capability.GESTIONAR_TASAS)
        val buyBd = java.math.BigDecimal(buy.trim())
        val sellBd = java.math.BigDecimal(sell.trim())
        require(buyBd > java.math.BigDecimal.ZERO && sellBd > java.math.BigDecimal.ZERO) {
            "Las tasas deben ser positivas"
        }
        require(validFrom > 0) { "Vigencia inválida" }

        // Cierra la ventana abierta previa del par (historial inmutable).
        val open = rates.ratesForPair(pairId).filter { it.validUntil == null }
        for (prev in open) {
            require(prev.validFrom < validFrom) { "No se puede publicar una tasa en el pasado de la vigente" }
        }

        val rate = ExchangeRate(
            id = Ids.newId("rate"),
            pairId = pairId,
            buy = buyBd,
            sell = sellBd,
            validFrom = validFrom,
            validUntil = null,
            publishedAt = System.currentTimeMillis(),
            publishedBy = actor.id,
        )
        rates.publishRate(rate)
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
