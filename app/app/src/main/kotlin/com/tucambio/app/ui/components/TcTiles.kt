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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.tucambio.app.ui.theme.*

/**
 * Content Switcher de Carbon (ADR-046): control segmentado para alternar
 * entre dos vistas de contenido excluyentes (p. ej. Compra/Venta). La
 * opción activa se marca con borde inferior `interactive` de 2 dp y
 * texto `text-primary`; la inactiva usa `text-secondary`. Sin píldora.
 */
@Composable
fun <T> TcContentSwitcher(
    options: List<TcSwitcherOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .border(BorderStroke(TcBorders.BorderThin, TcColor.BorderSubtle)),
    ) {
        options.forEach { option ->
            val active = option.value == selected
            val contentColor = if (active) TcColor.TextPrimary else TcColor.TextSecondary
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = TcSpacing.ControlLarge)
                    .clickable(role = Role.Tab) { onSelect(option.value) }
                    .semantics { contentDescription = option.label }
                    .border(
                        BorderStroke(
                            TcBorders.BorderFocus,
                            if (active) TcColor.PrimaryAction else androidx.compose.ui.graphics.Color.Transparent,
                        ),
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (option.icon != null) {
                    Icon(
                        option.icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(TcIcons.Md),
                    )
                }
                Text(option.label, style = TcTypography.LabelLarge, color = contentColor)
            }
        }
    }
}

data class TcSwitcherOption<T>(
    val value: T,
    val label: String,
    val icon: ImageVector? = null,
)

/**
 * Tile seleccionable de Carbon (ADR-046): equivalente del radio tile —
 * fila completa con borde; al seleccionarse el borde pasa a 2 dp
 * `interactive` y aparece un checkmark. Uso: selecciones exclusivas
 * cortas (par de monedas, destino de pago) donde un chip no comunica
 * suficiente contexto.
 */
@Composable
fun TcSelectableTile(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    val borderColor = when {
        !enabled -> TcColor.BorderSubtle
        selected -> TcColor.PrimaryAction
        else -> TcColor.BorderMedium
    }
    val borderWidth = if (selected) TcBorders.StrongWidth else TcBorders.BorderThin
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = TcSpacing.ControlLarge)
            .border(BorderStroke(borderWidth, borderColor))
            .background(TcColor.Field)
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(horizontal = TcSpacing.MD, vertical = TcSpacing.SM),
        horizontalArrangement = Arrangement.spacedBy(TcSpacing.SM),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                label,
                style = TcTypography.LabelLarge,
                color = if (enabled) TcColor.TextPrimary else TcColor.TextSecondary,
            )
            if (subtitle != null) {
                Text(subtitle, style = TcTypography.LabelSmall, color = TcColor.TextSecondary)
            }
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .size(TcIcons.Lg)
                    .background(TcColor.PrimaryAction),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    TcIcons.Checkmark,
                    contentDescription = null,
                    tint = TcColor.TextOnColor,
                    modifier = Modifier.size(TcIcons.Sm),
                )
            }
        }
    }
}

/**
 * Pestañas Carbon (segmented tabs): fila de opciones con indicador de línea
 * inferior de 2dp en `interactive` para la activa. Texto activo en
 * `text-primary`, inactivo en `text-secondary`. Sin relleno de fondo ni
 * ripple (ADR-034).
 */
@Composable
fun TcTabs(
    tabs: List<TcTab>,
    selectedIndex: Int,
    onTabClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeColor = TcColor.PrimaryAction
    val inactiveColor = TcColor.TextSecondary

    Column(
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    BorderStroke(TcBorders.BorderThin, TcColor.BorderSubtle),
                ),
        ) {
            tabs.forEachIndexed { index, tab ->
                val selected = index == selectedIndex
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .heightIn(min = TcSpacing.ControlLarge)
                        .clickable(
                            onClick = { onTabClick(index) },
                            role = Role.Tab,
                        )
                        .border(
                            BorderStroke(
                                if (selected) TcBorders.BorderFocus else TcBorders.BorderThin,
                                if (selected) activeColor else Color.Transparent,
                            ),
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = tab.label,
                        style = TcTypography.LabelLarge,
                        color = if (selected) TcColor.TextPrimary else inactiveColor,
                    )
                }
            }
        }
    }
}

data class TcTab(
    val label: String,
    val icon: ImageVector? = null,
)
