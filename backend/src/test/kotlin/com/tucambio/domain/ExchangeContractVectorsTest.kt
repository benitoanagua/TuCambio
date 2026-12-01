package com.tucambio.domain

import kotlinx.serialization.json.*
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Golden vectors shared with app/app/src/test; differences are financial contract failures. */
class ExchangeContractVectorsTest {
    @Test
    fun sharedGoldenVectorsMatchBackendCalculator() {
        val path = System.getProperty("tucambio.vectors")
            ?: error("Missing tucambio.vectors system property")
        val vectorsFile = File(path, "exchange-calculation.json")
        val vectors = Json.parseToJsonElement(vectorsFile.readText())
            .jsonObject.getValue("vectors").jsonArray
        assertTrue(vectors.size >= 30, "Expected at least 30 shared vectors")

        vectors.forEach { element ->
            val v = element.jsonObject
            val id = v.getValue("id").jsonPrimitive.content
            val direction = v.getValue("direction").jsonPrimitive.content
            val sourceCode = v.getValue("sourceCurrency").jsonPrimitive.content
            val targetCode = v.getValue("targetCurrency").jsonPrimitive.content
            val baseCode = if (direction == "base-quote") sourceCode else targetCode
            val quoteCode = if (direction == "base-quote") targetCode else sourceCode
            val pair = CurrencyPair.of(baseCode, quoteCode)
            val source = BigDecimal(v.getValue("sourceAmount").jsonPrimitive.content)
            val amount = CurrencyAmount.of(sourceCode, source, source.scale().coerceIn(0, 18))
            val rate = CurrencyRate(
                BigDecimal(v.getValue("buy").jsonPrimitive.content),
                BigDecimal(v.getValue("sell").jsonPrimitive.content),
            )
            val result = ExchangeCalculator.convert(
                amount, targetCode, v.getValue("targetScale").jsonPrimitive.int,
                pair, rate, RoundingMode.valueOf(v.getValue("roundingMode").jsonPrimitive.content),
            )
            assertEquals(
                0,
                BigDecimal(v.getValue("expected").jsonPrimitive.content).compareTo(result.amount),
                "vector $id",
            )
        }
    }
}
