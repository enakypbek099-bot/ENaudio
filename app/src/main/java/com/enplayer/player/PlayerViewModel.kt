package com.enplayer.player

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.enplayer.data.LibraryViewModel
import com.enplayer.data.Track
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/** HTML: `let repeatMode = 'off'` ('off' | 'all' | 'one'), строка 3098. */
enum class RepeatMode { Off, All, One }

private const val TAG = "ENplayer"

/**
 * Плеер на Media3 ExoPlayer. Логика переносит ENplayer.html (строки 4332-4395):
 * playTrack, togglePlay, playNext(fromEnd), playPrev. Один MediaItem за раз, как один `htmlAudio.src`.
 *
 * ExoPlayer общий с PlaybackService (MediaSession), поэтому здесь он не освобождается.
 * Все вызовы идут с главного потока (ViewModel + Compose).
 */
class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    /** Привязывается из MainActivity; источник треков и очереди (HTML: `tracks`, `queueIds`). */
    var library: LibraryViewModel? = null

    private val player: ExoPlayer = PlaybackEngine.player(application)

    /** HTML: currentTrackId. */
    var currentId by mutableStateOf<String?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var shuffle by mutableStateOf(false)
        private set
    var repeatMode by mutableStateOf(RepeatMode.Off)
        private set

    /** Последняя ошибка воспроизведения; UI показывает тост и вызывает consumeError(). */
    var error by mutableStateOf<String?>(null)
        private set

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            this@PlayerViewModel.isPlaying = isPlaying
            if (isPlaying) startPlaybackService()
            syncPosition()
        }

        override fun onPlaybackStateChanged(state: Int) {
            when (state) {
                Player.STATE_READY -> {
                    syncPosition()
                    // HTML: probe.loadedmetadata -> item.duration. Если импорт не узнал длительность.
                    val id = currentId
                    if (id != null && durationMs > 0) library?.updateDuration(id, durationMs / 1000.0)
                }
                Player.STATE_ENDED -> playNext(fromEnd = true)
                else -> Unit
            }
        }

        override fun onPlayerError(e: PlaybackException) {
            Log.e(TAG, "playback error: ${e.errorCodeName}", e)
            isPlaying = false
            error = "Не удалось воспроизвести файл (${e.errorCodeName})"
        }
    }

    init {
        PlaybackEngine.bind(listener, next = { playNext() }, prev = { playPrev() })
        currentId = player.currentMediaItem?.mediaId
        isPlaying = player.isPlaying
        syncPosition()
        // Позиция для ползунка и mini-progress. Для паузы обновляется в seekTo().
        viewModelScope.launch {
            while (true) {
                if (player.isPlaying) syncPosition()
                delay(250)
            }
        }
    }

    private fun startPlaybackService() {
        val app = getApplication<Application>()
        try {
            app.startService(Intent(app, PlaybackService::class.java))
        } catch (e: IllegalStateException) {
            // Из фона запуск запрещён; сервис в этом случае уже работает.
            Log.w(TAG, "service start", e)
        }
    }

    private fun syncPosition() {
        positionMs = player.currentPosition.coerceAtLeast(0L)
        val d = player.duration
        if (d != C.TIME_UNSET && d > 0) durationMs = d
    }

    fun consumeError() {
        error = null
    }

    fun currentTrack(): Track? = currentId?.let { library?.track(it) }

    /** HTML playTrack(id). Тот же трек: позиция сохраняется (isSame). */
    fun play(id: String) {
        val lib = library ?: return
        val track = lib.track(id) ?: return
        lib.markPlayed(id)
        val same = currentId == id && player.mediaItemCount > 0
        if (!same) {
            val item = MediaItem.Builder()
                .setMediaId(id)
                .setUri(Uri.parse(track.url))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setArtist(track.artist)
                        .setAlbumTitle(track.album)
                        .setArtworkUri(if (track.hasCustomCover) Uri.parse(track.cover) else null)
                        .build()
                )
                .build()
            player.setMediaItem(item)
            player.prepare()
            positionMs = 0L
            durationMs = (track.duration * 1000).toLong()
        } else if (player.playbackState == Player.STATE_ENDED) {
            player.seekTo(0)
        }
        currentId = id
        player.play()
    }

    /** HTML togglePlay(). */
    fun togglePlay() {
        val lib = library ?: return
        if (currentId == null) {
            lib.tracks.firstOrNull()?.let { play(it.id) }
            return
        }
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player.play()
        }
    }

    /** HTML playNext(fromEnd): пул — очередь (queueIds), иначе все треки. */
    fun playNext(fromEnd: Boolean = false) {
        val lib = library ?: return
        if (lib.tracks.isEmpty()) return
        if (fromEnd && repeatMode == RepeatMode.One) {
            player.seekTo(0)
            player.play()
            return
        }
        val byId = lib.tracks.associateBy { it.id }
        val queued = lib.queueIds.mapNotNull { byId[it] }
        val pool = if (lib.queueIds.isNotEmpty()) queued else lib.tracks
        if (pool.isEmpty()) return
        val cur = pool.indexOfFirst { it.id == currentId }
        if (fromEnd && repeatMode == RepeatMode.Off && !shuffle && cur == pool.size - 1) {
            player.pause()
            player.seekTo(0)
            positionMs = 0L
            return
        }
        val next = if (shuffle && pool.size > 1) {
            var n: Int
            do { n = Random.nextInt(pool.size) } while (n == cur)
            n
        } else {
            (cur + 1) % pool.size
        }
        play(pool[next].id)
    }

    /** HTML playPrev(): после 4 с — в начало трека; иначе предыдущий в порядке `tracks`. */
    fun playPrev() {
        val lib = library ?: return
        val list = lib.tracks
        if (list.isEmpty()) return
        if (player.currentPosition > 4000) {
            seekToMs(0)
            return
        }
        val cur = list.indexOfFirst { it.id == currentId }
        play(list[(cur - 1 + list.size) % list.size].id)
    }

    /** HTML deleteTrack() для играющего трека: pause, removeAttribute('src'), currentTrackId = null. */
    fun stopAndClear() {
        player.stop()
        player.clearMediaItems()
        currentId = null
        isPlaying = false
        positionMs = 0L
        durationMs = 0L
    }

    fun seekToMs(ms: Long) {
        val max = if (durationMs > 0) durationMs else Long.MAX_VALUE
        val target = ms.coerceIn(0L, max)
        player.seekTo(target)
        positionMs = target
    }

    /** HTML shuffleBtn: возвращает новое состояние для тоста. */
    fun toggleShuffle(): Boolean {
        shuffle = !shuffle
        return shuffle
    }

    /** HTML repeatBtn: off -> all -> one -> off. */
    fun cycleRepeat() {
        repeatMode = when (repeatMode) {
            RepeatMode.Off -> RepeatMode.All
            RepeatMode.All -> RepeatMode.One
            RepeatMode.One -> RepeatMode.Off
        }
    }
}
