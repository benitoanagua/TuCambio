package com.tucambio.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.tucambio.app.ui.theme.TcIcons
import com.tucambio.app.ui.theme.TcTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ADR-045: la barra inferior muestra máximo 5 destinos con etiquetas de
 * una sola línea. Este test monta `TcBottomNav` a 320 dp y 360 dp con
 * fontScale 1.3 (accesibilidad) y exige `lineCount == 1` en cada etiqueta
 * y que los items no se solapen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class TcBottomNavLayoutTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val items = listOf(
        TcBottomNavItem("Inicio", "home", TcIcons.Home),
        TcBottomNavItem("Operaciones", "operations", TcIcons.ArrowsHorizontal),
        TcBottomNavItem("Movimientos", "movements", TcIcons.Finance),
        TcBottomNavItem("Caja", "caja", TcIcons.Wallet),
        TcBottomNavItem("Más", "more", TcIcons.Menu, badge = true),
    )

    private fun setNav(widthDp: Int, fontScale: Float = 1.3f) {
        composeTestRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale),
            ) {
                TcTheme {
                    Box(Modifier.width(widthDp.dp)) {
                        TcBottomNav(items = items, selectedRoute = "home", onSelect = {})
                    }
                }
            }
        }
    }

    private fun lineCount(text: String): Int {
        val node = composeTestRule.onNodeWithText(text).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult]
            ?.action?.invoke(results)
        assertTrue("sin TextLayoutResult para \"$text\"", results.isNotEmpty())
        return results[0].lineCount
    }

    @Test
    fun `etiquetas de la barra son de una sola linea a 320dp fontScale 1_3`() {
        setNav(320)
        items.forEach { item ->
            assertEquals("\"${item.label}\" ocupa mas de una linea", 1, lineCount(item.label))
        }
    }

    @Test
    fun `etiquetas de la barra son de una sola linea a 360dp fontScale 1_3`() {
        setNav(360)
        items.forEach { item ->
            assertEquals("\"${item.label}\" ocupa mas de una linea", 1, lineCount(item.label))
        }
    }

    @Test
    fun `items de la barra no se solapan a 320dp`() {
        setNav(320)
        val bounds = items.map { item ->
            composeTestRule.onNodeWithText(item.label, useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
        }
        bounds.zipWithNext().forEach { (a, b) ->
            assertTrue("items solapados: $a vs $b", a.right <= b.left + 0.5f)
        }
    }
}
