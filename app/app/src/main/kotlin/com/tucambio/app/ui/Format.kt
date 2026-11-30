package com.tucambio.app.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Formateo de instantes para UI (antes vivía en Components.kt). */
fun formatInstant(millis: Long): String =
    SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(millis))

/** Importe corto con código de moneda: "1234.56 USD". */
fun formatMoneyShort(m: com.tucambio.app.domain.model.Money): String =
    "${m.toPlainString()} ${m.currencyCode}"
