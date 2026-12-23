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
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Единый DSP-движок для «Пространственное аудио» (3D / 8D / Кинозал / Real Bass / Динамический бас).
 * Читает те же ключи SharedPreferences("enplayer"), что и SpatialScreen.kt, и обновляется мгновенно.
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
        val bassBlocked: Boolean get() = mode == "8d" || mode == "cinema"
        val isNeutral: Boolean
            get() = mode == "off" && realBass == "off" && (!dynOn || dynVal == 0)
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

/** Real-time PCM16 / PCM_FLOAT AudioProcessor для Spatial + Real Bass + Динамического баса. */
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
                    if (isFloat) out.putFloat(v.coerceIn(-1.0, 1.0).toFloat())
                    else out.putShort((v * 32768.0).roundToInt().coerceIn(-32768, 32767).toShort())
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
}

private class SpatialDsp(private val rate: Int, private val channels: Int) {
    val frame = DoubleArray(channels)

    private var lastSnap: SpatialAudioStore.Snapshot? = null
    private var snap = SpatialAudioStore.Snapshot()

    // Фильтры 3D (6-полосный EQ + характер баса / чёткость вокала / воздух)
    private val eq6Freqs = doubleArrayOf(60.0, 180.0, 500.0, 1500.0, 4500.0, 11000.0)
    private val immEq = Array(6) { SpBiquad() }
    private val immBass = SpBiquad()
    private val immVocal = SpBiquad()
    private val immAir = SpBiquad()

    // Real Bass (точные полосы из HTML REAL_BASS_PRESETS)
    private val rbBands = Array(4) { SpBiquad() }

    // Динамический бас (огибающая < 110 Гц + динамический lowshelf 72 Гц)
    private val dynFilter = SpBiquad()
    private var dynLpL = 0.0
    private var dynLpR = 0.0
    private var dynEnv = 0.0
    private var dynLastGain = -999.0
    private var dynTick = 0

    // Обновлённый плавный 8D-движок: бас по центру, мягкое вращение 360° без укачивания
    private var orbitPhase = 0.0
    private val orbitInc = (2.0 * PI) / (rate * 12.0) // 1 полный круг за 12 секунд
    private var low8dL = 0.0
    private var low8dR = 0.0
    private var shadowL = 0.0
    private var shadowR = 0.0
    private val lp140Alpha = 1.0 - exp(-2.0 * PI * 140.0 / rate)
    private val shadowAlpha = 1.0 - exp(-2.0 * PI * 3200.0 / rate)
    private val itdDelayL = SpDelayLine((rate * 0.002).toInt() + 8)
    private val itdDelayR = SpDelayLine((rate * 0.002).toInt() + 8)
    private val amb8dL = SpDelayLine((rate * 0.06).toInt() + 8)
    private val amb8dR = SpDelayLine((rate * 0.06).toInt() + 8)
    private val tap8dL = (rate * 0.031).toInt()
    private val tap8dR = (rate * 0.043).toInt()

    // 3D ранние отражения и Кинозал (5.1.2 hall)
    private val cinemaBass = SpBiquad()
    private val cinemaAir = SpBiquad()
    private val hallL = SpDelayLine((rate * 0.12).toInt() + 16)
    private val hallR = SpDelayLine((rate * 0.12).toInt() + 16)
    private val d3dL = (rate * 0.017).toInt()
    private val d3dR = (rate * 0.024).toInt()
    private val dCin1 = (rate * 0.028).toInt()
    private val dCin2 = (rate * 0.047).toInt()
    private val dCin3 = (rate * 0.073).toInt()

    init {
        cinemaBass.lowShelf(rate, 80.0, 0.75, 3.5)
        cinemaAir.highShelf(rate, 9500.0, 0.7, -1.2)
    }

    fun update(next: SpatialAudioStore.Snapshot) {
        if (next == lastSnap) return
        val modeChanged = lastSnap?.mode != next.mode
        lastSnap = next
        snap = next

        if (modeChanged) {
            itdDelayL.reset(); itdDelayR.reset()
            amb8dL.reset(); amb8dR.reset()
            hallL.reset(); hallR.reset()
            low8dL = 0.0; low8dR = 0.0
            shadowL = 0.0; shadowR = 0.0
        }

        // Обновление 3D EQ + характер звучания
        for (i in 0 until 6) {
            val g = next.eq6[i].toDouble()
            when (i) {
                0 -> immEq[i].lowShelf(rate, eq6Freqs[i], 1.05, g)
                5 -> immEq[i].highShelf(rate, eq6Freqs[i], 1.05, g)
                else -> immEq[i].peaking(rate, eq6Freqs[i], 1.05, g)
            }
        }
        immBass.lowShelf(rate, 95.0, 0.75, (next.bassChar / 100.0) * 6.0)
        immVocal.peaking(rate, 2200.0, 1.1, (next.vocalClarity / 100.0) * 5.0)
        immAir.highShelf(rate, 11000.0, 0.7, next.air.toDouble())

        // Обновление полос Real Bass (из HTML REAL_BASS_PRESETS)
        val rbActive = if (next.bassBlocked) "off" else next.realBass
        when (rbActive) {
            "infra" -> {
                rbBands[0].lowShelf(rate, 34.0, 0.8, 11.0)
                rbBands[1].peaking(rate, 42.0, 2.0, 9.0)
                rbBands[2].peaking(rate, 135.0, 1.2, -4.5)
                rbBands[3].peaking(rate, 280.0, 1.2, -3.5)
            }
            "clean" -> {
                rbBands[0].peaking(rate, 58.0, 1.1, 5.5)
                rbBands[1].peaking(rate, 240.0, 1.4, -4.5)
                rbBands[2].peaking(rate, 480.0, 1.1, -1.5)
                rbBands[3].highShelf(rate, 7500.0, 0.7, 3.0)
            }
            "deep" -> {
                rbBands[0].lowShelf(rate, 62.0, 0.7, 10.0)
                rbBands[1].peaking(rate, 92.0, 1.0, 6.5)
                rbBands[2].peaking(rate, 290.0, 1.2, -2.0)
                rbBands[3].highShelf(rate, 10000.0, 0.7, 2.0)
            }
            "hard" -> {
                rbBands[0].lowShelf(rate, 55.0, 0.8, 11.5)
                rbBands[1].peaking(rate, 78.0, 1.8, 10.5)
                rbBands[2].peaking(rate, 145.0, 1.3, 5.5)
                rbBands[3].peaking(rate, 340.0, 1.2, -4.0)
            }
            else -> {
                for (b in rbBands) b.peaking(rate, 100.0, 1.0, 0.0)
            }
        }
    }

    fun process() {
        var l = frame[0]
        var r = if (channels >= 2) frame[1] else l

        // 1. Real Bass (если не заблокирован режимами 8D / Кинозал)
        if (!snap.bassBlocked && snap.realBass != "off") {
            for (i in 0 until 4) {
                l = rbBands[i].run(0, l)
                r = rbBands[i].run(1, r)
            }
            // Лёгкая компенсация уровня, чтобы бас звучал плотно без перегруза
            l *= 0.82
            r *= 0.82
        }

        // 2. Динамический бас (-5..+5)
        if (!snap.bassBlocked && snap.dynOn && snap.dynVal != 0) {
            dynLpL += lp140Alpha * (l - dynLpL)
            dynLpR += lp140Alpha * (r - dynLpR)
            val bassMag = 0.5 * (abs(dynLpL) + abs(dynLpR))
            val coeff = if (bassMag > dynEnv) 0.015 else 0.0005
            dynEnv += coeff * (bassMag - dynEnv)
            dynTick++
            if (dynTick >= 64) {
                dynTick = 0
                val strength = snap.dynVal.toDouble() / 5.0
                val targetGain = if (strength >= 0) {
                    strength * (3.5 + (dynEnv * 14.0).coerceAtMost(5.5))
                } else {
                    strength * (4.0 + (dynEnv * 8.0).coerceAtMost(3.5))
                }
                if (abs(targetGain - dynLastGain) > 0.25) {
                    dynLastGain = targetGain
                    dynFilter.lowShelf(rate, 72.0, 0.78, targetGain)
                }
            }
            l = dynFilter.run(0, l)
            r = dynFilter.run(1, r)
        }

        // 3. Пространственные режимы
        when (snap.mode) {
            "3d" -> {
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
                val widthGain = 1.0 + (snap.width / 100.0) * 0.65 * amt
                val depthMix = (snap.depth / 100.0) * 0.26 * amt
                val heightMix = (snap.height / 100.0) * 0.14 * amt
                val mid = 0.5 * (l + r)
                val side = 0.5 * (l - r) * widthGain
                var wl = mid + side
                var wr = mid - side

                hallL.write(wl * 0.55 + hallR.read(d3dR) * 0.18)
                hallR.write(wr * 0.55 + hallL.read(d3dL) * 0.18)
                wl = wl * (1.0 - depthMix * 0.25) + hallL.read(d3dL) * (depthMix + heightMix * 0.5)
                wr = wr * (1.0 - depthMix * 0.25) + hallR.read(d3dR) * (depthMix + heightMix * 0.5)

                val bal = (snap.centerX / 100.0).coerceIn(-1.0, 1.0) * 0.22
                l = wl * (1.0 - bal.coerceAtLeast(0.0))
                r = wr * (1.0 + bal.coerceAtMost(0.0))
            }

            "8d" -> {
                // Новый мягкий студийный 8D:
                // - низкие частоты (< 140 Гц) остаются строго по центру (плотный бас, не кружит голову)
                // - середина и верх плавно облетают голову за 12 секунд с мягким кроссфидом
                // - лёгкая межъушная задержка (ITD до 0.38 мс) + мягкое затемнение дальнего уха
                low8dL += lp140Alpha * (l - low8dL)
                low8dR += lp140Alpha * (r - low8dR)
                val subCenter = 0.5 * (low8dL + low8dR)
                val hiL = l - low8dL
                val hiR = r - low8dR

                orbitPhase += orbitInc
                if (orbitPhase >= 2.0 * PI) orbitPhase -= 2.0 * PI
                val pan = sin(orbitPhase)          // -1 (лево) .. +1 (право)
                val front = 0.5 + 0.5 * cos(orbitPhase) // 0 (сзади) .. 1 (спереди)

                itdDelayL.write(hiL)
                itdDelayR.write(hiR)
                val maxItd = (rate * 0.00038).toInt().coerceAtLeast(1)
                val dL = (maxItd * (0.5 + 0.5 * pan)).toInt().coerceAtLeast(1)
                val dR = (maxItd * (0.5 - 0.5 * pan)).toInt().coerceAtLeast(1)
                val delL = itdDelayL.read(dL)
                val delR = itdDelayR.read(dR)

                // Мягкое затемнение дальнего уха (head-shadow)
                shadowL += shadowAlpha * (delL - shadowL)
                shadowR += shadowAlpha * (delR - shadowR)
                val farL = (pan).coerceAtLeast(0.0) * (1.0 - front * 0.35)
                val farR = (-pan).coerceAtLeast(0.0) * (1.0 - front * 0.35)
                val earL = delL * (1.0 - farL * 0.42) + shadowL * (farL * 0.42)
                val earR = delR * (1.0 - farR * 0.42) + shadowR * (farR * 0.42)

                // Плавный кроссфид с нижним порогом 0.34 (ухо никогда не «глохнет»)
                val gainL = 0.34 + 0.66 * (0.5 - 0.5 * pan)
                val gainR = 0.34 + 0.66 * (0.5 + 0.5 * pan)
                val monoHi = 0.5 * (earL + earR)
                var outL = subCenter + (earL * 0.55 + monoHi * 0.45) * gainL * 1.18
                var outR = subCenter + (earR * 0.55 + monoHi * 0.45) * gainR * 1.18

                // Лёгкий воздух пространства
                amb8dL.write(outL * 0.45 + amb8dR.read(tap8dR) * 0.16)
                amb8dR.write(outR * 0.45 + amb8dL.read(tap8dL) * 0.16)
                l = outL * 0.9 + amb8dL.read(tap8dL) * 0.16
                r = outR * 0.9 + amb8dR.read(tap8dR) * 0.16
            }

            "cinema" -> {
                l = cinemaBass.run(0, l)
                r = cinemaBass.run(1, r)
                l = cinemaAir.run(0, l)
                r = cinemaAir.run(1, r)

                val mid = 0.5 * (l + r)
                val side = 0.5 * (l - r) * 1.38
                var wl = mid + side
                var wr = mid - side

                hallL.write(wl * 0.5 + hallR.read(dCin2) * 0.24)
                hallR.write(wr * 0.5 + hallL.read(dCin1) * 0.24)
                val revL = hallL.read(dCin1) * 0.20 + hallR.read(dCin2) * 0.15 + hallL.read(dCin3) * 0.10
                val revR = hallR.read(dCin1) * 0.20 + hallL.read(dCin2) * 0.15 + hallR.read(dCin3) * 0.10
                l = wl * 0.84 + revL
                r = wr * 0.84 + revR
            }
        }

        // 4. Мягкий лимитер от клиппинга
        frame[0] = softLimit(l)
        if (channels >= 2) {
            frame[1] = softLimit(r)
        }
    }

    private fun softLimit(x: Double): Double {
        return if (abs(x) <= 0.88) x else 0.88 * tanh(x / 0.88) + 0.12 * x.coerceIn(-1.0, 1.0)
    }
}
