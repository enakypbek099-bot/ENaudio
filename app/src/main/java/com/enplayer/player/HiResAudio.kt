@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.enplayer.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.media.PlaybackParams
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.Clock
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.audio.AudioOffloadSupport
import androidx.media3.exoplayer.audio.AudioSink
import com.google.common.collect.ImmutableList
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private const val TAG = "HiResAudio"

/** Пишет в лог настоящую причину со стек-трейсом и пробрасывает исключение дальше без изменений. */
private inline fun <T> logged(where: String, block: () -> T): T =
    try {
        block()
    } catch (e: Throwable) {
        Log.e(TAG, "$where: ${e.javaClass.name}: ${e.message}", e)
        throw e
    }

/**
 * Настройки страницы «Звук»: обработка, DVC, частота и разрядность выхода, USB Hi-Res / Bit-perfect.
 * Аудиопоток читает значения без блокировок.
 */
object SoundStore {
    private const val KEY_DSP = "enplayer_snd_dsp"
    private const val KEY_DVC = "enplayer_snd_dvc"
    private const val KEY_VOLUME = "enplayer_snd_dvc_volume"
    private const val KEY_RATE = "enplayer_snd_rate"
    private const val KEY_BITS = "enplayer_snd_bits"
    private const val KEY_USB = "enplayer_snd_usb_mode"

    /** Запас по уровню в режиме «Без DVC» при включённой обработке: -6 дБ. */
    private const val NO_DVC_HEADROOM = 0.50118723f

    /** 0 = как в файле. */
    val RATES = intArrayOf(0, 44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 352_800, 384_000)
    /** "16" | "24" | "32" | "float" */
    val BITS = listOf("16", "24", "32", "float")
    /** "off" | "hires" | "bitperfect" */
    val USB_MODES = listOf("off", "hires", "bitperfect")

    @Volatile var dsp = true; private set
    @Volatile var dvc = true; private set
    @Volatile var volume = 100; private set
    @Volatile var muted = false; private set
    @Volatile var rate = 0; private set
    @Volatile var bits = "16"; private set
    @Volatile var usbMode = "off"; private set

    /* Настройки текущего выхода (динамик / провод / Bluetooth / USB), у каждого свои. */
    @Volatile var noHeadroom = false; private set
    @Volatile var noEq = false; private set
    @Volatile var noDuck = false; private set
    @Volatile private var output = "speaker"

    /**
     * Цифровая часть громкости DVC (между шагами системной громкости).
     * DVC здесь программный: системный шаг «Медиа» плюс множитель в PCM. Это НЕ аппаратная
     * громкость и НЕ обход микшера Android.
     */
    @Volatile var digitalGain = 1f; private set

    /** Меняется при смене частоты, разрядности или режима USB: аудиопоток пересобирает цепочку. */
    @Volatile var formatVersion = 0; private set

    /** Что сейчас идёт на вход, после обработки и в AudioTrack (для экрана). */
    @Volatile var inputInfo = ""
    @Volatile var outputInfo = ""
    @Volatile var trackInfo = ""
    @Volatile var trackDirect = false
    @Volatile var trackHiRes = false
    @Volatile var trackNote = ""
    @Volatile var usbInfo = ""
    @Volatile var lastInputRate = 0
    /** Системе удалось задать Bit-perfect для USB ЦАП: только тогда путь считается прямым. */
    @Volatile var bitPerfect = false

    private var app: Context? = null
    private var am: AudioManager? = null
    private val main = Handler(Looper.getMainLooper())

    /** Слушатели громкости DVC (системная панель). Вызываются в главном потоке. */
    val dvcListeners = CopyOnWriteArrayList<() -> Unit>()

    fun init(context: Context) {
        if (app != null) return
        val c = context.applicationContext
        app = c
        am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val p = prefs(c)
        dsp = p.getBoolean(KEY_DSP, true)
        loadOutput()
        volume = p.getInt(KEY_VOLUME, -1)
        rate = p.getInt(KEY_RATE, 0).let { if (it in RATES) it else 0 }
        // Пока пользователь сам не выбрал разрядность: 32 бит там, где есть целочисленный вывод.
        bits = p.getString(KEY_BITS, null)?.takeIf { it in BITS } ?: if (directSupported()) "32" else "16"
        usbMode = p.getString(KEY_USB, "off").let { if (it in USB_MODES) it!! else "off" }
        main.post {
            // Первый запуск: громкость плеера = текущая системная, обе полосы стоят одинаково.
            if (volume < 0 || (dvc && idxFor(volume) != streamIndex())) {
                volume = vFor(streamIndex())
                save { putInt(KEY_VOLUME, volume) }
            }
            PlaybackEngine.applySpeed()
            UsbHiRes.start(c)
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent) {
                    val stream = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                    if (stream == -1 || stream == AudioManager.STREAM_MUSIC) onSystemVolume()
                }
            }
            val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
            runCatching {
                if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
                else c.registerReceiver(receiver, filter)
            }
            recomputeGain()
        }
    }

    private fun prefs(c: Context) = c.getSharedPreferences("enplayer", Context.MODE_PRIVATE)

    private fun save(block: android.content.SharedPreferences.Editor.() -> Unit) {
        val c = app ?: return
        prefs(c).edit().apply(block).apply()
    }

    private fun outputKey(): String {
        val m = am ?: return "speaker"
        return when (outputDevice(m).second) {
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "usb"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "wired"
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "speaker"
            else -> "bt"
        }
    }

    /** Читает переключатели активного выхода. */
    private fun loadOutput() {
        val c = app ?: return
        val p = prefs(c)
        output = outputKey()
        // Старая общая настройка DVC служит значением по умолчанию.
        dvc = p.getBoolean("${KEY_DVC}_$output", p.getBoolean(KEY_DVC, true))
        noHeadroom = p.getBoolean("enplayer_snd_no_headroom_$output", false)
        noEq = p.getBoolean("enplayer_snd_no_eq_$output", false)
        noDuck = p.getBoolean("enplayer_snd_no_duck_$output", false)
    }

    fun setNoHeadroom(on: Boolean) {
        noHeadroom = on
        save { putBoolean("enplayer_snd_no_headroom_$output", on) }
    }

    fun setNoEq(on: Boolean) {
        noEq = on
        save { putBoolean("enplayer_snd_no_eq_$output", on) }
        // Темп тоже относится к «Без экв./тона»: применяется сразу.
        PlaybackEngine.applySpeed()
    }

    fun setNoDuck(on: Boolean) {
        noDuck = on
        save { putBoolean("enplayer_snd_no_duck_$output", on) }
    }

    fun setDsp(on: Boolean) {
        dsp = on
        save { putBoolean(KEY_DSP, on) }
    }

    fun setDvc(on: Boolean) {
        dvc = on
        save { putBoolean("${KEY_DVC}_$output", on) }
        if (on) {
            volume = vFor(streamIndex())
            save { putInt(KEY_VOLUME, volume) }
        }
        recomputeGain()
        notifyDvc()
    }

    /* ---------- Синхронная громкость: полоса плеера и системная «Медиа» ---------- */

    private fun maxIndex() = (am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
    private fun streamIndex() = am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0

    /** Шаг системной громкости, который соответствует громкости плеера v (0..100). */
    private fun idxFor(v: Int): Int {
        if (v <= 0) return 0
        val m = maxIndex()
        return ceil(v * m / 100.0 - 1e-9).toInt().coerceIn(0, m)
    }

    /** Громкость плеера, ровно стоящая на системном шаге i. */
    private fun vFor(i: Int): Int {
        val m = maxIndex()
        if (i <= 0) return 0
        if (i >= m) return 100
        var v = (i * 100.0 / m).roundToInt()
        while (v < 100 && idxFor(v) < i) v++
        while (v > 0 && idxFor(v) > i) v--
        return v
    }

    fun setVolume(v: Int) {
        val next = v.coerceIn(0, 100)
        val changed = next != volume || muted
        volume = next
        muted = false
        if (changed) save { putInt(KEY_VOLUME, next) }
        if (dvc) {
            val i = idxFor(next)
            if (streamIndex() != i) runCatching { am?.setStreamVolume(AudioManager.STREAM_MUSIC, i, 0) }
        }
        recomputeGain()
        if (changed) notifyDvc()
    }

    /** Кнопки телефона: ровно один системный шаг, обе полосы двигаются вместе. */
    fun stepVolume(direction: Int) {
        val i = (idxFor(volume) + direction).coerceIn(0, maxIndex())
        setVolume(vFor(i))
    }

    fun setMuted(m: Boolean) {
        if (m == muted) return
        muted = m
        recomputeGain()
        notifyDvc()
    }

    /** Системная громкость изменилась (панель, другое приложение, наушники). */
    fun onSystemVolume() {
        if (!dvc) return
        val i = streamIndex()
        if (i != idxFor(volume)) {
            volume = vFor(i)
            muted = false
            save { putInt(KEY_VOLUME, volume) }
            recomputeGain()
            notifyDvc()
        } else {
            recomputeGain()
        }
    }

    fun onRouteChanged() {
        main.post {
            val before = output
            loadOutput()
            if (before != output) {
                if (dvc) {
                    volume = vFor(streamIndex())
                    save { putInt(KEY_VOLUME, volume) }
                }
                recomputeGain()
                notifyDvc()
                // У нового выхода может быть другое значение «Без экв./тона».
                PlaybackEngine.applySpeed()
            }
            onSystemVolume()
        }
    }

    private fun routeType(): Int {
        val m = am ?: return AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        if (Build.VERSION.SDK_INT >= 33) {
            val attrs = android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            runCatching { m.getAudioDevicesForAttributes(attrs).firstOrNull()?.type }.getOrNull()?.let { return it }
        }
        return outputDevice(m).second
    }

    /** Между системными шагами громкость плеера добирается цифровым множителем (только вниз, без клиппинга). */
    private fun recomputeGain() {
        if (!dvc) {
            digitalGain = 1f
            return
        }
        if (muted || volume <= 0) {
            digitalGain = 0f
            return
        }
        val m = am
        if (m == null || Build.VERSION.SDK_INT < 28) {
            digitalGain = 1f
            return
        }
        val max = maxIndex()
        val f = volume * max / 100.0
        val hi = idxFor(volume)
        val lo = floor(f + 1e-9).toInt()
        if (hi <= lo || hi <= 0) {
            digitalGain = 1f
            return
        }
        val type = routeType()
        fun db(i: Int): Float? = runCatching { m.getStreamVolumeDb(AudioManager.STREAM_MUSIC, i, type) }
            .getOrNull()?.takeIf { it.isFinite() }
        val dbHi = db(hi) ?: run { digitalGain = 1f; return }
        val dbLo = (if (lo >= 1) db(lo) else null) ?: (dbHi - 12f)
        val target = dbLo + (dbHi - dbLo) * (f - lo).toFloat()
        digitalGain = 10f.pow((target - dbHi) / 20f).coerceIn(0f, 1f)
    }

    /**
     * Множитель в цифровом тракте.
     * DVC включён: полный уровень, громкость доводится между системными шагами,
     * пики выше 0 дБFS убирает лимитер.
     * «Без DVC»: при работающем эквалайзере -6 дБ запаса, если не включено «Без запаса Headroom».
     */
    fun gain(): Float = when {
        dvc -> digitalGain
        dsp && !noEq && !noHeadroom -> NO_DVC_HEADROOM
        else -> 1f
    }

    private fun notifyDvc() {
        val run = Runnable { dvcListeners.forEach { it() } }
        if (Looper.myLooper() == Looper.getMainLooper()) run.run() else main.post(run)
    }

    /* ---------- Формат ---------- */

    fun setRate(r: Int) {
        if (r !in RATES || r == rate) return
        rate = r
        formatVersion++
        save { putInt(KEY_RATE, r) }
        app?.let { UsbHiRes.apply(it) }
    }

    fun setBits(b: String) {
        if (b !in BITS || b == bits) return
        bits = b
        formatVersion++
        save { putString(KEY_BITS, b) }
        app?.let { UsbHiRes.apply(it) }
    }

    fun setUsbMode(m: String) {
        if (m !in USB_MODES || m == usbMode) return
        usbMode = m
        formatVersion++
        save { putString(KEY_USB, m) }
        app?.let { UsbHiRes.apply(it) }
    }

    fun context(): Context? = app

    /* ---------- Что реально открыто ---------- */

    /** Трек открыт DirectPcmSink (24/32 бит целые). Формат берётся из самого AudioTrack. */
    fun onTrack(t: AudioTrack) {
        val f = t.format
        trackInfo = describe(f.sampleRate, pcmOf(f.encoding), f.channelCount)
        trackHiRes = true
        // Android не сообщает, пошёл ли обычный трек мимо микшера: без Bit-perfect этого не утверждаем.
        trackDirect = bitPerfect
        main.post { dvcListeners.forEach { it() } }
    }

    /** Трек открыт стандартным выводом Media3 (16 бит / float через микшер). */
    fun onStdTrack(c: AudioSink.AudioTrackConfig) {
        val ch = Integer.bitCount(c.channelConfig)
        trackInfo = describe(c.sampleRate, c.encoding, ch)
        trackHiRes = false
        trackDirect = bitPerfect
        main.post { dvcListeners.forEach { it() } }
    }

    private fun pcmOf(enc: Int) = when (enc) {
        AudioFormat.ENCODING_PCM_16BIT -> C.ENCODING_PCM_16BIT
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> C.ENCODING_PCM_24BIT
        AudioFormat.ENCODING_PCM_32BIT -> C.ENCODING_PCM_32BIT
        AudioFormat.ENCODING_PCM_FLOAT -> C.ENCODING_PCM_FLOAT
        else -> enc
    }

    /** Частота микшера Android (куда сводится всё, что идёт не напрямую). */
    fun mixerRate(): Int = am?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 0

    fun onInputRate(r: Int) {
        lastInputRate = r
    }

    /** Частота, которую вывод реально сможет открыть на этом устройстве. */
    fun effectiveRate(): Int {
        val r = rate
        if (r > 192_000 && (Build.VERSION.SDK_INT < 31 || !UsbHiRes.connected)) return 192_000
        return r
    }

    /** Hi-Res прямой вывод (24/32 бит целые) есть с Android 12. */
    fun directSupported() = Build.VERSION.SDK_INT >= 31
}

/** Активный выход: USB → Bluetooth → проводные → динамик. */
fun outputDevice(am: AudioManager): Pair<String, Int> {
    val list = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    fun find(vararg types: Int) = list.firstOrNull { it.type in types }
    val usb = find(AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET)
    if (usb != null) return "USB · ${usb.productName}" to usb.type
    val bt = if (Build.VERSION.SDK_INT >= 31) {
        find(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER)
    } else {
        find(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
    }
    if (bt != null) return "Bluetooth · ${bt.productName}" to bt.type
    val wired = find(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET)
    if (wired != null) return "Проводные наушники" to wired.type
    return "Динамик телефона" to AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
}

/* ---------- Процессоры ---------- */

private fun isLinearPcm(encoding: Int) = encoding == C.ENCODING_PCM_8BIT ||
    encoding == C.ENCODING_PCM_16BIT || encoding == C.ENCODING_PCM_24BIT ||
    encoding == C.ENCODING_PCM_32BIT || encoding == C.ENCODING_PCM_FLOAT

/** Любой PCM → 32 float. */
private class ToFloatProcessor : BaseAudioProcessor() {
    private var warned = false

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        logged("ToFloat.configure $inputAudioFormat") {
            if (!isLinearPcm(inputAudioFormat.encoding)) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
            AudioProcessor.AudioFormat(inputAudioFormat.sampleRate, inputAudioFormat.channelCount, C.ENCODING_PCM_FLOAT)
        }

    override fun queueInput(inputBuffer: ByteBuffer) {
        logged("ToFloat.queueInput") {
            val enc = inputAudioFormat.encoding
            val width = when (enc) {
                C.ENCODING_PCM_8BIT -> 1
                C.ENCODING_PCM_16BIT -> 2
                C.ENCODING_PCM_24BIT -> 3
                else -> 4
            }
            val inBuf = inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
            val samples = inBuf.remaining() / width
            val out = replaceOutputBuffer(samples * 4)
            var at = inBuf.position()
            for (i in 0 until samples) {
                val v = when (enc) {
                    C.ENCODING_PCM_8BIT -> ((inBuf.get(at).toInt() and 255) - 128) / 128f
                    C.ENCODING_PCM_16BIT -> inBuf.getShort(at) / 32768f
                    C.ENCODING_PCM_24BIT -> ((inBuf.get(at + 2).toInt() shl 16) or
                        ((inBuf.get(at + 1).toInt() and 255) shl 8) or (inBuf.get(at).toInt() and 255)) / 8388608f
                    C.ENCODING_PCM_32BIT -> (inBuf.getInt(at) / 2147483648.0).toFloat()
                    else -> {
                        val f = inBuf.getFloat(at)
                        // Настоящий float PCM лежит около ±1. NaN и огромные числа — это не float.
                        if (abs(f) <= 16f) {
                            f
                        } else {
                            if (!warned) {
                                warned = true
                                Log.e(TAG, "Декодер объявил float, но данные не похожи на float: $inputAudioFormat")
                            }
                            0f
                        }
                    }
                }
                out.putFloat(v)
                at += width
            }
            // Неполный хвост (меньше одного отсчёта) тоже считается прочитанным, иначе тракт зависнет.
            inBuf.position(inBuf.limit())
            out.flip()
        }
    }
}

/** Пропускает звук мимо эквалайзера и эффектов, если «Обработка» выключена. Переключение на лету. */
private class DspGate(
    private val inner: AudioProcessor,
    /** true — это эквалайзер, тон или пространство: отключается и по «Без экв./тона». */
    private val tone: Boolean = false,
) : BaseAudioProcessor() {
    private var innerActive = false
    private var bypassed = false
    /** Конец потока уже передан внутрь. */
    private var ending = false
    private val name = inner.javaClass.simpleName

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        logged("DspGate($name).configure $inputAudioFormat") {
            val out = inner.configure(inputAudioFormat)
            innerActive = inner.isActive
            // Если формат меняется внутри (например, каналы), обход невозможен: процессор работает всегда.
            if (innerActive && out != inputAudioFormat) out else inputAudioFormat
        }

    override fun queueInput(inputBuffer: ByteBuffer) {
        logged("DspGate($name).queueInput") {
            val size = inputBuffer.remaining()
            if (size == 0) return
            if (!innerActive || ((!SoundStore.dsp || (tone && SoundStore.noEq)) && outputAudioFormat == inputAudioFormat)) {
                bypassed = true
                replaceOutputBuffer(size).put(inputBuffer).flip()
                return
            }
            if (bypassed) {
                // После обхода внутри остались старые отсчёты и состояние фильтров.
                inner.flush()
                bypassed = false
            }
            inner.queueInput(inputBuffer)
            forwardInner()
        }
    }

    private fun forwardInner() {
        val produced = inner.output
        if (!produced.hasRemaining()) return
        replaceOutputBuffer(produced.remaining()).put(produced).flip()
    }

    override fun onQueueEndOfStream() {
        logged("DspGate($name).endOfStream") {
            // AudioProcessingPipeline повторяет этот вызов на каждом проходе: без защиты
            // выход снова становится «непустым», и процессор никогда не сообщает isEnded().
            if (ending) return
            ending = true
            if (innerActive && !bypassed) {
                inner.queueEndOfStream()
                // Забираем хвост эффекта, чтобы он не остался в синглтоне до следующего трека.
                forwardInner()
            }
        }
    }

    override fun onFlush() {
        logged("DspGate($name).flush") {
            // Всегда: синглтон должен принять новый формат и очистить буферы, даже если неактивен.
            inner.flush()
            bypassed = false
            ending = false
        }
    }

    override fun onReset() {
        logged("DspGate($name).reset") {
            inner.reset()
            innerActive = false
            bypassed = false
            ending = false
        }
    }
}

/** Ресемплер: окно Кайзера, многофазная таблица, точный шаг без накопления ошибки. */
private class ResampleProcessor(private val target: Int) : BaseAudioProcessor() {
    private var inRate = 0
    private var channels = 0
    private var half = 0
    private var table = FloatArray(0)
    private var kernel = FloatArray(0)
    private var hist = FloatArray(0)
    private var frames = 0
    private var pos = 0L
    private var num = 0L
    private var ending = false

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        logged("Resample.configure $inputAudioFormat -> $target") {
            if (inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
            if (target <= 0 || target == inputAudioFormat.sampleRate) {
                AudioProcessor.AudioFormat.NOT_SET
            } else {
                inRate = inputAudioFormat.sampleRate
                channels = inputAudioFormat.channelCount
                buildTable()
                AudioProcessor.AudioFormat(target, channels, C.ENCODING_PCM_FLOAT)
            }
        }

    private fun buildTable() {
        val fc = min(1.0, target.toDouble() / inRate) * 0.955
        half = min(64, ceil(24 / min(1.0, target.toDouble() / inRate)).toInt())
        val taps = half * 2
        val beta = 8.6
        val i0b = bessel(beta)
        table = FloatArray((PHASES + 1) * taps)
        for (p in 0..PHASES) {
            val frac = p.toDouble() / PHASES
            var sum = 0.0
            for (k in 0 until taps) {
                val x = (k - half + 1) - frac
                val s = if (x == 0.0) fc else sin(PI * fc * x) / (PI * x)
                val r = x / half
                val w = if (kotlin.math.abs(r) >= 1.0) 0.0 else bessel(beta * sqrt(1 - r * r)) / i0b
                val h = s * w
                table[p * taps + k] = h.toFloat()
                sum += h
            }
            // Нормировка: без изменения громкости на постоянном сигнале.
            if (sum != 0.0) for (k in 0 until taps) table[p * taps + k] = (table[p * taps + k] / sum).toFloat()
        }
    }

    private fun bessel(x: Double): Double {
        var sum = 1.0
        var term = 1.0
        val q = x * x / 4
        for (k in 1..40) {
            term *= q / (k * k)
            sum += term
            if (term < 1e-12 * sum) break
        }
        return sum
    }

    private fun resetState() {
        val pre = half - 1
        hist = FloatArray(max(4096, pre * 2) * channels)
        frames = pre
        pos = (pre).toLong()
        num = 0
    }

    override fun onFlush() {
        logged("Resample.flush") {
            ending = false
            if (inRate > 0) resetState()
        }
    }

    override fun onReset() {
        hist = FloatArray(0)
        frames = 0
        inRate = 0
        ending = false
    }

    private fun append(src: ByteBuffer?, zeros: Int) {
        val add = (src?.remaining() ?: 0) / (4 * channels) + zeros
        if ((frames + add) * channels > hist.size) {
            hist = hist.copyOf(max(hist.size * 2, (frames + add) * channels + 1024))
        }
        var at = frames * channels
        if (src != null) {
            val b = src.order(ByteOrder.LITTLE_ENDIAN)
            val n = b.remaining() / 4
            for (i in 0 until n) hist[at++] = b.float
        }
        for (i in 0 until zeros * channels) hist[at++] = 0f
        frames += add
    }

    private fun produce() {
        val taps = half * 2
        if (kernel.size < taps) kernel = FloatArray(taps)
        val last = frames - half - 1 // нужен x[pos + half]
        if (pos > last) {
            replaceOutputBuffer(0).flip()
            return
        }
        val est = (((last - pos + 1) * target) / inRate + 2).toInt()
        val out = replaceOutputBuffer(est * channels * 4)
        var written = 0
        while (pos <= last && written < est) {
            val phaseF = num.toDouble() * PHASES / target
            val p = phaseF.toInt()
            val t = (phaseF - p).toFloat()
            val base = ((pos - half + 1) * channels).toInt()
            val r0 = p * taps
            val r1 = r0 + taps
            val h = kernel
            for (k in 0 until taps) h[k] = table[r0 + k] + (table[r1 + k] - table[r0 + k]) * t
            for (ch in 0 until channels) {
                var acc = 0f
                var idx = base + ch
                for (k in 0 until taps) {
                    acc += hist[idx] * h[k]
                    idx += channels
                }
                out.putFloat(acc)
            }
            written++
            num += inRate
            while (num >= target) {
                num -= target
                pos++
            }
        }
        out.flip()
        // Убираем то, что уже не нужно для истории.
        val drop = (pos - half + 1).toInt()
        if (drop > 0) {
            System.arraycopy(hist, drop * channels, hist, 0, (frames - drop) * channels)
            frames -= drop
            pos -= drop
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        logged("Resample.queueInput") {
            if (!inputBuffer.hasRemaining()) return
            if (hist.isEmpty()) resetState()
            append(inputBuffer, 0)
            inputBuffer.position(inputBuffer.limit())
            produce()
        }
    }

    override fun onQueueEndOfStream() {
        logged("Resample.endOfStream") {
            if (ending || hist.isEmpty()) return
            ending = true
            append(null, half)
            produce()
        }
    }

    companion object {
        private const val PHASES = 256
    }
}

/**
 * Программная громкость в цифровом тракте (DVC или запас «Без DVC»), с плавным переходом.
 * При включённом DVC пиковый лимитер не даёт сигналу выйти за 0 дБFS: ниже порога звук не меняется.
 */
private class DvcProcessor : BaseAudioProcessor() {
    private var last = -1f
    private var limit = 1f
    private var frame = FloatArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        logged("Dvc.configure $inputAudioFormat") {
            if (inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
            inputAudioFormat
        }

    override fun queueInput(inputBuffer: ByteBuffer) {
        logged("Dvc.queueInput") {
            val size = inputBuffer.remaining()
            if (size == 0) return
            val goal = SoundStore.gain()
            if (last < 0f) last = goal
            val out = replaceOutputBuffer(size)
            val limiting = SoundStore.dvc
            if (!limiting) limit = 1f
            if (!limiting && goal == 1f && last == 1f) {
                out.put(inputBuffer).flip()
                return
            }
            val ch = inputAudioFormat.channelCount
            val b = inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
            val framesN = size / (4 * ch)
            val step = (goal - last) / max(1, framesN)
            var g = last
            if (frame.size < ch) frame = FloatArray(ch)
            // Восстановление после пика примерно за 80 мс.
            val release = 1f / (0.08f * inputAudioFormat.sampleRate)
            for (f in 0 until framesN) {
                g += step
                var peak = 0f
                for (c in 0 until ch) {
                    val v = b.float * g
                    frame[c] = v
                    if (abs(v) > peak) peak = abs(v)
                }
                if (limiting) {
                    limit += (1f - limit) * release
                    if (peak * limit > 1f) limit = 1f / peak
                }
                for (c in 0 until ch) out.putFloat(frame[c] * limit)
            }
            // Хвост, если размер не кратен кадру.
            while (b.hasRemaining()) out.put(b.get())
            last = goal
            out.flip()
        }
    }

    override fun onFlush() {
        limit = 1f
    }

    override fun onReset() {
        last = -1f
        limit = 1f
    }
}

/** Выход: 16 бит и 24 бит с TPDF-дизерингом, 32 бит целые; float остаётся float. */
private class OutputProcessor(private val bits: String) : BaseAudioProcessor() {
    private var seed = 0x1234567

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        logged("Output.configure $inputAudioFormat -> $bits") {
            if (inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
            val enc = when (bits) {
                "16" -> C.ENCODING_PCM_16BIT
                "24" -> C.ENCODING_PCM_24BIT
                "32" -> C.ENCODING_PCM_32BIT
                else -> C.ENCODING_INVALID
            }
            if (enc == C.ENCODING_INVALID) AudioProcessor.AudioFormat.NOT_SET
            else AudioProcessor.AudioFormat(inputAudioFormat.sampleRate, inputAudioFormat.channelCount, enc)
        }

    private fun rnd(): Float {
        seed = seed * 1103515245 + 12345
        return ((seed ushr 8) and 0xFFFF) / 65536f
    }

    /** NaN от фильтров заменяется тишиной: roundToInt() на NaN бросает IllegalArgumentException. */
    private fun sample(b: ByteBuffer): Float {
        val v = b.float
        return if (v.isNaN()) 0f else v
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        logged("Output.queueInput") {
            val b = inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
            val n = b.remaining() / 4
            when (bits) {
                "16" -> {
                    val out = replaceOutputBuffer(n * 2)
                    for (i in 0 until n) {
                        val v = (sample(b) * 32767f + rnd() - rnd()).coerceIn(-32768f, 32767f).roundToInt()
                        out.putShort(v.toShort())
                    }
                    out.flip()
                }
                "24" -> {
                    val out = replaceOutputBuffer(n * 3)
                    for (i in 0 until n) {
                        val v = (sample(b) * 8388607f + rnd() - rnd()).coerceIn(-8388608f, 8388607f).roundToInt()
                        out.put(v.toByte())
                        out.put((v shr 8).toByte())
                        out.put((v shr 16).toByte())
                    }
                    out.flip()
                }
                else -> {
                    val out = replaceOutputBuffer(n * 4)
                    for (i in 0 until n) {
                        val f = sample(b).coerceIn(-1f, 1f)
                        // Множитель 2^31: 16 и 24 бит переносятся в 32 бит точно; roundToInt() ограничивает +1.0.
                        out.putInt((f * 2147483648.0).roundToInt())
                    }
                    out.flip()
                }
            }
            b.position(b.limit())
        }
    }
}

/* ---------- Hi-Res прямой вывод: AudioTrack 24/32 бит целые ---------- */

/**
 * Свой AudioTrack с целыми 24/32 бит. Samsung и другие прошивки открывают для такого трека
 * прямой Hi-Res выход в обход микшера: системные эффекты (Dolby Atmos) блокируются, как в Poweramp.
 */
private class DirectPcmSink : AudioSink {
    private var listener: AudioSink.Listener? = null
    private var track: AudioTrack? = null
    private var format: Format? = null
    private var pending: Format? = null
    private var rate = 0
    private var frameSize = 0
    private var writtenBytes = 0L
    private var startUs = C.TIME_UNSET
    private var needsSync = false
    private var playing = false
    private var stopped = false
    private var wraps = 0L
    private var lastHead = 0L
    private var lastPosUs = 0L
    /** Доигрывание после stop(): сыгранные кадры и момент начала отсчёта (0 = на паузе). */
    private var drainFrames = 0L
    private var drainFromNanos = 0L
    private val stamp = AudioTimestamp()
    private var params = PlaybackParameters.DEFAULT
    private var volume = 1f
    private var attributes = AudioAttributes.DEFAULT
    private var sessionId = C.AUDIO_SESSION_ID_UNSET
    private var skipSilence = false
    private var preferred: AudioDeviceInfo? = null

    private val written get() = if (frameSize == 0) 0L else writtenBytes / frameSize

    override fun setListener(listener: AudioSink.Listener) {
        this.listener = listener
    }

    override fun supportsFormat(format: Format) = getFormatSupport(format) != AudioSink.SINK_FORMAT_UNSUPPORTED

    override fun getFormatSupport(format: Format): Int =
        if (format.sampleMimeType == MimeTypes.AUDIO_RAW &&
            (format.pcmEncoding == C.ENCODING_PCM_24BIT || format.pcmEncoding == C.ENCODING_PCM_32BIT)
        ) AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY else AudioSink.SINK_FORMAT_UNSUPPORTED

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        val cur = format
        pending = if (cur != null && track != null && same(cur, inputFormat)) null else inputFormat
        if (track == null) {
            format = inputFormat
            pending = null
        }
    }

    private fun same(a: Format, b: Format) =
        a.sampleRate == b.sampleRate && a.channelCount == b.channelCount && a.pcmEncoding == b.pcmEncoding

    private fun build(f: Format): AudioTrack {
        val t = createTrack(f.sampleRate, f.channelCount, f.pcmEncoding, attributes, sessionId)
            ?: throw AudioSink.InitializationException(
                AudioTrack.STATE_UNINITIALIZED, f.sampleRate, channelMask(f.channelCount), 0, f, false, null,
            )
        rate = f.sampleRate
        frameSize = f.channelCount * (if (f.pcmEncoding == C.ENCODING_PCM_24BIT) 3 else 4)
        writtenBytes = 0
        wraps = 0
        lastHead = 0
        stopped = false
        t.setVolume(volume)
        applyParams(t)
        preferred?.let { t.preferredDevice = it }
        SoundStore.onTrack(t)
        return t
    }

    private fun applyParams(t: AudioTrack) {
        if (params == PlaybackParameters.DEFAULT) return
        runCatching { t.playbackParams = PlaybackParams().setSpeed(params.speed).setPitch(params.pitch) }
    }

    private fun played(): Long {
        val t = track ?: return 0
        if (stopped) return drained()
        val head = t.playbackHeadPosition.toLong() and 0xFFFFFFFFL
        if (head < lastHead && lastHead - head > 0x7FFFFFFFL) wraps += 1L shl 32
        lastHead = head
        return wraps + head
    }

    /**
     * После stop() playbackHeadPosition обычного трека возвращает 0, поэтому остаток буфера
     * считается по времени. Иначе конец трека не наступает и STATE_ENDED не приходит.
     */
    private fun drained(): Long {
        if (drainFromNanos == 0L) return min(drainFrames, written)
        val extra = ((System.nanoTime() - drainFromNanos) * rate.toDouble() * params.speed / 1e9).toLong()
        return min(drainFrames + extra, written)
    }

    private fun stopAndDrain(t: AudioTrack) {
        if (stopped) return
        drainFrames = played()
        drainFromNanos = if (playing) System.nanoTime() else 0L
        runCatching { t.stop() }
        stopped = true
    }

    private fun framesToUs(frames: Long) = if (rate == 0) 0L else frames * 1_000_000L / rate

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val t = track ?: return AudioSink.CURRENT_POSITION_NOT_SET
        if (startUs == C.TIME_UNSET) return AudioSink.CURRENT_POSITION_NOT_SET
        var frames = played()
        if (playing && t.playState == AudioTrack.PLAYSTATE_PLAYING && t.getTimestamp(stamp)) {
            val est = stamp.framePosition +
                ((System.nanoTime() - stamp.nanoTime) * rate.toDouble() * params.speed / 1e9).toLong()
            if (abs(est - frames) < rate / 2) frames = est
        }
        frames = frames.coerceIn(0, written)
        val pos = startUs + framesToUs(frames)
        if (pos < lastPosUs && lastPosUs - pos < 100_000) return lastPosUs
        lastPosUs = pos
        return pos
    }

    override fun play() {
        playing = true
        if (stopped && drainFromNanos == 0L) drainFromNanos = System.nanoTime()
        runCatching { track?.play() }
    }

    override fun handleDiscontinuity() {
        needsSync = true
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        // Новый формат между треками: доигрываем старый трек и только потом открываем новый.
        val next = pending
        if (next != null) {
            val t = track
            if (t != null) {
                stopAndDrain(t)
                if (played() < written) return false
                releaseTrack()
            }
            format = next
            pending = null
            startUs = C.TIME_UNSET
        }
        // Данные после конца потока: дожидаемся остатка и открываем новый трек.
        if (stopped) {
            if (played() < written) return false
            releaseTrack()
            startUs = C.TIME_UNSET
        }
        var t = track
        if (t == null) {
            val f = format ?: return false
            t = build(f)
            track = t
            startUs = C.TIME_UNSET
            if (playing) runCatching { t.play() }
        }
        if (startUs == C.TIME_UNSET) {
            startUs = presentationTimeUs
            lastPosUs = 0
        } else if (needsSync) {
            startUs = presentationTimeUs - framesToUs(written)
            needsSync = false
        } else {
            val expected = startUs + framesToUs(written)
            if (abs(expected - presentationTimeUs) > 200_000) {
                startUs += presentationTimeUs - expected
                listener?.onPositionDiscontinuity()
            }
        }
        if (!buffer.hasRemaining()) return true
        val r = t.write(buffer, buffer.remaining(), AudioTrack.WRITE_NON_BLOCKING)
        if (r < 0) {
            throw AudioSink.WriteException(r, format ?: Format.Builder().build(), r == AudioTrack.ERROR_DEAD_OBJECT)
        }
        writtenBytes += r
        return !buffer.hasRemaining()
    }

    override fun playToEndOfStream() {
        val t = track ?: return
        stopAndDrain(t)
    }

    override fun isEnded(): Boolean = track == null || (stopped && played() >= written)

    override fun hasPendingData(): Boolean = track != null && played() < written

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        params = playbackParameters
        track?.let { applyParams(it) }
    }

    override fun getPlaybackParameters(): PlaybackParameters = params

    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) {
        skipSilence = skipSilenceEnabled
    }

    override fun getSkipSilenceEnabled() = skipSilence

    override fun setAudioAttributes(audioAttributes: AudioAttributes) {
        attributes = audioAttributes
    }

    override fun getAudioAttributes(): AudioAttributes = attributes

    override fun setAudioSessionId(audioSessionId: Int) {
        sessionId = audioSessionId
    }

    override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) {}

    override fun setPreferredDevice(audioDeviceInfo: AudioDeviceInfo?) {
        preferred = audioDeviceInfo
        track?.preferredDevice = audioDeviceInfo
    }

    override fun enableTunnelingV21() {}

    override fun disableTunneling() {}

    override fun setVolume(volume: Float) {
        this.volume = volume
        track?.setVolume(volume)
    }

    override fun pause() {
        if (stopped && drainFromNanos != 0L) {
            drainFrames = drained()
            drainFromNanos = 0L
        }
        playing = false
        runCatching { track?.pause() }
    }

    private fun releaseTrack() {
        val t = track ?: return
        track = null
        writtenBytes = 0
        wraps = 0
        lastHead = 0
        stopped = false
        // Освобождение может занять время: не держим поток воспроизведения.
        Thread {
            runCatching {
                t.pause()
                t.flush()
            }
            t.release()
        }.start()
    }

    override fun flush() {
        releaseTrack()
        pending?.let { format = it }
        pending = null
        startUs = C.TIME_UNSET
        needsSync = false
        lastPosUs = 0
    }

    override fun reset() {
        flush()
        format = null
    }

    override fun release() {
        reset()
    }

    companion object {
        fun channelMask(channels: Int) = when (channels) {
            1 -> AudioFormat.CHANNEL_OUT_MONO
            2 -> AudioFormat.CHANNEL_OUT_STEREO
            else -> Util.getAudioTrackChannelConfig(channels)
        }

        fun androidEncoding(pcm: Int) = if (pcm == C.ENCODING_PCM_24BIT) AudioFormat.ENCODING_PCM_24BIT_PACKED else AudioFormat.ENCODING_PCM_32BIT

        /** AudioTrack c целым PCM; null, если прошивка не открывает такой формат. */
        fun createTrack(rate: Int, channels: Int, pcm: Int, attrs: AudioAttributes, session: Int): AudioTrack? {
            if (Build.VERSION.SDK_INT < 31) return null
            val mask = channelMask(channels)
            val enc = androidEncoding(pcm)
            val min = AudioTrack.getMinBufferSize(rate, mask, enc)
            if (min <= 0) return null
            val frame = channels * (if (pcm == C.ENCODING_PCM_24BIT) 3 else 4)
            val size = max(min * 2, rate / 4 * frame)
            return runCatching {
                val b = AudioTrack.Builder()
                    .setAudioAttributes(attrs.audioAttributesV21.audioAttributes)
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(mask).setEncoding(enc).build())
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(size)
                if (session != C.AUDIO_SESSION_ID_UNSET) b.setSessionId(session)
                val t = b.build()
                if (t.state != AudioTrack.STATE_INITIALIZED) {
                    t.release()
                    null
                } else t
            }.getOrNull()
        }

        /** Проверка перед выбором пути: трек действительно создаётся и сразу освобождается. */
        fun probe(rate: Int, channels: Int, pcm: Int): Boolean {
            val t = createTrack(rate, channels, pcm, AudioAttributes.DEFAULT, C.AUDIO_SESSION_ID_UNSET) ?: return false
            t.release()
            return true
        }
    }
}

/* ---------- Выход ---------- */

/**
 * Свой тракт перед выводом: float → обработка → ресемплер → DVC → 16/24/32 бит или float.
 * 16 бит и float идут в DefaultAudioSink (через микшер Android, эффекты системы работают),
 * 24/32 бит целые — в DirectPcmSink (прямой Hi-Res вывод).
 */
class HiResSink(private val std: AudioSink) : AudioSink {
    private val direct: AudioSink = DirectPcmSink()
    private var out: AudioSink = std
    private var listener: AudioSink.Listener? = null
    private var playing = false
    private var pipeline: AudioProcessingPipeline? = null
    private var inputFormat: Format? = null
    private var outFormat: AudioProcessor.AudioFormat? = null
    private var configKey = ""
    private var version = -1
    private var pending: ByteBuffer? = null
    private var pendingPts = 0L
    private var lastPts = 0L
    private var eosQueued = false
    /** В тракт после последнего flush уже подавались данные. */
    private var hasInput = false
    private var size = 0
    private var outChannels: IntArray? = null
    /** Новая конфигурация, которая ждёт, пока доиграет буфер старой. */
    private var deferred: Config? = null

    /** Атрибуты от плеера и те, что реально переданы в выходы. */
    private var playerAttributes: AudioAttributes? = null
    private var appliedAttributes: AudioAttributes? = null
    /** Последняя громкость плеера без приглушения. */
    private var fullVolume = 1f

    private class Config(val format: Format, val bufferSize: Int, val outputChannels: IntArray?)

    override fun setListener(listener: AudioSink.Listener) {
        this.listener = listener
        direct.setListener(listener)
        std.setListener(object : AudioSink.Listener by listener {
            override fun onAudioTrackInitialized(audioTrackConfig: AudioSink.AudioTrackConfig) {
                SoundStore.onStdTrack(audioTrackConfig)
                listener.onAudioTrackInitialized(audioTrackConfig)
            }

            override fun onAudioTrackReleased(audioTrackConfig: AudioSink.AudioTrackConfig) {
                listener.onAudioTrackReleased(audioTrackConfig)
            }

            override fun onPositionAdvancing(playoutStartSystemTimeMs: Long) {
                listener.onPositionAdvancing(playoutStartSystemTimeMs)
            }

            override fun onAudioSinkError(audioSinkError: Exception) {
                listener.onAudioSinkError(audioSinkError)
            }

            override fun onAudioCapabilitiesChanged() {
                listener.onAudioCapabilitiesChanged()
            }

            override fun onOffloadBufferEmptying() {
                listener.onOffloadBufferEmptying()
            }

            override fun onOffloadBufferFull() {
                listener.onOffloadBufferFull()
            }

            override fun onSilenceSkipped() {
                listener.onSilenceSkipped()
            }
        })
    }

    override fun setPlayerId(playerId: PlayerId?) {
        std.setPlayerId(playerId)
        direct.setPlayerId(playerId)
    }

    override fun setClock(clock: Clock) {
        std.setClock(clock)
        direct.setClock(clock)
    }

    override fun supportsFormat(format: Format): Boolean = getFormatSupport(format) != AudioSink.SINK_FORMAT_UNSUPPORTED

    override fun getFormatSupport(format: Format): Int {
        if (format.sampleMimeType == MimeTypes.AUDIO_RAW && isLinearPcm(format.pcmEncoding)) {
            // Для float нельзя отвечать DIRECTLY: тогда Media3 просит декодер выдавать float,
            // а некоторые декодеры объявляют float и пишут 16 бит (скорость x2 и скрежет).
            return if (format.pcmEncoding == C.ENCODING_PCM_FLOAT) {
                AudioSink.SINK_FORMAT_SUPPORTED_WITH_TRANSCODING
            } else {
                AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
            }
        }
        return std.getFormatSupport(format)
    }

    override fun getFormatOffloadSupport(format: Format): AudioOffloadSupport = std.getFormatOffloadSupport(format)

    private data class Plan(val rate: Int, val bits: String, val dsp: Boolean, val direct: Boolean, val note: String)

    /** Что реально откроется: частота, разрядность и путь (с учётом USB Bit-perfect и прошивки). */
    private fun plan(f: Format): Plan {
        val usb = SoundStore.usbMode
        if (usb == "bitperfect" && UsbHiRes.connected) {
            val bp = UsbHiRes.prepareBitPerfect(f.sampleRate)
            if (bp != null) {
                val directOk = (bp.second == "24" || bp.second == "32") && DirectPcmSink.probe(bp.first, f.channelCount, pcmOf(bp.second))
                if (bp.second == "16" || bp.second == "float" || directOk) {
                    return Plan(if (bp.first == f.sampleRate) 0 else bp.first, bp.second, false, directOk, "Bit-perfect")
                }
            }
        } else if (usb == "hires" && UsbHiRes.connected) {
            UsbHiRes.prepareHiRes(f.sampleRate)
        }
        val rate = SoundStore.effectiveRate()
        val bits = SoundStore.bits
        val outRate = if (rate == 0) f.sampleRate else rate
        if (bits == "24" || bits == "32") {
            if (DirectPcmSink.probe(outRate, f.channelCount, pcmOf(bits))) {
                return Plan(rate, bits, true, true, "Обход микшера зависит от прошивки")
            }
            // Прошивка не открывает целый PCM: остаётся float без потерь.
            return Plan(rate, "float", true, false, "Hi-Res ${bits} бит недоступен — float")
        }
        return Plan(rate, bits, true, false, "")
    }

    private fun pcmOf(bits: String) = if (bits == "24") C.ENCODING_PCM_24BIT else C.ENCODING_PCM_32BIT

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long =
        logged("HiResSink.getCurrentPositionUs") { out.getCurrentPositionUs(sourceEnded) }

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        logged("HiResSink.configure $inputFormat") {
            val next = Config(inputFormat, specifiedBufferSize, outputChannels)
            // Пока выход не принял буфер, его нельзя заменить другим: DefaultAudioSink проверяет это
            // и бросает IllegalArgumentException (ERROR_CODE_FAILED_RUNTIME_CHECK).
            if (pipeline != null && (hasInput || pending != null)) {
                deferred = next
                return
            }
            applyConfig(next)
            deferred = null
        }
    }

    private fun isPcm(f: Format) = f.sampleMimeType == MimeTypes.AUDIO_RAW && isLinearPcm(f.pcmEncoding)

    /** Вызывается только тогда, когда за старым трактом не осталось непринятых буферов. */
    private fun applyConfig(config: Config) {
        val input = config.format
        size = config.bufferSize
        outChannels = config.outputChannels
        if (!isPcm(input)) {
            SoundStore.bitPerfect = false
            SoundStore.trackNote = ""
            dropPipeline()
            clearState()
            switchTo(std)
            SoundStore.inputInfo = input.sampleMimeType ?: ""
            std.configure(input, config.bufferSize, config.outputChannels)
            return
        }
        SoundStore.onInputRate(input.sampleRate)
        val newVersion = SoundStore.formatVersion
        val plan = plan(input)
        SoundStore.bitPerfect = plan.note == "Bit-perfect"
        Log.i(TAG, "configure: вход $input, план $plan")
        val k = "${input.sampleRate}/${input.channelCount}/${input.pcmEncoding}/$plan"
        val current = pipeline
        val previous = outFormat
        val outFmt: AudioProcessor.AudioFormat
        if (current != null && previous != null && k == configKey) {
            // Тот же тракт: без flush сохраняется бесшовный переход. После конца потока flush обязателен.
            if (eosQueued) current.flush()
            outFmt = previous
        } else {
            dropPipeline()
            val list = ImmutableList.builder<AudioProcessor>().add(ToFloatProcessor())
            if (plan.dsp) list.add(DspGate(VocalProcessor), DspGate(EqProcessor, true), DspGate(SpatialAudioProcessor, true))
            list.add(ResampleProcessor(plan.rate))
            if (plan.dsp) list.add(DvcProcessor())
            list.add(OutputProcessor(plan.bits))
            val created = AudioProcessingPipeline(list.build())
            outFmt = try {
                created.configure(AudioProcessor.AudioFormat(input.sampleRate, input.channelCount, input.pcmEncoding))
            } catch (e: AudioProcessor.UnhandledAudioFormatException) {
                Log.e(TAG, "HiResSink: формат не поддержан $input", e)
                created.reset()
                throw AudioSink.ConfigurationException(e, input)
            }
            created.flush()
            pipeline = created
            outFormat = outFmt
            configKey = k
        }
        inputFormat = input
        version = newVersion
        clearState()

        val ratio = outFmt.sampleRate.toDouble() / input.sampleRate
        val trims = outFmt.encoding == C.ENCODING_PCM_16BIT
        val next = input.buildUpon()
            .setPcmEncoding(outFmt.encoding)
            .setSampleRate(outFmt.sampleRate)
            .setChannelCount(outFmt.channelCount)
            // Задержку кодера обрезает только 16-битный путь DefaultAudioSink, с учётом новой частоты.
            .setEncoderDelay(if (trims) (input.encoderDelay * ratio).roundToInt() else 0)
            .setEncoderPadding(if (trims) (input.encoderPadding * ratio).roundToInt() else 0)
            .build()
        SoundStore.inputInfo = describe(input.sampleRate, input.pcmEncoding, input.channelCount)
        SoundStore.outputInfo = describe(outFmt.sampleRate, outFmt.encoding, outFmt.channelCount)
        SoundStore.trackNote = plan.note
        val target = if (plan.direct) direct else std
        switchTo(target)
        target.configure(next, config.bufferSize, if (outFmt.channelCount == input.channelCount) config.outputChannels else null)
    }

    private fun dropPipeline() {
        val old = pipeline
        pipeline = null
        inputFormat = null
        outFormat = null
        configKey = ""
        old?.reset()
    }

    private fun clearState() {
        pending = null
        eosQueued = false
        hasInput = false
    }

    /** true — отложенной конфигурации нет или она уже применена. */
    private fun applyDeferred(): Boolean {
        val next = deferred ?: return true
        val p = pipeline
        if (p != null) {
            val old = inputFormat
            val gapless = old != null && isPcm(next.format) && version == SoundStore.formatVersion &&
                old.sampleRate == next.format.sampleRate && old.channelCount == next.format.channelCount &&
                old.pcmEncoding == next.format.pcmEncoding
            // Тракт будет меняться: сначала забираем из него хвост.
            if (!gapless && p.isOperational && !eosQueued) {
                p.queueEndOfStream()
                eosQueued = true
            }
            if (!drain()) return false
        }
        try {
            applyConfig(next)
        } catch (e: AudioSink.ConfigurationException) {
            // Из handleBuffer() Media3 ожидает InitializationException, а не ConfigurationException.
            throw AudioSink.InitializationException(
                AudioTrack.STATE_UNINITIALIZED, next.format.sampleRate, DirectPcmSink.channelMask(next.format.channelCount),
                0, next.format, false, e,
            )
        }
        deferred = null
        return true
    }

    private fun switchTo(target: AudioSink) {
        if (target === out) return
        out.reset()
        out = target
        if (playing) out.play()
    }

    /**
     * Отдаёт выход тракта в AudioSink. Буфер остаётся в pending, пока handleBuffer() не вернёт true,
     * даже если все байты из него уже прочитаны.
     */
    private fun drain(): Boolean {
        val p = pipeline ?: return true
        while (true) {
            var buf = pending
            if (buf == null) {
                buf = p.output
                if (!buf.hasRemaining()) return true
                pending = buf
                pendingPts = lastPts
            }
            if (!out.handleBuffer(buf, pendingPts, 1)) return false
            pending = null
            // Выход сообщил об успехе, но прочитал не всё: дописываем остаток следующим вызовом.
            if (buf.hasRemaining()) {
                pending = buf
                return false
            }
        }
    }

    override fun play() {
        logged("HiResSink.play") {
            playing = true
            out.play()
        }
    }

    override fun handleDiscontinuity() {
        logged("HiResSink.handleDiscontinuity") { out.handleDiscontinuity() }
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean =
        logged("HiResSink.handleBuffer pts=$presentationTimeUs") {
            process(buffer, presentationTimeUs, encodedAccessUnitCount)
        }

    private fun process(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        applyAttributes()
        if (!applyDeferred()) return false
        val p = pipeline
        val input = inputFormat
        if (p == null || input == null) return out.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        // Настройки изменились: тракт пересобирается после того, как выход примет всё старое.
        if (version != SoundStore.formatVersion && buffer.hasRemaining()) {
            deferred = Config(input, size, outChannels)
            return false
        }
        if (!drain()) return false
        if (!p.isOperational) return out.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        if (buffer.hasRemaining()) {
            // Данные после конца потока: без flush тракт их не примет.
            if (eosQueued) {
                p.flush()
                eosQueued = false
            }
            lastPts = presentationTimeUs
            hasInput = true
            p.queueInput(buffer)
        }
        drain()
        return !buffer.hasRemaining()
    }

    override fun playToEndOfStream() {
        logged("HiResSink.playToEndOfStream") {
            if (!applyDeferred()) return
            val p = pipeline
            if (p != null && p.isOperational) {
                if (!eosQueued) {
                    p.queueEndOfStream()
                    eosQueued = true
                }
                // Конец потока проходит по процессорам за несколько проходов.
                var passes = 0
                do {
                    if (!drain()) return
                } while (!p.isEnded && ++passes < 32)
                if (!p.isEnded) return
            }
            out.playToEndOfStream()
        }
    }

    override fun isEnded(): Boolean = logged("HiResSink.isEnded") {
        val p = pipeline
        val mine = p == null || !p.isOperational || !eosQueued || (p.isEnded && pending == null)
        deferred == null && mine && out.isEnded()
    }

    override fun hasPendingData(): Boolean =
        logged("HiResSink.hasPendingData") { pending != null || deferred != null || out.hasPendingData() }

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        std.setPlaybackParameters(playbackParameters)
        direct.setPlaybackParameters(playbackParameters)
    }

    override fun getPlaybackParameters(): PlaybackParameters = std.playbackParameters

    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) {
        std.setSkipSilenceEnabled(skipSilenceEnabled)
        direct.setSkipSilenceEnabled(skipSilenceEnabled)
    }

    override fun getSkipSilenceEnabled(): Boolean = std.skipSilenceEnabled

    override fun setAudioAttributes(audioAttributes: AudioAttributes) {
        playerAttributes = audioAttributes
        applyAttributes()
    }

    /**
     * «Без понижения громкости»: трек с типом SPEECH Android не приглушает сам,
     * а передаёт событие плееру (его приглушение отменяет setVolume ниже).
     */
    private fun applyAttributes() {
        val source = playerAttributes ?: return
        val next = if (SoundStore.noDuck) {
            AudioAttributes.Builder()
                .setUsage(source.usage)
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                .setFlags(source.flags)
                .setAllowedCapturePolicy(source.allowedCapturePolicy)
                .build()
        } else {
            source
        }
        if (next == appliedAttributes) return
        val first = appliedAttributes == null
        appliedAttributes = next
        std.setAudioAttributes(next)
        direct.setAudioAttributes(next)
        // Прямой трек получает новые атрибуты только после пересоздания.
        if (!first && out === direct) direct.flush()
    }

    override fun getAudioAttributes(): AudioAttributes? = playerAttributes ?: std.audioAttributes

    override fun setAudioSessionId(audioSessionId: Int) {
        std.setAudioSessionId(audioSessionId)
        direct.setAudioSessionId(audioSessionId)
    }

    override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) = std.setAuxEffectInfo(auxEffectInfo)

    override fun setPreferredDevice(audioDeviceInfo: AudioDeviceInfo?) {
        std.setPreferredDevice(audioDeviceInfo)
        direct.setPreferredDevice(audioDeviceInfo)
    }

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) = std.setOutputStreamOffsetUs(outputStreamOffsetUs)

    override fun enableTunnelingV21() = std.enableTunnelingV21()

    override fun disableTunneling() = std.disableTunneling()

    override fun setOffloadMode(offloadMode: Int) = std.setOffloadMode(offloadMode)

    override fun setOffloadDelayPadding(delayInFrames: Int, paddingInFrames: Int) =
        std.setOffloadDelayPadding(delayInFrames, paddingInFrames)

    override fun setVolume(volume: Float) {
        // ExoPlayer приглушает себя, умножая громкость на 0.2: при «Без понижения» это пропускается.
        val ducking = fullVolume > 0f && abs(volume - fullVolume * 0.2f) < 0.0001f
        if (!ducking) fullVolume = volume
        val actual = if (ducking && SoundStore.noDuck) fullVolume else volume
        std.setVolume(actual)
        direct.setVolume(actual)
    }

    override fun pause() {
        playing = false
        out.pause()
    }

    override fun flush() {
        logged("HiResSink.flush") {
            pipeline?.flush()
            clearState()
            out.flush()
            val next = deferred ?: return
            // Плеер не вызовет configure() повторно: применяем ожидающий формат сейчас.
            try {
                applyConfig(next)
                deferred = null
            } catch (e: AudioSink.ConfigurationException) {
                // deferred остаётся: handleBuffer() повторит попытку и передаст ошибку плееру.
                Log.e(TAG, "HiResSink.flush: не удалось применить ${next.format}", e)
            }
        }
    }

    override fun reset() {
        logged("HiResSink.reset") {
            deferred = null
            dropPipeline()
            clearState()
            std.reset()
            direct.reset()
            out = std
        }
    }

    override fun release() {
        logged("HiResSink.release") {
            deferred = null
            dropPipeline()
            clearState()
            std.release()
            direct.release()
        }
    }
}

fun rateText(r: Int) = if (r % 1000 == 0) "${r / 1000} кГц" else String.format(java.util.Locale.US, "%.1f кГц", r / 1000f)

fun describe(rate: Int, encoding: Int, channels: Int): String {
    val bits = when (encoding) {
        C.ENCODING_PCM_8BIT -> "8 бит"
        C.ENCODING_PCM_16BIT -> "16 бит"
        C.ENCODING_PCM_24BIT -> "24 бит"
        C.ENCODING_PCM_32BIT -> "32 бит"
        C.ENCODING_PCM_FLOAT -> "32 float"
        else -> "?"
    }
    val ch = when (channels) {
        1 -> "моно"
        2 -> "стерео"
        else -> "$channels кан."
    }
    return "${rateText(rate)} · $bits · $ch"
}

/* ---------- USB ЦАП (Android 14+): Hi-Res и Bit-perfect ---------- */

object UsbHiRes {
    @Volatile var connected = false; private set
    @Volatile var bitPerfectAvailable = false; private set
    @Volatile var maxRate = 0; private set
    private var started = false
    private var lastKey = ""

    private val attrs: android.media.AudioAttributes by lazy {
        android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }

    fun supported() = Build.VERSION.SDK_INT >= 34

    fun start(context: Context) {
        if (started) return
        started = true
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                apply(context)
                SoundStore.onRouteChanged()
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                apply(context)
                SoundStore.onRouteChanged()
            }
        }, Handler(Looper.getMainLooper()))
        apply(context)
    }

    private fun am(): AudioManager? = SoundStore.context()?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private fun usbDevices(am: AudioManager) = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter {
        it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
    }

    /** Обновить состояние после смены настроек или подключения ЦАП. */
    @Synchronized
    fun apply(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val devices = usbDevices(am)
        connected = devices.isNotEmpty()
        lastKey = ""
        if (devices.isEmpty()) {
            SoundStore.usbInfo = ""
            bitPerfectAvailable = false
            maxRate = 0
            return
        }
        val dev = devices.first()
        if (!supported()) {
            SoundStore.usbInfo = dev.productName.toString()
            return
        }
        runCatching {
            val list = am.getSupportedMixerAttributes(dev)
            bitPerfectAvailable = list.any { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
            maxRate = list.maxOfOrNull { it.format.sampleRate } ?: 0
            val maxBits = list.maxOfOrNull { bitsOf(it.format.encoding) } ?: 16
            if (SoundStore.usbMode == "off" || list.isEmpty()) {
                devices.forEach { d -> runCatching { am.clearPreferredMixerAttributes(attrs, d) } }
            }
            val caps = if (maxRate > 0) " · до ${maxRate / 1000} кГц / $maxBits бит" else ""
            SoundStore.usbInfo = "${dev.productName}$caps"
            if (SoundStore.usbMode == "hires") prepareHiRes(SoundStore.lastInputRate)
        }.onFailure { SoundStore.usbInfo = dev.productName.toString() }
    }

    /** Hi-Res: ЦАП на выбранной частоте и разрядности (обработка и эффекты плеера работают). */
    @Synchronized
    fun prepareHiRes(inputRate: Int) {
        if (!supported()) return
        val am = am() ?: return
        val dev = usbDevices(am).firstOrNull() ?: return
        runCatching {
            val list = am.getSupportedMixerAttributes(dev).filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT }
            if (list.isEmpty()) return
            val wantRate = SoundStore.effectiveRate().takeIf { it > 0 } ?: inputRate.takeIf { it > 0 } ?: 48_000
            val wantEnc = encOf(SoundStore.bits)
            val key = "hires/$wantRate/$wantEnc/${dev.id}"
            if (key == lastKey) return
            val stereo = list.filter { it.format.channelCount == 2 }.ifEmpty { list }
            val sameRate = stereo.filter { it.format.sampleRate == wantRate }
            val pick = sameRate.firstOrNull { it.format.encoding == wantEnc }
                ?: sameRate.maxByOrNull { bitsOf(it.format.encoding) }
                ?: stereo.filter { it.format.sampleRate <= wantRate }.maxByOrNull { it.format.sampleRate * 100 + bitsOf(it.format.encoding) }
                ?: stereo.minBy { it.format.sampleRate }
            if (am.setPreferredMixerAttributes(attrs, dev, pick)) {
                lastKey = key
                SoundStore.usbInfo = "${dev.productName} · ЦАП ${rateText(pick.format.sampleRate)} / ${bitsName(pick.format.encoding)}"
            }
        }
    }

    /**
     * Bit-perfect: ЦАП ровно на частоте файла, Android не трогает поток (без микшера и громкости).
     * Возвращает частоту и разрядность, которые должен отдать плеер, или null.
     */
    @Synchronized
    fun prepareBitPerfect(inputRate: Int): Pair<Int, String>? {
        if (!supported()) return null
        val am = am() ?: return null
        val dev = usbDevices(am).firstOrNull() ?: return null
        return runCatching {
            val list = am.getSupportedMixerAttributes(dev)
                .filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
            if (list.isEmpty()) return null
            val stereo = list.filter { it.format.channelCount == 2 }.ifEmpty { list }
            val byRate = stereo.filter { it.format.sampleRate == inputRate }.ifEmpty {
                stereo.filter { it.format.sampleRate > inputRate }.sortedBy { it.format.sampleRate }.take(1)
            }.ifEmpty { stereo.sortedByDescending { it.format.sampleRate }.take(1) }
            val wantEnc = encOf(SoundStore.bits)
            val pick = byRate.firstOrNull { it.format.encoding == wantEnc }
                ?: byRate.firstOrNull { it.format.encoding == AudioFormat.ENCODING_PCM_32BIT }
                ?: byRate.firstOrNull { it.format.encoding == AudioFormat.ENCODING_PCM_24BIT_PACKED }
                ?: byRate.firstOrNull { it.format.encoding == AudioFormat.ENCODING_PCM_FLOAT }
                ?: byRate.firstOrNull { it.format.encoding == AudioFormat.ENCODING_PCM_16BIT }
                ?: return null
            val bits = when (pick.format.encoding) {
                AudioFormat.ENCODING_PCM_16BIT -> "16"
                AudioFormat.ENCODING_PCM_24BIT_PACKED -> "24"
                AudioFormat.ENCODING_PCM_32BIT -> "32"
                AudioFormat.ENCODING_PCM_FLOAT -> "float"
                else -> return null
            }
            val key = "bp/${pick.format.sampleRate}/${pick.format.encoding}/${dev.id}"
            if (key != lastKey) {
                if (!am.setPreferredMixerAttributes(attrs, dev, pick)) return null
                lastKey = key
            }
            SoundStore.usbInfo = "${dev.productName} · Bit-perfect ${rateText(pick.format.sampleRate)} / ${bitsName(pick.format.encoding)}"
            pick.format.sampleRate to bits
        }.getOrNull()
    }

    private fun encOf(bits: String) = when (bits) {
        "16" -> AudioFormat.ENCODING_PCM_16BIT
        "24" -> AudioFormat.ENCODING_PCM_24BIT_PACKED
        "32" -> AudioFormat.ENCODING_PCM_32BIT
        else -> AudioFormat.ENCODING_PCM_FLOAT
    }

    private fun bitsOf(enc: Int) = when (enc) {
        AudioFormat.ENCODING_PCM_8BIT -> 8
        AudioFormat.ENCODING_PCM_16BIT -> 16
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
        AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 32
        else -> 0
    }

    private fun bitsName(enc: Int) = if (enc == AudioFormat.ENCODING_PCM_FLOAT) "32 float" else "${bitsOf(enc)} бит"
}
