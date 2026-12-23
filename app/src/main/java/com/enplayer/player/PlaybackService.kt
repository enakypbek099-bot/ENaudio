@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.enplayer.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.enplayer.MainActivity
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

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

private class VocalRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink = DefaultAudioSink.Builder(context)
        .setEnableFloatOutput(enableFloatOutput)
        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
        .setAudioProcessors(arrayOf<AudioProcessor>(VocalProcessor))
        .build()
}

/** Один ExoPlayer на процесс: им пользуются ViewModel и сервис. */
object PlaybackEngine {
    private var exo: ExoPlayer? = null
    private var listener: Player.Listener? = null
    var onNext: () -> Unit = {}
        private set
    var onPrev: () -> Unit = {}
        private set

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
        .also { exo = it }

    fun bind(l: Player.Listener, next: () -> Unit, prev: () -> Unit) {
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

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, QueuePlayer(PlaybackEngine.player(this)))
            .setSessionActivity(open)
            .build()
            .also { addSession(it) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        // Плеер не освобождаем: он общий с ViewModel.
        session?.release()
        session = null
        super.onDestroy()
    }
}
