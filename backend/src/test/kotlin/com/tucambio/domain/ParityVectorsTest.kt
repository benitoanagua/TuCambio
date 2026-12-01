package com.tucambio.domain

import kotlinx.serialization.json.*
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Golden vectors compartidos con la app (contracts/vectors/). Cubre los
 * casos borde rescatados de Tu-Pago-App generalizados a pares arbitrarios:
 * aritmética monetaria, parsing/escala de tasas, instante efectivo con zona
 * IANA y cálculo por tipo de operación. Divergencias = fallo de contrato.
 */
class ParityVectorsTest {

    private fun load(name: String): JsonArray {
        val dir = System.getProperty("tucambio.vectors")
            ?: error("Missing tucambio.vectors system property")
        return Json.parseToJsonElement(File(dir, name).readText())
            .jsonObject.getValue("vectors").jsonArray
    }

    private fun str(v: JsonObject, key: String) = v.getValue(key).jsonPrimitive.content
    private fun obj(v: JsonObject, key: String) = v.getValue(key).jsonObject

    /**
     * Harness de la semántica monetaria compartida con `Money` de la app:
     * suma/resta exigen misma moneda; división a escala 18 HALF_EVEN;
     * `roundTo` aplica escala y modo explícitos; parse rechaza escala > 18.
     */
    private data class MoneyVal(val currency: String, val amount: BigDecimal)

    private fun moneyOf(currency: String, raw: String): MoneyVal? = try {
        val amount = BigDecimal(raw.trim())
        if (amount.stripTrailingZeros().scale() > 18) null
        else MoneyVal(currency.trim().uppercase(), amount)
    } catch (e: Exception) { null }

    private fun parseRate(raw: String?): BigDecimal? = raw?.let {
        runCatching { BigDecimal(it.trim()) }.getOrNull()
    }

    private fun inputOf(v: JsonObject): String? {
        val el = v["input"] ?: return null
        return if (el is JsonNull) null else el.jsonPrimitive.content
    }

    // ── money-arithmetic.json ─────────────────────────────────────────

    @Test
    fun `money arithmetic vectors`() {
        load("money-arithmetic.json").forEach { el ->
            val v = el.jsonObject
            val id = str(v, "id")
            val op = str(v, "op")
            when (op) {
                "add", "subtract", "multiply", "divide", "roundTo" -> {
                    if (v.containsKey("error")) {
                        val failed = runCatching {
                            val a = moneyOf(str(obj(v, "a"), "currency"), str(obj(v, "a"), "amount"))!!
                            when (op) {
                                "add" -> {
                                    val b = moneyOf(str(obj(v, "b"), "currency"), str(obj(v, "b"), "amount"))!!
                                    require(a.currency == b.currency) { "currency mismatch" }
                                    a.amount.add(b.amount)
                                }
                                "subtract" -> {
                                    val b = moneyOf(str(obj(v, "b"), "currency"), str(obj(v, "b"), "amount"))!!
                                    require(a.currency == b.currency) { "currency mismatch" }
                                    a.amount.subtract(b.amount)
                                }
                                "multiply" -> a.amount.multiply(BigDecimal(str(v, "scalar")))
                                "divide" -> {
                                    val divisor = BigDecimal(str(v, "divisor"))
                                    require(divisor.compareTo(BigDecimal.ZERO) != 0) { "division by zero" }
                                    a.amount.divide(divisor, 18, RoundingMode.HALF_EVEN)
                                }
                                else -> a.amount.setScale(
                                    str(v, "scale").toInt(),
                                    RoundingMode.valueOf(str(v, "roundingMode")),
                                )
                            }
                        }.isFailure
                        assertTrue(failed, "$id expected failure (${str(v, "error")})")
                        return@forEach
                    }
                    val a = moneyOf(str(obj(v, "a"), "currency"), str(obj(v, "a"), "amount"))!!
                    val result = when (op) {
                        "add" -> {
                            val b = moneyOf(str(obj(v, "b"), "currency"), str(obj(v, "b"), "amount"))!!
                            assertEquals(a.currency, b.currency, id)
                            MoneyVal(a.currency, a.amount.add(b.amount))
                        }
                        "subtract" -> {
                            val b = moneyOf(str(obj(v, "b"), "currency"), str(obj(v, "b"), "amount"))!!
                            assertEquals(a.currency, b.currency, id)
                            MoneyVal(a.currency, a.amount.subtract(b.amount))
                        }
                        "multiply" -> MoneyVal(a.currency, a.amount.multiply(BigDecimal(str(v, "scalar"))))
                        "divide" -> {
                            val divisor = BigDecimal(str(v, "divisor"))
                            assertTrue(divisor.compareTo(BigDecimal.ZERO) != 0, "$id division by zero")
                            MoneyVal(a.currency, a.amount.divide(divisor, 18, RoundingMode.HALF_EVEN))
                        }
                        else -> MoneyVal(
                            a.currency,
                            a.amount.setScale(
                                str(v, "scale").toInt(),
                                RoundingMode.valueOf(str(v, "roundingMode")),
                            ),
                        )
                    }
                    assertEquals(
                        0,
                        BigDecimal(str(v, "expected")).compareTo(result.amount),
                        id,
                    )
                    assertEquals(str(obj(v, "a"), "currency"), result.currency, id)
                }
                "parse", "parseOrNull" -> {
                    val parsed = inputOf(v)?.let { moneyOf(str(v, "currency"), it) }
                    val expected = v["expected"]
                    if (expected == null || expected is JsonNull) {
                        assertNull(parsed, id)
                    } else {
                        assertEquals(
                            0,
                            BigDecimal(expected.jsonPrimitive.content).compareTo(parsed!!.amount),
                            id,
                        )
                    }
                }
                "toPlainString" -> {
                    val m = moneyOf(str(obj(v, "a"), "currency"), str(obj(v, "a"), "amount"))!!
                    assertEquals(str(v, "expected"), m.amount.stripTrailingZeros().toPlainString(), id)
                }
                else -> fail("unknown op $op in $id")
            }
        }
    }

    // ── rate-parsing.json ─────────────────────────────────────────────

    @Test
    fun `rate parsing vectors`() {
        load("rate-parsing.json").forEach { el ->
            val v = el.jsonObject
            val id = str(v, "id")
            val op = str(v, "op")
            val raw = inputOf(v)
            if (op == "parse") {
                val parsed = parseRate(raw)
                val expected = v["expected"]
                if (expected == null || expected is JsonNull) {
                    assertNull(parsed, id)
                } else {
                    assertEquals(0, BigDecimal(expected.jsonPrimitive.content).compareTo(parsed!!), id)
                }
            } else {
                val parsed = parseRate(raw)!!
                val scaled = parsed.setScale(
                    str(v, "scale").toInt(),
                    RoundingMode.valueOf(str(v, "roundingMode")),
                )
                assertEquals(0, BigDecimal(str(v, "expected")).compareTo(scaled), id)
            }
        }
    }

    // ── effective-instant.json ────────────────────────────────────────

    @Test
    fun `effective instant vectors`() {
        load("effective-instant.json").forEach { el ->
            val v = el.jsonObject
            val id = str(v, "id")
            val zone = EffectiveInstantResolver.zoneOrNull(str(v, "zone"))
            val expected = obj(v, "result")
            val kind = str(expected, "kind")
            when (kind) {
                "invalid_zone" -> assertNull(zone, id)
                else -> {
                    assertTrue(zone != null, "$id zone should parse")
                    val local = LocalDateTime.parse(str(v, "local"))
                    when (val r = EffectiveInstantResolver.resolve(local, zone!!)) {
                        is EffectiveInstantResolver.Resolution.Resolved -> {
                            assertEquals("resolved", kind, id)
                            assertEquals(str(expected, "epochMillis").toLong(), r.epochMillis, id)
                        }
                        EffectiveInstantResolver.Resolution.NonExistent ->
                            assertEquals("nonexistent", kind, id)
                        is EffectiveInstantResolver.Resolution.Ambiguous -> {
                            assertEquals("ambiguous", kind, id)
                            assertEquals(str(expected, "earlierEpochMillis").toLong(), r.earlierEpochMillis, id)
                            assertEquals(str(expected, "laterEpochMillis").toLong(), r.laterEpochMillis, id)
                        }
                    }
                }
            }
        }
    }

    // ── operation-calculation.json ────────────────────────────────────

    @Test
    fun `operation calculation vectors`() {
        load("operation-calculation.json").forEach { el ->
            val v = el.jsonObject
            val id = str(v, "id")
            val base = str(v, "base")
            val quote = str(v, "quote")
            val pair = CurrencyPair.of(base, quote)
            val rate = CurrencyRate(
                BigDecimal(str(v, "buy")), BigDecimal(str(v, "sell")),
            )
            val sourceEl = obj(v, "source")
            val sourceCode = str(sourceEl, "currency")
            val sourceAmount = BigDecimal(str(sourceEl, "amount"))
            val type = str(v, "operationType")
            // COMPRA: el cliente entrega base y recibe quote; VENTA: entrega
            // quote y recibe base. La moneda origen debe coincidir con el
            // lado que el tipo de operación espera.
            val expectedSource = if (type == "COMPRA") base else quote
            val targetCode = if (type == "COMPRA") quote else base
            val amount = CurrencyAmount.of(
                sourceCode, sourceAmount,
                sourceAmount.stripTrailingZeros().scale().coerceIn(0, 18),
            )
            val convert = {
                require(sourceCode == expectedSource) { "source currency mismatch" }
                ExchangeCalculator.convert(
                    amount, targetCode,
                    str(v, "targetScale").toInt(),
                    pair, rate,
                    RoundingMode.valueOf(str(v, "roundingMode")),
                )
            }
            if (v.containsKey("error")) {
                assertTrue(runCatching { convert() }.isFailure, "$id expected failure")
            } else {
                require(sourceCode == expectedSource) { "$id: source must be $expectedSource" }
                val result = convert()
                val expected = obj(v, "expected")
                assertEquals(str(expected, "currency"), result.currencyCode, id)
                assertEquals(0, BigDecimal(str(expected, "amount")).compareTo(result.amount), id)
            }
        }
    }
}
