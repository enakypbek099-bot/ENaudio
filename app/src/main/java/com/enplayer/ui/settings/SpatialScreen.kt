package com.enplayer.ui.settings

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Paint as NativePaint
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import com.enplayer.ui.equalizer.rememberNoEq
import com.enplayer.ui.equalizer.NoEqLock
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.enplayer.data.LibraryViewModel
import com.enplayer.ui.icons.HtmlSvgIcon
import com.enplayer.ui.icons.SvgFilter
import com.enplayer.ui.icons.catRowGlass
import com.enplayer.ui.icons.matteGlass
import com.enplayer.ui.library.enSurface
import com.enplayer.ui.theme.EnFont
import com.enplayer.ui.theme.EnStyle
import com.enplayer.ui.theme.LocalEnPalette
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/* Экран «Пространственное аудио» из ENplayer.html (spatial и spatial_3d). Только интерфейс и сохранение. */

private val TextWhite = Color(0xFFD6D8DF)
private val Gray300 = Color(0xFFD1D5DB)
private val Gray400 = Color(0xFF8F939E)
private val Gray500 = Color(0xFF6B7280)
private val Accent = Color(0xFFE07B39)
private val CyberAccent = Color(0xFFB85CFF)

private fun white(a: Float) = Color.White.copy(alpha = a)
private fun black(a: Float) = Color.Black.copy(alpha = a)
private fun matte(a: Float) = Color(16, 16, 19).copy(alpha = a)

private fun style(size: Float, weight: FontWeight, color: Color, line: Float = size * 1.5f, spacing: Float = 0f) =
    TextStyle(
        fontFamily = EnFont, fontSize = size.sp, lineHeight = line.sp,
        fontWeight = weight, color = color, letterSpacing = spacing.sp,
    )

/* ---------- Данные ---------- */

private class ImmPreset(
    val k: String, val title: String, val group: String,
    val spatialAmount: Int, val width: Int, val depth: Int, val height: Int,
    val centerX: Int, val centerZ: Int, val bassChar: Int, val vocalClarity: Int,
    val air: Float, val speed: Float,
)

private val ImmPresets = listOf(
    ImmPreset("safe", "Safe Ears", "Основные", 35, 65, 60, 45, 0, 0, 10, 20, 0.5f, 0f),
    ImmPreset("manual", "Manual", "Интерактивные", 50, 85, 75, 60, 0, 0, 0, 0, 0f, 0f),
    ImmPreset("orbit", "Orbit", "Motion", 65, 90, 90, 55, 0, 0, 15, 15, 1.0f, 0.45f),
    ImmPreset("pendulum", "Pendulum", "Motion", 58, 100, 65, 40, 0, 0, 10, 20, 0.8f, 0.38f),
    ImmPreset("holosphere", "Holosphere", "Иммерсивный", 78, 100, 100, 100, 0, 0, 24, 22, 1.5f, 0.30f),
    ImmPreset("surround", "Surround 7.1.2", "Surround", 70, 95, 90, 50, 0, -15, 30, 18, 0.6f, 0f),
    ImmPreset("pulse", "Pulse", "Реактивные", 62, 80, 80, 75, 0, 0, 38, 24, 1.2f, 0.65f),
)

private val EqLabels = listOf("60 Гц", "230", "910", "2.5 к", "6 к", "14 к")

private data class ImmCfg(
    val preset: String = "holosphere",
    val spatialAmount: Int = 78,
    val width: Int = 100,
    val depth: Int = 100,
    val height: Int = 100,
    val centerX: Int = 0,
    val centerZ: Int = 0,
    val bassChar: Int = 24,
    val vocalClarity: Int = 22,
    val air: Float = 1.5f,
    val eq6: List<Int> = List(6) { 0 },
)

private class BassPreset(val key: String, val title: String, val color: Color, val icon: String)

private val BassPresets = listOf(
    BassPreset("infra", "Инфра бас", Color(0xFFEF4444), RB_INFRA_SVG),
    BassPreset("clean", "Чистый бас", Color(0xFF38BDF8), RB_CLEAN_SVG),
    BassPreset("deep", "Глубокий бас", Color(0xFFA855F7), RB_DEEP_SVG),
    BassPreset("hard", "Хард бас", Color(0xFFF97316), RB_HARD_SVG),
)

/* ---------- Состояние с сохранением ---------- */

private const val KEY_MODE = "enplayer_spatial_mode_v1"
private const val KEY_IMM = "enplayer_imm3d_v1"
private const val KEY_REAL_BASS = "enplayer_real_bass_v1"
private const val KEY_DYN_BASS = "enplayer_dyn_bass_v1"

private class SpatialState(private val prefs: SharedPreferences) {
    /** "off" | "3d" | "8d" | "cinema" */
    var mode by mutableStateOf(prefs.getString(KEY_MODE, null) ?: "off")
        private set
    var realBass by mutableStateOf(prefs.getString(KEY_REAL_BASS, null) ?: "off")
        private set
    var dynOn by mutableStateOf(false)
        private set
    var dynVal by mutableIntStateOf(0)
        private set
    var cfg by mutableStateOf(loadCfg())
        private set

    init {
        runCatching {
            val o = JSONObject(prefs.getString(KEY_DYN_BASS, null) ?: "{}")
            dynOn = o.optBoolean("on", false)
            dynVal = o.optInt("val", 0).coerceIn(-5, 5)
        }
    }

    fun selectMode(value: String) {
        mode = value
        val e = prefs.edit().putString(KEY_MODE, value)
        if (value != "off") {
            realBass = "off"
            dynOn = false
            e.putString(KEY_REAL_BASS, "off")
            e.putString(KEY_DYN_BASS, JSONObject().put("on", false).put("val", dynVal).toString())
        }
        e.apply()
    }

    fun selectRealBass(value: String) {
        realBass = value
        val e = prefs.edit().putString(KEY_REAL_BASS, value)
        if (value != "off") {
            mode = "off"
            dynOn = false
            e.putString(KEY_MODE, "off")
            e.putString(KEY_DYN_BASS, JSONObject().put("on", false).put("val", dynVal).toString())
        }
        e.apply()
    }

    fun setDynamicBass(on: Boolean, value: Int) {
        dynOn = on
        dynVal = value
        val e = prefs.edit().putString(KEY_DYN_BASS, JSONObject().put("on", on).put("val", value).toString())
        if (on) {
            mode = "off"
            realBass = "off"
            e.putString(KEY_MODE, "off")
            e.putString(KEY_REAL_BASS, "off")
        }
        e.apply()
    }

    fun update(value: ImmCfg) {
        if (value == cfg) return
        cfg = value
        val json = JSONObject()
            .put("preset", value.preset)
            .put("spatialAmount", value.spatialAmount)
            .put("width", value.width)
            .put("depth", value.depth)
            .put("height", value.height)
            .put("centerX", value.centerX)
            .put("centerZ", value.centerZ)
            .put("bassChar", value.bassChar)
            .put("vocalClarity", value.vocalClarity)
            .put("air", value.air.toDouble())
            .put("eq6", JSONArray(value.eq6))
        prefs.edit().putString(KEY_IMM, json.toString()).apply()
    }

    private fun loadCfg(): ImmCfg {
        val d = ImmCfg()
        return runCatching {
            val o = JSONObject(prefs.getString(KEY_IMM, null) ?: return d)
            val eq = o.optJSONArray("eq6")
            ImmCfg(
                preset = o.optString("preset", d.preset),
                spatialAmount = o.optInt("spatialAmount", d.spatialAmount),
                width = o.optInt("width", d.width),
                depth = o.optInt("depth", d.depth),
                height = o.optInt("height", d.height),
                centerX = o.optInt("centerX", d.centerX),
                centerZ = o.optInt("centerZ", d.centerZ),
                bassChar = o.optInt("bassChar", d.bassChar),
                vocalClarity = o.optInt("vocalClarity", d.vocalClarity),
                air = o.optDouble("air", d.air.toDouble()).toFloat(),
                eq6 = if (eq != null && eq.length() == 6) List(6) { eq.optInt(it) } else d.eq6,
            )
        }.getOrDefault(d)
    }
}

/** Поворот сферы живёт, пока открыт экран. */
private class SphereRotation {
    var x = 0.34f
    var y = 0.48f
}

/* ---------- Экран ---------- */

/**
 * Вкладка «Настройки» → «Пространственное аудио».
 * Прокрутку даёт SettingsScreen. Системная «назад»: spatial_3d → spatial → меню настроек.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SpatialScreen() {
    val context = LocalContext.current
    val state = remember { SpatialState(context.getSharedPreferences("enplayer", Context.MODE_PRIVATE)) }
    val rotation = remember { SphereRotation() }
    val library: LibraryViewModel = viewModel()
    var sphereOpen by rememberSaveable { mutableStateOf(false) }
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    val top = remember { BringIntoViewRequester() }
    val locked = rememberNoEq()
    LaunchedEffect(locked) { if (locked) sheetOpen = false }

    BackHandler(enabled = sphereOpen) { sphereOpen = false }
    LaunchedEffect(sphereOpen) { top.bringIntoView() }

    Column(
        Modifier.fillMaxWidth().padding(bottom = if (sphereOpen) 24.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (sphereOpen) 16.dp else 10.dp),
    ) {
        if (sphereOpen) {
            Row(
                Modifier.fillMaxWidth().bringIntoViewRequester(top).padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText("SPATIAL Режим", Modifier.weight(1f), style = style(20f, FontWeight.Bold, TextWhite, 28f, -0.5f))
                BackPill { sphereOpen = false }
            }
            NoEqLock(locked, 16.dp) {
                SphereContent(state, rotation, library::toast)
            }
        } else {
            BasicText(
                "Пространственное аудио",
                Modifier.bringIntoViewRequester(top).padding(horizontal = 4.dp),
                style = style(20f, FontWeight.Bold, TextWhite, 28f, -0.5f),
            )
            NoEqLock(locked, 10.dp) {
                MainContent(state, library::toast, onOpenSphere = { sphereOpen = true }, onOpenBass = { sheetOpen = true })
            }
        }
    }

    if (sheetOpen) {
        RealBassSheet(
            selected = state.realBass,
            onPick = { preset ->
                state.selectRealBass(if (state.realBass == preset.key) "off" else preset.key)
                library.toast(if (state.realBass == "off") "Real Bass выключен" else preset.title)
            },
            onDismiss = { sheetOpen = false },
        )
    }
}

@Composable
private fun MainContent(state: SpatialState, toast: (String) -> Unit, onOpenSphere: () -> Unit, onOpenBass: () -> Unit) {
    val mode = state.mode
    val bassActive = state.realBass != "off" || state.dynOn
    val bassBlocked = mode == "8d" || mode == "cinema"

    val hint = when {
        mode == "3d" -> "Нажмите на «3D» снова, чтобы отключить"
        mode == "8d" -> "Отключите «8D», чтобы использовать бас"
        mode == "cinema" -> "Отключите «Кинозал», чтобы использовать бас"
        bassActive -> "Отключите бас-режим для «8D» и «Кинозал»"
        else -> "Нажмите на любой режим, чтобы включить"
    }
    val hintSize = if (mode == "3d" || (mode == "off" && !bassActive)) 11f else 10.5f

    // -mt-1 из эталона: отступ под заголовком 6 вместо 10.
    Column(
        Modifier.fillMaxWidth().layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            val shift = 4.dp.roundToPx()
            layout(placeable.width, placeable.height - shift) { placeable.place(0, -shift) }
        },
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(142.dp, 112.dp), contentAlignment = Alignment.Center) {
            // viewBox 160x132 в прямоугольнике 136x108 (xMidYMid meet).
            HtmlSvgIcon(
                heroSvg(mode), size = 108.dp, box = 132f,
                modifier = Modifier.size(width = (160f * 108f / 132f).dp, height = 108.dp),
            )
        }
        BasicText(
            hint,
            Modifier.padding(horizontal = 8.dp),
            style = style(hintSize, FontWeight.Normal, Gray400).copy(textAlign = TextAlign.Center),
        )
    }

    fun pick(value: String) {
        state.selectMode(if (state.mode == value) "off" else value)
        toast(
            when (state.mode) {
                "3d" -> "3D включён"
                "8d" -> "8D включён"
                "cinema" -> "Кинозал включён"
                else -> "Выключено"
            }
        )
    }

    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModeButton("3D", MODE_3D_SVG, mode == "3d", Color(0xFF60A5FA), Color(0xFFBFDBFE), true) { pick("3d") }
        ModeButton("8D", MODE_8D_SVG, mode == "8d", Color(0xFFA78BFA), Color(0xFFDDD6FE), !bassActive) { pick("8d") }
        ModeButton("Кинозал", MODE_CINEMA_SVG, mode == "cinema", Color(0xFFF59E0B), Color(0xFFFDE68A), !bassActive) { pick("cinema") }
    }

    if (mode == "3d") {
        SettingRow(MODE_ORB_SVG, "SPATIAL Режим", "3D", Color(0xFF60A5FA), Color(0xFF60A5FA).copy(alpha = 0.38f), true, onOpenSphere)
    }

    Column(
        Modifier.fillMaxWidth().then(if (bassBlocked) Modifier.dimmed(0.36f, 0.35f) else Modifier),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val preset = BassPresets.find { it.key == state.realBass }
        SettingRow(
            realBassSvg(preset?.color ?: Color(0xFFEF4444)),
            "Real Bass",
            preset?.title,
            preset?.color ?: Color.Transparent,
            preset?.color?.copy(alpha = 0x77 / 255f),
            !bassBlocked,
            onOpenBass,
        )
        DynamicBassCard(state, !bassBlocked, toast)
    }
}

@Composable
private fun ModeButton(
    title: String,
    icon: String,
    active: Boolean,
    color: Color,
    textColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, tween(150), label = "modeScale")
    val palette = LocalEnPalette.current
    Column(
        Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(if (enabled) Modifier else Modifier.dimmed(0.32f, 0.25f))
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .size(46.dp)
                .then(
                    if (palette.style == EnStyle.Cyber) Modifier.enSurface(palette, 14.dp, tile = true)
                    else Modifier.tileGlass(14.dp, ring = if (active) color else null)
                ),
            contentAlignment = Alignment.Center,
        ) { HtmlSvgIcon(icon, size = 28.dp, filter = SvgFilter.Tile) }
        BasicText(title, style = style(12.5f, FontWeight.Medium, if (active) textColor else TextWhite.copy(alpha = 0.78f)))
    }
}

/** .cat-row с плиткой 36x36. */
@Composable
private fun SettingRow(
    icon: String,
    title: String,
    value: String?,
    valueColor: Color,
    edge: Color?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.992f else 1f, tween(120), label = "rowScale")
    val palette = LocalEnPalette.current
    val cyber = palette.style == EnStyle.Cyber
    val surface = if (cyber) {
        Modifier.enSurface(palette, 18.dp)
    } else {
        Modifier
            .catRowGlass(pressed)
            .then(if (edge != null) Modifier.border(1.dp, edge, RoundedCornerShape(18.dp)) else Modifier)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(surface)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .then(if (cyber) Modifier.enSurface(palette, 11.dp, tile = true) else Modifier.tileGlass(11.dp)),
            contentAlignment = Alignment.Center,
        ) { HtmlSvgIcon(icon, size = 28.dp, filter = SvgFilter.Tile) }
        BasicText(
            title,
            Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = style(14f, FontWeight.Medium, TextWhite),
        )
        if (value != null) {
            BasicText(value, Modifier.padding(end = 4.dp), style = style(11f, FontWeight.Normal, valueColor))
        }
        BasicText("›", style = style(18f, FontWeight.Normal, Gray500, 18f))
    }
}

@Composable
private fun DynamicBassCard(state: SpatialState, enabled: Boolean, toast: (String) -> Unit) {
    val on = state.dynOn
    val value = state.dynVal
    val accent = if (LocalEnPalette.current.style == EnStyle.Cyber) CyberAccent else Accent
    val valueColor = if (!on) white(0.42f) else if (value < 0) Color(0xFF38BDF8) else Accent
    Column(
        Modifier
            .fillMaxWidth()
            .matteGlass(
                18.dp, 0.055f, 0.42f, 0.72f, 0.78f, 8f, 20f, 0.34f, 0f,
                borderTop = if (on) Accent.copy(alpha = 0.58f) else white(0.15f),
                border = if (on) Accent.copy(alpha = 0.45f) else white(0.085f),
            )
            .padding(horizontal = 15.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.clickable(
                    remember { MutableInteractionSource() }, indication = null, enabled = enabled, role = Role.Switch,
                ) {
                    state.setDynamicBass(!state.dynOn, state.dynVal)
                    toast(if (state.dynOn) "Динамический бас включён" else "Динамический бас выключен")
                },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    "Динамический бас",
                    style = style(14f, FontWeight.Medium, if (on) TextWhite else TextWhite.copy(alpha = 0.68f)),
                )
                BasicText(
                    if (on) "Вкл" else "Выкл",
                    style = style(10.5f, FontWeight.Normal, if (on) accent else white(0.38f)),
                )
            }
            BasicText(
                (if (value > 0) "+" else "") + value,
                style = style(12.5f, FontWeight.Bold, valueColor).copy(fontFeatureSettings = "tnum"),
            )
        }
        MatteRange(
            label = "Динамический бас",
            value = value.toFloat(),
            range = -5f..5f,
            step = 1f,
            enabled = enabled,
            visualAlpha = if (on) 1f else 0.45f,
        ) { state.setDynamicBass(true, it.roundToInt()) }
    }
}

/* ---------- spatial_3d ---------- */

@Composable
private fun BackPill(onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, tween(150), label = "pillScale")
    val shape = CircleShape
    BasicText(
        "Назад",
        Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(Brush.verticalGradient(listOf(white(0.06f), Color(20, 20, 24).copy(alpha = 0.84f))))
            .border(1.dp, white(0.12f), shape)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 7.dp),
        style = style(12f, FontWeight.Medium, Gray300, 16f),
    )
}

/** .glass-card */
@Composable
private fun GlassCard(radius: Dp, padding: Dp, gap: Dp, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .matteGlass(radius, 0.052f, 0.42f, 0.78f, 0.8f, 8f, 20f, 0.34f, 0f, white(0.14f), white(0.085f))
            .padding(padding + 1.dp),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) { content() }
}

/** .lib-tile-sm 30x30 и подпись. */
@Composable
private fun CardTitle(icon: String, title: String, size: Float = 14f, modifier: Modifier = Modifier) {
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(30.dp).tileGlass(9.dp, small = true), contentAlignment = Alignment.Center) {
            HtmlSvgIcon(icon, size = 19.dp, box = 24f, filter = SvgFilter.TileSmall)
        }
        BasicText(title, style = style(size, FontWeight.SemiBold, TextWhite))
    }
}

@Composable
private fun ResetRow(icon: String, title: String, onReset: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        CardTitle(icon, title, modifier = Modifier.weight(1f))
        BasicText(
            "Сброс",
            Modifier.clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onReset),
            style = style(11f, FontWeight.Medium, Gray400),
        )
    }
}

@Composable
private fun SliderBlock(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float = 1f,
    ends: Pair<String, String>? = null,
    onChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            BasicText(title, style = style(12f, FontWeight.Normal, Gray300))
            BasicText(valueText, style = style(12f, FontWeight.Normal, Accent).copy(fontFeatureSettings = "tnum"))
        }
        MatteRange(title, value, range, step, onChange = onChange)
        if (ends != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                BasicText(ends.first, style = style(10f, FontWeight.Normal, Gray400))
                BasicText(ends.second, style = style(10f, FontWeight.Normal, Gray400))
            }
        }
    }
}

private fun signed(v: Int) = (if (v > 0) "+" else "") + v

private fun centerText(v: Int) = if (v == 0) "Центр" else signed(v) + "%"

@Composable
private fun SphereContent(state: SpatialState, rotation: SphereRotation, toast: (String) -> Unit) {
    val cfg = state.cfg

    GlassCard(20.dp, 14.dp, 8.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CardTitle(SPHERE_SVG, "Immersive Sphere", modifier = Modifier.weight(1f))
            BasicText("3D · вращайте касанием", style = style(10f, FontWeight.Normal, Gray400))
        }
        ImmersiveSphere(state, rotation)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CardTitle(PRESETS_SVG, "Пресеты", 13f, Modifier.padding(horizontal = 4.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 2.dp, top = 2.dp, end = 2.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ImmPresets.forEach { p ->
                PresetChip(p, cfg.preset == p.k) {
                    state.update(
                        state.cfg.copy(
                            preset = p.k, spatialAmount = p.spatialAmount,
                            width = p.width, depth = p.depth, height = p.height,
                            centerX = p.centerX, centerZ = p.centerZ,
                            bassChar = p.bassChar, vocalClarity = p.vocalClarity, air = p.air,
                        )
                    )
                    toast("Пресет: " + p.title)
                }
            }
        }
    }

    GlassCard(18.dp, 16.dp, 10.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CardTitle(AMOUNT_SVG, "Spatial Amount", modifier = Modifier.weight(1f))
            BasicText(
                "${cfg.spatialAmount}%",
                style = style(12f, FontWeight.SemiBold, Accent).copy(fontFeatureSettings = "tnum"),
            )
        }
        MatteRange("Spatial Amount", cfg.spatialAmount.toFloat(), 0f..100f, 1f) {
            state.update(state.cfg.copy(spatialAmount = it.roundToInt()))
        }
    }

    GlassCard(18.dp, 16.dp, 14.dp) {
        ResetRow(SHAPE_SVG, "Форма движения") {
            state.update(state.cfg.copy(width = 100, depth = 100, height = 100))
        }
        SliderBlock("Ширина", "${cfg.width}%", cfg.width.toFloat(), 0f..100f) {
            state.update(state.cfg.copy(width = it.roundToInt()))
        }
        SliderBlock("Глубина", "${cfg.depth}%", cfg.depth.toFloat(), 0f..100f) {
            state.update(state.cfg.copy(depth = it.roundToInt()))
        }
        SliderBlock("Высота", "${cfg.height}%", cfg.height.toFloat(), 0f..100f) {
            state.update(state.cfg.copy(height = it.roundToInt()))
        }
    }

    GlassCard(18.dp, 16.dp, 14.dp) {
        ResetRow(CENTER_SVG, "Центр движения") {
            state.update(state.cfg.copy(centerX = 0, centerZ = 0))
        }
        SliderBlock("Влево / Вправо", centerText(cfg.centerX), cfg.centerX.toFloat(), -100f..100f) {
            state.update(state.cfg.copy(centerX = it.roundToInt()))
        }
        SliderBlock("Назад / Вперёд", centerText(cfg.centerZ), cfg.centerZ.toFloat(), -100f..100f) {
            state.update(state.cfg.copy(centerZ = it.roundToInt()))
        }
    }

    GlassCard(18.dp, 16.dp, 14.dp) {
        CardTitle(CHARACTER_SVG, "Характер звучания")
        SliderBlock(
            "Характер баса", signed(cfg.bassChar) + "%", cfg.bassChar.toFloat(), -100f..100f,
            ends = "Мягкий" to "Плотный",
        ) { state.update(state.cfg.copy(bassChar = it.roundToInt())) }
        SliderBlock(
            "Чёткость вокала", signed(cfg.vocalClarity) + "%", cfg.vocalClarity.toFloat(), -100f..100f,
            ends = "Отдалённый" to "Чёткий",
        ) { state.update(state.cfg.copy(vocalClarity = it.roundToInt())) }
        SliderBlock(
            "Воздух", (if (cfg.air > 0f) "+" else "") + String.format(Locale.US, "%.1f", cfg.air) + " дБ",
            cfg.air, -6f..6f, step = 0.1f,
            ends = "Плавный" to "Воздушный",
        ) { state.update(state.cfg.copy(air = it)) }
    }

    GlassCard(18.dp, 16.dp, 8.dp) {
        ResetRow(EQ_SVG, "Эквалайзер · Иммерсивный") {
            state.update(state.cfg.copy(eq6 = List(6) { 0 }))
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 6.dp, top = 12.dp, end = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            EqLabels.forEachIndexed { i, label ->
                val v = cfg.eq6[i]
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BasicText(signed(v), style = style(10f, FontWeight.SemiBold, Accent).copy(fontFeatureSettings = "tnum"))
                    VerticalRange(label, v) { next ->
                        state.update(state.cfg.copy(eq6 = state.cfg.eq6.toMutableList().also { it[i] = next }))
                    }
                    BasicText(label, maxLines = 1, style = style(10f, FontWeight.Normal, Gray400))
                }
            }
        }
    }
}

/** .imm-preset-chip */
@Composable
private fun PresetChip(preset: ImmPreset, active: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, tween(120), label = "chipScale")
    val shape = RoundedCornerShape(16.dp)
    val fill = if (active) {
        listOf(Accent.copy(alpha = 0.22f), Color(28, 18, 12).copy(alpha = 0.88f))
    } else {
        listOf(white(0.055f), matte(0.82f))
    }
    val edge = if (active) {
        listOf(Color(255, 190, 135).copy(alpha = 0.55f), Accent.copy(alpha = 0.52f))
    } else {
        listOf(white(0.15f), white(0.09f))
    }
    Column(
        Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(Brush.verticalGradient(fill))
            .border(1.dp, Brush.verticalGradient(0f to edge[0], 0.2f to edge[1]), shape)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        BasicText(preset.title, style = style(13f, FontWeight.SemiBold, if (active) Color(0xFFF5AA73) else TextWhite))
        BasicText(preset.group, style = style(10f, FontWeight.Normal, Gray400))
    }
}

/* ---------- Сфера (startImmSphereCanvas) ---------- */

private class Speaker(val x: Float, val y: Float, val z: Float, val color: Color)

private val Speakers = listOf(
    Speaker(-0.9f, 0f, -0.55f, Color(0xFFE07B39)),
    Speaker(0.9f, 0f, -0.55f, Color(0xFFD6D8DF)),
    Speaker(0f, 0.08f, -0.95f, Color(0xFFF5AA73)),
    Speaker(-1f, 0.1f, 0.25f, Color(0xFF9CA3AF)),
    Speaker(1f, 0.1f, 0.25f, Color(0xFF9CA3AF)),
    Speaker(0f, 0.85f, -0.1f, Color(0xFFFBBF24)),
)

private class Projected(val x: Float, val y: Float, val s: Float)

@Composable
private fun ImmersiveSphere(state: SpatialState, rotation: SphereRotation) {
    var frame by remember { mutableIntStateOf(0) }
    val motion = remember { floatArrayOf(0f) }
    val dragging = remember { booleanArrayOf(false) }

    // Шаги эталона рассчитаны на 60 кадров в секунду; на 90/120 Гц скорость та же.
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val k = if (last == 0L) 1f else ((now - last) / 16_666_667f).coerceIn(0f, 4f)
                last = now
                val speed = (ImmPresets.find { it.k == state.cfg.preset } ?: ImmPresets[4]).speed * 0.02f
                if (!dragging[0]) rotation.y += (if (speed > 0f) speed else 0.0022f) * k
                motion[0] += (0.02f + speed * 1.4f) * k
                frame++
            }
        }
    }

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(190.dp)
            .semantics { contentDescription = "Immersive Sphere" }
            .pointerInput(Unit) {
                var lastTap = 0L
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    dragging[0] = true
                    var previous = down.position
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            val delta = change.position - previous
                            previous = change.position
                            change.consume()
                            if (!change.pressed) break
                            rotation.y += delta.x / density * 0.009f
                            rotation.x = (rotation.x + delta.y / density * 0.009f).coerceIn(-1.2f, 1.2f)
                        }
                        val now = System.currentTimeMillis()
                        if (now - lastTap < 280) {
                            rotation.x = 0.34f
                            rotation.y = 0.48f
                        }
                        lastTap = now
                    } finally {
                        dragging[0] = false
                    }
                }
            }
    ) {
        frame // чтение состояния перерисовывает холст каждый кадр
        val cfg = state.cfg
        val t = motion[0]
        val cx = size.width / 2f
        val cy = size.height / 2f
        val baseR = minOf(size.width, size.height) * 0.36f
        val rx = 0.55f + cfg.width / 100f * 0.55f
        val rz = 0.55f + cfg.depth / 100f * 0.55f
        val ry = 0.45f + cfg.height / 100f * 0.65f
        val shiftX = cfg.centerX / 100f * 0.35f
        val shiftZ = -(cfg.centerZ / 100f) * 0.35f
        val cosY = cos(rotation.y)
        val sinY = sin(rotation.y)
        val cosX = cos(rotation.x)
        val sinX = sin(rotation.x)

        fun project(x: Float, y: Float, z: Float): Projected {
            val xx = x * cosY - z * sinY
            val zz = x * sinY + z * cosY
            val yy = y * cosX - zz * sinX
            val z2 = y * sinX + zz * cosX
            val s = 2.6f / (2.6f + z2 * 0.65f)
            return Projected(cx + xx * baseR * s, cy - yy * baseR * s, s)
        }

        fun ring(color: Color, width: Float, point: (Float) -> Triple<Float, Float, Float>) {
            val path = Path()
            for (i in 0..64) {
                val (x, y, z) = point(i / 64f * (PI * 2).toFloat())
                val p = project(x * rx, y * ry, z * rz)
                if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            drawPath(path, color, style = Stroke(width.dp.toPx()))
        }

        ring(Accent.copy(alpha = 0.34f), 1.4f) { a -> Triple(cos(a), 0f, sin(a)) }
        ring(TextWhite.copy(alpha = 0.16f), 1.1f) { a -> Triple(cos(a), sin(a), 0f) }
        ring(TextWhite.copy(alpha = 0.13f), 1.1f) { a -> Triple(0f, sin(a), cos(a)) }

        val listener = project(0f, 0f, 0f)
        drawCircle(TextWhite.copy(alpha = 0.85f), 4.5.dp.toPx(), Offset(listener.x, listener.y))

        Speakers.forEachIndexed { index, n ->
            val pulse = if (cfg.preset == "pulse") 0.88f + 0.16f * sin(t * 2.5f + index) else 1f
            val swing = if (cfg.preset == "pendulum") sin(t * 1.4f) * 0.28f else 0f
            val p = project(
                (n.x * rx + shiftX + swing) * pulse,
                n.y * ry * pulse,
                (n.z * rz + shiftZ) * pulse,
            )
            val center = Offset(p.x, p.y)
            drawCircle(n.color, 5.2.dp.toPx() * p.s, center)
            drawCircle(Accent.copy(alpha = 0.22f), 9.5.dp.toPx() * p.s, center, style = Stroke(1.dp.toPx()))
        }
    }
}

/* ---------- Ползунки ---------- */

/** .matte-range: дорожка 6dp, бегунок 18dp; зона касания выше, чем занимаемое место. */
@Composable
private fun MatteRange(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    visualAlpha: Float = 1f,
    onChange: (Float) -> Unit,
) {
    val change by rememberUpdatedState(onChange)
    val active by rememberUpdatedState(enabled)
    fun snap(v: Float): Float {
        val snapped = (v / step).roundToInt() / (1f / step).roundToInt().toFloat()
        return (if (step >= 1f) v.roundToInt().toFloat() else snapped).coerceIn(range.start, range.endInclusive)
    }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(24.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value, range)
                setProgress { target ->
                    if (active) change(snap(target))
                    active
                }
            }
            .pointerInput(range, step) {
                fun emit(x: Float) {
                    if (!active) return
                    val thumb = 18.dp.toPx()
                    val f = ((x - thumb / 2f) / (size.width - thumb)).coerceIn(0f, 1f)
                    change(snap(range.start + f * (range.endInclusive - range.start)))
                }
                detectTapGestures { emit(it.x) }
            }
            .pointerInput(range, step) {
                fun emit(x: Float) {
                    if (!active) return
                    val thumb = 18.dp.toPx()
                    val f = ((x - thumb / 2f) / (size.width - thumb)).coerceIn(0f, 1f)
                    change(snap(range.start + f * (range.endInclusive - range.start)))
                }
                detectHorizontalDragGestures(onDragStart = { emit(it.x) }) { pointer, _ ->
                    pointer.consume()
                    emit(pointer.position.x)
                }
            }
    ) {
        val track = 6.dp.toPx()
        val a = visualAlpha.coerceIn(0f, 1f)
        drawRoundRect(
            Brush.verticalGradient(
                listOf(black(0.5f), white(0.08f)),
                startY = (size.height - track) / 2f, endY = (size.height + track) / 2f,
            ),
            topLeft = Offset(0f, (size.height - track) / 2f),
            size = Size(size.width, track),
            cornerRadius = CornerRadius(track / 2f),
            alpha = a,
        )
        val thumb = 18.dp.toPx()
        val f = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
        val center = Offset(thumb / 2f + f * (size.width - thumb), size.height / 2f)
        drawCircle(black(0.3f * a), thumb / 2f + 1.dp.toPx(), center + Offset(0f, 2.dp.toPx()))
        drawCircle(
            Brush.verticalGradient(
                0f to Color(0xFF454854), 0.58f to Color(0xFF24262E), 1f to Color(0xFF15161B),
                startY = center.y - thumb / 2f, endY = center.y + thumb / 2f,
            ),
            thumb / 2f, center,
            alpha = a,
        )
        drawCircle(Accent.copy(alpha = a), thumb / 2f - 0.75.dp.toPx(), center, style = Stroke(1.5.dp.toPx()))
    }
}

/** .imm-v-range: вертикальный фейдер -12..+12. */
@Composable
private fun VerticalRange(label: String, value: Int, onChange: (Int) -> Unit) {
    val change by rememberUpdatedState(onChange)
    Canvas(
        Modifier
            .size(width = 34.dp, height = 150.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), -12f..12f)
                setProgress { target ->
                    change(target.roundToInt().coerceIn(-12, 12))
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { p ->
                    val travel = (142 - 22).dp.toPx()
                    val f = (0.5f - (p.y - size.height / 2f) / travel).coerceIn(0f, 1f)
                    change((f * 24f - 12f).roundToInt())
                }
            }
            .pointerInput(Unit) {
                fun emit(y: Float) {
                    val travel = (142 - 22).dp.toPx()
                    val f = (0.5f - (y - size.height / 2f) / travel).coerceIn(0f, 1f)
                    change((f * 24f - 12f).roundToInt())
                }
                detectVerticalDragGestures(onDragStart = { emit(it.y) }) { pointer, _ ->
                    pointer.consume()
                    emit(pointer.position.y)
                }
            }
    ) {
        val length = 142.dp.toPx()
        val track = 6.dp.toPx()
        val left = (size.width - track) / 2f
        drawRoundRect(
            Brush.horizontalGradient(listOf(black(0.55f), white(0.1f)), startX = left, endX = left + track),
            topLeft = Offset(left, (size.height - length) / 2f),
            size = Size(track, length),
            cornerRadius = CornerRadius(track / 2f),
        )
        val thumbW = 12.dp.toPx()
        val thumbH = 22.dp.toPx()
        val y = size.height / 2f - (value / 24f) * (length - thumbH)
        val origin = Offset((size.width - thumbW) / 2f, y - thumbH / 2f)
        val corner = CornerRadius(thumbW / 2f)
        drawRoundRect(black(0.4f), origin + Offset(2.dp.toPx(), 0f), Size(thumbW, thumbH), corner)
        drawRoundRect(
            Brush.horizontalGradient(
                listOf(Color(0xFF32343D), Color(0xFF1C1D22)), startX = origin.x, endX = origin.x + thumbW,
            ),
            origin, Size(thumbW, thumbH), corner,
        )
        drawRoundRect(Accent, origin, Size(thumbW, thumbH), corner, style = Stroke(1.5.dp.toPx()))
    }
}

/* ---------- Лист Real Bass ---------- */

@Composable
private fun RealBassSheet(selected: String, onPick: (BassPreset) -> Unit, onDismiss: () -> Unit) {
    val palette = LocalEnPalette.current
    val cyber = palette.style == EnStyle.Cyber
    val slide = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val easing = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
    val close: () -> Unit = {
        scope.launch {
            slide.animateTo(1f, tween(280, easing = easing))
            onDismiss()
        }
    }
    LaunchedEffect(Unit) { slide.animateTo(0f, tween(280, easing = easing)) }

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        LaunchedEffect(window) { window?.setDimAmount(0.64f) }
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { close() } }) {
            val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            val fill = if (cyber) {
                Brush.verticalGradient(listOf(Color(0xFF100C28), Color(0xFF060512)))
            } else {
                Brush.verticalGradient(0f to Color(0xFF222226), 0.26f to Color(0xFF151519), 1f to Color(0xFF0F0F13))
            }
            val edge = if (cyber) Color(0xFF38BDF8).copy(alpha = 0.65f) else white(0.16f)
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .graphicsLayer { translationY = slide.value * size.height * 1.04f }
                    .clip(shape)
                    .background(fill)
                    .border(1.dp, Brush.verticalGradient(0f to edge, 0.12f to Color.Transparent), shape)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(bottom = 26.dp),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .size(width = 40.dp, height = 4.dp)
                            .background(white(0.25f), CircleShape)
                    )
                    BasicText("Real Bass", style = style(16f, FontWeight.Bold, TextWhite, 24f))
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(white(0.05f)))
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BassPresets.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { preset ->
                                BassOption(preset, selected == preset.key, Modifier.weight(1f)) { onPick(preset) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BassOption(preset: BassPreset, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val palette = LocalEnPalette.current
    Column(
        modifier
            .matteGlass(
                18.dp, if (active) 0f else 0.055f, 0.42f, if (active) 0.78f else 0.74f, 0.78f,
                8f, 18f, 0.34f, 0f,
                borderTop = if (active) preset.color.copy(alpha = 0xBB / 255f) else white(0.14f),
                border = if (active) preset.color.copy(alpha = 0x88 / 255f) else white(0.085f),
            )
            .then(
                if (active) Modifier.background(
                    Brush.verticalGradient(listOf(preset.color.copy(alpha = 0x22 / 255f), Color.Transparent)),
                    RoundedCornerShape(18.dp),
                ) else Modifier
            )
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 21.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(44.dp)
                .then(
                    if (palette.style == EnStyle.Cyber) Modifier.enSurface(palette, 13.dp, tile = true)
                    else Modifier.tileGlass(13.dp)
                ),
            contentAlignment = Alignment.Center,
        ) { HtmlSvgIcon(preset.icon, size = 28.dp, filter = SvgFilter.Tile) }
        BasicText(
            preset.title,
            style = style(14f, FontWeight.Medium, if (active) Color(0xFFE2E4EA) else Color(0xFFB8BCC6), 17.5f)
                .copy(textAlign = TextAlign.Center),
        )
    }
}

/* ---------- Поверхности ---------- */

/** .lib-tile / .lib-tile-sm с произвольным радиусом; ring — цветная обводка выбранного режима. */
private fun Modifier.tileGlass(radius: Dp, small: Boolean = false, ring: Color? = null): Modifier = drawBehind {
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        val r = radius.toPx()
        val px = 1.dp.toPx()
        val rect = RectF(0f, 0f, size.width, size.height)
        val paint = NativePaint(NativePaint.ANTI_ALIAS_FLAG)
        paint.color = Color(0xFF141519).toArgb()
        val shadow = ring?.copy(alpha = 0.28f) ?: black(if (small) 0.42f else 0.4f)
        val blur = if (ring != null) 14f else if (small) 8f else 10f
        val dy = if (ring != null) 6f else if (small) 3f else 4f
        paint.setShadowLayer(blur * 0.866f * px, 0f, dy * px, shadow.toArgb())
        native.drawRoundRect(rect, r, r, paint)
        paint.clearShadowLayer()

        val colors = if (small) {
            intArrayOf(0xFF25262D.toInt(), 0xFF14151A.toInt(), 0xFF0C0D10.toInt())
        } else {
            intArrayOf(0xFF222329.toInt(), 0xFF141519.toInt(), 0xFF0C0D10.toInt())
        }
        paint.shader = android.graphics.LinearGradient(
            size.width * 0.37f, 0f, size.width * 0.63f, size.height,
            colors, floatArrayOf(0f, 0.55f, 1f), android.graphics.Shader.TileMode.CLAMP,
        )
        native.drawRoundRect(rect, r, r, paint)
        if (!small) {
            paint.color = android.graphics.Color.BLACK
            paint.shader = android.graphics.LinearGradient(
                0f, 0f, 0f, size.height,
                intArrayOf(white(0.06f).toArgb(), white(0.01f).toArgb(), white(0f).toArgb()),
                floatArrayOf(0f, 0.36f, 0.56f), android.graphics.Shader.TileMode.CLAMP,
            )
            native.drawRoundRect(rect, r, r, paint)
        }
        paint.shader = null

        // inset 0 1px 0 — светлая кромка сверху
        paint.style = NativePaint.Style.STROKE
        paint.strokeWidth = px
        native.save()
        native.clipRect(0f, 0f, size.width, r)
        paint.color = white(if (ring != null) 0.28f else if (small) 0.2f else 0.18f).toArgb()
        native.drawRoundRect(RectF(px / 2, px / 2, size.width - px / 2, size.height), r, r, paint)
        native.restore()

        // 0 0 0 1px (1.5px у выбранного) — кольцо снаружи
        val w = if (ring != null) 1.5f * px else px
        paint.strokeWidth = w
        paint.color = (ring?.copy(alpha = 0.75f) ?: white(0.11f)).toArgb()
        native.drawRoundRect(RectF(-w / 2, -w / 2, size.width + w / 2, size.height + w / 2), r + w / 2, r + w / 2, paint)
    }
}

/** opacity + filter: grayscale() для заблокированных блоков. */
private fun Modifier.dimmed(alpha: Float, saturation: Float): Modifier = drawWithContent {
    val paint = Paint()
    paint.alpha = alpha
    paint.colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(saturation) })
    val extra = 24.dp.toPx()
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(-extra, -extra, size.width + extra, size.height + extra), paint)
        drawContent()
        canvas.restore()
    }
}

/* ---------- SVG из эталона ---------- */

/** Центральная фигура слушателя: цвета и окружение зависят от режима. */
private fun heroSvg(mode: String): String {
    val pal = when (mode) {
        "3d" -> arrayOf("#60a5fa", "#bfdbfe", "#3b82f6", "#1d4ed8")
        "8d" -> arrayOf("#a78bfa", "#ddd6fe", "#8b5cf6", "#5b21b6")
        "cinema" -> arrayOf("#f59e0b", "#fde68a", "#d97706", "#92400e")
        else -> arrayOf("#e07b39", "#ffd0a6", "#d46b28", "#8a3810")
    }
    val main = pal[0]
    val light = pal[1]
    val mid = pal[2]
    val deep = pal[3]
    val extra = when (mode) {
        "3d" -> """
<ellipse cx="80" cy="70" rx="58" ry="18" stroke="url(#spRing)" stroke-opacity="0.48" stroke-width="1.5"/>
<ellipse cx="80" cy="70" rx="44" ry="13" stroke="${light}" stroke-opacity="0.16" stroke-width="1" stroke-dasharray="4 4"/>
<circle cx="80" cy="18" r="6" fill="url(#spOrb)" stroke="${light}" stroke-opacity="0.65" stroke-width="0.9"/>
<circle cx="42" cy="36" r="5" fill="url(#spOrb)" fill-opacity="0.88" stroke="${light}" stroke-opacity="0.5" stroke-width="0.8"/>
<circle cx="118" cy="36" r="5" fill="url(#spOrb)" fill-opacity="0.88" stroke="${light}" stroke-opacity="0.5" stroke-width="0.8"/>
<circle cx="80" cy="42" r="3.4" fill="url(#spOrb)" fill-opacity="0.48"/>
"""
        "8d" -> """
<ellipse cx="80" cy="72" rx="59" ry="16" stroke="url(#spRing)" stroke-opacity="0.52" stroke-width="1.6" stroke-dasharray="6 5"/>
<path d="M35 45C48 22 63 16 80 16s32 6 45 29" stroke="url(#spRing)" stroke-width="3" stroke-linecap="round"/>
<path d="M30 31l4.8 14.8 14.2-4.2" stroke="${light}" stroke-opacity="0.85" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/>
<path d="M130 31l-4.8 14.8-14.2-4.2" stroke="${light}" stroke-opacity="0.85" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/>
"""
        "cinema" -> """
<path d="M26 22a110 110 0 0 1 108 0" stroke="url(#spRing)" stroke-width="5.5" stroke-linecap="round" stroke-opacity="0.92"/>
<path d="M38 34a90 90 0 0 1 84 0" stroke="${light}" stroke-width="2.2" stroke-linecap="round" stroke-opacity="0.42"/>
<path d="M50 45a70 70 0 0 1 60 0" stroke="${main}" stroke-width="1.6" stroke-linecap="round" stroke-opacity="0.24"/>
<ellipse cx="80" cy="72" rx="52" ry="14" stroke="${main}" stroke-opacity="0.18" stroke-width="1.2"/>
"""
        else -> """
<ellipse cx="80" cy="71" rx="56" ry="16" stroke="url(#spRing)" stroke-opacity="0.34" stroke-width="1.5"/>
<circle cx="80" cy="19" r="5.2" fill="url(#spOrb)" stroke="${light}" stroke-opacity="0.58" stroke-width="0.9"/>
<circle cx="46" cy="36" r="4.4" fill="url(#spOrb)" fill-opacity="0.72" stroke="${light}" stroke-opacity="0.42" stroke-width="0.8"/>
<circle cx="114" cy="36" r="4.4" fill="url(#spOrb)" fill-opacity="0.72" stroke="${light}" stroke-opacity="0.42" stroke-width="0.8"/>
"""
    }
    // spCup в HTML задан в долях фигуры: здесь для каждой фигуры свои координаты.
    fun cup(id: String, x1: String, y1: String, x2: String, y2: String) =
        """<linearGradient id="$id" x1="$x1" y1="$y1" x2="$x2" y2="$y2">
<stop offset="0%" stop-color="#3a3c46"/>
<stop offset="55%" stop-color="#1d1e24"/>
<stop offset="100%" stop-color="#0f1014"/>
</linearGradient>"""
    return """
<radialGradient id="spHead" cx="38%" cy="30%" r="68%">
<stop offset="0%" stop-color="${light}" stop-opacity="0.95"/>
<stop offset="48%" stop-color="${main}" stop-opacity="0.9"/>
<stop offset="100%" stop-color="${deep}" stop-opacity="0.96"/>
</radialGradient>
<linearGradient id="spBody" x1="80" y1="80" x2="80" y2="124" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="${light}" stop-opacity="0.62"/>
<stop offset="38%" stop-color="${main}" stop-opacity="0.5"/>
<stop offset="100%" stop-color="${deep}" stop-opacity="0.34"/>
</linearGradient>
<linearGradient id="spRing" x1="24" y1="50" x2="136" y2="75" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="${deep}" stop-opacity="0.4"/>
<stop offset="50%" stop-color="${light}" stop-opacity="0.9"/>
<stop offset="100%" stop-color="${deep}" stop-opacity="0.4"/>
</linearGradient>
<radialGradient id="spOrb" cx="35%" cy="30%" r="70%">
<stop offset="0%" stop-color="#ffffff" stop-opacity="0.95"/>
<stop offset="38%" stop-color="${light}" stop-opacity="0.95"/>
<stop offset="100%" stop-color="${mid}" stop-opacity="0.92"/>
</radialGradient>
${cup("spBand", "60.5", "40.5", "99.5", "60")}
${cup("spCupL", "55.5", "56.5", "63.7", "73")}
${cup("spCupR", "96.3", "56.5", "104.5", "73")}
$extra
<path d="M44 118c3.5-21.5 17-33 36-33s32.5 11.5 36 33a4.5 4.5 0 0 1-4.4 5.2H48.4a4.5 4.5 0 0 1-4.4-5.2z" fill="url(#spBody)" stroke="${light}" stroke-opacity="0.36" stroke-width="1.2"/>
<path d="M55 96c6.5-7 15.2-10 25-10s18.5 3 25 10" stroke="#ffffff" stroke-opacity="0.22" stroke-width="1.4" stroke-linecap="round"/>
<ellipse cx="80" cy="87" rx="14" ry="4.5" fill="#090a0d" fill-opacity="0.42"/>
<circle cx="80" cy="63" r="17.5" fill="url(#spHead)" stroke="${light}" stroke-opacity="0.48" stroke-width="1.2"/>
<ellipse cx="73.5" cy="54.5" rx="6.5" ry="3.2" transform="rotate(-24 73.5 54.5)" fill="#ffffff" fill-opacity="0.34"/>
<path d="M60.5 60c0-11 8.7-19.5 19.5-19.5S99.5 49 99.5 60" stroke="url(#spBand)" stroke-width="4.4" stroke-linecap="round"/>
<path d="M61.5 59.5c0-10.3 8.3-18.5 18.5-18.5s18.5 8.2 18.5 18.5" stroke="#ffffff" stroke-opacity="0.34" stroke-width="1.2" stroke-linecap="round"/>
<rect x="55.5" y="56.5" width="8.2" height="16.5" rx="4.1" fill="url(#spCupL)" stroke="#ffffff" stroke-opacity="0.28" stroke-width="1"/>
<rect x="96.3" y="56.5" width="8.2" height="16.5" rx="4.1" fill="url(#spCupR)" stroke="#ffffff" stroke-opacity="0.28" stroke-width="1"/>
<rect x="57.6" y="60.5" width="2" height="8.5" rx="1" fill="${light}" fill-opacity="0.55"/>
<rect x="100.4" y="60.5" width="2" height="8.5" rx="1" fill="${light}" fill-opacity="0.55"/>
"""
}

private fun realBassSvg(color: Color): String {
    val rbColor = String.format(Locale.US, "#%06x", color.toArgb() and 0xFFFFFF)
    return """
<defs><linearGradient id="g_rb_cab" x1="7" y1="3" x2="25" y2="29" gradientUnits="userSpaceOnUse"><stop offset="0%" stop-color="$rbColor" stop-opacity="0.95"/><stop offset="100%" stop-color="$rbColor" stop-opacity="0.42"/></linearGradient></defs>
<rect x="7" y="3.2" width="18" height="25.6" rx="4.2" fill="url(#g_rb_cab)" fill-opacity="0.32" stroke="$rbColor" stroke-opacity="0.82" stroke-width="1.6"/>
<circle cx="16" cy="9.8" r="2.8" fill="$rbColor" stroke="#ffffff" stroke-opacity="0.42" stroke-width="0.7"/>
<circle cx="16" cy="19.8" r="5.6" fill="$rbColor" fill-opacity="0.88" stroke="#ffffff" stroke-opacity="0.42" stroke-width="0.8"/>
<circle cx="16" cy="19.8" r="2.2" fill="#141519"/>
"""
}

private const val MODE_3D_SVG = """
<radialGradient id="g_sp_3d" cx="35%" cy="30%" r="70%">
<stop offset="0%" stop-color="#dbeafe"/>
<stop offset="45%" stop-color="#60a5fa"/>
<stop offset="100%" stop-color="#1d4ed8"/>
</radialGradient>
<ellipse cx="16" cy="18.5" rx="11.5" ry="5.5" stroke="#93c5fd" stroke-opacity="0.32" stroke-width="1.3"/>
<circle cx="16" cy="7.2" r="3.6" fill="url(#g_sp_3d)" stroke="#dbeafe" stroke-opacity="0.6" stroke-width="0.8"/>
<circle cx="6.8" cy="14" r="3.2" fill="url(#g_sp_3d)" fill-opacity="0.82" stroke="#bfdbfe" stroke-opacity="0.45" stroke-width="0.7"/>
<circle cx="25.2" cy="14" r="3.2" fill="url(#g_sp_3d)" fill-opacity="0.82" stroke="#bfdbfe" stroke-opacity="0.45" stroke-width="0.7"/>
<circle cx="16" cy="21" r="3.4" fill="url(#g_sp_3d)" fill-opacity="0.58"/>
"""

private const val MODE_8D_SVG = """
<linearGradient id="g_sp_8d" x1="8" y1="6" x2="24" y2="26" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#ede9fe"/>
<stop offset="50%" stop-color="#a78bfa"/>
<stop offset="100%" stop-color="#5b21b6"/>
</linearGradient>
<path d="M6.2 11.4C9.2 6.8 12.6 5.2 16 5.2s6.8 1.6 9.8 6.2" stroke="url(#g_sp_8d)" stroke-width="2.2" stroke-linecap="round"/>
<path d="M4.8 7.5l1.4 4.2 4.1-1.2" stroke="#ddd6fe" stroke-opacity="0.82" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"/>
<path d="M27.2 7.5l-1.4 4.2-4.1-1.2" stroke="#ddd6fe" stroke-opacity="0.82" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"/>
<circle cx="16" cy="16.4" r="4.3" fill="url(#g_sp_8d)" stroke="#ede9fe" stroke-opacity="0.58" stroke-width="0.9"/>
<path d="M8.4 26.2c.7-4 3.8-6.4 7.6-6.4s6.9 2.4 7.6 6.4a1 1 0 0 1-1 1.2H9.4a1 1 0 0 1-1-1.2z" fill="url(#g_sp_8d)" fill-opacity="0.62" stroke="#ddd6fe" stroke-opacity="0.38" stroke-width="0.8"/>
"""

private const val MODE_CINEMA_SVG = """
<linearGradient id="g_sp_cin" x1="4" y1="6" x2="28" y2="26" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#fef08a"/>
<stop offset="48%" stop-color="#f59e0b"/>
<stop offset="100%" stop-color="#92400e"/>
</linearGradient>
<path d="M4.8 7.5a34 34 0 0 1 22.4 0 1 1 0 0 1 .6.95v6.2a1 1 0 0 1-1.36.93 32 32 0 0 0-20.88 0A1 1 0 0 1 4.2 14.65v-6.2a1 1 0 0 1 .6-.95z" fill="url(#g_sp_cin)" stroke="#fef3c7" stroke-opacity="0.58" stroke-width="0.9"/>
<rect x="5.4" y="18.8" width="5.6" height="5" rx="1.5" fill="url(#g_sp_cin)" fill-opacity="0.78" stroke="#fde68a" stroke-opacity="0.4" stroke-width="0.7"/>
<rect x="13.2" y="18.8" width="5.6" height="5" rx="1.5" fill="url(#g_sp_cin)" fill-opacity="0.78" stroke="#fde68a" stroke-opacity="0.4" stroke-width="0.7"/>
<rect x="21" y="18.8" width="5.6" height="5" rx="1.5" fill="url(#g_sp_cin)" fill-opacity="0.78" stroke="#fde68a" stroke-opacity="0.4" stroke-width="0.7"/>
<rect x="4.5" y="24.8" width="7.4" height="2.2" rx="1.1" fill="url(#g_sp_cin)" fill-opacity="0.45"/>
<rect x="12.3" y="24.8" width="7.4" height="2.2" rx="1.1" fill="url(#g_sp_cin)" fill-opacity="0.45"/>
<rect x="20.1" y="24.8" width="7.4" height="2.2" rx="1.1" fill="url(#g_sp_cin)" fill-opacity="0.45"/>
"""

private const val MODE_ORB_SVG = """
<radialGradient id="g_sp_mode_orb" cx="35%" cy="30%" r="70%">
<stop offset="0%" stop-color="#dbeafe"/>
<stop offset="48%" stop-color="#60a5fa"/>
<stop offset="100%" stop-color="#1d4ed8"/>
</radialGradient>
<circle cx="16" cy="16" r="10.2" stroke="#60a5fa" stroke-opacity="0.72" stroke-width="1.6"/>
<ellipse cx="16" cy="16" rx="10.2" ry="4.1" stroke="#bfdbfe" stroke-opacity="0.78" stroke-width="1.4"/>
<ellipse cx="16" cy="16" rx="4.2" ry="10.2" stroke="#93c5fd" stroke-opacity="0.45" stroke-width="1.2"/>
<circle cx="16" cy="16" r="3.4" fill="url(#g_sp_mode_orb)" stroke="#ffffff" stroke-opacity="0.5" stroke-width="0.7"/>
"""

private const val RB_INFRA_SVG = """
<linearGradient id="g_rb_infra" x1="6" y1="3" x2="26" y2="23" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#fca5a5"/>
<stop offset="52%" stop-color="#ef4444"/>
<stop offset="100%" stop-color="#991b1b"/>
</linearGradient>
<rect x="6.5" y="3.5" width="19" height="19" rx="4.2" fill="url(#g_rb_infra)" fill-opacity="0.28" stroke="url(#g_rb_infra)" stroke-width="1.5"/>
<circle cx="16" cy="13" r="5.6" fill="url(#g_rb_infra)" stroke="#fecaca" stroke-opacity="0.55" stroke-width="0.9"/>
<circle cx="16" cy="13" r="2.2" fill="#141519"/>
<path d="M5 26.2c2.5-2.6 5-2.6 7.5 0s5 2.6 7.5 0 4.8-2.6 7 0" stroke="url(#g_rb_infra)" stroke-width="2.1" stroke-linecap="round"/>
"""

private const val RB_CLEAN_SVG = """
<linearGradient id="g_rb_clean" x1="6" y1="3" x2="26" y2="29" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#bae6fd"/>
<stop offset="52%" stop-color="#38bdf8"/>
<stop offset="100%" stop-color="#0369a1"/>
</linearGradient>
<rect x="7.5" y="3.5" width="17" height="25" rx="4" fill="url(#g_rb_clean)" fill-opacity="0.26" stroke="url(#g_rb_clean)" stroke-width="1.5"/>
<circle cx="16" cy="9.8" r="2.6" fill="url(#g_rb_clean)" stroke="#e0f2fe" stroke-opacity="0.55" stroke-width="0.7"/>
<circle cx="16" cy="19.6" r="5.3" fill="url(#g_rb_clean)" stroke="#e0f2fe" stroke-opacity="0.55" stroke-width="0.8"/>
<circle cx="16" cy="19.6" r="2" fill="#141519"/>
<path d="M3.8 11.2a7.5 7.5 0 0 0 0 9.6M28.2 11.2a7.5 7.5 0 0 1 0 9.6" stroke="url(#g_rb_clean)" stroke-opacity="0.65" stroke-width="1.8" stroke-linecap="round"/>
"""

private const val RB_DEEP_SVG = """
<linearGradient id="g_rb_deep" x1="4" y1="7" x2="28" y2="25" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#e9d5ff"/>
<stop offset="52%" stop-color="#a855f7"/>
<stop offset="100%" stop-color="#6b21a8"/>
</linearGradient>
<rect x="3.5" y="9" width="25" height="14.5" rx="5.2" fill="url(#g_rb_deep)" fill-opacity="0.28" stroke="url(#g_rb_deep)" stroke-width="1.5"/>
<circle cx="10.2" cy="16.2" r="4.3" fill="url(#g_rb_deep)" stroke="#f3e8ff" stroke-opacity="0.5" stroke-width="0.8"/>
<circle cx="21.8" cy="16.2" r="4.3" fill="url(#g_rb_deep)" stroke="#f3e8ff" stroke-opacity="0.5" stroke-width="0.8"/>
<circle cx="10.2" cy="16.2" r="1.6" fill="#141519"/>
<circle cx="21.8" cy="16.2" r="1.6" fill="#141519"/>
<path d="M9.5 5.4a11 11 0 0 1 13 0M8.8 27.2a11.5 11.5 0 0 0 14.4 0" stroke="url(#g_rb_deep)" stroke-opacity="0.58" stroke-width="1.8" stroke-linecap="round"/>
"""

private const val RB_HARD_SVG = """
<linearGradient id="g_rb_hard" x1="4" y1="6" x2="28" y2="26" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#fed7aa"/>
<stop offset="52%" stop-color="#f97316"/>
<stop offset="100%" stop-color="#9a3412"/>
</linearGradient>
<rect x="4" y="7" width="24" height="18" rx="3.8" fill="url(#g_rb_hard)" fill-opacity="0.28" stroke="url(#g_rb_hard)" stroke-width="1.6"/>
<circle cx="10.8" cy="16" r="4.8" fill="url(#g_rb_hard)" stroke="#ffedd5" stroke-opacity="0.52" stroke-width="0.8"/>
<circle cx="21.2" cy="16" r="4.8" fill="url(#g_rb_hard)" stroke="#ffedd5" stroke-opacity="0.52" stroke-width="0.8"/>
<circle cx="10.8" cy="16" r="1.8" fill="#141519"/>
<circle cx="21.2" cy="16" r="1.8" fill="#141519"/>
<path d="M11 3.5l2 2.2M21 3.5l-2 2.2M11 28.5l2-2.2M21 28.5l-2-2.2" stroke="url(#g_rb_hard)" stroke-opacity="0.72" stroke-width="1.8" stroke-linecap="round"/>
"""

private const val SPHERE_SVG = """
<circle cx="12" cy="12" r="8.2" stroke="#60a5fa" stroke-width="1.8"/>
<ellipse cx="12" cy="12" rx="8.2" ry="3.2" stroke="#bfdbfe" stroke-opacity="0.7" stroke-width="1.3"/>
<ellipse cx="12" cy="12" rx="3.4" ry="8.2" stroke="#93c5fd" stroke-opacity="0.48" stroke-width="1.2"/>
<circle cx="12" cy="12" r="2" fill="#e07b39"/>
"""

private const val PRESETS_SVG = """
<rect x="4" y="4" width="6.5" height="6.5" rx="2" fill="#e07b39"/>
<rect x="13.5" y="4" width="6.5" height="6.5" rx="2" fill="#f5aa73" fill-opacity="0.5"/>
<rect x="4" y="13.5" width="6.5" height="6.5" rx="2" fill="#f5aa73" fill-opacity="0.5"/>
<rect x="13.5" y="13.5" width="6.5" height="6.5" rx="2" fill="#e07b39" fill-opacity="0.88"/>
"""

private const val AMOUNT_SVG = """
<circle cx="12" cy="12" r="2.6" fill="#38bdf8"/>
<path d="M7.5 16.5a6.4 6.4 0 0 1 0-9M16.5 7.5a6.4 6.4 0 0 1 0 9" stroke="#7dd3fc" stroke-width="1.8" stroke-linecap="round"/>
<path d="M4.6 19.4a10.4 10.4 0 0 1 0-14.8M19.4 4.6a10.4 10.4 0 0 1 0 14.8" stroke="#38bdf8" stroke-opacity="0.5" stroke-width="1.5" stroke-linecap="round"/>
"""

private const val SHAPE_SVG = """
<path d="M12 3l7.5 4.2v9.6L12 21l-7.5-4.2V7.2L12 3z" stroke="#a78bfa" stroke-width="1.7" stroke-linejoin="round"/>
<path d="M12 12l7.5-4.8M12 12L4.5 7.2M12 12v9" stroke="#ddd6fe" stroke-opacity="0.65" stroke-width="1.4" stroke-linejoin="round"/>
"""

private const val CENTER_SVG = """
<circle cx="12" cy="12" r="7.5" stroke="#34d399" stroke-opacity="0.7" stroke-width="1.6"/>
<path d="M12 3.5v4M12 16.5v4M3.5 12h4M16.5 12h4" stroke="#a7f3d0" stroke-width="1.7" stroke-linecap="round"/>
<circle cx="12" cy="12" r="2.2" fill="#34d399"/>
"""

private const val CHARACTER_SVG = """
<path d="M4 15.5c3-5 5-5 8 0s5 5 8-7" stroke="#f59e0b" stroke-width="2" stroke-linecap="round"/>
<circle cx="12" cy="15.5" r="2" fill="#fde68a"/>
<circle cx="20" cy="8.5" r="2" fill="#f59e0b"/>
"""

private const val EQ_SVG = """
<path d="M6 5v14M12 5v14M18 5v14" stroke="#f9a8d4" stroke-opacity="0.45" stroke-width="1.8" stroke-linecap="round"/>
<rect x="4" y="8" width="4" height="4.5" rx="1.4" fill="#f472b6"/>
<rect x="10" y="12.5" width="4" height="4.5" rx="1.4" fill="#e07b39"/>
<rect x="16" y="6.5" width="4" height="4.5" rx="1.4" fill="#f472b6"/>
"""
