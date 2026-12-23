package com.enplayer.ui.icons

import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import android.graphics.Path as APath

/* ---------- SVG из ENplayer.html: разметка читается как есть ---------- */

private class Stop(val offset: Float, val color: Int)

private class Gradient(val radial: Boolean, val attrs: Map<String, String>) {
    val stops = mutableListOf<Stop>()
}

private class Shape(val path: APath, val attrs: Map<String, String>)

private class Svg(val box: Float, val gradients: Map<String, Gradient>, val shapes: List<Shape>)

private val TagRegex = Regex("<([a-zA-Z]+)([^>]*?)/?>")
private val AttrRegex = Regex("([a-zA-Z0-9-]+)=\"([^\"]*)\"")
private val NumberRegex = Regex("-?\\d*\\.?\\d+")

private fun Map<String, String>.num(key: String, default: Float = 0f): Float =
    this[key]?.removeSuffix("%")?.toFloatOrNull() ?: default

private fun hexColor(hex: String): Int {
    var h = hex.removePrefix("#")
    if (h.length == 3) h = h.map { "$it$it" }.joinToString("")
    return (0xFF000000L or h.toLong(16)).toInt()
}

private fun parsePath(d: String): APath = PathParser().parsePathString(d).toPath().asAndroidPath()

private fun parseSvg(body: String, box: Float): Svg {
    val gradients = HashMap<String, Gradient>()
    val shapes = mutableListOf<Shape>()
    var gradient: Gradient? = null
    for (m in TagRegex.findAll(body)) {
        val tag = m.groupValues[1]
        val a = AttrRegex.findAll(m.groupValues[2]).associate { it.groupValues[1] to it.groupValues[2] }
        val path: APath? = when (tag) {
            "linearGradient", "radialGradient" -> {
                gradient = Gradient(tag == "radialGradient", a)
                gradients[a["id"].orEmpty()] = gradient
                null
            }
            "stop" -> {
                val color = hexColor(a["stop-color"] ?: "#000000")
                val alpha = (a.num("stop-opacity", 1f) * 255).toInt()
                gradient?.stops?.add(Stop(a.num("offset") / 100f, (color and 0x00FFFFFF) or (alpha shl 24)))
                null
            }
            "path" -> parsePath(a["d"].orEmpty())
            "rect" -> APath().apply {
                val x = a.num("x")
                val y = a.num("y")
                val rx = a.num("rx")
                addRoundRect(RectF(x, y, x + a.num("width"), y + a.num("height")), rx, rx, APath.Direction.CW)
            }
            "circle" -> APath().apply { addCircle(a.num("cx"), a.num("cy"), a.num("r"), APath.Direction.CW) }
            "ellipse" -> APath().apply {
                val cx = a.num("cx")
                val cy = a.num("cy")
                val rx = a.num("rx")
                val ry = a.num("ry")
                addOval(RectF(cx - rx, cy - ry, cx + rx, cy + ry), APath.Direction.CW)
            }
            "polyline" -> APath().apply {
                val n = NumberRegex.findAll(a["points"].orEmpty()).map { it.value.toFloat() }.toList()
                for (i in 0 until n.size / 2) {
                    if (i == 0) moveTo(n[0], n[1]) else lineTo(n[i * 2], n[i * 2 + 1])
                }
            }
            else -> null
        }
        if (path != null) {
            // transform="rotate(a cx cy)"
            val t = a["transform"]
            if (t != null && t.startsWith("rotate")) {
                val n = NumberRegex.findAll(t).map { it.value.toFloat() }.toList()
                val matrix = Matrix()
                matrix.setRotate(n[0], n.getOrElse(1) { 0f }, n.getOrElse(2) { 0f })
                path.transform(matrix)
            }
            shapes.add(Shape(path, a))
        }
    }
    return Svg(box, gradients, shapes)
}

/** CSS filter: brightness() saturate() contrast(). */
private class CssFilter(val brightness: Float, val saturate: Float, val contrast: Float) {
    fun apply(c: Int): Int {
        fun cl(v: Float) = v.coerceIn(0f, 1f)
        val r = cl((c shr 16 and 255) / 255f * brightness)
        val g = cl((c shr 8 and 255) / 255f * brightness)
        val b = cl((c and 255) / 255f * brightness)
        val s = saturate
        val r2 = cl((0.213f + 0.787f * s) * r + (0.715f - 0.715f * s) * g + (0.072f - 0.072f * s) * b)
        val g2 = cl((0.213f - 0.213f * s) * r + (0.715f + 0.285f * s) * g + (0.072f - 0.072f * s) * b)
        val b2 = cl((0.213f - 0.213f * s) * r + (0.715f - 0.715f * s) * g + (0.072f + 0.928f * s) * b)
        fun out(v: Float) = (cl((v - 0.5f) * contrast + 0.5f) * 255).toInt()
        return (c and 0xFF000000.toInt()) or (out(r2) shl 16) or (out(g2) shl 8) or out(b2)
    }
}

/** .lib-tile svg */
private val TileFilter = CssFilter(0.92f, 1.16f, 1.04f)

/** .lib-tile-sm svg */
private val TileSmFilter = CssFilter(0.94f, 1.16f, 1.04f)

enum class SvgFilter { None, Tile, TileSmall }

private fun DrawScope.drawSvg(svg: Svg, current: Int, filter: CssFilter?) {
    fun f(c: Int) = filter?.apply(c) ?: c

    fun paintFor(spec: String, opacity: Float, shape: Shape, paint: Paint) {
        paint.shader = null
        if (spec.startsWith("url(")) {
            val g = svg.gradients[spec.substringAfter('#').substringBefore(')')] ?: return
            val colors = IntArray(g.stops.size) { f(g.stops[it].color) }
            val offsets = FloatArray(g.stops.size) { g.stops[it].offset }
            paint.color = android.graphics.Color.BLACK
            paint.alpha = (opacity * 255).toInt()
            paint.shader = if (g.radial) {
                val b = RectF()
                shape.path.computeBounds(b, true)
                RadialGradient(
                    b.left + b.width() * g.attrs.num("cx", 50f) / 100f,
                    b.top + b.height() * g.attrs.num("cy", 50f) / 100f,
                    b.width() * g.attrs.num("r", 50f) / 100f,
                    colors, offsets, Shader.TileMode.CLAMP,
                )
            } else {
                LinearGradient(
                    g.attrs.num("x1"), g.attrs.num("y1"), g.attrs.num("x2"), g.attrs.num("y2"),
                    colors, offsets, Shader.TileMode.CLAMP,
                )
            }
        } else {
            val color = f(if (spec == "currentColor") current else hexColor(spec))
            paint.color = color
            paint.alpha = ((color ushr 24) * opacity).toInt()
        }
    }

    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        native.save()
        val scale = size.minDimension / svg.box
        native.scale(scale, scale)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (shape in svg.shapes) {
            val a = shape.attrs
            val fill = a["fill"] ?: "none"
            if (fill != "none") {
                paint.style = Paint.Style.FILL
                paintFor(fill, a.num("fill-opacity", 1f), shape, paint)
                native.drawPath(shape.path, paint)
            }
            val stroke = a["stroke"] ?: "none"
            if (stroke != "none") {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = a.num("stroke-width", 1f)
                paint.strokeCap = if (a["stroke-linecap"] == "round") Paint.Cap.ROUND else Paint.Cap.BUTT
                paint.strokeJoin = if (a["stroke-linejoin"] == "round") Paint.Join.ROUND else Paint.Join.MITER
                val dash = a["stroke-dasharray"]
                paint.pathEffect = dash?.let { d ->
                    val n = NumberRegex.findAll(d).map { it.value.toFloat() }.toList()
                    android.graphics.DashPathEffect(n.toFloatArray(), 0f)
                }
                paintFor(stroke, a.num("stroke-opacity", 1f), shape, paint)
                native.drawPath(shape.path, paint)
                paint.pathEffect = null
            }
        }
        native.restore()
    }
}

/** <svg width=size viewBox="0 0 box box">body</svg> */
@Composable
fun HtmlSvgIcon(
    body: String,
    size: Dp,
    box: Float = 32f,
    color: Color = Color.White,
    filter: SvgFilter = SvgFilter.None,
    modifier: Modifier = Modifier,
) {
    val svg = remember(body, box) { parseSvg(body, box) }
    Canvas(modifier.size(size)) {
        val css = when (filter) {
            SvgFilter.None -> null
            SvgFilter.Tile -> TileFilter
            SvgFilter.TileSmall -> TileSmFilter
        }
        drawSvg(svg, color.toArgb(), css)
    }
}

/* ---------- Поверхности из CSS ---------- */

private class CssStop(val at: Float, val color: Color)

/** linear-gradient(<deg>, ...) внутри прямоугольника w x h. */
private fun cssLinear(deg: Float, w: Float, h: Float, stops: List<CssStop>): Shader {
    val rad = Math.toRadians(deg.toDouble())
    val dx = sin(rad).toFloat()
    val dy = -cos(rad).toFloat()
    val half = (abs(w * dx) + abs(h * dy)) / 2f
    return LinearGradient(
        w / 2f - dx * half, h / 2f - dy * half, w / 2f + dx * half, h / 2f + dy * half,
        IntArray(stops.size) { stops[it].color.toArgb() },
        FloatArray(stops.size) { stops[it].at },
        Shader.TileMode.CLAMP,
    )
}

private fun white(a: Float) = Color.White.copy(alpha = a)
private fun black(a: Float) = Color.Black.copy(alpha = a)
private fun matte(a: Float, r: Int = 16, g: Int = 16, b: Int = 19) = Color(r, g, b, (a * 255).toInt())

/** Общий рисунок: внешняя тень, фон, градиент, блики, рамка 1px. */
private fun DrawScope.surface(
    radius: Float,
    base: Color,
    deg: Float,
    stops: List<CssStop>,
    shadowY: Float,
    shadowBlur: Float,
    shadowColor: Color,
    insetTop: Color,
    insetBottom: Color,
    borderTop: Color,
    border: Color,
) = drawIntoCanvas { canvas ->
    val native = canvas.nativeCanvas
    val px = density
    val w = size.width
    val h = size.height
    val r = minOf(radius, w / 2f, h / 2f)
    val outer = roundPath(0f, 0f, w, h, r)
    val inner = roundPath(px, px, w - px, h - px, r - px)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Внешняя тень видна только за пределами элемента, как box-shadow.
    native.save()
    native.clipOutPath(outer)
    paint.color = android.graphics.Color.BLACK
    paint.setShadowLayer(shadowBlur * px * 0.866f, 0f, shadowY * px, shadowColor.toArgb())
    native.drawPath(outer, paint)
    paint.clearShadowLayer()
    native.restore()

    paint.color = base.toArgb()
    native.drawPath(outer, paint)
    paint.color = android.graphics.Color.BLACK
    paint.shader = cssLinear(deg, w, h, stops)
    native.drawPath(outer, paint)
    paint.shader = null

    insetLine(native, inner, insetTop, px)
    insetLine(native, inner, insetBottom, -px)

    // border 1px; верхняя сторона (до диагоналей углов) своим цветом.
    val top = APath().apply {
        moveTo(0f, 0f)
        lineTo(w, 0f)
        lineTo(w - r, r)
        lineTo(r, r)
        close()
    }
    fun edge(color: Color, isTop: Boolean) {
        native.save()
        native.clipOutPath(inner)
        if (isTop) native.clipPath(top) else native.clipOutPath(top)
        paint.color = color.toArgb()
        native.drawPath(outer, paint)
        native.restore()
    }
    edge(borderTop, true)
    edge(border, false)
}

private fun roundPath(left: Float, top: Float, right: Float, bottom: Float, radius: Float): APath {
    val r = radius.coerceAtLeast(0f)
    return APath().apply { addRoundRect(left, top, right, bottom, r, r, APath.Direction.CW) }
}

/** box-shadow: inset 0 <offset> 0 <color> внутри контура [inner]. */
private fun insetLine(native: android.graphics.Canvas, inner: APath, color: Color, offset: Float) {
    if (color == Color.Transparent) return
    val shifted = APath().apply { addPath(inner, 0f, offset) }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = color.toArgb()
    native.save()
    native.clipPath(inner)
    native.clipOutPath(shifted)
    native.drawPath(inner, paint)
    native.restore()
}

/** Матовое стекло карточек: linear-gradient по rgba(16,16,19) с рамкой и тенями. Значения в dp и долях альфы. */
internal fun Modifier.matteGlass(
    radius: Dp,
    topAlpha: Float,
    middle: Float,
    endAlpha: Float,
    baseAlpha: Float,
    shadowY: Float,
    shadowBlur: Float,
    shadowAlpha: Float,
    insetBottomAlpha: Float,
    borderTop: Color,
    border: Color,
): Modifier = drawBehind {
    surface(
        radius = radius.toPx(),
        base = matte(baseAlpha),
        deg = 168f,
        stops = listOf(CssStop(0f, white(topAlpha)), CssStop(middle, white(0.015f)), CssStop(1f, matte(endAlpha))),
        shadowY = shadowY, shadowBlur = shadowBlur, shadowColor = black(shadowAlpha),
        insetTop = white(0.08f), insetBottom = black(insetBottomAlpha),
        borderTop = borderTop, border = border,
    )
}

/** .cat-row (radius 18). */
fun Modifier.catRowGlass(pressed: Boolean): Modifier = drawBehind {
    surface(
        radius = 18 * density,
        base = if (pressed) matte(0.86f, 24, 24, 30) else matte(0.78f),
        deg = 168f,
        stops = if (pressed) {
            listOf(CssStop(0f, white(0.04f)), CssStop(1f, matte(0.85f)))
        } else {
            listOf(CssStop(0f, white(0.055f)), CssStop(0.42f, white(0.018f)), CssStop(1f, matte(0.72f)))
        },
        shadowY = 8f, shadowBlur = 20f, shadowColor = black(0.34f),
        insetTop = white(0.09f), insetBottom = black(0.38f),
        borderTop = white(0.15f), border = white(0.085f),
    )
}

/** .track-row (rounded-2xl). active: акцентная рамка. */
fun Modifier.trackRowGlass(active: Boolean = false): Modifier = drawBehind {
    surface(
        radius = 16 * density,
        base = matte(0.8f),
        deg = 168f,
        stops = listOf(CssStop(0f, white(0.052f)), CssStop(0.42f, white(0.015f)), CssStop(1f, matte(0.78f))),
        shadowY = 8f, shadowBlur = 20f, shadowColor = black(0.34f),
        insetTop = white(0.08f), insetBottom = Color.Transparent,
        borderTop = if (active) Color(255, 190, 135, 133) else white(0.14f),
        border = if (active) Color(224, 123, 57, 122) else white(0.085f),
    )
}

/** .lib-tile (42px, radius 12) и .lib-tile-sm (32px, radius 9; в строке трека 36px, radius 11). */
fun Modifier.libTileGlass(small: Boolean = false, ring: Color? = null): Modifier = drawBehind {
    val px = density
    val radius = when {
        !small -> 12 * px
        size.width > 32.5f * px -> 11 * px
        else -> 9 * px
    }
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        val rect = RectF(0f, 0f, size.width, size.height)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color(0xFF141519).toArgb()
        paint.setShadowLayer(
            (if (small) 8f else 10f) * 0.866f * px, 0f, (if (small) 3f else 4f) * px,
            black(if (small) 0.42f else 0.4f).toArgb(),
        )
        native.drawRoundRect(rect, radius, radius, paint)
        paint.clearShadowLayer()
        paint.shader = cssLinear(
            165f, size.width, size.height,
            listOf(
                CssStop(0f, if (small) Color(0xFF25262D) else Color(0xFF222329)),
                CssStop(0.55f, if (small) Color(0xFF14151A) else Color(0xFF141519)),
                CssStop(1f, Color(0xFF0C0D10)),
            ),
        )
        native.drawRoundRect(rect, radius, radius, paint)

        val shape = roundPath(0f, 0f, size.width, size.height, radius)
        insetLine(native, shape, white(if (small) 0.2f else 0.18f), px)
        insetLine(native, shape, white(0.04f), -px)

        // ::before — верхний отблеск, только у .lib-tile.
        if (!small) {
            paint.color = android.graphics.Color.BLACK
            paint.shader = cssLinear(
                180f, size.width, size.height,
                listOf(CssStop(0f, white(0.06f)), CssStop(0.36f, white(0.01f)), CssStop(0.56f, Color.Transparent)),
            )
            native.drawRoundRect(rect, radius, radius, paint)
        }

        // box-shadow 0 0 0 1px — кольцо снаружи
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = px
        paint.color = (ring ?: white(0.11f)).toArgb()
        native.drawRoundRect(
            RectF(-px / 2, -px / 2, size.width + px / 2, size.height + px / 2),
            radius + px / 2, radius + px / 2, paint,
        )
    }
}
