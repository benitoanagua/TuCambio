package com.tucambio.app.domain.model

/** Moneda configurable del catálogo. El código es libre (ISO 4217 o similar). */
data class Currency(
    val code: String,
    val name: String,
    val symbol: String,
    val decimalPlaces: Int,
    val enabled: Boolean = true,
) {
    init {
        require(code.matches(Regex("^[A-Z0-9]{3,12}$"))) { "Código de moneda inválido: $code" }
        require(decimalPlaces in 0..Money.MAX_SCALE) { "Precisión inválida: $decimalPlaces" }
    }

    companion object {
        fun codeOf(raw: String): String = raw.trim().uppercase()
    }
}
