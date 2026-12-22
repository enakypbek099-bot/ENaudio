package com.enplayer.ui.player

import androidx.compose.animation.animateColorAsState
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
import com.enplayer.ui.icons.EnIcons
import com.enplayer.ui.icons.SvgIcon
import com.enplayer.ui.theme.EnColors
import com.enplayer.ui.theme.EnFont

/**
 * HTML #miniPlayer (разметка 1161-1172, стили 272-295):
 * margin 0 10 8 10; padding 8 10 8 8; radius 18; bg #18181b; border white/9%; gap 10.
 * Скрыт, пока нет currentTrackId (вызывающий код не рисует его без трека).
 * Кнопка Play/Pause — белая иконка 16px в круге 36px (bg white/10).
 */
@Composable
fun MiniPlayer(
    track: Track,
    isPlaying: Boolean,
    progress: Float,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val bg by animateColorAsState(Color(if (pressed) 0xFF212126 else 0xFF18181B), tween(150), label = "miniBg")
    val shape = RoundedCornerShape(18.dp)

    Box(
        modifier
            // Тот же боковой отступ, что и у нижней панели.
            .padding(start = 20.dp, end = 20.dp, bottom = 6.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(1.dp, Color.White.copy(alpha = 0.09f), shape)
            .clickable(interactionSource = source, indication = null, onClick = onOpen),
    ) {
        Row(
            Modifier.padding(start = 8.dp, top = 8.dp, end = 10.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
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
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.10f))
                    .semantics { contentDescription = "Воспроизвести или пауза" }
                    .clickable(role = Role.Button, onClick = onToggle),
                contentAlignment = Alignment.Center,
            ) {
                SvgIcon(if (isPlaying) EnIcons.Pause else EnIcons.Play, Color.White, size = 16.dp)
            }
        }
        // .mini-progress: height 2px, accent, снизу слева.
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(2.dp)
                .background(EnColors.Accent)
        )
    }
}
