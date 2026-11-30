package com.tucambio.app.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

enum class ThemeMode { LIGHT, DARK, SYSTEM }

// Default: DARK (modo primario del sistema de diseño de TuCambio — "Dark Finance")
// Light se ofrece como preferencia de usuario opcional.
val LocalThemeMode = staticCompositionLocalOf { ThemeMode.DARK }

object ThemeController {
    var current by mutableStateOf(ThemeMode.DARK)
}
