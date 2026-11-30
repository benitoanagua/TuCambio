package com.tucambio.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.tucambio.app.domain.model.CommercialType
import com.tucambio.app.domain.model.Operation
import com.tucambio.app.ui.formatMoneyShort
import com.tucambio.app.ui.theme.TcColor
import com.tucambio.app.ui.theme.TcSpacing
import com.tucambio.app.ui.theme.TcType

/**
 * Tarjeta de operación (COMPONENTS.md §2): tipo Compra/Venta con acento
 * categórico, estado con tono semántico, monto solicitado con moneda y
 * par de monedas. El detalle y las acciones viven en la pantalla de
 * detalle — la tarjeta no reimplementa la FSM.
 */
@Composable
fun TcOperationCard(
    operation: Operation,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TcCard(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space02)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TcStatusChip(
                    label = operation.type.label,
                    color = if (operation.type == CommercialType.COMPRA) {
                        TcColor.CompraAccent
                    } else {
                        TcColor.VentaAccent
                    },
                )
                TcStatusChip(
                    label = operation.status.label,
                    color = tcStatusTone(operation.status.name),
                )
            }
            MoneyDisplay(
                formatMoneyShort(operation.requestedAmount),
                size = MoneySize.Medium,
            )
            Text(
                "${operation.sourceCurrencyCode} → ${operation.targetCurrencyCode} · ${operation.id.take(13)}",
                style = TcType.Label01,
                color = TcColor.TextSecondary,
            )
            operation.finalTargetAmount?.let {
                MoneyDisplay(
                    "Final: ${formatMoneyShort(it)}",
                    size = MoneySize.Small,
                    color = TcColor.TextSecondary,
                )
            }
        }
    }
}
