package com.tucambio.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.tucambio.app.R
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.tucambio.app.ui.theme.TcColor
import com.tucambio.app.ui.theme.TcSpacing
import com.tucambio.app.ui.theme.TcTypography

/** Sentido de la tasa mostrado por [TcExchangeRateCard]. Categoría, no estado. */
enum class TcRateDirection(val label: String) {
    COMPRA("Compra"),
    VENTA("Venta"),
}

/**
 * Tarjeta canónica de tasa (COMPONENTS.md §2): contenedor de categoría Compra/Venta, dirección del
 * par, importe en Mono tabular, subtítulo de vigencia y estado opcional.
 */
@Composable
fun TcExchangeRateCard(
    rate: String,
    label: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    containerColor: Color? = null,
    contentColor: Color? = null,
    direction: TcRateDirection? = null,
    pairDirection: String? = null,
    validFromText: String? = null,
    validUntilText: String? = null,
    publishedBy: String? = null,
    statusText: String? = null,
    compact: Boolean = false,
) {
    val resolvedContainer = containerColor ?: when (direction) {
        TcRateDirection.COMPRA -> TcColor.CompraContainer
        TcRateDirection.VENTA -> TcColor.VentaContainer
        null -> TcColor.SuperficiePrimaria
    }
    val resolvedContent = contentColor ?: when (direction) {
        TcRateDirection.COMPRA -> TcColor.OnCompraContainer
        TcRateDirection.VENTA -> TcColor.OnVentaContainer
        null -> TcColor.TextPrimary
    }
    val accent = when (direction) {
        TcRateDirection.COMPRA -> TcColor.CompraAccent
        TcRateDirection.VENTA -> TcColor.VentaAccent
        null -> TcColor.PrimaryAction
    }
    TcCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        containerColor = resolvedContainer,
        contentColor = resolvedContent,
        contentPadding = PaddingValues(if (compact) TcSpacing.MD else TcSpacing.LG),
        borderColorOverride = accent.copy(alpha = 0.55f),
    ) {
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(if (compact) TcSpacing.SM else TcSpacing.MD),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TcSpacing.SM),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        direction?.let {
                            stringResource(if (it == TcRateDirection.COMPRA) R.string.compra else R.string.venta)
                        } ?: label,
                        style = if (compact) TcTypography.LabelLarge else TcTypography.TitleMedium,
                        color = resolvedContent,
                    )
                    pairDirection?.let {
                        Text(it, style = TcTypography.LabelSmall, color = resolvedContent.copy(alpha = 0.78f))
                    }
                }
                statusText?.let { Text(it, style = TcTypography.LabelSmall, color = resolvedContent) }
                trailing?.invoke()
            }
            MoneyDisplay(
                text = rate,
                color = resolvedContent,
                size = if (compact) MoneySize.Medium else MoneySize.Large,
            )
            subtitle?.let {
                Text(it, style = TcTypography.BodySmall, color = resolvedContent.copy(alpha = 0.78f))
            }
            if (!compact && (validFromText != null || validUntilText != null || publishedBy != null)) {
                Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.XXS)) {
                    validFromText?.let {
                        Text(stringResource(R.string.vigente_desde_corta, it), style = TcTypography.Metadata, color = resolvedContent.copy(alpha = 0.82f))
                    }
                    validUntilText?.let {
                        Text(stringResource(R.string.valida_hasta_corta, it), style = TcTypography.Metadata, color = resolvedContent.copy(alpha = 0.82f))
                    }
                    publishedBy?.let {
                        Text(stringResource(R.string.publicada_por_corta, it), style = TcTypography.Metadata, color = resolvedContent.copy(alpha = 0.82f))
                    }
                }
            }
        }
    }
}
