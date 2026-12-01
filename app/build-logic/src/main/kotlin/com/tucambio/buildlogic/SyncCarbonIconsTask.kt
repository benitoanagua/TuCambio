package com.tucambio.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import java.net.URI
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.GZIPInputStream

/**
 * `syncCarbonIcons`: descarga `@carbon/icons` (versión y checksum fijados),
 * extrae los SVG del subconjunto curado y regenera
 * `ui/theme/TcIconVectors.kt` como `ImageVector` de Compose.
 *
 * El archivo generado es fuente vendorizada (Apache-2.0, ver NOTICE); la
 * tarea es reproducible: regenerarla produce exactamente el mismo archivo.
 * Si el paquete upstream cambia, hay que subir [CARBON_ICONS_VERSION] y
 * [CARBON_ICONS_SHA512] a propósito.
 */
abstract class SyncCarbonIconsTask : DefaultTask() {

    // Sin @OutputFile a propósito: la salida es fuente versionada dentro de
    // src/main; declararla salida crearía una dependencia implícita con las
    // tareas de compilación. La tarea es una herramienta manual de sync.
    @get:Internal
    abstract val outputFile: RegularFileProperty

    @TaskAction
    fun sync() {
        val meta = fetchJson("https://registry.npmjs.org/@carbon/icons/$CARBON_ICONS_VERSION")
        val tarball = jsonString(meta, "dist", "tarball")
        val tgz = download(tarball)
        val actual = "sha512-" + Base64.getEncoder().encodeToString(
            MessageDigest.getInstance("SHA-512").digest(tgz)
        )
        check(actual == CARBON_ICONS_INTEGRITY) {
            "Checksum de @carbon/icons $CARBON_ICONS_VERSION no coincide: " +
                "esperado $CARBON_ICONS_INTEGRITY, obtenido $actual"
        }

        val svgs = extractSvgs(tgz)
        val missing = CURATED.filter { it.value !in svgs }
        check(missing.isEmpty()) {
            "Iconos Carbon ausentes en @$CARBON_ICONS_VERSION: " +
                missing.entries.joinToString { "${it.key}→${it.value}" }
        }

        val sb = StringBuilder()
        sb.append("// Generado por la tarea Gradle syncCarbonIcons — NO editar a mano.\n")
        sb.append("// Fuente: @carbon/icons v$CARBON_ICONS_VERSION (Apache-2.0).\n")
        sb.append("// Licencia: ver app/NOTICE-carbon-icons.txt\n\n")
        sb.append("package com.tucambio.app.ui.theme\n\n")
        sb.append("import androidx.compose.ui.graphics.Color\n")
        sb.append("import androidx.compose.ui.graphics.PathFillType\n")
        sb.append("import androidx.compose.ui.graphics.SolidColor\n")
        sb.append("import androidx.compose.ui.graphics.vector.ImageVector\n")
        sb.append("import androidx.compose.ui.graphics.vector.PathParser\n")
        sb.append("import androidx.compose.ui.unit.dp\n\n")
        sb.append(
            """private fun carbonIcon(name: String, vararg paths: Pair<String, PathFillType>): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 32.dp,
        defaultHeight = 32.dp,
        viewportWidth = 32f,
        viewportHeight = 32f,
    ).apply {
        paths.forEach { (d, rule) ->
            addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                pathFillType = rule,
                fill = SolidColor(Color.Black),
            )
        }
    }.build()

object TcIconVectors {
"""
        )
        for ((kotlinName, carbonName) in CURATED.toSortedMap()) {
            val specs = SvgIconParser.parse(svgs.getValue(carbonName))
            check(specs.isNotEmpty()) { "El SVG de '$carbonName' no produjo paths" }
            val args = specs.joinToString(", ") { spec ->
                val rule = when (spec.fillRule) {
                    SvgIconParser.FillRule.NonZero -> "PathFillType.NonZero"
                    SvgIconParser.FillRule.EvenOdd -> "PathFillType.EvenOdd"
                }
                "\"${spec.d.replace("\\", "\\\\").replace("\"", "\\\"")}\" to $rule"
            }
            sb.append("    val $kotlinName = carbonIcon(\"TcIcon$kotlinName\", $args)\n")
        }
        sb.append("}\n")

        val out = outputFile.get().asFile
        out.parentFile.mkdirs()
        val content = sb.toString()
        if (out.exists() && out.readText() == content) {
            logger.lifecycle("TcIconVectors.kt ya está al día ($CARBON_ICONS_VERSION)")
        } else {
            out.writeText(content)
            logger.lifecycle("TcIconVectors.kt regenerado desde @carbon/icons $CARBON_ICONS_VERSION")
        }
    }

    private fun fetchJson(url: String): String =
        URI(url).toURL().readText(Charsets.UTF_8)

    private fun download(url: String): ByteArray =
        URI(url).toURL().readBytes()

    /** Extrae el contenido SVG de cada icono del tarball (tamaño 32). */
    private fun extractSvgs(tgz: ByteArray): Map<String, String> {
        val result = mutableMapOf<String, String>()
        GZIPInputStream(tgz.inputStream()).use { gz ->
            val tar = gz.readAllBytes()
            var offset = 0
            while (offset + 512 <= tar.size) {
                val header = tar.copyOfRange(offset, offset + 512)
                if (header.all { it == 0.toByte() }) break
                val name = cString(header, 0, 100)
                val size = header.copyOfRange(124, 136).toString(Charsets.US_ASCII)
                    .trim { it <= ' ' }.toLong(8)
                val dataStart = offset + 512
                val data = tar.copyOfRange(dataStart, dataStart + size.toInt().coerceAtMost(tar.size - dataStart))
                val svgName = name.removePrefix("package/")
                // Estructura del paquete: svg/<tamaño>/<nombre>.svg
                // (p. ej. svg/32/add.svg). Solo interesa el tamaño 32.
                if (svgName.startsWith("svg/32/") && svgName.endsWith(".svg") &&
                    !svgName.removePrefix("svg/32/").contains('/')) {
                    val iconName = svgName.removePrefix("svg/32/").removeSuffix(".svg")
                    result[iconName] = String(data, Charsets.UTF_8)
                }
                offset = dataStart + (((size + 511) / 512) * 512).toInt()
            }
        }
        return result
    }

    private fun cString(header: ByteArray, from: Int, len: Int): String {
        var end = from
        val limit = minOf(from + len, header.size)
        while (end < limit && header[end] != 0.toByte()) end++
        return String(header, from, end - from, Charsets.UTF_8)
    }

    /** Navegación mínima por claves en el JSON de metadatos del registry. */
    private fun jsonString(json: String, vararg keys: String): String {
        var rest = json
        for (key in keys) {
            val marker = "\"$key\""
            val i = rest.indexOf(marker)
            check(i >= 0) { "Clave '$key' ausente en metadatos de @carbon/icons" }
            rest = rest.substring(i + marker.length)
            val colon = rest.indexOf(':')
            rest = rest.substring(colon + 1).trimStart()
        }
        check(rest.startsWith("\"")) { "Valor no string para ${keys.last()}" }
        val end = rest.indexOf('"', 1)
        return rest.substring(1, end)
    }

    companion object {
        const val CARBON_ICONS_VERSION = "11.91.0"
        // sha512 del tarball @carbon/icons@11.91.0 (registry.npmjs.org).
        const val CARBON_ICONS_INTEGRITY =
            "sha512-XMFcuwdUHrrI+GK3ZB8TjueZoe2hD6ThCfMKT4ZO64aEvEYgqtpkQ+FvLs1KCWDysQbsMEnKdrheBx54vHTY4w=="

        /** Nombre Kotlin (camelCase) → archivo SVG en @carbon/icons. */
        val CURATED: Map<String, String> = linkedMapOf(
            "Add" to "add",
            "ArrowsHorizontal" to "arrows--horizontal",
            "Calendar" to "calendar",
            "Camera" to "camera",
            "Checkmark" to "checkmark",
            "CheckmarkFilled" to "checkmark--filled",
            "ChevronDown" to "chevron--down",
            "ChevronLeft" to "chevron--left",
            "ChevronRight" to "chevron--right",
            "ChevronUp" to "chevron--up",
            "Close" to "close",
            "CloudOffline" to "cloud--offline",
            "Copy" to "copy",
            "Currency" to "currency",
            "Download" to "download",
            "Edit" to "edit",
            "Error" to "error",
            "ErrorFilled" to "error--filled",
            "Filter" to "filter",
            "Finance" to "finance",
            "Home" to "home",
            "Image" to "image",
            "Information" to "information",
            "InformationFilled" to "information--filled",
            "Locked" to "locked",
            "Logout" to "logout",
            "Menu" to "menu",
            "Money" to "money",
            "Notification" to "notification",
            "OverflowMenu" to "overflow-menu--horizontal",
            "QrCode" to "qr-code",
            "Renew" to "renew",
            "Search" to "search",
            "Settings" to "settings",
            "Share" to "share",
            "Time" to "time",
            "TrashCan" to "trash-can",
            "Unlocked" to "unlocked",
            "Upload" to "upload",
            "UserAdmin" to "user--admin",
            "View" to "view",
            "ViewOff" to "view--off",
            "Wallet" to "wallet",
            "Warning" to "warning",
            "WarningFilled" to "warning--filled",
            "WifiOff" to "wifi--off",
        )
    }
}
