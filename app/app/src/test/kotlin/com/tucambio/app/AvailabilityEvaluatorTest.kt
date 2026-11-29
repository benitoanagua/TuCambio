package com.tucambio.app

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.service.AvailabilityEvaluator
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant

/** Tabla de verdad del evaluador de disponibilidad por dimensión (PR-10/G-MON-04). */
class AvailabilityEvaluatorTest {

    private val now = Instant.parse("2025-06-15T12:00:00Z").toEpochMilli()
    private val usd = Currency("USD", "Dólar", "$", 2)
    private val bob = Currency("BOB", "Boliviano", "Bs", 2)
    private val pair = CurrencyPair.directed("pair-usd-bob", "USD", "BOB")
    private val cfg = PairConfiguration(pairId = "pair-usd-bob")
    private val rate = ExchangeRate(
        id = "r1", pairId = "pair-usd-bob",
        buy = BigDecimal("6.95"), sell = BigDecimal("7.00"),
        validFrom = now - 60_000, validUntil = null,
        publishedAt = now - 60_000, publishedBy = "test",
    )

    private fun input(
        type: CommercialType = CommercialType.COMPRA,
        source: Currency? = usd,
        target: Currency? = bob,
        p: CurrencyPair? = pair,
        c: PairConfiguration? = cfg,
        r: ExchangeRate? = rate,
        dest: Boolean = true,
        amount: Money? = Money.of("USD", "100"),
    ) = AvailabilityEvaluator.Input(type, source, target, p, c, r, dest, amount, now)

    private fun dims(issues: List<AvailabilityEvaluator.Issue>) =
        issues.map { it.dimension }.toSet()

    @Test
    fun `operacion completa disponible sin issues`() {
        assertTrue(AvailabilityEvaluator.evaluate(input()).isEmpty())
    }

    @Test
    fun `sin tasa vigente reporta TASA_VIGENTE`() {
        val issues = AvailabilityEvaluator.evaluate(input(r = null))
        assertEquals(setOf(AvailabilityEvaluator.Dimension.TASA_VIGENTE), dims(issues))
    }

    @Test
    fun `sin destino compatible reporta DESTINO`() {
        val issues = AvailabilityEvaluator.evaluate(input(dest = false))
        assertEquals(setOf(AvailabilityEvaluator.Dimension.DESTINO), dims(issues))
    }

    @Test
    fun `moneda deshabilitada reporta MONEDA`() {
        val issues = AvailabilityEvaluator.evaluate(input(source = usd.copy(enabled = false)))
        assertTrue(dims(issues).contains(AvailabilityEvaluator.Dimension.MONEDA))
    }

    @Test
    fun `par deshabilitado y direccion apagada reportan PAR y DIRECCION`() {
        val issues = AvailabilityEvaluator.evaluate(
            input(p = pair.copy(enabled = false), c = cfg.copy(buyEnabled = false))
        )
        assertTrue(dims(issues).containsAll(
            setOf(AvailabilityEvaluator.Dimension.PAR, AvailabilityEvaluator.Dimension.DIRECCION)))
    }

    @Test
    fun `venta usa sellEnabled de la configuracion`() {
        val issues = AvailabilityEvaluator.evaluate(
            input(type = CommercialType.VENTA, c = cfg.copy(sellEnabled = false))
        )
        assertEquals(setOf(AvailabilityEvaluator.Dimension.DIRECCION), dims(issues))
    }

    @Test
    fun `limites de monto reportan MONTO`() {
        val c = cfg.copy(
            minOperationAmount = Money.of("USD", "50"),
            maxOperationAmount = Money.of("USD", "500"),
        )
        val below = AvailabilityEvaluator.evaluate(input(c = c, amount = Money.of("USD", "10")))
        assertTrue(dims(below).contains(AvailabilityEvaluator.Dimension.MONTO))
        val above = AvailabilityEvaluator.evaluate(input(c = c, amount = Money.of("USD", "600")))
        assertTrue(dims(above).contains(AvailabilityEvaluator.Dimension.MONTO))
        assertTrue(AvailabilityEvaluator.evaluate(input(c = c, amount = Money.of("USD", "100"))).isEmpty())
    }

    @Test
    fun `fuera de ventana de deposito reporta VENTANA_DEPOSITO`() {
        val c = cfg.copy(depositWindowStartMinute = 0, depositWindowEndMinute = 1,
            depositWindowTimeZone = "UTC")
        // now = 12:00 UTC → fuera de [00:00,01:00)
        val issues = AvailabilityEvaluator.evaluate(input(c = c))
        assertTrue(dims(issues).contains(AvailabilityEvaluator.Dimension.VENTANA_DEPOSITO))
    }
}
