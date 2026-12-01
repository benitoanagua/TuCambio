package com.tucambio.app.domain.model

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Importe monetario exacto con moneda explícita.
 *
 * Nunca usar Double/Float para dinero. La precisión decimal la define la
 * [Currency] configurada; las operaciones aritméticas conservan la escala
 * resultante y el redondeo se aplica explícitamente en los bordes
 * ([roundTo]) con la política configurada (P04 sigue abierta: la app
 * guarda la política elegida y la aplica de forma consistente).
 */
data class Money(
    val currencyCode: String,
    val amount: BigDecimal,
) : Comparable<Money> {

    init {
        require(currencyCode.isNotBlank()) { "La moneda es obligatoria" }
        require(amount.stripTrailingZeros().scale() <= MAX_SCALE) {
            "El importe excede la precisión máxima soportada ($MAX_SCALE)"
        }
    }

    fun isPositive() = amount > BigDecimal.ZERO
    fun isZero() = amount.compareTo(BigDecimal.ZERO) == 0
    fun isNegative() = amount < BigDecimal.ZERO

    /**
     * La igualdad monetaria es por valor, no por escala decimal:
     * `Money("BOB", 695.5) == Money("BOB", 695.50)`. `BigDecimal.equals`
     * compararía la escala y rompería comparaciones como la del monto
     * final de una operación tras serializarlo con `toPlainString()`.
     */
    override fun equals(other: Any?): Boolean =
        other is Money && currencyCode == other.currencyCode &&
            amount.compareTo(other.amount) == 0

    override fun hashCode(): Int =
        31 * currencyCode.hashCode() + amount.stripTrailingZeros().hashCode()

    fun abs() = copy(amount = amount.abs())

    override fun compareTo(other: Money): Int {
        require(currencyCode == other.currencyCode) {
            "No se pueden comparar importes de monedas distintas ($currencyCode vs ${other.currencyCode})"
        }
        return amount.compareTo(other.amount)
    }

    operator fun plus(other: Money): Money {
        require(currencyCode == other.currencyCode) { "Monedas distintas: $currencyCode + ${other.currencyCode}" }
        return copy(amount = amount.add(other.amount))
    }

    operator fun minus(other: Money): Money {
        require(currencyCode == other.currencyCode) { "Monedas distintas: $currencyCode - ${other.currencyCode}" }
        return copy(amount = amount.subtract(other.amount))
    }

    operator fun times(scalar: BigDecimal): Money =
        copy(amount = amount.multiply(scalar))

    operator fun div(divisor: BigDecimal): Money {
        require(divisor.compareTo(BigDecimal.ZERO) != 0) { "División por cero" }
        return copy(amount = amount.divide(divisor, MAX_SCALE, RoundingMode.HALF_EVEN))
    }

    /** Redondea el importe a la precisión configurada de la moneda. */
    fun roundTo(decimalPlaces: Int, mode: RoundingMode = RoundingMode.HALF_EVEN): Money =
        copy(amount = amount.setScale(decimalPlaces.coerceIn(0, MAX_SCALE), mode))

    fun toPlainString(): String = amount.stripTrailingZeros().toPlainString()

    companion object {
        const val MAX_SCALE = 18

        fun of(currencyCode: String, amount: String): Money =
            Money(currencyCode.trim().uppercase(), BigDecimal(amount.trim()))

        fun of(currencyCode: String, amount: BigDecimal): Money =
            Money(currencyCode.trim().uppercase(), amount)

        fun parseOrNull(currencyCode: String, raw: String): Money? = try {
            of(currencyCode, raw)
        } catch (e: Exception) {
            null
        }
    }
}
