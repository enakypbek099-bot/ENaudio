package com.enplayer.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.enplayer.R
import com.enplayer.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

/** Кэш уменьшенных обложек: 269 треков с полноразмерными картинками в памяти держать нельзя. */
private object CoverCache {
    private val cache = object : LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    fun get(key: String): ImageBitmap? = cache.get(key)
    fun put(key: String, value: ImageBitmap) {
        cache.put(key, value)
    }
}

private fun openCover(context: Context, cover: String?): InputStream? =
    if (cover == null) {
        context.resources.openRawResource(R.drawable.default_cover)
    } else {
        Uri.parse(cover).path?.let { File(it) }?.takeIf { it.isFile }?.let { FileInputStream(it) }
    }

/** Читает размеры, затем декодирует с inSampleSize так, чтобы меньшая сторона была не меньше targetPx. */
private fun decodeCover(context: Context, cover: String?, targetPx: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    // При inJustDecodeBounds decodeStream возвращает null — результат здесь не проверяется.
    val boundsStream = openCover(context, cover) ?: return null
    boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= targetPx) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return openCover(context, cover)?.use { BitmapFactory.decodeStream(it, null, opts) }
}

/**
 * HTML: `<img src="${t.cover}" class="object-cover bg-black">`.
 * Своя обложка берётся из файла (embedded art из тегов), иначе оригинальная DEFAULT_COVER из HTML
 * (res/drawable-nodpi/default_cover.jpg, байты извлечены из ENplayer.html строка 1641).
 */
@Composable
fun CoverImage(
    cover: String,
    hasCustomCover: Boolean,
    modifier: Modifier = Modifier,
    targetPx: Int = 192,
) {
    val context = LocalContext.current.applicationContext
    val custom = hasCustomCover && cover.isNotEmpty()
    val key = (if (custom) cover else "default") + "@" + targetPx
    // remember(key): при смене трека старая картинка не должна оставаться на экране.
    var bitmap by remember(key) { mutableStateOf<ImageBitmap?>(CoverCache.get(key)) }
    LaunchedEffect(key) {
        if (bitmap != null) return@LaunchedEffect
        val decoded = withContext(Dispatchers.IO) {
            // Если файл обложки не читается, остаётся оригинальная заглушка, а не пустой квадрат.
            (if (custom) decodeCover(context, cover, targetPx) else null)
                ?: decodeCover(context, null, targetPx)
        }
        bitmap = decoded?.asImageBitmap()?.also { CoverCache.put(key, it) }
    }
    Box(modifier.background(Color.Black)) {
        bitmap?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

/** Обложка трека. */
@Composable
fun CoverImage(track: Track, modifier: Modifier = Modifier, targetPx: Int = 192) =
    CoverImage(track.cover, track.hasCustomCover, modifier, targetPx)
