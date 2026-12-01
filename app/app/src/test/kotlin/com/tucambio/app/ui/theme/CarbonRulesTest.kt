package com.tucambio.app.ui.theme

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reglas anti-regresión de Carbon (ADR-034), verificadas sobre el código
 * fuente de producción en JVM — sin emulador ni goldens:
 *
 * a) Ningún fuente importa `androidx.compose.material.icons`.
 * b) Ningún fuente usa `ElevatedCard`, `CircleShape` ni `RoundedCornerShape`
 *    fuera de `ui/theme` (esquinas rectas; la píldora vive en TcShapes.Tag).
 * c) Ningún fuente usa literales `Color(0x…)`, `N.dp` o `N.sp` fuera de
 *    `ui/theme` (todo color/geometría sale de tokens).
 * d) Todo `Icon(` accionable declara `contentDescription` (posicional o
 *    nombrado); los targets táctiles se verifican vía tokens (TouchTarget
 *    = 48 dp) y el test de contraste WCAG existente.
 */
class CarbonRulesTest {

    private val mainSrc = File("src/main/kotlin")

    private fun sources(): List<File> =
        mainSrc.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
            .also { assertTrue("No se encontró src/main/kotlin", it.isNotEmpty()) }

    private fun isThemeFile(f: File): Boolean =
        f.path.replace('\\', '/').contains("/ui/theme/") ||
            f.path.replace('\\', '/').endsWith("/ui/theme.kt")

    @Test
    fun noMaterialIconsImports() {
        val offenders = sources()
            .filter { it.readText().contains("androidx.compose.material.icons") }
            .map { it.path }
        assertTrue("Imports de Material Icons prohibidos: $offenders", offenders.isEmpty())
    }

    @Test
    fun noRoundedShapesOutsideTheme() {
        val offenders = mutableListOf<String>()
        sources().filter { !isThemeFile(it) }.forEach { f ->
            val text = f.readText()
            if (text.contains("RoundedCornerShape") ||
                text.contains("CircleShape") ||
                Regex("""\bElevatedCard\b|elevatedCardColors|cardElevation""").containsMatchIn(text)
            ) {
                offenders += f.path
            }
        }
        assertTrue("Formas no-Carbon fuera de ui/theme: $offenders", offenders.isEmpty())
    }

    @Test
    fun noLiteralColorsOrDimensionsOutsideTheme() {
        val colorLiteral = Regex("""Color\(0x[0-9A-Fa-f]+\)""")
        val dimLiteral = Regex("""\b\d+(\.\d+)?\s*\.(dp|sp)\b""")
        val offenders = mutableListOf<String>()
        sources().filter { !isThemeFile(it) }.forEach { f ->
            f.readText().lines().forEachIndexed { i, line ->
                if (colorLiteral.containsMatchIn(line) || dimLiteral.containsMatchIn(line)) {
                    offenders += "${f.path}:${i + 1}: ${line.trim()}"
                }
            }
        }
        assertTrue(
            "Literales de color/dimensión fuera de ui/theme:\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    @Test
    fun actionableIconsDeclareContentDescription() {
        val offenders = mutableListOf<String>()
        sources().forEach { f ->
            val lines = f.readText().lines()
            lines.forEachIndexed { i, line ->
                if (!Regex("""\bIcon\(""").containsMatchIn(line) || line.contains("import ")) {
                    return@forEachIndexed
                }
                // Ventana de la llamada (hasta 10 líneas o cierre de línea
                // con ')' balanceado simple).
                val window = lines.subList(i, minOf(i + 10, lines.size)).joinToString("\n")
                val hasNamed = window.contains("contentDescription")
                // Segunda argumento posicional en llamada de una sola línea.
                val hasPositional =
                    Regex("""Icon\([^,\n]+,\s*[^)\n]+\)""").containsMatchIn(line)
                if (!hasNamed && !hasPositional) {
                    offenders += "${f.path}:${i + 1}: ${line.trim()}"
                }
            }
        }
        assertTrue(
            "Icon sin contentDescription:\n" + offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    @Test
    fun touchTargetsUseCarbonMinimum() {
        assertTrue(TcSpacing.TouchTarget.value.toInt() >= 48)
        assertTrue(TcSpacing.ControlLarge.value.toInt() >= 48)
        assertTrue(TcIcons.Md.value.toInt() == 20)
        assertTrue(TcIcons.Lg.value.toInt() == 24)
    }
}
