package com.tucambio.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.tucambio.app.domain.model.Money
import com.tucambio.app.ui.components.MoneyDisplay
import com.tucambio.app.ui.components.MoneySize
import com.tucambio.app.ui.components.TcCard
import com.tucambio.app.ui.components.TcKvRow
import com.tucambio.app.ui.components.TcLoading
import com.tucambio.app.ui.components.TcStatusChip
import com.tucambio.app.ui.theme.TcColor
import com.tucambio.app.ui.theme.TcSpacing
import com.tucambio.app.ui.theme.TcType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Componentes compartidos legados (pre-Tc*). Se conservan deprecados hasta
// que cada pantalla migre en su fase de ADOPCION.md; delegan en los
// componentes del design system para no duplicar implementación.
// Mapeo: docs/design-system/COMPONENTS.md §3.

@Deprecated(
    "Usar TcCard + TcSection/TcType.HeadingCompact02 (COMPONENTS.md §3).",
    ReplaceWith("TcCard"),
)
@Composable
fun SectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    TcCard(modifier = modifier.fillMaxWidth()) {
        if (title != null) {
            Text(
                title,
                style = TcType.HeadingCompact02,
                color = TcColor.TextPrimary,
                modifier = Modifier.semantics { heading() },
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
            content()
        }
    }
}

@Deprecated(
    "Usar MoneyDisplay (MoneySize.Medium) conservando «—» para nulo (COMPONENTS.md §3).",
    ReplaceWith("MoneyDisplay"),
)
@Composable
fun MoneyText(money: Money?, modifier: Modifier = Modifier, label: String? = null) {
    if (money == null) {
        Text("—", modifier = modifier, style = TcType.Body01, color = TcColor.TextPrimary)
        return
    }
    Column(modifier) {
        if (label != null) {
            Text(label, style = TcType.Label01, color = TcColor.TextSecondary)
        }
        MoneyDisplay(
            "${money.toPlainString()} ${money.currencyCode}",
            size = MoneySize.Medium,
        )
    }
}

@Deprecated(
    "Usar TcStatusChip con color semántico (COMPONENTS.md §3). G-AUX-03: chip informativo.",
    ReplaceWith("TcStatusChip"),
)
@Composable
fun StatusChip(status: String, label: String? = null) {
    // Mismo criterio que la versión anterior: tono semántico por estado,
    // sin anunciar acción a TalkBack (TcStatusChip es Surface+Text).
    val color = when (status) {
        "FINALIZADA", "VALIDA", "CONFIRMADO", "COMPLETADO", "RESUELTA" -> TcColor.Success
        "RECHAZADA", "CANCELADA", "NO_CONFIRMADO", "OBSERVADA", "ERROR", "DESCARTADA" -> TcColor.Error
        "EXPIRADA" -> TcColor.TextSecondary
        else -> TcColor.Info
    }
    TcStatusChip(label = label ?: status, color = color)
}

@Deprecated("Usar TcKvRow (COMPONENTS.md §3).", ReplaceWith("TcKvRow"))
@Composable
fun KvRow(label: String, value: String, modifier: Modifier = Modifier) {
    TcKvRow(label, value, modifier)
}

@Deprecated(
    "Usar Text con TcColor.Error/TcType.HelperText01 o TcErrorState (COMPONENTS.md §3).",
    ReplaceWith("Text"),
)
@Composable
fun ErrorText(message: String?) {
    if (!message.isNullOrBlank()) {
        Text(message, color = TcColor.Error, style = TcType.HelperText01)
    }
}

@Deprecated("Usar TcLoading (COMPONENTS.md §3).", ReplaceWith("TcLoading"))
@Composable
fun LoadingBox() {
    TcLoading()
}

fun formatInstant(millis: Long): String =
    SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(millis))

fun formatMoneyShort(m: Money): String = "${m.toPlainString()} ${m.currencyCode}"
