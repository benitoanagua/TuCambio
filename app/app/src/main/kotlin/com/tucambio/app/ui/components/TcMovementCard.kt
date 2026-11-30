package com.tucambio.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.tucambio.app.domain.model.Movement
import com.tucambio.app.ui.formatInstant
import com.tucambio.app.ui.formatMoneyShort
import com.tucambio.app.ui.theme.TcColor
import com.tucambio.app.ui.theme.TcSpacing
import com.tucambio.app.ui.theme.TcType

/**
 * Tarjeta de movimiento (COMPONENTS.md §2): monto con moneda, dirección,
 * tipo, fecha efectiva y estado. La asociación a operación se muestra como
 * metadato; las acciones viven en el detalle.
 */
@Composable
fun TcMovementCard(
    movement: Movement,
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
                MoneyDisplay(
                    formatMoneyShort(movement.amount),
                    size = MoneySize.Medium,
                )
                TcStatusChip(
                    label = movement.status.label,
                    color = tcStatusTone(movement.status.name),
                )
            }
            Text(
                "${movement.direction.label} · ${movement.kind.label} · ${formatInstant(movement.effectiveAt)}",
                style = TcType.Body01,
                color = TcColor.TextSecondary,
            )
            if (movement.operationId != null) {
                Text(
                    "Op: ${movement.operationId.take(13)} · ${movement.operationRole?.label ?: ""}",
                    style = TcType.Label01,
                    color = TcColor.TextSecondary,
                )
            } else {
                Text(
                    "Sin operación asociada",
                    style = TcType.Label01,
                    color = TcColor.Info,
                )
            }
        }
    }
}
