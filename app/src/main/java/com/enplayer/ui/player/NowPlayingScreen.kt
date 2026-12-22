package com.enplayer.ui.player

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import android.app.Application
import android.util.AtomicFile
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.enplayer.data.Playlist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.unit.TextUnit
import com.enplayer.ui.theme.hudFrame
import com.enplayer.ui.theme.EnStyle
import com.enplayer.ui.theme.LocalEnPalette
import com.enplayer.ui.library.enSurface
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enplayer.data.LikeStatus
import com.enplayer.data.Track
import com.enplayer.player.RepeatMode
import com.enplayer.ui.components.CoverImage
import com.enplayer.ui.icons.EnIcons
import com.enplayer.ui.icons.HtmlSvgIcon
import com.enplayer.ui.icons.libTileGlass
import com.enplayer.ui.icons.SvgIcon
import com.enplayer.ui.icons.SvgNode
import com.enplayer.ui.library.formatTime
import com.enplayer.ui.theme.EnColors
import com.enplayer.ui.theme.EnFont

private val Gray400 = Color(0xFF9CA3AF)
private val IconGhost = Color(0xFFD4D4D8)

// SVG из #nowPlayingOverlay; <line> записаны как <path>.
private const val LYRICS_SVG = """
<linearGradient id="g" x1="4" y1="3" x2="20" y2="21" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#ffd09e"/>
<stop offset="55%" stop-color="#e88a42"/>
<stop offset="100%" stop-color="#b35314"/>
</linearGradient>
<rect x="4" y="3.5" width="16" height="17" rx="3.5" fill="url(#g)" fill-opacity="0.28" stroke="url(#g)" stroke-width="1.5"/>
<path d="M8 8.5H16" stroke="#ffe0be" stroke-width="1.9" stroke-linecap="round"/>
<path d="M8 12.2H16" stroke="#ffc080" stroke-width="1.9" stroke-linecap="round"/>
<path d="M8 15.9H13" stroke="#e88a42" stroke-width="1.9" stroke-linecap="round"/>
"""

private const val PLAYLIST_SVG = """
<linearGradient id="g" x1="3" y1="5" x2="21" y2="20" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#b8e6ff"/>
<stop offset="55%" stop-color="#58b0f0"/>
<stop offset="100%" stop-color="#1e6ec4"/>
</linearGradient>
<rect x="3.5" y="5.5" width="12" height="2.6" rx="1.3" fill="url(#g)"/>
<rect x="3.5" y="10.8" width="10.5" height="2.6" rx="1.3" fill="url(#g)" fill-opacity="0.62"/>
<rect x="3.5" y="16.1" width="7.5" height="2.6" rx="1.3" fill="url(#g)"/>
<circle cx="17.8" cy="15.8" r="3.6" fill="url(#g)" stroke="#dcf2ff" stroke-opacity="0.55" stroke-width="0.7"/>
<path d="M17.8 14v3.6M16 15.8h3.6" stroke="#101218" stroke-width="1.6" stroke-linecap="round"/>
"""

private const val DOTS_SVG = """
<radialGradient id="d" cx="35%" cy="30%" r="72%">
<stop offset="0%" stop-color="#e4e6ec"/>
<stop offset="50%" stop-color="#9ca0aa"/>
<stop offset="100%" stop-color="#4e525c"/>
</radialGradient>
<circle cx="5" cy="12" r="2.5" fill="url(#d)" stroke="#ffffff" stroke-opacity="0.22" stroke-width="0.45"/>
<circle cx="12" cy="12" r="2.5" fill="url(#d)" stroke="#ffffff" stroke-opacity="0.22" stroke-width="0.45"/>
<circle cx="19" cy="12" r="2.5" fill="url(#d)" stroke="#ffffff" stroke-opacity="0.22" stroke-width="0.45"/>
"""

/**
 * #nowPlayingOverlay (HTML разметка 1216-1349, стили 335-360, 581-680) — только стиль «Классика».
 * Не перенесено в этом шаге: 3 других стиля обложки, режим текста песни, меню «•••», значок качества,
 * переход «показать в папке». Эти кнопки нарисованы как в HTML, но пока без действий.
 */
@Composable
fun NowPlayingScreen(
    track: Track,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    shuffle: Boolean,
    repeatMode: RepeatMode,
    onToggle: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    onLike: () -> Unit,
    onDislike: () -> Unit,
    modifier: Modifier = Modifier,
    showHomeBar: Boolean = true,
    onMenu: () -> Unit = {},
    onLyrics: () -> Unit = {},
    onAddToPlaylist: () -> Unit = {},
) {
    var lyricsStage by rememberSaveable { mutableStateOf(false) }
    val palette = LocalEnPalette.current
    val cyber = palette.style == EnStyle.Cyber
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val dur = if (durationMs > 0) durationMs else (track.duration * 1000).toLong()
    val playedFraction = if (dur > 0) (positionMs.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val shownFraction = dragFraction ?: playedFraction
    val shownMs = (shownFraction * dur).toLong()

    Column(
        modifier
            .fillMaxSize()
            .background(if (cyber) palette.pageBg else Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 10.dp, top = 12.dp, end = 10.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // .art-card: radius 34, min-height 270, bg #0a0a0c; .is-playing img scale(1.03) за 0.5s.
        val scale by animateFloatAsState(if (isPlaying) 1.03f else 1f, tween(500), label = "artScale")
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .heightIn(min = 270.dp)
                .then(
                    if (cyber) Modifier.hudFrame(palette.pageBg, palette.frame, cut = 14.dp).padding(8.dp)
                    else Modifier.clip(RoundedCornerShape(34.dp)).background(Color(0xFF0A0A0C))
                ),
        ) {
            CoverImage(
                track,
                Modifier.fillMaxSize().graphicsLayer {
                    // «Игровой стиль»: обложка без эффектов и тонировки.
                    if (!cyber) { scaleX = scale; scaleY = scale }
                },
                targetPx = 1000,
            )
            // .art-scrim (только «Классика»)
            if (!cyber) Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.28f),
                        0.28f to Color.Transparent,
                        0.72f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.24f),
                    )
                )
            )
            // .np-menu-dots: bottom 8, right 12, 38x34, иконка 26.
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 8.dp, end = 12.dp)
                    .size(width = 42.dp, height = 28.dp)
                    .glass(14.dp, listOf(Color(0x40FFFFFF), Color(0xAD1C1E24)), 0.28f, 0.16f, 0.dp)
                    .semantics { contentDescription = "Действия с треком" }
                    .clickable(role = Role.Button, onClick = onMenu),
                contentAlignment = Alignment.Center,
            ) { HtmlSvgIcon(DOTS_SVG, size = 24.dp, box = 24f) }
            if (lyricsStage) LyricsStage(track, isPlaying, positionMs, dur, onSeek, onEdit = onLyrics)
        }

        // .np-mid-strip: padding 2 6, min-height 40, space-between.
        Row(
            Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StripButton("Текст песни", LYRICS_SVG, { lyricsStage = !lyricsStage })
            QualityBadge(track)
            StripButton("Добавить в плейлист", PLAYLIST_SVG, onAddToPlaylist)
        }

        // .controls-card: radius 32, padding 20 22 22 22, gap 17.
        Column(
            Modifier
                .fillMaxWidth()
                .glass(32.dp, listOf(Color(0xFF212227), Color(0xFF131419), Color(0xFF0F1014)), 0.16f, 0.095f, 12.dp)
                .padding(start = 22.dp, top = 20.dp, end = 22.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(17.dp),
        ) {
            val liked = track.likeStatus == LikeStatus.Like
            val disliked = track.likeStatus == LikeStatus.Dislike
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundButton("Не понравилось", onDislike) {
                    SvgIcon(EnIcons.NpDislike, if (disliked) Color(0xFFEF4444) else Color(0xFFA1A1AA), size = 25.dp)
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    BasicText(
                        track.title.ifEmpty { "Без названия" },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = EnFont, fontSize = 19.sp, lineHeight = 28.5.sp,
                            fontWeight = FontWeight.SemiBold, color = Color.White,
                            letterSpacing = (-0.475).sp, textAlign = TextAlign.Center,
                        ),
                    )
                    // HTML: artist + (album != 'Неизвестный альбом' ? ' · ' + album : '')
                    val sub = track.artist.ifEmpty { "Неизвестный артист" } +
                        if (track.album.isNotEmpty() && track.album != "Неизвестный альбом") " · ${track.album}" else ""
                    BasicText(
                        sub,
                        Modifier.padding(top = 2.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = EnFont, fontSize = 13.sp, lineHeight = 19.5.sp,
                            color = Gray400, textAlign = TextAlign.Center,
                        ),
                    )
                }
                RoundButton("Понравилось", onLike) {
                    SvgIcon(EnIcons.NpLike, if (liked) Color(0xFF45B88F) else Color(0xFFA1A1AA), size = 25.dp)
                }
            }

            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TimeText(formatTime(shownMs / 1000.0))
                    TimeText(formatTime(dur / 1000.0))
                }
                SeekSlider(
                    fraction = shownFraction,
                    onPreview = { dragFraction = it },
                    onCommit = { f ->
                        dragFraction = null
                        if (dur > 0) onSeek((f * dur).toLong())
                    },
                    onCancel = { dragFraction = null },
                )
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GhostButton("Перемешать", EnIcons.Shuffle, active = shuffle, onClick = onShuffle)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    CtrlPill("Предыдущий", 48.dp, onPrev) { SvgIcon(EnIcons.Prev, Color.White, size = 20.dp) }
                    CtrlPill(if (isPlaying) "Пауза" else "Воспроизвести", 68.dp, onToggle) {
                        SvgIcon(if (isPlaying) EnIcons.Pause else EnIcons.Play, Color.White, size = 24.dp)
                    }
                    CtrlPill("Следующий", 48.dp, onNext) { SvgIcon(EnIcons.Next, Color.White, size = 20.dp) }
                }
                GhostButton(
                    "Повтор", EnIcons.Repeat,
                    active = repeatMode != RepeatMode.Off,
                    badge = repeatMode == RepeatMode.One,
                    onClick = onRepeat,
                )
            }
        }

        if (showHomeBar) {
            Box(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .width(118.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.8f))
                )
            }
        }
    }
}

@Composable
private fun TimeText(text: String) {
    BasicText(
        text,
        style = TextStyle(
            fontFamily = EnFont, fontSize = 12.sp, lineHeight = 16.sp,
            fontWeight = FontWeight.Medium, color = Color(0xFFB4B7C0),
            fontFeatureSettings = "tnum",
        ),
    )
}

/** .np-strip-btn: 40x40, цвет #d4d4d8, иконка 25. */
@Composable
private fun StripButton(label: String, icon: String, onClick: () -> Unit = {}) {
    Box(
        Modifier
            .size(42.dp)
            .then(
                if (LocalEnPalette.current.style == EnStyle.Cyber) Modifier.enSurface(LocalEnPalette.current, 12.dp, tile = true)
                else Modifier.libTileGlass()
            )
            .semantics { contentDescription = label }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) { HtmlSvgIcon(icon, size = 22.dp, box = 24f) }
}

/** Кнопка лайка/дизлайка: 36x36, круг. */
@Composable
private fun RoundButton(label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .glass(22.dp, listOf(Color(0xFF232428), Color(0xE014151A)), 0.18f, 0.1f, 4.dp)
            .semantics { contentDescription = label }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** .icon-ghost: 36x36, #d4d4d8; .active — акцент. */
@Composable
private fun GhostButton(
    label: String,
    icon: List<SvgNode>,
    active: Boolean,
    onClick: () -> Unit,
    badge: Boolean = false,
) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .semantics { contentDescription = label }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        SvgIcon(icon, if (active) LocalEnPalette.current.accent else IconGhost, size = 20.dp)
        if (badge) {
            // #repeatOneBadge: 14px круг акцента, «1» 9px bold чёрным, top 4 right 2.
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 2.dp)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(EnColors.Accent),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    "1",
                    style = TextStyle(fontFamily = EnFont, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.Black),
                )
            }
        }
    }
}

/** .ctrl-pill: фон #232326, круглый; боковые 48x48, главная 68x48. */
@Composable
private fun CtrlPill(label: String, width: Dp, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(width = width, height = 48.dp)
            .glass(24.dp, listOf(Color(0xFF32333A), Color(0xFF1E2027), Color(0xFF0F1015)), 0.24f, 0.12f, 8.dp)
            .semantics { contentDescription = label }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/**
 * input.seek-slider: высота 4, трек #2c2c30, заполнение акцентом, ползунок 13px с свечением.
 * Позиция применяется при отпускании/тапе (на время перетаскивания показывается локальное значение).
 */
@Composable
private fun SeekSlider(
    fraction: Float,
    onPreview: (Float) -> Unit,
    onCommit: (Float) -> Unit,
    onCancel: () -> Unit,
) {
    val preview by rememberUpdatedState(onPreview)
    val commit by rememberUpdatedState(onCommit)
    val cancel by rememberUpdatedState(onCancel)
    var last by remember { mutableStateOf(0f) }
    Box(
        Modifier
            .fillMaxWidth()
            .height(24.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset -> commit((offset.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        last = (offset.x / size.width).coerceIn(0f, 1f)
                        preview(last)
                    },
                    onDragEnd = { commit(last) },
                    onDragCancel = { cancel() },
                    onHorizontalDrag = { change, _ ->
                        last = (change.position.x / size.width).coerceIn(0f, 1f)
                        preview(last)
                    },
                )
            }
            .drawBehind {
                val cy = size.height / 2f
                val th = 5.dp.toPx()
                val f = fraction.coerceIn(0f, 1f)
                val x = size.width * f
                val corner = CornerRadius(th / 2, th / 2)
                drawRoundRect(
                    Color.White.copy(alpha = 0.1f),
                    topLeft = Offset(0f, cy - th / 2),
                    size = Size(size.width, th),
                    cornerRadius = corner,
                )
                if (x > 0f) drawRoundRect(
                    Brush.horizontalGradient(
                        listOf(Color(0xE0E2E6EE), Color(0xC7A4A9B6)), startX = 0f, endX = x,
                    ),
                    topLeft = Offset(0f, cy - th / 2),
                    size = Size(x, th),
                    cornerRadius = corner,
                )
                val r = 7.dp.toPx()
                val c = Offset(x.coerceIn(r, size.width - r), cy)
                drawCircle(Color.Black.copy(alpha = 0.4f), r, c.copy(y = cy + 2.dp.toPx()))
                drawCircle(
                    Brush.radialGradient(
                        0f to Color(0xFFF1F3F7), 0.52f to Color(0xFFB4B9C6), 1f to Color(0xFF686D7A),
                        center = Offset(c.x - r * 0.3f, c.y - r * 0.4f), radius = r * 1.7f,
                    ),
                    r, c,
                )
                drawCircle(Color.White.copy(alpha = 0.35f), r, c, style = Stroke(1.dp.toPx()))
            },
    )
}

private class BadgeLook(
    val name: String,
    val nameColor: Color,
    val specColor: Color,
    val fill: List<Color>,
    val edgeTop: Color,
    val edge: Color,
)

/** #npQualityBadge: WAV 32 бит / Hi-Res / FLAC / обычный, цвета из .quality-pill. */
@Composable
private fun QualityBadge(track: Track) {
    val fmt = track.format.uppercase()
    val sr = track.sampleRate
    val bd = track.bitDepth
    val khz = when {
        sr <= 0 -> ""
        sr % 1000 == 0 -> "${sr / 1000} кГц"
        else -> String.format(java.util.Locale.US, "%.1f кГц", sr / 1000.0)
    }
    val specs = listOf(if (bd > 0) "$bd бит" else "", khz).filter { it.isNotEmpty() }.joinToString(" · ")
    if (fmt.isEmpty() && specs.isEmpty()) return

    val look = when {
        bd >= 32 -> BadgeLook(
            "WAV", Color(0xFFFCA5A5), Color(0xFFFECACA),
            listOf(Color(0xFF3D1518), Color(0xFF260A0C)), Color(0x99FCA5A5), Color(0x70F87171),
        )
        bd >= 24 || sr > 48000 -> BadgeLook(
            "Hi-Res", Color(0xFFFDE047), Color(0xFFFEF08A),
            listOf(Color(0xFF3A2E08), Color(0xFF241603)), Color(0x99FDE047), Color(0x70FACC15),
        )
        fmt == "FLAC" -> BadgeLook(
            "FLAC", Color(0xFF93C5FD), Color(0xFFBFDBFE),
            listOf(Color(0xFF132444), Color(0xFF0C1330)), Color(0x9493C5FD), Color(0x6B60A5FA),
        )
        else -> BadgeLook(
            fmt, Color.White, Color(0xFFD6D8DF),
            listOf(Color(0xFF24252A), Color(0xFF12131A)), Color(0x47FFFFFF), Color(0x29FFFFFF),
        )
    }
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .clip(shape)
            .background(Brush.verticalGradient(look.fill))
            .border(1.dp, Brush.verticalGradient(listOf(look.edgeTop, look.edge)), shape)
            .padding(start = 10.dp, top = 6.dp, end = 12.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val base = TextStyle(fontFamily = EnFont, fontSize = 11.sp, fontFeatureSettings = "tnum")
        if (look.name.isNotEmpty()) {
            BasicText(look.name, style = base.copy(color = look.nameColor, fontWeight = FontWeight.Bold))
        }
        if (specs.isNotEmpty()) {
            if (look.name.isNotEmpty()) BasicText("|", style = base.copy(color = Color.White.copy(alpha = 0.25f)))
            BasicText(specs, maxLines = 1, style = base.copy(color = look.specColor, fontWeight = FontWeight.SemiBold))
        }
    }
}

/** Стеклянная поверхность из CSS. В «Игровом стиле» — прежняя скошенная рамка. */
@Composable
private fun Modifier.glass(
    radius: Dp,
    fill: List<Color>,
    edgeTop: Float,
    edge: Float,
    elevation: Dp,
): Modifier {
    val palette = LocalEnPalette.current
    if (palette.style == EnStyle.Cyber) return enSurface(palette, radius, tile = true)
    val shape = RoundedCornerShape(radius)
    return shadow(elevation, shape)
        .clip(shape)
        .background(Brush.verticalGradient(fill))
        .border(
            1.dp,
            Brush.verticalGradient(listOf(Color.White.copy(alpha = edgeTop), Color.White.copy(alpha = edge))),
            shape,
        )
}

/* ---------- Плейлисты: HTML #pickPlaylistSheet, #createPlaylistSheet ---------- */

private const val PL_TAG = "ENplaylists"

enum class PlaylistSheet { Pick, Create }

/**
 * Плейлисты и их сохранение в filesDir/playlists.json.
 * HTML (volna_pl_v5) хранит только id и name; здесь сохраняются и trackIds, так как треки переживают перезапуск.
 */
class PlaylistViewModel(application: Application) : AndroidViewModel(application) {
    private val source = File(application.filesDir, "playlists.json")
    private val file = AtomicFile(source)

    var playlists by mutableStateOf(load())
        private set
    var sheet by mutableStateOf<PlaylistSheet?>(null)
        private set

    /** HTML targetTrackForPlaylist. */
    var target: String? = null
        private set

    init {
        viewModelScope.launch {
            snapshotFlow { playlists }
                .drop(1)
                .conflate()
                .collect { list -> withContext(Dispatchers.IO) { save(list) } }
        }
    }

    fun openPick(trackId: String) {
        target = trackId
        sheet = PlaylistSheet.Pick
    }

    /** Из раздела «Плейлисты» создаётся пустой плейлист. */
    fun openCreate() {
        target = null
        sheet = PlaylistSheet.Create
    }

    fun createFromPick() {
        sheet = PlaylistSheet.Create
    }

    fun close() {
        sheet = null
    }

    fun toggle(playlistId: String) {
        val id = target ?: return
        playlists = playlists.map {
            when {
                it.id != playlistId -> it
                id in it.trackIds -> it.copy(trackIds = it.trackIds - id)
                else -> it.copy(trackIds = it.trackIds + id)
            }
        }
        sheet = null
    }

    fun create(name: String) {
        playlists = playlists + Playlist("pl-${System.currentTimeMillis()}", name, listOfNotNull(target))
        target = null
        sheet = null
    }

    fun remove(trackId: String, playlistId: String) {
        playlists = playlists.map { if (it.id == playlistId) it.copy(trackIds = it.trackIds - trackId) else it }
    }

    fun removeEverywhere(trackId: String) {
        playlists = playlists.map { it.copy(trackIds = it.trackIds - trackId) }
    }

    fun delete(playlistId: String) {
        playlists = playlists.filter { it.id != playlistId }
    }

    private fun load(): List<Playlist> = try {
        val items = JSONArray(String(file.readFully(), Charsets.UTF_8))
        List(items.length()) { i ->
            val o = items.getJSONObject(i)
            val ids = o.getJSONArray("trackIds")
            Playlist(o.getString("id"), o.getString("name"), List(ids.length()) { ids.getString(it) })
        }
    } catch (e: java.io.FileNotFoundException) {
        emptyList()
    } catch (e: Exception) {
        // Повреждённый файл сохраняется в копию, а не затирается.
        Log.e(PL_TAG, "load", e)
        source.copyTo(File(source.path + ".bad"), overwrite = true)
        emptyList()
    }

    private fun save(list: List<Playlist>) {
        val root = JSONArray()
        list.forEach {
            root.put(JSONObject().put("id", it.id).put("name", it.name).put("trackIds", JSONArray(it.trackIds)))
        }
        var out: java.io.FileOutputStream? = null
        try {
            out = file.startWrite()
            out.write(root.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(out)
        } catch (e: Exception) {
            Log.e(PL_TAG, "save", e)
            out?.let { file.failWrite(it) }
        }
    }
}

/** Вызывать всегда (не под if), чтобы отработала анимация закрытия. */
@Composable
fun PlaylistSheets(model: PlaylistViewModel, onToast: (String) -> Unit) {
    val open = model.sheet != null
    BackHandler(enabled = open) { model.close() }

    val fade by animateFloatAsState(if (open) 1f else 0f, tween(280), label = "plFade")

    var name by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(model.sheet) {
        if (model.sheet == PlaylistSheet.Create) {
            name = ""
            delay(180)
            focus.requestFocus()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.64f * fade))
                .then(if (open) Modifier.pointerInput(model) { detectTapGestures { model.close() } } else Modifier)
        )
        val maxSheet = maxHeight * 0.82f

        TmSheet("Добавить в плейлист", model.sheet == PlaylistSheet.Pick, maxSheet, model::close) {
            if (model.playlists.isEmpty()) {
                TmLabel(
                    "Нет плейлистов", 12.sp, Color(0xFF9CA3AF),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp), align = TextAlign.Center,
                )
                AccentButton("Создать плейлист", 12.sp, 10.dp) { model.createFromPick() }
            } else {
                model.playlists.forEach { p ->
                    val has = model.target in p.trackIds
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.05f))
                            .clickable(role = Role.Button) {
                                model.toggle(p.id)
                                onToast("Плейлист обновлён")
                            }
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TmLabel(p.name, 14.sp, Color.White, modifier = Modifier.weight(1f))
                        TmLabel(
                            if (has) "Есть" else "Добавить", 12.sp,
                            if (has) Color(0xFFE07B39) else Color(0xFF9CA3AF), FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        TmSheet("Новый плейлист", model.sheet == PlaylistSheet.Create, maxSheet, model::close) {
            val shape = RoundedCornerShape(16.dp)
            val style = TextStyle(fontFamily = EnFont, fontSize = 14.sp, color = Color.White)
            BasicTextField(
                value = name,
                onValueChange = { name = it.take(48) },
                singleLine = true,
                textStyle = style,
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                decorationBox = { field ->
                    Box(
                        Modifier
                            .clip(shape)
                            .background(Color.White.copy(alpha = 0.05f))
                            .border(1.dp, Color.White.copy(alpha = 0.1f), shape)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        if (name.isEmpty()) BasicText("Название плейлиста", style = style.copy(color = Color(0xFF6B7280)))
                        field()
                    }
                },
            )
            Spacer(Modifier.height(4.dp))
            AccentButton("Создать", 14.sp, 12.dp) {
                val trimmed = name.trim()
                if (trimmed.isEmpty()) {
                    onToast("Введите название")
                } else {
                    model.create(trimmed)
                    onToast("Плейлист создан")
                }
            }
        }
    }
}

/** .accent-btn */
@Composable
private fun AccentButton(label: String, size: TextUnit, vertical: Dp, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val k = if (pressed) 0.96f else 1f
                scaleX = k
                scaleY = k
            }
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    0f to Color(0x57EB8E4A),
                    0.54f to Color(0x2EE07B39),
                    1f to Color(0x47803A12),
                )
            )
            .border(1.dp, Color(0x85E07B39), shape)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .padding(vertical = vertical),
        contentAlignment = Alignment.Center,
    ) { TmLabel(label, size, Color(0xFFF5AA73), FontWeight.SemiBold) }
}

/* ---------- Текст песни: HTML #npLyricsStage и #lyricsSheet ---------- */

private class LyricWord(val start: Double, val end: Double, val text: String)

private class LyricLine(val time: Double, val end: Double?, val text: String, val words: List<LyricWord>?)

private val TimeTag = Regex("""\[\d{1,2}:\d{2}(?:\.\d{1,3})?]|<\d{1,2}:\d{2}(?:\.\d{1,3})?>""")
private val MetaTag = Regex(
    """\[\s*(?:ti|ar|al|by|au|re|ve|la|id|length|offset|tool|source|encoding|title|artist|album|author)\s*:[^\]]*]""",
    RegexOption.IGNORE_CASE,
)
private val SectionTag = Regex(
    """^\s*[\[({]\s*(?:verse|chorus|bridge|intro|outro|pre-?chorus|post-?chorus|hook|ref|refrain|interlude|instrumental|solo|break|куплет|припев|проигрыш|вступление|бридж|аутро|интро)[^\])}]*[\])}]\s*""",
    RegexOption.IGNORE_CASE,
)

/** HTML cleanLyricText(). */
private fun cleanLyric(line: String): String =
    line.replace(TimeTag, "").replace(MetaTag, "").replace(SectionTag, "").replace(Regex("""\s{2,}"""), " ").trim()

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
                if (word.isNotBlank()) {
                    words += LyricWord(from ?: begin, to ?: end ?: ((from ?: begin) + 0.45), word)
                }
                text.append(word)
            } else if (node.nodeType == org.w3c.dom.Node.TEXT_NODE) {
                text.append(node.nodeValue.orEmpty())
            }
        }
        val clean = cleanLyric(text.toString().replace(Regex("""\s+"""), " "))
        if (clean.isEmpty()) null else LyricLine(begin, end, clean, words.ifEmpty { null })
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
        val text = cleanLyric(body)
        if (text.isEmpty()) return@mapNotNull null
        // HTML parseEnhancedLrcWords().
        val tags = Regex("""<(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?>([^<]*)""").findAll(body)
            .map { it.destructured.let { (a, b, c, w) -> lrcSeconds(a, b, c) to w } }
            .filter { it.second.isNotBlank() }.toList()
        val words = tags.mapIndexed { i, (start, w) ->
            LyricWord(start, tags.getOrNull(i + 1)?.first ?: maxOf(start + 0.45, time + 1.0), w)
        }
        LyricLine(time, null, text, words.ifEmpty { null })
    }.sortedBy { it.time }
    if (lrc.isNotEmpty()) return lrc
    val lines = plain.lines().map(::cleanLyric).filter { it.isNotEmpty() }
    if (lines.isEmpty()) return emptyList()
    val dur = if (durationSec > 10) durationSec else 180.0
    val step = dur * 0.92 / lines.size
    return lines.mapIndexed { i, t -> LyricLine(dur * 0.04 + i * step, null, t, null) }
}

@Composable
private fun LyricsStage(
    track: Track,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    onEdit: () -> Unit,
) {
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
    val active by remember(lines) { derivedStateOf { lines.indexOfLast { now >= it.time - 0.06 }.coerceAtLeast(0) } }
    val list = rememberLazyListState()
    val density = LocalDensity.current
    LaunchedEffect(active, lines) {
        if (lines.isNotEmpty()) {
            val above = with(density) { (72.dp + 14.dp).toPx() }
            list.animateScrollToItem(active, -(list.layoutInfo.viewportSize.height / 2 - above).toInt().coerceAtLeast(0))
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(34.dp))
            .background(Color(0xEB08080A))
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Box(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            TmLabel(
                "Ред.", 12.sp, Color(0xFFD1D5DB), FontWeight.Medium,
                Modifier.align(Alignment.CenterEnd).clickable(role = Role.Button, onClick = onEdit).padding(4.dp),
            )
        }
        if (lines.isEmpty()) {
            TmLabel(
                "У этого трека пока нет текста.", 14.sp, Color(0xFF9CA3AF),
                modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp), align = TextAlign.Center,
            )
        } else LazyColumn(
            state = list,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(top = 72.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            itemsIndexed(lines) { i, line ->
                val current = i == active
                val scale by animateFloatAsState(if (current) 1.03f else 0.94f, tween(260), label = "amLine")
                val text = if (current) sweep(line, lines.getOrNull(i + 1)?.time, now) else null
                val style = TextStyle(
                    fontFamily = EnFont, fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold,
                    color = if (current) Color(0x52E8EBF2) else Color(0x47E2E5EC), textAlign = TextAlign.Center,
                    shadow = Shadow(Color(0x94000000), Offset(0f, 4f), 10f),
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
                if (text != null) BasicText(text, modifier, style) else BasicText(line.text, modifier, style)
            }
        }
    }
}

/** Заливка слов активной строки (.w-done / .w-sweeping). Без таймингов слов — по длине слова. */
private fun sweep(line: LyricLine, nextTime: Double?, now: Double) = buildAnnotatedString {
    val words = line.words ?: run {
        val parts = line.text.split(" ").filter { it.isNotEmpty() }
        val total = parts.sumOf { it.length }.coerceAtLeast(1)
        val span = ((line.end ?: nextTime ?: (line.time + 4.0)) - line.time).coerceAtLeast(0.5)
        var at = line.time
        parts.map { w ->
            val d = span * w.length / total
            LyricWord(at, at + d, w).also { at += d }
        }
    }
    words.forEachIndexed { i, w ->
        val text = w.text.trim()
        val f = ((now - w.start) / (w.end - w.start).coerceAtLeast(0.05)).coerceIn(0.0, 1.0)
        val filled = if (f >= 0.92) text.length else (text.length * f).toInt()
        withStyle(SpanStyle(color = Color(0xFFEEF0F5))) { append(text.take(filled)) }
        withStyle(SpanStyle(color = Color(0x47FFFFFF))) { append(text.drop(filled)) }
        if (i < words.lastIndex) append(" ")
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

    fun merge(track: Track): Track =
        saved[track.id]?.let { track.copy(lyrics = it.first, syncedLyrics = it.second) } ?: track

    /** HTML saveLyricsBtn. */
    fun save(id: String, value: String) {
        val v = value.trim()
        val entry = if (Ttml.containsMatchIn(v)) {
            val lines = parseTtml(v)
            if (lines.isEmpty()) v to "" else lines.joinToString("\n") { it.text } to v
        } else if (Regex("""^\[\d{1,2}:\d{2}""", RegexOption.MULTILINE).containsMatchIn(v)) {
            v.lines().map(::cleanLyric).filter { it.isNotEmpty() }.joinToString("\n") to v
        } else {
            v to ""
        }
        saved = saved + (id to entry)
        editing = false
        var out: java.io.FileOutputStream? = null
        try {
            val root = JSONObject()
            saved.forEach { (key, e) -> root.put(key, JSONArray().put(e.first).put(e.second)) }
            out = file.startWrite()
            out.write(root.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(out)
        } catch (e: Exception) {
            Log.e("ENlyrics", "save", e)
            out?.let { file.failWrite(it) }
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
    val open = model.target != null && track != null
    BackHandler(enabled = open) { model.close() }
    var last by remember { mutableStateOf(track) }
    if (track != null && track != last) last = track
    var draft by remember { mutableStateOf("") }
    LaunchedEffect(model.target, model.editing) {
        if (model.editing) draft = track?.let { it.syncedLyrics.ifEmpty { it.lyrics } }.orEmpty()
    }

    BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
        if (open) Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.64f))
                .pointerInput(model) { detectTapGestures { model.close() } }
        )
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
                AccentButton("Изменить", 12.sp, 6.dp) { model.edit() }
                BasicText(t.lyrics, style = style.copy(fontSize = 16.sp, lineHeight = 26.sp, color = Color(0xFFE5E7EB)))
            }
        }
    }
}
