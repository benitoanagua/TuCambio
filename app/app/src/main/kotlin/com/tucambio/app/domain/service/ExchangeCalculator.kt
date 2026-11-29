package com.tucambio.app.domain.service

import com.tucambio.app.domain.model.CurrencyPair
import com.tucambio.app.domain.model.ExchangeRate
import com.tucambio.app.domain.model.Money
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Único cálculo económico autoritativo de la app (spec §21).
 *
 * Semántica idéntica a `ExchangeCalculator` del backend TuCambio:
 * - base → quote:  amount * rate.buy
 * - quote → base:  amount / rate.sell
 *
 * El redondeo es explícito: se aplica la precisión de la moneda destino y
 * el modo configurado en [AppSettings]; nunca Double.
 */
object ExchangeCalculator {

    fun convert(
        source: Money,
        pair: CurrencyPair,
        rate: ExchangeRate,
        targetDecimalPlaces: Int,
        roundingMode: RoundingMode,
    ): Money {
        require(rate.pairId == pair.id) { "La tasa no corresponde al par seleccionado" }
        val targetCode = pair.other(source.currencyCode)
        require(targetCode.isNotBlank()) { "El par no contiene la moneda origen" }

        val converted = when (source.currencyCode) {
            pair.baseCurrencyCode -> source.amount.multiply(rate.buy)
            pair.quoteCurrencyCode -> source.amount.divide(
                rate.sell, Money.MAX_SCALE, RoundingMode.HALF_EVEN
            )
            else -> throw IllegalArgumentException(
                "La moneda ${source.currencyCode} no pertenece al par ${pair.canonicalKey}"
            )
        }
        // El producto intermedio puede exceder MAX_SCALE (p. ej. escala 18 × 9);
        // el redondeo se aplica antes de construir el Money persistible.
        return Money.of(
            targetCode,
            converted.setScale(targetDecimalPlaces.coerceIn(0, Money.MAX_SCALE), roundingMode),
        )
    }

    /** Inverso: dado un monto destino, estima el origen requerido. */
    fun convertInverse(
        target: Money,
        pair: CurrencyPair,
        rate: ExchangeRate,
        sourceDecimalPlaces: Int,
        roundingMode: RoundingMode,
    ): Money {
        require(rate.pairId == pair.id) { "La tasa no corresponde al par seleccionado" }
        val sourceCode = pair.other(target.currencyCode)
        val converted = when (target.currencyCode) {
            pair.quoteCurrencyCode -> target.amount.divide(
                rate.buy, Money.MAX_SCALE, RoundingMode.HALF_EVEN
            )
            pair.baseCurrencyCode -> target.amount.multiply(rate.sell)
            else -> throw IllegalArgumentException(
                "La moneda ${target.currencyCode} no pertenece al par ${pair.canonicalKey}"
            )
        }
        return Money.of(
            sourceCode,
            converted.setScale(sourceDecimalPlaces.coerceIn(0, Money.MAX_SCALE), roundingMode),
        )
    }
}
