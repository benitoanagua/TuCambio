package com.tucambio.app.domain.model

/**
 * Par directivo base→quote: la tasa se expresa como "1 base = buy/quote? ".
 *
 * Convención (alineada con el backend TuCambio): para el par (base, quote)
 * - `buy`  es la tasa a la que el operador COMPRO base entregando quote.
 * - `sell` es la tasa a la que el operador VENDE base recibiendo quote.
 *
 * La identidad del par es no directiva para habilitación; la dirección la
 * define la operación (monedaOrigen/monedaDestino).
 */
data class CurrencyPair(
    val id: String,
    val baseCurrencyCode: String,
    val quoteCurrencyCode: String,
    val enabled: Boolean = true,
    val buyEnabled: Boolean = true,
    val sellEnabled: Boolean = true,
    /** Intervalo mínimo sugerido entre publicaciones de tasa, en minutos. */
    val rateIntervalMinutes: Int = DEFAULT_RATE_INTERVAL_MINUTES,
) {
    init {
        require(baseCurrencyCode != quoteCurrencyCode) { "Un par requiere dos monedas distintas" }
        require(rateIntervalMinutes >= 0) { "Intervalo inválido" }
    }

    /** Clave canónica no directiva: "AAA_BBB" ordenada alfabéticamente. */
    val canonicalKey: String
        get() = listOf(baseCurrencyCode, quoteCurrencyCode).sorted().joinToString("_")

    /** Id de la dirección inversa si existiera como entidad separada. */
    fun contains(currencyCode: String): Boolean =
        currencyCode == baseCurrencyCode || currencyCode == quoteCurrencyCode

    fun other(currencyCode: String): String = when (currencyCode) {
        baseCurrencyCode -> quoteCurrencyCode
        quoteCurrencyCode -> baseCurrencyCode
        else -> throw IllegalArgumentException("$currencyCode no pertenece al par $canonicalKey")
    }

    companion object {
        const val DEFAULT_RATE_INTERVAL_MINUTES = 60

        /** Par directivo explícito base→quote. */
        fun directed(id: String, base: String, quote: String): CurrencyPair =
            CurrencyPair(
                id = id,
                baseCurrencyCode = Currency.codeOf(base),
                quoteCurrencyCode = Currency.codeOf(quote),
            )
    }
}
