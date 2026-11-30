package com.tucambio.app.ui.theme

import org.junit.Assert.fail
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText

/**
 * Guard de tokens (Fase 7, ADOPCION.md): ningún literal de diseño fuera de
 * `ui/theme/`. Falla ante:
 *  - `Color(0x…)` — los colores solo viven en `ui/theme/TcColor.kt`;
 *  - `<n>.dp` / `<n>sp` literales — espaciado/tipografía vía `TcSpacing`/`TcType`;
 *  - `<n>L` con ≥4 dígitos en `ui/` — offsets/duraciones en ms vía tokens o
 *    `TimeUnit` (los `86_400_000L`/`3_600_000L` de dominio en `application/`
 *    y `data/` son lógica de negocio, no diseño, y quedan fuera del alcance).
 *
 * Excepciones explícitas (archivo → motivo):
 *  - todo `ui/theme/` completo: es donde viven los tokens.
 */
class DesignTokenGuardTest {

    private data class Rule(
        val name: String,
        val regex: Regex,
        val scope: (Path) -> Boolean = { true },
    )

    private val rules = listOf(
        Rule("Color(0x…)", Regex("""Color\(0x""")),
        Rule("literal dp", Regex("""\b\d+(?:\.\d+)?\.dp\b""")),
        Rule("literal sp", Regex("""\b\d+(?:\.\d+)?\.sp\b""")),
        Rule(
            "literal ms en ui/",
            Regex("""\b\d[\d_]{3,}L\b"""),
            scope = { it.toString().contains("/ui/") },
        ),
    )

    @Test
    fun `no hay literales de diseno fuera de ui-theme`() {
        val root = Path.of("src/main/kotlin")
        check(Files.exists(root)) { "No se encontró el árbol de fuentes en $root" }
        val violations = mutableListOf<String>()

        Files.walk(root).use { paths ->
            paths.filter { it.isRegularFile() && it.extension == "kt" }
                .filter { !it.toString().replace('\\', '/').contains("/ui/theme/") }
                .forEach { file ->
                    val rel = file.toString().replace('\\', '/')
                    file.readText().lines().forEachIndexed { idx, line ->
                        // Los imports de unit no son literales de diseño.
                        if (line.trimStart().startsWith("import ")) return@forEachIndexed
                        rules.filter { it.scope(file) }.forEach { rule ->
                            if (rule.regex.containsMatchIn(line)) {
                                violations += "$rel:${idx + 1} [${rule.name}] ${line.trim()}"
                            }
                        }
                    }
                }
        }
        if (violations.isNotEmpty()) {
            fail(
                "Literales de diseño fuera de ui/theme (usa TcSpacing/TcType/TcColor):\n" +
                    violations.joinToString("\n"),
            )
        }
    }
}
