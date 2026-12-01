package com.tucambio.app

import com.tucambio.app.domain.model.CurrencyPair
import com.tucambio.app.domain.model.ExchangeRate
import com.tucambio.app.domain.model.Money
import com.tucambio.app.domain.service.ExchangeCalculator
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode

/** Golden vectors shared with backend/src/test; divergences must be reviewed, not normalized away. */
class ExchangeContractVectorsTest {
    @Test
    fun `shared golden vectors match app calculator`() {
        val path = System.getProperty("tucambio.vectors")
            ?: error("Missing tucambio.vectors system property")
        // El contrato apunta al directorio contracts/vectors; los archivos se
        // resuelven por nombre para que app y backend compartan el mismo set.
        val vectorsFile = File(path, "exchange-calculation.json")
        val vectors = Json.parseToJsonElement(vectorsFile.readText())
            .jsonObject.getValue("vectors").jsonArray
        assertEquals("Expected at least 30 shared vectors", true, vectors.size >= 30)

        vectors.forEach { element ->
            val v = element.jsonObject
            val id = v.getValue("id").jsonPrimitive.content
            val direction = v.getValue("direction").jsonPrimitive.content
            val sourceCode = v.getValue("sourceCurrency").jsonPrimitive.content
            val targetCode = v.getValue("targetCurrency").jsonPrimitive.content
            val baseCode = if (direction == "base-quote") sourceCode else targetCode
            val quoteCode = if (direction == "base-quote") targetCode else sourceCode
            val pair = CurrencyPair.directed("golden-$id", baseCode, quoteCode)
            val rate = ExchangeRate(
                id = "rate-$id", pairId = pair.id,
                buy = BigDecimal(v.getValue("buy").jsonPrimitive.content),
                sell = BigDecimal(v.getValue("sell").jsonPrimitive.content),
                validFrom = 0L, validUntil = null, publishedAt = 0L, publishedBy = "golden",
            )
            val result = ExchangeCalculator.convert(
                Money.of(sourceCode, v.getValue("sourceAmount").jsonPrimitive.content),
                pair, rate,
                v.getValue("targetScale").jsonPrimitive.int,
                RoundingMode.valueOf(v.getValue("roundingMode").jsonPrimitive.content),
            )
            assertEquals(
                "vector $id",
                0,
                BigDecimal(v.getValue("expected").jsonPrimitive.content).compareTo(result.amount),
            )
        }
    }
}
