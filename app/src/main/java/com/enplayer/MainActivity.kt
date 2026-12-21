package com.enplayer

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
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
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
import com.enplayer.data.Playlist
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
        setContent { EnApp() }
    }
}

@Composable
private fun EnApp() {
    var tabId by rememberSaveable { mutableStateOf(EnTab.LibraryHome.id) }

    // HTML: `let tracks = []; let playlists = []; let queueIds = [];` (строки 3086-3088).
    // Треки и очередь наполняет импорт; плейлисты ещё не перенесены.
    val library: LibraryViewModel = viewModel()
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

    // HTML popstate: подгруппа -> категория -> главный экран библиотеки.
    BackHandler(enabled = tabId == EnTab.LibraryHome.id && categoryKey != null) {
        if (subGroup != null) subGroup = null else categoryKey = null
    }

    Column(
        Modifier
            .fillMaxSize()
            .then(if (blur > 0.dp) Modifier.blur(blur) else Modifier)
            .background(EnColors.ShellBg)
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
                            // Плеер, лайки, удаление и плейлисты ещё не перенесены.
                            onPlay = {},
                            onLike = {},
                            onDeleteTrack = {},
                            onRemoveFromPlaylist = { _, _ -> },
                            onNewPlaylist = {},
                            onDeletePlaylist = {},
                        )
                    }
                }
            }
        }

        BottomNav(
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

    // Поверх всего экрана, включая нижнюю навигацию (как .sheet внутри .phone-shell).
    LibraryMenuSheet(
        open = menuOpen,
        page = menuPage,
        onDismiss = { menuOpen = false },
        // runLibraryScanAnimation() ещё не перенесена: пункт пока только закрывает шторку.
        onScan = { menuOpen = false },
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
private fun BottomNav(selected: String, onSelect: (String) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(EnColors.NavBg)
            .drawBehind {
                val y = 0.5.dp.toPx()
                drawLine(
                    color = EnColors.Border08,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            .navigationBarsPadding()
            .padding(start = 6.dp, top = 7.dp, end = 6.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            EnTab.entries.forEach { tab ->
                NavButton(
                    tab = tab,
                    active = tab.id == selected,
                    onClick = { onSelect(tab.id) },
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

@Composable
private fun NavButton(
    tab: EnTab,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, tween(140), label = "navScale")
    val tint by animateColorAsState(
        if (active) EnColors.Accent else EnColors.NavInactive,
        tween(160),
        label = "navTint",
    )

    Box(
        modifier
            .height(48.dp)
            .semantics { contentDescription = tab.label }
            .clickable(
                interactionSource = source,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .graphicsLayer { scaleX = scale; scaleY = scale },
        contentAlignment = Alignment.Center,
    ) {
        SvgIcon(nodes = tab.icon, tint = tint, size = 26.dp)
    }
}
