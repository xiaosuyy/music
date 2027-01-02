package com.smartisan.music.ui.shell

import com.smartisan.music.ui.theme.LocalMusicColors

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.smartisan.music.ui.components.findActivity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.SessionResult
import com.smartisan.music.ExternalAudioLaunchRequest
import com.smartisan.music.R
import com.smartisan.music.data.favorite.FavoriteSongsRepository
import com.smartisan.music.data.library.LibraryExclusions
import com.smartisan.music.data.library.LibraryExclusionsStore
import com.smartisan.music.data.playlist.PlaylistCreateResult
import com.smartisan.music.data.online.NeteaseRepository
import com.smartisan.music.data.playlist.PlaylistRepository
import com.smartisan.music.data.settings.ArtistSettings
import com.smartisan.music.data.settings.ArtistSettingsStore
import com.smartisan.music.data.settings.LibraryDisplaySettings
import com.smartisan.music.data.settings.LibraryDisplaySettingsStore
import com.smartisan.music.data.settings.NavigationSettings
import com.smartisan.music.data.settings.NavigationSettingsStore
import com.smartisan.music.data.settings.PlaybackSettings
import com.smartisan.music.data.settings.PlaybackSettingsStore
import com.smartisan.music.data.settings.ThemeMode
import com.smartisan.music.data.settings.ThemeSettingsStore
import com.smartisan.music.data.settings.restoredDestination
import com.smartisan.music.isExternalAudioLaunchItem
import com.smartisan.music.platform.media.audioMediaItemUri
import com.smartisan.music.playback.LocalPlaybackController
import com.smartisan.music.playback.PlaybackSleepTimer
import com.smartisan.music.playback.cancelSleepTimer
import com.smartisan.music.playback.startSleepTimer
import com.smartisan.music.playback.ProvidePlaybackController
import com.smartisan.music.playback.artworkRequestKey
import com.smartisan.music.playback.await
import com.smartisan.music.playback.deduplicateQueueCandidates
import com.smartisan.music.playback.invalidateLibrary
import com.smartisan.music.playback.refreshLibrary
import com.smartisan.music.playback.removeMediaItemsByMediaIds
import com.smartisan.music.playback.withPlaybackRating
import com.smartisan.music.resolveExternalAudioArtist
import com.smartisan.music.resolveExternalAudioMediaStoreIds
import com.smartisan.music.ui.album.AlbumViewMode
import com.smartisan.music.ui.album.buildAlbumSummaries
import com.smartisan.music.ui.artist.ArtistTarget
import com.smartisan.music.ui.artist.artistNormalizedKey
import com.smartisan.music.ui.artist.ArtistTitleStack
import com.smartisan.music.ui.artist.parentTarget
import com.smartisan.music.ui.components.MediaStoreDeleteItem
import com.smartisan.music.ui.components.LocalTrackMoreSheet
import com.smartisan.music.ui.components.rememberMediaStoreDeleteCoordinator
import com.smartisan.music.ui.components.withSelection
import com.smartisan.music.ui.library.rememberLibraryMediaState
import com.smartisan.music.ui.navigation.MusicDestination
import com.smartisan.music.ui.playlist.PlaybackPlaylistPickerOverlay
import com.smartisan.music.ui.playlist.PlaylistNameDialogOverlay
import com.smartisan.music.ui.playlist.PlaylistNameDialogRequest
import com.smartisan.music.ui.search.SearchDrilldownTarget
import com.smartisan.music.ui.search.SearchOverlay
import com.smartisan.music.ui.shell.dialogs.SongDeleteConfirmOverlay
import com.smartisan.music.ui.shell.playback.PlaybackBar
import com.smartisan.music.ui.shell.playback.PlaybackBarSnapshot
import com.smartisan.music.ui.shell.playback.loadArtworkBitmap
import com.smartisan.music.ui.shell.playback.peekArtworkBitmap
import com.smartisan.music.ui.shell.playback.playbackBarSnapshot
import com.smartisan.music.ui.shell.playback.toExternalAudioMediaItem
import com.smartisan.music.ui.shell.tabs.MusicBottomBar
import com.smartisan.music.ui.shell.tabs.MusicTabContent
import com.smartisan.music.ui.playback.PlaybackQueueLayer
import com.smartisan.music.ui.playback.resolveQueueTrackIndex
import com.smartisan.music.ui.playback.seekToNextAndPlay
import com.smartisan.music.ui.playback.seekToPreviousAndPlay
import com.smartisan.music.ui.playback.seekToQueueTrack
import com.smartisan.music.ui.playback.PlaybackSleepTimerDialog
import com.smartisan.music.ui.playback.intelligenceAvailable
import com.smartisan.music.ui.playback.launchIntelligenceMode
import com.smartisan.music.ui.playback.toPlaybackQueueSnapshot
import com.smartisan.music.ui.settings.SettingsSecondaryPage
import com.smartisan.music.ui.shell.titlebar.MainTitleBar
import com.smartisan.music.ui.shell.titlebar.TitleBarShadow
import com.smartisan.music.ui.shell.titlebar.TitleBarTransition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class TrackActionSource {
    Library,
    Loved,
    Playlist,
}

@Composable
fun MusicAppShell(
    modifier: Modifier = Modifier,
    playbackLaunchRequest: Int = 0,
    externalAudioLaunchRequest: ExternalAudioLaunchRequest? = null,
    onExternalAudioLaunchConsumed: (Int) -> Unit = {},
    onStartupReady: () -> Unit = {},
    onThemeModeChange: (ThemeMode) -> Unit = {},
) {
    ProvidePlaybackController {
        MusicAppShellContent(
            playbackLaunchRequest = playbackLaunchRequest,
            externalAudioLaunchRequest = externalAudioLaunchRequest,
            onExternalAudioLaunchConsumed = onExternalAudioLaunchConsumed,
            onStartupReady = onStartupReady,
            onThemeModeChange = onThemeModeChange,
            modifier = modifier,
        )
    }
}

@Composable
private fun MusicAppShellContent(
    playbackLaunchRequest: Int,
    externalAudioLaunchRequest: ExternalAudioLaunchRequest?,
    onExternalAudioLaunchConsumed: (Int) -> Unit,
    onStartupReady: () -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val controller = LocalPlaybackController.current
    val scope = rememberCoroutineScope()
    val favoriteRepository =
        remember(context.applicationContext) {
            FavoriteSongsRepository.getInstance(context.applicationContext)
        }
    val playlistRepository =
        remember(context.applicationContext) {
            PlaylistRepository.getInstance(context.applicationContext)
        }
    val libraryExclusionsStore =
        remember(context.applicationContext) {
            LibraryExclusionsStore(context.applicationContext)
        }
    val playbackSettingsStore =
        remember(context.applicationContext) {
            PlaybackSettingsStore(context.applicationContext)
        }
    val artistSettingsStore =
        remember(context.applicationContext) {
            ArtistSettingsStore(context.applicationContext)
        }
    val libraryDisplaySettingsStore =
        remember(context.applicationContext) {
            LibraryDisplaySettingsStore(context.applicationContext)
        }
    val navigationSettingsStore =
        remember(context.applicationContext) {
            NavigationSettingsStore(context.applicationContext)
        }
    val themeSettingsStore =
        remember(context.applicationContext) {
            ThemeSettingsStore(context.applicationContext)
        }
    val favoriteIds by favoriteRepository.observeFavoriteIds().collectAsState(initial = emptySet())
    val libraryExclusions by
        libraryExclusionsStore.exclusions.collectAsState(initial = LibraryExclusions())
    val playbackSettings by
        playbackSettingsStore.settings.collectAsState(initial = PlaybackSettings())
    val artistSettings by artistSettingsStore.settings.collectAsState(initial = ArtistSettings())
    val libraryDisplaySettings by
        libraryDisplaySettingsStore.settings.collectAsState(initial = LibraryDisplaySettings())
    val persistedNavigationSettings: NavigationSettings? by
        navigationSettingsStore.settings.collectAsState(initial = null)
    val navigationSettings = persistedNavigationSettings ?: NavigationSettings()
    var themeMode by remember(themeSettingsStore) { mutableStateOf(themeSettingsStore.currentMode()) }
    val albumViewMode = libraryDisplaySettings.albumViewMode
    val artistAlbumViewMode = libraryDisplaySettings.artistAlbumViewMode
    val unknownSongTitle = stringResource(R.string.unknown_song_title)
    val favoriteRecords by
        favoriteRepository.observeFavorites().collectAsState(initial = emptyList())
    val playlists by playlistRepository.playlists.collectAsState(initial = emptyList())
    var playbackVisible by remember { mutableStateOf(false) }
    var shellQueueVisible by remember { mutableStateOf(false) }
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchDrilldownTarget by remember { mutableStateOf<SearchDrilldownTarget?>(null) }
    var currentDestination by remember { mutableStateOf(MusicDestination.Online) }
    var presentedFromMore by remember { mutableStateOf(false) }
    var playlistAddModeActive by remember { mutableStateOf(false) }
    var drawerVisible by remember { mutableStateOf(false) }
    var settingsVisible by remember { mutableStateOf(false) }
    var onlineSecondary by remember { mutableStateOf(false) }
    var settingsSecondaryPage by remember { mutableStateOf<SettingsSecondaryPage?>(null) }
    var settingsDirectEntry by remember { mutableStateOf(false) }
    var sleepTimerDialogVisible by remember { mutableStateOf(false) }
    var requestedHomeTab by remember { mutableStateOf<Int?>(null) }
    // 本地音乐页入口指定二级 tab（单曲/文件夹），nonce 保证重复点同一入口也生效。
    var requestedLocalTab by remember { mutableStateOf<MusicDestination?>(null) }
    var requestedLocalTabNonce by remember { mutableIntStateOf(0) }
    var navigationLayoutInitialized by remember { mutableStateOf(false) }
    var navigationStateRestored by remember { mutableStateOf(false) }

    // 固定两栏：首页（在线）/ 我的（本地 hub）。旧自定义布局数据保留在 store
    // 里但不再驱动 UI；歌单加歌是页内全屏选择层，不再临时塞底栏项。
    val bottomDestinations = MusicDestination.fixedBottomDestinations
    val overflowDestinations = MusicDestination.localHubDestinations
    val neteaseSession by NeteaseRepository.session.collectAsState()
    val sleepTimerState by PlaybackSleepTimer.state.collectAsState()
    LaunchedEffect(context) { NeteaseRepository.initialize(context) }
    LaunchedEffect(drawerVisible, sleepTimerDialogVisible) {
        if (drawerVisible || sleepTimerDialogVisible) PlaybackSleepTimer.refresh()
    }
    fun openSettings(secondary: SettingsSecondaryPage?) {
        drawerVisible = false
        settingsSecondaryPage = secondary
        // 直达二级页（侧边栏音源/音效/图标、快捷入口）：返回回原处，不进设置根页。
        settingsDirectEntry = secondary != null
        settingsVisible = true
    }

    // 本地音乐页统一入口：快捷入口「本地」、抽屉汇总卡/文件夹、「我的」hub
    // 本地歌曲都打开新版式本地页，tab 由入口指定（单曲/文件夹）。
    fun openLocalMusic(tab: MusicDestination) {
        requestedLocalTab = tab
        requestedLocalTabNonce += 1
        presentedFromMore = true
        currentDestination = MusicDestination.Songs
    }

    // 云端「我的」快捷入口里需要外壳执行的真实入口（本地/搜索/设置等）。
    fun onMineShortcutAction(
        action: com.smartisan.music.ui.online.MineShortcutAction,
    ) {
        when (action) {
            com.smartisan.music.ui.online.MineShortcutAction.Local ->
                openLocalMusic(MusicDestination.Songs)
            com.smartisan.music.ui.online.MineShortcutAction.LocalPlaylists -> {
                presentedFromMore = true
                currentDestination = MusicDestination.Playlist
            }
            com.smartisan.music.ui.online.MineShortcutAction.LocalSearch -> {
                searchQuery = ""
                searchDrilldownTarget = null
                searchVisible = true
            }
            com.smartisan.music.ui.online.MineShortcutAction.AudioSource ->
                openSettings(SettingsSecondaryPage.AudioSource)
            com.smartisan.music.ui.online.MineShortcutAction.AudioFx ->
                openSettings(SettingsSecondaryPage.AudioFx)
            com.smartisan.music.ui.online.MineShortcutAction.SleepTimer ->
                sleepTimerDialogVisible = true
            com.smartisan.music.ui.online.MineShortcutAction.Settings ->
                openSettings(null)
            else -> Unit
        }
    }

    // 冷启动恢复只映射到首页或「我的」hub，不直接钻进本地二级页。
    LaunchedEffect(persistedNavigationSettings) {
        val persisted = persistedNavigationSettings
        if (persisted == null || navigationLayoutInitialized) {
            return@LaunchedEffect
        }
        navigationLayoutInitialized = true
        val (restoredDestination, restoredFromMore) = persisted.restoredDestination()
        currentDestination = restoredDestination
        presentedFromMore = restoredFromMore
        navigationStateRestored = true
    }

    LaunchedEffect(currentDestination, presentedFromMore, navigationStateRestored) {
        if (navigationStateRestored) {
            navigationSettingsStore.setLastDestination(currentDestination, presentedFromMore)
        }
    }
    var songsEditMode by remember { mutableStateOf(false) }
    var selectedSongIds by remember { mutableStateOf(emptySet<String>()) }
    var albumEditMode by remember { mutableStateOf(false) }
    var selectedAlbumIds by remember { mutableStateOf(emptySet<String>()) }
    var selectedAlbumId by remember { mutableStateOf<String?>(null) }
    var selectedAlbumTitle by remember { mutableStateOf<String?>(null) }
    var selectedArtistTarget by remember { mutableStateOf<ArtistTarget?>(null) }
    var libraryRefreshVersion by remember { mutableStateOf(0) }
    var libraryRefreshing by remember { mutableStateOf(false) }
    var showSongDeleteConfirm by remember { mutableStateOf(false) }
    var pendingSongDeleteMediaIds by remember { mutableStateOf(emptySet<String>()) }
    var pendingSongDeleteDismissAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingPlaylistPickerMediaItems by remember { mutableStateOf<List<MediaItem>?>(null) }
    var pendingTrackActionItem by remember { mutableStateOf<MediaItem?>(null) }
    var pendingTrackActionSource by remember { mutableStateOf(TrackActionSource.Library) }
    var playbackPlaylistCreateRequest by remember {
        mutableStateOf<PlaylistNameDialogRequest.Create?>(null)
    }
    var ratingOverrides by remember { mutableStateOf(emptyMap<String, Int>()) }
    var snapshot by
        remember(controller) {
            mutableStateOf(controller.playbackBarSnapshot())
        }
    var playbackBarContentSnapshot by
        remember(controller) {
            mutableStateOf(snapshot)
        }
    val library = rememberLibraryMediaState(libraryRefreshVersion = libraryRefreshVersion)
    val libraryItems =
        remember(library.items, ratingOverrides) {
            library.items.withRatingOverrides(ratingOverrides)
        }
    val currentOnStartupReady by rememberUpdatedState(onStartupReady)
    LaunchedEffect(navigationStateRestored, library.loaded, controller) {
        if (!navigationStateRestored || !library.loaded || controller == null) {
            return@LaunchedEffect
        }
        // 资料库状态发布后再隐藏两个布局帧，让标题栏、专辑网格和首屏封面开始绑定。
        withFrameNanos {}
        withFrameNanos {}
        currentOnStartupReady()
    }
    val playbackBarMediaItem = playbackBarContentSnapshot.mediaItem
    val artworkRequestKey = playbackBarMediaItem?.artworkRequestKey()
    val artworkBitmap by
        produceState<Bitmap?>(
            initialValue = playbackBarMediaItem?.let(::peekArtworkBitmap),
            artworkRequestKey,
        ) {
            val mediaItem = playbackBarContentSnapshot.mediaItem
            if (mediaItem == null) {
                value = null
                return@produceState
            }
            value = peekArtworkBitmap(mediaItem) ?: value
            value = loadArtworkBitmap(context.applicationContext, mediaItem)
        }
    // 播放键进度环：播放中每 500ms 刷新位置。
    LaunchedEffect(controller, snapshot.isPlaying) {
        val player = controller ?: return@LaunchedEffect
        while (snapshot.isPlaying) {
            delay(500)
            val next = player.playbackBarSnapshot()
            snapshot = next
            if (next.mediaItem != null) playbackBarContentSnapshot = next
        }
    }
    val multiSelectCount by com.smartisan.music.ui.components
        .MultiSelectVisibility.activeCount.collectAsState()
    // 多选时播放条消失（多选底栏独占底部），退出多选恢复。
    val playbackBarRequestedVisible =
        snapshot.mediaItem != null && multiSelectCount == 0
    // 胶囊高 42dp，容器 50dp：胶囊下沿距底栏/导航安全区约 4dp，
    // 贴近底栏不留间隙（官方图），圆形封面 48dp 上下探出。
    val playbackBarHeight = 56.dp
    var playbackBarComposed by remember { mutableStateOf(false) }
    val openSearchOverlay = {
        searchQuery = ""
        searchDrilldownTarget = null
        searchVisible = true
    }
    fun openCurrentSearch() {
        openSearchOverlay()
    }
    val closeSearchOverlay = {
        searchVisible = false
        searchDrilldownTarget = null
    }

    fun closeAlbumDetail() {
        selectedAlbumId = null
        selectedAlbumTitle = null
    }

    fun closeArtistDetail() {
        selectedArtistTarget = selectedArtistTarget?.parentTarget()
    }

    fun returnToMore() {
        presentedFromMore = false
        currentDestination = MusicDestination.More
    }

    DisposableEffect(controller) {
        if (controller == null) {
            snapshot = PlaybackBarSnapshot()
            return@DisposableEffect onDispose {}
        }
        val listener =
            object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    val nextSnapshot = player.playbackBarSnapshot()
                    snapshot = nextSnapshot
                    if (nextSnapshot.mediaItem != null) {
                        playbackBarContentSnapshot = nextSnapshot
                    }
                }
            }
        controller.addListener(listener)
        val initialSnapshot = controller.playbackBarSnapshot()
        snapshot = initialSnapshot
        if (initialSnapshot.mediaItem != null) {
            playbackBarContentSnapshot = initialSnapshot
        }
        onDispose {
            controller.removeListener(listener)
        }
    }

    LaunchedEffect(playbackBarRequestedVisible) {
        if (playbackBarRequestedVisible) {
            playbackBarComposed = true
        }
    }

    fun cleanupDeletedSongs(mediaIds: Set<String>, hideFromLibrary: Boolean) {
        if (mediaIds.isEmpty()) {
            return
        }
        controller.removeMediaItemsByMediaIds(mediaIds)
        scope.launch {
            if (hideFromLibrary) {
                libraryExclusionsStore.hideMediaIds(mediaIds)
            }
            favoriteRepository.removeAll(mediaIds)
            playlistRepository.removeMediaIdsFromAll(mediaIds)
            runCatching {
                controller?.invalidateLibrary()?.await(context)
            }
            libraryRefreshVersion += 1
        }
    }

    fun reclaimHiddenMediaIds(mediaIds: Set<String>) {
        if (mediaIds.isEmpty()) {
            return
        }
        controller.removeMediaItemsByMediaIds(mediaIds)
    }

    fun enqueueResolvedMediaItems(items: List<MediaItem>) {
        if (items.isEmpty()) {
            return
        }
        if (controller?.repeatMode == Player.REPEAT_MODE_ONE) {
            Toast.makeText(context, R.string.can_not_add_to_queue_single_repeat, Toast.LENGTH_SHORT)
                .show()
        } else {
            val deduplicatedItems = controller?.deduplicateQueueCandidates(items).orEmpty()
            if (deduplicatedItems.isNotEmpty()) {
                controller?.addMediaItems(deduplicatedItems)
                Toast.makeText(context, R.string.add_to_queue_success, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun enqueueMediaItems(items: List<MediaItem>) {
        enqueueResolvedMediaItems(items)
    }

    fun requestAddToPlaylist(items: List<MediaItem>) {
        val candidates = items.filter { item ->
            item.mediaId.isNotBlank() && !item.isExternalAudioLaunchItem()
        }
        if (candidates.isNotEmpty()) {
            pendingPlaylistPickerMediaItems = candidates
        }
    }

    fun toggleFavorite(mediaItem: MediaItem) {
        if (mediaItem.isExternalAudioLaunchItem()) {
            return
        }
        val mediaId = mediaItem.mediaId.takeIf(String::isNotBlank) ?: return
        scope.launch {
            favoriteRepository.toggle(mediaId)
        }
    }

    fun showTrackActions(
        item: MediaItem,
        source: TrackActionSource,
    ) {
        if (item.mediaId.isBlank()) {
            return
        }
        pendingTrackActionItem = item
        pendingTrackActionSource = source
    }

    fun dismissTrackActions() {
        pendingTrackActionItem = null
    }

    fun dismissSongDeleteConfirmation() {
        val dismissAction = pendingSongDeleteDismissAction
        showSongDeleteConfirm = false
        pendingSongDeleteMediaIds = emptySet()
        pendingSongDeleteDismissAction = null
        dismissAction?.invoke()
    }

    fun requestSongDeleteConfirmation(
        mediaIds: Set<String>,
        onDismiss: (() -> Unit)? = null,
    ) {
        if (mediaIds.isEmpty()) {
            return
        }
        pendingSongDeleteMediaIds = mediaIds
        pendingSongDeleteDismissAction = onDismiss
        showSongDeleteConfirm = true
    }

    fun removeFavoriteMediaIds(mediaIds: Set<String>) {
        if (mediaIds.isEmpty()) {
            return
        }
        scope.launch {
            if (mediaIds.size == 1) {
                favoriteRepository.remove(mediaIds.first())
            } else {
                favoriteRepository.removeAll(mediaIds)
            }
        }
    }

    fun refreshLibrary() {
        if (libraryRefreshing) {
            return
        }
        val playbackController = controller
        if (playbackController == null) {
            Toast.makeText(context, R.string.library_refresh_failed, Toast.LENGTH_SHORT).show()
            return
        }
        libraryRefreshing = true
        scope.launch {
            val result = runCatching {
                playbackController.refreshLibrary().await(context)
            }
                .getOrNull()
            libraryRefreshing = false
            if (result?.resultCode == SessionResult.RESULT_SUCCESS) {
                libraryRefreshVersion += 1
                Toast.makeText(context, R.string.library_refresh_success, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, R.string.library_refresh_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val deleteCoordinator =
        rememberMediaStoreDeleteCoordinator(
            onDeleted = { mediaIds ->
                cleanupDeletedSongs(mediaIds, hideFromLibrary = false)
            },
            onNotDeleted = {
                Toast.makeText(context, R.string.playback_delete_failed, Toast.LENGTH_SHORT).show()
            },
        )

    fun requestSystemDeleteMediaIds(mediaIds: Set<String>) {
        if (mediaIds.isEmpty()) {
            return
        }
        val deleteItems = mediaIds.mapNotNull { mediaId ->
            val mediaStoreId = mediaId.trim().toLongOrNull() ?: return@mapNotNull null
            MediaStoreDeleteItem(
                mediaId = mediaId,
                uri = audioMediaItemUri(mediaStoreId),
            )
        }
        val deleteItemIds = deleteItems.mapTo(linkedSetOf(), MediaStoreDeleteItem::mediaId)
        val invalidMediaIds = mediaIds - deleteItemIds
        if (invalidMediaIds.isNotEmpty()) {
            cleanupDeletedSongs(invalidMediaIds, hideFromLibrary = true)
        }
        if (deleteItems.isEmpty()) {
            return
        }
        deleteCoordinator.delete(deleteItems)
    }

    LaunchedEffect(playbackLaunchRequest) {
        if (playbackLaunchRequest > 0) {
            playbackVisible = true
        }
    }

    // 心动模式起播：自动打开播放详情页（队列弹层一并收起）。
    LaunchedEffect(Unit) {
        com.smartisan.music.ui.playback.PlaybackOpenSignal.requests.collect {
            shellQueueVisible = false
            playbackVisible = true
        }
    }

    LaunchedEffect(currentDestination) {
        if (currentDestination != MusicDestination.Songs) {
            songsEditMode = false
            selectedSongIds = emptySet()
            showSongDeleteConfirm = false
            pendingSongDeleteMediaIds = emptySet()
        }
        if (currentDestination != MusicDestination.Album) {
            albumEditMode = false
            selectedAlbumIds = emptySet()
            selectedAlbumId = null
            selectedAlbumTitle = null
        }
        if (currentDestination != MusicDestination.Artist) {
            selectedArtistTarget = null
        }
        if (currentDestination != MusicDestination.Playlist) {
            playlistAddModeActive = false
        }
        dismissTrackActions()
    }

    BackHandler(enabled = currentDestination == MusicDestination.Album && selectedAlbumId != null) {
        closeAlbumDetail()
    }

    val selectedArtistParentTarget = selectedArtistTarget?.parentTarget()
    BackHandler(
        enabled =
            currentDestination == MusicDestination.Artist &&
                selectedArtistTarget != null &&
                selectedArtistParentTarget == null
    ) {
        closeArtistDetail()
    }

    BackHandler(
        enabled =
            presentedFromMore &&
                when (currentDestination) {
                    // 本地音乐页自带返回处理（存储页/多选/歌手专辑文件夹详情优先）。
                    MusicDestination.Songs -> false
                    MusicDestination.Album -> selectedAlbumId == null && !albumEditMode
                    MusicDestination.Artist -> selectedArtistTarget == null
                    else -> false
                }
    ) {
        returnToMore()
    }
    BackHandler(
        enabled =
            currentDestination == MusicDestination.Artist &&
                selectedArtistTarget != null &&
                selectedArtistParentTarget != null
    ) {
        closeArtistDetail()
    }

    LaunchedEffect(externalAudioLaunchRequest, controller) {
        val request = externalAudioLaunchRequest ?: return@LaunchedEffect
        playbackVisible = true
        val playbackController = controller ?: return@LaunchedEffect
        val (artist, mediaStoreIds) =
            withContext(Dispatchers.IO) {
                request.resolveExternalAudioArtist(context.applicationContext) to
                    request.resolveExternalAudioMediaStoreIds(context.applicationContext)
            }
        val mediaItem =
            request.toExternalAudioMediaItem(
                fallbackTitle = unknownSongTitle,
                artist = artist,
                mediaStoreId = mediaStoreIds.mediaStoreId,
                albumId = mediaStoreIds.albumId,
            )
        playbackController.setMediaItem(mediaItem)
        playbackController.prepare()
        playbackController.play()
        onExternalAudioLaunchConsumed(request.requestId)
    }

    val bottomNavigationHeight =
        51.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // 二级页隐藏底栏只留播放条；一级页（首页/我的）底栏+播放条都在。
    val hideBottomBar =
        presentedFromMore || settingsVisible || searchVisible || onlineSecondary ||
            (currentDestination != MusicDestination.Online &&
                currentDestination != MusicDestination.More)
    val realTabContentBottomMargin by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (hideBottomBar) 0.dp else bottomNavigationHeight,
        animationSpec = tween(280),
        label = "bottom margin",
    )
    // 二级页播放条总高含导航栏 inset，内容/多选底栏避让必须同高，
    // 否则底栏动作行会被播放条盖住一截。
    val playbackBarOverlayHeight =
        if (playbackBarComposed && multiSelectCount == 0) {
            playbackBarHeight +
                if (hideBottomBar) {
                    WindowInsets.navigationBars.asPaddingValues()
                        .calculateBottomPadding()
                } else {
                    0.dp
                }
        } else {
            0.dp
        }
    val hideBottomChrome = hideBottomBar
    // 播放条底部 inset 随底栏显隐动画，避免二级页切换时高度突跳。
    val animatedBarBottomInset by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (hideBottomBar) {
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        } else {
            0.dp
        },
        animationSpec = tween(
            280,
            easing = androidx.compose.animation.core.FastOutSlowInEasing,
        ),
        label = "playback bar bottom inset",
    )

    // 状态栏/导航栏图标随页面走：沉浸深色头（我的 hub/播放页）浅图标，
    // 浅色首页/设置/本地页深图标，深色模式全程浅图标。歌单/歌手详情在页内
    // 用 LightStatusBarIcons 覆盖。
    val darkTheme = LocalMusicColors.current.isDark
    val shellView = LocalView.current
    val lightStatusBarIcons =
        !darkTheme &&
            !playbackVisible &&
            (settingsVisible ||
                drawerVisible ||
                searchVisible ||
                presentedFromMore ||
                currentDestination == MusicDestination.Online)
    LaunchedEffect(lightStatusBarIcons, darkTheme, playbackVisible, settingsVisible) {
        val window = shellView.context.findActivity()?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, shellView)
        controller.isAppearanceLightStatusBars = lightStatusBarIcons
        controller.isAppearanceLightNavigationBars = !darkTheme && !playbackVisible
    }

    // 外壳底色走语义色跟手动主题：旧 account_background 位图按系统夜间取图，
    // 手动浅色+系统深色时会在胶囊后露出一层深色条。
    Box(modifier = modifier.fillMaxSize().background(LocalMusicColors.current.pageBackground)) {
        val titleContentHeight = dimensionResource(R.dimen.title_bar_height)
        val titleShadowHeight = dimensionResource(R.dimen.title_bar_shadow_height)
        val titleAreaHeight =
            WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + titleContentHeight
        val destinationSurface: @Composable (MusicDestination, Boolean) -> Unit =
            { destination, fromMore ->
                Box(
                    modifier =
                        Modifier.fillMaxSize()
                            .padding(
                                bottom = realTabContentBottomMargin
                            )
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        val titleBarContent:
                            @Composable
                            (String?, ArtistTarget?, Modifier) -> Unit =
                            { albumDetailTitle, artistTarget, titleModifier ->
                                MainTitleBar(
                                    destination = destination,
                                    songsEditMode =
                                        destination == MusicDestination.Songs && songsEditMode,
                                    selectedSongCount = selectedSongIds.size,
                                    albumEditMode =
                                        destination == MusicDestination.Album && albumEditMode,
                                    selectedAlbumCount = selectedAlbumIds.size,
                                    albumDetailTitle = albumDetailTitle,
                                    albumViewMode = albumViewMode,
                                    artistTarget = artistTarget,
                                    artistAlbumViewMode = artistAlbumViewMode,
                                    onEnterSongsEditMode = {
                                        songsEditMode = true
                                        selectedSongIds = emptySet()
                                    },
                                    onExitSongsEditMode = {
                                        songsEditMode = false
                                        selectedSongIds = emptySet()
                                        showSongDeleteConfirm = false
                                    },
                                    onRequestDeleteSelected = {
                                        if (selectedSongIds.isNotEmpty()) {
                                            requestSongDeleteConfirmation(selectedSongIds)
                                        }
                                    },
                                    onEnterAlbumEditMode = {
                                        albumEditMode = true
                                        selectedAlbumIds = emptySet()
                                    },
                                    onExitAlbumEditMode = {
                                        albumEditMode = false
                                        selectedAlbumIds = emptySet()
                                    },
                                    onToggleAlbumViewMode = {
                                        val nextMode =
                                            if (albumViewMode == AlbumViewMode.List) {
                                                AlbumViewMode.Tile
                                            } else {
                                                AlbumViewMode.List
                                            }
                                        scope.launch {
                                            libraryDisplaySettingsStore.setAlbumViewMode(nextMode)
                                        }
                                    },
                                    onAlbumDetailBack = {
                                        closeAlbumDetail()
                                    },
                                    onArtistBack = {
                                        closeArtistDetail()
                                    },
                                    onToggleArtistAlbumViewMode = {
                                        val nextMode =
                                            if (artistAlbumViewMode == AlbumViewMode.List) {
                                                AlbumViewMode.Tile
                                            } else {
                                                AlbumViewMode.List
                                            }
                                        scope.launch {
                                            libraryDisplaySettingsStore.setArtistAlbumViewMode(
                                                nextMode
                                            )
                                        }
                                    },
                                    onRootBack = ::returnToMore.takeIf { fromMore },
                                    onSearchClick = ::openCurrentSearch,
                                    modifier = titleModifier,
                                )
                            }
                        if (destination !in DestinationsWithOwnedTitleBar) {
                            when (destination) {
                                MusicDestination.Album ->
                                    TitleBarTransition(
                                        secondaryKey = selectedAlbumTitle,
                                        modifier = Modifier.fillMaxWidth().height(titleAreaHeight),
                                        label = "album title transition",
                                        primaryContent = {
                                            titleBarContent(null, null, Modifier.fillMaxSize())
                                        },
                                        secondaryContent = { detailTitle ->
                                            titleBarContent(
                                                detailTitle,
                                                null,
                                                Modifier.fillMaxSize(),
                                            )
                                        },
                                    )
                                MusicDestination.Artist ->
                                    if (selectedArtistTarget is ArtistTarget.Albums) {
                                        // 歌手详情沉浸头部自带返回/搜索，不叠外层标题栏。
                                    } else ArtistTitleStack(
                                        selectedTarget = selectedArtistTarget,
                                        modifier = Modifier.fillMaxWidth().height(titleAreaHeight),
                                    ) { artistTarget, titleModifier ->
                                        titleBarContent(null, artistTarget, titleModifier)
                                    }
                                else -> titleBarContent(null, null, Modifier.fillMaxWidth())
                            }
                        }
                        MusicTabContent(
                            destination = destination,
                            presentedFromMore = fromMore,
                            overflowDestinations = overflowDestinations,
                            mediaItems = libraryItems,
                            favoriteRecords = favoriteRecords,
                            libraryLoaded = library.loaded,
                            songsEditMode = destination == MusicDestination.Songs && songsEditMode,
                            selectedSongIds = selectedSongIds,
                            albumViewMode = albumViewMode,
                            albumEditMode = destination == MusicDestination.Album && albumEditMode,
                            selectedAlbumId = selectedAlbumId,
                            selectedAlbumIds = selectedAlbumIds,
                            artistAlbumViewMode = artistAlbumViewMode,
                            selectedArtistTarget = selectedArtistTarget,
                            playbackBarOverlayHeight =
                                playbackBarOverlayHeight,
                            hiddenMediaIds = libraryExclusions.hiddenMediaIds,
                            libraryRefreshVersion = libraryRefreshVersion,
                            libraryRefreshing = libraryRefreshing,
                            artistSettings = artistSettings,
                            onRefreshLibrary = ::refreshLibrary,
                            onRequestAddToPlaylist = ::requestAddToPlaylist,
                            onRequestAddToQueue = ::enqueueMediaItems,
                            onScratchEnabledChange = { enabled ->
                                scope.launch {
                                    playbackSettingsStore.setScratchEnabled(enabled)
                                }
                            },
                            onHidePlayerAxisEnabledChange = { enabled ->
                                scope.launch {
                                    playbackSettingsStore.setHidePlayerAxisEnabled(enabled)
                                }
                            },
                            onPopcornSoundEnabledChange = { enabled ->
                                scope.launch {
                                    playbackSettingsStore.setPopcornSoundEnabled(enabled)
                                }
                            },
                            onAudioFxEnabledChange = { enabled ->
                                scope.launch {
                                    playbackSettingsStore.setAudioFxEnabled(enabled)
                                }
                            },
                            onAudioFxPresetChange = { preset ->
                                scope.launch {
                                    playbackSettingsStore.setAudioFxPreset(preset)
                                }
                            },
                            onAudioFxCustomGainDbPointsChange = { gains ->
                                scope.launch {
                                    playbackSettingsStore.setAudioFxCustomGainDbPoints(gains)
                                }
                            },
                            onArtistSeparatorsChange = { separators ->
                                scope.launch {
                                    artistSettingsStore.setSeparators(separators)
                                }
                                selectedArtistTarget = null
                                searchDrilldownTarget = null
                            },
                            playlistCount = playlists.size,
                            libraryExclusions = libraryExclusions,
                            onMenuClick = { drawerVisible = true },
                            requestedHomeTab = requestedHomeTab,
                            onRequestedHomeTabConsumed = { requestedHomeTab = null },
                            onOverflowDestinationSelected = { destination ->
                                if (destination == MusicDestination.Songs) {
                                    openLocalMusic(MusicDestination.Songs)
                                } else {
                                    presentedFromMore = true
                                    currentDestination = destination
                                }
                            },
                            onReturnToMore = ::returnToMore,
                            onMediaIdsHidden = ::reclaimHiddenMediaIds,
                            onRequestDeleteMediaIds = ::requestSystemDeleteMediaIds,
                            onRequestSongDeleteConfirmation = { mediaIds, onDismiss ->
                                requestSongDeleteConfirmation(mediaIds, onDismiss)
                            },
                            onLibraryTrackMoreClick = { item ->
                                showTrackActions(item, TrackActionSource.Library)
                            },
                            onLovedSongsTrackMoreClick = { item ->
                                showTrackActions(item, TrackActionSource.Loved)
                            },
                            onPlaylistTrackMoreClick = { item ->
                                showTrackActions(item, TrackActionSource.Playlist)
                            },
                            onRemoveFavoriteMediaIds = ::removeFavoriteMediaIds,
                            onSongSelectionChange = { mediaId, selected ->
                                selectedSongIds = selectedSongIds.withSelection(mediaId, selected)
                            },
                            onAlbumSelectionChange = { albumId, selected ->
                                selectedAlbumIds = selectedAlbumIds.withSelection(albumId, selected)
                            },
                            onAlbumSelected = { albumId, albumTitle ->
                                albumEditMode = false
                                selectedAlbumIds = emptySet()
                                selectedAlbumId = albumId
                                selectedAlbumTitle = albumTitle
                            },
                            onArtistTargetChanged = { target ->
                                selectedArtistTarget = target
                            },
                            onPlaylistAddModeActiveChanged = { active ->
                                playlistAddModeActive = active
                            },
                            onSearchClick = ::openCurrentSearch,
                            onShortcutAction = ::onMineShortcutAction,
                            onOpenWebDavSettings = {
                                openSettings(SettingsSecondaryPage.WebDav)
                            },
                            onOnlineSecondaryChanged = { onlineSecondary = it },
                            requestedLocalTab = requestedLocalTab,
                            requestedLocalTabNonce = requestedLocalTabNonce,
                            onEnterSongsEditMode = {
                                songsEditMode = true
                                selectedSongIds = emptySet()
                            },
                            onExitSongsEditMode = {
                                songsEditMode = false
                                selectedSongIds = emptySet()
                                showSongDeleteConfirm = false
                            },
                            onRequestDeleteSelectedSongs = {
                                if (selectedSongIds.isNotEmpty()) {
                                    requestSongDeleteConfirmation(selectedSongIds)
                                }
                            },
                            modifier = Modifier.fillMaxWidth().weight(1f),
                        )
                    }
                    if (
                        destination == MusicDestination.Artist ||
                            destination == MusicDestination.Album
                    ) {
                        TitleBarShadow(
                            modifier =
                                Modifier.align(Alignment.TopCenter)
                                    .offset(y = titleAreaHeight)
                                    .fillMaxWidth()
                                    .height(titleShadowHeight)
                                    .zIndex(1f)
                        )
                    }
                }
            }
        PageStackTransition(
            secondaryKey = currentDestination.takeIf { presentedFromMore },
            modifier = Modifier.fillMaxSize(),
            label = "more destination stack",
            // 标题内联渲染：首页渐变头与「我的」沉浸头自带顶部区，
            // 投影标题层的不透明底会盖住它们；二级页标题随页滑动。
            projectTitles = false,
            primaryContent = {
                destinationSurface(
                    if (presentedFromMore) MusicDestination.More else currentDestination,
                    false,
                )
            },
            secondaryContent = { destination ->
                destinationSurface(destination, true)
            },
        )
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    // 胶囊遮罩延伸到屏幕底：二级页不加导航 padding，
                    // 安全区高度传给胶囊贴手势条，遮罩同色不透内容。
        ) {
            if (playbackBarComposed) {
                PlaybackBar(
                    snapshot = playbackBarContentSnapshot,
                    shown = playbackBarRequestedVisible,
                    favoriteIds = favoriteIds,
                    artworkBitmap = artworkBitmap,
                    onHidden = {
                        if (!playbackBarRequestedVisible) {
                            playbackBarComposed = false
                        }
                    },
                    onOpenPlayback = {
                        playbackVisible = true
                    },
                    onToggleFavorite = { mediaItem ->
                        toggleFavorite(mediaItem)
                    },
                    onPrevious = {
                        controller?.seekToPreviousAndPlay()
                    },
                    onPlayPause = {
                        if (snapshot.isPlaybackActive) {
                            controller?.pause()
                        } else {
                            controller?.play()
                        }
                    },
                    onNext = {
                        controller?.seekToNextAndPlay()
                    },
                    onQueueClick = {
                        shellQueueVisible = true
                    },
                    modifier =
                        Modifier.fillMaxWidth()
                            .height(playbackBarHeight + animatedBarBottomInset),
                    bottomDividerVisible = true,
                    bottomInset = animatedBarBottomInset,
                )
            }
            // 二级页底栏消失/返回出现：展开收缩 + 滑动 + 淡入淡出同速，
            // 布局高度随动画走，播放条不再跳一截。
            AnimatedVisibility(
                visible = !hideBottomBar,
                enter = expandVertically(
                    tween(280, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                ) + slideInVertically(
                    tween(280, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                ) { it / 2 } + fadeIn(tween(280)),
                exit = shrinkVertically(
                    tween(280, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                ) + slideOutVertically(
                    tween(280, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                ) { it / 2 } + fadeOut(tween(220)),
            ) {
            MusicBottomBar(
                currentDestination =
                    if (presentedFromMore || currentDestination == MusicDestination.More)
                        MusicDestination.More
                    else MusicDestination.Online,
                destinations = bottomDestinations,
                onDestinationSelected = { destination ->
                    when (destination) {
                        MusicDestination.Online -> {
                            presentedFromMore = false
                            currentDestination = MusicDestination.Online
                        }
                        MusicDestination.More -> {
                            if (presentedFromMore) {
                                returnToMore()
                            } else {
                                currentDestination = MusicDestination.More
                            }
                        }
                        else -> Unit
                    }
                },
            )
            }
        }
        // 本地歌曲更多弹层（录屏列表式）：下一首/喜欢/收藏到歌单/专辑/
        // 歌曲信息/删除/用其他应用打开，动作全部真实接线。
        LocalTrackMoreSheet(
            item = pendingTrackActionItem,
            isFavorite = pendingTrackActionItem?.mediaId in favoriteIds,
            onDismissRequest = ::dismissTrackActions,
            onPlayNext = { actionItem ->
                dismissTrackActions()
                val playbackController = controller
                if (playbackController == null) {
                    Toast.makeText(context, "播放器未就绪", Toast.LENGTH_SHORT).show()
                } else if (playbackController.mediaItemCount == 0) {
                    playbackController.setMediaItem(actionItem)
                    playbackController.prepare()
                    playbackController.play()
                } else {
                    playbackController.addMediaItems(
                        playbackController.currentMediaItemIndex + 1,
                        listOf(actionItem),
                    )
                    Toast.makeText(context, "已加入下一首播放", Toast.LENGTH_SHORT).show()
                }
            },
            onToggleFavorite = { actionItem ->
                dismissTrackActions()
                toggleFavorite(actionItem)
            },
            onAddToPlaylist = { actionItem ->
                dismissTrackActions()
                requestAddToPlaylist(listOf(actionItem))
            },
            onOpenAlbum =
                if (pendingTrackActionItem?.isExternalAudioLaunchItem() == true) {
                    null
                } else {
                    { actionItem ->
                dismissTrackActions()
                val summary =
                    buildAlbumSummaries(
                        mediaItems = libraryItems,
                        unknownAlbumTitle = context.getString(R.string.unknown_album),
                        multipleArtistsTitle = context.getString(R.string.many_artist),
                        artistSettings = artistSettings,
                    ).firstOrNull { album ->
                        album.songs.any { it.mediaId == actionItem.mediaId }
                    }
                if (summary != null) {
                    presentedFromMore = true
                    currentDestination = MusicDestination.Album
                    albumEditMode = false
                    selectedAlbumIds = emptySet()
                    selectedAlbumId = summary.id
                    selectedAlbumTitle = summary.title
                }
                    }
                },
            onDelete =
                if (pendingTrackActionSource == TrackActionSource.Library) {
                    { actionItem ->
                        dismissTrackActions()
                        requestSongDeleteConfirmation(setOf(actionItem.mediaId))
                    }
                } else {
                    null
                },
            onOpenWithOtherApp = { actionItem ->
                dismissTrackActions()
                val mediaStoreId = actionItem.mediaId.trim().toLongOrNull()
                if (mediaStoreId == null) {
                    Toast.makeText(context, "无法用其他应用打开", Toast.LENGTH_SHORT).show()
                } else {
                    val intent =
                        android.content.Intent(
                            android.content.Intent.ACTION_VIEW,
                        ).apply {
                            setDataAndType(audioMediaItemUri(mediaStoreId), "audio/*")
                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                    runCatching {
                        context.startActivity(
                            android.content.Intent.createChooser(intent, "用其他应用打开"),
                        )
                    }.onFailure {
                        Toast.makeText(context, "没有可打开的应用", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            modifier = Modifier.fillMaxSize().zIndex(2.4f),
        )
        PlaybackOverlay(
            visible = playbackVisible,
            playbackSettings = playbackSettings,
            ratingOverrides = ratingOverrides,
            onRequestAddToPlaylist = ::requestAddToPlaylist,
            onRequestAddToQueue = ::enqueueMediaItems,
            onScratchEnabledChange = { enabled ->
                scope.launch {
                    playbackSettingsStore.setScratchEnabled(enabled)
                }
            },
            onTrackRatingChanged = { mediaId, score ->
                ratingOverrides = ratingOverrides + (mediaId to score.coerceIn(0, 5))
            },
            onFavoriteToggle = ::toggleFavorite,
            onCollapse = {
                playbackVisible = false
            },
            onOpenLocalAlbum = { albumId, albumTitle ->
                // 更多弹层本地专辑行：收起播放层，跳本地专辑详情。
                playbackVisible = false
                presentedFromMore = true
                currentDestination = MusicDestination.Album
                albumEditMode = false
                selectedAlbumIds = emptySet()
                selectedAlbumId = albumId
                selectedAlbumTitle = albumTitle
            },
            onOpenAudioFx = {
                // 设置层盖在播放层之上，关闭设置回到播放页。
                openSettings(SettingsSecondaryPage.AudioFx)
            },
            onOpenLocalArtist = { artistName ->
                // 本地歌点歌手名：收起播放层，跳本地歌手详情（id 与
                // buildArtistSummaries 的 "artist:<normalized>" 一致）。
                playbackVisible = false
                presentedFromMore = true
                currentDestination = MusicDestination.Artist
                selectedArtistTarget =
                    ArtistTarget.Albums(
                        artistId = "artist:" + artistName.artistNormalizedKey(),
                        artistName = artistName,
                    )
            },
            modifier = Modifier.zIndex(3f),
        )
        // 心动模式开启过渡：深色卡片+红心+「正在开启心动模式…」（官方形态），
        // 成功后自动收起并跳播放页立刻播放，失败收起并 toast 原因。
        val intelligenceStarting by com.smartisan.music.ui.playback.PlaybackOpenSignal
            .intelligenceStarting.collectAsState()
        AnimatedVisibility(
            visible = intelligenceStarting,
            enter = fadeIn(tween(200)) +
                androidx.compose.animation.scaleIn(tween(200), initialScale = 0.92f),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.Center).zIndex(4f),
        ) {
            Column(
                Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xF02A2A2E))
                    .padding(horizontal = 28.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BasicText(
                    "♥",
                    style = TextStyle(color = Color(0xFFFF2E4D), fontSize = 30.sp),
                )
                Spacer(Modifier.height(10.dp))
                BasicText(
                    "正在开启心动模式…",
                    style = TextStyle(color = Color.White, fontSize = 14.sp),
                )
            }
        }
        // 胶囊队列图标单独开的队列弹层（外壳层，与播放页内队列共用
        // PlaybackQueueLayer + 快照构建；点遮罩/返回关闭）。
        ShellQueueOverlay(
            visible = shellQueueVisible && !playbackVisible,
            playbackSettings = playbackSettings,
            ratingOverrides = ratingOverrides,
            favoriteIds = favoriteIds,
            onDismiss = { shellQueueVisible = false },
            onSmartTransitionClick = {
                scope.launch {
                    playbackSettingsStore.setSmartTransitionEnabled(
                        !playbackSettings.smartTransitionEnabled,
                    )
                }
            },
            modifier = Modifier.fillMaxSize().zIndex(3.5f),
        )
        SearchOverlay(
            visible = searchVisible,
            query = searchQuery,
            mediaItems = libraryItems,
            hiddenMediaIds = libraryExclusions.hiddenMediaIds,
            drilldownTarget = searchDrilldownTarget,
            libraryRefreshVersion = libraryRefreshVersion,
            artistAlbumViewMode = artistAlbumViewMode,
            artistSettings = artistSettings,
            onQueryChange = { value ->
                searchQuery = value
            },
            onDismiss = closeSearchOverlay,
            onOpenPlayback = {
                playbackVisible = true
            },
            onRequestAddToPlaylist = ::requestAddToPlaylist,
            onRequestAddToQueue = ::enqueueMediaItems,
            onTrackMoreClick = { item ->
                showTrackActions(item, TrackActionSource.Library)
            },
            onDrilldownTargetChanged = { target ->
                searchDrilldownTarget = target
            },
            onAlbumClick = { albumId, albumTitle ->
                searchDrilldownTarget =
                    SearchDrilldownTarget.Album(
                        albumId = albumId,
                        albumTitle = albumTitle,
                    )
            },
            onArtistClick = { artistId, artistName ->
                searchDrilldownTarget =
                    SearchDrilldownTarget.Artist(
                        target =
                            ArtistTarget.Albums(
                                artistId = artistId,
                                artistName = artistName,
                            )
                    )
            },
            onToggleArtistAlbumViewMode = {
                val nextMode =
                    if (artistAlbumViewMode == AlbumViewMode.List) {
                        AlbumViewMode.Tile
                    } else {
                        AlbumViewMode.List
                    }
                scope.launch {
                    libraryDisplaySettingsStore.setArtistAlbumViewMode(nextMode)
                }
            },
            modifier = Modifier.fillMaxSize().zIndex(2f),
        )
        PlaybackPlaylistPickerOverlay(
            visible =
                pendingPlaylistPickerMediaItems != null && playbackPlaylistCreateRequest == null,
            playlists = playlists,
            onDismiss = {
                pendingPlaylistPickerMediaItems = null
            },
            onCreateNewPlaylist = {
                scope.launch {
                    playbackPlaylistCreateRequest =
                        PlaylistNameDialogRequest.Create(
                            initialName = playlistRepository.suggestNextUntitledName()
                        )
                }
            },
            onPlaylistSelected = { playlistId ->
                val mediaIds = pendingPlaylistPickerMediaItems?.map(MediaItem::mediaId).orEmpty()
                scope.launch {
                    val result = playlistRepository.addMediaIds(playlistId, mediaIds)
                    when {
                        result.addedCount > 0 -> {
                            Toast.makeText(context, R.string.playlist_added, Toast.LENGTH_SHORT)
                                .show()
                        }
                        result.duplicateCount > 0 -> {
                            Toast.makeText(
                                    context,
                                    R.string.playlist_song_exists,
                                    Toast.LENGTH_SHORT,
                                )
                                .show()
                        }
                    }
                    pendingPlaylistPickerMediaItems = null
                }
            },
            modifier = Modifier.fillMaxSize().zIndex(4f),
        )
        PlaylistNameDialogOverlay(
            request = playbackPlaylistCreateRequest,
            onDismiss = {
                playbackPlaylistCreateRequest = null
            },
            onConfirm = { _, input ->
                val mediaIds = pendingPlaylistPickerMediaItems?.map(MediaItem::mediaId).orEmpty()
                scope.launch {
                    when (playlistRepository.createPlaylist(input, mediaIds)) {
                        PlaylistCreateResult.EmptyName -> {
                            Toast.makeText(
                                    context,
                                    R.string.playlist_create_failed,
                                    Toast.LENGTH_SHORT,
                                )
                                .show()
                        }
                        PlaylistCreateResult.DuplicateName -> {
                            Toast.makeText(
                                    context,
                                    R.string.playlist_duplicate_name,
                                    Toast.LENGTH_SHORT,
                                )
                                .show()
                        }
                        is PlaylistCreateResult.Success -> {
                            playbackPlaylistCreateRequest = null
                            pendingPlaylistPickerMediaItems = null
                            Toast.makeText(context, R.string.playlist_added, Toast.LENGTH_SHORT)
                                .show()
                        }
                    }
                }
            },
        )
        if (showSongDeleteConfirm) {
            SongDeleteConfirmOverlay(
                onDismiss = {
                    dismissSongDeleteConfirmation()
                },
                onConfirm = {
                    val mediaIds = pendingSongDeleteMediaIds
                    val dismissAction = pendingSongDeleteDismissAction
                    if (mediaIds.isEmpty()) {
                        dismissSongDeleteConfirmation()
                        return@SongDeleteConfirmOverlay
                    }
                    showSongDeleteConfirm = false
                    pendingSongDeleteMediaIds = emptySet()
                    pendingSongDeleteDismissAction = null
                    songsEditMode = false
                    selectedSongIds = emptySet()
                    requestSystemDeleteMediaIds(mediaIds)
                    dismissAction?.invoke()
                },
                modifier = Modifier.fillMaxSize().zIndex(2f),
            )
        }
        val visibleSongCount =
            remember(libraryItems, libraryExclusions.hiddenMediaIds) {
                libraryItems.count { it.mediaId !in libraryExclusions.hiddenMediaIds }
            }
        val unknownAlbumTitle = stringResource(R.string.unknown_album)
        val multipleArtistsTitle = stringResource(R.string.many_artist)
        val albumCount =
            remember(libraryItems, libraryExclusions.hiddenMediaIds, artistSettings) {
                buildAlbumSummaries(
                    mediaItems =
                        libraryItems.filterNot {
                            it.mediaId in libraryExclusions.hiddenMediaIds
                        },
                    unknownAlbumTitle = unknownAlbumTitle,
                    multipleArtistsTitle = multipleArtistsTitle,
                    artistSettings = artistSettings,
                ).size
            }
        // 侧边本地卡只报歌曲/专辑数，不带播放列表计数。
        val localSummaryText =
            pluralStringResource(R.plurals.hub_songs_count, visibleSongCount, visibleSongCount) +
                " · " +
                pluralStringResource(R.plurals.hub_albums_count, albumCount, albumCount)
        val audioSourceSubtitle =
            remember(drawerVisible, settingsVisible) {
                val sourceSettings =
                    com.smartisan.music.data.settings.AudioSourceSettingsStore(context).current()
                val scriptNames =
                    com.smartisan.music.data.lx.LxScriptStore(context).list()
                        .associateBy { it.id }
                        .let { byId ->
                            sourceSettings.enabledScriptIds.mapNotNull { byId[it]?.displayName }
                        }
                val scriptName =
                    when {
                        scriptNames.isEmpty() -> null
                        scriptNames.size == 1 -> scriptNames.first()
                        else -> "${scriptNames.first()} 等${scriptNames.size}个脚本"
                    }
                val base =
                    scriptName?.let { "$it · ${sourceSettings.quality.label}" }
                        ?: "未导入脚本 · ${sourceSettings.quality.label}"
                if (sourceSettings.localFirst) "$base · 本地优先" else base
            }
        SettingsHost(
            visible = settingsVisible,
            secondaryPage = settingsSecondaryPage,
            onSecondaryPageChange = {
                settingsSecondaryPage = it
                if (it == null) settingsDirectEntry = false
            },
            directSecondaryEntry = settingsDirectEntry,
            playbackSettings = playbackSettings,
            artistSettings = artistSettings,
            themeMode = themeMode,
            onClose = { settingsVisible = false },
            onScratchEnabledChange = { enabled ->
                scope.launch { playbackSettingsStore.setScratchEnabled(enabled) }
            },
            onHidePlayerAxisEnabledChange = { enabled ->
                scope.launch { playbackSettingsStore.setHidePlayerAxisEnabled(enabled) }
            },
            onPopcornSoundEnabledChange = { enabled ->
                scope.launch { playbackSettingsStore.setPopcornSoundEnabled(enabled) }
            },
            onAudioFxEnabledChange = { enabled ->
                scope.launch { playbackSettingsStore.setAudioFxEnabled(enabled) }
            },
            onAudioFxPresetChange = { preset ->
                scope.launch { playbackSettingsStore.setAudioFxPreset(preset) }
            },
            onAudioFxCustomGainDbPointsChange = { gains ->
                scope.launch { playbackSettingsStore.setAudioFxCustomGainDbPoints(gains) }
            },
            onArtistSeparatorsChange = { separators ->
                scope.launch { artistSettingsStore.setSeparators(separators) }
                selectedArtistTarget = null
                searchDrilldownTarget = null
            },
            onThemeModeChange = { mode ->
                themeMode = mode
                onThemeModeChange(mode)
            },
            modifier = Modifier.fillMaxSize().zIndex(5f),
        )
        AppDrawer(
            visible = drawerVisible,
            session = neteaseSession,
            localSummaryText = localSummaryText,
            sleepTimerState = sleepTimerState,
            themeMode = themeMode,
            onDismiss = { drawerVisible = false },
            onAccountClick = {
                drawerVisible = false
                presentedFromMore = false
                currentDestination = MusicDestination.More
            },
            onSummaryClick = {
                drawerVisible = false
                openLocalMusic(MusicDestination.Songs)
            },
            onSleepTimerClick = {
                drawerVisible = false
                sleepTimerDialogVisible = true
            },
            audioSourceSubtitle = audioSourceSubtitle,
            onAudioSourceClick = { openSettings(SettingsSecondaryPage.AudioSource) },
            onAudioFxClick = { openSettings(SettingsSecondaryPage.AudioFx) },
            onIconAndSplashClick = { openSettings(SettingsSecondaryPage.AppIconAndSplash) },
            onThemeClick = {
                // 抽屉只切换浅↔深（按当前实际深浅取反）；
                // 跟随系统在设置主题页选。
                val next = if (darkTheme) ThemeMode.Light else ThemeMode.Dark
                themeMode = next
                onThemeModeChange(next)
            },
            onSettingsClick = { openSettings(null) },
            modifier = Modifier.fillMaxSize().zIndex(6f),
        )
        BackHandler(enabled = sleepTimerDialogVisible) {
            sleepTimerDialogVisible = false
        }
        PlaybackSleepTimerDialog(
            visible = sleepTimerDialogVisible,
            state = sleepTimerState,
            bottomInsetPx = 0,
            onDismissRequest = { sleepTimerDialogVisible = false },
            onDurationSelected = { durationMs ->
                sleepTimerDialogVisible = false
                if (durationMs > 0L) {
                    controller?.startSleepTimer(durationMs)
                } else {
                    controller?.cancelSleepTimer()
                }
            },
            modifier = Modifier.fillMaxSize().zIndex(7f),
        )
    }
}

private val DestinationsWithOwnedTitleBar =
    setOf(
        // 本地音乐页自带顶部（返回/单曲/搜索/更多 + 二级 tab + 状态栏内边距）。
        MusicDestination.Songs,
        MusicDestination.Playlist,
        MusicDestination.More,
        MusicDestination.Genre,
        MusicDestination.LovedSongs,
        MusicDestination.Folder,
        MusicDestination.Online,
    )

private fun List<MediaItem>.withRatingOverrides(
    ratingOverrides: Map<String, Int>
): List<MediaItem> {
    if (isEmpty() || ratingOverrides.isEmpty()) {
        return this
    }
    return map { item ->
        val score = ratingOverrides[item.mediaId] ?: return@map item
        item.withPlaybackRating(score)
    }
}

/**
 * 外壳层队列弹层：胶囊右侧队列图标点开，不进播放页。面板与快照构建
 * 复用播放页的 PlaybackQueueLayer / toPlaybackQueueSnapshot，回调语义
 * 与播放页内队列一致（点曲播放、删除、清空保留当前、播放模式、拖动
 * 排序、心动模式、智能过渡）。首次打开后保留组合以便退出动画，
 * 未打开过不注册播放器监听。
 */
@Composable
private fun ShellQueueOverlay(
    visible: Boolean,
    playbackSettings: PlaybackSettings,
    ratingOverrides: Map<String, Int>,
    favoriteIds: Set<String>,
    onDismiss: () -> Unit,
    onSmartTransitionClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var composed by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (visible) composed = true
    }
    if (!composed) return
    val context = LocalContext.current
    val controller = LocalPlaybackController.current
    val scope = rememberCoroutineScope()
    var queueSnapshot by
        remember(controller, context, favoriteIds, ratingOverrides) {
            mutableStateOf(
                controller.toPlaybackQueueSnapshot(
                    context = context,
                    favoriteIds = favoriteIds,
                    ratingOverrides = ratingOverrides,
                )
            )
        }
    DisposableEffect(controller, context, favoriteIds, ratingOverrides) {
        val playbackController = controller ?: return@DisposableEffect onDispose {}
        val listener =
            object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    queueSnapshot =
                        player.toPlaybackQueueSnapshot(
                            context = context,
                            favoriteIds = favoriteIds,
                            ratingOverrides = ratingOverrides,
                        )
                }
            }
        playbackController.addListener(listener)
        queueSnapshot =
            playbackController.toPlaybackQueueSnapshot(
                context = context,
                favoriteIds = favoriteIds,
                ratingOverrides = ratingOverrides,
            )
        onDispose {
            playbackController.removeListener(listener)
        }
    }
    BackHandler(enabled = visible) { onDismiss() }
    Box(modifier) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(240)),
            exit = fadeOut(tween(200)),
            modifier = Modifier.fillMaxSize().zIndex(1f),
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
            )
        }
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(tween(300)) { it },
            exit = slideOutVertically(tween(240)) { it },
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.74f)
                    .zIndex(2f),
        ) {
            PlaybackQueueLayer(
                snapshot = queueSnapshot,
                onItemClick = { track ->
                    val playbackController = controller
                    if (playbackController != null &&
                        playbackController.seekToQueueTrack(track)
                    ) {
                        runCatching { playbackController.play() }
                    }
                },
                onRemoveItem = { track ->
                    val playbackController = controller
                    if (playbackController != null) {
                        val queueIndex =
                            playbackController.resolveQueueTrackIndex(track)
                        if (queueIndex >= 0) {
                            runCatching { playbackController.removeMediaItem(queueIndex) }
                        }
                    }
                },
                onClearQueueClick = {
                    val playbackController = controller
                    if (playbackController != null) {
                        val currentIndex = playbackController.currentMediaItemIndex
                        for (index in playbackController.mediaItemCount - 1 downTo 0) {
                            if (index != currentIndex) {
                                runCatching { playbackController.removeMediaItem(index) }
                            }
                        }
                    }
                },
                onPlayModeClick = {
                    val playbackController = controller
                    if (playbackController != null) {
                        when {
                            playbackController.shuffleModeEnabled -> {
                                playbackController.shuffleModeEnabled = false
                                playbackController.repeatMode = Player.REPEAT_MODE_OFF
                            }
                            playbackController.repeatMode == Player.REPEAT_MODE_OFF ->
                                playbackController.repeatMode = Player.REPEAT_MODE_ALL
                            playbackController.repeatMode == Player.REPEAT_MODE_ALL ->
                                playbackController.repeatMode = Player.REPEAT_MODE_ONE
                            else -> {
                                playbackController.repeatMode = Player.REPEAT_MODE_OFF
                                playbackController.shuffleModeEnabled = true
                            }
                        }
                    }
                },
                onMoveRequest = { fromIndex, toIndex ->
                    val playbackController = controller
                    if (
                        playbackController != null &&
                            fromIndex != toIndex &&
                            !playbackController.shuffleModeEnabled &&
                            playbackController.repeatMode != Player.REPEAT_MODE_ALL
                    ) {
                        val itemCount = playbackController.mediaItemCount
                        if (fromIndex in 0 until itemCount && toIndex in 0 until itemCount) {
                            runCatching { playbackController.moveMediaItem(fromIndex, toIndex) }
                        }
                    }
                },
                onHeartModeClick = {
                    launchIntelligenceMode(scope, context, controller)
                },
                heartModeEnabled = controller.intelligenceAvailable(),
                onDismiss = onDismiss,
                smartTransitionEnabled = playbackSettings.smartTransitionEnabled,
                onSmartTransitionClick = onSmartTransitionClick,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
