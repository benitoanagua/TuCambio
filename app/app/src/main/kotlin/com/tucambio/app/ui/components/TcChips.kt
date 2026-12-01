package com.tucambio.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import com.tucambio.app.ui.theme.*
import com.tucambio.app.ui.theme.TcBorders.BorderHairline
import com.tucambio.app.ui.theme.TcBorders.BorderThin
import com.tucambio.app.ui.theme.TcRadii.TagPill
import com.tucambio.app.ui.theme.TcShapes.Tag
import androidx.compose.ui.res.stringResource
import com.tucambio.app.R

// TcStatusChip recibe un color crudo (Warning, Error, TextTertiary, etc.) y
// lo usaba como texto sobre un tinte al 10-15% de sí mismo. Medido: eso
// falla AA en la mayoría de los estados reales. Ahora se autocorrige con
// TcColor.readableOn.
@Composable
fun TcStatusChip(
    label: String,
    modifier: Modifier = Modifier,
    containerColor: Color = TcColor.PrimaryActionContainer,
    contentColor: Color = TcColor.OnPrimaryContainer,
    leadingIcon: ImageVector? = null,
    color: Color? = null,
    onDismiss: (() -> Unit)? = null,
    textStyle: androidx.compose.ui.text.TextStyle = TcTypography.LabelMedium,
) {
    val resolvedContainerColor = color?.copy(alpha = 0.12f) ?: containerColor
    val resolvedContentColor = (color ?: contentColor).readableOn(resolvedContainerColor)

    Box(
        modifier = modifier
            .heightIn(min = TcComponentTokens.StatusChip.MinHeight)
            .background(resolvedContainerColor, shape = Tag)
            .border(BorderStroke(BorderHairline, Color.Transparent), Tag),
    ) {
        Row(
            modifier = Modifier.padding(
                start = TcComponentTokens.StatusChip.HorizontalPadding,
                end = if (onDismiss != null) TcSpacing.XXS else TcComponentTokens.StatusChip.HorizontalPadding,
                top = TcComponentTokens.StatusChip.VerticalPadding,
                bottom = TcComponentTokens.StatusChip.VerticalPadding,
            ),
            horizontalArrangement = Arrangement.spacedBy(TcSpacing.XXS),
        ) {
            if (leadingIcon != null) {
                Icon(
                    leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(TcComponentTokens.StatusChip.IconSize),
                )
            }
            Text(label, style = textStyle, maxLines = 1, softWrap = false)
            if (onDismiss != null) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(TcSpacing.TouchTarget),
                ) {
                    Icon(
                        TcIcons.Close,
                        contentDescription = stringResource(R.string.cerrar),
                        modifier = Modifier.size(TcComponentTokens.StatusChip.IconSize),
                    )
                }
            }
        }
    }
}

@Composable
private fun TcChipBase(
    onClick: () -> Unit,
    label: String,
    modifier: Modifier,
    enabled: Boolean,
    containerColor: Color,
    contentColor: Color,
    borderColor: Color,
) {
    Box(
        modifier = modifier
            .heightIn(min = TcComponentTokens.StatusChip.MinHeight)
            .background(containerColor, shape = Tag)
            .border(BorderStroke(BorderThin, borderColor), Tag)
            .clickable(enabled = enabled, onClick = onClick, role = Role.Button),
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = TcComponentTokens.StatusChip.HorizontalPadding,
                vertical = TcComponentTokens.StatusChip.VerticalPadding,
            ),
            horizontalArrangement = Arrangement.spacedBy(TcSpacing.XXS),
        ) {
            Text(label, style = TcTypography.LabelMedium, maxLines = 1, softWrap = false)
        }
    }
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
    TcChipBase(
        onClick = onClick,
        label = label,
        modifier = modifier,
        enabled = enabled,
        containerColor = containerColor,
        contentColor = contentColor,
        borderColor = if (selected) TcColor.PrimaryAction else TcColor.BorderMedium,
    )
}
