package com.tucambio.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.tucambio.app.ui.theme.TcColor
import com.tucambio.app.ui.theme.TcSpacing
import com.tucambio.app.ui.theme.TcType

/**
 * Fila clave–valor del sistema (reemplaza `KvRow` de `ui/Components.kt`).
 * Etiqueta a la izquierda en color secundario, valor a la derecha con
 * peso medio. Para valores compuestos usar `TcInline`/`TcStack`.
 */
@Composable
fun TcKvRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = TcType.Body01, color = TcColor.TextSecondary)
        Text(
            value,
            style = TcType.Body01.copy(fontWeight = FontWeight.Medium),
            color = TcColor.TextPrimary,
        )
    }
}
