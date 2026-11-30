package com.tucambio.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.tucambio.app.ui.theme.TcBorders
import com.tucambio.app.ui.theme.TcColor
import com.tucambio.app.ui.theme.TcComponentTokens
import com.tucambio.app.ui.theme.TcSpacing
import com.tucambio.app.ui.theme.TcTypography

/**
 * Tarjeta transaccional genérica (paridad `TransactionCard` de
 * Tu-Pago-App): metadata, importe con moneda, chip de estado y fila
 * secundaria opcional. Para entidades de dominio usar
 * [TcOperationCard]/[TcMovementCard].
 */
@Composable
fun TcTransactionCard(
    amount: String,
    statusLabel: String,
    statusColor: Color,
    metadata: String,
    modifier: Modifier = Modifier,
    secondaryAmount: String? = null,
    secondaryAmountColor: Color = TcColor.PrimaryAction,
    secondaryLabel: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    TcCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        containerColor = TcColor.SuperficiePrimaria,
    ) {
        if (trailing != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    TcTransactionContent(
                        amount, statusLabel, statusColor, metadata,
                        secondaryAmount, secondaryAmountColor, secondaryLabel,
                    )
                }
                trailing()
            }
        } else {
            TcTransactionContent(
                amount, statusLabel, statusColor, metadata,
                secondaryAmount, secondaryAmountColor, secondaryLabel,
            )
        }
    }
}

@Composable
private fun TcTransactionContent(
    amount: String,
    statusLabel: String,
    statusColor: Color,
    metadata: String,
    secondaryAmount: String?,
    secondaryAmountColor: Color,
    secondaryLabel: String?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(TcSpacing.SM),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(TcSpacing.XXS),
        ) {
            Text(metadata, style = TcTypography.Metadata, color = TcColor.TextSecondary)
            MoneyDisplay(text = amount, size = MoneySize.Medium, color = TcColor.TextPrimary)
        }
        TcStatusChip(
            label = statusLabel,
            containerColor = statusColor.copy(alpha = 0.12f),
            contentColor = statusColor,
        )
    }
    if (secondaryAmount != null || secondaryLabel != null) {
        HorizontalDivider(
            modifier = Modifier.padding(vertical = TcSpacing.SM),
            color = TcColor.BorderSubtle,
            thickness = TcBorders.BorderHairline,
        )
        if (secondaryAmount != null && secondaryLabel != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(secondaryLabel, style = TcTypography.BodySmall, color = TcColor.TextSecondary)
                Text(secondaryAmount, style = TcTypography.MoneySmall, color = secondaryAmountColor)
            }
        }
    }
}
