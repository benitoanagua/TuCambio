package com.tucambio.app.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import com.tucambio.app.ui.theme.*
import androidx.compose.ui.res.stringResource
import com.tucambio.app.R

@Composable
fun TcPrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    containerColor: Color = TcColor.PrimaryAction,
    contentColor: Color = TcColor.TextOnColor,
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = { if (!loading) onClick() },
        modifier = modifier
            .heightIn(min = TcComponentTokens.Button.MinHeight)
            .widthIn(min = TcSpacing.TouchTarget),
        enabled = enabled && !loading,
        shape = TcShapes.Button,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = TcColor.TextPrimary.copy(alpha = 0.12f),
            disabledContentColor = TcColor.DisabledAlpha,
        ),
        contentPadding = PaddingValues(horizontal = TcComponentTokens.Button.HorizontalPadding, vertical = TcSpacing.ButtonVertical),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = TcElevation.Tonal0,
            pressedElevation = TcElevation.Tonal0,
        ),
    ) {
        Crossfade(
            targetState = loading,
            animationSpec = tween(TcMotion.DURATION_BASE, easing = TcMotion.Standard),
            label = "btnLoading",
        ) { isLoading ->
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(TcComponentTokens.Button.LoadingIndicator),
                    color = TcColor.TextOnColor,
                    strokeWidth = TcBorders.BorderThin,
                )
            } else {
                ProvideTextStyle(TcTypography.LabelLarge) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) { content() }
                }
            }
        }
    }
}



/**
 * Botón destructivo para acciones irreversibles o que cierran/eliminan datos.
 *
 * Usa el rol semántico de error del tema en lugar de un rojo literal, por lo
 * que mantiene contraste y comportamiento consistente en Light/Dark.
 */
@Composable
fun TcDangerButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = { if (!loading) onClick() },
        modifier = modifier
            .heightIn(min = TcComponentTokens.Button.MinHeight)
            .widthIn(min = TcSpacing.TouchTarget),
        enabled = enabled && !loading,
        shape = TcShapes.Button,
        colors = ButtonDefaults.buttonColors(
            containerColor = TcColor.Error,
            contentColor = androidx.compose.material3.MaterialTheme.colorScheme.onError,
            disabledContainerColor = TcColor.TextPrimary.copy(alpha = 0.12f),
            disabledContentColor = TcColor.DisabledAlpha,
        ),
        contentPadding = PaddingValues(
            horizontal = TcComponentTokens.Button.HorizontalPadding,
            vertical = TcSpacing.ButtonVertical,
        ),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = TcElevation.Tonal0,
            pressedElevation = TcElevation.Tonal0,
        ),
    ) {
        Crossfade(
            targetState = loading,
            animationSpec = tween(TcMotion.DURATION_BASE, easing = TcMotion.Standard),
            label = "btnDangerLoading",
        ) { isLoading ->
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(TcComponentTokens.Button.LoadingIndicator),
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onError,
                    strokeWidth = TcBorders.BorderThin,
                )
            } else {
                ProvideTextStyle(TcTypography.LabelLarge) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) { content() }
                }
            }
        }
    }
}

@Composable
fun TcSecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = TcShapes.Button,
    border: BorderStroke? = null,
    content: @Composable RowScope.() -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = TcComponentTokens.Button.MinHeight)
            .widthIn(min = TcSpacing.TouchTarget),
        enabled = enabled,
        shape = shape,
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = TcColor.TextPrimary,
            disabledContentColor = TcColor.DisabledAlpha,
        ),
        border = border ?: BorderStroke(TcBorders.BorderThin, TcColor.BorderMedium),
        contentPadding = PaddingValues(horizontal = TcComponentTokens.Button.HorizontalPadding, vertical = TcSpacing.ButtonVertical),
    ) {
        ProvideTextStyle(TcTypography.LabelLarge) { content() }
    }
}

@Composable
fun TcTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier
            .defaultMinSize(minHeight = TcComponentTokens.Button.MinHeight)
            .widthIn(min = TcSpacing.TouchTarget),
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(
            contentColor = TcColor.PrimaryAction,
            disabledContentColor = TcColor.DisabledAlpha,
        ),
        contentPadding = PaddingValues(horizontal = TcComponentTokens.Button.HorizontalPadding, vertical = TcSpacing.ButtonVertical),
    ) {
        ProvideTextStyle(TcTypography.LabelLarge) { content() }
    }
}


/**
 * Acción flotante Carbon (ADR-034): equivalente del FAB de Material pero
 * cuadrado, sin elevación y con el color `interactive` — Carbon no define
 * un FAB; se resuelve como un botón primario flotante.
 */
@Composable
fun TcFloatingActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .size(TcSpacing.Space9)
            .background(TcColor.PrimaryAction)
            .let { m ->
                if (enabled) {
                    m.then(
                        Modifier.clickable(
                            onClick = onClick,
                            role = Role.Button,
                        )
                    )
                } else m
            },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides TcColor.TextOnColor,
        ) {
            ProvideTextStyle(TcTypography.LabelLarge) { content() }
        }
    }
}
