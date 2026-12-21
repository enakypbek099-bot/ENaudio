package com.enplayer.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enplayer.ui.theme.EnColors
import com.enplayer.ui.theme.EnFont

private val Gray400 = Color(0xFF9CA3AF)

/**
 * HTML #scanOverlay (строки 1127-1148, стили 893-920): круглый процент, заголовок,
 * статус и полоса с shimmer. [percent] 0..100 — реальный прогресс; [status] — строка статуса.
 */
@Composable
fun ScanOverlay(visible: Boolean, percent: Int, status: String) {
    if (!visible) return
    val glow = rememberInfiniteTransition(label = "scanGlow")
    // enPulseGlow 1.35s ease-in-out infinite: тень 0 -> 28px/6px и обратно.
    val pulse by glow.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(675, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse",
    )
    // enShimmer 1.05s linear infinite: полоса 45% ширины едет от -100% до 220% своей ширины.
    val shimmer by glow.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1050, easing = LinearEasing)),
        label = "shimmer",
    )
    val fraction by animateFloatAsState(percent.coerceIn(0, 100) / 100f, tween(100), label = "scanFill")

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xE008080A))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 300.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xEB141418))
                .border(1.dp, EnColors.Accent.copy(alpha = 0.32f), RoundedCornerShape(24.dp))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                Modifier
                    .size(96.dp)
                    .shadow(
                        elevation = (6f + 22f * pulse).dp,
                        shape = CircleShape,
                        ambientColor = EnColors.Accent.copy(alpha = 0.72f),
                        spotColor = EnColors.Accent.copy(alpha = 0.72f),
                    )
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            0f to EnColors.Accent.copy(alpha = 0.22f),
                            0.7f to EnColors.Accent.copy(alpha = 0.03f),
                            1f to Color.Transparent,
                        )
                    )
                    .border(2.dp, EnColors.Accent.copy(alpha = 0.65f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    "${(fraction * 100).toInt()}%",
                    style = TextStyle(
                        fontFamily = EnFont,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        letterSpacing = (-0.5).sp,
                    ),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BasicText(
                    "Сканирование библиотеки",
                    style = TextStyle(fontFamily = EnFont, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White),
                )
                BasicText(
                    status,
                    style = TextStyle(fontFamily = EnFont, fontSize = 12.sp, color = Gray400, textAlign = TextAlign.Center),
                )
            }
            val barShape = RoundedCornerShape(50)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(barShape)
                    .background(Color.White.copy(alpha = 0.08f)),
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction)
                        .clip(barShape)
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFFB85D22), Color(0xFFE07B39), Color(0xFFFFB37A))
                            )
                        )
                        .drawWithContent {
                            drawContent()
                            val w = size.width * 0.45f
                            val x = -w + (size.width * 0.45f * 3.2f) * shimmer
                            drawRect(
                                Brush.horizontalGradient(
                                    listOf(Color.Transparent, Color.White.copy(alpha = 0.65f), Color.Transparent),
                                    startX = x,
                                    endX = x + w,
                                ),
                                topLeft = Offset(x, 0f),
                                size = androidx.compose.ui.geometry.Size(w, size.height),
                            )
                        },
                )
            }
        }
    }
}

/** Состояние тоста HTML showToast(): показывается, затем гаснет сам. */
@Stable
class ToastState {
    var text by mutableStateOf("")
        internal set
    var visible by mutableStateOf(false)
        internal set
    internal var ticket by mutableIntStateOf(0)

    fun show(message: String) {
        text = message
        visible = true
        ticket++
    }
}

@Composable
fun rememberToastState(): ToastState = remember { ToastState() }

/** .toast (HTML 845-867): сверху по центру, фон rgba(28,28,32,.96), рамка white/14%. */
@Composable
fun EnToastHost(state: ToastState) {
    LaunchedEffect(state.ticket) {
        if (state.ticket > 0) {
            kotlinx.coroutines.delay(2100)
            state.visible = false
        }
    }
    val alpha by animateFloatAsState(if (state.visible) 1f else 0f, tween(200), label = "toastAlpha")
    if (alpha <= 0f) return
    Box(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 16.dp, start = 14.dp, end = 14.dp)
            .alpha(alpha),
        contentAlignment = Alignment.TopCenter,
    ) {
        val shape = RoundedCornerShape(16.dp)
        BasicText(
            state.text,
            Modifier
                .clip(shape)
                .background(Color(0xF51C1C20))
                .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            style = TextStyle(
                fontFamily = EnFont,
                fontSize = 12.sp,
                lineHeight = 15.6.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White,
                textAlign = TextAlign.Center,
            ),
        )
    }
}
