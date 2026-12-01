package com.tucambio.buildlogic

import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Conversor SVG → path data para los iconos de @carbon/icons.
 *
 * Cubre todos los elementos geométricos que usa el catálogo (`path`,
 * `circle`, `ellipse`, `rect` con rx/ry, `polygon`, `polyline`, `line`),
 * respeta `transform` (translate/scale/rotate/skew/matrix, incluida la
 * forma `rotate(a cx cy)`), `fill-rule`/`clip-rule` y omite los elementos
 * de trazo auxiliar (`fill="none"`, `opacity="0"`,
 * `data-icon-path="inner-path"`, `display="none"`).
 *
 * Cuando un `path` lleva `transform`, su `d` se normaliza a cubicas de
 * Bézier absolutas (los arcos A/a se convierten con la parametrización
 * de extremos del apéndice F.6.5 de SVG 1.1) antes de aplicar la matriz,
 * de modo que cualquier transformación afín es exacta.
 */
internal object SvgIconParser {

    enum class FillRule { NonZero, EvenOdd }

    data class IconPath(val d: String, val fillRule: FillRule)

    private val ELEMENT_RE =
        Regex("<(path|circle|ellipse|rect|line|polyline|polygon)(?=[\\s>/])([^>]*)>")
    private val ATTR_RE = Regex("([a-zA-Z_:][\\w:.-]*)\\s*=\\s*\"([^\"]*)\"")
    private val TRANSFORM_RE = Regex("([a-zA-Z]+)\\(([^)]*)\\)")
    private val NUMBER_RE =
        Regex("[-+]?(?:[0-9]*\\.[0-9]+|[0-9]+\\.?[0-9]*)(?:[eE][-+]?[0-9]+)?")
    private val TOKEN_RE =
        Regex("[AaCcHhLlMmQqSsTtVvZz]|[-+]?(?:[0-9]*\\.[0-9]+|[0-9]+\\.?[0-9]*)(?:[eE][-+]?[0-9]+)?")

    /** Convierte el contenido de un SVG 32×32 en la lista de paths a pintar. */
    fun parse(svg: String): List<IconPath> {
        val out = mutableListOf<IconPath>()
        for (m in ELEMENT_RE.findAll(svg)) {
            val tag = m.groupValues[1]
            val attrs = parseAttrs(m.groupValues[2])
            if (skipped(attrs)) continue
            val d = pathDataFor(tag, attrs) ?: continue
            val transformed = attrs["transform"]?.let { transformPathData(d, it) } ?: d
            val rule = when {
                attrs["fill-rule"].equals("evenodd", ignoreCase = true) -> FillRule.EvenOdd
                attrs["clip-rule"].equals("evenodd", ignoreCase = true) -> FillRule.EvenOdd
                else -> FillRule.NonZero
            }
            out += IconPath(transformed, rule)
        }
        return out
    }

    // ------------------------------------------------------------------
    // Elementos → path data (coordenadas locales del viewBox 32×32)
    // ------------------------------------------------------------------

    private fun pathDataFor(tag: String, a: Map<String, String>): String? {
        return when (tag) {
        "path" -> a["d"]?.takeIf { it.isNotBlank() }
        "circle" -> {
            val cx = num(a, "cx"); val cy = num(a, "cy"); val r = num(a, "r")
            if (r <= 0) null else
                "M${fmt(cx - r)} ${fmt(cy)}a${fmt(r)} ${fmt(r)} 0 1 0 ${fmt(2 * r)} 0" +
                    "a${fmt(r)} ${fmt(r)} 0 1 0 ${fmt(-2 * r)} 0"
        }
        "ellipse" -> {
            val cx = num(a, "cx"); val cy = num(a, "cy")
            val rx = num(a, "rx"); val ry = num(a, "ry")
            if (rx <= 0 || ry <= 0) null else
                "M${fmt(cx - rx)} ${fmt(cy)}a${fmt(rx)} ${fmt(ry)} 0 1 0 ${fmt(2 * rx)} 0" +
                    "a${fmt(rx)} ${fmt(ry)} 0 1 0 ${fmt(-2 * rx)} 0"
        }
        "rect" -> {
            val x = num(a, "x"); val y = num(a, "y")
            val w = num(a, "width"); val h = num(a, "height")
            if (w <= 0 || h <= 0) null else {
                val rx = min(abs(num(a, "rx")), w / 2)
                val ry = min(
                    abs(if (a.containsKey("ry")) num(a, "ry") else rx), h / 2
                )
                if (rx <= 0 || ry <= 0) {
                    "M${fmt(x)} ${fmt(y)}H${fmt(x + w)}V${fmt(y + h)}H${fmt(x)}Z"
                } else {
                    "M${fmt(x + rx)} ${fmt(y)}" +
                        "H${fmt(x + w - rx)}A${fmt(rx)} ${fmt(ry)} 0 0 1 ${fmt(x + w)} ${fmt(y + ry)}" +
                        "V${fmt(y + h - ry)}A${fmt(rx)} ${fmt(ry)} 0 0 1 ${fmt(x + w - rx)} ${fmt(y + h)}" +
                        "H${fmt(x + rx)}A${fmt(rx)} ${fmt(ry)} 0 0 1 ${fmt(x)} ${fmt(y + h - ry)}" +
                        "V${fmt(y + ry)}A${fmt(rx)} ${fmt(ry)} 0 0 1 ${fmt(x + rx)} ${fmt(y)}Z"
                }
            }
        }
        "line" -> {
            val x1 = num(a, "x1"); val y1 = num(a, "y1")
            val x2 = num(a, "x2"); val y2 = num(a, "y2")
            "M${fmt(x1)} ${fmt(y1)}L${fmt(x2)} ${fmt(y2)}"
        }
        "polyline", "polygon" -> {
            val raw = a["points"]
            if (raw == null) null else {
                val pts = parsePoints(raw)
                if (pts.size < 2) null else buildString {
                    append("M${fmt(pts[0].first)} ${fmt(pts[0].second)}")
                    for (i in 1 until pts.size) append("L${fmt(pts[i].first)} ${fmt(pts[i].second)}")
                    if (tag == "polygon") append("Z")
                }
            }
        }
        else -> null
        }
    }

    private fun skipped(a: Map<String, String>): Boolean {
        if (a["fill"]?.equals("none", ignoreCase = true) == true) return true
        if (a["display"]?.equals("none", ignoreCase = true) == true) return true
        if (a["visibility"] in setOf("hidden", "collapse")) return true
        if (a["data-icon-path"] == "inner-path") return true
        val opacity = a["opacity"]?.toDoubleOrNull()
        if (opacity != null && opacity <= 0.0) return true
        return false
    }

    private fun parseAttrs(raw: String): Map<String, String> =
        ATTR_RE.findAll(raw).associate { it.groupValues[1] to it.groupValues[2] }

    private fun num(a: Map<String, String>, key: String, def: Double = 0.0): Double =
        a[key]?.toDoubleOrNull() ?: def

    private fun parsePoints(raw: String): List<Pair<Double, Double>> {
        val toks = raw.trim().split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
        require(toks.size % 2 == 0) { "points con número impar de coordenadas: $raw" }
        return toks.chunked(2).map { it[0].toDouble() to it[1].toDouble() }
    }

    // ------------------------------------------------------------------
    // transform → matriz afín (SVG: x' = a·x + c·y + e ; y' = b·x + d·y + f)
    // ------------------------------------------------------------------

    private data class Affine(val a: Double, val b: Double, val c: Double,
                              val d: Double, val e: Double, val f: Double) {
        /** this ∘ o : aplica primero o y luego this. */
        fun times(o: Affine): Affine = Affine(
            a = a * o.a + c * o.b,
            b = b * o.a + d * o.b,
            c = a * o.c + c * o.d,
            d = b * o.c + d * o.d,
            e = a * o.e + c * o.f + e,
            f = b * o.e + d * o.f + f,
        )
        fun apply(x: Double, y: Double): Pair<Double, Double> =
            (a * x + c * y + e) to (b * x + d * y + f)
        companion object {
            val IDENTITY = Affine(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
            fun translate(tx: Double, ty: Double) = Affine(1.0, 0.0, 0.0, 1.0, tx, ty)
            fun scale(sx: Double, sy: Double) = Affine(sx, 0.0, 0.0, sy, 0.0, 0.0)
            fun rotate(deg: Double): Affine {
                val r = Math.toRadians(deg)
                val co = cos(r); val si = sin(r)
                return Affine(co, si, -si, co, 0.0, 0.0)
            }
            fun skewX(deg: Double) = Affine(1.0, 0.0, tan(Math.toRadians(deg)), 1.0, 0.0, 0.0)
            fun skewY(deg: Double) = Affine(1.0, tan(Math.toRadians(deg)), 0.0, 1.0, 0.0, 0.0)
        }
    }

    private fun parseTransform(raw: String): Affine {
        var m = Affine.IDENTITY
        for (t in TRANSFORM_RE.findAll(raw)) {
            val name = t.groupValues[1].lowercase()
            val args = NUMBER_RE.findAll(t.groupValues[2]).map { it.value.toDouble() }.toList()
            val step = when (name) {
                "matrix" -> {
                    require(args.size == 6) { "matrix() requiere 6 argumentos: $raw" }
                    Affine(args[0], args[1], args[2], args[3], args[4], args[5])
                }
                "translate" -> {
                    require(args.size in 1..2) { "translate() requiere 1-2 argumentos: $raw" }
                    Affine.translate(args[0], args.getOrElse(1) { 0.0 })
                }
                "scale" -> {
                    require(args.size in 1..2) { "scale() requiere 1-2 argumentos: $raw" }
                    Affine.scale(args[0], args.getOrElse(1) { args[0] })
                }
                "rotate" -> when (args.size) {
                    1 -> Affine.rotate(args[0])
                    3 -> Affine.translate(args[1], args[2])
                        .times(Affine.rotate(args[0]))
                        .times(Affine.translate(-args[1], -args[2]))
                    else -> throw IllegalArgumentException("rotate() requiere 1 o 3 argumentos: $raw")
                }
                "skewx" -> { require(args.size == 1); Affine.skewX(args[0]) }
                "skewy" -> { require(args.size == 1); Affine.skewY(args[0]) }
                else -> throw IllegalArgumentException("transform no soportado '$name' en: $raw")
            }
            m = m.times(step)
        }
        return m
    }

    // ------------------------------------------------------------------
    // Normalizador de path d → segmentos absolutos M/L/C/Z
    // ------------------------------------------------------------------

    private sealed interface Seg {
        data class Move(val x: Double, val y: Double) : Seg
        data class Line(val x: Double, val y: Double) : Seg
        data class Cubic(val x1: Double, val y1: Double, val x2: Double, val y2: Double,
                         val x: Double, val y: Double) : Seg
        object Close : Seg
    }

    private class PathNormalizer(private val d: String) {
        private val tokens = TOKEN_RE.findAll(d).map { it.value }.toList()
        private val segs = mutableListOf<Seg>()
        private var i = 0
        private var cmd = ' '
        private var cx = 0.0; private var cy = 0.0
        private var sx = 0.0; private var sy = 0.0
        private var pcx = 0.0; private var pcy = 0.0
        private var pqx = 0.0; private var pqy = 0.0
        private var prevCubic = false
        private var prevQuad = false

        fun normalize(): List<Seg> {
            while (i < tokens.size) {
                val t = tokens[i]
                if (t.length == 1 && t[0].isLetter()) { cmd = t[0]; i++ }
                step()
            }
            return segs
        }

        private fun hasNum() =
            i < tokens.size && !(tokens[i].length == 1 && tokens[i][0].isLetter())

        private fun num(): Double = tokens[i++].toDouble()

        private fun dx(v: Double, rel: Boolean) = if (rel) cx + v else v
        private fun dy(v: Double, rel: Boolean) = if (rel) cy + v else v

        private fun lineTo(x: Double, y: Double) {
            segs += Seg.Line(x, y); cx = x; cy = y
        }

        private fun cubicTo(x1: Double, y1: Double, x2: Double, y2: Double, x: Double, y: Double) {
            segs += Seg.Cubic(x1, y1, x2, y2, x, y)
            pcx = x2; pcy = y2; cx = x; cy = y
        }

        private fun quadToCubic(qx: Double, qy: Double, x: Double, y: Double) {
            val c1x = cx + 2.0 / 3.0 * (qx - cx)
            val c1y = cy + 2.0 / 3.0 * (qy - cy)
            val c2x = x + 2.0 / 3.0 * (qx - x)
            val c2y = y + 2.0 / 3.0 * (qy - y)
            cubicTo(c1x, c1y, c2x, c2y, x, y)
            pqx = qx; pqy = qy
        }

        private fun step() {
            val rel = cmd.isLowerCase()
            when (cmd.uppercaseChar()) {
                'M' -> {
                    val x = dx(num(), rel); val y = dy(num(), rel)
                    segs += Seg.Move(x, y); cx = x; cy = y; sx = x; sy = y
                    prevCubic = false; prevQuad = false
                    while (hasNum()) {
                        lineTo(dx(num(), rel), dy(num(), rel))
                    }
                }
                'L' -> {
                    lineTo(dx(num(), rel), dy(num(), rel))
                    prevCubic = false; prevQuad = false
                }
                'H' -> {
                    lineTo(dx(num(), rel), cy)
                    prevCubic = false; prevQuad = false
                }
                'V' -> {
                    lineTo(cx, dy(num(), rel))
                    prevCubic = false; prevQuad = false
                }
                'C' -> {
                    val x1 = dx(num(), rel); val y1 = dy(num(), rel)
                    val x2 = dx(num(), rel); val y2 = dy(num(), rel)
                    val x = dx(num(), rel); val y = dy(num(), rel)
                    cubicTo(x1, y1, x2, y2, x, y); prevCubic = true; prevQuad = false
                }
                'S' -> {
                    val x1 = if (prevCubic) 2 * cx - pcx else cx
                    val y1 = if (prevCubic) 2 * cy - pcy else cy
                    val x2 = dx(num(), rel); val y2 = dy(num(), rel)
                    val x = dx(num(), rel); val y = dy(num(), rel)
                    cubicTo(x1, y1, x2, y2, x, y); prevCubic = true; prevQuad = false
                }
                'Q' -> {
                    val qx = dx(num(), rel); val qy = dy(num(), rel)
                    val x = dx(num(), rel); val y = dy(num(), rel)
                    quadToCubic(qx, qy, x, y); prevQuad = true; prevCubic = false
                }
                'T' -> {
                    val qx = if (prevQuad) 2 * cx - pqx else cx
                    val qy = if (prevQuad) 2 * cy - pqy else cy
                    val x = dx(num(), rel); val y = dy(num(), rel)
                    quadToCubic(qx, qy, x, y); prevQuad = true; prevCubic = false
                }
                'A' -> {
                    val rx = num(); val ry = num(); val rot = num()
                    val fA = num() != 0.0; val fS = num() != 0.0
                    val x = dx(num(), rel); val y = dy(num(), rel)
                    for (c in arcToCubics(cx, cy, rx, ry, rot, fA, fS, x, y)) {
                        cubicTo(c[0], c[1], c[2], c[3], c[4], c[5])
                    }
                    prevCubic = true; prevQuad = false
                }
                'Z' -> {
                    segs += Seg.Close; cx = sx; cy = sy
                    prevCubic = false; prevQuad = false
                }
                else -> throw IllegalArgumentException("Comando de path no soportado '$cmd' en: $d")
            }
        }

        /** Devuelve 6-tuplas (x1,y1,x2,y2,x,y) por cúbica. */
        private fun arcToCubics(
            x1: Double, y1: Double, rxIn: Double, ryIn: Double,
            phiDeg: Double, fA: Boolean, fS: Boolean, x2: Double, y2: Double,
        ): List<DoubleArray> {
            var rx = abs(rxIn); var ry = abs(ryIn)
            if (rx == 0.0 || ry == 0.0 || (x1 == x2 && y1 == y2)) {
                return listOf(doubleArrayOf(x1, y1, x2, y2, x2, y2))
            }
            val phi = Math.toRadians(phiDeg)
            val cosP = cos(phi); val sinP = sin(phi)
            val dx = (x1 - x2) / 2; val dy = (y1 - y2) / 2
            val x1p = cosP * dx + sinP * dy
            val y1p = -sinP * dx + cosP * dy
            val lambda = x1p * x1p / (rx * rx) + y1p * y1p / (ry * ry)
            if (lambda > 1.0) {
                val s = sqrt(lambda); rx *= s; ry *= s
            }
            val rx2 = rx * rx; val ry2 = ry * ry
            val x1p2 = x1p * x1p; val y1p2 = y1p * y1p
            val num = rx2 * ry2 - rx2 * y1p2 - ry2 * x1p2
            val den = rx2 * y1p2 + ry2 * x1p2
            val coef = (if (fA != fS) 1.0 else -1.0) * sqrt(max(0.0, num / den))
            val cxp = coef * rx * y1p / ry
            val cyp = -coef * ry * x1p / rx
            val cx = cosP * cxp - sinP * cyp + (x1 + x2) / 2
            val cy = sinP * cxp + cosP * cyp + (y1 + y2) / 2

            fun acosSafe(v: Double) = kotlin.math.acos(min(1.0, max(-1.0, v)))
            fun angle(ux: Double, uy: Double, vx: Double, vy: Double): Double {
                val dot = ux * vx + uy * vy
                val len = sqrt((ux * ux + uy * uy) * (vx * vx + vy * vy))
                var a = acosSafe(dot / len)
                if (ux * vy - uy * vx < 0) a = -a
                return a
            }

            val theta1 = angle(1.0, 0.0, (x1p - cxp) / rx, (y1p - cyp) / ry)
            var dTheta = angle(
                (x1p - cxp) / rx, (y1p - cyp) / ry,
                (-x1p - cxp) / rx, (-y1p - cyp) / ry
            )
            if (!fS && dTheta > 0) dTheta -= 2 * Math.PI
            if (fS && dTheta < 0) dTheta += 2 * Math.PI

            val segsCount = max(1, ceil(abs(dTheta) / (Math.PI / 2)).toInt())
            val delta = dTheta / segsCount
            val t = 4.0 / 3.0 * tan(delta / 4.0)

            fun point(theta: Double): Pair<Double, Double> {
                val ex = rx * cos(theta); val ey = ry * sin(theta)
                return (cx + cosP * ex - sinP * ey) to (cy + sinP * ex + cosP * ey)
            }
            fun deriv(theta: Double): Pair<Double, Double> {
                val dxE = -rx * sin(theta); val dyE = ry * cos(theta)
                return (cosP * dxE - sinP * dyE) to (sinP * dxE + cosP * dyE)
            }

            val out = mutableListOf<DoubleArray>()
            var th = theta1
            for (s in 0 until segsCount) {
                val th2 = th + delta
                val p1 = point(th); val p2 = point(th2)
                val d1 = deriv(th); val d2 = deriv(th2)
                out += doubleArrayOf(
                    p1.first + t * d1.first, p1.second + t * d1.second,
                    p2.first - t * d2.first, p2.second - t * d2.second,
                    p2.first, p2.second
                )
                th = th2
            }
            return out
        }
    }

    private fun transformPathData(d: String, transformAttr: String): String {
        val m = parseTransform(transformAttr)
        if (m == Affine.IDENTITY) return d
        val segs = PathNormalizer(d).normalize()
        val sb = StringBuilder()
        for (seg in segs) {
            when (seg) {
                is Seg.Move -> {
                    val (x, y) = m.apply(seg.x, seg.y)
                    sb.append("M").append(fmt(x)).append(' ').append(fmt(y))
                }
                is Seg.Line -> {
                    val (x, y) = m.apply(seg.x, seg.y)
                    sb.append("L").append(fmt(x)).append(' ').append(fmt(y))
                }
                is Seg.Cubic -> {
                    val (x1, y1) = m.apply(seg.x1, seg.y1)
                    val (x2, y2) = m.apply(seg.x2, seg.y2)
                    val (x, y) = m.apply(seg.x, seg.y)
                    sb.append("C").append(fmt(x1)).append(' ').append(fmt(y1)).append(' ')
                        .append(fmt(x2)).append(' ').append(fmt(y2)).append(' ')
                        .append(fmt(x)).append(' ').append(fmt(y))
                }
                Seg.Close -> sb.append('Z')
            }
        }
        return sb.toString()
    }

    internal fun fmt(v: Double): String {
        if (v == kotlin.math.floor(v) && abs(v) < 9e15) {
            val l = v.toLong()
            if (l.toDouble() == v) return l.toString()
        }
        var s = String.format(Locale.US, "%.4f", v)
        s = s.trimEnd('0').trimEnd('.')
        if (s == "-0") s = "0"
        return s
    }
}
