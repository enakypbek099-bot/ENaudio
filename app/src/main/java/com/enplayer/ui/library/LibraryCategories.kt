package com.enplayer.ui.library

import androidx.compose.ui.graphics.Color

/** icon — содержимое <svg viewBox="0 0 32 32"> из ENplayer.html без изменений (только id без суффикса). */
data class LibraryCategory(
    val key: String,
    val label: String,
    val color: Color,
    val icon: String,
)

/** LIBRARY_CATEGORIES из ENplayer.html. */
val LIBRARY_CATEGORIES: List<LibraryCategory> = listOf(
    LibraryCategory(
        "all", "Все треки", Color(0xFFFF9640),
        """
<defs>
<linearGradient id="g" x1="6" y1="4" x2="26" y2="28" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#ffc073"/>
<stop offset="55%" stop-color="#ff8330"/>
<stop offset="100%" stop-color="#cc470a"/>
</linearGradient>
<linearGradient id="s" x1="12" y1="4" x2="24" y2="22" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#ffe0b2"/>
<stop offset="100%" stop-color="#ff7a24"/>
</linearGradient>
</defs>
<path d="M13.5 9.2v12.2" stroke="url(#g)" stroke-opacity="0.32" stroke-width="5" stroke-linecap="round"/>
<path d="M12.5 22.8V8.4l12.2-2.7v14.5" stroke="url(#g)" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/>
<path d="M12.5 11.4l12.2-2.7" stroke="url(#s)" stroke-width="2.8" stroke-linecap="round" stroke-opacity="0.88"/>
<ellipse cx="9.6" cy="23.2" rx="4.2" ry="3.3" transform="rotate(-14 9.6 23.2)" fill="url(#g)" stroke="#ffd39e" stroke-opacity="0.55" stroke-width="0.9"/>
<ellipse cx="21.8" cy="20.6" rx="4.2" ry="3.3" transform="rotate(-14 21.8 20.6)" fill="url(#g)" stroke="#ffd39e" stroke-opacity="0.55" stroke-width="0.9"/>
""",
    ),
    LibraryCategory(
        "folders", "Папки", Color(0xFF4CB8FF),
        """
<defs>
<linearGradient id="g" x1="4" y1="7" x2="28" y2="26" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#87dcff"/>
<stop offset="55%" stop-color="#35a4f5"/>
<stop offset="100%" stop-color="#1761b8"/>
</linearGradient>
<linearGradient id="f" x1="5" y1="12" x2="27" y2="26" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#a8e8ff" stop-opacity="0.95"/>
<stop offset="100%" stop-color="#2286e0" stop-opacity="0.9"/>
</linearGradient>
</defs>
<path d="M4.5 9.8A3.3 3.3 0 0 1 7.8 6.5h4.8l2.4 2.6h9.2a3.3 3.3 0 0 1 3.3 3.3v10.2a3.3 3.3 0 0 1-3.3 3.3H7.8a3.3 3.3 0 0 1-3.3-3.3z" fill="url(#g)" fill-opacity="0.46" stroke="#9be2ff" stroke-opacity="0.35" stroke-width="0.9"/>
<rect x="4.2" y="12.2" width="23.6" height="13.8" rx="3.4" fill="url(#f)" stroke="#d6f4ff" stroke-opacity="0.65" stroke-width="1"/>
<path d="M8.5 16h15" stroke="#ffffff" stroke-opacity="0.38" stroke-width="1.3" stroke-linecap="round"/>
""",
    ),
    LibraryCategory(
        "albums", "Альбомы", Color(0xFFA874FF),
        """
<defs>
<linearGradient id="g" x1="4" y1="4" x2="28" y2="28" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#d4b3ff"/>
<stop offset="50%" stop-color="#9b5eff"/>
<stop offset="100%" stop-color="#5a26c7"/>
</linearGradient>
<radialGradient id="c" cx="40%" cy="35%" r="65%">
<stop offset="0%" stop-color="#efe0ff"/>
<stop offset="60%" stop-color="#8b4df2"/>
<stop offset="100%" stop-color="#481ca3"/>
</radialGradient>
</defs>
<circle cx="16" cy="16" r="11.4" fill="url(#g)" fill-opacity="0.42" stroke="#dcbfff" stroke-opacity="0.65" stroke-width="1.2"/>
<circle cx="16" cy="16" r="8.2" stroke="#ffffff" stroke-opacity="0.22" stroke-width="1" stroke-dasharray="6 4"/>
<circle cx="16" cy="16" r="5.6" fill="url(#c)" stroke="#f0e3ff" stroke-opacity="0.6" stroke-width="0.9"/>
<circle cx="16" cy="16" r="2.1" fill="#141418"/>
""",
    ),
    LibraryCategory(
        "artists", "Исполнители", Color(0xFFFF649F),
        """
<defs>
<linearGradient id="g" x1="10" y1="3" x2="22" y2="25" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#ffa6ca"/>
<stop offset="55%" stop-color="#f24989"/>
<stop offset="100%" stop-color="#a81b56"/>
</linearGradient>
</defs>
<rect x="11" y="4.2" width="10" height="14.5" rx="5" fill="url(#g)" stroke="#ffd0e3" stroke-opacity="0.7" stroke-width="1.1"/>
<path d="M13.5 9.2h5M13.5 12.2h5" stroke="#fff" stroke-opacity="0.32" stroke-width="1.1" stroke-linecap="round"/>
<path d="M7.5 14.8a8.5 8.5 0 0 0 17 0" stroke="url(#g)" stroke-width="2.4" stroke-linecap="round" stroke-opacity="0.88"/>
<path d="M16 23.3v3.7M11.6 27h8.8" stroke="url(#g)" stroke-width="2.4" stroke-linecap="round"/>
""",
    ),
    LibraryCategory(
        "genres", "Жанры", Color(0xFF42E098),
        """
<defs>
<linearGradient id="g" x1="4" y1="6" x2="28" y2="26" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#96ffd0"/>
<stop offset="52%" stop-color="#2fd188"/>
<stop offset="100%" stop-color="#0f8252"/>
</linearGradient>
</defs>
<path d="M6.2 17.5V16a9.8 9.8 0 0 1 19.6 0v1.5" stroke="url(#g)" stroke-opacity="0.62" stroke-width="2.8" stroke-linecap="round"/>
<rect x="4.5" y="15.8" width="6.2" height="10.2" rx="3" fill="url(#g)" stroke="#c9ffe6" stroke-opacity="0.65" stroke-width="1"/>
<rect x="21.3" y="15.8" width="6.2" height="10.2" rx="3" fill="url(#g)" stroke="#c9ffe6" stroke-opacity="0.65" stroke-width="1"/>
""",
    ),
    LibraryCategory(
        "years", "Годы", Color(0xFFF5B841),
        """
<defs>
<linearGradient id="g" x1="4" y1="6" x2="28" y2="27" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#ffe599"/>
<stop offset="55%" stop-color="#f2aa2c"/>
<stop offset="100%" stop-color="#b86b09"/>
</linearGradient>
</defs>
<rect x="5" y="7.5" width="22" height="19" rx="4.2" fill="url(#g)" fill-opacity="0.34" stroke="#ffdf94" stroke-opacity="0.5" stroke-width="1"/>
<path d="M5 11.7a4.2 4.2 0 0 1 4.2-4.2h13.6A4.2 4.2 0 0 1 27 11.7v2.3H5z" fill="url(#g)" stroke="#ffebb8" stroke-opacity="0.65" stroke-width="0.9"/>
<circle cx="11.2" cy="19.5" r="2.1" fill="url(#g)"/>
<circle cx="16" cy="19.5" r="2.1" fill="url(#g)" fill-opacity="0.6"/>
<circle cx="20.8" cy="19.5" r="2.1" fill="url(#g)"/>
<path d="M11 4.8v4.2M21 4.8v4.2" stroke="#ffe194" stroke-width="2.4" stroke-linecap="round"/>
""",
    ),
    LibraryCategory(
        "composers", "Композиторы", Color(0xFF8290FF),
        """
<defs>
<linearGradient id="g" x1="6" y1="24" x2="25" y2="5" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#c2c9ff"/>
<stop offset="50%" stop-color="#7684ff"/>
<stop offset="100%" stop-color="#404bc7"/>
</linearGradient>
</defs>
<path d="M6.2 25.5l6.2-1.6L25 11.3a2.6 2.6 0 0 0 0-3.7l-.6-.6a2.6 2.6 0 0 0-3.7 0L8.1 19.6z" fill="url(#g)" fill-opacity="0.82" stroke="#dce0ff" stroke-opacity="0.7" stroke-width="1"/>
<path d="M17.8 9.9l4.3 4.3" stroke="#fff" stroke-opacity="0.55" stroke-width="1.3"/>
<path d="M6.5 26.8h19" stroke="url(#g)" stroke-width="2.2" stroke-linecap="round" stroke-opacity="0.65"/>
""",
    ),
    LibraryCategory(
        "playlists", "Плейлисты", Color(0xFFFF6464),
        """
<defs>
<linearGradient id="g" x1="4" y1="7" x2="27" y2="25" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#ffa6a6"/>
<stop offset="52%" stop-color="#f24949"/>
<stop offset="100%" stop-color="#b31d2d"/>
</linearGradient>
</defs>
<rect x="4.6" y="7.5" width="16" height="3.6" rx="1.8" fill="url(#g)" stroke="#ffd1d1" stroke-opacity="0.55" stroke-width="0.8"/>
<rect x="4.6" y="14.2" width="14" height="3.6" rx="1.8" fill="url(#g)" fill-opacity="0.62"/>
<rect x="4.6" y="20.9" width="10" height="3.6" rx="1.8" fill="url(#g)" stroke="#ffd1d1" stroke-opacity="0.45" stroke-width="0.8"/>
<circle cx="22.8" cy="21" r="4.8" fill="url(#g)" stroke="#ffd6d6" stroke-opacity="0.7" stroke-width="1"/>
<path d="M22.8 18.6v4.8M20.4 21h4.8" stroke="#fff" stroke-width="1.8" stroke-linecap="round"/>
""",
    ),
    LibraryCategory(
        "queue", "Очередь", Color(0xFF42D9EB),
        """
<defs>
<linearGradient id="g" x1="4" y1="7" x2="28" y2="25" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#9ef3ff"/>
<stop offset="52%" stop-color="#2bc6db"/>
<stop offset="100%" stop-color="#107891"/>
</linearGradient>
</defs>
<rect x="4.6" y="8" width="22.8" height="3.4" rx="1.7" fill="url(#g)" fill-opacity="0.55"/>
<rect x="4.6" y="14.3" width="14.2" height="3.4" rx="1.7" fill="url(#g)" stroke="#ccf8ff" stroke-opacity="0.55" stroke-width="0.8"/>
<rect x="4.6" y="20.6" width="14.2" height="3.4" rx="1.7" fill="url(#g)" fill-opacity="0.46"/>
<path d="M21.4 14.5l6.2 4.3-6.2 4.3z" fill="url(#g)" stroke="#ccf8ff" stroke-opacity="0.7" stroke-width="0.9" stroke-linejoin="round"/>
""",
    ),
    LibraryCategory(
        "most_played", "Часто воспр.", Color(0xFFFFD147),
        """
<defs>
<linearGradient id="g" x1="9" y1="4" x2="23" y2="28" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#fff099"/>
<stop offset="52%" stop-color="#ffbe26"/>
<stop offset="100%" stop-color="#c97908"/>
</linearGradient>
</defs>
<path d="M17.8 3.6L6.8 17.5h8.2l-1.4 10.9 11.6-14h-8.2z" fill="url(#g)" stroke="#fff3b8" stroke-opacity="0.75" stroke-width="1" stroke-linejoin="round"/>
""",
    ),
    LibraryCategory(
        "liked", "Понравилось", Color(0xFF45E095),
        """
<defs>
<linearGradient id="g" x1="4" y1="5" x2="27" y2="26" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#9effd0"/>
<stop offset="52%" stop-color="#2ad183"/>
<stop offset="100%" stop-color="#0f7f4f"/>
</linearGradient>
</defs>
<path d="M12.6 13.2V7.2a2.9 2.9 0 0 1 2.9-2.9l3.7 8.8v12.8H8.3a2.8 2.8 0 0 1-2.7-2.3l-1.3-7.9A2.8 2.8 0 0 1 7.1 12.5z" fill="url(#g)" fill-opacity="0.82" stroke="#c7ffe4" stroke-opacity="0.65" stroke-width="1" stroke-linejoin="round"/>
<rect x="21.5" y="12.8" width="5.2" height="13" rx="2.1" fill="url(#g)" stroke="#c7ffe4" stroke-opacity="0.65" stroke-width="1"/>
""",
    ),
    LibraryCategory(
        "disliked", "Не понравилось", Color(0xFF9AB0CC),
        """
<defs>
<linearGradient id="g" x1="4" y1="5" x2="27" y2="26" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#d4e0f0"/>
<stop offset="52%" stop-color="#879db8"/>
<stop offset="100%" stop-color="#485a73"/>
</linearGradient>
</defs>
<path d="M12.6 18.8v6a2.9 2.9 0 0 0 2.9 2.9l3.7-8.8V6.1H8.3a2.8 2.8 0 0 0-2.7 2.3l-1.3 7.9a2.8 2.8 0 0 0 2.8 3.2z" fill="url(#g)" fill-opacity="0.78" stroke="#e2ebf7" stroke-opacity="0.58" stroke-width="1" stroke-linejoin="round"/>
<rect x="21.5" y="6.2" width="5.2" height="13" rx="2.1" fill="url(#g)" stroke="#e2ebf7" stroke-opacity="0.58" stroke-width="1"/>
""",
    ),
    LibraryCategory(
        "recent_played", "Недавно воспр.", Color(0xFF47DBCA),
        """
<defs>
<linearGradient id="g" x1="5" y1="5" x2="27" y2="27" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#a6fff3"/>
<stop offset="52%" stop-color="#2ac7b7"/>
<stop offset="100%" stop-color="#0f7872"/>
</linearGradient>
</defs>
<circle cx="16" cy="16" r="11" fill="url(#g)" fill-opacity="0.28" stroke="url(#g)" stroke-width="2.1"/>
<path d="M16 9.5v6.8l4.8 2.8" stroke="#d4fff9" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"/>
<circle cx="16" cy="16" r="1.8" fill="#e6fffc"/>
""",
    ),
    LibraryCategory(
        "recent_added", "Недавно добав.", Color(0xFF9DE04C),
        """
<defs>
<linearGradient id="g" x1="5" y1="5" x2="27" y2="27" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#d4ff99"/>
<stop offset="52%" stop-color="#86cf38"/>
<stop offset="100%" stop-color="#3c8a14"/>
</linearGradient>
</defs>
<rect x="5.5" y="5.5" width="21" height="21" rx="6" fill="url(#g)" fill-opacity="0.34" stroke="url(#g)" stroke-width="1.6"/>
<path d="M16 10.6v10.8M10.6 16h10.8" stroke="#e9ffc7" stroke-width="2.8" stroke-linecap="round"/>
""",
    ),
    LibraryCategory(
        "long", "Длинные", Color(0xFFBF82FF),
        """
<defs>
<linearGradient id="g" x1="5" y1="5" x2="27" y2="27" gradientUnits="userSpaceOnUse">
<stop offset="0%" stop-color="#e3c7ff"/>
<stop offset="52%" stop-color="#aa61f7"/>
<stop offset="100%" stop-color="#6122bd"/>
</linearGradient>
</defs>
<rect x="4.8" y="13.2" width="3.1" height="5.6" rx="1.55" fill="url(#g)" fill-opacity="0.72"/>
<rect x="10.2" y="8.2" width="3.1" height="15.6" rx="1.55" fill="url(#g)"/>
<rect x="15.6" y="11" width="3.1" height="10" rx="1.55" fill="url(#g)" fill-opacity="0.82"/>
<rect x="21" y="5.8" width="3.1" height="20.4" rx="1.55" fill="url(#g)"/>
<rect x="26.4" y="12.5" width="3.1" height="7" rx="1.55" fill="url(#g)" fill-opacity="0.72"/>
""",
    ),
)
