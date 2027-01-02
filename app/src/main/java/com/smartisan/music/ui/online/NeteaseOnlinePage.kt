package com.smartisan.music.ui.online

import androidx.compose.foundation.text.BasicText
import com.smartisan.music.ui.theme.LocalMusicColors

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.session.MediaBrowser
import com.smartisan.music.R
import com.smartisan.music.data.online.NeteaseAlbum
import com.smartisan.music.data.online.NeteaseArtist
import com.smartisan.music.data.online.NeteasePlaylist
import com.smartisan.music.data.online.NeteaseProgram
import com.smartisan.music.data.online.NeteaseRadio
import com.smartisan.music.data.online.NeteaseCommentResource
import com.smartisan.music.data.online.NeteaseRepository
import com.smartisan.music.data.online.NeteaseSearchType
import com.smartisan.music.data.online.NeteaseSong
import com.smartisan.music.data.online.OnlineNeteaseMediaIdPrefix
import com.smartisan.music.data.online.toOnlineMediaItems
import com.smartisan.music.data.playback.PlayHistoryStore
import com.smartisan.music.data.playback.mergeRecentSongs
import com.smartisan.music.playback.LocalAudioLibrary
import com.smartisan.music.playback.LocalPlaybackBrowser
import com.smartisan.music.playback.replaceQueueAndPlay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import com.smartisan.music.ui.components.MenuButton
import com.smartisan.music.ui.components.gridCircle
import com.smartisan.music.ui.components.gridLine
import com.smartisan.music.ui.components.gridPath
import com.smartisan.music.ui.components.gridPolyline
import com.smartisan.music.ui.components.gridRoundRect
import com.smartisan.music.ui.components.iconGrid
import com.smartisan.music.ui.components.SearchIconButton
import com.smartisan.music.ui.components.SmartisanTitleBar
import com.smartisan.music.ui.components.SmartisanTitleBarAction
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.components.smartisanPainterBackground
import com.smartisan.music.ui.library.LibrarySummaryRow
import com.smartisan.music.ui.library.libraryTexture
import com.smartisan.music.ui.songs.SongPlaybackState
import com.smartisan.music.ui.songs.rememberSongPlaybackState
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 在线模块内部的页面目标（不进入全局导航，独立栈管理）。 */
internal sealed interface OnlineTarget {
    data object LikedSongs : OnlineTarget

    data object DailyRecommend : OnlineTarget

    data class PlaylistDetail(val playlistId: Long, val title: String) : OnlineTarget

    data class AlbumDetail(val albumId: Long, val title: String) : OnlineTarget

    data class ArtistDetail(val artistId: Long, val title: String) : OnlineTarget

    data class RadioDetail(val radioId: Long, val title: String) : OnlineTarget

    data object Fm : OnlineTarget

    data object Recent : OnlineTarget

    data object ListenRecord : OnlineTarget

    data object Cloud : OnlineTarget

    data object Downloads : OnlineTarget

    data object ShortcutsEditor : OnlineTarget

    data object NewSongs : OnlineTarget

    data class Mv(val mvId: Long, val title: String, val artistName: String = "") : OnlineTarget

    data object Follows : OnlineTarget

    data object Followeds : OnlineTarget

    data object Profile : OnlineTarget

    data class PlaylistSquare(val category: String? = null) : OnlineTarget

    data object TopLists : OnlineTarget

    data object Artists : OnlineTarget

    data class Comments(
        val songId: Long,
        val title: String,
        val artist: String,
        val coverUrl: String? = null,
        val resource: NeteaseCommentResource = NeteaseCommentResource.Song,
    ) : OnlineTarget
}

internal fun playOnlineSongs(
    browser: MediaBrowser?,
    songs: List<NeteaseSong>,
    startIndex: Int = 0,
    sourcePlaylistId: Long = 0L,
    sourceName: String? = null,
) {
    if (songs.isEmpty()) return
    val items = songs.toOnlineMediaItems(sourcePlaylistId, sourceName)
    browser.replaceQueueAndPlay(items, startIndex)
    // 漫游（私人FM）：队列接近尾部自动续拉，不止一批三首。
    if (sourceName == "私人FM" && browser != null) {
        com.smartisan.music.ui.playback.FmSession.activate(browser)
    }
}

internal fun onlineMediaId(songId: Long): String = OnlineNeteaseMediaIdPrefix + songId

internal fun onlineTargetTitle(target: OnlineTarget): String {
    return when (target) {
        OnlineTarget.LikedSongs -> "我喜欢的音乐"
        OnlineTarget.DailyRecommend -> "每日推荐"
        is OnlineTarget.PlaylistDetail -> target.title
        is OnlineTarget.AlbumDetail -> target.title
        is OnlineTarget.ArtistDetail -> target.title
        is OnlineTarget.RadioDetail -> target.title
        OnlineTarget.Fm -> "私人FM"
        OnlineTarget.Recent -> "最近播放"
        OnlineTarget.ListenRecord -> "听歌排行"
        OnlineTarget.Cloud -> "我的音乐网盘"
        OnlineTarget.Downloads -> "下载管理"
        OnlineTarget.ShortcutsEditor -> "音乐应用"
        OnlineTarget.NewSongs -> "新歌速递"
        is OnlineTarget.Mv -> target.title
        OnlineTarget.Follows -> "我的关注"
        OnlineTarget.Followeds -> "我的粉丝"
        OnlineTarget.Profile -> "我的资料"
        is OnlineTarget.PlaylistSquare -> "歌单广场"
        OnlineTarget.TopLists -> "排行榜"
        OnlineTarget.Artists -> "艺术家"
        is OnlineTarget.Comments -> "评论"
    }
}

private val OnlineTabLabels = listOf("推荐", "电台", "音乐")

// 「我的」已移到底栏（mineOnly 实例），首页顶部不再有我的 tab。
private const val TabRecommend = 0
private const val TabRadio = 1
private const val TabMusic = 2

@Composable
internal fun NeteaseOnlinePage(
    modifier: Modifier = Modifier,
    onMenuClick: () -> Unit = {},
    requestedTab: Int? = null,
    mineOnly: Boolean = false,
    onSecondaryChanged: (Boolean) -> Unit = {},
    onRequestedTabConsumed: () -> Unit = {},
    onShortcutAction: (MineShortcutAction) -> Unit = {},
    onOpenWebDavSettings: () -> Unit = {},
    // 双实例常驻时只有当前层响应系统返回，不偷走其他页面的返回。
    active: Boolean = true,
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { NeteaseRepository.initialize(context) }

    val session by NeteaseRepository.session.collectAsState()
    val likedIds by NeteaseRepository.likedSongIds.collectAsState()
    val playbackState = rememberSongPlaybackState()
    val browser = LocalPlaybackBrowser.current
    val scope = rememberCoroutineScope()
    val stack = remember { mutableStateListOf<OnlineTarget>() }
    var tab by remember { mutableStateOf(TabRecommend) }
    val visitedTabs = remember { mutableStateListOf(TabRecommend) }
    LaunchedEffect(tab) { if (tab !in visitedTabs) visitedTabs.add(tab) }
    var searchOpen by remember { mutableStateOf(false) }
    var actionSong by remember { mutableStateOf<NeteaseSong?>(null) }
    var pendingDelete by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var mineReloadKey by remember { mutableStateOf(0) }
    // 「我的」滚动折叠：头部滚出后顶栏收成头像+昵称（录屏 0:36 起）。
    var mineCollapsed by remember { mutableStateOf(false) }

    // 抽屉账号行等外部请求：回首页并切到指定顶部标签，详情/搜索栈一并收起。
    LaunchedEffect(requestedTab) {
        val target = requestedTab ?: return@LaunchedEffect
        tab = target.coerceIn(OnlineTabLabels.indices)
        searchOpen = false
        stack.clear()
        onRequestedTabConsumed()
    }

    // 二级页（详情/搜索）通知外壳隐藏底栏，只留播放条。
    LaunchedEffect(stack.isNotEmpty(), searchOpen) {
        onSecondaryChanged(stack.isNotEmpty() || searchOpen)
    }

    val loginLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val cookie = NeteaseWebLoginActivity.cookieFromResult(result.data)
            if (result.resultCode == Activity.RESULT_OK && cookie != null) {
                scope.launch {
                    NeteaseRepository
                        .signInWithCookie(cookie)
                        .onSuccess { showOnlineToast(context, "已登录：" + it.nickname) }
                        .onFailure { showOnlineToast(context, "登录失败：" + (it.message ?: "未知错误")) }
                }
            }
        }

    fun open(target: OnlineTarget) {
        searchOpen = false
        stack.add(target)
    }

    fun play(songs: List<NeteaseSong>, startIndex: Int = 0) {
        // 来源名取当前详情页标题（歌单/专辑/歌手/每日推荐等真实页面名）。
        val sourceName =
            stack.lastOrNull()?.let(::onlineTargetTitle) ?: if (mineOnly) "我的" else OnlineTabLabels[tab]
        playOnlineSongs(browser, songs, startIndex, sourceName = sourceName)
    }

    fun confirmDeletePlaylist(playlistId: Long, playlistName: String) {
        pendingDelete = playlistId to playlistName
    }

    fun deletePlaylist() {
        val target = pendingDelete ?: return
        pendingDelete = null
        scope.launch {
            NeteaseRepository
                .deletePlaylist(target.first)
                .onSuccess {
                    showOnlineToast(context, "已删除歌单：" + target.second)
                    mineReloadKey++
                    if (stack.lastOrNull() is OnlineTarget.PlaylistDetail &&
                        (stack.last() as OnlineTarget.PlaylistDetail).playlistId == target.first
                    ) {
                        stack.removeAt(stack.lastIndex)
                    }
                }
                .onFailure { showOnlineToast(context, "删除失败：" + (it.message ?: "未知错误")) }
        }
    }

    val login: () -> Unit = {
        loginLauncher.launch(NeteaseWebLoginActivity.createIntent(context))
    }

    BackHandler(enabled = active && (stack.isNotEmpty() || searchOpen)) {
        if (searchOpen) searchOpen = false
        else if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
    }

    val mineRoot = mineOnly && stack.isEmpty() && !searchOpen
    val resources = LocalResources.current
        val immersiveDetail = !searchOpen && stack.lastOrNull().let { target ->
            target is OnlineTarget.PlaylistDetail ||
                target is OnlineTarget.AlbumDetail ||
                target is OnlineTarget.ArtistDetail
        }
        val ownHeader = searchOpen || stack.lastOrNull().let { target ->
            target is OnlineTarget.Cloud || target is OnlineTarget.ShortcutsEditor
        }
        val topBar: @Composable () -> Unit = {
        if (!immersiveDetail && !ownHeader) {
            if (searchOpen || stack.isNotEmpty()) {
                SmartisanTitleBar(
                    title =
                        if (searchOpen) resources.getString(R.string.tab_local_search)
                        else onlineTargetTitle(stack.last()),
                    navigationIcon =
                        SmartisanTitleBarAction(
                            iconRes = R.drawable.standard_icon_back_selector,
                            contentDescription = resources.getString(R.string.back),
                            onClick = {
                                if (searchOpen) {
                                    searchOpen = false
                                } else if (stack.isNotEmpty()) {
                                    stack.removeAt(stack.lastIndex)
                                }
                            },
                        ),
                )
            } else {
                HomeTopBar(
                    selectedTab = tab,
                    onTabSelected = {
                        tab = it
                        mineCollapsed = false
                    },
                    onMenuClick = onMenuClick,
                    onSearchClick = { searchOpen = true },
                    mineCollapsed = mineCollapsed && mineOnly,
                    mineOnly = mineOnly,
                    immersiveMine = mineRoot && !mineCollapsed,
                )
            }
        }
        }
    Box(modifier.fillMaxSize().libraryTexture()) {
    Column(Modifier.fillMaxSize()) {
        // 我的页头部背景图全幅沉浸到状态栏顶：顶栏浮在背景图上，不再
        // 用渐变条截断；其余页面顶栏仍在内容上方排版。
        if (!mineRoot) topBar()
        if (mineOnly) {
            // 「我的」常驻：进二级页/搜索时只盖住不销毁，返回不重加载、
            // 滚动位置与已加载歌单都保留；刷新走下拉刷新。
            Box(Modifier.fillMaxWidth().weight(1f)) {
                Box(
                    Modifier.fillMaxSize()
                        .then(
                            if (mineRoot) Modifier
                            else Modifier.clearAndSetSemantics { }
                                .pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            // Initial pass 先于子组件消费，
                                            // 常驻我的页在搜索/二级页下不吃点击。
                                            awaitPointerEvent(PointerEventPass.Initial)
                                                .changes.forEach { it.consume() }
                                        }
                                    }
                                },
                        ),
                ) {
                    OnlineMineContent(
                        reloadKey = mineReloadKey,
                        loggedIn = session.loggedIn,
                        profile = session.profile,
                        onLogin = login,
                        onPlayWithSource = { songs, playlistId, sourceName ->
                            playOnlineSongs(browser, songs, 0, playlistId, sourceName)
                        },
                        onOpen = ::open,
                        onRequestDeletePlaylist = ::confirmDeletePlaylist,
                        onShortcutAction = onShortcutAction,
                        onCollapseChange = { mineCollapsed = it },
                        collapsedTopInset = mineCollapsed,
                    )
                }
                if (searchOpen || stack.isNotEmpty()) {
                    Box(
                        Modifier.fillMaxSize()
                            .background(LocalMusicColors.current.pageBackground),
                    ) {
                        if (searchOpen) {
                            OnlineSearchContent(
                                likedIds = likedIds,
                                playbackState = playbackState,
                                onPlay = ::play,
                                onTrackMore = { actionSong = it },
                                onOpen = ::open,
                                onBack = { searchOpen = false },
                            )
                        } else {
                            OnlineTargetBody(
                                browser = browser,
                                target = stack.last(),
                                likedIds = likedIds,
                                playbackState = playbackState,
                                loggedIn = session.loggedIn,
                                onLogin = login,
                                onBack = {
                                    if (stack.isNotEmpty()) {
                                        stack.removeAt(stack.lastIndex)
                                    }
                                },
                                onSearch = { searchOpen = true },
                                onPlay = ::play,
                                onTrackMore = { actionSong = it },
                                onOpen = ::open,
                                onRequestDeletePlaylist = ::confirmDeletePlaylist,
                                onOpenWebDavSettings = onOpenWebDavSettings,
                            )
                        }
                    }
                }
            }
        } else if (searchOpen) {
            OnlineSearchContent(
                likedIds = likedIds,
                playbackState = playbackState,
                onPlay = ::play,
                onTrackMore = { actionSong = it },
                onOpen = ::open,
                onBack = { searchOpen = false },
            )
        } else if (stack.isNotEmpty()) {
            OnlineTargetBody(
                browser = browser,
                target = stack.last(),
                likedIds = likedIds,
                playbackState = playbackState,
                loggedIn = session.loggedIn,
                onLogin = login,
                onBack = { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) },
                onSearch = { searchOpen = true },
                onPlay = ::play,
                onTrackMore = { actionSong = it },
                onOpen = ::open,
                onRequestDeletePlaylist = ::confirmDeletePlaylist,
                onOpenWebDavSettings = onOpenWebDavSettings,
            )
        } else {
            Box(Modifier.fillMaxSize()) {
                visitedTabs.forEach { visitedTab ->
                    val active = visitedTab == tab
                    val layerAlpha by animateFloatAsState(if (active) 1f else 0f, tween(240), label = "home tab alpha")
                    Box(
                        Modifier.fillMaxSize().zIndex(if (active) 1f else 0f)
                            .graphicsLayer { alpha = layerAlpha }
                            .then(if (active) Modifier else Modifier.clearAndSetSemantics { }.pointerInput(Unit) {
                                awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
                            }),
                    ) {
                        when (visitedTab) {
                            TabRecommend -> OnlineRecommendContent(session.loggedIn, ::open, { open(OnlineTarget.PlaylistSquare()) }, ::play, login)
                            TabRadio -> OnlineRadioContent(onOpen = ::open)
                            else -> OnlineMusicTabContent(::open, ::play) { tab = it }
                        }
                    }
                }
            }
        }
    }
    if (mineRoot) {
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth()) { topBar() }
    }
    }

    pendingDelete?.let { (playlistId, playlistName) ->
        NeteaseDeletePlaylistDialog(
            playlistName = playlistName,
            onDismiss = { pendingDelete = null },
            onConfirm = ::deletePlaylist,
        )
    }

    actionSong?.let { song ->
        NeteaseSongActionSheet(
            song = song,
            liked = song.id in likedIds,
            onDismiss = { actionSong = null },
            onToast = { showOnlineToast(context, it) },
            onOpenComments = {
                actionSong = null
                open(
                    OnlineTarget.Comments(
                        songId = song.id,
                        title = song.name,
                        artist = song.artistText,
                        coverUrl = song.coverUrl,
                    )
                )
            },
            onOpenArtist = { artistId, artistName ->
                actionSong = null
                open(OnlineTarget.ArtistDetail(artistId, artistName))
            },
            onOpenAlbum = { albumId, albumName ->
                actionSong = null
                open(OnlineTarget.AlbumDetail(albumId, albumName))
            },
        )
    }
}

/**
 * 首页顶部（图三）：左汉堡 + 中间横向可滑动文字标签 + 右搜索，柔和彩色渐变
 * 氛围向下淡出到页面底色；深色模式用深色渐变。标签只放真实已有内容。
 */
@Composable
private fun HomeTopBar(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    onMenuClick: () -> Unit,
    onSearchClick: () -> Unit,
    mineCollapsed: Boolean = false,
    mineOnly: Boolean = false,
    onSecondaryChanged: (Boolean) -> Unit = {},
    immersiveMine: Boolean = false,
) {
    val dark = LocalMusicColors.current.isDark
    val pageBackground = LocalMusicColors.current.pageBackground
    val listState = rememberLazyListState()
    LaunchedEffect(selectedTab) {
        if (selectedTab in 0 until listState.layoutInfo.totalItemsCount) listState.animateScrollToItem(selectedTab)
    }
    Box(Modifier.fillMaxWidth()) {
        if (!immersiveMine) {
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        if (dark)
                            listOf(Color(0xFF241F2E), Color(0xFF1E2433), Color(0xFF18222B))
                        else
                            listOf(Color(0xFFFFE9D2), Color(0xFFF9E3EE), Color(0xFFDEE9FF))
                    )
                )
        )
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.55f to pageBackground.copy(alpha = 0.45f),
                        1f to pageBackground,
                    )
                )
        )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(
                    top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 1.dp,
                    start = 4.dp,
                    end = 4.dp,
                    bottom = 2.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 沉浸态浮在用户背景图上：图标白色可读；折叠/首页按主题。
            val foreground = if (immersiveMine || dark) Color.White else Color(0xFF22252B)
            MenuButton(color = foreground, onClick = onMenuClick)
            if (mineCollapsed || mineOnly) {
                Spacer(Modifier.weight(1f))
            } else
            LazyRow(
                state = listState,
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                itemsIndexed(OnlineTabLabels, key = { index, label -> (label).toString() + "-" + index }) { index, label ->
                    val selected = index == selectedTab
                    Column(
                        Modifier
                            .heightIn(min = 44.dp)
                            .semantics { this.selected = selected }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                                onClick = smartisanClick { onTabSelected(index) },
                            )
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        androidx.compose.foundation.text.BasicText(
                            label,
                            style =
                                TextStyle(
                                    color =
                                        if (selected) foreground
                                        else if (dark) Color.White.copy(alpha = 0.55f)
                                        else Color(0xFF8A8F98),
                                    fontSize = 15.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                ),
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(3.dp))
                        val underlineWidth by animateDpAsState(
                            targetValue = if (selected) 20.dp else 0.dp,
                            animationSpec = tween(220),
                            label = "home tab underline",
                        )
                        Box(
                            Modifier
                                .width(20.dp)
                                .height(3.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier
                                    .width(underlineWidth)
                                    .height(2.5.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(foreground)
                            )
                        }
                    }
                }
            }
            SearchIconButton(
                color = foreground,
                description = stringResource(R.string.tab_local_search),
                onClick = onSearchClick,
            )
        }
    }
}

/** 推荐顶部横向大卡（图三）：大圆角、封面/渐变底、左下标题+副标题，第三张露边。 */
@Composable
private fun OnlineHeroCard(
    coverUrl: String?,
    title: String,
    subtitle: String,
    showPlay: Boolean,
    gradient: List<Color>,
    showVinyl: Boolean = false,
    cardWidth: Dp = 132.dp,
    cardHeight: Dp = 182.dp,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .width(cardWidth)
            .height(cardHeight)
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.verticalGradient(gradient))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
    ) {
        if (!coverUrl.isNullOrBlank()) {
            NeteaseCover(
                url = coverUrl,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 8.dp,
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.52f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.62f),
                        )
                    )
            )
        }
        if (showVinyl) {
            OnlineVinylDisc(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 14.dp, end = 12.dp)
                    .size(64.dp)
            )
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    androidx.compose.foundation.text.BasicText(
                        title,
                        style =
                            TextStyle(
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    androidx.compose.foundation.text.BasicText(
                        subtitle,
                        style =
                            TextStyle(
                                color = Color.White.copy(alpha = 0.78f),
                                fontSize = 11.sp,
                            ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (showPlay) {
                    Canvas(Modifier.size(20.dp)) {
                        val grid = iconGrid()
                        gridPath(
                            grid,
                            grid.playPath(left = 7.5f, top = 5f, right = 19f, bottom = 19f),
                            Color.White,
                            filled = true,
                            widthUnits = 1.6f,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineTargetBody(
    browser: MediaBrowser?,
    target: OnlineTarget,
    likedIds: Set<Long>,
    playbackState: SongPlaybackState,
    loggedIn: Boolean,
    onLogin: () -> Unit,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onPlay: (List<NeteaseSong>, Int) -> Unit,
    onTrackMore: (NeteaseSong) -> Unit,
    onOpen: (OnlineTarget) -> Unit,
    onRequestDeletePlaylist: (Long, String) -> Unit,
    onOpenWebDavSettings: () -> Unit = {},
) {
    when (target) {
        OnlineTarget.LikedSongs ->
            OnlineSongListPage(
                title = "我喜欢的音乐",
                likedIds = likedIds,
                playbackState = playbackState,
                onPlay = onPlay,
                onTrackMore = onTrackMore,
                loggedIn = loggedIn,
                onLogin = onLogin,
            ) { NeteaseRepository.refreshLikes().thenLoadLikedSongs() }
        OnlineTarget.DailyRecommend ->
            OnlineSongListPage(
                title = "每日推荐",
                likedIds = likedIds,
                playbackState = playbackState,
                onPlay = onPlay,
                onTrackMore = onTrackMore,
                loggedIn = loggedIn,
                onLogin = onLogin,
            ) { NeteaseRepository.recommendSongs(50) }
        is OnlineTarget.PlaylistDetail ->
            OnlinePlaylistDetailPage(
                playlistId = target.playlistId,
                fallbackTitle = target.title,
                likedIds = likedIds,
                playbackState = playbackState,
                loggedIn = loggedIn,
                onLogin = onLogin,
                onBack = onBack,
                onSearch = onSearch,
                onPlay = { songs, index ->
                    playOnlineSongs(browser, songs, index, target.playlistId, target.title)
                },
                onTrackMore = onTrackMore,
                onOpen = onOpen,
                onRequestDeletePlaylist = onRequestDeletePlaylist,
            )
        is OnlineTarget.AlbumDetail ->
            OnlineAlbumDetailPage(
                albumId = target.albumId,
                fallbackTitle = target.title,
                likedIds = likedIds,
                playbackState = playbackState,
                loggedIn = loggedIn,
                onLogin = onLogin,
                onBack = onBack,
                onSearch = onSearch,
                onPlay = onPlay,
                onTrackMore = onTrackMore,
                onOpen = onOpen,
            )
        is OnlineTarget.ArtistDetail ->
            OnlineArtistDetailPage(
                artistId = target.artistId,
                fallbackTitle = target.title,
                likedIds = likedIds,
                playbackState = playbackState,
                loggedIn = loggedIn,
                onLogin = onLogin,
                onBack = onBack,
                onSearch = onSearch,
                onPlay = onPlay,
                onTrackMore = onTrackMore,
                onOpen = onOpen,
            )
        is OnlineTarget.RadioDetail ->
            OnlineRadioDetailPage(
                radioId = target.radioId,
                fallbackTitle = target.title,
                playbackState = playbackState,
                onPlay = onPlay,
            )
        OnlineTarget.Fm ->
            OnlineFmPage(
                likedIds = likedIds,
                playbackState = playbackState,
                onPlay = onPlay,
                onTrackMore = onTrackMore,
            )
        OnlineTarget.Recent -> {
            // 最近播放：本地历史（播放即写入）与云端 record 合并去重；
            // 未登录只看本地。历史变化时整页重载，刚播的立即出现在最前。
            val context = LocalContext.current
            val historyStore = remember { PlayHistoryStore(context.applicationContext) }
            val historyEntries by historyStore.entries.collectAsState(initial = emptyList())
            val localEntries = historyEntries.filter { !it.isOnline }
            var localItems by remember {
                mutableStateOf<Map<String, androidx.media3.common.MediaItem>>(emptyMap())
            }
            LaunchedEffect(localEntries.map { it.localMediaId }) {
                if (localEntries.isEmpty()) {
                    localItems = emptyMap()
                } else {
                    localItems = withContext(Dispatchers.IO) {
                        runCatching {
                            LocalAudioLibrary(context.applicationContext)
                                .getAudioItemsByIds(localEntries.map { it.localMediaId })
                                .associateBy { it.mediaId }
                        }.getOrDefault(emptyMap())
                    }
                }
            }
            androidx.compose.runtime.key(historyEntries.firstOrNull()?.playedAtMs ?: 0L) {
                OnlineSongListPage(
                    title = "最近播放",
                    likedIds = likedIds,
                    playbackState = playbackState,
                    onPlay = onPlay,
                    onTrackMore = onTrackMore,
                    loggedIn = loggedIn,
                    onLogin = onLogin,
                    header = if (localEntries.isEmpty()) {
                        null
                    } else {
                        {
                            Column(
                                Modifier.background(
                                    com.smartisan.music.ui.theme.LocalMusicColors
                                        .current.pageBackground
                                )
                            ) {
                                OnlineSectionTitle("本地最近播放")
                                localEntries.take(50).forEach { entry ->
                                    val item = localItems[entry.localMediaId]
                                    OnlineCellRow(
                                        coverUrl = entry.coverUrl,
                                        localArtworkItem = item,
                                        title = entry.title,
                                        subtitle = listOf(entry.artist, entry.album)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" - ")
                                            .ifBlank { "本地歌曲" },
                                        onClick = {
                                            if (item != null) {
                                                val queue = localEntries
                                                    .mapNotNull { localItems[it.localMediaId] }
                                                browser.replaceQueueAndPlay(
                                                    queue,
                                                    queue.indexOf(item).coerceAtLeast(0),
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    },
                ) {
                    val local = historyStore.current()
                    val cloud = if (loggedIn) {
                        NeteaseRepository.recentSongs(100).getOrDefault(emptyList())
                    } else {
                        emptyList()
                    }
                    val merged = mergeRecentSongs(local, cloud)
                    if (merged.isEmpty() && local.none { !it.isOnline }) {
                        Result.failure(
                            IllegalStateException(
                                if (loggedIn) "还没有播放记录，播一首歌就会出现在这里"
                                else "还没有播放记录，播一首歌就会出现在这里；登录后同步云端记录",
                            ),
                        )
                    } else {
                        Result.success(merged)
                    }
                }
            }
        }
        OnlineTarget.ListenRecord ->
            ListenRecordPage(
                likedIds = likedIds,
                playbackState = playbackState,
                loggedIn = loggedIn,
                onLogin = onLogin,
                onPlay = onPlay,
                onTrackMore = onTrackMore,
            )
        OnlineTarget.Cloud ->
            OnlineCloudPage(
                loggedIn = loggedIn,
                likedIds = likedIds,
                playbackState = playbackState,
                onLogin = onLogin,
                onBack = onBack,
                onPlay = { songs, index ->
                    playOnlineSongs(browser, songs, index, 0L, "我的音乐网盘")
                },
                onTrackMore = onTrackMore,
                onOpenWebDavSettings = onOpenWebDavSettings,
            )
        OnlineTarget.Downloads ->
            DownloadManagerPage(onBack = onBack)
        OnlineTarget.ShortcutsEditor -> {
            val context = androidx.compose.ui.platform.LocalContext.current
            val store = remember {
                com.smartisan.music.data.settings.MineShortcutsStore(
                    context.applicationContext,
                )
            }
            val scope = rememberCoroutineScope()
            val stored by store.shortcutIds.collectAsState(initial = null)
            MineShortcutsEditorPage(
                selectedIds = stored ?: MineShortcutAction.defaultIds,
                onChange = { ids -> scope.launch { store.setShortcutIds(ids) } },
                onBack = onBack,
            )
        }
        OnlineTarget.NewSongs ->
            OnlineSongListPage(
                title = "新歌速递",
                likedIds = likedIds,
                playbackState = playbackState,
                onPlay = onPlay,
                onTrackMore = onTrackMore,
                loggedIn = loggedIn,
                onLogin = onLogin,
            ) { NeteaseRepository.newSongs() }
        is OnlineTarget.Mv ->
            MvPlayerPage(
                mvId = target.mvId,
                title = target.title,
                artistName = target.artistName,
                onBack = onBack,
            )
        OnlineTarget.Profile -> OnlineProfilePage(onBack = onBack)
        is OnlineTarget.PlaylistSquare ->
            OnlinePlaylistTabContent(onOpen = onOpen, requestedCategory = target.category)
        OnlineTarget.TopLists -> OnlineTopListsPage(onOpen = onOpen)
        OnlineTarget.Artists -> OnlineArtistTabContent(onOpen = onOpen)
        OnlineTarget.Follows -> OnlineUserListPage(follows = true)
        OnlineTarget.Followeds -> OnlineUserListPage(follows = false)
        is OnlineTarget.Comments ->
            OnlineResourceCommentsPage(
                resource = target.resource,
                resourceId = target.songId,
                title = target.title,
                subtitle = target.artist,
                coverUrl = target.coverUrl,
            )
    }
}

private suspend fun Result<Set<Long>>.thenLoadLikedSongs(): Result<List<NeteaseSong>> {
    val ids = getOrElse { return Result.failure(it) }.toList()
    if (ids.isEmpty()) return Result.success(emptyList())
    return NeteaseRepository.songDetail(ids)
}

private fun weekdayLabel(): String {
    val labels = listOf("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")
    val index = (java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7
    return labels[index]
}


/** 首页区块标题（对照参考图）：16sp 加粗黑/白，右侧小字动作，无分组条底色。 */
@Composable
internal fun HomeSectionTitle(
    title: String,
    action: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, top = 22.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OnlineText(
            text = title,
            size = 16,
            weight = FontWeight.Bold,
            color = LocalMusicColors.current.textEmphasis,
            modifier = Modifier.weight(1f),
        )
        if (action != null && onActionClick != null) {
            OnlineText(
                text = action + " ›",
                size = 12,
                color = LocalMusicColors.current.textTertiary,
                modifier =
                    Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = smartisanClick(onActionClick),
                        )
                        .padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
            )
        }
    }
}

/** 首页横向封面卡：108dp 方封面圆角 8，标题 13sp 两行，副标题 11sp。 */
@Composable
private fun HomeCoverCard(
    coverUrl: String?,
    title: String,
    subtitle: String?,
    badgeText: String? = null,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .width(108.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
    ) {
        Box(Modifier.size(108.dp).clip(RoundedCornerShape(8.dp))) {
            NeteaseCover(
                url = coverUrl,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 8.dp,
            )
            if (!badgeText.isNullOrBlank()) {
                OnlineText(
                    text = badgeText,
                    size = 10,
                    color = Color.White,
                    modifier =
                        Modifier.align(Alignment.TopStart)
                            .padding(6.dp)
                            .background(
                                Color.Black.copy(alpha = 0.32f),
                                RoundedCornerShape(999.dp),
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Canvas(
                Modifier.align(Alignment.BottomEnd).padding(7.dp).size(15.dp)
            ) {
                val grid = iconGrid()
                gridPath(
                    grid,
                    grid.playPath(left = 7.5f, top = 5f, right = 19f, bottom = 19f),
                    Color.White,
                    filled = true,
                    widthUnits = 1.6f,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        OnlineText(
            text = title,
            size = 13,
            weight = FontWeight.Medium,
            color = LocalMusicColors.current.textPrimary,
            maxLines = 2,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            OnlineText(
                text = subtitle,
                size = 11,
                color = LocalMusicColors.current.textTertiary,
            )
        }
    }
}

/** 紧凑列表行（热歌榜/歌单/我的歌单共用）：封面 48dp 圆角 6，名 14sp，副 11sp 灰，无分割线。 */
@Composable
private fun HomeListRow(
    coverUrl: String?,
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)?,
    onLongClick: (() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = smartisanClick(onClick),
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NeteaseCover(
            url = coverUrl,
            modifier = Modifier.size(48.dp),
            cornerRadius = 6.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            OnlineText(
                text = title,
                size = 14,
                color = LocalMusicColors.current.textEmphasis,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                OnlineText(
                    text = subtitle,
                    size = 11,
                    color = LocalMusicColors.current.textTertiary,
                )
            }
        }
        if (onLongClick != null) {
            OnlineText(
                text = "⋮",
                size = 16,
                color = LocalMusicColors.current.textTertiary,
                modifier =
                    Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = smartisanClick(onLongClick),
                        )
                        .padding(horizontal = 6.dp, vertical = 8.dp),
            )
        }
    }
}

/** 首页功能卡（新歌速递/今日节目）：紧凑浅底圆角 8，标题 16sp，右侧叠封面 48dp。 */
@Composable
private fun HomeFeatureCard(
    label: String,
    title: String,
    subtitle: String,
    covers: List<String?>,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(LocalMusicColors.current.surfaceRaised)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            OnlineText(
                text = label,
                size = 11,
                weight = FontWeight.Bold,
                color = LocalMusicColors.current.playingRed,
            )
            Spacer(Modifier.height(4.dp))
            OnlineText(
                text = title,
                size = 16,
                weight = FontWeight.Bold,
                color = LocalMusicColors.current.textEmphasis,
            )
            Spacer(Modifier.height(3.dp))
            OnlineText(
                text = subtitle,
                size = 12,
                color = LocalMusicColors.current.textTertiary,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy((-12).dp)) {
            covers.take(3).forEach { url ->
                NeteaseCover(
                    url = url,
                    modifier = Modifier.size(48.dp),
                    cornerRadius = 6.dp,
                )
            }
        }
    }
}

/** 首页歌曲行（录屏「根据…为你推荐」）：48dp 封面圆角 6、歌名 14sp、歌手 11sp 灰、行尾播放三角。 */
@Composable
private fun HomeSongRow(song: NeteaseSong, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NeteaseCover(
            url = song.coverUrl,
            modifier = Modifier.size(48.dp),
            cornerRadius = 6.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            OnlineText(
                text = song.name,
                size = 14,
                weight = FontWeight.Medium,
                color = LocalMusicColors.current.textEmphasis,
            )
            Spacer(Modifier.height(3.dp))
            OnlineText(
                text = song.artistText,
                size = 11,
                color = LocalMusicColors.current.textTertiary,
            )
        }
        Canvas(Modifier.size(18.dp)) {
            val grid = iconGrid()
            gridPath(
                grid,
                grid.playPath(left = 7.5f, top = 5f, right = 19f, bottom = 19f),
                Color(0xFF9AA0A8),
                filled = true,
                widthUnits = 1.6f,
            )
        }
    }
}

/** 首页歌曲区块：每页三首，横向左滑看更多（官方版式），底部小圆点页码。 */
@Composable
private fun HomeSongPager(songs: List<NeteaseSong>, onPlay: (List<NeteaseSong>, Int) -> Unit) {
    val pages = remember(songs) { songs.chunked(3) }
    if (pages.isEmpty()) return
    val pagerState = rememberPagerState(pageCount = { pages.size })
    Column {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth().height(180.dp),
            // 最后一页只有一两首时顶对齐，不居中。
            verticalAlignment = Alignment.Top,
        ) { page ->
            Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Top,
            ) {
                pages.getOrNull(page).orEmpty().forEachIndexed { row, song ->
                    HomeSongRow(song) { onPlay(songs, page * 3 + row) }
                }
            }
        }
        if (pages.size > 1) {
            Row(
                Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                pages.indices.forEach { index ->
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .size(if (index == pagerState.currentPage) 6.dp else 5.dp)
                            .clip(CircleShape)
                            .background(
                                if (index == pagerState.currentPage) {
                                    LocalMusicColors.current.textTertiary
                                } else {
                                    LocalMusicColors.current.dividerSoft
                                }
                            )
                    )
                }
            }
        }
    }
}

/** 最近常听小卡（录屏）：84dp 方封面，歌名压在封面左下，歌手在封面下。 */
@Composable
private fun HomeRecentCard(song: NeteaseSong, onClick: () -> Unit) {
    Column(
        Modifier
            .width(84.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
    ) {
        Box(Modifier.size(84.dp).clip(RoundedCornerShape(8.dp))) {
            NeteaseCover(
                url = song.coverUrl,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 8.dp,
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.55f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.66f),
                        )
                    )
            )
            OnlineText(
                text = song.name,
                size = 11,
                weight = FontWeight.Medium,
                color = Color.White,
                maxLines = 2,
                modifier = Modifier.align(Alignment.BottomStart).padding(7.dp),
            )
        }
        Spacer(Modifier.height(5.dp))
        OnlineText(
            text = song.artistText,
            size = 11,
            color = LocalMusicColors.current.textTertiary,
        )
    }
}

/** 排行榜大卡（录屏）：108dp 渐变方卡，榜名居中白字，左上播放量，右下播放三角，下方首数。 */
@Composable
private fun HomeRankCard(playlist: NeteasePlaylist, index: Int, onClick: () -> Unit) {
    val gradients =
        listOf(
            listOf(Color(0xFFF48FB1), Color(0xFFEC407A)),
            listOf(Color(0xFFFF8A65), Color(0xFFE53935)),
            listOf(Color(0xFF7E57C2), Color(0xFF4527A0)),
            listOf(Color(0xFF26A69A), Color(0xFF00695C)),
            listOf(Color(0xFF42A5F5), Color(0xFF1565C0)),
            listOf(Color(0xFFFFCA28), Color(0xFFF57F17)),
        )
    Column(
        Modifier
            .width(108.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
    ) {
        Box(
            Modifier
                .size(108.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Brush.linearGradient(gradients[index % gradients.size]))
        ) {
            if (playlist.playCount > 0L) {
                OnlineText(
                    text = "▶ " + formatPlayCount(playlist.playCount),
                    size = 10,
                    color = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                )
            }
            OnlineText(
                text = playlist.name,
                size = 17,
                weight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 8.dp),
            )
            Canvas(
                Modifier.align(Alignment.BottomEnd).padding(8.dp).size(16.dp)
            ) {
                val grid = iconGrid()
                gridPath(
                    grid,
                    grid.playPath(left = 7.5f, top = 5f, right = 19f, bottom = 19f),
                    Color.White,
                    filled = true,
                    widthUnits = 1.6f,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        OnlineText(
            text =
                if (playlist.trackCount > 0) playlist.trackCount.toString() + " 首歌曲"
                else playlist.creatorName,
            size = 11,
            color = LocalMusicColors.current.textTertiary,
            maxLines = 2,
        )
    }
}

/** 每周新热趋势竖卡（录屏）：104x140 封面，歌名压左下，歌手在封面下。 */
@Composable
private fun HomePortraitCard(song: NeteaseSong, onClick: () -> Unit) {
    Column(
        Modifier
            .width(104.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
    ) {
        Box(
            Modifier.width(104.dp).height(140.dp).clip(RoundedCornerShape(8.dp))
        ) {
            NeteaseCover(
                url = song.coverUrl,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 8.dp,
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.6f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.66f),
                        )
                    )
            )
            OnlineText(
                text = song.name,
                size = 13,
                weight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                modifier = Modifier.align(Alignment.BottomStart).padding(9.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        OnlineText(
            text = song.artistText,
            size = 11,
            color = LocalMusicColors.current.textTertiary,
            maxLines = 2,
        )
    }
}

/**
 * 首页推荐信息流（录屏 0:00-0:14 版式）：每日推荐/心动模式/听点灵感大卡行、
 * 根据「某歌」为你推荐（相似歌曲接口）、最近常听（最近播放接口）、
 * 根据你喜爱的歌曲推荐（红心种子相似歌曲）、推荐歌单横滑、排行榜横滑、
 * 每周新热趋势（新歌接口）。无真实接口的区块（年度报告/调研/关注艺人
 * 新动向/热门节目/SVIP 专属）不放；任一接口失败只隐藏该区块。
 */
@Composable
private fun OnlineRecommendContent(
    loggedIn: Boolean,
    onOpen: (OnlineTarget) -> Unit,
    onSelectPlaylistTab: () -> Unit,
    onPlay: (List<NeteaseSong>, Int) -> Unit,
    onLogin: () -> Unit,
) {
    var playlists by remember { mutableStateOf<List<NeteasePlaylist>>(emptyList()) }
    var topLists by remember { mutableStateOf<List<NeteasePlaylist>>(emptyList()) }
    var daily by remember { mutableStateOf<List<NeteaseSong>>(emptyList()) }
    // 最近常听：本地播放历史（实时）与云端 record 合并去重，未登录只用本地。
    var cloudRecent by remember { mutableStateOf<List<NeteaseSong>>(emptyList()) }
    val historyContext = LocalContext.current
    val historyStore = remember { PlayHistoryStore(historyContext.applicationContext) }
    val historyEntries by historyStore.entries.collectAsState(initial = emptyList())
    val recent = remember(historyEntries, cloudRecent) {
        mergeRecentSongs(historyEntries, cloudRecent).take(12)
    }
    var newSongs by remember { mutableStateOf<List<NeteaseSong>>(emptyList()) }
    var failed by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val browser = LocalPlaybackBrowser.current

    LaunchedEffect(reloadKey, loggedIn) {
        failed = false
        if (reloadKey > 0) refreshing = true
        coroutineScope {
            launch {
                NeteaseRepository
                    .recommendSongs(50)
                    .onSuccess { daily = it }
                    .onFailure { failed = true }
            }
            launch {
                NeteaseRepository
                    .personalizedPlaylists(9)
                    .onSuccess { playlists = it }
                    .onFailure { failed = true }
            }
            launch {
                NeteaseRepository.newSongs().onSuccess { newSongs = it }
            }
            if (loggedIn) {
                launch {
                    NeteaseRepository.recentSongs(30).onSuccess { cloudRecent = it }
                }
            } else {
                cloudRecent = emptyList()
            }
        }
        refreshing = false
    }

    // 「根据 X 为你推荐」种子：最近播放首曲优先，没有则每日推荐首曲；
    // 相似歌曲接口拿不到就整区不显示，不拿别的列表冒充。
    val seedSong = recent.firstOrNull() ?: daily.firstOrNull()
    var similar by remember { mutableStateOf<List<NeteaseSong>>(emptyList()) }
    var similarSeedId by remember { mutableStateOf(0L) }
    LaunchedEffect(seedSong?.id) {
        val seed = seedSong ?: return@LaunchedEffect
        if (seed.id == similarSeedId) return@LaunchedEffect
        similarSeedId = seed.id
        // 多拉：种子 + 最近/每日第二首的相似合并去重，够左滑多页。
        val secondSeed = (recent + daily).firstOrNull { it.id != seed.id }
        val merged = linkedMapOf<Long, NeteaseSong>()
        NeteaseRepository.similarSongs(seed.id).getOrNull()
            ?.forEach { if (it.id != seed.id) merged[it.id] = it }
        if (secondSeed != null) {
            NeteaseRepository.similarSongs(secondSeed.id).getOrNull()
                ?.forEach { if (it.id != seed.id) merged.putIfAbsent(it.id, it) }
        }
        similar = merged.values.take(18)
    }

    // 「根据你喜爱的歌曲推荐」种子：红心列表首曲的相似歌曲；与上一区同种子时不重复放。
    var likedSimilar by remember { mutableStateOf<List<NeteaseSong>>(emptyList()) }
    var likedCoverUrl by remember { mutableStateOf<String?>(null) }
    var likedSeedId by remember { mutableStateOf(0L) }
    // 心动/私人雷达/私人FM 卡封面 = 各自播放的第一首歌封面。
    var heartCoverUrl by remember { mutableStateOf<String?>(null) }
    var radarCoverUrl by remember { mutableStateOf<String?>(null) }
    var fmCoverUrl by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(loggedIn, reloadKey) {
        if (!loggedIn) return@LaunchedEffect
        radarCoverUrl =
            NeteaseRepository.playlistDetail(3136952023L).getOrNull()
                ?.songs?.firstOrNull()?.coverUrl
        fmCoverUrl =
            NeteaseRepository.fmSongs().getOrNull()?.firstOrNull()?.coverUrl
    }
    LaunchedEffect(loggedIn) {
        if (!loggedIn) {
            likedSimilar = emptyList()
            likedCoverUrl = null
            return@LaunchedEffect
        }
        val likedIds = NeteaseRepository.refreshLikes().getOrNull().orEmpty()
        val firstLikedId = likedIds.firstOrNull() ?: return@LaunchedEffect
        likedSeedId = firstLikedId
        val likedSong =
            NeteaseRepository.songDetail(listOf(firstLikedId)).getOrNull()?.firstOrNull()
        likedCoverUrl = likedSong?.coverUrl
        // 心动第一首：以红心首曲为种子预取 intelligence 第一首封面。
        val likedPlaylistId =
            NeteaseRepository.userPlaylists().getOrNull()
                ?.firstOrNull { it.specialType == 5 || it.name.contains("我喜欢") }?.id
        if (likedPlaylistId != null) {
            heartCoverUrl =
                NeteaseRepository.intelligenceSongs(likedPlaylistId, firstLikedId, 5)
                    .getOrNull()
                    ?.firstOrNull { it.id != firstLikedId }
                    ?.coverUrl
        }
        // 多拉：红心前三首的相似合并去重，够左滑多页。
        val merged = linkedMapOf<Long, NeteaseSong>()
        likedIds.take(3).forEach { likedId ->
            NeteaseRepository.similarSongs(likedId).getOrNull()
                ?.forEach { if (it.id !in likedIds) merged.putIfAbsent(it.id, it) }
        }
        likedSimilar = merged.values.take(18)
    }

    fun startHeartMode() {
        if (!loggedIn) {
            onLogin()
            return
        }
        // 统一心动实现：当前在线歌当种子，没有就取我喜欢最近一首起播。
        com.smartisan.music.ui.playback.launchIntelligenceMode(scope, context, browser)
    }

    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { reloadKey += 1 },
        modifier = Modifier.fillMaxSize(),
    ) {
    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "hero-cards") {
            // 录屏量：左右边距 14、间距 10，两张整卡 + 第三张露约 45%。
            val screenWidthDp = LocalConfiguration.current.screenWidthDp
            val heroWidth = ((screenWidthDp - 28 - 20) / 2.45f).dp
            val heroHeight = heroWidth * 1.38f
            LazyRow(
                contentPadding =
                    androidx.compose.foundation.layout.PaddingValues(
                        start = 14.dp,
                        end = 14.dp,
                        top = 10.dp,
                        bottom = 4.dp,
                    ),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "hero-daily") {
                    OnlineHeroCard(
                        coverUrl = daily.firstOrNull()?.coverUrl,
                        title = "每日推荐",
                        subtitle =
                            if (daily.isEmpty()) "今日限定好歌推荐"
                            else "今日限定好歌推荐 · " + daily.size + " 首",
                        showPlay = true,
                        gradient = listOf(Color(0xFF5A2E35), Color(0xFF2A171C)),
                        cardWidth = heroWidth,
                        cardHeight = heroHeight,
                        onClick = { onOpen(OnlineTarget.DailyRecommend) },
                    )
                }
                item(key = "hero-heart") {
                    OnlineHeroCard(
                        coverUrl = heartCoverUrl ?: likedCoverUrl,
                        title = "心动模式",
                        subtitle = "红心歌曲和相似推荐",
                        showPlay = true,
                        gradient = listOf(Color(0xFF8E3B4F), Color(0xFF3D1A24)),
                        cardWidth = heroWidth,
                        cardHeight = heroHeight,
                        onClick = ::startHeartMode,
                    )
                }
                item(key = "hero-radar") {
                    // 私人雷达：固定歌单 id，内容按登录账号个性化（约 35 首），
                    // 点进歌单详情，播放全部/收藏/评论走真实歌单逻辑。
                    OnlineHeroCard(
                        coverUrl = radarCoverUrl,
                        title = "私人雷达",
                        subtitle = "根据你的口味更新",
                        showPlay = true,
                        gradient = listOf(Color(0xFF2E7FA8), Color(0xFF173A5E)),
                        cardWidth = heroWidth,
                        cardHeight = heroHeight,
                        showVinyl = radarCoverUrl.isNullOrBlank(),
                        onClick = {
                            onOpen(OnlineTarget.PlaylistDetail(3136952023L, "私人雷达"))
                        },
                    )
                }
                item(key = "hero-fm") {
                    OnlineHeroCard(
                        coverUrl = fmCoverUrl,
                        title = "私人FM",
                        subtitle = "漫游 · 一首接一首",
                        showPlay = true,
                        gradient = listOf(Color(0xFF3E6B4F), Color(0xFF1C3327)),
                        cardWidth = heroWidth,
                        cardHeight = heroHeight,
                        showVinyl = fmCoverUrl.isNullOrBlank(),
                        onClick = { onOpen(OnlineTarget.Fm) },
                    )
                }
            }
        }
        if (seedSong != null && similar.isNotEmpty()) {
            item(key = "similar-title") {
                HomeSectionTitle("根据「" + seedSong.name + "」为你推荐")
            }
            item(key = "similar-pager") { HomeSongPager(similar, onPlay) }
        }
        if (recent.isNotEmpty()) {
            item(key = "recent-title") {
                HomeSectionTitle(
                    title = "最近常听",
                    action = "全部",
                    onActionClick = { onOpen(OnlineTarget.Recent) },
                )
            }
            item(key = "recent-row") {
                LazyRow(
                    contentPadding =
                        androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 14.dp,
                            vertical = 4.dp,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(recent, key = { index, song -> ("rc-" + song.id).toString() + "-" + index }) { index, song ->
                        HomeRecentCard(song) { onPlay(recent, index) }
                    }
                }
            }
        }
        if (likedSimilar.isNotEmpty() && likedSeedId != seedSong?.id) {
            item(key = "liked-similar-title") {
                HomeSectionTitle("根据你喜爱的歌曲推荐")
            }
            item(key = "liked-similar-pager") { HomeSongPager(likedSimilar, onPlay) }
        }
        if (playlists.isNotEmpty()) {
            item(key = "playlist-title") {
                HomeSectionTitle(
                    title = "推荐歌单",
                    action = "全部",
                    onActionClick = onSelectPlaylistTab,
                )
            }
            item(key = "playlist-row") {
                LazyRow(
                    contentPadding =
                        androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 14.dp,
                            vertical = 4.dp,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items((playlists).distinctBy { "pl-" + it.id }, key = { "pl-" + it.id }) { playlist ->
                        HomeCoverCard(
                            coverUrl = playlist.coverUrl,
                            title = playlist.name,
                            subtitle =
                                if (playlist.trackCount > 0) {
                                    playlist.trackCount.toString() + " 首歌曲"
                                } else {
                                    null
                                },
                            badgeText =
                                if (playlist.playCount > 0L) {
                                    "▶ " + formatPlayCount(playlist.playCount)
                                } else {
                                    null
                                },
                            onClick = {
                                onOpen(OnlineTarget.PlaylistDetail(playlist.id, playlist.name))
                            },
                        )
                    }
                }
            }
        }
        if (topLists.isNotEmpty()) {
            item(key = "toplist-title") {
                HomeSectionTitle(
                    title = "排行榜",
                    action = "全部",
                    onActionClick = onSelectPlaylistTab,
                )
            }
            item(key = "toplist-row") {
                LazyRow(
                    contentPadding =
                        androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 14.dp,
                            vertical = 4.dp,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(topLists, key = { index, it -> ("top-" + it.id).toString() + "-" + index }) { index, playlist ->
                        HomeRankCard(playlist, index) {
                            onOpen(OnlineTarget.PlaylistDetail(playlist.id, playlist.name))
                        }
                    }
                }
            }
        }
        if (newSongs.isNotEmpty()) {
            item(key = "new-title") {
                HomeSectionTitle(
                    title = "每周新热趋势",
                    action = "全部",
                    onActionClick = { onOpen(OnlineTarget.NewSongs) },
                )
            }
            item(key = "new-row") {
                LazyRow(
                    contentPadding =
                        androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 14.dp,
                            vertical = 4.dp,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(
                        newSongs.take(12),
                        key = { index, song -> ("new-" + song.id).toString() + "-" + index },
                    ) { index, song ->
                        HomePortraitCard(song) { onPlay(newSongs, index) }
                    }
                }
            }
        }
        if (failed && playlists.isEmpty() && daily.isEmpty()) {
            item(key = "failed") {
                OnlineStatusMessage(
                    text = "在线内容加载失败，请检查网络或稍后重试",
                    actionLabel = "重试",
                    onAction = { reloadKey += 1 },
                )
            }
        }
        item { Spacer(Modifier.height(84.dp)) }
    }
    }
}


/**
 * 首页「音乐」分区（官方长图版式）：顶部快捷入口两行四列白卡
 * （排行榜/歌单/分类/原创/华语/经典/欧美/粤语，无 VIP）、甄选歌单、
 * 新歌新碟、排行榜渐变卡、时刻有音乐、全球流行趋势、宝藏音乐人、
 * 探索更多。全部真实接口，失败只隐藏对应区块；歌单广场从这里进。
 */
@Composable
private fun OnlineMusicTabContent(
    onOpen: (OnlineTarget) -> Unit,
    onPlay: (List<NeteaseSong>, Int) -> Unit,
    onSelectTab: (Int) -> Unit,
) {
    var featured by remember { mutableStateOf<List<NeteasePlaylist>>(emptyList()) }
    var newSongs by remember { mutableStateOf<List<NeteaseSong>>(emptyList()) }
    var newAlbums by remember {
        mutableStateOf<List<com.smartisan.music.data.online.NeteaseAlbum>>(emptyList())
    }
    var topLists by remember { mutableStateOf<List<NeteasePlaylist>>(emptyList()) }
    var momentPlaylists by remember { mutableStateOf<List<NeteasePlaylist>>(emptyList()) }
    var trendPlaylists by remember { mutableStateOf<List<NeteasePlaylist>>(emptyList()) }
    var artists by remember { mutableStateOf<List<NeteaseArtist>>(emptyList()) }
    var failed by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    // 海报数据源（甄选歌单/新碟）是否已回：未回齐前海报位先占骨架，防插入位移。
    var featuredSettled by remember { mutableStateOf(false) }
    var newAlbumsSettled by remember { mutableStateOf(false) }
    val momentCategory = remember {
        when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
            in 5..10 -> "清晨"
            in 11..16 -> "运动"
            in 17..21 -> "治愈"
            else -> "夜晚"
        }
    }

    LaunchedEffect(reloadKey) {
        failed = false
        if (reloadKey > 0) refreshing = true
        coroutineScope {
            launch {
                NeteaseRepository.personalizedPlaylists(12)
                    .onSuccess { featured = it; featuredSettled = true }
                    .onFailure { failed = true; featuredSettled = true }
            }
            launch {
                NeteaseRepository.newSongs()
                    .onSuccess { newSongs = it }.onFailure { failed = true }
            }
            launch {
                NeteaseRepository.newAlbums()
                    .onSuccess { newAlbums = it; newAlbumsSettled = true }
                    .onFailure { failed = true; newAlbumsSettled = true }
            }
            launch {
                NeteaseRepository.topLists()
                    .onSuccess { topLists = it }.onFailure { failed = true }
            }
            launch {
                NeteaseRepository.playlistsByCategory(momentCategory)
                    .onSuccess { momentPlaylists = it }
            }
            launch {
                NeteaseRepository.playlistsByCategory("欧美")
                    .onSuccess { trendPlaylists = it }
            }
            launch {
                NeteaseRepository.topArtists(12)
                    .onSuccess { artists = it }
            }
        }
        refreshing = false
    }

    // 顶部大横幅海报（官方长图）：真实推荐歌单/新碟封面轮播，点击进对应详情。
    // 必须在组合体里算好并始终占位：若等数据回来才把 item 插入列表顶部，
    // LazyColumn 会按 key 锚定原首个可见项（快捷入口），页面等于自动滚过海报，海报永远在视口上方。
    val bannerPlaylists = featured.filter { !it.coverUrl.isNullOrBlank() }.take(3)
    val banners = buildList {
        bannerPlaylists.forEach { playlist ->
            add(
                MusicBanner(
                    coverUrl = playlist.coverUrl,
                    title = playlist.name,
                    subtitle = "甄选歌单",
                    target = OnlineTarget.PlaylistDetail(playlist.id, playlist.name),
                )
            )
        }
        newAlbums.take(2).forEach { album ->
            add(
                MusicBanner(
                    coverUrl = album.coverUrl,
                    title = album.name,
                    subtitle = album.artistName.ifBlank { "新碟上架" },
                    target = OnlineTarget.AlbumDetail(album.id, album.name),
                )
            )
        }
    }.filter { !it.coverUrl.isNullOrBlank() }
    // 数据未回先占同高骨架；数据已回却无可用封面、或加载失败，才撤掉占位。
    val showBannerPlaceholder =
        banners.isEmpty() && !(featuredSettled && newAlbumsSettled)

    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { reloadKey += 1 },
        modifier = Modifier.fillMaxSize(),
    ) {
    LazyColumn(Modifier.fillMaxSize()) {
        if (banners.isNotEmpty() || showBannerPlaceholder) {
            item(key = "banner") {
                if (banners.isNotEmpty()) {
                    MusicBannerCarousel(banners) { onOpen(it) }
                } else {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .height(150.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(LocalMusicColors.current.surfaceRaised)
                    )
                }
            }
        }
        item(key = "shortcuts") {
            val shortcuts: List<Pair<String, () -> Unit>> = listOf(
                "排行榜" to { onOpen(OnlineTarget.TopLists) },
                "歌单" to { onOpen(OnlineTarget.PlaylistSquare()) },
                "分类" to { onOpen(OnlineTarget.PlaylistSquare("全部")) },
                "原创" to { onOpen(OnlineTarget.PlaylistSquare("原创")) },
                "华语" to { onOpen(OnlineTarget.PlaylistSquare("华语")) },
                "经典" to { onOpen(OnlineTarget.PlaylistSquare("经典")) },
                "欧美" to { onOpen(OnlineTarget.PlaylistSquare("欧美")) },
                "粤语" to { onOpen(OnlineTarget.PlaylistSquare("粤语")) },
            )
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                shortcuts.chunked(4).forEach { rowItems ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowItems.forEach { (label, action) ->
                            MusicShortcutCard(label, Modifier.weight(1f), action)
                        }
                    }
                }
            }
        }
        val featuredRow = featured.filterNot { playlist ->
            bannerPlaylists.any { it.id == playlist.id }
        }
        if (featuredRow.isNotEmpty()) {
            item(key = "featured-title") { HomeSectionTitle("甄选歌单") }
            item(key = "featured") {
                MusicPlaylistRow(featuredRow, onOpen)
            }
        }
        if (newSongs.isNotEmpty() || newAlbums.isNotEmpty()) {
            item(key = "new-title") {
                HomeSectionTitle(
                    "新歌新碟",
                    action = "更多",
                    onActionClick = { onOpen(OnlineTarget.NewSongs) },
                )
            }
            items((newSongs.take(3)).distinctBy { "ns-" + it.id }, key = { "ns-" + it.id }) { song ->
                HomeListRow(
                    coverUrl = song.coverUrl,
                    title = song.name,
                    subtitle = song.artistText,
                    onClick = { onPlay(newSongs, newSongs.indexOf(song)) },
                )
            }
            if (newAlbums.isNotEmpty()) {
                item(key = "albums") {
                    LazyRow(
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            horizontal = 14.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items((newAlbums.take(10)).distinctBy { "al-" + it.id }, key = { "al-" + it.id }) { album ->
                            HomeCoverCard(
                                coverUrl = album.coverUrl,
                                title = album.name,
                                subtitle = album.artistName,
                                onClick = {
                                    onOpen(OnlineTarget.AlbumDetail(album.id, album.name))
                                },
                            )
                        }
                    }
                }
            }
        }
        if (topLists.isNotEmpty()) {
            item(key = "rank-title") {
                HomeSectionTitle(
                    "排行榜",
                    action = "更多",
                    onActionClick = { onOpen(OnlineTarget.TopLists) },
                )
            }
            item(key = "rank") {
                LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 14.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(topLists.take(10), key = { index, it -> ("rk-" + it.id).toString() + "-" + index }) {
                        index, playlist ->
                        HomeRankCard(playlist, index) {
                            onOpen(OnlineTarget.PlaylistDetail(playlist.id, playlist.name))
                        }
                    }
                }
            }
        }
        if (momentPlaylists.isNotEmpty()) {
            item(key = "moment-title") { HomeSectionTitle("时刻有音乐") }
            item(key = "moment") { MusicPlaylistRow(momentPlaylists, onOpen) }
        }
        if (trendPlaylists.isNotEmpty()) {
            item(key = "trend-title") { HomeSectionTitle("全球流行趋势") }
            item(key = "trend") { MusicPlaylistRow(trendPlaylists, onOpen) }
        }
        if (artists.isNotEmpty()) {
            item(key = "artist-title") {
                HomeSectionTitle(
                    "宝藏音乐人",
                    action = "更多",
                    onActionClick = { onOpen(OnlineTarget.Artists) },
                )
            }
            item(key = "artists") {
                LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 14.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items((artists.take(10)).distinctBy { "ba-" + it.id }, key = { "ba-" + it.id }) { artist ->
                        HomeCoverCard(
                            coverUrl = artist.coverUrl,
                            title = artist.name,
                            subtitle = if (artist.musicSize > 0) {
                                artist.musicSize.toString() + " 首歌曲"
                            } else {
                                artist.aliases.firstOrNull()
                            },
                            onClick = {
                                onOpen(OnlineTarget.ArtistDetail(artist.id, artist.name))
                            },
                        )
                    }
                }
            }
        }
        item(key = "explore-title") { HomeSectionTitle("探索更多") }
        item(key = "explore") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                MusicExploreRow("按曲风浏览") { onOpen(OnlineTarget.PlaylistSquare("全部")) }
                MusicExploreRow("按歌手浏览") { onOpen(OnlineTarget.Artists) }
                MusicExploreRow("歌单广场") { onOpen(OnlineTarget.PlaylistSquare()) }
            }
        }
        if (failed && featured.isEmpty() && newSongs.isEmpty() && topLists.isEmpty()) {
            item(key = "failed") {
                OnlineStatusMessage(
                    text = "音乐分区加载失败，请检查网络或稍后重试",
                    actionLabel = "重试",
                    onAction = { reloadKey += 1 },
                )
            }
        }
        item { Spacer(Modifier.height(84.dp)) }
    }
    }
}

private data class MusicBanner(
    val coverUrl: String?,
    val title: String,
    val subtitle: String,
    val target: OnlineTarget,
)

/** 音乐分区顶部大横幅海报：全宽圆角轮播，自动轮播+指示点，点击进对应歌单/专辑。 */
@Composable
private fun MusicBannerCarousel(banners: List<MusicBanner>, onOpen: (OnlineTarget) -> Unit) {
    val pagerState = rememberPagerState(pageCount = { banners.size })
    LaunchedEffect(banners.size, pagerState.isScrollInProgress) {
        if (banners.size > 1 && !pagerState.isScrollInProgress) {
            while (true) {
                kotlinx.coroutines.delay(4000)
                pagerState.animateScrollToPage((pagerState.currentPage + 1) % banners.size)
            }
        }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .height(150.dp)
            .clip(RoundedCornerShape(12.dp))
    ) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val banner = banners.getOrNull(page) ?: return@HorizontalPager
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = smartisanClick { onOpen(banner.target) },
                    )
            ) {
                NeteaseCover(
                    url = banner.coverUrl,
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = 12.dp,
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.5f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.62f),
                            )
                        )
                )
                Column(
                    Modifier.align(Alignment.BottomStart).padding(14.dp),
                ) {
                    OnlineText(
                        text = banner.title,
                        size = 17,
                        weight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(2.dp))
                    OnlineText(
                        text = banner.subtitle,
                        size = 12,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                    )
                }
            }
        }
        if (banners.size > 1) {
            Row(
                Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                banners.indices.forEach { index ->
                    Box(
                        Modifier
                            .size(if (index == pagerState.currentPage) 7.dp else 5.dp)
                            .clip(CircleShape)
                            .background(
                                if (index == pagerState.currentPage) {
                                    Color.White
                                } else {
                                    Color.White.copy(alpha = 0.45f)
                                }
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun MusicShortcutCard(label: String, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(LocalMusicColors.current.surfaceCard)
            .border(
                0.5.dp,
                LocalMusicColors.current.dividerSoft,
                RoundedCornerShape(10.dp),
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val iconColor = LocalMusicColors.current.textPrimary
        Canvas(Modifier.size(15.dp)) {
            val grid = iconGrid()
            when (label) {
                "排行榜" -> {
                    gridLine(grid, 6f, 20f, 6f, 13f, iconColor)
                    gridLine(grid, 12f, 20f, 12f, 5f, iconColor)
                    gridLine(grid, 18f, 20f, 18f, 9f, iconColor)
                }
                "歌单" -> {
                    gridCircle(grid, 5f, 7f, 1.6f, iconColor, filled = true)
                    gridLine(grid, 9.5f, 7f, 20f, 7f, iconColor)
                    gridCircle(grid, 5f, 12f, 1.6f, iconColor, filled = true)
                    gridLine(grid, 9.5f, 12f, 20f, 12f, iconColor)
                    gridCircle(grid, 5f, 17f, 1.6f, iconColor, filled = true)
                    gridLine(grid, 9.5f, 17f, 15f, 17f, iconColor)
                }
                "分类" -> {
                    gridRoundRect(grid, 4f, 4f, 7f, 7f, 1.5f, iconColor)
                    gridRoundRect(grid, 13f, 4f, 7f, 7f, 1.5f, iconColor)
                    gridRoundRect(grid, 4f, 13f, 7f, 7f, 1.5f, iconColor)
                    gridRoundRect(grid, 13f, 13f, 7f, 7f, 1.5f, iconColor)
                }
                "原创" -> {
                    val star = grid.path {
                        moveTo(12f, 3.5f)
                        lineTo(14.6f, 9.2f)
                        lineTo(20.5f, 9.8f)
                        lineTo(16f, 13.8f)
                        lineTo(17.4f, 19.6f)
                        lineTo(12f, 16.4f)
                        lineTo(6.6f, 19.6f)
                        lineTo(8f, 13.8f)
                        lineTo(3.5f, 9.8f)
                        lineTo(9.4f, 9.2f)
                        close()
                    }
                    gridPath(grid, star, iconColor)
                }
                else -> {
                    // 语种/风格：音符。
                    gridLine(grid, 10f, 18f, 10f, 6f, iconColor)
                    gridLine(grid, 10f, 6f, 18f, 4f, iconColor)
                    gridLine(grid, 18f, 4f, 18f, 15f, iconColor)
                    gridCircle(grid, 7.5f, 18f, 2.6f, iconColor, filled = true)
                    gridCircle(grid, 15.5f, 15f, 2.6f, iconColor, filled = true)
                }
            }
        }
        Spacer(Modifier.width(5.dp))
        OnlineText(text = label, size = 13, weight = FontWeight.Medium)
    }
}

@Composable
private fun MusicPlaylistRow(
    playlists: List<NeteasePlaylist>,
    onOpen: (OnlineTarget) -> Unit,
) {
    LazyRow(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items((playlists.take(10)).distinctBy { "mp-" + it.id }, key = { "mp-" + it.id }) { playlist ->
            HomeCoverCard(
                coverUrl = playlist.coverUrl,
                title = playlist.name,
                subtitle = playlist.creatorName.takeIf { it.isNotBlank() },
                badgeText = if (playlist.playCount > 0L) {
                    "▶ " + formatPlayCount(playlist.playCount)
                } else {
                    null
                },
                onClick = { onOpen(OnlineTarget.PlaylistDetail(playlist.id, playlist.name)) },
            )
        }
    }
}

@Composable
private fun MusicExploreRow(label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OnlineText(text = label, size = 15, modifier = Modifier.weight(1f))
        OnlineText(text = "›", size = 16, color = LocalMusicColors.current.textTertiary)
    }
}

/** 排行榜页：官方榜单真实列表，点进歌单详情。 */
@Composable
private fun OnlineTopListsPage(onOpen: (OnlineTarget) -> Unit) {
    var topLists by remember { mutableStateOf<List<NeteasePlaylist>>(emptyList()) }
    var failed by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableStateOf(0) }
    LaunchedEffect(reloadKey) {
        failed = false
        NeteaseRepository.topLists()
            .onSuccess { topLists = it }
            .onFailure { failed = true }
    }
    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(topLists, key = { index, it -> ("tl-" + it.id).toString() + "-" + index }) { index, playlist ->
            HomeListRow(
                coverUrl = playlist.coverUrl,
                title = playlist.name,
                subtitle = if (playlist.trackCount > 0) {
                    playlist.trackCount.toString() + " 首歌曲"
                } else {
                    playlist.description.take(30)
                },
                onClick = { onOpen(OnlineTarget.PlaylistDetail(playlist.id, playlist.name)) },
            )
        }
        if (failed && topLists.isEmpty()) {
            item {
                OnlineStatusMessage(
                    text = "排行榜加载失败，请检查网络或稍后重试",
                    actionLabel = "重试",
                    onAction = { reloadKey += 1 },
                )
            }
        }
        item { Spacer(Modifier.height(84.dp)) }
    }
}

@Composable
private fun OnlinePlaylistTabContent(onOpen: (OnlineTarget) -> Unit, requestedCategory: String? = null) {
    var playlists by remember { mutableStateOf<List<NeteasePlaylist>>(emptyList()) }
    var topLists by remember { mutableStateOf<List<NeteasePlaylist>>(emptyList()) }
    var failed by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableStateOf(0) }
    // 歌单广场真实分类（cat 参数），「推荐」走个性化推荐接口。
    val categories = listOf(
        "推荐", "全部", "华语", "流行", "摇滚", "民谣", "电子", "爵士",
        "轻音乐", "影视原声", "ACG", "怀旧", "治愈", "夜晚", "运动",
    )
    var category by remember { mutableStateOf("推荐") }
    LaunchedEffect(requestedCategory) {
        requestedCategory?.let { category = it }
    }

    LaunchedEffect(reloadKey, category) {
        failed = false
        coroutineScope {
            launch {
                val result = if (category == "推荐") {
                    NeteaseRepository.personalizedPlaylists(30)
                } else {
                    NeteaseRepository.playlistsByCategory(category)
                }
                result.onSuccess { playlists = it }.onFailure { failed = true }
            }
            launch {
                NeteaseRepository.topLists().onSuccess { topLists = it }.onFailure { failed = true }
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "categories") {
            LazyRow(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 14.dp,
                    vertical = 8.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items((categories).distinctBy { "cat-" + it }, key = { "cat-" + it }) { cat ->
                    val selected = cat == category
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (selected) {
                                    LocalMusicColors.current.textEmphasis
                                } else {
                                    LocalMusicColors.current.surfaceRaised
                                },
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = smartisanClick { category = cat },
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        OnlineText(
                            text = cat,
                            size = 12,
                            weight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) {
                                LocalMusicColors.current.pageBackground
                            } else {
                                LocalMusicColors.current.textPrimary
                            },
                        )
                    }
                }
            }
        }
        item(key = "hot") {
            HomeSectionTitle(if (category == "推荐") "热门推荐精选集" else category + "歌单")
        }
        items((playlists).distinctBy { "pl-" + it.id }, key = { "pl-" + it.id }) { playlist ->
            HomeListRow(
                coverUrl = playlist.coverUrl,
                title = playlist.name,
                subtitle =
                    if (playlist.trackCount > 0) playlist.trackCount.toString() + " 首歌曲"
                    else playlist.creatorName,
                onClick = { onOpen(OnlineTarget.PlaylistDetail(playlist.id, playlist.name)) },
            )
        }
        if (failed && playlists.isEmpty()) {
            item {
                OnlineStatusMessage(
                    text = "歌单加载失败，请检查网络或稍后重试",
                    actionLabel = "重试",
                    onAction = { reloadKey += 1 },
                )
            }
        }
        item { Spacer(Modifier.height(84.dp)) }
    }
}

@Composable
private fun OnlineArtistTabContent(onOpen: (OnlineTarget) -> Unit) {
    var artists by remember { mutableStateOf<List<NeteaseArtist>>(emptyList()) }
    var failed by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableStateOf(0) }

    LaunchedEffect(reloadKey) {
        failed = false
        NeteaseRepository
            .topArtists(30)
            .onSuccess { artists = it }
            .onFailure { failed = true }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "title") { HomeSectionTitle("热门艺术家") }
        items((artists).distinctBy { "ar-" + it.id }, key = { "ar-" + it.id }) { artist ->
            val parts = buildList {
                if (artist.aliases.isNotEmpty()) add(artist.aliases.joinToString("/"))
                if (artist.musicSize > 0) add(artist.musicSize.toString() + " 首歌曲")
                if (artist.albumSize > 0) add(artist.albumSize.toString() + " 张专辑")
            }
            HomeListRow(
                coverUrl = artist.coverUrl,
                title = artist.name,
                subtitle = parts.joinToString(" · "),
                onClick = { onOpen(OnlineTarget.ArtistDetail(artist.id, artist.name)) },
            )
        }
        if (failed && artists.isEmpty()) {
            item {
                OnlineStatusMessage(
                    text = "艺术家加载失败，请检查网络或稍后重试",
                    actionLabel = "重试",
                    onAction = { reloadKey += 1 },
                )
            }
        }
        item { Spacer(Modifier.height(84.dp)) }
    }
}

@Composable
private fun OnlineRadioContent(onOpen: (OnlineTarget) -> Unit) {
    var radios by remember { mutableStateOf<List<NeteaseRadio>>(emptyList()) }
    var programs by remember { mutableStateOf<List<NeteaseProgram>>(emptyList()) }
    var failed by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    var categories by remember {
        mutableStateOf<List<com.smartisan.music.data.online.NeteaseRadioCategory>>(
            emptyList(),
        )
    }
    var categoryId by remember { mutableStateOf(0L) }
    var categoryRadios by remember { mutableStateOf<List<NeteaseRadio>>(emptyList()) }

    LaunchedEffect(reloadKey) {
        NeteaseRepository.radioCategories().onSuccess { categories = it }
    }
    LaunchedEffect(categoryId, reloadKey) {
        if (categoryId > 0L) {
            NeteaseRepository.radiosByCategory(categoryId)
                .onSuccess { categoryRadios = it }
                .onFailure { categoryRadios = emptyList() }
        } else {
            categoryRadios = emptyList()
        }
    }

    LaunchedEffect(reloadKey) {
        failed = false
        if (reloadKey > 0) refreshing = true
        NeteaseRepository
            .radioRecommend(9)
            .onSuccess { list ->
                radios = list
                val first = list.firstOrNull()
                if (first != null) {
                    NeteaseRepository.djPrograms(first.id, 6).onSuccess { programs = it }
                }
            }
            .onFailure { failed = true }
        refreshing = false
    }

    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { reloadKey += 1 },
        modifier = Modifier.fillMaxSize(),
    ) {
    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "radio") { HomeSectionTitle("网易云电台") }
        if (categories.isNotEmpty()) {
            item(key = "radio-categories") {
                LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 14.dp,
                        vertical = 6.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "radio-cat-all") {
                        RadioCategoryChip("推荐", categoryId == 0L) { categoryId = 0L }
                    }
                    items((categories).distinctBy { "radio-cat-" + it.id }, key = { "radio-cat-" + it.id }) { cat ->
                        RadioCategoryChip(cat.name, categoryId == cat.id) {
                            categoryId = cat.id
                        }
                    }
                }
            }
        }
        if (categoryId > 0L) {
            val selectedName = categories.firstOrNull { it.id == categoryId }?.name
            item(key = "category-radios-title") {
                HomeSectionTitle((selectedName ?: "分类") + "电台")
            }
            if (categoryRadios.isEmpty()) {
                item(key = "category-radios-empty") {
                    OnlineStatusMessage(text = "该分类下暂无电台或加载失败")
                }
            } else {
                items((categoryRadios).distinctBy { "cat-rd-" + it.id }, key = { "cat-rd-" + it.id }) { radio ->
                    HomeListRow(
                        coverUrl = radio.coverUrl,
                        title = radio.name,
                        subtitle = if (radio.djName.isNotBlank()) radio.djName else null,
                        onClick = { onOpen(OnlineTarget.RadioDetail(radio.id, radio.name)) },
                    )
                }
            }
        }
        item(key = "program") {
            HomeFeatureCard(
                label = weekdayLabel(),
                title = "今日推荐节目",
                subtitle = if (programs.isEmpty()) "为你挑选的播客节目" else programs.size.toString() + " 期节目",
                covers = programs.take(3).map { it.coverUrl },
                onClick = {
                    radios.firstOrNull()?.let { onOpen(OnlineTarget.RadioDetail(it.id, it.name)) }
                },
            )
        }
        if (radios.isNotEmpty()) {
            item(key = "hot-radio") {
                HomeSectionTitle(
                    title = "热门播客",
                    action = "全部",
                    onActionClick = { radios.firstOrNull()?.let { onOpen(OnlineTarget.RadioDetail(it.id, it.name)) } },
                )
            }
            item(key = "radio-row") {
                LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items((radios).distinctBy { "rd-" + it.id }, key = { "rd-" + it.id }) { radio ->
                        HomeCoverCard(
                            coverUrl = radio.coverUrl,
                            title = radio.name,
                            subtitle = if (radio.djName.isNotBlank()) radio.djName else null,
                            onClick = { onOpen(OnlineTarget.RadioDetail(radio.id, radio.name)) },
                        )
                    }
                }
            }
        }
        if (failed) {
            item {
                OnlineStatusMessage(
                    text = "电台加载失败，请检查网络或稍后重试",
                    actionLabel = "重试",
                    onAction = { reloadKey += 1 },
                )
            }
        }
        item { Spacer(Modifier.height(84.dp)) }
    }
    }
}

@Composable
private fun RadioCategoryChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (selected) {
                    LocalMusicColors.current.textEmphasis
                } else {
                    LocalMusicColors.current.surfaceRaised
                },
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        OnlineText(
            text = label,
            size = 12,
            weight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) LocalMusicColors.current.pageBackground else LocalMusicColors.current.textPrimary,
        )
    }
}

/**
 * 云端「我的」（参考深色图）：沉浸头部（背景图/圆形头像/昵称/签名）、
 * 关注/粉丝/等级/听歌数只在 user detail 真实字段有值时显示、快捷入口
 * 只放真实功能、音乐列表近期/创建/收藏（计数真实，创建=creator 是自己，
 * 收藏=creator 不是自己）、我喜欢行带心动模式按钮。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OnlineMineContent(
    reloadKey: Int,
    loggedIn: Boolean,
    profile: com.smartisan.music.data.online.NeteaseProfile?,
    onLogin: () -> Unit,
    onOpen: (OnlineTarget) -> Unit,
    onRequestDeletePlaylist: (Long, String) -> Unit,
    onPlayWithSource: (List<NeteaseSong>, Long, String) -> Unit,
    onShortcutAction: (MineShortcutAction) -> Unit = {},
    onCollapseChange: (Boolean) -> Unit = {},
    collapsedTopInset: Boolean = false,
) {
    var playlists by remember { mutableStateOf<List<NeteasePlaylist>?>(null) }
    var detailProfile by remember {
        mutableStateOf<com.smartisan.music.data.online.NeteaseProfile?>(null)
    }
    var error by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var importDialog by remember { mutableStateOf(false) }
    var morePlaylist by remember { mutableStateOf<NeteasePlaylist?>(null) }
    var renamingPlaylist by remember { mutableStateOf<NeteasePlaylist?>(null) }
    var filter by remember { mutableStateOf(0) } // 0 近期 1 创建 2 收藏
    var likedCount by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val browser = com.smartisan.music.playback.LocalPlaybackBrowser.current
    // session 资料是最新同步源（换背景/头像后 repository 已更新），
    // 不能让旧 detailProfile 盖住新背景；详情独有字段仍用 detail。
    val shownProfile = detailProfile?.let { detail ->
        detail.copy(
            nickname = profile?.nickname?.takeIf { it.isNotBlank() } ?: detail.nickname,
            avatarUrl = profile?.avatarUrl ?: detail.avatarUrl,
            signature = profile?.signature ?: detail.signature,
            backgroundUrl = profile?.backgroundUrl ?: detail.backgroundUrl,
        )
    } ?: profile
    // 背景图更换只在「我的资料」界面（ProfilePage 个人主页背景行）；
    // 我的页头部不再可点选图，避免搜索/二级页盖在常驻我的页上时点击穿透弹相册。

    LaunchedEffect(loggedIn, reloadKey) {
        if (!loggedIn) {
            playlists = null
            detailProfile = null
            return@LaunchedEffect
        }
        NeteaseRepository
            .userPlaylists()
            .onSuccess { playlists = it }
            .onFailure { error = it.message ?: "歌单加载失败" }
        NeteaseRepository.refreshLikes().onSuccess { likedCount = it.size }
        // 等级/听歌数/关注粉丝/背景图：接口有才显示，失败整行不显示。
        NeteaseRepository.userDetail().onSuccess { detailProfile = it }
    }

    val allPlaylists = playlists.orEmpty()
    val myUserId = shownProfile?.userId ?: 0L
    val homePrefs = remember {
        com.smartisan.music.data.settings.MineHomePrefsStore(context.applicationContext)
    }
    val recordPinned by remember(myUserId) { homePrefs.recordPinned(myUserId) }
        .collectAsState(initial = false)
    val pinnedPlaylistIds by remember(myUserId) { homePrefs.pinnedPlaylistIds(myUserId) }
        .collectAsState(initial = emptyList())

    fun refreshPlaylists() {
        scope.launch {
            NeteaseRepository.userPlaylists().onSuccess { playlists = it }
        }
    }

    var mineRefreshing by remember { mutableStateOf(false) }
    fun refreshMine() {
        if (mineRefreshing) return
        scope.launch {
            mineRefreshing = true
            try {
                if (loggedIn) {
                    NeteaseRepository.userPlaylists()
                        .onSuccess { playlists = it }
                        .onFailure { error = it.message ?: "歌单加载失败" }
                    NeteaseRepository.refreshLikes()
                        .onSuccess { likedCount = it.size }
                    NeteaseRepository.userDetail()
                        .onSuccess { detailProfile = it }
                }
            } finally {
                mineRefreshing = false
            }
        }
    }

    fun toggleRecordPin() {
        val target = !recordPinned
        scope.launch {
            homePrefs.setRecordPinned(myUserId, target)
            showOnlineToast(context, if (target) "听歌排行已置顶" else "听歌排行已取消置顶")
        }
    }
    // 切到收藏/创建时重新拉一遍：别处刚收藏的歌单（含排行榜）
    // 不用等下拉刷新就能出现；我的页常驻不销毁，旧列表不会自己更新。
    LaunchedEffect(filter, loggedIn) {
        if (loggedIn && filter != 0) refreshPlaylists()
    }
    val created = allPlaylists.filter { it.creatorId == myUserId && myUserId > 0L }
    val collected = allPlaylists.filter { it.creatorId != myUserId }
    // 置顶歌单排在列表顶部区域（本地排序，稳定保持其余原顺序）。
    val shownPlaylists =
        when (filter) {
            1 -> created
            2 -> collected
            else -> allPlaylists
        }.sortedByDescending { it.id in pinnedPlaylistIds }

    val mineListState = rememberLazyListState()
    // 折叠判定（录屏 0:35-0:37）：头像区滚过约一半后顶栏收成头像+昵称，
    // 快捷行随列表滚走，音乐 tab 区吸顶（下方 stickyHeader）。
    val mineCollapsed by remember {
        derivedStateOf {
            mineListState.firstVisibleItemIndex > 0 ||
                mineListState.firstVisibleItemScrollOffset > 320
        }
    }
    LaunchedEffect(mineCollapsed) { onCollapseChange(mineCollapsed) }
    // 折叠顶栏高度恒定预留为 contentPadding，首项上移并缩减上报高度抵消：
    // 沉浸头仍全幅贴顶且不留白缝，吸顶音乐区停在折叠顶栏下方；
    // 滚动全程 contentPadding 不变化，轻轻下滑不再因 inset 动画回弹。
    val collapsedInset =
        WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 48.dp
    Box(Modifier.fillMaxSize()) {
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = mineRefreshing,
        onRefresh = ::refreshMine,
        modifier = Modifier.fillMaxSize(),
    ) {
    LazyColumn(
        state = mineListState,
        modifier = Modifier.fillMaxSize().background(LocalMusicColors.current.surfaceCard),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(top = collapsedInset),
    ) {
        item(key = "profile") {
            Box(
                Modifier
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val insetPx = collapsedInset.roundToPx()
                        layout(
                            placeable.width,
                            (placeable.height - insetPx).coerceAtLeast(0),
                        ) {
                            placeable.placeRelative(0, -insetPx)
                        }
                    }
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF3B4257), Color(0xFF1E222E))
                        )
                    )
            ) {
                val backgroundUrl = shownProfile?.backgroundUrl
                val hasLocalBackground = MineLocalBackground(
                    modifier = Modifier.matchParentSize(),
                )
                if (!hasLocalBackground && loggedIn && !backgroundUrl.isNullOrBlank()) {
                    NeteaseCover(
                        url = backgroundUrl,
                        modifier = Modifier.matchParentSize(),
                        cornerRadius = 0.dp,
                    )
                }
                if (hasLocalBackground || (loggedIn && !backgroundUrl.isNullOrBlank())) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.18f),
                                    0.55f to Color.Black.copy(alpha = 0.22f),
                                    1f to Color(0xFF1E222E).copy(alpha = 0.55f),
                                ),
                            ),
                    )
                }
                Column(Modifier.fillMaxWidth()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = smartisanClick {
                                if (!loggedIn) onLogin()
                                else onOpen(OnlineTarget.Profile)
                            },
                        )
                        .padding(
                            start = 14.dp,
                            end = 14.dp,
                            top = WindowInsets.statusBars.asPaddingValues()
                                .calculateTopPadding() + 56.dp,
                            bottom = 14.dp,
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // 登录/未登录同骨架：72dp 圆形头像居中（未登录占位圆）。
                    if (loggedIn) {
                        NeteaseCover(
                            url = shownProfile?.avatarUrl,
                            modifier = Modifier.size(72.dp).clip(CircleShape)
                                .clickable(
                                    interactionSource = remember {
                                        MutableInteractionSource()
                                    },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = smartisanClick {
                                        onOpen(OnlineTarget.Profile)
                                    },
                                ),
                            cornerRadius = 36.dp,
                        )
                    } else {
                        Box(
                            Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            OnlineText(
                                text = "♪",
                                size = 28,
                                color = Color.White.copy(alpha = 0.85f),
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OnlineText(
                        text = if (loggedIn) (shownProfile?.nickname ?: "网易云用户") else "未登录",
                        size = 16,
                        weight = FontWeight.Bold,
                        color = Color.White,
                    )
                    val signature = shownProfile?.signature.orEmpty()
                    Spacer(Modifier.height(4.dp))
                    OnlineText(
                        text =
                            when {
                                !loggedIn -> "登录后可同步每日推荐与自建歌单"
                                signature.isNotBlank() -> signature
                                else -> "网易云音乐账号已连接"
                            },
                        size = 12,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                    )
                    if (loggedIn) {
                        val statColor = Color.White
                        Spacer(Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            shownProfile?.follows?.let { count ->
                                OnlineText(
                                    text = "$count 关注",
                                    size = 12,
                                    weight = FontWeight.Medium,
                                    color = statColor,
                                    modifier = Modifier.clickable(
                                        interactionSource = remember {
                                            MutableInteractionSource()
                                        },
                                        indication = null,
                                        role = Role.Button,
                                        onClick = smartisanClick {
                                            onOpen(OnlineTarget.Follows)
                                        },
                                    ),
                                )
                            }
                            shownProfile?.followeds?.let { count ->
                                OnlineText(
                                    text = "$count 粉丝",
                                    size = 12,
                                    weight = FontWeight.Medium,
                                    color = statColor,
                                    modifier = Modifier.clickable(
                                        interactionSource = remember {
                                            MutableInteractionSource()
                                        },
                                        indication = null,
                                        role = Role.Button,
                                        onClick = smartisanClick {
                                            onOpen(OnlineTarget.Followeds)
                                        },
                                    ),
                                )
                            }
                            shownProfile?.level?.let { level ->
                                OnlineText(
                                    text = "Lv.$level",
                                    size = 12,
                                    weight = FontWeight.Medium,
                                    color = statColor,
                                )
                            }
                            shownProfile?.listenSongs?.let { count ->
                                OnlineText(
                                    text = "$count 首听歌",
                                    size = 12,
                                    weight = FontWeight.Medium,
                                    color = statColor,
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.height(10.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White)
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                        ) {
                            OnlineText(
                                text = "登录",
                                size = 12,
                                weight = FontWeight.Bold,
                                color = LocalMusicColors.current.playingRed,
                            )
                        }
                    }
                }
            // 快捷行在同一沉浸背景内（官方全宽背景覆盖到快捷行下方）。
            run {
            val store = remember {
                com.smartisan.music.data.settings.MineShortcutsStore(
                    context.applicationContext,
                )
            }
            val stored by store.shortcutIds.collectAsState(initial = null)
            val shortcutIds = stored ?: MineShortcutAction.defaultIds
            val shortcuts = shortcutIds.mapNotNull(MineShortcutAction::fromId)
            // 快捷入口药丸行（对照参考图最近/本地）：沉浸头深色区内，
            // 半透明深色小药丸 + 白色细线图标 + 12sp 文字，末位编辑入口。
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 2.dp)
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                shortcuts.forEach { action ->
                    MinePill(
                        label =
                            when (action.label) {
                                "最近播放" -> "最近"
                                "每日推荐" -> "日推"
                                "新建歌单" -> "新建"
                                "我的歌单" -> "歌单"
                                "收藏歌单" -> "收藏"
                                "本地搜索" -> "搜索"
                                "本地歌单" -> "本地"
                                else -> action.label
                            },
                        glyph = action.glyph,
                        modifier = Modifier.weight(1f),
                    ) {
                        when (action) {
                            MineShortcutAction.Recent ->
                                // 本地历史未登录也能看，登录后合并云端记录。
                                onOpen(OnlineTarget.Recent)
                            MineShortcutAction.Cloud -> onOpen(OnlineTarget.Cloud)
                            MineShortcutAction.Downloads ->
                                onOpen(OnlineTarget.Downloads)
                            MineShortcutAction.Liked ->
                                if (loggedIn) onOpen(OnlineTarget.LikedSongs) else onLogin()
                            MineShortcutAction.Daily ->
                                if (loggedIn) {
                                    onOpen(OnlineTarget.DailyRecommend)
                                } else {
                                    onLogin()
                                }
                            MineShortcutAction.Fm -> onOpen(OnlineTarget.Fm)
                            MineShortcutAction.CreatePlaylist ->
                                if (loggedIn) creating = true else onLogin()
                            MineShortcutAction.MyPlaylists -> filter = 1
                            MineShortcutAction.CollectedPlaylists -> filter = 2
                            else -> onShortcutAction(action)
                        }
                    }
                }
                repeat(4 - shortcuts.size) { Spacer(Modifier.weight(1f)) }
                MinePill(
                    label = "编辑",
                    glyph = ShortcutGlyph.Grid,
                    modifier = Modifier.weight(0.85f),
                ) {
                    onOpen(OnlineTarget.ShortcutsEditor)
                }
            }
            }
                }
            }
        }
        stickyHeader(key = "music-tabs") {
          Box {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1E222E))
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    .background(LocalMusicColors.current.surfaceCard)
                    .padding(top = 14.dp)
            ) {
                // 音乐区标题（参考图音乐 tab 形态，只放真实存在的音乐区）。
                Column(Modifier.padding(horizontal = 14.dp)) {
                    OnlineText(
                        text = "音乐",
                        size = 15,
                        weight = FontWeight.Bold,
                        color = LocalMusicColors.current.textEmphasis,
                    )
                    Spacer(Modifier.height(5.dp))
                    Box(
                        Modifier
                            .width(28.dp)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(LocalMusicColors.current.textEmphasis)
                    )
                }
                Spacer(Modifier.height(8.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(
                    "近期" to null,
                    "创建" to created.size.takeIf { playlists != null },
                    "收藏" to collected.size.takeIf { playlists != null },
                ).forEachIndexed { index, (label, count) ->
                    if (index > 0) Spacer(Modifier.width(24.dp))
                    Row(
                        Modifier
                            .heightIn(min = 32.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                                onClick = smartisanClick { filter = index },
                            ),
                        verticalAlignment = Alignment.Top,
                    ) {
                        OnlineText(
                            text = label,
                            size = 14,
                            weight =
                                if (filter == index) FontWeight.Bold
                                else FontWeight.Normal,
                            color =
                                if (filter == index) {
                                    LocalMusicColors.current.textEmphasis
                                } else {
                                    LocalMusicColors.current.textTertiary
                                },
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                        if (count != null) {
                            OnlineText(
                                text = count.toString(),
                                size = 10,
                                weight = FontWeight.Bold,
                                color = LocalMusicColors.current.textTertiary,
                                modifier = Modifier.padding(start = 2.dp, top = 4.dp),
                            )
                        }
                    }
                }
            }
            }
          }
        }
        if (!loggedIn) item(key = "liked") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = smartisanClick {
                            if (loggedIn) onOpen(OnlineTarget.LikedSongs) else onLogin()
                        },
                    )
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(LocalMusicColors.current.playingRed.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    OnlineText(
                        text = "♥",
                        size = 20,
                        color = LocalMusicColors.current.playingRed,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    OnlineText(
                        text = "我喜欢的音乐",
                        size = 14,
                        color = LocalMusicColors.current.textEmphasis,
                    )
                    Spacer(Modifier.height(3.dp))
                    OnlineText(
                        text =
                            if (loggedIn) "$likedCount 首"
                            else "登录后同步你标记红心的歌曲",
                        size = 11,
                        color = LocalMusicColors.current.textTertiary,
                    )
                }
                if (loggedIn) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(LocalMusicColors.current.surfaceRaised)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = smartisanClick {
                                    // 心动统一实现：我喜欢最近一首当种子真播。
                                    com.smartisan.music.ui.playback.launchIntelligenceMode(
                                        scope,
                                        context,
                                        browser,
                                    )
                                },
                            )
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        OnlineText(
                            text = "♡ 心动模式",
                            size = 12,
                            weight = FontWeight.Medium,
                            color = LocalMusicColors.current.textPrimary,
                        )
                    }
                }
            }
        }
        // 听歌排行只在「近期」出现；「创建」不放，「收藏」三行全不放。
        if (loggedIn && recordPinned && filter == 0) {
            item(key = "record-pinned") {
                MineRecordRow(
                    loggedIn = true,
                    listenSongs = shownProfile?.listenSongs,
                    pinned = true,
                    onClick = { onOpen(OnlineTarget.ListenRecord) },
                    onTogglePin = { toggleRecordPin() },
                )
            }
        }
        if (loggedIn && playlists == null && error == null) {
            item { OnlineStatusMessage(text = "正在加载歌单…") }
        }
        items((shownPlaylists).distinctBy { "mine-" + it.id }, key = { "mine-" + it.id }) { playlist ->
            val isLikedPlaylist = playlist.specialType == 5 ||
                (playlist.creatorId == myUserId && playlist.name.contains("喜欢的音乐"))
            if (isLikedPlaylist) {
                // 真实「用户名喜欢的音乐」歌单行：真实封面/首数 + 心动模式按钮，
                // 不再另加 0 首占位行重复。
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = smartisanClick {
                                onOpen(
                                    OnlineTarget.PlaylistDetail(playlist.id, playlist.name),
                                )
                            },
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NeteaseCover(
                        url = playlist.coverUrl,
                        modifier = Modifier.size(48.dp),
                        cornerRadius = 6.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        OnlineText(
                            text = playlist.name,
                            size = 14,
                            color = LocalMusicColors.current.textEmphasis,
                        )
                        Spacer(Modifier.height(3.dp))
                        OnlineText(
                            text = (if (playlist.trackCount > 0) {
                                playlist.trackCount
                            } else {
                                likedCount
                            }).toString() + " 首",
                            size = 11,
                            color = LocalMusicColors.current.textTertiary,
                        )
                    }
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(LocalMusicColors.current.surfaceRaised)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = smartisanClick {
                                    com.smartisan.music.ui.playback.launchIntelligenceMode(
                                        scope,
                                        context,
                                        browser,
                                        playlistId = playlist.id,
                                    )
                                },
                            )
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        OnlineText(
                            text = "♡ 心动模式",
                            size = 12,
                            weight = FontWeight.Medium,
                            color = LocalMusicColors.current.textPrimary,
                        )
                    }
                }
            } else HomeListRow(
                coverUrl = playlist.coverUrl,
                title = playlist.name,
                subtitle =
                    "歌单 · " + playlist.trackCount + "首" +
                        if (playlist.creatorName.isNotBlank()) {
                            " · " + playlist.creatorName
                        } else {
                            ""
                        },
                onClick = { onOpen(OnlineTarget.PlaylistDetail(playlist.id, playlist.name)) },
                onLongClick = { morePlaylist = playlist },
            )
        }
        if (loggedIn && playlists != null && shownPlaylists.isEmpty()) {
            item { OnlineStatusMessage(text = "这里还没有歌单") }
        }
        if (error != null) {
            item { OnlineStatusMessage(text = error ?: "") }
        }
        if (filter == 0 && (!loggedIn || !recordPinned)) {
            item(key = "record") {
                MineRecordRow(
                    loggedIn = loggedIn,
                    listenSongs = shownProfile?.listenSongs,
                    pinned = false,
                    onClick = {
                        if (loggedIn) onOpen(OnlineTarget.ListenRecord) else onLogin()
                    },
                    onTogglePin = { toggleRecordPin() },
                )
            }
        }
        if (filter != 2) {
            item(key = "create-playlist") {
                MineCreatePlaylistRow(
                    onClick = { if (loggedIn) creating = true else onLogin() },
                )
            }
            item(key = "import-playlist") {
                MineImportPlaylistRow(
                    onClick = { if (loggedIn) importDialog = true else onLogin() },
                )
            }
        }
        // 底部留白：末行能完整滚到播放条+底栏上方，不被挡住。
        item { Spacer(Modifier.height(120.dp)) }
    }
    }
    }

    if (creating) {
        NeteaseCreatePlaylistDialog(
            onDismiss = { creating = false },
            onCreated = { name ->
                creating = false
                scope.launch {
                    NeteaseRepository
                        .createPlaylist(name)
                        .onSuccess {
                            showOnlineToast(context, "已创建歌单：" + name)
                            NeteaseRepository.userPlaylists().onSuccess { playlists = it }
                        }
                        .onFailure { showOnlineToast(context, "创建失败：" + (it.message ?: "未知错误")) }
                }
            },
        )
    }
    if (importDialog) {
        fun finishImport(result: Result<com.smartisan.music.data.online.NeteaseImportedPlaylist>) {
            result
                .onSuccess { imported ->
                    importDialog = false
                    showOnlineToast(
                        context,
                        if (imported.importedCount >= imported.sourceCount) {
                            "已导入歌单「" + imported.name + "」" +
                                imported.importedCount + "首"
                        } else {
                            "已导入「" + imported.name + "」" +
                                imported.importedCount + "/" +
                                imported.sourceCount +
                                "首，其余未能匹配/加入"
                        },
                    )
                    refreshPlaylists()
                }
                .onFailure {
                    showOnlineToast(context, it.message ?: "导入失败，请重试")
                }
            importing = false
        }
        MineImportPlaylistDialog(
            importing = importing,
            onDismiss = { importDialog = false },
            onImport = { text ->
                if (!importing) {
                    importing = true
                    scope.launch {
                        finishImport(NeteaseRepository.importPlaylistFromText(text))
                    }
                }
            },
            onImportLines = { name, lines ->
                if (!importing) {
                    importing = true
                    scope.launch {
                        finishImport(
                            NeteaseRepository.importPlaylistFromSongLines(name, lines),
                        )
                    }
                }
            },
            onImportImage = { name, uri ->
                if (!importing) {
                    importing = true
                    scope.launch {
                        val result = runCatching {
                            val lines = recognizePlaylistImageLines(context, uri)
                            if (lines.isEmpty()) error("图片里没有识别到文字")
                            val linkLine = lines.firstOrNull {
                                it.contains("music.163.com") && it.contains("playlist")
                            }
                            if (linkLine != null) {
                                NeteaseRepository.importPlaylistFromText(linkLine)
                                    .getOrThrow()
                            } else {
                                NeteaseRepository.importPlaylistFromSongLines(
                                    name,
                                    lines,
                                ).getOrThrow()
                            }
                        }
                        finishImport(result)
                    }
                }
            },
            onImportFile = { uri ->
                if (!importing) {
                    importing = true
                    scope.launch {
                        val result = runCatching {
                            val (fileName, lines) = readPlaylistFileLines(context, uri)
                            if (lines.isEmpty()) error("文件里没有可导入的歌曲")
                            val linkLine = lines.firstOrNull {
                                it.contains("music.163.com") && it.contains("playlist")
                            }
                            if (linkLine != null && lines.size == 1) {
                                NeteaseRepository.importPlaylistFromText(linkLine)
                                    .getOrThrow()
                            } else {
                                NeteaseRepository.importPlaylistFromSongLines(
                                    fileName,
                                    lines,
                                ).getOrThrow()
                            }
                        }
                        finishImport(result)
                    }
                }
            },
        )
    }

    morePlaylist?.let { playlist ->
        val isOwn = myUserId > 0L && playlist.creatorId == myUserId
        MinePlaylistMoreSheet(
            playlist = playlist,
            pinned = playlist.id in pinnedPlaylistIds,
            onDismiss = { morePlaylist = null },
            onTogglePin = {
                val target = playlist.id !in pinnedPlaylistIds
                scope.launch {
                    homePrefs.setPlaylistPinned(myUserId, playlist.id, target)
                    showOnlineToast(
                        context,
                        if (target) "已置顶「" + playlist.name + "」"
                        else "已取消置顶「" + playlist.name + "」",
                    )
                }
            },
            onRename = if (isOwn) {
                { renamingPlaylist = playlist }
            } else {
                null
            },
            onDelete = if (isOwn) {
                { onRequestDeletePlaylist(playlist.id, playlist.name) }
            } else {
                null
            },
            onUnsubscribe = if (!isOwn) {
                {
                    scope.launch {
                        NeteaseRepository
                            .setPlaylistSubscribed(playlist.id, false)
                            .onSuccess {
                                showOnlineToast(context, "已取消收藏「" + playlist.name + "」")
                                refreshPlaylists()
                            }
                            .onFailure {
                                showOnlineToast(context, it.message ?: "取消收藏失败")
                            }
                    }
                }
            } else {
                null
            },
        )
    }

    renamingPlaylist?.let { playlist ->
        NeteaseRenamePlaylistDialog(
            initialName = playlist.name,
            onDismiss = { renamingPlaylist = null },
            onConfirm = { newName ->
                renamingPlaylist = null
                scope.launch {
                    NeteaseRepository
                        .renamePlaylist(playlist.id, newName)
                        .onSuccess {
                            showOnlineToast(context, "已重命名为「" + newName + "」")
                            refreshPlaylists()
                        }
                        .onFailure {
                            showOnlineToast(context, it.message ?: "重命名失败")
                        }
                }
            },
        )
    }

}

/** 「我的」快捷药丸：高 36dp、半透明深色底、白色细线图标 + 12sp 文字。 */
@Composable
private fun MinePill(
    label: String,
    glyph: ShortcutGlyph,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .height(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.32f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MinePillIcon(glyph)
        Spacer(Modifier.width(5.dp))
        OnlineText(
            text = label,
            size = 12,
            color = Color.White,
        )
    }
}

/**
 * 药丸内白色细线图标（17dp，24 网格描边 1.9/24）：最近=时钟圆+指针、
 * 本地=圆角方框+下箭头、网盘=云+上箭头、我喜欢=实心心、编辑=九宫格圆点，
 * 其余快捷功能各有对应字形，不再用三横线兜底。
 */
@Composable
private fun MinePillIcon(glyph: ShortcutGlyph) {
    Canvas(Modifier.size(17.dp)) {
        val grid = iconGrid()
        val color = Color.White
        fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float = 1.9f) =
            gridLine(grid, x1, y1, x2, y2, color, width)
        fun polyline(vararg points: Pair<Float, Float>, width: Float = 1.9f) =
            gridPolyline(grid, points.toList(), color, width)
        when (glyph) {
            ShortcutGlyph.Clock -> {
                gridCircle(grid, 12f, 12f, 8.4f, color, widthUnits = 1.65f)
                polyline(12f to 7.6f, 12f to 12f, 15.2f to 14f)
            }
            ShortcutGlyph.Timer -> {
                line(9f, 3.6f, 15f, 3.6f)
                line(12f, 3.6f, 12f, 5.8f)
                gridCircle(grid, 12f, 13.6f, 7.4f, color, widthUnits = 1.65f)
                polyline(12f to 9.8f, 12f to 13.6f, 14.8f to 15.4f)
            }
            ShortcutGlyph.DownloadBox -> {
                gridRoundRect(grid, 4f, 5f, 16f, 14f, 3.4f, color, widthUnits = 1.65f)
                line(12f, 8.4f, 12f, 14.2f)
                polyline(9.4f to 11.8f, 12f to 14.4f, 14.6f to 11.8f)
            }
            ShortcutGlyph.DownloadArrow -> {
                line(12f, 4.5f, 12f, 14.8f, width = 2f)
                polyline(7.8f to 10.8f, 12f to 15f, 16.2f to 10.8f, width = 2f)
                line(5.5f, 19f, 18.5f, 19f, width = 2f)
            }
            ShortcutGlyph.Cloud -> {
                gridPath(grid, grid.cloudPath(), color, widthUnits = 1.65f)
                line(12f, 16.5f, 12f, 11.8f)
                polyline(9.9f to 13.9f, 12f to 11.8f, 14.1f to 13.9f)
            }
            ShortcutGlyph.Heart ->
                gridPath(grid, grid.heartPath(), color, filled = true, widthUnits = 0.8f)
            ShortcutGlyph.Grid -> {
                for (row in 0 until 3) {
                    for (col in 0 until 3) {
                        gridCircle(
                            grid,
                            6f + col * 6f,
                            6f + row * 6f,
                            2f,
                            color,
                            filled = true,
                        )
                    }
                }
            }
            ShortcutGlyph.Calendar -> {
                gridRoundRect(grid, 4f, 5.4f, 16f, 14.2f, 3f, color, widthUnits = 1.65f)
                line(4f, 10f, 20f, 10f)
                gridCircle(grid, 12f, 15f, 1.7f, color, filled = true)
            }
            ShortcutGlyph.Radio -> {
                line(6.4f, 9.4f, 17.4f, 4.2f)
                gridCircle(grid, 17.4f, 4.2f, 1.3f, color, filled = true)
                gridRoundRect(grid, 3.6f, 9.2f, 16.8f, 10.2f, 2.8f, color, widthUnits = 1.65f)
                gridCircle(grid, 8.2f, 14.3f, 2.2f, color, widthUnits = 1.65f)
                line(13.2f, 12.8f, 17.8f, 12.8f)
                line(13.2f, 15.8f, 17.8f, 15.8f)
            }
            ShortcutGlyph.AddList, ShortcutGlyph.Playlist -> {
                listOf(6.5f, 12f, 17.5f).forEachIndexed { index, cy ->
                    gridCircle(grid, 5f, cy, 1.5f, color, filled = true)
                    val endX = if (glyph == ShortcutGlyph.AddList && index == 2) 14.5f else 20f
                    line(9f, cy, endX, cy)
                }
                if (glyph == ShortcutGlyph.AddList) {
                    line(18f, 15f, 18f, 20f)
                    line(15.5f, 17.5f, 20.5f, 17.5f)
                }
            }
            ShortcutGlyph.Star ->
                gridPath(
                    grid,
                    grid.starPath(centerX = 12f, centerY = 12.4f, outer = 8.8f, inner = 3.7f),
                    color,
                    widthUnits = 1.65f,
                )
            ShortcutGlyph.Search -> {
                gridCircle(grid, 10.5f, 10.5f, 6.2f, color, widthUnits = 1.65f)
                line(15.2f, 15.2f, 20f, 20f, width = 2f)
            }
            ShortcutGlyph.Wave -> {
                listOf(
                    5f to 3f,
                    8.7f to 5.6f,
                    12.3f to 7.4f,
                    16f to 5f,
                    19.6f to 2.8f,
                ).forEach { (x, half) -> line(x, 12f - half, x, 12f + half, width = 2.2f) }
            }
            ShortcutGlyph.Sliders -> {
                listOf(7f to 15f, 12f to 9f, 17f to 13.5f).forEach { (cy, knobX) ->
                    line(4.5f, cy, 19.5f, cy)
                    gridCircle(grid, knobX, cy, 2.5f, color, filled = true)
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
                gridPath(grid, folder, color, widthUnits = 1.65f)
            }
            ShortcutGlyph.Gear -> {
                gridCircle(grid, 12f, 12f, 3.1f, color, widthUnits = 1.65f)
                for (i in 0 until 8) {
                    val angle = Math.toRadians(i * 45.0)
                    line(
                        12f + (5.6f * kotlin.math.cos(angle)).toFloat(),
                        12f + (5.6f * kotlin.math.sin(angle)).toFloat(),
                        12f + (8.4f * kotlin.math.cos(angle)).toFloat(),
                        12f + (8.4f * kotlin.math.sin(angle)).toFloat(),
                        width = 2.3f,
                    )
                }
            }
        }
    }
}

@Composable
internal fun OnlineSearchContent(
    likedIds: Set<Long>,
    playbackState: SongPlaybackState,
    onPlay: (List<NeteaseSong>, Int) -> Unit,
    onTrackMore: (NeteaseSong) -> Unit,
    onOpen: (OnlineTarget) -> Unit,
    onBack: () -> Unit = {},
) {
    var keyword by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(NeteaseSearchType.Song) }
    var result by remember { mutableStateOf<com.smartisan.music.data.online.NeteaseSearchResult?>(null) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var hotWords by remember {
        mutableStateOf<List<com.smartisan.music.data.online.NeteaseHotWord>>(emptyList())
    }
    var hotFailed by remember { mutableStateOf(false) }
    var hotReload by remember { mutableStateOf(0) }
    var hotSongs by remember { mutableStateOf<List<NeteaseSong>>(emptyList()) }
    var hotSongsFailed by remember { mutableStateOf(false) }
    var topLists by remember { mutableStateOf<List<NeteasePlaylist>>(emptyList()) }
    var suggestions by remember {
        mutableStateOf<com.smartisan.music.data.online.NeteaseSearchResult?>(null)
    }
    var guessSeed by remember { mutableStateOf(0) }
    var subPage by remember { mutableStateOf<String?>(null) }
    // 搜索渠道：null=默认渠道；非空为已启用脚本声明的渠道码（kw/kg/tx/mg）。
    var channel by remember { mutableStateOf<String?>(null) }
    var channels by remember { mutableStateOf<List<String>>(emptyList()) }
    var channelMenuVisible by remember { mutableStateOf(false) }
    var channelSongs by remember {
        mutableStateOf<List<com.smartisan.music.data.lx.ChannelSong>?>(null)
    }
    // 下次上拉应请求的原始页码（整页短歌被过滤续拉后由结果给出）。
    var channelNextPage by remember { mutableStateOf(2) }
    var channelHasMore by remember { mutableStateOf(false) }
    var channelLoadingMore by remember { mutableStateOf(false) }
    // 搜索代次：连搜/切渠道时旧请求回来不覆盖新结果。
    var searchSeq by remember { mutableStateOf(0) }
    var channelActionSong by remember {
        mutableStateOf<com.smartisan.music.data.lx.ChannelSong?>(null)
    }
    // 渠道结果多选（同歌单多选，底栏只有下一首/下载）。
    var channelMultiMode by remember { mutableStateOf(false) }
    var channelSelectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    // 播放全部起播的渠道+关键词：上拉新页并入该队列尾部。
    var channelPlayAllKey by remember { mutableStateOf<String?>(null) }
    fun exitChannelMulti() {
        channelMultiMode = false
        channelSelectedIds = emptySet()
    }
    val searchBrowser = LocalPlaybackBrowser.current
    val resultListState = rememberLazyListState()
    val suggestListState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val historyStore = remember {
        com.smartisan.music.data.search.SearchHistoryStore(context.applicationContext)
    }
    val history by historyStore.history.collectAsState(initial = emptyList())
    // 上次搜索渠道持久化：null=默认；哨兵表示尚未读到保存值。
    val savedChannel by historyStore.searchChannel.collectAsState(initial = "__loading__")
    var channelRestored by remember { mutableStateOf(false) }
    val playHistoryStore = remember { PlayHistoryStore(context.applicationContext) }
    val playHistory by playHistoryStore.entries.collectAsState(initial = emptyList())

    LaunchedEffect(Unit) {
        channels = withContext(Dispatchers.IO) {
            runCatching {
                com.smartisan.music.playback.OnlinePlaybackResolver
                    .availableSearchChannels(context)
            }.getOrDefault(emptyList())
        }
        // 已选渠道若不再可用（脚本被禁用）回落默认，不留假渠道。
        if (channel != null && channel !in channels) {
            channel = null
            channelSongs = null
            historyStore.setSearchChannel(null)
        }
    }
    LaunchedEffect(savedChannel, channels) {
        if (channelRestored || savedChannel == "__loading__") return@LaunchedEffect
        if (savedChannel != null && channels.isEmpty()) {
            // 渠道列表还没加载完，等它回来再判定是否可用。
            return@LaunchedEffect
        }
        channelRestored = true
        val saved = savedChannel
        if (saved != null) {
            if (saved in channels) {
                channel = saved
            } else {
                // 上次渠道因脚本禁用/卸载不可用：回退默认并更新保存值。
                channel = null
                historyStore.setSearchChannel(null)
            }
        }
    }
    LaunchedEffect(hotReload) {
        hotFailed = false
        hotSongsFailed = false
        launch {
            val result = kotlinx.coroutines.withTimeoutOrNull(12_000L) {
                NeteaseRepository.hotSearchWords()
            }
            when {
                result == null -> hotFailed = true
                result.isSuccess && result.getOrNull().isNullOrEmpty() -> hotFailed = true
                result.isSuccess -> hotWords = result.getOrThrow()
                else -> hotFailed = true
            }
        }
        launch {
            val topResult = kotlinx.coroutines.withTimeoutOrNull(12_000L) {
                NeteaseRepository.topLists()
            }
            if (topResult == null) {
                hotSongsFailed = true
                return@launch
            }
            topResult
                .onSuccess { lists ->
                    topLists = lists
                    val hotList = lists.firstOrNull { it.name.contains("热歌") }
                    if (hotList == null) {
                        hotSongsFailed = true
                    } else {
                        val detail = kotlinx.coroutines.withTimeoutOrNull(12_000L) {
                            NeteaseRepository.playlistDetail(hotList.id)
                        }
                        when {
                            detail == null -> hotSongsFailed = true
                            detail.isSuccess && detail.getOrNull()?.songs.isNullOrEmpty() ->
                                hotSongsFailed = true
                            detail.isSuccess -> hotSongs = detail.getOrThrow().songs
                            else -> hotSongsFailed = true
                        }
                    }
                }
                .onFailure { hotSongsFailed = true }
        }
    }
    LaunchedEffect(keyword, channel) {
        val trimmed = keyword.trim()
        if (channel != null || trimmed.isEmpty() || result != null) {
            suggestions = null
            return@LaunchedEffect
        }
        delay(300L)
        NeteaseRepository.searchSuggest(trimmed)
            .onSuccess { if (keyword.trim() == trimmed) suggestions = it }
            .onFailure { suggestions = null }
    }

    fun submit(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        keyword = trimmed
        suggestions = null
        exitChannelMulti()
        val selectedChannel = channel
        val seq = ++searchSeq
        scope.launch {
            historyStore.record(trimmed)
            loading = true
            failed = false
            if (selectedChannel != null) {
                channelNextPage = 2
                channelHasMore = false
                val found = withContext(Dispatchers.IO) {
                    runCatching {
                        com.smartisan.music.data.lx.CrossPlatformSearch
                            .searchChannelPage(selectedChannel, trimmed, 30, page = 1)
                    }
                }
                if (seq != searchSeq) return@launch
                found
                    .onSuccess { page ->
                        channelSongs = page.songs
                        channelNextPage = page.nextPage
                        channelHasMore = page.hasMore
                        com.smartisan.music.data.lx.ChannelSongStore
                            .remember(context, page.songs)
                    }
                    .onFailure {
                        failed = true
                        channelSongs = null
                    }
            } else {
                val found = NeteaseRepository
                    .search(trimmed, type, 30, 0, filterShortSongs = true)
                if (seq != searchSeq) return@launch
                found
                    .onSuccess { result = it }
                    .onFailure {
                        failed = true
                        result = null
                    }
            }
            if (seq == searchSeq) loading = false
        }
    }

    fun loadMoreChannel() {
        val selectedChannel = channel ?: return
        val current = channelSongs ?: return
        if (channelLoadingMore || !channelHasMore || loading) return
        val query = keyword.trim()
        if (query.isEmpty()) return
        channelLoadingMore = true
        scope.launch {
            // 整页短歌过滤/整页重复时继续往后拉，直到有新歌或没有更多，
            // 避免上拉停在原地假死；上限防死循环。
            var pageToFetch = channelNextPage
            var merged = current
            var hasMore = true
            var attempts = 0
            var failure: Throwable? = null
            while (hasMore && merged.size == current.size && attempts < 20) {
                attempts += 1
                val found = withContext(Dispatchers.IO) {
                    runCatching {
                        com.smartisan.music.data.lx.CrossPlatformSearch
                            .searchChannelPage(
                                selectedChannel, query, 30, page = pageToFetch,
                            )
                    }
                }
                val page = found.getOrElse {
                    failure = it
                    null
                } ?: break
                merged = (merged + page.songs).distinctBy { it.mediaId }
                pageToFetch = page.nextPage
                hasMore = page.hasMore
                com.smartisan.music.data.lx.ChannelSongStore
                    .remember(context, page.songs)
            }
            // 切换渠道/新关键词后旧分页结果作废。
            if (channel == selectedChannel && keyword.trim() == query) {
                if (failure != null && merged.size == current.size) {
                    channelHasMore = false
                } else {
                    val addedSongs = merged.filter { song ->
                        current.none { it.mediaId == song.mediaId }
                    }
                    channelSongs = merged
                    channelNextPage = pageToFetch
                    channelHasMore = hasMore
                    // 播放全部队列跟随分页：新加载的歌并入队列尾部。
                    if (addedSongs.isNotEmpty() &&
                        channelPlayAllKey == selectedChannel + "|" + query
                    ) {
                        com.smartisan.music.data.lx.ChannelSongStore
                            .remember(context, addedSongs)
                        searchBrowser?.addMediaItems(
                            addedSongs.map { it.toMediaItem() },
                        )
                    }
                }
            }
            channelLoadingMore = false
        }
    }

    // 上拉到底自动加载下一页。
    LaunchedEffect(resultListState, channel, channelSongs?.size) {
        snapshotFlow {
            resultListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        }.collect { lastVisible ->
            val total = channelSongs?.size ?: 0
            if (channel != null && total > 0 && lastVisible >= total - 5) {
                loadMoreChannel()
            }
        }
    }

    fun playChannelSongs(
        songs: List<com.smartisan.music.data.lx.ChannelSong>,
        index: Int,
    ) {
        com.smartisan.music.data.lx.ChannelSongStore.remember(context, songs)
        searchBrowser.replaceQueueAndPlay(songs.map { it.toMediaItem() }, index)
    }

    val placeholderWord = hotWords.firstOrNull()?.word.orEmpty()
    val guessPool = remember(history, playHistory, hotWords) {
        buildList {
            addAll(history)
            playHistory.forEach { entry ->
                entry.artist.split('/', '、', ',').forEach { name ->
                    val trimmed = name.trim()
                    if (trimmed.isNotEmpty()) add(trimmed)
                }
            }
            addAll(hotWords.map { it.word })
        }.distinct()
    }
    val guessWords = remember(guessPool, guessSeed) {
        if (guessPool.isEmpty()) {
            emptyList()
        } else {
            guessPool.shuffled(kotlin.random.Random(guessSeed * 7919L + guessPool.size))
                .take(6)
        }
    }

    // 系统返回与标题 chevron 同落点：先退子页、再清结果、最后关搜索。
    androidx.activity.compose.BackHandler(
        enabled = channelMultiMode || subPage != null || result != null ||
            channelSongs != null,
    ) {
        when {
            channelMultiMode -> exitChannelMulti()
            subPage != null -> subPage = null
            channelSongs != null -> {
                channelSongs = null
                keyword = ""
            }
            result != null -> {
                result = null
                keyword = ""
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxSize().background(LocalMusicColors.current.pageBackground)
            .statusBarsPadding(),
    ) {
        // 顶部：返回 + 圆角搜索框（渠道图标点按切换搜索渠道/占位热词/搜索），无问小宝。
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchBackChevron(onClick = {
                when {
                    subPage != null -> subPage = null
                    channelSongs != null -> {
                        channelSongs = null
                        keyword = ""
                    }
                    result != null -> {
                        result = null
                        keyword = ""
                    }
                    else -> onBack()
                }
            })
            Row(
                Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(LocalMusicColors.current.surfaceRaised)
                    .padding(start = 8.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = smartisanClick {
                                if (channels.isEmpty()) {
                                    showOnlineToast(context, "暂无其他搜索渠道")
                                } else {
                                    channelMenuVisible = true
                                }
                            },
                        )
                        .semantics {
                            contentDescription = "切换搜索渠道"
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    // 当前渠道图标（默认即图一），点按切换渠道，不再用放大镜/代码文字。
                    ChannelIcon(channel = channel, size = 26.dp)
                }
                Spacer(Modifier.width(6.dp))
                BasicTextField(
                    value = keyword,
                    onValueChange = {
                        keyword = it
                        if (it.isBlank()) {
                            result = null
                            channelSongs = null
                            exitChannelMulti()
                            failed = false
                            suggestions = null
                        }
                    },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    textStyle = TextStyle(
                        color = LocalMusicColors.current.textEmphasis,
                        fontSize = 15.sp,
                    ),
                    cursorBrush = SolidColor(LocalMusicColors.current.playingRed),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        submit(keyword.ifBlank { placeholderWord })
                    }),
                    decorationBox = { inner ->
                        Box {
                            if (keyword.isEmpty()) {
                                OnlineText(
                                    text = placeholderWord.ifBlank { "搜索歌曲、歌手、专辑、歌单" },
                                    size = 15,
                                    color = LocalMusicColors.current.textTertiary,
                                )
                            }
                            inner()
                        }
                    },
                )
                if (keyword.isNotEmpty()) {
                    OnlineText(
                        text = "×",
                        size = 18,
                        color = LocalMusicColors.current.textTertiary,
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    keyword = ""
                                    result = null
                                    channelSongs = null
                                    suggestions = null
                                    failed = false
                                },
                            )
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                    )
                }
                Box(
                    Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(LocalMusicColors.current.dividerSoft),
                )
                OnlineText(
                    text = "搜索",
                    size = 15,
                    weight = FontWeight.Medium,
                    color = LocalMusicColors.current.textEmphasis,
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = smartisanClick {
                                submit(keyword.ifBlank { placeholderWord })
                            },
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }

        when {
            subPage != null -> {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OnlineText(
                        text = subPage.orEmpty(),
                        size = 17,
                        weight = FontWeight.Bold,
                        color = LocalMusicColors.current.textEmphasis,
                    )
                }
                when (subPage) {
                    "歌手" -> OnlineArtistTabContent(onOpen = onOpen)
                    "曲风" -> OnlinePlaylistTabContent(onOpen = onOpen)
                    else -> {
                        if (topLists.isEmpty()) {
                            OnlineStatusMessage(
                                text = if (hotSongsFailed) "排行榜加载失败" else "正在加载…",
                                actionLabel = if (hotSongsFailed) "重试" else null,
                                onAction = if (hotSongsFailed) {
                                    { hotReload += 1 }
                                } else {
                                    null
                                },
                            )
                        } else {
                            LazyColumn(Modifier.fillMaxSize()) {
                                items((topLists).distinctBy { "chart-" + it.id }, key = { "chart-" + it.id }) { playlist ->
                                    HomeListRow(
                                        coverUrl = playlist.coverUrl,
                                        title = playlist.name,
                                        subtitle = playlist.trackCount.toString() + " 首",
                                        onClick = {
                                            onOpen(
                                                OnlineTarget.PlaylistDetail(
                                                    playlist.id,
                                                    playlist.name,
                                                ),
                                            )
                                        },
                                    )
                                }
                                item { Spacer(Modifier.height(84.dp)) }
                            }
                        }
                    }
                }
            }
            channel != null && (channelSongs != null || loading || failed) -> {
                // 渠道搜索结果：与默认搜索同一歌曲行样式，只能播放/下载
                // （更多弹层只有下一首/下载，无喜欢/收藏到歌单）。
                val songs = channelSongs.orEmpty()
                val currentChannelIndex = songs.indexOfFirst {
                    playbackState.mediaId == it.mediaId
                }
                Box(Modifier.fillMaxSize()) {
                    LazyColumn(state = resultListState, modifier = Modifier.fillMaxSize()) {
                        if (songs.isNotEmpty() && !loading && !failed) {
                            item(key = "channel-play-all") {
                                com.smartisan.music.ui.components.SheetPlayAllRow(
                                    title = "播放全部",
                                    meta = songs.size.toString() + "首" +
                                        com.smartisan.music.ui.components
                                            .formatTotalDuration(
                                                songs.sumOf { it.durationMs },
                                            ).let {
                                                if (it.isBlank()) "" else " · " + it
                                            },
                                    enabled = true,
                                    onPlayAll = {
                                        channelPlayAllKey =
                                            channel + "|" + keyword.trim()
                                        playChannelSongs(songs, 0)
                                    },
                                ) {
                                    com.smartisan.music.ui.components.DetailIconButton(
                                        com.smartisan.music.ui.components
                                            .DetailIcon.MultiSelect,
                                        "多选",
                                        if (channelMultiMode) {
                                            LocalMusicColors.current.playingRed
                                        } else {
                                            LocalMusicColors.current.textPrimary
                                        },
                                        onClick = {
                                            if (channelMultiMode) {
                                                exitChannelMulti()
                                            } else {
                                                channelMultiMode = true
                                            }
                                        },
                                    )
                                }
                            }
                        }
                        when {
                            loading -> item { OnlineStatusMessage(text = "正在搜索…") }
                            failed -> item {
                                OnlineStatusMessage(
                                    text = "搜索失败，请稍后重试",
                                    actionLabel = "重试",
                                    onAction = { submit(keyword) },
                                )
                            }
                            songs.isEmpty() -> item {
                                OnlineStatusMessage(
                                    text = "没有找到相关内容",
                                    actionLabel = "重试",
                                    onAction = { submit(keyword) },
                                )
                            }
                            else -> itemsIndexed(
                                songs,
                                key = { index, song -> song.mediaId + "-" + index },
                            ) { index, song ->
                                OnlineDetailTrackRow(
                                    song = NeteaseSong(
                                        id = 0L,
                                        name = song.name,
                                        artistText = song.singer,
                                        albumName = song.albumName,
                                        coverUrl = song.coverUrl,
                                        durationMs = song.durationMs,
                                    ),
                                    playing = playbackState.mediaId == song.mediaId &&
                                        playbackState.playing,
                                    liked = false,
                                    selectChecked = if (channelMultiMode) {
                                        song.mediaId in channelSelectedIds
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        if (channelMultiMode) {
                                            channelSelectedIds =
                                                if (song.mediaId in channelSelectedIds) {
                                                    channelSelectedIds - song.mediaId
                                                } else {
                                                    channelSelectedIds + song.mediaId
                                                }
                                        } else {
                                            playChannelSongs(songs, index)
                                        }
                                    },
                                    onMoreClick = { channelActionSong = song },
                                )
                            }
                        }
                        if (songs.isNotEmpty()) {
                            item {
                                OnlineStatusMessage(
                                    text = when {
                                        channelLoadingMore -> "正在加载更多…"
                                        channelHasMore -> "上拉加载更多"
                                        else -> "没有更多了"
                                    },
                                )
                            }
                        }
                        item { Spacer(Modifier.height(84.dp)) }
                    }
                    LocateCurrentFab(
                        listState = resultListState,
                        targetListIndex = currentChannelIndex.takeIf { it >= 0 }
                            ?.plus(1),
                        onLocate = {
                            if (currentChannelIndex >= 0) {
                                scope.locateToListIndex(
                                    resultListState, currentChannelIndex + 1,
                                ) {}
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(
                                end = 16.dp,
                                bottom = if (channelMultiMode) 118.dp else 70.dp,
                            ),
                    )
                    if (channelMultiMode) {
                        SongMultiSelectBar(
                            selectedCount = channelSelectedIds.size,
                            totalCount = songs.size,
                            onSelectAll = {
                                channelSelectedIds =
                                    if (channelSelectedIds.size >= songs.size) {
                                        emptySet()
                                    } else {
                                        songs.map { it.mediaId }.toSet()
                                    }
                            },
                            onDone = { exitChannelMulti() },
                            onPlayNext = {
                                val chosen = songs.filter {
                                    it.mediaId in channelSelectedIds
                                }
                                val browser = searchBrowser
                                if (browser == null) {
                                    showOnlineToast(context, "播放器未就绪")
                                } else if (chosen.isNotEmpty()) {
                                    com.smartisan.music.data.lx.ChannelSongStore
                                        .remember(context, chosen)
                                    val items = chosen.map { it.toMediaItem() }
                                    if (browser.mediaItemCount == 0) {
                                        browser.setMediaItems(items)
                                        browser.prepare()
                                        browser.play()
                                    } else {
                                        browser.addMediaItems(
                                            browser.currentMediaItemIndex + 1,
                                            items,
                                        )
                                    }
                                    showOnlineToast(
                                        context,
                                        "已将 " + chosen.size + " 首加入下一首播放",
                                    )
                                    exitChannelMulti()
                                }
                            },
                            onAddToPlaylist = null,
                            onDownload = {
                                val chosen = songs.filter {
                                    it.mediaId in channelSelectedIds
                                }
                                if (chosen.isNotEmpty()) {
                                    val added = com.smartisan.music.data.online
                                        .DownloadManager
                                        .enqueueChannel(context, chosen)
                                    showOnlineToast(
                                        context,
                                        if (added > 0) {
                                            "已加入下载队列 " + added +
                                                " 首，可在「我的-下载」查看进度"
                                        } else {
                                            "所选歌曲已下载或已在下载队列中，未重复下载"
                                        },
                                    )
                                    exitChannelMulti()
                                }
                            },
                            onDelete = null,
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
            result != null || loading || failed -> {
                // 结果分类：文字 tab + 红下划线（无播客假 tab）。
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf(
                        "单曲" to NeteaseSearchType.Song,
                        "歌手" to NeteaseSearchType.Artist,
                        "专辑" to NeteaseSearchType.Album,
                        "歌单" to NeteaseSearchType.Playlist,
                        "MV" to NeteaseSearchType.Mv,
                    ).forEach { (label, searchType) ->
                        val selected = type == searchType
                        Column(
                            Modifier
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Tab,
                                    onClick = smartisanClick {
                                        type = searchType
                                        if (keyword.isNotBlank()) submit(keyword)
                                    },
                                )
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            OnlineText(
                                text = label,
                                size = 15,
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
                                    .width(20.dp)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(
                                        if (selected) {
                                            LocalMusicColors.current.playingRed
                                        } else {
                                            Color.Transparent
                                        },
                                    ),
                            )
                        }
                    }
                }
                val current = result
                val currentSongIndex = current?.songs?.indexOfFirst {
                    playbackState.mediaId == onlineMediaId(it.id)
                } ?: -1
                Box(Modifier.fillMaxSize()) {
                LazyColumn(state = resultListState, modifier = Modifier.fillMaxSize()) {
                    when {
                        loading -> item { OnlineStatusMessage(text = "正在搜索…") }
                        failed -> item {
                            OnlineStatusMessage(
                                text = "搜索失败，请稍后重试",
                                actionLabel = "重试",
                                onAction = { submit(keyword) },
                            )
                        }
                        current != null -> {
                            if (current.songs.isNotEmpty()) {
                                itemsIndexed(
                                    current.songs,
                                    key = { index, song -> ("s-" + song.id).toString() + "-" + index },
                                ) { index, song ->
                                    OnlineTrackRow(
                                        index = index,
                                        song = song,
                                        playing = playbackState.mediaId ==
                                            onlineMediaId(song.id) && playbackState.playing,
                                        liked = song.id in likedIds,
                                        onClick = { onPlay(current.songs, index) },
                                        onMoreClick = { onTrackMore(song) },
                                    )
                                }
                            }
                            items((current.artists).distinctBy { "ar-" + it.id }, key = { "ar-" + it.id }) { artist ->
                                HomeListRow(
                                    coverUrl = artist.coverUrl,
                                    title = artist.name,
                                    subtitle = if (artist.albumSize > 0) {
                                        artist.albumSize.toString() + " 张专辑"
                                    } else {
                                        "歌手"
                                    },
                                    onClick = {
                                        onOpen(OnlineTarget.ArtistDetail(artist.id, artist.name))
                                    },
                                )
                            }
                            items((current.albums).distinctBy { "al-" + it.id }, key = { "al-" + it.id }) { album ->
                                HomeListRow(
                                    coverUrl = album.coverUrl,
                                    title = album.name,
                                    subtitle = album.artistName,
                                    onClick = {
                                        onOpen(OnlineTarget.AlbumDetail(album.id, album.name))
                                    },
                                )
                            }
                            items((current.playlists).distinctBy { "pl-" + it.id }, key = { "pl-" + it.id }) { playlist ->
                                HomeListRow(
                                    coverUrl = playlist.coverUrl,
                                    title = playlist.name,
                                    subtitle = playlist.trackCount.toString() +
                                        " 首 · " + playlist.creatorName,
                                    onClick = {
                                        onOpen(
                                            OnlineTarget.PlaylistDetail(playlist.id, playlist.name),
                                        )
                                    },
                                )
                            }
                            items((current.mvs).distinctBy { "mv-" + it.id }, key = { "mv-" + it.id }) { mv ->
                                HomeListRow(
                                    coverUrl = mv.coverUrl,
                                    title = mv.name,
                                    subtitle = mv.artistName,
                                    onClick = {
                                        onOpen(OnlineTarget.Mv(mv.id, mv.name, mv.artistName))
                                    },
                                )
                            }
                            if (current.songs.isEmpty() && current.artists.isEmpty() &&
                                current.albums.isEmpty() && current.playlists.isEmpty() &&
                                current.mvs.isEmpty()
                            ) {
                                item { OnlineStatusMessage(text = "没有找到相关内容") }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(84.dp)) }
                }
                LocateCurrentFab(
                    listState = resultListState,
                    targetListIndex = currentSongIndex.takeIf { it >= 0 },
                    onLocate = {
                        if (currentSongIndex >= 0) {
                            scope.locateToListIndex(resultListState, currentSongIndex) {}
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 70.dp),
                )
                }
            }
            keyword.isNotBlank() && suggestions != null -> {
                val suggest = suggestions!!
                val currentSuggestIndex = suggest.songs.indexOfFirst {
                    playbackState.mediaId == onlineMediaId(it.id)
                }
                Box(Modifier.fillMaxSize()) {
                LazyColumn(state = suggestListState, modifier = Modifier.fillMaxSize()) {
                    item(key = "suggest-title") { HomeSectionTitle("搜索建议") }
                    itemsIndexed(suggest.songs, key = { index, song -> ("sg-s-" + song.id).toString() + "-" + index }) { index, song ->
                        OnlineTrackRow(
                            index = index,
                            song = song,
                            playing = playbackState.mediaId == onlineMediaId(song.id),
                            liked = song.id in likedIds,
                            onClick = { onPlay(suggest.songs, index) },
                            onMoreClick = { onTrackMore(song) },
                        )
                    }
                    items((suggest.artists).distinctBy { "sg-ar-" + it.id }, key = { "sg-ar-" + it.id }) { artist ->
                        HomeListRow(
                            coverUrl = artist.coverUrl,
                            title = artist.name,
                            subtitle = "歌手",
                            onClick = {
                                onOpen(OnlineTarget.ArtistDetail(artist.id, artist.name))
                            },
                        )
                    }
                    items((suggest.albums).distinctBy { "sg-al-" + it.id }, key = { "sg-al-" + it.id }) { album ->
                        HomeListRow(
                            coverUrl = album.coverUrl,
                            title = album.name,
                            subtitle = "专辑 · " + album.artistName,
                            onClick = {
                                onOpen(OnlineTarget.AlbumDetail(album.id, album.name))
                            },
                        )
                    }
                    items((suggest.playlists).distinctBy { "sg-pl-" + it.id }, key = { "sg-pl-" + it.id }) { playlist ->
                        HomeListRow(
                            coverUrl = playlist.coverUrl,
                            title = playlist.name,
                            subtitle = "歌单 · " + playlist.trackCount + " 首",
                            onClick = {
                                onOpen(OnlineTarget.PlaylistDetail(playlist.id, playlist.name))
                            },
                        )
                    }
                    item { Spacer(Modifier.height(84.dp)) }
                }
                LocateCurrentFab(
                    listState = suggestListState,
                    targetListIndex = currentSuggestIndex.takeIf { it >= 0 }?.plus(1),
                    onLocate = {
                        if (currentSuggestIndex >= 0) {
                            scope.locateToListIndex(
                                suggestListState,
                                currentSuggestIndex + 1,
                            ) {}
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 70.dp),
                )
                }
            }
            else -> {
                LazyColumn(Modifier.fillMaxSize()) {
                    item(key = "shortcuts") {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            SearchShortcut("歌手", SearchShortcutGlyph.Artist) {
                                subPage = "歌手"
                            }
                            SearchShortcut("曲风", SearchShortcutGlyph.Genre) {
                                subPage = "曲风"
                            }
                            SearchShortcut("排行榜", SearchShortcutGlyph.Chart) {
                                subPage = "排行榜"
                            }
                        }
                    }
                    if (guessWords.isNotEmpty()) {
                        item(key = "guess-title") {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OnlineText(
                                    text = "猜你喜欢",
                                    size = 16,
                                    weight = FontWeight.Bold,
                                    color = LocalMusicColors.current.textEmphasis,
                                    modifier = Modifier.weight(1f),
                                )
                                SearchRefreshIcon { guessSeed += 1 }
                            }
                        }
                        item(key = "guess-words") {
                            Column(Modifier.padding(horizontal = 16.dp)) {
                                guessWords.chunked(2).forEach { pair ->
                                    Row(Modifier.fillMaxWidth()) {
                                        pair.forEach { word ->
                                            OnlineText(
                                                text = word,
                                                size = 15,
                                                color = LocalMusicColors.current.textEmphasis,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable(
                                                        interactionSource = remember {
                                                            MutableInteractionSource()
                                                        },
                                                        indication = null,
                                                        role = Role.Button,
                                                        onClick = smartisanClick { submit(word) },
                                                    )
                                                    .padding(top = 9.dp, bottom = 9.dp, end = 12.dp),
                                            )
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                    if (history.isNotEmpty()) {
                        item(key = "history") {
                            Column(Modifier.padding(top = 6.dp)) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    OnlineText(
                                        text = "搜索历史",
                                        size = 16,
                                        weight = FontWeight.Bold,
                                        color = LocalMusicColors.current.textEmphasis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    OnlineText(
                                        text = "清除",
                                        size = 13,
                                        color = LocalMusicColors.current.textTertiary,
                                        modifier = Modifier
                                            .clickable(
                                                interactionSource = remember {
                                                    MutableInteractionSource()
                                                },
                                                indication = null,
                                                onClick = {
                                                    scope.launch { historyStore.clear() }
                                                },
                                            )
                                            .padding(6.dp),
                                    )
                                }
                                LazyRow(
                                    contentPadding =
                                        androidx.compose.foundation.layout.PaddingValues(
                                            horizontal = 16.dp,
                                            vertical = 4.dp,
                                        ),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items((history).distinctBy { "history-" + it }, key = { "history-" + it }) { entry ->
                                        Box(
                                            Modifier
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(LocalMusicColors.current.surfaceRaised)
                                                .clickable(
                                                    interactionSource = remember {
                                                        MutableInteractionSource()
                                                    },
                                                    indication = null,
                                                    role = Role.Button,
                                                    onClick = smartisanClick { submit(entry) },
                                                )
                                                .padding(horizontal = 14.dp, vertical = 7.dp),
                                        ) {
                                            OnlineText(
                                                text = entry,
                                                size = 13,
                                                color = LocalMusicColors.current.textEmphasis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item(key = "chart-cards") {
                        val screenWidth = LocalConfiguration.current.screenWidthDp.dp
                        LazyRow(
                            contentPadding =
                                androidx.compose.foundation.layout.PaddingValues(
                                    start = 14.dp,
                                    end = 14.dp,
                                    top = 16.dp,
                                    bottom = 20.dp,
                                ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            item(key = "hot-search-card") {
                                SearchChartCard(
                                    title = "热搜榜",
                                    modifier = Modifier.width(screenWidth * 0.84f),
                                ) {
                                    when {
                                        hotWords.isNotEmpty() -> {
                                            hotWords.take(20).forEachIndexed { index, hot ->
                                                SearchRankRow(
                                                    rank = index + 1,
                                                    title = hot.word,
                                                    subtitle = hot.content,
                                                    badgeUrl = hot.iconUrl
                                                        .takeIf { hot.iconType != 0 },
                                                    onClick = { submit(hot.word) },
                                                )
                                            }
                                        }
                                        hotFailed -> OnlineStatusMessage(
                                            text = "加载失败，点击重试",
                                            actionLabel = "重试",
                                            onAction = { hotReload += 1 },
                                        )
                                        else -> OnlineStatusMessage(text = "正在加载…")
                                    }
                                }
                            }
                            item(key = "hot-song-card") {
                                SearchChartCard(
                                    title = "热歌榜",
                                    modifier = Modifier.width(screenWidth * 0.84f),
                                    onPlayAll = if (hotSongs.isNotEmpty()) {
                                        { onPlay(hotSongs, 0) }
                                    } else {
                                        null
                                    },
                                ) {
                                    when {
                                        hotSongs.isNotEmpty() -> {
                                            hotSongs.take(20).forEachIndexed { index, song ->
                                                SearchRankRow(
                                                    rank = index + 1,
                                                    title = song.name,
                                                    subtitle = song.artistNames.joinToString("/"),
                                                    badgeUrl = null,
                                                    playing = playbackState.mediaId ==
                                                        onlineMediaId(song.id),
                                                    onClick = { onPlay(hotSongs, index) },
                                                )
                                            }
                                        }
                                        hotSongsFailed -> OnlineStatusMessage(
                                            text = "加载失败，点击重试",
                                            actionLabel = "重试",
                                            onAction = { hotReload += 1 },
                                        )
                                        else -> OnlineStatusMessage(text = "正在加载…")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (channelMenuVisible) {
        // 渠道选择：遮罩锁定背景，卡片内独立点选；只列脚本真实声明的渠道。
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { channelMenuVisible = false },
                )
                .zIndex(2f),
        )
        Column(
            Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 52.dp, top = 54.dp)
                .width(176.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(LocalMusicColors.current.surfaceCard)
                .padding(vertical = 6.dp, horizontal = 6.dp)
                .zIndex(3f),
        ) {
            val options = listOf<String?>(null) + channels
            options.forEach { option ->
                val selected = channel == option
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (selected) {
                                LocalMusicColors.current.surfaceRaised
                            } else {
                                Color.Transparent
                            },
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = smartisanClick {
                                channelMenuVisible = false
                                if (channel != option) {
                                    channel = option
                                    scope.launch { historyStore.setSearchChannel(option) }
                                    result = null
                                    channelSongs = null
                                    suggestions = null
                                    failed = false
                                    if (keyword.isNotBlank()) submit(keyword)
                                }
                            },
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChannelIcon(channel = option, size = 30.dp)
                    Spacer(Modifier.width(10.dp))
                    OnlineText(
                        text = option?.uppercase() ?: "默认",
                        size = 15,
                        weight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) {
                            LocalMusicColors.current.playingRed
                        } else {
                            LocalMusicColors.current.textEmphasis
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
    channelActionSong?.let { song ->
        ChannelSongActionSheet(
            song = song,
            onDismiss = { channelActionSong = null },
            onToast = { showOnlineToast(context, it) },
        )
    }
    }
}

private enum class SearchShortcutGlyph { Artist, Genre, Chart }

@Composable
private fun SearchShortcut(label: String, glyph: SearchShortcutGlyph, onClick: () -> Unit) {
    val color = LocalMusicColors.current.textEmphasis
    Column(
        Modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(horizontal = 18.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(30.dp)) {
            val grid = iconGrid()
            fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float = 1.9f) =
                gridLine(grid, x1, y1, x2, y2, color, widthUnits = width)
            when (glyph) {
                SearchShortcutGlyph.Artist -> {
                    gridCircle(grid, 12f, 7.5f, 3.6f, color, widthUnits = 1.65f)
                    gridPath(
                        grid,
                        grid.path {
                            moveTo(5f, 20f)
                            cubicTo(6f, 15.5f, 9f, 13.8f, 12f, 13.8f)
                            cubicTo(15f, 13.8f, 18f, 15.5f, 19f, 20f)
                        },
                        color,
                        widthUnits = 1.65f,
                    )
                }
                SearchShortcutGlyph.Genre -> {
                    // 音符 + 圆点：曲风。
                    line(9f, 18f, 9f, 6f)
                    line(17f, 16f, 17f, 4.5f)
                    gridPath(
                        grid,
                        grid.path {
                            moveTo(9f, 6f)
                            cubicTo(12f, 4.5f, 14.5f, 4f, 17f, 4.5f)
                        },
                        color,
                        widthUnits = 1.65f,
                    )
                    gridCircle(grid, 6.8f, 18f, 2.4f, color, widthUnits = 1.65f)
                    gridCircle(grid, 14.8f, 16f, 2.4f, color, widthUnits = 1.65f)
                }
                SearchShortcutGlyph.Chart -> {
                    line(5f, 20f, 19f, 20f)
                    line(7.5f, 20f, 7.5f, 13f, width = 2.4f)
                    line(12f, 20f, 12f, 8f, width = 2.4f)
                    line(16.5f, 20f, 16.5f, 11f, width = 2.4f)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        OnlineText(text = label, size = 13, color = LocalMusicColors.current.textTertiary)
    }
}

@Composable
private fun SearchBackChevron(onClick: () -> Unit) {
    val color = LocalMusicColors.current.textEmphasis
    Box(
        Modifier
            .size(40.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(22.dp)) {
            val grid = iconGrid()
            gridPolyline(
                grid,
                listOf(15f to 4f, 8f to 12f, 15f to 20f),
                color,
                widthUnits = 1.65f,
            )
        }
    }
}

/** 搜索渠道图标：默认图一，kw/kg/tx/mg 各对应图二至图五，白边已裁成透明。 */
@Composable
private fun ChannelIcon(channel: String?, size: Dp) {
    val res = when (channel) {
        "kw" -> R.drawable.channel_kw
        "kg" -> R.drawable.channel_kg
        "tx" -> R.drawable.channel_tx
        "mg" -> R.drawable.channel_mg
        else -> R.drawable.channel_default
    }
    Image(
        painter = painterResource(res),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier.size(size),
    )
}

@Composable
private fun SearchRefreshIcon(onClick: () -> Unit) {
    val color = LocalMusicColors.current.textTertiary
    Box(
        Modifier
            .size(36.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(18.dp)) {
            val grid = iconGrid()
            gridPath(
                grid,
                grid.path {
                    moveTo(19f, 12f)
                    cubicTo(19f, 16f, 16f, 19f, 12f, 19f)
                    cubicTo(8f, 19f, 5f, 16f, 5f, 12f)
                    cubicTo(5f, 8f, 8f, 5f, 12f, 5f)
                    cubicTo(14.5f, 5f, 16.6f, 6.2f, 18f, 8f)
                },
                color,
                widthUnits = 1.8f,
            )
            gridPolyline(
                grid,
                listOf(18.6f to 3.8f, 18.2f to 8.4f, 13.8f to 8f),
                color,
                widthUnits = 1.8f,
            )
        }
    }
}

@Composable
private fun SearchChartCard(
    title: String,
    modifier: Modifier = Modifier,
    onPlayAll: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(LocalMusicColors.current.surfaceCard)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OnlineText(
                text = title,
                size = 17,
                weight = FontWeight.Bold,
                color = LocalMusicColors.current.textEmphasis,
            )
            if (onPlayAll != null) {
                Spacer(Modifier.width(10.dp))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(LocalMusicColors.current.surfaceRaised)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = smartisanClick(onPlayAll),
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val color = LocalMusicColors.current.textEmphasis
                    Canvas(Modifier.size(11.dp)) {
                        val grid = iconGrid()
                        gridPath(
                            grid,
                            grid.path {
                                moveTo(7f, 4f)
                                lineTo(19f, 12f)
                                lineTo(7f, 20f)
                                close()
                            },
                            color,
                            widthUnits = 1.6f,
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    OnlineText(
                        text = "播放",
                        size = 12,
                        color = LocalMusicColors.current.textEmphasis,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun SearchRankRow(
    rank: Int,
    title: String,
    subtitle: String,
    badgeUrl: String?,
    playing: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OnlineText(
            text = rank.toString(),
            size = 15,
            weight = if (rank <= 3) FontWeight.Bold else FontWeight.Normal,
            color = if (rank <= 3) {
                LocalMusicColors.current.playingRed
            } else {
                LocalMusicColors.current.textTertiary
            },
            modifier = Modifier.width(30.dp),
        )
        OnlineText(
            text = title,
            size = 15,
            weight = if (rank <= 3) FontWeight.Medium else FontWeight.Normal,
            color = if (playing) {
                LocalMusicColors.current.playingRed
            } else {
                LocalMusicColors.current.textEmphasis
            },
            modifier = Modifier.weight(1f, fill = false),
        )
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            OnlineText(
                text = subtitle,
                size = 12,
                color = LocalMusicColors.current.textTertiary,
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        if (!badgeUrl.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            NeteaseCover(
                url = badgeUrl,
                modifier = Modifier.height(16.dp).width(28.dp),
                cornerRadius = 3.dp,
            )
        }
    }
}


/** 关注/粉丝列表：真实接口分页（offset），失败/空诚实显示。 */
@Composable
private fun OnlineUserListPage(follows: Boolean) {
    var users by remember {
        mutableStateOf<List<com.smartisan.music.data.online.NeteaseUserSummary>?>(null)
    }
    var failed by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    suspend fun load(offset: Int): Result<List<com.smartisan.music.data.online.NeteaseUserSummary>> =
        if (follows) {
            NeteaseRepository.userFollows(offset)
        } else {
            NeteaseRepository.userFolloweds(offset)
        }

    LaunchedEffect(reloadKey, follows) {
        failed = false
        load(0)
            .onSuccess { users = it }
            .onFailure { failed = true }
    }

    val current = users
    LazyColumn(Modifier.fillMaxSize()) {
        when {
            failed && current == null -> item(key = "failed") {
                OnlineStatusMessage(
                    text = "列表加载失败，请稍后重试",
                    actionLabel = "重试",
                    onAction = { reloadKey += 1 },
                )
            }
            current == null -> item(key = "loading") {
                OnlineStatusMessage(text = "正在加载…")
            }
            current.isEmpty() -> item(key = "empty") {
                OnlineStatusMessage(text = if (follows) "还没有关注的人" else "还没有粉丝")
            }
            else -> {
                items((current).distinctBy { "user-" + it.userId }, key = { "user-" + it.userId }) { user ->
                    HomeListRow(
                        coverUrl = user.avatarUrl,
                        title = user.nickname.ifBlank { "网易云用户" },
                        subtitle = user.signature.ifBlank { null },
                        onClick = null,
                    )
                }
                if (current.size >= 100) {
                    item(key = "more") {
                        OnlineStatusMessage(
                            text = if (loadingMore) "正在加载…" else "加载更多",
                            actionLabel = if (loadingMore) null else "加载",
                            onAction = {
                                if (!loadingMore) {
                                    loadingMore = true
                                    scope.launch {
                                        load(current.size)
                                            .onSuccess { page ->
                                                users = (users.orEmpty() + page)
                                                    .distinctBy { it.userId }
                                            }
                                            .onFailure { failed = true }
                                        loadingMore = false
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(84.dp)) }
    }
}
