package com.enplayer.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontFamily

object EnColors {
    val Accent = Color(0xFFE07B39)
    val AccentGlow = Color(0x40E07B39)
    val ShellBg = Color(0xFF000000)
    val PageBg = Color(0xFF141416)
    val CardBg = Color(0xFF141416)
    val BtnBg = Color(0xFF232326)
    val BtnHover = Color(0xFF2E2E32)

    val NavBg = Color(0xF50C0C0E)
    val NavInactive = Color(0xFF71717A)
    val NavHover = Color(0xFFD4D4D8)
    val Border08 = Color(0x14FFFFFF)

    val White = Color(0xFFFFFFFF)
    val HomeBar = Color(0xCCFFFFFF)
}

// Inter font files are not added yet; system sans-serif is used until they are.
val EnFont: FontFamily = FontFamily.SansSerif

/** Выбор темы. Экраны читают LocalEnPalette.current; EnColors пока остаётся «Классикой». */
enum class EnStyle(val title: String) { Classic("Классика"), Cyber("Игровой стиль") }

data class EnPalette(
    val style: EnStyle,
    val pageBg: Color,
    val cardBg: Color,
    val buttonBg: Color,
    val accent: Color,
    val frame: List<Color>,
)

val ClassicPalette = EnPalette(
    EnStyle.Classic, EnColors.PageBg, EnColors.CardBg, EnColors.BtnBg, EnColors.Accent,
    listOf(EnColors.Border08, EnColors.Border08),
)

/** Фон и рамка заданы владельцем проекта; акцент и заливки кнопок выведены из них. */
val CyberPalette = EnPalette(
    EnStyle.Cyber, Color(0xFF04040D), Color(0xFF04040D), Color(0xFF0C0C1C), Color(0xFF38BDF8),
    listOf(Color(0xFF38BDF8), Color(0xFF6366F1), Color(0xFF8B5CF6)),
)

fun paletteOf(style: EnStyle) = if (style == EnStyle.Cyber) CyberPalette else ClassicPalette

val LocalEnPalette = staticCompositionLocalOf { ClassicPalette }

private fun chamfer(size: Size, inset: Float, cut: Float) = Path().apply {
    val l = inset
    val t = inset
    val r = size.width - inset
    val b = size.height - inset
    moveTo(l + cut, t)
    lineTo(r - cut, t)
    lineTo(r, t + cut)
    lineTo(r, b - cut)
    lineTo(r - cut, b)
    lineTo(l + cut, b)
    lineTo(l, b - cut)
    lineTo(l, t + cut)
    close()
}

/**
 * Скошенная HUD-рамка из двух слоёв: градиент, поверх него заливка с отступом.
 * Содержимое не обрезается, свечения нет.
 */
fun Modifier.hudFrame(
    fill: Color,
    frame: List<Color>,
    cut: Dp = 12.dp,
    border: Dp = 1.5.dp,
): Modifier = drawBehind {
    val w = border.toPx()
    val c = cut.toPx()
    drawPath(chamfer(size, 0f, c), Brush.linearGradient(frame))
    // 0.586 = 2 - √2: одинаковая толщина на скосах и на прямых сторонах.
    drawPath(chamfer(size, w, (c - 0.586f * w).coerceAtLeast(0f)), fill)
}
