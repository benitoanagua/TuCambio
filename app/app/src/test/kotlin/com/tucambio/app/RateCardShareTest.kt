package com.tucambio.app

import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import com.tucambio.app.domain.model.ChannelType
import com.tucambio.app.domain.model.CommercialType
import com.tucambio.app.domain.model.CurrencyPair
import com.tucambio.app.domain.model.Destination
import com.tucambio.app.domain.model.DestinationDirection
import com.tucambio.app.domain.model.ExchangeRate
import com.tucambio.app.share.publicRateCard
import com.tucambio.app.share.renderRateCard
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

/** ADR-040: tarjeta de tasa compartible — contenido completo y render PNG. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RateCardShareTest {

    private val pair = CurrencyPair(
        id = "pair-1", baseCurrencyCode = "USD", quoteCurrencyCode = "BOB",
        enabled = true,
    )
    private val rate = ExchangeRate(
        id = "rate-1", pairId = "pair-1",
        buy = BigDecimal("6.91"), sell = BigDecimal("6.95"),
        validFrom = 1_700_000_000_000L, validUntil = null,
        publishedAt = 1_700_000_000_000L, publishedBy = "admin",
    )
    private val deposit = Destination(
        id = "dst-1", label = "Banco Demo", institution = "Banco Demo",
        currencyCode = "USD", channelType = ChannelType.BANK_TRANSFER,
        accountHolder = "TuCambio SA", accountNumber = "001-123456-7",
        walletAddress = null, qrPayload = null,
        verificationMethod = null, direction = DestinationDirection.DEPOSITO,
        validFrom = 1_600_000_000_000L, validUntil = null,
        createdBy = "admin", createdAt = 1_600_000_000_000L,
    )

    @Test
    fun `compra usa tasa buy y deposita la moneda base`() {
        val card = publicRateCard(pair, rate, CommercialType.COMPRA, deposit)
        assertEquals(BigDecimal("6.91"), card.rate)
        assertEquals("USD", card.depositCurrency)
        assertEquals("BOB", card.receiveCurrency)
        assertEquals("USD → BOB", card.directionLabel)
    }

    @Test
    fun `venta usa tasa sell y deposita la moneda quote`() {
        val card = publicRateCard(pair, rate, CommercialType.VENTA, deposit)
        assertEquals(BigDecimal("6.95"), card.rate)
        assertEquals("BOB", card.depositCurrency)
        assertEquals("USD", card.receiveCurrency)
        assertEquals("BOB → USD", card.directionLabel)
    }

    @Test
    fun `render produce PNG válido en caché y limpia tarjetas previas`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val card = publicRateCard(pair, rate, CommercialType.COMPRA, deposit)
        val file = renderRateCard(context, card)
        assertTrue(file.exists() && file.length() > 0)
        val bitmap = BitmapFactory.decodeFile(file.absolutePath)
        assertNotNull(bitmap)
        assertEquals(1200, bitmap!!.width)
        assertEquals(1400, bitmap.height)
        bitmap.recycle()
        // Segunda renderización reemplaza la anterior (sin acumulación).
        renderRateCard(context, card)
        val cards = java.io.File(context.cacheDir, "share")
            .listFiles { f -> f.name.startsWith("rate-card-") }
        assertEquals(1, cards?.size)
    }

    @Test
    fun `sin canal de depósito la tarjeta igual incluye tasa y vigencia`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val card = publicRateCard(pair, rate, CommercialType.VENTA, null)
        val file = renderRateCard(context, card)
        assertTrue(file.exists() && file.length() > 0)
    }
}
