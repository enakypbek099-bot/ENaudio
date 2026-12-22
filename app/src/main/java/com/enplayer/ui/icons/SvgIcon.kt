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
    val color: Color? = null,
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
            color = n.color ?: tint,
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

    // HTML 1161-1172 / 1320-1360: плеер. Контуры скопированы из разметки.
    val Play = listOf(SvgPath("M8 5.2v13.6L19 12z"))
    val Pause = listOf(SvgRect(6f, 5f, 4.2f, 14f, 1f), SvgRect(13.8f, 5f, 4.2f, 14f, 1f))
    val Prev = listOf(SvgPath("M6 6h2v12H6zm3.5 6l8.5 6V6z"))
    val Next = listOf(SvgPath("M16 6h2v12h-2zm-10.5 12L14 12 5.5 6z"))
    val Shuffle = listOf(
        SvgPath("M16 3L21 3L21 8", fill = false, strokeWidth = 2f, round = true),
        SvgPath("M4 20L21 3", fill = false, strokeWidth = 2f, round = true),
        SvgPath("M21 16L21 21L16 21", fill = false, strokeWidth = 2f, round = true),
        SvgPath("M15 15L21 21", fill = false, strokeWidth = 2f, round = true),
        SvgPath("M4 4L9 9", fill = false, strokeWidth = 2f, round = true),
    )
    val Repeat = listOf(
        SvgPath("M17 1L21 5L17 9", fill = false, strokeWidth = 2f, round = true),
        SvgPath("M3 11V9a4 4 0 0 1 4-4h14", fill = false, strokeWidth = 2f, round = true),
        SvgPath("M7 23L3 19L7 15", fill = false, strokeWidth = 2f, round = true),
        SvgPath("M21 13v2a4 4 0 0 1-4 4H3", fill = false, strokeWidth = 2f, round = true),
    )
    val NpDots = listOf(SvgCircle(5f, 12f, 2.2f), SvgCircle(12f, 12f, 2.2f), SvgCircle(19f, 12f, 2.2f))
    val NpLike = listOf(
        SvgPath(
            "M9.5 9.5V5a2.3 2.3 0 0 1 2.3-2.3l2.9 6.8v10H6.2a2.2 2.2 0 0 1-2.1-1.8L3 11.5A2.2 2.2 0 0 1 5.2 9z",
            fillOpacity = 0.52f,
        ),
        SvgRect(16.5f, 9.5f, 4f, 10f, 1.4f),
    )
    val NpDislike = listOf(
        SvgPath(
            "M9.5 14.5v4.5a2.3 2.3 0 0 0 2.3 2.3l2.9-6.8V4.5H6.2a2.2 2.2 0 0 0-2.1 1.8l-1.1 6.2A2.2 2.2 0 0 0 5.2 15z",
            fillOpacity = 0.52f,
        ),
        SvgRect(16.5f, 4.5f, 4f, 10f, 1.4f),
    )
    // HTML 1297-1304: «Текст песни» (rect x4 y3.5 16x17 rx3.2 с обводкой 1.6 — как контур).
    val NpLyrics = listOf(
        SvgRect(4f, 3.5f, 16f, 17f, 3.5f, 0.28f),
        SvgPath(
            "M7.5 3.5H16.5A3.5 3.5 0 0 1 20 7V17A3.5 3.5 0 0 1 16.5 20.5H7.5A3.5 3.5 0 0 1 4 17V7A3.5 3.5 0 0 1 7.5 3.5Z",
            fill = false,
            strokeWidth = 1.5f,
        ),
        SvgLine(8f, 8.5f, 16f, 8.5f, 1.9f, color = Color(0xFFFFE0BE)),
        SvgLine(8f, 12.2f, 16f, 12.2f, 1.9f, color = Color(0xFFFFC080)),
        SvgLine(8f, 15.9f, 13f, 15.9f, 1.9f, color = Color(0xFFE88A42)),
    )
    // HTML 1311-1319: «Добавить в плейлист».
    val NpAddPlaylist = listOf(
        SvgRect(3.5f, 5.5f, 12f, 2.6f, 1.3f),
        SvgRect(3.5f, 10.8f, 10.5f, 2.6f, 1.3f, 0.62f),
        SvgRect(3.5f, 16.1f, 7.5f, 2.6f, 1.3f),
        SvgCircle(17.8f, 15.8f, 3.6f),
        SvgLine(17.8f, 14f, 17.8f, 17.6f, 1.6f, color = Color(0xFF101218)),
        SvgLine(16f, 15.8f, 19.6f, 15.8f, 1.6f, color = Color(0xFF101218)),
    )
}
