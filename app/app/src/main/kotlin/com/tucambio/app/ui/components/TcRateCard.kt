package com.tucambio.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.tucambio.app.domain.model.ExchangeRate
import com.tucambio.app.ui.formatInstant
import com.tucambio.app.ui.theme.TcColor
import com.tucambio.app.ui.theme.TcSpacing
import com.tucambio.app.ui.theme.TcType
import com.tucambio.app.ui.theme.TcTypography
import androidx.compose.ui.res.stringResource
import com.tucambio.app.R

/**
 * Tarjeta de tasa histórica de un par (COMPONENTS.md §2, Fase 5):
 * compra/venta con `TcTypography.Rate` (Mono tabular), ventana de
 * vigencia `[validFrom, validUntil)` y chip "Vigente" cuando aplica.
 * La publicación solo se ofrece para pares habilitados (RatesScreen).
 */
@Composable
fun TcRateCard(
    rate: ExchangeRate,
    pairLabel: String,
    vigente: Boolean,
    modifier: Modifier = Modifier,
) {
    TcCard(modifier = modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(pairLabel, style = TcType.Heading01, color = TcColor.TextPrimary)
                if (vigente) {
                    TcStatusChip(label = stringResource(R.string.vigente), color = TcColor.Success)
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.compra), style = TcType.Body01, color = TcColor.TextSecondary)
                Text(rate.buy.toPlainString(), style = TcTypography.Rate, color = TcColor.TextPrimary)
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.venta), style = TcType.Body01, color = TcColor.TextSecondary)
                Text(rate.sell.toPlainString(), style = TcTypography.Rate, color = TcColor.TextPrimary)
            }
            Text(
                "${formatInstant(rate.validFrom)} → ${rate.validUntil?.let { formatInstant(it) } ?: "abierta"}",
                style = TcType.Label01,
                color = TcColor.TextSecondary,
            )
        }
    }
}

