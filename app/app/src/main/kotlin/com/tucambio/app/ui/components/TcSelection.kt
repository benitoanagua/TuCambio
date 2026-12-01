package com.tucambio.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import com.tucambio.app.ui.theme.*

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
            .size(TcIcons.Lg)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = onCheckedChange,
            )
            .border(
                width = TcBorders.BorderThin,
                color = if (checked) accent else TcColor.BorderStrong,
                shape = TcShapes.FullScreen,
            )
            .background(if (checked) accent else androidx.compose.ui.graphics.Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                TcIcons.Checkmark,
                contentDescription = null,
                tint = TcColor.TextOnColor,
                modifier = Modifier.size(TcIcons.Sm),
            )
        }
    }
}
