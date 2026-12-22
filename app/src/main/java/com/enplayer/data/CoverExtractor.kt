package com.enplayer.data

import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.InputStream

private const val MAX_BLOCK = 20 * 1024 * 1024

/**
 * Запасное чтение обложки, когда MediaMetadataRetriever её не находит:
 * ID3 (MP3), чанк «id3 » внутри WAV, блок PICTURE во FLAC.
 */
internal fun readCoverFallback(context: Context, uri: Uri): ByteArray? = try {
    context.contentResolver.openInputStream(uri)?.use { raw ->
        val input = DataInputStream(raw.buffered())
        val head = input.bytes(4)
        when (String(head, Charsets.ISO_8859_1)) {
            "RIFF" -> fromWav(input)
            "fLaC" -> fromFlac(input)
            else -> if (String(head, 0, 3, Charsets.ISO_8859_1) == "ID3") fromId3(input, head[3].toInt()) else null
        }
    }
} catch (e: Exception) {
    // Конец файла или повреждённый тег: остаётся обложка по умолчанию.
    Log.w("ENcover", "fallback: $uri", e)
    null
}

private fun DataInputStream.bytes(n: Int) = ByteArray(n).also { readFully(it) }

private fun InputStream.skipFully(n: Long) {
    var left = n
    while (left > 0) {
        val skipped = skip(left)
        if (skipped > 0) {
            left -= skipped
        } else {
            if (read() < 0) return
            left--
        }
    }
}

private fun int(b: ByteArray, at: Int, count: Int, bits: Int = 8): Int {
    var value = 0
    for (i in at until at + count) value = (value shl bits) or (b[i].toInt() and 0xFF)
    return value
}

private fun fromWav(input: DataInputStream): ByteArray? {
    input.bytes(8) // размер и «WAVE»
    while (true) {
        val h = input.bytes(8)
        val id = String(h, 0, 4, Charsets.ISO_8859_1)
        // Размеры в RIFF записаны от младшего байта.
        val size = int(byteArrayOf(h[7], h[6], h[5], h[4]), 0, 4).toLong() and 0xFFFFFFFFL
        if (id.equals("id3 ", ignoreCase = true)) {
            val head = input.bytes(4)
            return if (String(head, 0, 3, Charsets.ISO_8859_1) == "ID3") fromId3(input, head[3].toInt()) else null
        }
        input.skipFully(size + (size and 1))
    }
}

private fun fromFlac(input: DataInputStream): ByteArray? {
    while (true) {
        val h = input.bytes(4)
        val last = h[0].toInt() and 0x80 != 0
        val type = h[0].toInt() and 0x7F
        val size = int(h, 1, 3)
        if (type == 6 && size in 1..MAX_BLOCK) {
            input.readInt()
            input.skipFully(input.readInt().toLong()) // mime
            input.skipFully(input.readInt().toLong()) // описание
            input.skipFully(16)
            val length = input.readInt()
            return if (length in 1..MAX_BLOCK) input.bytes(length) else null
        }
        if (last) return null
        input.skipFully(size.toLong())
    }
}

/** Убирает вставки 00 после FF (ID3 unsynchronisation). */
private fun resync(data: ByteArray): ByteArray {
    val out = ByteArrayOutputStream(data.size)
    var previous = 0
    for (b in data) {
        val v = b.toInt() and 0xFF
        if (!(previous == 0xFF && v == 0)) out.write(v)
        previous = v
    }
    return out.toByteArray()
}

private fun fromId3(input: DataInputStream, version: Int): ByteArray? {
    val rest = input.bytes(6) // ревизия, флаги, размер
    val flags = rest[1].toInt()
    val size = int(rest, 2, 4, 7)
    if (size !in 1..MAX_BLOCK) return null
    var tag = input.bytes(size)
    if (flags and 0x80 != 0 && version < 4) tag = resync(tag)

    var pos = 0
    if (flags and 0x40 != 0 && version >= 3) {
        pos = if (version == 4) int(tag, 0, 4, 7) else int(tag, 0, 4) + 4
    }
    val idSize = if (version == 2) 3 else 4
    val headerSize = if (version == 2) 6 else 10
    while (pos + headerSize <= tag.size && tag[pos].toInt() != 0) {
        val id = String(tag, pos, idSize, Charsets.ISO_8859_1)
        val length = when (version) {
            2 -> int(tag, pos + 3, 3)
            4 -> int(tag, pos + 4, 4, 7)
            else -> int(tag, pos + 4, 4)
        }
        val start = pos + headerSize
        if (length <= 0 || start + length > tag.size) return null
        if (id == "APIC" || id == "PIC") {
            var frame = tag.copyOfRange(start, start + length)
            if (version == 4) {
                val format = tag[pos + 9].toInt()
                if (format and 0x01 != 0) frame = frame.copyOfRange(4, frame.size)
                if (format and 0x02 != 0 || flags and 0x80 != 0) frame = resync(frame)
            }
            return picture(frame, version)
        }
        pos = start + length
    }
    return null
}

private fun picture(f: ByteArray, version: Int): ByteArray? {
    val encoding = f[0].toInt()
    var p = 1
    if (version == 2) {
        p += 3 // «JPG» / «PNG»
    } else {
        while (f[p].toInt() != 0) p++ // mime
        p++
    }
    p++ // тип картинки
    if (encoding == 1 || encoding == 2) {
        while (f[p].toInt() != 0 || f[p + 1].toInt() != 0) p += 2
        p += 2
    } else {
        while (f[p].toInt() != 0) p++
        p++
    }
    return if (p < f.size) f.copyOfRange(p, f.size) else null
}
