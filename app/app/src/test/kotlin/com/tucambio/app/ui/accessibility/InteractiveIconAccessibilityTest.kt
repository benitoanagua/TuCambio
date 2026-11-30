package com.tucambio.app.ui.accessibility

import org.junit.Assert.fail
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText

/**
 * Guardrail JVM equivalente a un lint liviano (docs/design-system/ACCESSIBILITY.md).
 *
 * Todo `IconButton` debe contener un `Icon(...)` cuyos argumentos declaren
 * `contentDescription` (texto o `null` explícito si el control ya está
 * etiquetado por semántica propia). Se analizan los paréntesis balanceados,
 * de modo que una coma cualquiera no cuenta como descripción.
 */
class InteractiveIconAccessibilityTest {
    @Test
    fun `iconos dentro de IconButton declaran contentDescription`() {
        val root = Path.of("src/main/kotlin")
        check(Files.exists(root)) { "No se encontró el árbol de fuentes en $root" }
        val violations = mutableListOf<String>()

        Files.walk(root).use { paths ->
            paths.filter { it.isRegularFile() && it.extension == "kt" }.forEach { file ->
                val text = file.readText()
                var from = 0
                while (true) {
                    val start = text.indexOf("IconButton(", from)
                    if (start < 0) break
                    from = start + "IconButton(".length
                    val bodyEnd = balancedEnd(text, from - 1)
                    // el lambda de contenido sigue a los argumentos: { Icon(...) }
                    val lambdaEnd = if (text.getOrNull(bodyEnd) == ' ' || text.getOrNull(bodyEnd) == '{')
                        lambdaEnd(text, bodyEnd) else bodyEnd
                    val region = text.substring(start, minOf(lambdaEnd, text.length))
                    val iconAt = region.indexOf("Icon(")
                    if (iconAt < 0) continue
                    val iconArgs = region.substring(iconAt + "Icon(".length, balancedEnd(region, iconAt + "Icon".length) - 1)
                    if ("contentDescription" !in iconArgs) {
                        violations += "$file:${text.substring(0, start).count { it == '\n' } + 1}"
                    }
                }
            }
        }
        if (violations.isNotEmpty()) {
            fail("Icon interactivo sin contentDescription: ${violations.joinToString()}")
        }
    }

    /** Índice posterior al paréntesis que cierra el abierto en [openIndex]. */
    private fun balancedEnd(text: String, openIndex: Int): Int {
        var depth = 0
        var i = openIndex
        while (i < text.length) {
            when (text[i]) {
                '(' -> depth++
                ')' -> { depth--; if (depth == 0) return i + 1 }
            }
            i++
        }
        return text.length
    }

    /** Índice posterior a la llave que cierra el lambda que empieza en/tras [from]. */
    private fun lambdaEnd(text: String, from: Int): Int {
        val open = text.indexOf('{', from)
        if (open < 0) return from
        var depth = 0
        var i = open
        while (i < text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> { depth--; if (depth == 0) return i + 1 }
            }
            i++
        }
        return text.length
    }
}
