@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.enplayer.player

import android.os.Looper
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
 * HTML visAnalyser: fftSize 512, сглаживание 0.16, диапазон -88..-18 дБ, первые 3 полосы.
 * Звук только читается. Значения хранятся по времени и выдаются для того, что звучит сейчас.
 */
object BeatMeter {
    private const val N = 512
    private const val SIZE = 2048
    private val times = LongArray(SIZE)
    private val values = FloatArray(SIZE)
    private var count = 0
    @Volatile private var playedUs = Long.MIN_VALUE

    private val window = DoubleArray(N) { 0.42 - 0.5 * cos(2 * PI * it / N) + 0.08 * cos(4 * PI * it / N) }
    private val cosT = Array(3) { k -> DoubleArray(N) { cos(2 * PI * k * it / N) } }
    private val sinT = Array(3) { k -> DoubleArray(N) { sin(2 * PI * k * it / N) } }
    private val ring = DoubleArray(N)
    private val smooth = DoubleArray(3)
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
        val hop = rate / 60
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
            pos = (pos + 1) % N
            if (++sinceLast >= hop) {
                sinceLast = 0
                store(ptsUs + f * 1_000_000L / rate, measure())
            }
        }
    }

    private fun measure(): Float {
        var total = 0.0
        for (k in 0 until 3) {
            var re = 0.0
            var im = 0.0
            for (i in 0 until N) {
                val x = ring[(pos + i) % N] * window[i]
                re += x * cosT[k][i]
                im += x * sinT[k][i]
            }
            smooth[k] = 0.16 * smooth[k] + 0.84 * (sqrt(re * re + im * im) / N)
            val db = 20 * log10(smooth[k] + 1e-12)
            total += ((db + 88) / 70).coerceIn(0.0, 1.0)
        }
        return (total / 3).toFloat()
    }

    @Synchronized
    private fun store(timeUs: Long, value: Float) {
        times[count % SIZE] = timeUs
        values[count % SIZE] = value
        count++
    }

    fun setPlayed(us: Long) {
        playedUs = us
    }

    @Synchronized
    fun reset() {
        count = 0
        lastPts = Long.MIN_VALUE
        playedUs = Long.MIN_VALUE
        smooth.fill(0.0)
        ring.fill(0.0)
    }

    /** Уровень баса 0..1 в текущий момент воспроизведения. */
    @Synchronized
    fun level(): Float {
        val now = playedUs
        var i = count - 1
        while (i >= 0 && i >= count - SIZE) {
            if (times[i % SIZE] <= now) return values[i % SIZE]
            i--
        }
        return 0f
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

    override fun flush() {
        BeatMeter.reset()
        super.flush()
    }
}

private class VocalRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink = BeatSink(DefaultAudioSink.Builder(context)
        .setEnableFloatOutput(enableFloatOutput)
        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
        .setAudioProcessors(arrayOf<AudioProcessor>(VocalProcessor))
        .build())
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
    override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
        .addAll(
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
        )
        .build()

    override fun isCommandAvailable(command: Int) = availableCommands.contains(command)
    override fun hasNextMediaItem() = true
    override fun hasPreviousMediaItem() = true
    override fun seekToNext() = PlaybackEngine.onNext()
    override fun seekToNextMediaItem() = PlaybackEngine.onNext()
    override fun seekToPrevious() = PlaybackEngine.onPrev()
    override fun seekToPreviousMediaItem() = PlaybackEngine.onPrev()
}

private val SHUFFLE_COMMAND = SessionCommand("com.enplayer.SHUFFLE", Bundle.EMPTY)
private val CLOSE_COMMAND = SessionCommand("com.enplayer.CLOSE", Bundle.EMPTY)

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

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
        session = MediaSession.Builder(this, QueuePlayer(PlaybackEngine.player(this)))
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
        super.onDestroy()
    }
}
