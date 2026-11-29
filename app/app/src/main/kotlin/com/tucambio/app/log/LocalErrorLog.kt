package com.tucambio.app.log

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * G-AUX-04: registro local rotativo de errores (sin envío externo).
 * Archivo `filesDir/logs/app-errors.log` con máximo MAX_BYTES; al superarlo
 * se conserva una sola generación anterior (`app-errors.log.1`).
 */
class LocalErrorLog(private val dir: File) {

    private val file get() = File(dir, "app-errors.log")
    private val rotated get() = File(dir, "app-errors.log.1")
    private val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    @Synchronized
    fun record(throwable: Throwable, tag: String? = null) {
        runCatching {
            dir.mkdirs()
            rotateIfNeeded()
            file.appendText(
                "${stamp.format(Date())} ${tag?.let { "[$it] " } ?: ""}" +
                    "${throwable.javaClass.simpleName}: ${throwable.message}\n" +
                    (throwable.stackTraceToString().lineSequence().take(12)
                        .joinToString("\n") { "  $it" }) + "\n"
            )
        }
    }

    fun recent(maxLines: Int = 200): String = runCatching {
        buildString {
            if (rotated.exists()) append(rotated.readText())
            if (file.exists()) append(file.readText())
        }.lines().takeLast(maxLines).joinToString("\n")
    }.getOrDefault("")

    private fun rotateIfNeeded() {
        if (file.length() <= MAX_BYTES) return
        if (rotated.exists()) rotated.delete()
        file.renameTo(rotated)
    }

    companion object {
        const val MAX_BYTES = 256L * 1024

        fun forContext(context: Context): LocalErrorLog =
            LocalErrorLog(File(context.filesDir, "logs"))
    }
}
