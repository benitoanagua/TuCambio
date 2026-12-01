package com.tucambio.app.ui.theme

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorNode
import androidx.compose.ui.graphics.vector.VectorPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regresión estructural de los vector Carbon generados por
 * `syncCarbonIcons` (ADR-034 + corrección del conversor SVG):
 *
 * a) Ningún `TcIcons.*` está vacío.
 * b) Los iconos `*Filled` conservan el símbolo como subpath (hueco bajo
 *    fill-rule NonZero) — el `inner-path` auxiliar ya no se pinta.
 * c) `OverflowMenu` tiene sus tres círculos y `WifiOff` conserva el punto.
 */
class TcIconVectorsTest {

    /** Todos los ImageVector expuestos por TcIcons (getters → TcIconVectors). */
    private fun icons(): Map<String, ImageVector> =
        TcIcons::class.java.declaredMethods
            .filter {
                it.name.startsWith("get") && it.parameterCount == 0 &&
                    it.returnType == ImageVector::class.java
            }
            .associate {
                it.name.removePrefix("get").replaceFirstChar { c -> c.lowercase() } to
                    it.invoke(TcIcons) as ImageVector
            }
            .also { assertTrue("TcIcons no expone vectores", it.isNotEmpty()) }

    private fun pathsOf(node: VectorNode, out: MutableList<VectorPath> = mutableListOf()) {
        when (node) {
            is VectorPath -> out += node
            is VectorGroup -> node.forEach { pathsOf(it, out) }
        }
    }

    private fun pathsOf(v: ImageVector): List<VectorPath> {
        val out = mutableListOf<VectorPath>()
        pathsOf(v.root, out)
        return out
    }

    private fun moveToCount(p: VectorPath): Int =
        p.pathData.count {
            it is PathNode.MoveTo || it is PathNode.RelativeMoveTo
        }

    @Test
    fun `ningun icono esta vacio`() {
        val empty = icons().filterValues { v ->
            pathsOf(v).none { it.pathData.isNotEmpty() }
        }.keys
        assertTrue("Vectores sin geometría: $empty", empty.isEmpty())
    }

    @Test
    fun `los iconos filled conservan el simbolo como subpath`() {
        val filled = listOf("checkmarkFilled", "errorFilled", "informationFilled", "warningFilled")
        val icons = icons()
        for (name in filled) {
            val vector = icons.getValue(name)
            val subpaths = pathsOf(vector).sumOf { moveToCount(it) }
            val evenOdd = pathsOf(vector).any {
                it.pathFillType == androidx.compose.ui.graphics.PathFillType.EvenOdd
            }
            assertTrue(
                "$name no tiene hueco para el símbolo (subpaths=$subpaths, evenOdd=$evenOdd)",
                subpaths >= 2 || evenOdd,
            )
        }
    }

    @Test
    fun `overflowMenu tiene tres circulos`() {
        val paths = pathsOf(icons().getValue("overflowMenu"))
        assertEquals(3, paths.size)
        paths.forEach { p ->
            val hasArc = p.pathData.any {
                it is PathNode.ArcTo || it is PathNode.RelativeArcTo
            }
            assertTrue("Subpath de OverflowMenu sin arco circular: ${p.pathData}", hasArc)
        }
    }

    @Test
    fun `wifiOff conserva el punto y las ondas`() {
        val paths = pathsOf(icons().getValue("wifiOff"))
        assertTrue("WifiOff debería tener 4 paths (punto + 3 trazos)", paths.size >= 4)
        val dot = paths.first()
        val hasArc = dot.pathData.any {
            it is PathNode.ArcTo || it is PathNode.RelativeArcTo
        }
        assertTrue("El punto de WifiOff no es un círculo", hasArc)
    }

    @Test
    fun `qrCode conserva sus paths transformados`() {
        val paths = pathsOf(icons().getValue("qrCode"))
        assertTrue("QrCode debería tener muchos subpaths", paths.size >= 10)
    }
}
