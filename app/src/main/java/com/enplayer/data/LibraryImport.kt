package com.enplayer.data

import android.app.Application
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Выбранный через SAF аудиофайл. folder: "" для отдельных файлов, иначе "Корень/подпапка". */
internal class AudioSource(val uri: Uri, val name: String, val folder: String)

/** Метка сборки в отчёте: по ней видно, что на устройстве установлен именно этот код. */
private const val IMPORT_BUILD = "9.0"

/** Сколько файлов читается параллельно; после каждой пачки список треков обновляется. */
private const val READ_BATCH = 4
private const val TAG = "ENimport"
private const val MAX_REPORT_LINES = 30

/** Все ошибки импорта: в Logcat целиком, в отчёт на экране первые MAX_REPORT_LINES. */
internal class ImportLog {
    private val lines = mutableListOf<String>()
    var errors = 0
        private set
    var skipped = 0
        private set

    @Synchronized
    fun error(step: String, name: String, e: Throwable? = null) {
        errors++
        val reason = if (e == null) "нет данных" else "${e.javaClass.simpleName}: ${e.message}"
        Log.e(TAG, "$step: $name: $reason", e)
        add("ОШИБКА $step: $name ($reason)")
    }

    @Synchronized
    fun skip(name: String, mime: String?) {
        skipped++
        Log.w(TAG, "not audio: $name, mime=$mime")
        add("Пропущен, не аудио: $name (тип $mime)")
    }

    private fun add(line: String) {
        if (lines.size < MAX_REPORT_LINES) lines.add(line)
    }

    @Synchronized
    fun details(): String = lines.joinToString("\n")
}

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

private fun listFiles(context: Context, uris: List<Uri>, log: ImportLog): List<AudioSource> =
    uris.mapNotNull { uri ->
        var name = uri.lastPathSegment.orEmpty()
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0)?.let { name = it } }
                ?: log.error("имя файла", name)
        } catch (e: Exception) {
            log.error("имя файла", name, e)
        }
        val mime = try {
            context.contentResolver.getType(uri)
        } catch (e: Exception) {
            log.error("тип файла", name, e)
            null
        }
        if (isAudioFile(name, mime)) {
            AudioSource(uri, name, "")
        } else {
            log.skip(name, mime)
            null
        }
    }

/** Аналог webkitdirectory: рекурсивный обход выбранной папки. */
private fun listTree(context: Context, tree: Uri, log: ImportLog): List<AudioSource> {
    val resolver = context.contentResolver
    val rootId = DocumentsContract.getTreeDocumentId(tree)
    val rootName = try {
        resolver.query(
            DocumentsContract.buildDocumentUriUsingTree(tree, rootId),
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    } catch (e: Exception) {
        log.error("имя папки", rootId, e)
        null
    } ?: rootId.substringAfterLast(':').substringAfterLast('/')

    val result = mutableListOf<AudioSource>()
    val pending = ArrayDeque(listOf(rootId to rootName))
    val visited = mutableSetOf(rootId)
    while (pending.isNotEmpty()) {
        val (dirId, path) = pending.removeFirst()
        // Недоступная подпапка пропускается, остальные читаются дальше.
        try {
            val cursor = resolver.query(
                DocumentsContract.buildChildDocumentsUriUsingTree(tree, dirId),
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                ),
                null, null, null,
            )
            if (cursor == null) log.error("чтение папки", path)
            cursor?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2)
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (visited.add(id)) pending.add(id to "$path/$name")
                    } else if (isAudioFile(name, mime)) {
                        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                        result.add(AudioSource(uri, name, path))
                    } else {
                        log.skip(name, mime)
                    }
                }
            }
        } catch (e: Exception) {
            log.error("чтение папки", path, e)
        }
    }
    return result
}

private fun readHeader(context: Context, source: AudioSource, log: ImportLog): AudioHeader {
    val buffer = ByteArray(44)
    var size = 0
    try {
        val stream = context.contentResolver.openInputStream(source.uri)
        if (stream == null) log.error("открытие файла", source.name)
        stream?.use { input ->
            while (size < buffer.size) {
                val n = input.read(buffer, size, buffer.size - size)
                if (n <= 0) break
                size += n
            }
        }
    } catch (e: Exception) {
        log.error("открытие файла", source.name, e)
    }
    return parseHeader(buffer, size, source.name)
}

private fun readTrack(
    context: Context,
    source: AudioSource,
    id: String,
    addedAt: Long,
    log: ImportLog,
): Track {
    val (fallbackArtist, fallbackTitle) = fallbackFromName(source.name)
    val header = readHeader(context, source, log)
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
        retriever.embeddedPicture?.let { track = saveCover(context, track, it) }
    } catch (e: Exception) {
        // Как в HTML: если теги не читаются, трек остаётся с данными из имени файла.
        log.error("теги", source.name, e)
    } finally {
        try {
            retriever.release()
        } catch (e: Exception) {
            Log.w(TAG, "release: ${source.name}", e)
        }
    }
    if (!track.hasCustomCover) {
        readCoverFallback(context, source.uri)?.let {
            try {
                track = saveCover(context, track, it)
            } catch (e: Exception) {
                log.error("обложка", source.name, e)
            }
        }
    }
    return track
}

/** Обложка пишется в filesDir: кэш система может очистить. */
private fun saveCover(context: Context, track: Track, bytes: ByteArray): Track {
    val file = File(File(context.filesDir, "covers").apply { mkdirs() }, track.id)
    file.writeBytes(bytes)
    return track.copy(cover = Uri.fromFile(file).toString(), hasCustomCover = true)
}

/** Реальный прогресс импорта для оверлея сканирования (HTML #scanOverlay). */
class ScanState(val percent: Int, val status: String)

/**
 * Библиотека приложения. Список треков, очередь и оценки сохраняются между запусками (LibraryStore).
 * ViewModel сохраняет список и идущий импорт при пересоздании Activity.
 */
class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    var tracks by mutableStateOf<List<Track>>(emptyList())
        private set
    var queueIds by mutableStateOf<List<String>>(emptyList())
        private set

    /** Идущий импорт: null — импорта нет. Проценты считаются по реально прочитанным файлам. */
    var scan by mutableStateOf<ScanState?>(null)
        private set

    /** Текст отчёта об ошибках импорта; null — отчёт закрыт. */
    var report by mutableStateOf<String?>(null)
        private set

    /** Тост для UI (HTML showToast); UI забирает через consumeToast(). */
    var pendingToast by mutableStateOf<String?>(null)
        private set

    private var nextId = 0
    private var importing = false

    private val store = LibraryStore(application)

    init {
        val saved = store.load()
        tracks = saved.tracks
        queueIds = saved.queueIds
        // Каждое изменение пишется на диск; частые изменения объединяются.
        viewModelScope.launch {
            snapshotFlow { tracks to queueIds }
                .drop(1)
                .conflate()
                .collect { (list, queue) ->
                    withContext(Dispatchers.IO) { store.save(list, queue) }
                    delay(500)
                }
        }
    }

    fun dismissReport() {
        report = null
    }

    fun consumeToast() {
        pendingToast = null
    }

    fun toast(message: String) {
        pendingToast = message
    }

    fun track(id: String): Track? = tracks.firstOrNull { it.id == id }

    /** HTML playTrack(): lastPlayedAt и playCount. */
    fun markPlayed(id: String) {
        val now = System.currentTimeMillis()
        tracks = tracks.map { if (it.id == id) it.copy(lastPlayedAt = now, playCount = it.playCount + 1) else it }
    }

    /** HTML probe.loadedmetadata: длительность, если импорт её не узнал. */
    fun updateDuration(id: String, seconds: Double) {
        if (!seconds.isFinite() || seconds <= 0) return
        val cur = track(id) ?: return
        if (cur.duration > 0) return
        tracks = tracks.map { if (it.id == id) it.copy(duration = seconds) else it }
    }

    /** HTML setLikeStatus(id, status): повторное нажатие снимает оценку. */
    fun setLikeStatus(id: String, status: LikeStatus) {
        val cur = track(id) ?: return
        val next = if (cur.likeStatus == status) LikeStatus.None else status
        tracks = tracks.map { if (it.id == id) it.copy(likeStatus = next) else it }
        toast(
            when (next) {
                LikeStatus.Like -> "Добавлено в «Понравилось»"
                LikeStatus.Dislike -> "Добавлено в «Не понравилось»"
                LikeStatus.None -> "Оценка снята"
            }
        )
    }

    /**
     * HTML deleteTrack(id): убирает трек из библиотеки и очереди. Файл на устройстве НЕ удаляется
     * (в HTML только revokeObjectURL). Кэш обложки чистится.
     */
    fun deleteTrack(id: String) {
        val removed = track(id) ?: return
        tracks = tracks.filter { it.id != id }
        queueIds = queueIds.filter { it != id }
        if (removed.hasCustomCover) {
            try {
                Uri.parse(removed.cover).path?.let { File(it).delete() }
            } catch (e: Exception) {
                Log.w(TAG, "cover delete: $id", e)
            }
        }
        toast("Трек удалён")
    }

    /** HTML menuAddQueueBtn: в очередь, если трека там ещё нет. */
    fun addToQueue(id: String) {
        if (id !in queueIds) queueIds = queueIds + id
        toast("Добавлено в очередь")
    }

    /** HTML coverFileInput: своя обложка из галереи. Новое имя файла, чтобы картинка обновилась. */
    /** Ручное изменение тегов; пустое поле получает значение по умолчанию. */
    fun updateTags(
        id: String, title: String, artist: String, album: String, genre: String, year: String, composer: String,
    ) {
        tracks = tracks.map {
            if (it.id != id) it else it.copy(
                title = title.trim().ifEmpty { "Без названия" },
                artist = artist.trim().ifEmpty { "Неизвестный артист" },
                album = album.trim().ifEmpty { "Неизвестный альбом" },
                genre = genre.trim().ifEmpty { "Без жанра" },
                year = year.trim().ifEmpty { "Неизвестный год" },
                composer = composer.trim().ifEmpty { "Неизвестный композитор" },
            )
        }
    }

    fun setCover(id: String, source: Uri) {
        val context: Context = getApplication<Application>()
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                try {
                    val dir = File(context.filesDir, "covers").apply { mkdirs() }
                    val file = File(dir, "$id-${System.currentTimeMillis()}")
                    context.contentResolver.openInputStream(source)?.use { input ->
                        file.outputStream().use { input.copyTo(it) }
                        Uri.fromFile(file).toString()
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "cover pick: $id", e)
                    null
                }
            } ?: return@launch toast("Не удалось открыть изображение")
            val old = track(id)
            if (old == null) {
                Uri.parse(saved).path?.let { File(it).delete() }
                return@launch
            }
            tracks = tracks.map { if (it.id == id) it.copy(cover = saved, hasCustomCover = true) else it }
            if (old.hasCustomCover) Uri.parse(old.cover).path?.let { File(it).delete() }
            toast("Обложка обновлена")
        }
    }

    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) {
            report = "Сборка $IMPORT_BUILD\nСистема не вернула ни одного файла (выбор отменён?)."
        } else {
            keepAccess(uris)
            import("файлы, получено URI: ${uris.size}") { context, log -> listFiles(context, uris, log) }
        }
    }

    fun importFolder(tree: Uri?) {
        if (tree == null) {
            report = "Сборка $IMPORT_BUILD\nСистема не вернула папку (выбор отменён?)."
        } else {
            keepAccess(listOf(tree))
            import("папка ${tree.lastPathSegment}") { context, log -> listTree(context, tree, log) }
        }
    }

    /** Сохраняет доступ к URI после перезапуска процесса. Не все провайдеры это разрешают. */
    private fun keepAccess(uris: List<Uri>) {
        val resolver = getApplication<Application>().contentResolver
        for (uri in uris) {
            try {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) {
                Log.w(TAG, "persistable permission: $uri", e)
            }
        }
    }

    private fun import(origin: String, list: (Context, ImportLog) -> List<AudioSource>) {
        if (importing) {
            pendingToast = "Импорт уже идёт"
            return
        }
        importing = true
        val context: Context = getApplication<Application>()
        val head = "Сборка $IMPORT_BUILD\nИсточник: $origin"
        scan = ScanState(0, "Проверка папок и аудиофайлов...")
        viewModelScope.launch {
            val log = ImportLog()
            var found = 0
            var added = 0
            var duplicates = 0
            try {
                val all = withContext(Dispatchers.IO) { list(context, log) }
                // Уже добавленные файлы не дублируются.
                val known = tracks.mapTo(HashSet()) { it.url }
                val sources = all.filter { it.uri.toString() !in known }
                duplicates = all.size - sources.size
                found = sources.size
                val first = nextId
                nextId += found
                val now = System.currentTimeMillis()
                var done = 0
                // Пачками по READ_BATCH: после каждой пачки треки сразу видны в библиотеке.
                for (chunk in sources.withIndex().chunked(READ_BATCH)) {
                    val batch = coroutineScope {
                        chunk.map { (i, source) ->
                            async(Dispatchers.IO) {
                                try {
                                    readTrack(context, source, "trk-$now-${first + i}", now - i, log)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Throwable) {
                                    // Один сбойный файл не отменяет остальные.
                                    log.error("импорт", source.name, e)
                                    null
                                }
                            }
                        }.awaitAll().filterNotNull()
                    }
                    done += chunk.size
                    added += batch.size
                    // HTML: tracks.unshift(item) по одному, queueIds.push(id).
                    tracks = batch.asReversed() + tracks
                    queueIds = queueIds + batch.map { it.id }
                    scan = ScanState(
                        if (found > 0) done * 100 / found else 100,
                        "Обработка тегов ($done из $found)...",
                    )
                }
                scan = ScanState(100, "Готово!")
            } catch (e: CancellationException) {
                scan = null
                importing = false
                throw e
            } catch (e: Throwable) {
                log.error("импорт", origin, e)
            }

            scan = null
            importing = false
            if (added > 0) {
                pendingToast = if (added == 1) "Трек добавлен" else "Добавлено: $added"
            }
            // Ошибки не скрываются. Не-аудио файлы (картинки, .m3u) ошибкой не считаются.
            if (added == 0 && duplicates > 0) pendingToast = "Эти треки уже есть в библиотеке"
            if (log.errors > 0 || (added == 0 && duplicates == 0)) {
                report = "$head\nНайдено аудио: $found\nДобавлено: $added\n" +
                    "Всего в библиотеке: ${tracks.size}\n" +
                    "Пропущено: ${log.skipped}\nОшибок: ${log.errors}\n${log.details()}"
            }
        }
    }
}
