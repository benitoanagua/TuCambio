package com.tucambio.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Responsive layout primitives based on the project's existing screen model.
 * Values follow the 2x grid rhythm: 8dp mini-unit, fixed 16dp padding and
 * breakpoint-aware margins. Domain screens should consume these tokens instead
 * of inventing per-screen breakpoints.
 */
object TcGrid {
    val Small = 320.dp
    val Medium = 672.dp
    val Large = 1056.dp
    val XLarge = 1312.dp
    val Max = 1584.dp

    // 2x grid: 8dp mini-unit, with compact/medium/expanded margins.
    val MiniUnit = 8.dp
    val Padding = 16.dp
    val GutterWide = 32.dp
    val GutterNarrow = 16.dp
    val MaxContentWidth = 1584.dp
    val ContentMax = 1056.dp
    /** Maximum width shared by application dialogs/modals on larger screens. */
    val ModalMaxWidth = 640.dp
    val RailWidth = 320.dp
    val ControlGap = 8.dp

    val ColumnsSmall = 4
    val ColumnsMedium = 8
    val ColumnsLarge = 16
    val ColumnsXLarge = 16
    val ColumnsMax = 16
}

@Composable
fun TcGridMargin(): Dp {
    val width = LocalConfiguration.current.screenWidthDp.dp
    return when {
        width >= TcGrid.Max -> 24.dp
        width >= TcGrid.Medium -> 16.dp
        else -> 0.dp
    }
}

@Composable
fun TcGridColumns(): Int {
    val width = LocalConfiguration.current.screenWidthDp.dp
    return when {
        width >= TcGrid.Large -> TcGrid.ColumnsLarge
        width >= TcGrid.Medium -> TcGrid.ColumnsMedium
        else -> TcGrid.ColumnsSmall
    }
}
