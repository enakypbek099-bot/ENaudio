package com.enplayer.ui.player

import android.app.Application
import kotlin.math.cos
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.Typeface
import com.enplayer.player.VocalProcessor
import com.enplayer.player.BeatMeter
import kotlin.math.tan
import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.enplayer.data.LibraryViewModel
import com.enplayer.data.LikeStatus
import com.enplayer.data.Playlist
import com.enplayer.data.Track
import com.enplayer.ui.components.CoverImage
import com.enplayer.ui.icons.EnIcons
import com.enplayer.ui.icons.HtmlSvgIcon
import com.enplayer.ui.icons.SvgIcon
import com.enplayer.ui.icons.SvgNode
import com.enplayer.ui.icons.libTileGlass
import com.enplayer.ui.library.enSurface
import com.enplayer.ui.library.formatTime
import com.enplayer.ui.theme.EnColors
import com.enplayer.ui.theme.EnFont
import com.enplayer.ui.theme.EnStyle
import com.enplayer.ui.theme.LocalEnPalette
import com.enplayer.ui.theme.hudFrame
import java.io.DataInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element

/* ---------- Текст песни: HTML #npLyricsStage и #lyricsSheet ---------- */

private class LyricWord(val start: Double, val end: Double, val text: String)

private class LyricLine(val time: Double, val end: Double?, val text: String, val words: List<LyricWord>?)

private val TimeTag = Regex("""\[\d{1,2}:\d{2}(?:\.\d{1,3})?]|<\d{1,2}:\d{2}(?:\.\d{1,3})?>""")
private val MetaTag = Regex(
    """\[\s*(?:ti|ar|al|by|au|re|ve|la|id|length|offset|tool|source|encoding|title|artist|album|author)\s*:[^\]]*]""",
    RegexOption.IGNORE_CASE,
)
// HTML cleanLyricText(): заголовки частей (казахские слова записаны кодами символов).
private const val KK_PARTS =
    "\u0448\u0443\u043C\u0430\u049B|\u049B\u0430\u0439\u044B\u0440\u043C\u0430(?:\u0441\u044B)?|\u049B\u043E\u0440\u044B\u0442\u044B\u043D\u0434\u044B|\u043A\u0456\u0440\u0456\u0441\u043F\u0435"
private const val KK_MORE =
    "\u049B\u0430\u0439\u0442\u0430\u043B\u0430\u0443|\u043A\u04E9\u043F\u0456\u0440|\u0430\u0440\u0430\u043B\u044B\u049B|\u0436\u04B1\u043C\u0441\u0430\u049B|\u0432\u043E\u043A\u0430\u043B"

private val UnknownMetaLine = Regex("""^\s*\[[a-z]{1,14}\s*:[^\]]*]\s*$""", RegexOption.IGNORE_CASE)
private val SectionBracket = Regex(
    """^\s*[\[(\{]\s*(?:verse|chorus|bridge|intro|outro|pre-?chorus|post-?chorus|hook|ref|refrain|interlude|instrumental|solo|break|ad-?lib|куплет|припев|пост-?припев|пред-?припев|проигрыш|вступление|бридж|аутро|интро|соло|инструментал|""" +
        KK_PARTS + "|" + KK_MORE + """)[^\])\}]*[\])\}]\s*$""",
    RegexOption.IGNORE_CASE,
)
private val SectionPlain = Regex(
    """^\s*(?:verse|chorus|bridge|intro|outro|pre-?chorus|hook|куплет|припев|проигрыш|вступление|бридж|аутро|интро|""" +
        KK_PARTS + """)\s*\d*\s*[:\-.]?\s*$""",
    RegexOption.IGNORE_CASE,
)
private val VoiceMarker = Regex(
    """(?:^|\s)[\[(\{]?\s*(?:v\d{1,4}|bg)\s*[:\-)]?\s*[\])\}]?(?=\s|$)""", RegexOption.IGNORE_CASE,
)
private val LeadingVoice = Regex("""^\s*(?:v\d+[:.)\s-]*|\d+\s*[).]\s*)""", RegexOption.IGNORE_CASE)
private val WordVoice = Regex("""^\s*[\[(\{]?v\d{1,4}\s*[:.)\]\}-]+""", RegexOption.IGNORE_CASE)
/** Метка "v1:" в любом месте строки (в переводе бывает кириллицей). */
private val AnyVoice = Regex("""(?<![\p{L}\p{N}])[\[(]?(?:v|в)\d{1,4}\s*[:：][\])]?\s*""", RegexOption.IGNORE_CASE)
private val Invisible = Regex("""[\uFEFF\u200B\u200C\u200D\u2060]""")
private val SourceCredit = Regex("""\(\s*source\s*:[^)]*\)""", RegexOption.IGNORE_CASE)

/** "is n't" -> "isn't", "I 'm" -> "I'm". */
private val SplitContraction = Regex("""([A-Za-z]) (?=(?:n['’]t|['’](?:s|re|ll|ve|d|m))(?![\p{L}'’]))""", RegexOption.IGNORE_CASE)
private val ContractionTail = Regex("""^(?:n['’]t|['’](?:s|re|ll|ve|d|m))(?![\p{L}'’]).*""", RegexOption.IGNORE_CASE)

/** HTML cleanLyricText(). */
private fun cleanLyric(line: String): String {
    var s = line.replace(Invisible, "").replace(TimeTag, "").replace(MetaTag, "").replace(AnyVoice, "")
    if (UnknownMetaLine.containsMatchIn(s)) return ""
    s = s.replace(SectionBracket, "").replace(SectionPlain, "")
    s = s.replace(VoiceMarker, " ").trim().replace(LeadingVoice, "")
    s = s.replace(SourceCredit, "")
    return s.replace(Regex("""\s{2,}"""), " ").replace(SplitContraction, "$1").trim()
}

/**
 * Убирает метки голосов из слов и расставляет пробелы так, как они стоят в источнике,
 * чтобы слоги не разрывались. Пробел хранится в конце слова.
 */
private fun spacedWords(source: List<LyricWord>): List<LyricWord> {
    // Пробел отдельным фрагментом переносится в конец предыдущего слова.
    val raw = mutableListOf<LyricWord>()
    source.forEach { w ->
        val text = w.text.replace(Invisible, "").replace(AnyVoice, "")
        if (text.isNotBlank()) {
            raw += LyricWord(w.start, w.end, text)
        } else if (text.isNotEmpty() && raw.isNotEmpty()) {
            val last = raw.removeAt(raw.lastIndex)
            raw += LyricWord(last.start, last.end, last.text.trimEnd() + " ")
        }
    }
    val sourceHasSpaces = raw.indices.any { i ->
        i < raw.lastIndex && (raw[i].text.lastOrNull()?.isWhitespace() == true ||
            raw[i + 1].text.firstOrNull()?.isWhitespace() == true)
    }
    val kept = mutableListOf<Pair<LyricWord, Boolean>>()
    raw.forEachIndexed { i, w ->
        val spaceAfter = w.text.lastOrNull()?.isWhitespace() == true ||
            raw.getOrNull(i + 1)?.text?.firstOrNull()?.isWhitespace() == true
        var core = w.text.trim().replace(WordVoice, "").replace(VoiceMarker, "").trim()
        if (kept.isEmpty()) core = core.trimStart(':', '-', ')', ']', ' ')
        if (core.isNotEmpty()) kept += LyricWord(w.start, w.end, core) to spaceAfter
    }
    return kept.mapIndexed { i, (w, spaceAfter) ->
        val next = kept.getOrNull(i + 1)?.first?.text
        val space = next != null && !ContractionTail.matches(next) && (spaceAfter || !sourceHasSpaces)
        LyricWord(w.start, w.end, if (space) w.text + " " else w.text)
    }
}

private fun joinedText(words: List<LyricWord>): String = words.joinToString("") { it.text }.trim()

private fun lrcSeconds(min: String, sec: String, frac: String): Double =
    min.toInt() * 60 + sec.toInt() + if (frac.isEmpty()) 0.0 else frac.padEnd(3, '0').toInt() / 1000.0

private fun ttmlTime(value: String): Double? {
    val s = value.trim()
    if (s.isEmpty()) return null
    if (s.endsWith("s")) return s.dropLast(1).toDoubleOrNull()
    val parts = s.split(":").map { it.toDoubleOrNull() ?: return null }
    return if (parts.size > 3) null else parts.fold(0.0) { acc, v -> acc * 60 + v }
}

/** HTML parseTTML(). */
private fun parseTtml(xml: String): List<LyricLine> = try {
    val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.byteInputStream())
    val ps = doc.getElementsByTagName("p")
    (0 until ps.length).mapNotNull { i ->
        val p = ps.item(i) as Element
        val begin = ttmlTime(p.getAttribute("begin")) ?: return@mapNotNull null
        val end = ttmlTime(p.getAttribute("end"))
        val words = mutableListOf<LyricWord>()
        val text = StringBuilder()
        for (n in 0 until p.childNodes.length) {
            val node = p.childNodes.item(n)
            if (node is Element && node.tagName.substringAfter(':') == "span") {
                val role = node.getAttribute("ttm:role").ifEmpty { node.getAttribute("role") }
                if (role == "x-translation" || role == "x-roman" || role == "x-bg") continue
                val word = node.textContent.orEmpty()
                val from = ttmlTime(node.getAttribute("begin"))
                val to = ttmlTime(node.getAttribute("end"))
                if (word.isNotEmpty()) {
                    words += LyricWord(from ?: begin, to ?: end ?: ((from ?: begin) + 0.45), word.replace(Regex("""\s+"""), " "))
                }
                text.append(word)
            } else if (node.nodeType == org.w3c.dom.Node.TEXT_NODE) {
                val gap = node.nodeValue.orEmpty()
                text.append(gap)
                if (words.isNotEmpty() && gap.firstOrNull()?.isWhitespace() == true) {
                    val last = words.removeAt(words.lastIndex)
                    words += LyricWord(last.start, last.end, last.text.trimEnd() + " ")
                }
            }
        }
        val spaced = spacedWords(words)
        val clean = cleanLyric(
            if (spaced.isNotEmpty()) joinedText(spaced) else text.toString().replace(Regex("""\s+"""), " "),
        )
        if (clean.isEmpty()) null else LyricLine(begin, end, clean, spaced.ifEmpty { null })
    }.sortedBy { it.time }
} catch (e: Exception) {
    Log.w("ENlyrics", "ttml", e)
    emptyList()
}

private val Ttml = Regex("""<tt[\s>]""", RegexOption.IGNORE_CASE)

/** HTML parseLyricsLines(). */
private fun parseLyrics(synced: String, plain: String, durationSec: Double): List<LyricLine> {
    if (Ttml.containsMatchIn(synced)) parseTtml(synced).let { if (it.isNotEmpty()) return it }
    val lrc = synced.lines().mapNotNull { raw ->
        val m = Regex("""^\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?](.*)$""").find(raw) ?: return@mapNotNull null
        val (min, sec, frac, body) = m.destructured
        val time = lrcSeconds(min, sec, frac)
        var text = cleanLyric(body)
        if (text.isEmpty()) return@mapNotNull null
        // HTML parseEnhancedLrcWords().
        val tags = Regex("""<(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?>([^<]*)""").findAll(body)
            .map { it.destructured.let { (a, b, c, w) -> lrcSeconds(a, b, c) to w.replace(Regex("""\s+"""), " ") } }
            .filter { it.second.isNotEmpty() }.toList()
        val words = tags.mapIndexed { i, (start, w) ->
            val next = tags.drop(i + 1).firstOrNull { it.second.isNotBlank() }?.first
            LyricWord(start, next ?: maxOf(start + 0.45, time + 1.0), w)
        }
        val spaced = spacedWords(words)
        if (spaced.isNotEmpty()) text = cleanLyric(joinedText(spaced))
        LyricLine(time, null, text, spaced.ifEmpty { null })
    }.sortedBy { it.time }
    if (lrc.isNotEmpty()) return lrc
    val lines = plain.lines().map(::cleanLyric).filter { it.isNotEmpty() }
    if (lines.isEmpty()) return emptyList()
    val dur = if (durationSec > 10) durationSec else 180.0
    val step = dur * 0.92 / lines.size
    return lines.mapIndexed { i, t -> LyricLine(dur * 0.04 + i * step, null, t, null) }
}

@Composable
internal fun LyricsStage(
    track: Track,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    onEdit: () -> Unit,
    hudVisible: Boolean,
    onHold: (Boolean) -> Unit,
    model: LyricsViewModel = viewModel(),
    library: LibraryViewModel = viewModel(),
) {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(track.id) { model.loadTags(context, track) }
    val lines = remember(track.id, track.syncedLyrics, track.lyrics, durationMs) {
        parseLyrics(track.syncedLyrics, track.lyrics, durationMs / 1000.0)
    }
    // Позиция приходит раз в 250 мс; между обновлениями досчитывается по кадрам.
    var now by remember { mutableStateOf(positionMs / 1000.0) }
    LaunchedEffect(positionMs, isPlaying) {
        now = positionMs / 1000.0
        if (isPlaying) {
            val start = withFrameNanos { it }
            while (true) withFrameNanos { now = positionMs / 1000.0 + (it - start) / 1e9 }
        }
    }
    // Хеш текста: старый перевод с метками из кэша не используется.
    val key = "${track.id}:${lines.size}:${lines.joinToString("\n") { it.text }.hashCode()}"
    val translated = if (model.translationOn) model.translations[key] else null
    // HTML: у другого трека без перевода в кэше режим выключается.
    LaunchedEffect(key) { if (lines.isNotEmpty() && model.translations[key] == null) model.translationOff() }
    val active by remember(lines) { derivedStateOf { lines.indexOfLast { now >= it.time - 0.06 }.coerceAtLeast(0) } }
    val list = rememberLazyListState()
    val density = LocalDensity.current
    LaunchedEffect(active, lines) {
        if (lines.isNotEmpty()) {
            val above = with(density) { (72.dp + 14.dp).toPx() }
            list.animateScrollToItem(active, -(list.layoutInfo.viewportSize.height / 2 - above).toInt().coerceAtLeast(0))
        }
    }

    val amv = model.preset != "classic"
    val hudAlpha by animateFloatAsState(if (hudVisible) 1f else 0f, tween(350), label = "lyricsHud")
    var sliderOpen by remember { mutableStateOf(false) }
    LaunchedEffect(hudVisible) { if (!hudVisible) sliderOpen = false }

    Box(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(34.dp))
            .background(if (amv) Color.Transparent else Color(0xEB08080A))
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
    if (amv && lines.isNotEmpty() && model.searching != track.id) {
        AmvWord(model.preset, lines, active, durationMs / 1000.0, now, isPlaying)
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp)) {
        // HTML: flex justify-between gap-2.
        Row(
            Modifier.fillMaxWidth().padding(bottom = 8.dp).graphicsLayer { alpha = hudAlpha },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                "Замена на новый текст",
                Modifier
                    .weight(1f, fill = false)
                    .clickable(role = Role.Button) { model.search(track, library::toast) }
                    .padding(vertical = 4.dp),
                style = TextStyle(
                    fontFamily = EnFont, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFFCD34D),
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val presetSource = remember { MutableInteractionSource() }
            val presetPressed by presetSource.collectIsPressedAsState()
            Box(
                Modifier
                    .padding(horizontal = 8.dp)
                    .graphicsLayer {
                        val k = if (presetPressed) 0.95f else 1f
                        scaleX = k
                        scaleY = k
                    }
                    .cssGlass(50.dp, presetGlass(amv))
                    .clip(RoundedCornerShape(50))
                    .clickable(interactionSource = presetSource, indication = null, role = Role.Button) {
                        model.presetsOpen = true
                    }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) { TmLabel("Пресеты", 11.sp, if (amv) Color(0xFFFDE68A) else Color.White, FontWeight.SemiBold) }
            TmLabel(
                "Ред.", 12.sp, Color(0xFFD1D5DB), FontWeight.Medium,
                Modifier.clickable(role = Role.Button, onClick = onEdit).padding(4.dp),
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
        if (model.searching == track.id) {
            TmLabel(
                "Загрузка текста...", 14.sp, Color(0xFF9CA3AF), FontWeight.SemiBold,
                Modifier.align(Alignment.Center), TextAlign.Center,
            )
        } else if (lines.isEmpty()) {
            BasicText(
                "У этого трека пока нет текста.\nНажмите «Замена на новый текст», чтобы найти онлайн,\nили «Ред.», чтобы добавить вручную.",
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 48.dp),
                TextStyle(
                    fontFamily = EnFont, fontSize = 14.sp, lineHeight = 22.sp,
                    color = Color(0xFF9CA3AF), textAlign = TextAlign.Center,
                ),
            )
        } else if (!amv) LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 4.dp, top = 72.dp, end = 4.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            itemsIndexed(lines) { i, line ->
                val current = i == active
                val translatedMode = translated != null
                val easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                val scale by animateFloatAsState(
                    if (!current) 0.94f else if (translatedMode) 1.01f else 1.03f, tween(260, easing = easing), label = "amLine",
                )
                // .am-line / .past / .active
                val color by animateColorAsState(
                    when {
                        current -> Color(0x52E8EBF2)
                        i < active -> Color(0x6BDCE0E8)
                        else -> Color(0x47E2E5EC)
                    },
                    tween(200), label = "amColor",
                )
                val d = density.density
                val shadow = when {
                    current -> Shadow(Color(0x8C000000), Offset(0f, 6f * d), 14f * d)
                    i < active -> Shadow(Color(0x85000000), Offset(0f, 2f * d), 5f * d)
                    else -> Shadow(Color(0x94000000), Offset(0f, 2f * d), 5f * d)
                }
                val progress = remember(line) { FloatArray(1) }
                val text = if (current) {
                    sweep(line, lines.getOrNull(i + 1)?.time, durationMs / 1000.0, now, progress, d)
                } else null
                if (!current) progress[0] = 0f
                val size = if (translatedMode) 17.28f else 21f
                val style = TextStyle(
                    fontFamily = EnFont, fontSize = size.sp, lineHeight = (size * 1.32f).sp, fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.015).em, color = color, textAlign = TextAlign.Center, shadow = shadow,
                )
                val modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        if (durationMs > 0) onSeek((line.time * 1000).toLong().coerceIn(0L, durationMs - 100))
                    }
                    .padding(horizontal = if (translatedMode) 12.dp else 0.dp)
                Column(modifier) {
                    if (text != null) BasicText(text, Modifier.fillMaxWidth(), style)
                    else BasicText(line.text, Modifier.fillMaxWidth(), style)
                    // Не cleanLyric: он может стереть перевод целиком.
                    val tr = translated?.getOrNull(i).orEmpty().replace(AnyVoice, "").trim()
                    if (tr.isNotEmpty() && !tr.equals(line.text, ignoreCase = true)) BasicText(
                        tr,
                        Modifier.fillMaxWidth().padding(start = 14.dp, top = 4.dp, end = 14.dp),
                        TextStyle(
                            fontFamily = EnFont, fontSize = 12.sp, lineHeight = 15.84.sp, fontWeight = FontWeight.Medium,
                            letterSpacing = 0.01.em,
                            color = if (current) Color(0xE0FFF4DA) else Color(0x9ECED4E2), textAlign = TextAlign.Center,
                            shadow = Shadow(Color(0xA6000000), Offset(0f, d), 6f * d),
                        ),
                    )
                }
            }
        }
        }
    }
    TranslateButton(
        translated != null, model.translating,
        Modifier.align(Alignment.BottomStart).padding(12.dp).graphicsLayer { alpha = hudAlpha * if (amv) 0.35f else 1f },
        enabled = !amv,
    ) {
        model.toggleTranslation(key, lines.map { it.text }, library::toast)
    }
    MicButton(
        model.vocalLevel < 0.98f,
        Modifier.align(Alignment.BottomEnd).padding(12.dp).graphicsLayer { alpha = hudAlpha },
    ) { sliderOpen = !sliderOpen }
    VocalSlider(
        sliderOpen, model.vocalLevel, model::setVocal, onHold,
        Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 58.dp),
    )
    }
}

/** HTML updateLyricsSweep(): заполнение каждого слова активной строки в процентах. */
private fun wordFill(
    line: LyricLine, parts: List<String>, nextTime: Double?, duration: Double, now: Double, progress: FloatArray,
): List<Double> {
    line.words?.let { words ->
        return words.map { ((now - it.start) / (it.end - it.start).coerceAtLeast(0.06) * 100).coerceIn(0.0, 100.0) }
    }
    val start = line.time
    val end = line.end ?: nextTime ?: if (duration > 0) duration else start + 3.8
    val gap = (end - start).coerceAtLeast(0.5)
    var chars = 0
    val weights = parts.map { part ->
        val raw = part.trim()
        chars += raw.length
        val clean = raw.replace(Regex("""[^a-zA-Z\u0400-\u04FF0-9]"""), "")
        val vowels = Regex("""[aeiouyаеёиоуыэюя\u04D9\u0456\u04E9\u04AF\u04B1]""", RegexOption.IGNORE_CASE)
            .findAll(clean).count()
        var w = maxOf(1.4, clean.length * 0.65 + vowels * 0.95)
        if (clean.length <= 2) w *= 0.82
        w += when (raw.lastOrNull()) {
            ',', ';', ':' -> 1.4
            '.', '!', '?', '—', '…' -> 2.1
            ')' -> 1.0
            else -> 0.0
        }
        w
    }
    val leadOut = (gap * 0.22).coerceIn(0.28, 0.65)
    val naturalMax = maxOf(1.8, parts.size * 0.44 + chars * 0.032)
    val sing = if (gap > 4.2 && naturalMax < gap - leadOut) naturalMax else maxOf(0.35, gap - leadOut)
    val base = ((now - start) / sing).coerceIn(0.0, 1.0)
    // 0.04 — значение HTML без анализатора звука.
    val target = when {
        base >= 0.94 -> 1.0
        base <= 0.02 -> base
        else -> (base + 0.04 * sin(base * PI)).coerceIn(0.0, 1.0)
    }.toFloat()
    var p = progress[0]
    p = if (target < p - 0.12f) target else maxOf(p, p + (target - p) * 0.65f)
    if (p >= 0.94f) p = 1f
    progress[0] = p
    val position = p * weights.sum()
    var acc = 0.0
    return weights.map { w ->
        val pct = when {
            p >= 0.95f || position >= acc + w -> 100.0
            position > acc -> (position - acc) / w * 100
            else -> 0.0
        }
        acc += w
        pct
    }
}

/** Цвета слов: .am-word, .w-done, .w-sweeping. */
private fun sweep(
    line: LyricLine, nextTime: Double?, duration: Double, now: Double, progress: FloatArray, density: Float,
) = buildAnnotatedString {
    val parts = line.words?.map { it.text } ?: line.text.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        .let { list -> list.mapIndexed { i, w -> if (i < list.lastIndex) "$w " else w } }
    val fill = wordFill(line, parts, nextTime, duration, now, progress)
    val filled = Color(0xFFF3F4F8)
    val rest = Color(0x47E2E5EC)
    parts.forEachIndexed { i, part ->
        val word = part.trimEnd()
        val pct = fill[i]
        when {
            pct >= 92 -> withStyle(
                SpanStyle(
                    color = Color(0xFFEEF0F5),
                    shadow = Shadow(Color(0xA8000000), Offset(0f, 6f * density), 14f * density),
                ),
            ) { append(word) }
            pct <= 0.5 -> withStyle(SpanStyle(color = Color(0x47FFFFFF))) { append(word) }
            // Градиент с мягким краем 12%, по буквам.
            else -> word.forEachIndexed { k, ch ->
                val at = (k + 0.5) * 100 / word.length
                val mix = ((at - pct) / 12).coerceIn(0.0, 1.0).toFloat()
                withStyle(
                    SpanStyle(
                        color = lerp(filled, rest, mix),
                        shadow = Shadow(Color(0x94000000), Offset(0f, 5f * density), 12f * density),
                    ),
                ) { append(ch) }
            }
        }
        if (part.length > word.length) append(" ")
    }
}

/** Тексты, изменённые вручную: filesDir/lyrics.json. Библиотека не изменяется. */
class LyricsViewModel(application: Application) : AndroidViewModel(application) {
    private val file = AtomicFile(File(application.filesDir, "lyrics.json"))
    private var saved by mutableStateOf(load())

    /** id трека, для которого открыт лист; null — закрыт. */
    var target by mutableStateOf<String?>(null)
        private set
    var editing by mutableStateOf(false)
        private set

    fun openView(id: String) {
        editing = false
        target = id
    }

    fun openEditor(id: String) {
        editing = true
        target = id
    }

    fun edit() {
        editing = true
    }

    fun close() {
        target = null
    }

    private val prefs = application.getSharedPreferences("lyrics_ui", Context.MODE_PRIVATE)
    var preset by mutableStateOf(prefs.getString("preset", "classic") ?: "classic")
        private set
    var presetsOpen by mutableStateOf(false)
    var vocalLevel by mutableStateOf(VocalProcessor.level)
        private set

    fun pickPreset(id: String) {
        preset = id
        presetsOpen = false
        prefs.edit().putString("preset", id).apply()
    }

    fun setVocal(value: Float) {
        vocalLevel = value.coerceIn(0f, 1f)
        VocalProcessor.level = vocalLevel
    }

    private var embedded by mutableStateOf(mapOf<String, Pair<String, String>>())
    var searching by mutableStateOf<String?>(null)
        private set
    var translationOn by mutableStateOf(false)
        private set
    var translating by mutableStateOf(false)
        private set
    private val translationFile = AtomicFile(File(application.filesDir, "lyrics_ru.json"))
    var translations by mutableStateOf(loadTranslations())
        private set

    fun merge(track: Track): Track =
        (saved[track.id] ?: embedded[track.id])?.let { track.copy(lyrics = it.first, syncedLyrics = it.second) } ?: track

    /** Текст из тегов файла; ручной и найденный тексты важнее. */
    fun loadTags(context: Context, track: Track) {
        if (track.id in saved || track.id in embedded || track.lyrics.isNotEmpty() || track.syncedLyrics.isNotEmpty()) return
        viewModelScope.launch {
            val entry = withContext(Dispatchers.IO) { readEmbeddedLyrics(context, track.url) }
            if (entry != null) embedded = embedded + (track.id to entry)
        }
    }

    fun search(track: Track, onToast: (String) -> Unit) {
        if (searching != null) return
        searching = track.id
        viewModelScope.launch {
            try {
                val result = searchLyrics(track)
                if (result != null) store(track.id, result)
                onToast(if (result != null) "Текст найден" else "Текст не найден")
            } finally {
                searching = null
            }
        }
    }

    fun translationOff() {
        translationOn = false
    }

    fun toggleTranslation(key: String, lines: List<String>, onToast: (String) -> Unit) {
        if (translationOn) return translationOff()
        if (lines.isEmpty()) return onToast("Нет текста для перевода")
        if (translating) return
        val ready = translations[key]
        if (ready != null && missingLines(lines, ready).isEmpty()) {
            translationOn = true
            return
        }
        val lang = detectLang(lines.filter { it.isNotEmpty() }.take(12).joinToString(" "))
        if (lang == "ru") return onToast("Текст уже на русском")
        translating = true
        viewModelScope.launch {
            try {
                val result = translateToRussian(lines, lang, ready)
                if (result.all { it.isBlank() }) {
                    onToast("Не удалось перевести — проверьте интернет или блокировщик")
                } else {
                    translations = translations + (key to result)
                    translationOn = true
                    val root = JSONObject()
                    translations.forEach { (k, v) -> root.put(k, JSONArray(v)) }
                    write(translationFile, root)
                    if (missingLines(lines, result).isNotEmpty()) {
                        onToast("Переведено не всё — нажмите перевод ещё раз")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("ENlyrics", "translate: $e")
                onToast("Ошибка перевода — проверьте сеть")
            } finally {
                translating = false
            }
        }
    }

    private fun loadTranslations(): Map<String, List<String>> = runCatching {
        val root = JSONObject(String(translationFile.readFully(), Charsets.UTF_8))
        root.keys().asSequence().associateWith {
            val a = root.getJSONArray(it)
            List(a.length()) { i -> a.getString(i) }
        }
    }.getOrDefault(emptyMap())

    /** HTML saveLyricsBtn. */
    fun save(id: String, value: String) {
        store(id, lyricsEntry(value))
        editing = false
    }

    private fun store(id: String, entry: Pair<String, String>) {
        saved = saved + (id to entry)
        val root = JSONObject()
        saved.forEach { (key, e) -> root.put(key, JSONArray().put(e.first).put(e.second)) }
        write(file, root)
    }

    private fun write(target: AtomicFile, root: JSONObject) {
        var out: java.io.FileOutputStream? = null
        try {
            out = target.startWrite()
            out.write(root.toString().toByteArray(Charsets.UTF_8))
            target.finishWrite(out)
        } catch (e: Exception) {
            Log.e("ENlyrics", "save", e)
            out?.let { target.failWrite(it) }
        }
    }

    private fun load(): Map<String, Pair<String, String>> = try {
        val root = JSONObject(String(file.readFully(), Charsets.UTF_8))
        root.keys().asSequence().associateWith {
            val a = root.getJSONArray(it)
            a.getString(0) to a.getString(1)
        }
    } catch (e: java.io.FileNotFoundException) {
        emptyMap()
    } catch (e: Exception) {
        Log.e("ENlyrics", "load", e)
        emptyMap()
    }
}

/** Вызывать всегда (не под if), чтобы отработала анимация закрытия. */
@Composable
fun LyricsSheet(model: LyricsViewModel, track: Track?, onToast: (String) -> Unit) {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(model.target) { if (track != null) model.loadTags(context, track) }
    val open = model.target != null && track != null
    BackHandler(enabled = open) { model.close() }
    BackHandler(enabled = model.presetsOpen) { model.presetsOpen = false }
    var last by remember { mutableStateOf(track) }
    if (track != null && track != last) last = track
    var draft by remember { mutableStateOf("") }
    LaunchedEffect(model.target, model.editing, track?.lyrics) {
        if (model.editing) draft = track?.let { it.syncedLyrics.ifEmpty { it.lyrics } }.orEmpty()
    }

    BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
        if (open) Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.64f))
                .pointerInput(model) { detectTapGestures { model.close() } }
        )
        if (model.presetsOpen) Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.64f))
                .pointerInput(model) { detectTapGestures { model.presetsOpen = false } }
        )
        TmSheet("Стиль текста", model.presetsOpen, maxHeight * 0.82f, { model.presetsOpen = false }) {
            Presets.forEach { p ->
                val selected = model.preset == p.id
                val shape = RoundedCornerShape(16.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(Color.White.copy(alpha = 0.05f))
                        .border(1.dp, if (selected) p.color.copy(alpha = 0.53f) else Color.White.copy(alpha = 0.08f), shape)
                        .clickable(role = Role.Button) {
                            model.pickPreset(p.id)
                            onToast("Стиль текста: ${p.name}")
                        }
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(40.dp).libTileGlass(), contentAlignment = Alignment.Center) {
                        HtmlSvgIcon(p.icon, size = 22.dp, box = 24f, color = p.color)
                    }
                    Column(Modifier.weight(1f)) {
                        TmLabel(p.name, 14.5.sp, Color.White, FontWeight.SemiBold)
                        TmLabel(p.desc, 11.5.sp, Color(0xFF9CA3AF))
                    }
                    if (selected) TmLabel("Выбрано", 11.sp, p.color, FontWeight.SemiBold)
                }
            }
        }
        TmSheet("Текст песни", open, maxHeight * 0.82f, model::close) {
            val t = last ?: return@TmSheet
            TmLabel(t.title + " — " + t.artist, 12.sp, Color(0xFF9CA3AF))
            val style = TextStyle(fontFamily = EnFont, fontSize = 14.sp, color = Color.White)
            if (model.editing) {
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    textStyle = style,
                    cursorBrush = SolidColor(Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.5f))
                        .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    decorationBox = { field ->
                        if (draft.isEmpty()) BasicText(
                            "Вставьте или напишите текст песни...", style = style.copy(color = Color(0xFF6B7280)),
                        )
                        field()
                    },
                )
                AccentButton("Сохранить текст", 14.sp, 10.dp) {
                    model.save(t.id, draft)
                    onToast("Текст сохранён")
                }
            } else {
                AccentButton("Замена на новый текст", 12.sp, 6.dp) { model.search(t, onToast) }
                AccentButton("Изменить", 12.sp, 6.dp) { model.edit() }
                val shown = when {
                    model.searching == t.id -> "Загрузка текста..."
                    else -> t.lyrics.lines().joinToString("\n") { if (it.isBlank()) "" else cleanLyric(it) }
                        .replace(Regex("""\n{3,}"""), "\n\n").trim()
                }
                BasicText(shown, style = style.copy(fontSize = 16.sp, lineHeight = 26.sp, color = Color(0xFFE5E7EB)))
            }
        }
    }
}

/* ---------- Текст из тегов: HTML assignEmbeddedLyrics() ---------- */

private fun lyricsEntry(raw: String, syncedHint: Boolean = false): Pair<String, String> {
    val v = raw.trimEnd('\u0000').trim()
    return if (Ttml.containsMatchIn(v)) {
        val lines = parseTtml(v)
        (if (lines.isEmpty()) v else lines.joinToString("\n") { it.text }) to v
    } else if (syncedHint || Regex("""^\[\d{1,2}:\d{2}""", RegexOption.MULTILINE).containsMatchIn(v)) {
        v.lines().map(::cleanLyric).filter { it.isNotEmpty() }.joinToString("\n").ifEmpty { v } to v
    } else v to ""
}

private fun decodeTag(b: ByteArray, enc: Int): String = when (enc) {
    1 -> String(b, Charsets.UTF_16)
    2 -> String(b, Charsets.UTF_16BE)
    3 -> String(b, Charsets.UTF_8)
    else -> String(b, Charsets.UTF_8).let { if ('\uFFFD' in it) String(b, charset("windows-1251")) else it }
}.trim('\u0000', '\uFEFF')

/** Конец строки ID3 (позиция сразу после нулевого байта или пары). */
private fun afterNull(b: ByteArray, from: Int, enc: Int): Int {
    val wide = enc == 1 || enc == 2
    var i = from
    while (i < b.size) {
        if (b[i].toInt() == 0 && (!wide || (i + 1 < b.size && b[i + 1].toInt() == 0))) return i + if (wide) 2 else 1
        i += if (wide) 2 else 1
    }
    return b.size
}

private fun be(b: ByteArray, at: Int, n: Int): Int = (0 until n).fold(0) { a, i -> (a shl 8) or (b[at + i].toInt() and 255) }

private fun le(input: DataInputStream): Int = Integer.reverseBytes(input.readInt())

private fun DataInputStream.bytes(n: Int): ByteArray {
    require(n in 0..(32 shl 20))
    return ByteArray(n).also { readFully(it) }
}

private fun DataInputStream.drop(n: Long) {
    var left = n
    while (left > 0) {
        val s = skip(left)
        if (s > 0) left -= s else { readByte(); left-- }
    }
}

private fun id3Lyrics(tag: ByteArray, version: Int): Pair<String, String>? {
    val head = if (version == 2) 6 else 10
    val idLen = if (version == 2) 3 else 4
    var pos = 0
    var plain: Pair<String, String>? = null
    while (pos + head <= tag.size && tag[pos].toInt() != 0) {
        val id = String(tag, pos, idLen, Charsets.ISO_8859_1)
        val size = if (version == 4) {
            (0 until 4).fold(0) { a, i -> (a shl 7) or (tag[pos + 4 + i].toInt() and 127) }
        } else be(tag, pos + idLen, if (version == 2) 3 else 4)
        pos += head
        if (size <= 0 || size > tag.size - pos) break
        val f = tag.copyOfRange(pos, pos + size)
        pos += size
        val enc = f[0].toInt()
        if ((id == "USLT" || id == "ULT") && f.size > 4) {
            val start = afterNull(f, 4, enc)
            plain = lyricsEntry(decodeTag(f.copyOfRange(start, f.size), enc))
        } else if (id == "SYLT" && f.size > 6 && f[4].toInt() == 2) {
            var at = afterNull(f, 6, enc)
            val lrc = StringBuilder()
            while (at < f.size) {
                val end = afterNull(f, at, enc)
                if (end + 4 > f.size) break
                val ms = be(f, end, 4)
                val text = decodeTag(f.copyOfRange(at, end), enc).trim()
                lrc.append(String.format(Locale.US, "[%02d:%02d.%02d]%s\n", ms / 60000, ms / 1000 % 60, ms % 1000 / 10, text))
                at = end + 4
            }
            if (lrc.isNotEmpty()) return lyricsEntry(lrc.toString(), true)
        } else if (id == "TXXX" && f.size > 2) {
            val start = afterNull(f, 1, enc)
            vorbisField(decodeTag(f.copyOfRange(1, start), enc), decodeTag(f.copyOfRange(start, f.size), enc))
                ?.let { plain = it }
        }
    }
    return plain
}

private fun vorbisField(key: String, value: String): Pair<String, String>? {
    val k = key.trim().uppercase()
    val names = listOf("LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS", "SYNCEDLYRICS", "SYNCED LYRICS", "LRC")
    return if (k in names && value.isNotBlank()) lyricsEntry(value, k.startsWith("SYNCED") || k == "LRC") else null
}

private fun vorbisComments(input: DataInputStream): Pair<String, String>? {
    input.bytes(le(input))
    var found: Pair<String, String>? = null
    repeat(le(input)) {
        val n = le(input)
        if (n > (1 shl 20)) input.drop(n.toLong()) else {
            val s = String(input.bytes(n), Charsets.UTF_8)
            val e = vorbisField(s.substringBefore('='), s.substringAfter('=', ""))
            if (e != null && (found == null || e.second.isNotEmpty())) found = e
        }
    }
    return found
}

/** Второй пакет Ogg (Vorbis/Opus) содержит комментарии. */
private fun oggLyrics(input: DataInputStream): Pair<String, String>? {
    val packet = java.io.ByteArrayOutputStream()
    var index = 0
    var magicRest = true // первые 4 байта "OggS" уже прочитаны
    while (packet.size() < (16 shl 20)) {
        if (!magicRest) input.bytes(4)
        magicRest = false
        input.bytes(22)
        val table = input.bytes(input.readUnsignedByte())
        for (s in table) {
            val n = s.toInt() and 255
            val part = input.bytes(n)
            if (index == 1) packet.write(part)
            if (n < 255) {
                if (index == 1) {
                    val p = packet.toByteArray()
                    val skip = if (String(p, 0, minOf(8, p.size)) == "OpusTags") 8 else 7
                    return vorbisComments(DataInputStream(p.inputStream(skip, p.size - skip)))
                }
                index++
            }
        }
    }
    return null
}

private fun mp4Lyrics(b: ByteArray, from: Int, to: Int): Pair<String, String>? {
    var p = from
    while (p + 8 <= to) {
        val size = be(b, p, 4)
        if (size < 8 || size > to - p) break
        val type = String(b, p + 4, 4, Charsets.ISO_8859_1)
        val found = when (type) {
            "udta", "ilst", "\u00A9lyr" -> mp4Lyrics(b, p + 8, p + size)
            "meta" -> mp4Lyrics(b, p + 12, p + size)
            "data" -> if (String(b, from - 4, 4, Charsets.ISO_8859_1) == "\u00A9lyr" && size > 16) {
                lyricsEntry(String(b, p + 16, size - 16, Charsets.UTF_8))
            } else null
            else -> null
        }
        if (found != null) return found
        p += size
    }
    return null
}

private fun readEmbeddedLyrics(context: Context, url: String): Pair<String, String>? = try {
    context.contentResolver.openInputStream(Uri.parse(url))?.use { raw ->
        val input = DataInputStream(raw.buffered())
        var magic = input.bytes(4)
        var result: Pair<String, String>? = null
        if (String(magic, 0, 3) == "ID3") {
            val rest = input.bytes(6) // ревизия, флаги, размер
            val size = (2..5).fold(0) { a, i -> (a shl 7) or (rest[i].toInt() and 127) }
            result = id3Lyrics(input.bytes(size), magic[3].toInt())
            if (result == null) magic = input.bytes(4)
        }
        if (result == null) {
        when {
            String(magic) == "fLaC" -> {
                var last = false
                while (!last && result == null) {
                    val h = input.readInt()
                    last = h < 0
                    val length = h and 0xFFFFFF
                    if ((h ushr 24 and 127) == 4) result = vorbisComments(DataInputStream(input.bytes(length).inputStream()))
                    else input.drop(length.toLong())
                }
            }
            String(magic) == "OggS" -> result = oggLyrics(input)
            else -> {
                var size = be(magic, 0, 4).toLong()
                var type = String(input.bytes(4))
                while (result == null) {
                    var header = 8L
                    if (size == 1L) { size = input.readLong(); header = 16L }
                    if (size < header) break
                    if (type == "moov") {
                        val moov = input.bytes((size - header).toInt())
                        result = mp4Lyrics(moov, 0, moov.size)
                        break
                    }
                    input.drop(size - header)
                    size = input.readInt().toLong() and 0xFFFFFFFFL
                    type = String(input.bytes(4))
                }
            }
        }
        }
        result
    }
} catch (e: Exception) {
    // Конец файла или незнакомый формат: тегов с текстом нет.
    Log.w("ENlyrics", "tags: $e")
    null
}

/* ---------- HTML searchOnlineLyrics() ---------- */

private fun http(url: String, timeout: Int): String? = try {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = timeout
    c.readTimeout = timeout
    c.setRequestProperty("User-Agent", "Mozilla/5.0 ENplayer")
    try {
        if (c.responseCode in 200..299) c.inputStream.bufferedReader().use { it.readText() } else null
    } finally {
        c.disconnect()
    }
} catch (e: Exception) {
    Log.w("ENlyrics", "http: $e")
    null
}

private fun httpJson(url: String, timeout: Int): JSONObject? =
    http(url, timeout)?.let { runCatching { JSONObject(it) }.getOrNull() }

private fun JSONObject.str(key: String) = if (isNull(key)) "" else optString(key)

private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else List(length()) { optJSONObject(it) }.filterNotNull()

private fun cleanPart(s: String): String = s
    .replace(Regex("""\([^)]*(feat|ft\.|remix|prod|official|audio|video|lyrics|single|version)[^)]*\)""", RegexOption.IGNORE_CASE), "")
    .replace(Regex("""\[[^\]]*]"""), "")
    .replace(Regex("""\s+-\s+single$""", RegexOption.IGNORE_CASE), "")
    .replace(Regex("""\s+"""), " ").trim()

private fun toLat(s: String): String = s.lowercase().map { CYR_TO_LAT[it] ?: it.toString() }.joinToString("")

private fun normalize(s: String) =
    cleanPart(s).lowercase().replace(Regex("""[^\p{L}\p{N}\s]+"""), " ").replace(Regex("""\s+"""), " ").trim()

private fun overlap(a: String, b: String): Double {
    val na = normalize(a)
    val nb = normalize(b)
    if (na.isEmpty() || nb.isEmpty()) return 0.0
    if (na == nb) return 1.0
    val la = toLat(na)
    val lb = toLat(nb)
    if (la == lb) return 0.96
    if (nb in na || na in nb || lb in la || la in lb) return 0.84
    val ta = la.split(" ").filter { it.isNotEmpty() }.toSet()
    val tb = lb.split(" ").filter { it.isNotEmpty() }.toSet()
    if (ta.isEmpty() || tb.isEmpty()) return 0.0
    return ta.count { it in tb }.toDouble() / maxOf(ta.size, tb.size)
}

private fun score(title: String, artist: String, dur: Double, refTitle: String, refArtist: String, refDur: Double): Double {
    val wanted = if (refArtist != "Неизвестный артист") cleanPart(refArtist) else ""
    val ts = overlap(title, cleanPart(refTitle))
    if (ts < 0.5) return -1.0
    val ars = if (wanted.isNotEmpty()) overlap(artist, wanted) else 0.5
    if (wanted.isNotEmpty() && ars < 0.35 && ts < 0.95) return -1.0
    var s = ts * 55 + ars * 35
    if (refDur > 0 && dur > 0) {
        val diff = abs(dur - refDur)
        s += if (diff <= 3) 20 else if (diff <= 8) 12 else if (diff <= 15) 4 else if (diff > 35) -25 else 0
    }
    return s
}

private class Candidate(val score: Double, val synced: Boolean, val text: String)

/** Возвращает (lyrics, syncedLyrics) или null. */
private suspend fun searchLyrics(t: Track): Pair<String, String>? = coroutineScope {
    val artist = if (t.artist != "Неизвестный артист") cleanPart(t.artist) else ""
    val title = cleanPart(t.title)
    var album = if (t.album != "Локальная музыка") cleanPart(t.album) else ""
    var cArtist = artist
    var cTitle = title
    var cDur = if (t.duration > 10) t.duration.roundToInt() else 0
    var appleIds = emptyList<Long>()
    fun io(block: () -> Unit) = async(Dispatchers.IO) { runCatching(block).onFailure { Log.w("ENlyrics", "search: $it") } }

    if (title.isNotEmpty()) {
        val q = Uri.encode(if (artist.isNotEmpty()) "$artist $title" else title)
        val apple = async(Dispatchers.IO) {
            httpJson("https://itunes.apple.com/search?term=$q&entity=song&limit=6", 2800)?.optJSONArray("results").objects()
        }
        val deezer = async(Dispatchers.IO) {
            httpJson("https://api.deezer.com/search?q=$q&limit=6", 2800)?.optJSONArray("data").objects()
        }
        class Hit(val score: Double, val title: String, val artist: String, val album: String, val dur: Double, val apple: Long)
        val hits = (apple.await().map {
            val d = it.optLong("trackTimeMillis") / 1000.0
            Hit(score(it.str("trackName"), it.str("artistName"), d, t.title, t.artist, t.duration),
                it.str("trackName"), it.str("artistName"), it.str("collectionName"), d, it.optLong("trackId"))
        } + deezer.await().map {
            val d = it.optDouble("duration", 0.0)
            val a = it.optJSONObject("artist")?.str("name").orEmpty()
            Hit(score(it.str("title"), a, d, t.title, t.artist, t.duration),
                it.str("title"), a, it.optJSONObject("album")?.str("title").orEmpty(), d, 0L)
        }).filter { it.score >= 52 }.sortedByDescending { it.score }
        hits.firstOrNull()?.let { best ->
            cArtist = cleanPart(best.artist).ifEmpty { cArtist }
            cTitle = cleanPart(best.title).ifEmpty { cTitle }
            if (album.isEmpty()) album = cleanPart(best.album)
            if (cDur == 0 && best.dur > 10) cDur = best.dur.roundToInt()
            appleIds = hits.filter { it.apple > 0 }.take(3).map { it.apple }
        }
    }

    val found = Collections.synchronizedList(mutableListOf<Candidate>())
    val seen = Collections.synchronizedSet(mutableSetOf<String>())
    fun push(source: String, o: JSONObject, bonus: Int, synced: Boolean, text: String) {
        if (text.isBlank()) return
        val id = o.str("id").ifEmpty {
            o.str("trackName").ifEmpty { o.str("title") }.ifEmpty { cTitle } + "|" +
                o.str("artistName").ifEmpty { o.str("artist") }.ifEmpty { cArtist } + "|" + o.optDouble("duration", 0.0)
        }
        if (!seen.add("$source|$id")) return
        val s = score(
            o.str("trackName").ifEmpty { o.str("title") }.ifEmpty { cTitle },
            o.str("artistName").ifEmpty { o.str("artist") }.ifEmpty { cArtist },
            o.optDouble("duration", 0.0),
            cTitle.ifEmpty { t.title }, cArtist.ifEmpty { t.artist }, if (cDur > 0) cDur.toDouble() else t.duration,
        )
        found.add(Candidate(s + bonus, synced, text.trim()))
    }
    fun take(source: String, o: JSONObject, syncedBonus: Int, plainBonus: Int) {
        val synced = o.str("syncedLyrics")
        if (synced.isNotEmpty()) push(source, o, syncedBonus, true, synced)
        else push(source, o, plainBonus, false, o.str("plainLyrics"))
    }

    val tasks = mutableListOf<Deferred<Any>>()
    appleIds.forEach { id ->
        tasks += io {
            val ttml = http("https://raw.githubusercontent.com/amll-dev/amll-ttml-db/main/ncm-lyrics/$id.ttml", 3200)
            if (ttml != null && parseTtml(ttml).isNotEmpty()) found.add(Candidate(120.0, true, ttml.trim()))
        }
    }
    if (cArtist.isNotEmpty() && cTitle.isNotEmpty()) {
        var p = "track_name=" + Uri.encode(cTitle) + "&artist_name=" + Uri.encode(cArtist)
        if (album.isNotEmpty()) p += "&album_name=" + Uri.encode(album)
        if (cDur > 10) p += "&duration=$cDur"
        for (base in listOf("https://lrclib.net/api/get?", "https://clashgram.org/api/get?")) {
            tasks += io { httpJson(base + p, 3600)?.let { take(base, it, 18, 4) } }
        }
        for ((a, ti) in listOf(cArtist to cTitle, toLat(cArtist) to toLat(cTitle)).distinct()) {
            tasks += io {
                val text = httpJson("https://api.lyrics.ovh/v1/${Uri.encode(a)}/${Uri.encode(ti)}", 3600)?.str("lyrics")
                if (text != null) push("ovh", JSONObject().put("trackName", ti).put("artistName", a), -2, false, text)
            }
        }
    }
    // HTML buildSearchQueries().
    val genre = if (t.genre != "Без жанра") t.genre.trim() else ""
    val built = listOf(
        "$artist $title", toLat(artist) + " " + toLat(title),
        if (genre.isNotEmpty()) "$artist $title $genre" else "", title, toLat(title),
    ).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    val queries = (
        listOf(if (cArtist.isNotEmpty() && cTitle.isNotEmpty()) "$cArtist $cTitle" else "") + built.take(3) +
            if (artist.isNotEmpty() && title.isNotEmpty()) toLat(artist) + " " + toLat(title) else ""
        ).filter { it.isNotEmpty() }.distinct().take(4)
    for (q in queries) {
        tasks += io {
            http("https://lrclib.net/api/search?q=" + Uri.encode(q), 3800)
                ?.let { JSONArray(it).objects().forEach { o -> take("https://lrclib.net/api/get?", o, 12, 0) } }
        }
    }
    tasks.awaitAll()

    val all = found.toList()
    val winner = all.filter { it.synced && it.score >= 52 }.maxByOrNull { it.score }
        ?: all.filter { !it.synced && it.score >= 48 }.maxByOrNull { it.score }
    winner?.let {
        val entry = lyricsEntry(it.text, it.synced)
        if (it.synced) entry else entry.first.lines().map(::cleanLyric).filter(String::isNotEmpty).joinToString("\n") to ""
    }?.takeIf { it.first.isNotEmpty() }
}

/* ---------- HTML translateBatchToRussian() ---------- */

private fun detectLang(s: String): String = listOf(
    "[\\u0600-\\u06FF\\u0750-\\u077F]" to "ar",
    "[\\u04D9\\u0456\\u04A3\\u0493\\u04AF\\u04B1\\u049B\\u04E9\\u04BB\\u04D8\\u0406\\u04A2\\u0492\\u04AE\\u04B0\\u049A\\u04E8\\u04BA]" to "kk",
    "[\\uAC00-\\uD7AF]" to "ko",
    "[\\u3040-\\u30FF]" to "ja",
    "[\\u4E00-\\u9FFF]" to "zh",
    "[\\u011F\\u0131\\u015F\\u0130\\u011E\\u015E]" to "tr",
    "[а-яёА-ЯЁ]" to "ru",
    "[a-zA-Z]" to "en",
).firstOrNull { Regex(it.first).containsMatchIn(s) }?.second ?: "auto"

private fun google(text: String, source: String, client: String): String? {
    val body = http(
        "https://translate.googleapis.com/translate_a/single?client=$client&sl=$source&tl=ru&dt=t&q=" + Uri.encode(text), 4200,
    ) ?: return null
    return runCatching {
        val parts = JSONArray(body).getJSONArray(0)
        (0 until parts.length()).joinToString("") { parts.getJSONArray(it).optString(0) }
    }.getOrNull()?.takeIf { it.isNotBlank() }
}

private fun lingva(text: String): String? = listOf("https://lingva.ml", "https://lingva.lunar.icu", "https://lingva.nezumi.party")
    .firstNotNullOfOrNull { host ->
        httpJson("$host/api/v1/auto/ru/" + Uri.encode(text), 4200)?.str("translation")?.takeIf { it.isNotBlank() }
    }

private fun myMemory(text: String, lang: String): String {
    val source = when (lang) { "auto" -> "en"; "zh" -> "zh-CN"; else -> lang }
    val t = httpJson(
        "https://api.mymemory.translated.net/get?q=" + Uri.encode(text) + "&langpair=" + Uri.encode("$source|ru"), 4200,
    )?.optJSONObject("responseData")?.str("translatedText").orEmpty()
    return if (Regex("MYMEMORY WARNING|INVALID LANGUAGE PAIR", RegexOption.IGNORE_CASE).containsMatchIn(t)) "" else t.trim()
}

/** Строке нужен перевод: в ней есть буквы и она не на русском. */
private fun needsTranslation(line: String): Boolean = line.any { it.isLetter() } && detectLang(line) != "ru"

private fun missingLines(lines: List<String>, out: List<String>): List<Int> =
    lines.indices.filter { needsTranslation(lines[it]) && out.getOrNull(it).isNullOrBlank() }

/** Одна строка: все сервисы по очереди, пока не получится перевод, отличный от оригинала. */
private fun translateLine(line: String, lang: String): String {
    val own = detectLang(line)
    val providers = listOf(
        { lingva(line) },
        { google(line, "auto", "gtx") },
        { google(line, lang, "dict-chrome-ex") },
        { myMemory(line, own) },
    )
    var same = ""
    for (provider in providers) {
        val result = provider()?.replace('\n', ' ')?.trim().orEmpty()
        if (result.isEmpty()) continue
        if (!result.equals(line.trim(), ignoreCase = true)) return result
        same = result
    }
    return same
}

private suspend fun translateToRussian(
    lines: List<String>, lang: String, ready: List<String>? = null,
): List<String> = withContext(Dispatchers.IO) {
    val out = MutableList(lines.size) { ready?.getOrNull(it).orEmpty() }
    val chunks = mutableListOf<MutableList<Int>>()
    var length = 0
    for (i in missingLines(lines, out)) {
        if (chunks.isEmpty() || length + lines[i].length + 2 > 700) {
            chunks.add(mutableListOf())
            length = 0
        }
        chunks.last().add(i)
        length += lines[i].length + 2
    }
    for (chunk in chunks) {
        val joined = chunk.joinToString("\n") { lines[it] }
        val block = lingva(joined) ?: google(joined, lang, "gtx") ?: google(joined, "auto", "dict-chrome-ex")
        val split = block?.trim()?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }
        // Блок берётся только при точном совпадении числа строк, иначе переводы сдвигаются.
        if (split != null && split.size == chunk.size) {
            chunk.forEachIndexed { k, i ->
                if (!split[k].equals(lines[i].trim(), ignoreCase = true)) out[i] = split[k]
            }
        }
    }
    // Пропущенные строки переводятся по одной, затем ещё один повтор.
    repeat(2) { attempt ->
        val rest = missingLines(lines, out)
        if (attempt > 0 && rest.isNotEmpty()) delay(1200)
        for (slice in rest.chunked(4)) {
            // Одинаковые строки (припев) запрашиваются один раз.
            val results = slice.map { lines[it] }.distinct()
                .map { line -> async { line to translateLine(line, lang) } }.awaitAll().toMap()
            rest.filter { lines[it] in results }.forEach { out[it] = results.getValue(lines[it]) }
        }
    }
    out
}

/** .np-strip-btn (тёмное стекло). */
private val StripGlass = CssGlass(
    deg = 170f,
    stops = listOf(
        0f to Color.White.copy(alpha = 0.085f),
        0.56f to Color(24, 25, 31).copy(alpha = 0.88f),
        1f to Color(13, 14, 18).copy(alpha = 0.92f),
    ),
    border = Color.White.copy(alpha = 0.12f), borderTop = Color.White.copy(alpha = 0.22f),
    insetTop = Color.White.copy(alpha = 0.14f),
    shadows = listOf(CssShadow(6f, 14f, Color.Black.copy(alpha = 0.42f))),
)

/** .np-mic-btn.active */
private val MicActiveGlass = CssGlass(
    deg = 170f,
    stops = listOf(0f to Color(224, 123, 57).copy(alpha = 0.3f), 1f to Color(28, 22, 18).copy(alpha = 0.9f)),
    border = Color(224, 123, 57).copy(alpha = 0.52f), borderTop = Color(255, 200, 150).copy(alpha = 0.58f),
    insetTop = Color(255, 210, 170).copy(alpha = 0.22f),
    shadows = listOf(CssShadow(6f, 14f, Color.Black.copy(alpha = 0.45f))),
)

/** #lyricsTranslateBtn.is-active: фон от .np-strip-btn, оранжевые рамка и свечение. */
private val TranslateActiveGlass = CssGlass(
    deg = StripGlass.deg,
    stops = StripGlass.stops,
    border = Color(224, 123, 57).copy(alpha = 0.62f), borderTop = Color(224, 123, 57).copy(alpha = 0.62f),
    insetTop = Color(255, 220, 185).copy(alpha = 0.28f),
    shadows = listOf(CssShadow(0f, 14f, Color(224, 123, 57).copy(alpha = 0.32f))),
)

/** #lyricsPresetBtn (inline-стиль); в режиме AMV рамка оранжевая. */
private fun presetGlass(amv: Boolean): CssGlass {
    val edge = if (amv) Color(255, 180, 90).copy(alpha = 0.65f) else Color.White.copy(alpha = 0.18f)
    return CssGlass(
        deg = 170f,
        stops = listOf(0f to Color.White.copy(alpha = 0.14f), 1f to Color(24, 25, 30).copy(alpha = 0.74f)),
        border = edge, borderTop = edge,
        insetTop = Color.White.copy(alpha = 0.2f),
        shadows = listOf(CssShadow(4f, 10f, Color.Black.copy(alpha = 0.38f))),
    )
}

@Composable
private fun TranslateButton(
    active: Boolean, loading: Boolean, modifier: Modifier, enabled: Boolean, onClick: () -> Unit,
) {
    val pulse by rememberInfiniteTransition(label = "trPulse").animateFloat(
        0.3f, 1f, infiniteRepeatable(tween(450), RepeatMode.Reverse), label = "trAlpha",
    )
    val color = if (active) Color(0xFFFFB37A) else Color(0xFFD6D8DF)
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, tween(120), label = "trScale")
    Box(
        modifier
            .size(38.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .cssGlass(19.dp, if (active) TranslateActiveGlass else StripGlass)
            .clip(CircleShape)
            .then(
                // Индикатор загрузки (прежний).
                if (loading) Modifier.border(1.dp, Color(0xFFE07B39).copy(alpha = pulse), CircleShape)
                else Modifier
            )
            .semantics { contentDescription = "Перевод на русский" }
            .clickable(
                interactionSource = source, indication = null,
                enabled = enabled, role = Role.Button, onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        HtmlSvgIcon(
            """<path d="m5 8 6 6M4 14l6-6 2-3M2 5h12M7 2h1M22 22l-5-10-5 10M14 18h6" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"/>""",
            size = 21.dp, box = 24f, color = color,
        )
    }
}

private val CYR_TO_LAT: Map<Char, String> = mapOf(
    'а' to "a",
    'ә' to "a",
    'б' to "b",
    'в' to "v",
    'г' to "g",
    'ғ' to "g",
    'д' to "d",
    'е' to "e",
    'ё' to "yo",
    'ж' to "zh",
    'з' to "z",
    'и' to "i",
    'й' to "y",
    'к' to "k",
    'қ' to "k",
    'л' to "l",
    'м' to "m",
    'н' to "n",
    'ң' to "n",
    'о' to "o",
    'ө' to "o",
    'п' to "p",
    'р' to "r",
    'с' to "s",
    'т' to "t",
    'у' to "u",
    'ұ' to "u",
    'ү' to "u",
    'ф' to "f",
    'х' to "h",
    'һ' to "h",
    'ц' to "ts",
    'ч' to "ch",
    'ш' to "sh",
    'щ' to "shch",
    'ъ' to "",
    'ы' to "y",
    'і' to "i",
    'ь' to "",
    'э' to "e",
    'ю' to "yu",
    'я' to "ya",
)

/* ---------- HTML: пресеты текста и уровень вокала ---------- */

private class Preset(val id: String, val name: String, val desc: String, val color: Color, val icon: String)

private val Presets = listOf(
    Preset(
        "classic", "Классика", "Плавный 3D-поток строк", Color(0xFFE07B39),
        """<path d="M4 7h16M4 12h12M4 17h14" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>""",
    ),
    Preset(
        "neon_amv", "Неон-удар", "Слово за словом · неон, зум и бит (AMV)", Color(0xFFFBBF24),
        """<path d="M13 2 4 14h7l-1 8 9-12h-7z" stroke="currentColor" stroke-width="1.9" stroke-linejoin="round"/>""",
    ),
    Preset(
        "crimson_drive", "Красный драйв", "Брутал рок · слова влетают слева и справа", Color(0xFFFF2E4C),
        """<path d="M12 3v18M5 8l7-5 7 5M5 16l7 5 7-5" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"/>""",
    ),
)

/** Нет файла шрифта — берётся системный, приложение не падает. */
private fun assetFont(context: Context, path: String): FontFamily = try {
    FontFamily(Typeface(android.graphics.Typeface.createFromAsset(context.assets, path)))
} catch (e: RuntimeException) {
    Log.w("ENlyrics", "font $path: $e")
    FontFamily.SansSerif
}

private val AmvEase = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/** Ключевые кадры CSS: кривая применяется между соседними кадрами. */
private fun keyframes(t: Float, vararg frames: Pair<Float, Float>): Float {
    for (i in 1 until frames.size) {
        val (to, end) = frames[i]
        if (t <= to) {
            val (from, begin) = frames[i - 1]
            return begin + (end - begin) * AmvEase.transform(((t - from) / (to - from)).coerceIn(0f, 1f))
        }
    }
    return frames.last().second
}

/** HTML updateLyricsAmvWord(): одно крупное слово и его эхо. */
@Composable
private fun AmvWord(
    preset: String, lines: List<LyricLine>, active: Int, duration: Double, now: Double, playing: Boolean,
) {
    val line = lines.getOrNull(active) ?: return
    val crimson = preset == "crimson_drive"
    val parts = line.words?.map { it.text } ?: line.text.split(Regex("""\s+""")).filter { it.isNotEmpty() }
    if (parts.isEmpty()) return
    val progress = remember(line) { FloatArray(1) }
    val fill = wordFill(line, parts, lines.getOrNull(active + 1)?.time, duration, now, progress)
    var index = fill.indexOfFirst { it > 0.5 && it < 92 }
    if (index < 0) index = fill.indexOfLast { it >= 92 }
    index = index.coerceIn(0, parts.lastIndex)
    val raw = parts[index].trim()
    val word = raw.trim('.', ',', ';', ':', '—', '-').ifEmpty { raw }
    val latin = word.any { it in 'a'..'z' || it in 'A'..'Z' } && word.none { it in '\u0400'..'\u04FF' }

    // HTML: beatHit = sub > 0.68; без звука уровень 0.5 и битов нет.
    var bass by remember { mutableStateOf(0.5f) }
    var frameMs by remember { mutableStateOf(0.0) }
    LaunchedEffect(playing) {
        if (!playing) bass = 0.5f
        while (playing) {
            withFrameNanos {
                frameMs = it / 1_000_000.0
                bass = BeatMeter.level()
            }
        }
    }
    val beat = playing && bass > 0.68f
    val powerWord = remember(active, index, word) {
        val level = if (playing) BeatMeter.level() else 0.5f
        level > 0.68f || raw.endsWith("!") || (word.length <= 4 && level > 0.52f)
    }
    val red = crimson || beat || bass > 0.62f || powerWord
    // Эхо: transition transform 0.14s.
    val pulse = tween<Float>(140, easing = AmvEase)
    val echoScale by animateFloatAsState(1.14f + bass * 0.16f, pulse, label = "echoScale")
    val shakeX by animateFloatAsState(if (beat) (sin(frameMs * 0.09) * 3.2).toFloat() else 0f, pulse, label = "echoX")
    val shakeY by animateFloatAsState(if (beat) (cos(frameMs * 0.11) * 2.2).toFloat() else 0f, pulse, label = "echoY")

    val context = LocalContext.current
    val amatic = remember { assetFont(context, "fonts/AmaticSC-Bold.ttf") }
    val anton = remember { assetFont(context, "fonts/Anton-Regular.ttf") }
    val family = if (crimson) anton else amatic
    // У Anton только обычное начертание: искусственная жирность не нужна.
    val weight = if (crimson) FontWeight.Normal else FontWeight.Bold
    val width = LocalConfiguration.current.screenWidthDp.toFloat()
    val density = LocalDensity.current
    val d = density.density
    val en = latin && !crimson
    val mainDp = when {
        crimson -> (width * 0.13f).coerceIn(38f, 66f)
        en -> (width * 0.22f).coerceIn(66f, 102f)
        else -> (width * 0.21f).coerceIn(62f, 96f)
    }
    val echoDp = if (en) (width * 0.48f).coerceIn(134f, 224f) else (width * 0.46f).coerceIn(128f, 215f)
    val mainSize = with(density) { mainDp.dp.toSp() }
    val echoSize = with(density) { echoDp.dp.toSp() }

    val anim = remember { Animatable(0f) }
    LaunchedEffect(active, index, word, preset) {
        anim.snapTo(0f)
        anim.animateTo(1f, tween(if (crimson) 720 else 190, easing = LinearEasing))
    }

    val center = when {
        red -> listOf(Color(0x8AC31226), Color(0xB838050C), Color(0xD60C0204))
        else -> listOf(Color(0x612A1E0A), Color(0xA3080606), Color(0xCC020203))
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.radialGradient(0f to center[0], 0.7f to center[1], 1f to center[2])),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            if (crimson) word.uppercase() else word,
            Modifier
                .wrapContentWidth(unbounded = true)
                .graphicsLayer {
                    scaleX = echoScale
                    scaleY = echoScale
                    translationX = shakeX * d
                    translationY = shakeY * d
                },
            TextStyle(
                fontFamily = family,
                fontWeight = weight,
                fontStyle = if (crimson) FontStyle.Italic else FontStyle.Normal,
                fontSize = echoSize, lineHeight = echoSize,
                color = if (crimson) Color(0x47FF1630) else Color(0x38FFF9E8),
            ),
            softWrap = false,
            maxLines = 1,
        )
        val style = TextStyle(
            fontFamily = family,
            fontWeight = weight,
            fontSize = mainSize, lineHeight = mainSize * (if (crimson) 1.05f else 0.94f),
            letterSpacing = if (crimson) 0.03.em else 0.04.em,
            textAlign = TextAlign.Center,
        )
        Box(
            Modifier
                .fillMaxWidth(0.92f)
                .wrapContentWidth()
                .graphicsLayer {
                    val t = anim.value
                    if (crimson) {
                        val sign = if (index % 2 == 0) 1f else -1f
                        // Влёт как в HTML; слово не улетает и остаётся чётким.
                        translationX = size.width * sign * keyframes(t, 0f to 1.18f, 0.18f to -0.06f, 0.3f to 0f, 1f to 0f)
                        scaleX = keyframes(t, 0f to 1.28f, 0.18f to 1.04f, 0.3f to 1f, 1f to 1f)
                        alpha = keyframes(t, 0f to 0f, 0.18f to 1f, 1f to 1f)
                    } else {
                        val k = keyframes(t, 0f to 1.42f, 0.38f to 0.95f, 1f to 1f) * 1.04f
                        scaleX = k
                        scaleY = k
                        rotationZ = keyframes(t, 0f to -2f, 0.38f to 0.5f, 1f to 0f)
                        translationY = keyframes(t, 0f to -6f, 0.38f to 0f) * d
                        alpha = keyframes(t, 0f to 0.25f, 0.38f to 1f)
                    }
                }
                .drawWithContent {
                    if (!crimson) return@drawWithContent drawContent()
                    val t = anim.value
                    val sign = if (index % 2 == 0) 1f else -1f
                    // skewX из CSS.
                    val degrees = if (t < 0.3f) sign * keyframes(t, 0f to -24f, 0.18f to -6f, 0.3f to -9f) else -9f
                    val k = tan(degrees * PI.toFloat() / 180f)
                    drawIntoCanvas { canvas ->
                        canvas.save()
                        canvas.translate(0f, size.height / 2)
                        canvas.skew(k, 0f)
                        canvas.translate(0f, -size.height / 2)
                        drawContent()
                        canvas.restore()
                    }
                },
        ) {
            val shown = if (crimson) word.uppercase() else word
            val glows = when {
                crimson -> listOf(
                    Shadow(Color(0xADFF1836), Offset.Zero, 26f * d),
                    Shadow(Color(0xF2000000), Offset(0f, 8f * d), 22f * d),
                    Shadow(Color(0xE05A0010), Offset(4f * d, 0f), 0.1f),
                    Shadow(Color(0xF2FF1434), Offset(-4f * d, 0f), 0.1f),
                )
                red -> listOf(
                    Shadow(Color(0xB3DC001E), Offset.Zero, 64f * d),
                    Shadow(Color(0xEBFF0C2A), Offset.Zero, 32f * d),
                    Shadow(Color(0xFAFF2444), Offset.Zero, 12f * d),
                )
                else -> listOf(
                    Shadow(Color(0x47DC4B00), Offset.Zero, 30f * d),
                    Shadow(Color(0x85FF8C14), Offset.Zero, 16f * d),
                    Shadow(Color(0xC7FFD746), Offset.Zero, 6f * d),
                )
            }
            val color = if (crimson) Color(0xFFFFF6F7) else if (red) Color(0xFFFFF0F2) else Color(0xFFFFF6CF)
            glows.forEach { BasicText(shown, style = style.copy(color = color, shadow = it)) }
            if (crimson) BasicText(shown, style = style.copy(color = Color(0xE60A0002), drawStyle = Stroke(3.2f * d)))
            BasicText(shown, style = style.copy(color = color))
        }
    }
}

@Composable
private fun MicButton(active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, tween(120), label = "micScale")
    Box(
        modifier
            .size(38.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .cssGlass(19.dp, if (active) MicActiveGlass else StripGlass)
            .clip(CircleShape)
            .semantics { contentDescription = "Уровень вокала" }
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        HtmlSvgIcon(
            """<rect x="8.5" y="3" width="7" height="11" rx="3.5" fill="currentColor" fill-opacity="0.88"/><path d="M5.5 11.5a6.5 6.5 0 0 0 13 0" stroke="currentColor" stroke-width="2" stroke-linecap="round" fill="none"/><path d="M12 18v3M8.5 21h7" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>""",
            size = 24.dp, box = 24f, color = if (active) Color(0xFFF0B07E) else Color(0xFFD6D8DF),
        )
    }
}

/** .vocal-slider-pop: вертикальная капсула без цифр. */
@Composable
private fun VocalSlider(
    open: Boolean,
    level: Float,
    onLevel: (Float) -> Unit,
    onHold: (Boolean) -> Unit,
    modifier: Modifier,
) {
    val shown by animateFloatAsState(if (open) 1f else 0f, tween(220), label = "vocalPop")
    if (!open && shown == 0f) return
    val change by rememberUpdatedState(onLevel)
    val hold by rememberUpdatedState(onHold)
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .graphicsLayer {
                alpha = shown
                scaleX = 0.9f + 0.1f * shown
                scaleY = 0.9f + 0.1f * shown
                translationY = (1f - shown) * 10.dp.toPx()
            }
            .size(width = 34.dp, height = 152.dp)
            .clip(shape)
            .background(Color(0xBD101116))
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
            .semantics { contentDescription = "Уровень вокала" }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    hold(true)
                    change(1f - down.position.y / size.height)
                    do {
                        val event = awaitPointerEvent()
                        event.changes.forEach {
                            if (it.pressed) change(1f - it.position.y / size.height)
                            it.consume()
                        }
                    } while (event.changes.any { it.pressed })
                    hold(false)
                }
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(level)
                .background(Brush.verticalGradient(listOf(Color(0x8CE07B39), Color(0x47E07B39))))
        )
        Box(
            Modifier
                .padding(bottom = 8.dp)
                .size(width = 10.dp, height = 3.dp)
                .clip(shape)
                .background(Color.White.copy(alpha = 0.6f))
        )
    }
}
