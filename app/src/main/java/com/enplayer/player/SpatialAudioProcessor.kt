package com.enplayer.player

import android.content.Context
import android.content.SharedPreferences
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Единый чистый DSP-движок для «Пространственное аудио».
 * Взаимоисключение: одновременно активен только ОДИН режим
 * (3D / 8D / Кинозал / Real Bass / Динамический бас) — без наложения и искажений.
 */
object SpatialAudioStore {
    private const val PREFS_NAME = "enplayer"
    private const val KEY_MODE = "enplayer_spatial_mode_v1"
    private const val KEY_IMM = "enplayer_imm3d_v1"
    private const val KEY_REAL_BASS = "enplayer_real_bass_v1"
    private const val KEY_DYN_BASS = "enplayer_dyn_bass_v1"

    data class Snapshot(
        val mode: String = "off",
        val realBass: String = "off",
        val dynOn: Boolean = false,
        val dynVal: Int = 0,
        val spatialAmount: Int = 78,
        val width: Int = 100,
        val depth: Int = 100,
        val height: Int = 100,
        val centerX: Int = 0,
        val centerZ: Int = 0,
        val bassChar: Int = 24,
        val vocalClarity: Int = 22,
        val air: Float = 2.0f,
        val eq6: IntArray = IntArray(6),
    ) {
        val hasSpatialMode: Boolean get() = mode != "off"
        val hasRealBass: Boolean get() = !hasSpatialMode && realBass != "off"
        val hasDynBass: Boolean get() = !hasSpatialMode && realBass == "off" && dynOn && dynVal != 0
        val hasActiveMode: Boolean get() = hasSpatialMode || hasRealBass || hasDynBass
        val isNeutral: Boolean get() = !hasActiveMode
    }

    @Volatile
    var live: Snapshot = Snapshot()
        private set

    @Volatile
    private var initialized = false

    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            fun reload() {
                live = readSnapshot(prefs)
            }
            val l = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == KEY_MODE || key == KEY_IMM || key == KEY_REAL_BASS || key == KEY_DYN_BASS || key == null) {
                    reload()
                }
            }
            listener = l
            prefs.registerOnSharedPreferenceChangeListener(l)
            reload()
            initialized = true
        }
    }

    private fun readSnapshot(prefs: SharedPreferences): Snapshot {
        val mode = prefs.getString(KEY_MODE, null) ?: "off"
        val realBass = prefs.getString(KEY_REAL_BASS, null) ?: "off"
        var dynOn = false
        var dynVal = 0
        runCatching {
            val o = JSONObject(prefs.getString(KEY_DYN_BASS, null) ?: "{}")
            dynOn = o.optBoolean("on", false)
            dynVal = o.optInt("val", 0).coerceIn(-5, 5)
        }
        var spatialAmount = 78
        var width = 100
        var depth = 100
        var height = 100
        var centerX = 0
        var centerZ = 0
        var bassChar = 24
        var vocalClarity = 22
        var air = 2.0f
        val eq6 = IntArray(6)
        runCatching {
            val raw = prefs.getString(KEY_IMM, null)
            if (!raw.isNullOrEmpty()) {
                val o = JSONObject(raw)
                spatialAmount = o.optInt("spatialAmount", spatialAmount).coerceIn(0, 100)
                width = o.optInt("width", width).coerceIn(0, 100)
                depth = o.optInt("depth", depth).coerceIn(0, 100)
                height = o.optInt("height", height).coerceIn(0, 100)
                centerX = o.optInt("centerX", centerX).coerceIn(-100, 100)
                centerZ = o.optInt("centerZ", centerZ).coerceIn(-100, 100)
                bassChar = o.optInt("bassChar", bassChar).coerceIn(-100, 100)
                vocalClarity = o.optInt("vocalClarity", vocalClarity).coerceIn(-100, 100)
                air = o.optDouble("air", air.toDouble()).toFloat().coerceIn(-12f, 12f)
                val arr = o.optJSONArray("eq6")
                if (arr != null && arr.length() == 6) {
                    for (i in 0 until 6) eq6[i] = arr.optInt(i, 0).coerceIn(-12, 12)
                }
            }
        }
        return Snapshot(
            mode = mode,
            realBass = realBass,
            dynOn = dynOn,
            dynVal = dynVal,
            spatialAmount = spatialAmount,
            width = width,
            depth = depth,
            height = height,
            centerX = centerX,
            centerZ = centerZ,
            bassChar = bassChar,
            vocalClarity = vocalClarity,
            air = air,
            eq6 = eq6,
        )
    }
}

/** Real-time PCM16 / PCM_FLOAT AudioProcessor (без щелчков и перегруза). */
object SpatialAudioProcessor : BaseAudioProcessor() {
    private var dsp: SpatialDsp? = null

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
        val snap = SpatialAudioStore.live
        engine?.update(snap)
        if (engine == null || snap.isNeutral) {
            out.put(inputBuffer)
        } else {
            val isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
            val channels = inputAudioFormat.channelCount
            val frameBytes = channels * if (isFloat) 4 else 2
            inputBuffer.order(ByteOrder.nativeOrder())
            while (inputBuffer.remaining() >= frameBytes) {
                for (ch in 0 until channels) {
                    engine.frame[ch] = if (isFloat) inputBuffer.float.toDouble() else inputBuffer.short / 32768.0
                }
                engine.process()
                for (ch in 0 until channels) {
                    val v = engine.frame[ch]
                    if (isFloat) out.putFloat(v.coerceIn(-0.999, 0.999).toFloat())
                    else out.putShort((v * 32767.0).roundToInt().coerceIn(-32768, 32767).toShort())
                }
            }
        }
        out.flip()
    }

    override fun onFlush() {
        dsp = if (inputAudioFormat.sampleRate > 0 && inputAudioFormat.channelCount in 1..8) {
            SpatialDsp(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        } else {
            null
        }
    }

    override fun onReset() {
        dsp = null
    }
}

private class SpBiquad {
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0
    private val z1 = DoubleArray(8)
    private val z2 = DoubleArray(8)

    fun reset() {
        z1.fill(0.0)
        z2.fill(0.0)
    }

    fun peaking(rate: Int, freq: Double, q: Double, gainDb: Double) {
        if (abs(gainDb) < 0.05) { setIdentity(); return }
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freq.coerceIn(20.0, rate * 0.45) / rate
        val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.1))
        val c = cos(w0)
        val a0 = 1.0 + alpha / a
        b0 = (1.0 + alpha * a) / a0
        b1 = (-2.0 * c) / a0
        b2 = (1.0 - alpha * a) / a0
        a1 = (-2.0 * c) / a0
        a2 = (1.0 - alpha / a) / a0
    }

    fun lowShelf(rate: Int, freq: Double, q: Double, gainDb: Double) {
        if (abs(gainDb) < 0.05) { setIdentity(); return }
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freq.coerceIn(20.0, rate * 0.45) / rate
        val c = cos(w0)
        val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.1))
        val sq = 2.0 * sqrt(a) * alpha
        val a0 = (a + 1.0) + (a - 1.0) * c + sq
        b0 = (a * ((a + 1.0) - (a - 1.0) * c + sq)) / a0
        b1 = (2.0 * a * ((a - 1.0) - (a + 1.0) * c)) / a0
        b2 = (a * ((a + 1.0) - (a - 1.0) * c - sq)) / a0
        a1 = (-2.0 * ((a - 1.0) + (a + 1.0) * c)) / a0
        a2 = ((a + 1.0) + (a - 1.0) * c - sq) / a0
    }

    fun highShelf(rate: Int, freq: Double, q: Double, gainDb: Double) {
        if (abs(gainDb) < 0.05) { setIdentity(); return }
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freq.coerceIn(20.0, rate * 0.45) / rate
        val c = cos(w0)
        val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.1))
        val sq = 2.0 * sqrt(a) * alpha
        val a0 = (a + 1.0) - (a - 1.0) * c + sq
        b0 = (a * ((a + 1.0) + (a - 1.0) * c + sq)) / a0
        b1 = (-2.0 * a * ((a - 1.0) + (a + 1.0) * c)) / a0
        b2 = (a * ((a + 1.0) + (a - 1.0) * c - sq)) / a0
        a1 = (2.0 * ((a - 1.0) - (a + 1.0) * c)) / a0
        a2 = ((a + 1.0) - (a - 1.0) * c - sq) / a0
    }

    private fun setIdentity() {
        b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
    }

    fun run(ch: Int, x: Double): Double {
        val y = b0 * x + z1[ch]
        z1[ch] = b1 * x - a1 * y + z2[ch]
        z2[ch] = b2 * x - a2 * y
        return y
    }
}

private class SpDelayLine(maxSamples: Int) {
    private val buf = DoubleArray(maxSamples.coerceAtLeast(64))
    private var idx = 0

    fun reset() {
        buf.fill(0.0)
        idx = 0
    }

    fun write(x: Double) {
        buf[idx] = x
        idx++
        if (idx >= buf.size) idx = 0
    }

    fun read(delaySamples: Int): Double {
        var r = idx - delaySamples.coerceIn(1, buf.size - 1)
        if (r < 0) r += buf.size
        return buf[r]
    }

    /** Линейная интерполяция дробной задержки — 0 щелчков и хрипов при движении 8D. */
    fun readFrac(delaySamples: Double): Double {
        val d = delaySamples.coerceIn(1.0, (buf.size - 2).toDouble())
        val base = floor(d)
        val frac = d - base
        var r0 = idx - base.toInt()
        if (r0 < 0) r0 += buf.size
        var r1 = r0 - 1
        if (r1 < 0) r1 += buf.size
        return buf[r0] * (1.0 - frac) + buf[r1] * frac
    }
}

private class SpatialDsp(private val rate: Int, private val channels: Int) {
    val frame = DoubleArray(channels)

    private var lastSnap: SpatialAudioStore.Snapshot? = null
    private var snap = SpatialAudioStore.Snapshot()

    // 3D (6-полосный EQ + характер звучания)
    private val eq6Freqs = doubleArrayOf(60.0, 180.0, 500.0, 1500.0, 4500.0, 11000.0)
    private val immEq = Array(6) { SpBiquad() }
    private val immBass = SpBiquad()
    private val immVocal = SpBiquad()
    private val immAir = SpBiquad()

    // Real Bass (из HTML REAL_BASS_PRESETS, с чистым запасом громкости)
    private val rbBands = Array(4) { SpBiquad() }
    private var rbPreGain = 1.0
    private var rbPostGain = 1.0

    // Динамический бас (-5..+5)
    private val dynFilter = SpBiquad()
    private var dynLpL = 0.0
    private var dynLpR = 0.0
    private var dynEnv = 0.0
    private var dynLastGain = -999.0
    private var dynTick = 0
    private val lp110Alpha = 1.0 - exp(-2.0 * PI * 110.0 / rate)

    // Новый чистый YouTube-style 8D: полный плавный круг лево ↔ право (9.5 сек) с дробной ITD
    private var orbitPhase = 0.0
    private val orbitInc = (2.0 * PI) / (rate * 9.5)
    private var shadowL = 0.0
    private var shadowR = 0.0
    private val shadowAlpha = 1.0 - exp(-2.0 * PI * 2800.0 / rate)
    private val itdDelayL = SpDelayLine((rate * 0.002).toInt() + 16)
    private val itdDelayR = SpDelayLine((rate * 0.002).toInt() + 16)
    private val amb8dL = SpDelayLine((rate * 0.06).toInt() + 16)
    private val amb8dR = SpDelayLine((rate * 0.06).toInt() + 16)
    private val tap8dL = (rate * 0.026).toInt()
    private val tap8dR = (rate * 0.039).toInt()

    // 3D и Кинозал (чистый мягкий зал без перегруза)
    private val cinemaBass = SpBiquad()
    private val cinemaAir = SpBiquad()
    private val hallL = SpDelayLine((rate * 0.12).toInt() + 16)
    private val hallR = SpDelayLine((rate * 0.12).toInt() + 16)
    private val d3dL = (rate * 0.015).toInt()
    private val d3dR = (rate * 0.022).toInt()
    private val dCin1 = (rate * 0.029).toInt()
    private val dCin2 = (rate * 0.049).toInt()
    private val dCin3 = (rate * 0.077).toInt()

    // Чистый защитный лимитер-огибающая (без хрипа!)
    private var limGain = 1.0

    init {
        cinemaBass.lowShelf(rate, 80.0, 0.72, 3.0)
        cinemaAir.highShelf(rate, 9500.0, 0.7, -1.0)
    }

    fun update(next: SpatialAudioStore.Snapshot) {
        if (next == lastSnap) return
        val modeChanged = lastSnap?.mode != next.mode || lastSnap?.realBass != next.realBass
        lastSnap = next
        snap = next

        if (modeChanged) {
            itdDelayL.reset(); itdDelayR.reset()
            amb8dL.reset(); amb8dR.reset()
            hallL.reset(); hallR.reset()
            shadowL = 0.0; shadowR = 0.0
            for (b in rbBands) b.reset()
            for (b in immEq) b.reset()
            immBass.reset(); immVocal.reset(); immAir.reset()
            dynFilter.reset()
            limGain = 1.0
        }

        // 3D EQ + характер звучания
        for (i in 0 until 6) {
            val g = next.eq6[i].toDouble()
            when (i) {
                0 -> immEq[i].lowShelf(rate, eq6Freqs[i], 1.05, g)
                5 -> immEq[i].highShelf(rate, eq6Freqs[i], 1.05, g)
                else -> immEq[i].peaking(rate, eq6Freqs[i], 1.05, g)
            }
        }
        immBass.lowShelf(rate, 95.0, 0.75, (next.bassChar / 100.0) * 5.0)
        immVocal.peaking(rate, 2200.0, 1.1, (next.vocalClarity / 100.0) * 4.5)
        immAir.highShelf(rate, 11000.0, 0.7, next.air.toDouble() * 0.85)

        // Real Bass: правильный pre-headroom до фильтров, чтобы не было хрипа!
        // Для «Хард бас» — чуть более громкий и плотный выход по запросу пользователя.
        when (next.realBass) {
            "infra" -> {
                rbPreGain = 0.42
                rbPostGain = 1.05
                rbBands[0].lowShelf(rate, 34.0, 0.78, 9.5)
                rbBands[1].peaking(rate, 44.0, 1.8, 7.0)
                rbBands[2].peaking(rate, 135.0, 1.2, -4.5)
                rbBands[3].peaking(rate, 280.0, 1.2, -3.5)
            }
            "clean" -> {
                rbPreGain = 0.56
                rbPostGain = 1.06
                rbBands[0].peaking(rate, 58.0, 1.1, 5.5)
                rbBands[1].peaking(rate, 240.0, 1.4, -4.5)
                rbBands[2].peaking(rate, 480.0, 1.1, -1.5)
                rbBands[3].highShelf(rate, 7500.0, 0.7, 3.0)
            }
            "deep" -> {
                rbPreGain = 0.44
                rbPostGain = 1.08
                rbBands[0].lowShelf(rate, 62.0, 0.7, 8.5)
                rbBands[1].peaking(rate, 92.0, 1.0, 5.5)
                rbBands[2].peaking(rate, 290.0, 1.2, -2.0)
                rbBands[3].highShelf(rate, 10000.0, 0.7, 2.0)
            }
            "hard" -> {
                rbPreGain = 0.46
                rbPostGain = 1.22
                rbBands[0].lowShelf(rate, 55.0, 0.8, 9.0)
                rbBands[1].peaking(rate, 78.0, 1.6, 8.0)
                rbBands[2].peaking(rate, 145.0, 1.3, 4.5)
                rbBands[3].peaking(rate, 340.0, 1.2, -3.5)
            }
            else -> {
                rbPreGain = 1.0
                rbPostGain = 1.0
                for (b in rbBands) b.peaking(rate, 100.0, 1.0, 0.0)
            }
        }
    }

    fun process() {
        var l = frame[0]
        var r = if (channels >= 2) frame[1] else l

        // Строго ОДИН активный режим за раз (без наложения и искажений)
        when {
            snap.hasSpatialMode -> when (snap.mode) {
                "3d" -> {
                    // Чистый запас громкости до 6-полосного EQ + ширины
                    l *= 0.62
                    r *= 0.62
                    for (i in 0 until 6) {
                        l = immEq[i].run(0, l)
                        r = immEq[i].run(1, r)
                    }
                    l = immBass.run(0, l)
                    r = immBass.run(1, r)
                    l = immVocal.run(0, l)
                    r = immVocal.run(1, r)
                    l = immAir.run(0, l)
                    r = immAir.run(1, r)

                    val amt = (snap.spatialAmount / 100.0).coerceIn(0.0, 1.0)
                    val widthGain = 1.0 + (snap.width / 100.0) * 0.55 * amt
                    val depthMix = (snap.depth / 100.0) * 0.22 * amt
                    val heightMix = (snap.height / 100.0) * 0.10 * amt
                    val mid = 0.5 * (l + r)
                    val side = 0.5 * (l - r) * widthGain
                    var wl = mid + side
                    var wr = mid - side

                    hallL.write(wl * 0.42 + hallR.read(d3dR) * 0.12)
                    hallR.write(wr * 0.42 + hallL.read(d3dL) * 0.12)
                    wl = wl * 0.92 + hallL.read(d3dL) * (depthMix + heightMix * 0.5)
                    wr = wr * 0.92 + hallR.read(d3dR) * (depthMix + heightMix * 0.5)

                    val bal = (snap.centerX / 100.0).coerceIn(-1.0, 1.0) * 0.22
                    l = wl * (1.0 - bal.coerceAtLeast(0.0)) * 1.15
                    r = wr * (1.0 + bal.coerceAtMost(0.0)) * 1.15
                }

                "8d" -> {
                    // 8D Ultra (по эталону 91241.mp4):
                    // - без резкого глушения одного уха (плавный сбалансированный сдвиг ±19%)
                    // - широкая стереосцена (Mid/Side) + мягкая дробная ITD-задержка (0 щелчков)
                    // - тёплый глубокий зал и чистый плотный бас
                    orbitPhase += orbitInc
                    if (orbitPhase >= 2.0 * PI) orbitPhase -= 2.0 * PI

                    val pan = sin(orbitPhase)                  // -1 (лево) .. +1 (право)
                    val front = 0.5 + 0.5 * cos(orbitPhase)    // 0 (сзади) .. 1 (спереди)

                    // Расширение сцены без перегруза
                    val preL = l * 0.68
                    val preR = r * 0.68
                    val mid = 0.5 * (preL + preR)
                    val side = 0.5 * (preL - preR) * 1.42
                    val wideL = mid + side
                    val wideR = mid - side

                    // Плавная балансировка без провала ушей (как в 91241.mp4)
                    val panL = 1.0 - 0.32 * pan.coerceAtLeast(0.0)
                    val panR = 1.0 + 0.32 * pan.coerceAtMost(0.0)

                    itdDelayL.write(wideL)
                    itdDelayR.write(wideR)
                    val maxItd = rate * 0.00044
                    val dL = 1.0 + maxItd * (0.5 + 0.5 * pan)
                    val dR = 1.0 + maxItd * (0.5 - 0.5 * pan)
                    val delL = itdDelayL.readFrac(dL)
                    val delR = itdDelayR.readFrac(dR)

                    // Лёгкая тень головы сзади
                    val rearFactor = (1.0 - front) * 0.24
                    shadowL += shadowAlpha * (delL - shadowL)
                    shadowR += shadowAlpha * (delR - shadowR)
                    val earL = (delL * (1.0 - rearFactor) + shadowL * rearFactor) * panL
                    val earR = (delR * (1.0 - rearFactor) + shadowR * rearFactor) * panR

                    // Чистый, широкий и объёмный зал (эффект 8D Ultra)
                    amb8dL.write((earL + earR * 0.28) * 0.44 + amb8dR.read(tap8dR) * 0.26)
                    amb8dR.write((earR + earL * 0.28) * 0.44 + amb8dL.read(tap8dL) * 0.26)
                    l = (earL * 1.08 + amb8dL.read(tap8dL) * 0.28) * 1.08
                    r = (earR * 1.08 + amb8dR.read(tap8dR) * 0.28) * 1.08
                }

                "cinema" -> {
                    l *= 0.62
                    r *= 0.62
                    l = cinemaBass.run(0, l)
                    r = cinemaBass.run(1, r)
                    l = cinemaAir.run(0, l)
                    r = cinemaAir.run(1, r)

                    val mid = 0.5 * (l + r)
                    val side = 0.5 * (l - r) * 1.32
                    val wl = mid + side
                    val wr = mid - side

                    hallL.write(wl * 0.38 + hallR.read(dCin2) * 0.16)
                    hallR.write(wr * 0.38 + hallL.read(dCin1) * 0.16)
                    val revL = hallL.read(dCin1) * 0.22 + hallR.read(dCin2) * 0.14 + hallL.read(dCin3) * 0.08
                    val revR = hallR.read(dCin1) * 0.22 + hallL.read(dCin2) * 0.14 + hallR.read(dCin3) * 0.08
                    l = (wl * 0.88 + revL) * 1.18
                    r = (wr * 0.88 + revR) * 1.18
                }
            }

            snap.hasRealBass -> {
                l *= rbPreGain
                r *= rbPreGain
                for (i in 0 until 4) {
                    l = rbBands[i].run(0, l)
                    r = rbBands[i].run(1, r)
                }
                l *= rbPostGain
                r *= rbPostGain
            }

            snap.hasDynBass -> {
                l *= 0.64
                r *= 0.64
                dynLpL += lp110Alpha * (l - dynLpL)
                dynLpR += lp110Alpha * (r - dynLpR)
                val bassMag = 0.5 * (abs(dynLpL) + abs(dynLpR))
                val coeff = if (bassMag > dynEnv) 0.012 else 0.0004
                dynEnv += coeff * (bassMag - dynEnv)
                dynTick++
                if (dynTick >= 64) {
                    dynTick = 0
                    val strength = snap.dynVal.toDouble() / 5.0
                    val targetGain = if (strength >= 0) {
                        strength * (3.0 + (dynEnv * 11.0).coerceAtMost(4.5))
                    } else {
                        strength * (3.5 + (dynEnv * 7.0).coerceAtMost(3.0))
                    }
                    if (abs(targetGain - dynLastGain) > 0.2) {
                        dynLastGain = targetGain
                        dynFilter.lowShelf(rate, 72.0, 0.76, targetGain)
                    }
                }
                l = dynFilter.run(0, l) * 1.18
                r = dynFilter.run(1, r) * 1.18
            }
        }

        // Прозрачный пиковый лимитер-огибающая (без хрипа и срезания волны)
        val peak = maxOf(abs(l), abs(r))
        val targetLim = if (peak > 0.90) 0.90 / peak else 1.0
        limGain += (if (targetLim < limGain) 0.35 else 0.0008) * (targetLim - limGain)
        l *= limGain
        r *= limGain

        frame[0] = tanh(l).coerceIn(-0.99, 0.99)
        if (channels >= 2) {
            frame[1] = tanh(r).coerceIn(-0.99, 0.99)
        }
    }
}
