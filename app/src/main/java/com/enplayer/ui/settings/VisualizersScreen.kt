package com.enplayer.ui.settings

import android.content.Context
import android.content.SharedPreferences
import android.graphics.BlurMaskFilter
import android.graphics.Paint as NativePaint
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.enplayer.R
import com.enplayer.data.LibraryViewModel
import com.enplayer.ui.icons.catRowGlass
import com.enplayer.ui.icons.libTileGlass
import com.enplayer.ui.icons.matteGlass
import com.enplayer.ui.library.enSurface
import com.enplayer.ui.player.VIS_MIGRATE
import com.enplayer.ui.theme.EnFont
import com.enplayer.ui.theme.EnStyle
import com.enplayer.ui.theme.LocalEnPalette

/* Экран «Визуальные эффекты» из ENplayer.html (settingsSubView === 'visualizers'). */

private const val KEY_VIS_MODE = "enplayer_vis_mode_v2"
private const val KEY_VIS_AUTOHIDE = "enplayer_vis_autohide_v1"

private val VisTextWhite = Color(0xFFD6D8DF)
private val VisGray400 = Color(0xFF8F939E)
private val VisGray500 = Color(0xFF6B7280)
private val VisMutedIcon = Color(0xFF9CA3AF)
private val VisAccent = Color(0xFFE07B39)
private val VisAccentLight = Color(0xFFFFB37A)
private val VisCyberAccent = Color(0xFFB85CFF)

private val VIS_LABELS = mapOf(
    "off" to "Выкл",
    "shadow" to "Shadow",
    "neon_tunnel" to "Neon Tunnel",
    "ocean" to "Ocean Glow",
    "western" to "Flare",
    "rainbow" to "Rainbow",
    "aurora" to "Aurora",
)

private data class VisPreset(
    val id: String,
    val title: String,
    val sub: String,
)

private val VisItems = listOf(
    VisPreset("shadow", "Shadow", "Ч/б дым · лента с ушами"),
    VisPreset("neon_tunnel", "Neon Tunnel", "Неон-коридор · 3D-звезда"),
    VisPreset("ocean", "Ocean Glow", "Волны · круги на воде · искры"),
    VisPreset("western", "Flare", "Радуга · фары · метеоры"),
    VisPreset("rainbow", "Rainbow", "Радужное кольцо · крылья"),
    VisPreset("aurora", "Aurora", "Северное сияние · крылья"),
)

internal fun readActiveVisLabel(prefs: SharedPreferences): String? {
    val saved = prefs.getString(KEY_VIS_MODE, null) ?: return null
    if (saved == "off") return null
    return VIS_LABELS[VIS_MIGRATE[saved] ?: saved]
}

private class VisualizersState(private val prefs: SharedPreferences) {
    var mode by mutableStateOf(
        prefs.getString(KEY_VIS_MODE, null)?.let { VIS_MIGRATE[it] ?: it }?.takeIf { VIS_LABELS.containsKey(it) } ?: "off",
    )
        private set

    var autoHideEnabled by mutableStateOf(
        prefs.getString(KEY_VIS_AUTOHIDE, null) != "0",
    )
        private set

    fun selectMode(next: String) {
        val valid = if (VIS_LABELS.containsKey(next)) next else "off"
        mode = valid
        prefs.edit().putString(KEY_VIS_MODE, valid).apply()
    }

    fun toggleAutoHide() {
        autoHideEnabled = !autoHideEnabled
        prefs.edit().putString(KEY_VIS_AUTOHIDE, if (autoHideEnabled) "1" else "0").apply()
    }
}

private fun visTextStyle(
    size: Float,
    line: Float,
    weight: FontWeight,
    color: Color,
    spacing: Float = 0f,
) = TextStyle(
    fontFamily = EnFont,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
    color = color,
    letterSpacing = spacing.sp,
)

@Composable
fun VisualizersScreen(
    onModeChanged: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val state = remember {
        VisualizersState(context.getSharedPreferences("enplayer", Context.MODE_PRIVATE))
    }
    val library: LibraryViewModel = viewModel()

    fun pick(next: String) {
        state.selectMode(next)
        onModeChanged(state.mode)
        library.toast(
            if (next == "off") "Визуализатор выключен"
            else "Эффект: ${VIS_LABELS[next] ?: next}",
        )
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Заголовок без кнопки «Назад» (убрана намеренно).
        BasicText(
            "Визуальные эффекты",
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = visTextStyle(20f, 28f, FontWeight.Bold, VisTextWhite, spacing = -0.5f),
        )

        OffOptionRow(
            selected = state.mode == "off",
            onClick = { pick("off") },
        )

        AutoHideOptionRow(
            enabled = state.autoHideEnabled,
            onClick = {
                state.toggleAutoHide()
                library.toast(
                    if (state.autoHideEnabled) "Авто-скрытие панели включено"
                    else "Панель всегда видима",
                )
            },
        )

        // Сетка 3×2: Shadow, Neon Tunnel, Ocean Glow, Flare, Rainbow, Aurora
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VisCard(
                    item = VisItems[0],
                    selected = state.mode == VisItems[0].id,
                    onClick = { pick(VisItems[0].id) },
                    modifier = Modifier.weight(1f),
                )
                VisCard(
                    item = VisItems[1],
                    selected = state.mode == VisItems[1].id,
                    onClick = { pick(VisItems[1].id) },
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VisCard(
                    item = VisItems[2],
                    selected = state.mode == VisItems[2].id,
                    onClick = { pick(VisItems[2].id) },
                    modifier = Modifier.weight(1f),
                )
                VisCard(
                    item = VisItems[3],
                    selected = state.mode == VisItems[3].id,
                    onClick = { pick(VisItems[3].id) },
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VisCard(
                    item = VisItems[4],
                    selected = state.mode == VisItems[4].id,
                    onClick = { pick(VisItems[4].id) },
                    modifier = Modifier.weight(1f),
                )
                VisCard(
                    item = VisItems[5],
                    selected = state.mode == VisItems[5].id,
                    onClick = { pick(VisItems[5].id) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun OffOptionRow(
    selected: Boolean,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.992f else 1f, tween(120), label = "visOffScale")
    val palette = LocalEnPalette.current
    val cyber = palette.style == EnStyle.Cyber
    val accent = if (cyber) VisCyberAccent else VisAccent
    val shape = RoundedCornerShape(18.dp)

    val surface = if (cyber) {
        Modifier
            .enSurface(palette, 18.dp)
            .then(if (selected) Modifier.border(1.dp, accent.copy(alpha = 0.65f), shape) else Modifier)
    } else {
        Modifier
            .catRowGlass(pressed)
            .then(if (selected) Modifier.border(1.dp, VisAccent.copy(alpha = 0.55f), shape) else Modifier)
    }

    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(surface)
            .semantics { this.selected = selected }
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .then(
                    if (cyber) Modifier.enSurface(palette, 11.dp, tile = true)
                    else Modifier.libTileGlass(small = true),
                ),
            contentAlignment = Alignment.Center,
        ) {
            OffIcon(color = if (selected) VisAccentLight else VisMutedIcon)
        }
        Column(Modifier.weight(1f)) {
            BasicText(
                "Выключено",
                style = visTextStyle(14f, 20f, FontWeight.Medium, VisTextWhite),
            )
            BasicText(
                "Обычная обложка трека",
                style = visTextStyle(11f, 15.5f, FontWeight.Normal, VisGray400),
            )
        }
        if (selected) {
            BasicText(
                "Активно",
                style = visTextStyle(11f, 15.5f, FontWeight.Medium, accent),
            )
        }
    }
}

@Composable
private fun AutoHideOptionRow(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.992f else 1f, tween(120), label = "visAhScale")
    val palette = LocalEnPalette.current
    val cyber = palette.style == EnStyle.Cyber
    val shape = RoundedCornerShape(18.dp)

    val surface = if (cyber) {
        Modifier
            .enSurface(palette, 18.dp)
            .then(if (enabled) Modifier.border(1.dp, VisAccent.copy(alpha = 0.42f), shape) else Modifier)
    } else {
        Modifier
            .catRowGlass(pressed)
            .then(if (enabled) Modifier.border(1.dp, VisAccent.copy(alpha = 0.42f), shape) else Modifier)
    }

    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(surface)
            .clickable(interactionSource = source, indication = null, role = Role.Switch, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .then(
                    if (cyber) Modifier.enSurface(palette, 11.dp, tile = true)
                    else Modifier.libTileGlass(small = true),
                ),
            contentAlignment = Alignment.Center,
        ) {
            EyeIcon(hidden = enabled, color = if (enabled) VisAccentLight else VisMutedIcon)
        }
        Column(Modifier.weight(1f)) {
            BasicText(
                "Скрывать панель управления",
                style = visTextStyle(14f, 20f, FontWeight.Medium, VisTextWhite),
            )
            BasicText(
                if (enabled) "Через 3–5 сек остаётся только визуал"
                else "Панель всегда остаётся видимой",
                style = visTextStyle(11f, 15.5f, FontWeight.Normal, VisGray400),
            )
        }
        val pill = CircleShape
        BasicText(
            if (enabled) "Скрывать" else "Не скрывать",
            Modifier
                .clip(pill)
                .background(
                    if (enabled) VisAccent.copy(alpha = 0.22f)
                    else Color.White.copy(alpha = 0.07f),
                )
                .border(
                    1.dp,
                    if (enabled) VisAccent.copy(alpha = 0.48f)
                    else Color.White.copy(alpha = 0.12f),
                    pill,
                )
                .padding(horizontal = 10.dp, vertical = 4.dp),
            style = visTextStyle(
                11f,
                14.5f,
                FontWeight.SemiBold,
                if (enabled) VisAccentLight else VisMutedIcon,
            ),
        )
    }
}

@Composable
private fun VisCard(
    item: VisPreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, tween(140), label = "visCardScale")
    val palette = LocalEnPalette.current
    val cyber = palette.style == EnStyle.Cyber
    val shape = RoundedCornerShape(18.dp)

    val cardModifier = if (cyber) {
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .enSurface(palette, 18.dp)
            .then(
                if (selected) Modifier.border(1.dp, VisAccent.copy(alpha = 0.72f), shape)
                else Modifier,
            )
    } else {
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(
                if (selected) {
                    Modifier.drawBehind {
                        drawIntoCanvas { canvas ->
                            val native = canvas.nativeCanvas
                            val r = 18.dp.toPx()
                            val outline = android.graphics.Path().apply {
                                addRoundRect(0f, 0f, size.width, size.height, r, r, android.graphics.Path.Direction.CW)
                            }
                            val paint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.BLACK
                                setShadowLayer(24.dp.toPx() * 0.866f, 0f, 10.dp.toPx(), VisAccent.copy(alpha = 0.18f).toArgb())
                            }
                            native.save()
                            native.clipOutPath(outline)
                            native.drawPath(outline, paint)
                            native.restore()
                        }
                    }
                } else {
                    Modifier
                },
            )
            .matteGlass(
                radius = 18.dp,
                topAlpha = 0.06f,
                middle = 0.42f,
                endAlpha = 0.82f,
                baseAlpha = 0.84f,
                shadowY = 8f,
                shadowBlur = 18f,
                shadowAlpha = 0.34f,
                insetBottomAlpha = 0f,
                borderTop = if (selected) Color(255, 180, 120).copy(alpha = 0.82f) else Color.White.copy(alpha = 0.16f),
                border = if (selected) VisAccent.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.09f),
            )
            .then(
                if (selected) Modifier.border(1.dp, VisAccent.copy(alpha = 0.32f), shape)
                else Modifier,
            )
    }

    Column(
        cardModifier
            .semantics { this.selected = selected }
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .padding(start = 10.dp, top = 10.dp, end = 10.dp, bottom = 11.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VisThumbnail(item.id)
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    item.title,
                    Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = visTextStyle(13f, 17f, FontWeight.SemiBold, VisTextWhite),
                )
                if (selected) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .drawBehind {
                                drawIntoCanvas { canvas ->
                                    val paint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
                                        color = VisAccent.toArgb()
                                        maskFilter = BlurMaskFilter(8.dp.toPx() * 0.5f, BlurMaskFilter.Blur.NORMAL)
                                    }
                                    canvas.nativeCanvas.drawCircle(size.width / 2f, size.height / 2f, size.width / 2f, paint)
                                }
                            }
                            .background(VisAccent, CircleShape),
                    )
                }
            }
            BasicText(
                item.sub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = visTextStyle(10.5f, 14f, FontWeight.Normal, VisGray400),
            )
        }
    }
}

/* ---------- Иконки строк ---------- */

@Composable
private fun OffIcon(color: Color) {
    Canvas(Modifier.size(20.dp)) {
        val s = size.minDimension / 24f
        scale(s, s, pivot = Offset.Zero) {
            drawRoundRect(
                color = color,
                topLeft = Offset(3f, 3f),
                size = Size(18f, 18f),
                cornerRadius = CornerRadius(4f, 4f),
                style = Stroke(width = 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawLine(
                color = color,
                start = Offset(3f, 3f),
                end = Offset(21f, 21f),
                strokeWidth = 1.9f,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun EyeIcon(hidden: Boolean, color: Color) {
    val paths = remember(hidden) {
        if (hidden) {
            listOf(
                PathParser().parsePathString("M9.88 9.88a3 3 0 1 0 4.24 4.24").toPath(),
                PathParser().parsePathString("M10.73 5.08A10.43 10.43 0 0 1 12 5c7 0 10 7 10 7a13.16 13.16 0 0 1-1.67 2.68").toPath(),
                PathParser().parsePathString("M6.61 6.61A13.526 13.526 0 0 0 2 12s3 7 10 7a9.74 9.74 0 0 0 5.39-1.61").toPath(),
            )
        } else {
            listOf(
                PathParser().parsePathString("M2 12s3-7 10-7 10 7 10 7-3 7-10 7-10-7-10-7Z").toPath(),
            )
        }
    }
    Canvas(Modifier.size(20.dp)) {
        val s = size.minDimension / 24f
        scale(s, s, pivot = Offset.Zero) {
            val st = Stroke(width = 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            paths.forEach { drawPath(it, color, style = st) }
            if (hidden) {
                drawLine(color, Offset(2f, 2f), Offset(22f, 22f), strokeWidth = 1.9f, cap = StrokeCap.Round)
            } else {
                drawCircle(color, radius = 3f, center = Offset(12f, 12f), style = st)
            }
        }
    }
}

/* ---------- Превью карточек (кадры визуалов из ENplayer.html) ---------- */

private val VisThumbRes = mapOf(
    "shadow" to R.drawable.vis_thumb_shadow,
    "neon_tunnel" to R.drawable.vis_thumb_neon_tunnel,
    "ocean" to R.drawable.vis_thumb_ocean,
    "western" to R.drawable.vis_thumb_western,
    "rainbow" to R.drawable.vis_thumb_rainbow,
    "aurora" to R.drawable.vis_thumb_aurora,
)

@Composable
private fun VisThumbnail(id: String) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 10f)
            .clip(shape)
            .background(Color.Black)
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape),
    ) {
        val res = VisThumbRes[id]
        if (res != null) {
            Image(
                painter = painterResource(res),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private fun DrawScope.drawRadialThumb(
    cx: Float,
    cy: Float,
    radius: Float,
    inner: Color,
    outer: Color,
    stop: Float,
) {
    drawRect(
        brush = Brush.radialGradient(
            0f to inner,
            stop to outer,
            center = Offset(cx, cy),
            radius = radius,
        ),
    )
}

private inline fun DrawScope.inViewBox(
    vw: Float,
    vh: Float,
    block: DrawScope.() -> Unit,
) {
    val s = minOf(size.width / vw, size.height / vh)
    val dx = (size.width - vw * s) / 2f
    val dy = (size.height - vh * s) / 2f
    translate(left = dx, top = dy) {
        scale(scaleX = s, scaleY = s, pivot = Offset.Zero) {
            block()
        }
    }
}
