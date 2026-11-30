package com.tucambio.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.tucambio.app.ui.theme.TcColor

/**
 * Tono semántico para chips de estado (`TcStatusChip(color = …)`).
 *
 * Mismo criterio que el antiguo `StatusChip` de `ui/Components.kt`:
 * estados favorables → Success, adversos → Error, EXPIRADA → secundario,
 * el resto → Info. La legibilidad la garantiza `TcStatusChip` con
 * `readableOn`; el chip sigue siendo informativo (G-AUX-03).
 */
@Composable
fun tcStatusTone(statusName: String): Color = when (statusName) {
    "FINALIZADA", "VALIDA", "CONFIRMADO", "COMPLETADO", "RESUELTA" -> TcColor.Success
    "RECHAZADA", "CANCELADA", "NO_CONFIRMADO", "OBSERVADA", "ERROR", "DESCARTADA" -> TcColor.Error
    "EXPIRADA" -> TcColor.TextSecondary
    else -> TcColor.Info
}
