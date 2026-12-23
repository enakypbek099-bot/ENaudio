package com.enplayer.ui.settings

import androidx.compose.animation.core.animateFloat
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
            // Содержимое этих разделов переносится следующими шагами.
            SettingsView.Sound, SettingsView.Visualizers -> SubHeader(view.title, onBack)
        }
    }
}

@Composable
private fun MainMenu(onOpen: (SettingsView) -> Unit) {
    val cyber = LocalEnPalette.current.style == EnStyle.Cyber
    BasicText(
        "Настройки",
        Modifier.padding(horizontal = 4.dp),
        style = textStyle(24f, 32f, FontWeight.Bold, TextWhite, spacing = -0.6f),
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        MenuRow(SettingsView.Sound, SOUND_SVG, 32f, onOpen = onOpen)
        MenuRow(SettingsView.Spatial, SPATIAL_SVG, 32f, onOpen = onOpen)
        MenuRow(SettingsView.Visualizers, VISUAL_SVG, 32f, onOpen = onOpen)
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
 * 15-секундная плавная кинематографичная заставка под «Темы» (без тряски и мерцания):
 * 0–4 c:  ESBOL (цифровой стиль, плавное свечение)
 * 4–8 c:  плавный пролёт и мягкая вспышка астероида
 * 8–11.5 c: два светящихся глаза T-Rex плавно проявляются и затухают
 * 11.5–15 c: ARMAGEDDON с мягким янтарным сиянием
 */
@Composable
private fun EsbolCinematicBanner() {
    val transition = rememberInfiniteTransition(label = "esbolCycle")
    val sec by transition.animateFloat(
        initialValue = 0f,
        targetValue = 15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 15000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "esbolSec",
    )

    // Плавная колоколообразная огибающая без резких скачков и мерцания
    fun smoothWindow(t: Float, start: Float, fadeIn: Float, holdEnd: Float, fadeOut: Float): Float {
        return when {
            t < start || t > fadeOut -> 0f
            t < fadeIn -> {
                val p = ((t - start) / (fadeIn - start)).coerceIn(0f, 1f)
                p * p * (3f - 2f * p)
            }
            t <= holdEnd -> 1f
            else -> {
                val p = ((t - holdEnd) / (fadeOut - holdEnd)).coerceIn(0f, 1f)
                1f - p * p * (3f - 2f * p)
            }
        }
    }

    val esbolAlpha = smoothWindow(sec, 0.0f, 1.1f, 2.9f, 4.0f) *
        (0.78f + 0.22f * sin(sec * PI).toFloat().coerceIn(-1f, 1f))
    val asteroidActive = sec in 4.0f..8.2f
    val asteroidProg = ((sec - 4.0f) / 3.0f).coerceIn(0f, 1f)
    val asteroidAlpha = smoothWindow(sec, 4.0f, 4.6f, 6.6f, 7.6f)
    val impactAlpha = smoothWindow(sec, 6.3f, 6.9f, 7.2f, 8.2f)
    val eyesAlpha = smoothWindow(sec, 8.0f, 9.2f, 10.4f, 11.5f)
    val armAlpha = smoothWindow(sec, 11.4f, 12.6f, 13.8f, 14.95f)

    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp)
            .padding(top = 6.dp)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0E0F14), Color(0xFF09090D))
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.05f))
                ),
                shape = shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Лёгкая цифровая сетка-сканлайн для фона ESBOL
            if (esbolAlpha > 0.01f) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFE07B39).copy(alpha = 0.18f * esbolAlpha), Color.Transparent),
                        center = Offset(w * 0.5f, h * 0.5f),
                        radius = w * 0.42f,
                    ),
                )
                var y = 10.dp.toPx()
                while (y < h) {
                    drawLine(
                        color = Color(0xFFFFB469).copy(alpha = 0.05f * esbolAlpha),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1f,
                    )
                    y += 8.dp.toPx()
                }
            }

            // Плавный полёт астероида и мягкое свечение удара (без тряски)
            if (asteroidActive) {
                val easeP = asteroidProg * asteroidProg * (3f - 2f * asteroidProg)
                val ax = w * (0.10f + 0.68f * easeP)
                val ay = h * (0.14f + 0.66f * easeP)
                if (asteroidAlpha > 0.01f) {
                    val tailX = ax - w * 0.24f
                    val tailY = ay - h * 0.34f
                    drawLine(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFFEA580C).copy(alpha = 0.45f * asteroidAlpha),
                                Color(0xFFFDE68A).copy(alpha = 0.90f * asteroidAlpha),
                            ),
                            start = Offset(tailX, tailY),
                            end = Offset(ax, ay),
                        ),
                        start = Offset(tailX, tailY),
                        end = Offset(ax, ay),
                        strokeWidth = 5.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFFFFBEB).copy(alpha = asteroidAlpha),
                                Color(0xFFF59E0B).copy(alpha = 0.78f * asteroidAlpha),
                                Color.Transparent,
                            ),
                            center = Offset(ax, ay),
                            radius = 18.dp.toPx(),
                        ),
                        radius = 18.dp.toPx(),
                        center = Offset(ax, ay),
                    )
                    drawCircle(
                        color = Color(0xFF3F2314).copy(alpha = 0.92f * asteroidAlpha),
                        radius = 5.5.dp.toPx(),
                        center = Offset(ax, ay),
                    )
                }
                if (impactAlpha > 0.01f) {
                    val r = w * (0.12f + 0.32f * ((sec - 6.3f) / 1.9f).coerceIn(0f, 1f))
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFFEF08A).copy(alpha = 0.55f * impactAlpha),
                                Color(0xFFEA580C).copy(alpha = 0.28f * impactAlpha),
                                Color.Transparent,
                            ),
                            center = Offset(w * 0.78f, h * 0.80f),
                            radius = r,
                        ),
                        radius = r,
                        center = Offset(w * 0.78f, h * 0.80f),
                    )
                }
            }

            // Два светящихся глаза T-Rex (плавное открытие и затухание)
            if (eyesAlpha > 0.01f) {
                val eyeOpen = (0.35f + 0.65f * eyesAlpha)
                val cy = h * 0.50f
                val gap = w * 0.14f
                val eyeW = 28.dp.toPx()
                val eyeH = 11.dp.toPx() * eyeOpen

                for (side in listOf(-1f, 1f)) {
                    val cx = w * 0.5f + side * gap
                    // Мягкий ореол
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFF59E0B).copy(alpha = 0.42f * eyesAlpha),
                                Color(0xFFDC2626).copy(alpha = 0.18f * eyesAlpha),
                                Color.Transparent,
                            ),
                            center = Offset(cx, cy),
                            radius = 30.dp.toPx(),
                        ),
                        radius = 30.dp.toPx(),
                        center = Offset(cx, cy),
                    )
                    // Раскосый глаз хищника
                    val eye = Path().apply {
                        val innerX = cx - side * (eyeW * 0.5f)
                        val outerX = cx + side * (eyeW * 0.5f)
                        val innerY = cy + 2.dp.toPx()
                        val outerY = cy - 4.dp.toPx()
                        moveTo(innerX, innerY)
                        quadraticBezierTo(cx, cy - eyeH, outerX, outerY)
                        quadraticBezierTo(cx, cy + eyeH * 0.75f, innerX, innerY)
                        close()
                    }
                    drawPath(
                        path = eye,
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFFFEF08A).copy(alpha = eyesAlpha),
                                Color(0xFFEA580C).copy(alpha = eyesAlpha),
                            ),
                            startX = cx - eyeW * 0.5f,
                            endX = cx + eyeW * 0.5f,
                        ),
                    )
                    // Вертикальный зрачок
                    drawRoundRect(
                        color = Color(0xFF0A0A0D).copy(alpha = 0.92f * eyesAlpha),
                        topLeft = Offset(cx - 1.6.dp.toPx(), cy - eyeH * 0.55f),
                        size = Size(3.2.dp.toPx(), (eyeH * 1.1f).coerceAtLeast(1f)),
                        cornerRadius = CornerRadius(2f, 2f),
                    )
                }
            }

            // Мягкое янтарное свечение под ARMAGEDDON
            if (armAlpha > 0.01f) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFDC2626).copy(alpha = 0.22f * armAlpha), Color.Transparent),
                        center = Offset(w * 0.5f, h * 0.5f),
                        radius = w * 0.48f,
                    ),
                )
            }
        }

        // Текст ESBOL (цифровой стиль)
        if (esbolAlpha > 0.01f) {
            BasicText(
                text = "ESBOL",
                modifier = Modifier.graphicsLayer { alpha = esbolAlpha },
                style = TextStyle(
                    fontFamily = EnFont,
                    fontSize = 26.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFFCFA3),
                    letterSpacing = 9.sp,
                    textAlign = TextAlign.Center,
                ),
            )
        }

        // Текст ARMAGEDDON
        if (armAlpha > 0.01f) {
            BasicText(
                text = "ARMAGEDDON",
                modifier = Modifier.graphicsLayer { alpha = armAlpha },
                style = TextStyle(
                    fontFamily = EnFont,
                    fontSize = 20.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFDE68A),
                    letterSpacing = 6.sp,
                    textAlign = TextAlign.Center,
                ),
            )
        }
    }
}
