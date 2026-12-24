package com.enplayer.ui.settings

import android.content.Context
import androidx.compose.ui.platform.LocalContext

import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import kotlin.math.sin
import kotlin.math.PI
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enplayer.ui.icons.HtmlSvgIcon
import com.enplayer.ui.icons.SvgFilter
import com.enplayer.ui.icons.catRowGlass
import com.enplayer.ui.icons.libTileGlass
import com.enplayer.ui.library.enSurface
import com.enplayer.ui.theme.EnFont
import com.enplayer.ui.theme.EnStyle
import com.enplayer.ui.theme.LocalEnPalette

/* Цвета из ENplayer.html (.text-white и .text-gray-400 там переопределены). */
private val TextWhite = Color(0xFFD6D8DF)
private val Gray200 = Color(0xFFE5E7EB)
private val Gray400 = Color(0xFF8F939E)
private val Gray500 = Color(0xFF6B7280)
private val Violet = Color(0xFFA855F7)
private val Sky = Color(0xFF38BDF8)

/** --accent: в кибер-теме body.theme-cyber-neon задаёт свой. */
private val ClassicAccent = Color(0xFFE07B39)
private val CyberAccent = Color(0xFFB85CFF)

private const val SOUND_SVG = """
<linearGradient id="g_set_sound" x1="4" y1="7" x2="27" y2="25" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#f0cfb0"/>
<stop offset="52%" stop-color="#d4a373"/>
<stop offset="100%" stop-color="#9c6a3e"/>
<path d="M15.2 7.8L9.6 12.2H6.4a1.6 1.6 0 0 0-1.6 1.6v4.4a1.6 1.6 0 0 0 1.6 1.6h3.2l5.6 4.4a.9.9 0 0 0 1.4-.7V8.5a.9.9 0 0 0-1.4-.7z" fill="url(#g_set_sound)" stroke="#f5dec6" stroke-opacity="0.6" stroke-width="0.9"/>
<path d="M20.6 12a5.8 5.8 0 0 1 0 8" stroke="url(#g_set_sound)" stroke-opacity="0.78" stroke-width="2.3" stroke-linecap="round"/>
<path d="M24.2 8.8a10.4 10.4 0 0 1 0 14.4" stroke="url(#g_set_sound)" stroke-opacity="0.48" stroke-width="2.2" stroke-linecap="round"/>
"""

private const val SPATIAL_SVG = """
<radialGradient id="g_set_sp_h" cx="38%" cy="32%" r="68%">
<stop offset="0%" stop-color="#ffd0a6"/>
<stop offset="52%" stop-color="#e07b39"/>
<stop offset="100%" stop-color="#9e4312"/>
<linearGradient id="g_set_sp_b" x1="16" y1="19" x2="16" y2="27" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#ffb880" stop-opacity="0.88"/>
<stop offset="100%" stop-color="#b8561e" stop-opacity="0.65"/>
<circle cx="16" cy="5.6" r="2.3" fill="url(#g_set_sp_h)" stroke="#ffe0c2" stroke-opacity="0.55" stroke-width="0.6"/>
<circle cx="8.6" cy="9.4" r="2" fill="url(#g_set_sp_h)" fill-opacity="0.72"/>
<circle cx="23.4" cy="9.4" r="2" fill="url(#g_set_sp_h)" fill-opacity="0.72"/>
<circle cx="16" cy="14.8" r="4.1" fill="url(#g_set_sp_h)" stroke="#ffe0c2" stroke-opacity="0.55" stroke-width="0.7"/>
<path d="M8.6 26.2c.7-4 3.8-6.4 7.4-6.4s6.7 2.4 7.4 6.4a1 1 0 0 1-1 1.1H9.6a1 1 0 0 1-1-1.1z" fill="url(#g_set_sp_b)" stroke="#ffd0a6" stroke-opacity="0.42" stroke-width="0.7"/>
"""

private const val VISUAL_SVG = """
<linearGradient id="g_set_vis" x1="4" y1="6" x2="28" y2="26" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#a78bfa"/>
<stop offset="50%" stop-color="#38bdf8"/>
<stop offset="100%" stop-color="#e07b39"/>
<circle cx="16" cy="16" r="10.2" stroke="url(#g_set_vis)" stroke-width="2" stroke-opacity="0.88"/>
<rect x="9.5" y="14" width="2.4" height="6" rx="1.2" fill="#a78bfa"/>
<rect x="13.2" y="10.2" width="2.4" height="11.6" rx="1.2" fill="#38bdf8"/>
<rect x="16.9" y="12.2" width="2.4" height="8.6" rx="1.2" fill="#fb923c"/>
<rect x="20.6" y="14.8" width="2.4" height="5.2" rx="1.2" fill="#e07b39"/>
"""

private const val THEMES_SVG = """
<linearGradient id="g_set_thm" x1="2" y1="2" x2="22" y2="22" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#38bdf8"/>
<stop offset="52%" stop-color="#a855f7"/>
<stop offset="100%" stop-color="#e879f9"/>
<path d="M12 3a9 9 0 1 0 0 18 2.2 2.2 0 0 0 2.2-2.2c0-.6-.2-1.1-.6-1.5-.4-.4-.6-.9-.6-1.4a2 2 0 0 1 2-2h2.3A3.7 3.7 0 0 0 21 10.2C21 6.1 17 3 12 3z" fill="url(#g_set_thm)" fill-opacity="0.28" stroke="url(#g_set_thm)" stroke-width="1.6"/>
<circle cx="8" cy="11" r="1.4" fill="#38bdf8"/>
<circle cx="11.5" cy="7.5" r="1.4" fill="#a855f7"/>
<circle cx="15.8" cy="8.5" r="1.4" fill="#e879f9"/>
<circle cx="8.5" cy="15.2" r="1.3" fill="#c084fc"/>
"""

/** HTML settingsSubView. */
enum class SettingsView(val title: String) {
    Sound("Звук"),
    Spatial("Пространственное аудио"),
    Visualizers("Визуальные эффекты"),
    Themes("Темы"),
}

/** Вкладка «Настройки»: view == null — главное меню. */
@Composable
fun SettingsScreen(
    view: SettingsView?,
    onOpen: (SettingsView) -> Unit,
    onBack: () -> Unit,
    onPickTheme: (cyber: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    // key: при переходе между экранами прокрутка начинается сверху.
    val scroll = key(view) { rememberScrollState() }
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(bottom = if (view == SettingsView.Themes) 32.dp else 0.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        when (view) {
            null -> MainMenu(onOpen)
            SettingsView.Themes -> {
                SubHeader(view.title, onBack)
                ThemeList(onPickTheme)
            }
            SettingsView.Spatial -> SpatialScreen()
            SettingsView.Visualizers -> VisualizersScreen()
            // Содержимое этого раздела переносится следующими шагами.
            SettingsView.Sound -> SoundScreen()
        }
    }
}

@Composable
private fun MainMenu(onOpen: (SettingsView) -> Unit) {
    val cyber = LocalEnPalette.current.style == EnStyle.Cyber
    val context = LocalContext.current
    val activeVis = remember(context) {
        readActiveVisLabel(context.getSharedPreferences("enplayer", Context.MODE_PRIVATE))
    }
    BasicText(
        "Настройки",
        Modifier.padding(horizontal = 4.dp),
        style = textStyle(24f, 32f, FontWeight.Bold, TextWhite, spacing = -0.6f),
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        MenuRow(SettingsView.Sound, SOUND_SVG, 32f, onOpen = onOpen)
        MenuRow(SettingsView.Spatial, SPATIAL_SVG, 32f, onOpen = onOpen)
        MenuRow(SettingsView.Visualizers, VISUAL_SVG, 32f, value = activeVis, onOpen = onOpen)
        MenuRow(SettingsView.Themes, THEMES_SVG, 24f, value = if (cyber) "Кибер-неон" else "Классика", onOpen = onOpen)
    }
    EsbolCinematicBanner()
}

/** .cat-row с .lib-tile. */
@Composable
private fun MenuRow(
    target: SettingsView,
    icon: String,
    box: Float,
    value: String? = null,
    onOpen: (SettingsView) -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val palette = LocalEnPalette.current
    val cyber = palette.style == EnStyle.Cyber
    val scale by animateFloatAsState(if (pressed) 0.992f else 1f, tween(120), label = "rowScale")
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(if (cyber) Modifier.enSurface(palette, 18.dp) else Modifier.catRowGlass(pressed))
            .clickable(interactionSource = source, indication = null, role = Role.Button) { onOpen(target) }
            // padding 11px 14px + рамка 1px
            .padding(horizontal = 15.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(42.dp)
                .then(if (cyber) Modifier.enSurface(palette, 12.dp, tile = true) else Modifier.libTileGlass()),
            contentAlignment = Alignment.Center,
        ) { HtmlSvgIcon(icon, size = 28.dp, box = box, filter = SvgFilter.Tile) }
        BasicText(
            target.title,
            Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = textStyle(15f, 22.5f, FontWeight.Medium, TextWhite),
        )
        if (value != null) BasicText(
            value,
            Modifier.padding(end = 4.dp),
            style = textStyle(12f, 16f, FontWeight.Normal, if (cyber) CyberAccent else ClassicAccent),
        )
        BasicText("›", style = textStyle(18f, 18f, FontWeight.Normal, Gray500))
    }
}

/** Заголовок подраздела (навигация назад — системной кнопкой/жестом). */
@Composable
private fun SubHeader(title: String, onBack: () -> Unit) {
    BasicText(
        title,
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = textStyle(20f, 28f, FontWeight.Bold, TextWhite, spacing = -0.5f),
    )
}

@Composable
private fun ThemeList(onPick: (Boolean) -> Unit) {
    val cyber = LocalEnPalette.current.style == EnStyle.Cyber
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ThemeCard(
            title = "Классика",
            sub = "Тёмное матовое стекло · текущий стиль",
            selected = !cyber,
            onClick = { onPick(false) },
        ) { ClassicPreview() }
        ThemeCard(
            title = "Кибер-неон",
            sub = "Sci-Fi HUD рамки · неон-фиолетовые иконки (обложка без изменений)",
            selected = cyber,
            onClick = { onPick(true) },
        ) { CyberPreview() }
    }
}

/** .theme-card */
@Composable
private fun ThemeCard(
    title: String,
    sub: String,
    selected: Boolean,
    onClick: () -> Unit,
    preview: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.98f else 1f, tween(160), label = "themeScale")
    val cyber = LocalEnPalette.current.style == EnStyle.Cyber
    val shape = RoundedCornerShape(18.dp)
    val edge = when {
        !selected -> Color.White.copy(alpha = 0.1f)
        cyber -> CyberAccent
        else -> ClassicAccent
    }
    Column(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(if (selected) Modifier.outerGlow(18.dp, 18.dp, Violet.copy(alpha = 0.28f)) else Modifier)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.04f))
            .border(1.5.dp, edge, shape)
            .semantics { this.selected = selected }
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            // padding 12px + рамка 1.5px
            .padding(13.5.dp),
    ) {
        preview()
        Row(
            Modifier.fillMaxWidth().padding(start = 2.dp, top = 12.dp, end = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                BasicText(title, style = textStyle(15f, 22.5f, FontWeight.SemiBold, TextWhite))
                BasicText(sub, Modifier.padding(top = 2.dp), style = textStyle(12f, 18f, FontWeight.Normal, Gray400))
            }
            if (selected) {
                val pill = RoundedCornerShape(50)
                BasicText(
                    "Активна",
                    Modifier
                        .clip(pill)
                        .background(Violet.copy(alpha = 0.25f))
                        .border(1.dp, Violet.copy(alpha = 0.55f), pill)
                        .padding(horizontal = 11.dp, vertical = 5.dp),
                    style = textStyle(12f, 16f, FontWeight.SemiBold, Color(0xFFE9D5FF)),
                )
            }
        }
    }
}

@Composable
private fun ClassicPreview() {
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .height(88.dp)
            .clip(shape)
            .drawBehind { previewGlow(Color(0xFF23252D), Color(0xFF090A0D)) }
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
            .padding(11.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(28.dp)
                    .graphicsLayer { alpha = 0.9f }
                    .clip(RoundedCornerShape(9.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFFF59E0B), Color(0xFFE07B39))))
            )
            Box(
                Modifier
                    .fillMaxWidth(0.44f)
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.18f))
            )
            Box(Modifier.size(20.dp).background(Color.White.copy(alpha = 0.12f), CircleShape))
        }
        val bar = RoundedCornerShape(10.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .height(26.dp)
                .clip(bar)
                .background(Color.White.copy(alpha = 0.06f))
                .border(1.dp, Color.White.copy(alpha = 0.1f), bar),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(12.dp).background(Gray200, CircleShape))
            Box(Modifier.size(width = 18.dp, height = 14.dp).background(Color.White, RoundedCornerShape(5.dp)))
            Box(Modifier.size(12.dp).background(Gray200, CircleShape))
        }
    }
}

@Composable
private fun CyberPreview() {
    Column(
        Modifier
            .fillMaxWidth()
            .height(88.dp)
            .clip(CutCornerShape(12.dp))
            .drawBehind {
                previewGlow(Color(0xFF241454), Color(0xFF070614))
                insetGlow(1.8.dp.toPx(), 18.dp.toPx(), Violet.copy(alpha = 0.45f))
                rectBorder(1.8.dp.toPx(), Sky)
            }
            .padding(11.8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(28.dp)
                    .clip(CutCornerShape(6.dp))
                    .background(Brush.linearGradient(listOf(Sky, Violet)))
            )
            Box(
                Modifier
                    .fillMaxWidth(0.44f)
                    .height(8.dp)
                    .background(Sky.copy(alpha = 0.65f), CutCornerShape(4.dp))
            )
            Box(
                Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = 45f }
                    .background(Violet, RoundedCornerShape(4.dp))
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .height(26.dp)
                .clip(CutCornerShape(8.dp))
                .drawBehind {
                    drawRect(Color(28, 16, 68).copy(alpha = 0.9f))
                    rectBorder(1.2.dp.toPx(), Violet)
                },
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val dot = Modifier.size(12.dp).background(Color(0xFFD8B4FE), CutCornerShape(topStart = 3.dp))
            Box(dot)
            Box(
                Modifier
                    .size(width = 18.dp, height = 14.dp)
                    .background(Violet)
                    .border(1.2.dp, Color(0xFFE879F9))
            )
            Box(dot)
        }
    }
}

/** radial-gradient(circle at 50% 25%, inner 0%, outer 82%), радиус — до дальнего угла. */
private fun DrawScope.previewGlow(inner: Color, outer: Color) {
    val center = Offset(size.width / 2f, size.height * 0.25f)
    val radius = (Offset(size.width, size.height) - center).getDistance()
    drawRect(Brush.radialGradient(0f to inner, 0.82f to outer, center = center, radius = radius))
}

/** Прямоугольная рамка внутри границ; скосы её обрезают, как clip-path. */
private fun DrawScope.rectBorder(width: Float, color: Color) {
    drawRect(
        color,
        topLeft = Offset(width / 2f, width / 2f),
        size = Size(size.width - width, size.height - width),
        style = Stroke(width),
    )
}

/** box-shadow: inset 0 0 blur color. */
private fun DrawScope.insetGlow(border: Float, blur: Float, color: Color) = drawIntoCanvas { canvas ->
    val native = canvas.nativeCanvas
    val ring = android.graphics.Path().apply {
        fillType = android.graphics.Path.FillType.EVEN_ODD
        addRect(-blur * 2, -blur * 2, size.width + blur * 2, size.height + blur * 2, android.graphics.Path.Direction.CW)
        addRect(border, border, size.width - border, size.height - border, android.graphics.Path.Direction.CW)
    }
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    paint.color = color.toArgb()
    paint.maskFilter = android.graphics.BlurMaskFilter(blur * 0.866f, android.graphics.BlurMaskFilter.Blur.NORMAL)
    native.save()
    native.clipRect(border, border, size.width - border, size.height - border)
    native.drawPath(ring, paint)
    native.restore()
}

/** box-shadow: 0 0 blur color — только снаружи карточки. */
private fun Modifier.outerGlow(radius: Dp, blur: Dp, color: Color): Modifier = drawBehind {
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        val r = radius.toPx()
        val outline = android.graphics.Path().apply {
            addRoundRect(0f, 0f, size.width, size.height, r, r, android.graphics.Path.Direction.CW)
        }
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.color = android.graphics.Color.BLACK
        paint.setShadowLayer(blur.toPx() * 0.866f, 0f, 0f, color.toArgb())
        native.save()
        native.clipOutPath(outline)
        native.drawPath(outline, paint)
        native.restore()
    }
}

private fun textStyle(size: Float, line: Float, weight: FontWeight, color: Color, spacing: Float = 0f) =
    TextStyle(
        fontFamily = EnFont, fontSize = size.sp, lineHeight = line.sp,
        fontWeight = weight, color = color, letterSpacing = spacing.sp,
    )


/**
 * Безрамочный 15-секундный OLED LED-матричный баннер под «Темы» (цикл 5 × 3 сек):
 * 0–3 c:   ESBOL (янтарно-золотая LED матрица + бирюзовый лазер-скан + отражение)
 * 3–6 c:   HI-RES (тёмный силуэт -> плавно загорается ярко-жёлтым золотом)
 * 6–9 c:   4 сферы падают и полностью исчезают, ПОСЛЕ чего отдельно появляется LED «3D»
 * 9–12 c:  центрированный силуэт в наушниках плавно поворачивается влево/вправо, «8» слева и «D» справа
 * 12–15 c: REAL BASS с ритмичной отдачей баса, ударными кольцами и нижним эквалайзером
 */
private val LED_GLYPHS: Map<Char, Array<String>> = mapOf(
    ' ' to arrayOf("000", "000", "000", "000", "000", "000", "000"),
    '-' to arrayOf("00000", "00000", "00000", "11111", "00000", "00000", "00000"),
    '3' to arrayOf("11110", "00001", "00001", "01110", "00001", "00001", "11110"),
    '8' to arrayOf("01110", "10001", "10001", "01110", "10001", "10001", "01110"),
    'A' to arrayOf("01110", "10001", "10001", "11111", "10001", "10001", "10001"),
    'B' to arrayOf("11110", "10001", "10001", "11110", "10001", "10001", "11110"),
    'D' to arrayOf("11110", "10001", "10001", "10001", "10001", "10001", "11110"),
    'E' to arrayOf("11111", "10000", "10000", "11110", "10000", "10000", "11111"),
    'H' to arrayOf("10001", "10001", "10001", "11111", "10001", "10001", "10001"),
    'I' to arrayOf("11111", "00100", "00100", "00100", "00100", "00100", "11111"),
    'L' to arrayOf("10000", "10000", "10000", "10000", "10000", "10000", "11111"),
    'O' to arrayOf("01110", "10001", "10001", "10001", "10001", "10001", "01110"),
    'R' to arrayOf("11110", "10001", "10001", "11110", "10100", "10010", "10001"),
    'S' to arrayOf("01111", "10000", "10000", "01110", "00001", "00001", "11110"),
)

private fun smoothStep(v: Float, a: Float, b: Float): Float {
    val p = ((v - a) / (b - a)).coerceIn(0f, 1f)
    return p * p * (3f - 2f * p)
}

private fun windowEnv(sec: Float, start: Float, fadeIn: Float, holdEnd: Float, fadeOut: Float): Float {
    if (sec <= start || sec >= fadeOut) return 0f
    if (sec < fadeIn) return smoothStep(sec, start, fadeIn)
    if (sec <= holdEnd) return 1f
    return 1f - smoothStep(sec, holdEnd, fadeOut)
}

private fun detHash(n: Float): Float {
    val x = sin(n * 127.1 + 311.7) * 43758.5453
    return (x - floor(x)).toFloat()
}

private fun measureLedCols(word: String, gapCols: Float): Float {
    var total = 0f
    for (i in word.indices) {
        val g = LED_GLYPHS[word[i]] ?: continue
        total += g[0].length.toFloat()
        if (i < word.length - 1) total += gapCols
    }
    return total
}

private fun DrawScope.drawHudCaption(
    text: String,
    cx: Float,
    y: Float,
    textSizePx: Float,
    color: Color,
) {
    if (color.alpha <= 0.01f) return
    drawIntoCanvas { canvas ->
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color.toArgb()
            this.textSize = textSizePx
            this.textAlign = android.graphics.Paint.Align.CENTER
            this.typeface = android.graphics.Typeface.create(
                android.graphics.Typeface.MONOSPACE,
                android.graphics.Typeface.BOLD,
            )
            this.letterSpacing = 0.22f
        }
        canvas.nativeCanvas.drawText(text, cx, y, paint)
    }
}

private data class CaptionCube(
    val rx: Float,
    val ry: Float,
    val alpha: Float,
    val seed: Float,
)

private var cachedCaptionKey: String = ""
private var cachedCaptionCubes: List<CaptionCube> = emptyList()

private fun getCaptionCubes(text: String, textSizePx: Float, step: Int): List<CaptionCube> {
    val key = "$text|${(textSizePx * 2f).toInt()}|$step"
    if (cachedCaptionKey == key) return cachedCaptionCubes

    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = textSizePx
        textAlign = android.graphics.Paint.Align.CENTER
        typeface = android.graphics.Typeface.create(
            android.graphics.Typeface.MONOSPACE,
            android.graphics.Typeface.BOLD,
        )
        letterSpacing = 0.22f
    }
    val pad = 12
    val tw = ceil(paint.measureText(text).toDouble()).toInt()
    val th = ceil((textSizePx * 1.6f).toDouble()).toInt()
    val bw = (tw + pad * 2).coerceAtLeast(16)
    val bh = (th + pad * 2).coerceAtLeast(16)

    val bitmap = android.graphics.Bitmap.createBitmap(bw, bh, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bitmap)
    val fm = paint.fontMetrics
    val baseline = bh / 2f - (fm.ascent + fm.descent) / 2f
    c.drawText(text, bw / 2f, baseline, paint)

    val cubes = ArrayList<CaptionCube>()
    val halfW = bw / 2f
    val halfH = bh / 2f
    var y = 0
    while (y < bh) {
        var x = 0
        while (x < bw) {
            val a = android.graphics.Color.alpha(bitmap.getPixel(x, y))
            if (a > 75) {
                cubes.add(
                    CaptionCube(
                        rx = x - halfW,
                        ry = y - halfH,
                        alpha = a / 255f,
                        seed = x * 0.37f + y * 0.91f,
                    )
                )
            }
            x += step
        }
        y += step
    }
    bitmap.recycle()

    cachedCaptionKey = key
    cachedCaptionCubes = cubes
    return cubes
}

private fun DrawScope.drawCubeDissolveCaption(
    text: String,
    cx: Float,
    cy: Float,
    textSizePx: Float,
    color: Color,
    env: Float,
    dissolve: Float,
) {
    if (env <= 0.01f) return
    if (dissolve <= 0.02f) {
        drawHudCaption(
            text = text,
            cx = cx,
            y = cy + textSizePx * 0.35f,
            textSizePx = textSizePx,
            color = color.copy(alpha = (env * 0.94f).coerceIn(0f, 1f)),
        )
        return
    }

    val baseFade = (1f - dissolve * 3.0f).coerceIn(0f, 1f)
    if (baseFade > 0.01f) {
        drawHudCaption(
            text = text,
            cx = cx,
            y = cy + textSizePx * 0.35f,
            textSizePx = textSizePx,
            color = color.copy(alpha = (env * 0.94f * baseFade).coerceIn(0f, 1f)),
        )
    }

    val step = (2f * density).toInt().coerceIn(2, 4)
    val cubes = getCaptionCubes(text, textSizePx, step)
    val sz = step * (0.95f + (1f - dissolve) * 0.2f)
    val altColor = Color(0xFFC4B5FD)
    for (i in cubes.indices) {
        val cb = cubes[i]
        val h1 = detHash(cb.seed + 1.3f)
        val h2 = detHash(cb.seed + 7.9f)
        val h3 = detHash(cb.seed + 15.7f)
        val spreadX = (h1 - 0.5f) * 42f * density * dissolve
        val spreadY = (-10f - h2 * 30f) * density * dissolve + (h3 - 0.5f) * 14f * density * dissolve
        val a = (env * cb.alpha * (1f - dissolve * (0.62f + h3 * 0.58f))).coerceIn(0f, 1f)
        if (a <= 0.02f) continue
        drawRect(
            color = (if (h2 > 0.65f) altColor else color).copy(alpha = a),
            topLeft = Offset(cx + cb.rx + spreadX, cy + cb.ry + spreadY),
            size = Size(sz, sz),
        )
    }
}

private fun DrawScope.drawPerspectiveFloor(
    cx: Float,
    horizonY: Float,
    color: Color,
    alpha: Float,
) {
    if (alpha <= 0.005f) return
    val w = size.width
    val h = size.height
    for (i in -5..5) {
        drawLine(
            color = color.copy(alpha = alpha),
            start = Offset(cx + i * (w * 0.032f), horizonY),
            end = Offset(cx + i * (w * 0.095f), h),
            strokeWidth = 0.8.dp.toPx(),
        )
    }
    for (j in 0 until 3) {
        val y = horizonY + (j * j + 1) * (h * 0.026f)
        drawLine(
            color = color.copy(alpha = (alpha * (0.9f - j * 0.25f)).coerceIn(0f, 1f)),
            start = Offset(w * 0.10f, y),
            end = Offset(w * 0.90f, y),
            strokeWidth = 0.8.dp.toPx(),
        )
    }
}

private fun DrawScope.drawHudBrackets(
    lx: Float,
    rx: Float,
    ty: Float,
    by: Float,
    len: Float,
    bracketColor: Color,
    alpha: Float,
    caption: String?,
    cx: Float,
    captionColor: Color,
) {
    if (alpha <= 0.015f) return
    val sw = 1.25.dp.toPx()
    val c = bracketColor.copy(alpha = alpha.coerceIn(0f, 1f))
    // Top-left
    drawLine(c, Offset(lx, ty + len), Offset(lx, ty), sw, StrokeCap.Round)
    drawLine(c, Offset(lx, ty), Offset(lx + len, ty), sw, StrokeCap.Round)
    // Top-right
    drawLine(c, Offset(rx - len, ty), Offset(rx, ty), sw, StrokeCap.Round)
    drawLine(c, Offset(rx, ty), Offset(rx, ty + len), sw, StrokeCap.Round)
    // Bottom-left
    drawLine(c, Offset(lx, by - len), Offset(lx, by), sw, StrokeCap.Round)
    drawLine(c, Offset(lx, by), Offset(lx + len, by), sw, StrokeCap.Round)
    // Bottom-right
    drawLine(c, Offset(rx - len, by), Offset(rx, by), sw, StrokeCap.Round)
    drawLine(c, Offset(rx, by), Offset(rx, by - len), sw, StrokeCap.Round)

    if (!caption.isNullOrEmpty()) {
        drawHudCaption(
            text = caption,
            cx = cx,
            y = ty - 6.dp.toPx(),
            textSizePx = (size.height * 0.068f).coerceIn(8.dp.toPx(), 11.dp.toPx()),
            color = captionColor.copy(alpha = (alpha * 1.35f).coerceIn(0f, 1f)),
        )
    }
}

private data class LedMatrixBounds(
    val startX: Float,
    val startY: Float,
    val totalCols: Float,
)

private fun DrawScope.drawLedWord(
    word: String,
    cx: Float,
    cy: Float,
    cellStep: Float,
    gapCols: Float,
    env: Float,
    dissolve: Float,
    localSec: Float,
    seedBase: Int,
    coreColor: Color,
    midColor: Color,
    beamColor: Color,
    ledColor: Color,
    scanX: Float? = null,
    scanEnd: Float = 1.35f,
    scanFade: Float = 1.60f,
    darkToGold: Boolean = false,
    hideSockets: Boolean = false,
    noReflect: Boolean = false,
    glowMult: Float = 1.45f,
): LedMatrixBounds {
    val w = size.width
    val h = size.height
    val cellRows = 7
    val totalCols = measureLedCols(word, gapCols)
    val dotSize = cellStep * 0.78f
    val startX = cx - (totalCols * cellStep) / 2f
    val startY = cy - (cellRows * cellStep) / 2f
    val horizonY = cy + h * 0.24f
    val radCorner = CornerRadius((dotSize * 0.14f).coerceAtLeast(1.0f))

    var curCol = 0f
    for (li in word.indices) {
        val ch = word[li]
        val glyph = LED_GLYPHS[ch] ?: continue
        val gCols = glyph[0].length
        val gx0 = startX + curCol * cellStep
        curCol += gCols + gapCols

        for (r in 0 until cellRows) {
            val rowStr = glyph[r]
            for (c in 0 until gCols) {
                val on = rowStr[c] == '1'
                val bx = gx0 + c * cellStep + cellStep * 0.5f
                val by = startY + r * cellStep + cellStep * 0.5f
                val seed = (seedBase + li * 53 + r * 11 + c * 7).toFloat()

                if (!on) {
                    if (ch != ' ' && dissolve < 0.7f && !hideSockets) {
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.055f * env * (1f - dissolve)),
                            topLeft = Offset(bx - dotSize * 0.42f, by - dotSize * 0.42f),
                            size = Size(dotSize * 0.84f, dotSize * 0.84f),
                            cornerRadius = CornerRadius((dotSize * 0.10f).coerceAtLeast(0.8f)),
                        )
                    }
                    continue
                }

                val dx = dissolve * (detHash(seed) - 0.5f) * w * 0.14f
                val dy = dissolve * (-h * 0.08f - detHash(seed + 9f) * h * 0.22f)
                val px = bx + dx
                val py = by + dy

                if (darkToGold) {
                    val normX = ((bx - startX) / (totalCols * cellStep).coerceAtLeast(1f)).coerceIn(0f, 1f)
                    val waveEdge = smoothStep(localSec, 0.25f, 1.95f) * 1.18f - 0.09f
                    val ignite = smoothStep(waveEdge - normX + 0.08f, 0f, 0.22f)
                    val baseAlpha = (env * (1f - dissolve * (0.45f + detHash(seed + 3f) * 0.55f))).coerceIn(0f, 1f)
                    if (baseAlpha <= 0.01f) continue

                    val s = dotSize * 0.82f
                    drawRoundRect(
                        color = Color(0xFF262218).copy(alpha = baseAlpha * (1f - ignite * 0.7f)),
                        topLeft = Offset(px - s / 2f, py - s / 2f),
                        size = Size(s, s),
                        cornerRadius = radCorner,
                    )
                    if (ignite < 0.85f) {
                        drawRoundRect(
                            color = Color(0xFF786430).copy(alpha = baseAlpha * 0.45f * (1f - ignite * 0.6f)),
                            topLeft = Offset(px - s / 2f, py - s / 2f),
                            size = Size(s, s),
                            cornerRadius = radCorner,
                            style = Stroke(width = 0.75.dp.toPx()),
                        )
                    }
                    if (ignite > 0.01f) {
                        val ga = (baseAlpha * ignite).coerceIn(0f, 1f)
                        // Компактный ореол без засвета соседних ячеек
                        val gr = dotSize * 1.08f
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFF59E0B).copy(alpha = ga * 0.27f),
                                    Color(0xFFB45309).copy(alpha = ga * 0.10f),
                                    Color.Transparent,
                                ),
                                center = Offset(px, py),
                                radius = gr,
                            ),
                            radius = gr,
                            center = Offset(px, py),
                        )
                        drawRoundRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFFEAB308).copy(alpha = ga),
                                    Color(0xFFB45309).copy(alpha = ga),
                                ),
                                start = Offset(px - s / 2f, py - s / 2f),
                                end = Offset(px + s / 2f, py + s / 2f),
                            ),
                            topLeft = Offset(px - s / 2f, py - s / 2f),
                            size = Size(s, s),
                            cornerRadius = radCorner,
                        )
                        drawRoundRect(
                            color = Color(0xFFFDE047).copy(alpha = ga * 0.55f),
                            topLeft = Offset(px - s / 2f + 0.3f, py - s / 2f + 0.3f),
                            size = Size(s - 0.6f, s - 0.6f),
                            cornerRadius = radCorner,
                            style = Stroke(width = 0.65f),
                        )
                        val coreS = s * 0.36f
                        drawRoundRect(
                            color = Color(0xFFFEF08A).copy(alpha = ga * 0.48f),
                            topLeft = Offset(px - coreS / 2f, py - coreS / 2f),
                            size = Size(coreS, coreS),
                            cornerRadius = CornerRadius((dotSize * 0.07f).coerceAtLeast(0.6f)),
                        )
                        if (r >= 4 && dissolve < 0.35f) {
                            val refY = horizonY + (cellRows - r) * cellStep * 0.45f
                            drawRect(
                                color = Color(0xFFEAB308).copy(alpha = (ga * 0.10f * (1f - dissolve * 2.8f)).coerceIn(0f, 1f)),
                                topLeft = Offset(bx - s * 0.4f, refY),
                                size = Size(s * 0.8f, s * 0.55f),
                            )
                        }
                    }
                    continue
                }

                var lit = 1f
                var nearBeam = 0f
                if (scanX != null) {
                    val distFromScan = (bx - scanX) / (cellStep * 4.2f)
                    lit = if (localSec < scanEnd) smoothStep(0.48f - distFromScan, 0f, 1f) else 1f
                    nearBeam = (1f - abs(distFromScan)).coerceAtLeast(0f) * if (localSec < scanFade) 1f else 0f
                }

                val cellAlpha = (env * lit * (1f - dissolve * (0.42f + detHash(seed + 3f) * 0.58f))).coerceIn(0f, 1f)
                if (cellAlpha <= 0.01f) continue

                val wave = (0.88f + 0.12f * sin((localSec * 3.0f - li * 0.6f).toDouble()).toFloat()).coerceIn(0.75f, 1f)
                // Чёткая LED-матрица с узким свечением и видимыми зазорами
                val glowR = dotSize * (0.88f + (glowMult - 1.45f).coerceAtLeast(0f) * 0.35f + 0.17f)
                val gAlpha = (cellAlpha * wave * (if (nearBeam > 0.22f) 0.32f else 0.24f)).coerceIn(0f, 1f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            (if (nearBeam > 0.22f) beamColor else midColor).copy(alpha = gAlpha),
                            midColor.copy(alpha = gAlpha * 0.30f),
                            Color.Transparent,
                        ),
                        center = Offset(px, py),
                        radius = glowR,
                    ),
                    radius = glowR,
                    center = Offset(px, py),
                )

                val s = dotSize * (0.82f + nearBeam * 0.06f)
                val baseLedColor = if (nearBeam > 0.32f) Color(0xFFBAE6FD) else ledColor
                drawRoundRect(
                    color = baseLedColor.copy(
                        alpha = (cellAlpha * if (nearBeam > 0.32f) 0.92f else wave * 0.95f).coerceIn(0f, 1f)
                    ),
                    topLeft = Offset(px - s / 2f, py - s / 2f),
                    size = Size(s, s),
                    cornerRadius = radCorner,
                )
                drawRoundRect(
                    color = (if (nearBeam > 0.32f) Color(0xFF7DD3FC) else coreColor).copy(
                        alpha = (cellAlpha * 0.42f).coerceIn(0f, 1f)
                    ),
                    topLeft = Offset(px - s / 2f + 0.3f, py - s / 2f + 0.3f),
                    size = Size(s - 0.6f, s - 0.6f),
                    cornerRadius = radCorner,
                    style = Stroke(width = 0.6f),
                )
                val coreS = s * 0.34f
                drawRoundRect(
                    color = (if (nearBeam > 0.32f) Color(0xFFE0F2FE) else coreColor).copy(
                        alpha = (cellAlpha * 0.37f).coerceIn(0f, 1f)
                    ),
                    topLeft = Offset(px - coreS / 2f, py - coreS / 2f),
                    size = Size(coreS, coreS),
                    cornerRadius = CornerRadius((dotSize * 0.07f).coerceAtLeast(0.6f)),
                )

                if (r >= 4 && dissolve < 0.35f && !noReflect) {
                    val refY = horizonY + (cellRows - r) * cellStep * 0.45f
                    drawRect(
                        color = midColor.copy(alpha = (cellAlpha * 0.09f * (1f - dissolve * 2.8f)).coerceIn(0f, 1f)),
                        topLeft = Offset(bx - s * 0.4f, refY),
                        size = Size(s * 0.8f, s * 0.55f),
                    )
                }
            }
        }
    }
    return LedMatrixBounds(startX, startY, totalCols)
}

@Composable
private fun EsbolCinematicBanner() {
    val transition = rememberInfiniteTransition(label = "esbolLedCycle")
    val sec by transition.animateFloat(
        initialValue = 0f,
        targetValue = 15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 15000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "esbolLedSec",
    )

    // Без внешней рамки и фона — прямо на чистом OLED #000000 экране
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 6.dp)
            .height(148.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.50f
            val scaleUnit = min(w / 360f, h / 152f)
            val idx = ((sec / 3f).toInt()) % 5
            val localSec = sec % 3f

            when (idx) {
                // 0–3 c: ESBOL (янтарная LED матрица + бирюзовый скан-луч)
                0 -> {
                    val env = windowEnv(localSec, 0.0f, 0.45f, 2.25f, 3.0f)
                    if (env <= 0.004f) return@Canvas

                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFF59E0B).copy(alpha = 0.11f * env),
                                Color(0xFF7DD3FC).copy(alpha = 0.03f * env),
                                Color.Transparent,
                            ),
                            center = Offset(cx, cy),
                            radius = w * 0.44f,
                        ),
                    )
                    drawPerspectiveFloor(cx, cy + h * 0.24f, Color(0xFFF59E0B), env * 0.11f)

                    val word = "ESBOL"
                    val gapCols = 1.9f
                    val totalCols = measureLedCols(word, gapCols)
                    val cellStep = min((w * 0.80f) / totalCols, (h * 0.44f) / 7f)
                    val startX = cx - (totalCols * cellStep) / 2f
                    val scanPos = smoothStep(localSec, 0.05f, 1.35f)
                    val dissolve = smoothStep(localSec, 2.25f, 3.0f)
                    val scanX = startX - cellStep * 2f + scanPos * (totalCols * cellStep + cellStep * 4f)

                    if (localSec < 1.65f) {
                        val beamAlpha = windowEnv(localSec, 0.05f, 0.28f, 1.15f, 1.62f) * 0.34f
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color(0xFF7DD3FC).copy(alpha = beamAlpha),
                                    Color.Transparent,
                                ),
                                startX = scanX - 24.dp.toPx(),
                                endX = scanX + 24.dp.toPx(),
                            ),
                            topLeft = Offset(scanX - 24.dp.toPx(), cy - cellStep * 4.5f),
                            size = Size(48.dp.toPx(), cellStep * 9f),
                        )
                    }

                    val b = drawLedWord(
                        word = word, cx = cx, cy = cy, cellStep = cellStep, gapCols = gapCols,
                        env = env, dissolve = dissolve, localSec = localSec, seedBase = 11,
                        coreColor = Color(0xFFFCD34D), midColor = Color(0xFFD97706),
                        beamColor = Color(0xFF7DD3FC), ledColor = Color(0xFFF59E0B),
                        scanX = scanX,
                    )
                    val padX = (cellStep * 1.6f).coerceAtLeast(12.dp.toPx())
                    drawHudBrackets(
                        b.startX - padX, b.startX + b.totalCols * cellStep + padX,
                        b.startY - cellStep * 1.1f, b.startY + 7f * cellStep + cellStep * 1.1f,
                        (cellStep * 1.4f).coerceAtLeast(8.dp.toPx()),
                        Color(0xFFD97706), env * 0.34f * (1f - dissolve),
                        "AUDIO ENGINE · DIGITAL", cx, Color(0xFF7DD3FC),
                    )
                }

                // 3–6 c: HI-RES (чёрный силуэт плавно разгорается ярко-жёлтым)
                1 -> {
                    val env = windowEnv(localSec, 0.0f, 0.30f, 2.35f, 3.0f)
                    if (env <= 0.004f) return@Canvas
                    val goldProgress = smoothStep(localSec, 0.25f, 2.05f)
                    val dissolve = smoothStep(localSec, 2.32f, 3.0f)

                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFFACC15).copy(alpha = 0.10f * env * goldProgress),
                                Color(0xFFEAB308).copy(alpha = 0.03f * env * goldProgress),
                                Color.Transparent,
                            ),
                            center = Offset(cx, cy),
                            radius = w * 0.46f,
                        ),
                    )
                    drawPerspectiveFloor(cx, cy + h * 0.24f, Color(0xFFEAB308), env * (0.05f + 0.08f * goldProgress))

                    val word = "HI-RES"
                    val gapCols = 1.6f
                    val totalCols = measureLedCols(word, gapCols)
                    val cellStep = min((w * 0.82f) / totalCols, (h * 0.43f) / 7f)

                    val b = drawLedWord(
                        word = word, cx = cx, cy = cy, cellStep = cellStep, gapCols = gapCols,
                        env = env, dissolve = dissolve, localSec = localSec, seedBase = 223,
                        coreColor = Color(0xFFFDE047), midColor = Color(0xFFCA8A04),
                        beamColor = Color(0xFFFEF08A), ledColor = Color(0xFFEAB308),
                        darkToGold = true, hideSockets = true,
                    )
                    val padX = (cellStep * 1.6f).coerceAtLeast(12.dp.toPx())
                    drawHudBrackets(
                        b.startX - padX, b.startX + b.totalCols * cellStep + padX,
                        b.startY - cellStep * 1.1f, b.startY + 7f * cellStep + cellStep * 1.1f,
                        (cellStep * 1.4f).coerceAtLeast(8.dp.toPx()),
                        Color(0xFFCA8A04), env * (0.16f + 0.22f * goldProgress) * (1f - dissolve),
                        "24-BIT · LOSSLESS", cx, Color(0xFFEAB308),
                    )
                }

                // 6–9 c: 4 сферы падают и полностью исчезают -> ПОТОМ отдельно LED «3D»
                2 -> {
                    val env = windowEnv(localSec, 0.0f, 0.20f, 2.40f, 3.0f)
                    if (env <= 0.004f) return@Canvas
                    val floorY = h * 0.78f
                    val dissolve = smoothStep(localSec, 2.45f, 3.0f)

                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF0284C7).copy(alpha = 0.14f * env),
                                Color(0xFF0EA5E9).copy(alpha = 0.04f * env),
                                Color.Transparent,
                            ),
                            center = Offset(cx, cy),
                            radius = w * 0.46f,
                        ),
                    )
                    drawPerspectiveFloor(cx, floorY - h * 0.06f, Color(0xFF38BDF8), env * 0.14f)

                    val ballFade = 1f - smoothStep(localSec, 1.18f, 1.46f)
                    if (localSec < 1.48f && ballFade > 0.01f) {
                        val xs = floatArrayOf(0.22f, 0.40f, 0.60f, 0.78f)
                        val delays = floatArrayOf(0.00f, 0.12f, 0.22f, 0.08f)
                        val rs = floatArrayOf(9.5f, 12.0f, 11.0f, 9.0f)
                        val cols = arrayOf(
                            Color(0xFF0284C7), Color(0xFF0EA5E9), Color(0xFF0284C7), Color(0xFF0369A1),
                        )
                        val darkCols = arrayOf(
                            Color(0xFF082F49), Color(0xFF0C4A6E), Color(0xFF082F49), Color(0xFF072238),
                        )
                        for (i in 0 until 4) {
                            val bt = (localSec - delays[i]).coerceAtLeast(0f)
                            val bx = w * xs[i]
                            val r = rs[i] * scaleUnit
                            val by: Float
                            val ripple: Float
                            if (bt < 0.48f) {
                                val p = bt / 0.48f
                                by = -r * 2f + (floorY - r + r * 2f) * (p * p)
                                ripple = 0f
                            } else if (bt < 0.96f) {
                                val p = (bt - 0.48f) / 0.48f
                                val bounceH = h * 0.20f * (1f - p) * sin(p * PI).toFloat()
                                by = floorY - r - bounceH
                                ripple = p
                            } else {
                                by = floorY - r
                                ripple = 1f
                            }
                            if (bt > 0.46f && ripple < 1f) {
                                val rp = ((bt - 0.46f) / 0.62f).coerceIn(0f, 1f)
                                val rw = r * (1.2f + rp * 3.0f)
                                val rh = r * (0.35f + rp * 0.7f)
                                drawOval(
                                    color = Color(0xFF7DD3FC).copy(alpha = ((1f - rp) * 0.58f * env * ballFade).coerceIn(0f, 1f)),
                                    topLeft = Offset(bx - rw, floorY - rh),
                                    size = Size(rw * 2f, rh * 2f),
                                    style = Stroke(width = 1.4.dp.toPx()),
                                )
                            }
                            val a = (env * ballFade * smoothStep(bt, 0f, 0.10f)).coerceIn(0f, 1f)
                            // Насыщенные 3D-сферы с приглушённым точечным бликом
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(Color(0xFF0284C7).copy(alpha = 0.24f * a), Color.Transparent),
                                    center = Offset(bx, by),
                                    radius = r * 1.75f,
                                ),
                                radius = r * 1.75f,
                                center = Offset(bx, by),
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFF38BDF8).copy(alpha = 0.96f * a),
                                        cols[i].copy(alpha = a),
                                        darkCols[i].copy(alpha = a),
                                    ),
                                    center = Offset(bx - r * 0.32f, by - r * 0.34f),
                                    radius = r * 1.12f,
                                ),
                                radius = r,
                                center = Offset(bx, by),
                            )
                            drawCircle(
                                color = Color(0xFF38BDF8).copy(alpha = 0.28f * a),
                                radius = r - 0.5f,
                                center = Offset(bx, by),
                                style = Stroke(width = 0.9f),
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFFE0F2FE).copy(alpha = 0.34f * a),
                                        Color.Transparent,
                                    ),
                                    center = Offset(bx - r * 0.34f, by - r * 0.36f),
                                    radius = r * 0.38f,
                                ),
                                radius = r * 0.38f,
                                center = Offset(bx - r * 0.34f, by - r * 0.36f),
                            )
                        }
                    }

                    if (localSec >= 1.48f) {
                        val textEnv = env * smoothStep(localSec, 1.50f, 1.88f)
                        if (textEnv > 0.01f) {
                            val word = "3D"
                            val gapCols = 2.0f
                            val totalCols = measureLedCols(word, gapCols)
                            val cellStep = min((w * 0.65f) / totalCols, (h * 0.48f) / 7f)
                            val b = drawLedWord(
                                word = word, cx = cx, cy = cy, cellStep = cellStep, gapCols = gapCols,
                                env = textEnv, dissolve = dissolve, localSec = localSec, seedBase = 419,
                                coreColor = Color(0xFFE0F2FE), midColor = Color(0xFF38BDF8),
                                beamColor = Color(0xFFBAE6FD), ledColor = Color(0xFF7DD3FC),
                            )
                            val padX = (cellStep * 2.0f).coerceAtLeast(14.dp.toPx())
                            drawHudBrackets(
                                b.startX - padX, b.startX + b.totalCols * cellStep + padX,
                                b.startY - cellStep * 1.1f, b.startY + 7f * cellStep + cellStep * 1.1f,
                                (cellStep * 1.4f).coerceAtLeast(8.dp.toPx()),
                                Color(0xFF7DD3FC), textEnv * 0.42f * (1f - dissolve),
                                "SPATIAL AUDIO", cx, Color(0xFFBAE6FD),
                            )
                        }
                    }
                }

                // 9–12 c: Центрированный безликий 3D-манекен в наушниках, «8» слева и «D» справа
                3 -> {
                    val env = windowEnv(localSec, 0.0f, 0.35f, 2.38f, 3.0f)
                    if (env <= 0.004f) return@Canvas
                    val dissolve = smoothStep(localSec, 2.38f, 3.0f)
                    val headEnv = (env * (1f - dissolve)).coerceIn(0f, 1f)

                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF8B5CF6).copy(alpha = 0.24f * env),
                                Color(0xFF4F46E5).copy(alpha = 0.09f * env),
                                Color.Transparent,
                            ),
                            center = Offset(cx, cy),
                            radius = w * 0.48f,
                        ),
                    )

                    val orbAng = (localSec / 3.0) * Math.PI * 2.0
                    val turn = sin(orbAng).toFloat()
                    val groupCy = h * 0.41f
                    val sideOffset = min(w * 0.27f, 88f * scaleUnit)
                    val cellStep = min((w * 0.19f) / 5f, (h * 0.35f) / 7f)

                    val rx = 50f * scaleUnit
                    val ry = 13f * scaleUnit
                    val orbitY = groupCy - 3f * scaleUnit
                    val orbX = cx + cos(orbAng).toFloat() * rx
                    val orbY = orbitY + sin(orbAng).toFloat() * ry
                    val orbInFront = sin(orbAng) >= 0.0

                    // Задняя дуга орбиты
                    drawArc(
                        color = Color(0xFF8B5CF6).copy(alpha = 0.26f * headEnv),
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = Offset(cx - rx, orbitY - ry),
                        size = Size(rx * 2f, ry * 2f),
                        style = Stroke(width = 1.4.dp.toPx()),
                    )
                    if (!orbInFront) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.75f * headEnv),
                                    Color(0xFFA78BFA).copy(alpha = 0.55f * headEnv),
                                    Color.Transparent,
                                ),
                                center = Offset(orbX, orbY),
                                radius = 9f * scaleUnit,
                            ),
                            radius = 9f * scaleUnit,
                            center = Offset(orbX, orbY),
                        )
                    }

                    // «8» слева, «D» справа от головы
                    drawLedWord(
                        word = "8", cx = cx - sideOffset, cy = groupCy, cellStep = cellStep, gapCols = 1.0f,
                        env = env, dissolve = dissolve, localSec = localSec, seedBase = 701,
                        coreColor = Color(0xFFC4B5FD), midColor = Color(0xFF7C3AED),
                        beamColor = Color(0xFFC4B5FD), ledColor = Color(0xFFA78BFA), noReflect = true,
                    )
                    drawLedWord(
                        word = "D", cx = cx + sideOffset, cy = groupCy, cellStep = cellStep, gapCols = 1.0f,
                        env = env, dissolve = dissolve, localSec = localSec, seedBase = 733,
                        coreColor = Color(0xFFC4B5FD), midColor = Color(0xFF7C3AED),
                        beamColor = Color(0xFFC4B5FD), ledColor = Color(0xFFA78BFA), noReflect = true,
                    )

                    val hx = cx + turn * 2.5f * scaleUnit
                    val hy = groupCy - 3f * scaleUnit

                    // Плечи манекена
                    val shoulders = Path().apply {
                        moveTo(hx - 28f * scaleUnit, hy + 42f * scaleUnit)
                        cubicTo(
                            hx - 28f * scaleUnit, hy + 20f * scaleUnit,
                            hx - 14f * scaleUnit, hy + 15f * scaleUnit,
                            hx, hy + 15f * scaleUnit,
                        )
                        cubicTo(
                            hx + 14f * scaleUnit, hy + 15f * scaleUnit,
                            hx + 28f * scaleUnit, hy + 20f * scaleUnit,
                            hx + 28f * scaleUnit, hy + 42f * scaleUnit,
                        )
                        close()
                    }
                    drawPath(
                        path = shoulders,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF6D28D9).copy(alpha = 0.78f * headEnv),
                                Color(0xFF2E1065).copy(alpha = 0.92f * headEnv),
                                Color(0xFF0F0A1E).copy(alpha = 0.96f * headEnv),
                            ),
                            startY = hy + 15f * scaleUnit,
                            endY = hy + 42f * scaleUnit,
                        ),
                    )
                    drawPath(
                        path = shoulders,
                        color = Color(0xFFC4B5FD).copy(alpha = 0.42f * headEnv),
                        style = Stroke(width = 1.1.dp.toPx()),
                    )
                    // Шея
                    drawRect(
                        color = Color(0xFF1E0F3E).copy(alpha = 0.95f * headEnv),
                        topLeft = Offset(hx - 5.5f * scaleUnit, hy + 8f * scaleUnit),
                        size = Size(11f * scaleUnit, 10f * scaleUnit),
                    )

                    val earY = hy - 5f * scaleUnit
                    fun drawCup(side: Float, depthScale: Float, isFront: Boolean) {
                        val cupX = hx + side * (17.5f * scaleUnit - abs(turn) * 1.4f * scaleUnit) - turn * 2.2f * scaleUnit
                        val cw = 7.6f * scaleUnit * depthScale
                        val ch = 16.5f * scaleUnit * depthScale
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFC4B5FD).copy(alpha = (if (isFront) 0.55f else 0.25f) * headEnv),
                                    Color.Transparent,
                                ),
                                center = Offset(cupX, earY),
                                radius = ch * 0.9f,
                            ),
                            radius = ch * 0.9f,
                            center = Offset(cupX, earY),
                        )
                        drawRoundRect(
                            color = (if (isFront) Color(0xFF1C1634) else Color(0xFF120E22)).copy(alpha = 0.97f * headEnv),
                            topLeft = Offset(cupX - cw / 2f, earY - ch / 2f),
                            size = Size(cw, ch),
                            cornerRadius = CornerRadius(cw * 0.48f),
                        )
                        drawRoundRect(
                            color = Color(0xFFDDD6FE).copy(alpha = (if (isFront) 0.92f else 0.62f) * headEnv),
                            topLeft = Offset(cupX - cw / 2f, earY - ch / 2f),
                            size = Size(cw, ch),
                            cornerRadius = CornerRadius(cw * 0.48f),
                            style = Stroke(width = 1.4.dp.toPx()),
                        )
                    }

                    val leftScale = 1f - turn * 0.14f
                    val rightScale = 1f + turn * 0.14f
                    if (turn >= 0f) drawCup(1f, rightScale, false) else drawCup(-1f, leftScale, false)

                    // Безликая 3D-сфера головы с мягким бликом без засвета на лбу
                    val headLeft = hx - 16.5f * scaleUnit
                    val headTop = hy - 25.5f * scaleUnit
                    val headSize = Size(33f * scaleUnit, 39f * scaleUnit)
                    val headCenter = Offset(hx, hy - 6f * scaleUnit)
                    val specX = hx + turn * 8.5f * scaleUnit - 2.5f * scaleUnit
                    val specY = hy - 11.5f * scaleUnit
                    val headPath = Path().apply {
                        addOval(androidx.compose.ui.geometry.Rect(Offset(headLeft, headTop), headSize))
                    }
                    clipPath(headPath) {
                        drawOval(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFA78BFA).copy(alpha = 0.94f * headEnv),
                                    Color(0xFF7C3AED).copy(alpha = 0.96f * headEnv),
                                    Color(0xFF3B0764).copy(alpha = 0.98f * headEnv),
                                    Color(0xFF120829).copy(alpha = 0.99f * headEnv),
                                ),
                                center = headCenter,
                                radius = 23f * scaleUnit,
                            ),
                            topLeft = Offset(headLeft, headTop),
                            size = headSize,
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFEDE9FE).copy(alpha = 0.30f * headEnv),
                                    Color.Transparent,
                                ),
                                center = Offset(specX, specY),
                                radius = 11f * scaleUnit,
                            ),
                            radius = 11f * scaleUnit,
                            center = Offset(specX, specY),
                        )
                    }
                    drawOval(
                        color = Color(0xFFDDD6FE).copy(alpha = 0.28f * headEnv),
                        topLeft = Offset(headLeft, headTop),
                        size = headSize,
                        style = Stroke(width = 1.0.dp.toPx()),
                    )

                    // Дужка наушников
                    val archR = 19.2f * scaleUnit
                    drawArc(
                        color = Color(0xFFDDD6FE).copy(alpha = 0.92f * headEnv),
                        startAngle = 194f,
                        sweepAngle = 152f,
                        useCenter = false,
                        topLeft = Offset(hx - turn * 1.2f * scaleUnit - archR, hy - 7f * scaleUnit - archR),
                        size = Size(archR * 2f, archR * 2f),
                        style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round),
                    )

                    if (turn >= 0f) drawCup(-1f, leftScale, true) else drawCup(1f, rightScale, true)

                    // Передняя дуга орбиты
                    drawArc(
                        color = Color(0xFFC4B5FD).copy(alpha = 0.55f * headEnv),
                        startAngle = 0f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = Offset(cx - rx, orbitY - ry),
                        size = Size(rx * 2f, ry * 2f),
                        style = Stroke(width = 1.6.dp.toPx()),
                    )
                    if (orbInFront) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFEDE9FE).copy(alpha = 0.82f * headEnv),
                                    Color(0xFFA78BFA).copy(alpha = 0.72f * headEnv),
                                    Color.Transparent,
                                ),
                                center = Offset(orbX, orbY),
                                radius = 9.5f * scaleUnit,
                            ),
                            radius = 9.5f * scaleUnit,
                            center = Offset(orbX, orbY),
                        )
                    }

                    // Подпись снизу отдельно от «8», манекена и «D» с распадом на кубики
                    drawCubeDissolveCaption(
                        text = "SURROUND · 8D",
                        cx = cx,
                        cy = h - 14.dp.toPx(),
                        textSizePx = (h * 0.068f).coerceIn(9.dp.toPx(), 11.5.dp.toPx()),
                        color = Color(0xFFEDE9FE),
                        env = env,
                        dissolve = dissolve,
                    )
                }

                // 12–15 c: REAL BASS с ритмичной отдачей, ударными кольцами и эквалайзером
                else -> {
                    val env = windowEnv(localSec, 0.0f, 0.28f, 2.35f, 3.0f)
                    if (env <= 0.004f) return@Canvas
                    val dissolve = smoothStep(localSec, 2.35f, 3.0f)

                    val beatPhase = (localSec * 2.15f) % 1f
                    val punch = exp((-beatPhase * 6.5f).toDouble()).toFloat()
                    val bassScale = 1f + punch * 0.055f * (1f - dissolve)

                    val ringR = w * (0.14f + beatPhase * 0.36f)
                    val ringRy = ringR * 0.34f
                    drawOval(
                        color = Color(0xFFEF4444).copy(alpha = ((1f - beatPhase) * 0.42f * env * (1f - dissolve)).coerceIn(0f, 1f)),
                        topLeft = Offset(cx - ringR, cy - 4.dp.toPx() - ringRy),
                        size = Size(ringR * 2f, ringRy * 2f),
                        style = Stroke(width = (2.0f + punch * 1.5f).dp.toPx()),
                    )

                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFEF4444).copy(alpha = ((0.22f + punch * 0.14f) * env).coerceIn(0f, 1f)),
                                Color(0xFFEA580C).copy(alpha = 0.10f * env),
                                Color.Transparent,
                            ),
                            center = Offset(cx, cy),
                            radius = w * (0.42f + punch * 0.08f),
                        ),
                    )

                    // Симметричные бары эквалайзера снизу
                    val bars = 18
                    val barW = w * 0.022f
                    val barGap = w * 0.015f
                    val totalBarW = bars * barW + (bars - 1) * barGap
                    val bx0 = cx - totalBarW / 2f
                    for (i in 0 until bars) {
                        val distCenter = 1f - abs((i - (bars - 1) / 2f) / ((bars - 1) / 2f))
                        val osc = 0.65f + 0.35f * sin((localSec * 9f + i).toDouble()).toFloat()
                        val bh = (4f + (14f + punch * 18f) * distCenter * osc) * scaleUnit * env * (1f - dissolve)
                        drawRoundRect(
                            color = Color(0xFFF97316).copy(alpha = ((0.45f + 0.45f * distCenter) * env * (1f - dissolve)).coerceIn(0f, 1f)),
                            topLeft = Offset(bx0 + i * (barW + barGap), h - 10.dp.toPx() - bh),
                            size = Size(barW, bh.coerceAtLeast(1f)),
                            cornerRadius = CornerRadius(2.dp.toPx()),
                        )
                    }

                    val word = "REAL BASS"
                    val gapCols = 1.15f
                    val totalCols = measureLedCols(word, gapCols)
                    val cellStep = min((w * 0.84f) / totalCols, (h * 0.40f) / 7f)

                    scale(scaleX = bassScale, scaleY = bassScale, pivot = Offset(cx, cy - 4.dp.toPx())) {
                        drawLedWord(
                            word = word, cx = cx, cy = cy - 4.dp.toPx(), cellStep = cellStep, gapCols = gapCols,
                            env = env, dissolve = dissolve, localSec = localSec, seedBase = 991,
                            coreColor = Color(0xFFFEE2E2), midColor = Color(0xFFEF4444),
                            beamColor = Color(0xFFFDBA74), ledColor = Color(0xFFFC8164),
                            noReflect = true, glowMult = 1.50f + punch * 0.35f,
                        )
                    }

                    val padX = (cellStep * 1.6f).coerceAtLeast(10.dp.toPx())
                    val halfW = (totalCols * cellStep) / 2f
                    val halfH = (7f * cellStep) / 2f
                    drawHudBrackets(
                        cx - halfW - padX, cx + halfW + padX,
                        (cy - 4.dp.toPx()) - halfH - cellStep * 1.1f,
                        (cy - 4.dp.toPx()) + halfH + cellStep * 1.1f,
                        (cellStep * 1.4f).coerceAtLeast(8.dp.toPx()),
                        Color(0xFFFCA5A5), env * (0.32f + punch * 0.25f) * (1f - dissolve),
                        "LOW-END BOOST · DSP", cx, Color(0xFFFDBA74),
                    )
                }
            }
        }
    }
}
