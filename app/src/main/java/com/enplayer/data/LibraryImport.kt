package com.enplayer.data

import android.app.Application
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Выбранный через SAF аудиофайл. folder: "" для отдельных файлов, иначе "Корень/подпапка". */
internal class AudioSource(val uri: Uri, val name: String, val folder: String)

private val AUDIO_EXTENSION = Regex("\\.(mp3|wav|ogg|m4a|flac|aac|webm)$", RegexOption.IGNORE_CASE)

/** HTML handleFiles(): MIME audio/ или известное расширение. Плейлисты .m3u треками не считаются. */
internal fun isAudioFile(name: String, mime: String?): Boolean {
    if (mime != null && mime.contains("mpegurl", ignoreCase = true)) return false
    return mime?.startsWith("audio/") == true || AUDIO_EXTENSION.containsMatchIn(name)
}

/** HTML handleFiles(): «Артист - Название» из имени файла. Возвращает (artist, title). */
internal fun fallbackFromName(name: String): Pair<String, String> {
    val clean = name.replace(Regex("\\.[^/.]+$"), "").replace('_', ' ').trim()
    if (clean.contains(" - ")) {
        val parts = clean.split(" - ")
        return parts[0].trim().ifEmpty { "Неизвестный артист" } to
            parts.drop(1).joinToString(" - ").trim().ifEmpty { "Без названия" }
    }
    return "Неизвестный артист" to clean.ifEmpty { "Без названия" }
}

/**
 * HTML decodeTextBytes(): ID3-кодировка 0 читается как windows-1251.
 * MediaMetadataRetriever может отдать такие байты как Latin-1 ("Êèíî" вместо "Кино").
 * Исправляется только явный случай: 3+ таких буквы подряд либо ни одной ASCII-буквы.
 */
internal fun fixCp1251(value: String): String {
    if (value.any { it.code > 0xFF }) return value
    var high = 0
    var run = 0
    var maxRun = 0
    var ascii = 0
    for (c in value) {
        if (c.code >= 0xC0 || c.code == 0xA8 || c.code == 0xB8) {
            high++
            run++
            maxRun = maxOf(maxRun, run)
        } else {
            run = 0
            if (c in 'a'..'z' || c in 'A'..'Z') ascii++
        }
    }
    val broken = maxRun >= 3 || (ascii == 0 && high >= 2)
    if (!broken) return value
    return String(value.toByteArray(Charsets.ISO_8859_1), charset("windows-1251"))
}

internal class AudioHeader(val format: String, val sampleRate: Int = 0, val bitDepth: Int = 0)

/** HTML readAudioMeta()/parseFLACMeta(): формат по сигнатуре; частота и разрядность для FLAC и WAV. */
internal fun parseHeader(b: ByteArray, size: Int, fileName: String): AudioHeader {
    fun u(i: Int) = b[i].toInt() and 0xFF
    fun ascii(from: Int, text: String) =
        size >= from + text.length && text.indices.all { u(from + it) == text[it].code }

    return when {
        ascii(0, "fLaC") -> if (size >= 22 && (u(4) and 0x7F) == 0) {
            AudioHeader(
                "FLAC",
                sampleRate = (u(18) shl 12) or (u(19) shl 4) or (u(20) shr 4),
                bitDepth = (((u(20) and 0x01) shl 4) or (u(21) shr 4)) + 1,
            )
        } else AudioHeader("FLAC")
        ascii(0, "ID3") -> AudioHeader("MP3")
        ascii(4, "ftyp") -> AudioHeader("M4A")
        size > 35 && ascii(0, "RIFF") && ascii(8, "WAVE") -> AudioHeader(
            "WAV",
            sampleRate = u(24) or (u(25) shl 8) or (u(26) shl 16) or (u(27) shl 24),
            bitDepth = u(34) or (u(35) shl 8),
        )
        else -> AudioHeader(fileName.substringAfterLast('.', "").uppercase())
    }
}

private fun listFiles(context: Context, uris: List<Uri>): List<AudioSource> = uris.mapNotNull { uri ->
    val name = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment.orEmpty()
    val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
    if (isAudioFile(name, mime)) AudioSource(uri, name, "") else null
}

/** Аналог webkitdirectory: рекурсивный обход выбранной папки. */
private fun listTree(context: Context, tree: Uri): List<AudioSource> {
    val resolver = context.contentResolver
    val rootId = DocumentsContract.getTreeDocumentId(tree)
    val rootName = runCatching {
        resolver.query(
            DocumentsContract.buildDocumentUriUsingTree(tree, rootId),
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull() ?: rootId.substringAfterLast(':').substringAfterLast('/')

    val result = mutableListOf<AudioSource>()
    val pending = ArrayDeque(listOf(rootId to rootName))
    val visited = mutableSetOf(rootId)
    while (pending.isNotEmpty()) {
        val (dirId, path) = pending.removeFirst()
        // Недоступная подпапка пропускается, остальные читаются дальше.
        runCatching {
            resolver.query(
                DocumentsContract.buildChildDocumentsUriUsingTree(tree, dirId),
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                ),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2)
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (visited.add(id)) pending.add(id to "$path/$name")
                    } else if (isAudioFile(name, mime)) {
                        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                        result.add(AudioSource(uri, name, path))
                    }
                }
            }
        }
    }
    return result
}

private fun readHeader(context: Context, source: AudioSource): AudioHeader {
    val buffer = ByteArray(44)
    var size = 0
    runCatching {
        context.contentResolver.openInputStream(source.uri)?.use { input ->
            while (size < buffer.size) {
                val n = input.read(buffer, size, buffer.size - size)
                if (n <= 0) break
                size += n
            }
        }
    }
    return parseHeader(buffer, size, source.name)
}

private fun readTrack(context: Context, source: AudioSource, id: String, addedAt: Long): Track {
    val (fallbackArtist, fallbackTitle) = fallbackFromName(source.name)
    val header = readHeader(context, source)
    var track = Track(
        id = id,
        title = fallbackTitle,
        artist = fallbackArtist,
        folder = source.folder,
        cover = "",
        url = source.uri.toString(),
        addedAt = addedAt,
        format = header.format,
        sampleRate = header.sampleRate,
        bitDepth = header.bitDepth,
    )

    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(context, source.uri)
        fun tag(key: Int): String? = retriever.extractMetadata(key)
            ?.replace("\u0000", "")?.trim()?.takeIf { it.isNotEmpty() }
            ?.let(::fixCp1251)

        val genre = tag(MediaMetadataRetriever.METADATA_KEY_GENRE)
            ?.replace(Regex("^\\(\\d+\\)"), "")?.trim()?.takeIf { it.isNotEmpty() }
        val year = (tag(MediaMetadataRetriever.METADATA_KEY_YEAR)
            ?: tag(MediaMetadataRetriever.METADATA_KEY_DATE))?.take(4)
        val millis = tag(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L

        track = track.copy(
            title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: track.title,
            artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: track.artist,
            album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: track.album,
            genre = genre ?: track.genre,
            year = year ?: track.year,
            composer = tag(MediaMetadataRetriever.METADATA_KEY_COMPOSER) ?: track.composer,
            duration = millis / 1000.0,
        )

        // Обложка пишется в кэш: держать байты всех обложек в памяти нельзя.
        retriever.embeddedPicture?.let { bytes ->
            val dir = File(context.cacheDir, "covers").apply { mkdirs() }
            val file = File(dir, id)
            file.writeBytes(bytes)
            track = track.copy(cover = Uri.fromFile(file).toString(), hasCustomCover = true)
        }
    } catch (e: Exception) {
        // Как в HTML: если теги не читаются, трек остаётся с данными из имени файла.
    } finally {
        runCatching { retriever.release() }
    }
    return track
}

/**
 * Библиотека на время жизни приложения. Как и в HTML, треки между запусками не сохраняются.
 * ViewModel сохраняет список и идущий импорт при пересоздании Activity.
 */
class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    var tracks by mutableStateOf<List<Track>>(emptyList())
        private set
    var queueIds by mutableStateOf<List<String>>(emptyList())
        private set

    private var nextId = 0

    init {
        // Обложки прошлого запуска больше не нужны.
        runCatching { File(application.cacheDir, "covers").deleteRecursively() }
    }

    fun importFiles(uris: List<Uri>) {
        if (uris.isNotEmpty()) import { listFiles(it, uris) }
    }

    fun importFolder(tree: Uri?) {
        if (tree != null) import { listTree(it, tree) }
    }

    private fun import(list: (Context) -> List<AudioSource>) {
        val context: Context = getApplication<Application>()
        viewModelScope.launch {
            val batch = runCatching {
                val sources = withContext(Dispatchers.IO) { list(context) }
                // Номера выдаются на главном потоке, поэтому два импорта не пересекаются.
                val first = nextId
                nextId += sources.size
                val now = System.currentTimeMillis()
                withContext(Dispatchers.IO) {
                    sources.mapIndexed { i, source ->
                        ensureActive()
                        readTrack(context, source, "trk-$now-${first + i}", now - i)
                    }
                }
            }.getOrNull()

            val message = when {
                batch == null -> "Не удалось прочитать файлы"
                batch.isEmpty() -> "Выберите аудиофайл (MP3, WAV, OGG, M4A)"
                else -> {
                    // HTML: tracks.unshift(item) по одному, queueIds.push(id).
                    tracks = batch.asReversed().toList() + tracks
                    queueIds = queueIds + batch.map { it.id }
                    if (batch.size == 1) "Трек добавлен" else "Добавлено: ${batch.size}"
                }
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
}
