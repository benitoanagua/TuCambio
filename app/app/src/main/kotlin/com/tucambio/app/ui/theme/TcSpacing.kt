package com.tucambio.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object TcSpacing {
    // Escala base del sistema: 2, 4, 8 y sus múltiplos. Los alias existentes
    // se conservan para no romper las pantallas actuales.
    val Space01 = 2.dp
    val Space02 = 4.dp
    val Space03 = 8.dp
    val Space04 = 12.dp
    val Space05 = 16.dp
    val Space06 = 24.dp
    val Space07 = 32.dp
    val Space08 = 40.dp
    val Space09 = 48.dp
    val Space10 = 64.dp
    val Space11 = 80.dp
    val Space12 = 96.dp
    val Space13 = 128.dp

    val XXS = Space02

    val XS = Space03
    val SM = Space04
    val MD = Space05
    val LG = Space06
    val XL = Space07
    val XXL = Space09
    val XXXL = Space10
    // Compatibilidad con nombres históricos.
    val Space7 = Space08
    val Space8 = Space09
    val Space9 = 56.dp
    val TouchTarget = 48.dp
    val ControlLarge = 48.dp
    val ControlMedium = 40.dp
    val ControlSmall = 32.dp
    val ButtonVertical = 0.dp

    object Screen {
        val Compact = 16.dp
        val Medium = 24.dp
        val Expanded = 48.dp
    }

    val BreakpointMedium = TcGrid.Medium
    val FormMaxWidth = 440.dp
    val MaxCropSize = 320.dp
}

/**
 * Margen horizontal de pantalla según breakpoint (TOKENS.md §7 / DESIGN.md §4).
 * Compact (<600dp) = 16dp · Medium (600–1024dp) = 24dp · Expanded (>1024dp) = 48dp.
 */
@Composable
fun TcScreenMargin(): Dp {
    val width = LocalConfiguration.current.screenWidthDp.dp
    return when {
        width >= TcGrid.Large -> TcSpacing.Screen.Expanded
        width >= TcGrid.Medium -> TcSpacing.Screen.Medium
        else -> TcSpacing.Screen.Compact
    }
}
