package com.tucambio.app.domain.model

import java.math.BigDecimal

/**
 * Tasa histórica e inmutable para un par directivo.
 *
 * Ventana semiabierta [validFrom, validUntil): el instante exacto
 * `validUntil` ya pertenece a la siguiente tasa (spec §15–16).
 * `validUntil == null` significa vigencia abierta.
 * Las tasas nunca se editan: una corrección es una nueva publicación.
 */
data class ExchangeRate(
    val id: String,
    val pairId: String,
    val buy: BigDecimal,
    val sell: BigDecimal,
    val validFrom: Long,
    val validUntil: Long?,
    val publishedAt: Long,
    val publishedBy: String,
) {
    init {
        require(buy > BigDecimal.ZERO) { "La tasa de compra debe ser positiva" }
        require(sell > BigDecimal.ZERO) { "La tasa de venta debe ser positiva" }
        require(validUntil == null || validUntil > validFrom) {
            "La ventana de vigencia debe tener duración positiva"
        }
    }

    fun isValidAt(instant: Long): Boolean =
        instant >= validFrom && (validUntil == null || instant < validUntil)

    /**
     * Conversión base→quote: `amount * buy`.
     * Conversión quote→base: `amount / sell`.
     * Misma semántica que `CurrencyRate`/`ExchangeCalculator` del backend.
     */

    companion object {
        /** Cierra la ventana abierta de las tasas previas del par al publicar una nueva. */
        fun publish(
            id: String,
            pairId: String,
            buy: String,
            sell: String,
            validFrom: Long,
            publishedBy: String,
        ): ExchangeRate = ExchangeRate(
            id = id,
            pairId = pairId,
            buy = BigDecimal(buy.trim()),
            sell = BigDecimal(sell.trim()),
            validFrom = validFrom,
            validUntil = null,
            publishedAt = validFrom,
            publishedBy = publishedBy,
        )
    }
}
