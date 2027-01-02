package com.smartisan.music.ui.online

import com.smartisan.music.ui.theme.LocalMusicColors

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.data.online.NeteaseSong
import com.smartisan.music.data.online.toOnlineMediaItems
import com.smartisan.music.ui.components.DetailIcon
import com.smartisan.music.ui.components.DetailIconGlyph
import com.smartisan.music.ui.components.smartisanClick
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 歌单内筛选/排序模式（真实生效，播放队列按筛选后顺序）。 */
internal enum class SongSortMode(val label: String) {
    Default("默认顺序"),
    Title("按歌名"),
    Artist("按歌手"),
    Quality("按音质"),
    VipOnly("只看 VIP"),
    LikedOnly("只看我喜欢"),
}

/** 按模式真实过滤/排序；likedIds 用于只看我喜欢。 */
internal fun applySongSort(
    songs: List<NeteaseSong>,
    mode: SongSortMode,
    likedIds: Set<Long>,
    keyword: String = "",
): List<NeteaseSong> {
    val trimmed = keyword.trim()
    val searched = if (trimmed.isEmpty()) {
        songs
    } else {
        songs.filter { song ->
            song.name.contains(trimmed, ignoreCase = true) ||
                song.artistText.contains(trimmed, ignoreCase = true) ||
                song.albumName.contains(trimmed, ignoreCase = true) ||
                song.alias.contains(trimmed, ignoreCase = true)
        }
    }
    return when (mode) {
        SongSortMode.Default -> searched
        SongSortMode.Title -> searched.sortedBy { it.name.lowercase() }
        SongSortMode.Artist -> searched.sortedBy { it.artistText.lowercase() }
        SongSortMode.Quality -> searched.sortedByDescending { qualityRank(it.qualityBadge) }
        SongSortMode.VipOnly -> searched.filter { it.fee == 1 }
        SongSortMode.LikedOnly -> searched.filter { it.id in likedIds }
    }
}

internal fun qualityRank(badge: String?): Int = when (badge) {
    "超清母带" -> 4
    "Hi-Res" -> 3
    "无损" -> 2
    "SQ" -> 1
    else -> 0
}

/**
 * 悬浮定位钮（参考图：右下、播放胶囊上方、半透明深灰圆底+白色靶心）。
 * 当前播放曲不在本列表时不显示；当前行已在可视区时淡出。
 * [targetListIndex] 为当前行在 LazyColumn 中的 index（含头部 item 偏移），
 * null 表示不在本列表。
 */
@Composable
internal fun LocateCurrentFab(
    listState: LazyListState,
    targetListIndex: Int?,
    onLocate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val targetVisible by remember(listState, targetListIndex) {
        derivedStateOf {
            val target = targetListIndex ?: return@derivedStateOf false
            // 必须完整可见才淡出：半截露在顶部/底部（被折叠顶栏或胶囊盖住）
            // 仍显示定位钮，点了能把整行带进可视区。
            val info = listState.layoutInfo
            info.visibleItemsInfo.any { item ->
                item.index == target &&
                    item.offset >= info.viewportStartOffset &&
                    item.offset + item.size <= info.viewportEndOffset
            }
        }
    }
    AnimatedVisibility(
        visible = targetListIndex != null && !targetVisible,
        enter = fadeIn() + scaleIn(initialScale = 0.8f),
        exit = fadeOut() + scaleOut(targetScale = 0.8f),
        modifier = modifier,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .shadow(6.dp, CircleShape)
                .clip(CircleShape)
                .background(Color(0xFF3A3D45).copy(alpha = 0.88f))
                .semantics {
                    contentDescription = "定位当前播放歌曲"
                    role = Role.Button
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = smartisanClick(onLocate),
                ),
            contentAlignment = Alignment.Center,
        ) {
            DetailIconGlyph(DetailIcon.Locate, Color.White, Modifier.size(20.dp))
        }
    }
}

/**
 * 定位滚动：远距离先跳到近处再动画到位（长歌单准确定位），
 * 到位后回调闪烁高亮。目标行落在视口约 30% 处：上方留出折叠顶栏
 * 高度与上下文，整行完整可见，不再半截贴在顶部被顶栏盖住
 * （旧 -160px 在高密屏上连状态栏+折叠栏都让不开）。
 */
internal fun CoroutineScope.locateToListIndex(
    listState: LazyListState,
    targetListIndex: Int,
    onArrived: () -> Unit,
) {
    launch {
        // 列表可能已缩短/清空，目标越界滚动会抛异常。
        if (targetListIndex !in 0 until listState.layoutInfo.totalItemsCount) return@launch
        val distance = kotlin.math.abs(listState.firstVisibleItemIndex - targetListIndex)
        if (distance > 30) {
            listState.scrollToItem(maxOf(0, targetListIndex - 6))
            delay(60L)
        }
        // delay 期间列表可能缩短，滚动前复核并兜底，不越界闪退。
        if (targetListIndex !in 0 until listState.layoutInfo.totalItemsCount) return@launch
        val viewportHeight = listState.layoutInfo.viewportSize.height
        val desiredTop = (viewportHeight * 0.30f).toInt().coerceIn(200, 680)
        runCatching {
            listState.animateScrollToItem(targetListIndex, scrollOffset = -desiredTop)
        }
        // 兜底校正：动画被打断/列表尾部滚不动时，若整行仍贴顶或半截，
        // 再补一次滚动把行顶带到 desiredTop 附近（滚不动则保持现状）。
        val info = listState.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == targetListIndex }
        if (item != null && item.offset < desiredTop - 24 &&
            targetListIndex < info.totalItemsCount - 1
        ) {
            listState.animateScrollBy((item.offset - desiredTop).toFloat())
        }
        onArrived()
    }
}

/** 筛选弹层：底部圆角 sheet，选项真实生效，当前项红字+对勾。 */
@Composable
internal fun SongFilterSheet(
    current: SongSortMode,
    onDismiss: () -> Unit,
    onSelect: (SongSortMode) -> Unit,
    keyword: String = "",
    onKeywordChange: (String) -> Unit = {},
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    ) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(LocalMusicColors.current.surfaceCard)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(LocalMusicColors.current.dividerSoft),
            )
            Spacer(Modifier.height(14.dp))
            androidx.compose.foundation.text.BasicTextField(
                value = keyword,
                onValueChange = onKeywordChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(LocalMusicColors.current.surfaceRaised)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(
                    color = LocalMusicColors.current.textPrimary,
                    fontSize = 15.sp,
                ),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(
                    LocalMusicColors.current.playingRed,
                ),
                decorationBox = { inner ->
                    Box {
                        if (keyword.isEmpty()) {
                            OnlineText(
                                text = "在本列表内搜索歌名/歌手/专辑",
                                size = 15,
                                color = LocalMusicColors.current.textTertiary,
                            )
                        }
                        inner()
                    }
                },
            )
            OnlineText(
                text = "筛选与排序",
                size = 16,
                weight = FontWeight.Bold,
                color = LocalMusicColors.current.textEmphasis,
            )
            Spacer(Modifier.height(8.dp))
            SongSortMode.entries.forEach { mode ->
                val selected = mode == current
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.RadioButton,
                            onClick = smartisanClick {
                                onSelect(mode)
                                onDismiss()
                            },
                        )
                        .padding(vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OnlineText(
                        text = mode.label,
                        size = 15,
                        weight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color =
                            if (selected) LocalMusicColors.current.playingRed
                            else LocalMusicColors.current.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        DetailIconGlyph(
                            DetailIcon.Check,
                            LocalMusicColors.current.playingRed,
                            Modifier.size(20.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

/**
 * 多选底栏（参考图）：上行全选 + 已选数 / 完成，
 * 下行等分图标动作：下一首播放 / 收藏到歌单 / 下载 / 删除。
 * 已收藏/创建歌单有删除；首页等其他歌单传 onDelete=null，删除按钮不显示，
 * 只留下下一首播放 / 收藏到歌单 / 下载三项。
 */
@Composable
internal fun SongMultiSelectBar(
    selectedCount: Int,
    totalCount: Int,
    onSelectAll: () -> Unit,
    onDone: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToPlaylist: (() -> Unit)?,
    onDownload: () -> Unit,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** 底栏背景与所在列表一致（歌单主题色/专辑卡面/页面底色）。 */
    backgroundColor: androidx.compose.ui.graphics.Color? = null,
) {
    val colors = LocalMusicColors.current
    val allSelected = totalCount > 0 && selectedCount >= totalCount
    // 多选期间壳层隐藏播放条，底栏独占底部，只需避让导航栏。
    com.smartisan.music.ui.components.ReportMultiSelectActive()
    // 返回先退多选，不直接退页面（弹窗打开时弹窗先吃返回）。
    BackHandler { onDone() }
    Column(
        modifier
            .fillMaxWidth()
            .background(backgroundColor ?: colors.pageBackground)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().height(36.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = smartisanClick(onSelectAll),
                ).padding(top = 4.dp, bottom = 4.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SongSelectCheck(allSelected)
                Spacer(Modifier.width(8.dp))
                OnlineText(
                    text = if (allSelected) "取消全选" else "全选",
                    size = 14,
                    weight = FontWeight.Medium,
                    color = colors.textEmphasis,
                )
            }
            OnlineText(
                text = "已选 $selectedCount 首",
                size = 13,
                color = colors.textTertiary,
            )
            Spacer(Modifier.weight(1f))
            OnlineText(
                text = "完成",
                size = 15,
                weight = FontWeight.Bold,
                color = colors.playingRed,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = smartisanClick(onDone),
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
        Row(Modifier.fillMaxWidth()) {
            MultiSelectAction(
                DetailIcon.Next, "下一首播放", selectedCount > 0, onPlayNext,
                Modifier.weight(1f),
            )
            if (onAddToPlaylist != null) {
                MultiSelectAction(
                    DetailIcon.Collect, "收藏到歌单", selectedCount > 0, onAddToPlaylist,
                    Modifier.weight(1f),
                )
            }
            MultiSelectAction(
                DetailIcon.Download, "下载", selectedCount > 0, onDownload,
                Modifier.weight(1f),
            )
            if (onDelete != null) {
                MultiSelectAction(
                    DetailIcon.Trash, "删除",
                    selectedCount > 0,
                    { onDelete.invoke() },
                    Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun MultiSelectAction(
    icon: DetailIcon,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalMusicColors.current
    val foreground = if (enabled) colors.textEmphasis else colors.textTertiary
    Column(
        modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DetailIconGlyph(icon, foreground, Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        OnlineText(
            text = label,
            size = 12,
            color = foreground,
        )
    }
}

/** 多选行首勾选圈。 */
@Composable
internal fun SongSelectCheck(checked: Boolean) {
    val red = LocalMusicColors.current.playingRed
    Box(
        Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (checked) red else Color.Transparent)
            .then(
                if (checked) {
                    Modifier
                } else {
                    Modifier.border(1.5.dp, LocalMusicColors.current.dividerSoft, CircleShape)
                }
            )
            .padding(3.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            DetailIconGlyph(DetailIcon.Check, Color.White, Modifier.size(16.dp))
        }
    }
}

/** 歌曲列表工具状态：筛选/多选/定位闪烁，歌单/专辑/我喜欢共用。 */
internal class SongListToolState {
    var sortMode by androidx.compose.runtime.mutableStateOf(SongSortMode.Default)
    var keyword by androidx.compose.runtime.mutableStateOf("")
    var filterOpen by androidx.compose.runtime.mutableStateOf(false)
    var multiMode by androidx.compose.runtime.mutableStateOf(false)
    var selectedIds by androidx.compose.runtime.mutableStateOf<Set<Long>>(emptySet())
    var pickerVisible by androidx.compose.runtime.mutableStateOf(false)
    var flashSongId by androidx.compose.runtime.mutableStateOf<Long?>(null)

    fun exitMulti() {
        multiMode = false
        selectedIds = emptySet()
    }

    fun toggleSelected(songId: Long) {
        selectedIds = if (songId in selectedIds) selectedIds - songId else selectedIds + songId
    }
}

@Composable
internal fun rememberSongListToolState(): SongListToolState {
    val state = remember { SongListToolState() }
    androidx.compose.runtime.LaunchedEffect(state.flashSongId) {
        if (state.flashSongId != null) {
            delay(1600L)
            state.flashSongId = null
        }
    }
    return state
}

/** 播放全部行右侧：筛选漏斗（红点=筛选生效）+ 多选。 */
@Composable
internal fun SongListToolIcons(state: SongListToolState) {
    com.smartisan.music.ui.components.DetailIconButton(
        com.smartisan.music.ui.components.DetailIcon.Filter,
        "筛选与排序",
        LocalMusicColors.current.textPrimary,
        onClick = { state.filterOpen = true },
        dot = state.sortMode != SongSortMode.Default || state.keyword.isNotBlank(),
    )
    com.smartisan.music.ui.components.DetailIconButton(
        com.smartisan.music.ui.components.DetailIcon.MultiSelect,
        "多选",
        if (state.multiMode) {
            LocalMusicColors.current.playingRed
        } else {
            LocalMusicColors.current.textPrimary
        },
        onClick = {
            state.multiMode = !state.multiMode
            if (!state.multiMode) state.selectedIds = emptySet()
        },
    )
}

/**
 * 工具浮层：筛选 sheet + 多选底栏 + 加入歌单选择器。
 * 放在页面 Box 底部调用；多选动作真实（下一首插入队列/批量加入歌单）。
 */
@Composable
internal fun SongListToolOverlays(
    state: SongListToolState,
    shownSongs: List<NeteaseSong>,
    sourceName: String,
    loggedIn: Boolean,
    onLogin: () -> Unit,
    modifier: Modifier = Modifier,
    onDeleteSelected: ((List<NeteaseSong>) -> Unit)? = null,
    /** 歌单详情传当前歌单 id，收藏到歌单时排除当前，只列其他歌单。 */
    currentPlaylistId: Long? = null,
    /** 多选底栏背景，与列表背景一致。 */
    multiSelectBackground: androidx.compose.ui.graphics.Color? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val browser = com.smartisan.music.playback.LocalPlaybackBrowser.current
    var pendingDelete by remember {
        androidx.compose.runtime.mutableStateOf<List<NeteaseSong>?>(null)
    }
    if (state.multiMode) {
        SongMultiSelectBar(
            selectedCount = state.selectedIds.size,
            totalCount = shownSongs.size,
            onSelectAll = {
                state.selectedIds =
                    if (state.selectedIds.size >= shownSongs.size) {
                        emptySet()
                    } else {
                        shownSongs.map { it.id }.toSet()
                    }
            },
            onDone = { state.exitMulti() },
            onPlayNext = {
                val chosen = shownSongs.filter { it.id in state.selectedIds }
                if (browser == null) {
                    showOnlineToast(context, "播放器未就绪")
                } else if (chosen.isNotEmpty()) {
                    val mediaItems = chosen.toOnlineMediaItems(0L, sourceName)
                    if (browser.mediaItemCount == 0) {
                        browser.setMediaItems(mediaItems)
                        browser.prepare()
                        browser.play()
                    } else {
                        browser.addMediaItems(
                            browser.currentMediaItemIndex + 1,
                            mediaItems,
                        )
                    }
                    showOnlineToast(context, "已将 ${chosen.size} 首加入下一首播放")
                    state.exitMulti()
                }
            },
            onAddToPlaylist = {
                if (!loggedIn) onLogin() else state.pickerVisible = true
            },
            onDownload = {
                val chosen = shownSongs.filter { it.id in state.selectedIds }
                if (chosen.isNotEmpty()) {
                    val added = com.smartisan.music.data.online.DownloadManager
                        .enqueue(context, chosen)
                    showOnlineToast(
                        context,
                        if (added > 0) {
                            "已加入下载队列 " + added + " 首，可在「我的-下载」查看进度"
                        } else {
                            "所选歌曲已下载或已在下载队列中，未重复下载"
                        },
                    )
                    state.exitMulti()
                }
            },
            onDelete = onDeleteSelected?.let {
                {
                    val chosen = shownSongs.filter { it.id in state.selectedIds }
                    if (chosen.isNotEmpty()) pendingDelete = chosen
                }
            },
            modifier = modifier,
            backgroundColor = multiSelectBackground,
        )
    }
    if (state.filterOpen) {
        SongFilterSheet(
            current = state.sortMode,
            onDismiss = { state.filterOpen = false },
            onSelect = { state.sortMode = it },
        )
    }
    if (state.pickerVisible) {
        NeteasePlaylistPickerDialog(
            songIds = state.selectedIds.toList(),
            excludePlaylistId = currentPlaylistId,
            onDismiss = { state.pickerVisible = false },
            onPicked = { state.exitMulti() },
            onToast = { showOnlineToast(context, it) },
        )
    }
    pendingDelete?.let { chosen ->
        com.smartisan.music.ui.components.SmartisanDeleteConfirmation(
            title = "从歌单删除所选 " + chosen.size + " 首歌曲？",
            onDismiss = { pendingDelete = null },
            onConfirm = {
                pendingDelete = null
                onDeleteSelected?.invoke(chosen)
                state.exitMulti()
            },
        )
    }
}
