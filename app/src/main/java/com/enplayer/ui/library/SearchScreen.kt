package com.enplayer.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enplayer.data.Track
import com.enplayer.ui.icons.HtmlSvgIcon
import com.enplayer.ui.theme.EnFont

private const val SUGGESTIONS = 6

private val Gray = Color(0xFF9CA3AF)

private const val SEARCH_ICON =
    """<circle cx="11" cy="11" r="7.5" stroke="currentColor" stroke-width="2"/><line x1="21" y1="21" x2="16.65" y2="16.65" stroke="currentColor" stroke-width="2"/>"""
private const val CLEAR_ICON = """<path d="M18 6L6 18M6 6L18 18" stroke="currentColor" stroke-width="2.2"/>"""

/** HTML activeTab === 'search'. */
@Composable
fun SearchScreen(
    tracks: List<Track>,
    query: String,
    onQuery: (String) -> Unit,
    currentId: String?,
    onPlay: (String) -> Unit,
    onLike: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val focus = LocalFocusManager.current
    // Порядок подсказок не меняется, пока открыта вкладка: строки не прыгают под пальцем.
    val frequentIds = remember(tracks.map { it.id }) {
        tracks.sortedByDescending { it.playCount }.take(SUGGESTIONS).map { it.id }
    }
    val q = query.trim()
    val shown = if (q.isEmpty()) {
        val byId = tracks.associateBy { it.id }
        frequentIds.mapNotNull { byId[it] }
    } else {
        tracks.filter { t ->
            listOf(t.title, t.artist, t.album, t.genre, t.composer).any { it.contains(q, ignoreCase = true) }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        // Последние строки можно поднять выше клавиатуры.
        contentPadding = PaddingValues(bottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "title") {
            BasicText(
                "Поиск",
                Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
                style = TextStyle(
                    fontFamily = EnFont, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.6).sp, color = Color.White,
                ),
            )
        }
        item(key = "field") {
            SearchField(query, onQuery, onDone = { focus.clearFocus() })
        }
        if (shown.isEmpty()) {
            item(key = "empty") {
                val none = tracks.isEmpty()
                BasicText(
                    if (none) "Пока нечего искать" else "Ничего не найдено",
                    Modifier.fillMaxWidth().padding(vertical = 56.dp),
                    style = TextStyle(
                        fontFamily = EnFont, textAlign = TextAlign.Center,
                        fontSize = if (none) 14.sp else 12.sp,
                        fontWeight = if (none) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (none) Color.White else Gray,
                    ),
                )
            }
        } else {
            item(key = "gap") { Box(Modifier.size(0.dp)) }
            items(shown, key = { "s:${it.id}" }) { t ->
                TrackRow(
                    track = t,
                    onPlay = {
                        focus.clearFocus()
                        onPlay(t.id)
                    },
                    onLike = { onLike(t.id) },
                    onDelete = {
                        focus.clearFocus()
                        onDelete(t.id)
                    },
                    active = t.id == currentId,
                )
            }
        }
    }
}

/** #tabSearchInput: radius 18, значок слева; «×» появляется, когда есть текст. */
@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, onDone: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val text = TextStyle(fontFamily = EnFont, fontSize = 14.sp, color = Color.White)
    Row(
        Modifier
            .fillMaxWidth()
            .shadow(6.dp, shape)
            .clip(shape)
            .background(Color(0xFF101013))
            .background(
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.055f),
                    0.45f to Color.White.copy(alpha = 0.015f),
                    1f to Color(0xC7101013),
                )
            )
            .border(
                1.dp,
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.15f), Color.White.copy(alpha = 0.09f))),
                shape,
            )
            .padding(start = 14.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HtmlSvgIcon(SEARCH_ICON, size = 16.dp, box = 24f, color = Gray)
        BasicTextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.weight(1f).padding(start = 10.dp, top = 14.dp, bottom = 14.dp),
            singleLine = true,
            textStyle = text,
            cursorBrush = SolidColor(Color.White),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onDone() }),
            decorationBox = { field ->
                Box {
                    if (query.isEmpty()) {
                        BasicText("Треки, артисты, альбомы...", maxLines = 1, style = text.copy(color = Color(0xFF6B7280)))
                    }
                    field()
                }
            },
        )
        // Место под «×» занято всегда, чтобы высота поля не менялась.
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .then(
                    if (query.isEmpty()) Modifier
                    else Modifier
                        .background(Color.White.copy(alpha = 0.1f))
                        .semantics { contentDescription = "Очистить" }
                        .clickable(role = Role.Button) { onQuery("") }
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (query.isNotEmpty()) HtmlSvgIcon(CLEAR_ICON, size = 14.dp, box = 24f, color = Color(0xFFE5E7EB))
        }
    }
}
