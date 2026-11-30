package com.tucambio.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import com.tucambio.app.ui.theme.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.res.stringResource
import com.tucambio.app.R

// TcStatusChip recibe un color crudo (Warning, Error, TextTertiary, etc.) y
// lo usaba como texto sobre un tinte al 10-15% de sí mismo. Medido: eso
// falla AA en la mayoría de los estados reales (Warning 1.7:1, Error 3.8:1,
// TextTertiary 4.36:1, Success 4.09:1 — solo Info pasaba), y en el caso del
// parámetro "color" (usado en SolicitudDetalleResumen) el texto quedaba
// literalmente invisible (mismo color como fondo y como texto, 1:1). Ahora
// se autocorrige con TcColor.readableOn en vez de pedirle a cada pantalla
// que adivine un tono de texto seguro.
@Composable
fun TcStatusChip(
    label: String,
    modifier: Modifier = Modifier,
    containerColor: Color = TcColor.PrimaryActionContainer,
    contentColor: Color = TcColor.OnPrimaryContainer,
    leadingIcon: ImageVector? = null,
    color: Color? = null,
    onDismiss: (() -> Unit)? = null,
    textStyle: TextStyle = TcTypography.LabelMedium,
) {
    val resolvedContainerColor = color?.copy(alpha = 0.12f) ?: containerColor
    val resolvedContentColor = (color ?: contentColor).readableOn(resolvedContainerColor)
    Surface(
        modifier = modifier.heightIn(min = TcComponentTokens.StatusChip.MinHeight),
        shape = TcShapes.Tag,
        color = resolvedContainerColor,
        contentColor = resolvedContentColor,
        tonalElevation = TcElevation.Tonal0,
        border = BorderStroke(TcBorders.BorderHairline, Color.Transparent),
    ) {
        Row(
            modifier = Modifier.padding(
                start = TcComponentTokens.StatusChip.HorizontalPadding,
                end = if (onDismiss != null) TcSpacing.XXS else TcComponentTokens.StatusChip.HorizontalPadding,
                top = TcComponentTokens.StatusChip.VerticalPadding,
                bottom = TcComponentTokens.StatusChip.VerticalPadding,
            ),
            horizontalArrangement = Arrangement.spacedBy(TcSpacing.XXS),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                Icon(
                    leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(TcComponentTokens.StatusChip.IconSize),
                )
            }
            Text(label, style = textStyle)
            if (onDismiss != null) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(TcSpacing.TouchTarget),
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.cerrar),
                        modifier = Modifier.size(TcComponentTokens.StatusChip.IconSize),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TcAssistChip(
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    containerColor: Color = TcColor.SuperficiePrimaria,
    contentColor: Color = TcColor.TextSecondary,
) {
    AssistChip(
        onClick = onClick,
        label = { Text(label, style = TcTypography.LabelMedium) },
        modifier = modifier.heightIn(min = TcComponentTokens.StatusChip.MinHeight),
        enabled = enabled,
        leadingIcon = leadingIcon?.let {
            { Icon(it, contentDescription = null, modifier = Modifier.size(TcIcons.Sm)) }
        },
        trailingIcon = trailingIcon?.let {
            { Icon(it, contentDescription = null, modifier = Modifier.size(TcIcons.Sm)) }
        },
        colors = AssistChipDefaults.assistChipColors(
            containerColor = containerColor,
            labelColor = contentColor,
        ),
        shape = TcShapes.Tag,
        border = AssistChipDefaults.assistChipBorder(enabled = enabled),
    )
}

@Composable
fun TcFilterChip(
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    containerColor: Color = if (selected) TcColor.PrimaryActionContainer else TcColor.SuperficiePrimaria,
    contentColor: Color = if (selected) TcColor.OnPrimaryContainer else TcColor.TextSecondary,
) {
    FilterChip(
        onClick = onClick,
        label = { Text(label, style = TcTypography.LabelMedium) },
        modifier = modifier.heightIn(min = TcComponentTokens.StatusChip.MinHeight),
        enabled = enabled,
        selected = selected,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = containerColor,
            labelColor = contentColor,
            selectedContainerColor = TcColor.PrimaryActionContainer,
            selectedLabelColor = TcColor.OnPrimaryContainer,
        ),
        shape = TcShapes.Tag,
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = TcColor.BorderMedium,
            selectedBorderColor = TcColor.PrimaryAction,
        ),
    )
}
