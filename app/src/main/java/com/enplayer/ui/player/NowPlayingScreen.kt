package com.enplayer.ui.player

import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import com.enplayer.data.LibraryViewModel
import com.enplayer.player.PlayerViewModel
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Path
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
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
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.semantics.onClick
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
    onShowInLibrary: () -> Unit = {},
) {
    var lyricsStage by rememberSaveable { mutableStateOf(false) }
    val appContext = LocalContext.current
    remember { PlayerStyle.load(appContext); true }
    // В режиме текста стили не действуют (:not(.lyrics-mode)).
    val look = if (lyricsStage) "classic" else PlayerStyle.current
    val full = look == "fullscreen"
    val flat = look == "carousel" || look == "vinyl"
    if (full) HideSystemBars()
    val visMode = remember(appContext, track.id) { readVisMode(appContext) }
    val visAutoHideEnabled = remember(appContext, track.id) { readVisAutoHide(appContext) }
    val visActive = visMode != "off" && !lyricsStage
    val visAuto = visActive && visAutoHideEnabled
    var visAutoMode by remember { mutableStateOf("full") } // "full" | "compact" | "immersive"
    var visTimerToken by remember { mutableIntStateOf(0) }
    var visDelayMs by remember { mutableLongStateOf(3500L) }
    LaunchedEffect(visAuto, visTimerToken) {
        if (!visAuto) {
            visAutoMode = "full"
            return@LaunchedEffect
        }
        delay(visDelayMs)
        visAutoMode = "immersive"
    }
    fun showVisFull(ms: Long = 5000L) {
        visAutoMode = "full"
        visDelayMs = ms
        visTimerToken++
    }
    fun showVisCompact(ms: Long = 5000L) {
        visAutoMode = "compact"
        visDelayMs = ms
        visTimerToken++
    }
    val visImmersive = visAuto && visAutoMode == "immersive"
    val visCompact = visAuto && visAutoMode == "compact"
    val visFullOverlay = visImmersive || visCompact
    val visChromeAlpha by animateFloatAsState(if (visFullOverlay) 0f else 1f, tween(420), label = "visChrome")
    val visShiftPx by animateFloatAsState(if (visFullOverlay) 14f else 0f, tween(420), label = "visShift")

    val palette = LocalEnPalette.current
    val cyber = palette.style == EnStyle.Cyber
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val dur = if (durationMs > 0) durationMs else (track.duration * 1000).toLong()
    val playedFraction = if (dur > 0) (positionMs.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val shownFraction = dragFraction ?: playedFraction
    val shownMs = (shownFraction * dur).toLong()

    // HTML wakeLyricsHud(): в режиме текста кнопки скрываются через 4.5 с и появляются при касании.
    val lyricsModel: LyricsViewModel = viewModel()
    var hud by remember { mutableStateOf(true) }
    var wake by remember { mutableStateOf(0) }
    var hold by remember { mutableStateOf(false) }
    LaunchedEffect(lyricsStage, wake, hold) {
        hud = true
        if (lyricsStage && !hold) {
            delay(4500)
            hud = false
        }
    }
    val hudAlpha by animateFloatAsState(if (hud || !lyricsStage) 1f else 0f, tween(350), label = "hud")
    BackHandler(enabled = lyricsStage && lyricsModel.target == null && !lyricsModel.presetsOpen) { lyricsStage = false }

    Box(
        modifier
            .fillMaxSize()
            // Касание только будит кнопки и не перехватывается.
            .pointerInput(visAuto, visAutoMode) {
                awaitPointerEventScope {
                    while (true) {
                        if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) {
                            wake++
                            if (visAuto && visAutoMode == "full") {
                                visDelayMs = 5000L
                                visTimerToken++
                            }
                        }
                    }
                }
            }
            .background(if (visFullOverlay) Color(0xFF020203) else if (cyber) palette.pageBg else Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                if (visAuto) showVisFull(5000L)
            },
    ) {
        if (visFullOverlay) {
            NowPlayingVisualizerCanvas(
                mode = visMode,
                title = track.title.ifEmpty { "ENplayer" },
                isPlaying = isPlaying,
                modifier = Modifier.fillMaxSize(),
            )
            if (visCompact) {
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 26.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CtrlPill("Предыдущий", 48.dp, { onPrev(); showVisCompact(5000L) }) {
                        SvgIcon(EnIcons.Prev, Color.White, size = 20.dp)
                    }
                    CtrlPill(if (isPlaying) "Пауза" else "Воспроизвести", 68.dp, { onToggle(); showVisCompact(5000L) }) {
                        SvgIcon(if (isPlaying) EnIcons.Pause else EnIcons.Play, Color.White, size = 24.dp)
                    }
                    CtrlPill("Следующий", 48.dp, { onNext(); showVisCompact(5000L) }) {
                        SvgIcon(EnIcons.Next, Color.White, size = 20.dp)
                    }
                }
            }
        }
        if (!visFullOverlay) Column(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = if (visActive) visChromeAlpha else 1f
                    translationY = if (visActive) visShiftPx * density else 0f
                }
                .then(if (full) Modifier else Modifier.statusBarsPadding())
                .navigationBarsPadding()
                .then(
                    if (full) Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                    else Modifier.padding(start = 10.dp, top = 12.dp, end = 10.dp, bottom = 10.dp)
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        // .art-card: radius 34, min-height 270, bg #0a0a0c; .is-playing img scale(1.03) за 0.5s.
        val scale by animateFloatAsState(if (isPlaying) 1.03f else 1f, tween(500), label = "artScale")
        // HTML #artCard click: касание обложки показывает трек в списке (кроме режима текста).
        val showInLibrary by rememberUpdatedState(onShowInLibrary)
        val coverTap = if (lyricsStage || visActive) Modifier else Modifier
            .semantics {
                onClick(label = "Показать трек в списке") {
                    showInLibrary()
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    // Нажатия на «•••» и боковые обложки карусели уже заняты ими и сюда не проходят.
                    val down = awaitFirstDown()
                    // Свайп и удержание нажатием не считаются.
                    val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        var released: PointerInputChange? = null
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed ||
                                (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                            ) break
                            if (!change.pressed) {
                                released = change
                                break
                            }
                        }
                        released
                    }
                    if (up != null) {
                        up.consume()
                        showInLibrary()
                    }
                }
            }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .heightIn(min = 270.dp)
                .then(
                    if (full) Modifier.bleed(12.dp).clipToBounds().background(Color.Black)
                    else if (flat) Modifier
                    else if (cyber) Modifier.hudFrame(palette.pageBg, palette.frame, cut = 14.dp).padding(8.dp)
                    else Modifier.clip(RoundedCornerShape(34.dp)).background(Color(0xFF0A0A0C))
                )
                .then(coverTap),
        ) {
            if (visActive) {
                if (!visFullOverlay) {
                    NowPlayingVisualizerCanvas(
                        mode = visMode,
                        title = track.title.ifEmpty { "ENplayer" },
                        isPlaying = isPlaying,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else if (look == "carousel") CarouselCover(track)
            else if (look == "vinyl") VinylCover(track, isPlaying)
            else {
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
                // #artCard::after в полном экране.
                if (full) Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(0.42f)
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.65f to Color.Black.copy(alpha = 0.72f),
                                // Сплошной чёрный у самого края: обложка растворяется в фоне.
                                0.92f to Color.Black,
                                1f to Color.Black,
                            )
                        )
                )
            }
            // В режиме текста «•••» не рисуется, чтобы не просвечивал.
            if (!lyricsStage) Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 8.dp, end = if (full) 24.dp else 12.dp)
                    .size(width = 42.dp, height = 28.dp)
                    .glass(14.dp, DotsGlass)
                    .semantics { contentDescription = "Действия с треком" }
                    .clickable(role = Role.Button, onClick = onMenu),
                contentAlignment = Alignment.Center,
            ) { HtmlSvgIcon(DOTS_SVG, size = 24.dp, box = 24f) }
            if (lyricsStage) LyricsStage(
                track, isPlaying, positionMs, dur, onSeek, onEdit = onLyrics,
                hudVisible = hud, onHold = { hold = it }, model = lyricsModel,
            )
        }

        // В режиме текста скрыто, как .lyrics-mode в HTML.
        if (!lyricsStage) Row(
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
                .graphicsLayer { alpha = hudAlpha }
                .then(
                    if (lyricsStage) Modifier.padding(horizontal = 12.dp).padding(top = 4.dp, bottom = 6.dp)
                    else Modifier
                        .glass(32.dp, ControlsGlass)
                        .padding(start = 22.dp, top = 20.dp, end = 22.dp, bottom = 22.dp)
                ),
            verticalArrangement = Arrangement.spacedBy(17.dp),
        ) {
            if (!lyricsStage) {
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
                    // HTML #npJumpFolderBtn: название и исполнитель показывают трек в списке.
                    val jumpSource = remember { MutableInteractionSource() }
                    val jumpPressed by jumpSource.collectIsPressedAsState()
                    Column(
                        Modifier
                            .weight(1f)
                            .graphicsLayer {
                                val k = if (jumpPressed) 0.98f else 1f
                                scaleX = k
                                scaleY = k
                            }
                            .clip(RoundedCornerShape(12.dp))
                            .semantics { contentDescription = "Показать трек в списке" }
                            .clickable(
                                interactionSource = jumpSource,
                                indication = null,
                                role = Role.Button,
                                onClick = onShowInLibrary,
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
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
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = if (lyricsStage) Arrangement.Center else Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!lyricsStage) GhostButton("Перемешать", EnIcons.Shuffle, active = shuffle, onClick = onShuffle)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(if (lyricsStage) 16.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CtrlPill("Предыдущий", 48.dp, { onPrev(); if (visAuto) showVisCompact(5000L) }) { SvgIcon(EnIcons.Prev, Color.White, size = 20.dp) }
                    CtrlPill(if (isPlaying) "Пауза" else "Воспроизвести", 68.dp, { onToggle(); if (visAuto) showVisFull(5000L) }) {
                        SvgIcon(if (isPlaying) EnIcons.Pause else EnIcons.Play, Color.White, size = 24.dp)
                    }
                    CtrlPill("Следующий", 48.dp, { onNext(); if (visAuto) showVisCompact(5000L) }) { SvgIcon(EnIcons.Next, Color.White, size = 20.dp) }
                }
                if (!lyricsStage) GhostButton(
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
            .glass(22.dp, RoundGlass)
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
            .glass(24.dp, PillGlass)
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

private val DOLBY_WORDS = Regex(
    """dolby|atmos|dby1|\bac-?3\b|\be-?ac-?3\b|\bec[+-]?3\b|truehd|\bjoc\b|\bddp\b|dd\+""",
    RegexOption.IGNORE_CASE,
)
private val DOLBY_MIMES = setOf("audio/ac3", "audio/eac3", "audio/eac3-joc", "audio/ac4", "audio/true-hd")

private class CodecInfo(val dolby: Boolean = false, val sampleRate: Int = 0)

private fun readCodec(context: android.content.Context, url: String): CodecInfo {
    val extractor = MediaExtractor()
    return try {
        extractor.setDataSource(context, Uri.parse(url), null)
        val audio = (0 until extractor.trackCount).map { extractor.getTrackFormat(it) }
            .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
        if (audio == null) CodecInfo() else CodecInfo(
            dolby = audio.getString(MediaFormat.KEY_MIME) in DOLBY_MIMES,
            sampleRate = if (audio.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                audio.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else 0,
        )
    } catch (e: Exception) {
        CodecInfo()
    } finally {
        extractor.release()
    }
}

/** Белый символ Dolby (две встречные D) на чёрном и частота. */
@Composable
private fun DolbyBadge(khz: String) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .clip(shape)
            .background(Color.Black)
            .border(1.dp, Color.White.copy(alpha = 0.26f), shape)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) { contentDescription = "Dolby" },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(width = 24.dp, height = 14.dp)) {
            val u = size.width / 24f
            // side = 1 — левая D, -1 — зеркальная правая.
            for (side in listOf(1f, -1f)) {
                fun x(v: Float) = (12f + (v - 12f) * side) * u
                val path = Path().apply {
                    moveTo(x(1.5f), u)
                    lineTo(x(5.1f), u)
                    cubicTo(x(8.6f), u, x(11f), 3.4f * u, x(11f), 7f * u)
                    cubicTo(x(11f), 10.6f * u, x(8.6f), 13f * u, x(5.1f), 13f * u)
                    lineTo(x(1.5f), 13f * u)
                    close()
                }
                drawPath(path, Color.White)
            }
        }
        if (khz.isNotEmpty()) {
            BasicText(
                khz, maxLines = 1,
                style = TextStyle(
                    fontFamily = EnFont, fontSize = 11.sp, color = Color.White,
                    fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum",
                ),
            )
        }
    }
}

/** Серый объёмный значок WAV: нижняя «грань», выпуклый градиент и блик. Без анимации. */
@Composable
private fun WavBadge(specs: String) {
    val shape = RoundedCornerShape(50)
    val base = TextStyle(
        fontFamily = EnFont, fontSize = 11.sp, fontFeatureSettings = "tnum",
        shadow = Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, 2f), 2f),
    )
    Row(
        Modifier
            .drawBehind {
                drawRoundRect(
                    Color(0xFF26272C),
                    topLeft = Offset(0f, 2.5.dp.toPx()),
                    size = size,
                    cornerRadius = CornerRadius(size.height / 2f),
                )
            }
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    0f to Color(0xFF9A9DA6),
                    0.45f to Color(0xFF60636C),
                    1f to Color(0xFF3C3E45),
                )
            )
            .border(
                1.dp,
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.7f), Color.White.copy(alpha = 0.08f))),
                shape,
            )
            .padding(start = 11.dp, top = 6.dp, end = 12.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText("WAV", style = base.copy(color = Color.White, fontWeight = FontWeight.Bold))
        if (specs.isNotEmpty()) {
            BasicText("|", style = base.copy(color = Color.White.copy(alpha = 0.4f)))
            BasicText(specs, maxLines = 1, style = base.copy(color = Color(0xFFF1F2F5), fontWeight = FontWeight.SemiBold))
        }
    }
}

/** #npQualityBadge: WAV 32 бит / Hi-Res / FLAC / обычный, цвета из .quality-pill. */
@Composable
private fun QualityBadge(track: Track) {
    val fmt = track.format.uppercase()
    val context = LocalContext.current.applicationContext
    // Кодек читается из самого файла: в M4A/MP4 Dolby по расширению не виден.
    val codec by produceState(CodecInfo(), track.url) {
        value = CodecInfo()
        value = withContext(Dispatchers.IO) { readCodec(context, track.url) }
    }
    val dolby = codec.dolby || DOLBY_WORDS.containsMatchIn(
        listOf(track.format, track.folder, track.title, track.album).joinToString(" "),
    )
    val sr = if (dolby && track.sampleRate <= 0) codec.sampleRate else track.sampleRate
    val bd = track.bitDepth
    val khz = when {
        sr <= 0 -> ""
        sr % 1000 == 0 -> "${sr / 1000} кГц"
        else -> String.format(java.util.Locale.US, "%.1f кГц", sr / 1000.0)
    }
    val specs = listOf(if (bd > 0) "$bd бит" else "", khz).filter { it.isNotEmpty() }.joinToString(" · ")
    if (dolby) {
        DolbyBadge(khz)
        return
    }
    if (fmt.isEmpty() && specs.isEmpty()) return
    if (fmt == "WAV" || bd >= 32) {
        WavBadge(specs)
        return
    }

    val look = when {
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

/** Слой box-shadow: смещение по Y, размытие и цвет из CSS (в dp). */
internal class CssShadow(val y: Float, val blur: Float, val color: Color)

/** Значения одной CSS-поверхности: linear-gradient, рамка 1px, inset-блик и внешние тени. */
internal class CssGlass(
    val deg: Float,
    val stops: List<Pair<Float, Color>>,
    val border: Color,
    val borderTop: Color,
    val insetTop: Color,
    val shadows: List<CssShadow>,
    val base: Color = Color.Transparent,
    val insetBottom: Color = Color.Transparent,
)

private fun white(a: Float) = Color.White.copy(alpha = a)
private fun black(a: Float) = Color.Black.copy(alpha = a)

/** #openMenuBtn (inline-стиль) и filter: drop-shadow из .np-menu-dots. */
private val DotsGlass = CssGlass(
    deg = 170f,
    stops = listOf(0f to white(0.12f), 1f to Color(28, 30, 36).copy(alpha = 0.68f)),
    border = white(0.16f), borderTop = white(0.28f), insetTop = white(0.18f),
    shadows = listOf(CssShadow(4f, 12f, black(0.45f)), CssShadow(1f, 4f, black(0.85f))),
)

/** .controls-card */
private val ControlsGlass = CssGlass(
    deg = 168f,
    stops = listOf(0f to white(0.062f), 0.42f to white(0.016f), 1f to Color(15, 16, 20).copy(alpha = 0.84f)),
    border = white(0.095f), borderTop = white(0.16f), insetTop = white(0.1f),
    shadows = listOf(CssShadow(12f, 28f, black(0.44f))),
    base = Color(18, 19, 24).copy(alpha = 0.78f),
)

/** #npLikeBtn и #npDislikeBtn (inline-стиль). */
private val RoundGlass = CssGlass(
    deg = 170f,
    stops = listOf(0f to white(0.065f), 1f to Color(20, 21, 26).copy(alpha = 0.88f)),
    border = white(0.1f), borderTop = white(0.18f), insetTop = white(0.1f),
    shadows = listOf(CssShadow(4f, 10f, black(0.38f))),
)

/** .ctrl-pill */
private val PillGlass = CssGlass(
    deg = 172f,
    stops = listOf(
        0f to white(0.09f),
        0.52f to Color(30, 32, 39).copy(alpha = 0.92f),
        1f to Color(15, 16, 21).copy(alpha = 0.96f),
    ),
    border = white(0.12f), borderTop = white(0.24f), insetTop = white(0.16f),
    shadows = listOf(CssShadow(8f, 18f, black(0.48f))),
    insetBottom = black(0.5f),
)

/** Рисует CSS-поверхность. backdrop-filter здесь не воспроизводится. */
internal fun Modifier.cssGlass(radius: Dp, look: CssGlass): Modifier = drawBehind {
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        val px = density
        val w = size.width
        val h = size.height
        val r = minOf(radius.toPx(), w / 2f, h / 2f)
        fun round(l: Float, t: Float, right: Float, bottom: Float, corner: Float) =
            android.graphics.Path().apply {
                val c = corner.coerceAtLeast(0f)
                addRoundRect(l, t, right, bottom, c, c, android.graphics.Path.Direction.CW)
            }
        val outer = round(0f, 0f, w, h, r)
        val inner = round(px, px, w - px, h - px, r - px)
        fun paint() = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

        // box-shadow виден только снаружи элемента.
        native.save()
        native.clipOutPath(outer)
        look.shadows.forEach {
            val p = paint()
            p.color = android.graphics.Color.BLACK
            p.setShadowLayer(it.blur * px * 0.866f, 0f, it.y * px, it.color.toArgb())
            native.drawPath(outer, p)
        }
        native.restore()

        if (look.base != Color.Transparent) {
            native.drawPath(outer, paint().apply { color = look.base.toArgb() })
        }

        // linear-gradient(<deg>)
        val rad = Math.toRadians(look.deg.toDouble())
        val dx = kotlin.math.sin(rad).toFloat()
        val dy = -kotlin.math.cos(rad).toFloat()
        val half = (kotlin.math.abs(w * dx) + kotlin.math.abs(h * dy)) / 2f
        native.drawPath(outer, paint().apply {
            color = android.graphics.Color.BLACK
            shader = android.graphics.LinearGradient(
                w / 2f - dx * half, h / 2f - dy * half, w / 2f + dx * half, h / 2f + dy * half,
                IntArray(look.stops.size) { look.stops[it].second.toArgb() },
                FloatArray(look.stops.size) { look.stops[it].first },
                android.graphics.Shader.TileMode.CLAMP,
            )
        })

        // inset 0 1px 0 и inset 0 -1px 2px
        fun inset(color: Color, offset: Float, blur: Float) {
            if (color == Color.Transparent) return
            val ring = android.graphics.Path().apply {
                fillType = android.graphics.Path.FillType.EVEN_ODD
                addRect(-w, -h, 2 * w, 2 * h, android.graphics.Path.Direction.CW)
                addPath(inner, 0f, offset)
            }
            val p = paint()
            p.color = color.toArgb()
            if (blur > 0f) p.maskFilter =
                android.graphics.BlurMaskFilter(blur * 0.866f, android.graphics.BlurMaskFilter.Blur.NORMAL)
            native.save()
            native.clipPath(inner)
            native.drawPath(ring, p)
            native.restore()
        }
        inset(look.insetTop, px, 0f)
        inset(look.insetBottom, -px, 2f * px)

        // border 1px с отдельным border-top-color
        val top = android.graphics.Path().apply {
            moveTo(0f, 0f)
            lineTo(w, 0f)
            lineTo(w - r, r)
            lineTo(r, r)
            close()
        }
        fun edge(color: Color, isTop: Boolean) {
            native.save()
            native.clipOutPath(inner)
            if (isTop) native.clipPath(top) else native.clipOutPath(top)
            native.drawPath(outer, paint().apply { this.color = color.toArgb() })
            native.restore()
        }
        edge(look.borderTop, true)
        edge(look.border, false)
    }
}

/** Стеклянная поверхность из CSS. В «Игровом стиле» — прежняя скошенная рамка. */
@Composable
private fun Modifier.glass(radius: Dp, look: CssGlass): Modifier {
    val palette = LocalEnPalette.current
    if (palette.style == EnStyle.Cyber) return enSurface(palette, radius, tile = true)
    return cssGlass(radius, look).clip(RoundedCornerShape(radius))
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
internal fun AccentButton(label: String, size: TextUnit, vertical: Dp, onClick: () -> Unit) {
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

/* ---------- HTML PLAYER_STYLES: «3D-вид» ---------- */

/** Выбранный стиль плеера (HTML localStorage enplayer_player_style_v1). */
object PlayerStyle {
    var current by mutableStateOf("classic")
        private set
    private var loaded = false

    fun load(context: android.content.Context) {
        if (loaded) return
        loaded = true
        current = context.getSharedPreferences("enplayer", 0).getString("enplayer_player_style_v1", null) ?: "classic"
    }

    fun pick(context: android.content.Context, key: String) {
        current = key
        context.getSharedPreferences("enplayer", 0).edit().putString("enplayer_player_style_v1", key).apply()
    }
}

/** HTML requestFullscreen(): системные панели скрыты, пока открыт этот стиль. */
@Composable
private fun HideSystemBars() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? android.app.Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

/** margin: 0 -12px */
private fun Modifier.bleed(extra: Dp): Modifier = layout { measurable, constraints ->
    val px = extra.roundToPx()
    val width = constraints.maxWidth + 2 * px
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-px, 0) }
}

/** 3D-карусель: предыдущая, текущая и следующая обложки. */
@Composable
private fun BoxScope.CarouselCover(track: Track) {
    val library: LibraryViewModel = viewModel()
    val player: PlayerViewModel = viewModel()
    // Слева — реально прослушанный, справа — тот, что включится следующим. Нет трека — пусто.
    val prev = player.previousId?.let { library.track(it) }
    val next = player.upcomingId?.takeIf { it != track.id }?.let { library.track(it) }
    BoxWithConstraints(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth * 0.62f, maxHeight)
        val main = minOf(maxWidth * 0.78f, maxHeight)
        val shape = RoundedCornerShape(22.dp)
        @Composable
        fun SideCard(t: Track, sign: Float, onClick: () -> Unit) {
            Box(
                Modifier
                    .size(side)
                    .graphicsLayer {
                        translationX = sign * 0.44f * size.width
                        scaleX = 0.82f
                        scaleY = 0.82f
                        rotationY = -sign * 34f
                        // perspective: 900px
                        cameraDistance = 12.5f * density
                        alpha = 0.58f
                    }
                    .shadow(18.dp, shape)
                    .clip(shape)
                    .background(Color(0xFF111111))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        onClick()
                    },
            ) { CoverImage(t, Modifier.fillMaxSize(), targetPx = 600) }
        }
        if (prev != null) SideCard(prev, -1f) { player.playPrev() }
        if (next != null) SideCard(next, 1f) { player.playNext() }
        Box(
            Modifier
                .size(main)
                .shadow(22.dp, shape)
                .clip(shape)
                .background(Color(0xFF111111))
                .border(1.dp, Color.White.copy(alpha = 0.12f), shape),
        ) { CoverImage(track, Modifier.fillMaxSize(), targetPx = 1000) }
    }
}

/** Винил: конверт слева, вращающийся диск справа (7.5 с на оборот). */
@Composable
private fun BoxScope.VinylCover(track: Track, isPlaying: Boolean) {
    var angle by rememberSaveable { mutableStateOf(0f) }
    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos {
                angle = (angle + (it - last) / 1_000_000_000f * (360f / 7.5f)) % 360f
                last = it
            }
        }
    }
    BoxWithConstraints(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
        val wrap = minOf(maxWidth * 0.92f, maxHeight * 1.24f)
        Box(Modifier.size(width = wrap, height = wrap / 1.24f)) {
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .size(wrap * 0.72f)
                    .graphicsLayer { rotationZ = angle }
                    .shadow(18.dp, CircleShape)
                    .clip(CircleShape)
                    .drawBehind {
                        val r = size.minDimension / 2f
                        drawCircle(
                            Brush.radialGradient(
                                0f to Color(0xFF18181B), 0.65f to Color(0xFF0B0B0E), 1f to Color(0xFF050507),
                                center = center, radius = r,
                            ),
                            r,
                        )
                        // repeating-radial-gradient: дорожки с шагом 4px.
                        var ring = 1.dp.toPx()
                        while (ring < r) {
                            drawCircle(Color.White.copy(alpha = 0.055f), ring, style = Stroke(1.dp.toPx()))
                            drawCircle(Color.Black.copy(alpha = 0.35f), ring + 2.dp.toPx(), style = Stroke(2.dp.toPx()))
                            ring += 4.dp.toPx()
                        }
                        // conic-gradient from 25deg (0 градусов сверху).
                        rotate(-65f) {
                            drawCircle(
                                Brush.sweepGradient(
                                    0f to Color.Transparent,
                                    28f / 360 to Color.White.copy(alpha = 0.12f),
                                    58f / 360 to Color.Transparent,
                                    180f / 360 to Color.Transparent,
                                    208f / 360 to Color.White.copy(alpha = 0.10f),
                                    238f / 360 to Color.Transparent,
                                    1f to Color.Transparent,
                                ),
                                r,
                            )
                        }
                        drawCircle(Color.White.copy(alpha = 0.12f), r - 1.dp.toPx(), style = Stroke(1.5.dp.toPx()))
                    },
                contentAlignment = Alignment.Center,
            ) {
                // .np-vinyl-label с кольцами и отверстием.
                Box(
                    Modifier
                        .size(wrap * 0.72f * 0.36f)
                        .drawBehind {
                            val r = size.minDimension / 2f
                            drawCircle(Color(0xEB0A0A0C), r + 4.dp.toPx())
                            drawCircle(Color(0x73E07B39), r + 4.5.dp.toPx(), style = Stroke(1.dp.toPx()))
                        }
                        .clip(CircleShape)
                        .background(Color(0xFF141418)),
                    contentAlignment = Alignment.Center,
                ) {
                    CoverImage(track, Modifier.fillMaxSize().padding(2.dp).clip(CircleShape), targetPx = 400)
                    Box(Modifier.fillMaxSize().border(2.dp, Color.White.copy(alpha = 0.22f), CircleShape))
                    Box(
                        Modifier
                            .fillMaxSize(0.18f)
                            .clip(CircleShape)
                            .background(Color(0xFF0A0A0C))
                            .border(1.5.dp, Color.White.copy(alpha = 0.32f), CircleShape)
                    )
                }
            }
            val shape = RoundedCornerShape(18.dp)
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .size(wrap * 0.68f)
                    .shadow(16.dp, shape)
                    .clip(shape)
                    .background(Color(0xFF111111))
                    .border(1.dp, Color.White.copy(alpha = 0.08f), shape),
            ) { CoverImage(track, Modifier.fillMaxSize(), targetPx = 800) }
        }
    }
}
