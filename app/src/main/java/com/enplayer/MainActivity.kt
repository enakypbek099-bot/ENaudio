package com.enplayer

import com.enplayer.ui.theme.hudFrame
import com.enplayer.ui.theme.EnStyle
import com.enplayer.ui.theme.paletteOf
import com.enplayer.ui.theme.LocalEnPalette
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.CompositionLocalProvider
import android.widget.Toast
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.animation.core.Animatable
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.enplayer.data.LibraryViewModel
import com.enplayer.data.LikeStatus
import com.enplayer.data.Playlist
import com.enplayer.data.ScanState
import com.enplayer.player.PlayerViewModel
import com.enplayer.ui.components.EnToastHost
import com.enplayer.ui.components.ScanOverlay
import com.enplayer.ui.components.rememberToastState
import com.enplayer.ui.library.pluralTracks
import com.enplayer.ui.player.MiniPlayer
import com.enplayer.ui.player.NowPlayingScreen
import com.enplayer.ui.icons.EnIcons
import com.enplayer.ui.icons.SvgIcon
import com.enplayer.ui.icons.SvgNode
import com.enplayer.ui.library.CategoryScreen
import com.enplayer.ui.library.LIBRARY_CATEGORIES
import com.enplayer.ui.library.LibraryMenuPage
import com.enplayer.ui.library.LibraryMenuSheet
import com.enplayer.ui.library.LibraryScreen
import com.enplayer.ui.library.TracksViewMode
import com.enplayer.ui.theme.EnColors

/** Same as the faux iOS home bar inside .phone-shell in ENplayer.html (line 326). */
private const val SHOW_HOME_BAR = true

private enum class EnTab(val id: String, val label: String, val icon: List<SvgNode>) {
    LibraryHome("library_home", "Библиотека", EnIcons.NavLibrary),
    Eq("eq", "Эквалайзер", EnIcons.NavEq),
    Search("search", "Поиск", EnIcons.NavSearch),
    Settings("settings", "Настройки", EnIcons.NavSettings),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        setContent {
            val prefs = remember { getSharedPreferences("enplayer", 0) }
            var cyber by remember { mutableStateOf(prefs.getBoolean("theme_cyber", false)) }
            CompositionLocalProvider(LocalEnPalette provides paletteOf(if (cyber) EnStyle.Cyber else EnStyle.Classic)) {
                EnApp(onToggleTheme = {
                    cyber = !cyber
                    prefs.edit().putBoolean("theme_cyber", cyber).apply()
                    Toast.makeText(this, if (cyber) EnStyle.Cyber.title else EnStyle.Classic.title, Toast.LENGTH_SHORT).show()
                })
            }
        }
    }
}

@Composable
private fun EnApp(onToggleTheme: () -> Unit) {
    var tabId by rememberSaveable { mutableStateOf(EnTab.LibraryHome.id) }

    // HTML: `let tracks = []; let playlists = []; let queueIds = [];` (строки 3086-3088).
    // Треки и очередь наполняет импорт; плейлисты ещё не перенесены.
    val library: LibraryViewModel = viewModel()
    val player: PlayerViewModel = viewModel()
    SideEffect { player.library = library }
    val toast = rememberToastState()
    val tracks = library.tracks
    val queueIds = library.queueIds
    val playlists by remember { mutableStateOf<List<Playlist>>(emptyList()) }
    // HTML: `let libAddHintShown = false;` — подсказка один раз за запуск.
    var libAddHintShown by rememberSaveable { mutableStateOf(false) }

    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var menuPage by rememberSaveable { mutableStateOf(LibraryMenuPage.Main) }

    // HTML: #fileInput accept="audio/*" multiple и #folderInput webkitdirectory -> handleFiles().
    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> library.importFiles(uris) }
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { tree -> library.importFolder(tree) }

    // backdrop-filter: blur(6px); работает с Android 12, ниже остаётся только затемнение.
    val blur by animateDpAsState(if (menuOpen) 10.dp else 0.dp, tween(240), label = "sheetBlur")

    // HTML: activeCategory / activeSubGroup.
    var categoryKey by rememberSaveable { mutableStateOf<String?>(null) }
    var subGroup by rememberSaveable { mutableStateOf<String?>(null) }

    // HTML: localStorage 'enplayer_tracks_view_v1'.
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("enplayer", 0) }
    var viewMode by remember {
        val saved = prefs.getString("enplayer_tracks_view_v1", null)
        mutableStateOf(TracksViewMode.entries.find { it.id == saved } ?: TracksViewMode.List)
    }

    // HTML: #nowPlayingOverlay.open
    var npOpen by rememberSaveable { mutableStateOf(false) }
    val currentTrack = player.currentId?.let { id -> tracks.firstOrNull { it.id == id } }
    // HTML deleteTrack(): удалили играющий трек -> стоп и collapseFullPlayer().
    LaunchedEffect(player.currentId, currentTrack == null) {
        if (player.currentId != null && currentTrack == null) {
            player.stopAndClear()
            npOpen = false
        }
    }

    // Тосты из библиотеки (импорт, лайк, удаление) и ошибки воспроизведения.
    LaunchedEffect(library.pendingToast) {
        library.pendingToast?.let {
            toast.show(it)
            library.consumeToast()
        }
    }
    LaunchedEffect(player.error) {
        player.error?.let {
            toast.show(it)
            player.consumeError()
        }
    }

    // HTML runLibraryScanAnimation(): 1550 мс, ease-out cubic, затем «Все треки» и тост.
    var scanAnim by remember { mutableStateOf<ScanState?>(null) }
    var scanRun by remember { mutableStateOf(0) }
    LaunchedEffect(scanRun) {
        if (scanRun == 0) return@LaunchedEffect
        val progress = Animatable(0f)
        val total = library.tracks.size
        progress.animateTo(1f, tween(1550, easing = CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f))) {
            val p = (value * 100).toInt()
            val status = when {
                p < 35 -> "Проверка папок и аудиофайлов..."
                p < 75 -> "Обработка тегов (${pluralTracks(total)})..."
                p < 100 -> "Построение списка Все треки..."
                else -> "Готово!"
            }
            scanAnim = ScanState(p, status)
        }
        scanAnim = ScanState(100, "Готово!")
        delay(260)
        scanAnim = null
        tabId = EnTab.LibraryHome.id
        categoryKey = "all"
        subGroup = null
        toast.show("Сканирование завершено: ${pluralTracks(library.tracks.size)}")
    }

    // HTML popstate: подгруппа -> категория -> главный экран библиотеки.
    BackHandler(enabled = tabId == EnTab.LibraryHome.id && categoryKey != null) {
        if (subGroup != null) subGroup = null else categoryKey = null
    }
    // Последним: коллапс плеера важнее.
    BackHandler(enabled = npOpen) { npOpen = false }

    Column(
        Modifier
            .fillMaxSize()
            .then(if (blur > 0.dp) Modifier.blur(blur) else Modifier)
            .background(LocalEnPalette.current.let { if (it.style == EnStyle.Cyber) it.pageBg else EnColors.ShellBg })
    ) {
        // .tab-scroll: padding 20px 14px 16px 14px
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 14.dp, top = 20.dp, end = 14.dp, bottom = 16.dp)
        ) {
            if (tabId == EnTab.LibraryHome.id) {
                val category = LIBRARY_CATEGORIES.find { it.key == categoryKey }
                if (category == null) {
                    LibraryScreen(
                        tracks = tracks,
                        playlists = playlists,
                        queueIds = queueIds,
                        hintShown = libAddHintShown,
                        onHintShown = { libAddHintShown = true },
                        onOpenMenu = {
                            menuPage = LibraryMenuPage.Main
                            menuOpen = true
                        },
                        onOpenCategory = {
                            subGroup = null
                            categoryKey = it
                        },
                    )
                } else {
                    // key: при переходе в другой раздел список начинается сверху
                    key(category.key, subGroup) {
                        CategoryScreen(
                            category = category,
                            subGroup = subGroup,
                            tracks = tracks,
                            playlists = playlists,
                            queueIds = queueIds,
                            viewMode = viewMode,
                            onCycleView = {
                                viewMode = viewMode.next()
                                prefs.edit().putString("enplayer_tracks_view_v1", viewMode.id).apply()
                            },
                            onOpenSubGroup = { subGroup = it },
                            // HTML 'play': тот же трек -> открыть плеер, иначе playTrack(id, true).
                            onPlay = { id ->
                                if (id != player.currentId) player.play(id)
                                npOpen = true
                            },
                            onLike = { library.setLikeStatus(it, LikeStatus.Like) },
                            onDeleteTrack = { library.deleteTrack(it) },
                            // Плейлисты ещё не перенесены.
                            onRemoveFromPlaylist = { _, _ -> },
                            onNewPlaylist = {},
                            onDeletePlaylist = {},
                        )
                    }
                }
            }
        }

        if (currentTrack != null) {
            MiniPlayer(
                track = currentTrack,
                isPlaying = player.isPlaying,
                progress = if (player.durationMs > 0) player.positionMs.toFloat() / player.durationMs else 0f,
                onToggle = player::togglePlay,
                onOpen = { npOpen = true },
            )
        }

        BottomNav(
            onToggleTheme = onToggleTheme,
            selected = tabId,
            onSelect = {
                tabId = it
                if (it == EnTab.LibraryHome.id) {
                    categoryKey = null
                    subGroup = null
                }
            },
        )
    }

    library.report?.let { ImportReportDialog(it, library::dismissReport) }

    // .now-playing-overlay: translateY(102%) -> 0 за 0.34s cubic-bezier(0.22, 1, 0.36, 1).
    val npEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    AnimatedVisibility(
        visible = npOpen && currentTrack != null,
        enter = slideInVertically(tween(340, easing = npEase)) { (it * 1.02f).toInt() },
        exit = slideOutVertically(tween(340, easing = npEase)) { (it * 1.02f).toInt() },
    ) {
        currentTrack?.let { t ->
            NowPlayingScreen(
                track = t,
                isPlaying = player.isPlaying,
                positionMs = player.positionMs,
                durationMs = player.durationMs,
                shuffle = player.shuffle,
                repeatMode = player.repeatMode,
                onToggle = player::togglePlay,
                onPrev = player::playPrev,
                onNext = { player.playNext() },
                onSeek = player::seekToMs,
                onShuffle = {
                    toast.show(if (player.toggleShuffle()) "Перемешивание вкл." else "Перемешивание выкл.")
                },
                onRepeat = player::cycleRepeat,
                onLike = { library.setLikeStatus(t.id, LikeStatus.Like) },
                onDislike = { library.setLikeStatus(t.id, LikeStatus.Dislike) },
                showHomeBar = SHOW_HOME_BAR,
            )
        }
    }

    // Оверлей сканирования: реальный импорт либо анимация из меню «Сканировать».
    val scanShown = library.scan ?: scanAnim
    ScanOverlay(visible = scanShown != null, percent = scanShown?.percent ?: 0, status = scanShown?.status.orEmpty())
    EnToastHost(toast)

    // Поверх всего экрана, включая нижнюю навигацию (как .sheet внутри .phone-shell).
    LibraryMenuSheet(
        open = menuOpen,
        page = menuPage,
        onDismiss = { menuOpen = false },
        // HTML: closeSheets(); setTimeout(runLibraryScanAnimation, 80).
        onScan = {
            menuOpen = false
            scanRun++
        },
        onShowAddMenu = { menuPage = LibraryMenuPage.Add },
        onAddFolder = {
            menuOpen = false
            folderPicker.launch(null)
        },
        onAddFiles = {
            menuOpen = false
            filePicker.launch(arrayOf("audio/*"))
        },
    )
}

/** Временная диагностика импорта; уберётся, когда импорт подтвердится на устройстве. */
@Composable
private fun ImportReportDialog(text: String, onClose: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(EnColors.CardBg)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                BasicText(text, style = TextStyle(color = EnColors.White, fontSize = 13.sp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val style = TextStyle(color = EnColors.Accent, fontSize = 15.sp)
                BasicText(
                    "Копировать",
                    Modifier.clickable { clipboard.setText(AnnotatedString(text)) }.padding(8.dp),
                    style = style,
                )
                BasicText("Закрыть", Modifier.clickable(onClick = onClose).padding(8.dp), style = style)
            }
        }
    }
}

@Composable
private fun BottomNav(selected: String, onSelect: (String) -> Unit, onToggleTheme: () -> Unit) {
    val palette = LocalEnPalette.current
    val dockShape = RoundedCornerShape(26.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            // .bottom-nav: margin 6 16 12 16, radius 26
            .padding(start = 16.dp, top = 6.dp, end = 16.dp, bottom = 12.dp)
            .then(
                if (palette.style == EnStyle.Cyber) Modifier.hudFrame(palette.buttonBg, palette.frame, cut = 14.dp)
                else Modifier
                    .clip(dockShape)
                    .background(Brush.verticalGradient(listOf(Color(0xC72C2E36), Color(0xD61C1E24))))
                    .border(1.dp, Color.White.copy(alpha = 0.1f), dockShape)
            )
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            EnTab.entries.forEach { tab ->
                NavButton(
                    tab = tab,
                    active = tab.id == selected,
                    onClick = { onSelect(tab.id) },
                    // Временный переключатель темы: долгое нажатие на «Настройки».
                    onLongClick = if (tab == EnTab.entries.last()) onToggleTheme else null,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (SHOW_HOME_BAR) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(118.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(EnColors.HomeBar)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NavButton(
    tab: EnTab,
    active: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, tween(140), label = "navScale")
    val tint by animateColorAsState(
        if (active) LocalEnPalette.current.accent else EnColors.NavInactive,
        tween(160),
        label = "navTint",
    )

    Box(
        modifier
            .height(48.dp)
            .semantics { contentDescription = tab.label }
            .combinedClickable(
                interactionSource = source,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .graphicsLayer { scaleX = scale; scaleY = scale },
        contentAlignment = Alignment.Center,
    ) {
        SvgIcon(nodes = tab.icon, tint = tint, size = 26.dp)
    }
}
