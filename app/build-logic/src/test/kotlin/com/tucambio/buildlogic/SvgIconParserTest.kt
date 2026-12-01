package com.tucambio.buildlogic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Cobertura del conversor SVG → path data usado por syncCarbonIcons. */
class SvgIconParserTest {

    private fun svg(vararg elements: String) =
        """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32">${elements.joinToString("")}</svg>"""

    @Test
    fun `convierte path con todos los comandos`() {
        val paths = SvgIconParser.parse(
            svg("""<path d="M2 2h4v4h-4z M10 10l5 5c1 1 2 2 3 3s4 4 5 5q1 1 2 2t3 3a1 1 0 0 1 2 2z"/>""")
        )
        assertEquals(1, paths.size)
        assertTrue(paths[0].d.startsWith("M2 2h4v4h-4z"))
    }

    @Test
    fun `convierte circle ellipse rect line polyline polygon`() {
        val paths = SvgIconParser.parse(
            svg(
                """<circle cx="8" cy="8" r="4"/>""",
                """<ellipse cx="20" cy="8" rx="4" ry="2"/>""",
                """<rect x="4" y="16" width="8" height="6"/>""",
                """<rect x="16" y="16" width="8" height="6" rx="2" ry="1"/>""",
                """<line x1="2" y1="28" x2="30" y2="28"/>""",
                """<polyline points="2,30 6,30 10,30"/>""",
                """<polygon points="20,26 28,26 24,30"/>""",
            )
        )
        assertEquals(7, paths.size)
        assertTrue(paths[0].d.contains("a4 4 0 1 0 8 0"))   // circle → arcos
        assertTrue(paths[1].d.contains("a4 2 0 1 0 8 0"))   // ellipse → arcos
        assertTrue(paths[2].d.startsWith("M4 16H12V22H4Z")) // rect plano
        assertTrue(paths[3].d.contains("A2 1 0 0 1"))        // rect redondeado
        assertEquals("M2 28L30 28", paths[4].d)              // line
        assertEquals("M2 30L6 30L10 30", paths[5].d)         // polyline
        assertEquals("M20 26L28 26L24 30Z", paths[6].d)      // polygon
    }

    @Test
    fun `omite elementos de trazo auxiliar`() {
        val paths = SvgIconParser.parse(
            svg(
                """<path d="M0 0L4 4" fill="none"/>""",
                """<path d="M0 0L4 4" opacity="0"/>""",
                """<path d="M0 0L4 4" data-icon-path="inner-path"/>""",
                """<path d="M0 0L4 4" display="none"/>""",
                """<path d="M0 0L4 4"/>""",
            )
        )
        assertEquals(1, paths.size)
        assertEquals("M0 0L4 4", paths[0].d)
    }

    @Test
    fun `respeta fill-rule evenodd`() {
        val paths = SvgIconParser.parse(
            svg(
                """<path d="M0 0h10v10h-10z" fill-rule="evenodd"/>""",
                """<path d="M20 0h10v10h-10z"/>""",
            )
        )
        assertEquals(SvgIconParser.FillRule.EvenOdd, paths[0].fillRule)
        assertEquals(SvgIconParser.FillRule.NonZero, paths[1].fillRule)
    }

    @Test
    fun `aplica translate scale y rotate con centro`() {
        val t = SvgIconParser.parse(
            svg("""<rect x="4" y="4" width="4" height="4" transform="translate(10 2)"/>""")
        )
        assertTrue(t[0].d.startsWith("M14 6"))

        val s = SvgIconParser.parse(
            svg("""<rect x="4" y="4" width="4" height="4" transform="scale(2)"/>""")
        )
        // los paths con transform se emiten normalizados (M/L/C absolutas)
        assertEquals("M8 8L16 8L16 16L8 16Z", s[0].d)

        // rotate(-90 16 16) sobre el punto (20,16): → (16,12)
        val r = SvgIconParser.parse(
            svg("""<path d="M20 16L24 16" transform="rotate(-90 16 16)"/>""")
        )
        assertEquals("M16 12L16 8", r[0].d)
    }

    @Test
    fun `transform sobre path con arcos normaliza a cubicas`() {
        val paths = SvgIconParser.parse(
            svg("""<path d="M0 0A10 10 0 0 1 10 10L20 20" transform="translate(5 0)"/>""")
        )
        val d = paths[0].d
        assertTrue(d.startsWith("M5 0C"))
        assertTrue(d.contains("25 20"))
        assertTrue(!d.contains("A10")) // el arco se convirtió en C
    }

    @Test
    fun `fixture overflow-menu-horizontal produce tres circulos`() {
        val svg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32">""" +
            """<circle cx="8" cy="16" r="2"/><circle cx="16" cy="16" r="2"/>""" +
            """<circle cx="24" cy="16" r="2"/></svg>"""
        val paths = SvgIconParser.parse(svg)
        assertEquals(3, paths.size)
        paths.forEach { assertTrue(it.d.contains("a2 2 0 1 0 4 0")) }
    }

    @Test
    fun `fixture wifi-off conserva circle y paths`() {
        val svg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32">""" +
            """<circle cx="16" cy="25" r="2"/>""" +
            """<path d="M30,3.4141,28.5859,2,2,28.5859,3.4141,30Z"/></svg>"""
        val paths = SvgIconParser.parse(svg)
        assertEquals(2, paths.size)
        assertTrue(paths[0].d.startsWith("M14 25a2 2"))
    }

    @Test
    fun `fixture filled omite inner-path y conserva simbolo en el path principal`() {
        val svg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32">""" +
            """<path fill="none" d="M14 21.591 9 16.591z" data-icon-path="inner-path"/>""" +
            """<path d="M16,2A14,14,0,1,0,30,16Z"/></svg>"""
        val paths = SvgIconParser.parse(svg)
        assertEquals(1, paths.size)
        assertTrue(paths[0].d.startsWith("M16,2A14,14"))
    }

    @Test
    fun `qr-code rotate por elemento produce coordenadas transformadas`() {
        // rotate(-90 25 27) sobre M24 26 → M24 28 (verificado a mano)
        val paths = SvgIconParser.parse(
            svg("""<path d="M24 26H26V28H24z" transform="rotate(-90 25 27)"/>""")
        )
        assertEquals("M24 28L24 26L26 26L26 28Z", paths[0].d)
    }
}
