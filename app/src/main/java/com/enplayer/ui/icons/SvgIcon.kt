package com.enplayer.ui.icons

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * SVG nodes in a 24x24 viewBox. "currentColor" is the tint passed to SvgIcon.
 * fillColor overrides currentColor for the fill (e.g. fill="#101013").
 * round = stroke-linecap round + stroke-linejoin round.
 */
sealed interface SvgNode

data class SvgPath(
    val d: String,
    val fill: Boolean = true,
    val fillOpacity: Float = 1f,
    val strokeWidth: Float = 0f,
    val strokeOpacity: Float = 1f,
    val round: Boolean = false,
    val fillColor: Color? = null,
) : SvgNode

data class SvgRect(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val rx: Float = 0f,
    val fillOpacity: Float = 1f,
    val fillColor: Color? = null,
) : SvgNode

data class SvgCircle(
    val cx: Float,
    val cy: Float,
    val r: Float,
    val fill: Boolean = true,
    val fillOpacity: Float = 1f,
    val strokeWidth: Float = 0f,
    val strokeOpacity: Float = 1f,
    val fillColor: Color? = null,
) : SvgNode

data class SvgLine(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val strokeWidth: Float,
    val strokeOpacity: Float = 1f,
    val round: Boolean = true,
) : SvgNode

private class Prepared(val node: SvgNode, val path: Path?)

@Composable
fun SvgIcon(
    nodes: List<SvgNode>,
    tint: Color,
    size: Dp = 24.dp,
    modifier: Modifier = Modifier,
) {
    val prepared = remember(nodes) {
        nodes.map { n ->
            val p = if (n is SvgPath) PathParser().parsePathString(n.d).toPath() else null
            Prepared(n, p)
        }
    }
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension / 24f
        scale(s, s, pivot = Offset.Zero) {
            prepared.forEach { drawNode(it, tint) }
        }
    }
}

private fun DrawScope.drawNode(p: Prepared, tint: Color) {
    when (val n = p.node) {
        is SvgPath -> {
            val path = p.path ?: return
            if (n.fill) drawPath(path, n.fillColor ?: tint, alpha = n.fillOpacity)
            if (n.strokeWidth > 0f) {
                val join = if (n.round) StrokeJoin.Round else StrokeJoin.Miter
                val cap = if (n.round) StrokeCap.Round else StrokeCap.Butt
                drawPath(
                    path,
                    tint,
                    alpha = n.strokeOpacity,
                    style = Stroke(n.strokeWidth, cap = cap, join = join),
                )
            }
        }
        is SvgRect -> drawRoundRect(
            color = n.fillColor ?: tint,
            topLeft = Offset(n.x, n.y),
            size = Size(n.w, n.h),
            cornerRadius = CornerRadius(n.rx, n.rx),
            alpha = n.fillOpacity,
        )
        is SvgCircle -> {
            if (n.fill) drawCircle(n.fillColor ?: tint, n.r, Offset(n.cx, n.cy), alpha = n.fillOpacity)
            if (n.strokeWidth > 0f) {
                drawCircle(
                    tint,
                    n.r,
                    Offset(n.cx, n.cy),
                    alpha = n.strokeOpacity,
                    style = Stroke(n.strokeWidth),
                )
            }
        }
        is SvgLine -> drawLine(
            color = tint,
            start = Offset(n.x1, n.y1),
            end = Offset(n.x2, n.y2),
            strokeWidth = n.strokeWidth,
            cap = if (n.round) StrokeCap.Round else StrokeCap.Butt,
            alpha = n.strokeOpacity,
        )
    }
}

/** Icons copied 1:1 from ENplayer.html. */
object EnIcons {
    // HTML 1177-1184 (data-tab="library_home")
    val NavLibrary = listOf(
        SvgRect(3f, 3f, 8f, 8f, 2.4f, 0.4f),
        SvgRect(13f, 3f, 8f, 8f, 2.4f),
        SvgRect(3f, 13f, 8f, 8f, 2.4f),
        SvgRect(13f, 13f, 8f, 8f, 2.4f, 0.4f),
    )

    // HTML 1186-1195 (data-tab="eq")
    val NavEq = listOf(
        SvgRect(4f, 4f, 2.8f, 16f, 1.4f, 0.38f),
        SvgRect(10.6f, 4f, 2.8f, 16f, 1.4f, 0.38f),
        SvgRect(17.2f, 4f, 2.8f, 16f, 1.4f, 0.38f),
        SvgCircle(5.4f, 14f, 2.8f),
        SvgCircle(12f, 8.5f, 2.8f),
        SvgCircle(18.6f, 15.5f, 2.8f),
    )

    // HTML 1197-1202 (data-tab="search")
    val NavSearch = listOf(
        SvgCircle(11f, 11f, 7f, fillOpacity = 0.28f, strokeWidth = 2.1f),
        SvgLine(16.4f, 16.4f, 20.6f, 20.6f, 2.4f),
    )

    // HTML 1205-1209 (data-tab="settings"), 8-tooth gear
    val NavSettings = listOf(
        SvgPath(
            d = "M 10.69,4.51 L 10.88,1.86 L 13.12,1.86 L 13.31,4.51 L 16.37,5.78 L 18.38,4.04 L 19.96,5.62 L 18.22,7.63 L 19.49,10.69 L 22.14,10.88 L 22.14,13.12 L 19.49,13.31 L 18.22,16.37 L 19.96,18.38 L 18.38,19.96 L 16.37,18.22 L 13.31,19.49 L 13.12,22.14 L 10.88,22.14 L 10.69,19.49 L 7.63,18.22 L 5.62,19.96 L 4.04,18.38 L 5.78,16.37 L 4.51,13.31 L 1.86,13.12 L 1.86,10.88 L 4.51,10.69 L 5.78,7.63 L 4.04,5.62 L 5.62,4.04 L 7.63,5.78 Z",
            fillOpacity = 0.32f,
            strokeWidth = 1.6f,
            round = true,
        ),
        SvgCircle(12f, 12f, 3.4f),
    )

    // HTML 5188: library menu "three dots"
    val MenuDots = listOf(
        SvgCircle(5f, 12f, 2.3f),
        SvgCircle(12f, 12f, 2.3f),
        SvgCircle(19f, 12f, 2.3f),
    )
}
