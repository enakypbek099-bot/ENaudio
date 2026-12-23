@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.enplayer.player

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.google.common.collect.ImmutableList
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Настройки страницы «Звук»: обработка, DVC, частота и разрядность выхода, USB Hi-Res.
 * Аудиопоток читает значения без блокировок.
 */
object SoundStore {
    private const val KEY_DSP = "enplayer_snd_dsp"
    private const val KEY_DVC = "enplayer_snd_dvc"
    private const val KEY_VOLUME = "enplayer_snd_dvc_volume"
    private const val KEY_RATE = "enplayer_snd_rate"
    private const val KEY_BITS = "enplayer_snd_bits"
    private const val KEY_USB = "enplayer_snd_usb"

    /** 0 = как в файле. */
    val RATES = intArrayOf(0, 44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 352_800, 384_000)
    /** "16" | "24" | "32" | "float" */
    val BITS = listOf("16", "24", "32", "float")

    @Volatile var dsp = true; private set
    @Volatile var dvc = true; private set
    @Volatile var volume = 100; private set
    @Volatile var muted = false; private set
    @Volatile var rate = 0; private set
    @Volatile var bits = "16"; private set
    @Volatile var usb = false; private set

    /** Меняется при смене частоты или разрядности: аудиопоток пересобирает цепочку. */
    @Volatile var formatVersion = 0; private set

    /** Что сейчас идёт на вход и на выход (для экрана). */
    @Volatile var inputInfo = ""
    @Volatile var outputInfo = ""
    @Volatile var usbInfo = ""
    @Volatile var lastInputRate = 0

    private var app: Context? = null
    private val main = Handler(Looper.getMainLooper())

    /** Слушатели громкости DVC (системная панель). Вызываются в главном потоке. */
    val dvcListeners = CopyOnWriteArrayList<() -> Unit>()

    fun init(context: Context) {
        if (app != null) return
        val c = context.applicationContext
        app = c
        val p = prefs(c)
        dsp = p.getBoolean(KEY_DSP, true)
        dvc = p.getBoolean(KEY_DVC, true)
        volume = p.getInt(KEY_VOLUME, 100).coerceIn(0, 100)
        rate = p.getInt(KEY_RATE, 0).let { if (it in RATES) it else 0 }
        bits = p.getString(KEY_BITS, "16").let { if (it in BITS) it!! else "16" }
        usb = p.getBoolean(KEY_USB, false)
        main.post { UsbHiRes.start(c) }
    }

    private fun prefs(c: Context) = c.getSharedPreferences("enplayer", Context.MODE_PRIVATE)

    private fun save(block: android.content.SharedPreferences.Editor.() -> Unit) {
        val c = app ?: return
        prefs(c).edit().apply(block).apply()
    }

    fun setDsp(on: Boolean) {
        dsp = on
        save { putBoolean(KEY_DSP, on) }
    }

    fun setDvc(on: Boolean) {
        dvc = on
        save { putBoolean(KEY_DVC, on) }
        notifyDvc()
    }

    fun setVolume(v: Int) {
        val next = v.coerceIn(0, 100)
        if (next == volume && !muted) return
        volume = next
        muted = false
        save { putInt(KEY_VOLUME, next) }
        notifyDvc()
    }

    fun setMuted(m: Boolean) {
        if (m == muted) return
        muted = m
        notifyDvc()
    }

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

    fun setUsb(on: Boolean) {
        usb = on
        save { putBoolean(KEY_USB, on) }
        app?.let { UsbHiRes.apply(it) }
    }

    /** Громкость DVC: 0..100 → усиление (кривая близка к системной). */
    fun gain(): Float {
        if (!dvc) return 1f
        if (muted || volume <= 0) return 0f
        if (volume >= 100) return 1f
        return (volume / 100f).pow(2.5f)
    }

    private fun notifyDvc() {
        val run = Runnable { dvcListeners.forEach { it() } }
        if (Looper.myLooper() == Looper.getMainLooper()) run.run() else main.post(run)
    }

    /** Новый трек с другой частотой: для USB режима «как в файле» нужно перенастроить ЦАП. */
    fun onInputRate(r: Int) {
        if (r == lastInputRate) return
        lastInputRate = r
        val c = app ?: return
        if (usb && rate == 0) main.post { UsbHiRes.apply(c) }
    }

    /** Частота, которую вывод реально сможет открыть на этом устройстве. */
    fun effectiveRate(): Int {
        val r = rate
        if (r > 192_000 && (Build.VERSION.SDK_INT < 31 || !UsbHiRes.connected)) return 192_000
        return r
    }
}

/* ---------- Процессоры ---------- */

private fun isLinearPcm(encoding: Int) = encoding == C.ENCODING_PCM_8BIT ||
    encoding == C.ENCODING_PCM_16BIT || encoding == C.ENCODING_PCM_24BIT ||
    encoding == C.ENCODING_PCM_32BIT || encoding == C.ENCODING_PCM_FLOAT

/** Любой PCM → 32 float. */
private class ToFloatProcessor : BaseAudioProcessor() {
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (!isLinearPcm(inputAudioFormat.encoding)) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return AudioProcessor.AudioFormat(inputAudioFormat.sampleRate, inputAudioFormat.channelCount, C.ENCODING_PCM_FLOAT)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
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
                else -> inBuf.getFloat(at)
            }
            out.putFloat(v)
            at += width
        }
        inBuf.position(inBuf.position() + samples * width)
        out.flip()
    }
}

/** Пропускает звук мимо эквалайзера и эффектов, если «Обработка» выключена. Переключение на лету. */
private class DspGate(private val inner: AudioProcessor) : BaseAudioProcessor() {
    private var innerActive = false

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val out = inner.configure(inputAudioFormat)
        innerActive = inner.isActive
        if (innerActive && out != inputAudioFormat) {
            // Формат меняется внутри (например, каналы): обход невозможен, процессор работает всегда.
            return out
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        if (!innerActive || (!SoundStore.dsp && outputAudioFormat == inputAudioFormat)) {
            replaceOutputBuffer(size).put(inputBuffer).flip()
            return
        }
        inner.queueInput(inputBuffer)
        val produced = inner.output
        replaceOutputBuffer(produced.remaining()).put(produced).flip()
    }

    override fun onQueueEndOfStream() {
        if (innerActive) inner.queueEndOfStream()
    }

    override fun onFlush() {
        if (innerActive) inner.flush()
    }

    override fun onReset() {
        inner.reset()
        innerActive = false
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

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        if (target <= 0 || target == inputAudioFormat.sampleRate) return AudioProcessor.AudioFormat.NOT_SET
        inRate = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount
        buildTable()
        return AudioProcessor.AudioFormat(target, channels, C.ENCODING_PCM_FLOAT)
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
        if (inRate > 0) resetState()
    }

    override fun onReset() {
        hist = FloatArray(0)
        frames = 0
        inRate = 0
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
        if (!inputBuffer.hasRemaining()) return
        if (hist.isEmpty()) resetState()
        append(inputBuffer, 0)
        inputBuffer.position(inputBuffer.limit())
        produce()
    }

    override fun onQueueEndOfStream() {
        if (hist.isEmpty()) return
        append(null, half)
        produce()
    }

    companion object {
        private const val PHASES = 256
    }
}

/** DVC: громкость приложения в цифровом тракте, с плавным переходом. */
private class DvcProcessor : BaseAudioProcessor() {
    private var last = -1f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val goal = SoundStore.gain()
        if (last < 0f) last = goal
        val out = replaceOutputBuffer(size)
        if (goal == 1f && last == 1f) {
            out.put(inputBuffer).flip()
            return
        }
        val ch = inputAudioFormat.channelCount
        val b = inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val framesN = size / (4 * ch)
        val step = (goal - last) / max(1, framesN)
        var g = last
        for (f in 0 until framesN) {
            g += step
            for (c in 0 until ch) out.putFloat(b.float * g)
        }
        // Хвост, если размер не кратен кадру.
        while (b.hasRemaining()) out.put(b.get())
        last = goal
        out.flip()
    }

    override fun onReset() {
        last = -1f
    }
}

/** Выход 16 бит с TPDF-дизерингом. Для 24/32/float остаётся 32 float. */
private class OutputProcessor(private val bits: String) : BaseAudioProcessor() {
    private var seed = 0x1234567

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        if (bits != "16") return AudioProcessor.AudioFormat.NOT_SET
        return AudioProcessor.AudioFormat(inputAudioFormat.sampleRate, inputAudioFormat.channelCount, C.ENCODING_PCM_16BIT)
    }

    private fun rnd(): Float {
        seed = seed * 1103515245 + 12345
        return ((seed ushr 8) and 0xFFFF) / 65536f
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val b = inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val n = b.remaining() / 4
        val out = replaceOutputBuffer(n * 2)
        for (i in 0 until n) {
            val dither = rnd() - rnd()
            val v = (b.float * 32767f + dither).roundToInt().coerceIn(-32768, 32767)
            out.putShort(v.toShort())
        }
        b.position(b.limit())
        out.flip()
    }
}

/* ---------- Выход ---------- */

/**
 * Свой тракт перед DefaultAudioSink: float → обработка → ресемплер → DVC → 16 бит или float.
 * DefaultAudioSink создан с float-выходом, поэтому hi-res доходит до AudioTrack без урезания.
 */
class HiResSink(sink: AudioSink) : ForwardingAudioSink(sink) {
    private var pipeline: AudioProcessingPipeline? = null
    private var inputFormat: Format? = null
    private var configKey = ""
    private var version = -1
    private var pending: ByteBuffer? = null
    private var pendingPts = 0L
    private var lastPts = 0L
    private var eosQueued = false
    private var size = 0
    private var outChannels: IntArray? = null

    private fun key(f: Format) = "${f.sampleRate}/${f.channelCount}/${f.pcmEncoding}/${SoundStore.effectiveRate()}/${SoundStore.bits}"

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        this.size = specifiedBufferSize
        this.outChannels = outputChannels
        if (inputFormat.sampleMimeType != MimeTypes.AUDIO_RAW || !isLinearPcm(inputFormat.pcmEncoding)) {
            pipeline?.reset()
            pipeline = null
            this.inputFormat = null
            SoundStore.inputInfo = inputFormat.sampleMimeType ?: ""
            super.configure(inputFormat, specifiedBufferSize, outputChannels)
            return
        }
        this.inputFormat = inputFormat
        SoundStore.onInputRate(inputFormat.sampleRate)
        val k = key(inputFormat)
        val current = pipeline
        val reuse = current != null && k == configKey
        val p = if (reuse) current!! else {
            current?.reset()
            val list = ImmutableList.of<AudioProcessor>(
                ToFloatProcessor(),
                DspGate(VocalProcessor),
                DspGate(EqProcessor),
                DspGate(SpatialAudioProcessor),
                ResampleProcessor(SoundStore.effectiveRate()),
                DvcProcessor(),
                OutputProcessor(SoundStore.bits),
            )
            AudioProcessingPipeline(list)
        }
        val out = try {
            p.configure(AudioProcessor.AudioFormat(inputFormat.sampleRate, inputFormat.channelCount, inputFormat.pcmEncoding))
        } catch (e: AudioProcessor.UnhandledAudioFormatException) {
            throw AudioSink.ConfigurationException(e, inputFormat)
        }
        if (!reuse) p.flush()
        pipeline = p
        configKey = k
        version = SoundStore.formatVersion
        pending = null
        eosQueued = false

        val ratio = out.sampleRate.toDouble() / inputFormat.sampleRate
        val floatOut = out.encoding == C.ENCODING_PCM_FLOAT
        val next = inputFormat.buildUpon()
            .setPcmEncoding(out.encoding)
            .setSampleRate(out.sampleRate)
            .setChannelCount(out.channelCount)
            // На float-пути DefaultAudioSink не обрезает задержку кодера, на 16 бит — с учётом новой частоты.
            .setEncoderDelay(if (floatOut) 0 else (inputFormat.encoderDelay * ratio).roundToInt())
            .setEncoderPadding(if (floatOut) 0 else (inputFormat.encoderPadding * ratio).roundToInt())
            .build()
        SoundStore.inputInfo = describe(inputFormat.sampleRate, inputFormat.pcmEncoding, inputFormat.channelCount)
        SoundStore.outputInfo = describe(out.sampleRate, out.encoding, out.channelCount)
        super.configure(next, specifiedBufferSize, if (out.channelCount == inputFormat.channelCount) outputChannels else null)
    }

    private fun drain(): Boolean {
        val p = pipeline ?: return true
        while (true) {
            var buf = pending
            if (buf == null || !buf.hasRemaining()) {
                buf = p.output
                if (!buf.hasRemaining()) {
                    pending = null
                    return true
                }
                pending = buf
                pendingPts = lastPts
            }
            super.handleBuffer(buf, pendingPts, 1)
            if (buf.hasRemaining()) return false
        }
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        val p = pipeline
        if (p == null || inputFormat == null) return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        if (!drain()) return false
        // Частота или разрядность изменились: пересобираем тракт (как смена формата между треками).
        if (version != SoundStore.formatVersion && buffer.hasRemaining()) {
            val f = inputFormat!!
            if (key(f) != configKey) configure(f, size, outChannels) else version = SoundStore.formatVersion
            return false
        }
        if (!p.isOperational) return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        if (buffer.hasRemaining()) {
            lastPts = presentationTimeUs
            p.queueInput(buffer)
        }
        drain()
        return !buffer.hasRemaining()
    }

    override fun playToEndOfStream() {
        val p = pipeline
        if (p != null && p.isOperational) {
            if (!eosQueued) {
                p.queueEndOfStream()
                eosQueued = true
            }
            if (!drain()) return
        }
        super.playToEndOfStream()
    }

    override fun isEnded(): Boolean {
        val p = pipeline
        val mine = p == null || !p.isOperational || !eosQueued || (p.isEnded && pending?.hasRemaining() != true)
        return mine && super.isEnded()
    }

    override fun hasPendingData(): Boolean = pending?.hasRemaining() == true || super.hasPendingData()

    override fun flush() {
        pipeline?.flush()
        pending = null
        eosQueued = false
        super.flush()
    }

    override fun reset() {
        pipeline?.reset()
        pipeline = null
        configKey = ""
        pending = null
        eosQueued = false
        super.reset()
    }

    override fun getFormatSupport(format: Format): Int {
        if (format.sampleMimeType == MimeTypes.AUDIO_RAW && isLinearPcm(format.pcmEncoding)) {
            return AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
        }
        return super.getFormatSupport(format)
    }

    override fun supportsFormat(format: Format): Boolean = getFormatSupport(format) != AudioSink.SINK_FORMAT_UNSUPPORTED
}

fun describe(rate: Int, encoding: Int, channels: Int): String {
    val khz = if (rate % 1000 == 0) "${rate / 1000}" else String.format(java.util.Locale.US, "%.1f", rate / 1000f)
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
    return "$khz кГц · $bits · $ch"
}

/* ---------- USB ЦАП (Android 14+) ---------- */

object UsbHiRes {
    @Volatile var connected = false; private set
    private var started = false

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
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = apply(context)
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = apply(context)
        }, Handler(Looper.getMainLooper()))
        apply(context)
    }

    private fun usbDevices(am: AudioManager) = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter {
        it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
    }

    fun apply(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val devices = usbDevices(am)
        connected = devices.isNotEmpty()
        if (devices.isEmpty()) {
            SoundStore.usbInfo = ""
            return
        }
        if (!supported()) {
            SoundStore.usbInfo = devices.first().productName.toString()
            return
        }
        runCatching { applyMixer(am, devices) }.onFailure {
            SoundStore.usbInfo = devices.first().productName.toString()
        }
    }

    @androidx.annotation.RequiresApi(34)
    private fun applyMixer(am: AudioManager, devices: List<AudioDeviceInfo>) {
        val dev = devices.first()
        val list = am.getSupportedMixerAttributes(dev)
        val maxRate = list.maxOfOrNull { it.format.sampleRate } ?: 0
        val maxBits = list.maxOfOrNull { bitsOf(it.format.encoding) } ?: 16
        val caps = if (maxRate > 0) " · до ${maxRate / 1000} кГц / $maxBits бит" else ""
        if (!SoundStore.usb || list.isEmpty()) {
            devices.forEach { runCatching { am.clearPreferredMixerAttributes(attrs, it) } }
            SoundStore.usbInfo = "${dev.productName}$caps"
            return
        }
        val wantRate = SoundStore.effectiveRate().takeIf { it > 0 } ?: SoundStore.lastInputRate.takeIf { it > 0 } ?: 48_000
        val wantEnc = when (SoundStore.bits) {
            "16" -> AudioFormat.ENCODING_PCM_16BIT
            "24" -> AudioFormat.ENCODING_PCM_24BIT_PACKED
            "32" -> AudioFormat.ENCODING_PCM_32BIT
            else -> AudioFormat.ENCODING_PCM_FLOAT
        }
        val stereo = list.filter { it.format.channelCount == 2 }.ifEmpty { list }
        val sameRate = stereo.filter { it.format.sampleRate == wantRate }
        val pick: AudioMixerAttributes = sameRate.firstOrNull { it.format.encoding == wantEnc }
            ?: sameRate.maxByOrNull { bitsOf(it.format.encoding) }
            ?: stereo.filter { it.format.sampleRate <= wantRate }.maxByOrNull { it.format.sampleRate * 100 + bitsOf(it.format.encoding) }
            ?: stereo.minBy { it.format.sampleRate }
        val ok = am.setPreferredMixerAttributes(attrs, dev, pick)
        val f = pick.format
        SoundStore.usbInfo = if (ok) {
            "${dev.productName} · ЦАП ${describeRate(f.sampleRate)} / ${bitsName(f.encoding)}"
        } else {
            "${dev.productName}$caps"
        }
    }

    private fun bitsOf(enc: Int) = when (enc) {
        AudioFormat.ENCODING_PCM_8BIT -> 8
        AudioFormat.ENCODING_PCM_16BIT -> 16
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
        AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 32
        else -> 0
    }

    private fun bitsName(enc: Int) = if (enc == AudioFormat.ENCODING_PCM_FLOAT) "32 float" else "${bitsOf(enc)} бит"

    private fun describeRate(r: Int) =
        if (r % 1000 == 0) "${r / 1000} кГц" else String.format(java.util.Locale.US, "%.1f кГц", r / 1000f)
}
