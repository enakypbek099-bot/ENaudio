package com.enplayer.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

object EnColors {
    val Accent = Color(0xFFE07B39)
    val AccentGlow = Color(0x40E07B39)
    val ShellBg = Color(0xFF000000)
    val PageBg = Color(0xFF141416)
    val CardBg = Color(0xFF141416)
    val BtnBg = Color(0xFF232326)
    val BtnHover = Color(0xFF2E2E32)

    val NavBg = Color(0xF50C0C0E)
    val NavInactive = Color(0xFF71717A)
    val NavHover = Color(0xFFD4D4D8)
    val Border08 = Color(0x14FFFFFF).copy(alpha = 0.08f)

    val White = Color(0xFFFFFFFF)
    val HomeBar = Color(0xCCFFFFFF)
}

// Inter font files are not added yet; system sans-serif is used until they are.
val EnFont: FontFamily = FontFamily.SansSerif
