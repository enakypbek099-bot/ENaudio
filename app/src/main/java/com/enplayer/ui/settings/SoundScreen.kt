package com.enplayer.ui.settings

import android.content.Context
import android.graphics.Paint as NativePaint
import android.graphics.RectF
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.enplayer.data.LibraryViewModel
import com.enplayer.player.SoundStore
import com.enplayer.player.outputDevice
import com.enplayer.player.UsbHiRes
import com.enplayer.ui.icons.HtmlSvgIcon
import com.enplayer.ui.icons.SvgFilter
import com.enplayer.ui.icons.matteGlass
import com.enplayer.ui.library.enSurface
import com.enplayer.ui.theme.EnFont
import com.enplayer.ui.theme.EnStyle
import com.enplayer.ui.theme.LocalEnPalette
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

/* Экран «Звук»: выход на устройство, тракт обработки, DVC, частота и разрядность выхода, USB ЦАП, Bluetooth. */

private val TextWhite = Color(0xFFD6D8DF)
private val Gray300 = Color(0xFFD1D5DB)
private val Gray400 = Color(0xFF8F939E)
private val Gray500 = Color(0xFF6B7280)
private val Accent = Color(0xFFE07B39)
private val CyberAccent = Color(0xFFB85CFF)
private val Warn = Color(0xFFF59E0B)

private fun white(a: Float) = Color.White.copy(alpha = a)
private fun black(a: Float) = Color.Black.copy(alpha = a)
private fun matte(a: Float) = Color(16, 16, 19).copy(alpha = a)

private fun style(size: Float, weight: FontWeight, color: Color, line: Float = size * 1.5f, spacing: Float = 0f) =
    TextStyle(
        fontFamily = EnFont, fontSize = size.sp, lineHeight = line.sp,
        fontWeight = weight, color = color, letterSpacing = spacing.sp,
    )

@Composable
private fun accent() = if (LocalEnPalette.current.style == EnStyle.Cyber) CyberAccent else Accent

private fun rateName(r: Int) = when {
    r == 0 -> "Как в файле"
    r % 1000 == 0 -> "${r / 1000} кГц"
    else -> String.format(Locale.US, "%.1f кГц", r / 1000f)
}

private fun bitsName(b: String) = if (b == "float") "32 float" else "$b бит"

private fun isBluetooth(type: Int) = type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
    (Build.VERSION.SDK_INT >= 31 && (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER))

private fun usbName(m: String) = when (m) {
    "hires" -> "Hi-Res"
    "bitperfect" -> "Bit-perfect"
    else -> "Выкл"
}

/** Вкладка «Настройки» → «Звук». Прокрутку даёт SettingsScreen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SoundScreen() {
    val context = LocalContext.current
    val library: LibraryViewModel = viewModel()
    val am = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    remember { SoundStore.init(context); 0 }

    var dsp by remember { mutableStateOf(SoundStore.dsp) }
    var dvc by remember { mutableStateOf(SoundStore.dvc) }
    var volume by remember { mutableIntStateOf(SoundStore.volume) }
    var rate by remember { mutableIntStateOf(SoundStore.rate) }
    var bits by remember { mutableStateOf(SoundStore.bits) }
    var usb by remember { mutableStateOf(SoundStore.usbMode) }
    var tick by remember { mutableIntStateOf(0) }

    // Громкость меняют и кнопки телефона, и системная панель: держим ручку синхронно.
    LaunchedEffect(Unit) {
        while (true) {
            volume = SoundStore.volume
            dvc = SoundStore.dvc
            tick++
            delay(300)
        }
    }

    val device = remember(tick) { outputDevice(am) }
    val usbConnected = remember(tick) { UsbHiRes.connected }
    val mixerRate = remember(tick) { SoundStore.mixerRate() }
    val acc = accent()
    val hiResOk = SoundStore.directSupported()

    Column(
        Modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BasicText(
            "Звук",
            Modifier.padding(horizontal = 4.dp),
            style = style(20f, FontWeight.Bold, TextWhite, 28f, -0.5f),
        )

        /* Реальный выход */
        GlassCard(highlight = SoundStore.trackHiRes) {
            CardTitle(OUTPUT_SVG, "Выход на устройство")
            val hiRes = SoundStore.trackHiRes
            ChainLine("AudioTrack", SoundStore.trackInfo.ifEmpty { "—" }, if (hiRes) acc else TextWhite)
            ChainLine(
                "Путь",
                when {
                    hiRes && SoundStore.trackDirect -> "Hi-Res напрямую, без микшера"
                    hiRes -> "Hi-Res поток"
                    SoundStore.trackDirect -> "Напрямую"
                    else -> "Через микшер Android"
                },
                if (hiRes || SoundStore.trackDirect) acc else Gray300,
            )
            if (!hiRes && mixerRate > 0) ChainLine("Микшер Android", rateName(mixerRate) + " · ресемплинг системы", Gray400)
            ChainLine("Устройство", device.first, TextWhite)
            if (SoundStore.usbInfo.isNotEmpty()) ChainLine("USB ЦАП", SoundStore.usbInfo, TextWhite)
            if (isBluetooth(device.second)) ChainLine("Bluetooth", "Кодек выбирает система · LDAC до 96 кГц", Gray400)
            if (SoundStore.trackNote.isNotEmpty()) ChainLine("Примечание", SoundStore.trackNote, Color(0xFFFDE68A))
        }

        /* Тракт обработки */
        GlassCard {
            CardTitle(PROCESS_SVG, "Тракт обработки")
            val input = SoundStore.inputInfo.ifEmpty { "—" }
            val output = SoundStore.outputInfo.ifEmpty { "—" }
            ChainLine("Вход", input, TextWhite)
            ChainLine("Обработка", if (dsp) "Эквалайзер · эффекты · пространство" else "Без обработки", if (dsp) acc else Gray400)
            ChainLine("Ресемплер", if (SoundStore.effectiveRate() == 0) "Выкл" else rateName(SoundStore.effectiveRate()), TextWhite)
            ChainLine("DVC", if (dvc) "$volume%" else "Выкл", if (dvc) acc else Gray400)
            ChainLine("Плеер отдаёт", output, acc)
        }

        /* Обработка */
        ToggleRow(
            DSP_SVG, "Обработка звука", dsp,
            sub = if (dsp) "Эквалайзер и эффекты включены" else "Чистый сигнал без DSP",
        ) {
            SoundStore.setDsp(!SoundStore.dsp)
            dsp = SoundStore.dsp
            library.toast(if (dsp) "Обработка включена" else "Обработка выключена")
        }

        /* Без DVC: тумблер инвертирован, справа (включён) — DVC выключен. */
        ToggleRow(DVC_SVG, "Без DVC", !dvc, box = 24f, state = if (dvc) "DVC: Вкл" else "DVC: Выкл") {
            SoundStore.setDvc(!SoundStore.dvc)
            dvc = SoundStore.dvc
            library.toast(if (dvc) "DVC включён" else "Без DVC")
        }

        if (dvc) {
            GlassCard(highlight = true) {
                CardTitle(DVC_SVG, "DVC · прямая громкость")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    BasicText("Громкость плеера", style = style(12f, FontWeight.Normal, Gray300))
                    BasicText("$volume%", style = style(12f, FontWeight.Normal, acc).copy(fontFeatureSettings = "tnum"))
                }
                MatteRange("Громкость плеера", volume.toFloat(), 0f..100f, acc) {
                    SoundStore.setVolume(it.roundToInt())
                    volume = SoundStore.volume
                }
            }
        }

        /* Частота */
        GlassCard {
            CardTitle(RATE_SVG, "Частота дискретизации")
            val highAllowed = Build.VERSION.SDK_INT >= 31 && usbConnected
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SoundStore.RATES.forEach { r ->
                    val enabled = r <= 192_000 || highAllowed
                    Chip(rateName(r), rate == r, enabled) {
                        SoundStore.setRate(r)
                        rate = SoundStore.rate
                        library.toast("Частота: " + rateName(r))
                    }
                }
            }
            if (!highAllowed) {
                BasicText("352.8 и 384 кГц — только с USB ЦАП (Android 12+)", style = style(10.5f, FontWeight.Normal, Gray400))
            }
        }

        /* Разрядность */
        GlassCard {
            CardTitle(BITS_SVG, "Разрядность")
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SoundStore.BITS.forEach { b ->
                    val enabled = (b != "24" && b != "32") || hiResOk
                    Chip(bitsName(b), bits == b, enabled) {
                        SoundStore.setBits(b)
                        bits = SoundStore.bits
                        library.toast("Разрядность: " + bitsName(b))
                    }
                }
            }
            if (!hiResOk) {
                BasicText("24 и 32 бит Hi-Res — Android 12+", style = style(10.5f, FontWeight.Normal, Gray400))
            }
            if (bits == "32") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Warn.copy(alpha = 0.10f))
                        .border(1.dp, Warn.copy(alpha = 0.38f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HtmlSvgIcon(WARN_SVG, size = 18.dp, box = 24f)
                    BasicText(
                        "32 бит: Dolby Atmos и эффекты Samsung будут заблокированы",
                        style = style(11f, FontWeight.Medium, Color(0xFFFDE68A)),
                    )
                }
            }
        }

        /* USB ЦАП */
        GlassCard(highlight = usb != "off" && usbConnected) {
            CardTitle(USB_SVG, "USB ЦАП Hi-Res")
            if (UsbHiRes.supported()) {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SoundStore.USB_MODES.forEach { m ->
                        val enabled = m != "bitperfect" || !usbConnected || UsbHiRes.bitPerfectAvailable
                        Chip(usbName(m), usb == m, enabled) {
                            SoundStore.setUsbMode(m)
                            usb = SoundStore.usbMode
                            library.toast("USB: " + usbName(m))
                        }
                    }
                }
            }
            BasicText(
                when {
                    !UsbHiRes.supported() -> "Нужен Android 14 и новее"
                    !usbConnected -> "Подключите USB ЦАП · до 384 кГц / 32 бит"
                    else -> SoundStore.usbInfo.ifEmpty { "ЦАП подключён" }
                },
                style = style(10.5f, FontWeight.Normal, Gray400),
            )
        }

        /* Bluetooth */
        GlassCard {
            CardTitle(BT_SVG, "Bluetooth")
            val bt = isBluetooth(device.second)
            BasicText(
                if (bt) device.first.removePrefix("Bluetooth · ") else "Не подключено",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = style(12.5f, FontWeight.Medium, if (bt) TextWhite else Gray400),
            )
            BasicText(
                "Плеер отдаёт до 192 кГц / 32 бит. Кодек и частоту Bluetooth (LDAC до 96 кГц) выбирает система: Параметры разработчика → Аудиокодек Bluetooth",
                style = style(10.5f, FontWeight.Normal, Gray400),
            )
        }
    }
}

/* ---------- Элементы ---------- */

/** .glass-card */
@Composable
private fun GlassCard(highlight: Boolean = false, content: @Composable () -> Unit) {
    val acc = accent()
    Column(
        Modifier
            .fillMaxWidth()
            .matteGlass(
                18.dp, 0.055f, 0.42f, 0.72f, 0.78f, 8f, 20f, 0.34f, 0f,
                borderTop = if (highlight) acc.copy(alpha = 0.58f) else white(0.15f),
                border = if (highlight) acc.copy(alpha = 0.45f) else white(0.085f),
            )
            .padding(horizontal = 15.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) { content() }
}

/** Плитка заголовка карточки 36x36 и название. */
@Composable
private fun CardTitle(icon: String, title: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).tileGlass(10.dp), contentAlignment = Alignment.Center) {
            HtmlSvgIcon(icon, size = 24.dp, box = 24f, filter = SvgFilter.TileSmall)
        }
        BasicText(title, style = style(14f, FontWeight.SemiBold, TextWhite))
    }
}

@Composable
private fun ChainLine(label: String, value: String, color: Color) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(5.dp).clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.8f)))
        BasicText(label, Modifier.weight(0.42f), style = style(11.5f, FontWeight.Normal, Gray400))
        BasicText(
            value,
            Modifier.weight(0.58f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = style(11.5f, FontWeight.Medium, color),
        )
    }
}

/** .cat-row с плиткой 42x42 и переключателем. box — размер viewBox значка. */
@Composable
private fun ToggleRow(
    icon: String,
    title: String,
    on: Boolean,
    sub: String? = null,
    state: String? = null,
    box: Float = 32f,
    onClick: () -> Unit,
) {
    val palette = LocalEnPalette.current
    val cyber = palette.style == EnStyle.Cyber
    val acc = accent()
    Row(
        Modifier
            .fillMaxWidth()
            .then(
                if (cyber) Modifier.enSurface(palette, 18.dp)
                else Modifier.matteGlass(
                    18.dp, 0.055f, 0.42f, 0.72f, 0.78f, 8f, 20f, 0.34f, 0f,
                    borderTop = if (on) acc.copy(alpha = 0.58f) else white(0.15f),
                    border = if (on) acc.copy(alpha = 0.45f) else white(0.085f),
                )
            )
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Switch, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(42.dp).then(if (cyber) Modifier.enSurface(palette, 12.dp, tile = true) else Modifier.tileGlass(12.dp)),
            contentAlignment = Alignment.Center,
        ) { HtmlSvgIcon(icon, size = 28.dp, box = box, filter = SvgFilter.Tile) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            BasicText(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = style(14f, FontWeight.Medium, TextWhite))
            if (sub != null) {
                BasicText(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = style(11f, FontWeight.Normal, Gray400))
            }
        }
        if (state != null) {
            BasicText(state, maxLines = 1, style = style(13f, FontWeight.SemiBold, if (on) Gray400 else acc))
        }
        Switch(on, onClick)
    }
}

@Composable
private fun Switch(on: Boolean, onClick: () -> Unit) {
    val acc = accent()
    val x by animateFloatAsState(if (on) 22f else 2f, tween(150), label = "switch")
    Box(
        Modifier
            .size(width = 48.dp, height = 28.dp)
            .clip(RoundedCornerShape(50))
            .background(
                Brush.verticalGradient(
                    if (on) listOf(acc.copy(alpha = 0.34f), acc.copy(alpha = 0.16f)) else listOf(black(0.52f), white(0.06f))
                )
            )
            .border(1.dp, if (on) acc.copy(alpha = 0.54f) else white(0.12f), RoundedCornerShape(50))
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Switch, onClick = onClick)
            .padding(2.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .graphicsLayer { translationX = (x - 2f).dp.toPx() }
                .size(22.dp)
                .clip(RoundedCornerShape(50))
                .background(
                    Brush.verticalGradient(
                        if (on) listOf(Color(0xFFE8D9CC), Color(0xFF9F8A78)) else listOf(Color(0xFF4C4F5C), Color(0xFF23252D))
                    )
                )
                .border(1.dp, white(0.24f), RoundedCornerShape(50))
        )
    }
}

@Composable
private fun Chip(title: String, active: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, tween(120), label = "chipScale")
    val acc = accent()
    val shape = RoundedCornerShape(14.dp)
    val fill = if (active) listOf(acc.copy(alpha = 0.22f), Color(28, 18, 12).copy(alpha = 0.88f)) else listOf(white(0.055f), matte(0.82f))
    val edge = if (active) acc.copy(alpha = 0.6f) else white(0.12f)
    BasicText(
        title,
        Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.35f
            }
            .clip(shape)
            .background(Brush.verticalGradient(fill))
            .border(1.dp, edge, shape)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        style = style(12.5f, FontWeight.SemiBold, if (active) Color(0xFFF5AA73) else TextWhite),
    )
}

@Composable
private fun MatteRange(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    ring: Color,
    onChange: (Float) -> Unit,
) {
    val change by rememberUpdatedState(onChange)
    fun snap(v: Float) = v.roundToInt().toFloat().coerceIn(range.start, range.endInclusive)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(24.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value, range)
                setProgress { target ->
                    change(snap(target))
                    true
                }
            }
            .pointerInput(range) {
                fun emit(x: Float) {
                    val thumb = 18.dp.toPx()
                    val f = ((x - thumb / 2f) / (size.width - thumb)).coerceIn(0f, 1f)
                    change(snap(range.start + f * (range.endInclusive - range.start)))
                }
                detectTapGestures { emit(it.x) }
            }
            .pointerInput(range) {
                fun emit(x: Float) {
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
        drawRoundRect(
            Brush.verticalGradient(
                listOf(black(0.5f), white(0.08f)),
                startY = (size.height - track) / 2f, endY = (size.height + track) / 2f,
            ),
            topLeft = Offset(0f, (size.height - track) / 2f),
            size = Size(size.width, track),
            cornerRadius = CornerRadius(track / 2f),
        )
        val thumb = 18.dp.toPx()
        val f = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
        drawRoundRect(
            ring.copy(alpha = 0.55f),
            topLeft = Offset(0f, (size.height - track) / 2f),
            size = Size(thumb / 2f + f * (size.width - thumb), track),
            cornerRadius = CornerRadius(track / 2f),
        )
        val center = Offset(thumb / 2f + f * (size.width - thumb), size.height / 2f)
        drawCircle(black(0.3f), thumb / 2f + 1.dp.toPx(), center + Offset(0f, 2.dp.toPx()))
        drawCircle(
            Brush.verticalGradient(
                0f to Color(0xFF454854), 0.58f to Color(0xFF24262E), 1f to Color(0xFF15161B),
                startY = center.y - thumb / 2f, endY = center.y + thumb / 2f,
            ),
            thumb / 2f, center,
        )
        drawCircle(ring, thumb / 2f - 0.75.dp.toPx(), center, style = Stroke(1.5.dp.toPx()))
    }
}

/** .lib-tile: тёмная плитка под иконку. */
private fun Modifier.tileGlass(radius: Dp): Modifier = drawBehind {
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        val r = radius.toPx()
        val px = 1.dp.toPx()
        val rect = RectF(0f, 0f, size.width, size.height)
        val paint = NativePaint(NativePaint.ANTI_ALIAS_FLAG)
        paint.color = Color(0xFF141519).toArgb()
        paint.setShadowLayer(8f * 0.866f * px, 0f, 3f * px, black(0.42f).toArgb())
        native.drawRoundRect(rect, r, r, paint)
        paint.clearShadowLayer()
        paint.shader = android.graphics.LinearGradient(
            size.width * 0.37f, 0f, size.width * 0.63f, size.height,
            intArrayOf(0xFF25262D.toInt(), 0xFF14151A.toInt(), 0xFF0C0D10.toInt()),
            floatArrayOf(0f, 0.55f, 1f), android.graphics.Shader.TileMode.CLAMP,
        )
        native.drawRoundRect(rect, r, r, paint)
        paint.shader = null
        paint.style = NativePaint.Style.STROKE
        paint.strokeWidth = px
        native.save()
        native.clipRect(0f, 0f, size.width, r)
        paint.color = white(0.2f).toArgb()
        native.drawRoundRect(RectF(px / 2, px / 2, size.width - px / 2, size.height), r, r, paint)
        native.restore()
        paint.color = white(0.11f).toArgb()
        native.drawRoundRect(RectF(-px / 2, -px / 2, size.width + px / 2, size.height + px / 2), r + px / 2, r + px / 2, paint)
    }
}

/* ---------- SVG ---------- */

/* Выход на устройство: акустическая колонка. */
private const val OUTPUT_SVG = """
<rect x="4.5" y="2" width="15" height="20" rx="3.2" fill="#38bdf8" fill-opacity="0.2" stroke="#38bdf8" stroke-width="1.6"/>
<circle cx="12" cy="7" r="1.9" fill="#bae6fd"/>
<circle cx="12" cy="15" r="4.6" fill="#38bdf8"/>
<circle cx="12" cy="15" r="1.8" fill="#0c4a6e"/>
"""

/* Тракт обработки: процессор с аудиоволной. */
private const val PROCESS_SVG = """
<path d="M9 2.2v3M15 2.2v3M9 18.8v3M15 18.8v3M2.2 9h3M2.2 15h3M18.8 9h3M18.8 15h3" stroke="#e07b39" stroke-width="1.7" stroke-linecap="round"/>
<rect x="4.8" y="4.8" width="14.4" height="14.4" rx="3.4" fill="#e07b39" fill-opacity="0.24" stroke="#f5aa73" stroke-width="1.5"/>
<path d="M7.2 12h1.6l1.7-3.8 3 7.6 1.7-3.8h1.6" stroke="#ffe3cc" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/>
"""

private const val DSP_SVG = """
<linearGradient id="g_snd_dsp" x1="5" y1="5" x2="27" y2="27" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#fbcfe8"/>
<stop offset="52%" stop-color="#f472b6"/>
<stop offset="100%" stop-color="#9d174d"/>
</linearGradient>
<path d="M8 6v20M16 6v20M24 6v20" stroke="#f9a8d4" stroke-opacity="0.4" stroke-width="2" stroke-linecap="round"/>
<rect x="5" y="10" width="6" height="5.5" rx="1.8" fill="url(#g_snd_dsp)" stroke="#fce7f3" stroke-opacity="0.5" stroke-width="0.8"/>
<rect x="13" y="16.5" width="6" height="5.5" rx="1.8" fill="#e07b39" stroke="#ffd0a6" stroke-opacity="0.5" stroke-width="0.8"/>
<rect x="21" y="8" width="6" height="5.5" rx="1.8" fill="url(#g_snd_dsp)" stroke="#fce7f3" stroke-opacity="0.5" stroke-width="0.8"/>
"""

private const val DVC_SVG = """
<path d="M11 6.5L7 9.6H4.8a1.1 1.1 0 0 0-1.1 1.1v2.6a1.1 1.1 0 0 0 1.1 1.1H7l4 3.1a.6.6 0 0 0 1-.5V7a.6.6 0 0 0-1-.5z" fill="#e07b39" stroke="#ffd0a6" stroke-opacity="0.6" stroke-width="0.8"/>
<path d="M15.2 9.2a4 4 0 0 1 0 5.6" stroke="#f5aa73" stroke-width="1.7" stroke-linecap="round"/>
<path d="M17.8 6.8a7.4 7.4 0 0 1 0 10.4" stroke="#f5aa73" stroke-opacity="0.5" stroke-width="1.6" stroke-linecap="round"/>
<rect x="3.5" y="19.5" width="17" height="2" rx="1" fill="#ffffff" fill-opacity="0.18"/>
<rect x="3.5" y="19.5" width="11" height="2" rx="1" fill="#e07b39"/>
"""

private const val RATE_SVG = """
<path d="M3 12c1.5-6 3-6 4.5 0s3 6 4.5 0 3-6 4.5 0 3 6 4.5 0" stroke="#38bdf8" stroke-width="1.9" stroke-linecap="round"/>
<circle cx="7.5" cy="12" r="1.3" fill="#bae6fd"/>
<circle cx="12" cy="12" r="1.3" fill="#bae6fd"/>
<circle cx="16.5" cy="12" r="1.3" fill="#bae6fd"/>
"""

private const val BITS_SVG = """
<rect x="4" y="15" width="3.4" height="5" rx="1" fill="#a78bfa" fill-opacity="0.55"/>
<rect x="8.9" y="11.5" width="3.4" height="8.5" rx="1" fill="#a78bfa" fill-opacity="0.75"/>
<rect x="13.8" y="8" width="3.4" height="12" rx="1" fill="#a78bfa"/>
<rect x="18.7" y="4" width="3.4" height="16" rx="1" fill="#e07b39"/>
"""

private const val USB_SVG = """
<path d="M12 3.5v14" stroke="#34d399" stroke-width="1.8" stroke-linecap="round"/>
<path d="M9.6 6L12 3.2 14.4 6" stroke="#a7f3d0" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/>
<path d="M12 14.5l-4.5-3V9M12 12.5l4.5-3V7.5" stroke="#34d399" stroke-opacity="0.75" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"/>
<circle cx="7.5" cy="8.2" r="1.4" fill="#a7f3d0"/>
<rect x="15.2" y="5.6" width="2.6" height="2.6" rx="0.6" fill="#a7f3d0"/>
<circle cx="12" cy="19.5" r="2.2" fill="#e07b39"/>
"""

private const val BT_SVG = """
<path d="M7 8l9 8-4.5 4V4l4.5 4-9 8" stroke="#60a5fa" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"/>
<circle cx="19" cy="12" r="1.3" fill="#bfdbfe"/>
<circle cx="5" cy="12" r="1.3" fill="#bfdbfe" fill-opacity="0.6"/>
"""

private const val WARN_SVG = """
<path d="M12 3.5l9 16H3l9-16z" fill="#f59e0b" fill-opacity="0.22" stroke="#f59e0b" stroke-width="1.6" stroke-linejoin="round"/>
<path d="M12 9.5v5" stroke="#fde68a" stroke-width="1.8" stroke-linecap="round"/>
<circle cx="12" cy="17" r="1.1" fill="#fde68a"/>
"""
