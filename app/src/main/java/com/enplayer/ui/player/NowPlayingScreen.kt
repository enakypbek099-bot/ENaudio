package com.enplayer.ui.player

import com.enplayer.ui.theme.hudFrame
import com.enplayer.ui.theme.EnStyle
import com.enplayer.ui.theme.LocalEnPalette
import com.enplayer.ui.library.enSurface
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import com.enplayer.ui.icons.SvgIcon
import com.enplayer.ui.icons.SvgNode
import com.enplayer.ui.library.formatTime
import com.enplayer.ui.theme.EnColors
import com.enplayer.ui.theme.EnFont

private val Gray400 = Color(0xFF9CA3AF)
private val IconGhost = Color(0xFFD4D4D8)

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
                    .size(width = 38.dp, height = 34.dp)
                    .semantics { contentDescription = "Действия с треком" }
                    .clickable(role = Role.Button, onClick = onMenu),
                contentAlignment = Alignment.Center,
            ) { SvgIcon(EnIcons.NpDots, Color.White, size = 26.dp) }
        }

        // .np-mid-strip: padding 2 6, min-height 40, space-between.
        Row(
            Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StripButton("Текст песни", EnIcons.NpLyrics, onLyrics)
            QualityBadge(track)
            StripButton("Добавить в плейлист", EnIcons.NpAddPlaylist)
        }

        // .controls-card: radius 32, padding 20 22 22 22, gap 17.
        Column(
            Modifier
                .fillMaxWidth()
                .enSurface(palette, 32.dp)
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
                RoundButton("Понравилось", onLike) {
                    SvgIcon(EnIcons.NpLike, if (liked) Color(0xFF45B88F) else Color(0xFFA1A1AA), size = 22.dp)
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
                RoundButton("Не понравилось", onDislike) {
                    SvgIcon(EnIcons.NpDislike, if (disliked) Color(0xFFEF4444) else Color(0xFFA1A1AA), size = 22.dp)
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
            fontWeight = FontWeight.Medium, color = Color(0xFFE5E7EB),
            fontFeatureSettings = "tnum",
        ),
    )
}

/** .np-strip-btn: 40x40, цвет #d4d4d8, иконка 25. */
@Composable
private fun StripButton(label: String, icon: List<SvgNode>, onClick: () -> Unit = {}) {
    Box(
        Modifier
            .size(42.dp)
            .enSurface(LocalEnPalette.current, 12.dp, tile = true)
            .semantics { contentDescription = label }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) { SvgIcon(icon, IconGhost, size = 25.dp) }
}

/** Кнопка лайка/дизлайка: 36x36, круг. */
@Composable
private fun RoundButton(label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .enSurface(LocalEnPalette.current, 18.dp, tile = true)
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
            .enSurface(LocalEnPalette.current, 24.dp, tile = true)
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
    val accent = LocalEnPalette.current.accent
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
                val th = 4.dp.toPx()
                val f = fraction.coerceIn(0f, 1f)
                val x = size.width * f
                drawRoundRect(
                    Color(0xFF2C2C30),
                    topLeft = Offset(0f, cy - th / 2),
                    size = androidx.compose.ui.geometry.Size(size.width, th),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(th / 2, th / 2),
                )
                drawRoundRect(
                    accent,
                    topLeft = Offset(0f, cy - th / 2),
                    size = androidx.compose.ui.geometry.Size(x, th),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(th / 2, th / 2),
                )
                val r = 6.5.dp.toPx()
                val tx = x.coerceIn(r, size.width - r)
                drawCircle(accent.copy(alpha = 0.25f), r + 5.dp.toPx(), Offset(tx, cy))
                drawCircle(accent, r, Offset(tx, cy))
            },
    )
}

/** #npQualityBadge: «FLAC | 16 бит · 44.1 кГц». */
@Composable
private fun QualityBadge(track: Track) {
    val sr = track.sampleRate
    val khz = when {
        sr <= 0 -> ""
        sr % 1000 == 0 -> "${sr / 1000} кГц"
        else -> String.format(java.util.Locale.US, "%.1f кГц", sr / 1000.0)
    }
    val bits = if (track.bitDepth > 0) "${track.bitDepth} бит" else ""
    val specs = listOf(bits, khz).filter { it.isNotEmpty() }.joinToString(" · ")
    val text = listOf(track.format.uppercase(), specs).filter { it.isNotEmpty() }.joinToString(" | ")
    if (text.isEmpty()) return
    BasicText(
        text,
        Modifier
            .enSurface(LocalEnPalette.current, 20.dp)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        maxLines = 1,
        style = TextStyle(
            fontFamily = EnFont, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            color = Color(0xFFD6D8DF), fontFeatureSettings = "tnum",
        ),
    )
}
