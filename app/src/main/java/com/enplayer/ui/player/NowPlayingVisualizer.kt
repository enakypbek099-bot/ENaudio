package com.enplayer.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.os.Build
import android.os.PowerManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.opengl.GLUtils
import android.view.TextureView
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.enplayer.player.BeatMeter
import com.enplayer.player.PlaybackEngine
import com.enplayer.player.SpectrumFrame
import kotlinx.coroutines.delay
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/* ENplayer Visual Engine v6 — OpenGL ES 3.0 + HDR bloom (порт из ENplayer.html). */

internal const val VIS_MODE_KEY = "enplayer_vis_mode_v2"
internal const val VIS_AUTOHIDE_KEY = "enplayer_vis_autohide_v1"

internal val VALID_VIS_MODES = setOf("off", "shadow", "neon_tunnel", "ocean", "western", "rainbow", "aurora")

/** Старые id визуалов -> новые (как VIS_MIGRATE в HTML). */
internal val VIS_MIGRATE = mapOf(
    "onyx" to "shadow", "trap_silver" to "shadow", "volcano" to "western", "night_blue" to "ocean",
    "vibely_wave" to "rainbow", "aura" to "aurora", "trap" to "shadow", "monstercat" to "rainbow",
    "phonk" to "ocean", "galaxy" to "aurora", "hyperspace" to "neon_tunnel", "pulse_line" to "rainbow",
)

internal fun readVisMode(context: Context): String {
    val saved = context.getSharedPreferences("enplayer", Context.MODE_PRIVATE).getString(VIS_MODE_KEY, null) ?: return "off"
    val m = VIS_MIGRATE[saved] ?: saved
    return if (m in VALID_VIS_MODES) m else "off"
}

internal fun readVisAutoHide(context: Context): Boolean {
    return context.getSharedPreferences("enplayer", Context.MODE_PRIVATE)
        .getString(VIS_AUTOHIDE_KEY, null) != "0"
}

/* ---------------- Composable ---------------- */

@Composable
internal fun NowPlayingVisualizerCanvas(
    mode: String,
    title: String,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    if (mode == "off" || mode !in VALID_VIS_MODES) {
        Box(modifier)
        return
    }
    val context = LocalContext.current
    val engine = remember { VisGlEngine(context.applicationContext) }
    SideEffect {
        engine.mode = mode
        engine.title = title
        engine.playing = isPlaying
    }
    LaunchedEffect(engine) {
        while (true) {
            engine.positionMs = runCatching { PlaybackEngine.player(context).currentPosition }.getOrDefault(0L)
            delay(250)
        }
    }
    DisposableEffect(engine) {
        onDispose { engine.stop() }
    }
    AndroidView(
        factory = { ctx -> TextureView(ctx).apply { surfaceTextureListener = engine } },
        modifier = modifier,
    )
}

/* ---------------- Анализ звука (из npxAnalyze) ---------------- */

private const val NPX_N = 128

private class VisAudio {
    val spec = FloatArray(NPX_N)
    val specS = FloatArray(NPX_N)
    val bytes: ByteBuffer = ByteBuffer.allocateDirect(NPX_N * 2).order(ByteOrder.nativeOrder())
    private val target = FloatArray(NPX_N)
    private val tmp = FloatArray(NPX_N)
    private val frame = SpectrumFrame()
    private val prevBars = FloatArray(BeatMeter.BARS)
    private var hasPrev = false

    var kick = 0f; var snare = 0f; var hat = 0f; var kickStr = 0f
    var kickCount = 0; var snareCount = 0; var hatCount = 0
    var sub = 0f; var bass = 0f; var inst = 0f; var vocal = 0f; var pres = 0f; var air = 0f
    var loud = 0f; var shortL = 0f; var longL = 0.3f; var hype = 0f

    private var gPk = 0.3f
    private val bandPk = FloatArray(6) { 0.3f }
    private val raw = FloatArray(6)
    private val bv = FloatArray(6)

    private class Onset { val h = FloatArray(48); var n = 0; var pos = 0; var last = -9f }
    private val oKick = Onset(); private val oSnare = Onset(); private val oHat = Onset()

    private fun bar(hz: Float): Int =
        (BeatMeter.BARS * ln(hz / 28f) / ln(14000f / 28f)).toInt().coerceIn(0, BeatMeter.BARS - 1)

    private val bSubHi = bar(90f); private val bBassHi = bar(160f)
    private val bInstLo = bar(150f); private val bInstHi = bar(450f)
    private val bPresLo = bar(2200f); private val bPresHi = bar(6000f)
    private val bAirLo = bar(7500f)

    private fun onset(o: Onset, flux: Float, t: Float, cool: Float, k: Float, minAbs: Float): Float {
        var m = 0f
        for (i in 0 until o.n) m += o.h[i]
        m /= max(1, o.n)
        var s = 0f
        for (i in 0 until o.n) { val d = o.h[i] - m; s += d * d }
        val sd = sqrt(s / max(1, o.n))
        o.h[o.pos] = flux; o.pos = (o.pos + 1) % o.h.size; if (o.n < o.h.size) o.n++
        if (o.n < 12) return 0f
        val thr = m + k * sd + minAbs
        if (flux > thr && t - o.last > cool) {
            o.last = t
            return min(1f, 0.45f + (flux - thr) / (sd * 3f + minAbs + 1e-6f))
        }
        return 0f
    }

    private fun avg(b: FloatArray, a: Int, z: Int): Float { var s = 0f; for (i in a..z) s += b[i]; return s / (z - a + 1) }
    private fun flux(b: FloatArray, a: Int, z: Int): Float {
        var s = 0f
        for (i in a..z) { val d = b[i] - prevBars[i]; if (d > 0f) s += d }
        return s / (z - a + 1)
    }

    fun update(dt: Float, t: Float, playing: Boolean) {
        kick *= exp(-dt * 6.5f); snare *= exp(-dt * 8f); hat *= exp(-dt * 15f)
        target.fill(0f)
        var bl = 0f
        bv.fill(0f)
        if (playing && BeatMeter.sample(frame)) {
            val b = frame.bars
            var mx = 0f
            for (v in b) if (v > mx) mx = v
            if (mx > 0.02f) {
                raw[0] = frame.sub; raw[1] = frame.punch; raw[2] = frame.mid
                raw[3] = frame.vocal; raw[4] = avg(b, bPresLo, bPresHi); raw[5] = frame.air
                var e = 0f
                for (v in raw) e += v
                e /= 6f
                gPk = max(max(gPk - dt * 0.05f, e), 0.2f)
                val ld = ((e - (gPk - 0.55f)) / 0.55f).coerceIn(0f, 1f)
                bl = ld
                for (k in 0 until 6) {
                    val pk = max(bandPk[k] - dt * 0.06f, raw[k]).also { bandPk[k] = max(it, 0.15f) }
                    var n = ((raw[k] - (max(pk, 0.15f) - 0.55f)) / 0.55f).coerceIn(0f, 1f)
                    n = n.pow(1.35f) * (0.35f + 0.65f * ld)
                    bv[k] = n
                }
                if (hasPrev) {
                    val kO = onset(oKick, flux(b, 0, bSubHi) * 0.6f + flux(b, 0, bBassHi), t, 0.2f, 1.4f, 0.02f)
                    if (kO > 0f && (bv[1] > 0.2f || bv[0] > 0.2f)) { kick = max(kick, kO); kickStr = kO; kickCount++ }
                    val sO = onset(oSnare, flux(b, bPresLo, bPresHi) + flux(b, bInstLo, bInstHi) * 0.3f, t, 0.12f, 1.6f, 0.012f)
                    if (sO > 0f) { snare = max(snare, sO); snareCount++ }
                    val hO = onset(oHat, flux(b, bAirLo, BeatMeter.BARS - 1), t, 0.06f, 1.5f, 0.01f)
                    if (hO > 0f) { hat = max(hat, hO); hatCount++ }
                }
                // спектр для кольца: 96 полос -> 128
                for (i in 0 until NPX_N) {
                    val x = i * (BeatMeter.BARS - 1f) / (NPX_N - 1f)
                    val i0 = floor(x).toInt(); val i1 = min(BeatMeter.BARS - 1, i0 + 1); val fr = x - i0
                    val v = b[i0] * (1f - fr) + b[i1] * fr
                    val n = ((v - 0.08f) / 0.86f).coerceIn(0f, 1f)
                    target[i] = n * n * (3f - 2f * n) * (0.4f + 0.6f * ld)
                }
            }
            b.copyInto(prevBars); hasPrev = true
        } else {
            hasPrev = false
        }
        fun fol(cur: Float, v: Float, up: Float, dn: Float) = cur + (v - cur) * (1f - exp(-dt * (if (v > cur) up else dn)))
        sub = fol(sub, bv[0], 30f, 7f); bass = fol(bass, bv[1], 30f, 7f)
        inst = fol(inst, bv[2], 18f, 5f); vocal = fol(vocal, bv[3], 12f, 4f)
        pres = fol(pres, bv[4], 30f, 9f); air = fol(air, bv[5], 35f, 10f)
        loud = fol(loud, bl, 14f, 3f)
        shortL = fol(shortL, bl, 3f, 3f); longL = fol(longL, bl, 0.12f, 0.12f)
        hype = ((shortL - longL) * 2.2f + shortL * 1.1f - 0.35f).coerceIn(0f, 1f)
        for (i in 0 until NPX_N) {
            val v = target[i]
            spec[i] = if (v > spec[i]) spec[i] + (v - spec[i]) * 0.75f else max(v, spec[i] - dt * 2.4f)
        }
        spec.copyInto(specS)
        repeat(3) {
            for (i in 0 until NPX_N) {
                var s = 0f; var w = 0f
                for (k in -3..3) { val j = (i + k).coerceIn(0, NPX_N - 1); val ww = 4f - abs(k); s += specS[j] * ww; w += ww }
                tmp[i] = s / w
            }
            tmp.copyInto(specS)
        }
        bytes.clear()
        for (i in 0 until NPX_N) bytes.put((min(1f, specS[i] * 1.1f) * 255f).roundToInt().toByte())
        for (i in 0 until NPX_N) bytes.put((spec[i].coerceIn(0f, 1f) * 255f).roundToInt().toByte())
        bytes.flip()
    }
}

/* ---------------- Стили режимов (NP6_STYLE) ---------------- */

private class VisStyle(
    val id: Int, val upper: Boolean,
    val faceA: FloatArray, val faceB: FloatArray, val side: FloatArray, val glow: FloatArray, val disc: FloatArray,
    val bloom: Float, val th: Float,
)

private fun f3(a: Float, b: Float, c: Float) = floatArrayOf(a, b, c)

private val VIS_STYLES = mapOf(
    "shadow" to VisStyle(0, true, f3(1f, 1f, 1f), f3(0.72f, 0.72f, 0.76f), f3(0.16f, 0.16f, 0.18f), f3(0.9f, 0.9f, 1f), f3(0.02f, 0.02f, 0.025f), 0.8f, 0.95f),
    "neon_tunnel" to VisStyle(1, true, f3(1f, 1f, 1f), f3(0.6f, 1f, 0.85f), f3(0.05f, 0.35f, 0.3f), f3(0.2f, 1f, 0.8f), f3(0.27f, 0.05f, 0.22f), 1.0f, 0.95f),
    "ocean" to VisStyle(2, true, f3(0.85f, 0.93f, 1f), f3(0.45f, 0.65f, 1f), f3(0.05f, 0.12f, 0.35f), f3(0.4f, 0.65f, 1f), f3(0.01f, 0.02f, 0.06f), 0.7f, 0.95f),
    "western" to VisStyle(3, true, f3(1f, 0.97f, 0.9f), f3(1f, 0.78f, 0.3f), f3(0.55f, 0.06f, 0.05f), f3(1f, 0.55f, 0.25f), f3(0.015f, 0.012f, 0.012f), 0.9f, 0.95f),
    "rainbow" to VisStyle(4, false, f3(0.88f, 0.9f, 1f), f3(0.75f, 0.78f, 0.9f), f3(0.18f, 0.18f, 0.24f), f3(0.6f, 0.6f, 0.8f), f3(0f, 0f, 0f), 1.1f, 0.9f),
    "aurora" to VisStyle(5, false, f3(1f, 0.45f, 0.85f), f3(0.35f, 0.55f, 1f), f3(0.2f, 0.08f, 0.4f), f3(0.8f, 0.4f, 1f), f3(0.01f, 0.005f, 0.02f), 0.9f, 0.95f),
)

/* ---------------- GL-движок на TextureView ---------------- */

private class VisBlob(var x: Float, var y: Float, val vx: Float, val vy: Float, var s: Float, var age: Float, val life: Float)

private class VisTarget(val tex: Int, val fb: Int, val w: Int, val h: Int)

private class VisGlEngine(private val appContext: Context) : TextureView.SurfaceTextureListener {
    @Volatile var mode: String = "shadow"
    @Volatile var title: String = "ENplayer"
    @Volatile var playing: Boolean = false
    @Volatile var positionMs: Long = 0L
    @Volatile private var viewW = 0
    @Volatile private var viewH = 0

    private var thread: Thread? = null
    @Volatile private var running = false

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
        viewW = width; viewH = height
        running = true
        thread = Thread({ loop(st) }, "ENplayerVis").also { it.start() }
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
        viewW = width; viewH = height
    }

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        stop()
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}

    fun stop() {
        running = false
        val t = thread ?: return
        thread = null
        if (Thread.currentThread() !== t) runCatching { t.join(1500) }
    }

    // ---- EGL ----
    private var dpy: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var ctx: EGLContext = EGL14.EGL_NO_CONTEXT
    private var surf: EGLSurface = EGL14.EGL_NO_SURFACE

    private fun eglInit(st: SurfaceTexture): Boolean {
        dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (dpy == EGL14.EGL_NO_DISPLAY) return false
        val ver = IntArray(2)
        if (!EGL14.eglInitialize(dpy, ver, 0, ver, 1)) return false
        val attrs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, 0x40 /* EGL_OPENGL_ES3_BIT_KHR */,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_NONE,
        )
        val cfgs = arrayOfNulls<EGLConfig>(1)
        val num = IntArray(1)
        if (!EGL14.eglChooseConfig(dpy, attrs, 0, cfgs, 0, 1, num, 0) || num[0] == 0) return false
        val cfg = cfgs[0] ?: return false
        ctx = EGL14.eglCreateContext(dpy, cfg, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        if (ctx == EGL14.EGL_NO_CONTEXT) return false
        surf = EGL14.eglCreateWindowSurface(dpy, cfg, st, intArrayOf(EGL14.EGL_NONE), 0)
        if (surf == EGL14.EGL_NO_SURFACE) return false
        if (!EGL14.eglMakeCurrent(dpy, surf, surf, ctx)) return false
        EGL14.eglSwapInterval(dpy, 1)
        return true
    }

    private fun eglRelease() {
        if (dpy != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (surf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, surf)
            if (ctx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, ctx)
            EGL14.eglReleaseThread()
            EGL14.eglTerminate(dpy)
        }
        dpy = EGL14.EGL_NO_DISPLAY; ctx = EGL14.EGL_NO_CONTEXT; surf = EGL14.EGL_NO_SURFACE
    }

    // ---- GL ----
    private class Prog(val id: Int) {
        private val u = HashMap<String, Int>()
        fun u(n: String): Int = u.getOrPut(n) { GLES30.glGetUniformLocation(id, n) }
    }

    private lateinit var pScene: Prog
    private lateinit var pDown: Prog
    private lateinit var pUp: Prog
    private lateinit var pComp: Prog
    private var vao = 0
    private var specTex = 0
    private var titleTex = 0
    private var timerTex = 0
    private var hf = false
    private val fbs = ArrayList<VisTarget>()
    private var fw = 0
    private var fh = 0
    private var titleKey = ""
    private var timerKey = ""

    private val audio = VisAudio()
    private var rot = 0f; private var rotT = 0f; private var spin = 0f; private var spin2 = 0f
    private var travel = 0f; private var drop = 0f; private var flip = 0f; private var flipT = 0f
    private var lastKC = 0
    private val blobs = ArrayList<VisBlob>()
    private var lastBlob = -9f
    private val rips = ArrayList<Float>()
    private var lastRip = -9f
    private val blobArr = FloatArray(24)
    private val ripArr = FloatArray(4)

    private fun compile(vs: String, fs: String): Prog {
        fun mk(type: Int, src: String): Int {
            val sh = GLES30.glCreateShader(type)
            GLES30.glShaderSource(sh, src)
            GLES30.glCompileShader(sh)
            val ok = IntArray(1)
            GLES30.glGetShaderiv(sh, GLES30.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) throw RuntimeException(GLES30.glGetShaderInfoLog(sh))
            return sh
        }
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, mk(GLES30.GL_VERTEX_SHADER, vs))
        GLES30.glAttachShader(p, mk(GLES30.GL_FRAGMENT_SHADER, fs))
        GLES30.glBindAttribLocation(p, 0, "aP")
        GLES30.glLinkProgram(p)
        val ok = IntArray(1)
        GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) throw RuntimeException(GLES30.glGetProgramInfoLog(p))
        return Prog(p)
    }

    private fun newTex(): Int {
        val t = IntArray(1)
        GLES30.glGenTextures(1, t, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        return t[0]
    }

    private fun glInit() {
        val ext = GLES30.glGetString(GLES30.GL_EXTENSIONS) ?: ""
        hf = ext.contains("GL_EXT_color_buffer_float") || ext.contains("GL_EXT_color_buffer_half_float")
        pScene = compile(NP6_VS, NP6_SCENE)
        pDown = compile(NP6_VS, NP6_DOWN)
        pUp = compile(NP6_VS, NP6_UP)
        pComp = compile(NP6_VS, NP6_COMP)
        val a = IntArray(1)
        GLES30.glGenVertexArrays(1, a, 0); vao = a[0]
        GLES30.glBindVertexArray(vao)
        GLES30.glGenBuffers(1, a, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, a[0])
        val vb = ByteBuffer.allocateDirect(6 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vb.put(floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f)).position(0)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 6 * 4, vb, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
        specTex = newTex()
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R8, NPX_N, 2, 0, GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, audio.bytes)
        titleTex = newTex()
        timerTex = newTex()
    }

    private fun target(w: Int, h: Int): VisTarget {
        val t = newTex()
        if (hf) GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16F, w, h, 0, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT, null)
        else GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        val f = IntArray(1)
        GLES30.glGenFramebuffers(1, f, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, f[0])
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, t, 0)
        if (GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) != GLES30.GL_FRAMEBUFFER_COMPLETE && hf) {
            hf = false
            GLES30.glDeleteFramebuffers(1, f, 0)
            GLES30.glDeleteTextures(1, intArrayOf(t), 0)
            return target(w, h)
        }
        return VisTarget(t, f[0], w, h)
    }

    private fun resize(w: Int, h: Int) {
        if (fw == w && fh == h) return
        for (f in fbs) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(f.fb), 0)
            GLES30.glDeleteTextures(1, intArrayOf(f.tex), 0)
        }
        fbs.clear()
        fw = w; fh = h
        fbs.add(target(w, h))
        var bw = w; var bh = h
        repeat(6) { bw = max(2, bw shr 1); bh = max(2, bh shr 1); fbs.add(target(bw, bh)) }
    }

    // ---- Текстуры названия и таймера ----
    private val titleFont: Typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
    private val timerFont: Typeface = Typeface.create("sans-serif", Typeface.BOLD)

    private fun layoutTitle(p: Paint, text: String, maxW: Float, size: Float): Pair<List<String>, Float> {
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        fun widthAt(lines: List<String>): Float {
            p.textSize = size
            var m = 0f
            for (l in lines) m = max(m, p.measureText(l))
            return max(1f, m)
        }
        var best: List<String> = listOf(text)
        var bestSize = 0f
        var bestScore = -1f
        fun tryLines(lines: List<String>) {
            val wdt = widthAt(lines)
            val k = when (lines.size) { 1 -> 1f; 2 -> 0.82f; else -> 0.66f }
            val s = min(size * k, size * maxW / wdt)
            val score = s * 0.94f.pow(lines.size - 1)
            if (score > bestScore) { bestScore = score; best = lines; bestSize = s }
        }
        tryLines(listOf(text))
        if (words.size >= 2) for (c in 1 until words.size) {
            tryLines(listOf(words.subList(0, c).joinToString(" "), words.subList(c, words.size).joinToString(" ")))
        }
        if (words.size >= 3) for (a in 1 until words.size - 1) for (b in a + 1 until words.size) {
            tryLines(listOf(
                words.subList(0, a).joinToString(" "),
                words.subList(a, b).joinToString(" "),
                words.subList(b, words.size).joinToString(" "),
            ))
        }
        return best to max(9f, bestSize)
    }

    private fun updateTitle(st: VisStyle) {
        var text = title.ifBlank { "ENplayer" }
        if (st.upper) text = text.uppercase()
        val key = text + "|" + st.upper
        if (key == titleKey) return
        titleKey = key
        val w = 1024; val h = 640
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(android.graphics.Color.BLACK)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = titleFont; textAlign = Paint.Align.CENTER }
        val (lines, size) = layoutTitle(p, text, w * 0.9f, h * 0.4f)
        val lh = size * 1.04f
        val y0 = h / 2f - ((lines.size - 1) * lh) / 2f
        p.textSize = size
        val fm = p.fontMetrics
        val mid = -(fm.ascent + fm.descent) / 2f
        p.xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
        // B: размытая заливка (свечение)
        p.style = Paint.Style.FILL
        p.color = android.graphics.Color.rgb(0, 0, 255)
        p.maskFilter = BlurMaskFilter(max(1f, size * 0.18f), BlurMaskFilter.Blur.NORMAL)
        lines.forEachIndexed { i, l -> c.drawText(l, w / 2f, y0 + i * lh + mid, p) }
        p.maskFilter = null
        // G: обводка (грани)
        p.style = Paint.Style.STROKE
        p.strokeWidth = max(4f, size * 0.09f)
        p.strokeJoin = Paint.Join.ROUND
        p.color = android.graphics.Color.rgb(0, 255, 0)
        lines.forEachIndexed { i, l -> c.drawText(l, w / 2f, y0 + i * lh + mid, p) }
        // R: заливка (лицо)
        p.style = Paint.Style.FILL
        p.color = android.graphics.Color.rgb(255, 0, 0)
        lines.forEachIndexed { i, l -> c.drawText(l, w / 2f, y0 + i * lh + mid, p) }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, titleTex)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        bmp.recycle()
    }

    private fun updateTimer() {
        val sec = max(0L, positionMs) / 1000L
        val s = "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"
        if (s == timerKey) return
        timerKey = s
        val w = 512; val h = 128
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(android.graphics.Color.BLACK)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = timerFont; textAlign = Paint.Align.CENTER; textSize = h * 0.7f
            xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
        }
        val fm = p.fontMetrics
        val y = h / 2f - (fm.ascent + fm.descent) / 2f
        p.color = android.graphics.Color.rgb(0, 0, 255)
        p.maskFilter = BlurMaskFilter(10f, BlurMaskFilter.Blur.NORMAL)
        c.drawText(s, w / 2f, y, p)
        p.maskFilter = null
        p.color = android.graphics.Color.rgb(255, 0, 0)
        c.drawText(s, w / 2f, y, p)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, timerTex)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        bmp.recycle()
    }

    // ---- Логика (np6Step) ----
    private fun step(dt: Float, t: Float, m: String) {
        val a = audio
        val kc = a.kickCount
        val newKick = kc != lastKC
        lastKC = kc
        if (newKick && kc % 8 == 0) rotT = (if (Random.nextFloat() < 0.5f) -1f else 1f) * (0.25f + Random.nextFloat() * 0.35f)
        if (newKick && kc % 16 == 0) rotT = 0f
        rot += (rotT + sin(t * 0.35f) * 0.06f - rot) * (1f - exp(-dt * 5f))
        spin += dt * (0.25f + a.bass * 1.2f + a.kick * 2.2f)
        spin2 -= dt * (0.2f + a.inst * 0.9f + a.snare * 1.6f)
        travel += dt * (0.5f + a.bass * 2.6f + a.kick * 4f + a.hype * 1.5f)
        drop += ((if (a.hype > 0.55f) 1f else 0f) - drop) * (1f - exp(-dt * 1.4f))
        if (newKick && kc % 16 == 0 && m == "aurora") flipT += (PI * 2).toFloat()
        flip += (flipT - flip) * (1f - exp(-dt * 4f))
        if (m == "shadow" && newKick && a.kickStr > 0.5f && t - lastBlob > 0.3f) {
            lastBlob = t
            val ang = Random.nextFloat() * (PI * 2).toFloat()
            if (blobs.size >= 6) blobs.removeAt(0)
            blobs.add(VisBlob(
                cos(ang) * 0.25f, sin(ang) * 0.25f,
                cos(ang) * (0.28f + Random.nextFloat() * 0.25f), sin(ang) * (0.28f + Random.nextFloat() * 0.25f),
                0.06f, 0f, 1.5f + Random.nextFloat() * 0.8f,
            ))
        }
        if (m == "ocean" && newKick && t - lastRip > 0.22f) {
            lastRip = t
            rips.add(0, 0f)
            if (rips.size > 4) rips.removeAt(rips.size - 1)
        }
        for (i in rips.indices) rips[i] = rips[i] + dt * (0.9f + a.bass * 0.6f)
        rips.removeAll { it >= 1.4f }
        for (b in blobs) { b.age += dt; b.x += b.vx * dt; b.y += b.vy * dt; b.s += dt * 0.12f }
        blobs.removeAll { it.age >= it.life }
    }

    // ---- Рендер (np6Render) ----
    private fun render(t: Float, m: String, outW: Int, outH: Int) {
        val st = VIS_STYLES[m] ?: VIS_STYLES.getValue("shadow")
        val a = audio
        updateTitle(st)
        if (st.id == 2) updateTimer()
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, specTex)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, NPX_N, 2, GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, a.bytes)
        GLES30.glBindVertexArray(vao)
        GLES30.glDisable(GLES30.GL_BLEND)
        val s0 = fbs[0]
        // --- scene
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, s0.fb)
        GLES30.glViewport(0, 0, s0.w, s0.h)
        val p = pScene
        GLES30.glUseProgram(p.id)
        GLES30.glUniform2f(p.u("uRes"), s0.w.toFloat(), s0.h.toFloat())
        GLES30.glUniform1f(p.u("uT"), t)
        GLES30.glUniform1i(p.u("uMode"), st.id)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, specTex); GLES30.glUniform1i(p.u("uSpec"), 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, titleTex); GLES30.glUniform1i(p.u("uTitle"), 1)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE2); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, timerTex); GLES30.glUniform1i(p.u("uTimer"), 2)
        fun f1(n: String, v: Float) = GLES30.glUniform1f(p.u(n), v)
        f1("uKick", a.kick); f1("uSnare", a.snare); f1("uHat", a.hat); f1("uSub", a.sub); f1("uBass", a.bass)
        f1("uInst", a.inst); f1("uVocal", a.vocal); f1("uPres", a.pres); f1("uAir", a.air); f1("uLoud", a.loud)
        f1("uHype", a.hype); f1("uDrop", drop); f1("uRot", rot); f1("uSpin", spin); f1("uSpin2", spin2); f1("uTravel", travel)
        val portrait = s0.h > s0.w
        val r = (if (portrait) 0.19f else 0.2f) * (1f + a.kick * (if (st.id == 1) 0.14f else 0.06f) + a.bass * 0.03f)
        f1("uR", r)
        f1("uTitleScale", 1f + a.kick * 0.05f + a.vocal * 0.03f)
        f1("uTimerAsp", 4f)
        val yaw = sin(t * 0.5f) * 0.42f + a.kick * 0.12f * sin(a.kickCount * 1.7f) + flip
        val pitch = -0.16f + cos(t * 0.37f) * 0.12f - a.snare * 0.06f
        GLES30.glUniform3f(p.u("uTRot"), yaw, pitch, 0f)
        val sh = a.kick * (if (st.id == 0) 0.006f else 0.004f)
        GLES30.glUniform2f(p.u("uShake"), (Random.nextFloat() - 0.5f) * sh, (Random.nextFloat() - 0.5f) * sh)
        blobArr.fill(0f)
        blobs.forEachIndexed { i, b ->
            if (i < 6) {
                blobArr[i * 4] = b.x; blobArr[i * 4 + 1] = b.y; blobArr[i * 4 + 2] = b.s
                blobArr[i * 4 + 3] = 0.85f * (1f - b.age / b.life).coerceAtLeast(0f).pow(1.3f) * min(1f, b.age * 6f)
            }
        }
        GLES30.glUniform4fv(p.u("uBlob"), 6, blobArr, 0)
        ripArr.fill(-1f)
        rips.forEachIndexed { i, v -> if (i < 4) ripArr[i] = v }
        GLES30.glUniform1fv(p.u("uRip"), 4, ripArr, 0)
        fun v3(n: String, c: FloatArray) = GLES30.glUniform3f(p.u(n), c[0], c[1], c[2])
        v3("uFaceA", st.faceA); v3("uFaceB", st.faceB); v3("uSide", st.side); v3("uGlowC", st.glow); v3("uDiscC", st.disc)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        // --- bloom down
        GLES30.glUseProgram(pDown.id)
        for (i in 1 until fbs.size) {
            val src = fbs[i - 1]; val dst = fbs[i]
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, dst.fb)
            GLES30.glViewport(0, 0, dst.w, dst.h)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, src.tex)
            GLES30.glUniform1i(pDown.u("uSrc"), 0)
            GLES30.glUniform2f(pDown.u("uTx"), 1f / src.w, 1f / src.h)
            GLES30.glUniform1f(pDown.u("uTh"), if (i == 1) st.th else 0f)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        }
        // --- bloom up (аддитивно)
        GLES30.glUseProgram(pUp.id)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
        for (i in fbs.size - 1 downTo 2) {
            val src = fbs[i]; val dst = fbs[i - 1]
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, dst.fb)
            GLES30.glViewport(0, 0, dst.w, dst.h)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, src.tex)
            GLES30.glUniform1i(pUp.u("uSrc"), 0)
            GLES30.glUniform2f(pUp.u("uTx"), 1f / src.w, 1f / src.h)
            GLES30.glUniform1f(pUp.u("uW"), 0.75f)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        }
        GLES30.glDisable(GLES30.GL_BLEND)
        // --- composite
        val c = pComp
        GLES30.glUseProgram(c.id)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, outW, outH)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, s0.tex); GLES30.glUniform1i(c.u("uScene"), 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fbs[1].tex); GLES30.glUniform1i(c.u("uBloom"), 1)
        GLES30.glUniform1f(c.u("uBl"), st.bloom * 0.28f * (0.8f + 0.6f * a.kick + 0.3f * a.hype))
        GLES30.glUniform1f(c.u("uCA"), 0.004f + a.kick * 0.014f + a.snare * 0.006f)
        GLES30.glUniform1f(c.u("uT"), t % 100f)
        GLES30.glUniform1f(c.u("uExp"), 1f + a.kick * 0.12f)
        GLES30.glUniform1f(c.u("uVig"), 0.55f)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
    }

    private fun loop(st: SurfaceTexture) {
        var ok = false
        try {
            ok = eglInit(st)
            if (ok) glInit()
        } catch (e: Throwable) {
            ok = false
        }
        // Энергосбережение: лимит кадров (экраны 90/120 Гц не гонят GPU выше 60 fps),
        // бюджет пикселей и снижение нагрузки при нагреве телефона.
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        var thermal = 0
        var thermalT = 99f
        var scale = 1f
        var ft = 16.7f
        var adaptT = 0f
        var frameStart = System.nanoTime()
        val qw = IntArray(1); val qh = IntArray(1)
        var time = 0f
        var last = System.nanoTime()
        while (running) {
            val vw = viewW; val vh = viewH
            if (!ok) {
                runCatching {
                    if (surf != EGL14.EGL_NO_SURFACE) {
                        GLES30.glClearColor(0f, 0f, 0f, 1f)
                        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                        EGL14.eglSwapBuffers(dpy, surf)
                    }
                }
                try { Thread.sleep(100) } catch (_: InterruptedException) { break }
                continue
            }
            if (vw < 2 || vh < 2) {
                try { Thread.sleep(16) } catch (_: InterruptedException) { break }
                continue
            }
            if (thermalT > 2f) {
                thermalT = 0f
                thermal = if (Build.VERSION.SDK_INT >= 29 && pm != null) runCatching { pm.currentThermalStatus }.getOrDefault(0) else 0
            }
            val fps = when {
                !playing -> 24
                thermal >= 2 -> 30
                thermal >= 1 -> 45
                else -> 60
            }
            val budget = when {
                thermal >= 2 -> 160_000f
                thermal >= 1 -> 230_000f
                else -> 300_000f
            }
            val frameNs = 1_000_000_000L / fps
            val waitNs = frameNs - (System.nanoTime() - frameStart)
            if (waitNs > 1_000_000L) {
                try { Thread.sleep(waitNs / 1_000_000L) } catch (_: InterruptedException) { break }
            }
            frameStart = System.nanoTime()
            val now = System.nanoTime()
            val rawMs = max(1f, (now - last) / 1_000_000f)
            last = now
            val dt = (rawMs / 1000f).coerceIn(0.008f, 0.05f)
            time += dt
            ft += (rawMs - ft) * 0.05f
            adaptT += dt
            thermalT += dt
            val targetMs = 1000f / fps
            if (adaptT > 2f) {
                adaptT = 0f
                if (ft > targetMs * 1.35f && scale > 0.5f) scale *= 0.85f
                else if (ft < targetMs * 1.1f && scale < 1f) scale = min(1f, scale * 1.08f)
            }
            val fit = min(1f, sqrt(budget / (vw.toFloat() * vh.toFloat())))
            val w = max(2, (vw * fit * scale).roundToInt())
            val h = max(2, (vh * fit * scale).roundToInt())
            val m = mode
            try {
                EGL14.eglQuerySurface(dpy, surf, EGL14.EGL_WIDTH, qw, 0)
                EGL14.eglQuerySurface(dpy, surf, EGL14.EGL_HEIGHT, qh, 0)
                // TextureView может сбросить размер буфера при раскладке — возвращаем свой.
                if (qw[0] != w || qh[0] != h) st.setDefaultBufferSize(w, h)
                audio.update(dt, time, playing)
                step(dt, time, m)
                resize(w, h)
                render(time, m, if (qw[0] > 0) qw[0] else w, if (qh[0] > 0) qh[0] else h)
                if (!EGL14.eglSwapBuffers(dpy, surf)) break
            } catch (e: Throwable) {
                ok = false
            }
        }
        runCatching { eglRelease() }
    }
}

/* ---------------- Шейдеры (без изменений из ENplayer.html) ---------------- */

private const val NP6_VS = """#version 300 es
in vec2 aP; out vec2 vUv; void main(){ vUv = aP*0.5+0.5; gl_Position = vec4(aP,0.,1.); }"""

private const val NP6_SCENE = """#version 300 es
precision highp float;
in vec2 vUv; out vec4 o;
uniform vec2 uRes; uniform float uT; uniform int uMode;
uniform sampler2D uSpec, uTitle, uTimer;
uniform float uKick,uSnare,uHat,uSub,uBass,uInst,uVocal,uPres,uAir,uLoud,uHype,uDrop;
uniform float uRot,uSpin,uSpin2,uR,uTravel,uTitleScale,uTimerAsp;
uniform vec3 uTRot; uniform vec2 uShake;
uniform vec4 uBlob[6];
uniform float uRip[4];
uniform vec3 uFaceA,uFaceB,uSide,uGlowC,uDiscC,uRimC;
#define PI 3.14159265
#define TAU 6.2831853
float PX;
float h21(vec2 p){vec3 p3=fract(vec3(p.xyx)*.1031);p3+=dot(p3,p3.yzx+33.33);return fract((p3.x+p3.y)*p3.z);}
vec2 h22(vec2 p){vec3 p3=fract(vec3(p.xyx)*vec3(.1031,.1030,.0973));p3+=dot(p3,p3.yzx+33.33);return fract((p3.xx+p3.yz)*p3.zy);}
float h11(float p){p=fract(p*.1031);p*=p+33.33;p*=p+p;return fract(p);}
float vn(vec2 p){vec2 i=floor(p),f=fract(p);vec2 u=f*f*(3.-2.*f);return mix(mix(h21(i),h21(i+vec2(1,0)),u.x),mix(h21(i+vec2(0,1)),h21(i+1.),u.x),u.y);}
float fbm(vec2 p){float s=0.,a=.5;mat2 m=mat2(1.6,1.2,-1.2,1.6);for(int i=0;i<5;i++){s+=a*vn(p);p=m*p;a*=.5;}return s;}
float fbm3(vec2 p){float s=0.,a=.5;mat2 m=mat2(1.6,1.2,-1.2,1.6);for(int i=0;i<3;i++){s+=a*vn(p);p=m*p;a*=.5;}return s;}
vec3 hue(float h){return clamp(abs(mod(h*6.+vec3(0,4,2),6.)-3.)-1.,0.,1.);}
float wrapA(float a){return mod(a+PI,TAU)-PI;}
float sp(float u){return texture(uSpec,vec2(clamp(u,0.,1.)*.9921875+.00390625,.25)).r;}
float spF(float u){return texture(uSpec,vec2(clamp(u,0.,1.)*.9921875+.00390625,.75)).r;}
mat2 rot(float a){float c=cos(a),s=sin(a);return mat2(c,-s,s,c);}
float line(float d,float w){return 1.-smoothstep(w-PX,w+PX,d);}
float glow(float d,float k){return exp(-d*k);}
float segD(vec2 p,vec2 a,vec2 b){vec2 pa=p-a,ba=b-a;float h=clamp(dot(pa,ba)/dot(ba,ba),0.,1.);return length(pa-ba*h);}

// ---------- радиусы колец ----------
float rShadow(float a,int l){
  a=wrapA(a-uRot); float m=abs(a)/PI;
  float x=clamp((m-0.03)/0.94,0.,1.);
  float s = l==0 ? sp(x*0.6) : spF(x*0.58+0.012);
  float win=smoothstep(0.,0.07,m-0.005);
  float fall=mix(1.,0.4,smoothstep(0.4,1.,m));
  return uR*1.07 + uR*(l==0?1.0:0.85)*pow(s,1.45)*win*fall + (l==1?uR*0.01*sin(a*5.+uT*1.7):0.);
}
float rNeon(float a,float ph){
  float lob=pow(0.5+0.5*cos(3.*(a-ph)),2.2);
  float m=abs(wrapA(a-ph*0.3))/PI;
  float ripple=spF(m*0.75)*0.16 + 0.012*sin(a*11.+uT*4.)*(0.4+uInst);
  return uR*1.06 + uR*(0.18+0.75*uBass+0.4*uKick)*lob + uR*ripple;
}
float rRainbow(float a){
  a=wrapA(a); float m=1.-abs(a)/PI; // 0 низ -> 1 верх
  float x=clamp((m-0.03)/0.97,0.,1.);
  float s=sp(x*0.72);
  float win=smoothstep(0.,0.06,m-0.005);
  float top=pow(spF(0.82),1.2)*exp(-pow(abs(a)/0.09,2.))*0.5; // верхний шип = хэты/воздух
  return uR*1.03 + uR*1.7*pow(s,1.4)*win*mix(1.,0.35,smoothstep(0.55,1.,m)) + uR*top;
}
#define CURVED(FN,Q,D) { float rho_=length(Q); float a_=atan(Q.x,Q.y); float e_=0.012; float r_=FN; float a0_=a_; a_=a0_+e_; float rp_=FN; a_=a0_-e_; float rm_=FN; float k_=(rp_-rm_)/(2.*e_)/max(rho_,1e-3); D=abs(rho_-r_)/sqrt(1.+k_*k_); }

// ---------- фоны ----------
vec3 snow(vec2 p,float amt){
  float s=0.;
  for(int l=0;l<3;l++){
    float fl=float(l); float sc=5.+fl*4.;
    vec2 q=p*sc; q.y+=uT*(0.5+0.25*fl); q.x+=sin(uT*0.4+fl*2.)*0.6+uT*0.1;
    vec2 id=floor(q); vec2 f=fract(q)-.5; vec2 r=h22(id+fl*17.)-.5;
    float d=length(f-r*0.7);
    float sz=(0.03+0.04*h21(id+3.))*(1.+uHat*0.5+uKick*0.3);
    s+=smoothstep(sz,sz*0.2,d)*step(0.5,h21(id*1.7+fl))*(0.45+0.3*fl);
  }
  return vec3(s*amt);
}
vec3 stars(vec2 p,float amt){
  vec2 q=p*60.; vec2 id=floor(q); vec2 f=fract(q)-.5; float r=h21(id);
  float tw=0.5+0.5*sin(uT*(1.+r*3.)+r*40.);
  return vec3(smoothstep(0.1,0.,length(f-(h22(id)-.5)*0.6))*step(0.93,r)*tw*amt);
}
vec3 bgShadow(vec2 p){
  vec2 q=p*1.5;
  vec2 w=vec2(fbm3(q*1.2+vec2(uT*0.05,0.)),fbm3(q*1.2+vec2(5.2,-uT*0.04)));
  float n=fbm(q+w*1.4+vec2(0.,uT*0.02));
  float v=pow(n,2.8)*0.5;
  // тёмная фигура в центре (силуэт), края светлее — как ч/б арт
  float sil=smoothstep(0.55,0.1,length(p*vec2(1.6,0.7)-vec2(0.,0.05)));
  v*=mix(1.,0.35,sil);
  v+=0.05*uBass*exp(-length(p)*2.);
  return vec3(v)*vec3(0.95,0.96,1.);
}
vec3 bgNeon(vec2 p){
  vec2 q=rot(uT*0.04+sin(uT*0.2)*0.1)*p;
  vec2 n1=vec2(0.,-1.),n2=vec2(0.866,0.5),n3=vec2(-0.866,0.5);
  float d1=dot(q,n1),d2=dot(q,n2),d3=dot(q,n3);
  float tri=max(max(d1,d2),d3);
  float z=0.12/max(tri,0.004);
  float tz=z+uTravel;
  float wall= d1>=d2&&d1>=d3 ? 0. : (d2>=d3 ? 1. : 2.);
  vec2 tang = wall==0.? vec2(1,0) : (wall==1.? vec2(-0.5,0.866) : vec2(-0.5,-0.866));
  float u=dot(q,tang)/max(tri,1e-3)/1.732*0.5+0.5;
  float fw=fwidth(tz);
  vec3 col=vec3(0.0,0.018,0.02);
  // рёбра треугольного коридора
  float edge=smoothstep(0.04,0.,min(u,1.-u));
  col+=vec3(0.05,0.3,0.25)*edge*0.5;
  vec3 c1=vec3(0.15,1.,0.45),c2=vec3(0.15,0.8,1.),c3=vec3(0.25,0.45,1.);
  for(int i=0;i<3;i++){
    float fi=float(i); float pos=0.22+0.28*fi;
    float m=smoothstep(0.022,0.006,abs(u-pos));
    float ph=fract(tz*0.35+h11(fi+wall*3.));
    float dash=smoothstep(0.0,0.04,ph)*smoothstep(0.55,0.5,ph);
    vec3 cc= i==0?c1:(i==1?c2:c3);
    col+=cc*m*dash*1.4;
  }
  float fr=fract(tz*0.18);
  float frame=smoothstep(0.03+fw,0.0,0.5-abs(fr-0.5));
  vec3 fc=mix(c1,c2,0.5+0.5*sin(floor(tz*0.18)*2.3));
  col+=fc*frame*1.6*(0.5+uKick*0.9+uBass*0.3);
  float fog=exp(-z*0.22);
  col*=fog*(0.55+0.45*uLoud);
  col+=vec3(0.,0.12,0.1)*exp(-length(p)*4.)*(0.25+uBass*0.5);
  return col;
}
vec3 bgOcean(vec2 p){
  float hz=0.12;
  vec2 moon=vec2(0.2,0.34);
  float md=length(p-moon);
  vec3 col;
  if(p.y>hz){
    col=mix(vec3(0.13,0.22,0.6),vec3(0.03,0.06,0.25),smoothstep(hz,0.95,p.y));
    float cl=fbm3(vec2(p.x*2.+uT*0.01,p.y*5.));
    col+=vec3(0.2,0.25,0.5)*pow(cl,3.)*0.6;
    col+=vec3(0.55,0.7,1.)*(exp(-md*6.)*0.22+exp(-md*18.)*0.3);
    col=mix(col,vec3(0.6,0.72,1.)*(0.85+0.15*vn(p*40.)),smoothstep(0.058,0.052,md)*0.85);
  } else {
    float d=hz-p.y; float z=0.05/(d+0.004);
    vec2 w=vec2(p.x*z*2.2,z*1.4-uT*0.35);
    float n=fbm3(w*vec2(1.,2.5)+vec2(0.,uT*0.1));
    col=mix(vec3(0.16,0.28,0.7),vec3(0.03,0.06,0.22),smoothstep(0.,0.6,d));
    col+=vec3(0.18,0.3,0.75)*pow(n,3.)*0.8*exp(-d*2.);
    float column=exp(-abs(p.x-moon.x)*(7.+12.*d))*pow(n,2.2);
    col+=vec3(0.65,0.8,1.)*column*0.8;
    col+=vec3(0.4,0.55,1.)*smoothstep(0.006,0.,d)*0.12;
  }
  vec3 red=vec3(dot(col,vec3(0.55,0.35,0.15)))*vec3(1.15,0.2,0.18);
  col=mix(col,red,uDrop);
  return col*(0.75+0.15*uBass);
}
vec3 bgFlare(vec2 p){
  vec3 col=mix(vec3(0.13,0.15,0.22),vec3(0.02,0.03,0.07),smoothstep(-0.1,0.9,p.y));
  float cl=fbm(vec2(p.x*1.8+uT*0.015,p.y*3.2));
  col+=vec3(0.35,0.38,0.48)*pow(cl,2.6)*0.7*smoothstep(-0.1,0.4,p.y);
  vec2 moon=vec2(-0.22,0.38); float md=length(p-moon);
  col+=vec3(0.8,0.85,1.)*(exp(-md*12.)*0.3)+vec3(0.9)*smoothstep(0.045,0.04,md)*(0.75+0.25*vn((p-moon)*60.));
  // силуэты домов по краям
  float ax=abs(p.x);
  float bid=floor(ax*9.);
  float roof=-0.1+0.55*max(ax-0.16,0.)+0.07*h11(bid+3.)*step(0.16,ax);
  float house=step(p.y,roof)*step(0.17,ax)*step(-0.6,p.y);
  vec3 hc=vec3(0.05,0.035,0.03);
  vec2 wg=vec2(ax*20.,p.y*16.); vec2 wi=floor(wg);
  float win=step(0.86,h21(wi))*step(0.25,fract(wg.x))*step(0.3,fract(wg.y))*step(fract(wg.x),0.75)*step(fract(wg.y),0.8);
  hc+=vec3(1.,0.6,0.25)*win*0.55*(0.8+0.2*sin(uT*3.+wi.x));
  col=mix(col,hc,house);
  // земля
  float g=smoothstep(-0.12,-0.2,p.y);
  vec3 gc=mix(vec3(0.32,0.22,0.14),vec3(0.12,0.08,0.05),smoothstep(-0.2,-0.9,p.y))*(0.7+0.3*fbm3(p*vec2(3.,12.)));
  col=mix(col,gc,g*(1.-house));
  // фонари
  for(int i=0;i<4;i++){ float fi=float(i); vec2 lp=vec2((fi<2.?-1.:1.)*(0.22+0.1*mod(fi,2.)),-0.02-0.04*mod(fi,2.)); float ld=length(p-lp); col+=vec3(1.,0.6,0.25)*(exp(-ld*60.)*0.8+exp(-ld*14.)*0.15); }
  return col*0.9;
}
vec3 bgAurora(vec2 p){
  vec3 col=mix(vec3(0.05,0.04,0.16),vec3(0.01,0.01,0.05),smoothstep(0.,1.,p.y));
  float ry=p.y; vec2 pp=p;
  float refl=step(p.y,-0.3);
  if(refl>0.5){ pp.y=-0.6-p.y; pp.x+=sin(p.y*90.+uT*2.)*0.004; }
  // аврора
  float a=fbm3(vec2(pp.x*1.6+uT*0.04,uT*0.07));
  float band=exp(-pow((pp.y-0.42-0.2*(a-0.5)+0.12*sin(pp.x*2.5+uT*0.1))*4.5,2.));
  float streak=pow(vn(vec2(pp.x*16.+a*6.,uT*0.25)),2.)*0.8+0.2;
  vec3 ac=mix(vec3(0.1,0.95,0.75),vec3(0.55,0.25,0.95),smoothstep(0.35,0.75,pp.y+0.15*a));
  vec3 sky=col+ac*band*streak*(0.55+0.4*uVocal+0.25*uLoud);
  sky+=stars(pp,0.9)*smoothstep(0.,0.3,pp.y);
  // город
  float ax=abs(pp.x);
  float bid=floor(pp.x*10.);
  float bx=abs((bid+0.5)/10.);
  float tall=-0.3+(0.06+0.42*h11(bid+7.))*smoothstep(0.12,0.45,bx);
  float bld=step(pp.y,tall)*step(0.1,ax);
  vec2 wg=vec2(pp.x*70.,pp.y*55.); vec2 wi=floor(wg);
  float win=step(0.9,h21(wi))*step(0.3,fract(wg.x))*step(0.3,fract(wg.y));
  vec3 bc=vec3(0.015,0.015,0.04)+vec3(0.4,0.5,1.)*win*0.35+vec3(1.,0.5,0.8)*win*step(0.93,h21(wi+5.))*0.5;
  bc+=vec3(0.2,0.6,1.)*smoothstep(0.004,0.,abs(pp.y-tall))*0.6*bld;
  sky=mix(sky,bc,bld);
  col = refl>0.5 ? sky*0.42*(0.85+0.15*vn(p*vec2(8.,120.)+uT)) : sky;
  return col;
}

// ---------- 3D-название ----------
vec4 title3D(vec2 p,vec2 c,float R){
  vec2 q=(p-c)/(R*uTitleScale);
  float F=3.2;
  vec3 ro=vec3(0.,0.,-F), rd=normalize(vec3(q,F));
  float cy=cos(uTRot.x),sy=sin(uTRot.x),cx=cos(uTRot.y),sx=sin(uTRot.y);
  mat3 Ry=mat3(cy,0.,-sy, 0.,1.,0., sy,0.,cy);
  mat3 Rx=mat3(1.,0.,0., 0.,cx,sx, 0.,-sx,cx);
  mat3 M=Ry*Rx; mat3 Mi=transpose(M);
  vec3 o2=Mi*ro, d2=Mi*rd;
  vec2 hs=vec2(0.8,0.5);
  float back = cy<0. ? -1. : 1.;
  vec3 acc=vec3(0.); float al=0.;
  const int L=14; float depth=0.3;
  float gl=0.;
  for(int k=0;k<L;k++){
    float fk=float(k)/float(L-1);
    float z=fk*depth*back;
    float t=(z-o2.z)/d2.z; vec3 h=o2+d2*t;
    vec2 uv=h.xy/hs*0.5+0.5; uv.y=1.-uv.y;
    if(back<0.) uv.x=1.-uv.x;
    if(uv.x<0.||uv.x>1.||uv.y<0.||uv.y>1.) continue;
    vec4 tx=texture(uTitle,uv);
    if(k==0) gl=tx.b;
    float m=smoothstep(0.3,0.7,tx.r);
    if(m<0.002) continue;
    vec3 c;
    if(k==0){
      float sh=smoothstep(0.12,0.,abs(uv.x-fract(uT*0.23)*1.6+0.3-uv.y*0.25));
      c=mix(uFaceA,uFaceB,smoothstep(0.25,0.75,uv.y));
      float rim=smoothstep(0.1,0.6,tx.g)-m*0.6;
      c=c*(1.+0.25*uKick)+vec3(1.)*sh*(0.35+uKick*0.6)+uGlowC*max(rim,0.)*0.6;
    } else {
      float lit=0.35+0.65*(1.-fk);
      c=uSide*lit*(0.9+0.3*dot(normalize(vec3(sy,-0.4,-1.)),vec3(0.,0.,-1.)));
    }
    acc+=(1.-al)*m*c; al+=(1.-al)*m;
    if(al>0.995) break;
  }
  acc+=uGlowC*gl*(0.45+0.6*uKick)*(1.-al);
  return vec4(acc,max(al,gl*0.0));
}
vec4 timerTxt(vec2 p,vec2 c,float h){
  vec2 q=(p-c)/h; vec2 uv=vec2(q.x/uTimerAsp+0.5,0.5-q.y);
  if(uv.x<0.||uv.x>1.||uv.y<0.||uv.y>1.) return vec4(0.);
  vec4 t=texture(uTimer,uv);
  return vec4(t.r,t.g,t.b,t.r);
}

void main(){
  vec2 fc=gl_FragCoord.xy; float mn=min(uRes.x,uRes.y); PX=1.2/mn;
  vec2 p=(fc-0.5*uRes)/mn;
  vec2 c=uShake;
  float R=uR;
  vec2 pb=(p-c*0.5)*(1.-0.025*uKick);
  vec3 col=vec3(0.);
  vec2 q=p-c; float rho=length(q); float a=atan(q.x,q.y);
  float ringBoost=0.35+0.9*uLoud+0.5*uKick;

  if(uMode==0){ // ---------- SHADOW ----------
    col=bgShadow(pb);
    // дым на бочке
    for(int i=0;i<6;i++){ vec4 b=uBlob[i]; if(b.w<0.01) continue; vec2 d=(p-b.xy)/b.z; float n=fbm3(d*0.9+vec2(float(i)*7.,uT*0.3)); float m=smoothstep(1.,0.,length(d*vec2(1.,1.6))+(n-0.5)*0.5); col=mix(col,vec3(0.95),m*m*b.w); }
    col+=snow(pb,0.3);
    float d1,d2;
    CURVED(rShadow(a_,0),q,d1)
    CURVED(rShadow(a_,1),q,d2)
    float rr=0.0028;
    vec3 wc=vec3(1.);
    col+=wc*(line(d1,rr)*1.5+glow(d1,110.)*0.25+glow(d1,30.)*0.04)*ringBoost;
    col+=wc*(line(d2,rr*0.8)*1.3+glow(d2,90.)*0.3)*ringBoost;
    // внутренний круг с шипами внутрь
    float ri=R*1.0;
    float cell=TAU/9.; float aa=wrapA(a-uRot*0.5); float k=floor((aa+PI)/cell); float ca=-PI+(k+0.5)*cell;
    float da=abs(wrapA(aa-ca)); float hgt=R*(0.06+0.22*spF(0.55+0.04*mod(k,4.))+0.06*uSnare);
    float spike=(ri-rho)<hgt*(1.-da/(cell*0.22)) && rho<ri ? 1.:0.;
    float dc=abs(rho-ri);
    col+=vec3(0.85)*(line(dc,0.0018)+glow(dc,110.)*0.15)*ringBoost;
    vec3 disc=uDiscC*(0.7+0.3*rho/R);
    col=mix(col,disc,smoothstep(ri+PX,ri-PX,rho));
    col+=vec3(0.75)*spike*0.9*ringBoost;
  }
  else if(uMode==1){ // ---------- NEON TUNNEL ----------
    col=bgNeon(pb);
    vec2 sq=p*vec2(1.,1.)+vec2(0.,uT*0.02);
    col+=vec3(0.2,1.,0.8)*stars(sq*0.7,1.)*(0.6+uHat);
    float d1,d2;
    CURVED(rNeon(a_,uSpin),q,d1)
    CURVED(rNeon(a_,uSpin2+1.047),q,d2)
    vec3 cy_=vec3(0.15,0.85,1.),gr=vec3(0.25,1.,0.45);
    col+=cy_*(line(d1,0.0045)*2.2+glow(d1,70.)*0.6+glow(d1,18.)*0.12)*ringBoost;
    col+=gr*(line(d2,0.0045)*2.+glow(d2,70.)*0.55+glow(d2,18.)*0.1)*ringBoost;
    col=mix(col,uDiscC*(0.75+0.35*(1.-rho/R)),smoothstep(R+PX,R-PX,rho));
  }
  else if(uMode==2){ // ---------- OCEAN GLOW v2 ----------
    col=bgOcean(pb);
    vec3 lc=mix(vec3(0.35,0.75,1.),vec3(1.,0.32,0.28),uDrop);
    vec3 lc2=mix(vec3(0.55,0.45,1.),vec3(1.,0.6,0.25),uDrop);
    // лучи-прожекторы из-за диска (бас)
    float ra=pow(vn(vec2(a*5.5+uSpin*0.6,uT*0.35)),3.)+0.5*pow(vn(vec2(a*13.-uSpin,uT*0.5+3.)),4.);
    col+=lc*ra*exp(-max(rho-R,0.)*3.2)*(0.06+0.3*uBass+0.25*uKick)*step(R,rho);
    // волны от бочки (как круги на воде)
    for(int i=0;i<4;i++){
      float ag=uRip[i]; if(ag<0.||ag>1.4) continue;
      float rr_=R*(1.08+ag*2.1);
      float al=pow(1.-ag/1.4,2.);
      float dr=abs(rho-rr_+0.012*sin(a*8.+uT*3.)*ag);
      col+=lc*(line(dr,0.0016+0.004*ag)*0.9+glow(dr,45.)*0.35)*al;
    }
    // три слоя спектральной «волны», вращаются в разные стороны
    for(int k=0;k<3;k++){
      float fk=float(k);
      float ph = k==0 ? uSpin*0.25 : (k==1 ? -uSpin*0.35+2.1 : uSpin*0.18+4.2);
      float d;
      { float rho_=rho; float a0_=a; float e_=0.012; float rv[3];
        for(int j=0;j<3;j++){ float aj=a0_+float(j-1)*e_; float aw=wrapA(aj-ph); float m=abs(aw)/PI;
          float sv = k==1 ? spF(0.05+m*0.6) : sp(0.03+m*(0.55+0.1*fk));
          rv[j]=R*1.05+R*(0.85-0.2*fk)*pow(sv,1.35)*smoothstep(0.,0.08,m)+R*0.02*sin(aj*(6.+fk*3.)+uT*(1.5+fk))*(0.3+uVocal); }
        float k_=(rv[2]-rv[0])/(2.*e_)/max(rho_,1e-3); d=abs(rho_-rv[1])/sqrt(1.+k_*k_);
        float fillA = rho>R && rho<rv[1] ? smoothstep(R,rv[1],rho) : 0.;
        vec3 cc = k==0 ? lc : (k==1 ? lc2 : vec3(0.85,0.95,1.));
        col+=cc*fillA*(0.05+0.08*uLoud);
        col+=cc*(line(d,0.0024)*1.3+glow(d,90.)*0.22+glow(d,20.)*0.025)*ringBoost*(k==2?0.7:1.);
      }
    }
    // орбитальные искры (вокал/воздух)
    for(int i=0;i<28;i++){
      float fi=float(i); float hh=h11(fi*3.7);
      float an=fi*TAU/28.+uSpin*(0.6+hh*0.8)*(mod(fi,2.)<0.5?1.:-1.);
      float orb=R*(1.32+0.35*hh+0.12*sin(uT*(0.7+hh)+fi)+0.25*uKick*hh);
      vec2 sp_=c+orb*vec2(sin(an),cos(an));
      float dd=length(p-sp_);
      float br=(0.35+0.9*uAir+0.8*uHat*hh+0.4*uVocal)*(0.5+0.5*sin(uT*3.+fi*1.9));
      col+=mix(lc,vec3(1.),0.5)*(exp(-dd*420.)*1.6+exp(-dd*90.)*0.25)*br;
    }
    // всплывающие пузырьки
    for(int i=0;i<16;i++){
      float fi=float(i); float per=3.+h11(fi*5.1)*3.; float ph=fract(uT/per+h11(fi*1.7));
      vec2 bp=vec2((h11(fi*9.3)-0.5)*1.1+0.03*sin(uT*2.+fi), -0.55+ph*1.15);
      float bs=0.006+0.008*h11(fi*2.2);
      float dd=abs(length(p-bp)-bs);
      col+=vec3(0.7,0.85,1.)*(line(dd,0.0012)*0.7+glow(dd,200.)*0.15)*sin(ph*PI)*(0.4+uAir);
    }
    col+=snow(pb,0.25)*vec3(0.8,0.9,1.);
    // основное кольцо + диск
    float rr=R*(1.0+0.04*uBass+0.03*uKick);
    float dc=abs(rho-rr);
    col+=vec3(0.9,0.97,1.)*(line(dc,0.0022)*1.3+glow(dc,110.)*0.3)*ringBoost;
    vec3 dcol=uDiscC+lc*0.08*smoothstep(R,0.,rho)*(0.5+uKick);
    col=mix(col,dcol,smoothstep(rr-0.003+PX,rr-0.003-PX,rho));
    float di=abs(rho-R*0.86);
    col+=lc*(line(di,0.0012)*0.6+glow(di,120.)*0.15)*(0.4+uVocal)*step(rho,rr);
    vec4 tm=timerTxt(p,c+vec2(0.,-R*1.72),R*0.26);
    col=mix(col,lc*1.2+vec3(0.35),tm.a*0.9); col+=lc*tm.b*0.5;
  }
  else if(uMode==3){ // ---------- FLARE ----------
    col=bgFlare(pb);
    // метеоры
    for(int i=0;i<12;i++){
      float fi=float(i); float per=1.6+h11(fi*3.1)*2.2; float ph=fract(uT/per+h11(fi*7.7));
      float sx=h11(fi*1.3)*1.8-0.9; float dirx=(h11(fi*5.)>0.5?1.:-1.)*0.45;
      vec2 dir=normalize(vec2(dirx,-1.));
      vec2 st=vec2(sx,1.1+h11(fi*9.)*0.3);
      vec2 hp=st+dir*ph*2.6;
      float ln=0.07+0.06*h11(fi*2.)+0.05*uHat;
      float d=segD(p,hp,hp-dir*ln);
      float along=clamp(dot(p-hp,-dir)/ln,0.,1.);
      vec3 mc=hue(h11(fi*4.4)*0.6+0.12);
      col+=mc*(line(d,0.0025*(1.-along))*2.+glow(d,180.)*0.4)*(1.-along)*(0.7+uHat*0.8+uKick*0.3);
    }
    // радужная «бахрома» спектра
    float N=200.; float cell=TAU/N; float k=floor((a+PI)/cell); float ca=-PI+(k+0.5)*cell;
    float m=abs(ca)/PI; float s=sp(m*0.8);
    float len=R*(0.035+0.5*pow(s,1.45))*(1.+0.3*uKick);
    float lat=abs(wrapA(a-ca))*rho;
    float r0=R*1.01;
    float dd=max(lat-0.0019,max(r0-rho,rho-(r0+len)));
    vec3 hc=hue(fract(m*0.85+0.62+uT*0.05));
    col+=hc*(1.-smoothstep(-PX,PX,dd))*1.5*ringBoost + hc*glow(max(dd,0.),70.)*0.35*ringBoost;
    col+=hc*glow(abs(rho-R*1.02),40.)*0.25*ringBoost;
    col=mix(col,uDiscC,smoothstep(R+PX,R-PX,rho));
    col+=vec3(1.)*line(abs(rho-R),0.0018)*0.7;
    // две «фары» + линии
    float fi=0.5+1.2*uKick+0.35*uHat+0.4*uLoud;
    for(int j=0;j<2;j++){
      float sg=j==0?-1.:1.;
      vec2 fp=c+R*1.28*vec2(sg*0.68,0.73);
      vec2 dv=p-fp;
      float l=length(dv);
      col+=vec3(1.)*(exp(-l*95.)*1.8+exp(-l*22.)*0.35)*fi;
      col+=vec3(0.85,0.9,1.)*exp(-abs(dv.y)*260.)*exp(-abs(dv.x)*7.)*0.7*fi;
      vec2 e=fp+vec2(sg*0.42,0.14);
      float ld=segD(p,fp,e);
      col+=vec3(1.)*(line(ld,0.0012)*0.9+glow(ld,250.)*0.2)*(0.5+0.6*fi);
    }
  }
  else if(uMode==4){ // ---------- RAINBOW ----------
    col=stars(p,0.5)+vec3(0.003,0.003,0.008);
    float d;
    CURVED(rRainbow(a_),q,d)
    float hh=fract(atan(q.x,q.y)/TAU+uT*0.04);
    vec3 rc=mix(hue(hh),vec3(1.),0.18);
    float br=0.12+1.25*uLoud+0.6*uKick;
    col+=rc*(line(d,0.0042)*1.9+glow(d,55.)*0.6+glow(d,14.)*0.12)*br;
    col=mix(col,uDiscC,smoothstep(R*0.99+PX,R*0.99-PX,rho));
  }
  else { // ---------- AURORA ----------
    col=bgAurora(pb);
    col+=snow(pb*1.2,0.35);
    // мягкое розовое свечение за крыльями
    vec2 wq=q/vec2(0.62,0.2);
    col+=vec3(0.95,0.25,0.8)*exp(-dot(wq,wq)*1.3)*(0.12+0.4*uBass+0.25*uKick);
    float N=96.; float cell=TAU/N; float k=floor((a+PI)/cell); float ca=-PI+(k+0.5)*cell;
    float m=abs(ca)/PI;
    float side=pow(abs(sin(ca)),1.8);
    float s=sp(0.05+m*0.7);
    float len=R*(0.04+0.15*side+1.35*pow(s,1.3)*(0.15+0.85*side))*(1.+0.35*uKick*side);
    float lat=abs(wrapA(a-ca))*rho;
    float r0=R*1.06;
    float gpos=clamp((rho-r0)/max(len,1e-3),0.,1.);
    float dash=smoothstep(0.25,0.4,fract((rho-r0)*95.))*smoothstep(0.95,0.8,fract((rho-r0)*95.));
    float w=0.0034*(1.-0.5*gpos);
    float dd=max(lat-w,max(r0-rho,rho-(r0+len)));
    vec3 bc=mix(vec3(1.,0.2,0.65),vec3(0.2,0.9,1.),gpos);
    float ins=1.-smoothstep(-PX,PX,dd);
    col+=bc*ins*mix(1.,dash,0.55)*1.7*ringBoost + bc*glow(max(dd,0.),60.)*0.3*ringBoost;
    col+=vec3(1.)*ins*smoothstep(0.85,1.,gpos)*0.8;
    col+=vec3(0.6,0.3,1.)*glow(abs(rho-R),50.)*0.3*ringBoost;
    col=mix(col,uDiscC,smoothstep(R+PX,R-PX,rho));
    col+=vec3(0.6,0.4,1.)*line(abs(rho-R),0.0016)*0.6;
  }
  // название в центре
  if(rho<R*1.02){ vec4 t=title3D(p,c,R); col=col*(1.-t.a)+t.rgb; }
  o=vec4(col,1.);
}"""

private const val NP6_DOWN = """#version 300 es
precision highp float; in vec2 vUv; out vec4 o; uniform sampler2D uSrc; uniform vec2 uTx; uniform float uTh;
void main(){ vec3 c=vec3(0.); vec2 d=uTx;
  c+=texture(uSrc,vUv+vec2(-d.x,-d.y)).rgb; c+=texture(uSrc,vUv+vec2(d.x,-d.y)).rgb; c+=texture(uSrc,vUv+vec2(-d.x,d.y)).rgb; c+=texture(uSrc,vUv+vec2(d.x,d.y)).rgb;
  c=c*0.25*0.5+texture(uSrc,vUv).rgb*0.5;
  if(uTh>0.){ float l=max(c.r,max(c.g,c.b)); c*=smoothstep(uTh,uTh+0.35,l); }
  o=vec4(c,1.); }"""

private const val NP6_UP = """#version 300 es
precision highp float; in vec2 vUv; out vec4 o; uniform sampler2D uSrc; uniform vec2 uTx; uniform float uW;
void main(){ vec2 d=uTx; vec3 c=texture(uSrc,vUv).rgb*4.;
  c+=(texture(uSrc,vUv+vec2(d.x,0)).rgb+texture(uSrc,vUv-vec2(d.x,0)).rgb+texture(uSrc,vUv+vec2(0,d.y)).rgb+texture(uSrc,vUv-vec2(0,d.y)).rgb)*2.;
  c+=texture(uSrc,vUv+d).rgb+texture(uSrc,vUv-d).rgb+texture(uSrc,vUv+vec2(d.x,-d.y)).rgb+texture(uSrc,vUv+vec2(-d.x,d.y)).rgb;
  o=vec4(c/16.*uW,1.); }"""

private const val NP6_COMP = """#version 300 es
precision highp float; in vec2 vUv; out vec4 o; uniform sampler2D uScene,uBloom; uniform float uBl,uCA,uT,uExp,uVig;
vec3 aces(vec3 x){return clamp((x*(2.51*x+0.03))/(x*(2.43*x+0.59)+0.14),0.,1.);}
void main(){ vec2 d=(vUv-0.5); vec2 off=d*uCA;
  vec3 s=vec3(texture(uScene,vUv+off).r,texture(uScene,vUv).g,texture(uScene,vUv-off).b);
  vec3 b=texture(uBloom,vUv).rgb;
  vec3 c=s+b*uBl;
  c=aces(c*uExp);
  c*=1.-uVig*dot(d,d)*1.6;
  float g=fract(sin(dot(vUv*1000.+uT,vec2(12.9898,78.233)))*43758.5453);
  c+=(g-0.5)*0.025;
  o=vec4(pow(c,vec3(0.95)),1.); }"""
