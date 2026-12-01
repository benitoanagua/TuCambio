package com.tucambio.app

import com.tucambio.app.domain.model.CommercialType
import com.tucambio.app.domain.model.CurrencyPair
import com.tucambio.app.domain.model.ExchangeRate
import com.tucambio.app.domain.model.Money
import com.tucambio.app.domain.service.EffectiveInstant
import com.tucambio.app.domain.service.ExchangeCalculator
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Golden vectors compartidos con el backend (contracts/vectors/).
 * Cubre los casos borde rescatados de Tu-Pago-App, generalizados a pares
 * de monedas arbitrarios: aritmética monetaria, parsing/escala de tasas,
 * resolución de instante efectivo con zona IANA y cálculo por tipo de
 * operación. Cualquier divergencia app/backend debe revisarse, no
 * normalizarse.
 */
class ParityVectorsTest {

    private fun vectorsDir(): File {
        val prop = System.getProperty("tucambio.vectors")
            ?: error("Missing tucambio.vectors system property")
        val file = File(prop)
        // Acepta tanto un directorio (nuevo contrato) como un archivo suelto.
        return if (file.isDirectory) file else file.parentFile
    }

    private fun load(name: String): JsonArray =
        Json.parseToJsonElement(File(vectorsDir(), name).readText())
            .jsonObject.getValue("vectors").jsonArray

    private fun obj(v: JsonObject, key: String) = v.getValue(key).jsonObject
    private fun str(v: JsonObject, key: String) = v.getValue(key).jsonPrimitive.content
    private fun money(v: JsonObject): Money = Money.of(str(v, "currency"), str(v, "amount"))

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
                            val a = money(obj(v, "a"))
                            when (op) {
                                "add" -> a + money(obj(v, "b"))
                                "subtract" -> a - money(obj(v, "b"))
                                "multiply" -> a * BigDecimal(str(v, "scalar"))
                                "divide" -> a / BigDecimal(str(v, "divisor"))
                                else -> a.roundTo(
                                    v.getValue("scale").jsonPrimitive.int,
                                    RoundingMode.valueOf(str(v, "roundingMode")),
                                )
                            }
                        }.isFailure
                        assertTrue("$id expected failure (${str(v, "error")})", failed)
                        return@forEach
                    }
                    val a = money(obj(v, "a"))
                    val result = when (op) {
                        "add" -> a + money(obj(v, "b"))
                        "subtract" -> a - money(obj(v, "b"))
                        "multiply" -> a * BigDecimal(str(v, "scalar"))
                        "divide" -> a / BigDecimal(str(v, "divisor"))
                        else -> a.roundTo(
                            v.getValue("scale").jsonPrimitive.int,
                            RoundingMode.valueOf(str(v, "roundingMode")),
                        )
                    }
                    assertEquals("$id", 0,
                        BigDecimal(str(v, "expected")).compareTo(result.amount))
                    assertEquals("$id", str(obj(v, "a"), "currency"), result.currencyCode)
                }
                "parse", "parseOrNull" -> {
                    val inputEl = v["input"]
                    val raw = if (inputEl == null || inputEl is JsonNull) null
                        else inputEl.jsonPrimitive.content
                    val parsed = raw?.let { Money.parseOrNull(str(v, "currency"), it) }
                    val expected = v["expected"]
                    if (expected == null || expected is JsonNull) {
                        // expected null cubre tanto "entrada inválida" como
                        // "precision_exceeded" (el importe no entra en Money).
                        assertNull("$id", parsed)
                    } else {
                        assertEquals("$id", 0,
                            BigDecimal(expected.jsonPrimitive.content).compareTo(parsed!!.amount))
                    }
                }
                "toPlainString" -> {
                    assertEquals("$id", str(v, "expected"), money(obj(v, "a")).toPlainString())
                }
                else -> error("unknown op $op in $id")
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
            val raw = v["input"]?.takeIf { it.jsonPrimitive.isString }?.jsonPrimitive?.content
            val parsed = raw?.let {
                runCatching { BigDecimal(it.trim()) }.getOrNull()
            }
            if (op == "parse") {
                val expected = v["expected"]
                if (expected == null || expected.jsonPrimitive.content == "null") {
                    assertNull("$id", parsed)
                } else {
                    assertEquals("$id", 0,
                        BigDecimal(expected.jsonPrimitive.content).compareTo(parsed!!))
                }
            } else {
                val scaled = parsed!!.setScale(
                    str(v, "scale").toInt(),
                    RoundingMode.valueOf(str(v, "roundingMode")),
                )
                assertEquals("$id", 0,
                    BigDecimal(str(v, "expected")).compareTo(scaled))
            }
        }
    }

    // ── effective-instant.json ────────────────────────────────────────

    @Test
    fun `effective instant vectors`() {
        load("effective-instant.json").forEach { el ->
            val v = el.jsonObject
            val id = str(v, "id")
            val zoneId = str(v, "zone")
            val zone = EffectiveInstant.zoneOrNull(zoneId)
            val expected = obj(v, "result")
            val kind = str(expected, "kind")
            when (kind) {
                "invalid_zone" -> assertNull("$id", zone)
                else -> {
                    assertTrue("$id zone should parse", zone != null)
                    val local = LocalDateTime.parse(str(v, "local"))
                    when (val r = EffectiveInstant.resolve(local, zone!!)) {
                        is EffectiveInstant.Resolution.Resolved -> {
                            assertEquals("$id", kind, "resolved")
                            assertEquals("$id", str(expected, "epochMillis").toLong(), r.epochMillis)
                        }
                        EffectiveInstant.Resolution.NonExistent ->
                            assertEquals("$id", "nonexistent", kind)
                        is EffectiveInstant.Resolution.Ambiguous -> {
                            assertEquals("$id", "ambiguous", kind)
                            assertEquals("$id", str(expected, "earlierEpochMillis").toLong(), r.earlierEpochMillis)
                            assertEquals("$id", str(expected, "laterEpochMillis").toLong(), r.laterEpochMillis)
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
            val pair = CurrencyPair.directed("vec-$id", base, quote)
            val rate = ExchangeRate(
                id = "rate-$id", pairId = pair.id,
                buy = BigDecimal(str(v, "buy")), sell = BigDecimal(str(v, "sell")),
                validFrom = 0L, validUntil = null, publishedAt = 0L, publishedBy = "golden",
            )
            val source = obj(v, "source")
            val sourceMoney = Money.of(str(source, "currency"), str(source, "amount"))
            val type = CommercialType.valueOf(str(v, "operationType"))
            val expectedSide = when (type) {
                CommercialType.COMPRA -> base
                CommercialType.VENTA -> quote
            }
            if (v.containsKey("error")) {
                val threw = runCatching {
                    ExchangeCalculator.convert(
                        sourceMoney, pair, rate,
                        v.getValue("targetScale").jsonPrimitive.int,
                        RoundingMode.valueOf(str(v, "roundingMode")),
                    )
                }.isFailure || sourceMoney.currencyCode != expectedSide
                assertTrue("$id expected failure", threw || sourceMoney.currencyCode != expectedSide)
            } else {
                require(sourceMoney.currencyCode == expectedSide) { "$id: source must be $expectedSide" }
                val result = ExchangeCalculator.convert(
                    sourceMoney, pair, rate,
                    v.getValue("targetScale").jsonPrimitive.int,
                    RoundingMode.valueOf(str(v, "roundingMode")),
                )
                val expected = obj(v, "expected")
                assertEquals("$id", str(expected, "currency"), result.currencyCode)
                assertEquals("$id", 0,
                    BigDecimal(str(expected, "amount")).compareTo(result.amount))
            }
        }
    }
}
