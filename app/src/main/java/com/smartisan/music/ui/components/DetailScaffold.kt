package com.smartisan.music.ui.components

import com.smartisan.music.ui.theme.LocalMusicColors

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R

/** 详情/播放页共用的线条图标（Canvas 绘制，深浅色由调用方给色）。 */
internal enum class DetailIcon {
    Back,
    Search,
    MoreVert,
    Share,
    Comment,
    Heart,
    Shuffle,
    Play,
    Pause,
    Edit,
    Add,
    Check,
    Timer,
    Lyrics,
    ListMusic,
    Repeat,
    RepeatOne,
    Previous,
    Next,
    ChevronDown,
    Translate,
    Locate,
    Filter,
    MultiSelect,
    Cloud,
    Download,
    Upload,
    Collect,
    Trash,
}

@Composable
internal fun DetailIconGlyph(
    icon: DetailIcon,
    color: Color,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
) {
    Canvas(modifier.size(20.dp)) {
        val grid = iconGrid()
        fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float = IconStrokeUnits) =
            gridLine(grid, x1, y1, x2, y2, color, width)
        fun polyline(vararg points: Pair<Float, Float>, width: Float = IconStrokeUnits) =
            gridPolyline(grid, points.toList(), color, width)
        when (icon) {
            DetailIcon.Back -> polyline(14.5f to 5f, 8f to 12f, 14.5f to 19f, width = 2f)
            DetailIcon.ChevronDown ->
                polyline(5.5f to 9.5f, 12f to 16f, 18.5f to 9.5f, width = 2f)
            DetailIcon.Search -> {
                gridCircle(grid, 10.5f, 10.5f, 6.2f, color)
                line(15.2f, 15.2f, 20f, 20f, width = 2f)
            }
            DetailIcon.MoreVert -> {
                listOf(5.5f, 12f, 18.5f).forEach { cy ->
                    gridCircle(grid, 12f, cy, 1.7f, color, filled = true)
                }
            }
            DetailIcon.Share -> {
                line(12f, 15f, 12f, 4.8f)
                polyline(8f to 8.6f, 12f to 4.6f, 16f to 8.6f)
                polyline(5f to 11.5f, 5f to 19f, 19f to 19f, 19f to 11.5f)
            }
            DetailIcon.Comment -> {
                val bubble = grid.path {
                    moveTo(7.5f, 5f)
                    lineTo(16.5f, 5f)
                    quadraticTo(20f, 5f, 20f, 8.5f)
                    lineTo(20f, 12.5f)
                    quadraticTo(20f, 16f, 16.5f, 16f)
                    lineTo(12.8f, 16f)
                    lineTo(8f, 20.3f)
                    lineTo(8.4f, 16f)
                    lineTo(7.5f, 16f)
                    quadraticTo(4f, 16f, 4f, 12.5f)
                    lineTo(4f, 8.5f)
                    quadraticTo(4f, 5f, 7.5f, 5f)
                    close()
                }
                gridPath(grid, bubble, color)
            }
            DetailIcon.Heart ->
                gridPath(grid, grid.heartPath(), color, filled = filled, widthUnits = 1f)
            DetailIcon.Shuffle -> {
                listOf(7f to 17f, 17f to 7f).forEach { (fromY, toY) ->
                    line(4f, fromY, 8.5f, fromY)
                    val curve = grid.path {
                        moveTo(8.5f, fromY)
                        cubicTo(12f, fromY, 12f, toY, 15.5f, toY)
                    }
                    gridPath(grid, curve, color)
                    line(15.5f, toY, 19f, toY)
                    polyline(16.8f to toY - 2.2f, 19.2f to toY, 16.8f to toY + 2.2f)
                }
            }
            DetailIcon.Play ->
                gridPath(
                    grid,
                    grid.playPath(left = 8f, top = 5.5f, right = 18.5f, bottom = 18.5f),
                    color,
                    filled = true,
                    widthUnits = 1.4f,
                )
            DetailIcon.Pause -> {
                gridRoundRect(grid, 7.2f, 5.5f, 3.2f, 13f, 1.6f, color, filled = true)
                gridRoundRect(grid, 13.6f, 5.5f, 3.2f, 13f, 1.6f, color, filled = true)
            }
            DetailIcon.Edit -> {
                val pencil = grid.path {
                    moveTo(15.8f, 4.6f)
                    lineTo(19.4f, 8.2f)
                    lineTo(10f, 17.6f)
                    lineTo(5.6f, 18.8f)
                    lineTo(6.8f, 14.4f)
                    close()
                }
                gridPath(grid, pencil, color)
                line(13.8f, 6.6f, 17.4f, 10.2f)
            }
            DetailIcon.Add -> {
                line(12f, 5.5f, 12f, 18.5f, width = 2f)
                line(5.5f, 12f, 18.5f, 12f, width = 2f)
            }
            DetailIcon.Check ->
                polyline(4.8f to 12.8f, 9.8f to 17.8f, 19.2f to 6.8f, width = 2.1f)
            DetailIcon.Timer -> {
                gridCircle(grid, 12f, 13.2f, 7.2f, color)
                polyline(12f to 9.2f, 12f to 13.2f, 15f to 14.8f)
                line(9.2f, 3.4f, 14.8f, 3.4f, width = 2f)
                line(12f, 3.4f, 12f, 6f)
            }
            DetailIcon.Lyrics -> {
                line(6f, 7f, 18f, 7f)
                line(7.5f, 12f, 16.5f, 12f)
                line(9f, 17f, 15f, 17f)
            }
            DetailIcon.ListMusic -> {
                listOf(6.5f, 12f, 17.5f).forEach { cy ->
                    gridCircle(grid, 5f, cy, 1.6f, color, filled = true)
                    line(9.5f, cy, 20f, cy)
                }
            }
            DetailIcon.Repeat, DetailIcon.RepeatOne -> {
                val top = grid.path {
                    moveTo(4.5f, 12f)
                    lineTo(4.5f, 9.8f)
                    quadraticTo(4.5f, 6f, 8.3f, 6f)
                    lineTo(18.2f, 6f)
                }
                gridPath(grid, top, color)
                polyline(15.8f to 3.8f, 18.5f to 6f, 15.8f to 8.2f)
                val bottom = grid.path {
                    moveTo(19.5f, 12f)
                    lineTo(19.5f, 14.2f)
                    quadraticTo(19.5f, 18f, 15.7f, 18f)
                    lineTo(5.8f, 18f)
                }
                gridPath(grid, bottom, color)
                polyline(8.2f to 15.8f, 5.5f to 18f, 8.2f to 20.2f)
                if (icon == DetailIcon.RepeatOne) {
                    polyline(10.6f to 10.9f, 12.2f to 9.6f, 12.2f to 14.6f, width = 1.7f)
                }
            }
            DetailIcon.Previous -> {
                gridRoundRect(grid, 4.8f, 6f, 2.8f, 12f, 1.4f, color, filled = true)
                val triangle = grid.path {
                    moveTo(19f, 6f)
                    lineTo(10.5f, 12f)
                    lineTo(19f, 18f)
                    close()
                }
                gridPath(grid, triangle, color, filled = true, widthUnits = 1.4f)
            }
            DetailIcon.Next -> {
                gridRoundRect(grid, 16.4f, 6f, 2.8f, 12f, 1.4f, color, filled = true)
                val triangle = grid.path {
                    moveTo(5f, 6f)
                    lineTo(13.5f, 12f)
                    lineTo(5f, 18f)
                    close()
                }
                gridPath(grid, triangle, color, filled = true, widthUnits = 1.4f)
            }
            DetailIcon.Locate -> {
                gridCircle(grid, 12f, 12f, 6.8f, color)
                gridCircle(grid, 12f, 12f, 1.8f, color, filled = true)
                line(12f, 2.8f, 12f, 5.2f)
                line(12f, 18.8f, 12f, 21.2f)
                line(2.8f, 12f, 5.2f, 12f)
                line(18.8f, 12f, 21.2f, 12f)
            }
            DetailIcon.Filter -> {
                val funnel = grid.path {
                    moveTo(4.5f, 5.5f)
                    lineTo(19.5f, 5.5f)
                    lineTo(14.2f, 12.8f)
                    lineTo(14.2f, 18.8f)
                    lineTo(9.8f, 16.6f)
                    lineTo(9.8f, 12.8f)
                    close()
                }
                gridPath(grid, funnel, color)
            }
            DetailIcon.MultiSelect -> {
                polyline(3.8f to 6.8f, 6f to 9f, 9.2f to 4.6f, width = 1.9f)
                listOf(13.5f, 19f).forEach { cy ->
                    gridCircle(grid, 6.2f, cy, 1.5f, color, filled = true)
                }
                listOf(6.8f, 13.5f, 19f).forEach { cy -> line(11.5f, cy, 20.5f, cy) }
            }
            DetailIcon.Cloud -> {
                gridPath(grid, grid.cloudPath(), color)
                line(12f, 16.5f, 12f, 11.8f)
                polyline(9.9f to 13.9f, 12f to 11.8f, 14.1f to 13.9f)
            }
            DetailIcon.Download -> {
                line(12f, 4.5f, 12f, 15f, width = 2f)
                polyline(7.5f to 11f, 12f to 15.5f, 16.5f to 11f, width = 2f)
                val tray = grid.path {
                    moveTo(5f, 15.5f)
                    cubicTo(5f, 18.5f, 8f, 20f, 12f, 20f)
                    cubicTo(16f, 20f, 19f, 18.5f, 19f, 15.5f)
                }
                gridPath(grid, tray, color)
            }
            DetailIcon.Upload -> {
                line(12f, 15f, 12f, 4.5f, width = 2f)
                polyline(7.5f to 8.5f, 12f to 4f, 16.5f to 8.5f, width = 2f)
                val tray = grid.path {
                    moveTo(5f, 15.5f)
                    cubicTo(5f, 18.5f, 8f, 20f, 12f, 20f)
                    cubicTo(16f, 20f, 19f, 18.5f, 19f, 15.5f)
                }
                gridPath(grid, tray, color)
            }
            DetailIcon.Collect -> {
                val folder = grid.path {
                    moveTo(4f, 19f)
                    lineTo(4f, 7f)
                    lineTo(10f, 7f)
                    lineTo(12.4f, 9.8f)
                    lineTo(20f, 9.8f)
                    lineTo(20f, 19f)
                    close()
                }
                gridPath(grid, folder, color)
                line(12f, 12.2f, 12f, 16.8f, width = 1.9f)
                line(9.7f, 14.5f, 14.3f, 14.5f, width = 1.9f)
            }
            DetailIcon.Trash -> {
                line(4.5f, 6.5f, 19.5f, 6.5f, width = 2f)
                polyline(9.5f to 6.5f, 10f to 4f, 14f to 4f, 14.5f to 6.5f)
                val bin = grid.path {
                    moveTo(6.5f, 6.5f)
                    lineTo(7.5f, 19.5f)
                    lineTo(16.5f, 19.5f)
                    lineTo(17.5f, 6.5f)
                }
                gridPath(grid, bin, color)
                line(10f, 10f, 10.4f, 16f)
                line(14f, 10f, 13.6f, 16f)
            }
            DetailIcon.Translate -> {
                line(4f, 7f, 10.5f, 7f)
                polyline(4.8f to 13f, 7.25f to 7f, 9.7f to 13f)
                polyline(13f to 19.5f, 16.8f to 10.5f, 20.6f to 19.5f)
                line(14.6f, 16.2f, 19f, 16.2f)
            }
        }
    }
}

@Composable
internal fun DetailIconButton(
    icon: DetailIcon,
    description: String,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    enabled: Boolean = true,
    badge: String? = null,
    dot: Boolean = false,
) {
    Box(
        modifier
            .size(44.dp)
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = smartisanClick(onClick),
            ),
        contentAlignment = Alignment.Center,
    ) {
        DetailIconGlyph(
            icon,
            if (enabled) color else color.copy(alpha = 0.35f),
            filled = filled,
        )
        if (dot) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 7.dp, end = 7.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(LocalMusicColors.current.playingRed),
            )
        }
        if (!badge.isNullOrBlank()) {
            BasicText(
                badge,
                Modifier
                    .align(Alignment.TopEnd)
                    .background(LocalMusicColors.current.playingRed, RoundedCornerShape(8.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
                style = TextStyle(
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                maxLines = 1,
            )
        }
    }
}

/** 沉浸头部上的半透明胶囊动作（图五/图八）。count 为真实计数文本，null 时不显示数字。 */
@Composable
internal fun DetailCapsuleAction(
    label: String,
    icon: DetailIcon,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    countText: String? = null,
    active: Boolean = false,
    enabled: Boolean = true,
    lightSurface: Boolean = false,
) {
    val red = LocalMusicColors.current.playingRed
    val foreground = if (lightSurface && !active) Color(0xFF222226) else Color.White
    val background by androidx.compose.animation.animateColorAsState(
        targetValue = when {
            active -> red.copy(alpha = 0.85f)
            lightSurface -> Color.Black.copy(alpha = 0.06f)
            else -> Color.White.copy(alpha = 0.16f)
        },
        animationSpec = androidx.compose.animation.core.tween(220),
        label = "capsule active",
    )
    val iconScale =
        remember { androidx.compose.animation.core.Animatable(1f) }
    androidx.compose.runtime.LaunchedEffect(active) {
        if (active) {
            iconScale.animateTo(1.25f, androidx.compose.animation.core.tween(120))
            iconScale.animateTo(1f, androidx.compose.animation.core.tween(160))
        }
    }
    Row(
        modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(background)
            .border(0.5.dp, foreground.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
            .semantics {
                contentDescription = label
                role = Role.Button
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = smartisanClick(onClick),
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        DetailIconGlyph(
            icon,
            foreground.copy(alpha = if (enabled) 1f else 0.4f),
            Modifier.size(15.dp).graphicsLayer {
                scaleX = iconScale.value
                scaleY = iconScale.value
            },
            filled = active && icon == DetailIcon.Heart,
        )
        Spacer(Modifier.width(6.dp))
        BasicText(
            listOf(label, countText.orEmpty()).filter { it.isNotBlank() }.joinToString(" "),
            style = TextStyle(
                color = foreground.copy(alpha = if (enabled) 1f else 0.4f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 内容区第一行：红色圆形播放 + 播放全部 + 首数/总时长，右侧放真实动作。 */
@Composable
internal fun SheetPlayAllRow(
    title: String,
    meta: String,
    enabled: Boolean,
    onPlayAll: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(
                    LocalMusicColors.current.playingRed.copy(alpha = if (enabled) 1f else 0.35f),
                )
                .semantics {
                    contentDescription = title
                    role = Role.Button
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = enabled,
                    onClick = smartisanClick(onPlayAll),
                ),
            contentAlignment = Alignment.Center,
        ) {
            DetailIconGlyph(DetailIcon.Play, Color.White, Modifier.size(14.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(
            Modifier
                .weight(1f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = enabled,
                    onClick = smartisanClick(onPlayAll),
                ),
        ) {
            BasicText(
                title,
                style = TextStyle(
                    color = LocalMusicColors.current.textEmphasis,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (meta.isNotBlank()) {
                BasicText(
                    meta,
                    style = TextStyle(
                        color = LocalMusicColors.current.textTertiary,
                        fontSize = 11.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing()
    }
}

/** 右上「更多」菜单：Popup 承载，点外部/返回自动关闭。 */
@Composable
internal fun DetailMoreMenu(
    items: List<Pair<String, () -> Unit>>,
    color: Color,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        DetailIconButton(
            icon = DetailIcon.MoreVert,
            description = "更多",
            color = color,
            onClick = { expanded = true },
        )
        if (expanded) {
            androidx.compose.ui.window.Popup(
                alignment = Alignment.TopEnd,
                offset = androidx.compose.ui.unit.IntOffset(-12, 130),
                onDismissRequest = { expanded = false },
                properties =
                    androidx.compose.ui.window.PopupProperties(
                        focusable = true,
                        dismissOnBackPress = true,
                        dismissOnClickOutside = true,
                    ),
            ) {
                Column(
                    Modifier
                        .width(180.dp)
                        .shadow(8.dp, RoundedCornerShape(12.dp))
                        .background(LocalMusicColors.current.surfaceCard, RoundedCornerShape(12.dp))
                        .padding(vertical = 6.dp),
                ) {
                    items.forEach { (label, action) ->
                        BasicText(
                            label,
                            Modifier
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = smartisanClick {
                                        expanded = false
                                        action()
                                    },
                                )
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            style = TextStyle(
                                color = LocalMusicColors.current.textPrimary,
                                fontSize = 15.sp,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** 评论数角标口径：超过 999 显示 999+（图六）。 */
internal fun formatBadgeCount(count: Long): String = when {
    count <= 0L -> ""
    count > 999L -> "999+"
    else -> count.toString()
}

/** 总时长文案：无时长数据返回空串，调用方只显示首数。 */
internal fun formatTotalDuration(totalMs: Long): String {
    if (totalMs <= 0L) return ""
    val totalMinutes = totalMs / 60_000L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return when {
        hours > 0L && minutes > 0L -> "${hours}小时${minutes}分"
        hours > 0L -> "${hours}小时"
        minutes > 0L -> "${minutes}分钟"
        else -> "不足1分钟"
    }
}
