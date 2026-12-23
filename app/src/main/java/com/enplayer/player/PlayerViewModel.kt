package com.enplayer.player

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
private const val HISTORY_LIMIT = 200

/** История прослушивания. Живёт вместе с процессом, как и сам плеер. */
private object PlayHistory {
    /** Что реально играло раньше; последний элемент — предыдущий трек. */
    var back by mutableStateOf(listOf<String>())

    /** Треки, от которых вернулись кнопкой «назад»; последний — следующий. */
    var forward by mutableStateOf(listOf<String>())

    /** Фиксирует случайный выбор, чтобы обложка «следующего» совпадала с тем, что заиграет. */
    var seed by mutableIntStateOf(Random.nextInt())
}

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
    val shuffle: Boolean
        get() = PlaybackEngine.shuffle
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
        PlaybackEngine.bind(
            listener,
            next = { playNext() },
            prev = { playPrev() },
            closed = {
                isPlaying = false
                positionMs = ResumePoint.positionMs(application)
            },
        )
        currentId = player.currentMediaItem?.mediaId
        isPlaying = player.isPlaying
        syncPosition()
        // После перезапуска: трек и позиция готовы, но не играют до нажатия Play.
        if (currentId == null) {
            currentId = ResumePoint.id(application)
            if (currentId != null) {
                positionMs = ResumePoint.positionMs(application)
                durationMs = ResumePoint.durationMs(application)
            }
        }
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

    /** Реально игравший перед текущим; удалённые треки пропускаются. */
    val previousId: String?
        get() = PlayHistory.back.lastOrNull { it != currentId && library?.track(it) != null }

    /** Тот трек, который включит кнопка «вперёд». */
    val upcomingId: String?
        get() {
            val lib = library ?: return null
            PlayHistory.forward.lastOrNull { it != currentId && lib.track(it) != null }?.let { return it }
            val pool = pool(lib)
            if (pool.isEmpty()) return null
            val cur = pool.indexOfFirst { it.id == currentId }
            if (shuffle && pool.size > 1) {
                val others = pool.filter { it.id != currentId }
                return others[Random(PlayHistory.seed).nextInt(others.size)].id
            }
            return pool[(cur + 1) % pool.size].id
        }

    /** Пул — очередь (queueIds), иначе все треки. */
    private fun pool(lib: LibraryViewModel): List<Track> {
        if (lib.queueIds.isEmpty()) return lib.tracks
        val byId = lib.tracks.associateBy { it.id }
        return lib.queueIds.mapNotNull { byId[it] }
    }

    /** Выбор трека пользователем (HTML playTrack). */
    fun play(id: String) {
        if (library?.track(id) == null) return
        if (id != currentId) {
            remember(currentId)
            PlayHistory.forward = emptyList()
        }
        start(id)
    }

    private fun remember(id: String?) {
        if (id != null) PlayHistory.back = (PlayHistory.back + id).takeLast(HISTORY_LIMIT)
    }

    /** Тот же трек: позиция сохраняется (isSame). */
    private fun start(id: String) {
        val lib = library ?: return
        val track = lib.track(id) ?: return
        lib.markPlayed(id)
        val same = currentId == id && player.mediaItemCount > 0
        // Незагруженный текущий трек продолжается с места остановки (кроме самого конца).
        val resumeAt = if (currentId == id && !same && (durationMs <= 0 || positionMs < durationMs - 1000)) positionMs else 0L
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
            player.setMediaItem(item, resumeAt)
            player.prepare()
            positionMs = resumeAt
            durationMs = (track.duration * 1000).toLong()
        } else if (player.playbackState == Player.STATE_ENDED) {
            player.seekTo(0)
        }
        if (currentId != id) PlayHistory.seed = Random.nextInt()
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
        // После «×» на панели плеер пуст: трек загружается заново.
        if (player.mediaItemCount == 0) {
            currentId?.let { play(it) }
            return
        }
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player.play()
        }
    }

    /** HTML playNext(fromEnd). */
    fun playNext(fromEnd: Boolean = false) {
        val lib = library ?: return
        if (lib.tracks.isEmpty()) return
        if (fromEnd && repeatMode == RepeatMode.One) {
            player.seekTo(0)
            player.play()
            return
        }
        val pool = pool(lib)
        val redo = PlayHistory.forward.lastOrNull { it != currentId && lib.track(it) != null }
        if (redo == null && fromEnd && repeatMode == RepeatMode.Off && !shuffle &&
            pool.isNotEmpty() && pool.last().id == currentId
        ) {
            player.pause()
            player.seekTo(0)
            positionMs = 0L
            return
        }
        val next = upcomingId ?: return
        remember(currentId.takeIf { it != next })
        PlayHistory.forward =
            if (redo != null) PlayHistory.forward.take(PlayHistory.forward.lastIndexOf(redo)) else emptyList()
        start(next)
    }

    /** Всегда к реально предыдущему треку; если истории нет — в начало текущего. */
    fun playPrev() {
        val previous = previousId
        if (previous == null) {
            if (currentId != null) seekToMs(0)
            return
        }
        currentId?.let { PlayHistory.forward = PlayHistory.forward + it }
        PlayHistory.back = PlayHistory.back.take(PlayHistory.back.lastIndexOf(previous))
        start(previous)
    }

    /** HTML deleteTrack() для играющего трека: pause, removeAttribute('src'), currentTrackId = null. */
    fun stopAndClear() {
        player.stop()
        player.clearMediaItems()
        ResumePoint.clear(getApplication<Application>())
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
        // Перемотка до загрузки трека тоже запоминается.
        val id = currentId
        if (id != null && player.mediaItemCount == 0) {
            ResumePoint.save(getApplication<Application>(), id, target, durationMs)
        }
    }

    /** HTML shuffleBtn: возвращает новое состояние для тоста. */
    fun toggleShuffle(): Boolean = PlaybackEngine.toggleShuffle()

    /** HTML repeatBtn: off -> all -> one -> off. */
    fun cycleRepeat() {
        repeatMode = when (repeatMode) {
            RepeatMode.Off -> RepeatMode.All
            RepeatMode.All -> RepeatMode.One
            RepeatMode.One -> RepeatMode.Off
        }
    }
}
