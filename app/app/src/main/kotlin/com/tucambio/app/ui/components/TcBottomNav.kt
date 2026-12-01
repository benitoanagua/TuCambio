package com.tucambio.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.tucambio.app.ui.theme.*

/**
 * Navegación inferior Carbon (ADR-034, enmendado por ADR-045): equivalente
 * móvil de la side nav de Carbon con máximo 5 destinos. Barra con borde
 * superior, items de icono 20 dp + etiqueta helper-text de una sola línea;
 * el activo se marca con color `interactive` y una barra indicadora
 * inferior de 3 dp. Soporta insignia (punto) para pendientes. Sin píldora
 * de selección ni ripple.
 */
@Composable
fun TcBottomNav(
    items: List<TcBottomNavItem>,
    selectedRoute: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(TcColor.FondoBase)
            .border(BorderStroke(TcBorders.BorderThin, TcColor.BorderSubtle)),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            items.forEach { item ->
                val selected = item.route == selectedRoute
                val accent = if (selected) TcColor.PrimaryAction else TcColor.TextSecondary
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(min = TcComponentTokens.BottomNav.MinItemWidth)
                        .heightIn(min = TcSpacing.TouchTarget)
                        .clickable(
                            onClick = { onSelect(item.route) },
                            role = Role.Tab,
                        )
                        .semantics { contentDescription = item.label },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box {
                        Icon(
                            item.icon,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(TcIcons.Md),
                        )
                        if (item.badge) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = TcSpacing.Space01, y = -TcSpacing.Space01)
                                    .size(TcComponentTokens.BottomNav.BadgeSize)
                                    .background(TcColor.PrimaryAction),
                            )
                        }
                    }
                    Text(
                        item.label,
                        style = TcTypography.LabelSmall,
                        color = accent,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        // Indicador de selección: barra inferior alineada al item activo.
        Row(modifier = Modifier.fillMaxWidth().height(TcComponentTokens.BottomNav.IndicatorHeight)) {
            items.forEach { item ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (item.route == selectedRoute) {
                                Modifier.background(TcColor.PrimaryAction)
                            } else Modifier,
                        ),
                )
            }
        }
    }
}

data class TcBottomNavItem(
    val label: String,
    val route: String,
    val icon: ImageVector,
    /** Punto indicador de pendientes (p. ej. notificaciones sin leer). */
    val badge: Boolean = false,
)
