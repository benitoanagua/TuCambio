package com.tucambio.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tucambio.app.ui.theme.*

/**
 * Modal Carbon (ADR-034): ventana con fondo layer, borde sutil, esquinas
 * rectas, sin elevación tonal ni sombra — el scrim provee la separación.
 *
 * La firma replica el subconjunto de `AlertDialog` de Material 3 que usa
 * la app para que la migración de call sites sea mecánica; los parámetros
 * de aspecto M3 (`containerColor`, `shape`, `tonalElevation`) se aceptan
 * por compatibilidad y se ignoran: el modal siempre es Carbon.
 */
@Composable
fun TcAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") containerColor: Color = TcColor.SuperficieSecundaria,
    @Suppress("UNUSED_PARAMETER") tonalElevation: Dp = TcElevation.Tonal0,
    @Suppress("UNUSED_PARAMETER") shape: Shape = TcShapes.FullScreen,
    properties: DialogProperties = DialogProperties(),
) {
    Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        Column(
            modifier = modifier
                .widthIn(max = TcComponentTokens.Modal.MaxWidth)
                .fillMaxWidth()
                .background(TcColor.SuperficiePrimaria)
                .border(BorderStroke(TcBorders.BorderThin, TcColor.BorderSubtle))
                .padding(TcComponentTokens.Modal.Padding),
        ) {
            icon?.invoke()
            title?.invoke()
            text?.invoke()
            Spacer(Modifier.height(TcSpacing.Space05))
            // Footer Carbon: acciones alineadas a la derecha; en móvil la
            // pila la resuelven los propios botones (ancho completo).
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.End,
            ) {
                dismissButton?.invoke()
                confirmButton()
            }
        }
    }
}
