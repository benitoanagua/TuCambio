package com.tucambio.app.domain.service

import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.regex.Pattern

/**
 * Extracción estructurada del texto OCR (D12/ADR-012): monto, fecha,
 * referencia e institución como SUGERENCIAS editables. Reglas
 * deterministas y 100 % locales; todo resultado es null si no hay
 * coincidencia clara — nunca se inventa un dato. Nada aquí confirma ni
 * modifica un movimiento.
 */
object OcrSuggestions {

    data class Suggestions(
        val amount: BigDecimal?,
        val currencyCode: String?,
        val dateIso: String?,
        val reference: String?,
        val institution: String?,
        /** Nombre del remitente/ordenante declarado en el comprobante, si existe. */
        val senderName: String?,
    ) {
        val isEmpty: Boolean
            get() = amount == null && dateIso == null &&
                reference == null && institution == null && senderName == null
    }

    private val AMOUNT = Pattern.compile(
        "(?i)(?:([A-Z]{3}|\\$|Bs\\.?|€|£)\\s*)?([0-9]{1,3}(?:[.,][0-9]{3})*(?:[.,][0-9]{1,2})|[0-9]+[.,][0-9]{1,2}|[0-9]+)"
    )
    private val DATE_DMY = Pattern.compile("\\b(\\d{1,2})[/-](\\d{1,2})[/-](\\d{4})\\b")
    private val DATE_ISO = Pattern.compile("\\b(\\d{4})-(\\d{2})-(\\d{2})\\b")
    private val REFERENCE = Pattern.compile("\\b(?=[A-Z0-9-]*\\d)(?=[A-Z0-9-]*[A-Z])[A-Z0-9][A-Z0-9-]{4,}\\b")
    private val INSTITUTION_HINT = Pattern.compile(
        "(?i)\\b(banco|bank|bancor|bcp|bnb|gtb|bac|solicitud|transferencia|yape|plin|pagos|qr| billetera|wallet)\\b"
    )
    private val SENDER_LABEL = Pattern.compile(
        "(?im)^\\s*(?:de|ordenante|remitente|pagador|emisor|from|sender|originante)\\s*[:\\-–—]\\s*(\\S.*)$"
    )

    private val SYMBOL_CURRENCY = mapOf(
        "$" to "USD", "Bs" to "BOB", "Bs." to "BOB", "€" to "EUR", "£" to "GBP",
    )

    fun parse(text: String): Suggestions {
        if (text.isBlank()) return Suggestions(null, null, null, null, null, null)

        val amount = firstAmount(text)
        val currency = firstCurrency(text)
        val date = firstDate(text)
        val reference = firstReference(text)
        val institution = firstInstitution(text)
        val sender = firstSenderName(text)

        return Suggestions(amount?.first, currency, date, reference, institution, sender)
    }

    /** Primer número con formato monetario y su moneda adyacente si existe. */
    private fun firstAmount(text: String): Pair<BigDecimal, String?>? {
        val m = AMOUNT.matcher(text)
        while (m.find()) {
            val raw = m.group(2) ?: continue
            val normalized = normalizeAmount(raw)
            val value = runCatching { BigDecimal(normalized) }.getOrNull() ?: continue
            if (value.signum() <= 0) continue
            val symbol = m.group(1)
            val code = when {
                symbol != null && symbol.length == 3 && symbol.all { it.isLetter() } -> symbol.uppercase()
                symbol != null -> SYMBOL_CURRENCY[symbol.trimEnd('.')] ?: SYMBOL_CURRENCY[symbol]
                else -> null
            }
            return value to code
        }
        return null
    }

    /**
     * Normaliza separadores: "1.250,50"→1250.50, "250.00"→250.00,
     * "1,250.50"→1250.50, "1234"→1234. La última separación con 1-2
     * decimales es el decimal; el resto son miles.
     */
    private fun normalizeAmount(raw: String): String {
        val lastDot = raw.lastIndexOf('.')
        val lastComma = raw.lastIndexOf(',')
        return when {
            lastDot >= 0 && lastComma >= 0 ->
                if (lastComma > lastDot) raw.replace(".", "").replace(",", ".")
                else raw.replace(",", "")
            lastComma >= 0 -> raw.replace(",", ".")
            else -> {
                val decimals = raw.length - lastDot - 1
                if (lastDot >= 0 && decimals in 1..2 && raw.indexOf('.') == lastDot)
                    raw // un solo punto con 1-2 decimales = decimal
                else raw.replace(".", "")
            }
        }
    }

    /** Moneda: la adyacente al monto o un código ISO suelto en el texto. */
    private fun firstCurrency(text: String): String? {
        val adj = firstAmount(text)?.second
        if (adj != null) return adj
        val m = Pattern.compile("\\b(USD|BOB|EUR|ARS|GBP|BRL|MXN|PEN|CLP|COP|PYG|UYU|VES)\\b")
            .matcher(text)
        return if (m.find()) m.group(1) else null
    }

    private fun firstDate(text: String): String? {
        DATE_ISO.matcher(text).let { m ->
            if (m.find()) return runCatching {
                LocalDate.of(m.group(1)!!.toInt(), m.group(2)!!.toInt(), m.group(3)!!.toInt())
                    .format(DateTimeFormatter.ISO_LOCAL_DATE)
            }.getOrNull()
        }
        val dmy = DATE_DMY.matcher(text)
        if (dmy.find()) {
            return runCatching {
                LocalDate.of(dmy.group(3)!!.toInt(), dmy.group(2)!!.toInt(), dmy.group(1)!!.toInt())
                    .format(DateTimeFormatter.ISO_LOCAL_DATE)
            }.getOrNull()
        }
        return null
    }

    /** Referencia: token alfanumérico largo con al menos una letra y un dígito. */
    private fun firstReference(text: String): String? {
        val m = REFERENCE.matcher(text)
        var best: String? = null
        while (m.find()) {
            val token = m.group()
            if (token.length >= 6 && !token.matches(Regex("\\d+"))) {
                if (best == null || token.length > best!!.length) best = token
            }
        }
        return best
    }

    /**
     * Nombre del remitente declarado: primera línea con etiqueta conocida
     * ("De:", "Ordenante:", "Remitente:", "From:"…). null si el
     * comprobante no lo declara — la UI avisa y el campo queda opcional.
     */
    private fun firstSenderName(text: String): String? {
        val m = SENDER_LABEL.matcher(text)
        return if (m.find()) m.group(1)?.trim()?.take(80)?.takeIf { it.isNotEmpty() } else null
    }

    /** Institución: primera línea con pista bancaria conocida, o null. */
    private fun firstInstitution(text: String): String? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        for (line in lines.take(5)) {
            val m = INSTITUTION_HINT.matcher(line)
            if (m.find()) {
                // Devuelve la línea completa recortada como sugerencia editable.
                return line.take(60)
            }
        }
        return null
    }
}
