package com.enplayer.ui.player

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
 * переход «показать в папке», лист «В плейлист». Эти кнопки нарисованы как в HTML, но пока без действий.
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
) {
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
        }

        // .np-mid-strip: padding 2 6, min-height 40, space-between.
        Row(
            Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StripButton("Текст песни", LYRICS_SVG, onLyrics)
            QualityBadge(track)
            StripButton("Добавить в плейлист", PLAYLIST_SVG)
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
