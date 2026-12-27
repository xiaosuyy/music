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
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import com.smartisan.music.ui.library.LibraryDivider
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
                        "单曲",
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
                            onCheckboxBoundsChanged = { bounds ->
                                if (bounds == null) checkboxBounds.remove(item.mediaId)
                                else checkboxBounds[item.mediaId] = bounds
                            },
                        )
                }
                item("footer") { LibraryFooter(R.plurals.track_count, sortedSongs.size) }
            }
            if (showQuickBar) {
                SmartisanQuickBar(
                    onLetter = { letter ->
                        val index =
                            sortedSongs.indexOfFirst { it.songSectionLetter() == letter }
                        if (index >= 0) scope.launch { if (index < listState.layoutInfo.totalItemsCount) listState.scrollToItem(index) }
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
            .clickable(
                interaction,
                null,
                role = if (editMode) Role.Checkbox else Role.Button,
                onClick = smartisanClick(onClick),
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
                if (item.isLosslessLocalFile()) {
                    Spacer(Modifier.width(5.dp))
                    LosslessBadge()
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
private fun LosslessBadge() {
    val gold = Color(0xFFC9A227)
    Box(
        Modifier.border(0.6.dp, gold, RoundedCornerShape(3.dp))
            .padding(horizontal = 3.dp, vertical = 0.5.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            "无损",
            style =
                TextStyle(
                    color = gold,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
            maxLines = 1,
        )
    }
}

/** 真实格式字段（MediaStore 扩展名/MIME 解析的 qualityBadge extra）为无损格式时才标。 */
private fun MediaItem.isLosslessLocalFile(): Boolean =
    mediaMetadata.extras?.getString(LocalAudioLibrary.AudioQualityBadgeExtraKey) in
        setOf(
            LocalAudioLibrary.AudioQualityBadgeFlac,
            LocalAudioLibrary.AudioQualityBadgeApe,
            LocalAudioLibrary.AudioQualityBadgeWav,
            LocalAudioLibrary.AudioQualityBadgeAiff,
            LocalAudioLibrary.AudioQualityBadgeAlac,
        )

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
        LazyColumn(
            modifier.smartisanVerticalScrollbar(listState),
            state = listState,
        ) {
            itemsIndexed(entries, key = { index, entry -> "folder:${entry.key}-$index" }) { _, entry ->
                Row(
                    Modifier.fillMaxWidth()
                        .height(58.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = smartisanClick { onTargetChange(entry) },
                        )
                        .padding(start = 16.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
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
                LibraryDivider()
            }
            item("folder-footer") {
                LibraryFooter(R.plurals.hub_folders_count, entries.size)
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
                            isCurrent = item.mediaId == playback.mediaId,
                            isPlaying = playback.playing,
                            editMode = false,
                            selected = false,
                            displayMode = SongSortDisplayMode.Name,
                            endInset = 0.dp,
                            onClick = { browser.replaceQueueAndPlay(songs, index) },
                            onMoreClick = { onTrackMoreClick(item) },
                        )
                }
                item("folder-song-footer") {
                    LibraryFooter(R.plurals.track_count, songs.size)
                }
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
                                                it.deleteRecursively()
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
