package com.tucambio.app.ui.theme

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.tucambio.app.R

/**
 * Sistema visual de TuCambio (prefijo `Tc*`).
 *
 * Usa IBM Plex como tipografía productiva e inspira sus fundamentos en
 * IBM Carbon, expuestos con nombres propios para que el código de producto
 * nunca dependa de nombres de terceros. Ver `docs/design-system/` y ADR-028.
 *
 * Las familias tipográficas y la escala se construyen una sola vez
 * (`remember`): no dependen del modo claro/oscuro, solo la paleta cambia.
 */
@Composable
fun TcTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    // Edge-to-edge: los íconos de barra de estado/navegación deben contrastar
    // con el fondo de ventana, que sigue al tema efectivo (no al del sistema).
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? android.app.Activity)?.window
        window?.let {
            androidx.core.view.WindowCompat.getInsetsController(it, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    // Efecto secundario controlado: TcType/TcTypography leen estas familias
    // globales en cada acceso, por eso se fijan antes de componer el contenido.
    remember {
        val plexSans = FontFamily(
            Font(R.font.ibm_plex_sans_light, FontWeight.Light),
            Font(R.font.ibm_plex_sans_regular, FontWeight.Normal),
            Font(R.font.ibm_plex_sans_medium, FontWeight.Medium),
            Font(R.font.ibm_plex_sans_semibold, FontWeight.SemiBold),
            Font(R.font.ibm_plex_sans_bold, FontWeight.Bold),
        )
        val plexMono = FontFamily(
            Font(R.font.ibm_plex_mono_regular, FontWeight.Normal),
            Font(R.font.ibm_plex_mono_medium, FontWeight.Medium),
            Font(R.font.ibm_plex_mono_semibold, FontWeight.SemiBold),
        )
        FontDisplay = plexSans
        FontBody = plexSans
        FontMono = plexMono
        tcTypography = createTypography(displayFont = plexSans, bodyFont = plexSans, monoFont = plexMono)
        true
    }

    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val tcPalette = if (darkTheme) DarkTcPalette else LightTcPalette

    CompositionLocalProvider(
        LocalTcPalette provides tcPalette,
        // Carbon no usa ripple: el feedback de pulsación es una capa de
        // estado sutil, no una onda. Se desactiva de forma global.
        LocalIndication provides NoIndication,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = tcTypography,
            shapes = tcShapes,
            content = content,
        )
    }
}

/** Indication vacío: desactiva el ripple en toda la app (ver TcTheme). */
private object NoIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        object : DelegatableNode {
            override val node: androidx.compose.ui.Modifier.Node = NoopNode()
        }

    private class NoopNode : androidx.compose.ui.Modifier.Node()

    override fun equals(other: Any?): Boolean = other === this
    override fun hashCode(): Int = 0
}
