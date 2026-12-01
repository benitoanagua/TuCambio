package com.tucambio.app.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.content.FileProvider
import com.tucambio.app.domain.model.CommercialType
import com.tucambio.app.domain.model.CurrencyPair
import com.tucambio.app.domain.model.Destination
import com.tucambio.app.domain.model.ExchangeRate
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tarjeta de tasa compartible (ADR-040, paridad U5/M16 del origen).
 *
 * La imagen se genera en memoria y se escribe solo en `cacheDir`:
 * nunca se versiona ni persiste como artefacto. Contiene todo lo
 * necesario para que un tercero deposite: dirección de la operación,
 * tasa, vigencia y datos del canal de depósito.
 */
data class PublicRateCard(
    val operation: CommercialType,
    val pairBase: String,
    val pairQuote: String,
    /** Tasa de la dirección: `buy` para COMPRA, `sell` para VENTA. */
    val rate: BigDecimal,
    val validFrom: Long,
    val validUntil: Long?,
    /** Canal de depósito en la moneda que el cliente entrega; puede ser null. */
    val deposit: Destination?,
) {
    /** Moneda que el cliente deposita: base en COMPRA, quote en VENTA. */
    val depositCurrency: String
        get() = if (operation == CommercialType.COMPRA) pairBase else pairQuote

    /** Moneda que el cliente recibe. */
    val receiveCurrency: String
        get() = if (operation == CommercialType.COMPRA) pairQuote else pairBase

    /** "BASE → QUOTE" para COMPRA; invertido para VENTA. */
    val directionLabel: String
        get() = if (operation == CommercialType.COMPRA) "$pairBase → $pairQuote"
            else "$pairQuote → $pairBase"
}

/** Construye la tarjeta pública a partir del par y la tasa vigente. */
fun publicRateCard(
    pair: CurrencyPair,
    rate: ExchangeRate,
    operation: CommercialType,
    deposit: Destination?,
): PublicRateCard = PublicRateCard(
    operation = operation,
    pairBase = pair.baseCurrencyCode,
    pairQuote = pair.quoteCurrencyCode,
    rate = if (operation == CommercialType.COMPRA) rate.buy else rate.sell,
    validFrom = rate.validFrom,
    validUntil = rate.validUntil,
    deposit = deposit,
)

private const val CARD_WIDTH = 1200
private const val CARD_HEIGHT = 1400
private const val MARGIN = 80f

/** Dibuja la tarjeta en memoria y la guarda en caché; devuelve el archivo PNG. */
fun renderRateCard(context: Context, card: PublicRateCard): File {
    val bitmap = Bitmap.createBitmap(CARD_WIDTH, CARD_HEIGHT, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = 56f; isFakeBoldText = true
        }
        val operationPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (card.operation == CommercialType.COMPRA) 0xFF0F6CBD.toInt() else 0xFFB45309.toInt()
            textSize = 72f; isFakeBoldText = true
        }
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY; textSize = 40f
        }
        val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY; textSize = 32f
        }
        val ratePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = 96f; isFakeBoldText = true
        }
        val section = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = 44f; isFakeBoldText = true
        }

        var y = MARGIN + 56f
        canvas.drawText("TU CAMBIO", MARGIN, y, title); y += 110f
        canvas.drawText(card.operation.label.uppercase(), MARGIN, y, operationPaint); y += 100f
        canvas.drawText(card.directionLabel, MARGIN, y, body); y += 90f
        canvas.drawText(
            "Recibe ${card.receiveCurrency} depositando ${card.depositCurrency}",
            MARGIN, y, body,
        ); y += 130f
        canvas.drawText(card.rate.stripTrailingZeros().toPlainString(), MARGIN, y, ratePaint)
        y += 60f

        val fmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        val vigencia = "Vigente desde ${fmt.format(Date(card.validFrom))}" +
            (card.validUntil?.let { " hasta ${fmt.format(Date(it))}" } ?: " (abierta)")
        canvas.drawText(vigencia.take(52), MARGIN, y, small); y += 80f

        card.deposit?.let { d ->
            canvas.drawText("PARA DEPOSITAR ${d.currencyCode}", MARGIN, y, section); y += 70f
            canvas.drawText("INSTITUCIÓN: ${d.institution.take(34)}", MARGIN, y, body); y += 60f
            d.accountHolder?.let {
                canvas.drawText("TITULAR: ${it.take(34)}", MARGIN, y, body); y += 60f
            }
            d.accountNumber?.let {
                canvas.drawText("CUENTA: ${it.take(40)}", MARGIN, y, body); y += 60f
            }
            d.walletAddress?.let {
                canvas.drawText("BILLETERA: ${it.take(40)}", MARGIN, y, body); y += 60f
            }
            d.qrPayload?.takeIf { it.isNotBlank() }?.let {
                canvas.drawText("QR: ${it.take(48)}", MARGIN, y, small); y += 60f
            }
        } ?: run {
            canvas.drawText("Canal de depósito: consulta en TuCambio", MARGIN, y, body); y += 60f
        }

        canvas.drawText("TuCambio — tipo de cambio referencial", MARGIN, CARD_HEIGHT - 70f, small)

        val directory = File(context.cacheDir, "share").apply { mkdirs() }
        // Limpieza de tarjetas previas: el caché no debe acumular imágenes.
        directory.listFiles { f -> f.name.startsWith("rate-card-") }
            ?.forEach { it.delete() }
        val file = File(directory, "rate-card-${card.operation.name.lowercase()}-${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file
    } finally {
        bitmap.recycle()
    }
}

/** Comparte la tarjeta por cualquier app (chooser del sistema). */
fun shareRateCard(context: Context, card: PublicRateCard) {
    val file = renderRateCard(context, card)
    val uri = FileProvider.getUriForFile(
        context, "${context.packageName}.fileprovider", file,
    )
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Compartir tasa"))
}
