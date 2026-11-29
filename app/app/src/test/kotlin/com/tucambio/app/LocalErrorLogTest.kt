package com.tucambio.app

import com.tucambio.app.log.LocalErrorLog
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** G-AUX-04: registro local rotativo de errores. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LocalErrorLogTest {

    @get:Rule val tmp = TemporaryFolder()

    private fun log() = LocalErrorLog(tmp.root)

    @Test
    fun `registra error con traza y lo recupera`() {
        val l = log()
        l.record(IllegalStateException("fallo de prueba"), "test")
        val text = l.recent()
        assertTrue(text.contains("IllegalStateException"))
        assertTrue(text.contains("fallo de prueba"))
        assertTrue(text.contains("[test]"))
    }

    @Test
    fun `rota el archivo al superar el maximo y conserva generacion anterior`() {
        val l = log()
        // Supera MAX_BYTES (256 KB) con mensajes grandes.
        val big = "x".repeat(20_000)
        repeat(20) { l.record(RuntimeException("error-$it-$big"), "bulk") }
        val recent = l.recent(maxLines = 5)
        assertTrue(recent.isNotBlank())
        assertTrue(java.io.File(tmp.root, "app-errors.log.1").exists())
    }
}
