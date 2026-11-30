package com.tucambio.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import com.tucambio.app.ui.theme.*

@Composable
fun TcCard(
    modifier: Modifier = Modifier,
    containerColor: Color = TcColor.SuperficiePrimaria,
    contentColor: Color = TcColor.TextPrimary,
    contentPadding: PaddingValues = PaddingValues(TcComponentTokens.Card.Padding),
    onClick: (() -> Unit)? = null,
    shape: Shape = TcComponentTokens.Card.Shape,
    borderColorOverride: Color? = null,
    // ColumnScope (igual que Material3 Card): varios hijos directos se apilan
    // verticalmente. Antes el contenido iba dentro de un Box y los callers
    // con múltiples hijos directos (p. ej. QrCard en MisQrsContent) renderizaban
    // todo superpuesto.
    content: @Composable ColumnScope.() -> Unit,
) {
    val borderModifier = if (borderColorOverride != null) {
        Modifier.border(BorderStroke(TcComponentTokens.Card.BorderWidth, borderColorOverride), shape)
    } else {
        Modifier
    }
    val cardModifier = modifier
        .then(borderModifier)
        .border(
            BorderStroke(TcComponentTokens.Card.BorderWidth, TcColor.BorderSubtle),
            shape
        )
    if (onClick != null) {
        androidx.compose.material3.Card(
            onClick = onClick,
            modifier = cardModifier,
            shape = shape,
            colors = CardDefaults.cardColors(
                containerColor = containerColor,
                contentColor = contentColor,
            ),
        ) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    } else {
        androidx.compose.material3.Card(
            modifier = cardModifier,
            shape = shape,
            colors = CardDefaults.cardColors(
                containerColor = containerColor,
                contentColor = contentColor,
            ),
        ) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    }
}
