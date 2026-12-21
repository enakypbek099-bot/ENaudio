package com.enplayer.data

/** HTML: track.likeStatus = 'none' | 'like' | 'dislike'. */
enum class LikeStatus { None, Like, Dislike }

/**
 * Модель трека. Поля соответствуют объекту `item`, который создаёт handleFiles()
 * в ENplayer.html (строки 4283-4309). Лишних полей нет.
 *
 * Значения по умолчанию для строковых полей — те же заглушки, что в HTML
 * (`meta.artist || 'Неизвестный артист'` и т.д.).
 *
 * - duration — секунды (в HTML `audio.duration`, 0 пока метаданные не загружены);
 * - cover — строка с адресом обложки; в HTML при отсутствии подставляется DEFAULT_COVER
 *   (будет сопоставлено на этапе плеера);
 * - url — адрес источника для воспроизведения (в HTML blob-URL);
 * - addedAt / lastPlayedAt — миллисекунды Unix-времени (`Date.now()`), 0 = «не играл».
 */
data class Track(
    val id: String,
    val title: String = "Без названия",
    val artist: String = "Неизвестный артист",
    val album: String = "Неизвестный альбом",
    val genre: String = "Без жанра",
    val year: String = "Неизвестный год",
    val composer: String = "Неизвестный композитор",
    val folder: String = "",
    val duration: Double = 0.0,
    val cover: String,
    val hasCustomCover: Boolean = false,
    val url: String,
    val lyrics: String = "",
    val syncedLyrics: String = "",
    val addedAt: Long,
    val lastPlayedAt: Long = 0L,
    val playCount: Int = 0,
    val likeStatus: LikeStatus = LikeStatus.None,
    val format: String = "",
    val sampleRate: Int = 0,
    val bitDepth: Int = 0,
)

/** HTML 3300: `{ id: String(p.id), name: String(p.name), trackIds: [] }`. */
data class Playlist(
    val id: String,
    val name: String,
    val trackIds: List<String> = emptyList(),
)

/** HTML 4414-4415. */
const val RECENT_PLAYED_TTL_MS: Long = 60L * 60L * 1000L
const val RECENT_ADDED_TTL_MS: Long = 24L * 60L * 60L * 1000L

/** HTML 4416: isRecentlyPlayed(t, now). */
fun Track.isRecentlyPlayed(now: Long = System.currentTimeMillis()): Boolean =
    lastPlayedAt > 0 && (now - lastPlayedAt) < RECENT_PLAYED_TTL_MS

/** HTML 4419: isRecentlyAdded(t, now). */
fun Track.isRecentlyAdded(now: Long = System.currentTimeMillis()): Boolean =
    addedAt > 0 && (now - addedAt) < RECENT_ADDED_TTL_MS
