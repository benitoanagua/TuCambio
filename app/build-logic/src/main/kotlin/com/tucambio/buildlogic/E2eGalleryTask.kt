package com.tucambio.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText

/**
 * Genera `build/reports/e2e-gallery/index.html`: galería autocontenida
 * (HTML + imágenes por ruta relativa, sin JS ni dependencias externas)
 * de las capturas de flujo producidas por las pruebas E2E.
 *
 * Cada captura `NN-paso[-dark].png` puede llevar un sidecar `NN-paso[-dark].json`
 * escrito por `FlowRecorder` con {flow, role, step, title, assertion, theme}.
 */
@DisableCachingByDefault(because = "Salida de evidencia de testing, siempre fresca")
abstract class E2eGalleryTask : DefaultTask() {

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val capturesDir: DirectoryProperty

    @get:Input
    abstract val title: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    init {
        group = "verification"
        description = "Genera la galería HTML de capturas E2E en build/reports/e2e-gallery/"
    }

    @TaskAction
    fun generate() {
        val captures = capturesDir.get().asFile.toPath()
        if (!Files.isDirectory(captures)) {
            throw org.gradle.api.GradleException(
                "No hay capturas E2E en $captures. Ejecuta primero la tarea e2eTests.",
            )
        }

        data class Shot(
            val flow: String, val role: String, val file: Path,
            val step: Int, val title: String, val assertion: String, val theme: String,
        )

        val shots = mutableListOf<Shot>()
        Files.walk(captures).use { stream ->
            stream.filter { it.isRegularFile() && it.extension == "png" }
                .forEach { png ->
                    val rel = captures.relativize(png).toString()
                    val parts = rel.split(File.separator)
                    // <flujo>/<rol>/<NN-paso>[-dark].png
                    val flow = parts.getOrElse(0) { "general" }
                    val role = parts.getOrElse(1) { "sin-rol" }
                    val base = parts.last().substringBeforeLast('.')
                    val theme = if (base.endsWith("-dark")) "dark" else "light"
                    val step = base.removeSuffix("-dark").toIntOrNull()
                        ?: Regex("""(\d+)""").find(base)?.groupValues?.get(1)?.toIntOrNull() ?: 0

                    val metaFile = png.resolveSibling(png.fileName.toString().replace(".png", ".json"))
                    var stepTitle = base
                    var assertion = ""
                    var metaFlow = flow
                    var metaRole = role
                    if (Files.isRegularFile(metaFile)) {
                        runCatching {
                            val meta = groovy.json.JsonSlurper()
                                .parseText(metaFile.readText(StandardCharsets.UTF_8)) as Map<*, *>
                            stepTitle = meta["title"] as? String ?: stepTitle
                            assertion = meta["assertion"] as? String ?: ""
                            metaFlow = meta["flow"] as? String ?: flow
                            metaRole = meta["role"] as? String ?: role
                        }
                    }
                    shots += Shot(metaFlow, metaRole, png, step, stepTitle, assertion, theme)
                }
        }

        if (shots.isEmpty()) {
            throw org.gradle.api.GradleException(
                "La tarea e2eTests no produjo capturas en $captures.",
            )
        }

        val out = outputDir.get().asFile.toPath()
        Files.createDirectories(out)
        val html = buildString {
            appendLine("<!DOCTYPE html>")
            appendLine("""<html lang="es"><head><meta charset="utf-8">""")
            appendLine("""<title>${esc(title.get())}</title>""")
            appendLine("""<style>
body{font-family:system-ui,sans-serif;margin:2rem;background:#f6f6f4;color:#1c1c1a}
h1{font-size:1.4rem}h2{font-size:1.1rem;margin-top:2rem}
h3{font-size:1rem;margin-top:1.2rem}
.grid{display:flex;flex-wrap:wrap;gap:1rem}
figure{margin:0;background:#fff;border:1px solid #ddd;border-radius:8px;padding:.5rem;max-width:360px}
img{max-width:100%;display:block}
figcaption{font-size:.85rem;color:#444;margin-top:.35rem}
.meta{font-size:.8rem;color:#666}
.badge{display:inline-block;background:#eef;border-radius:4px;padding:0 .3rem;font-size:.75rem}
</style></head><body>""")
            appendLine("<h1>${esc(title.get())}</h1>")
            appendLine("""<p class="meta">Capturas generadas por las pruebas E2E (Robolectric + Compose).
            Evidencia de UX, no baseline de regresión. Generado por <code>./gradlew e2eGallery</code>.</p>""")

            shots.groupBy { it.flow }.toSortedMap().forEach { (flow, flowShots) ->
                appendLine("<h2>Flujo: ${esc(flow)}</h2>")
                flowShots.groupBy { it.role }.toSortedMap().forEach { (role, roleShots) ->
                    appendLine("<h3>Rol: ${esc(role)}</h3><div class=\"grid\">")
                    roleShots.sortedWith(compareBy({ it.step }, { it.theme })).forEach { s ->
                        val rel = captures.relativize(s.file).toString()
                            .replace(File.separatorChar, '/')
                        // La galería vive en build/reports/e2e-gallery/;
                        // las capturas en build/outputs/e2e-screens/ → ../../outputs/...
                        val href = "../../outputs/e2e-screens/$rel"
                        appendLine("<figure><img src=\"$href\" loading=\"lazy\" alt=\"${esc(s.title)}\">")
                        appendLine("<figcaption><span class=\"badge\">paso ${s.step}</span> " +
                            "${esc(s.title)} <span class=\"badge\">${s.theme}</span><br>" +
                            "<span class=\"meta\">${esc(s.assertion)}</span></figcaption></figure>")
                    }
                    appendLine("</div>")
                }
            }
            appendLine("</body></html>")
        }

        Files.writeString(out.resolve("index.html"), html, StandardCharsets.UTF_8)
        logger.lifecycle("Galería E2E generada: ${out.resolve("index.html")} (${shots.size} capturas)")
    }

    private fun esc(s: String) = buildString {
        for (c in s) when (c) {
            '&' -> append("&amp;"); '<' -> append("&lt;"); '>' -> append("&gt;")
            '"' -> append("&quot;"); else -> append(c)
        }
    }
}
