package com.smartisan.music.ui.online

import com.smartisan.music.ui.theme.LocalMusicColors

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.data.online.NeteaseCloudItem
import com.smartisan.music.data.online.NeteaseRepository
import com.smartisan.music.data.online.NeteaseSong
import com.smartisan.music.data.online.toOnlineMediaItems
import com.smartisan.music.ui.components.DetailIcon
import com.smartisan.music.ui.components.DetailIconButton
import com.smartisan.music.ui.components.DetailIconGlyph
import com.smartisan.music.ui.components.SheetPlayAllRow
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.songs.SongPlaybackState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val CloudPageSize = 100

private enum class CloudSort(val label: String) {
    Default("默认顺序"),
    AddTimeDesc("最近添加"),
    AddTimeAsc("最早添加"),
    Title("按歌名"),
    Artist("按歌手"),
}

/**
 * 我的音乐网盘（参考图二）：容量真实字段、播放全部、编号行、徽标只认
 * fee/bitrate、搜索过滤本页已加载列表、排序真实生效、limit/offset 分页、
 * 悬浮定位钮、筛选/多选。上传流程（check/token/NOS/info/pub 五步）
 * 未在本机验证过，不放假上传按钮。
 */
@Composable
internal fun OnlineCloudPage(
    loggedIn: Boolean,
    likedIds: Set<Long>,
    playbackState: SongPlaybackState,
    onLogin: () -> Unit,
    onBack: () -> Unit,
    onPlay: (List<NeteaseSong>, Int) -> Unit,
    onTrackMore: (NeteaseSong) -> Unit,
    onOpenWebDavSettings: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<NeteaseCloudItem>?>(null) }
    var count by remember { mutableStateOf<Long?>(null) }
    var usedSize by remember { mutableStateOf<Long?>(null) }
    var maxSize by remember { mutableStateOf<Long?>(null) }
    var hasMore by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    var searchOpen by remember { mutableStateOf(false) }
    var keyword by remember { mutableStateOf("") } // wyy 页搜索词
    var customKeyword by remember { mutableStateOf("") } // 自定义页搜索词，互不影响
    var sort by remember { mutableStateOf(CloudSort.Default) }
    var sortSheetOpen by remember { mutableStateOf(false) }
    var cloudTab by remember { mutableStateOf(0) } // 0=wyy 1=自定义
    var multiMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var pickerVisible by remember { mutableStateOf(false) }
    var flashSongId by remember { mutableStateOf<Long?>(null) }
    val listState = rememberLazyListState()
    val browser = com.smartisan.music.playback.LocalPlaybackBrowser.current

    LaunchedEffect(loggedIn, reloadKey) {
        if (!loggedIn) {
            items = null
            return@LaunchedEffect
        }
        items = null
        error = null
        NeteaseRepository.cloudList(CloudPageSize, 0)
            .onSuccess { page ->
                items = page.items
                count = page.count
                usedSize = page.usedSize
                maxSize = page.maxSize
                hasMore = page.hasMore
            }
            .onFailure {
                error = it.message ?: "音乐网盘加载失败"
                items = emptyList()
            }
    }

    fun loadMore() {
        val current = items ?: return
        if (loadingMore || !hasMore) return
        loadingMore = true
        scope.launch {
            NeteaseRepository.cloudList(CloudPageSize, current.size)
                .onSuccess { page ->
                    val known = current.map { it.song.id }.toSet()
                    items = current + page.items.filter { it.song.id !in known }
                    hasMore = page.hasMore && page.items.isNotEmpty()
                    if (page.count != null) count = page.count
                }
                .onFailure { showOnlineToast(context, it.message ?: "加载更多失败") }
            loadingMore = false
        }
    }

    val allItems = items.orEmpty()
    val shownItems = remember(allItems, keyword, sort) {
        val filtered = if (keyword.isBlank()) {
            allItems
        } else {
            val key = keyword.trim().lowercase()
            allItems.filter {
                it.song.name.lowercase().contains(key) ||
                    it.song.artistText.lowercase().contains(key) ||
                    it.song.albumName.lowercase().contains(key) ||
                    it.fileName.lowercase().contains(key)
            }
        }
        when (sort) {
            CloudSort.Default -> filtered
            CloudSort.AddTimeDesc -> filtered.sortedByDescending { it.addTime }
            CloudSort.AddTimeAsc -> filtered.sortedBy { it.addTime }
            CloudSort.Title -> filtered.sortedBy { it.song.name.lowercase() }
            CloudSort.Artist -> filtered.sortedBy { it.song.artistText.lowercase() }
        }
    }
    val shownSongs = shownItems.map { it.song }
    // LazyColumn 头部 item 数：容量行 + 播放全部行（搜索框在列表外，不占 item）。
    val headerItems = 2
    val currentIndex = shownSongs.indexOfFirst {
        playbackState.mediaId == onlineMediaId(it.id)
    }
    val shouldLoadMore by remember(listState, hasMore, keyword) {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            hasMore && keyword.isBlank() &&
                lastVisible >= listState.layoutInfo.totalItemsCount - 6
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) loadMore()
    }
    LaunchedEffect(flashSongId) {
        if (flashSongId != null) {
            delay(1600L)
            flashSongId = null
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(LocalMusicColors.current.pageBackground),
    ) {
        Column(Modifier.fillMaxSize()) {
            // 自带顶栏（宿主 ownHeader 不叠标题栏）：内容避开状态栏，底色延伸到栏下。
            Row(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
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
                        text = "我的音乐网盘",
                        size = 15,
                        weight = FontWeight.Medium,
                        color = LocalMusicColors.current.textEmphasis,
                    )
                }
                DetailIconButton(
                    DetailIcon.Search,
                    "搜索网盘歌曲",
                    LocalMusicColors.current.textPrimary,
                    onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) {
                            if (cloudTab == 0) keyword = "" else customKeyword = ""
                        }
                    },
                )
            }
            // 页签：wyy（原网盘）/ 自定义（用户自挂 WebDAV）。
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, top = 6.dp, bottom = 2.dp),
            ) {
                listOf("wyy", "自定义").forEachIndexed { index, label ->
                    androidx.compose.runtime.key(index) {
                    val selected = cloudTab == index
                    Column(
                        Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                                onClick = {
                                    cloudTab = index
                                    multiMode = false
                                    selectedIds = emptySet()
                                },
                            )
                            .padding(end = 22.dp, top = 8.dp, bottom = 8.dp),
                        horizontalAlignment = Alignment.Start,
                    ) {
                        OnlineText(
                            text = label,
                            size = 14,
                            weight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) {
                                LocalMusicColors.current.textEmphasis
                            } else {
                                LocalMusicColors.current.textTertiary
                            },
                        )
                        Spacer(Modifier.height(4.dp))
                        Box(
                            Modifier
                                .size(
                                    width = if (label == "wyy") 28.dp else 42.dp,
                                    height = 2.dp,
                                )
                                .clip(RoundedCornerShape(1.dp))
                                .background(
                                    if (selected) {
                                        LocalMusicColors.current.textEmphasis
                                    } else {
                                        Color.Transparent
                                    },
                                ),
                        )
                    }
                    }
                }
            }
            if (searchOpen) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(LocalMusicColors.current.surfaceRaised)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicTextField(
                        value = if (cloudTab == 0) keyword else customKeyword,
                        onValueChange = {
                            if (cloudTab == 0) keyword = it else customKeyword = it
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = LocalMusicColors.current.textPrimary,
                            fontSize = 14.sp,
                        ),
                        cursorBrush = SolidColor(LocalMusicColors.current.playingRed),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            if ((if (cloudTab == 0) keyword else customKeyword).isEmpty()) {
                                OnlineText(
                                    text = if (cloudTab == 0) {
                                        "搜索网盘里的歌曲"
                                    } else {
                                        "搜索自定义网盘里的歌曲"
                                    },
                                    size = 14,
                                    color = LocalMusicColors.current.textTertiary,
                                )
                            }
                            inner()
                        },
                    )
                    if ((if (cloudTab == 0) keyword else customKeyword).isNotEmpty()) {
                        OnlineText(
                            text = "清除",
                            size = 12,
                            color = LocalMusicColors.current.playingRed,
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = smartisanClick {
                                        if (cloudTab == 0) keyword = "" else customKeyword = ""
                                    },
                                )
                                .padding(start = 10.dp),
                        )
                    }
                }
            }
            if (cloudTab == 1) {
                Box(Modifier.weight(1f)) {
                    WebDavCloudContent(
                        playbackState = playbackState,
                        onOpenSettings = onOpenWebDavSettings,
                        keyword = customKeyword,
                    )
                }
            } else when {
                !loggedIn ->
                    OnlineStatusMessage(
                        text = "登录网易云账号后可查看你的音乐网盘",
                        actionLabel = "登录",
                        onAction = onLogin,
                    )
                error != null ->
                    OnlineStatusMessage(
                        text = error ?: "",
                        actionLabel = "重试",
                        onAction = { reloadKey += 1 },
                    )
                items == null -> OnlineSongListSkeleton()
                else -> {
                    LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                        item(key = "capacity") {
                            val used = usedSize
                            val max = maxSize
                            if (used != null && max != null && max > 0L) {
                                Column(
                                    Modifier.padding(
                                        horizontal = 16.dp,
                                        vertical = 10.dp,
                                    ),
                                ) {
                                    OnlineText(
                                        text = "容量：" + formatCloudSize(used) +
                                            "/" + formatCloudSize(max),
                                        size = 12,
                                        color = LocalMusicColors.current.textTertiary,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(3.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(LocalMusicColors.current.dividerSoft),
                                    ) {
                                        val fraction =
                                            (used.toFloat() / max.toFloat())
                                                .coerceIn(0f, 1f)
                                        Box(
                                            Modifier
                                                .fillMaxWidth(fraction)
                                                .height(3.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(
                                                    LocalMusicColors.current.playingRed,
                                                ),
                                        )
                                    }
                                }
                            }
                        }
                        item(key = "play-all") {
                            SheetPlayAllRow(
                                title = "播放全部",
                                meta = "(" + (count ?: shownSongs.size.toLong()) + ")" +
                                    if (keyword.isNotBlank() || sort != CloudSort.Default) {
                                        " · 当前显示 " + shownSongs.size + " 首"
                                    } else {
                                        ""
                                    },
                                enabled = shownSongs.isNotEmpty(),
                                onPlayAll = { onPlay(shownSongs, 0) },
                            ) {
                                DetailIconButton(
                                    DetailIcon.Filter,
                                    "排序",
                                    LocalMusicColors.current.textPrimary,
                                    onClick = { sortSheetOpen = true },
                                    dot = sort != CloudSort.Default,
                                )
                                DetailIconButton(
                                    DetailIcon.MultiSelect,
                                    "多选",
                                    if (multiMode) {
                                        LocalMusicColors.current.playingRed
                                    } else {
                                        LocalMusicColors.current.textPrimary
                                    },
                                    onClick = {
                                        multiMode = !multiMode
                                        if (!multiMode) selectedIds = emptySet()
                                    },
                                )
                            }
                        }
                        if (shownItems.isEmpty()) {
                            item(key = "empty") {
                                OnlineStatusMessage(
                                    text = if (keyword.isNotBlank()) {
                                        "没有匹配「$keyword」的网盘歌曲"
                                    } else {
                                        "网盘里还没有歌曲"
                                    },
                                )
                            }
                        }
                        itemsIndexed(
                            shownItems,
                            key = { index, item -> "cloud-" + item.song.id + "-" + index },
                        ) { index, item ->
                            val song = item.song
                            val playing = playbackState.mediaId == onlineMediaId(song.id)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .background(
                                        when {
                                            flashSongId == song.id ->
                                                LocalMusicColors.current.playingRed
                                                    .copy(alpha = 0.16f)
                                            playing ->
                                                LocalMusicColors.current.playingRed
                                                    .copy(alpha = 0.07f)
                                            else -> Color.Transparent
                                        },
                                    )
                                    .clickable(
                                        interactionSource = remember {
                                            MutableInteractionSource()
                                        },
                                        indication = null,
                                        role = Role.Button,
                                        onClick = smartisanClick {
                                            if (multiMode) {
                                                selectedIds = if (song.id in selectedIds) {
                                                    selectedIds - song.id
                                                } else {
                                                    selectedIds + song.id
                                                }
                                            } else {
                                                onPlay(shownSongs, index)
                                            }
                                        },
                                    )
                                    .padding(
                                        start = 16.dp,
                                        end = 0.dp,
                                        top = 10.dp,
                                        bottom = 10.dp,
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (multiMode) {
                                    SongSelectCheck(song.id in selectedIds)
                                    Spacer(Modifier.width(10.dp))
                                } else {
                                    OnlineText(
                                        text = (index + 1).toString(),
                                        size = 12,
                                        color = LocalMusicColors.current.textTertiary,
                                        modifier = Modifier.width(28.dp),
                                    )
                                }
                                Column(Modifier.weight(1f)) {
                                    OnlineText(
                                        text = song.name.ifBlank { item.fileName },
                                        size = 14,
                                        lineHeight = 18,
                                        weight = if (playing) {
                                            FontWeight.Bold
                                        } else {
                                            FontWeight.Normal
                                        },
                                        color = if (playing) {
                                            LocalMusicColors.current.playingRed
                                        } else {
                                            LocalMusicColors.current.textEmphasis
                                        },
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        // 蓝勾：本页即网盘歌曲，真实状态。
                                        Box(
                                            Modifier
                                                .size(13.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFF3E9BE9)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            DetailIconGlyph(
                                                DetailIcon.Check,
                                                Color.White,
                                                Modifier.size(9.dp),
                                            )
                                        }
                                        Spacer(Modifier.width(4.dp))
                                        if (song.fee == 1) {
                                            SongBadge(
                                                "VIP",
                                                LocalMusicColors.current.playingRed,
                                            )
                                            Spacer(Modifier.width(4.dp))
                                        }
                                        song.qualityBadge?.let { badge ->
                                            SongBadge(badge, Color(0xFFC08A2D))
                                            Spacer(Modifier.width(4.dp))
                                        }
                                        OnlineText(
                                            text = listOf(song.artistText, song.albumName)
                                                .filter(String::isNotBlank)
                                                .joinToString(" - ")
                                                .ifBlank { "未知歌手" },
                                            size = 11,
                                            lineHeight = 14,
                                            color = LocalMusicColors.current.textTertiary,
                                        )
                                    }
                                }
                                if (!multiMode) {
                                    DetailIconButton(
                                        DetailIcon.MoreVert,
                                        "更多",
                                        LocalMusicColors.current.textTertiary,
                                        onClick = { onTrackMore(song) },
                                    )
                                }
                            }
                        }
                        item(key = "footer") {
                            when {
                                loadingMore ->
                                    OnlineStatusMessage(text = "正在加载更多…")
                                hasMore && keyword.isBlank() ->
                                    OnlineStatusMessage(
                                        text = "上拉加载更多",
                                        actionLabel = "加载更多",
                                        onAction = { loadMore() },
                                    )
                                shownItems.isNotEmpty() ->
                                    OnlineStatusMessage(text = "已经到底了")
                            }
                            Spacer(Modifier.height(96.dp))
                        }
                    }
                }
            }
            if (multiMode && cloudTab == 0) {
                SongMultiSelectBar(
                    selectedCount = selectedIds.size,
                    totalCount = shownSongs.size,
                    onSelectAll = {
                        selectedIds =
                            if (selectedIds.size >= shownSongs.size) {
                                emptySet()
                            } else {
                                shownSongs.map { it.id }.toSet()
                            }
                    },
                    onDone = {
                        multiMode = false
                        selectedIds = emptySet()
                    },
                    onPlayNext = {
                        val chosen = shownSongs.filter { it.id in selectedIds }
                        val playbackBrowser = browser
                        if (playbackBrowser == null) {
                            showOnlineToast(context, "播放器未就绪")
                        } else if (chosen.isNotEmpty()) {
                            val mediaItems = chosen.toOnlineMediaItems(0L, "我的音乐网盘")
                            if (playbackBrowser.mediaItemCount == 0) {
                                playbackBrowser.setMediaItems(mediaItems)
                                playbackBrowser.prepare()
                                playbackBrowser.play()
                            } else {
                                playbackBrowser.addMediaItems(
                                    playbackBrowser.currentMediaItemIndex + 1,
                                    mediaItems,
                                )
                            }
                            showOnlineToast(
                                context,
                                "已将 ${chosen.size} 首加入下一首播放",
                            )
                            multiMode = false
                            selectedIds = emptySet()
                        }
                    },
                    onAddToPlaylist = {
                        if (!loggedIn) onLogin() else pickerVisible = true
                    },
                    onDownload = {
                        val chosen = shownSongs.filter { it.id in selectedIds }
                        if (chosen.isNotEmpty()) {
                            val added = com.smartisan.music.data.online.DownloadManager
                                .enqueue(context, chosen)
                            showOnlineToast(
                                context,
                                if (added > 0) {
                                    "已加入下载队列 " + added +
                                        " 首，可在「我的-下载」查看进度"
                                } else {
                                    "所选歌曲已下载或已在下载队列中，未重复下载"
                                },
                            )
                            multiMode = false
                            selectedIds = emptySet()
                        }
                    },
                    // 云盘删除无已验证接口，置灰不假装。
                    onDelete = null,
                )
            }
        }
        if (cloudTab == 0) LocateCurrentFab(
            listState = listState,
            targetListIndex = currentIndex.takeIf { it >= 0 }?.plus(headerItems),
            onLocate = {
                // 定位前清搜索/排序，保证目标行在默认列表里。
                keyword = ""
                sort = CloudSort.Default
                scope.launch {
                    delay(80L)
                    val target = allItems.indexOfFirst {
                        playbackState.mediaId == onlineMediaId(it.song.id)
                    }
                    if (target >= 0) {
                        scope.locateToListIndex(
                            listState,
                            target + headerItems,
                        ) {
                            flashSongId = allItems[target].song.id
                        }
                    }
                }
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = if (multiMode) 118.dp else 70.dp),
        )
    }

    if (sortSheetOpen) {
        CloudSortSheet(
            current = sort,
            onDismiss = { sortSheetOpen = false },
            onSelect = { sort = it },
        )
    }
    if (pickerVisible) {
        NeteasePlaylistPickerDialog(
            songIds = selectedIds.toList(),
            onDismiss = {
                pickerVisible = false
                multiMode = false
                selectedIds = emptySet()
            },
            onToast = { showOnlineToast(context, it) },
        )
    }
    @Suppress("UNUSED_EXPRESSION")
    likedIds
}

@Composable
private fun CloudSortSheet(
    current: CloudSort,
    onDismiss: () -> Unit,
    onSelect: (CloudSort) -> Unit,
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
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(LocalMusicColors.current.surfaceCard)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            OnlineText(
                text = "排序",
                size = 14,
                weight = FontWeight.Bold,
                color = LocalMusicColors.current.textEmphasis,
            )
            Spacer(Modifier.height(8.dp))
            CloudSort.entries.forEach { mode ->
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
                        .padding(vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OnlineText(
                        text = mode.label,
                        size = 14,
                        weight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) {
                            LocalMusicColors.current.playingRed
                        } else {
                            LocalMusicColors.current.textPrimary
                        },
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        DetailIconGlyph(
                            DetailIcon.Check,
                            LocalMusicColors.current.playingRed,
                            Modifier.size(18.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

/** 容量格式化：真实字节数 -> G/T 一位小数。 */
internal fun formatCloudSize(bytes: Long): String {
    val gb = bytes / 1_000_000_000.0
    return when {
        gb >= 1000.0 -> trimDecimal(gb / 1000.0) + "T"
        gb >= 1.0 -> trimDecimal(gb) + "G"
        bytes >= 1_000_000L -> trimDecimal(bytes / 1_000_000.0) + "M"
        else -> bytes.toString() + "B"
    }
}

private fun trimDecimal(value: Double): String {
    val text = String.format(java.util.Locale.US, "%.1f", value)
    return text.removeSuffix(".0")
}
