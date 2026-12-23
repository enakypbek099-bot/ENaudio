package com.enplayer.ui.player

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.LinearGradient
import android.graphics.Paint as NativePaint
import android.graphics.Path as NativePath
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.enplayer.player.BeatMeter
import com.enplayer.player.SpectrumFrame
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/* ===== Ultra-Reactive Avee/Trap 3D-Title Visualizer Engine (из ENplayer.html) ===== */

internal const val VIS_MODE_KEY = "enplayer_vis_mode_v2"
internal const val VIS_AUTOHIDE_KEY = "enplayer_vis_autohide_v1"

internal val VALID_VIS_MODES = setOf(
    "off",
    "onyx",
    "trap_silver",
    "volcano",
    "night_blue",
    "vibely_wave",
)

internal fun readVisMode(context: Context): String {
    val saved = context.getSharedPreferences("enplayer", Context.MODE_PRIVATE)
        .getString(VIS_MODE_KEY, null)
    return if (saved != null && saved in VALID_VIS_MODES) saved else "off"
}

internal fun readVisAutoHide(context: Context): Boolean {
    return context.getSharedPreferences("enplayer", Context.MODE_PRIVATE)
        .getString(VIS_AUTOHIDE_KEY, null) != "0"
}

private class WarpParticle(
    var ang: Float,
    var dist: Float,
    val spd: Float,
    val r: Float,
    val a: Float,
)

private class Shockwave(
    var r: Float,
    var a: Float,
)

private class VisEngineState {
    var t = 0f
    var sub = 0f
    var punch = 0f
    var mid = 0f
    var vocal = 0f
    var air = 0f
    var prevSub = 0f
    var prevPunch = 0f
    var avgEnergy = 0.25f
    var beatCooldown = 0f
    var beat = 0f
    var dropFlash = 0f
    var rot = 0f
    val bars = FloatArray(BeatMeter.BARS)
    val shockwaves = ArrayList<Shockwave>(6)
    private val liveFrame = SpectrumFrame()
    val particles = Array(68) { i ->
        val ang = (i / 68f) * (PI.toFloat() * 2f) + (i % 7) * 0.23f
        WarpParticle(
            ang = ang,
            dist = 0.08f + ((i * 31.7f) % 100f) / 100f * 0.92f,
            spd = 0.045f + ((i * 19.3f) % 100f) / 100f * 0.14f,
            r = 0.7f + ((i * 43.1f) % 100f) / 100f * 2.1f,
            a = 0.25f + ((i * 27.9f) % 100f) / 100f * 0.65f,
        )
    }

    fun step(dt: Float, isPlaying: Boolean) {
        t += if (isPlaying) dt else dt * 0.16f
        beatCooldown = max(0f, beatCooldown - dt)

        val hasReal = isPlaying && BeatMeter.sample(liveFrame)
        val rawSub: Float
        val rawPunch: Float
        val rawMid: Float
        val rawVocal: Float
        val rawAir: Float

        if (hasReal) {
            // Реальный спектр прямо из звукового тракта ExoPlayer (синхронно с динамиком).
            rawSub = liveFrame.sub
            rawPunch = liveFrame.punch
            rawMid = liveFrame.mid
            rawVocal = liveFrame.vocal
            rawAir = liveFrame.air
            for (i in 0 until BeatMeter.BARS) {
                val target = liveFrame.bars[i]
                val k = min(1f, dt * if (target > bars[i]) 52f else 18f)
                bars[i] += (target - bars[i]) * k
            }
        } else {
            // На паузе или в тишине — плавное затухание без фейкового «дёргания».
            val idle = if (isPlaying) 0.02f else 0.04f + 0.02f * abs(sin(t * 1.4f))
            rawSub = idle
            rawPunch = idle * 0.8f
            rawMid = idle * 0.6f
            rawVocal = idle * 0.4f
            rawAir = idle * 0.3f
            val decay = min(1f, dt * 8f)
            for (i in 0 until BeatMeter.BARS) {
                bars[i] += (idle * 0.5f - bars[i]) * decay
            }
        }

        prevSub = sub
        prevPunch = punch
        sub += (rawSub - sub) * min(1f, dt * if (rawSub > sub) 60f else 13f)
        punch += (rawPunch - punch) * min(1f, dt * if (rawPunch > punch) 54f else 14f)
        mid += (rawMid - mid) * min(1f, dt * if (rawMid > mid) 42f else 15f)
        vocal += (rawVocal - vocal) * min(1f, dt * if (rawVocal > vocal) 36f else 15f)
        air += (rawAir - air) * min(1f, dt * if (rawAir > air) 56f else 20f)

        // Адаптивный детектор реального бита (кик / дроп) по скачку sub+punch относительно фона.
        val energy = sub * 0.62f + punch * 0.38f
        val flux = (sub - prevSub) * 0.65f + (punch - prevPunch) * 0.35f
        avgEnergy += (energy - avgEnergy) * min(1f, dt * 1.9f)

        if (hasReal && beatCooldown <= 0f) {
            val isKick = energy > max(0.32f, avgEnergy * 1.24f) && flux > 0.045f
            val isHardHit = sub > 0.72f && (sub - prevSub) > 0.06f
            if (isKick || isHardHit) {
                val strength = ((energy - avgEnergy * 0.75f) * 2.1f).coerceIn(0.45f, 1f)
                beat = min(1f, max(beat, strength))
                if (isHardHit || strength > 0.75f) {
                    dropFlash = min(1f, dropFlash + strength * 0.65f)
                }
                beatCooldown = 0.14f
            }
        }

        beat *= 0.004f.pow(dt)
        dropFlash *= 0.009f.pow(dt)
        rot += dt * (0.20f + punch * 1.40f + air * 0.85f + beat * 2.25f) * if (isPlaying) 1f else 0.15f
    }
}

private fun argb(r: Int, g: Int, b: Int, a: Float): Int {
    val ai = (a.coerceIn(0f, 1f) * 255f).toInt()
    return (ai shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
}

private fun clampR(r: Float, maxR: Float): Float = if (r > maxR) maxR else r

private fun buildClosedPolarSpline(cx: Float, cy: Float, radii: FloatArray, rotOffset: Float): NativePath {
    val n = radii.size
    val px = FloatArray(n)
    val py = FloatArray(n)
    val twoPi = (PI * 2.0).toFloat()
    val halfPi = (PI / 2.0).toFloat()
    for (i in 0 until n) {
        val a = (i.toFloat() / n) * twoPi - halfPi + rotOffset
        px[i] = cx + cos(a) * radii[i]
        py[i] = cy + sin(a) * radii[i]
    }
    return NativePath().apply {
        moveTo((px[n - 1] + px[0]) * 0.5f, (py[n - 1] + py[0]) * 0.5f)
        for (i in 0 until n) {
            val nx = (i + 1) % n
            quadTo(px[i], py[i], (px[i] + px[nx]) * 0.5f, (py[i] + py[nx]) * 0.5f)
        }
        close()
    }
}

private fun drawBackdrop(canvas: android.graphics.Canvas, w: Float, h: Float, centerGlow: Int) {
    val paint = NativePaint(NativePaint.ANTI_ALIAS_FLAG)
    paint.color = 0xFF020203.toInt()
    canvas.drawRect(0f, 0f, w, h, paint)

    val rad = min(w, h) * 0.46f
    if (rad > 1f) {
        paint.shader = RadialGradient(
            w * 0.5f, h * 0.5f, rad,
            centerGlow, 0x00000000, Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
    }
}

private fun drawWarpParticles(
    canvas: android.graphics.Canvas,
    state: VisEngineState,
    cx: Float,
    cy: Float,
    minSide: Float,
    dt: Float,
    rCol: Int,
    gCol: Int,
    bCol: Int,
    warpBoost: Float,
    dpr: Float,
) {
    val paint = NativePaint(NativePaint.ANTI_ALIAS_FLAG)
    val twoPi = (PI * 2.0).toFloat()
    for (i in state.particles.indices) {
        val p = state.particles[i]
        p.dist += p.spd * (0.4f + warpBoost * 3.8f) * dt
        if (p.dist > 1.08f) {
            p.dist = 0.09f + ((i * 13) % 10) * 0.012f
            p.ang = (p.ang + 0.47f + state.rot * 0.1f) % twoPi
        }
        val rad = p.dist * minSide * 0.56f
        val x = cx + cos(p.ang) * rad
        val y = cy + sin(p.ang) * rad
        val tail = (if (warpBoost > 0.35f) warpBoost * 11f * p.dist else 0f) * dpr
        val alpha = p.a * min(1f, p.dist * 2.4f) * (0.5f + state.beat * 0.5f)
        paint.color = argb(rCol, gCol, bCol, alpha)
        if (tail > 1.5f * dpr) {
            paint.style = NativePaint.Style.STROKE
            paint.strokeWidth = max(0.8f, p.r * 0.72f) * dpr
            paint.strokeCap = NativePaint.Cap.ROUND
            canvas.drawLine(x - cos(p.ang) * tail, y - sin(p.ang) * tail, x, y, paint)
        } else {
            paint.style = NativePaint.Style.FILL
            canvas.drawCircle(x, y, p.r * dpr * (0.65f + p.dist * 0.55f), paint)
        }
    }
}

private fun drawAnamorphicFlare(
    canvas: android.graphics.Canvas,
    cx: Float,
    cy: Float,
    w: Float,
    intensity: Float,
    cr: Int, cg: Int, cb: Int,
    sr: Int, sg: Int, sb: Int,
    dpr: Float,
) {
    if (intensity < 0.06f) return
    val paint = NativePaint(NativePaint.ANTI_ALIAS_FLAG)
    val flareW = w * (0.42f + intensity * 0.44f)
    val flareH = (3f + intensity * 18f) * dpr
    paint.shader = LinearGradient(
        cx - flareW * 0.5f, cy, cx + flareW * 0.5f, cy,
        intArrayOf(
            0x00000000,
            argb(sr, sg, sb, intensity * 0.48f),
            argb(cr, cg, cb, min(1f, intensity * 0.92f)),
            argb(sr, sg, sb, intensity * 0.48f),
            0x00000000,
        ),
        floatArrayOf(0f, 0.32f, 0.5f, 0.68f, 1f),
        Shader.TileMode.CLAMP,
    )
    canvas.drawRect(cx - flareW * 0.5f, cy - flareH * 0.5f, cx + flareW * 0.5f, cy + flareH * 0.5f, paint)

    val coreR = (22f + intensity * 54f) * dpr
    paint.shader = RadialGradient(
        cx, cy, coreR,
        intArrayOf(
            argb(cr, cg, cb, intensity * 0.72f),
            argb(sr, sg, sb, intensity * 0.34f),
            0x00000000,
        ),
        floatArrayOf(0f, 0.42f, 1f),
        Shader.TileMode.CLAMP,
    )
    canvas.drawCircle(cx, cy, coreR, paint)
    paint.shader = null
}

private fun drawCenter3DTitleMedallion(
    canvas: android.graphics.Canvas,
    title: String,
    cx: Float,
    cy: Float,
    r: Float,
    rimColor: Int,
    rimGlow: Int,
    beat: Float,
    dpr: Float,
) {
    // Soft outer glow
    val glowPaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
        color = rimGlow
        maskFilter = BlurMaskFilter((14f + beat * 18f) * dpr * 0.55f, BlurMaskFilter.Blur.NORMAL)
    }
    canvas.drawCircle(cx, cy, r, glowPaint)

    // Core dark medallion fill
    val bgPaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            cx, cy - r * 0.28f, r,
            intArrayOf(0xFF12141C.toInt(), 0xFF050508.toInt(), 0xFF010102.toInt()),
            floatArrayOf(0f, 0.66f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawCircle(cx, cy, r, bgPaint)

    // Rim stroke + thin inner ring
    val rimPaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
        style = NativePaint.Style.STROKE
        color = rimColor
        strokeWidth = (1.8f + beat * 0.9f) * dpr
    }
    canvas.drawCircle(cx, cy, r, rimPaint)
    rimPaint.color = argb(255, 255, 255, 0.12f)
    rimPaint.strokeWidth = 0.9f * dpr
    canvas.drawCircle(cx, cy, max(1f, r - 3.5f * dpr), rimPaint)

    // Crisp 3D extruded song title inside the medallion
    val clipPath = NativePath().apply { addCircle(cx, cy, max(1f, r - 5f * dpr), NativePath.Direction.CW) }
    canvas.save()
    canvas.clipPath(clipPath)

    val safeTitle = title.trim().ifEmpty { "ENplayer" }
    val words = safeTitle.split(Regex("\\s+")).filter { it.isNotEmpty() }
    val lines = when {
        safeTitle.length > 9 && words.size > 1 -> {
            val mid = (words.size + 1) / 2
            val two = listOf(words.subList(0, mid).joinToString(" "), words.subList(mid, words.size).joinToString(" "))
            if (two.any { it.length > 15 } && words.size >= 3) {
                val p2 = (words.size + 2) / 2
                listOf(
                    words[0],
                    words.subList(1, p2).joinToString(" "),
                    words.subList(p2, words.size).joinToString(" "),
                ).filter { it.isNotEmpty() }
            } else two
        }
        else -> listOf(safeTitle)
    }

    val maxTextW = r * 1.66f
    var fontSize = r * when (lines.size) {
        1 -> 0.45f
        2 -> 0.30f
        else -> 0.22f
    }
    fontSize = fontSize.coerceIn(10.5f * dpr, 29f * dpr)

    val textPaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = NativePaint.Align.CENTER
        textSize = fontSize
    }
    var widest = 0f
    for (ln in lines) widest = max(widest, textPaint.measureText(ln))
    if (widest > maxTextW && widest > 0f) {
        fontSize = max(9f * dpr, floor(fontSize * (maxTextW / widest)))
        textPaint.textSize = fontSize
    }

    val lineH = fontSize * 1.12f
    val startY = cy - ((lines.size - 1) * lineH) * 0.5f
    val fm = textPaint.fontMetrics
    val baselineOffset = -(fm.ascent + fm.descent) * 0.5f
    val depthScale = 1f + beat * 0.32f

    for (idx in lines.indices) {
        val ln = lines[idx]
        val ty = startY + idx * lineH + baselineOffset
        for (d in 5 downTo 1) {
            val ox = d * 0.72f * dpr * depthScale
            val oy = d * 1.05f * dpr * depthScale
            val shade = 20 + (5 - d) * 19
            textPaint.shader = null
            textPaint.clearShadowLayer()
            textPaint.color = argb(shade, shade + 3, shade + 9, 1f)
            canvas.drawText(ln, cx + ox, ty + oy, textPaint)
        }
        textPaint.setShadowLayer((6f + beat * 12f) * dpr * 0.5f, 0f, 0f, rimGlow)
        textPaint.shader = LinearGradient(
            cx, ty - fontSize * 0.65f, cx, ty + fontSize * 0.25f,
            intArrayOf(0xFFFFFFFF.toInt(), 0xFFE4E8F2.toInt(), 0xFF9CA4B6.toInt()),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawText(ln, cx, ty, textPaint)
    }
    canvas.restore()
}

@Composable
internal fun NowPlayingVisualizerCanvas(
    mode: String,
    title: String,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val state = remember { VisEngineState() }
    var tick by remember { mutableLongStateOf(0L) }
    val dtRef = remember { FloatArray(1) { 0.016f } }

    LaunchedEffect(mode, isPlaying) {
        if (mode == "off") return@LaunchedEffect
        var lastNs = withFrameNanos { it }
        while (true) {
            withFrameNanos { nowNs ->
                val dt = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0.008f, 0.05f)
                lastNs = nowNs
                dtRef[0] = dt
                state.step(dt, isPlaying)
                tick = nowNs
            }
        }
    }

    Canvas(modifier.fillMaxSize()) {
        // Read tick to trigger redraw every frame
        if (tick < 0L) return@Canvas
        val dt = dtRef[0]
        val w = size.width
        val h = size.height
        val dpr = density.coerceAtMost(2f)
        val minSide = min(w, h)
        val safeMaxR = minSide * 0.445f
        val shakeAmp = state.beat * (if (mode == "trap_silver" || mode == "onyx") 4.2f else 2.2f) * dpr
        val cx = w * 0.5f + sin(state.t * 61f) * shakeAmp
        val cy = h * 0.5f + cos(state.t * 53f) * shakeAmp
        val baseR = minSide * (0.172f + state.sub * 0.028f + state.beat * 0.018f)
        val twoPi = (PI * 2.0).toFloat()
        val halfPi = (PI / 2.0).toFloat()

        drawIntoCanvas { composeCanvas ->
            val canvas = composeCanvas.nativeCanvas
            val stroke = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
                style = NativePaint.Style.STROKE
                strokeCap = NativePaint.Cap.ROUND
            }
            val fill = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
                style = NativePaint.Style.FILL
            }

            when (mode) {
                "onyx" -> {
                    drawBackdrop(canvas, w, h, argb(56, 112, 255, 0.10f + state.sub * 0.24f + state.dropFlash * 0.22f))
                    drawWarpParticles(canvas, state, cx, cy, minSide, dt, 120, 210, 255, state.sub * 0.9f + state.beat * 0.7f, dpr)

                    val barCount = 72
                    val envRadii = FloatArray(barCount)
                    val spikeCount = when {
                        state.sub > 0.55f -> 3f
                        state.vocal > 0.45f -> 5f
                        else -> 4f
                    }
                    for (i in 0 until barCount) {
                        val ang = (i.toFloat() / barCount) * twoPi - halfPi
                        val sym = abs(((i.toFloat() / barCount) * 2f) % 2f - 1f)
                        val barVal = state.bars[(sym * 78f).toInt().coerceIn(0, 95)]
                        val spike = (0.5f + 0.5f * cos((ang - state.rot * 0.72f) * spikeCount)).pow(3.4f)
                        val fastRipple = (0.5f + 0.5f * sin(ang * 12f + state.t * 9f)).pow(2f) * state.air * 0.04f
                        val len = (0.008f + barVal * 0.14f + spike * (0.015f + state.sub * 0.175f) + fastRipple) * minSide
                        val rOut = clampR(baseR + 3f * dpr + len, safeMaxR)
                        envRadii[i] = rOut + 2f * dpr

                        stroke.color = if (len > minSide * 0.10f) argb(186, 238, 255, 0.96f) else argb(56, 189, 248, 0.82f)
                        stroke.strokeWidth = (1.6f + if (barVal > 0.55f) 0.9f else 0f) * dpr
                        canvas.drawLine(
                            cx + cos(ang) * (baseR + 2f * dpr),
                            cy + sin(ang) * (baseR + 2f * dpr),
                            cx + cos(ang) * rOut,
                            cy + sin(ang) * rOut,
                            stroke,
                        )
                    }
                    val spline = buildClosedPolarSpline(cx, cy, envRadii, halfPi)
                    stroke.color = argb(255, 34, 68, 0.55f)
                    stroke.strokeWidth = (4.8f + state.beat * 2.2f) * dpr
                    stroke.maskFilter = BlurMaskFilter((10f + state.beat * 14f) * dpr * 0.5f, BlurMaskFilter.Blur.NORMAL)
                    canvas.drawPath(spline, stroke)
                    stroke.maskFilter = null
                    stroke.color = argb(255, 46, 72, 0.96f)
                    stroke.strokeWidth = (2.1f + state.beat * 1.1f) * dpr
                    canvas.drawPath(spline, stroke)

                    drawAnamorphicFlare(canvas, cx, cy, w, max(state.dropFlash, state.sub * 0.65f), 255, 245, 255, 88, 166, 255, dpr)
                    drawCenter3DTitleMedallion(canvas, title, cx, cy, baseR, argb(255, 255, 255, 0.9f), argb(56, 189, 248, 0.68f), state.beat, dpr)
                }

                "trap_silver" -> {
                    drawBackdrop(canvas, w, h, argb(226, 232, 240, 0.05f + state.beat * 0.16f))
                    drawWarpParticles(canvas, state, cx, cy, minSide, dt, 245, 248, 255, state.sub * 1.2f + state.beat, dpr)

                    val n = 84
                    fun drawCrown(mul: Float, alpha: Float, lw: Float, rotDir: Float, bandShift: Int, blur: Float) {
                        val radii = FloatArray(n)
                        for (i in 0 until n) {
                            val t = i.toFloat() / n
                            val sym = abs(t * 2f - 1f)
                            val ang = t * twoPi
                            val bin = state.bars[min(95, ((1f - sym) * 58f).toInt() + bandShift)]
                            val ears = exp(-((sym - 0.78f) / 0.11f).pow(2f)) * (0.02f + state.sub * 0.165f)
                            val sides = exp(-((sym - 0.44f) / 0.13f).pow(2f)) * (0.01f + state.punch * 0.11f)
                            val spikes = max(0f, sin(ang * 8f + state.rot * rotDir)).pow(4f) * state.air * 0.055f
                            radii[i] = clampR(baseR + 3f * dpr + (ears + sides + bin * 0.095f + spikes) * minSide * mul, safeMaxR)
                        }
                        val path = buildClosedPolarSpline(cx, cy, radii, state.rot * 0.08f * rotDir)
                        stroke.maskFilter = BlurMaskFilter(blur * dpr * 0.5f, BlurMaskFilter.Blur.NORMAL)
                        stroke.color = argb(255, 255, 255, alpha * 0.55f)
                        stroke.strokeWidth = (lw + 1.8f) * dpr
                        canvas.drawPath(path, stroke)
                        stroke.maskFilter = null
                        stroke.color = argb(255, 255, 255, alpha)
                        stroke.strokeWidth = lw * dpr
                        canvas.drawPath(path, stroke)
                    }
                    drawCrown(1.16f, 0.38f + state.beat * 0.34f, 2.8f, 1f, 0, 10f + state.beat * 14f)
                    drawCrown(0.96f, 0.72f, 2.0f, -1f, 8, 7f)
                    drawCrown(0.78f, 0.98f, 1.35f, 1f, 18, 3f)

                    drawAnamorphicFlare(canvas, cx, cy, w, state.dropFlash * 0.75f, 255, 255, 255, 200, 215, 240, dpr)
                    drawCenter3DTitleMedallion(canvas, title, cx, cy, baseR, argb(255, 255, 255, 0.94f), argb(255, 255, 255, 0.52f), state.beat, dpr)
                }

                "volcano" -> {
                    drawBackdrop(canvas, w, h, argb(255, 107, 0, 0.12f + state.sub * 0.28f))
                    drawWarpParticles(canvas, state, cx, cy, minSide, dt, 255, 175, 80, state.sub * 1.1f + state.beat * 0.8f, dpr)

                    if (state.beat > 0.55f && state.shockwaves.size < 5) {
                        val last = state.shockwaves.lastOrNull()
                        if (last == null || last.r > baseR + 22f * dpr) {
                            state.shockwaves.add(Shockwave(baseR + 4f * dpr, 0.9f))
                        }
                    }
                    for (i in state.shockwaves.indices.reversed()) {
                        val sw = state.shockwaves[i]
                        sw.r += dt * minSide * (0.38f + state.sub * 0.45f)
                        sw.a -= dt * 1.45f
                        if (sw.a <= 0.02f || sw.r >= safeMaxR) {
                            state.shockwaves.removeAt(i)
                            continue
                        }
                        stroke.color = argb(255, 140, 40, sw.a)
                        stroke.strokeWidth = (2.4f * sw.a + 0.8f) * dpr
                        canvas.drawCircle(cx, cy, sw.r, stroke)
                    }

                    val barCount = 64
                    for (i in 0 until barCount) {
                        val ang = (i.toFloat() / barCount) * twoPi - halfPi + state.rot * 0.14f
                        val sym = abs(((i.toFloat() / barCount) * 2f) % 2f - 1f)
                        val v = state.bars[(sym * 72f).toInt().coerceIn(0, 95)]
                        val len = (0.012f + v * 0.175f + state.sub * 0.05f) * minSide
                        val rOut = clampR(baseR + 5f * dpr + len, safeMaxR)
                        stroke.color = if (v > 0.55f) 0xFFFFF0C4.toInt() else 0xFFFF7B1C.toInt()
                        stroke.strokeWidth = 2.1f * dpr
                        canvas.drawLine(
                            cx + cos(ang) * (baseR + 4f * dpr),
                            cy + sin(ang) * (baseR + 4f * dpr),
                            cx + cos(ang) * rOut,
                            cy + sin(ang) * rOut,
                            stroke,
                        )
                    }

                    drawAnamorphicFlare(canvas, cx, cy, w, state.dropFlash * 0.72f, 255, 244, 210, 255, 115, 0, dpr)
                    drawCenter3DTitleMedallion(canvas, title, cx, cy, baseR, 0xFFFFEDD5.toInt(), argb(255, 115, 0, 0.72f), state.beat, dpr)
                }

                "night_blue" -> {
                    drawBackdrop(canvas, w, h, argb(37, 99, 235, 0.12f + state.sub * 0.24f))
                    drawWarpParticles(canvas, state, cx, cy, minSide, dt, 180, 228, 255, state.sub * 0.9f + state.air * 0.8f, dpr)

                    fun drawBandRing(
                        bandVal: Float,
                        rot: Float,
                        spikes: Float,
                        strokeColor: Int,
                        glowColor: Int,
                        glowBlur: Float,
                        fillAlpha: Float,
                        lw: Float,
                        sc: Float,
                    ) {
                        val n = 72
                        val radii = FloatArray(n)
                        for (i in 0 until n) {
                            val ang = (i.toFloat() / n) * twoPi
                            val sym = abs(((i.toFloat() / n) * 2f) % 2f - 1f)
                            val v = state.bars[(sym * 76f).toInt().coerceIn(0, 95)]
                            val lobe = (0.5f + 0.5f * cos(ang * spikes + rot)).pow(2.5f)
                            radii[i] = clampR(baseR + 4f * dpr + (v * 0.115f + lobe * (0.015f + bandVal * 0.13f)) * minSide * sc, safeMaxR)
                        }
                        val path = buildClosedPolarSpline(cx, cy, radii, 0f)
                        fill.color = argb(37, 99, 235, fillAlpha)
                        canvas.drawPath(path, fill)

                        stroke.maskFilter = BlurMaskFilter(glowBlur * dpr * 0.5f, BlurMaskFilter.Blur.NORMAL)
                        stroke.color = glowColor
                        stroke.strokeWidth = (lw + 2.2f) * dpr
                        canvas.drawPath(path, stroke)

                        stroke.maskFilter = null
                        stroke.color = strokeColor
                        stroke.strokeWidth = lw * dpr
                        canvas.drawPath(path, stroke)
                    }

                    drawBandRing(state.sub, state.rot * 0.65f, 3f, argb(59, 130, 246, 0.9f), argb(37, 99, 235, 0.55f), 14f + state.beat * 12f, 0.14f, 2.8f, 1.15f)
                    drawBandRing(state.mid, -state.rot * 1.15f, 5f, argb(56, 189, 248, 0.95f), argb(56, 189, 248, 0.55f), 10f, 0.18f, 2.0f, 0.92f)
                    drawBandRing(state.air, state.rot * 1.85f, 7f, argb(224, 242, 254, 0.96f), argb(56, 189, 248, 0.45f), 5f, 0.12f, 1.35f, 0.72f)

                    drawAnamorphicFlare(canvas, cx, cy, w, state.dropFlash * 0.68f, 235, 248, 255, 56, 189, 248, dpr)
                    drawCenter3DTitleMedallion(canvas, title, cx, cy, baseR, 0xFFE0F2FE.toInt(), argb(56, 189, 248, 0.72f), state.beat, dpr)
                }

                "vibely_wave" -> {
                    drawBackdrop(canvas, w, h, argb(255, 42, 76, 0.08f + state.sub * 0.18f))
                    drawWarpParticles(canvas, state, cx, cy, minSide, dt, 220, 235, 255, state.punch * 1.1f + state.air * 0.8f, dpr)

                    val padX = w * 0.05f
                    val waveW = w - padX * 2f
                    val pts = 72
                    fun buildWave(signY: Float, xShift: Float): NativePath {
                        val path = NativePath()
                        for (i in 0..pts) {
                            val t = i.toFloat() / pts
                            val x = padX + t * waveW + xShift
                            val dist = abs(t - 0.5f) * 2f
                            val env = sin(t * PI.toFloat()).coerceAtLeast(0f).pow(0.7f)
                            val v = state.bars[min(95, ((1f - dist) * 62f).toInt())]
                            val amp = min(h * 0.28f, (v * 0.22f + state.sub * 0.08f) * env * h)
                            val y = cy + signY * amp
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        return path
                    }
                    val rgbSplit = (1.2f + state.beat * 7.5f) * dpr
                    stroke.color = argb(255, 36, 72, 0.82f)
                    stroke.strokeWidth = 2.0f * dpr
                    canvas.drawPath(buildWave(-1f, rgbSplit), stroke)
                    canvas.drawPath(buildWave(1f, rgbSplit), stroke)
                    stroke.color = argb(56, 189, 248, 0.82f)
                    stroke.strokeWidth = 1.9f * dpr
                    canvas.drawPath(buildWave(-1f, -rgbSplit), stroke)
                    canvas.drawPath(buildWave(1f, -rgbSplit), stroke)

                    val n = 84
                    val wx = FloatArray(n)
                    val wy = FloatArray(n)
                    val wirePath = NativePath()
                    for (i in 0 until n) {
                        val t = i.toFloat() / n
                        val ang = t * twoPi - halfPi
                        val sym = abs(t * 2f - 1f)
                        val v = state.bars[min(95, ((1f - sym) * 64f).toInt())]
                        val ear = exp(-((sym - 0.87f) / 0.065f).pow(2f)) * (0.04f + state.sub * 0.195f)
                        val sideSpk = exp(-((sym - 0.42f) / 0.14f).pow(2f)) * (v * 0.08f + state.vocal * 0.075f)
                        val tooth = (if (i % 2 == 0) 1f else 0.45f) * (0.015f + state.air * 0.05f)
                        val rr = clampR(baseR + 3f * dpr + (ear + sideSpk + tooth + v * 0.05f) * minSide, safeMaxR)
                        wx[i] = cx + cos(ang) * rr
                        wy[i] = cy + sin(ang) * rr
                        if (i == 0) wirePath.moveTo(wx[i], wy[i]) else wirePath.lineTo(wx[i], wy[i])
                    }
                    wirePath.close()
                    stroke.color = argb(255, 255, 255, 0.96f)
                    stroke.strokeWidth = 1.55f * dpr
                    canvas.drawPath(wirePath, stroke)

                    stroke.color = argb(255, 255, 255, 0.42f)
                    stroke.strokeWidth = 1.0f * dpr
                    for (i in 0 until n step 2) {
                        val ang = (i.toFloat() / n) * twoPi - halfPi
                        canvas.drawLine(
                            cx + cos(ang) * (baseR + 1.5f * dpr),
                            cy + sin(ang) * (baseR + 1.5f * dpr),
                            wx[i],
                            wy[i],
                            stroke,
                        )
                    }

                    drawAnamorphicFlare(canvas, cx, cy, w, state.dropFlash * 0.55f, 255, 255, 255, 56, 189, 248, dpr)
                    drawCenter3DTitleMedallion(canvas, title, cx, cy, baseR * 0.96f, argb(255, 255, 255, 0.95f), argb(56, 189, 248, 0.62f), state.beat, dpr)
                }
            }
        }
    }
}
