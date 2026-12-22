package com.enplayer.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enplayer.ui.icons.HtmlSvgIcon
import com.enplayer.ui.icons.SvgFilter
import com.enplayer.ui.icons.catRowGlass
import com.enplayer.ui.icons.libTileGlass
import com.enplayer.ui.theme.EnColors
import com.enplayer.ui.theme.EnFont

// .sheet-backdrop / .sheet (HTML 690-718)
private val BackdropColor = Color.Black.copy(alpha = 0.64f)
private val SheetBg = Color(0xFF141416)
private val SheetTopBorder = Color.White.copy(alpha = 0.09f)
private val SheetEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val CssEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)

private val Gray400 = Color(0xFF9CA3AF)

// SVG из openLibraryMenuSheet() нового ENplayer.html, viewBox 0 0 32 32, без изменений.
private const val FOLDER_SVG = """
<defs>
<linearGradient id="g_add_folder_b" x1="4" y1="7" x2="28" y2="26" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#ffc073"/>
<stop offset="55%" stop-color="#ff8330"/>
<stop offset="100%" stop-color="#cc470a"/>
</linearGradient>
<linearGradient id="g_add_folder_f" x1="5" y1="12" x2="27" y2="26" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#ffd091" stop-opacity="0.96"/>
<stop offset="100%" stop-color="#e06118" stop-opacity="0.92"/>
</linearGradient>
</defs>
<path d="M4.5 9.8A3.3 3.3 0 0 1 7.8 6.5h4.8l2.4 2.6h9.2a3.3 3.3 0 0 1 3.3 3.3v10.2a3.3 3.3 0 0 1-3.3 3.3H7.8a3.3 3.3 0 0 1-3.3-3.3z" fill="url(#g_add_folder_b)" fill-opacity="0.46" stroke="#ffd8a8" stroke-opacity="0.35" stroke-width="0.9"/>
<rect x="4.2" y="12.2" width="23.6" height="13.8" rx="3.4" fill="url(#g_add_folder_f)" stroke="#ffe5c2" stroke-opacity="0.62" stroke-width="1"/>
<path d="M16 15.6v7M12.5 19.1h7" stroke="#24150d" stroke-opacity="0.72" stroke-width="2.4" stroke-linecap="round"/>
"""

private const val FILES_SVG = """
<defs>
<linearGradient id="g_add_files" x1="6" y1="4" x2="26" y2="28" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#87dcff"/>
<stop offset="55%" stop-color="#35a4f5"/>
<stop offset="100%" stop-color="#1761b8"/>
</linearGradient>
<linearGradient id="s_add_files" x1="12" y1="4" x2="24" y2="22" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#c2eeff"/>
<stop offset="100%" stop-color="#2c92e8"/>
</linearGradient>
</defs>
<path d="M13.5 9.2v12.2" stroke="url(#g_add_files)" stroke-opacity="0.32" stroke-width="5" stroke-linecap="round"/>
<path d="M12.5 22.8V8.4l12.2-2.7v14.5" stroke="url(#g_add_files)" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/>
<path d="M12.5 11.4l12.2-2.7" stroke="url(#s_add_files)" stroke-width="2.8" stroke-linecap="round" stroke-opacity="0.9"/>
<ellipse cx="9.6" cy="23.2" rx="4.2" ry="3.3" transform="rotate(-14 9.6 23.2)" fill="url(#g_add_files)" stroke="#ccefff" stroke-opacity="0.58" stroke-width="0.9"/>
<ellipse cx="21.8" cy="20.6" rx="4.2" ry="3.3" transform="rotate(-14 21.8 20.6)" fill="url(#g_add_files)" stroke="#ccefff" stroke-opacity="0.58" stroke-width="0.9"/>
"""

/**
 * openLibraryMenuSheet() из ENplayer.html.
 * Вызывать всегда (не под if), чтобы отработала анимация закрытия.
 */
@Composable
fun LibraryMenuSheet(
    open: Boolean,
    onDismiss: () -> Unit,
    onAddFolder: () -> Unit,
    onAddFiles: () -> Unit,
) {
    val slide by animateFloatAsState(
        if (open) 1f else 0f, tween(280, easing = SheetEasing), label = "sheetSlide",
    )
    val fade by animateFloatAsState(
        if (open) 1f else 0f, tween(240, easing = CssEase), label = "sheetFade",
    )

    // HTML popstate: системная «Назад» закрывает шторку целиком, даже из подменю.
    BackHandler(enabled = open, onBack = onDismiss)

    if (!open && slide == 0f && fade == 0f) return

    BoxWithConstraints(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = fade }
                .background(BackdropColor)
                // pointer-events: none у закрывающегося фона
                .then(
                    if (open) Modifier.pointerInput(onDismiss) { detectTapGestures { onDismiss() } }
                    else Modifier
                )
        )

        val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = maxHeight * 0.82f)
                .graphicsLayer { translationY = (1f - slide) * size.height * 1.04f }
                .clip(shape)
                .background(SheetBg)
                .topBorder()
                // касания по самой шторке не должны доходить до фона
                .pointerInput(Unit) { detectTapGestures { } }
        ) {
            SheetHeader("Добавить в библиотеку")
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MenuItem(
                    title = "Добавить папку",
                    subtitle = "Можно добавлять несколько папок подряд",
                    icon = FOLDER_SVG,
                    onClick = onAddFolder,
                )
                MenuItem(
                    title = "Добавить файлы",
                    subtitle = "Выбрать один или несколько треков",
                    icon = FILES_SVG,
                    onClick = onAddFiles,
                )
            }
        }
    }
}

/** border-top: 1px, повторяющий скругление 28px. */
private fun Modifier.topBorder(): Modifier = drawWithContent {
    drawContent()
    val w = 1.dp.toPx()
    val r = 28.dp.toPx()
    val half = w / 2f
    val path = Path().apply {
        moveTo(half, r)
        quadraticTo(half, half, r, half)
        lineTo(size.width - r, half)
        quadraticTo(size.width - half, half, size.width - half, r)
    }
    clipRect(bottom = r) { drawPath(path, SheetTopBorder, style = Stroke(w)) }
}

/** pt-3 pb-3 px-5, ручка 40x4, заголовок text-base font-bold, border-b white/5. */
@Composable
private fun SheetHeader(title: String) {
    Column(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.25f))
            )
            BasicText(
                text = title,
                style = TextStyle(
                    fontFamily = EnFont,
                    fontSize = 16.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = EnColors.White,
                ),
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.05f)))
    }
}

/** .cat-row с padding 13px 14px, внутри .lib-tile 42px и svg 28px. */
@Composable
private fun MenuItem(
    title: String,
    subtitle: String,
    icon: String,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()

    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val k = if (pressed) 0.992f else 1f
                scaleX = k
                scaleY = k
            }
            .catRowGlass(pressed)
            .clickable(
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 15.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).libTileGlass(), contentAlignment = Alignment.Center) {
            HtmlSvgIcon(icon, size = 28.dp, filter = SvgFilter.Tile)
        }
        Column(Modifier.weight(1f)) {
            BasicText(
                text = title,
                style = TextStyle(
                    fontFamily = EnFont,
                    fontSize = 15.sp,
                    lineHeight = 22.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = EnColors.White,
                ),
            )
            BasicText(
                text = subtitle,
                style = TextStyle(
                    fontFamily = EnFont,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = Gray400,
                ),
            )
        }
    }
}
