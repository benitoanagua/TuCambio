package com.tucambio.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import com.tucambio.app.ui.theme.*
import com.tucambio.app.ui.theme.TcBorders.BorderFocus
import com.tucambio.app.ui.theme.TcBorders.BorderThin
import com.tucambio.app.ui.theme.TcIcons.Lg
import com.tucambio.app.ui.theme.TcIcons.Sm
import com.tucambio.app.ui.theme.TcRadii.None
import com.tucambio.app.ui.theme.TcShapes.FullScreen
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp

/**
 * Checkbox Carbon (ADR-034): caja cuadrada de 16 dp con borde, relleno
 * `interactive` al marcar y checkmark en `on-color`. Sin esquinas
 * redondeadas ni ripple.
 */
@Composable
fun TcCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val accent = if (enabled) TcColor.PrimaryAction else TcColor.TextSecondary

    Box(
        modifier = modifier
            .size(Lg)
            .defaultMinSize(minWidth = TcSpacing.TouchTarget, minHeight = TcSpacing.TouchTarget)
            .border(
                BorderStroke(BorderThin, if (checked) accent else TcColor.BorderStrong),
                FullScreen,
            )
            .background(if (checked) accent else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                TcIcons.Checkmark,
                contentDescription = null,
                tint = TcColor.TextOnColor,
                modifier = Modifier.size(Sm),
            )
        }
    }
}

/**
 * RadioButton Carbon: círculo de 24 dp con borde, relleno con punto central
 * cuando está seleccionado. Sin esquinas redondeadas exteriores ni ripple.
 * Incluye Focus Ring Carbon (borde 2dp en `focus` con offset 1dp hacia afuera).
 */
@Composable
fun TcRadioButton(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val focusColor = if (enabled) TcColor.PrimaryAction else TcColor.BorderSubtle
    val ringColor = if (enabled) TcColor.BorderFocus else TcColor.BorderSubtle
    val fillColor = if (enabled) TcColor.PrimaryAction else TcColor.BorderSubtle
    val borderColor = if (selected) focusColor else TcColor.BorderStrong

    Box(
        modifier = modifier
            .size(Lg)
            .defaultMinSize(minWidth = TcSpacing.TouchTarget, minHeight = TcSpacing.TouchTarget)
            .border(
                BorderStroke(BorderFocus, ringColor),
                FullScreen,
            )
            .padding(BorderThin)
            .clickable(enabled = enabled, onClick = onClick, role = Role.RadioButton),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(Lg)
                .background(Color.Transparent, shape = FullScreen)
                .border(BorderStroke(BorderThin, borderColor), FullScreen)
                .then(
                    if (selected) Modifier.background(fillColor, shape = FullScreen) else Modifier
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier = Modifier.size(Sm).background(TcColor.TextOnColor, shape = FullScreen),
                )
            }
        }
    }
}

/**
 * Switch Carbon: píldora con círculo deslizante. Sin elevación ni ripple.
 * Incluye Focus Ring Carbon (borde 2dp en `focus` con offset 1dp hacia afuera).
 */
@Composable
fun TcSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val trackColor = if (checked) TcColor.PrimaryAction else TcColor.BorderMedium
    val thumbColor = if (checked) TcColor.TextOnColor else TcColor.BorderStrong
    val ringColor = if (enabled) TcColor.BorderFocus else TcColor.BorderSubtle

    val trackWidth = TcComponentTokens.Switch.TrackWidth
    val trackHeight = TcComponentTokens.Switch.TrackHeight
    val thumbSize = TcComponentTokens.Switch.ThumbSize

    Box(
        modifier = modifier
            .widthIn(min = trackWidth)
            .heightIn(min = trackHeight)
            .defaultMinSize(minWidth = TcSpacing.TouchTarget, minHeight = TcSpacing.TouchTarget)
            .border(
                BorderStroke(BorderFocus, ringColor),
                RectangleShape,
            )
            .padding(BorderThin)
            .clickable(enabled = enabled, onClick = { onCheckedChange(!checked) }, role = Role.Switch),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .width(trackWidth)
                .height(trackHeight)
                .background(if (checked) trackColor else trackColor.copy(alpha = 0.4f), shape = RectangleShape)
                .border(BorderStroke(BorderThin, if (checked) trackColor else TcColor.BorderStrong), RectangleShape),
            horizontalArrangement = if (checked) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(thumbSize)
                    .background(thumbColor, shape = RectangleShape)
                    .padding(TcComponentTokens.Switch.Padding),
            )
        }
    }
}
