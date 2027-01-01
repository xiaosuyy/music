package com.smartisan.music.ui.playback

import com.smartisan.music.ui.theme.LocalMusicColors

import android.app.Activity
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.SessionResult
import com.smartisan.music.R
import com.smartisan.music.data.favorite.FavoriteSongsRepository
import com.smartisan.music.data.online.NeteaseRepository
import com.smartisan.music.data.online.NeteaseSong
import com.smartisan.music.data.online.isOnlineNeteaseMediaItem
import com.smartisan.music.data.online.onlineNeteaseSongId
import com.smartisan.music.data.online.onlineFee
import com.smartisan.music.data.online.onlineSourceName
import com.smartisan.music.data.settings.PlaybackSettings
import com.smartisan.music.data.settings.PlaybackSettingsStore
import com.smartisan.music.data.settings.ArtistSettings
import com.smartisan.music.playback.LocalPlaybackBrowser
import com.smartisan.music.playback.LocalPlaybackController
import com.smartisan.music.playback.await
import com.smartisan.music.playback.setTrackRating
import com.smartisan.music.ui.components.SmartisanTitleBar
import com.smartisan.music.ui.components.SmartisanTitleBarAction
import com.smartisan.music.ui.library.libraryTexture
import com.smartisan.music.ui.artist.toArtistDisplayNames
import com.smartisan.music.ui.online.NeteaseSongActionSheet
import com.smartisan.music.ui.online.NeteaseWebLoginActivity
import com.smartisan.music.ui.online.OnlineAlbumDetailPage
import com.smartisan.music.ui.online.OnlineArtistDetailPage
import com.smartisan.music.ui.online.MvPlayerPage
import com.smartisan.music.ui.online.OnlineCommentsPage
import com.smartisan.music.ui.online.OnlineResourceCommentsPage
import com.smartisan.music.ui.online.OnlinePlaylistDetailPage
import com.smartisan.music.ui.online.OnlineRadioDetailPage
import com.smartisan.music.ui.online.OnlineSearchContent
import com.smartisan.music.ui.online.OnlineTarget
import com.smartisan.music.ui.online.onlineTargetTitle
import com.smartisan.music.ui.online.playOnlineSongs
import com.smartisan.music.ui.online.showOnlineToast
import com.smartisan.music.ui.shell.titlebar.TitleBarShadow
import com.smartisan.music.ui.songs.rememberSongPlaybackState
import com.smartisan.music.ui.songs.songRating
import kotlinx.coroutines.launch

@Composable
internal fun PlaybackPage(
    playbackSettings: PlaybackSettings,
    ratingOverrides: Map<String, Int>,
    onRequestAddToPlaylist: (List<MediaItem>) -> Unit,
    onRequestAddToQueue: (List<MediaItem>) -> Unit,
    onScratchEnabledChange: (Boolean) -> Unit,
    onTrackRatingChanged: (String, Int) -> Unit,
    onFavoriteToggle: (MediaItem) -> Unit,
    onCollapse: () -> Unit,
    /** 本地歌点歌手名：回外壳跳本地歌手页（在线歌手详情在页内覆盖打开）。 */
    onOpenLocalArtist: (String) -> Unit = {},
    /** 更多弹层本地专辑行：回外壳跳本地专辑页（分组键+标题）。 */
    onOpenLocalAlbum: (String, String) -> Unit = { _, _ -> },
    /** 更多弹层音效行：外壳打开设置音效页。 */
    onOpenAudioFx: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val controller = LocalPlaybackController.current
    val titleState = rememberPlaybackTitleState()
    val favoriteRepository =
        remember(context.applicationContext) {
            FavoriteSongsRepository.getInstance(context.applicationContext)
        }
    val favoriteIds by favoriteRepository.observeFavoriteIds().collectAsState(initial = emptySet())
    var pendingRatingRequests by remember { mutableStateOf(emptyMap<String, Int>()) }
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
    var queueVisible by remember { mutableStateOf(false) }
    val playbackSettingsStore =
        remember(context.applicationContext) {
            PlaybackSettingsStore(context.applicationContext)
        }
    var commentsSongId by remember { mutableStateOf<Long?>(null) }
    // 在线歌手详情覆盖层（与评论覆盖同一路子）：栈内可再钻专辑/相似歌手，
    // 返回逐层退回播放页，播放不中断。搜索/歌曲更多同样在层内接线。
    var onlineArtistStack by remember { mutableStateOf<List<OnlineTarget>>(emptyList()) }
    var onlineSearchOpen by remember { mutableStateOf(false) }
    var onlineActionSong by remember { mutableStateOf<NeteaseSong?>(null) }
    var queueArtistPicker by remember { mutableStateOf<List<Pair<Long, String>>?>(null) }
    val browser = LocalPlaybackBrowser.current
    val neteaseSession by NeteaseRepository.session.collectAsState()
    val neteaseLikedIds by NeteaseRepository.likedSongIds.collectAsState()
    val onlinePlaybackState = rememberSongPlaybackState()
    val scope = rememberCoroutineScope()
    val loginLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val cookie = NeteaseWebLoginActivity.cookieFromResult(result.data)
            if (result.resultCode == Activity.RESULT_OK && cookie != null) {
                scope.launch {
                    NeteaseRepository
                        .signInWithCookie(cookie)
                        .onSuccess { showOnlineToast(context, "已登录：" + it.nickname) }
                        .onFailure {
                            showOnlineToast(context, "登录失败：" + (it.message ?: "未知错误"))
                        }
                }
            }
        }
    val onlineLogin: () -> Unit = {
        loginLauncher.launch(NeteaseWebLoginActivity.createIntent(context))
    }
    fun openOnlineArtist(artistId: Long, artistName: String) {
        onlineSearchOpen = false
        onlineArtistStack = listOf(OnlineTarget.ArtistDetail(artistId, artistName))
    }
    fun openArtistChoices(choices: List<Pair<Long, String>>) {
        when {
            choices.isEmpty() -> showOnlineToast(context, "暂未获取到歌手信息")
            choices.size == 1 -> {
                val (id, name) = choices.first()
                if (id > 0L) openOnlineArtist(id, name) else onOpenLocalArtist(name)
            }
            else -> queueArtistPicker = choices
        }
    }
    fun onQueueArtistClick(track: PlaybackQueueTrack) {
        queueVisible = false
        val songId =
            track.mediaItem.takeIf(::isOnlineNeteaseMediaItem)?.let(::onlineNeteaseSongId)
        if (songId != null) {
            scope.launch {
                val song =
                    NeteaseRepository.songDetail(listOf(songId)).getOrNull()?.firstOrNull()
                openArtistChoices(
                    song?.artistIds.orEmpty().mapIndexedNotNull { index, id ->
                        if (id <= 0L) null
                        else id to (song?.artistNames?.getOrNull(index)
                            ?.takeIf { it.isNotBlank() } ?: song?.artistText.orEmpty())
                    }.distinctBy { it.first }
                )
            }
        } else {
            val names =
                track.mediaItem.mediaMetadata.artist.toArtistDisplayNames(
                    artistSettings = ArtistSettings(),
                    unknownArtistTitle = "",
                ).filter { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }
            openArtistChoices(names.map { 0L to it })
        }
    }
    val titleContentHeight = dimensionResource(R.dimen.titlebar_height)
    val density = LocalDensity.current
    val statusBarHeight =
        with(density) {
            WindowInsets.statusBars.getTop(this).toDp()
        }
    val titleTopPadding = statusBarHeight + titleContentHeight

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

    BackHandler(enabled = queueVisible) {
        queueVisible = false
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize().background(LocalMusicColors.current.pageBackground)
    ) {
        PlaybackScreen(
            playbackSettings = playbackSettings,
            onRequestAddToPlaylist = onRequestAddToPlaylist,
            onRequestAddToQueue = onRequestAddToQueue,
            onScratchEnabledChange = onScratchEnabledChange,
            onFavoriteToggle = onFavoriteToggle,
            onCollapse = onCollapse,
            showTopBar = false,
            onCommentsRequested = { songId -> commentsSongId = songId },
            onQueueClick = { queueVisible = !queueVisible },
            onOpenOnlineArtist = ::openOnlineArtist,
            onOpenLocalArtist = onOpenLocalArtist,
            onOpenOnlineAlbum = { albumId, albumName ->
                onlineSearchOpen = false
                onlineArtistStack = listOf(OnlineTarget.AlbumDetail(albumId, albumName))
            },
            onOpenLocalAlbum = onOpenLocalAlbum,
            onOpenAudioFx = onOpenAudioFx,
            onOpenOnlinePlaylist = { playlistId, name ->
                onlineSearchOpen = false
                onlineArtistStack = listOf(OnlineTarget.PlaylistDetail(playlistId, name))
            },
            modifier = Modifier.fillMaxSize(),
        )
        // 队列底部弹层：遮罩锁定背景（拦截触摸/滚动），点遮罩或返回关闭，
        // 面板滑入；列表在面板内独立滚动不穿透。
        AnimatedVisibility(
            visible = queueVisible,
            enter = fadeIn(tween(240)),
            exit = fadeOut(tween(200)),
            modifier = Modifier.fillMaxSize().zIndex(3f),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { queueVisible = false },
                    ),
            )
        }
        AnimatedVisibility(
            visible = queueVisible,
            enter = slideInVertically(tween(300)) { it },
            exit = slideOutVertically(tween(240)) { it },
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.74f)
                    .zIndex(4f),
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
                    // 删除当前曲走 ExoPlayer 语义：自动切到下一首（无下一首则停）。
                    // 下标按 mediaId 校验，快照过期不误删/不越界。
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
                    // 清空保留当前曲：删掉历史与待播，当前播放不中断。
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
                            playbackController.canReorderUpcomingQueue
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
                onArtistClick = ::onQueueArtistClick,
                onDismiss = { queueVisible = false },
                smartTransitionEnabled = playbackSettings.smartTransitionEnabled,
                onSmartTransitionClick = {
                    scope.launch {
                        playbackSettingsStore.setSmartTransitionEnabled(
                            !playbackSettings.smartTransitionEnabled,
                        )
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        val commentsId = commentsSongId
        if (commentsId != null) {
            Column(
                modifier =
                    Modifier.fillMaxSize()
                        .zIndex(6f)
                        .background(LocalMusicColors.current.pageBackground)
                        .libraryTexture()
            ) {
                SmartisanTitleBar(
                    title = stringResource(R.string.view_comments),
                    navigationIcon =
                        SmartisanTitleBarAction(
                            iconRes = R.drawable.standard_icon_back_selector,
                            contentDescription = stringResource(R.string.back),
                            onClick = { commentsSongId = null },
                        ),
                )
                OnlineCommentsPage(
                    songId = commentsId,
                    songTitle = titleState.title,
                    artistText = titleState.artist,
                    coverUrl =
                        queueSnapshot.current?.mediaItem?.mediaMetadata?.artworkUri?.toString(),
                )
            }
            BackHandler { commentsSongId = null }
        }
        // 在线歌手详情覆盖层：盖住播放页，返回逐层退（搜索→栈→播放页）。
        val onlineTarget = onlineArtistStack.lastOrNull()
        if (onlineTarget != null) {
            Column(
                modifier =
                    Modifier.fillMaxSize()
                        .zIndex(5f)
                        .background(LocalMusicColors.current.pageBackground)
                        .libraryTexture()
            ) {
                if (onlineSearchOpen) {
                    OnlineSearchContent(
                        likedIds = neteaseLikedIds,
                        playbackState = onlinePlaybackState,
                        onPlay = { songs, index ->
                            playOnlineSongs(browser, songs, index, sourceName = "搜索")
                        },
                        onTrackMore = { onlineActionSong = it },
                        onOpen = { target ->
                            onlineSearchOpen = false
                            onlineArtistStack = onlineArtistStack + target
                        },
                        onBack = { onlineSearchOpen = false },
                    )
                } else {
                    val popOnline: () -> Unit = {
                        onlineArtistStack = onlineArtistStack.dropLast(1)
                    }
                    val pushOnline: (OnlineTarget) -> Unit = { target ->
                        onlineArtistStack = onlineArtistStack + target
                    }
                    when (onlineTarget) {
                        is OnlineTarget.ArtistDetail ->
                            OnlineArtistDetailPage(
                                artistId = onlineTarget.artistId,
                                fallbackTitle = onlineTarget.title,
                                likedIds = neteaseLikedIds,
                                playbackState = onlinePlaybackState,
                                loggedIn = neteaseSession.loggedIn,
                                onLogin = onlineLogin,
                                onBack = popOnline,
                                onSearch = { onlineSearchOpen = true },
                                onPlay = { songs, index ->
                                    playOnlineSongs(
                                        browser,
                                        songs,
                                        index,
                                        sourceName = onlineTarget.title,
                                    )
                                },
                                onTrackMore = { onlineActionSong = it },
                                onOpen = pushOnline,
                            )
                        is OnlineTarget.AlbumDetail ->
                            OnlineAlbumDetailPage(
                                albumId = onlineTarget.albumId,
                                fallbackTitle = onlineTarget.title,
                                likedIds = neteaseLikedIds,
                                playbackState = onlinePlaybackState,
                                loggedIn = neteaseSession.loggedIn,
                                onLogin = onlineLogin,
                                onBack = popOnline,
                                onSearch = { onlineSearchOpen = true },
                                onPlay = { songs, index ->
                                    playOnlineSongs(
                                        browser,
                                        songs,
                                        index,
                                        sourceName = onlineTarget.title,
                                    )
                                },
                                onTrackMore = { onlineActionSong = it },
                                onOpen = pushOnline,
                            )
                        is OnlineTarget.PlaylistDetail ->
                            OnlinePlaylistDetailPage(
                                playlistId = onlineTarget.playlistId,
                                fallbackTitle = onlineTarget.title,
                                likedIds = neteaseLikedIds,
                                playbackState = onlinePlaybackState,
                                loggedIn = neteaseSession.loggedIn,
                                onLogin = onlineLogin,
                                onBack = popOnline,
                                onSearch = { onlineSearchOpen = true },
                                onPlay = { songs, index ->
                                    playOnlineSongs(
                                        browser,
                                        songs,
                                        index,
                                        onlineTarget.playlistId,
                                        onlineTarget.title,
                                    )
                                },
                                onTrackMore = { onlineActionSong = it },
                                onOpen = pushOnline,
                                onRequestDeletePlaylist = { _, _ ->
                                    showOnlineToast(context, "请在歌单页删除歌单")
                                },
                            )
                        is OnlineTarget.RadioDetail -> {
                            SmartisanTitleBar(
                                title = onlineTarget.title,
                                navigationIcon =
                                    SmartisanTitleBarAction(
                                        iconRes = R.drawable.standard_icon_back_selector,
                                        contentDescription = stringResource(R.string.back),
                                        onClick = popOnline,
                                    ),
                            )
                            OnlineRadioDetailPage(
                                radioId = onlineTarget.radioId,
                                fallbackTitle = onlineTarget.title,
                                playbackState = onlinePlaybackState,
                                onPlay = { songs, index ->
                                    playOnlineSongs(
                                        browser,
                                        songs,
                                        index,
                                        sourceName = onlineTarget.title,
                                    )
                                },
                            )
                        }
                        is OnlineTarget.Mv ->
                            MvPlayerPage(
                                mvId = onlineTarget.mvId,
                                title = onlineTarget.title,
                                artistName = onlineTarget.artistName,
                                onBack = popOnline,
                            )
                        is OnlineTarget.Comments -> {
                            SmartisanTitleBar(
                                title = "评论",
                                navigationIcon =
                                    SmartisanTitleBarAction(
                                        iconRes = R.drawable.standard_icon_back_selector,
                                        contentDescription = stringResource(R.string.back),
                                        onClick = popOnline,
                                    ),
                            )
                            OnlineResourceCommentsPage(
                                resource = onlineTarget.resource,
                                resourceId = onlineTarget.songId,
                                title = onlineTarget.title,
                                subtitle = onlineTarget.artist,
                                coverUrl = onlineTarget.coverUrl,
                            )
                        }
                        // 其余目标（歌单广场/关注等）播放层内不可达；
                        // 万一被 push 进来也给返回出口，不留空白页。
                        else -> {
                            SmartisanTitleBar(
                                title = onlineTargetTitle(onlineTarget),
                                navigationIcon =
                                    SmartisanTitleBarAction(
                                        iconRes = R.drawable.standard_icon_back_selector,
                                        contentDescription = stringResource(R.string.back),
                                        onClick = popOnline,
                                    ),
                            )
                        }
                    }
                }
            }
            // 评论层盖在歌手层之上时返回先关评论，本层不抢。
            BackHandler(enabled = commentsSongId == null) {
                if (onlineSearchOpen) onlineSearchOpen = false
                else onlineArtistStack = onlineArtistStack.dropLast(1)
            }
        }
        onlineActionSong?.let { song ->
            NeteaseSongActionSheet(
                song = song,
                liked = song.id in neteaseLikedIds,
                onDismiss = { onlineActionSong = null },
                onToast = { showOnlineToast(context, it) },
                onOpenComments = {
                    onlineActionSong = null
                    commentsSongId = song.id
                },
                onOpenArtist = { artistId, artistName ->
                    onlineActionSong = null
                    onlineArtistStack =
                        onlineArtistStack + OnlineTarget.ArtistDetail(artistId, artistName)
                },
                onOpenAlbum = { albumId, albumName ->
                    onlineActionSong = null
                    onlineArtistStack =
                        onlineArtistStack + OnlineTarget.AlbumDetail(albumId, albumName)
                },
            )
        }
        queueArtistPicker?.let { choices ->
            ArtistPickerSheet(
                artistNames = choices.map { it.second },
                onPick = { index ->
                    queueArtistPicker = null
                    val (id, name) = choices[index]
                    if (id > 0L) openOnlineArtist(id, name) else onOpenLocalArtist(name)
                },
                onDismiss = { queueArtistPicker = null },
            )
        }
    }
}

@Composable
private fun PlaybackTitleBar(
    title: String,
    artist: String,
    queueVisible: Boolean,
    onCollapse: () -> Unit,
    onQueueClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SmartisanTitleBar(
        title = if (queueVisible) stringResource(R.string.playlist_title) else title,
        modifier = modifier,
        showShadow = false,
        contentHeight = dimensionResource(R.dimen.titlebar_height),
        navigationIcon =
            SmartisanTitleBarAction(
                R.drawable.btn_current_playing_back_selector,
                stringResource(R.string.playback_left_btn_content_description),
                onCollapse,
            ),
        action =
            SmartisanTitleBarAction(
                R.drawable.btn_current_playing_check_selector,
                stringResource(
                    if (queueVisible) R.string.playqueue_btn_hide_content_description
                    else R.string.playqueue_btn_show_content_description
                ),
                onQueueClick,
            ),
        centerContent =
            if (queueVisible) null
            else {
                { PlaybackCenterTitle(title, artist) }
            },
    )
}

@Composable
private fun PlaybackCenterTitle(title: String, artist: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // The previous horizontally-scrolling TextView sizes against a very wide area:
        // its 16..20sp auto-size range therefore stays at 20sp before marquee starts.
        BasicText(
            title,
            Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
            style =
                TextStyle(
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = LocalMusicColors.current.titleColor,
                    textAlign = TextAlign.Center,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
        )
        if (artist.isNotBlank())
            BasicText(
                artist,
                Modifier.fillMaxWidth(),
                style =
                    TextStyle(
                        fontSize = 10.sp,
                        color = LocalMusicColors.current.subTitleTextColor,
                        textAlign = TextAlign.Center,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
    }
}

@Composable
private fun rememberPlaybackTitleState(): PlaybackTitleState {
    val context = LocalContext.current
    val controller = LocalPlaybackController.current
    var titleState by
        remember(controller, context) {
            mutableStateOf(controller.toPlaybackTitleState(context))
        }

    DisposableEffect(controller, context) {
        val playbackController = controller ?: return@DisposableEffect onDispose {}
        val listener =
            object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    titleState = player.toPlaybackTitleState(context)
                }
            }
        playbackController.addListener(listener)
        titleState = playbackController.toPlaybackTitleState(context)
        onDispose {
            playbackController.removeListener(listener)
        }
    }

    return titleState
}

private data class PlaybackTitleState(
    val title: String,
    val artist: String,
)

private fun Player?.toPlaybackTitleState(context: Context): PlaybackTitleState {
    val metadata = this?.currentMediaItem?.mediaMetadata
    val title =
        metadata?.displayTitle?.toString()?.takeIf(String::isNotBlank)
            ?: metadata?.title?.toString()?.takeIf(String::isNotBlank)
            ?: context.getString(R.string.unknown_song_title)
    val artist =
        metadata?.artist?.toString()?.takeIf {
            it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true)
        }
            ?: metadata?.albumArtist?.toString()?.takeIf {
                it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true)
            }
            ?: ""
    return PlaybackTitleState(title = title, artist = artist)
}

// internal：外壳层胶囊队列弹层复用同一快照构建（见 MusicAppShell）。
internal fun Player?.toPlaybackQueueSnapshot(
    context: Context,
    favoriteIds: Set<String>,
    ratingOverrides: Map<String, Int>,
): PlaybackQueueSnapshot =
    // 控制器释放/队列竞态时读状态抛异常，队列弹层不能带崩应用。
    runCatching { buildPlaybackQueueSnapshot(context, favoriteIds, ratingOverrides) }
        .getOrDefault(PlaybackQueueSnapshot())

private fun Player?.buildPlaybackQueueSnapshot(
    context: Context,
    favoriteIds: Set<String>,
    ratingOverrides: Map<String, Int>,
): PlaybackQueueSnapshot {
    val player = this ?: return PlaybackQueueSnapshot()
    val itemCount = player.mediaItemCount
    if (itemCount <= 0) {
        val current =
            player.currentMediaItem?.toPlaybackQueueTrack(
                context = context,
                queueIndex = 0,
                ratingOverrides = ratingOverrides,
            )
        return PlaybackQueueSnapshot(
            current = current,
            isCurrentFavorite = current?.mediaId?.let(favoriteIds::contains) == true,
            totalCount = if (current != null) 1 else 0,
            sourceName = current?.mediaItem?.let { queueSourceName(context, it) },
            isPlaying = player.isPlaying,
            playModeLabel = player.playModeLabel(context),
        )
    }
    val currentIndex = player.currentMediaItemIndex.takeIf { it in 0 until itemCount } ?: -1
    val tracks =
        (0 until itemCount).mapNotNull { index ->
            runCatching {
                player
                    .getMediaItemAt(index)
                    .toPlaybackQueueTrack(
                        context = context,
                        queueIndex = index,
                        ratingOverrides = ratingOverrides,
                    )
            }
                .getOrNull()
        }
    val current =
        tracks.firstOrNull { it.queueIndex == currentIndex }
            ?: player.currentMediaItem?.toPlaybackQueueTrack(
                context = context,
                queueIndex = currentIndex.coerceAtLeast(0),
                ratingOverrides = ratingOverrides,
            )
    val upcoming =
        player.toUpcomingQueueTracks(
            context = context,
            currentIndex = currentIndex,
            ratingOverrides = ratingOverrides,
        )
    // 列表循环/随机时待播会绕回下标小于当前曲的歌；历史若再按
    // queueIndex < currentIndex 取，两区重叠，LazyColumn key 重复
    // 直接抛 IllegalArgumentException 闪退（点靠后的歌必现）。
    // 历史必须排除待播与当前曲，保证三区互斥。
    val upcomingIndexes = upcoming.mapTo(mutableSetOf()) { it.queueIndex }
    return PlaybackQueueSnapshot(
        history =
            tracks
                .filter {
                    it.queueIndex < currentIndex && it.queueIndex !in upcomingIndexes
                }
                .takeLast(QueueHistoryLimit),
        current = current,
        upcoming = upcoming,
        isCurrentFavorite = current?.mediaId?.let(favoriteIds::contains) == true,
        reorderEnabled = player.canReorderUpcomingQueue,
        totalCount = itemCount,
        sourceName = current?.mediaItem?.let { queueSourceName(context, it) },
        isPlaying = player.isPlaying,
        playModeLabel = player.playModeLabel(context),
    )
}

private val Player.canReorderUpcomingQueue: Boolean
    get() = !shuffleModeEnabled && repeatMode != Player.REPEAT_MODE_ALL

private fun Player.toUpcomingQueueTracks(
    context: Context,
    currentIndex: Int,
    ratingOverrides: Map<String, Int>,
): List<PlaybackQueueTrack> {
    if (currentIndex !in 0 until mediaItemCount || mediaItemCount <= 1 || currentTimeline.isEmpty) {
        return emptyList()
    }

    val timeline = currentTimeline
    val effectiveRepeatMode =
        repeatMode.takeUnless { it == Player.REPEAT_MODE_ONE } ?: Player.REPEAT_MODE_OFF
    val visitedIndexes = mutableSetOf(currentIndex)
    // timeline 与 mediaItemCount 可能来自不同时刻的控制器状态，
    // 下标不一致时 getNextWindowIndex 会抛界外异常；失败即无待播。
    fun nextWindowIndex(from: Int): Int =
        runCatching {
            timeline.getNextWindowIndex(from, effectiveRepeatMode, shuffleModeEnabled)
        }.getOrDefault(C.INDEX_UNSET)
    return buildList {
        var nextIndex = nextWindowIndex(currentIndex)
        while (
            nextIndex != C.INDEX_UNSET &&
                nextIndex in 0 until mediaItemCount &&
                nextIndex !in visitedIndexes
        ) {
            visitedIndexes += nextIndex
            val track = runCatching {
                getMediaItemAt(nextIndex)
                    .toPlaybackQueueTrack(
                        context = context,
                        queueIndex = nextIndex,
                        ratingOverrides = ratingOverrides,
                    )
            }
                .getOrNull()
            if (track != null) {
                add(track)
            }
            nextIndex = nextWindowIndex(nextIndex)
        }
    }
}

private fun MediaItem.toPlaybackQueueTrack(
    context: Context,
    queueIndex: Int,
    ratingOverrides: Map<String, Int>,
): PlaybackQueueTrack {
    val metadata = mediaMetadata
    val title =
        metadata.displayTitle?.toString()?.takeIf(String::isNotBlank)
            ?: metadata.title?.toString()?.takeIf(String::isNotBlank)
            ?: context.getString(R.string.unknown_song_title)
    val artist =
        metadata.artist?.toString()?.takeIf {
            it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true)
        }
            ?: metadata.albumArtist?.toString()?.takeIf {
                it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true)
            }
            ?: ""
    return PlaybackQueueTrack(
        queueIndex = queueIndex,
        mediaId = mediaId,
        title = title,
        artist = artist,
        score = ratingOverrides[mediaId] ?: songRating().toInt(),
        mediaItem = this,
        isVip = isOnlineNeteaseMediaItem(this) && onlineFee(this) == 1,
    )
}

/** 队列「来自」：在线用播放时写入的来源名；本地用专辑名，缺失显示本地音乐。 */
internal fun queueSourceName(context: Context, item: MediaItem): String? {
    // 渠道歌队列来源显示搜索渠道，不拿专辑名冒充来源。
    if (com.smartisan.music.data.lx.isChannelMediaItem(item)) {
        return com.smartisan.music.data.lx.channelSongFromItem(item)?.source
            ?.uppercase()
            ?: item.mediaMetadata.extras?.getString(
                com.smartisan.music.data.lx.ChannelSourceKey,
            )?.uppercase()
            ?: com.smartisan.music.data.lx.ChannelSongStore
                .find(context, item.mediaId)?.source?.uppercase()
    }
    onlineSourceName(item)?.let { return it }
    if (isOnlineNeteaseMediaItem(item)) return null
    val album = item.mediaMetadata.albumTitle?.toString()?.takeIf { it.isNotBlank() }
    return album ?: context.getString(R.string.playback_source_local)
}

private fun Player.playModeLabel(context: Context): String =
    when {
        shuffleModeEnabled -> context.getString(R.string.play_mode_shuffle)
        repeatMode == Player.REPEAT_MODE_ONE ->
            context.getString(R.string.play_mode_repeat_one)
        repeatMode == Player.REPEAT_MODE_ALL ->
            context.getString(R.string.play_mode_repeat_all)
        else -> context.getString(R.string.play_mode_sequential)
    }

private fun PlaybackQueueSnapshot.withCurrentRating(
    mediaId: String,
    score: Int,
): PlaybackQueueSnapshot {
    val currentTrack = current ?: return this
    if (currentTrack.mediaId != mediaId) {
        return this
    }
    return copy(current = currentTrack.copy(score = score.coerceIn(0, 5)))
}

private const val QueueHistoryLimit = 50
