package com.enplayer.ui.equalizer

import com.enplayer.ui.icons.matteGlass
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.enplayer.player.SoundStore
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enplayer.player.CustomPreset
import com.enplayer.player.EQ_FREQS
import com.enplayer.player.EqConfig
import com.enplayer.player.EqStore
import com.enplayer.player.FxConfig
import com.enplayer.player.PlaybackEngine
import com.enplayer.player.ReverbConfig
import com.enplayer.ui.icons.HtmlSvgIcon
import com.enplayer.ui.icons.catRowGlass
import com.enplayer.ui.theme.EnFont
import com.enplayer.ui.theme.LocalEnPalette
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlin.math.sin

/* ================= Раздел «Эквалайзер» из ENplayer.html ================= */

/* ---------- Пресеты ---------- */

private class Preset(val key: String, val name: String, val vals: List<Float>)

/** HTML makePresetCurve(): 8 опорных точек на 32 полосы. */
private fun curve(vararg points: Int): List<Float> = List(32) { i ->
    val t = i / 31.0 * (points.size - 1)
    val lo = floor(t).toInt()
    val hi = minOf(points.size - 1, lo + if (t > lo) 1 else 0)
    val frac = t - lo
    (floor((points[lo] * (1 - frac) + points[hi] * frac) * 10 + 0.5) / 10).toFloat()
}

private val Presets = listOf(
    Preset("flat", "Обычный", List(32) { 0f }),
    Preset("rock", "Рок", curve(5, 4, 2, -1, 0, 2, 4, 5)),
    Preset("hardrock", "Хард-рок", curve(6, 5, 3, -1, 1, 3, 5, 6)),
    Preset("metal", "Метал", curve(7, 5, 1, -2, -1, 3, 5, 6)),
    Preset("punk", "Панк", curve(4, 4, 2, 0, 2, 4, 4, 3)),
    Preset("grunge", "Гранж", curve(4, 3, 2, -1, 1, 3, 2, 1)),
    Preset("alternative", "Альтернатива", curve(4, 3, 1, -1, 1, 3, 4, 3)),
    Preset("indie", "Инди", curve(2, 2, 1, 0, 2, 3, 3, 2)),
    Preset("bass", "Бас", curve(8, 7, 5, 2, 0, -1, 0, 0)),
    Preset("deepbass", "Глубокий бас", curve(9, 8, 6, 2, -1, -1, 0, 1)),
    Preset("bass_treble", "Бас и высокие", curve(7, 6, 2, -2, -2, 2, 6, 7)),
    Preset("vocal", "Вокал", curve(-3, -2, -1, 2, 5, 4, 2, 1)),
    Preset("podcast", "Подкаст", curve(-4, -3, -1, 3, 5, 4, 1, -1)),
    Preset("electronic", "Электроника", curve(6, 5, 2, 0, 1, 3, 5, 6)),
    Preset("dance", "Танцевальная", curve(6, 5, 3, 0, 1, 3, 5, 4)),
    Preset("edm", "EDM", curve(7, 6, 3, -1, 0, 3, 6, 6)),
    Preset("house", "Хаус", curve(6, 5, 2, -1, 1, 2, 4, 5)),
    Preset("techno", "Техно", curve(7, 6, 3, 0, -1, 2, 5, 6)),
    Preset("dnb", "Drum & Bass", curve(8, 6, 2, -1, 0, 3, 5, 5)),
    Preset("hiphop", "Хип-хоп", curve(7, 6, 4, 1, 0, 1, 3, 4)),
    Preset("rap", "Рэп", curve(6, 5, 3, 1, 2, 2, 3, 3)),
    Preset("rnb", "R&B / Соул", curve(5, 4, 3, 0, 1, 2, 3, 4)),
    Preset("jazz", "Джаз", curve(3, 3, 1, -1, 1, 2, 3, 4)),
    Preset("blues", "Блюз", curve(3, 2, 1, 1, 2, 2, 3, 2)),
    Preset("classic", "Классика", curve(4, 3, 1, 0, 0, 2, 3, 5)),
    Preset("acoustic", "Акустика", curve(3, 2, 1, 1, 2, 3, 4, 3)),
    Preset("pop", "Поп", curve(2, 3, 1, -1, 1, 3, 4, 2)),
    Preset("latin", "Латино", curve(4, 3, 1, 0, 1, 3, 4, 4)),
    Preset("reggae", "Регги", curve(5, 5, 2, -2, 0, 2, 3, 2)),
    Preset("live", "Живой звук", curve(3, 2, 0, 1, 2, 3, 4, 3)),
    Preset("night", "Ночной режим", curve(2, 1, 0, 1, 1, -1, -2, -3)),
    Preset("soft", "Мягкий", curve(2, 1, 0, 0, 0, -1, -1, -2)),
)

private class RvPreset(val key: String, val name: String, val value: ReverbConfig)

private fun rv(key: String, name: String, size: Int, decay: Int, damp: Int, filter: Int, delay: Int, dl: Int, level: Int) =
    RvPreset(key, name, ReverbConfig(true, key, size, decay, damp, filter, delay, dl, level))

private val RvPresets = listOf(
    rv("room", "Комната", 30, 28, 45, 50, 15, 20, 32),
    rv("hall", "Зал", 72, 68, 35, 45, 40, 42, 55),
    rv("studio", "Студия", 22, 18, 65, 60, 10, 12, 24),
    rv("cath", "Собор", 92, 88, 24, 35, 62, 58, 68),
    rv("arena", "Арена", 84, 76, 30, 40, 55, 50, 60),
)

/** Какой лист открыт: "presets", "reverb" или null. */
object EqUi {
    var sheet by mutableStateOf<String?>(null)
}

/** Изменить настройки. speed = false — темп применится позже (пока крутят ручку). */
private fun edit(speed: Boolean = true, change: (EqConfig) -> EqConfig) {
    EqStore.update(change(EqStore.cfg))
    if (speed) PlaybackEngine.applySpeed()
}

private fun editFx(speed: Boolean = true, change: (FxConfig) -> FxConfig) = edit(speed) { it.copy(fx = change(it.fx)) }

private fun editReverb(change: (ReverbConfig) -> ReverbConfig) = edit { it.copy(reverb = change(it.reverb)) }

/* ---------- Цвета и общие элементы ---------- */

private val Gray300 = Color(0xFFD1D5DB)
private val Gray400 = Color(0xFF9CA3AF)
private val Gray500 = Color(0xFF6B7280)

private fun white(a: Float) = Color.White.copy(alpha = a)
private fun black(a: Float) = Color.Black.copy(alpha = a)

@Composable
private fun Label(
    text: String,
    size: TextUnit,
    color: Color = Color.White,
    weight: FontWeight = FontWeight.Medium,
    modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Start,
) {
    BasicText(
        text, modifier, maxLines = 2, overflow = TextOverflow.Ellipsis,
        style = TextStyle(fontFamily = EnFont, fontSize = size, color = color, fontWeight = weight, textAlign = align),
    )
}

/** Значения CSS одной карточки эквалайзера. */
private class CardLook(
    val topAlpha: Float,
    val middle: Float,
    val endAlpha: Float,
    val baseAlpha: Float,
    val shadowY: Float,
    val shadowBlur: Float,
    val shadowAlpha: Float,
    val insetBottomAlpha: Float,
)

/** .matte-card */
private val MatteCard = CardLook(0.052f, 0.42f, 0.76f, 0.8f, 8f, 20f, 0.32f, 0.34f)

/** .eq-panel */
private val EqPanel = CardLook(0.05f, 0.38f, 0.74f, 0.8f, 8f, 22f, 0.36f, 0.35f)

/** .knob-card */
private val KnobCard = CardLook(0.05f, 0.42f, 0.74f, 0.8f, 8f, 22f, 0.36f, 0.35f)

/** Переключатель вкладок (inline-стиль subSwitcher). */
private val SubTabs = CardLook(0.055f, 0.42f, 0.78f, 0.78f, 6f, 18f, 0.32f, 0f)

/** Матовое стекло: .matte-card, .eq-panel, .knob-card и переключатель вкладок. */
private fun Modifier.glass(
    radius: Dp,
    look: CardLook = MatteCard,
    top: Color = white(0.14f),
    side: Color = white(0.085f),
): Modifier = matteGlass(
    radius = radius,
    topAlpha = look.topAlpha, middle = look.middle, endAlpha = look.endAlpha, baseAlpha = look.baseAlpha,
    shadowY = look.shadowY, shadowBlur = look.shadowBlur, shadowAlpha = look.shadowAlpha,
    insetBottomAlpha = look.insetBottomAlpha,
    borderTop = top, border = side,
).clip(RoundedCornerShape(radius))

private val PillFill = listOf(Color(0xF2222226), Color(0xD1141418))

/** Кнопка «Сбросить» / «Сброс». */
@Composable
private fun Pill(text: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Box(
        Modifier
            .graphicsLayer { val s = if (pressed) 0.95f else 1f; scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(50))
            .background(Brush.verticalGradient(PillFill))
            .border(1.dp, Brush.verticalGradient(listOf(white(0.16f), white(0.1f))), RoundedCornerShape(50))
            .clickable(source, null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) { Label(text, 12.sp, Gray300) }
}

/** .limiter-glass-btn */
@Composable
private fun GlassButton(
    text: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 12.sp,
    horizontal: Dp = 12.dp,
    vertical: Dp = 9.dp,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val shape = RoundedCornerShape(50)
    val fill = if (active) {
        listOf(Color(0x57EB8E4A), Color(0x2EE07B39), Color(0x47803A12))
    } else {
        listOf(Color(0xFF303136), Color(0xEB1C1E24), Color(0xF50F1014))
    }
    Box(
        modifier
            .graphicsLayer { val s = if (pressed) 0.95f else 1f; scaleX = s; scaleY = s }
            .clip(shape)
            .background(Brush.verticalGradient(fill))
            .border(
                1.dp,
                Brush.verticalGradient(
                    if (active) listOf(Color(0x9EFFC896), Color(0x85E07B39)) else listOf(white(0.22f), white(0.12f))
                ),
                shape,
            )
            .clickable(source, null, role = Role.Button, onClick = onClick)
            .padding(horizontal = horizontal, vertical = vertical),
        contentAlignment = Alignment.Center,
    ) {
        Label(text, fontSize, if (active) Color(0xFFF5AA73) else Color(0xB8D6D8DF), FontWeight.SemiBold)
    }
}

@Composable
private fun Header(title: String, actions: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            title, Modifier.weight(1f),
            style = TextStyle(
                fontFamily = EnFont, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                color = Color.White, letterSpacing = (-0.6).sp,
            ),
        )
        actions()
    }
}

/** .cat-row «Пресеты». */
@Composable
private fun PresetRow(current: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .catRowGlass(pressed)
            .clickable(source, null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label("Пресеты", 14.sp, modifier = Modifier.weight(1f))
        Label(current, 12.sp, LocalEnPalette.current.accent, FontWeight.SemiBold)
        Label("›", 16.sp, Gray400, modifier = Modifier.padding(start = 6.dp))
    }
}

/* ---------- Переключатель трёх вкладок ---------- */

private const val ICON_EQ = """
<path d="M6 4v16M12 4v16M18 4v16" stroke="currentColor" stroke-opacity="0.45" stroke-width="2" stroke-linecap="round"/>
<rect x="4" y="8" width="4" height="5" rx="1.5" fill="currentColor"/>
<rect x="10" y="12" width="4" height="5" rx="1.5" fill="currentColor"/>
<rect x="16" y="6" width="4" height="5" rx="1.5" fill="currentColor"/>
"""

private const val ICON_FX = """
<circle cx="12" cy="12" r="8.5" fill="currentColor" fill-opacity="0.18" stroke="currentColor" stroke-width="1.9"/>
<path d="M12 12l4.2-4.2" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"/>
<circle cx="12" cy="12" r="1.8" fill="currentColor"/>
"""

private const val ICON_REVERB = """
<circle cx="12" cy="12" r="2.8" fill="currentColor"/>
<path d="M8.1 8.1a5.5 5.5 0 0 0 0 7.8M15.9 8.1a5.5 5.5 0 0 1 0 7.8" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>
<path d="M5.2 5.2a9.6 9.6 0 0 0 0 13.6M18.8 5.2a9.6 9.6 0 0 1 0 13.6" stroke="currentColor" stroke-opacity="0.45" stroke-width="1.8" stroke-linecap="round"/>
"""

@Composable
private fun SubSwitcher(selected: String) {
    val accent = LocalEnPalette.current.accent
    Row(
        Modifier.fillMaxWidth().glass(16.dp, SubTabs).padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(
            Triple("eq", "Эквалайзер", ICON_EQ),
            Triple("fx", "Баланс, Сцена и Темп", ICON_FX),
            Triple("reverb", "Реверб", ICON_REVERB),
        ).forEach { (key, title, icon) ->
            val active = key == selected
            Box(
                Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (active) accent.copy(alpha = 0.22f) else Color.Transparent)
                    .semantics { contentDescription = title }
                    .clickable(role = Role.Tab) { edit { it.copy(subTab = key) } },
                contentAlignment = Alignment.Center,
            ) {
                HtmlSvgIcon(icon, size = 22.dp, box = 24f, color = if (active) accent else white(0.58f))
            }
        }
    }
}

/* ---------- Блокировка при «Без экв./тона» ---------- */

/** Состояние переключателя «Без экв./тона» для активного выхода. */
@Composable
internal fun rememberNoEq(): Boolean {
    val context = LocalContext.current
    remember { SoundStore.init(context); 0 }
    var locked by remember { mutableStateOf(SoundStore.noEq) }
    // Значение меняется в настройках и при смене выхода.
    LaunchedEffect(Unit) {
        while (true) {
            locked = SoundStore.noEq
            delay(300)
        }
    }
    return locked
}

/**
 * Затемняет содержимое и не пропускает к нему нажатия и жесты.
 * Прокрутка экрана продолжает работать.
 */
@Composable
internal fun NoEqLock(locked: Boolean, gap: Dp, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
        if (locked) {
            BasicText(
                "Отключено: в разделе «Настройки → Звук» включено «Без экв./тона»",
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFF59E0B).copy(alpha = 0.10f))
                    .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.38f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                style = TextStyle(
                    fontFamily = EnFont, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                    color = Color(0xFFFDE68A),
                ),
            )
        }
        Box(Modifier.fillMaxWidth()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(if (locked) Modifier.alpha(0.35f).clearAndSetSemantics { } else Modifier),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) { content() }
            if (locked) {
                Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { } })
            }
        }
    }
}

/* ---------- Экран ---------- */

@Composable
fun EqualizerScreen(onToast: (String) -> Unit) {
    val context = LocalContext.current
    remember { EqStore.load(context) }
    val cfg = EqStore.cfg
    val tab = cfg.subTab
    val locked = rememberNoEq()
    // key по вкладке: прокрутка каждой вкладки начинается сверху.
    val scroll = androidx.compose.runtime.key(tab) { rememberScrollState() }
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = if (tab == "eq") 16.dp else 24.dp),
        verticalArrangement = Arrangement.spacedBy(if (tab == "eq") 16.dp else if (tab == "fx") 12.dp else 14.dp),
    ) {
        SubSwitcher(tab)
        NoEqLock(locked, if (tab == "eq") 16.dp else if (tab == "fx") 12.dp else 14.dp) {
            when (tab) {
                "fx" -> FxTab(cfg.fx, onToast)
                "reverb" -> ReverbTab(cfg.reverb, onToast)
                else -> EqTab(cfg, onToast)
            }
        }
    }
}

/* ---------- Вкладка 1: эквалайзер ---------- */

private fun presetName(cfg: EqConfig): String =
    Presets.find { it.key == cfg.preset }?.name ?: cfg.custom.find { it.id == cfg.preset }?.name ?: "Свой"

/** HTML formatEqFaderValue (Math.round, формат «дБ»). */
private fun dbText(v: Float): String = (if (v > 0) "+" else "") + floor(v + 0.5f).toInt()

private fun freqLabel(f: Float): String {
    fun trim(x: Double) = BigDecimal(x).setScale(1, RoundingMode.HALF_UP).toPlainString().removeSuffix(".0")
    return if (f >= 1000) trim(f / 1000.0) + "k" else trim(f.toDouble())
}

@Composable
private fun EqTab(cfg: EqConfig, onToast: (String) -> Unit) {
    val accent = LocalEnPalette.current.accent
    Header("Эквалайзер") {
        Pill("Сбросить") {
            edit { it.copy(preamp = 0f, gains = List(32) { 0f }, bass = 0, treble = 0, preset = "flat") }
            onToast("Эквалайзер сброшен")
        }
    }
    PresetRow(presetName(cfg)) { EqUi.sheet = "presets" }

    Row(
        Modifier.fillMaxWidth().glass(26.dp, EqPanel).padding(start = 10.dp, top = 14.dp, end = 10.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.width(49.dp).height(238.dp)) {
            Box(Modifier.width(40.dp), contentAlignment = Alignment.TopCenter) {
                val color = if (cfg.preamp > 0.05f) Color(0xFFEF4444) else if (cfg.preamp < -0.05f) Color(0xFF22C55E) else Gray400
                Fader("Преамп", cfg.preamp, color) { v -> edit { it.copy(preamp = v) } }
            }
            Box(Modifier.padding(start = 8.dp).width(1.dp).height(232.dp).background(white(0.08f)))
        }
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (i in 0 until 32) {
                Box(Modifier.width(38.dp), contentAlignment = Alignment.TopCenter) {
                    Fader(freqLabel(EQ_FREQS[i]), cfg.gains[i], accent) { v ->
                        edit { c -> c.copy(gains = c.gains.toMutableList().also { it[i] = v }, preset = "custom") }
                    }
                }
            }
        }
    }

    Row(
        Modifier.fillMaxWidth().glass(26.dp, KnobCard).padding(horizontal = 8.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToneKnob("Бас", cfg.bass, accent, Modifier.weight(1f)) { v -> edit { it.copy(bass = v) } }
        GlassButton("Лимитер", cfg.fx.limiter) {
            val on = !EqStore.cfg.fx.limiter
            editFx { it.copy(limiter = on) }
            onToast(if (on) "Лимитер включён" else "Лимитер выключен")
        }
        ToneKnob("Высокие", cfg.treble, Color(0xFF4DA8DB), Modifier.weight(1f)) { v -> edit { it.copy(treble = v) } }
    }
}

/**
 * HTML .fader: тянется только за бегунок, нажатие по дорожке ничего не делает.
 * Вся высота дорожки 186 = 24 дБ.
 */
@Composable
private fun Fader(label: String, value: Float, color: Color, onChange: (Float) -> Unit) {
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    var dragging by remember { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.height(11.dp)) { Label(dbText(value), 9.sp, color, FontWeight.SemiBold) }
        Canvas(
            Modifier
                .padding(top = 8.dp)
                .size(width = 32.dp, height = 186.dp)
                .semantics { contentDescription = "$label ${dbText(value)} дБ" }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val thumbY = size.height * (1 - (current + 12) / 24)
                        if (abs(down.position.y - thumbY) > 14.dp.toPx()) return@awaitEachGesture
                        down.consume()
                        dragging = true
                        val start = current
                        var sent = current
                        while (true) {
                            val event = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!event.pressed) break
                            if (event.positionChange() != Offset.Zero) {
                                val db = (down.position.y - event.position.y) / size.height * 24
                                val next = floor(start + db + 0.5f).coerceIn(-12f, 12f)
                                if (next != sent) {
                                    sent = next
                                    change(next)
                                }
                                event.consume()
                            }
                        }
                        dragging = false
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            val rail = 5.dp.toPx()
            val x = (w - rail) / 2
            val round = CornerRadius(rail / 2)
            drawRoundRect(
                Brush.horizontalGradient(listOf(black(0.45f), white(0.08f), black(0.45f)), x, x + rail),
                Offset(x, 0f), Size(rail, h), round,
            )
            drawRect(white(0.16f), Offset(x - 6.dp.toPx(), h / 2), Size(rail + 12.dp.toPx(), 1.dp.toPx()))
            val y = h * (1 - (value + 12) / 24)
            drawRoundRect(color, Offset(x, minOf(y, h / 2)), Size(rail, abs(y - h / 2)), round, alpha = 0.92f)

            val scale = if (dragging) 1.12f else 1f
            val tw = 24.dp.toPx() * scale
            val th = 12.dp.toPx() * scale
            val left = (w - tw) / 2
            val top = y - th / 2
            val cap = CornerRadius(th / 2)
            drawRoundRect(black(0.45f), Offset(left, top + 2.dp.toPx()), Size(tw, th), cap)
            drawRoundRect(
                Brush.verticalGradient(listOf(Color(0xFF3F424D), Color(0xFF22242B), Color(0xFF14151A)), top, top + th),
                Offset(left, top), Size(tw, th), cap,
            )
            drawRoundRect(
                if (dragging) SolidColor(color) else Brush.verticalGradient(listOf(white(0.36f), white(0.22f)), top, top + th),
                Offset(left, top), Size(tw, th), cap, style = Stroke(1.dp.toPx()),
            )
            drawRoundRect(
                color, Offset(left + 6.dp.toPx() * scale, y - 1.dp.toPx()),
                Size(tw - 12.dp.toPx() * scale, 2.dp.toPx()), CornerRadius(1.dp.toPx()),
            )
        }
        Box(Modifier.padding(top = 8.dp).height(13.dp)) { Label(label, 9.sp, Gray400, FontWeight.Normal) }
    }
}

/* ---------- Круглые ручки ---------- */

/** Дуга 270° с крышкой и точкой-указателем. Размеры даны в единицах viewBox. */
private fun DrawScope.knob(
    box: Float,
    radius: Float,
    stroke: Float,
    cap: Float,
    dot: Float,
    dotR: Float,
    angle: Float,
    arcStart: Float,
    arcSweep: Float,
    color: Color,
) {
    val k = size.width / box
    val c = center
    val r = radius * k
    val topLeft = Offset(c.x - r, c.y - r)
    val arcSize = Size(r * 2, r * 2)
    val line = Stroke(stroke * k, cap = StrokeCap.Round)
    drawArc(white(0.09f), 135f, 270f, false, topLeft, arcSize, style = line)
    if (arcSweep > 0f) drawArc(color, arcStart, arcSweep, false, topLeft, arcSize, style = line)
    drawCircle(
        Brush.radialGradient(
            0f to Color(0xFF363842), 0.56f to Color(0xFF1D1F26), 1f to Color(0xFF101116),
            center = Offset(c.x - cap * k * 0.28f, c.y - cap * k * 0.44f), radius = cap * k * 1.48f,
        ),
        cap * k,
    )
    drawCircle(white(0.14f), cap * k, style = Stroke(1.3f * k))
    drawCircle(white(0.05f), (cap - 2.4f) * k, style = Stroke(0.8f * k))
    rotate(angle) { drawCircle(color, dotR * k, Offset(c.x, c.y - dot * k)) }
}

/**
 * Ручка крутится по кругу: палец идёт вокруг центра, значение следует за ним.
 * onTurn получает поворот в градусах (по часовой стрелке — плюс). Нажатие не сдвигает значение.
 */
private fun Modifier.knobTurn(
    onStart: () -> Unit,
    onTurn: (degrees: Float) -> Unit,
    onEnd: () -> Unit = {},
    onDoubleTap: (() -> Unit)? = null,
) = pointerInput(Unit) {
    var lastTap = 0L
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        val middle = Offset(size.width / 2f, size.height / 2f)
        // У самого центра угол скачет, там поворот не считается.
        val dead = 8.dp.toPx()
        fun angle(p: Offset): Float? {
            val v = p - middle
            return if (v.getDistance() < dead) null else atan2(v.y, v.x) * (180f / PI.toFloat())
        }
        var last = angle(down.position)
        var moved = false
        onStart()
        while (true) {
            val event = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            if (!event.pressed) {
                if (!moved && onDoubleTap != null) {
                    if (event.uptimeMillis - lastTap < 300) {
                        onDoubleTap()
                        lastTap = 0L
                    } else {
                        lastTap = event.uptimeMillis
                    }
                }
                break
            }
            if (!moved && (event.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
            val now = angle(event.position)
            val before = last
            if (moved && now != null && before != null) {
                var turn = now - before
                if (turn > 180f) turn -= 360f
                if (turn < -180f) turn += 360f
                onTurn(turn)
            }
            if (moved || now == null) last = now
            event.consume()
        }
        onEnd()
    }
}

/** Ручки «Бас» и «Высокие»: поворот на 270° = 100%. */
@Composable
private fun ToneKnob(title: String, pct: Int, color: Color, modifier: Modifier, onChange: (Int) -> Unit) {
    val current by rememberUpdatedState(pct)
    val change by rememberUpdatedState(onChange)
    val position = remember { floatArrayOf(0f) }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier
                .size(84.dp)
                .semantics { contentDescription = "$title $pct%" }
                .knobTurn(
                    onStart = { position[0] = current.toFloat() },
                    onTurn = { degrees ->
                        position[0] = (position[0] + degrees / 270f * 100).coerceIn(0f, 100f)
                        val next = floor(position[0] + 0.5f).toInt()
                        if (next != current) change(next)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val sweep = pct / 100f * 270
                knob(94f, 36f, 5.5f, 26.5f, 17.5f, 3.2f, -135 + sweep, 135f, sweep, color)
            }
            Label("$pct%", 13.sp, weight = FontWeight.Bold)
        }
        Label(title, 12.sp, Gray300)
    }
}

/* ---------- Вкладка 2: баланс, сцена, темп, громкость, моно ---------- */

private fun balanceText(v: Float): String =
    if (abs(v) < 0.01f) "Центр" else (if (v < 0) "L " else "R ") + "%.2f".format(java.util.Locale.US, abs(v)).replace('.', ',')

private fun tempoText(v: Float): String = "%.2f".format(java.util.Locale.US, v).replace('.', ',') + "x"

@Composable
private fun FxKnobCard(
    title: String,
    text: String,
    value: Float,
    min: Float,
    max: Float,
    step: Float,
    reset: Float,
    modifier: Modifier,
    bipolar: Boolean = false,
    resettable: Boolean = true,
    header: (@Composable () -> Unit)? = null,
    onChange: (Float) -> Unit,
    onEnd: () -> Unit = {},
) {
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val end by rememberUpdatedState(onEnd)
    val position = remember { floatArrayOf(0f) }
    val accent = LocalEnPalette.current.accent
    Column(
        modifier.glass(20.dp).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.height(22.dp), contentAlignment = Alignment.Center) {
            if (header != null) header() else Label(title, 13.sp, weight = FontWeight.SemiBold)
        }
        Box(
            Modifier
                .size(88.dp)
                .semantics { contentDescription = "$title $text" }
                .knobTurn(
                    onStart = { position[0] = current },
                    onTurn = { degrees ->
                        position[0] = (position[0] + degrees / 270f * (max - min)).coerceIn(min, max)
                        val next = (floor(position[0] / step + 0.5f) * step).coerceIn(min, max)
                        if (abs(next - current) > step / 2) change(next)
                    },
                    onEnd = { end() },
                    // Двойное нажатие — вернуть значение по умолчанию.
                    onDoubleTap = if (resettable) {
                        {
                            change(reset)
                            end()
                        }
                    } else {
                        null
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val norm = ((value - min) / (max - min)).coerceIn(0f, 1f)
                val sweep = if (bipolar) abs(norm - 0.5f) * 270 else norm * 270
                val from = if (!bipolar) 135f else if (norm >= 0.5f) -90f else -90f - abs(norm - 0.5f) * 270
                knob(88f, 34f, 5.5f, 24.5f, 16f, 3.2f, -135 + norm * 270, from, if (sweep < 1f) 0f else sweep, accent)
            }
            Label(text, 11.sp, weight = FontWeight.Bold)
        }
    }
}

/** «Громкость» — это громкость медиа телефона: та же, что в системной панели. */
@Composable
private fun VolumeCard(modifier: Modifier) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val max = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var level by remember { mutableStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC)) }
    // Кнопки телефона и системная панель тоже двигают ручку.
    LaunchedEffect(Unit) {
        while (true) {
            level = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            delay(150)
        }
    }
    val percent = (level * 100f / max).roundToInt()
    FxKnobCard(
        "Громкость", "$percent%", percent.toFloat(), 0f, 100f, 1f, 0f, modifier,
        // Двойное нажатие здесь ничего не меняет, чтобы звук не скакнул.
        resettable = false,
        onChange = { v ->
            val next = (v / 100f * max).roundToInt()
            if (next != level) {
                // Система может отказать (например, в режиме «Не беспокоить»).
                runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0) }
                level = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            }
        },
    )
}

@Composable
private fun FxTab(fx: FxConfig, onToast: (String) -> Unit) {
    val accent = LocalEnPalette.current.accent
    Header("Баланс и Темп") {
        Pill("Сброс") {
            editFx { FxConfig(limiter = it.limiter) }
            onToast("Баланс, Сцена и Темп сброшены")
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FxKnobCard(
                "Баланс", balanceText(fx.balance), fx.balance, -1f, 1f, 0.05f, 0f, Modifier.weight(1f), bipolar = true,
                onChange = { v -> editFx { it.copy(balance = v) } },
            )
            FxKnobCard(
                "Сцена", "${fx.stereoX.toInt()}%", fx.stereoX, 0f, 100f, 1f, 0f, Modifier.weight(1f),
                onChange = { v -> editFx { it.copy(stereoX = v) } },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FxKnobCard(
                "Темп", tempoText(fx.tempo), fx.tempo, 0.5f, 2f, 0.05f, 1f, Modifier.weight(1f),
                header = {
                    GlassButton("Темп", fx.tempoEnabled, fontSize = 11.5.sp, horizontal = 10.dp, vertical = 2.dp) {
                        editFx { it.copy(tempoEnabled = !it.tempoEnabled) }
                    }
                },
                // Скорость меняется после отпускания: так звук не заикается.
                onChange = { v -> editFx(speed = false) { it.copy(tempo = v, tempoEnabled = true) } },
                onEnd = { PlaybackEngine.applySpeed() },
            )
            VolumeCard(Modifier.weight(1f))
        }
    }

    Row(
        Modifier.fillMaxWidth().glass(20.dp).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Label("Моно", 15.sp, weight = FontWeight.SemiBold)
            Label("Объединить левый и правый каналы", 12.sp, Gray400, FontWeight.Normal)
        }
        val x by animateFloatAsState(if (fx.mono) 22f else 2f, tween(150), label = "mono")
        Box(
            Modifier
                .size(width = 48.dp, height = 28.dp)
                .clip(RoundedCornerShape(50))
                .background(
                    Brush.verticalGradient(
                        if (fx.mono) listOf(accent.copy(alpha = 0.34f), Color(0x6B803A12)) else listOf(black(0.52f), white(0.06f))
                    )
                )
                .border(1.dp, if (fx.mono) accent.copy(alpha = 0.54f) else white(0.12f), RoundedCornerShape(50))
                .semantics { contentDescription = "Моно" }
                .clickable(role = Role.Switch) { editFx { it.copy(mono = !it.mono) } }
                .padding(2.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .graphicsLayer { translationX = (x - 2f).dp.toPx() }
                    .size(20.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.verticalGradient(
                            if (fx.mono) listOf(Color(0xFFE8D9CC), Color(0xFF9F8A78)) else listOf(Color(0xFF4C4F5C), Color(0xFF23252D))
                        )
                    )
                    .border(1.dp, white(0.24f), RoundedCornerShape(50))
            )
        }
    }
}

/* ---------- Вкладка 3: реверб ---------- */

@Composable
private fun RvKnob(title: String, value: Int, size: Dp, enabled: Boolean, onChange: (Int) -> Unit) {
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val position = remember { floatArrayOf(0f) }
    val color = if (enabled) LocalEnPalette.current.accent else Gray500
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .size(size)
                .semantics { contentDescription = "$title $value%" }
                // Реверб выключен: ручка не реагирует, страница листается как обычно.
                .then(
                    if (enabled) Modifier
                        .knobTurn(
                            onStart = { position[0] = current.toFloat() },
                            onTurn = { degrees ->
                                position[0] = (position[0] + degrees / 270f * 100).coerceIn(0f, 100f)
                                val next = floor(position[0] + 0.5f).toInt()
                                if (next != current) change(next)
                            },
                        )
                    else Modifier
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val box = size.value
                val sweep = value / 100f * 270
                knob(
                    box, box * 0.39f, 5f, box * 0.285f, box * 0.285f * 0.65f, 2.7f,
                    -135 + sweep, 135f, sweep, color,
                )
            }
            Label("$value%", if (size >= 90.dp) 13.5.sp else 11.5.sp, weight = FontWeight.Bold)
        }
        Label(title, 12.5.sp, Gray300, align = TextAlign.Center)
    }
}

@Composable
private fun ReverbTab(rv: ReverbConfig, onToast: (String) -> Unit) {
    Header("Реверб") {
        GlassButton(if (rv.enabled) "Вкл." else "Выкл.", rv.enabled, horizontal = 14.dp, vertical = 6.dp) {
            editReverb { it.copy(enabled = !it.enabled) }
        }
        Pill("Сброс") {
            editReverb { ReverbConfig() }
            onToast("Реверб сброшен")
        }
    }
    PresetRow(RvPresets.find { it.key == rv.preset }?.name ?: "Свой") { EqUi.sheet = "reverb" }

    Column(Modifier.alpha(if (rv.enabled) 1f else 0.52f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .glass(22.dp, top = Color(0x5CFFC391), side = Color(0x47E07B39))
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            RvKnob("Уровень (Mix)", rv.level, 96.dp, rv.enabled) { v -> editReverb { it.copy(level = v) } }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val items: List<Triple<String, Int, (ReverbConfig, Int) -> ReverbConfig>> = listOf(
                Triple("Размер", rv.size) { c, v -> c.copy(size = v) },
                Triple("Затухание", rv.decay) { c, v -> c.copy(decay = v) },
                Triple("Демпф.", rv.damp) { c, v -> c.copy(damp = v) },
                Triple("Фильтр", rv.filter) { c, v -> c.copy(filter = v) },
                Triple("Задержка", rv.delay) { c, v -> c.copy(delay = v) },
                Triple("Ур. задерж.", rv.delayLevel) { c, v -> c.copy(delayLevel = v) },
            )
            items.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { (title, value, set) ->
                        Box(Modifier.weight(1f).glass(20.dp).padding(horizontal = 8.dp, vertical = 14.dp)) {
                            RvKnob(title, value, 78.dp, rv.enabled) { v -> editReverb { set(it, v) } }
                        }
                    }
                }
            }
        }
    }
}

/* ---------- Нижние листы ---------- */

private val SheetEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

@Composable
fun EqSheets(onToast: (String) -> Unit) {
    // Открытый лист пресетов закрывается, если эквалайзер заблокирован.
    val locked = rememberNoEq()
    LaunchedEffect(locked, EqUi.sheet) {
        if (locked) EqUi.sheet = null
    }
    val open = EqUi.sheet
    // Содержимое остаётся на время анимации закрытия.
    val last = remember { arrayOf("presets") }
    if (open != null) last[0] = open
    val slide by animateFloatAsState(if (open != null) 1f else 0f, tween(280, easing = SheetEase), label = "eqSheet")
    if (open == null && slide == 0f) return
    var saveForm by remember { mutableStateOf(false) }
    val close = {
        saveForm = false
        EqUi.sheet = null
    }
    BackHandler(enabled = open != null, onBack = close)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .alpha(slide.coerceIn(0f, 1f))
                .background(black(0.6f))
                .pointerInput(Unit) { detectTapGestures { close() } }
        )
        val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = maxHeight * 0.82f)
                .graphicsLayer { translationY = (1f - slide) * size.height * 1.04f }
                .clip(shape)
                .background(Color(0xFF141416))
                .border(1.dp, Brush.verticalGradient(0f to white(0.16f), 0.1f to Color.Transparent), shape)
                .pointerInput(Unit) { detectTapGestures { } }
                .navigationBarsPadding()
                .imePadding()
        ) {
            val presets = last[0] == "presets"
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(width = 40.dp, height = 4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(white(0.25f))
                )
                Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label(
                        if (presets) "Пресеты" else "Пресеты реверба", 16.sp,
                        weight = FontWeight.Bold, modifier = Modifier.weight(1f),
                    )
                    if (presets) {
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(50))
                                .background(white(0.1f))
                                .semantics { contentDescription = "Сохранить свой пресет" }
                                .clickable(role = Role.Button) { saveForm = !saveForm },
                            contentAlignment = Alignment.Center,
                        ) {
                            HtmlSvgIcon(
                                """<path d="M12 5v14M5 12h14" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/>""",
                                size = 20.dp, box = 24f,
                            )
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(white(0.05f)))
            // Форма стоит над списком, а не внутри: список остаётся там, где был.
            if (presets && saveForm) {
                Box(Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp)) {
                    SaveForm({ saveForm = false }, onToast)
                }
            }
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp).padding(bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(if (presets) 6.dp else 8.dp),
            ) {
                if (presets) {
                    PresetList(onToast)
                } else {
                    ReverbList(close, onToast)
                }
            }
        }
    }
}

@Composable
private fun PresetRowItem(active: Boolean, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val accent = LocalEnPalette.current.accent
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    if (active) listOf(accent.copy(alpha = 0.18f), Color(0xC7101013))
                    else listOf(white(0.05f), Color(0xBD101013))
                )
            )
            .border(
                1.dp,
                Brush.verticalGradient(
                    if (active) listOf(Color(0x85FFC391), accent.copy(alpha = 0.48f)) else listOf(white(0.14f), white(0.085f))
                ),
                shape,
            )
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun Dot() {
    Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(LocalEnPalette.current.accent))
}

@Composable
private fun SectionTitle(text: String, top: Dp) {
    Label(text, 11.sp, Gray400, FontWeight.SemiBold, Modifier.padding(start = 4.dp, top = top, bottom = 4.dp))
}

private const val SHARE_ICON = """
<path d="M18 8a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM6 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM18 22a3 3 0 1 0 0-6 3 3 0 0 0 0 6z" stroke="currentColor" stroke-width="1.9"/>
<path d="M8.6 13.5l6.8 4M15.4 6.5l-6.8 4" stroke="currentColor" stroke-width="1.9" stroke-linecap="round"/>
"""

private const val DELETE_ICON = """
<path d="M4 7h16M9 7V5a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2M7 7l1 12a1 1 0 0 0 1 1h6a1 1 0 0 0 1-1l1-12" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/>
"""

@Composable
private fun SmallIcon(icon: String, title: String, color: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(50))
            .semantics { contentDescription = title }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { HtmlSvgIcon(icon, size = 16.dp, box = 24f, color = color) }
}

private fun share(context: Context, p: CustomPreset) {
    val payload = JSONObject()
        .put("app", "ENplayer")
        .put("type", "eq_preset")
        .put("name", p.name)
        .put("preamp", p.preamp.toDouble())
        .put("bassPct", p.bassPct)
        .put("treblePct", p.treblePct)
        .put("vals", JSONArray().also { a -> p.vals.forEach { a.put(it.toDouble()) } })
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, "EQ пресет: " + p.name)
        .putExtra(Intent.EXTRA_TEXT, payload.toString())
    context.startActivity(Intent.createChooser(send, "EQ пресет: " + p.name))
}

@Composable
private fun SaveForm(onDone: () -> Unit, onToast: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val save = {
        val c = EqStore.cfg
        val title = name.trim().ifEmpty { "Мой пресет " + (c.custom.size + 1) }
        val preset = CustomPreset("user_" + System.currentTimeMillis(), title, c.gains, c.preamp, c.bass, c.treble)
        edit { it.copy(custom = it.custom + preset, preset = preset.id) }
        onDone()
        onToast("Пресет сохранён: $title")
    }
    Column(
        Modifier.fillMaxWidth().glass(18.dp).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Label("Сохранить текущие настройки как свой пресет", 12.sp, Gray300)
        BasicTextField(
            value = name,
            onValueChange = { name = it.take(32) },
            singleLine = true,
            textStyle = TextStyle(fontFamily = EnFont, fontSize = 14.sp, color = Color.White),
            cursorBrush = SolidColor(LocalEnPalette.current.accent),
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            decorationBox = { field ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(black(0.45f))
                        .border(1.dp, white(0.12f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    if (name.isEmpty()) Label("Название пресета", 14.sp, Gray500, FontWeight.Normal)
                    field()
                }
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton("Сохранить", true, Modifier.weight(1f), 12.5.sp, 14.dp, 8.dp, save)
            GlassButton("Отмена", false, fontSize = 12.5.sp, horizontal = 14.dp, vertical = 8.dp, onClick = onDone)
        }
    }
}

@Composable
private fun ColumnScope.PresetList(onToast: (String) -> Unit) {
    val context = LocalContext.current
    val cfg = EqStore.cfg
    Presets.forEach { p ->
        val active = cfg.preset == p.key
        PresetRowItem(active, {
            edit { it.copy(preset = p.key, gains = p.vals) }
            onToast("Пресет: " + p.name)
        }) {
            Label(p.name, 14.sp, if (active) Color.White else Gray300, modifier = Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 12.dp))
            if (active) Box(Modifier.padding(end = 16.dp)) { Dot() }
        }
    }
    if (cfg.custom.isNotEmpty()) {
        SectionTitle("МОИ ПРЕСЕТЫ", 12.dp)
        cfg.custom.forEach { p ->
            val active = cfg.preset == p.id
            PresetRowItem(active, {
                edit { it.copy(preset = p.id, gains = p.vals, preamp = p.preamp, bass = p.bassPct, treble = p.treblePct) }
                onToast("Пресет: " + p.name)
            }) {
                Label(p.name, 14.sp, if (active) Color.White else Gray300, modifier = Modifier.weight(1f).padding(start = 16.dp, top = 12.dp, bottom = 12.dp))
                if (active) Dot()
                Box(Modifier.padding(start = 6.dp)) { SmallIcon(SHARE_ICON, "Поделиться пресетом", Gray300) { share(context, p) } }
                Box(Modifier.padding(start = 6.dp, end = 8.dp)) {
                    SmallIcon(DELETE_ICON, "Удалить пресет", Gray400) {
                        edit { c ->
                            c.copy(
                                custom = c.custom.filter { it.id != p.id },
                                preset = if (c.preset == p.id) "custom" else c.preset,
                            )
                        }
                        onToast("Пресет удалён")
                    }
                }
            }
        }
    }
}

@Composable
private fun ReverbList(close: () -> Unit, onToast: (String) -> Unit) {
    val accent = LocalEnPalette.current.accent
    val current = EqStore.cfg.reverb.preset
    RvPresets.forEach { p ->
        val active = current == p.key
        PresetRowItem(active, {
            editReverb { p.value }
            close()
            onToast("Пресет: " + p.name)
        }) {
            Label(
                p.name, 15.sp, if (active) Color(0xFFF5AA73) else Color(0xFFD6D8DF),
                modifier = Modifier.weight(1f).padding(horizontal = 15.dp, vertical = 13.dp),
            )
            Label(
                if (active) "✓" else "›", 16.sp, if (active) accent else Gray500, FontWeight.Bold,
                Modifier.padding(end = 15.dp),
            )
        }
    }
}
