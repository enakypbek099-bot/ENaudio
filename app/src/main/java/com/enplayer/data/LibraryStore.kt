package com.enplayer.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private const val TAG = "ENstore"

internal class SavedLibrary(val tracks: List<Track>, val queueIds: List<String>)

/** Список треков между запусками: filesDir/library.json. Сами аудиофайлы не копируются. */
internal class LibraryStore(context: Context) {
    private val source = File(context.filesDir, "library.json")
    private val file = AtomicFile(source)

    fun load(): SavedLibrary {
        val empty = SavedLibrary(emptyList(), emptyList())
        return try {
            val root = JSONObject(String(file.readFully(), Charsets.UTF_8))
            val items = root.getJSONArray("tracks")
            val queue = root.getJSONArray("queue")
            SavedLibrary(
                List(items.length()) { toTrack(items.getJSONObject(it)) },
                List(queue.length()) { queue.getString(it) },
            )
        } catch (e: java.io.FileNotFoundException) {
            empty
        } catch (e: Exception) {
            // Повреждённый файл сохраняется в копию, а не затирается.
            Log.e(TAG, "load", e)
            source.copyTo(File(source.path + ".bad"), overwrite = true)
            empty
        }
    }

    @Synchronized
    fun save(tracks: List<Track>, queueIds: List<String>) {
        val root = JSONObject()
            .put("tracks", JSONArray().also { a -> tracks.forEach { a.put(toJson(it)) } })
            .put("queue", JSONArray(queueIds))
        var out: java.io.FileOutputStream? = null
        try {
            out = file.startWrite()
            out.write(root.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(out)
        } catch (e: Exception) {
            Log.e(TAG, "save", e)
            out?.let { file.failWrite(it) }
        }
    }

    private fun toJson(t: Track) = JSONObject()
        .put("id", t.id).put("title", t.title).put("artist", t.artist).put("album", t.album)
        .put("genre", t.genre).put("year", t.year).put("composer", t.composer).put("folder", t.folder)
        .put("duration", t.duration).put("cover", t.cover).put("hasCustomCover", t.hasCustomCover)
        .put("url", t.url).put("lyrics", t.lyrics).put("syncedLyrics", t.syncedLyrics)
        .put("addedAt", t.addedAt).put("lastPlayedAt", t.lastPlayedAt).put("playCount", t.playCount)
        .put("like", t.likeStatus.name).put("format", t.format)
        .put("sampleRate", t.sampleRate).put("bitDepth", t.bitDepth)

    private fun toTrack(o: JSONObject) = Track(
        id = o.getString("id"),
        title = o.getString("title"),
        artist = o.getString("artist"),
        album = o.getString("album"),
        genre = o.getString("genre"),
        year = o.getString("year"),
        composer = o.getString("composer"),
        folder = o.getString("folder"),
        duration = o.getDouble("duration"),
        cover = o.getString("cover"),
        hasCustomCover = o.getBoolean("hasCustomCover"),
        url = o.getString("url"),
        lyrics = o.getString("lyrics"),
        syncedLyrics = o.getString("syncedLyrics"),
        addedAt = o.getLong("addedAt"),
        lastPlayedAt = o.getLong("lastPlayedAt"),
        playCount = o.getInt("playCount"),
        likeStatus = LikeStatus.entries.find { it.name == o.getString("like") } ?: LikeStatus.None,
        format = o.getString("format"),
        sampleRate = o.getInt("sampleRate"),
        bitDepth = o.getInt("bitDepth"),
    )
}
