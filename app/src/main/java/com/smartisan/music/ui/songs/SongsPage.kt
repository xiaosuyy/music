package com.smartisan.music.ui.songs

import com.smartisan.music.ui.theme.LocalMusicColors

import android.os.Environment
import android.os.StatFs
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import androidx.media3.common.MediaItem
import com.smartisan.music.R
import com.smartisan.music.data.library.LibraryExclusions
import com.smartisan.music.data.settings.ArtistSettings
import com.smartisan.music.playback.LocalAudioLibrary
import com.smartisan.music.playback.LocalPlaybackBrowser
import com.smartisan.music.playback.replaceQueueAndPlay
import com.smartisan.music.playback.replaceQueueAndPlayShuffled
import com.smartisan.music.ui.album.AlbumPage
import com.smartisan.music.ui.album.AlbumViewMode
import com.smartisan.music.ui.artist.ArtistPage
import com.smartisan.music.ui.artist.ArtistTarget
import com.smartisan.music.ui.artist.parentTarget
import com.smartisan.music.ui.components.DetailIcon
import com.smartisan.music.ui.components.DetailIconGlyph
import com.smartisan.music.ui.components.DetailMoreMenu
import com.smartisan.music.ui.components.SearchIconButton
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter
import com.smartisan.music.ui.components.smartisanCheckboxBounds
import com.smartisan.music.ui.components.smartisanCheckboxHit
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.components.smartisanSlideSelection
import com.smartisan.music.ui.components.smartisanVerticalScrollbar
import com.smartisan.music.ui.folder.DirectoryEntry
import com.smartisan.music.ui.folder.buildDirectoryEntries
import com.smartisan.music.ui.folder.filterDirectoryEntriesForDisplay
import com.smartisan.music.ui.folder.filterMediaItemsForDirectory
import com.smartisan.music.ui.library.LibraryFooter
import com.smartisan.music.ui.navigation.MusicDestination
import com.smartisan.music.ui.online.LocateCurrentFab
import com.smartisan.music.ui.online.locateToListIndex
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 本地音乐页二级 tab（参考图：单曲 / 歌手 / 专辑 / 文件夹）。 */
private enum class LocalMusicTab(val label: String) {
    Songs("单曲"),
    Artist("歌手"),
    Album("专辑"),
    Folder("文件夹"),
}

/**
 * 本地音乐页（参考图版式）：顶部返回 +「单曲」红下划线标题 + 搜索/更多，
 * 二级 tab 单曲（红药丸）/歌手/专辑/文件夹切换真实本地列表；单曲 tab 有
 * 可用空间（StatFs 真实值，点开存储与缓存页）、播放全部 + 排序、无封面歌曲行。
 * 歌手/专辑内嵌现有 ArtistPage/AlbumPage，文件夹用现有目录数据内嵌列表。
 *
 * [localChrome] 为 false 时是歌单加歌选歌模式：只保留排序条 + 多选列表，
 * 不显示本地页头（选歌页自带标题区）。
 */
@Composable
internal fun SongsPage(
    mediaItems: List<MediaItem>,
    libraryLoaded: Boolean,
    active: Boolean,
    editMode: Boolean,
    selectedSongIds: Set<String>,
    hiddenMediaIds: Set<String>,
    onSongSelectionChange: (String, Boolean) -> Unit,
    onTrackMoreClick: (MediaItem) -> Unit,
    onRequestSongDeleteConfirmation: (Set<String>, (() -> Unit)?) -> Unit,
    modifier: Modifier = Modifier,
    playbackBarOverlayHeight: Dp = 0.dp,
    localChrome: Boolean = false,
    artistSettings: ArtistSettings = ArtistSettings(),
    albumViewMode: AlbumViewMode = AlbumViewMode.List,
    artistAlbumViewMode: AlbumViewMode = AlbumViewMode.List,
    libraryExclusions: LibraryExclusions = LibraryExclusions(),
    libraryRefreshing: Boolean = false,
    requestedTab: MusicDestination? = null,
    requestedTabNonce: Int = 0,
    onBack: () -> Unit = {},
    onSearchClick: () -> Unit = {},
    onEnterEditMode: () -> Unit = {},
    onExitEditMode: () -> Unit = {},
    onRequestDeleteSelected: () -> Unit = {},
    onRefreshLibrary: () -> Unit = {},
    onRequestAddToPlaylist: (List<MediaItem>) -> Unit = {},
    onRequestAddToQueue: (List<MediaItem>) -> Unit = {},
) {
    val browser = LocalPlaybackBrowser.current
    val playback = rememberSongPlaybackState()
    var tab by remember { mutableStateOf(LocalMusicTab.Songs) }
    var selectedSortIndex by remember { mutableIntStateOf(0) }
    var artistTarget by remember { mutableStateOf<ArtistTarget?>(null) }
    var selectedAlbumId by remember { mutableStateOf<String?>(null) }
    var folderTarget by remember { mutableStateOf<DirectoryEntry?>(null) }
    var storageOpen by remember { mutableStateOf(false) }
    var metadataFixOpen by remember { mutableStateOf(false) }
    var storageRefreshTick by remember { mutableIntStateOf(0) }
    val visibleSongs =
        remember(mediaItems, hiddenMediaIds) {
            mediaItems.filterNot { it.mediaId in hiddenMediaIds }
        }
    val sortedSongs =
        remember(visibleSongs, selectedSortIndex) {
            visibleSongs.sortedForSongSort(selectedSortIndex)
        }
    val displayMode = selectedSortIndex.toSongSortDisplayMode()
    val list = rememberLazyListState()
    val folderList = rememberLazyListState()
    LaunchedEffect(selectedSortIndex) {
        if (list.layoutInfo.totalItemsCount > 0) list.scrollToItem(0)
    }
    LaunchedEffect(editMode, active) {
        if (editMode || !active) {
        }
    }
    // 入口指定 tab（抽屉文件夹 -> 文件夹 tab，本地/汇总/我的本地歌曲 -> 单曲）。
    LaunchedEffect(requestedTabNonce) {
        if (requestedTabNonce > 0) {
            tab =
                when (requestedTab) {
                    MusicDestination.Artist -> LocalMusicTab.Artist
                    MusicDestination.Album -> LocalMusicTab.Album
                    MusicDestination.Folder -> LocalMusicTab.Folder
                    else -> LocalMusicTab.Songs
                }
            if (editMode) onExitEditMode()
        }
    }
    fun handleBack() {
        when {
            storageOpen -> storageOpen = false
            editMode -> onExitEditMode()
            tab == LocalMusicTab.Artist && artistTarget != null ->
                artistTarget = artistTarget?.parentTarget()
            tab == LocalMusicTab.Album && selectedAlbumId != null -> selectedAlbumId = null
            tab == LocalMusicTab.Folder && folderTarget != null -> folderTarget = null
            else -> onBack()
        }
    }
    BackHandler(enabled = localChrome && active) { handleBack() }
    if (!active) return

    val availableBytes =
        remember(active, storageOpen, storageRefreshTick) { readAvailableStorageBytes() }
    // 歌手详情自带沉浸头部（返回/搜索/更多 + 状态栏内边距），打开时隐藏本地页头避免双头。
    val artistDetailOpen = tab == LocalMusicTab.Artist && artistTarget != null
    Box(modifier.fillMaxSize().background(LocalMusicColors.current.pageBackground)) {
        Column(Modifier.fillMaxSize()) {
            if (localChrome && !artistDetailOpen) {
                LocalMusicHeader(
                    editMode = editMode,
                    selectedCount = selectedSongIds.size,
                    tab = tab,
                    onBack = ::handleBack,
                    onSearchClick = onSearchClick,
                    onExitEditMode = onExitEditMode,
                    onRequestDeleteSelected = onRequestDeleteSelected,
                    moreItems =
                        buildList {
                            if (sortedSongs.isNotEmpty()) {
                                add(
                                    "随机播放全部" to
                                        { browser.replaceQueueAndPlayShuffled(sortedSongs) }
                                )
                            }
                            if (tab == LocalMusicTab.Songs) {
                                add("多选编辑" to onEnterEditMode)
                            }
                            add(
                                (if (libraryRefreshing) "刷新中…" else "刷新本地曲库") to
                                    onRefreshLibrary
                            )
                            add("获取封面歌词" to { metadataFixOpen = true })
                            add("存储与缓存" to { storageOpen = true })
                        },
                    onTabSelected = { selected ->
                        if (editMode) onExitEditMode()
                        tab = selected
                    },
                )
            } else if (!localChrome) {
                SmartisanSongsSortHeader(selectedSortIndex, { selectedSortIndex = it })
            }
            // 获取封面歌词横条单独占顶部一块（在布局流里，不覆盖列表）；
            // 完成后点 × 关闭，列表自动恢复全高。
            if (metadataFixOpen) {
                MetadataFixBar(
                    items = visibleSongs,
                    onClose = { metadataFixOpen = false },
                    onFinished = onRefreshLibrary,
                )
            }
            Box(
                Modifier.fillMaxWidth()
                    .weight(1f)
                    .padding(bottom = playbackBarOverlayHeight)
            ) {
                when {
                    !localChrome || tab == LocalMusicTab.Songs ->
                        LocalSongsTab(
                            sortedSongs = sortedSongs,
                            libraryLoaded = libraryLoaded,
                            localChrome = localChrome,
                            editMode = editMode,
                            selectedSongIds = selectedSongIds,
                            displayMode = displayMode,
                            selectedSortIndex = selectedSortIndex,
                            onSortSelected = { selectedSortIndex = it },
                            availableBytes = availableBytes,
                            onStorageClick = { storageOpen = true },
                            playback = playback,
                            listState = list,
                            onSongSelectionChange = onSongSelectionChange,
                            onTrackMoreClick = onTrackMoreClick,
                            onRequestSongDeleteConfirmation =
                                onRequestSongDeleteConfirmation,
                            modifier = Modifier.fillMaxSize(),
                            onLongPressSong = { item ->
                                onEnterEditMode()
                                onSongSelectionChange(item.mediaId, true)
                            },
                        )
                    tab == LocalMusicTab.Artist ->
                        ArtistPage(
                            mediaItems = mediaItems,
                            active = true,
                            selectedTarget = artistTarget,
                            albumViewMode = artistAlbumViewMode,
                            hiddenMediaIds = hiddenMediaIds,
                            onTargetChanged = { artistTarget = it },
                            onRequestAddToPlaylist = onRequestAddToPlaylist,
                            onRequestAddToQueue = onRequestAddToQueue,
                            onTrackMoreClick = onTrackMoreClick,
                            artistSettings = artistSettings,
                            onSearchClick = onSearchClick,
                            modifier = Modifier.fillMaxSize(),
                        )
                    tab == LocalMusicTab.Album ->
                        AlbumPage(
                            mediaItems = mediaItems,
                            active = true,
                            viewMode = albumViewMode,
                            editMode = false,
                            selectedAlbumId = selectedAlbumId,
                            selectedAlbumIds = emptySet(),
                            hiddenMediaIds = hiddenMediaIds,
                            onAlbumSelected = { albumId, _ -> selectedAlbumId = albumId },
                            onAlbumSelectionChange = { _, _ -> },
                            onRequestAddToPlaylist = onRequestAddToPlaylist,
                            onRequestAddToQueue = onRequestAddToQueue,
                            onTrackMoreClick = onTrackMoreClick,
                            artistSettings = artistSettings,
                            modifier = Modifier.fillMaxSize(),
                        )
                    tab == LocalMusicTab.Folder ->
                        LocalFolderTab(
                            mediaItems = mediaItems,
                            libraryExclusions = libraryExclusions,
                            libraryLoaded = libraryLoaded,
                            target = folderTarget,
                            onTargetChange = { folderTarget = it },
                            playback = playback,
                            listState = folderList,
                            onTrackMoreClick = onTrackMoreClick,
                            onRequestSongDeleteConfirmation =
                                onRequestSongDeleteConfirmation,
                            modifier = Modifier.fillMaxSize(),
                        )
                }
            }
            if (localChrome && editMode && tab == LocalMusicTab.Songs) {
                LocalMultiSelectBar(
                    selectedCount = selectedSongIds.size,
                    totalCount = sortedSongs.size,
                    onSelectAll = {
                        val all = selectedSongIds.size >= sortedSongs.size
                        sortedSongs.forEach {
                            onSongSelectionChange(it.mediaId, !all)
                        }
                    },
                    onDone = onExitEditMode,
                    onDelete = onRequestDeleteSelected,
                    onPlayNext = {
                        playLocalNext(
                            browser,
                            sortedSongs.filter { it.mediaId in selectedSongIds },
                        )
                        onExitEditMode()
                    },
                )
            }
        }
        AnimatedVisibility(
            visible = storageOpen,
            enter = slideInVertically(tween(260)) { it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(220)) { it } + fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize().zIndex(2f),
        ) {
            LocalStoragePage(
                songCount = visibleSongs.size,
                onClose = { storageOpen = false },
                onCacheCleared = { storageRefreshTick += 1 },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** 顶部：返回 +「单曲」红下划线 + 搜索/更多；二级 tab 红药丸。多选时切为取消/已选/删除。 */
@Composable
private fun LocalMusicHeader(
    editMode: Boolean,
    selectedCount: Int,
    tab: LocalMusicTab,
    onBack: () -> Unit,
    onSearchClick: () -> Unit,
    onExitEditMode: () -> Unit,
    onRequestDeleteSelected: () -> Unit,
    moreItems: List<Pair<String, () -> Unit>>,
    onTabSelected: (LocalMusicTab) -> Unit,
) {
    val red = LocalMusicColors.current.playingRed
    Column(
        Modifier.fillMaxWidth().background(LocalMusicColors.current.titleBarBackground)
    ) {
        Row(
            Modifier.fillMaxWidth()
                .padding(
                    top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                )
                .height(48.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (editMode) {
                BasicText(
                    stringResource(R.string.cancel),
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = smartisanClick(onExitEditMode),
                    )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    style =
                        TextStyle(
                            color = LocalMusicColors.current.textPrimary,
                            fontSize = 15.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
                BasicText(
                    "已选 $selectedCount 首",
                    style =
                        TextStyle(
                            color = LocalMusicColors.current.textEmphasis,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
                BasicText(
                    stringResource(R.string.delete),
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = selectedCount > 0,
                        role = Role.Button,
                        onClick = smartisanClick(onRequestDeleteSelected),
                    )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    style =
                        TextStyle(
                            color =
                                if (selectedCount > 0) red
                                else LocalMusicColors.current.textDisabledGray,
                            fontSize = 15.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
            } else {
                LocalBackButton(onBack)
                Column(
                    Modifier.padding(start = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BasicText(
                        "本地",
                        style =
                            TextStyle(
                                color = LocalMusicColors.current.textEmphasis,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                platformStyle =
                                    PlatformTextStyle(includeFontPadding = true),
                            ),
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(3.dp))
                    Box(
                        Modifier.width(30.dp)
                            .height(3.5.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(red)
                    )
                }
                Spacer(Modifier.weight(1f))
                SearchIconButton(
                    color = LocalMusicColors.current.textPrimary,
                    description = stringResource(R.string.tab_local_search),
                    onClick = onSearchClick,
                )
                DetailMoreMenu(
                    items = moreItems,
                    color = LocalMusicColors.current.textPrimary,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LocalMusicTab.entries.forEach { entry ->
                val selected = entry == tab
                Box(
                    Modifier.weight(1f).fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.clip(RoundedCornerShape(15.dp))
                            .background(if (selected) red else Color.Transparent)
                            .semantics {
                                this.selected = selected
                                role = Role.Tab
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                                onClick = smartisanClick { onTabSelected(entry) },
                            )
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            entry.label,
                            style =
                                TextStyle(
                                    color =
                                        if (selected) Color.White
                                        else LocalMusicColors.current.textPrimary,
                                    fontSize = 14.sp,
                                    fontWeight =
                                        if (selected) FontWeight.SemiBold
                                        else FontWeight.Normal,
                                    platformStyle =
                                        PlatformTextStyle(includeFontPadding = true),
                                ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        Box(
            Modifier.fillMaxWidth()
                .height(0.5.dp)
                .background(LocalMusicColors.current.dividerSoft)
        )
    }
}

@Composable
private fun LocalBackButton(onClick: () -> Unit) {
    val color = LocalMusicColors.current.textPrimary
    val description = stringResource(R.string.back)
    Box(
        Modifier.size(44.dp)
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(22.dp)) {
            val stroke = size.width * 0.09f
            drawLine(
                color,
                Offset(size.width * 0.86f, size.height * 0.5f),
                Offset(size.width * 0.16f, size.height * 0.5f),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                color,
                Offset(size.width * 0.42f, size.height * 0.22f),
                Offset(size.width * 0.15f, size.height * 0.5f),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                color,
                Offset(size.width * 0.42f, size.height * 0.78f),
                Offset(size.width * 0.15f, size.height * 0.5f),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

/** 单曲 tab：可用空间 + 播放全部/排序 + 无封面歌曲列表（定位悬浮钮、字母条保留）。 */
/**
 * 获取封面歌词：一键处理无封面/歌名作者混乱的本地歌曲。
 * 横条在页面顶部单独占位（布局流内，不挡列表），
 * 暂停/继续/停止，完成后点 × 关闭恢复，处理完刷新曲库。
 */
@Composable
private fun MetadataFixBar(
    items: List<MediaItem>,
    onClose: () -> Unit,
    onFinished: () -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalMusicColors.current
    val fixer = com.smartisan.music.data.library.MetadataFixer
    val progress by fixer.progress.collectAsState()
    var refreshed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { fixer.start(context, items) }
    LaunchedEffect(progress.finished, progress.running) {
        if (progress.finished && !progress.running && !refreshed &&
            progress.total > 0
        ) {
            refreshed = true
            onFinished()
        }
    }
    // 顶部横条（参考图）：正在获取图词 n/total + 暂停/停止 + 进度线，
    // 完成变成功提示 + 关闭。单独占位在列表上方，不覆盖列表。
    Column(
        Modifier.fillMaxWidth()
            .background(colors.surfaceCard)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                when {
                    progress.running && progress.total == 0 ->
                        "正在扫描本地歌曲…"
                    progress.running ->
                        "正在获取图词 ${progress.done}/${progress.total}"
                    progress.finished && progress.total == 0 ->
                        "没有需要处理的歌曲"
                    progress.finished ->
                        "${progress.fixed}首歌曲封面歌词匹配成功" +
                            if (progress.skipped > 0) {
                                "，未匹配 ${progress.skipped} 首"
                            } else {
                                ""
                            }
                    else -> "正在获取图词"
                },
                style = TextStyle(
                    color = colors.textEmphasis,
                    fontSize = 14.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                modifier = Modifier.weight(1f),
            )
            if (progress.running) {
                BasicText(
                    if (progress.paused) "继续" else "暂停",
                    style = TextStyle(color = colors.textTertiary, fontSize = 13.sp),
                    modifier = Modifier.clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceRaisedSoft)
                        .clickable {
                            if (progress.paused) fixer.resume() else fixer.pause()
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
                Spacer(Modifier.width(8.dp))
                BasicText(
                    "停止",
                    style = TextStyle(color = colors.textTertiary, fontSize = 13.sp),
                    modifier = Modifier.clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceRaisedSoft)
                        .clickable { fixer.stop() }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
            } else if (progress.finished) {
                Box(
                    Modifier.size(40.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .clickable {
                            fixer.reset()
                            onClose()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        "×",
                        style = TextStyle(
                            color = colors.textTertiary,
                            fontSize = 20.sp,
                        ),
                    )
                }
            }
        }
        if (progress.running && progress.total > 0) {
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier.fillMaxWidth().height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.dividerSoft),
            ) {
                Box(
                    Modifier.fillMaxWidth(
                        progress.done.toFloat() / progress.total,
                    ).height(3.dp).clip(RoundedCornerShape(2.dp))
                        .background(colors.playingRed),
                )
            }
        }
    }
    Box(
        Modifier.fillMaxWidth().height(0.5.dp)
            .background(colors.dividerSoft),
    )
}

/** 本地多选下一首播放：插入当前曲之后，队列为空则直接起播。 */
internal fun playLocalNext(
    browser: androidx.media3.session.MediaBrowser?,
    items: List<MediaItem>,
) {
    if (browser == null || items.isEmpty()) return
    if (browser.mediaItemCount == 0) {
        browser.setMediaItems(items)
        browser.prepare()
        browser.play()
    } else {
        browser.addMediaItems(browser.currentMediaItemIndex + 1, items)
    }
}

/** 本地多选底栏：全选/已选/完成 + 添加到下一首/删除。 */
@Composable
internal fun LocalMultiSelectBar(
    selectedCount: Int,
    totalCount: Int,
    onSelectAll: () -> Unit,
    onDone: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onPlayNext: () -> Unit = {},
) {
    val colors = LocalMusicColors.current
    val allSelected = totalCount > 0 && selectedCount >= totalCount
    // 多选期间壳层隐藏播放条；底栏背景与本地列表一致（页面底色）。
    com.smartisan.music.ui.components.ReportMultiSelectActive()
    // 返回先退多选，不直接退页面。
    BackHandler { onDone() }
    Column(
        modifier.fillMaxWidth().background(colors.pageBackground)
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
                com.smartisan.music.ui.online.SongSelectCheck(allSelected)
                Spacer(Modifier.width(8.dp))
                BasicText(
                    if (allSelected) "取消全选" else "全选",
                    style = TextStyle(
                        color = colors.textEmphasis,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                )
            }
            BasicText(
                "已选 $selectedCount 首",
                style = TextStyle(
                    color = colors.textTertiary,
                    fontSize = 13.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            )
            Spacer(Modifier.weight(1f))
            BasicText(
                "完成",
                Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = smartisanClick(onDone),
                ).padding(horizontal = 8.dp, vertical = 6.dp),
                style = TextStyle(
                    color = colors.playingRed,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            )
        }
        Row(Modifier.fillMaxWidth()) {
            LocalMultiAction(
                DetailIcon.Next, "添加到下一首", selectedCount > 0, onPlayNext,
                Modifier.weight(1f),
            )
            LocalMultiAction(
                DetailIcon.Trash, "删除", selectedCount > 0, onDelete,
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun LocalMultiAction(
    icon: DetailIcon,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalMusicColors.current
    val foreground = if (enabled) colors.textEmphasis else colors.textTertiary
    Column(
        modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            enabled = enabled,
            role = Role.Button,
            onClick = smartisanClick(onClick),
        ).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DetailIconGlyph(icon, foreground, Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        BasicText(
            label,
            style = TextStyle(
                color = foreground,
                fontSize = 12.sp,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
        )
    }
}

@Composable
private fun LocalSongsTab(
    sortedSongs: List<MediaItem>,
    libraryLoaded: Boolean,
    localChrome: Boolean,
    editMode: Boolean,
    selectedSongIds: Set<String>,
    displayMode: SongSortDisplayMode,
    selectedSortIndex: Int,
    onSortSelected: (Int) -> Unit,
    availableBytes: Long?,
    onStorageClick: () -> Unit,
    playback: SongPlaybackState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onSongSelectionChange: (String, Boolean) -> Unit,
    onTrackMoreClick: (MediaItem) -> Unit,
    onRequestSongDeleteConfirmation: (Set<String>, (() -> Unit)?) -> Unit,
    modifier: Modifier = Modifier,
    onLongPressSong: (MediaItem) -> Unit = {},
) {
    val browser = LocalPlaybackBrowser.current
    val scope = rememberCoroutineScope()
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val checkboxBounds = remember { mutableMapOf<String, Rect>() }
    var listOrigin by remember { mutableStateOf(Offset.Zero) }
    Column(modifier) {
        if (localChrome) {
            Row(
                Modifier.fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = smartisanClick(onStorageClick),
                    )
                    .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    "可用空间：" + (availableBytes?.let(::formatStorageBytes) ?: "…"),
                    style =
                        TextStyle(
                            color = LocalMusicColors.current.textPrimary,
                            fontSize = 13.5.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
                BasicText(
                    " ›",
                    style =
                        TextStyle(
                            color = LocalMusicColors.current.textTertiary,
                            fontSize = 15.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
            }
            Row(
                Modifier.fillMaxWidth()
                    .height(48.dp)
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            enabled = sortedSongs.isNotEmpty() && !editMode,
                            role = Role.Button,
                            onClick =
                                smartisanClick { browser.replaceQueueAndPlay(sortedSongs) },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(26.dp)
                            .clip(CircleShape)
                            .background(
                                LocalMusicColors.current.playingRed
                                    .copy(alpha = if (editMode) 0.35f else 1f)
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        DetailIconGlyph(
                            DetailIcon.Play,
                            Color.White,
                            Modifier.size(14.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    BasicText(
                        "播放全部",
                        style =
                            TextStyle(
                                color = LocalMusicColors.current.textEmphasis,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                platformStyle =
                                    PlatformTextStyle(includeFontPadding = true),
                            ),
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(6.dp))
                    BasicText(
                        "(${sortedSongs.size})",
                        style =
                            TextStyle(
                                color = LocalMusicColors.current.textTertiary,
                                fontSize = 13.sp,
                                platformStyle =
                                    PlatformTextStyle(includeFontPadding = true),
                            ),
                        maxLines = 1,
                    )
                }
                LocalSortButton(
                    selectedSortIndex = selectedSortIndex,
                    onSortSelected = onSortSelected,
                )
            }
        }
        if (sortedSongs.isEmpty()) {
            if (libraryLoaded) {
                com.smartisan.music.ui.components.SmartisanEmptyHint(
                    R.drawable.blank_song,
                    stringResource(R.string.no_song),
                    subtitle = stringResource(R.string.show_song),
                )
            }
            return@Column
        }
        // 字母条：本地页非多选时显示；歌单选歌模式（恒多选）也保留方便定位。
        val showQuickBar =
            selectedSortIndex == 0 &&
                sortedSongs.size > 30 &&
                (!editMode || !localChrome)
        Box(Modifier.fillMaxWidth().weight(1f)) {
            LazyColumn(
                Modifier.fillMaxSize()
                    .onGloballyPositioned { listOrigin = it.positionInRoot() }
                    .smartisanVerticalScrollbar(listState)
                    .smartisanSlideSelection(
                        enabled = editMode,
                        itemAt = { point ->
                            listState.layoutInfo.visibleItemsInfo
                                .firstOrNull {
                                    point.y >= it.offset && point.y < it.offset + it.size
                                }
                                ?.index
                        },
                        keyAt = { sortedSongs.getOrNull(it)?.mediaId },
                        selectedKeys = selectedSongIds,
                        onSelectionChange = onSongSelectionChange,
                        canStart = { point ->
                            val row =
                                listState.layoutInfo.visibleItemsInfo.firstOrNull {
                                    point.y >= it.offset && point.y < it.offset + it.size
                                }
                            val mediaId =
                                sortedSongs.getOrNull(row?.index ?: -1)?.mediaId
                            smartisanCheckboxHit(
                                point + listOrigin,
                                checkboxBounds[mediaId],
                                touchSlop,
                            )
                        },
                        scrollBy = { listState.scrollBy(it) },
                        edgeItemAt = { top ->
                            val visible = listState.layoutInfo.visibleItemsInfo
                            (if (top) visible.firstOrNull() else visible.lastOrNull())
                                ?.index
                        },
                    ),
                state = listState,
            ) {
                itemsIndexed(
                    sortedSongs,
                    key = { index, item -> "song:${item.mediaId}-$index" },
                    contentType = { _, _ -> "song" },
                ) { index, item ->
                        LocalSongRow(
                            item = item,
                            isCurrent = !editMode && item.mediaId == playback.mediaId,
                            isPlaying = playback.playing,
                            editMode = editMode,
                            selected = item.mediaId in selectedSongIds,
                            displayMode = displayMode,
                            endInset = if (showQuickBar) 26.dp else 0.dp,
                            onClick = {
                                if (editMode) {
                                    onSongSelectionChange(
                                        item.mediaId,
                                        item.mediaId !in selectedSongIds,
                                    )
                                } else {
                                    browser.replaceQueueAndPlay(sortedSongs, index)
                                }
                            },
                            onMoreClick = { onTrackMoreClick(item) },
                            onLongClick = if (localChrome && !editMode) {
                                { onLongPressSong(item) }
                            } else {
                                null
                            },
                            onCheckboxBoundsChanged = { bounds ->
                                if (bounds == null) checkboxBounds.remove(item.mediaId)
                                else checkboxBounds[item.mediaId] = bounds
                            },
                        )
                }
                item("footer") { LibraryFooter(R.plurals.track_count, sortedSongs.size) }
            }
            if (showQuickBar) {
                ScrollOnlyQuickBar(
                    listState = listState,
                    onLetter = { letter ->
                        // 目标字母没有歌曲时落到其后第一个字母组；再没有就到末尾，
                        // 不能点了字母毫无反应（# 组排在最后）。
                        val found = sortedSongs.indexOfFirst { item ->
                            val section = item.songSectionLetter()
                            if (letter == "#") section == "#"
                            else section != "#" && section >= letter
                        }
                        val index = if (found >= 0) found else sortedSongs.lastIndex
                        if (index >= 0) {
                            scope.launch {
                                if (index < listState.layoutInfo.totalItemsCount) {
                                    listState.scrollToItem(index)
                                }
                            }
                        }
                    },
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                )
            }
            if (localChrome && !editMode) {
                val currentIndex =
                    sortedSongs.indexOfFirst { it.mediaId == playback.mediaId }
                LocateCurrentFab(
                    listState = listState,
                    targetListIndex = currentIndex.takeIf { it >= 0 },
                    onLocate = {
                        if (currentIndex >= 0) {
                            scope.locateToListIndex(listState, currentIndex) {}
                        }
                    },
                    modifier =
                        Modifier.align(Alignment.BottomEnd)
                            .padding(
                                end = if (showQuickBar) 38.dp else 16.dp,
                                bottom = 70.dp,
                            ),
                )
            }
        }
    }
}

/** 排序图标（参考图 ≡ + 下箭头）：弹出真实排序选项，复用现有四种排序。 */
@Composable
private fun LocalSortButton(
    selectedSortIndex: Int,
    onSortSelected: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val color = LocalMusicColors.current.textPrimary
    val labels =
        listOf(
            stringResource(R.string.sort_by_song_name),
            stringResource(R.string.sort_by_song_score),
            stringResource(R.string.sort_by_song_play_time),
            stringResource(R.string.sort_by_song_update_time),
        )
    Box {
        Box(
            Modifier.size(44.dp)
                .semantics {
                    contentDescription = "排序"
                    role = Role.Button
                }
                .clip(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = smartisanClick { expanded = true },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(22.dp)) {
                val stroke = size.width * 0.08f
                listOf(0.26f, 0.46f, 0.66f).forEach { y ->
                    drawLine(
                        color,
                        Offset(size.width * 0.14f, size.height * y),
                        Offset(size.width * 0.86f, size.height * y),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                }
                drawLine(
                    color,
                    Offset(size.width * 0.36f, size.height * 0.8f),
                    Offset(size.width * 0.5f, size.height * 0.94f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color,
                    Offset(size.width * 0.64f, size.height * 0.8f),
                    Offset(size.width * 0.5f, size.height * 0.94f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }
        if (expanded) {
            Popup(
                alignment = Alignment.TopEnd,
                offset =
                    with(density) {
                        IntOffset(-4.dp.roundToPx(), 46.dp.roundToPx())
                    },
                onDismissRequest = { expanded = false },
                properties =
                    PopupProperties(
                        focusable = true,
                        dismissOnBackPress = true,
                        dismissOnClickOutside = true,
                    ),
            ) {
                Column(
                    Modifier.width(176.dp)
                        .shadow(8.dp, RoundedCornerShape(12.dp))
                        .background(
                            LocalMusicColors.current.surfaceCard,
                            RoundedCornerShape(12.dp),
                        )
                        .padding(vertical = 6.dp)
                ) {
                    labels.forEachIndexed { index, label ->
                        val selected = index == selectedSortIndex
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable(
                                    interactionSource =
                                        remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick =
                                        smartisanClick {
                                            expanded = false
                                            onSortSelected(index)
                                        },
                                )
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(
                                label,
                                Modifier.weight(1f),
                                style =
                                    TextStyle(
                                        color =
                                            if (selected)
                                                LocalMusicColors.current.playingRed
                                            else LocalMusicColors.current.textPrimary,
                                        fontSize = 14.sp,
                                        platformStyle =
                                            PlatformTextStyle(includeFontPadding = true),
                                    ),
                                maxLines = 1,
                            )
                            if (selected) {
                                DetailIconGlyph(
                                    DetailIcon.Check,
                                    LocalMusicColors.current.playingRed,
                                    Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 无封面歌曲行（参考图）：歌名一行；第二行本地文件图标 + 音质徽标 + 歌手-专辑；
 * 行尾竖三点。当前播放红字 + 均衡器。音质徽标只按真实格式字段标「无损」
 * （flac/ape/wav/aiff/alac），本地库无码率/采样率字段，不标 SQ/Hi-Res。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LocalSongRow(
    item: MediaItem,
    isCurrent: Boolean,
    isPlaying: Boolean,
    editMode: Boolean,
    selected: Boolean,
    displayMode: SongSortDisplayMode,
    endInset: Dp,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
    onCheckboxBoundsChanged: (Rect?) -> Unit = {},
    onLongClick: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val metadata = item.mediaMetadata
    val title =
        metadata.displayTitle?.toString()
            ?: metadata.title?.toString()
            ?: stringResource(R.string.unknown_song_title)
    val artist =
        metadata.artist?.toString()
            ?: metadata.subtitle?.toString()
            ?: stringResource(R.string.unknown_artist)
    val album = metadata.albumTitle?.toString()?.takeIf(String::isNotBlank)
    val secondary = if (album == null) artist else "$artist - $album"
    val red = LocalMusicColors.current.playingRed
    val checkboxProgress by
        animateFloatAsState(
            if (editMode) 1f else 0f,
            tween(200),
            label = "localSongEdit",
        )
    Row(
        Modifier.fillMaxWidth()
            .height(56.dp)
            .background(
                if (pressed) LocalMusicColors.current.surfaceRaised else Color.Transparent
            )
            .semantics { if (editMode) this.selected = selected }
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                role = if (editMode) Role.Checkbox else Role.Button,
                onClick = smartisanClick(onClick),
                onLongClick = onLongClick?.let { smartisanClick(it) },
            )
            .padding(start = 16.dp, end = 4.dp + endInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (checkboxProgress > 0f) {
            Box(
                Modifier.width(34.dp * checkboxProgress).fillMaxHeight(),
                contentAlignment = Alignment.CenterStart,
            ) {
                Image(
                    rememberSmartisanDrawablePainter(
                        R.drawable.check_box_selector,
                        checked = selected,
                    ),
                    null,
                    Modifier.graphicsLayer { alpha = checkboxProgress }
                        .smartisanCheckboxBounds(onCheckboxBoundsChanged),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    title,
                    Modifier.weight(1f, fill = false),
                    style =
                        TextStyle(
                            color =
                                if (isCurrent) red
                                else LocalMusicColors.current.textPrimary,
                            fontSize = 14.sp,
                            platformStyle =
                                PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isCurrent) {
                    Spacer(Modifier.width(8.dp))
                    PlayingEqualizer(isPlaying = isPlaying, color = red)
                }
            }
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                LocalFileGlyph(LocalMusicColors.current.textTertiary)
                item.localQualityTier()?.let { tier ->
                    Spacer(Modifier.width(5.dp))
                    QualityTierBadge(tier)
                }
                Spacer(Modifier.width(5.dp))
                BasicText(
                    secondary,
                    Modifier.weight(1f, fill = false),
                    style =
                        TextStyle(
                            color = LocalMusicColors.current.textTertiary,
                            fontSize = 11.sp,
                            platformStyle =
                                PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        when (displayMode) {
            SongSortDisplayMode.Score ->
                BasicText(
                    "★" + item.songRating().toInt(),
                    Modifier.padding(start = 8.dp),
                    style =
                        TextStyle(
                            color = LocalMusicColors.current.textTertiary,
                            fontSize = 11.sp,
                            platformStyle =
                                PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
            SongSortDisplayMode.PlayCount ->
                BasicText(
                    item.songPlayCount().toString() + " 次",
                    Modifier.padding(start = 8.dp),
                    style =
                        TextStyle(
                            color = LocalMusicColors.current.textTertiary,
                            fontSize = 11.sp,
                            platformStyle =
                                PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
            else -> Unit
        }
        if (!editMode) {
            Box(
                Modifier.size(40.dp)
                    .semantics {
                        contentDescription = "更多"
                        role = Role.Button
                    }
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = smartisanClick(onMoreClick),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                DetailIconGlyph(
                    DetailIcon.MoreVert,
                    LocalMusicColors.current.textTertiary,
                    Modifier.size(20.dp),
                )
            }
        }
    }
}

/** 本地文件小图标（参考图手机轮廓）：本地库歌曲均为本机文件，无云盘状态字段，不伪造云勾。 */
@Composable
private fun LocalFileGlyph(color: Color) {
    Canvas(Modifier.size(width = 10.dp, height = 13.dp)) {
        val stroke = Stroke(width = size.width * 0.13f)
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.08f, size.height * 0.04f),
            size = Size(size.width * 0.84f, size.height * 0.92f),
            cornerRadius = CornerRadius(size.width * 0.18f, size.width * 0.18f),
            style = stroke,
        )
        drawLine(
            color,
            Offset(size.width * 0.38f, size.height * 0.86f),
            Offset(size.width * 0.62f, size.height * 0.86f),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun QualityTierBadge(tier: String) {
    val gold = Color(0xFFC9A227)
    val color = if (tier == "SQ") gold else LocalMusicColors.current.playingRed
    Box(
        Modifier.border(0.6.dp, color, RoundedCornerShape(3.dp))
            .padding(horizontal = 3.dp, vertical = 0.5.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            tier,
            style =
                TextStyle(
                    color = color,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
            maxLines = 1,
        )
    }
}

/** 真实音质档 extra：sq=无损格式，hq=高码率有损；旧索引无损格式名也认 SQ。 */
private fun MediaItem.localQualityTier(): String? =
    when (
        mediaMetadata.extras?.getString(LocalAudioLibrary.AudioQualityBadgeExtraKey)
    ) {
        "sq", LocalAudioLibrary.AudioQualityBadgeFlac,
        LocalAudioLibrary.AudioQualityBadgeApe,
        LocalAudioLibrary.AudioQualityBadgeWav,
        LocalAudioLibrary.AudioQualityBadgeAiff,
        LocalAudioLibrary.AudioQualityBadgeAlac -> "SQ"
        "hq" -> "HQ"
        else -> null
    }

@Composable
private fun PlayingEqualizer(isPlaying: Boolean, color: Color) {
    val transition = rememberInfiniteTransition(label = "playingEqualizer")
    val bar1 by
        transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(tween(420), RepeatMode.Reverse),
            label = "eq1",
        )
    val bar2 by
        transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.3f,
            animationSpec =
                infiniteRepeatable(tween(520), RepeatMode.Reverse),
            label = "eq2",
        )
    val bar3 by
        transition.animateFloat(
            initialValue = 0.55f,
            targetValue = 0.95f,
            animationSpec =
                infiniteRepeatable(tween(360), RepeatMode.Reverse),
            label = "eq3",
        )
    val heights =
        if (isPlaying) listOf(bar1, bar2, bar3) else listOf(0.45f, 0.7f, 0.45f)
    Canvas(Modifier.size(width = 15.dp, height = 12.dp)) {
        val barWidth = size.width * 0.18f
        heights.forEachIndexed { index, fraction ->
            val barHeight = size.height * fraction.coerceIn(0.15f, 1f)
            drawRoundRect(
                color = color,
                topLeft =
                    Offset(
                        size.width * (0.08f + index * 0.34f),
                        size.height - barHeight,
                    ),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2, barWidth / 2),
            )
        }
    }
}

/**
 * 文件夹 tab：复用现有目录数据（buildDirectoryEntries，隐藏目录/无可见歌曲不显示），
 * 点开文件夹内嵌歌曲列表（同单曲行）。目录隐藏/编辑仍在「我的」hub 文件夹页。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LocalFolderTab(
    mediaItems: List<MediaItem>,
    libraryExclusions: LibraryExclusions,
    libraryLoaded: Boolean,
    target: DirectoryEntry?,
    onTargetChange: (DirectoryEntry?) -> Unit,
    playback: SongPlaybackState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onTrackMoreClick: (MediaItem) -> Unit,
    onRequestSongDeleteConfirmation: (Set<String>, (() -> Unit)?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val browser = LocalPlaybackBrowser.current
    val scope = rememberCoroutineScope()
    var folderMultiMode by remember { mutableStateOf(false) }
    var selectedFolderKeys by remember { mutableStateOf(emptySet<String>()) }
    var songMultiMode by remember { mutableStateOf(false) }
    var selectedSongIds by remember { mutableStateOf(emptySet<String>()) }
    val entries =
        remember(mediaItems, libraryExclusions) {
            filterDirectoryEntriesForDisplay(
                entries =
                    buildDirectoryEntries(
                        mediaItems = mediaItems,
                        exclusions = libraryExclusions,
                        storageLabel = "Phone Storage",
                    ),
                editMode = false,
            )
        }
    // 文件夹列表与详情共用 listState，进出详情回顶部。
    LaunchedEffect(target?.key) { if (listState.layoutInfo.totalItemsCount > 0) listState.scrollToItem(0) }
    // 目录在库刷新后消失（歌曲删空/被隐藏）时回到列表，不停在空详情。
    LaunchedEffect(entries, target) {
        if (target != null && entries.none { it.key == target.key }) {
            onTargetChange(null)
        }
    }
    if (target == null) {
        if (entries.isEmpty()) {
            Box(modifier, contentAlignment = Alignment.Center) {
                if (libraryLoaded) {
                    BasicText(
                        "暂无文件夹",
                        style =
                            TextStyle(
                                color = LocalMusicColors.current.textTertiary,
                                fontSize = 14.sp,
                                platformStyle =
                                    PlatformTextStyle(includeFontPadding = true),
                            ),
                    )
                }
            }
            return
        }
        Box(modifier) {
        LazyColumn(
            Modifier.fillMaxSize().smartisanVerticalScrollbar(listState),
            state = listState,
        ) {
            itemsIndexed(entries, key = { index, entry -> "folder:${entry.key}-$index" }) { _, entry ->
                Row(
                    Modifier.fillMaxWidth()
                        .height(58.dp)
                        .combinedClickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = smartisanClick {
                                if (folderMultiMode) {
                                    selectedFolderKeys =
                                        if (entry.key in selectedFolderKeys) {
                                            selectedFolderKeys - entry.key
                                        } else {
                                            selectedFolderKeys + entry.key
                                        }
                                } else {
                                    onTargetChange(entry)
                                }
                            },
                            onLongClick = smartisanClick {
                                if (!folderMultiMode) {
                                    folderMultiMode = true
                                    selectedFolderKeys = setOf(entry.key)
                                }
                            },
                        )
                        .padding(start = 16.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (folderMultiMode) {
                        com.smartisan.music.ui.online.SongSelectCheck(
                            entry.key in selectedFolderKeys,
                        )
                        Spacer(Modifier.width(12.dp))
                    }
                    FolderGlyph(LocalMusicColors.current.textTertiary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        BasicText(
                            entry.name,
                            style =
                                TextStyle(
                                    color = LocalMusicColors.current.textPrimary,
                                    fontSize = 14.sp,
                                    platformStyle =
                                        PlatformTextStyle(includeFontPadding = true),
                                ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(3.dp))
                        BasicText(
                            "${entry.visibleCount}首 " + entry.displayPath,
                            style =
                                TextStyle(
                                    color = LocalMusicColors.current.textTertiary,
                                    fontSize = 11.sp,
                                    platformStyle =
                                        PlatformTextStyle(includeFontPadding = true),
                                ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicText(
                        "›",
                        style =
                            TextStyle(
                                color = LocalMusicColors.current.textTertiary,
                                fontSize = 16.sp,
                                platformStyle =
                                    PlatformTextStyle(includeFontPadding = true),
                            ),
                        maxLines = 1,
                    )
                }
            }
            item("folder-footer") {
                LibraryFooter(R.plurals.hub_folders_count, entries.size)
                if (folderMultiMode) Spacer(Modifier.height(110.dp))
            }
        }
        if (folderMultiMode) {
            val selectedSongs = mediaItems.filter { item ->
                selectedFolderKeys.any { key ->
                    item.mediaId in mediaIdsInFolder(mediaItems, libraryExclusions, key)
                }
            }
            LocalMultiSelectBar(
                selectedCount = selectedSongs.size,
                totalCount = mediaItems.size,
                onSelectAll = {
                    selectedFolderKeys =
                        if (selectedFolderKeys.size >= entries.size) {
                            emptySet()
                        } else {
                            entries.map { it.key }.toSet()
                        }
                },
                onDone = {
                    folderMultiMode = false
                    selectedFolderKeys = emptySet()
                },
                onDelete = {
                    onRequestSongDeleteConfirmation(
                        selectedSongs.map { it.mediaId }.toSet(),
                        null,
                    )
                    folderMultiMode = false
                    selectedFolderKeys = emptySet()
                },
                onPlayNext = {
                    playLocalNext(browser, selectedSongs)
                    folderMultiMode = false
                    selectedFolderKeys = emptySet()
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
        }
        return
    }
    val songs =
        remember(mediaItems, libraryExclusions, target.key) {
            filterMediaItemsForDirectory(
                    mediaItems = mediaItems,
                    directoryKey = target.key,
                    exclusions = libraryExclusions,
                )
                .sortedForSongSort(0)
        }
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth()
                .height(48.dp)
                .padding(start = 16.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f)
                    .fillMaxHeight()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = songs.isNotEmpty(),
                        role = Role.Button,
                        onClick = smartisanClick { browser.replaceQueueAndPlay(songs) },
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(26.dp)
                        .clip(CircleShape)
                        .background(LocalMusicColors.current.playingRed),
                    contentAlignment = Alignment.Center,
                ) {
                    DetailIconGlyph(DetailIcon.Play, Color.White, Modifier.size(14.dp))
                }
                Spacer(Modifier.width(10.dp))
                BasicText(
                    "播放全部",
                    style =
                        TextStyle(
                            color = LocalMusicColors.current.textEmphasis,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
                Spacer(Modifier.width(6.dp))
                BasicText(
                    "(${songs.size})",
                    style =
                        TextStyle(
                            color = LocalMusicColors.current.textTertiary,
                            fontSize = 13.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
            }
            BasicText(
                target.name,
                Modifier.width(120.dp),
                style =
                    TextStyle(
                        color = LocalMusicColors.current.textTertiary,
                        fontSize = 12.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            LazyColumn(
                Modifier.fillMaxSize().smartisanVerticalScrollbar(listState),
                state = listState,
            ) {
                itemsIndexed(
                    songs,
                    key = { index, item -> "folder-song:${item.mediaId}-$index" },
                    contentType = { _, _ -> "song" },
                ) { index, item ->
                        LocalSongRow(
                            item = item,
                            isCurrent = !songMultiMode &&
                                item.mediaId == playback.mediaId,
                            isPlaying = playback.playing,
                            editMode = songMultiMode,
                            selected = item.mediaId in selectedSongIds,
                            displayMode = SongSortDisplayMode.Name,
                            endInset = 0.dp,
                            onClick = {
                                if (songMultiMode) {
                                    selectedSongIds =
                                        if (item.mediaId in selectedSongIds) {
                                            selectedSongIds - item.mediaId
                                        } else {
                                            selectedSongIds + item.mediaId
                                        }
                                } else {
                                    browser.replaceQueueAndPlay(songs, index)
                                }
                            },
                            onMoreClick = { onTrackMoreClick(item) },
                            onLongClick = if (!songMultiMode) {
                                {
                                    songMultiMode = true
                                    selectedSongIds = setOf(item.mediaId)
                                }
                            } else {
                                null
                            },
                        )
                }
                item("folder-song-footer") {
                    LibraryFooter(R.plurals.track_count, songs.size)
                }
            }
            if (songMultiMode) {
                LocalMultiSelectBar(
                    selectedCount = selectedSongIds.size,
                    totalCount = songs.size,
                    onSelectAll = {
                        selectedSongIds =
                            if (selectedSongIds.size >= songs.size) {
                                emptySet()
                            } else {
                                songs.map { it.mediaId }.toSet()
                            }
                    },
                    onDone = {
                        songMultiMode = false
                        selectedSongIds = emptySet()
                    },
                    onDelete = {
                        onRequestSongDeleteConfirmation(selectedSongIds, null)
                        songMultiMode = false
                        selectedSongIds = emptySet()
                    },
                    onPlayNext = {
                        playLocalNext(
                            browser,
                            songs.filter { it.mediaId in selectedSongIds },
                        )
                        songMultiMode = false
                        selectedSongIds = emptySet()
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
            val currentIndex = songs.indexOfFirst { it.mediaId == playback.mediaId }
            LocateCurrentFab(
                listState = listState,
                targetListIndex = currentIndex.takeIf { it >= 0 },
                onLocate = {
                    if (currentIndex >= 0) {
                        scope.locateToListIndex(listState, currentIndex) {}
                    }
                },
                modifier =
                    Modifier.align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 70.dp),
            )
        }
    }
}

private fun mediaIdsInFolder(
    mediaItems: List<MediaItem>,
    exclusions: LibraryExclusions,
    key: String,
): Set<String> =
    filterMediaItemsForDirectory(mediaItems, key, exclusions)
        .map { it.mediaId }
        .toSet()

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderGlyph(color: Color) {
    Canvas(Modifier.size(24.dp)) {
        val stroke = Stroke(width = size.width * 0.07f)
        val path =
            Path().apply {
                moveTo(size.width * 0.08f, size.height * 0.78f)
                lineTo(size.width * 0.08f, size.height * 0.28f)
                quadraticBezierTo(
                    size.width * 0.08f,
                    size.height * 0.2f,
                    size.width * 0.16f,
                    size.height * 0.2f,
                )
                lineTo(size.width * 0.4f, size.height * 0.2f)
                lineTo(size.width * 0.5f, size.height * 0.32f)
                lineTo(size.width * 0.84f, size.height * 0.32f)
                quadraticBezierTo(
                    size.width * 0.92f,
                    size.height * 0.32f,
                    size.width * 0.92f,
                    size.height * 0.4f,
                )
                lineTo(size.width * 0.92f, size.height * 0.78f)
                quadraticBezierTo(
                    size.width * 0.92f,
                    size.height * 0.86f,
                    size.width * 0.84f,
                    size.height * 0.86f,
                )
                lineTo(size.width * 0.16f, size.height * 0.86f)
                quadraticBezierTo(
                    size.width * 0.08f,
                    size.height * 0.86f,
                    size.width * 0.08f,
                    size.height * 0.78f,
                )
                close()
            }
        drawPath(path, color, style = stroke)
    }
}

/**
 * 存储与缓存页：可用/总空间为 StatFs 真实值；缓存为应用 cacheDir + externalCacheDir
 * 真实大小，清理与设置页同一口径（只删缓存文件，不动本地歌曲）。
 */
@Composable
private fun LocalStoragePage(
    songCount: Int,
    onClose: () -> Unit,
    onCacheCleared: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var availableBytes by remember { mutableStateOf<Long?>(null) }
    var totalBytes by remember { mutableStateOf<Long?>(null) }
    var cacheBytes by remember { mutableStateOf<Long?>(null) }
    var clearing by remember { mutableStateOf(false) }
    fun refresh() {
        scope.launch {
            val stats =
                withContext(Dispatchers.IO) {
                    val stat = readStorageStat()
                    Triple(
                        stat?.availableBytes,
                        stat?.totalBytes,
                        directorySizeBytes(context.cacheDir) +
                            directorySizeBytes(context.externalCacheDir),
                    )
                }
            availableBytes = stats.first
            totalBytes = stats.second
            cacheBytes = stats.third
        }
    }
    LaunchedEffect(Unit) { refresh() }
    Column(modifier.background(LocalMusicColors.current.pageBackground)) {
        Row(
            Modifier.fillMaxWidth()
                .background(LocalMusicColors.current.titleBarBackground)
                .padding(
                    top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                )
                .height(48.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LocalBackButton(onClose)
            BasicText(
                "存储与缓存",
                Modifier.padding(start = 6.dp),
                style =
                    TextStyle(
                        color = LocalMusicColors.current.textEmphasis,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
            )
        }
        Box(
            Modifier.fillMaxWidth()
                .height(0.5.dp)
                .background(LocalMusicColors.current.dividerSoft)
        )
        StorageInfoRow(
            "可用空间",
            availableBytes?.let(::formatStorageBytes) ?: "计算中…",
        )
        StorageInfoRow("总空间", totalBytes?.let(::formatStorageBytes) ?: "计算中…")
        StorageInfoRow("本地歌曲", "$songCount 首")
        StorageInfoRow(
            "应用缓存",
            when {
                clearing -> "清理中…"
                cacheBytes == null -> "计算中…"
                else -> formatStorageBytes(cacheBytes ?: 0L)
            },
        )
        Spacer(Modifier.height(20.dp))
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.clip(RoundedCornerShape(22.dp))
                    .background(
                        LocalMusicColors.current.playingRed
                            .copy(alpha = if (clearing) 0.4f else 1f)
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = !clearing,
                        role = Role.Button,
                        onClick =
                            smartisanClick {
                                clearing = true
                                scope.launch {
                                    val freed =
                                        withContext(Dispatchers.IO) {
                                            val before =
                                                directorySizeBytes(context.cacheDir) +
                                                    directorySizeBytes(
                                                        context.externalCacheDir
                                                    )
                                            context.cacheDir.listFiles()?.forEach {
                                                if (it.name != "music-cache") {
                                                    it.deleteRecursively()
                                                }
                                            }
                                            context.externalCacheDir
                                                ?.listFiles()
                                                ?.forEach { it.deleteRecursively() }
                                            before -
                                                (directorySizeBytes(context.cacheDir) +
                                                    directorySizeBytes(
                                                        context.externalCacheDir
                                                    ))
                                        }
                                    clearing = false
                                    refresh()
                                    onCacheCleared()
                                    Toast.makeText(
                                            context,
                                            "已清理 " +
                                                formatStorageBytes(
                                                    freed.coerceAtLeast(0L)
                                                ),
                                            Toast.LENGTH_SHORT,
                                        )
                                        .show()
                                }
                            },
                    )
                    .padding(horizontal = 36.dp, vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    stringResource(R.string.clear_cache),
                    style =
                        TextStyle(
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        BasicText(
            "清理缓存只删除应用缓存文件，不会删除本地歌曲。",
            Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            style =
                TextStyle(
                    color = LocalMusicColors.current.textTertiary,
                    fontSize = 12.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
        )
    }
}

@Composable
private fun StorageInfoRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            label,
            Modifier.weight(1f),
            style =
                TextStyle(
                    color = LocalMusicColors.current.textPrimary,
                    fontSize = 14.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
        )
        BasicText(
            value,
            style =
                TextStyle(
                    color = LocalMusicColors.current.textTertiary,
                    fontSize = 14.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
        )
    }
    Box(
        Modifier.fillMaxWidth()
            .padding(start = 16.dp)
            .height(0.5.dp)
            .background(LocalMusicColors.current.dividerSoft)
    )
}

private fun readStorageStat(): StatFs? =
    runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()

private fun readAvailableStorageBytes(): Long? = readStorageStat()?.availableBytes

private fun directorySizeBytes(dir: File?): Long {
    if (dir == null || !dir.exists()) return 0L
    return runCatching {
            dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }
        .getOrDefault(0L)
}

/** 参考图口径：356GB（大容量不带小数），小容量保留一位。 */
private fun formatStorageBytes(bytes: Long): String {
    val gb = bytes / 1_000_000_000.0
    return when {
        gb >= 100 -> String.format(Locale.US, "%.0fGB", gb)
        gb >= 1 -> String.format(Locale.US, "%.1fGB", gb)
        bytes >= 1_000_000 ->
            String.format(Locale.US, "%.0fMB", bytes / 1_000_000.0)
        bytes >= 1_000 -> String.format(Locale.US, "%.0fKB", bytes / 1_000.0)
        else -> "$bytes B"
    }
}
