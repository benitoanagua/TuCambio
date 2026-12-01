package com.tucambio.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import com.tucambio.app.R
import com.tucambio.app.ui.components.TcAlertDialog
import com.tucambio.app.ui.components.TcPrimaryButton
import com.tucambio.app.ui.components.TcSecondaryButton
import com.tucambio.app.ui.components.TcTextButton
import com.tucambio.app.ui.theme.TcColor
import com.tucambio.app.ui.theme.TcComponentTokens
import com.tucambio.app.ui.theme.TcSpacing
import com.tucambio.app.ui.theme.TcType
import kotlin.math.roundToInt

/** Rectángulo de recorte en coordenadas normalizadas [0..1]. */
private data class CropRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
}

private const val MIN_CROP = 0.08f
private val HANDLE = TcComponentTokens.CropEditor.HandleSize
private val FRAME = Color.White

/**
 * Editor de evidencia (ADR-041): rotación 90° y recorte libre sobre la
 * imagen antes de registrarla. Devuelve los bytes editados por [onApply].
 */
@Composable
fun EvidenceCropDialog(
    bytes: ByteArray,
    onApply: (ByteArray) -> Unit,
    onDismiss: () -> Unit,
) {
    var edited by remember(bytes) { mutableStateOf(bytes) }
    val bitmap = remember(edited) { EvidenceImages.decode(edited) }
    var rect by remember(bytes) { mutableStateOf(CropRect(0.08f, 0.08f, 0.92f, 0.92f)) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    if (bitmap == null) {
        TcAlertDialog(
            onDismissRequest = onDismiss,
            containerColor = TcColor.SuperficiePrimaria,
            title = { Text(stringResource(R.string.imagen_no_valida), color = TcColor.TextPrimary) },
            confirmButton = {
                TcTextButton(onClick = onDismiss) { Text(stringResource(R.string.cerrar)) }
            },
        )
        return
    }

    fun clampRect(r: CropRect): CropRect {
        val w = r.width.coerceIn(MIN_CROP, 1f)
        val h = r.height.coerceIn(MIN_CROP, 1f)
        val l = r.left.coerceIn(0f, 1f - w)
        val t = r.top.coerceIn(0f, 1f - h)
        return CropRect(l, t, l + w, t + h)
    }

    fun dragRect(deltaX: Float, deltaY: Float) {
        if (boxSize.width <= 0 || boxSize.height <= 0) return
        rect = clampRect(rect.copy(
            left = rect.left + deltaX / boxSize.width,
            top = rect.top + deltaY / boxSize.height,
            right = rect.right + deltaX / boxSize.width,
            bottom = rect.bottom + deltaY / boxSize.height,
        ))
    }

    fun resizeRect(corner: Int, deltaX: Float, deltaY: Float) {
        if (boxSize.width <= 0 || boxSize.height <= 0) return
        val dx = deltaX / boxSize.width
        val dy = deltaY / boxSize.height
        val r = rect
        rect = clampRect(
            when (corner) {
                0 -> r.copy(left = r.left + dx, top = r.top + dy)
                1 -> r.copy(right = r.right + dx, bottom = r.bottom + dy)
                2 -> r.copy(left = r.left + dx, bottom = r.bottom + dy)
                else -> r.copy(right = r.right + dx, top = r.top + dy)
            }
        )
    }

    TcAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TcColor.SuperficiePrimaria,
        title = { Text(stringResource(R.string.editar_evidencia), color = TcColor.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                Text(stringResource(R.string.arrastra_para_mover_o_las_esquinas_para_recortar),
                    style = TcType.Label01, color = TcColor.TextSecondary)
                BoxWithConstraints(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(bitmap.width.toFloat() / bitmap.height.toFloat())
                        .clipToBounds()
                        .onSizeChanged { boxSize = it }
                        .pointerInput(Unit) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                dragRect(drag.x, drag.y)
                            }
                        },
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.evidencia_en_edicion),
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize(),
                    )
                    // Sombreado fuera del recorte + marco.
                    Canvas(Modifier.fillMaxSize()) {
                        val l = rect.left * size.width
                        val t = rect.top * size.height
                        val r = rect.right * size.width
                        val b = rect.bottom * size.height
                        val dim = Color.Black.copy(alpha = 0.5f)
                        drawRect(dim, size = androidx.compose.ui.geometry.Size(size.width, t))
                        drawRect(dim, topLeft = Offset(0f, b),
                            size = androidx.compose.ui.geometry.Size(size.width, size.height - b))
                        drawRect(dim, topLeft = Offset(0f, t),
                            size = androidx.compose.ui.geometry.Size(l, b - t))
                        drawRect(dim, topLeft = Offset(r, t),
                            size = androidx.compose.ui.geometry.Size(size.width - r, b - t))
                        drawRect(Color.Transparent, topLeft = Offset(l, t),
                            size = androidx.compose.ui.geometry.Size(r - l, b - t),
                            style = Stroke(width = TcComponentTokens.CropEditor.SelectionStrokeWidth.toPx()))
                    }
                    // Esquinas arrastrables (orden: TL, BR, BL, TR).
                    val density = LocalDensity.current
                    val handlePx = with(density) { HANDLE.toPx() }
                    val corners = listOf(
                        rect.left to rect.top, rect.right to rect.bottom,
                        rect.left to rect.bottom, rect.right to rect.top,
                    )
                    corners.forEachIndexed { index, (fx, fy) ->
                        Box(
                            Modifier
                                .offset {
                                    androidx.compose.ui.unit.IntOffset(
                                        (fx * constraints.maxWidth - handlePx / 2).roundToInt(),
                                        (fy * constraints.maxHeight - handlePx / 2).roundToInt(),
                                    )
                                }
                                .size(HANDLE)
                                .background(FRAME)
                                .border(TcComponentTokens.CropEditor.SelectionBorderWidth, Color.Black)
                                .pointerInput(index) {
                                    detectDragGestures { change, drag ->
                                        change.consume()
                                        resizeRect(index, drag.x, drag.y)
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            // Punto guía para ubicar visualmente la esquina.
                            Box(Modifier.size(TcComponentTokens.CropEditor.HandleVisualSize).background(Color.Black))
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(TcSpacing.Space03)) {
                    TcSecondaryButton(onClick = {
                        edited = EvidenceImages.rotateJpeg(edited, 90) ?: edited
                    }) { Text(stringResource(R.string.rotar_90)) }
                    TcSecondaryButton(onClick = {
                        rect = CropRect(0.08f, 0.08f, 0.92f, 0.92f)
                    }) { Text(stringResource(R.string.reiniciar_recorte)) }
                }
            }
        },
        confirmButton = {
            TcPrimaryButton(onClick = {
                val result = EvidenceImages.cropJpeg(
                    edited, rect.left, rect.top, rect.right, rect.bottom,
                ) ?: edited
                onApply(result)
            }) { Text(stringResource(R.string.aplicar_recorte)) }
        },
        dismissButton = {
            TcTextButton(onClick = onDismiss) { Text(stringResource(R.string.cancelar)) }
        },
    )
}
