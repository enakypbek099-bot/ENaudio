package com.enplayer.ui.player

import com.enplayer.ui.theme.LocalEnPalette
import com.enplayer.ui.theme.EnStyle
import com.enplayer.ui.icons.HtmlSvgIcon
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.shadow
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enplayer.data.Track
import com.enplayer.ui.components.CoverImage
import com.enplayer.ui.theme.EnFont

/**
 * HTML #miniPlayer (.mini-player, .mini-ctrl-btn, .mini-progress):
 * padding 8 10 10 8; radius 22; gap 8; кнопки «назад» / Play / «вперёд» с шагом 6.
 * Внешние отступы — как у нижней панели.
 */
@Composable
fun MiniPlayer(
    track: Track,
    isPlaying: Boolean,
    progress: Float,
    onToggle: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cyber = LocalEnPalette.current.style == EnStyle.Cyber
    val shape = RoundedCornerShape(22.dp)

    Box(
        modifier
            .padding(start = 20.dp, end = 20.dp, bottom = 6.dp)
            .fillMaxWidth()
            .shadow(10.dp, shape)
            .clip(shape)
            .background(Color(0xFF141519))
            .background(
                if (cyber) Brush.verticalGradient(listOf(Color(0xF2161038), Color(0xFA080718)))
                else Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.075f),
                    0.38f to Color.White.copy(alpha = 0.02f),
                    1f to Color(0xE0101116),
                )
            )
            .border(
                if (cyber) 1.4.dp else 1.dp,
                if (cyber) SolidColor(Color(0x9E38BDF8))
                else Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.11f))),
                shape,
            )
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpen),
    ) {
        Row(
            Modifier.padding(start = 8.dp, top = 8.dp, end = 10.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverImage(track, Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)), targetPx = 128)
            Column(Modifier.weight(1f)) {
                BasicText(
                    track.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = EnFont, fontSize = 13.sp, lineHeight = 19.5.sp,
                        fontWeight = FontWeight.SemiBold, color = Color.White,
                    ),
                )
                BasicText(
                    track.artist,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = EnFont, fontSize = 11.sp, lineHeight = 16.5.sp, color = Color(0xFF9CA3AF),
                    ),
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiniButton("Предыдущий трек", MINI_PREV, 32.dp, 14.dp, onClick = onPrev)
                MiniButton(
                    "Воспроизвести или пауза", if (isPlaying) MINI_PAUSE else MINI_PLAY,
                    36.dp, 16.dp, main = true, onClick = onToggle,
                )
                MiniButton("Следующий трек", MINI_NEXT, 32.dp, 14.dp, onClick = onNext)
            }
        }
        // .mini-progress: height 2.5px, серебристый градиент, снизу слева.
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(2.5.dp)
                .background(Brush.horizontalGradient(listOf(Color(0xE0E2E6EE), Color(0xB8A4A9B6))))
        )
    }
}

/** .mini-ctrl-btn; при нажатии scale(0.92) за 0.12s. */
@Composable
private fun MiniButton(
    label: String,
    icon: String,
    size: Dp,
    iconSize: Dp,
    main: Boolean = false,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, tween(120), label = "miniBtn")
    Box(
        Modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .shadow(4.dp, CircleShape)
            .clip(CircleShape)
            .background(Color(if (main) 0xFF1E2027 else 0xFF181A20))
            .background(
                Brush.verticalGradient(listOf(Color.White.copy(alpha = if (main) 0.16f else 0.11f), Color.Transparent))
            )
            .border(
                1.dp,
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = if (main) 0.3f else 0.24f), Color.White.copy(alpha = 0.12f))
                ),
                CircleShape,
            )
            .semantics { contentDescription = label }
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { HtmlSvgIcon(icon, size = iconSize, box = 24f, color = Color(0xFFD6D8DF)) }
}

private const val MINI_PREV =
    """<rect x="5" y="5" width="2.6" height="14" rx="1" fill="currentColor"/><path d="M19 5.6v12.8L9.5 12z" fill="currentColor"/>"""
private const val MINI_PLAY = """<path d="M8 5.2v13.6L19 12z" fill="currentColor"/>"""
private const val MINI_PAUSE =
    """<rect x="6" y="5" width="4.2" height="14" rx="1" fill="currentColor"/><rect x="13.8" y="5" width="4.2" height="14" rx="1" fill="currentColor"/>"""
private const val MINI_NEXT =
    """<path d="M5 5.6v12.8L14.5 12z" fill="currentColor"/><rect x="16.4" y="5" width="2.6" height="14" rx="1" fill="currentColor"/>"""
