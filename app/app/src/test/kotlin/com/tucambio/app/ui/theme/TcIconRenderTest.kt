package com.tucambio.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Render real de cada icono Carbon (Robolectric + Compose, sin emulador):
 * pinta todos los `TcIcons.*` a 24 dp sobre fondo claro con tinte oscuro y
 * sobre fondo oscuro con tinte claro, y exige píxeles pintados en ambos.
 * Los iconos `*Filled` además deben mostrar píxeles de ambos colores en la
 * región central (el símbolo queda como hueco, no tapado).
 *
 * La imagen generada por `captureToImage` se analiza en memoria; nada se
 * escribe fuera de `build/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class TcIconRenderTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @org.junit.Before
    fun enableRoboRecord() {
        // Sin el task de Gradle de Roborazzi, captureRoboImage es no-op;
        // la propiedad de record lo activa y la salida queda en build/.
        System.setProperty("roborazzi.test.record", "true")
    }

    @org.junit.After
    fun disableRoboRecord() {
        System.clearProperty("roborazzi.test.record")
    }

    private data class IconCase(val name: String, val vector: ImageVector, val filled: Boolean)

    private fun icons(): List<IconCase> {
        val filled = setOf("checkmarkFilled", "errorFilled", "informationFilled", "warningFilled")
        return TcIcons::class.java.declaredMethods
            .filter {
                it.name.startsWith("get") && it.parameterCount == 0 &&
                    it.returnType == ImageVector::class.java
            }
            .map {
                val name = it.name.removePrefix("get").replaceFirstChar { c -> c.lowercase() }
                IconCase(name, it.invoke(TcIcons) as ImageVector, name in filled)
            }
            .sortedBy { it.name }
    }

    private fun iconGrid(dark: Boolean): @Composable () -> Unit = {
        val bg = if (dark) Color(0xFF161616) else Color(0xFFFFFFFF)
        val tint = if (dark) Color(0xFFF4F4F4) else Color(0xFF161616)
        Column(
            Modifier.fillMaxSize().background(bg),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            icons().chunked(COLS).forEach { rowIcons ->
                Row {
                    rowIcons.forEach { icon ->
                        Box(
                            Modifier
                                .size(CELL)
                                .testTag("icon-${icon.name}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = icon.vector,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(ICON_SIZE),
                            )
                        }
                    }
                }
            }
        }
    }

    private fun renderAndAssert(dark: Boolean) {
        composeTestRule.setContent { iconGrid(dark)() }
        composeTestRule.waitForIdle()
        val bgColor = if (dark) 0xFF161616.toInt() else 0xFFFFFFFF.toInt()
        val tintColor = if (dark) 0xFFF4F4F4.toInt() else 0xFF161616.toInt()
        val outDir = File("build/test-output/icon-render/${if (dark) "dark" else "light"}")
        outDir.mkdirs()
        icons().forEach { icon ->
            val file = File(outDir, "${icon.name}.png")
            composeTestRule.onNodeWithTag("icon-${icon.name}").captureRoboImage(file)
            val androidBitmap = BitmapFactory.decodeFile(file.absolutePath)
                ?: error("No se pudo decodificar ${file.absolutePath}")
            val w = androidBitmap.width
            val h = androidBitmap.height
            val px = IntArray(w * h)
            androidBitmap.getPixels(px, 0, w, 0, 0, w, h)
            var iconPx = 0
            var centerBg = 0
            var centerIcon = 0
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val c = px[y * w + x]
                    val toIcon = dist2(c, tintColor) <= dist2(c, bgColor)
                    if (toIcon) iconPx++
                    val inCenter = x in w / 4 until (3 * w) / 4 &&
                        y in h / 4 until (3 * h) / 4
                    if (inCenter) {
                        if (toIcon) centerIcon++ else centerBg++
                    }
                }
            }
            val total = w * h
            assertTrue(
                "${icon.name} casi vacío en ${if (dark) "oscuro" else "claro"} " +
                    "(iconPx=$iconPx de $total)",
                iconPx >= 8 && iconPx * 200 >= total,
            )
            if (icon.filled) {
                assertTrue(
                    "${icon.name} no muestra el hueco del símbolo en " +
                        "${if (dark) "oscuro" else "claro"} (centerBg=$centerBg)",
                    centerBg >= 3,
                )
                assertTrue(
                    "${icon.name} sin símbolo en región central (centerIcon=$centerIcon)",
                    centerIcon >= 3,
                )
            }
        }
    }

    private fun dist2(c: Int, ref: Int): Int {
        val dr = ((c shr 16) and 0xFF) - ((ref shr 16) and 0xFF)
        val dg = ((c shr 8) and 0xFF) - ((ref shr 8) and 0xFF)
        val db = (c and 0xFF) - (ref and 0xFF)
        return dr * dr + dg * dg + db * db
    }

    @Test
    fun `todos los iconos se pintan en tema claro`() = renderAndAssert(dark = false)

    @Test
    fun `todos los iconos se pintan en tema oscuro`() = renderAndAssert(dark = true)

    private companion object {
        const val COLS = 6
        val CELL = 56.dp
        val ICON_SIZE = 24.dp
    }
}
