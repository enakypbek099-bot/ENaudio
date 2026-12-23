@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.enplayer.player

import android.os.Looper
import android.content.SharedPreferences
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import android.os.Handler
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.Futures
import com.enplayer.R
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionCommand
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.CommandButton
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import android.os.Bundle
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.enplayer.MainActivity
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * HTML: ветка караоке (vocalNormalGain / vocalKaraokeGain).
 * Выход = вход * уровень + (1 - уровень) * 1.75 * (бас до 220 Гц * 0.95 + разность каналов).
 * При уровне 100% звук копируется без изменений.
 */
object VocalProcessor : BaseAudioProcessor() {
    /** 1 — обычный звук, 0 — вокал убран. */
    @Volatile
    var level = 1f

    private var b0 = 0.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0
    private val z1 = DoubleArray(2)
    private val z2 = DoubleArray(2)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val pcm = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (!pcm || inputAudioFormat.channelCount != 2) return AudioProcessor.AudioFormat.NOT_SET
        // Фильтр lowpass 220 Гц, Q = 1 дБ, как BiquadFilterNode.
        val w = 2 * PI * 220.0 / inputAudioFormat.sampleRate
        val alpha = sin(w) / (2 * 10.0.pow(1.0 / 20))
        val a0 = 1 + alpha
        b0 = (1 - cos(w)) / 2 / a0
        b1 = (1 - cos(w)) / a0
        b2 = b0
        a1 = -2 * cos(w) / a0
        a2 = (1 - alpha) / a0
        return inputAudioFormat
    }

    private fun lowPass(x: Double, ch: Int): Double {
        val y = b0 * x + z1[ch]
        z1[ch] = b1 * x - a1 * y + z2[ch]
        z2[ch] = b2 * x - a2 * y
        return y
    }

    private var current = 1f

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val target = level
        if (target >= 0.999f && current >= 0.999f) {
            out.put(inputBuffer)
        } else {
            val float = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
            inputBuffer.order(ByteOrder.nativeOrder())
            val frame = if (float) 8 else 4
            while (inputBuffer.remaining() >= frame) {
                val l = if (float) inputBuffer.float.toDouble() else inputBuffer.short / 32768.0
                val r = if (float) inputBuffer.float.toDouble() else inputBuffer.short / 32768.0
                // Плавный переход уровня без щелчков (setTargetAtTime, 0.03 с).
                current += (target - current) * (1f / (0.03f * inputAudioFormat.sampleRate))
                val k = (1.0 - current) * 1.75
                val outL = l * current + k * (lowPass(l, 0) * 0.95 + l - 0.92 * r)
                val outR = r * current + k * (lowPass(r, 1) * 0.95 + r - 0.92 * l)
                for (v in doubleArrayOf(outL, outR)) {
                    if (float) out.putFloat(v.coerceIn(-1.0, 1.0).toFloat())
                    else out.putShort((v * 32768).roundToInt().coerceIn(-32768, 32767).toShort())
                }
            }
            if (target >= 0.999f && current > 0.998f) current = 1f
        }
        out.flip()
    }

    override fun onFlush() {
        z1.fill(0.0)
        z2.fill(0.0)
        current = level
    }
}

/**
 * Снимок реального спектра в конкретный момент времени воспроизведения (0..1).
 */
class SpectrumFrame {
    @JvmField var sub: Float = 0f
    @JvmField var punch: Float = 0f
    @JvmField var mid: Float = 0f
    @JvmField var vocal: Float = 0f
    @JvmField var air: Float = 0f
    @JvmField val bars: FloatArray = FloatArray(BeatMeter.BARS)
}

/**
 * Реальный 1024-точечный FFT-анализатор прямо в тракте ExoPlayer (без RECORD_AUDIO).
 * Каждый кадр индексируется по точному времени presentationTimeUs (по центру окна FFT),
 * а чтение идёт по текущему времени динамика с плавной интерполяцией System.nanoTime(),
 * поэтому визуализатор попадает точно в бит без задержки 100–200 мс.
 */
object BeatMeter {
    private const val N = 1024
    private const val HALF_N = N / 2
    const val BARS = 96
    private const val SIZE = 1024

    private val times = LongArray(SIZE)
    private val values = FloatArray(SIZE) // совместимость с Lyrics.kt (level())
    private val subs = FloatArray(SIZE)
    private val punches = FloatArray(SIZE)
    private val mids = FloatArray(SIZE)
    private val vocals = FloatArray(SIZE)
    private val airs = FloatArray(SIZE)
    private val barFrames = Array(SIZE) { FloatArray(BARS) }

    private var count = 0
    @Volatile private var playedUs = Long.MIN_VALUE
    @Volatile private var playedNs = 0L
    @Volatile private var playing = false

    // Таблицы для быстрого Radix-2 Cooley-Tukey FFT без аллокаций.
    private val window = DoubleArray(N) {
        0.42 - 0.5 * cos(2.0 * PI * it / N) + 0.08 * cos(4.0 * PI * it / N)
    }
    private val bitRev = IntArray(N).also { tbl ->
        var j = 0
        for (i in 0 until N) {
            tbl[i] = j
            var bit = N shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
        }
    }
    private val cosTwiddle = DoubleArray(HALF_N) { cos(-2.0 * PI * it / N) }
    private val sinTwiddle = DoubleArray(HALF_N) { sin(-2.0 * PI * it / N) }

    private val ring = DoubleArray(N)
    private val re = DoubleArray(N)
    private val im = DoubleArray(N)
    private val mag = DoubleArray(HALF_N)
    private val smoothBars = FloatArray(BARS)
    private var smoothSub = 0f
    private var smoothPunch = 0f
    private var smoothMid = 0f
    private var smoothVocal = 0f
    private var smoothAir = 0f
    private val tmpBars = FloatArray(BARS)

    private val barStartBin = IntArray(BARS)
    private val barEndBin = IntArray(BARS)
    private val barTiltDb = DoubleArray(BARS)

    private var subStart = 1; private var subEnd = 2
    private var punchStart = 2; private var punchEnd = 5
    private var midStart = 5; private var midEnd = 21
    private var vocalStart = 21; private var vocalEnd = 82
    private var airStart = 82; private var airEnd = 300

    private var pos = 0
    private var sinceLast = 0

    private var encoding = C.ENCODING_INVALID
    private var channels = 0
    private var rate = 0
    private var lastPts = Long.MIN_VALUE

    fun configure(format: Format) {
        encoding = format.pcmEncoding
        channels = format.channelCount
        rate = format.sampleRate
        if (rate <= 0) return

        val binHz = rate.toDouble() / N
        fun binOf(hz: Double) = (hz / binHz).roundToInt().coerceIn(1, HALF_N - 1)

        subStart = binOf(25.0)
        subEnd = max(subStart, binOf(90.0))
        punchStart = binOf(85.0)
        punchEnd = max(punchStart, binOf(200.0))
        midStart = binOf(200.0)
        midEnd = max(midStart, binOf(900.0))
        vocalStart = binOf(900.0)
        vocalEnd = max(vocalStart, binOf(3500.0))
        airStart = binOf(3500.0)
        airEnd = max(airStart, binOf(min(14000.0, rate * 0.44)))

        val fMin = 28.0
        val fMax = min(14000.0, rate * 0.44)
        for (i in 0 until BARS) {
            val t0 = i.toDouble() / BARS
            val t1 = (i + 1).toDouble() / BARS
            val hz0 = fMin * (fMax / fMin).pow(t0)
            val hz1 = fMin * (fMax / fMin).pow(t1)
            val b0 = binOf(hz0)
            val b1 = max(b0, binOf(hz1))
            barStartBin[i] = b0
            barEndBin[i] = b1
            // Лёгкий перцептивный подъём верхов, чтобы правая часть спектра тоже жила в ритме.
            barTiltDb[i] = t0 * 14.0
        }
    }

    fun analyze(buffer: ByteBuffer, ptsUs: Long) {
        if (ptsUs == lastPts) return
        lastPts = ptsUs
        val width = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
            else -> return
        }
        if (channels <= 0 || rate <= 0) return
        val b = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val frames = b.remaining() / (width * channels)
        if (frames <= 0) return
        val hop = max(256, rate / 60)
        val halfWinUs = (HALF_N * 1_000_000L) / rate
        var at = b.position()
        for (f in 0 until frames) {
            var sum = 0.0
            for (c in 0 until channels) {
                sum += when {
                    encoding == C.ENCODING_PCM_16BIT -> b.getShort(at) / 32768.0
                    encoding == C.ENCODING_PCM_FLOAT -> b.getFloat(at).toDouble()
                    encoding == C.ENCODING_PCM_32BIT -> b.getInt(at) / 2147483648.0
                    else -> (((b.get(at + 2).toInt() shl 16) or ((b.get(at + 1).toInt() and 255) shl 8) or
                        (b.get(at).toInt() and 255))) / 8388608.0
                }
                at += width
            }
            ring[pos] = sum / channels
            pos = (pos + 1) and (N - 1)
            if (++sinceLast >= hop) {
                sinceLast = 0
                val sampleTimeUs = ptsUs + (f * 1_000_000L) / rate - halfWinUs
                computeFftAndStore(sampleTimeUs)
            }
        }
    }

    private fun bandDbNorm(start: Int, end: Int, floorDb: Double, ceilDb: Double, usePeak: Boolean): Float {
        var acc = 0.0
        var n = 0
        for (k in start..end) {
            val m = mag[k]
            if (usePeak) {
                if (m > acc) acc = m
            } else {
                acc += m * m
            }
            n++
        }
        val amp = if (usePeak) acc else sqrt(acc / max(1, n))
        val db = 20.0 * log10(amp + 1e-10)
        return ((db - floorDb) / (ceilDb - floorDb)).coerceIn(0.0, 1.0).toFloat()
    }

    private fun computeFftAndStore(timeUs: Long) {
        // Копируем кольцевой буфер с окном Блэкмана и bit-reversal перестановкой.
        for (i in 0 until N) {
            val idx = bitRev[i]
            re[idx] = ring[(pos + i) and (N - 1)] * window[i]
            im[idx] = 0.0
        }

        // Итеративный Radix-2 Cooley-Tukey FFT.
        var size = 2
        while (size <= N) {
            val half = size shr 1
            val step = N / size
            var i = 0
            while (i < N) {
                var tw = 0
                for (j in 0 until half) {
                    val wr = cosTwiddle[tw]
                    val wi = sinTwiddle[tw]
                    val odd = i + j + half
                    val even = i + j
                    val tr = wr * re[odd] - wi * im[odd]
                    val ti = wr * im[odd] + wi * re[odd]
                    re[odd] = re[even] - tr
                    im[odd] = im[even] - ti
                    re[even] += tr
                    im[even] += ti
                    tw += step
                }
                i += size
            }
            size = size shl 1
        }

        // Нормируем амплитуду спектра (когерентное усиление окна Блэкмана ≈ 0.42).
        val norm = 2.0 / (N * 0.42)
        for (k in 0 until HALF_N) {
            val r = re[k]
            val m = im[k]
            mag[k] = sqrt(r * r + m * m) * norm
        }

        val rawSub = bandDbNorm(subStart, subEnd, -54.0, -5.0, usePeak = true)
        val rawPunch = bandDbNorm(punchStart, punchEnd, -56.0, -8.0, usePeak = true)
        val rawMid = bandDbNorm(midStart, midEnd, -62.0, -14.0, usePeak = false)
        val rawVocal = bandDbNorm(vocalStart, vocalEnd, -66.0, -18.0, usePeak = false)
        val rawAir = bandDbNorm(airStart, airEnd, -74.0, -26.0, usePeak = false)

        // Минимальное сглаживание на входе: быстрая атака, чтобы удары кика не «мазались».
        smoothSub = if (rawSub > smoothSub) rawSub else smoothSub * 0.62f + rawSub * 0.38f
        smoothPunch = if (rawPunch > smoothPunch) rawPunch else smoothPunch * 0.64f + rawPunch * 0.36f
        smoothMid = if (rawMid > smoothMid) rawMid else smoothMid * 0.68f + rawMid * 0.32f
        smoothVocal = if (rawVocal > smoothVocal) rawVocal else smoothVocal * 0.70f + rawVocal * 0.30f
        smoothAir = if (rawAir > smoothAir) rawAir else smoothAir * 0.60f + rawAir * 0.40f

        for (i in 0 until BARS) {
            val tilt = barTiltDb[i]
            val b = bandDbNorm(barStartBin[i], barEndBin[i], -64.0 - tilt, -9.0 - tilt * 0.55, usePeak = true)
            val prev = smoothBars[i]
            val v = if (b > prev) b else prev * 0.58f + b * 0.42f
            smoothBars[i] = v
            tmpBars[i] = v
        }

        val bassCompat = (smoothSub * 0.65f + smoothPunch * 0.35f).coerceIn(0f, 1f)
        store(timeUs, bassCompat, smoothSub, smoothPunch, smoothMid, smoothVocal, smoothAir, tmpBars)
    }

    @Synchronized
    private fun store(
        timeUs: Long,
        bassCompat: Float,
        sub: Float,
        punch: Float,
        mid: Float,
        vocal: Float,
        air: Float,
        bars: FloatArray,
    ) {
        val idx = count % SIZE
        times[idx] = timeUs
        values[idx] = bassCompat
        subs[idx] = sub
        punches[idx] = punch
        mids[idx] = mid
        vocals[idx] = vocal
        airs[idx] = air
        bars.copyInto(barFrames[idx])
        count++
    }

    fun setPlayed(us: Long) {
        playedUs = us
        playedNs = System.nanoTime()
    }

    fun setPlaying(isPlaying: Boolean) {
        playing = isPlaying
        if (isPlaying) playedNs = System.nanoTime()
    }

    private fun nowUs(): Long {
        val base = playedUs
        if (base == Long.MIN_VALUE) return Long.MIN_VALUE
        if (!playing || playedNs == 0L) return base
        val elapsedUs = ((System.nanoTime() - playedNs) / 1_000L).coerceIn(0L, 80_000L)
        return base + (elapsedUs * EqStore.speed).toLong()
    }

    @Synchronized
    fun reset() {
        count = 0
        lastPts = Long.MIN_VALUE
        playedUs = Long.MIN_VALUE
        playedNs = 0L
        smoothSub = 0f
        smoothPunch = 0f
        smoothMid = 0f
        smoothVocal = 0f
        smoothAir = 0f
        smoothBars.fill(0f)
        ring.fill(0.0)
        pos = 0
        sinceLast = 0
    }

    /** Уровень баса 0..1 в текущий момент воспроизведения (для Lyrics.kt). */
    @Synchronized
    fun level(): Float {
        val now = nowUs()
        if (now == Long.MIN_VALUE) return 0f
        var i = count - 1
        val minIdx = max(0, count - SIZE)
        while (i >= minIdx) {
            if (times[i % SIZE] <= now) return values[i % SIZE]
            i--
        }
        return 0f
    }

    /** Читает полный спектр, совпадающий с тем, что звучит из динамика прямо сейчас. */
    @Synchronized
    fun sample(out: SpectrumFrame): Boolean {
        val now = nowUs()
        if (now == Long.MIN_VALUE || count == 0) return false
        val minIdx = max(0, count - SIZE)
        var i = count - 1
        while (i >= minIdx) {
            val idx = i % SIZE
            if (times[idx] <= now) {
                out.sub = subs[idx]
                out.punch = punches[idx]
                out.mid = mids[idx]
                out.vocal = vocals[idx]
                out.air = airs[idx]
                barFrames[idx].copyInto(out.bars)
                return true
            }
            i--
        }
        return false
    }
}

/* ================= Эквалайзер: настройки и обработка звука (ENplayer.html) ================= */

/** HTML EQ_FREQS: 32 полосы ISO. */
val EQ_FREQS = floatArrayOf(
    20f, 25f, 31.5f, 40f, 50f, 63f, 80f, 100f,
    125f, 160f, 200f, 250f, 315f, 400f, 500f, 630f,
    800f, 1000f, 1250f, 1600f, 2000f, 2500f, 3150f, 4000f,
    5000f, 6300f, 8000f, 10000f, 12500f, 16000f, 18000f, 20000f,
)

/** HTML eqFxCfg. */
data class FxConfig(
    val limiter: Boolean = false,
    val balance: Float = 0f,
    val stereoX: Float = 0f,
    val mono: Boolean = false,
    val tempoEnabled: Boolean = false,
    val tempo: Float = 1f,
    val appVolume: Float = 100f,
)

/** HTML eqReverbCfg. */
data class ReverbConfig(
    val enabled: Boolean = false,
    val preset: String = "custom",
    val size: Int = 0,
    val decay: Int = 0,
    val damp: Int = 0,
    val filter: Int = 0,
    val delay: Int = 0,
    val delayLevel: Int = 0,
    val level: Int = 0,
)

/** HTML customEqPresets. */
data class CustomPreset(
    val id: String,
    val name: String,
    val vals: List<Float>,
    val preamp: Float,
    val bassPct: Int,
    val treblePct: Int,
)

data class EqConfig(
    val preamp: Float = 0f,
    val gains: List<Float> = List(32) { 0f },
    val bass: Int = 0,
    val treble: Int = 0,
    val preset: String = "flat",
    val subTab: String = "eq",
    val fx: FxConfig = FxConfig(),
    val reverb: ReverbConfig = ReverbConfig(),
    val custom: List<CustomPreset> = emptyList(),
)

/** Коэффициенты и память фильтра. Формулы как у BiquadFilterNode (Web Audio). */
private class Biquad {
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0
    private val z1 = DoubleArray(2)
    private val z2 = DoubleArray(2)
    var on = false
        private set

    /** type: -1 lowshelf, 0 peaking, 1 highshelf. У полок Q не используется. */
    fun set(type: Int, freq: Double, q: Double, gainDb: Double, rate: Int) {
        if (abs(gainDb) < 0.005) {
            on = false
            reset()
            return
        }
        on = true
        val a = 10.0.pow(gainDb / 40)
        val w = 2 * PI * min(freq, rate * 0.49) / rate
        val c = cos(w)
        val s = sin(w)
        val a0: Double
        if (type == 0) {
            val alpha = s / (2 * q)
            a0 = 1 + alpha / a
            b0 = (1 + alpha * a) / a0
            b1 = -2 * c / a0
            b2 = (1 - alpha * a) / a0
            a1 = b1
            a2 = (1 - alpha / a) / a0
        } else {
            val k = 2 * sqrt(a) * (s / 2 * sqrt(2.0))
            val t = -type.toDouble() // lowshelf: 1, highshelf: -1
            a0 = (a + 1) + t * (a - 1) * c + k
            b0 = a * ((a + 1) - t * (a - 1) * c + k) / a0
            b1 = t * 2 * a * ((a - 1) - t * (a + 1) * c) / a0
            b2 = a * ((a + 1) - t * (a - 1) * c - k) / a0
            a1 = t * -2 * ((a - 1) + t * (a + 1) * c) / a0
            a2 = ((a + 1) + t * (a - 1) * c - k) / a0
        }
    }

    fun run(x: Double, ch: Int): Double {
        val y = b0 * x + z1[ch]
        z1[ch] = b1 * x - a1 * y + z2[ch]
        z2[ch] = b2 * x - a2 * y
        return y
    }

    fun reset() {
        z1.fill(0.0)
        z2.fill(0.0)
    }
}

/** Гребенчатый и всепропускающий фильтры реверберации (схема Freeverb). */
private class Comb(size: Int) {
    private val buf = DoubleArray(size)
    private var pos = 0
    private var store = 0.0

    fun run(x: Double, feedback: Double, damp: Double): Double {
        val out = buf[pos]
        store = out * (1 - damp) + store * damp
        buf[pos] = x + store * feedback
        if (++pos == buf.size) pos = 0
        return out
    }
}

private class AllPass(size: Int) {
    private val buf = DoubleArray(size)
    private var pos = 0

    fun run(x: Double): Double {
        val d = buf[pos]
        buf[pos] = x + d * 0.5
        if (++pos == buf.size) pos = 0
        return d - x
    }
}

private class Reverb(private val rate: Int) {
    private fun len(samples: Int) = max(1, (samples * (rate / 44100.0)).toInt())
    private val combs = Array(2) { ch -> intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617).map { Comb(len(it + ch * 23)) } }
    private val passes = Array(2) { ch -> intArrayOf(556, 441, 341, 225).map { AllPass(len(it + ch * 23)) } }
    /** Линия задержки: предзадержка и эхо, до 0.5 с. */
    private val line = DoubleArray(rate / 2 + 1)
    private var pos = 0
    private val hp = DoubleArray(2)
    val out = DoubleArray(2)

    fun run(l: Double, r: Double, c: ReverbConfig) {
        val pre = (c.delay / 100.0 * 0.2 * rate).toInt()
        line[pos] = (l + r) * 0.5
        fun tap(back: Int) = line[(pos - back + line.size) % line.size]
        val early = tap(pre)
        // Эхо «Задержка»: повтор после предзадержки.
        val echo = tap(min(line.size - 1, pre * 2 + rate / 20)) * (c.delayLevel / 100.0)
        if (++pos == line.size) pos = 0
        val input = (early + echo) * 0.03
        val feedback = min(0.98, 0.70 + c.decay / 100.0 * 0.22 + c.size / 100.0 * 0.06)
        val damp = c.damp / 100.0 * 0.8
        // «Фильтр»: срез низов у отражений, 20..800 Гц.
        val k = 1 - exp(-2 * PI * (20 + c.filter * 7.8) / rate)
        for (ch in 0..1) {
            var sum = 0.0
            for (comb in combs[ch]) sum += comb.run(input, feedback, damp)
            for (p in passes[ch]) sum = p.run(sum)
            hp[ch] += k * (sum - hp[ch])
            out[ch] = sum - hp[ch] + echo * 0.5
        }
    }
}

/**
 * Цепочка: преамп -> бас -> высокие -> 32 полосы -> реверб -> стереосцена/моно
 * -> лимитер -> баланс -> громкость. Изменения сглаживаются, щелчков нет.
 */
class EqDsp(private val rate: Int, private val channels: Int) {
    private val bass = Biquad()
    private val treble = Biquad()
    private val bands = Array(32) { Biquad() }
    private var reverb: Reverb? = null

    // 0 преамп, 1 бас, 2 высокие, 3..34 полосы, 35 баланс, 36 сцена, 37 моно, 38 громкость, 39 реверб
    private val cur = DoubleArray(40)
    private val goal = DoubleArray(40)
    private var seen: EqConfig? = null
    private var started = false
    private var left = 0
    private var preampGain = 1.0
    private var envelope = 0.0
    private val smooth = 1 - exp(-BLOCK / (0.025 * rate))
    private val attack = exp(-1 / (0.005 * rate))
    private val release = exp(-1 / (0.14 * rate))
    /** true — звук копируется без изменений. */
    var neutral = true
        private set
    val frame = DoubleArray(8)

    private fun target(c: EqConfig) {
        // HTML syncAudioParams(): limitGain опускает преамп при сильном подъёме.
        var pre = c.preamp.toDouble()
        val peak = pre + max(0f, c.gains.max()) + max(c.bass, c.treble) / 100.0 * 14 * 0.45
        if (peak > 12) pre -= min(8.0, (peak - 12) * 0.55)
        goal[0] = pre
        goal[1] = c.bass / 100.0 * 14
        goal[2] = c.treble / 100.0 * 14
        for (i in 0 until 32) goal[3 + i] = c.gains[i].toDouble()
        goal[35] = if (c.fx.mono) 0.0 else c.fx.balance.toDouble()
        goal[36] = c.fx.stereoX / 100.0
        goal[37] = if (c.fx.mono) 1.0 else 0.0
        // Громкость — это громкость медиа телефона, здесь звук не ослабляется.
        goal[38] = 1.0
        goal[39] = if (c.reverb.enabled) c.reverb.level / 100.0 else 0.0
    }

    private fun flat(a: DoubleArray) = (0..37).all { a[it] == 0.0 } && a[38] == 1.0 && a[39] == 0.0

    /** Вызывается один раз на блок входных данных. */
    fun update(c: EqConfig) {
        if (c !== seen) {
            seen = c
            target(c)
            left = 0
        }
        if (!started) {
            goal.copyInto(cur)
            coefficients(true)
            started = true
        }
        neutral = !c.fx.limiter && flat(goal) && flat(cur)
    }

    private fun coefficients(all: Boolean, changed: BooleanArray? = null) {
        if (all || changed!![0]) preampGain = 10.0.pow(cur[0] / 20)
        if (all || changed!![1]) bass.set(-1, 90.0, 0.8, cur[1], rate)
        if (all || changed!![2]) treble.set(1, 10000.0, 0.6, cur[2], rate)
        for (i in 0 until 32) {
            if (all || changed!![3 + i]) {
                bands[i].set(if (i == 0) -1 else if (i == 31) 1 else 0, EQ_FREQS[i].toDouble(), 3.2, cur[3 + i], rate)
            }
        }
    }

    private val changed = BooleanArray(40)

    private fun step() {
        var any = false
        for (i in cur.indices) {
            val d = goal[i] - cur[i]
            changed[i] = d != 0.0
            if (changed[i]) {
                any = true
                cur[i] = if (abs(d) < 0.002) goal[i] else cur[i] + d * smooth
            }
        }
        if (any) coefficients(false, changed)
    }

    private fun filters(x: Double, ch: Int): Double {
        var v = x * preampGain
        if (bass.on) v = bass.run(v, ch)
        if (treble.on) v = treble.run(v, ch)
        for (b in bands) if (b.on) v = b.run(v, ch)
        return v
    }

    /** Обрабатывает один кадр в массиве frame. */
    fun process() {
        if (left == 0) {
            step()
            left = BLOCK
        }
        left--
        val c = seen ?: return
        if (channels > 2) {
            for (ch in 0 until channels) frame[ch] *= preampGain * cur[38]
            return
        }
        val stereo = channels == 2
        var l = filters(frame[0], 0)
        var r = if (stereo) filters(frame[1], 1) else l

        val wet = cur[39]
        if (wet > 0) {
            val rv = reverb ?: Reverb(rate).also { reverb = it }
            rv.run(l, r, c.reverb)
            l = l * (1 - wet * 0.35) + rv.out[0] * wet
            r = r * (1 - wet * 0.35) + rv.out[1] * wet
        } else {
            reverb = null
        }

        if (stereo) {
            val mid = (l + r) * 0.5
            val side = (l - r) * 0.5 * (1 + cur[36]) * (1 - cur[37])
            l = mid + side
            r = mid - side
        }

        if (c.fx.limiter) {
            // Порог -1.5 дБ, колено 12 дБ, 12:1, атака 5 мс, спад 140 мс.
            val level = max(abs(l), abs(r))
            val k = if (level > envelope) attack else release
            envelope = level + (envelope - level) * k
            val over = 20 * log10(envelope + 1e-9) + 1.5
            if (over > 0) {
                val cut = (1 - 1.0 / 12) * (if (over < 12) over * over / 24 else over - 6)
                val g = 10.0.pow(-cut / 20)
                l *= g
                r *= g
            }
        }

        // StereoPannerNode для стереовхода.
        val pan = cur[35]
        if (stereo && pan != 0.0) {
            if (pan < 0) {
                val x = (pan + 1) * PI / 2
                l += r * cos(x)
                r *= sin(x)
            } else {
                val x = pan * PI / 2
                r += l * sin(x)
                l *= cos(x)
            }
        }
        frame[0] = l * cur[38]
        if (stereo) frame[1] = r * cur[38]
    }

    private companion object {
        const val BLOCK = 64
    }
}

/** Текущие настройки: экран читает cfg, звуковой поток — live. Сохраняются при каждом изменении. */
object EqStore {
    private const val KEY = "enplayer_eq_v1"

    var cfg by mutableStateOf(EqConfig())
        private set

    @Volatile
    var live = EqConfig()
        private set

    private var prefs: SharedPreferences? = null

    fun load(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("enplayer", 0)
        prefs = p
        val saved = p.getString(KEY, null) ?: return
        runCatching { parse(JSONObject(saved)) }.onSuccess {
            cfg = it
            live = it
        }
    }

    fun update(next: EqConfig) {
        cfg = next
        live = next
        prefs?.edit()?.putString(KEY, json(next).toString())?.apply()
    }

    /** HTML htmlAudio.playbackRate (тон не меняется). */
    val speed: Float
        get() = if (live.fx.tempoEnabled) live.fx.tempo.coerceIn(0.5f, 2f) else 1f

    private fun floats(list: List<Float>) = JSONArray().also { a -> list.forEach { a.put(it.toDouble()) } }

    private fun floats(a: JSONArray?): List<Float> =
        if (a?.length() == 32) List(32) { a.getDouble(it).toFloat() } else List(32) { 0f }

    private fun json(c: EqConfig) = JSONObject()
        .put("preamp", c.preamp.toDouble())
        .put("gains", floats(c.gains))
        .put("bass", c.bass)
        .put("treble", c.treble)
        .put("preset", c.preset)
        .put("subTab", c.subTab)
        .put(
            "fx",
            JSONObject()
                .put("limiter", c.fx.limiter)
                .put("balance", c.fx.balance.toDouble())
                .put("stereoX", c.fx.stereoX.toDouble())
                .put("mono", c.fx.mono)
                .put("tempoEnabled", c.fx.tempoEnabled)
                .put("tempo", c.fx.tempo.toDouble())
                .put("appVolume", c.fx.appVolume.toDouble()),
        )
        .put(
            "reverb",
            JSONObject()
                .put("enabled", c.reverb.enabled)
                .put("preset", c.reverb.preset)
                .put("size", c.reverb.size)
                .put("decay", c.reverb.decay)
                .put("damp", c.reverb.damp)
                .put("filter", c.reverb.filter)
                .put("delay", c.reverb.delay)
                .put("delayLevel", c.reverb.delayLevel)
                .put("level", c.reverb.level),
        )
        .put(
            "custom",
            JSONArray().also { a ->
                c.custom.forEach {
                    a.put(
                        JSONObject()
                            .put("id", it.id)
                            .put("name", it.name)
                            .put("vals", floats(it.vals))
                            .put("preamp", it.preamp.toDouble())
                            .put("bassPct", it.bassPct)
                            .put("treblePct", it.treblePct)
                    )
                }
            },
        )

    private fun parse(o: JSONObject): EqConfig {
        val f = o.optJSONObject("fx") ?: JSONObject()
        val r = o.optJSONObject("reverb") ?: JSONObject()
        val c = o.optJSONArray("custom") ?: JSONArray()
        return EqConfig(
            preamp = o.optDouble("preamp", 0.0).toFloat(),
            gains = floats(o.optJSONArray("gains")),
            bass = o.optInt("bass"),
            treble = o.optInt("treble"),
            preset = o.optString("preset", "flat"),
            subTab = o.optString("subTab", "eq"),
            fx = FxConfig(
                limiter = f.optBoolean("limiter"),
                balance = f.optDouble("balance", 0.0).toFloat(),
                stereoX = f.optDouble("stereoX", 0.0).toFloat(),
                mono = f.optBoolean("mono"),
                tempoEnabled = f.optBoolean("tempoEnabled"),
                tempo = f.optDouble("tempo", 1.0).toFloat(),
                appVolume = f.optDouble("appVolume", 100.0).toFloat(),
            ),
            reverb = ReverbConfig(
                enabled = r.optBoolean("enabled"),
                preset = r.optString("preset", "custom"),
                size = r.optInt("size"),
                decay = r.optInt("decay"),
                damp = r.optInt("damp"),
                filter = r.optInt("filter"),
                delay = r.optInt("delay"),
                delayLevel = r.optInt("delayLevel"),
                level = r.optInt("level"),
            ),
            custom = List(c.length()) {
                val p = c.getJSONObject(it)
                CustomPreset(
                    id = p.getString("id"),
                    name = p.getString("name"),
                    vals = floats(p.optJSONArray("vals")),
                    preamp = p.optDouble("preamp", 0.0).toFloat(),
                    bassPct = p.optInt("bassPct"),
                    treblePct = p.optInt("treblePct"),
                )
            },
        )
    }
}

/** Эквалайзер в звуковом тракте ExoPlayer (16 бит и float). */
object EqProcessor : BaseAudioProcessor() {
    private var dsp: EqDsp? = null

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val pcm = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (!pcm || inputAudioFormat.channelCount !in 1..8) return AudioProcessor.AudioFormat.NOT_SET
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val engine = dsp
        engine?.update(EqStore.live)
        if (engine == null || engine.neutral || SpatialAudioStore.live.hasActiveMode) {
            out.put(inputBuffer)
        } else {
            val float = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
            val channels = inputAudioFormat.channelCount
            val frame = channels * if (float) 4 else 2
            inputBuffer.order(ByteOrder.nativeOrder())
            while (inputBuffer.remaining() >= frame) {
                for (ch in 0 until channels) {
                    engine.frame[ch] = if (float) inputBuffer.float.toDouble() else inputBuffer.short / 32768.0
                }
                engine.process()
                for (ch in 0 until channels) {
                    val v = engine.frame[ch]
                    if (float) out.putFloat(v.coerceIn(-1.0, 1.0).toFloat())
                    else out.putShort((v * 32768).roundToInt().coerceIn(-32768, 32767).toShort())
                }
            }
        }
        out.flip()
    }

    override fun onFlush() {
        // Новый трек или перемотка: чистая память фильтров и хвоста реверберации.
        dsp = if (inputAudioFormat.sampleRate > 0) {
            EqDsp(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        } else {
            null
        }
    }

    override fun onReset() {
        dsp = null
    }
}

private class BeatSink(sink: AudioSink) : ForwardingAudioSink(sink) {
    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        BeatMeter.configure(inputFormat)
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        BeatMeter.analyze(buffer, presentationTimeUs)
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val us = super.getCurrentPositionUs(sourceEnded)
        if (us != AudioSink.CURRENT_POSITION_NOT_SET) BeatMeter.setPlayed(us)
        return us
    }

    override fun play() {
        BeatMeter.setPlaying(true)
        super.play()
    }

    override fun pause() {
        BeatMeter.setPlaying(false)
        super.pause()
    }

    override fun flush() {
        BeatMeter.reset()
        super.flush()
    }
}

private class VocalRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    init {
        SpatialAudioStore.init(context)
        SoundStore.init(context)
    }

    // Эквалайзер и эффекты работают в HiResSink (страница «Звук»); DefaultAudioSink принимает float без урезания до 16 бит.
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink = BeatSink(HiResSink(DefaultAudioSink.Builder(context)
        .setEnableFloatOutput(true)
        // На float-пути темп меняет AudioTrack: Sonic там не работает.
        .setEnableAudioTrackPlaybackParams(true)
        // Короткий буфер: ползунки эквалайзера слышны без заметной задержки.
        .setAudioTrackBufferSizeProvider(
            DefaultAudioTrackBufferSizeProvider.Builder()
                .setMinPcmBufferDurationUs(200_000)
                .setMaxPcmBufferDurationUs(300_000)
                .build()
        )
        .build()))
}

/** Последний трек и позиция между запусками. */
object ResumePoint {
    private const val ID = "enplayer_resume_id"
    private const val POSITION = "enplayer_resume_position"
    private const val DURATION = "enplayer_resume_duration"

    private fun prefs(context: Context) = context.getSharedPreferences("enplayer", 0)

    fun id(context: Context): String? = prefs(context).getString(ID, null)
    fun positionMs(context: Context): Long = prefs(context).getLong(POSITION, 0L)
    fun durationMs(context: Context): Long = prefs(context).getLong(DURATION, 0L)

    fun save(context: Context, id: String, positionMs: Long, durationMs: Long) {
        prefs(context).edit().putString(ID, id).putLong(POSITION, positionMs).putLong(DURATION, durationMs).apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(ID).remove(POSITION).remove(DURATION).apply()
    }
}

/** Пишет позицию раз в секунду и при паузе/перемотке; работает и без открытого экрана. */
private class ResumeSaver(private val context: Context, private val player: ExoPlayer) : Player.Listener, Runnable {
    private val handler = Handler(Looper.getMainLooper())

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        handler.removeCallbacks(this)
        save()
        if (isPlaying) handler.postDelayed(this, 1000)
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) = save()

    override fun run() {
        save()
        handler.postDelayed(this, 1000)
    }

    private fun save() {
        // Пустой плеер (после «×») не затирает сохранённую точку.
        val id = player.currentMediaItem?.mediaId ?: return
        val known = if (ResumePoint.id(context) == id) ResumePoint.durationMs(context) else 0L
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: known
        ResumePoint.save(context, id, player.currentPosition.coerceAtLeast(0L), duration)
    }
}

/** Один ExoPlayer на процесс: им пользуются ViewModel и сервис. */
object PlaybackEngine {
    private var exo: ExoPlayer? = null
    private var listener: Player.Listener? = null
    var onNext: () -> Unit = {}
        private set
    var onPrev: () -> Unit = {}
        private set

    /** Перемешивание: общее для приложения и системной панели. */
    var shuffle by mutableStateOf(false)
        private set

    /** Сервис обновляет по нему значок на панели. */
    var onShuffleChanged: () -> Unit = {}

    var onClosed: () -> Unit = {}
        private set

    /** Темп из эквалайзера. */
    fun applySpeed() {
        val p = exo ?: return
        if (p.playbackParameters.speed != EqStore.speed) p.playbackParameters = PlaybackParameters(EqStore.speed)
    }

    fun toggleShuffle(): Boolean {
        shuffle = !shuffle
        onShuffleChanged()
        return shuffle
    }

    fun player(context: Context): ExoPlayer = exo ?: ExoPlayer.Builder(context.applicationContext, VocalRenderersFactory(context.applicationContext))
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .build()
        .also {
            exo = it
            it.addListener(ResumeSaver(context.applicationContext, it))
            EqStore.load(context.applicationContext)
            applySpeed()
        }

    fun bind(l: Player.Listener, next: () -> Unit, prev: () -> Unit, closed: () -> Unit) {
        onClosed = closed
        listener?.let { exo?.removeListener(it) }
        listener = l
        exo?.addListener(l)
        onNext = next
        onPrev = prev
    }
}

/** next/prev из уведомления и гарнитуры идут в очередь приложения (HTML playNext/playPrev). */
private class QueuePlayer(player: Player) : ForwardingPlayer(player) {
    private val listeners = java.util.concurrent.CopyOnWriteArraySet<Player.Listener>()
    private var lastDvc = SoundStore.dvc

    // DVC: громкость приложения в системной панели (вторая полоса, как у ТВ/Chromecast) и на кнопках телефона.
    private val onDvc: () -> Unit = {
        val dvc = SoundStore.dvc
        if (dvc != lastDvc) {
            lastDvc = dvc
            val info = deviceInfo
            val commands = availableCommands
            listeners.forEach {
                it.onDeviceInfoChanged(info)
                it.onAvailableCommandsChanged(commands)
            }
        }
        val volume = deviceVolume
        val muted = isDeviceMuted
        listeners.forEach { it.onDeviceVolumeChanged(volume, muted) }
    }

    init {
        SoundStore.dvcListeners.add(onDvc)
    }

    override fun addListener(listener: Player.Listener) {
        listeners.add(listener)
        super.addListener(listener)
    }

    override fun removeListener(listener: Player.Listener) {
        listeners.remove(listener)
        super.removeListener(listener)
    }

    override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
        .addAll(
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
        )
        .apply {
            if (SoundStore.dvc) addAll(
                Player.COMMAND_GET_DEVICE_VOLUME,
                Player.COMMAND_SET_DEVICE_VOLUME,
                Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS,
                Player.COMMAND_ADJUST_DEVICE_VOLUME,
                Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS,
            )
        }
        .build()

    override fun getDeviceInfo(): androidx.media3.common.DeviceInfo =
        if (SoundStore.dvc) androidx.media3.common.DeviceInfo.Builder(androidx.media3.common.DeviceInfo.PLAYBACK_TYPE_REMOTE)
            .setMinVolume(0)
            .setMaxVolume(100)
            .build()
        else super.getDeviceInfo()

    override fun getDeviceVolume(): Int = if (SoundStore.dvc) SoundStore.volume else super.getDeviceVolume()
    override fun isDeviceMuted(): Boolean = if (SoundStore.dvc) SoundStore.muted else super.isDeviceMuted()

    @Deprecated("Deprecated in Java")
    override fun setDeviceVolume(volume: Int) {
        if (SoundStore.dvc) SoundStore.setVolume(volume) else @Suppress("DEPRECATION") super.setDeviceVolume(volume)
    }

    override fun setDeviceVolume(volume: Int, flags: Int) {
        if (SoundStore.dvc) SoundStore.setVolume(volume) else super.setDeviceVolume(volume, flags)
    }

    @Deprecated("Deprecated in Java")
    override fun increaseDeviceVolume() {
        if (SoundStore.dvc) SoundStore.setVolume(SoundStore.volume + DVC_STEP) else @Suppress("DEPRECATION") super.increaseDeviceVolume()
    }

    override fun increaseDeviceVolume(flags: Int) {
        if (SoundStore.dvc) SoundStore.setVolume(SoundStore.volume + DVC_STEP) else super.increaseDeviceVolume(flags)
    }

    @Deprecated("Deprecated in Java")
    override fun decreaseDeviceVolume() {
        if (SoundStore.dvc) SoundStore.setVolume(SoundStore.volume - DVC_STEP) else @Suppress("DEPRECATION") super.decreaseDeviceVolume()
    }

    override fun decreaseDeviceVolume(flags: Int) {
        if (SoundStore.dvc) SoundStore.setVolume(SoundStore.volume - DVC_STEP) else super.decreaseDeviceVolume(flags)
    }

    @Deprecated("Deprecated in Java")
    override fun setDeviceMuted(muted: Boolean) {
        if (SoundStore.dvc) SoundStore.setMuted(muted) else @Suppress("DEPRECATION") super.setDeviceMuted(muted)
    }

    override fun setDeviceMuted(muted: Boolean, flags: Int) {
        if (SoundStore.dvc) SoundStore.setMuted(muted) else super.setDeviceMuted(muted, flags)
    }

    fun detachDvc() {
        SoundStore.dvcListeners.remove(onDvc)
    }

    override fun isCommandAvailable(command: Int) = availableCommands.contains(command)
    override fun hasNextMediaItem() = true
    override fun hasPreviousMediaItem() = true
    override fun seekToNext() = PlaybackEngine.onNext()
    override fun seekToNextMediaItem() = PlaybackEngine.onNext()
    override fun seekToPrevious() = PlaybackEngine.onPrev()
    override fun seekToPreviousMediaItem() = PlaybackEngine.onPrev()
}

private const val DVC_STEP = 5

private val SHUFFLE_COMMAND = SessionCommand("com.enplayer.SHUFFLE", Bundle.EMPTY)
private val CLOSE_COMMAND = SessionCommand("com.enplayer.CLOSE", Bundle.EMPTY)

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var queuePlayer: QueuePlayer? = null

    /** Порядок важен: первая кнопка встаёт слева, вторая справа. */
    private fun panelButtons(): List<CommandButton> = listOf(
        CommandButton.Builder()
            .setDisplayName("Перемешивание")
            .setIconResId(
                if (PlaybackEngine.shuffle) R.drawable.ic_media_shuffle_on else R.drawable.ic_media_shuffle_off
            )
            .setSessionCommand(SHUFFLE_COMMAND)
            .build(),
        CommandButton.Builder()
            .setDisplayName("Закрыть")
            .setIconResId(R.drawable.ic_media_close)
            .setSessionCommand(CLOSE_COMMAND)
            .build(),
    )

    private val callback = object : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult = MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(
                MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                    .add(SHUFFLE_COMMAND)
                    .add(CLOSE_COMMAND)
                    .build()
            )
            .build()

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                SHUFFLE_COMMAND.customAction -> PlaybackEngine.toggleShuffle()
                CLOSE_COMMAND.customAction -> close()
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    /** Останавливает песню и убирает системную панель. */
    private fun close() {
        val player = PlaybackEngine.player(this)
        player.pause()
        player.stop()
        player.clearMediaItems()
        PlaybackEngine.onClosed()
        stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java)
            .cancel(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID)
        stopSelf()
    }

    override fun onCreate() {
        super.onCreate()
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val wrapped = QueuePlayer(PlaybackEngine.player(this)).also { queuePlayer = it }
        session = MediaSession.Builder(this, wrapped)
            .setSessionActivity(open)
            .setCallback(callback)
            .setCustomLayout(panelButtons())
            .build()
            .also { addSession(it) }
        PlaybackEngine.onShuffleChanged = { session?.setCustomLayout(panelButtons()) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        // Плеер не освобождаем: он общий с ViewModel.
        PlaybackEngine.onShuffleChanged = {}
        session?.release()
        session = null
        queuePlayer?.detachDvc()
        queuePlayer = null
        super.onDestroy()
    }
}
