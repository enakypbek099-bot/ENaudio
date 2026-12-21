package com.enplayer.ui.library

import androidx.compose.ui.graphics.Color
import com.enplayer.ui.icons.SvgCircle
import com.enplayer.ui.icons.SvgLine
import com.enplayer.ui.icons.SvgNode
import com.enplayer.ui.icons.SvgPath
import com.enplayer.ui.icons.SvgRect

data class LibraryCategory(
    val key: String,
    val label: String,
    val color: Color,
    val icon: List<SvgNode>,
)

/** Copied 1:1 from LIBRARY_CATEGORIES in ENplayer.html (lines 3067-3083). */
val LIBRARY_CATEGORIES: List<LibraryCategory> = listOf(
    LibraryCategory(
        "all", "Все треки", Color(0xFFE68443),
        listOf(
            SvgCircle(8f, 17.5f, 3f),
            SvgCircle(17.5f, 15.5f, 3f),
            SvgPath("M11 17.5V5.5l9.5-2v12", fill = false, strokeWidth = 2.2f, round = true),
            SvgPath("M11 9.5l9.5-2", fill = false, strokeWidth = 2.2f, strokeOpacity = 0.45f),
        ),
    ),
    LibraryCategory(
        "folders", "Папки", Color(0xFF4DA8DB),
        listOf(
            SvgPath(
                "M3 7a2.5 2.5 0 0 1 2.5-2.5h4.2l2 2h6.8A2.5 2.5 0 0 1 21 9v8.5a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 17.5z",
                fillOpacity = 0.35f,
            ),
            SvgPath("M3 10h18v7.5A2.5 2.5 0 0 1 18.5 20h-13A2.5 2.5 0 0 1 3 17.5z"),
        ),
    ),
    LibraryCategory(
        "albums", "Альбомы", Color(0xFFA574DE),
        listOf(
            SvgCircle(12f, 12f, 9.2f, fillOpacity = 0.35f),
            SvgCircle(12f, 12f, 4.6f),
            SvgCircle(12f, 12f, 1.5f, fillColor = Color(0xFF101013)),
        ),
    ),
    LibraryCategory(
        "artists", "Исполнители", Color(0xFFDB6590),
        listOf(
            SvgRect(8.5f, 3f, 7f, 11f, 3.5f),
            SvgPath(
                "M5.5 11.5a6.5 6.5 0 0 0 13 0",
                fill = false, strokeWidth = 2.2f, strokeOpacity = 0.55f, round = true,
            ),
            SvgLine(12f, 18f, 12f, 21f, 2.2f),
            SvgLine(8.5f, 21f, 15.5f, 21f, 2.2f),
        ),
    ),
    LibraryCategory(
        "genres", "Жанры", Color(0xFF45B88F),
        listOf(
            SvgPath(
                "M4 13.5v-1.5a8 8 0 0 1 16 0v1.5",
                fill = false, strokeWidth = 2.3f, strokeOpacity = 0.5f, round = true,
            ),
            SvgRect(3f, 12.5f, 4.5f, 7.5f, 2.2f),
            SvgRect(16.5f, 12.5f, 4.5f, 7.5f, 2.2f),
        ),
    ),
    LibraryCategory(
        "years", "Годы", Color(0xFFE0A548),
        listOf(
            SvgRect(3.5f, 5f, 17f, 15.5f, 3f, 0.3f),
            SvgRect(3.5f, 5f, 17f, 5f, 2.5f),
            SvgCircle(8.5f, 14.5f, 1.5f),
            SvgCircle(15.5f, 14.5f, 1.5f),
            SvgLine(8f, 3f, 8f, 6f, 2.2f),
            SvgLine(16f, 3f, 16f, 6f, 2.2f),
        ),
    ),
    LibraryCategory(
        "composers", "Композиторы", Color(0xFF7884E0),
        listOf(
            SvgPath("M4.5 19.5l4.6-1.1 9.8-9.8-3.5-3.5-9.8 9.8z", fillOpacity = 0.45f),
            SvgPath("M14.2 4.6l1.8-1.8a1.9 1.9 0 0 1 2.7 0l.7.7a1.9 1.9 0 0 1 0 2.7l-1.8 1.8z"),
            SvgLine(4.5f, 20.5f, 19.5f, 20.5f, 2.1f),
        ),
    ),
    LibraryCategory(
        "playlists", "Плейлисты", Color(0xFFE05A5A),
        listOf(
            SvgRect(3.5f, 5.5f, 12f, 2.6f, 1.3f),
            SvgRect(3.5f, 11f, 12f, 2.6f, 1.3f, 0.5f),
            SvgRect(3.5f, 16.5f, 7.5f, 2.6f, 1.3f),
            SvgPath("M17.5 11.5v7.5M13.8 15.2h7.4", fill = false, strokeWidth = 2.3f, round = true),
        ),
    ),
    LibraryCategory(
        "queue", "Очередь", Color(0xFF3FB4C9),
        listOf(
            SvgRect(3.5f, 6f, 17f, 2.4f, 1.2f, 0.45f),
            SvgRect(3.5f, 11f, 11.5f, 2.4f, 1.2f),
            SvgRect(3.5f, 16f, 11.5f, 2.4f, 1.2f, 0.45f),
            SvgPath("M17 11.5v7l4-3.5z"),
        ),
    ),
    LibraryCategory(
        "most_played", "Часто воспр.", Color(0xFFDEB943),
        listOf(
            SvgPath(
                "M13 2.5L4.5 13h6.5l-1 8.5L19.5 10.5H13z",
                fillOpacity = 0.42f, strokeWidth = 1.6f, round = true,
            ),
        ),
    ),
    LibraryCategory(
        "liked", "Понравилось", Color(0xFF45B88F),
        listOf(
            SvgPath(
                "M9.5 9.5V5a2.3 2.3 0 0 1 2.3-2.3l2.9 6.8v10H6.2a2.2 2.2 0 0 1-2.1-1.8L3 11.5A2.2 2.2 0 0 1 5.2 9z",
                fillOpacity = 0.55f,
            ),
            SvgRect(16.5f, 9.5f, 4f, 10f, 1.4f),
        ),
    ),
    LibraryCategory(
        "disliked", "Не понравилось", Color(0xFF8F9EB3),
        listOf(
            SvgPath(
                "M9.5 14.5v4.5a2.3 2.3 0 0 0 2.3 2.3l2.9-6.8V4.5H6.2a2.2 2.2 0 0 0-2.1 1.8l-1.1 6.2A2.2 2.2 0 0 0 5.2 15z",
                fillOpacity = 0.5f,
            ),
            SvgRect(16.5f, 4.5f, 4f, 10f, 1.4f),
        ),
    ),
    LibraryCategory(
        "recent_played", "Недавно воспр.", Color(0xFF47B8AB),
        listOf(
            SvgCircle(12f, 12f, 8.8f, fillOpacity = 0.3f, strokeWidth = 1.9f),
            SvgPath("M12 7v5.2l3.6 2", fill = false, strokeWidth = 2.2f, round = true),
        ),
    ),
    LibraryCategory(
        "recent_added", "Недавно добав.", Color(0xFF8EC458),
        listOf(
            SvgRect(4f, 4f, 16f, 16f, 4.2f, 0.3f),
            SvgPath("M12 8v8M8 12h8", fill = false, strokeWidth = 2.4f, round = true),
        ),
    ),
    LibraryCategory(
        "long", "Длинные", Color(0xFFB07DE3),
        listOf(
            SvgPath(
                "M4 10v4M8 6v12M12 8v8M16 4.5v15M20 9.5v5",
                fill = false, strokeWidth = 2.4f, round = true,
            ),
        ),
    ),
)
