package com.tucambio.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import com.tucambio.app.ui.theme.*
import com.tucambio.app.ui.theme.TcRadii.None

/**
 * Tarjeta Carbon: superficie plana con borde sutil, esquinas rectas
 * (0 dp), sin elevación tonal ni sombra (ADR-034). La separación entre
 * superficies se logra con color de fondo (`layer-01` por defecto) y
 * borde `border-subtle`, nunca con `elevation`.
 */
@Composable
fun TcCard(
    modifier: Modifier = Modifier,
    containerColor: Color = TcColor.SuperficiePrimaria,
    contentColor: Color = TcColor.TextPrimary,
    contentPadding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(TcComponentTokens.Card.Padding),
    onClick: (() -> Unit)? = null,
    shape: Shape = TcComponentTokens.Card.Shape,
    borderColorOverride: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cardModifier = modifier
        .background(containerColor, shape = RectangleShape)
        .then(
            Modifier.border(
                BorderStroke(TcComponentTokens.Card.BorderWidth, borderColorOverride ?: TcColor.BorderSubtle),
                RectangleShape,
            )
        )
        .then(Modifier.padding(contentPadding))
        .defaultMinSize(minWidth = TcSpacing.TouchTarget, minHeight = TcSpacing.TouchTarget)

    if (onClick != null) {
        Column(
            modifier = cardModifier.clickable(
                enabled = true,
                onClick = onClick,
                role = Role.Button,
            ),
            content = content,
        )
    } else {
        Column(
            modifier = cardModifier,
            content = content,
        )
    }
}
