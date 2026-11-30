package com.tucambio.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.pow

/**
 * Contraste WCAG 2.x de las parejas texto/fondo y borde/fondo de `TcColor`
 * en Light y Dark (Fase 7). Umbrales: texto ≥ 4.5:1 (AA), bordes y
 * controles ≥ 3:1. Si una pareja falla, el token se corrige en
 * `TcColor.kt` y el cambio se documenta en `TOKENS.md`.
 *
 * Los esquemas y paletas son `val` de nivel superior (no composables), así
 * que el test corre en JVM sin Runtime de Compose.
 */
class TcColorContrastTest {

    private fun channel(c: Float): Float {
        val v = c.coerceIn(0f, 1f)
        return if (v <= 0.03928f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
    }

    private fun luminance(color: Color): Double {
        val r = channel(color.red).toDouble()
        val g = channel(color.green).toDouble()
        val b = channel(color.blue).toDouble()
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun contrast(a: Color, b: Color): Double {
        val l1 = luminance(a)
        val l2 = luminance(b)
        val hi = maxOf(l1, l2)
        val lo = minOf(l1, l2)
        return (hi + 0.05) / (lo + 0.05)
    }

    private data class Pair(val name: String, val fg: Color, val bg: Color, val min: Double)

    private fun pairs(
        scheme: androidx.compose.material3.ColorScheme,
        palette: TcPalette,
    ): List<Pair> {
        val text = 4.5
        val border = 3.0
        return listOf(
            // Texto sobre superficies
            Pair("onBackground/background", scheme.onBackground, scheme.background, text),
            Pair("onSurface/surface", scheme.onSurface, scheme.surface, text),
            Pair("onSurfaceVariant/surface", scheme.onSurfaceVariant, scheme.surface, text),
            Pair("onSurfaceVariant/background", scheme.onSurfaceVariant, scheme.background, text),
            Pair("onSurface/surfaceContainerHighest", scheme.onSurface, scheme.surfaceContainerHighest, text),
            // Texto sobre contenedores de acción
            Pair("onPrimary/primary", scheme.onPrimary, scheme.primary, text),
            Pair("onPrimaryContainer/primaryContainer", scheme.onPrimaryContainer, scheme.primaryContainer, text),
            Pair("onSecondary/secondary", scheme.onSecondary, scheme.secondary, text),
            Pair("onSecondaryContainer/secondaryContainer", scheme.onSecondaryContainer, scheme.secondaryContainer, text),
            Pair("onTertiary/tertiary", scheme.onTertiary, scheme.tertiary, text),
            Pair("onTertiaryContainer/tertiaryContainer", scheme.onTertiaryContainer, scheme.tertiaryContainer, text),
            Pair("onError/error", scheme.onError, scheme.error, text),
            Pair("onErrorContainer/errorContainer", scheme.onErrorContainer, scheme.errorContainer, text),
            // Semántica de paleta
            Pair("onSuccess/success", palette.onSuccess, palette.success, text),
            Pair("onSuccessContainer/successContainer", palette.onSuccessContainer, palette.successContainer, text),
            Pair("onWarning/warning", palette.onWarning, palette.warning, text),
            Pair("onWarningContainer/warningContainer", palette.onWarningContainer, palette.warningContainer, text),
            Pair("onInfo/info", palette.onInfo, palette.info, text),
            Pair("onInfoContainer/infoContainer", palette.onInfoContainer, palette.infoContainer, text),
            Pair("textTertiary/surface", palette.textTertiary, scheme.surface, text),
            Pair("textTertiary/background", palette.textTertiary, scheme.background, text),
            Pair("textMuted/surface", palette.textMuted, scheme.surface, text),
            Pair("textMuted/background", palette.textMuted, scheme.background, text),
            Pair("onCompraContainer/compraContainer", palette.onCompraContainer, palette.compraContainer, text),
            Pair("onVentaContainer/ventaContainer", palette.onVentaContainer, palette.ventaContainer, text),
            // Bordes y controles (≥3:1)
            Pair("outline/surface", scheme.outline, scheme.surface, border),
            Pair("outline/background", scheme.outline, scheme.background, border),
            Pair("borderDefault/surface", palette.borderDefault, scheme.surface, border),
            Pair("borderDefault/background", palette.borderDefault, scheme.background, border),
            Pair("borderStrong/surface", palette.borderStrong, scheme.surface, border),
            Pair("primary/surface", scheme.primary, scheme.surface, border),
        )
    }

    @Test
    fun `contraste WCAG light`() {
        val violations = pairs(LightColorScheme, LightTcPalette).mapNotNull { p ->
            val ratio = contrast(p.fg, p.bg)
            if (ratio < p.min) "${p.name}: %.2f:1 < %.1f:1".format(ratio, p.min) else null
        }
        if (violations.isNotEmpty()) fail("Light:\n" + violations.joinToString("\n"))
    }

    @Test
    fun `contraste WCAG dark`() {
        val violations = pairs(DarkColorScheme, DarkTcPalette).mapNotNull { p ->
            val ratio = contrast(p.fg, p.bg)
            if (ratio < p.min) "${p.name}: %.2f:1 < %.1f:1".format(ratio, p.min) else null
        }
        if (violations.isNotEmpty()) fail("Dark:\n" + violations.joinToString("\n"))
    }
}
