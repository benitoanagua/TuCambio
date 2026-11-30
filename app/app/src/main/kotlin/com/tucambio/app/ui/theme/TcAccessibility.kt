package com.tucambio.app.ui.theme

import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.Modifier

/** Minimum interactive dimensions used throughout the app. */
fun Modifier.tcInteractiveSize(): Modifier = defaultMinSize(
    minWidth = TcSpacing.TouchTarget,
    minHeight = TcSpacing.TouchTarget,
)
