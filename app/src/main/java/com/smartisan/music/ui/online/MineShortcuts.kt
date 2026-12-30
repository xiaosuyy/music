package com.smartisan.music.ui.online

import com.smartisan.music.ui.theme.LocalMusicColors

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.smartisan.music.R
import com.smartisan.music.ui.components.DetailIcon
import com.smartisan.music.ui.components.DetailIconButton
import com.smartisan.music.ui.components.gridCircle
import com.smartisan.music.ui.components.gridLine
import com.smartisan.music.ui.components.gridPath
import com.smartisan.music.ui.components.gridPolyline
import com.smartisan.music.ui.components.gridRoundRect
import com.smartisan.music.ui.components.iconGrid
import com.smartisan.music.ui.components.smartisanClick
import kotlin.math.roundToInt

/**
 * 云端「我的」快捷入口功能（只放真实实现）。id 持久化在 MineShortcutsStore。
 * shellOnly 的入口由 MusicAppShell 执行（本地页/设置/定时等），
 * 其余在在线模块内部打开。
 */
internal enum class MineShortcutAction(
    val id: String,
    val label: String,
    val glyph: ShortcutGlyph,
    val shellOnly: Boolean = false,
) {
    Recent("recent", "最近播放", ShortcutGlyph.Clock),
    Local("local", "本地", ShortcutGlyph.DownloadBox, shellOnly = true),
    Cloud("cloud", "网盘", ShortcutGlyph.Cloud),
    Downloads("downloads", "下载", ShortcutGlyph.DownloadArrow),
    Liked("liked", "我喜欢", ShortcutGlyph.Heart),
    Daily("daily", "每日推荐", ShortcutGlyph.Calendar),
    Fm("fm", "私人FM", ShortcutGlyph.Radio),
    CreatePlaylist("create_playlist", "新建歌单", ShortcutGlyph.AddList),
    MyPlaylists("my_playlists", "我的歌单", ShortcutGlyph.Playlist),
    CollectedPlaylists("collected_playlists", "收藏歌单", ShortcutGlyph.Star),
    LocalSearch("local_search", "本地搜索", ShortcutGlyph.Search, shellOnly = true),
    AudioSource("audio_source", "音源", ShortcutGlyph.Wave, shellOnly = true),
    SleepTimer("sleep_timer", "定时关闭", ShortcutGlyph.Timer, shellOnly = true),
    AudioFx("audio_fx", "音效", ShortcutGlyph.Sliders, shellOnly = true),
    LocalPlaylists("local_playlists", "本地歌单", ShortcutGlyph.Folder, shellOnly = true),
    Settings("settings", "设置", ShortcutGlyph.Gear, shellOnly = true),
    ;

    companion object {
        val defaultIds: List<String> =
            listOf(Recent.id, Local.id, Downloads.id, Liked.id)

        fun fromId(id: String): MineShortcutAction? =
            entries.firstOrNull { it.id == id }
    }
}

internal enum class ShortcutGlyph {
    Clock,
    DownloadBox,
    DownloadArrow,
    Cloud,
    Heart,
    Calendar,
    Radio,
    AddList,
    Playlist,
    Star,
    Search,
    Wave,
    Timer,
    Sliders,
    Folder,
    Gear,
    Grid,
}

/**
 * 参考图一红色图标（Canvas 绘制，红图形+白色镂空细节）。
 * 全部落在 24 网格、光学边界约 2.5..21.5 并排等大；线条类红色图标
 * 描边 2.3/24 与实心图形视觉重量对齐，白色细节描边 2.1/24。
 */
@Composable
internal fun ShortcutIcon(glyph: ShortcutGlyph, modifier: Modifier = Modifier) {
    val red = Color(0xFFF5314B)
    Canvas(modifier.size(40.dp)) {
        val grid = iconGrid()
        fun line(
            x1: Float,
            y1: Float,
            x2: Float,
            y2: Float,
            color: Color,
            width: Float = 2.3f,
        ) = gridLine(grid, x1, y1, x2, y2, color, width)
        fun polyline(
            vararg points: Pair<Float, Float>,
            color: Color,
            width: Float = 2.3f,
        ) = gridPolyline(grid, points.toList(), color, width)
        fun clockHands(centerY: Float) {
            polyline(
                12f to centerY - 4.6f,
                12f to centerY,
                15.2f to centerY + 2.4f,
                color = Color.White,
                width = 2.1f,
            )
            gridCircle(grid, 12f, centerY, 1.15f, Color.White, filled = true)
        }
        when (glyph) {
            ShortcutGlyph.Clock -> {
                gridCircle(grid, 12f, 12f, 9.5f, red, filled = true)
                clockHands(12f)
            }
            ShortcutGlyph.Timer -> {
                line(8.8f, 3.2f, 15.2f, 3.2f, red, width = 2.4f)
                line(12f, 3.2f, 12f, 5.4f, red, width = 2.4f)
                gridCircle(grid, 12f, 13.4f, 8.1f, red, filled = true)
                clockHands(13.4f)
            }
            ShortcutGlyph.DownloadBox -> {
                gridRoundRect(grid, 3.6f, 4.8f, 16.8f, 14.4f, 3.6f, red, filled = true)
                line(12f, 8.2f, 12f, 14.4f, Color.White, width = 2.2f)
                polyline(
                    9.2f to 11.8f,
                    12f to 14.6f,
                    14.8f to 11.8f,
                    color = Color.White,
                    width = 2.2f,
                )
            }
            ShortcutGlyph.DownloadArrow -> {
                gridCircle(grid, 12f, 12f, 9.5f, red, filled = true)
                line(12f, 6.8f, 12f, 14.6f, Color.White, width = 2.2f)
                polyline(
                    8.8f to 11.6f,
                    12f to 14.8f,
                    15.2f to 11.6f,
                    color = Color.White,
                    width = 2.2f,
                )
                line(8.2f, 17.6f, 15.8f, 17.6f, Color.White, width = 2.1f)
            }
            ShortcutGlyph.Cloud -> {
                gridPath(grid, grid.cloudPath(), red, filled = true, widthUnits = 0.8f)
                line(12f, 16.8f, 12f, 11.2f, Color.White, width = 2.2f)
                polyline(
                    9.6f to 13.6f,
                    12f to 11.2f,
                    14.4f to 13.6f,
                    color = Color.White,
                    width = 2.2f,
                )
            }
            ShortcutGlyph.Heart ->
                gridPath(grid, grid.heartPath(), red, filled = true, widthUnits = 0.8f)
            ShortcutGlyph.Calendar -> {
                gridRoundRect(grid, 3.6f, 5f, 16.8f, 15f, 3.4f, red, filled = true)
                line(3.6f, 9.6f, 20.4f, 9.6f, Color.White, width = 1.9f)
                gridCircle(grid, 12f, 14.8f, 2f, Color.White, filled = true)
            }
            ShortcutGlyph.Radio -> {
                line(6.2f, 9.2f, 17.6f, 3.8f, red, width = 2f)
                gridCircle(grid, 17.6f, 3.8f, 1.4f, red, filled = true)
                gridRoundRect(grid, 3f, 9f, 18f, 10.6f, 3f, red, filled = true)
                gridCircle(grid, 8f, 14.3f, 2.6f, Color.White, filled = true)
                line(13f, 12.6f, 18.4f, 12.6f, Color.White, width = 1.9f)
                line(13f, 16f, 18.4f, 16f, Color.White, width = 1.9f)
            }
            ShortcutGlyph.AddList, ShortcutGlyph.Playlist -> {
                listOf(6.5f, 12f, 17.5f).forEachIndexed { index, cy ->
                    gridCircle(grid, 4.8f, cy, 1.55f, red, filled = true)
                    val endX = if (glyph == ShortcutGlyph.AddList && index == 2) 14.5f else 20.5f
                    line(8.6f, cy, endX, cy, red)
                }
                if (glyph == ShortcutGlyph.AddList) {
                    line(18.2f, 14.9f, 18.2f, 20.1f, red)
                    line(15.6f, 17.5f, 20.8f, 17.5f, red)
                }
            }
            ShortcutGlyph.Star ->
                gridPath(
                    grid,
                    grid.starPath(centerX = 12f, centerY = 12.4f, outer = 9.4f, inner = 3.9f),
                    red,
                    filled = true,
                    widthUnits = 1.2f,
                )
            ShortcutGlyph.Search -> {
                gridCircle(grid, 10.6f, 10.6f, 6.9f, red, widthUnits = 2.2f)
                line(15.8f, 15.8f, 20.6f, 20.6f, red, width = 2.9f)
            }
            ShortcutGlyph.Wave -> {
                listOf(
                    4.5f to 3f,
                    8.25f to 5.5f,
                    12f to 7.5f,
                    15.75f to 5f,
                    19.5f to 2.8f,
                ).forEach { (x, half) ->
                    line(x, 12f - half, x, 12f + half, red, width = 2.6f)
                }
            }
            ShortcutGlyph.Sliders -> {
                listOf(7f to 15f, 12f to 9f, 17f to 13.5f).forEach { (cy, knobX) ->
                    line(4f, cy, 20f, cy, red, width = 2.1f)
                    gridCircle(grid, knobX, cy, 2.7f, red, filled = true)
                    gridCircle(grid, knobX, cy, 1.05f, Color.White, filled = true)
                }
            }
            ShortcutGlyph.Folder -> {
                val folder = grid.path {
                    moveTo(4f, 19f)
                    lineTo(4f, 7f)
                    lineTo(10f, 7f)
                    lineTo(12.4f, 9.8f)
                    lineTo(20f, 9.8f)
                    lineTo(20f, 19f)
                    close()
                }
                gridPath(grid, folder, red, filled = true, widthUnits = 1.6f)
            }
            ShortcutGlyph.Gear -> {
                gridPath(
                    grid,
                    grid.gearPath(teeth = 8, outer = 9.4f, valley = 7.1f),
                    red,
                    filled = true,
                    widthUnits = 1.1f,
                )
                gridCircle(grid, 12f, 12f, 2.7f, Color.White, filled = true)
            }
            ShortcutGlyph.Grid -> {
                for (row in 0 until 3) {
                    for (col in 0 until 3) {
                        gridCircle(
                            grid,
                            6f + col * 6f,
                            6f + row * 6f,
                            2.1f,
                            red,
                            filled = true,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 快捷入口编辑页（参考图一）：个人页展示 N/4、长按拖动排序、点 × 移除，
 * 下方功能应用网格点选加入（满 4 个提示先移除）。每次变更立即持久化。
 */
@Composable
internal fun MineShortcutsEditorPage(
    selectedIds: List<String>,
    onChange: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val selected = selectedIds.mapNotNull(MineShortcutAction::fromId)
    val available = MineShortcutAction.entries.filter { it.id !in selectedIds }
    Column(
        Modifier
            .fillMaxSize()
            .background(LocalMusicColors.current.pageBackground),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DetailIconButton(
                DetailIcon.Back,
                "返回",
                LocalMusicColors.current.textPrimary,
                onBack,
            )
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                OnlineText(
                    text = "音乐应用",
                    size = 17,
                    weight = FontWeight.Medium,
                    color = LocalMusicColors.current.textEmphasis,
                )
            }
            Spacer(Modifier.width(44.dp))
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OnlineText(
                    text = "个人页展示",
                    size = 17,
                    weight = FontWeight.Medium,
                    color = LocalMusicColors.current.textEmphasis,
                )
                Spacer(Modifier.width(6.dp))
                OnlineText(
                    text = "（长按拖动调整）",
                    size = 13,
                    color = LocalMusicColors.current.textTertiary,
                )
                Spacer(Modifier.weight(1f))
                OnlineText(
                    text = "${selected.size}/4",
                    size = 13,
                    color = LocalMusicColors.current.textTertiary,
                )
            }
            Spacer(Modifier.height(18.dp))
            SelectedShortcutRow(
                selected = selected,
                onReorder = { ids -> onChange(ids) },
                onRemove = { action ->
                    onChange(selectedIds - action.id)
                },
            )
            if (selected.isEmpty()) {
                OnlineText(
                    text = "还没有展示的入口，从下方功能应用里添加",
                    size = 13,
                    color = LocalMusicColors.current.textTertiary,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
            Spacer(Modifier.height(34.dp))
            OnlineText(
                text = "功能应用",
                size = 17,
                weight = FontWeight.Medium,
                color = LocalMusicColors.current.textEmphasis,
            )
            Spacer(Modifier.height(18.dp))
            available.chunked(4).forEach { rowItems ->
                Row(Modifier.fillMaxWidth()) {
                    rowItems.forEach { action ->
                        ShortcutCell(
                            action = action,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (selected.size >= 4) {
                                    showOnlineToast(context, "已满 4 个，先移除一个再添加")
                                } else {
                                    onChange(selectedIds + action.id)
                                }
                            },
                        )
                    }
                    repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(22.dp))
            }
            Spacer(Modifier.height(96.dp))
        }
    }
}

@Composable
private fun SelectedShortcutRow(
    selected: List<MineShortcutAction>,
    onReorder: (List<String>) -> Unit,
    onRemove: (MineShortcutAction) -> Unit,
) {
    var rowWidthPx by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    Row(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { rowWidthPx = it.width.toFloat() },
    ) {
        selected.forEachIndexed { index, action ->
            var dragOffsetX by remember(action.id) { mutableFloatStateOf(0f) }
            var dragging by remember(action.id) { mutableStateOf(false) }
            val cellWidthPx = if (rowWidthPx > 0f) rowWidthPx / 4f else 1f
            Box(
                Modifier
                    .weight(1f)
                    .zIndex(if (dragging) 2f else 0f)
                    .offset { IntOffset(dragOffsetX.roundToInt(), 0) }
                    .graphicsLayer {
                        val scale = if (dragging) 1.12f else 1f
                        scaleX = scale
                        scaleY = scale
                        alpha = if (dragging) 0.92f else 1f
                    }
                    .pointerInput(action.id, selected.map { it.id }) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { dragging = true },
                            onDragEnd = {
                                val shift = (dragOffsetX / cellWidthPx).roundToInt()
                                dragOffsetX = 0f
                                dragging = false
                                if (shift != 0) {
                                    val target = (index + shift)
                                        .coerceIn(0, selected.lastIndex)
                                    if (target != index) {
                                        val ids = selected.map { it.id }.toMutableList()
                                        ids.add(target, ids.removeAt(index))
                                        onReorder(ids)
                                    }
                                }
                            },
                            onDragCancel = {
                                dragOffsetX = 0f
                                dragging = false
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragOffsetX = (dragOffsetX + dragAmount.x)
                                    .coerceIn(
                                        -index * cellWidthPx,
                                        (selected.lastIndex - index) * cellWidthPx,
                                    )
                            },
                        )
                    },
            ) {
                ShortcutCell(action = action, modifier = Modifier.fillMaxWidth()) {}
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 10.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(LocalMusicColors.current.textTertiary.copy(alpha = 0.85f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = smartisanClick { onRemove(action) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(11.dp)) {
                        val grid = iconGrid()
                        gridLine(grid, 6f, 6f, 18f, 18f, Color.White, 2.4f)
                        gridLine(grid, 18f, 6f, 6f, 18f, Color.White, 2.4f)
                    }
                }
            }
        }
        repeat(4 - selected.size) { Spacer(Modifier.weight(1f)) }
    }
    @Suppress("UNUSED_EXPRESSION")
    density
}

@Composable
internal fun ShortcutCell(
    action: MineShortcutAction,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ShortcutIcon(action.glyph)
        Spacer(Modifier.height(7.dp))
        OnlineText(
            text = action.label,
            size = 13,
            color = LocalMusicColors.current.textPrimary,
        )
    }
}
