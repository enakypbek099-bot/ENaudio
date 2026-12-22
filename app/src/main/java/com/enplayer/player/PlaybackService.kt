package com.enplayer.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.enplayer.MainActivity

/** Один ExoPlayer на процесс: им пользуются ViewModel и сервис. */
object PlaybackEngine {
    private var exo: ExoPlayer? = null
    private var listener: Player.Listener? = null
    var onNext: () -> Unit = {}
        private set
    var onPrev: () -> Unit = {}
        private set

    fun player(context: Context): ExoPlayer = exo ?: ExoPlayer.Builder(context.applicationContext)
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
