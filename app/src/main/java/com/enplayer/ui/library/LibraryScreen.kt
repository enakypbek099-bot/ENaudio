package com.enplayer.ui.library

import com.enplayer.ui.theme.hudFrame
import com.enplayer.ui.theme.EnStyle
import com.enplayer.ui.theme.EnPalette
import com.enplayer.ui.theme.LocalEnPalette
import com.enplayer.ui.icons.SvgPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Brush
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.enplayer.data.LikeStatus
import com.enplayer.data.Playlist
import com.enplayer.data.Track
import com.enplayer.data.isRecentlyAdded
import com.enplayer.data.isRecentlyPlayed
import com.enplayer.ui.icons.EnIcons
import com.enplayer.ui.icons.SvgIcon
import com.enplayer.ui.icons.HtmlSvgIcon
import com.enplayer.ui.icons.SvgFilter
import com.enplayer.ui.icons.catRowGlass
import com.enplayer.ui.icons.libTileGlass
import com.enplayer.ui.theme.EnColors
import com.enplayer.ui.theme.EnFont
import kotlinx.coroutines.delay

// Tailwind: text-gray-400 / text-gray-500
private val Gray400 = Color(0xFF8F939E)
private val TextMain = Color(0xFFD6D8DF)
private val Gray500 = Color(0xFF6B7280)

// #libAddHint inline style (HTML 5190)
private val HintBg = Color(0xFF1C1C20)
private val HintBorder = Color(0xFFE07B39).copy(alpha = 0.45f)
private val HintShadow = Color(0xFF000000).copy(alpha = 0.45f)

/** HTML 3352: pluralTracks(n). */
fun pluralTracks(n: Int): String {
    val m10 = n % 10
    val m100 = n % 100
    return when {
        m10 == 1 && m100 != 11 -> "$n трек"
        m10 in 2..4 && (m100 < 12 || m100 > 14) -> "$n трека"
        else -> "$n треков"
    }
}

/** HTML 4429: getCategoryCount(key). Реальные данные, без заглушек. */
fun getCategoryCount(
    key: String,
    tracks: List<Track>,
    playlists: List<Playlist>,
    queueIds: List<String>,
    now: Long = System.currentTimeMillis(),
): Int = when (key) {
    "all" -> tracks.size
    "folders" -> tracks.map { it.folder }.distinct().size
    "albums" -> tracks.map { it.album }.distinct().size
    "artists" -> tracks.map { it.artist }.distinct().size
    "genres" -> tracks.map { it.genre }.distinct().size
    "years" -> tracks.map { it.year }.distinct().size
    "composers" -> tracks.map { it.composer }.distinct().size
    "playlists" -> playlists.size
    "queue" -> queueIds.size
    "most_played" -> tracks.count { it.playCount > 0 }
    "liked" -> tracks.count { it.likeStatus == LikeStatus.Like }
    "disliked" -> tracks.count { it.likeStatus == LikeStatus.Dislike }
    "recent_played" -> tracks.count { it.isRecentlyPlayed(now) }
    "recent_added" -> tracks.count { it.isRecentlyAdded(now) }
    "long" -> tracks.count { it.duration > 300 }
    else -> 0
}

/**
 * Главный экран вкладки «Библиотека» (HTML renderActiveTab, строки 5172-5210).
 *
 * hintShown / onHintShown — аналог глобального флага `libAddHintShown`: подсказка
 * показывается только при первом открытии библиотеки за запуск приложения.
 * onOpenMenu — data-action="open-lib-menu" (шторка меню — следующий этап).
 * onOpenCategory — data-action="open-cat" (экран категории — следующий этап).
 */
@Composable
fun LibraryScreen(
    tracks: List<Track>,
    playlists: List<Playlist>,
    queueIds: List<String>,
    hintShown: Boolean,
    onHintShown: () -> Unit,
    onOpenMenu: () -> Unit,
    onOpenCategory: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Раз в минуту обновляем "now", чтобы «Недавно воспр./добав.» истекали (HTML 4423-4427).
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            now = System.currentTimeMillis()
        }
    }

    // #libAddHint: hidden -> показ на 6 с -> fade 500 мс -> hidden (HTML 5209-5221).
    var hintGone by remember { mutableStateOf(true) }
    var hintOn by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!hintShown) {
            onHintShown()
            hintGone = false
            hintOn = true
            delay(6000L)
            hintOn = false
            delay(500L)
            hintGone = true
        }
    }

    // <div class="flex flex-col gap-3">
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // flex items-center justify-between px-1 mb-1 (z-index выше строк — подсказка поверх них)
        Row(
            Modifier
                .fillMaxWidth()
                .zIndex(20f)
                .padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                // text-2xl font-bold tracking-tight text-white
                BasicText(
                    text = "Библиотека",
                    style = TextStyle(
                        fontFamily = EnFont,
                        fontSize = 24.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.6).sp,
                        color = TextMain,
                    ),
                )
                // text-[11px] text-gray-400 mt-0.5
                BasicText(
                    text = pluralTracks(tracks.size),
                    modifier = Modifier.padding(top = 2.dp),
                    style = TextStyle(
                        fontFamily = EnFont,
                        fontSize = 11.sp,
                        lineHeight = 16.5.sp,
                        color = Gray400,
                    ),
                )
            }

            // <div class="relative flex items-center">
            Box {
                MenuButton(
                    onClick = {
                        // HTML 8068-8073: скрыть подсказку, затем открыть меню
                        hintOn = false
                        hintGone = true
                        onOpenMenu()
                    },
                )
                if (!hintGone) {
                    val alpha by animateFloatAsState(
                        targetValue = if (hintOn) 1f else 0f,
                        animationSpec = tween(500),
                        label = "libAddHintAlpha",
                    )
                    val hintShape = RoundedCornerShape(12.dp)
                    // absolute right-1 top-full mt-1: ниже кнопки (40dp) на 4dp, правый край -4dp
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .wrapContentSize(Alignment.TopEnd, unbounded = true)
                            .offset(x = (-4).dp, y = 44.dp)
                            .graphicsLayer { this.alpha = alpha }
                            .shadow(12.dp, hintShape, ambientColor = HintShadow, spotColor = HintShadow)
                            .background(HintBg, hintShape)
                            .border(1.dp, HintBorder, hintShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        BasicText(
                            text = "Чтобы добавить музыку, нажмите сюда ↑",
                            softWrap = false,
                            maxLines = 1,
                            style = TextStyle(
                                fontFamily = EnFont,
                                fontSize = 11.sp,
                                lineHeight = 16.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextMain,
                            ),
                        )
                    }
                }
            }
        }

        // <div class="flex flex-col gap-1.5">
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LIBRARY_CATEGORIES.forEach { c ->
                CategoryRow(
                    category = c,
                    count = getCategoryCount(c.key, tracks, playlists, queueIds, now),
                    onClick = { onOpenCategory(c.key) },
                )
            }
        }
    }
}

/** Кнопка «+»: p-2 (40x40), иконка 24, белая, active:scale-95. */
@Composable
private fun MenuButton(onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, tween(150), label = "menuDotsScale")
    Box(
        Modifier
            .size(40.dp)
            .semantics { contentDescription = "Добавить в библиотеку" }
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        SvgIcon(nodes = PlusIcon, tint = Gray400, size = 28.dp)
    }
}

/** .cat-row (HTML 78-95) + разметка строки из renderActiveTab (5197-5205). */
@Composable
private fun CategoryRow(
    category: LibraryCategory,
    count: Int,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val palette = LocalEnPalette.current

    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val k = if (pressed) 0.992f else 1f
                scaleX = k
                scaleY = k
            }
            .then(
                if (palette.style == EnStyle.Cyber) Modifier.enSurface(palette, 18.dp)
                else Modifier.catRowGlass(pressed)
            )
            .clickable(
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            // padding 11px 14px + 1px border (border-box в Tailwind)
            .padding(horizontal = 15.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // .lib-tile 42x42, svg 28x28
        Box(
            Modifier
                .size(42.dp)
                .then(
                    if (palette.style == EnStyle.Cyber) Modifier.enSurface(palette, 12.dp, tile = true)
                    else Modifier.libTileGlass()
                ),
            contentAlignment = Alignment.Center,
        ) {
            HtmlSvgIcon(category.icon, size = 28.dp, filter = SvgFilter.Tile)
        }
        // text-[15px] font-medium text-white flex-1 truncate
        BasicText(
            text = category.label,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFamily = EnFont,
                fontSize = 15.sp,
                lineHeight = 22.5.sp,
                fontWeight = FontWeight.Medium,
                color = TextMain,
            ),
        )
        // text-[12px] text-gray-500 tabular-nums mr-1
        BasicText(
            text = count.toString(),
            modifier = Modifier.padding(end = 4.dp),
            style = TextStyle(
                fontFamily = EnFont,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = Gray500,
                fontFeatureSettings = "tnum",
            ),
        )
        // text-gray-500 text-lg leading-none
        BasicText(
            text = "›",
            style = TextStyle(
                fontFamily = EnFont,
                fontSize = 18.sp,
                lineHeight = 18.sp,
                color = Gray500,
            ),
        )
    }
}

/** HTML: data-action="open-lib-menu". */
private val PlusIcon = listOf(SvgPath("M12 4.5v15M4.5 12h15", fill = false, strokeWidth = 2.5f, round = true))

/** «Классика»: стекло .cat-row / .lib-tile. «Игровой стиль»: скошенная двухслойная рамка. */
fun Modifier.enSurface(p: EnPalette, radius: Dp, tile: Boolean = false): Modifier {
    if (p.style == EnStyle.Cyber) return hudFrame(p.buttonBg, p.frame, cut = if (radius > 20.dp) 18.dp else 10.dp)
    val shape = RoundedCornerShape(radius)
    val fill = if (tile) {
        Brush.verticalGradient(listOf(Color(0xFF222329), Color(0xFF141519), Color(0xFF0C0D10)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFF1D1D20), Color(0xFF141417), Color(0xFF101013)))
    }
    val edge = Color.White.copy(alpha = if (tile) 0.18f else 0.085f)
    return clip(shape)
        .background(fill)
        .border(1.dp, Brush.verticalGradient(listOf(edge, Color.White.copy(alpha = 0.06f))), shape)
}
