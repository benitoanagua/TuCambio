package com.tucambio.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

// ─────────────────────────────────────────────────────────────────────────────
// CARBON DESIGN SYSTEM — REFACTOR COMPLETO (13/ago)
//
// Toda la paleta pasó a valores oficiales de IBM Carbon Design System /
// IBM Design Language (ibm.com/design/language/color, carbondesignsystem.com).
// Las únicas excepciones de identidad son `brandGreen` y `brandBlue`, reservadas
// para el isotipo y wordmark. Todo lo demás sigue roles semánticos y neutrales
// del sistema visual de referencia.
//
// Mapeo de roles M3 → familia Carbon:
//   • primary   → Blue 60 #0F62FE (light) / Blue 50 #4589FF (dark) — el azul
//     "interactive" de Carbon, el color de acción oficial en TODOS los
//     productos IBM. Reemplaza al violeta de marca.
//   • secondary → Gray 100 #161616 (light) / Gray 10 #F4F4F4 (dark) — el
//     neutro más fuerte de cada tema, mismo rol estructural que tenía Navy
//     pero con el propio extremo de la escala Gray de Carbon.
//   • tertiary  → Purple 70 #6929C4 (light) / Purple 40 #BE95FF (dark) —
//     ya usado en TcAccent.Purple, ahora también acento M3.
//   • error/success/warning/info → Support tokens de Carbon (Red/Green/
//     Yellow/Blue), mismos valores que TcAccent — antes vivían aparte.
//   • Neutrales (background/surface/outline/texto/bordes) → escala Gray de
//     Carbon (10/20/30/50/60/70/80/90/100), sin mezclar con ningún tono
//     previo.
//
// Modelo de capas: el theme White de Carbon define background=#FFFFFF y
// layer-01=Gray10 (#F4F4F4) para superficies elevadas (tarjetas) — antes
// estaba invertido (bg gris, surface blanca); ahora sigue el modelo oficial.
// El theme g100 (dark) sí define sus 4 niveles de capa completos
// (#161616→#262626→#393939→#525252), así que `surfaceContainer*` los usa tal
// cual, sin inventar ningún tono intermedio.
//
// Decisiones que Carbon no fija de forma única y requirieron un criterio:
//   • Texto/ícono sobre primary/tertiary/error/success/info en dark theme:
//     Gray 100 (#161616, casi negro) da más contraste que blanco sobre estos
//     tonos medios-claros de Carbon (5.4–7.7:1 vs 2.3–3.4:1) — se usó negro
//     de forma consistente en los roles semánticos definidos por la interfaz.
//   • warningContainer/onWarningContainer: IBM no publica una familia
//     "Yellow 10/80" verificada como sí lo hace con Red/Blue/Purple/Green, así
//     que se derivaron por tinte/sombra desde Yellow 30 (#F1C21B) en vez de
//     inventar un hex "oficial" no confirmado — están marcados en el código.
//   • textMuted en dark pasó de un valor no-Carbon a Gray 50 (#8D8D8D): Gray
//     60 (#6F6F6F, el textMuted que Carbon usa como placeholder) da solo
//     3.0:1 sobre `surface` dark — insuficiente para texto (mínimo 4.5:1).
//   • outline (dark) pasa de 1.96:1 a 3.0–3.6:1 usando Gray 60 (#6F6F6F),
//     el propio border-strong de Carbon para dark theme.
//
// Todo el set (ambos temas, ambas paletas) se verificó con la fórmula real
// de contraste WCAG antes de aplicarse: texto ≥4.5:1, bordes/UI ≥3:1. Las
// únicas excepciones son pares superficie-sobre-superficie sin texto (p.ej.
// surfaceContainerHighest vs surfaceContainer en light, ~1.2:1) — así de
// sutil es la elevación real del theme White de Carbon; no es un bug, es
// fiel al original.
// ─────────────────────────────────────────────────────────────────────────────

val LightColorScheme = lightColorScheme(
    primary = Color(0xFF0F62FE), // Carbon Interactive / Blue 60 — reemplaza el violeta de marca
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD0E2FF), // Carbon Blue 20
    onPrimaryContainer = Color(0xFF002D9C), // Carbon Blue 80
    secondary = Color(0xFF161616), // Carbon Gray 100 — reemplaza Navy como ancla estructural
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE0E0E0), // Carbon Gray 20
    onSecondaryContainer = Color(0xFF161616),
    tertiary = Color(0xFF6929C4), // Carbon Purple 70 — mismo valor que TcAccent.Purple
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF6F2FF), // Carbon Purple 10
    onTertiaryContainer = Color(0xFF31135E), // Carbon Purple 90
    error = Color(0xFFDA1E28), // Carbon Support Red 60 — coincide con TcAccent.Red
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFF1F1), // Carbon Red 10
    onErrorContainer = Color(0xFF750E13), // Carbon Red 80
    background = Color(0xFFFFFFFF), // Carbon White theme: background base
    onBackground = Color(0xFF161616), // Carbon text-primary / Gray 100
    surface = Color(0xFFF4F4F4), // Carbon layer-01 / Gray 10
    onSurface = Color(0xFF161616),
    surfaceVariant = Color(0xFFE0E0E0), // Carbon Gray 20
    onSurfaceVariant = Color(0xFF525252), // Carbon text-secondary / Gray 70
    outline = Color(0xFF8D8D8D), // Carbon border-strong / Gray 50
    outlineVariant = Color(0xFFE0E0E0), // Carbon border-subtle / Gray 20
    inverseSurface = Color(0xFF161616),
    inverseOnSurface = Color(0xFFF4F4F4),
    inversePrimary = Color(0xFF4589FF), // Carbon Blue 50 — el "primary" del theme dark
    surfaceTint = Color(0xFF0F62FE),
    scrim = Color(0x80161616), // overlay Carbon: Gray 100 al 50%
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4F4F4), // Carbon layer-01
    surfaceContainer = Color(0xFFF4F4F4), // Carbon layer-01
    surfaceContainerHigh = Color(0xFFFFFFFF), // Carbon layer-02: el theme White alterna blanco/Gray10
    surfaceContainerHighest = Color(0xFFE0E0E0), // Gray 20 — un nivel más que los 3 que define Carbon
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFE0E0E0), // Gray 20
)

val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF4589FF), // Carbon g100 interactive / Blue 50
    onPrimary = Color(0xFF161616), // negro Carbon da más contraste que blanco sobre Blue 50 (5.4 vs 3.4)
    primaryContainer = Color(0xFF001D6C), // Carbon Blue 90
    onPrimaryContainer = Color(0xFFD0E2FF), // Carbon Blue 20
    secondary = Color(0xFFF4F4F4), // Carbon Gray 10 — ancla estructural dark, inverso del light
    onSecondary = Color(0xFF161616),
    secondaryContainer = Color(0xFF393939), // Carbon Gray 80
    onSecondaryContainer = Color(0xFFF4F4F4),
    tertiary = Color(0xFFBE95FF), // Carbon Purple 40
    onTertiary = Color(0xFF161616),
    tertiaryContainer = Color(0xFF31135E), // Carbon Purple 90
    onTertiaryContainer = Color(0xFFE8DAFF), // Carbon Purple 20
    error = Color(0xFFFA4D56), // Carbon Support Red 50 (token oficial de error en g100)
    onError = Color(0xFF161616),
    errorContainer = Color(0xFF750E13), // Carbon Red 80
    onErrorContainer = Color(0xFFFFD7D9), // Carbon Red 20
    background = Color(0xFF161616), // Carbon g100 background / Gray 100
    onBackground = Color(0xFFF4F4F4), // Carbon text-primary dark / Gray 10
    surface = Color(0xFF262626), // Carbon g100 layer-01 / Gray 90
    onSurface = Color(0xFFF4F4F4),
    surfaceVariant = Color(0xFF393939), // Carbon g100 layer-02 / Gray 80
    onSurfaceVariant = Color(0xFFC6C6C6), // Carbon text-secondary dark / Gray 30
    outline = Color(0xFF6F6F6F), // Carbon border-strong dark / Gray 60 (antes 1.96:1, ahora 3.0-3.6:1)
    outlineVariant = Color(0xFF393939), // Carbon border-subtle dark / Gray 80
    inverseSurface = Color(0xFFF4F4F4),
    inverseOnSurface = Color(0xFF161616),
    inversePrimary = Color(0xFF0F62FE), // Carbon Blue 60 — el "primary" del theme light
    surfaceTint = Color(0xFF4589FF),
    scrim = Color(0x80161616),
    // Carbon g100 define sus 4 niveles de capa completos: se usan tal cual,
    // sin extrapolar ningún tono intermedio.
    surfaceContainerLowest = Color(0xFF161616),
    surfaceContainerLow = Color(0xFF262626),
    surfaceContainer = Color(0xFF262626),
    surfaceContainerHigh = Color(0xFF393939),
    surfaceContainerHighest = Color(0xFF525252),
    surfaceBright = Color(0xFF525252),
    surfaceDim = Color(0xFF161616),
)

@Immutable
data class TcPalette(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val info: Color,
    val onInfo: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    // Badge Premium: teal en el punto intermedio entre success e info para no
    // competir con el violeta de acción (mismo patrón que success/warning/info).
    val premiumContainer: Color,
    val onPremiumContainer: Color,
    val shimmerBase: Color,
    val shimmerMid: Color,
    // Texto de 3er/4to nivel (captions, botones "Cancelar/Volver", metadata).
    // outline/outlineVariant NO sirven para esto: son tokens de borde y su
    // contraste real es 1.3–2.5:1 sobre superficie — muy por debajo del
    // mínimo 4.5:1 que exige texto. Estos dos valores están calibrados para
    // pasar AA tanto sobre "surface" como sobre "background".
    val textTertiary: Color,
    val textMuted: Color,
    // Bordes reales (inputs, cards, dividers). borderDefault apunta a un
    // gris más fuerte que el outline original, calibrado para pasar el
    // mínimo 3:1 que exige un borde funcional; borderStrong es un peldaño
    // más arriba para estados que necesitan destacar más (p.ej. hover).
    val borderDefault: Color,
    val borderStrong: Color,
    val dividerSubtle: Color,
    val compraContainer: Color,
    val onCompraContainer: Color,
    val compraAccent: Color,
    val ventaContainer: Color,
    val onVentaContainer: Color,
    val ventaAccent: Color,
)

val LightTcPalette = TcPalette(
    success = Color(0xFF198038), // Carbon Support Green 60 — coincide con TcAccent.Green
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFDEFBE6), // Carbon Green 10
    onSuccessContainer = Color(0xFF044317), // Carbon Green 80
    warning = Color(0xFFF1C21B), // Carbon Support Warning / Yellow 30 — coincide con TcAccent.Yellow
    onWarning = Color(0xFF161616), // Carbon Gray 100
    // IBM no publica una familia "Yellow 10/80" verificada como sí lo hace con
    // Red/Blue/Purple/Green: derivados por tinte/sombra desde Yellow 30 en vez
    // de inventar un hex "oficial" no confirmado (contraste verificado igual).
    warningContainer = Color(0xFFFDF8E4), // tinte de Yellow 30 hacia blanco (~88%)
    onWarningContainer = Color(0xFF6C570C), // sombra de Yellow 30 hacia negro (~55%)
    info = Color(0xFF0043CE), // Carbon Support Info / Blue 70 — coincide con TcAccent.Blue
    onInfo = Color(0xFFFFFFFF),
    infoContainer = Color(0xFFEDF5FF), // Carbon Blue 10
    onInfoContainer = Color(0xFF001141), // Carbon Blue 100
    premiumContainer = Color(0xFFD9FBFB), // Carbon Teal 10
    onPremiumContainer = Color(0xFF004144), // Carbon Teal 80
    shimmerBase = Color(0x1A525252), // Carbon Gray 70 con alpha
    shimmerMid = Color(0x33525252),
    textTertiary = Color(0xFF525252), // Carbon Gray 70
    textMuted = Color(0xFF6F6F6F), // Carbon Gray 60
    borderDefault = Color(0xFF6F6F6F), // Carbon Gray 60
    borderStrong = Color(0xFF525252), // Carbon Gray 70
    dividerSubtle = Color(0xFFE0E0E0), // Carbon Gray 20
    compraContainer = Color(0xFFD0E2FF),
    onCompraContainer = Color(0xFF002D9C),
    compraAccent = Color(0xFF0F62FE),
    ventaContainer = Color(0xFFA7F0BA),
    onVentaContainer = Color(0xFF044317),
    ventaAccent = Color(0xFF0E6027),
)

val DarkTcPalette = TcPalette(
    success = Color(0xFF42BE65), // Carbon Support Green 40 (g100)
    onSuccess = Color(0xFF161616),
    successContainer = Color(0xFF044317), // Carbon Green 80
    onSuccessContainer = Color(0xFFA7F0BA), // Carbon Green 20
    warning = Color(0xFFF1C21B), // mismo valor que light: Carbon mantiene el amarillo igual entre temas
    onWarning = Color(0xFF161616),
    warningContainer = Color(0xFF463C17), // sombra de Yellow 30 hacia Gray 100 (~78%) — ver LightTcPalette
    onWarningContainer = Color(0xFFFCF0C6), // tinte de Yellow 30 hacia blanco (~75%)
    info = Color(0xFF4589FF), // Carbon Support Info dark / Blue 50 — mismo valor que primary
    onInfo = Color(0xFF161616),
    infoContainer = Color(0xFF001D6C), // Carbon Blue 90
    onInfoContainer = Color(0xFFD0E2FF), // Carbon Blue 20
    premiumContainer = Color(0xFF022B30), // Carbon Teal 90
    onPremiumContainer = Color(0xFF9EF0F0), // Carbon Teal 20
    shimmerBase = Color(0x1AF4F4F4), // Carbon Gray 10 con alpha, overlay claro sobre fondo oscuro
    shimmerMid = Color(0x33F4F4F4),
    textTertiary = Color(0xFFC6C6C6), // Carbon Gray 30 (text-secondary dark)
    // Gray 60 (#6F6F6F, el textMuted/placeholder que usa Carbon) da solo 3.0:1
    // sobre `surface` dark — insuficiente para texto (mínimo 4.5:1). Se usa
    // Gray 50 en su lugar, un peldaño más claro.
    textMuted = Color(0xFF8D8D8D), // Carbon Gray 50
    borderDefault = Color(0xFF6F6F6F), // Carbon border-strong dark / Gray 60
    borderStrong = Color(0xFFC6C6C6), // Carbon Gray 30
    dividerSubtle = Color(0xFF393939), // Carbon border-subtle dark / Gray 80
    compraContainer = Color(0xFF001D6C),
    onCompraContainer = Color(0xFFD0E2FF),
    compraAccent = Color(0xFF4589FF),
    ventaContainer = Color(0xFF022D0D),
    onVentaContainer = Color(0xFFA7F0BA),
    ventaAccent = Color(0xFF42BE65),
)

// Colores de marca: NO son tokens de theme, son constantes fijas sin variante
// light/dark (mismo hex en cualquier contexto).
// PENDIENTE (ADR-028): los valores actuales provienen del isotipo de Tu-Pago-App,
// el repositorio de origen. TuCambio aún no define su identidad visual; hasta
// entonces estos dos valores son placeholders y NO deben presentarse como la
// marca de TuCambio. Reemplazar al fijar la identidad (ver docs/design-system/TOKENS.md §Marca).
object TcBrandColor {
    val Blue: Color = Color(0xFF00233F) // placeholder heredado de Tu-Pago-App
    val Green: Color = Color(0xFF00D54C) // placeholder heredado de Tu-Pago-App
}

val LocalTcPalette = staticCompositionLocalOf { LightTcPalette }

val MaterialTheme.tcPalette: TcPalette
    @Composable get() = LocalTcPalette.current

// Utilidad compartida: garantiza que un color de texto pase 4.5:1 sobre el
// fondo que le pasen, empujándolo hacia el extremo legible del tema
// (onSurface: navy en light, casi-blanco en dark) solo si de verdad hace
// falta. Pensada para componentes que reciben un color crudo (estado,
// categoría) y lo usan como texto sobre un tinte del mismo color — patrón
// que falló repetidamente en este código (Warning 1.7:1, Error ~3.8:1,
// TextTertiary ~4.4:1) porque nadie garantizaba el contraste en ese punto.
private fun contrastRatio(a: Color, b: Color): Float {
    val l1 = a.luminance() + 0.05f
    val l2 = b.luminance() + 0.05f
    return if (l1 > l2) l1 / l2 else l2 / l1
}

@Composable
fun Color.readableOn(background: Color, minContrast: Float = 4.5f): Color {
    if (contrastRatio(this, background) >= minContrast) return this
    val target = MaterialTheme.colorScheme.onSurface
    var result = this
    var mix = 0f
    while (mix < 0.9f && contrastRatio(result, background) < minContrast) {
        mix += 0.1f
        result = lerp(this, target, mix)
    }
    return result
}

@Suppress("Unused")
object TcColor {
    val FondoBase: Color @Composable get() = MaterialTheme.colorScheme.background
    val SuperficiePrimaria: Color @Composable get() = MaterialTheme.colorScheme.surface
    val SuperficieSecundaria: Color @Composable get() = MaterialTheme.colorScheme.surfaceVariant
    val SuperficieTerciaria: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerHigh
    val SuperficieElevada: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerHighest

    // Color de acción principal (Carbon Interactive Blue, MaterialTheme.colorScheme.primary).
    // Históricamente se llamó "PrimaryGreen*" porque antes devolvía el verde de
    // marca; desde el rebrand el verde de marca vive en TcColor.BrandGreen y el
    // verde semántico en TcColor.Success (dos verdes distintos).
    val PrimaryAction: Color @Composable get() = MaterialTheme.colorScheme.primary
    val PrimaryActionBright: Color @Composable get() = MaterialTheme.colorScheme.primary
    val PrimaryActionHover: Color @Composable get() = MaterialTheme.colorScheme.primary
    val PrimaryActionContainer: Color @Composable get() = MaterialTheme.colorScheme.primaryContainer
    val OnPrimaryContainer: Color @Composable get() = MaterialTheme.colorScheme.onPrimaryContainer

    // Verde de marca (placeholder heredado, ver TcBrandColor). Constante — NO
    // depende de light/dark. Úsalo solo para identidad/logo; "Success" es OTRO
    // verde (semántico, sí varía con el theme).
    val BrandGreen: Color get() = TcBrandColor.Green

    // Azul de marca (placeholder heredado, ver TcBrandColor).
    // Constante por el mismo motivo que BrandGreen. NO usar en
    // TextPrimary/secondary, que sí son neutros de Carbon dependientes del theme.
    val BrandBlue: Color get() = TcBrandColor.Blue

    val TextPrimary: Color @Composable get() = MaterialTheme.colorScheme.onSurface
    val TextSecondary: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
    val TextTertiary: Color @Composable get() = MaterialTheme.tcPalette.textTertiary
    val TextMuted: Color @Composable get() = MaterialTheme.tcPalette.textMuted
    val TextOnColor: Color @Composable get() = MaterialTheme.colorScheme.onPrimary
    val TextInverse: Color @Composable get() = MaterialTheme.colorScheme.inverseOnSurface

    val Success: Color @Composable get() = MaterialTheme.tcPalette.success
    val SuccessContainer: Color @Composable get() = MaterialTheme.tcPalette.successContainer
    val Error: Color @Composable get() = MaterialTheme.colorScheme.error
    val ErrorContainer: Color @Composable get() = MaterialTheme.colorScheme.errorContainer
    val Warning: Color @Composable get() = MaterialTheme.tcPalette.warning
    val WarningContainer: Color @Composable get() = MaterialTheme.tcPalette.warningContainer
    val Info: Color @Composable get() = MaterialTheme.tcPalette.info
    val InfoContainer: Color @Composable get() = MaterialTheme.tcPalette.infoContainer

    val PremiumContainer: Color @Composable get() = MaterialTheme.tcPalette.premiumContainer
    val OnPremiumContainer: Color @Composable get() = MaterialTheme.tcPalette.onPremiumContainer

    val ErrorBannerBg: Color @Composable get() = MaterialTheme.colorScheme.errorContainer
    val WarningBannerBg: Color @Composable get() = MaterialTheme.tcPalette.warningContainer
    val SuccessBannerBg: Color @Composable get() = MaterialTheme.tcPalette.successContainer
    val InfoBannerBg: Color @Composable get() = MaterialTheme.tcPalette.infoContainer

    // Acentos de operación: distinguen COMPRA y VENTA sin usar colores de bandera
    // ni reutilizar estados de éxito/error. Son categorías de negocio, no estados.
    val CompraContainer: Color @Composable get() = MaterialTheme.tcPalette.compraContainer
    val OnCompraContainer: Color @Composable get() = MaterialTheme.tcPalette.onCompraContainer
    val CompraAccent: Color @Composable get() = MaterialTheme.tcPalette.compraAccent
    val VentaContainer: Color @Composable get() = MaterialTheme.tcPalette.ventaContainer
    val OnVentaContainer: Color @Composable get() = MaterialTheme.tcPalette.onVentaContainer
    val VentaAccent: Color @Composable get() = MaterialTheme.tcPalette.ventaAccent

    val BorderSubtle: Color @Composable get() = MaterialTheme.tcPalette.dividerSubtle
    val BorderMedium: Color @Composable get() = MaterialTheme.tcPalette.borderDefault
    val BorderStrong: Color @Composable get() = MaterialTheme.tcPalette.borderStrong
    val BorderAccent: Color @Composable get() = MaterialTheme.colorScheme.primary
    val BorderFocus: Color @Composable get() = MaterialTheme.colorScheme.tertiary

    val Scrim: Color @Composable get() = MaterialTheme.colorScheme.scrim
    val DisabledAlpha: Color @Composable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)

    val ShimmerBase: Color @Composable get() = MaterialTheme.tcPalette.shimmerBase
    val ShimmerMid: Color @Composable get() = MaterialTheme.tcPalette.shimmerMid

}

// LightColors / DarkColors: usados por Glance widgets (no tienen contexto
// Compose). BrandGreen y Success son dos verdes DISTINTOS: BrandGreen es el
// verde del isotipo (flecha, widgets); Success es el verde semántico.
@Suppress("Unused", "MemberVisibilityCanBePrivate")
object LightColors {
    val FondoBase: Color = LightColorScheme.background
    val BrandGreen: Color = TcBrandColor.Green
    val BrandBlue: Color = TcBrandColor.Blue
    val TextSecondary: Color = LightColorScheme.onSurfaceVariant
    val TextTertiary: Color = LightTcPalette.textTertiary
    val Success: Color = LightTcPalette.success
    val Error: Color = LightColorScheme.error
    val TextMuted: Color = LightTcPalette.textMuted
}

@Suppress("Unused", "MemberVisibilityCanBePrivate")
object DarkColors {
    val FondoBase: Color = DarkColorScheme.background
    val BrandGreen: Color = TcBrandColor.Green
    val BrandBlue: Color = TcBrandColor.Blue
    val TextSecondary: Color = DarkColorScheme.onSurfaceVariant
    val TextTertiary: Color = DarkTcPalette.textTertiary
    val Success: Color = DarkTcPalette.success
    val Error: Color = DarkColorScheme.error
    val TextMuted: Color = DarkTcPalette.textMuted
}

// Acentos categóricos para tiles/widgets (métricas del dashboard, badges de
// categoría). Cada tono viene del mismo grado de saturación (~60, "mid-tone
// fuerte") para que ningún color domine visualmente sobre los demás, y cada
// uno trae su propio par onX ya verificado por contraste — así ningún tile
// vuelve a quedar con texto illegible sobre su propio fondo (ver Yellow,
// que necesita texto oscuro y no blanco).
object TcAccent {
    val Blue = Color(0xFF0043CE)
    val OnBlue = Color(0xFFFFFFFF)

    val Teal = Color(0xFF005D5D)
    val OnTeal = Color(0xFFFFFFFF)

    val Purple = Color(0xFF6929C4)
    val OnPurple = Color(0xFFFFFFFF)

    val Green = Color(0xFF198038)
    val OnGreen = Color(0xFFFFFFFF)

    val Yellow = Color(0xFFF1C21B)
    val OnYellow = Color(0xFF161616)

    val Magenta = Color(0xFFD02670)
    val OnMagenta = Color(0xFFFFFFFF)

    val Red = Color(0xFFDA1E28)
    val OnRed = Color(0xFFFFFFFF)

    val Gray = Color(0xFF525252)
    val OnGray = Color(0xFFFFFFFF)
}

@Suppress("Unused")
object TcElevationColors {
    val E1: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerLow
    val E2: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainer
    val E3: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerHigh
    val E4: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerHighest
}
