package com.enplayer.ui.player

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.lifecycle.viewmodel.compose.viewModel
import com.enplayer.data.LibraryViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enplayer.data.LikeStatus
import com.enplayer.data.Track
import com.enplayer.ui.components.CoverImage
import com.enplayer.ui.icons.HtmlSvgIcon
import com.enplayer.ui.icons.SvgFilter
import com.enplayer.ui.icons.libTileGlass
import com.enplayer.ui.library.formatTime
import com.enplayer.ui.theme.EnFont
import java.util.Locale

private enum class TmPage { Menu, Info, Cover, Style }

private val TmEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val TmCssEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
private val TmText = Color(0xFFF4F4F5)
private val TmGray300 = Color(0xFFD1D5DB)
private val TmGray400 = Color(0xFF9CA3AF)

/**
 * HTML #menuSheet (.track-menu-modal), #infoSheet и #coverSheet.
 * Вызывать всегда (не под if), чтобы отработала анимация закрытия.
 */
@Composable
fun TrackMenu(
    open: Boolean,
    track: Track?,
    durationSec: Double,
    onDismiss: () -> Unit,
    onLike: (String) -> Unit,
    onDislike: (String) -> Unit,
    onDelete: (String) -> Unit,
    onAddQueue: (String) -> Unit,
    onPickCover: (String, Uri) -> Unit,
    onPlaylist: (String) -> Unit,
    onLyrics: (String) -> Unit,
    onOpenCategory: (String, String) -> Unit,
) {
    var page by rememberSaveable { mutableStateOf(TmPage.Menu) }
    var coverTarget by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val library: LibraryViewModel = viewModel()
    var covers by remember { mutableStateOf<List<CoverHit>?>(null) }
    var coverError by remember { mutableStateOf(false) }
    var coverLoading by remember { mutableStateOf(false) }

    // HTML #coverFileInput accept="image/*"; после выбора меню закрывается.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val id = coverTarget
        if (uri != null && id != null) {
            onPickCover(id, uri)
            onDismiss()
        }
    }

    // Пока идёт анимация закрытия, показывается последний трек.
    var last by remember { mutableStateOf(track) }
    if (track != null && track != last) last = track

    // Сброс при открытии выполняется до отрисовки: в LaunchedEffect он опаздывал на кадр,
    // и прошлый лист («Стиль плеера») успевал мелькнуть.
    var wasOpen by remember { mutableStateOf(false) }
    if (open != wasOpen) {
        wasOpen = open
        if (open) page = TmPage.Menu
    }

    // Редактирование тегов: id фиксируется, чтобы смена песни не подменила поля.
    var editId by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf(List(6) { "" }) }
    val focus = LocalFocusManager.current
    val stopEdit = {
        focus.clearFocus()
        editId = null
    }
    LaunchedEffect(open, page) { if (!open || page != TmPage.Info) stopEdit() }

    val back = {
        when {
            editId != null -> stopEdit()
            page == TmPage.Menu -> onDismiss()
            else -> page = TmPage.Menu
        }
    }
    BackHandler(enabled = open, onBack = back)

    val fade by animateFloatAsState(if (open) 1f else 0f, tween(240, easing = TmCssEase), label = "tmFade")
    LaunchedEffect(open, fade) {
        if (!open && fade == 0f) page = TmPage.Menu
    }
    val menuAlpha by animateFloatAsState(
        if (open && page == TmPage.Menu) 1f else 0f, tween(200, easing = TmCssEase), label = "tmAlpha",
    )
    val menuScale by animateFloatAsState(
        if (open && page == TmPage.Menu) 1f else 0.95f, tween(220, easing = TmEase), label = "tmScale",
    )

    // HTML searchOnlineCovers(): поиск при каждом открытии листа «Обложка».
    LaunchedEffect(open, page, last?.id) {
        val track = last
        if (!open || page != TmPage.Cover || track == null) return@LaunchedEffect
        covers = null
        coverError = false
        coverLoading = false
        covers = searchCovers(track)
    }

    val t = last ?: return
    if (!open && fade == 0f && menuAlpha == 0f) return

    // Клавиатура не должна закрывать поля.
    BoxWithConstraints(Modifier.fillMaxSize().then(if (page == TmPage.Info) Modifier.imePadding() else Modifier)) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = fade }
                .background(Color.Black.copy(alpha = 0.64f))
                .then(if (open) Modifier.pointerInput(page) { detectTapGestures { if (page == TmPage.Style) onDismiss() else back() } } else Modifier)
        )

        if (menuAlpha > 0f || page == TmPage.Menu) {
            val shape = RoundedCornerShape(28.dp)
            Column(
                Modifier
                    .align(Alignment.Center)
                    .systemBarsPadding()
                    .padding(horizontal = 14.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = menuAlpha
                        scaleX = menuScale
                        scaleY = menuScale
                    }
                    .clip(shape)
                    .background(Color(0xD1111115))
                    .background(
                        Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.068f),
                            0.38f to Color.White.copy(alpha = 0.018f),
                            1f to Color(0xE00E0F13),
                        )
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.1f), shape)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .verticalScroll(rememberScrollState())
                    .padding(start = 15.dp, top = 18.dp, end = 15.dp, bottom = 16.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CoverImage(
                        t,
                        Modifier.size(82.dp).clip(RoundedCornerShape(18.dp)).background(Color.Black),
                        targetPx = 300,
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        TmLabel(t.title, 16.sp, Color.White, FontWeight.Bold)
                        TmLabel(t.artist, 13.sp, TmGray300, FontWeight.Medium)
                        val fmt = t.format.lowercase()
                        TmLabel(formatTime(durationSec) + if (fmt.isNotEmpty()) " | $fmt" else "", 11.5.sp, TmGray400)
                        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VotePill("Понравилось", TM_LIKE, t.likeStatus == LikeStatus.Like, Color(0xFF45B88F)) {
                                onLike(t.id)
                            }
                            VotePill("Не понравилось", TM_DISLIKE, t.likeStatus == LikeStatus.Dislike, Color(0xFFEF4444)) {
                                onDislike(t.id)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.1f)))
                Spacer(Modifier.height(10.dp))
                TmRow {
                    TmButton("Удалить", TM_DELETE, Color(0xFFFB7185), Color(0xFFFDA4AF), FontWeight.SemiBold) {
                        onDelete(t.id)
                    }
                    TmButton("3D-вид", TM_STYLE, Color(0xFFE68443), weight = FontWeight.SemiBold) { page = TmPage.Style }
                }
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TmRow {
                        TmButton("Плейлист", TM_PLAYLIST, Color(0xFFF06060)) { onPlaylist(t.id) }
                        TmButton("Очередь", TM_QUEUE, Color(0xFF3EC9E0)) { onAddQueue(t.id) }
                    }
                    TmRow {
                        TmButton("Обложка", TM_COVER, Color(0xFFF0B248)) { page = TmPage.Cover }
                        TmButton("Поделиться", TM_SHARE, Color(0xFF4DB8F0)) {
                            val send = Intent(Intent.ACTION_SEND)
                                .setType("text/plain")
                                .putExtra(Intent.EXTRA_SUBJECT, t.title)
                                .putExtra(Intent.EXTRA_TEXT, t.artist + " — " + t.title)
                            context.startActivity(Intent.createChooser(send, null))
                        }
                    }
                    TmRow {
                        TmButton("Инфо/теги", TM_INFO, Color(0xFF8290F5)) { page = TmPage.Info }
                        TmButton("Слова", TM_LYRICS, Color(0xFFF08E48)) { onLyrics(t.id) }
                    }
                    TmRow {
                        TmButton("Исполн.", TM_ARTIST, Color(0xFFEB679A)) { onOpenCategory("artists", t.artist) }
                        TmButton("Альбом", TM_ALBUM, Color(0xFFB078F0)) { onOpenCategory("albums", t.album) }
                    }
                    TmRow {
                        TmButton("Папка", TM_FOLDER, Color(0xFF4DB8F0)) { onOpenCategory("folders", t.folder) }
                        TmButton("Жанр", TM_GENRE, Color(0xFF42D49A)) { onOpenCategory("genres", t.genre) }
                    }
                }
            }
        }

        val maxSheet = maxHeight * 0.82f
        TmSheet("Инфо/теги", open && page == TmPage.Info, maxSheet, back) {
            val editing = editId
            if (editing == null) {
                TmAction("Изменить", accent = true, Modifier.fillMaxWidth()) {
                    draft = listOf(t.title, t.artist, t.album, t.genre, t.year, t.composer)
                    editId = t.id
                }
                val khz = if (t.sampleRate > 0) {
                    String.format(Locale.US, if (t.sampleRate % 1000 == 0) "%.0f кГц" else "%.1f кГц", t.sampleRate / 1000.0)
                } else ""
                val quality = listOf(if (t.bitDepth > 0) "${t.bitDepth} бит" else "", khz)
                    .filter { it.isNotEmpty() }.joinToString(" · ")
                listOf(
                    "Название" to t.title,
                    "Исполнитель" to t.artist,
                    "Альбом" to t.album,
                    "Жанр" to t.genre,
                    "Год" to t.year,
                    "Композитор" to t.composer,
                    "Папка" to t.folder,
                    "Длительность" to formatTime(durationSec),
                    "Формат" to t.format.uppercase(),
                    "Битрейт/частота" to quality,
                ).forEach { (name, value) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.05f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TmLabel(name, 12.sp, TmGray400)
                        TmLabel(
                            value.ifEmpty { "—" }, 12.sp, Color.White, FontWeight.Medium,
                            Modifier.weight(1f), TextAlign.End,
                        )
                    }
                }
            } else {
                listOf("Название", "Исполнитель", "Альбом", "Жанр", "Год", "Композитор").forEachIndexed { i, name ->
                    TmField(name, draft[i]) { value ->
                        draft = draft.toMutableList().also { it[i] = value }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TmAction("Отмена", accent = false, Modifier.weight(1f)) { stopEdit() }
                    TmAction("Сохранить", accent = true, Modifier.weight(1f)) {
                        library.updateTags(editing, draft[0], draft[1], draft[2], draft[3], draft[4], draft[5])
                        stopEdit()
                        library.toast("Теги сохранены")
                    }
                }
            }
        }
        // HTML openPlayerStyleSheet(): вместо меню открывается «Стиль плеера».
        TmSheet("Стиль плеера", open && page == TmPage.Style, maxSheet, onDismiss, stableBars = true) {
            PlayerStyles.forEach { p ->
                val active = PlayerStyle.current == p.key
                val shape = RoundedCornerShape(16.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(if (active) Color(0x24E07B39) else Color.White.copy(alpha = 0.04f))
                        .border(1.dp, if (active) Color(0x73E07B39) else Color.White.copy(alpha = 0.08f), shape)
                        .clickable(role = Role.Button) {
                            // Лист остаётся открытым: закрывается крестиком или касанием фона.
                            PlayerStyle.pick(context, p.key)
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(42.dp).libTileGlass(), contentAlignment = Alignment.Center) {
                        HtmlSvgIcon(p.icon, size = 28.dp, box = 24f, color = p.color)
                    }
                    TmLabel(
                        p.label, 16.sp, if (active) Color(0xFFE07B39) else Color.White, FontWeight.Bold,
                        Modifier.weight(1f),
                    )
                    if (active) TmLabel("✓", 18.sp, Color(0xFFE07B39), FontWeight.Bold)
                }
            }
        }
        TmSheet("Обложка", open && page == TmPage.Cover, maxSheet, back) {
            val shape = RoundedCornerShape(16.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(Color.White.copy(alpha = 0.1f))
                    .border(1.dp, Color.White.copy(alpha = 0.1f), shape)
                    .clickable(role = Role.Button) {
                        coverTarget = t.id
                        picker.launch("image/*")
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HtmlSvgIcon(TM_GALLERY, size = 20.dp, box = 24f, color = Color(0xFFE0A548))
                TmLabel("Добавить из галереи", 14.sp, Color.White, FontWeight.SemiBold)
            }

            val found = covers
            val status = when {
                coverLoading -> "Загрузка обложки..."
                coverError -> "Не удалось загрузить обложку"
                found == null -> "Загрузка обложки..."
                found.isEmpty() -> "Ничего не найдено — выберите из галереи"
                else -> "Найдено вариантов: ${found.size}"
            }
            TmLabel(status, 11.sp, TmGray400, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), align = TextAlign.Center)
            (found ?: List<CoverHit?>(6) { null }).chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { hit ->
                        Box(Modifier.weight(1f).aspectRatio(1f)) {
                            if (hit == null) CoverSkeleton() else key(hit.url) {
                                CoverOption(hit, onFail = { covers = covers?.filter { it.url != hit.url } }) {
                                    if (!coverLoading) {
                                        coverLoading = true
                                        coverError = false
                                        val id = t.id
                                        scope.launch {
                                            val file = downloadCover(context, hit.url)
                                            coverLoading = false
                                            if (file == null) {
                                                coverError = true
                                            } else {
                                                onPickCover(id, Uri.fromFile(file))
                                                onDismiss()
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(2.dp))
            }
        }
    }
}

@Composable
internal fun TmLabel(
    text: String,
    size: TextUnit,
    color: Color,
    weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Start,
) {
    BasicText(
        text = text,
        modifier = modifier,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            fontFamily = EnFont, fontSize = size, lineHeight = size * 1.35f,
            fontWeight = weight, color = color, textAlign = align,
        ),
    )
}

@Composable
private fun VotePill(label: String, icon: String, active: Boolean, accent: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .size(width = 44.dp, height = 30.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.04f))
            .border(1.dp, if (active) accent.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.16f), shape)
            .semantics { contentDescription = label }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { HtmlSvgIcon(icon, size = 17.dp, box = 24f, color = if (active) accent else Color(0xFFD4D4D8)) }
}

@Composable
private fun TmAction(label: String, accent: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (accent) Color(0xFFE07B39) else Color.White.copy(alpha = 0.08f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) { TmLabel(label, 13.sp, Color.White, FontWeight.Bold) }
}

/** Поле тега: подпись и крестик для быстрой очистки. */
@Composable
private fun TmField(name: String, value: String, onChange: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .padding(start = 12.dp, top = 8.dp, end = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            TmLabel(name, 11.sp, TmGray400)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(fontFamily = EnFont, fontSize = 14.sp, color = Color.White),
                cursorBrush = SolidColor(Color(0xFFE07B39)),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = name },
            )
        }
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(50))
                .semantics { contentDescription = "Очистить: $name" }
                .clickable(role = Role.Button) { onChange("") },
            contentAlignment = Alignment.Center,
        ) { TmLabel("✕", 13.sp, TmGray400) }
    }
}

/** grid grid-cols-2 gap-x-2 */
@Composable
private fun TmRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

/** .tm-action-btn + .lib-tile-sm */
@Composable
private fun RowScope.TmButton(
    label: String,
    icon: String,
    iconColor: Color,
    textColor: Color = TmText,
    weight: FontWeight = FontWeight.Medium,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Row(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(if (pressed) Color.White.copy(alpha = 0.1f) else Color.Transparent)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(32.dp).libTileGlass(small = true), contentAlignment = Alignment.Center) {
            HtmlSvgIcon(icon, size = 19.dp, box = 24f, color = iconColor, filter = SvgFilter.TileSmall)
        }
        TmLabel(label, 13.sp, textColor, weight)
    }
}

/** .sheet: снизу, до 82% высоты, 0.28s. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BoxWithConstraintsScope.TmSheet(
    title: String,
    visible: Boolean,
    maxSheet: Dp,
    onClose: () -> Unit,
    // Отступ не меняется, когда полноэкранный стиль прячет системные панели.
    stableBars: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val slide by animateFloatAsState(if (visible) 1f else 0f, tween(if (visible) 260 else 200, easing = TmEase), label = "tmSheet")
    if (!visible && slide == 0f) return
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .heightIn(max = maxSheet)
            .graphicsLayer { translationY = (1f - slide) * size.height * 1.04f }
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .background(Color(0xFF141416))
            .pointerInput(Unit) { detectTapGestures { } }
            .then(
                if (stableBars) Modifier.windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
                else Modifier.navigationBarsPadding()
            )
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 40.dp, height = 4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.25f))
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TmLabel(title, 16.sp, Color.White, FontWeight.Bold, Modifier.weight(1f))
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.1f))
                        .semantics { contentDescription = "Закрыть" }
                        .clickable(role = Role.Button, onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    HtmlSvgIcon(
                        """<path d="M18 6L6 18M6 6L18 18" stroke="currentColor" stroke-width="2.2"/>""",
                        size = 16.dp, box = 24f, color = Color(0xFFE5E7EB),
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.05f)))
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

private const val TM_LIKE = """
<path d="M9.5 9.5V5a2.3 2.3 0 0 1 2.3-2.3l2.9 6.8v10H6.2a2.2 2.2 0 0 1-2.1-1.8L3 11.5A2.2 2.2 0 0 1 5.2 9z" fill="currentColor" fill-opacity="0.5"/>
<rect x="16.5" y="9.5" width="4" height="10" rx="1.4" fill="currentColor"/>
"""

private const val TM_DISLIKE = """
<path d="M9.5 14.5v4.5a2.3 2.3 0 0 0 2.3 2.3l2.9-6.8V4.5H6.2a2.2 2.2 0 0 0-2.1 1.8l-1.1 6.2A2.2 2.2 0 0 0 5.2 15z" fill="currentColor" fill-opacity="0.5"/>
<rect x="16.5" y="4.5" width="4" height="10" rx="1.4" fill="currentColor"/>
"""

private const val TM_DELETE = """
<path d="M5 7h14l-1 13a2 2 0 0 1-2 1.8H8A2 2 0 0 1 6 20z" fill="currentColor" fill-opacity="0.38"/>
<path d="M3.5 7h17M9 7V4.5A1.5 1.5 0 0 1 10.5 3h3A1.5 1.5 0 0 1 15 4.5V7M10 11.5v5.5M14 11.5v5.5" stroke="currentColor" stroke-width="1.9" stroke-linecap="round"/>
"""

private const val TM_STYLE = """
<rect x="2.5" y="6.5" width="4.5" height="11" rx="1.4" fill="currentColor" fill-opacity="0.45"/>
<rect x="8.2" y="4.5" width="7.6" height="15" rx="2" fill="currentColor"/>
<rect x="17" y="6.5" width="4.5" height="11" rx="1.4" fill="currentColor" fill-opacity="0.45"/>
"""

private const val TM_PLAYLIST = """
<rect x="3.5" y="5.5" width="12" height="2.6" rx="1.3" fill="currentColor"/>
<rect x="3.5" y="11" width="12" height="2.6" rx="1.3" fill="currentColor" fill-opacity="0.55"/>
<rect x="3.5" y="16.5" width="7.5" height="2.6" rx="1.3" fill="currentColor"/>
<path d="M17.5 11.5v7.5M13.8 15.2h7.4" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/>
"""

private const val TM_QUEUE = """
<rect x="3.5" y="6" width="17" height="2.4" rx="1.2" fill="currentColor" fill-opacity="0.5"/>
<rect x="3.5" y="11" width="11.5" height="2.4" rx="1.2" fill="currentColor"/>
<rect x="3.5" y="16" width="11.5" height="2.4" rx="1.2" fill="currentColor" fill-opacity="0.5"/>
<path d="M17 11.5v7l4-3.5z" fill="currentColor"/>
"""

private const val TM_COVER = """
<rect x="3" y="4.5" width="18" height="15" rx="3.2" fill="currentColor" fill-opacity="0.32"/>
<circle cx="8.8" cy="9.8" r="2" fill="currentColor"/>
<path d="M4.5 17.5l4.8-4.8a1.4 1.4 0 0 1 2 0l2.2 2.2 2.4-2.4a1.4 1.4 0 0 1 2 0l1.6 1.6v1.4a2.2 2.2 0 0 1-2.2 2.2H6.7a2.2 2.2 0 0 1-2.2-2.2z" fill="currentColor"/>
"""

private const val TM_SHARE = """
<circle cx="17.5" cy="5.5" r="2.8" fill="currentColor"/>
<circle cx="6.5" cy="12" r="2.8" fill="currentColor" fill-opacity="0.65"/>
<circle cx="17.5" cy="18.5" r="2.8" fill="currentColor"/>
<path d="M9 10.6l6-3.6M9 13.4l6 3.6" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>
"""

private const val TM_INFO = """
<circle cx="12" cy="12" r="9.2" fill="currentColor" fill-opacity="0.34"/>
<circle cx="12" cy="8" r="1.4" fill="currentColor"/>
<rect x="10.8" y="10.8" width="2.4" height="6.2" rx="1.2" fill="currentColor"/>
"""

private const val TM_LYRICS = """
<rect x="4" y="3.5" width="16" height="17" rx="3.2" fill="currentColor" fill-opacity="0.32"/>
<path d="M8 8.5L16 8.5" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>
<path d="M8 12.2L16 12.2" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>
<path d="M8 15.9L13 15.9" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>
"""

private const val TM_ARTIST = """
<rect x="8.5" y="3" width="7" height="11" rx="3.5" fill="currentColor"/>
<path d="M5.5 11.5a6.5 6.5 0 0 0 13 0" stroke="currentColor" stroke-opacity="0.6" stroke-width="2.1" stroke-linecap="round"/>
<path d="M12 18L12 21" stroke="currentColor" stroke-width="2.1" stroke-linecap="round"/>
<path d="M8.5 21L15.5 21" stroke="currentColor" stroke-width="2.1" stroke-linecap="round"/>
"""

private const val TM_ALBUM = """
<circle cx="12" cy="12" r="9" fill="currentColor" fill-opacity="0.36"/>
<circle cx="12" cy="12" r="4.5" fill="currentColor"/>
<circle cx="12" cy="12" r="1.5" fill="#14151a"/>
"""

private const val TM_FOLDER = """
<path d="M3 7a2.5 2.5 0 0 1 2.5-2.5h4.2l2 2h6.8A2.5 2.5 0 0 1 21 9v8.5a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 17.5z" fill="currentColor" fill-opacity="0.38"/>
<path d="M3 10h18v7.5A2.5 2.5 0 0 1 18.5 20h-13A2.5 2.5 0 0 1 3 17.5z" fill="currentColor"/>
"""

private const val TM_GENRE = """
<path d="M4 13.5v-1.5a8 8 0 0 1 16 0v1.5" stroke="currentColor" stroke-opacity="0.55" stroke-width="2.2" stroke-linecap="round"/>
<rect x="3" y="12.5" width="4.5" height="7.5" rx="2.2" fill="currentColor"/>
<rect x="16.5" y="12.5" width="4.5" height="7.5" rx="2.2" fill="currentColor"/>
"""

private const val TM_GALLERY = """
<rect x="3" y="4.5" width="18" height="15" rx="3.2" fill="currentColor" fill-opacity="0.3"/>
<circle cx="8.8" cy="9.8" r="2" fill="currentColor"/>
<path d="M4.5 17.5l4.8-4.8a1.4 1.4 0 0 1 2 0l2.2 2.2 2.4-2.4a1.4 1.4 0 0 1 2 0l1.6 1.6v1.4a2.2 2.2 0 0 1-2.2 2.2H6.7a2.2 2.2 0 0 1-2.2-2.2z" fill="currentColor"/>
"""

/* ---------- HTML PLAYER_STYLES ---------- */

private class StyleItem(val key: String, val label: String, val color: Color, val icon: String)

private val PlayerStyles = listOf(
    StyleItem(
        "classic", "Классика", Color(0xFF9CA3AF),
        """<rect x="4" y="4" width="16" height="16" rx="4.5" fill="currentColor" fill-opacity="0.28"/><rect x="7" y="7" width="10" height="10" rx="2.5" fill="currentColor"/>""",
    ),
    StyleItem(
        "carousel", "3D-карусель", Color(0xFFE07B39),
        """<rect x="2" y="6.5" width="4.8" height="11" rx="1.5" fill="currentColor" fill-opacity="0.38"/><rect x="7.8" y="4" width="8.4" height="16" rx="2.2" fill="currentColor"/><rect x="17.2" y="6.5" width="4.8" height="11" rx="1.5" fill="currentColor" fill-opacity="0.38"/>""",
    ),
    StyleItem(
        "fullscreen", "Полный экран", Color(0xFF7EA8D8),
        """<rect x="5" y="2.5" width="14" height="19" rx="3" fill="currentColor" fill-opacity="0.25" stroke="currentColor" stroke-width="1.8"/><rect x="7.5" y="5" width="9" height="9" rx="2" fill="currentColor"/><path d="M8 17.5h8" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>""",
    ),
    StyleItem(
        "vinyl", "Винил", Color(0xFFC084FC),
        """<circle cx="15" cy="12" r="7" fill="currentColor" fill-opacity="0.35" stroke="currentColor" stroke-width="1.5"/><circle cx="15" cy="12" r="2.2" fill="#141416"/><rect x="2.5" y="5" width="12.5" height="14" rx="2.5" fill="currentColor"/>""",
    ),
)

/* ---------- HTML searchOnlineCovers() ---------- */

private class CoverHit(val url: String, val res: String)

private const val COVER_AGENT = "ENplayer/0.1 (Android)"

private fun <T> fetch(url: String, timeout: Int, read: (java.io.InputStream) -> T): T? = try {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = timeout
        c.readTimeout = timeout
        c.setRequestProperty("User-Agent", COVER_AGENT)
        if (c.responseCode !in 200..299) null else c.inputStream.use(read)
    } finally {
        c.disconnect()
    }
} catch (e: Exception) {
    Log.w("ENcover", "$url: $e")
    null
}

private fun fetchJson(url: String, timeout: Int): JSONObject? =
    fetch(url, timeout) { it.readBytes().toString(Charsets.UTF_8) }?.let { runCatching { JSONObject(it) }.getOrNull() }

private val CoverLatin: Map<Char, String> = run {
    val from = "абвгдежзийклмнопрстуфхцчшщъыьэюя"
    val to = "a b v g d e zh z i y k l m n o p r s t u f h ts ch sh shch _ y _ e yu ya".split(" ")
    from.indices.associate { from[it] to to[it].replace("_", "") } + mapOf(
        'ё' to "yo", '\u04D9' to "a", '\u0493' to "g", '\u049B' to "k", '\u04A3' to "n", '\u04E9' to "o",
        '\u04B1' to "u", '\u04AF' to "u", '\u04BB' to "h", '\u0456' to "i",
    )
}

private fun coverLat(s: String): String = s.lowercase().map { CoverLatin[it] ?: it.toString() }.joinToString("")

private fun coverClean(s: String): String = s
    .replace(Regex("""\([^)]*(feat|ft\.|remix|prod|official|audio|video|lyrics|single|version)[^)]*\)""", RegexOption.IGNORE_CASE), "")
    .replace(Regex("""\[[^\]]*\]"""), "")
    .replace(Regex("""\s+-\s+single$""", RegexOption.IGNORE_CASE), "")
    .replace(Regex("""\s+"""), " ").trim()

/** HTML buildSearchQueries(). */
private fun coverQueries(t: Track): List<String> {
    val artist = if (t.artist != "Неизвестный артист") coverClean(t.artist) else ""
    val title = coverClean(t.title)
    val genre = if (t.genre != "Без жанра") t.genre.trim() else ""
    return listOf(
        "$artist $title",
        coverLat(artist) + " " + coverLat(title),
        if (genre.isNotEmpty()) "$artist $title $genre" else "",
        title,
        coverLat(title),
    ).map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(5)
}

private fun JSONObject.items(name: String): List<JSONObject> {
    val a = optJSONArray(name) ?: return emptyList()
    return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
}

private suspend fun searchCovers(t: Track): List<CoverHit> = withContext(Dispatchers.IO) {
    val queries = coverQueries(t)
    val found = LinkedHashMap<String, CoverHit>()
    fun push(url: String, res: String) {
        if (url.isNotEmpty() && url !in found) found[url] = CoverHit(url, res)
    }
    // 1. iTunes
    for (q in queries.take(3)) {
        fetchJson("https://itunes.apple.com/search?term=" + Uri.encode(q) + "&entity=song&limit=6", 5000)
            ?.items("results")?.forEach { item ->
                val art = item.optString("artworkUrl100")
                if (art.isNotEmpty()) {
                    push(art.replace("100x100bb", "1200x1200bb"), "1200×1200")
                    if (found.size < 6) push(art.replace("100x100bb", "600x600bb"), "600×600")
                }
            }
        ensureActive()
        if (found.size >= 6) break
    }
    // 2. Deezer
    if (found.size < 6) {
        for (q in queries.take(3)) {
            fetchJson("https://api.deezer.com/search?q=" + Uri.encode(q) + "&limit=6", 4500)
                ?.items("data")?.forEach { item ->
                    val album = item.optJSONObject("album") ?: return@forEach
                    val xl = if (album.isNull("cover_xl")) "" else album.optString("cover_xl")
                    val big = if (album.isNull("cover_big")) "" else album.optString("cover_big")
                    if (xl.isNotEmpty()) push(xl, "1000×1000") else push(big, "500×500")
                }
            ensureActive()
            if (found.size >= 6) break
        }
    }
    // 3. MusicBrainz + Cover Art Archive
    if (found.size < 4 && queries.isNotEmpty()) {
        fetchJson("https://musicbrainz.org/ws/2/recording/?query=" + Uri.encode(queries[0]) + "&fmt=json&limit=4", 5000)
            ?.items("recordings")?.forEach { rec ->
                val id = rec.items("releases").firstOrNull()?.optString("id").orEmpty()
                if (id.isNotEmpty()) push("https://coverartarchive.org/release/$id/front-1200", "1200×1200")
            }
    }
    found.values.take(6)
}

/** Скачивает выбранную обложку во временный файл; дальше её копирует setCover(). */
private suspend fun downloadCover(context: Context, url: String): File? = withContext(Dispatchers.IO) {
    val bytes = fetch(url, 10000) { it.readBytes() } ?: return@withContext null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0) return@withContext null
    try {
        context.cacheDir.listFiles()?.filter { it.name.startsWith("cover-pick-") }?.forEach { it.delete() }
        File(context.cacheDir, "cover-pick-${System.currentTimeMillis()}").apply { writeBytes(bytes) }
    } catch (e: java.io.IOException) {
        Log.w("ENcover", "save: $e")
        null
    }
}

@Composable
private fun CoverSkeleton() {
    val shine by rememberInfiniteTransition(label = "coverSkeleton").animateFloat(
        0.05f, 0.12f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "coverShine",
    )
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = shine)))
}

@Composable
private fun CoverOption(hit: CoverHit, onFail: () -> Unit, onClick: () -> Unit) {
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    val fail by rememberUpdatedState(onFail)
    LaunchedEffect(hit.url) {
        val decoded = withContext(Dispatchers.IO) {
            fetch(hit.url, 8000) { it.readBytes() }?.let { bytes ->
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                var sample = 1
                while (o.outWidth / (sample * 2) >= 400) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }
        if (decoded == null) fail() else image = decoded.asImageBitmap()
    }
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .fillMaxSize()
            .clip(shape)
            .background(Color(0xFF1A1A1F))
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
            .semantics { contentDescription = "Выбрать обложку ${hit.res}" }
            .clickable(enabled = image != null, role = Role.Button, onClick = onClick),
    ) {
        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        BasicText(
            hit.res,
            Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.Black.copy(alpha = 0.72f))
                .padding(horizontal = 7.dp, vertical = 2.dp),
            style = TextStyle(fontFamily = EnFont, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFF4F4F5)),
        )
    }
}
