package com.tucambio.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import com.tucambio.app.ui.theme.*
import com.tucambio.app.ui.theme.TcBorders.BorderFocus
import com.tucambio.app.ui.theme.TcBorders.BorderThin
import com.tucambio.app.ui.theme.TcRadii.None
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp

/**
 * Contenedor base de botón Carbon: fondo plano, borde opcional, recto
 * (0 dp), área táctil ≥48dp, sin ripple ni elevación tonal (ADR-034).
 *
 * Incluye Focus Ring Carbon: borde sólido de 2dp en `TcColor.BorderFocus`
 * con offset de 1dp hacia afuera. El anillo se aplica cuando el componente
 * está habilitado e interactivo.
 */
@Composable
private fun CarbonButtonContainer(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color,
    contentColor: Color,
    border: BorderStroke? = null,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .heightIn(min = TcComponentTokens.Button.MinHeight)
            .widthIn(min = TcSpacing.TouchTarget)
            .defaultMinSize(minWidth = TcSpacing.TouchTarget, minHeight = TcSpacing.TouchTarget)
            .border(
                if (enabled) BorderStroke(BorderFocus, TcColor.BorderFocus) else BorderStroke(BorderThin, Color.Transparent),
                RectangleShape,
            )
            .padding(if (enabled) BorderThin else TcRadii.None)
            .then(Modifier.border(border ?: BorderStroke(BorderThin, Color.Transparent), RectangleShape))
            .background(containerColor, shape = RectangleShape)
            .clickable(enabled = enabled, onClick = onClick, role = Role.Button),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** Botón principal Carbon: fondo `interactive-primary`, texto `on-primary`. */
@Composable
fun TcPrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    containerColor: Color = TcColor.PrimaryAction,
    contentColor: Color = TcColor.TextOnColor,
    content: @Composable () -> Unit,
) {
    CarbonButtonContainer(
        modifier = modifier,
        enabled = enabled,
        containerColor = containerColor,
        contentColor = contentColor,
        onClick = { if (!loading) onClick() },
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(TcComponentTokens.Button.LoadingIndicator),
                color = contentColor,
                strokeWidth = TcBorders.BorderThin,
            )
        } else {
            Row(
                modifier = Modifier.padding(
                    horizontal = TcComponentTokens.Button.HorizontalPadding,
                    vertical = TcSpacing.ButtonVertical,
                ),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                content()
            }
        }
    }
}

/** Botón secundario Carbon: fondo transparente, borde `border-medium` 1dp, texto `text-primary`. */
@Composable
fun TcSecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    borderColor: Color = TcColor.BorderMedium,
    content: @Composable () -> Unit,
) {
    CarbonButtonContainer(
        modifier = modifier,
        enabled = enabled,
        containerColor = TcColor.SuperficiePrimaria,
        contentColor = TcColor.TextPrimary,
        border = BorderStroke(BorderThin, borderColor),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = TcComponentTokens.Button.HorizontalPadding,
                vertical = TcSpacing.ButtonVertical,
            ),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content()
        }
    }
}

/** Botón de texto Carbon: sin fondo, sin borde, texto `primary-action`. */
@Composable
fun TcTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    CarbonButtonContainer(
        modifier = modifier,
        enabled = enabled,
        containerColor = Color.Transparent,
        contentColor = TcColor.PrimaryAction,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = TcComponentTokens.Button.HorizontalPadding,
                vertical = TcSpacing.ButtonVertical,
            ),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content()
        }
    }
}

/** Botón peligro Carbon: fondo `support-error`, texto `on-error`. */
@Composable
fun TcDangerButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    content: @Composable () -> Unit,
) {
    CarbonButtonContainer(
        modifier = modifier,
        enabled = enabled,
        containerColor = TcColor.Error,
        contentColor = TcColor.TextOnColor,
        onClick = { if (!loading) onClick() },
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(TcComponentTokens.Button.LoadingIndicator),
                color = TcColor.TextOnColor,
                strokeWidth = TcBorders.BorderThin,
            )
        } else {
            Row(
                modifier = Modifier.padding(
                    horizontal = TcComponentTokens.Button.HorizontalPadding,
                    vertical = TcSpacing.ButtonVertical,
                ),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                content()
            }
        }
    }
}
