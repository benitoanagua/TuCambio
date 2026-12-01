package com.tucambio.app

import com.tucambio.app.domain.model.*
import com.tucambio.app.domain.service.ExchangeCalculator
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant

class MoneyTest {

    @Test
    fun `suma y resta exactas sin double`() {
        val a = Money.of("USD", "0.10")
        val b = Money.of("USD", "0.20")
        assertEquals("0.3", (a + b).toPlainString())
    }

    @Test
    fun `no permite operar monedas distintas`() {
        try {
            Money.of("USD", "1") + Money.of("EUR", "1")
            fail("debió fallar")
        } catch (e: IllegalArgumentException) { }
    }

    @Test
    fun `redondeo a precision de moneda`() {
        val m = Money.of("JPY", "100.4")
        assertEquals("100", m.roundTo(0).toPlainString())
    }


    @Test
    fun `acepta escalas desde cero hasta dieciocho`() {
        for (scale in 0..Money.MAX_SCALE) {
            val amount = BigDecimal.ONE.setScale(scale)
            val money = Money.of("XAU", amount)
            assertEquals(scale, money.amount.scale())
            assertEquals(0, amount.compareTo(money.amount))
        }
    }

    @Test
    fun `rechaza escala superior a dieciocho cuando tiene precision real`() {
        try {
            Money.of("USD", BigDecimal("0.0000000000000000001"))
            fail("debió rechazar precisión superior a MAX_SCALE")
        } catch (e: IllegalArgumentException) { }
    }

    @Test
    fun `division por cero se rechaza`() {
        try {
            Money.of("USD", "1") / BigDecimal.ZERO
            fail("debió rechazar división por cero")
        } catch (e: IllegalArgumentException) { }
    }


    @Test
    fun `comparacion por moneda`() {
        assertTrue(Money.of("USD", "2") > Money.of("USD", "1.99"))
    }
}

class ExchangeCalculatorTest {

    private val pair = CurrencyPair.directed("p1", "USD", "BOB")
    private val rate = ExchangeRate(
        id = "r1", pairId = "p1",
        buy = BigDecimal("6.95"), sell = BigDecimal("7.00"),
        validFrom = 0, validUntil = null, publishedAt = 0, publishedBy = "t",
    )

    @Test
    fun `base a quote multiplica por buy`() {
        val result = ExchangeCalculator.convert(
            Money.of("USD", "100"), pair, rate, 2, RoundingMode.HALF_EVEN)
        assertEquals("BOB", result.currencyCode)
        assertEquals("695.00", result.amount.setScale(2).toPlainString())
    }

    @Test
    fun `quote a base divide por sell`() {
        val result = ExchangeCalculator.convert(
            Money.of("BOB", "700"), pair, rate, 2, RoundingMode.HALF_EVEN)
        assertEquals("USD", result.currencyCode)
        assertEquals("100.00", result.amount.setScale(2).toPlainString())
    }


    @Test
    fun `division quote a base conserva precisión antes del redondeo final`() {
        val result = ExchangeCalculator.convert(
            Money.of("BOB", "1"), pair, rate, 18, RoundingMode.HALF_EVEN)
        assertEquals("USD", result.currencyCode)
        assertEquals(0, BigDecimal("1").divide(BigDecimal("7.00"), 18, RoundingMode.HALF_EVEN)
            .compareTo(result.amount))
        assertEquals(18, result.amount.scale())
    }

    @Test
    fun `par invertido opera en ambas direcciones con su propia convención`() {
        val inversePair = CurrencyPair.directed("p-inverse", "BOB", "USD")
        val inverseRate = ExchangeRate(
            id = "r-inverse", pairId = inversePair.id,
            buy = BigDecimal("0.142857142857"), sell = BigDecimal("0.144092219020"),
            validFrom = 0, validUntil = null, publishedAt = 0, publishedBy = "test",
        )

        val baseToQuote = ExchangeCalculator.convert(
            Money.of("BOB", "700"), inversePair, inverseRate, 2, RoundingMode.HALF_EVEN)
        val quoteToBase = ExchangeCalculator.convert(
            Money.of("USD", "100"), inversePair, inverseRate, 2, RoundingMode.HALF_EVEN)

        assertEquals("USD", baseToQuote.currencyCode)
        assertEquals(0, BigDecimal("100.00").compareTo(baseToQuote.amount))
        assertEquals("BOB", quoteToBase.currencyCode)
        assertEquals(0, BigDecimal("694.00").compareTo(quoteToBase.amount))
    }

    @Test
    fun `rechaza tasa de otro par antes de calcular`() {
        val otherPair = CurrencyPair.directed("other", "EUR", "BOB")
        try {
            ExchangeCalculator.convert(
                Money.of("USD", "1"), otherPair, rate, 2, RoundingMode.HALF_EVEN)
            fail("debió rechazar una tasa que pertenece a otro par")
        } catch (e: IllegalArgumentException) { }
    }

    @Test
    fun `redondeo de division no exacta se aplica solo en moneda destino`() {
        val result = ExchangeCalculator.convert(
            Money.of("BOB", "1"), pair, rate, 2, RoundingMode.HALF_EVEN)
        assertEquals("0.14", result.amount.toPlainString())
    }


    @Test
    fun `division no exacta conserva precision antes del redondeo destino`() {
        val result = ExchangeCalculator.convert(
            Money.of("BOB", "1"), pair, rate, 18, RoundingMode.HALF_EVEN)
        val expected = BigDecimal("1").divide(
            BigDecimal("7.00"), Money.MAX_SCALE, RoundingMode.HALF_EVEN)
        assertEquals("USD", result.currencyCode)
        assertEquals(0, expected.compareTo(result.amount))
        assertEquals(Money.MAX_SCALE, result.amount.scale())
    }

    @Test
    fun `par invertido conserva semantica base quote explicita`() {
        val inversePair = CurrencyPair.directed("p-inverse", "BOB", "USD")
        val inverseRate = ExchangeRate(
            id = "r-inverse", pairId = inversePair.id,
            buy = BigDecimal("0.142857142857"), sell = BigDecimal("0.144092219020"),
            validFrom = 0, validUntil = null, publishedAt = 0, publishedBy = "test",
        )
        val baseToQuote = ExchangeCalculator.convert(
            Money.of("BOB", "700"), inversePair, inverseRate, 2, RoundingMode.HALF_EVEN)
        val quoteToBase = ExchangeCalculator.convert(
            Money.of("USD", "100"), inversePair, inverseRate, 2, RoundingMode.HALF_EVEN)
        assertEquals("USD", baseToQuote.currencyCode)
        assertEquals(0, BigDecimal("100.00").compareTo(baseToQuote.amount))
        assertEquals("BOB", quoteToBase.currencyCode)
        assertEquals(0, BigDecimal("694.00").compareTo(quoteToBase.amount))
    }

    @Test
    fun `rechaza tasa que pertenece a otro par`() {
        val otherPair = CurrencyPair.directed("other", "EUR", "BOB")
        try {
            ExchangeCalculator.convert(
                Money.of("USD", "1"), otherPair, rate, 2, RoundingMode.HALF_EVEN)
            fail("debió rechazar una tasa que pertenece a otro par")
        } catch (e: IllegalArgumentException) { }
    }

    @Test
    fun `precision cero a dieciocho respeta escala destino configurada`() {
        for (scale in 0..Money.MAX_SCALE) {
            val result = ExchangeCalculator.convert(
                Money.of("USD", "1"), pair, rate, scale, RoundingMode.HALF_EVEN)
            assertEquals("BOB", result.currencyCode)
            assertEquals(scale, result.amount.scale())
        }
    }

    @Test
    fun `redondeo de division no exacta se realiza en destino`() {
        val result = ExchangeCalculator.convert(
            Money.of("BOB", "1"), pair, rate, 2, RoundingMode.HALF_EVEN)
        assertEquals(0, BigDecimal("0.14").compareTo(result.amount))
    }

    @Test
    fun `rechaza moneda fuera del par`() {
        try {
            ExchangeCalculator.convert(Money.of("EUR", "1"), pair, rate, 2, RoundingMode.HALF_EVEN)
            fail("debió fallar")
        } catch (e: IllegalArgumentException) { }
    }

    @Test
    fun `precision cero para JPY`() {
        val p = CurrencyPair.directed("p2", "USD", "JPY")
        val r = rate.copy(id = "r2", pairId = "p2", buy = BigDecimal("150.25"), sell = BigDecimal("150.75"))
        val result = ExchangeCalculator.convert(Money.of("USD", "10"), p, r, 0, RoundingMode.HALF_EVEN)
        // 1502.5 con HALF_EVEN → 1502 (el dígito par gana)
        assertEquals("1502", result.amount.stripTrailingZeros().toPlainString())
    }
}

class OperationStatusTest {

    @Test
    fun `transiciones validas del ciclo`() {
        assertTrue(OperationStatus.BORRADOR.canTransitionTo(OperationStatus.PENDIENTE))
        assertTrue(OperationStatus.PENDIENTE.canTransitionTo(OperationStatus.EN_VERIFICACION))
        assertTrue(OperationStatus.EN_VERIFICACION.canTransitionTo(OperationStatus.PENDIENTE_LIQUIDACION))
        assertTrue(OperationStatus.EN_VERIFICACION.canTransitionTo(OperationStatus.RECHAZADA))
        assertTrue(OperationStatus.PENDIENTE_LIQUIDACION.canTransitionTo(OperationStatus.EN_LIQUIDACION))
        assertTrue(OperationStatus.EN_LIQUIDACION.canTransitionTo(OperationStatus.FINALIZADA))
    }

    @Test
    fun `transiciones invalidas rechazadas`() {
        assertFalse(OperationStatus.BORRADOR.canTransitionTo(OperationStatus.FINALIZADA))
        assertFalse(OperationStatus.PENDIENTE.canTransitionTo(OperationStatus.EN_LIQUIDACION))
        assertFalse(OperationStatus.FINALIZADA.canTransitionTo(OperationStatus.PENDIENTE))
        assertFalse(OperationStatus.CANCELADA.canTransitionTo(OperationStatus.PENDIENTE))
    }

    @Test
    fun `estados terminales`() {
        assertTrue(OperationStatus.FINALIZADA.isTerminal())
        assertTrue(OperationStatus.CANCELADA.isTerminal())
        assertTrue(OperationStatus.EXPIRADA.isTerminal())
        assertTrue(OperationStatus.RECHAZADA.isTerminal())
        assertFalse(OperationStatus.PENDIENTE.isTerminal())
    }
}

class MovementStatusTest {

    @Test
    fun `confirmado es inmutable`() {
        val m = Movement(
            id = "m1", currencyCode = "USD", amount = Money.of("USD", "10"),
            direction = MovementDirection.INGRESO, effectiveAt = 1L,
            institution = null, reference = null, accountLabel = null,
            operationId = null, operationRole = null,
            status = MovementStatus.CONFIRMADO, verifiedAt = 1L, verifiedBy = "u",
            notes = null, createdBy = "u", createdAt = 1L, idempotencyKey = null,
        )
        assertFalse(m.canBeModified)
        assertFalse(m.canAssociate())
    }

    @Test
    fun `declarado puede verificarse y asociarse`() {
        val m = Movement(
            id = "m2", currencyCode = "USD", amount = Money.of("USD", "10"),
            direction = MovementDirection.INGRESO, effectiveAt = 1L,
            institution = null, reference = null, accountLabel = null,
            operationId = null, operationRole = null,
            status = MovementStatus.DECLARADO, verifiedAt = null, verifiedBy = null,
            notes = null, createdBy = "u", createdAt = 1L, idempotencyKey = null,
        )
        assertTrue(m.canBeModified)
        assertTrue(m.canAssociate())
        assertTrue(m.canTransitionTo(MovementStatus.CONFIRMADO))
        assertTrue(m.canTransitionTo(MovementStatus.EN_VERIFICACION))
        assertFalse(m.canTransitionTo(MovementStatus.DECLARADO))
    }
}

class ExchangeRateTest {

    @Test
    fun `ventana semiabierta`() {
        val r = ExchangeRate("r", "p", BigDecimal.ONE, BigDecimal.ONE, 100L, 200L, 0, "t")
        assertTrue(r.isValidAt(100L))
        assertTrue(r.isValidAt(199L))
        assertFalse(r.isValidAt(200L)) // el borde superior pertenece a la siguiente tasa
        assertFalse(r.isValidAt(99L))
    }

    @Test
    fun `tasas deben ser positivas`() {
        try {
            ExchangeRate("r", "p", BigDecimal.ZERO, BigDecimal.ONE, 0, null, 0, "t")
            fail("debió fallar")
        } catch (e: IllegalArgumentException) { }
    }
}

class EvidenceStatusTest {

    @Test
    fun `ciclo de revision`() {
        fun ev(status: EvidenceReviewStatus) = Evidence(
            id = "e", kind = EvidenceKind.COMPROBANTE_BANCARIO, fileName = "f.png",
            mimeType = "image/png", sizeBytes = 10, sha256 = "a".repeat(64),
            storagePath = "p", reviewStatus = status, operationId = null, movementId = null,
            notes = null, uploadedBy = "u", uploadedAt = 0, reviewedBy = null,
            reviewedAt = null, reviewNote = null,
        )
        assertTrue(ev(EvidenceReviewStatus.PRESENTADA).canTransitionTo(EvidenceReviewStatus.EN_REVISION))
        assertTrue(ev(EvidenceReviewStatus.EN_REVISION).canTransitionTo(EvidenceReviewStatus.VALIDA))
        assertTrue(ev(EvidenceReviewStatus.EN_REVISION).canTransitionTo(EvidenceReviewStatus.OBSERVADA))
        assertFalse(ev(EvidenceReviewStatus.VALIDA).canTransitionTo(EvidenceReviewStatus.EN_REVISION))
        assertFalse(ev(EvidenceReviewStatus.PRESENTADA).canTransitionTo(EvidenceReviewStatus.VALIDA))
    }
}

class RoleCapabilitiesTest {

    @Test
    fun `admin tiene todo`() {
        assertEquals(Capability.entries.toSet(), RoleCapabilities.of(Role.ADMIN))
    }

    @Test
    fun `socio solo opera lo propio`() {
        val caps = RoleCapabilities.of(Role.SOCIO)
        assertTrue(caps.contains(Capability.OPERAR))
        assertFalse(caps.contains(Capability.VERIFICAR))
        assertFalse(caps.contains(Capability.ADMINISTRAR))
        assertFalse(caps.contains(Capability.GESTIONAR_TASAS))
    }

    @Test
    fun `operaciones verifica y liquida pero no administra`() {
        val caps = RoleCapabilities.of(Role.OPERACIONES)
        assertTrue(caps.contains(Capability.VERIFICAR))
        assertTrue(caps.contains(Capability.LIQUIDAR))
        assertFalse(caps.contains(Capability.ADMINISTRAR))
    }
}

class CurrencyPairTest {

    @Test
    fun `par canonico ignora orden`() {
        val p1 = CurrencyPair.directed("a", "USD", "BOB")
        val p2 = CurrencyPair.directed("b", "BOB", "USD")
        assertEquals(p1.canonicalKey, p2.canonicalKey)
        assertEquals("USD", p1.other("BOB"))
        assertEquals("BOB", p1.other("USD"))
    }

    @Test
    fun `rechaza misma moneda`() {
        try {
            CurrencyPair.directed("x", "USD", "USD")
            fail("debió fallar")
        } catch (e: IllegalArgumentException) { }
    }
}


class DepositWindowTest {
    @Test
    fun configuredWindowUsesTimezoneAndHalfOpenBounds() {
        val window = PairConfiguration(
            pairId = "pair-window",
            depositWindowStartMinute = 9 * 60,
            depositWindowEndMinute = 17 * 60,
            depositWindowTimeZone = "UTC",
        )
        assertTrue(window.isWithinDepositWindow(Instant.parse("2026-11-28T12:30:00Z").toEpochMilli()))
        assertFalse(window.isWithinDepositWindow(Instant.parse("2026-11-28T17:00:00Z").toEpochMilli()))
    }

    @Test
    fun overnightWindowAndUnrestrictedDefaultsWork() {
        val overnight = PairConfiguration(
            pairId = "pair-night",
            depositWindowStartMinute = 22 * 60,
            depositWindowEndMinute = 6 * 60,
            depositWindowTimeZone = "UTC",
        )
        assertTrue(overnight.isWithinDepositWindow(Instant.parse("2026-11-28T02:00:00Z").toEpochMilli()))
        assertFalse(overnight.isWithinDepositWindow(Instant.parse("2026-11-28T12:00:00Z").toEpochMilli()))
        assertTrue(PairConfiguration(pairId = "pair-open").isWithinDepositWindow(0))
    }
}


class CajaClosingWindowTest {
    private fun closing(reopenWindowEndsAt: Long?, reopenedAt: Long? = null) = CajaClosing(
        id = "caja-1", closedBy = "admin", closedAt = 1_000L,
        balancesSnapshot = "", note = null, reopenWindowEndsAt = reopenWindowEndsAt,
        reopenedAt = reopenedAt,
    )

    @Test
    fun `ventana de gracia permite reabrir solo dentro del plazo`() {
        val c = closing(reopenWindowEndsAt = 31 * 60_000L)
        assertTrue(c.canReopenAt(30 * 60_000L))
        assertTrue(c.canReopenAt(31 * 60_000L))
        assertFalse(c.canReopenAt(31 * 60_000L + 1))
    }

    @Test
    fun `sin ventana o ya reabierto no permite reapertura`() {
        assertFalse(closing(reopenWindowEndsAt = null).canReopenAt(0))
        assertFalse(closing(reopenWindowEndsAt = 60_000L, reopenedAt = 1L).canReopenAt(0))
    }
}
