package com.enplayer

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.enplayer.ui.theme.EnFont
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
import com.enplayer.player.PlayerViewModel
import com.enplayer.ui.components.EnToastHost
import com.enplayer.ui.components.ScanOverlay
import com.enplayer.ui.components.rememberToastState
import com.enplayer.ui.player.MiniPlayer
import com.enplayer.ui.player.NowPlayingScreen
import com.enplayer.ui.player.TrackMenu
import com.enplayer.ui.player.LyricsSheet
import com.enplayer.ui.player.LyricsViewModel
import com.enplayer.ui.player.PlaylistSheets
import com.enplayer.ui.player.PlaylistViewModel
import com.enplayer.ui.icons.EnIcons
import com.enplayer.ui.icons.SvgIcon
import com.enplayer.ui.icons.SvgNode
import com.enplayer.ui.library.SearchScreen
import com.enplayer.ui.library.CategoryScreen
import com.enplayer.ui.library.LIBRARY_CATEGORIES
import com.enplayer.ui.library.LibraryMenuSheet
import com.enplayer.ui.library.LibraryScreen
import com.enplayer.ui.library.TracksViewMode
import com.enplayer.ui.equalizer.EqSheets
import com.enplayer.ui.equalizer.EqualizerScreen
import com.enplayer.ui.equalizer.EqUi
import com.enplayer.ui.theme.EnColors
import com.enplayer.ui.settings.SettingsScreen
import com.enplayer.ui.settings.SettingsView

/** Same as the faux iOS home bar inside .phone-shell in ENplayer.html (line 326). */
private const val SHOW_HOME_BAR = false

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
                EnApp(onPickTheme = { value ->
                    cyber = value
                    prefs.edit().putBoolean("theme_cyber", value).apply()
                })
            }
        }
    }
}

@Composable
private fun EnApp(onPickTheme: (Boolean) -> Unit) {
    var tabId by rememberSaveable { mutableStateOf(EnTab.LibraryHome.id) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    // HTML settingsSubView: null — главное меню настроек.
    var settingsView by rememberSaveable { mutableStateOf<SettingsView?>(null) }

    // HTML: `let tracks = []; let playlists = []; let queueIds = [];` (строки 3086-3088).
    // Треки и очередь наполняет импорт; плейлисты — PlaylistViewModel.
    val library: LibraryViewModel = viewModel()
    val player: PlayerViewModel = viewModel()
    SideEffect { player.library = library }
    val toast = rememberToastState()
    val tracks = library.tracks
    val queueIds = library.queueIds
    val playlistModel: PlaylistViewModel = viewModel()
    val playlists = playlistModel.playlists
    val lyricsModel: LyricsViewModel = viewModel()
    // HTML: `let libAddHintShown = false;` — подсказка один раз за запуск.
    var libAddHintShown by rememberSaveable { mutableStateOf(false) }

    var menuOpen by rememberSaveable { mutableStateOf(false) }

    // HTML: #fileInput accept="audio/*" multiple и #folderInput webkitdirectory -> handleFiles().
    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> library.importFiles(uris) }
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { tree -> library.importFolder(tree) }

    // backdrop-filter: blur(6px); работает с Android 12, ниже остаётся только затемнение.

    // HTML: activeCategory / activeSubGroup.
    var categoryKey by rememberSaveable { mutableStateOf<String?>(null) }
    var subGroup by rememberSaveable { mutableStateOf<String?>(null) }
    // Трек, до которого нужно прокрутить «Все треки».
    var revealId by remember { mutableStateOf<String?>(null) }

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
    // HTML #menuSheet: меню «•••» на экране плеера.
    var trackMenuOpen by rememberSaveable { mutableStateOf(false) }
    // Трек, удаление которого ждёт подтверждения.
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    val npBlur by animateDpAsState(if (trackMenuOpen || (playlistModel.sheet != null && npOpen)) 10.dp else 0.dp, tween(240), label = "trackMenuBlur")
    LaunchedEffect(npOpen) { if (!npOpen) trackMenuOpen = false }

    // backdrop-filter под листами плейлистов и под шторкой библиотеки.
    val blur by animateDpAsState(
        if (menuOpen || EqUi.sheet != null || (playlistModel.sheet != null && !npOpen)) 10.dp else 0.dp, tween(240), label = "sheetBlur",
    )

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

    // HTML popstate: подгруппа -> категория -> главный экран библиотеки.
    BackHandler(enabled = tabId == EnTab.LibraryHome.id && categoryKey != null) {
        if (subGroup != null) subGroup = null else categoryKey = null
    }
    // HTML popstate: раздел настроек -> главное меню настроек.
    BackHandler(enabled = tabId == EnTab.Settings.id && settingsView != null) { settingsView = null }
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
                            currentId = player.currentId,
                            revealId = revealId,
                            onRevealed = { if (revealId == it) revealId = null },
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
                            onDeleteTrack = { deleteId = it },
                            onRemoveFromPlaylist = { trackId, playlistId ->
                                playlistModel.remove(trackId, playlistId)
                                library.toast("Убрано из плейлиста")
                            },
                            onNewPlaylist = { playlistModel.openCreate() },
                            onDeletePlaylist = {
                                playlistModel.delete(it)
                                subGroup = null
                                library.toast("Плейлист удалён")
                            },
                        )
                    }
                }
            } else if (tabId == EnTab.Settings.id) {
                SettingsScreen(
                    view = settingsView,
                    onOpen = { settingsView = it },
                    onBack = { settingsView = null },
                    onPickTheme = { cyber ->
                        onPickTheme(cyber)
                        toast.show(if (cyber) "Тема: Кибер-неон" else "Тема: Классика")
                    },
                )
            } else if (tabId == EnTab.Eq.id) {
                EqualizerScreen(onToast = library::toast)
            } else if (tabId == EnTab.Search.id) {
                SearchScreen(
                    tracks = tracks,
                    query = searchQuery,
                    onQuery = { searchQuery = it },
                    currentId = player.currentId,
                    onPlay = { id ->
                        if (id != player.currentId) player.play(id)
                        npOpen = true
                    },
                    onLike = { library.setLikeStatus(it, LikeStatus.Like) },
                    onDelete = { deleteId = it },
                )
            }
        }

        if (currentTrack != null) {
            MiniPlayer(
                track = currentTrack,
                isPlaying = player.isPlaying,
                progress = if (player.durationMs > 0) player.positionMs.toFloat() / player.durationMs else 0f,
                onToggle = player::togglePlay,
                onPrev = player::playPrev,
                onNext = { player.playNext() },
                onOpen = { npOpen = true },
            )
        }

        BottomNav(
            selected = tabId,
            onSelect = {
                tabId = it
                if (it == EnTab.LibraryHome.id) {
                    categoryKey = null
                    subGroup = null
                }
                if (it == EnTab.Settings.id) settingsView = null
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
                track = lyricsModel.merge(t),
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
                onMenu = { trackMenuOpen = true },
                onLyrics = { lyricsModel.openEditor(t.id) },
                onAddToPlaylist = { playlistModel.openPick(t.id) },
                // Свернуть плеер, открыть «Все треки» и прокрутить до этой песни.
                onShowInLibrary = {
                    npOpen = false
                    tabId = EnTab.LibraryHome.id
                    categoryKey = "all"
                    subGroup = null
                    revealId = t.id
                },
                modifier = if (npBlur > 0.dp) Modifier.blur(npBlur) else Modifier,
            )
        }
    }

    TrackMenu(
        open = trackMenuOpen && npOpen && currentTrack != null,
        track = currentTrack,
        durationSec = if (player.durationMs > 0) player.durationMs / 1000.0 else currentTrack?.duration ?: 0.0,
        onDismiss = { trackMenuOpen = false },
        onLike = { library.setLikeStatus(it, LikeStatus.Like) },
        onDislike = { library.setLikeStatus(it, LikeStatus.Dislike) },
        onDelete = { deleteId = it },
        onAddQueue = {
            trackMenuOpen = false
            library.addToQueue(it)
        },
        onPickCover = library::setCover,
        onLyrics = {
            trackMenuOpen = false
            lyricsModel.openView(it)
        },
        onPlaylist = {
            trackMenuOpen = false
            playlistModel.openPick(it)
        },
        // HTML jumpToTrackCategory(): свернуть плеер и открыть группу в библиотеке.
        onOpenCategory = { key, group ->
            trackMenuOpen = false
            npOpen = false
            tabId = EnTab.LibraryHome.id
            categoryKey = key
            subGroup = group.ifEmpty { null }
        },
    )

    LyricsSheet(
        lyricsModel,
        track = tracks.firstOrNull { it.id == lyricsModel.target }?.let { lyricsModel.merge(it) },
        onToast = library::toast,
    )
    PlaylistSheets(playlistModel, onToast = library::toast)
    // Листы пресетов эквалайзера: поверх нижней навигации.
    EqSheets(onToast = library::toast)

    deleteId?.let { id ->
        ConfirmDeleteDialog(
            onCancel = { deleteId = null },
            onConfirm = {
                deleteId = null
                trackMenuOpen = false
                playlistModel.removeEverywhere(id)
                library.deleteTrack(id)
            },
        )
    }

    // Оверлей прогресса при импорте папки или файлов.
    val scan = library.scan
    ScanOverlay(visible = scan != null, percent = scan?.percent ?: 0, status = scan?.status.orEmpty())
    EnToastHost(toast)

    // Поверх всего экрана, включая нижнюю навигацию (как .sheet внутри .phone-shell).
    LibraryMenuSheet(
        open = menuOpen,
        onDismiss = { menuOpen = false },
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

/** Подтверждение удаления: слой внутри окна, чтобы не мигали системные панели. */
@Composable
private fun ConfirmDeleteDialog(onCancel: () -> Unit, onConfirm: () -> Unit) {
    BackHandler(onBack = onCancel)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.7f))
            .pointerInput(Unit) { detectTapGestures { onCancel() } },
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(24.dp)
        Column(
            Modifier
                .padding(horizontal = 28.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(Color(0xFF17181C))
                .border(
                    1.dp,
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.08f))),
                    shape,
                )
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            BasicText(
                "Вы действительно хотите удалить этот трек?",
                Modifier.fillMaxWidth(),
                style = TextStyle(
                    fontFamily = EnFont, color = Color.White, fontSize = 16.sp,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                ),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DialogButton("Отмена", Color.White.copy(alpha = 0.1f), Modifier.weight(1f), onCancel)
                DialogButton("Удалить", Color(0xFFDC2626), Modifier.weight(1f), onConfirm)
            }
        }
    }
}

@Composable
private fun DialogButton(label: String, fill: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(fill)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            label,
            style = TextStyle(fontFamily = EnFont, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold),
        )
    }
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
private fun BottomNav(selected: String, onSelect: (String) -> Unit) {
    val palette = LocalEnPalette.current
    val dockShape = RoundedCornerShape(22.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            // Панель уже и ниже, чем .bottom-nav в HTML (по просьбе).
            .padding(start = 20.dp, top = 4.dp, end = 20.dp, bottom = 8.dp)
            .then(
                if (palette.style == EnStyle.Cyber) Modifier.hudFrame(palette.buttonBg, palette.frame, cut = 14.dp)
                else Modifier
                    .clip(dockShape)
                    .background(Brush.verticalGradient(listOf(Color(0xC72C2E36), Color(0xD61C1E24))))
                    .border(1.dp, Color.White.copy(alpha = 0.1f), dockShape)
            )
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            EnTab.entries.forEach { tab ->
                NavButton(
                    tab = tab,
                    active = tab.id == selected,
                    onClick = { onSelect(tab.id) },
                    onLongClick = null,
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
            .height(46.dp)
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
        SvgIcon(nodes = tab.icon, tint = tint, size = 27.dp)
    }
}
