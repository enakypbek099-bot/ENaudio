package com.enplayer.ui.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import com.enplayer.data.LikeStatus
import com.enplayer.data.Playlist
import com.enplayer.data.Track
import com.enplayer.data.isRecentlyAdded
import com.enplayer.data.isRecentlyPlayed
import com.enplayer.ui.components.CoverImage
import com.enplayer.ui.icons.HtmlSvgIcon
import com.enplayer.ui.icons.SvgFilter
import com.enplayer.ui.icons.catRowGlass
import com.enplayer.ui.icons.libTileGlass
import com.enplayer.ui.icons.trackRowGlass
import com.enplayer.ui.theme.EnColors
import com.enplayer.ui.theme.EnFont
import java.text.Collator
import java.util.Locale

/** HTML: tracksViewMode. */
enum class TracksViewMode(val id: String, val label: String, val columns: Int) {
    List("list", "Список", 1),
    Grid2("grid2", "2×2", 2),
    Grid4("grid4", "4×4", 4),
    Compact2("compact2", "Компакт", 2);

    /** Порядок кнопки: ['list', 'grid2', 'grid4', 'compact2']. */
    fun next(): TracksViewMode = entries[(ordinal + 1) % entries.size]
}

private val Gray400 = Color(0xFF8F939E)
private val TextMain = Color(0xFFD6D8DF)
private val TextTrack = Color(0xFFDCE0E8)
private val TextTech = Color(0xB8B4B7C0)
private val Gray500 = Color(0xFF6B7280)
private val Emerald400 = Color(0xFF34D399)
private val Rose400 = Color(0xFFFB7185)

/** renderTrackRow(t): svg корзины. */
private const val TRASH_SVG = """
<polyline points="3 6 5 6 21 6" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
<path d="M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
"""

/** renderTrackRow(t): svg «Понравилось». */
private fun likeSvg(liked: Boolean): String {
    val opacity = if (liked) "0.78" else "0.45"
    return """
<path d="M9.5 9.5V5a2.3 2.3 0 0 1 2.3-2.3l2.9 6.8v10H6.2a2.2 2.2 0 0 1-2.1-1.8L3 11.5A2.2 2.2 0 0 1 5.2 9z" fill="currentColor" fill-opacity="$opacity"/>
<rect x="16.5" y="9.5" width="4" height="10" rx="1.4" fill="currentColor"/>
"""
}

/** «Технические данные» трека: FLAC · 24 бит · 96 кГц. */
private fun techLine(t: Track): String {
    val rate = when {
        t.sampleRate <= 0 -> ""
        t.sampleRate < 1000 -> "${t.sampleRate} кГц"
        t.sampleRate % 1000 == 0 -> "${t.sampleRate / 1000} кГц"
        else -> String.format(Locale.US, "%.1f кГц", t.sampleRate / 1000.0)
    }
    val bit = if (t.bitDepth > 0) "${t.bitDepth} бит" else ""
    return listOf(t.format.uppercase(), bit, rate).filter { it.isNotEmpty() }.joinToString(" · ")
}

/** HTML formatTime(sec). */
fun formatTime(sec: Double): String {
    if (!sec.isFinite() || sec < 0) return "0:00"
    val s = sec.toInt()
    return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}

private class Group(val name: String, val count: Int, val cover: Track?)

private fun groupsOf(tracks: List<Track>, field: (Track) -> String): List<Group> {
    val collator = Collator.getInstance(Locale("ru"))
    // HTML: cover группы — обложка первого трека, но её заменяет трек с настоящей (embedded) обложкой.
    val groups = LinkedHashMap<String, Group>()
    for (t in tracks) {
        val key = field(t)
        val old = groups[key]
        groups[key] = when {
            old == null -> Group(key, 1, t)
            t.hasCustomCover -> Group(key, old.count + 1, t)
            else -> Group(key, old.count + 1, old.cover)
        }
    }
    return groups.values.sortedWith { a, b -> collator.compare(a.name, b.name) }
}

private fun groupField(key: String): ((Track) -> String)? = when (key) {
    "folders" -> { t -> t.folder }
    "albums" -> { t -> t.album }
    "artists" -> { t -> t.artist }
    "genres" -> { t -> t.genre }
    "years" -> { t -> t.year }
    "composers" -> { t -> t.composer }
    else -> null
}

/** renderCategoryContent() из ENplayer.html. */
@Composable
fun CategoryScreen(
    category: LibraryCategory,
    subGroup: String?,
    tracks: List<Track>,
    playlists: List<Playlist>,
    queueIds: List<String>,
    viewMode: TracksViewMode,
    onCycleView: () -> Unit,
    onOpenSubGroup: (String) -> Unit,
    onPlay: (String) -> Unit,
    onLike: (String) -> Unit,
    onDeleteTrack: (String) -> Unit,
    onRemoveFromPlaylist: (trackId: String, playlistId: String) -> Unit,
    onNewPlaylist: () -> Unit,
    onDeletePlaylist: (String) -> Unit,
    modifier: Modifier = Modifier,
    currentId: String? = null,
    revealId: String? = null,
    onRevealed: (String) -> Unit = {},
) {
    val byId = tracks.associateBy { it.id }
    val field = groupField(category.key)

    val listState = rememberLazyListState()
    val flash = remember { Animatable(0f) }
    var flashId by remember { mutableStateOf<String?>(null) }
    val allTracks by rememberUpdatedState(tracks)
    val mode by rememberUpdatedState(viewMode)

    // Запрос принимается сразу, чтобы повторное нажатие на тот же трек сработало и во время подсветки.
    var jumpId by remember { mutableStateOf<String?>(null) }
    var jumpCount by remember { mutableStateOf(0) }
    LaunchedEffect(revealId) {
        val id = revealId ?: return@LaunchedEffect
        jumpId = id
        jumpCount++
        onRevealed(id)
    }

    // HTML scrollIntoView({behavior: 'smooth', block: 'center'}) + .track-jump-highlight.
    LaunchedEffect(jumpCount) {
        val id = jumpId ?: return@LaunchedEffect
        if (category.key != "all") return@LaunchedEffect
        flashId = null
        try {
            delay(90)
            val at = allTracks.indexOfFirst { it.id == id }
            if (at < 0) return@LaunchedEffect
            // Нулевой элемент списка — заголовок.
            val item = 1 + at / mode.columns
            // Ждём, пока список измерит высоту и получит все строки.
            val ready = snapshotFlow { listState.layoutInfo }.first {
                it.viewportEndOffset > it.viewportStartOffset && it.totalItemsCount > item
            }
            try {
                val height = ready.viewportEndOffset - ready.viewportStartOffset
                val row = ready.visibleItemsInfo.firstOrNull { it.index > 0 }?.size ?: 0
                listState.animateScrollToItem(item, -((height - row) / 2).coerceAtLeast(0))
                // Уточнение по настоящей высоте найденной строки.
                val info = listState.layoutInfo
                info.visibleItemsInfo.firstOrNull { it.index == item }?.let { found ->
                    val delta = found.offset + found.size / 2f -
                        (info.viewportStartOffset + info.viewportEndOffset) / 2f
                    listState.animateScrollBy(delta)
                }
            } catch (e: CancellationException) {
                // Пользователь сам начал листать: прокрутка прерывается, подсветка остаётся.
                currentCoroutineContext().ensureActive()
            }
            flashId = id
            flash.snapTo(0f)
            flash.animateTo(1f, tween(1800, easing = CubicBezierEasing(0f, 0f, 0.58f, 1f)))
        } finally {
            flashId = null
        }
    }

    fun LazyListScope.trackRows(list: List<Track>, playlistId: String? = null) {
        items(list, key = { "t:${it.id}" }) { t ->
            Box(Modifier.padding(bottom = 8.dp).jumpGlow({ if (flashId == t.id) flash.value else 0f }, tint = false)) {
                TrackRow(
                    track = t,
                    active = t.id == currentId,
                    onPlay = { onPlay(t.id) },
                    onLike = { onLike(t.id) },
                    onDelete = {
                        if (playlistId != null) onRemoveFromPlaylist(t.id, playlistId)
                        else onDeleteTrack(t.id)
                    },
                )
            }
        }
    }

    LazyColumn(modifier.fillMaxSize(), state = listState) {
        when {
            field != null && subGroup != null -> {
                val list = tracks.filter { field(it) == subGroup }
                item { BackHeader(subGroup) }
                if (list.isEmpty()) item { EmptyText("Пусто", 48.dp) } else trackRows(list)
            }

            category.key == "folders" -> {
                val (root, inFolders) = tracks.partition {
                    val f = it.folder.trim()
                    f.isEmpty() || f == "Загруженные файлы"
                }
                val groups = groupsOf(inFolders) { it.folder.trim() }
                item { BackHeader(category.label) }
                if (tracks.isEmpty()) item { EmptyText("Пусто", 56.dp) }
                items(groups, key = { "g:${it.name}" }) { g ->
                    GroupRow(g.name, pluralTracks(g.count), large = true, onClick = { onOpenSubGroup(g.name) }) {
                        CoverBox(Modifier.size(40.dp), 12.dp, g.cover)
                    }
                }
                trackRows(root)
            }

            field != null -> {
                val groups = groupsOf(tracks) { field(it).ifEmpty { "Неизвестно" } }
                item { BackHeader(category.label) }
                if (groups.isEmpty()) item {
                    EmptyText("Добавьте аудиофайлы, чтобы увидеть ${category.label.lowercase()}", 56.dp)
                }
                items(groups, key = { "g:${it.name}" }) { g ->
                    GroupRow(g.name, pluralTracks(g.count), large = false, onClick = { onOpenSubGroup(g.name) }) {
                        CoverBox(Modifier.size(40.dp), 12.dp, g.cover)
                    }
                }
            }

            category.key == "playlists" && subGroup != null -> {
                val pl = playlists.find { it.id == subGroup }
                val list = pl?.trackIds?.mapNotNull { byId[it] }.orEmpty()
                item {
                    BackHeader(pl?.name ?: "Плейлист") {
                        if (pl != null) DeletePlaylistButton { onDeletePlaylist(pl.id) }
                    }
                }
                if (list.isEmpty()) item { EmptyText("Плейлист пока пуст", 48.dp) }
                else trackRows(list, subGroup)
            }

            category.key == "playlists" -> {
                item { BackHeader("Плейлисты") { CreateButton(onNewPlaylist) } }
                if (playlists.isEmpty()) item { EmptyText("Создайте свой первый плейлист", 56.dp) }
                items(playlists, key = { "p:${it.id}" }) { p ->
                    GroupRow(p.name, pluralTracks(p.trackIds.size), large = false, onClick = { onOpenSubGroup(p.id) }) {
                        Box(Modifier.size(42.dp).libTileGlass(), contentAlignment = Alignment.Center) {
                            HtmlSvgIcon(category.icon, size = 28.dp, filter = SvgFilter.Tile)
                        }
                    }
                }
            }

            else -> {
                val list = when (category.key) {
                    "all" -> tracks
                    "queue" -> queueIds.mapNotNull { byId[it] }
                    "most_played" -> tracks.filter { it.playCount > 0 }.sortedByDescending { it.playCount }
                    "liked" -> tracks.filter { it.likeStatus == LikeStatus.Like }
                    "disliked" -> tracks.filter { it.likeStatus == LikeStatus.Dislike }
                    "recent_played" -> tracks.filter { it.isRecentlyPlayed() }.sortedByDescending { it.lastPlayedAt }
                    "recent_added" -> tracks.filter { it.isRecentlyAdded() }.sortedByDescending { it.addedAt }
                    "long" -> tracks.filter { it.duration > 300 }
                    else -> emptyList()
                }
                item {
                    BackHeader(category.label) {
                        if (category.key == "all") ViewButton(viewMode.label, onCycleView)
                    }
                }
                if (list.isEmpty()) {
                    item { EmptyText("В этом разделе пока нет треков", 56.dp) }
                } else if (category.key == "all" && viewMode != TracksViewMode.List) {
                    trackGrid(list, viewMode, onPlay, currentId) { if (flashId == it) flash.value else 0f }
                } else {
                    trackRows(list)
                }
            }
        }
    }
}

private fun LazyListScope.trackGrid(
    list: List<Track>,
    mode: TracksViewMode,
    onPlay: (String) -> Unit,
    currentId: String?,
    flash: (String) -> Float,
) {
    val gapX = when (mode) { TracksViewMode.Grid2 -> 14.dp; TracksViewMode.Grid4 -> 8.dp; else -> 12.dp }
    val gapY = if (mode == TracksViewMode.Compact2) 8.dp else gapX
    items(list.chunked(mode.columns), key = { "r:${it.first().id}" }) { row ->
        Row(
            Modifier.fillMaxWidth().padding(bottom = gapY),
            horizontalArrangement = Arrangement.spacedBy(gapX),
        ) {
            row.forEach { t ->
                val cell = Modifier.weight(1f).clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { onPlay(t.id) },
                ).jumpGlow({ flash(t.id) }, tint = true)
                val active = t.id == currentId
                if (mode == TracksViewMode.Compact2) CompactCell(t, active, cell)
                else CoverCell(t, mode == TracksViewMode.Grid2, active, cell)
            }
            repeat(mode.columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun CoverCell(track: Track, big: Boolean, active: Boolean, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (big) 6.dp else 4.dp)) {
        val radius = if (big) 16.dp else 12.dp
        // HTML: box-shadow 0 0 0 2px акцентом вокруг обложки играющего трека.
        val ring = if (!active) Modifier else Modifier.drawBehind {
            val w = 2.dp.toPx()
            val r = radius.toPx() + w / 2f
            drawRoundRect(
                EnColors.Accent,
                topLeft = Offset(-w / 2f, -w / 2f),
                size = Size(size.width + w, size.height + w),
                cornerRadius = CornerRadius(r, r),
                style = Stroke(w),
            )
        }
        CoverBox(Modifier.fillMaxWidth().aspectRatio(1f).then(ring), radius, track, targetPx = 512)
        Column(Modifier.padding(horizontal = if (big) 2.dp else 0.dp)) {
            Line(
                track.title,
                if (big) 13.5.sp else 10.5.sp,
                if (active) EnColors.Accent else TextMain,
                if (big) FontWeight.SemiBold else FontWeight.Medium,
            )
            Line(track.artist, if (big) 11.5.sp else 9.5.sp, if (big) Gray400 else Gray500)
        }
    }
}

@Composable
private fun CompactCell(track: Track, active: Boolean, modifier: Modifier) {
    Row(
        modifier
            .drawBehind {
                val w = 1.dp.toPx()
                val y = size.height - w / 2f
                drawLine(Color.White.copy(alpha = 0.06f), Offset(0f, y), Offset(size.width, y), w)
            }
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Line(track.title, 12.5.sp, if (active) EnColors.Accent else TextMain, FontWeight.SemiBold, Modifier.weight(1f).alignByBaseline())
        if (track.duration > 0) {
            Line(formatTime(track.duration), 10.sp, Gray400, modifier = Modifier.alignByBaseline())
        }
    }
}

/** HTML @keyframes enTrackJump: вспышка найденного трека. progress 0 — ничего не рисуется. */
private fun Modifier.jumpGlow(progress: () -> Float, tint: Boolean): Modifier = drawBehind {
    val p = progress()
    if (p <= 0f || p >= 1f) return@drawBehind
    val rise = (p / 0.6f).coerceAtMost(1f)
    val fall = ((p - 0.6f) / 0.4f).coerceIn(0f, 1f)
    val alpha = if (p < 0.6f) 0.85f - 0.4f * rise else 0.45f * (1 - fall)
    val size01 = if (p < 0.6f) rise else 1 - fall
    val radius = 16.dp.toPx()
    // Отступ под строкой списка (8.dp) не подсвечивается.
    val bottom = if (tint) size.height else size.height - 8.dp.toPx()
    val glow = EnColors.Accent.copy(alpha = alpha)
    if (tint) {
        val back = if (p < 0.6f) 0.28f - 0.12f * rise else 0.16f * (1 - fall)
        drawRoundRect(
            EnColors.Accent.copy(alpha = back),
            size = Size(size.width, bottom),
            cornerRadius = CornerRadius(radius, radius),
        )
    }
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        val inner = android.graphics.Path().apply {
            addRoundRect(0f, 0f, size.width, bottom, radius, radius, android.graphics.Path.Direction.CW)
        }
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.color = glow.toArgb()
        paint.setShadowLayer(18.dp.toPx() * size01 + 0.1f, 0f, 0f, glow.toArgb())
        val spread = 2.dp.toPx() * size01
        native.save()
        native.clipOutPath(inner)
        native.drawRoundRect(-spread, -spread, size.width + spread, bottom + spread, radius, radius, paint)
        native.restore()
    }
}

/** Обложка с закруглением (bg-black, object-cover). Нет трека — чёрный квадрат, как пустой `<img>`. */
@Composable
private fun CoverBox(modifier: Modifier, radius: Dp, track: Track?, targetPx: Int = 160) {
    val m = modifier.clip(RoundedCornerShape(radius))
    if (track == null) Box(m.background(Color.Black)) else CoverImage(track, m, targetPx)
}

@Composable
private fun Line(
    text: String,
    size: TextUnit,
    color: Color,
    weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
) {
    BasicText(
        text = text,
        modifier = modifier,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            fontFamily = EnFont,
            fontSize = size,
            lineHeight = size * 1.5f,
            fontWeight = weight,
            color = color,
        ),
    )
}

/** backHeader(title, rightBtn): px-1 mb-4, text-2xl font-bold. */
@Composable
private fun BackHeader(title: String, right: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = title,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFamily = EnFont,
                fontSize = 24.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.6).sp,
                color = TextMain,
                shadow = Shadow(Color.Black.copy(alpha = 0.68f), Offset(0f, 8f), 24f),
            ),
        )
        right()
    }
}

@Composable
private fun EmptyText(text: String, vertical: Dp) {
    BasicText(
        text = text,
        modifier = Modifier.fillMaxWidth().padding(vertical = vertical),
        style = TextStyle(
            fontFamily = EnFont,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = Gray400,
            textAlign = TextAlign.Center,
        ),
    )
}

/** .cat-row для папок, групп и плейлистов. */
@Composable
private fun GroupRow(
    title: String,
    subtitle: String,
    large: Boolean,
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Row(
        Modifier
            .padding(bottom = 8.dp)
            .fillMaxWidth()
            .graphicsLayer {
                val k = if (pressed) 0.992f else 1f
                scaleX = k
                scaleY = k
            }
            .catRowGlass(pressed)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Column(Modifier.weight(1f)) {
            Line(title, if (large) 15.sp else 13.sp, TextMain, if (large) FontWeight.Medium else FontWeight.SemiBold)
            if (large) Spacer(Modifier.height(2.dp))
            Line(subtitle, 11.sp, Gray400)
        }
        BasicText(
            text = "›",
            style = TextStyle(fontFamily = EnFont, fontSize = 18.sp, lineHeight = 18.sp, color = Gray500),
        )
    }
}

/** renderTrackRow(t). */
@Composable
internal fun TrackRow(
    track: Track,
    onPlay: () -> Unit,
    onLike: () -> Unit,
    onDelete: () -> Unit,
    active: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val liked = track.likeStatus == LikeStatus.Like
    val tech = remember(track.format, track.bitDepth, track.sampleRate) { techLine(track) }
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val k = if (pressed) 0.99f else 1f
                scaleX = k
                scaleY = k
            }
            .trackRowGlass(active = active)
            .clickable(interactionSource = source, indication = null, onClick = onPlay)
            .padding(11.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverBox(Modifier.size(48.dp), 12.dp, track)
        Column(Modifier.weight(1f)) {
            Line(track.title, 14.sp, if (active) EnColors.Accent else TextTrack, FontWeight.SemiBold)
            val time = if (track.duration > 0) " · " + formatTime(track.duration) else ""
            Line(track.artist + time, 11.sp, Gray400, modifier = Modifier.padding(top = 2.dp))
            if (tech.isNotEmpty()) Line(tech, 10.sp, TextTech, modifier = Modifier.padding(top = 2.dp))
        }
        TileAction(
            label = "Понравилось",
            ring = if (liked) Emerald400.copy(alpha = 0.45f) else null,
            onClick = onLike,
        ) {
            HtmlSvgIcon(
                likeSvg(liked), size = 19.dp, box = 24f,
                color = if (liked) Emerald400 else Gray400, filter = SvgFilter.TileSmall,
            )
        }
        TileAction(label = "Удалить", ring = null, onClick = onDelete) {
            HtmlSvgIcon(TRASH_SVG, size = 19.dp, box = 24f, color = Gray400, filter = SvgFilter.TileSmall)
        }
    }
}

/** .lib-tile-sm 36x36, active:scale-92. */
@Composable
private fun TileAction(label: String, ring: Color?, onClick: () -> Unit, icon: @Composable () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, tween(150), label = "tileScale")
    Box(
        Modifier
            .size(36.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .libTileGlass(small = true, ring = ring)
            .semantics { contentDescription = label }
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { icon() }
}

/** .limiter-glass-btn */
@Composable
private fun ViewButton(label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .clip(shape)
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
    ) { Line(label, 12.5.sp, Color(0xB8D6D8DF), FontWeight.SemiBold) }
}

/** .accent-btn «+ Создать»: active scale 0.96. */
@Composable
private fun CreateButton(onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, tween(140), label = "createScale")
    Box(
        Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(50))
            .background(
                Brush.verticalGradient(
                    0f to Color(0x57EB8E4A), 0.54f to Color(0x2EE07B39), 1f to Color(0x47803A12),
                )
            )
            .border(1.dp, Color(0x85E07B39), RoundedCornerShape(50))
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) { Line("+ Создать", 12.sp, Color(0xFFF5AA73), FontWeight.SemiBold) }
}

@Composable
private fun DeletePlaylistButton(onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF141416))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(8.dp),
    ) { HtmlSvgIcon(TRASH_SVG, size = 16.dp, box = 24f, color = Rose400) }
}
