package com.enplayer.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import com.enplayer.ui.icons.SvgCircle
import com.enplayer.ui.icons.SvgIcon
import com.enplayer.ui.icons.SvgNode
import com.enplayer.ui.icons.SvgPath
import com.enplayer.ui.icons.SvgRect
import com.enplayer.ui.theme.EnColors
import com.enplayer.ui.theme.EnFont

/** Какая страница шторки показана: showMain() или showAddMenu(). */
enum class LibraryMenuPage(val title: String) {
    Main("Библиотека"),
    Add("Добавить в библиотеку"),
}

// .sheet-backdrop / .sheet (HTML 690-718)
private val BackdropColor = Color.Black.copy(alpha = 0.64f)
private val SheetBg = Color(0xFF141416)
private val SheetTopBorder = Color.White.copy(alpha = 0.09f)
private val SheetEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val CssEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)

private val Gray400 = Color(0xFF9CA3AF)
private val Gray500 = Color(0xFF6B7280)

// SVG из openLibraryMenuSheet (HTML 4656-4735)
private val ScanIcon = listOf(
    SvgCircle(12f, 12f, 8.5f, fillOpacity = 0.16f),
    SvgPath("M19.2 12a7.2 7.2 0 1 1-2.1-5.1", fill = false, strokeWidth = 2.3f, round = true),
    SvgPath("M19.4 4.2v4.3h-4.3", fill = false, strokeWidth = 2.3f, round = true),
    SvgCircle(12f, 12f, 2.7f),
)

private val AddIcon = listOf(
    SvgRect(3.5f, 3.5f, 17f, 17f, 5f, 0.22f),
    SvgPath("M12 7.5v9M7.5 12h9", fill = false, strokeWidth = 2.6f, round = true),
)

private val FolderIcon = listOf(
    SvgPath(
        "M2.5 7.2A2.2 2.2 0 0 1 4.7 5h4.2l1.8 2h8.6A2.2 2.2 0 0 1 21.5 9.2v8.1a2.2 2.2 0 0 1-2.2 2.2H4.7a2.2 2.2 0 0 1-2.2-2.2V7.2Z",
        fillOpacity = 0.32f,
    ),
    SvgPath(
        "M2.5 9.8h19v7.5a2.2 2.2 0 0 1-2.2 2.2H4.7a2.2 2.2 0 0 1-2.2-2.2V9.8Z",
        fillOpacity = 0.72f,
    ),
)

// Плюс на папке имеет свой цвет stroke="#18181b", поэтому рисуется отдельным слоем.
private val FolderPlus = listOf(
    SvgPath("M12 12v5M9.5 14.5h5", fill = false, strokeWidth = 2.2f, round = true),
)
private val FolderPlusColor = Color(0xFF18181B)

private val FilesIcon = listOf(
    SvgPath("M9.5 6.2 19.5 4v11.5", fill = false, strokeWidth = 2.3f, strokeOpacity = 0.62f, round = true),
    SvgPath("M9.5 6.2v11.3", fill = false, strokeWidth = 2.3f, round = true),
    SvgPath("M9.5 9.4 19.5 7.2", fill = false, strokeWidth = 3.2f, round = true),
    SvgCircle(6.8f, 17.5f, 3.1f),
    SvgCircle(16.8f, 15.5f, 3.1f, fillOpacity = 0.82f),
)

/**
 * openLibraryMenuSheet() из ENplayer.html.
 * Вызывать всегда (не под if), чтобы отработала анимация закрытия.
 */
@Composable
fun LibraryMenuSheet(
    open: Boolean,
    page: LibraryMenuPage,
    onDismiss: () -> Unit,
    onScan: () -> Unit,
    onShowAddMenu: () -> Unit,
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
            SheetHeader(page.title)
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (page) {
                    LibraryMenuPage.Main -> {
                        MenuItem(
                            title = "Сканировать",
                            subtitle = "Полное обновление библиотеки (0 → 100%)",
                            onClick = onScan,
                        ) { SvgIcon(ScanIcon, Color(0xFFE07B39), size = 30.dp) }
                        MenuItem(
                            title = "Добавить",
                            subtitle = "Папки или отдельные аудиофайлы",
                            chevron = true,
                            onClick = onShowAddMenu,
                        ) { SvgIcon(AddIcon, Color(0xFF5EC4A8), size = 30.dp) }
                    }
                    LibraryMenuPage.Add -> {
                        MenuItem(
                            title = "Добавить папку",
                            subtitle = "Можно добавлять несколько папок подряд",
                            onClick = onAddFolder,
                        ) {
                            SvgIcon(FolderIcon, Color(0xFFE07B39), size = 30.dp)
                            SvgIcon(FolderPlus, FolderPlusColor, size = 30.dp)
                        }
                        MenuItem(
                            title = "Добавить файлы",
                            subtitle = "Выбрать один или несколько треков",
                            onClick = onAddFiles,
                        ) { SvgIcon(FilesIcon, Color(0xFF7EA8D8), size = 30.dp) }
                    }
                }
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

/** Кнопка меню: px-4 py-3.5, rounded-2xl, gap-3.5, bg .04 -> .06, border .08. */
@Composable
private fun MenuItem(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    chevron: Boolean = false,
    icon: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val bg by animateColorAsState(
        Color.White.copy(alpha = if (pressed) 0.06f else 0.04f), tween(150), label = "libMenuBg",
    )
    val shape = RoundedCornerShape(16.dp)

    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
            .clickable(
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 17.dp, vertical = 15.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { icon() }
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
        if (chevron) {
            BasicText(
                text = "›",
                style = TextStyle(fontFamily = EnFont, fontSize = 18.sp, lineHeight = 18.sp, color = Gray500),
            )
        }
    }
}
