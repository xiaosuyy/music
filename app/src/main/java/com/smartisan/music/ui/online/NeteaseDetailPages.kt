package com.smartisan.music.ui.online

import com.smartisan.music.ui.theme.LocalMusicColors

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smartisan.music.R
import com.smartisan.music.data.online.NeteaseAlbum
import com.smartisan.music.data.online.NeteaseAlbumDetail
import com.smartisan.music.data.online.NeteaseArtist
import com.smartisan.music.data.online.NeteaseCommentResource
import com.smartisan.music.data.online.NeteaseMv
import com.smartisan.music.data.online.NeteasePlaylistDetail
import com.smartisan.music.data.online.NeteaseProgram
import com.smartisan.music.data.online.NeteaseRepository
import com.smartisan.music.data.online.NeteaseSong
import com.smartisan.music.ui.components.DetailCapsuleAction
import com.smartisan.music.ui.components.DetailIcon
import com.smartisan.music.ui.components.DetailIconButton
import com.smartisan.music.ui.components.DetailIconGlyph
import com.smartisan.music.ui.components.DetailMoreMenu
import com.smartisan.music.ui.components.LightStatusBarIcons
import com.smartisan.music.ui.components.SheetPlayAllRow
import com.smartisan.music.ui.components.formatTotalDuration
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.songs.SongPlaybackState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun OnlineSongListPage(
    title: String,
    likedIds: Set<Long>,
    playbackState: SongPlaybackState,
    onPlay: (List<NeteaseSong>, Int) -> Unit,
    onTrackMore: (NeteaseSong) -> Unit,
    loggedIn: Boolean = false,
    onLogin: () -> Unit = {},
    header: (@Composable () -> Unit)? = null,
    loader: suspend () -> Result<List<NeteaseSong>>,
) {
    var songs by remember { mutableStateOf<List<NeteaseSong>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    val tools = rememberSongListToolState()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(title, reloadKey) {
        error = null
        songs = null
        loader()
            .onSuccess { songs = it }
            .onFailure {
                error = it.message ?: "加载失败"
                songs = emptyList()
            }
    }

    when {
        error != null ->
            OnlineStatusMessage(
                text = error!!,
                actionLabel = "重试",
                onAction = { reloadKey += 1 },
            )
        songs == null -> OnlineSongListSkeleton()
        songs!!.isEmpty() && header == null ->
            OnlineStatusMessage(text = "这里还没有内容")
        else -> {
            val all = songs!!
            val list = applySongSort(all, tools.sortMode, likedIds, tools.keyword)
            val currentIndex = list.indexOfFirst {
                playbackState.mediaId == onlineMediaId(it.id)
            }
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                        if (header != null) {
                            item(key = "header") { header() }
                        }
                        item(key = "play-all") {
                            SheetPlayAllRow(
                                title = "播放全部",
                                meta = all.size.toString() + "首" +
                                    formatTotalDuration(all.sumOf { it.durationMs }).let {
                                        if (it.isBlank()) "" else " · " + it
                                    },
                                enabled = list.isNotEmpty(),
                                onPlayAll = { onPlay(list, 0) },
                            ) {
                                SongListToolIcons(tools)
                            }
                        }
                        itemsIndexed(
                            list,
                            key = { index, song -> "song-" + song.id + "-" + index },
                        ) { index, song ->
                            OnlineDetailTrackRow(
                                song = song,
                                playing = playbackState.mediaId == onlineMediaId(song.id),
                                liked = song.id in likedIds,
                                flash = tools.flashSongId == song.id,
                                selectChecked =
                                    if (tools.multiMode) song.id in tools.selectedIds else null,
                                onClick = {
                                    if (tools.multiMode) {
                                        tools.toggleSelected(song.id)
                                    } else {
                                        onPlay(list, index)
                                    }
                                },
                                onMoreClick = { onTrackMore(song) },
                            )
                        }
                        item(key = "bottom") { Spacer(Modifier.height(96.dp)) }
                    }
                }
                LocateCurrentFab(
                    listState = listState,
                    targetListIndex = currentIndex.takeIf { it >= 0 }
                        ?.plus(if (header != null) 2 else 1),
                    onLocate = {
                        tools.sortMode = SongSortMode.Default
                        tools.keyword = ""
                        scope.launch {
                            delay(80L)
                            val target = all.indexOfFirst {
                                playbackState.mediaId == onlineMediaId(it.id)
                            }
                            if (target >= 0) {
                                scope.locateToListIndex(
                                    listState,
                                    target + if (header != null) 2 else 1,
                                ) {
                                    tools.flashSongId = all[target].id
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = if (tools.multiMode) 118.dp else 70.dp),
                )
                SongListToolOverlays(
                    state = tools,
                    shownSongs = list,
                    sourceName = title,
                    loggedIn = loggedIn,
                    onLogin = onLogin,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

/** 沉浸头部背景：封面放大模糊 + 深色渐变压暗，保证白字可读。 */
@Composable
private fun ImmersiveCoverBackground(coverUrl: String?, modifier: Modifier = Modifier) {
    Box(modifier.background(Color(0xFF2A2D33))) {
        if (!coverUrl.isNullOrBlank()) {
            NeteaseCover(
                url = coverUrl,
                modifier = Modifier.fillMaxSize().blur(28.dp),
                cornerRadius = 0.dp,
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.30f), Color.Black.copy(alpha = 0.62f)),
                    ),
                ),
        )
    }
}

/**
 * 封面主题色：采样封面像素，按饱和度加权取主色（官方歌单背景取封面色，
 * 不是模糊封面）。取不到返回 null，调用方退回语义底色。
 */
@Composable
internal fun rememberCoverThemeColor(coverUrl: String?): Color? {
    val color by produceState<Color?>(initialValue = null, key1 = coverUrl) {
        val bitmap = NeteaseCoverCache.loadBitmap(coverUrl) ?: return@produceState
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            runCatching {
                val small = android.graphics.Bitmap.createScaledBitmap(bitmap, 36, 36, true)
                var rSum = 0.0; var gSum = 0.0; var bSum = 0.0; var wSum = 0.0
                val hsv = FloatArray(3)
                for (y in 0 until small.height) {
                    for (x in 0 until small.width) {
                        val pixel = small.getPixel(x, y)
                        android.graphics.Color.colorToHSV(pixel, hsv)
                        // 饱和度高、明度适中的像素权重高，灰白黑像素基本不参与。
                        val weight = hsv[1].toDouble() * hsv[1] *
                            (1.0 - kotlin.math.abs(hsv[2] - 0.55f) * 1.2).coerceAtLeast(0.05)
                        rSum += android.graphics.Color.red(pixel) * weight
                        gSum += android.graphics.Color.green(pixel) * weight
                        bSum += android.graphics.Color.blue(pixel) * weight
                        wSum += weight
                    }
                }
                if (wSum <= 0.01) {
                    null
                } else {
                    Color(
                        (rSum / wSum / 255.0).toFloat().coerceIn(0f, 1f),
                        (gSum / wSum / 255.0).toFloat().coerceIn(0f, 1f),
                        (bSum / wSum / 255.0).toFloat().coerceIn(0f, 1f),
                    )
                }
            }.getOrNull()
        }
    }
    return color
}

internal fun Color.mixWith(other: Color, fraction: Float): Color = Color(
    red + (other.red - red) * fraction,
    green + (other.green - green) * fraction,
    blue + (other.blue - blue) * fraction,
)

/** 歌手详情沉浸头部：人物封面清晰大图，缺失用热门/专辑封面兜底。 */
@Composable
private fun ArtistImmersiveBackground(
    coverUrl: String?,
    fallbackUrl: String?,
    modifier: Modifier = Modifier,
) {
    val image by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = coverUrl,
        key2 = fallbackUrl,
    ) {
        value = NeteaseCoverCache.loadImage(coverUrl)
            ?: NeteaseCoverCache.loadImage(fallbackUrl)
    }
    Box(modifier.background(Color(0xFF2A2D33))) {
        image?.let { bitmap ->
            Image(
                bitmap = bitmap,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.38f),
                        0.28f to Color.Transparent,
                        0.62f to Color.Black.copy(alpha = 0.18f),
                        1f to Color.Black.copy(alpha = 0.66f),
                    ),
                ),
        )
    }
}

@Composable
internal fun ImmersiveTopBar(
    onBack: () -> Unit,
    onSearch: () -> Unit,
    moreItems: List<Pair<String, () -> Unit>>,
    lightSurface: Boolean = false,
) {
    val foreground = if (lightSurface) Color(0xFF161618) else Color.White
    Row(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DetailIconButton(DetailIcon.Back, "返回", foreground, onBack)
        Spacer(Modifier.weight(1f))
        DetailIconButton(DetailIcon.Search, "搜索", foreground, onSearch)
        DetailMoreMenu(items = moreItems, color = foreground)
    }
}

@Composable
private fun DetailSheetTop(
    tinted: Boolean = false,
    content: @Composable () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .offset(y = (-12).dp)
            .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .background(
                if (tinted) Color.White.copy(alpha = 0.06f)
                else LocalMusicColors.current.pageBackground,
            )
            .padding(top = 12.dp),
    ) {
        content()
    }
}

/** 歌曲行：小封面 + 歌名 + 徽标/歌手-专辑 + 竖三点，当前行红字。 */
@Composable
internal fun OnlineDetailTrackRow(
    song: NeteaseSong,
    playing: Boolean,
    liked: Boolean,
    onClick: () -> Unit,
    onMoreClick: (() -> Unit)?,
    rank: Int? = null,
    showHeart: Boolean = false,
    onHeartClick: (() -> Unit)? = null,
    subtitleOverride: String? = null,
    flash: Boolean = false,
    selectChecked: Boolean? = null,
) {
    val red = LocalMusicColors.current.playingRed
    Row(
        Modifier
            .fillMaxWidth()
            .background(
                when {
                    flash -> red.copy(alpha = 0.16f)
                    playing -> red.copy(alpha = 0.07f)
                    else -> Color.Transparent
                },
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = smartisanClick(onClick),
            )
            .padding(start = 16.dp, end = 0.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selectChecked != null) {
            SongSelectCheck(selectChecked)
            Spacer(Modifier.width(10.dp))
        }
        if (rank != null) {
            OnlineText(
                text = rank.toString(),
                size = 12,
                color = LocalMusicColors.current.textTertiary,
                modifier = Modifier.width(22.dp),
            )
        }
        Box(Modifier.size(44.dp)) {
            NeteaseCover(url = song.coverUrl, modifier = Modifier.fillMaxSize(), cornerRadius = 5.dp)
            if (playing) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center,
                ) {
                    DetailIconGlyph(DetailIcon.Play, Color.White, Modifier.size(16.dp))
                }
            }
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            OnlineText(
                text =
                    if (song.alias.isNotBlank() && !song.name.contains(song.alias))
                        song.name + " (" + song.alias + ")"
                    else song.name,
                size = 15,
                lineHeight = 19,
                weight = if (playing) FontWeight.Medium else FontWeight.Normal,
                color = if (playing) red else LocalMusicColors.current.textEmphasis,
            )
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 推荐徽标只认 reason，VIP 只认 fee==1，音质只认 privilege。
                song.recommendBadge?.let { badge ->
                    SongBadge(badge, red)
                    Spacer(Modifier.width(4.dp))
                }
                if (song.fee == 1) {
                    SongBadge("VIP", red)
                    Spacer(Modifier.width(4.dp))
                }
                song.qualityBadge?.let { badge ->
                    SongBadge(badge, Color(0xFFC08A2D))
                    Spacer(Modifier.width(4.dp))
                }
                OnlineText(
                    text = subtitleOverride
                        ?: listOf(song.artistText, song.albumName)
                            .filter(String::isNotBlank)
                            .joinToString(" - ")
                            .ifBlank { "未知歌手" },
                    size = 12,
                    lineHeight = 15,
                    color = LocalMusicColors.current.textTertiary,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        }
        if (showHeart && onHeartClick != null) {
            DetailIconButton(
                icon = DetailIcon.Heart,
                description = if (liked) "取消喜欢" else "我喜欢",
                color = if (liked) red else LocalMusicColors.current.textTertiary,
                onClick = onHeartClick,
                filled = liked,
            )
        }
        if (selectChecked == null && onMoreClick != null) {
            DetailIconButton(
                icon = DetailIcon.MoreVert,
                description = "更多",
                color = LocalMusicColors.current.textTertiary,
                onClick = onMoreClick,
            )
        }
    }
}

/** 歌曲行小徽标（推荐/VIP 红、音质金），描边+浅底。 */
@Composable
internal fun SongBadge(text: String, color: Color) {
    Box(
        Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(color.copy(alpha = 0.06f))
            .border(0.5.dp, color.copy(alpha = 0.55f), RoundedCornerShape(3.dp))
            .padding(horizontal = 3.dp, vertical = 0.dp),
    ) {
        OnlineText(text = text, size = 9, lineHeight = 12, weight = FontWeight.Bold, color = color)
    }
}

private fun shareText(context: android.content.Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "分享"))
    }.onFailure { showOnlineToast(context, "没有可用的分享应用") }
}

@Composable
internal fun OnlinePlaylistDetailPage(
    playlistId: Long,
    fallbackTitle: String,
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
) {
    // 背景为封面主题色：深色压暗用浅状态栏图标，浅色提亮用深图标。
    if (LocalMusicColors.current.isDark) LightStatusBarIcons()
    var detail by remember(playlistId) { mutableStateOf<NeteasePlaylistDetail?>(null) }
    var error by remember(playlistId) { mutableStateOf<String?>(null) }
    var reloadKey by remember(playlistId) { mutableStateOf(0) }
    var renaming by remember(playlistId) { mutableStateOf(false) }
    var subscribedOverride by remember(playlistId) { mutableStateOf<Boolean?>(null) }
    var subscribedCountDelta by remember(playlistId) { mutableStateOf(0L) }
    var subscribeBusy by remember(playlistId) { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tools = rememberSongListToolState()
    val listState = rememberLazyListState()

    LaunchedEffect(playlistId, reloadKey) {
        detail = null
        error = null
        NeteaseRepository
            .playlistDetail(playlistId)
            .onSuccess { detail = it }
            .onFailure { error = it.message ?: "歌单加载失败" }
    }

    val current = detail
    when {
        error != null ->
            OnlineStatusMessage(
                text = error!!,
                modifier = Modifier.statusBarsPadding(),
                actionLabel = "重试",
                onAction = { reloadKey += 1 },
            )
        current == null -> OnlineDetailSkeleton(onBack = onBack, onSearch = onSearch)
        else -> {
            val playlist = current.playlist
            val songs = current.songs
            val subscribed = subscribedOverride ?: playlist.subscribed
            val subscribedCount = playlist.subscribedCount?.plus(subscribedCountDelta)
            val totalMs = songs.sumOf { it.durationMs }
            val shownSongs = applySongSort(songs, tools.sortMode, likedIds, tools.keyword)
            val currentIndex = shownSongs.indexOfFirst {
                playbackState.mediaId == onlineMediaId(it.id)
            }
            fun toggleSubscribe() {
                if (!loggedIn) {
                    showOnlineToast(context, "请先登录网易云账号")
                    onLogin()
                    return
                }
                if (subscribeBusy) return
                val target = !subscribed
                subscribedOverride = target
                subscribedCountDelta += if (target) 1L else -1L
                subscribeBusy = true
                scope.launch {
                    NeteaseRepository
                        .setPlaylistSubscribed(playlistId, target)
                        .onSuccess {
                            showOnlineToast(context, if (target) "已收藏歌单" else "已取消收藏")
                        }
                        .onFailure {
                            subscribedOverride = !target
                            subscribedCountDelta += if (target) -1L else 1L
                            showOnlineToast(context, it.message ?: "收藏操作失败")
                        }
                    subscribeBusy = false
                }
            }
            val dark = LocalMusicColors.current.isDark
            // 重命名/删除只对自建歌单显示，别人/官方歌单不给假入口。
            val session by NeteaseRepository.session.collectAsState()
            val isOwnPlaylist =
                session.profile?.userId?.let { it > 0L && playlist.creatorId == it } == true
            val headerMoreItems = buildList {
                if (isOwnPlaylist) add("重命名" to { renaming = true })
                add(
                    "分享" to {
                        shareCard(
                            context,
                            playlist.name,
                            playlist.creatorName.ifBlank { "歌单" },
                            playlist.coverUrl,
                            "https://music.163.com/playlist?id=" + playlistId,
                        )
                    },
                )
                add(
                    "复制链接" to {
                        copyShareLink(context, "https://music.163.com/playlist?id=" + playlistId)
                    },
                )
                if (isOwnPlaylist) {
                    add(
                        "删除歌单" to {
                            onRequestDeletePlaylist(
                                playlistId,
                                playlist.name.ifBlank { fallbackTitle },
                            )
                        },
                    )
                }
            }
            val headerCollapsed by remember {
                derivedStateOf {
                    listState.firstVisibleItemIndex >= 1 ||
                        listState.firstVisibleItemScrollOffset > 420
                }
            }
            // 整页背景 = 封面主题色：浅色提亮成淡色调、深色压暗，
            // 向下渐变到页面底色，文字对比保持可读。
            val themeColor = rememberCoverThemeColor(playlist.coverUrl)
            val pageBg = LocalMusicColors.current.pageBackground
            val bgTopTarget = when {
                themeColor == null -> pageBg
                dark -> themeColor.mixWith(Color.Black, 0.52f)
                else -> themeColor.mixWith(Color.White, 0.62f)
            }
            val bgTop by androidx.compose.animation.animateColorAsState(
                bgTopTarget,
                androidx.compose.animation.core.tween(400),
                label = "playlist theme bg",
            )
            // 歌单内播放条背景与歌单背景同色，离开恢复默认。
            androidx.compose.runtime.SideEffect {
                com.smartisan.music.ui.shell.playback.PlaybackBarBackgroundState
                    .color = bgTop
            }
            DisposableEffect(Unit) {
                onDispose {
                    com.smartisan.music.ui.shell.playback
                        .PlaybackBarBackgroundState.color = null
                }
            }
            // 头部主题色整幅，歌曲列表是下方白色/深色圆角卡，两区明显分割
            // （官方图五）；卡片圆角外露主题色。
            Box(
                Modifier
                    .fillMaxSize()
                    .blurReveal(playlistId to reloadKey)
                    .background(bgTop),
            ) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                item(key = "header") {
                    // 7584 骨架：大封面居中、歌单名/副标题/简介居中、三药丸等宽。
                    Column(
                        Modifier.fillMaxWidth().padding(bottom = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        ImmersiveTopBar(
                            onBack = onBack,
                            onSearch = onSearch,
                            moreItems = headerMoreItems,
                            lightSurface = !dark,
                        )
                        val coverSize =
                            (androidx.compose.ui.platform.LocalConfiguration.current
                                .screenWidthDp * 0.42f).dp
                        Spacer(Modifier.height(18.dp))
                        NeteaseCover(
                            url = playlist.coverUrl,
                            modifier = Modifier.size(coverSize),
                            cornerRadius = 10.dp,
                        )
                        Spacer(Modifier.height(22.dp))
                        OnlineText(
                            text = playlist.name.ifBlank { fallbackTitle },
                            size = 20,
                            lineHeight = 26,
                            weight = FontWeight.Bold,
                            color = if (dark) Color.White else Color(0xFF161618),
                            maxLines = 2,
                            align = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 32.dp),
                        )
                        val subtitle = buildList {
                            if (playlist.creatorName.isNotBlank()) {
                                add(playlist.creatorName)
                            }
                            if (playlist.playCount > 0L) {
                                add(formatPlayCount(playlist.playCount) + "次播放")
                            }
                            if (playlist.tags.isNotEmpty()) {
                                add(playlist.tags.joinToString(" · "))
                            }
                        }.joinToString(" · ")
                        if (subtitle.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 32.dp),
                            ) {
                                if (!playlist.creatorAvatarUrl.isNullOrBlank() &&
                                    playlist.creatorName.isNotBlank()
                                ) {
                                    NeteaseCover(
                                        url = playlist.creatorAvatarUrl,
                                        modifier = Modifier.size(18.dp).clip(CircleShape),
                                        cornerRadius = 9.dp,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                }
                                OnlineText(
                                    text = subtitle,
                                    size = 13,
                                    color = if (dark) Color.White.copy(alpha = 0.88f) else Color(0xFF3A3A3E),
                                    align = androidx.compose.ui.text.style.TextAlign.Center,
                                )
                            }
                        }
                        if (playlist.description.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            OnlineText(
                                text = playlist.description,
                                size = 12,
                                lineHeight = 17,
                                color = if (dark) Color.White.copy(alpha = 0.62f) else Color(0xFF8A8A90),
                                maxLines = 2,
                                align = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 36.dp),
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            DetailCapsuleAction(
                                label = "",
                                icon = DetailIcon.Share,
                                countText = playlist.shareCount?.let(::formatPlayCount)
                                    ?: "分享",
                                onClick = {
                                    shareCard(
                                        context,
                                        playlist.name,
                                        playlist.creatorName.ifBlank { "歌单" },
                                        playlist.coverUrl,
                                        "https://music.163.com/playlist?id=" + playlistId,
                                    )
                                },
                                modifier = Modifier.weight(1f),
                                lightSurface = !dark,
                            )
                            DetailCapsuleAction(
                                label = "",
                                icon = DetailIcon.Comment,
                                countText = playlist.commentCount?.let(::formatPlayCount)
                                    ?: "评论",
                                onClick = {
                                    onOpen(
                                        OnlineTarget.Comments(
                                            songId = playlistId,
                                            title = playlist.name.ifBlank { fallbackTitle },
                                            artist = playlist.creatorName,
                                            coverUrl = playlist.coverUrl,
                                            resource = NeteaseCommentResource.Playlist,
                                        ),
                                    )
                                },
                                modifier = Modifier.weight(1f),
                                lightSurface = !dark,
                            )
                            DetailCapsuleAction(
                                label = "",
                                icon = DetailIcon.Collect,
                                countText = subscribedCount?.let(::formatPlayCount)
                                    ?: if (subscribed) "已收藏" else "收藏",
                                active = subscribed,
                                onClick = ::toggleSubscribe,
                                modifier = Modifier.weight(1f),
                                lightSurface = !dark,
                            )
                        }
                    }
                }
                item(key = "sheet") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                            .background(bgTop)
                            .padding(top = 8.dp),
                    ) {
                        SheetPlayAllRow(
                            title = "播放全部",
                            meta = songs.size.toString() + "首" +
                                formatTotalDuration(totalMs).let {
                                    if (it.isBlank()) "" else " · " + it
                                } +
                                if (tools.sortMode != SongSortMode.Default) {
                                    " · 当前显示 " + shownSongs.size + " 首"
                                } else {
                                    ""
                                },
                            enabled = shownSongs.isNotEmpty(),
                            onPlayAll = { onPlay(shownSongs, 0) },
                        ) {
                            // 心动模式：先以本歌单起播，再接现有 intelligence 逻辑。
                            // 无下载/云端多选功能，故不放假图标。
                            val browser =
                                com.smartisan.music.playback.LocalPlaybackBrowser.current
                            DetailIconButton(
                                DetailIcon.Heart,
                                "心动模式",
                                LocalMusicColors.current.textPrimary,
                                onClick = {
                                    if (songs.isNotEmpty()) {
                                        com.smartisan.music.ui.playback
                                            .launchIntelligenceMode(
                                                scope,
                                                context,
                                                browser,
                                                seedSongId = songs.first().id,
                                                playlistId = playlistId,
                                            )
                                    }
                                },
                                enabled = songs.isNotEmpty(),
                            )
                            DetailIconButton(
                                DetailIcon.Download,
                                if (tools.multiMode) {
                                    "下载所选歌曲到本地库"
                                } else {
                                    "下载全部到本地库"
                                },
                                LocalMusicColors.current.textPrimary,
                                onClick = {
                                    // 多选时只下载选中的，不能把整张歌单入队。
                                    val targets = if (tools.multiMode) {
                                        shownSongs.filter { it.id in tools.selectedIds }
                                    } else {
                                        // 没多选就下载整张歌单，筛选只影响显示不缩小下载范围。
                                        songs
                                    }
                                    if (targets.isNotEmpty()) {
                                        val added = com.smartisan.music.data.online
                                            .DownloadManager.enqueue(context, targets)
                                        showOnlineToast(
                                            context,
                                            if (added > 0) {
                                                "已加入下载队列 " + added +
                                                    " 首，可在「我的-下载」查看进度"
                                            } else if (tools.multiMode) {
                                                "所选歌曲已下载或已在下载队列中，未重复下载"
                                            } else {
                                                "这些歌曲已下载或已在下载队列中，未重复下载"
                                            },
                                        )
                                        if (tools.multiMode) tools.exitMulti()
                                    }
                                },
                                enabled = if (tools.multiMode) {
                                    tools.selectedIds.isNotEmpty()
                                } else {
                                    songs.isNotEmpty()
                                },
                            )
                            SongListToolIcons(tools)
                        }
                    }
                }
                if (shownSongs.isEmpty()) {
                    item(key = "empty") {
                        Box(Modifier.fillMaxWidth().background(bgTop)) {
                        OnlineStatusMessage(
                            text = if (songs.isEmpty()) {
                                "这个歌单还没有歌曲"
                            } else {
                                "当前筛选下没有歌曲"
                            },
                        )
                        }
                    }
                } else {
                    itemsIndexed(
                        shownSongs,
                        key = { index, song -> "song-" + song.id + "-" + index },
                    ) { index, song ->
                        Box(Modifier.fillMaxWidth().background(bgTop)) {
                        OnlineDetailTrackRow(
                            song = song,
                            playing = playbackState.mediaId == onlineMediaId(song.id),
                            liked = song.id in likedIds,
                            flash = tools.flashSongId == song.id,
                            selectChecked =
                                if (tools.multiMode) song.id in tools.selectedIds
                                else null,
                            onClick = {
                                if (tools.multiMode) {
                                    tools.toggleSelected(song.id)
                                } else {
                                    onPlay(shownSongs, index)
                                }
                            },
                            onMoreClick = { onTrackMore(song) },
                        )
                        }
                    }
                }
                item(key = "bottom") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(96.dp)
                            .background(bgTop),
                    )
                }
            }
            AnimatedVisibility(
                visible = headerCollapsed,
                enter = fadeIn(androidx.compose.animation.core.tween(200)),
                exit = fadeOut(androidx.compose.animation.core.tween(160)),
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
            ) {
                val collapsedFg = if (dark) Color.White else Color(0xFF161618)
                Box(Modifier.fillMaxWidth().background(bgTop)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DetailIconButton(DetailIcon.Back, "返回", collapsedFg, onBack)
                        OnlineText(
                            text = playlist.name.ifBlank { fallbackTitle },
                            size = 15,
                            weight = FontWeight.Bold,
                            color = collapsedFg,
                            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                        )
                        DetailIconButton(DetailIcon.Search, "搜索", collapsedFg, onSearch)
                        DetailMoreMenu(items = headerMoreItems, color = collapsedFg)
                    }
                }
            }
            LocateCurrentFab(
                listState = listState,
                targetListIndex = currentIndex.takeIf { it >= 0 }?.plus(2),
                onLocate = {
                    tools.sortMode = SongSortMode.Default
                    tools.keyword = ""
                    scope.launch {
                        delay(80L)
                        val target = songs.indexOfFirst {
                            playbackState.mediaId == onlineMediaId(it.id)
                        }
                        if (target >= 0) {
                            scope.locateToListIndex(listState, target + 2) {
                                tools.flashSongId = songs[target].id
                            }
                        }
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = if (tools.multiMode) 118.dp else 70.dp),
            )
            SongListToolOverlays(
                state = tools,
                shownSongs = shownSongs,
                sourceName = playlist.name.ifBlank { fallbackTitle },
                loggedIn = loggedIn,
                onLogin = onLogin,
                modifier = Modifier.align(Alignment.BottomCenter),
                multiSelectBackground = bgTop,
                currentPlaylistId = playlistId,
                // 创建的歌单可删歌；已收藏的歌单底栏同样给删除（走同一接口，
                // 服务端不允许时如实提示失败，不假装成功）。
                onDeleteSelected = if (isOwnPlaylist || subscribed) {
                    { chosen ->
                        scope.launch {
                            NeteaseRepository
                                .updatePlaylistTracks(
                                    playlistId,
                                    chosen.map { it.id },
                                    add = false,
                                )
                                .onSuccess {
                                    showOnlineToast(
                                        context,
                                        "已从歌单删除 " + chosen.size + " 首",
                                    )
                                    reloadKey += 1
                                }
                                .onFailure {
                                    showOnlineToast(context, it.message ?: "删除失败")
                                }
                        }
                    }
                } else {
                    null
                },
            )
            }
        }
    }

    if (renaming) {
        val playlist = detail?.playlist
        if (playlist != null) {
            NeteaseRenamePlaylistDialog(
                initialName = playlist.name.ifBlank { fallbackTitle },
                onDismiss = { renaming = false },
                onConfirm = { newName ->
                    renaming = false
                    scope.launch {
                        NeteaseRepository
                            .renamePlaylist(playlistId, newName)
                            .onSuccess {
                                showOnlineToast(context, "已重命名为「" + newName + "」")
                                reloadKey += 1
                            }
                            .onFailure { showOnlineToast(context, it.message ?: "重命名失败") }
                    }
                },
            )
        }
    }
}

@Composable
internal fun OnlineAlbumDetailPage(
    albumId: Long,
    fallbackTitle: String,
    likedIds: Set<Long>,
    playbackState: SongPlaybackState,
    loggedIn: Boolean,
    onLogin: () -> Unit,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onPlay: (List<NeteaseSong>, Int) -> Unit,
    onTrackMore: (NeteaseSong) -> Unit,
    onOpen: (OnlineTarget) -> Unit,
) {
    var detail by remember(albumId) { mutableStateOf<NeteaseAlbumDetail?>(null) }
    var error by remember(albumId) { mutableStateOf<String?>(null) }
    var reloadKey by remember(albumId) { mutableStateOf(0) }
    var subscribedOverride by remember(albumId) { mutableStateOf<Boolean?>(null) }
    var subscribeBusy by remember(albumId) { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tools = rememberSongListToolState()
    val listState = rememberLazyListState()

    LaunchedEffect(albumId, reloadKey) {
        detail = null
        error = null
        NeteaseRepository
            .albumDetail(albumId)
            .onSuccess { detail = it }
            .onFailure { error = it.message ?: "专辑加载失败" }
    }

    val current = detail
    when {
        error != null ->
            OnlineStatusMessage(
                text = error!!,
                modifier = Modifier.statusBarsPadding(),
                actionLabel = "重试",
                onAction = { reloadKey += 1 },
            )
        current == null -> OnlineDetailSkeleton(onBack = onBack, onSearch = onSearch)
        else -> {
            LightStatusBarIcons()
            val album = current.album
            val songs = current.songs
            val subscribed = subscribedOverride ?: album.subscribed ?: false
            val totalMs = songs.sumOf { it.durationMs }
            val shownSongs = applySongSort(songs, tools.sortMode, likedIds, tools.keyword)
            val currentIndex = shownSongs.indexOfFirst {
                playbackState.mediaId == onlineMediaId(it.id)
            }
            fun toggleSubscribe() {
                if (!loggedIn) {
                    showOnlineToast(context, "请先登录网易云账号")
                    onLogin()
                    return
                }
                if (subscribeBusy) return
                val target = !subscribed
                subscribedOverride = target
                subscribeBusy = true
                scope.launch {
                    NeteaseRepository
                        .setAlbumSubscribed(albumId, target)
                        .onSuccess {
                            showOnlineToast(context, if (target) "已收藏专辑" else "已取消收藏")
                        }
                        .onFailure {
                            subscribedOverride = !target
                            showOnlineToast(context, it.message ?: "收藏操作失败")
                        }
                    subscribeBusy = false
                }
            }
            val dark = LocalMusicColors.current.isDark
            // 整页底色与列表卡同色铺满：歌曲少时卡片下方不露黑底
            // （浅色白、深色深卡），沉浸封面只在头部区域。
            Box(
                Modifier
                    .fillMaxSize()
                    .blurReveal(albumId to reloadKey)
                    .background(LocalMusicColors.current.surfaceCard),
            ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .background(LocalMusicColors.current.surfaceCard),
            ) {
                item(key = "header") {
                    Box(Modifier.fillMaxWidth()) {
                        ImmersiveCoverBackground(album.coverUrl, Modifier.matchParentSize())
                        Column(Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
                            ImmersiveTopBar(
                                onBack = onBack,
                                onSearch = onSearch,
                                moreItems = listOf(
                                    "分享" to {
                                        shareCard(
                                            context,
                                            album.name,
                                            album.artistName.ifBlank { "专辑" },
                                            album.coverUrl,
                                            "https://music.163.com/album?id=" + albumId,
                                        )
                                    },
                                ),
                            )
                            Row(
                                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                NeteaseCover(
                                    url = album.coverUrl,
                                    modifier = Modifier.size(88.dp),
                                    cornerRadius = 8.dp,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    OnlineText(
                                        text = album.name.ifBlank { fallbackTitle },
                                        size = 16,
                                        lineHeight = 20,
                                        weight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 2,
                                    )
                                    Spacer(Modifier.height(7.dp))
                                    OnlineText(
                                        text = album.artistName.ifBlank { "未知歌手" },
                                        size = 12,
                                        color = Color.White.copy(alpha = 0.92f),
                                        modifier = Modifier.clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = smartisanClick {
                                                if (album.artistId > 0L) {
                                                    onOpen(
                                                        OnlineTarget.ArtistDetail(
                                                            album.artistId,
                                                            album.artistName,
                                                        ),
                                                    )
                                                }
                                            },
                                        ),
                                    )
                                    val year = album.publishTime.takeIf { it > 0L }?.let {
                                        java.util.Calendar.getInstance()
                                            .apply { timeInMillis = it }
                                            .get(java.util.Calendar.YEAR)
                                            .toString()
                                    }
                                    val meta = listOfNotNull(
                                        year,
                                        (if (album.trackCount > 0) album.trackCount else songs.size)
                                            .toString() + " 首",
                                    ).joinToString(" · ")
                                    Spacer(Modifier.height(5.dp))
                                    OnlineText(
                                        text = meta,
                                        size = 12,
                                        color = Color.White.copy(alpha = 0.75f),
                                    )
                                    if (current.description.isNotBlank()) {
                                        Spacer(Modifier.height(5.dp))
                                        OnlineText(
                                            text = current.description,
                                            size = 12,
                                            lineHeight = 16,
                                            color = Color.White.copy(alpha = 0.65f),
                                            maxLines = 2,
                                        )
                                    }
                                }
                            }
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                DetailCapsuleAction(
                                    label = "分享",
                                    icon = DetailIcon.Share,
                                    countText = album.shareCount?.let(::formatPlayCount),
                                    onClick = {
                                        shareCard(
                                            context,
                                            album.name,
                                            album.artistName.ifBlank { "专辑" },
                                            album.coverUrl,
                                            "https://music.163.com/album?id=" + albumId,
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                DetailCapsuleAction(
                                    label = "评论",
                                    icon = DetailIcon.Comment,
                                    countText = album.commentCount?.let(::formatPlayCount),
                                    onClick = {
                                        onOpen(
                                            OnlineTarget.Comments(
                                                songId = albumId,
                                                title = album.name.ifBlank { fallbackTitle },
                                                artist = album.artistName,
                                                coverUrl = album.coverUrl,
                                                resource = NeteaseCommentResource.Album,
                                            ),
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                DetailCapsuleAction(
                                    label = if (subscribed) "已收藏" else "收藏",
                                    icon = DetailIcon.Heart,
                                    active = subscribed,
                                    onClick = ::toggleSubscribe,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
                item(key = "sheet") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                            .background(LocalMusicColors.current.surfaceCard)
                            .padding(top = 8.dp),
                    ) {
                        SheetPlayAllRow(
                            title = "播放全部",
                            meta = songs.size.toString() + "首" +
                                formatTotalDuration(totalMs).let {
                                    if (it.isBlank()) "" else " · " + it
                                } +
                                if (tools.sortMode != SongSortMode.Default) {
                                    " · 当前显示 " + shownSongs.size + " 首"
                                } else {
                                    ""
                                },
                            enabled = shownSongs.isNotEmpty(),
                            onPlayAll = { onPlay(shownSongs, 0) },
                        ) {
                            SongListToolIcons(tools)
                        }
                    }
                }
                if (shownSongs.isEmpty()) {
                    item(key = "empty") {
                        Box(Modifier.fillMaxWidth().background(LocalMusicColors.current.surfaceCard)) {
                        OnlineStatusMessage(
                            text = if (songs.isEmpty()) {
                                "这张专辑还没有歌曲"
                            } else {
                                "当前筛选下没有歌曲"
                            },
                        )
                        }
                    }
                } else {
                    itemsIndexed(
                        shownSongs,
                        key = { index, song -> "song-" + song.id + "-" + index },
                    ) { index, song ->
                        Box(Modifier.fillMaxWidth().background(LocalMusicColors.current.surfaceCard)) {
                        OnlineDetailTrackRow(
                            song = song,
                            playing = playbackState.mediaId == onlineMediaId(song.id),
                            liked = song.id in likedIds,
                            flash = tools.flashSongId == song.id,
                            selectChecked =
                                if (tools.multiMode) song.id in tools.selectedIds
                                else null,
                            onClick = {
                                if (tools.multiMode) {
                                    tools.toggleSelected(song.id)
                                } else {
                                    onPlay(shownSongs, index)
                                }
                            },
                            onMoreClick = { onTrackMore(song) },
                        )
                        }
                    }
                }
                item(key = "bottom") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(96.dp)
                            .background(LocalMusicColors.current.surfaceCard),
                    )
                }
            }
            LocateCurrentFab(
                listState = listState,
                targetListIndex = currentIndex.takeIf { it >= 0 }?.plus(2),
                onLocate = {
                    tools.sortMode = SongSortMode.Default
                    tools.keyword = ""
                    scope.launch {
                        delay(80L)
                        val target = songs.indexOfFirst {
                            playbackState.mediaId == onlineMediaId(it.id)
                        }
                        if (target >= 0) {
                            scope.locateToListIndex(listState, target + 2) {
                                tools.flashSongId = songs[target].id
                            }
                        }
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = if (tools.multiMode) 118.dp else 70.dp),
            )
            SongListToolOverlays(
                state = tools,
                shownSongs = shownSongs,
                sourceName = album.name.ifBlank { fallbackTitle },
                loggedIn = loggedIn,
                onLogin = onLogin,
                modifier = Modifier.align(Alignment.BottomCenter),
                multiSelectBackground = LocalMusicColors.current.surfaceCard,
            )
            }
        }
    }
}

@Composable
internal fun OnlineArtistDetailPage(
    artistId: Long,
    fallbackTitle: String,
    likedIds: Set<Long>,
    playbackState: SongPlaybackState,
    loggedIn: Boolean,
    onLogin: () -> Unit,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onPlay: (List<NeteaseSong>, Int) -> Unit,
    onTrackMore: (NeteaseSong) -> Unit,
    onOpen: (OnlineTarget) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var artist by remember(artistId) { mutableStateOf<NeteaseArtist?>(null) }
    var error by remember(artistId) { mutableStateOf<String?>(null) }
    var reloadKey by remember(artistId) { mutableStateOf(0) }
    var hotSongs by remember(artistId) { mutableStateOf<List<NeteaseSong>?>(null) }
    var hotError by remember(artistId) { mutableStateOf<String?>(null) }
    var hotReloadKey by remember(artistId) { mutableStateOf(0) }
    var songsTotal by remember(artistId) { mutableStateOf(0) }
    var songsHasMore by remember(artistId) { mutableStateOf(false) }
    var songsNextOffset by remember(artistId) { mutableStateOf(0) }
    var loadingMoreSongs by remember(artistId) { mutableStateOf(false) }
    var loadMoreError by remember(artistId) { mutableStateOf<String?>(null) }
    var albums by remember(artistId) { mutableStateOf<List<NeteaseAlbum>?>(null) }
    var albumsError by remember(artistId) { mutableStateOf<String?>(null) }
    var similar by remember(artistId) { mutableStateOf<List<NeteaseArtist>?>(null) }
    var mvs by remember(artistId) { mutableStateOf<List<NeteaseMv>?>(null) }
    var tab by remember(artistId) { mutableStateOf(0) }
    var expanded by remember(artistId) { mutableStateOf(false) }
    var descExpanded by remember(artistId) { mutableStateOf(false) }
    val listState = rememberLazyListState()
    var followedOverride by remember(artistId) { mutableStateOf<Boolean?>(null) }
    var followBusy by remember(artistId) { mutableStateOf(false) }
    val similarFollowed = remember(artistId) { mutableStateMapOf<Long, Boolean>() }

    LaunchedEffect(artistId, reloadKey) {
        artist = null
        error = null
        NeteaseRepository
            .artistDetail(artistId)
            .onSuccess { artist = it }
            .onFailure {
                error = it.message ?: "歌手加载失败"
                return@LaunchedEffect
            }
        // 初始关注状态：详情字段优先，否则查收藏歌手列表（仅登录时，一次请求）。
        val current = artist
        if (current != null && current.followed == null && loggedIn) {
            NeteaseRepository.followedArtistIds().onSuccess { ids ->
                if (followedOverride == null) followedOverride = artistId in ids
            }
        }
    }
    LaunchedEffect(artistId, hotReloadKey) {
        hotSongs = null
        hotError = null
        songsTotal = 0
        songsHasMore = false
        songsNextOffset = 0
        loadingMoreSongs = false
        loadMoreError = null
        // 全部歌曲走分页接口（热门 hotSongs 服务端固定最多 50 首）；
        // 分页接口失败时退回热门 50 首，不让页面空白。
        NeteaseRepository
            .artistSongs(artistId, limit = ArtistSongPageSize, offset = 0)
            .onSuccess { page ->
                hotSongs = page.songs
                songsTotal = page.total
                songsHasMore = page.hasMore
                songsNextOffset = page.songs.size
            }
            .onFailure { pageError ->
                NeteaseRepository.artistHotSongs(artistId)
                    .onSuccess { hotSongs = it }
                    .onFailure {
                        hotError = pageError.message ?: it.message ?: "歌曲加载失败"
                        hotSongs = emptyList()
                    }
            }
    }

    fun loadMoreSongs() {
        if (loadingMoreSongs || !songsHasMore) return
        loadingMoreSongs = true
        loadMoreError = null
        scope.launch {
            NeteaseRepository
                .artistSongs(artistId, limit = ArtistSongPageSize, offset = songsNextOffset)
                .onSuccess { page ->
                    val current = hotSongs.orEmpty()
                    val known = current.mapTo(HashSet()) { it.id }
                    hotSongs = current + page.songs.filter { it.id !in known }
                    if (page.total > 0) songsTotal = page.total
                    songsHasMore = page.hasMore && page.songs.isNotEmpty()
                    songsNextOffset += page.songs.size
                }
                .onFailure { loadMoreError = it.message ?: "加载更多失败" }
            loadingMoreSongs = false
        }
    }

    // 展开全部后滚动接近列表底部自动加载下一页。
    val nearListEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 6
        }
    }
    LaunchedEffect(nearListEnd, expanded, tab, songsHasMore, loadingMoreSongs) {
        if (nearListEnd && expanded && tab == 0) loadMoreSongs()
    }
    // 专辑/MV/相似歌手懒加载：切到对应标签才请求，克制请求频率。
    LaunchedEffect(artistId, tab) {
        if (tab == 1 && albums == null) {
            NeteaseRepository
                .artistAlbums(artistId, limit = 50)
                .onSuccess { albums = it }
                .onFailure {
                    albumsError = it.message ?: "专辑加载失败"
                    albums = emptyList()
                }
        }
        if (tab == 2) {
            if (similar == null) {
                NeteaseRepository.similarArtists(artistId)
                    .onSuccess { similar = it }
                    .onFailure { similar = emptyList() }
            }
            if (mvs == null) {
                NeteaseRepository.artistMvs(artistId, limit = 20)
                    .onSuccess { mvs = it }
                    .onFailure { mvs = emptyList() }
            }
        }
    }

    fun toggleFollow(targetId: Long, currentlyFollowed: Boolean, apply: (Boolean) -> Unit) {
        if (!loggedIn) {
            showOnlineToast(context, "请先登录网易云账号")
            onLogin()
            return
        }
        if (followBusy) return
        val target = !currentlyFollowed
        apply(target)
        followBusy = true
        scope.launch {
            NeteaseRepository
                .setArtistFollowed(targetId, target)
                .onSuccess {
                    showOnlineToast(context, if (target) "已关注歌手" else "已取消关注")
                }
                .onFailure {
                    apply(!target)
                    showOnlineToast(context, it.message ?: "关注操作失败")
                }
            followBusy = false
        }
    }

    fun toggleLiked(song: NeteaseSong) {
        if (!loggedIn) {
            showOnlineToast(context, "请先登录网易云账号")
            onLogin()
            return
        }
        val target = song.id !in likedIds
        scope.launch {
            NeteaseRepository
                .setSongLiked(song.id, target)
                .onSuccess { ok ->
                    if (!ok) showOnlineToast(context, "操作失败")
                }
                .onFailure { showOnlineToast(context, it.message ?: "操作失败") }
        }
    }

    when {
        error != null ->
            OnlineStatusMessage(
                text = error!!,
                modifier = Modifier.statusBarsPadding(),
                actionLabel = "重试",
                onAction = { reloadKey += 1 },
            )
        artist == null ->
            OnlineDetailSkeleton(onBack = onBack, onSearch = onSearch, circleCover = true)
        else -> {
            LightStatusBarIcons()
            val currentArtist = artist!!
            val followed = followedOverride ?: currentArtist.followed ?: false
            val songs = hotSongs.orEmpty()
            val visibleSongs = if (expanded) songs else songs.take(10)
            val dark = LocalMusicColors.current.isDark
            val currentHotIndex = songs.indexOfFirst {
                playbackState.mediaId == onlineMediaId(it.id)
            }
            Box(Modifier.fillMaxSize().blurReveal(artistId to reloadKey)) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .background(LocalMusicColors.current.pageBackground),
            ) {
                item(key = "header") {
                    Box(Modifier.fillMaxWidth()) {
                        ArtistImmersiveBackground(
                            coverUrl = currentArtist.coverUrl,
                            fallbackUrl = songs.firstOrNull { !it.coverUrl.isNullOrBlank() }
                                ?.coverUrl
                                ?: albums?.firstOrNull { !it.coverUrl.isNullOrBlank() }
                                    ?.coverUrl,
                            modifier = Modifier.matchParentSize(),
                        )
                        Column(
                            Modifier.fillMaxWidth().padding(bottom = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            ImmersiveTopBar(
                                onBack = onBack,
                                onSearch = onSearch,
                                moreItems = listOf(
                                    "分享歌手" to {
                                        shareCard(
                                            context,
                                            currentArtist.name,
                                            "歌手",
                                            currentArtist.coverUrl,
                                            "https://music.163.com/artist?id=" + artistId,
                                        )
                                    },
                                ),
                            )
                            // 留出人物面部空间，歌手名落在下部渐变区（参考图）。
                            Spacer(Modifier.height(88.dp))
                            OnlineText(
                                text = currentArtist.name.ifBlank { fallbackTitle },
                                size = 20,
                                lineHeight = 24,
                                weight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 2,
                            )
                            val stats = buildList {
                                if (currentArtist.fansCount > 0L) {
                                    add(formatPlayCount(currentArtist.fansCount) + " 粉丝")
                                }
                                if (currentArtist.musicSize > 0) {
                                    add(currentArtist.musicSize.toString() + " 首歌曲")
                                }
                                if (currentArtist.albumSize > 0) {
                                    add(currentArtist.albumSize.toString() + " 张专辑")
                                }
                            }.joinToString(" · ")
                            if (stats.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                OnlineText(
                                    text = stats,
                                    size = 12,
                                    color = Color.White.copy(alpha = 0.80f),
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                DetailCapsuleAction(
                                    label = if (followed) "已关注" else "关注",
                                    icon = if (followed) DetailIcon.Check else DetailIcon.Add,
                                    active = followed,
                                    onClick = {
                                        toggleFollow(artistId, followed) { followedOverride = it }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                DetailCapsuleAction(
                                    label = "播放热门",
                                    icon = DetailIcon.Play,
                                    enabled = songs.isNotEmpty(),
                                    onClick = { if (songs.isNotEmpty()) onPlay(songs, 0) },
                                    modifier = Modifier.weight(1f),
                                )
                                DetailCapsuleAction(
                                    label = "分享",
                                    icon = DetailIcon.Share,
                                    onClick = {
                                        shareCard(
                                            context,
                                            currentArtist.name,
                                            "歌手",
                                            currentArtist.coverUrl,
                                            "https://music.163.com/artist?id=" + artistId,
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
                item(key = "sheet") {
                    DetailSheetTop(tinted = dark) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            listOf("音乐", "专辑", "百科").forEachIndexed { index, label ->
                                val selected = tab == index
                                Column(
                                    Modifier
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = smartisanClick { tab = index },
                                        )
                                        .padding(vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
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
                                            .width(20.dp)
                                            .height(2.dp)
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
                    }
                }
                when (tab) {
                    0 -> {
                        item(key = "hot-bar") {
                            SheetPlayAllRow(
                                title = "播放热门歌曲",
                                meta = songs.size.toString() + "首" +
                                    formatTotalDuration(songs.sumOf { it.durationMs }).let {
                                        if (it.isBlank()) "" else " · " + it
                                    },
                                enabled = songs.isNotEmpty(),
                                onPlayAll = { onPlay(songs, 0) },
                            ) {
                                DetailIconButton(
                                    DetailIcon.Shuffle,
                                    "随机播放",
                                    LocalMusicColors.current.textPrimary,
                                    onClick = {
                                        if (songs.isNotEmpty()) {
                                            onPlay(songs, songs.indices.random())
                                        }
                                    },
                                    enabled = songs.isNotEmpty(),
                                )
                            }
                        }
                        when {
                            hotSongs == null ->
                                item(key = "hot-loading") {
                                    OnlineSongListSkeleton(rows = 8, playAll = false)
                                }
                            hotError != null ->
                                item(key = "hot-error") {
                                    OnlineStatusMessage(
                                        text = hotError!!,
                                        actionLabel = "重试",
                                        onAction = { hotReloadKey += 1 },
                                    )
                                }
                            songs.isEmpty() ->
                                item(key = "hot-empty") {
                                    OnlineStatusMessage(text = "暂无热门歌曲")
                                }
                            else -> {
                                itemsIndexed(
                                    visibleSongs,
                                    key = { index, song -> "hot-" + song.id + "-" + index },
                                ) { index, song ->
                                    OnlineDetailTrackRow(
                                        song = song,
                                        playing = playbackState.mediaId == onlineMediaId(song.id),
                                        liked = song.id in likedIds,
                                        rank = index + 1,
                                        showHeart = true,
                                        onHeartClick = { toggleLiked(song) },
                                        subtitleOverride = song.albumName.ifBlank { song.artistText },
                                        onClick = { onPlay(songs, index) },
                                        onMoreClick = { onTrackMore(song) },
                                    )
                                }
                                if (expanded && (songsHasMore || loadingMoreSongs || loadMoreError != null)) {
                                    item(key = "load-more") {
                                        OnlineStatusMessage(
                                            text = when {
                                                loadingMoreSongs -> "正在加载更多歌曲…"
                                                loadMoreError != null -> loadMoreError!!
                                                else -> "已加载 " + songs.size + " 首" +
                                                    if (songsTotal > songs.size) {
                                                        "，共 " + songsTotal + " 首"
                                                    } else {
                                                        ""
                                                    }
                                            },
                                            actionLabel = if (loadMoreError != null) "重试" else null,
                                            onAction = if (loadMoreError != null) {
                                                { loadMoreSongs() }
                                            } else {
                                                null
                                            },
                                        )
                                    }
                                }
                                if (songs.size > 10 || songsHasMore) {
                                    item(key = "expand") {
                                        Box(
                                            Modifier
                                                .fillMaxWidth()
                                                .clickable(
                                                    interactionSource = remember {
                                                        MutableInteractionSource()
                                                    },
                                                    indication = null,
                                                    onClick = smartisanClick {
                                                        expanded = !expanded
                                                    },
                                                )
                                                .padding(vertical = 10.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            OnlineText(
                                                text = if (expanded) {
                                                    "收起"
                                                } else {
                                                    val total = maxOf(songsTotal, currentArtist.musicSize, songs.size)
                                                    "全部歌曲（" + total + " 首）"
                                                },
                                                size = 13,
                                                color = LocalMusicColors.current.panelActionText,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        val albumList = albums
                        when {
                            albumList == null ->
                                item(key = "album-loading") {
                                    OnlineStatusMessage(text = "正在加载专辑…")
                                }
                            albumsError != null ->
                                item(key = "album-error") {
                                    OnlineStatusMessage(
                                        text = albumsError!!,
                                        actionLabel = "重试",
                                        onAction = {
                                            albums = null
                                            albumsError = null
                                            tab = 0
                                            tab = 1
                                        },
                                    )
                                }
                            albumList.isEmpty() ->
                                item(key = "album-empty") {
                                    OnlineStatusMessage(text = "暂无专辑信息")
                                }
                            else -> {
                                item(key = "album-cards") {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        items((albumList).distinctBy { "card-" + it.id }, key = { "card-" + it.id }) { album ->
                                            Column(
                                                Modifier
                                                    .width(108.dp)
                                                    .clickable(
                                                        interactionSource = remember {
                                                            MutableInteractionSource()
                                                        },
                                                        indication = null,
                                                        onClick = smartisanClick {
                                                            onOpen(
                                                                OnlineTarget.AlbumDetail(
                                                                    album.id,
                                                                    album.name,
                                                                ),
                                                            )
                                                        },
                                                    ),
                                            ) {
                                                NeteaseCover(
                                                    url = album.coverUrl,
                                                    modifier = Modifier.size(108.dp),
                                                    cornerRadius = 6.dp,
                                                )
                                                Spacer(Modifier.height(6.dp))
                                                OnlineText(
                                                    text = album.name,
                                                    size = 12,
                                                    lineHeight = 15,
                                                    weight = FontWeight.Medium,
                                                    maxLines = 2,
                                                )
                                                val year = album.publishTime
                                                    .takeIf { it > 0L }
                                                    ?.let {
                                                        java.util.Calendar.getInstance()
                                                            .apply { timeInMillis = it }
                                                            .get(java.util.Calendar.YEAR)
                                                            .toString()
                                                    }
                                                if (year != null) {
                                                    OnlineText(
                                                        text = year,
                                                        size = 11,
                                                        color = LocalMusicColors.current.textTertiary,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    OnlineSectionTitle(
                                        "全部专辑（已加载 " + albumList.size + " 张" +
                                            if (currentArtist.albumSize > albumList.size) {
                                                "，共 " + currentArtist.albumSize + " 张"
                                            } else {
                                                ""
                                            } + "）",
                                    )
                                }
                                items((albumList).distinctBy { "album-" + it.id }, key = { "album-" + it.id }) { album ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable(
                                                interactionSource = remember {
                                                    MutableInteractionSource()
                                                },
                                                indication = null,
                                                onClick = smartisanClick {
                                                    onOpen(
                                                        OnlineTarget.AlbumDetail(album.id, album.name),
                                                    )
                                                },
                                            )
                                            .padding(horizontal = 16.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        NeteaseCover(
                                            url = album.coverUrl,
                                            modifier = Modifier.size(44.dp),
                                            cornerRadius = 4.dp,
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            OnlineText(text = album.name, size = 14, lineHeight = 18)
                                            Spacer(Modifier.height(2.dp))
                                            OnlineText(
                                                text = album.trackCount.toString() + " 首",
                                                size = 11,
                                                color = LocalMusicColors.current.textTertiary,
                                            )
                                        }
                                        OnlineText(
                                            text = "›",
                                            size = 16,
                                            color = LocalMusicColors.current.textTertiary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        item(key = "encyc") {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                NeteaseCover(
                                    url = currentArtist.coverUrl,
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(CircleShape),
                                    cornerRadius = 32.dp,
                                )
                                Spacer(Modifier.height(8.dp))
                                OnlineText(
                                    text = currentArtist.name.ifBlank { fallbackTitle },
                                    size = 16,
                                    weight = FontWeight.Bold,
                                )
                                if (currentArtist.aliases.isNotEmpty()) {
                                    Spacer(Modifier.height(4.dp))
                                    OnlineText(
                                        text = currentArtist.aliases.joinToString(" / "),
                                        size = 11,
                                        color = LocalMusicColors.current.textTertiary,
                                        maxLines = 2,
                                    )
                                }
                                if (currentArtist.fansCount > 0L) {
                                    Spacer(Modifier.height(4.dp))
                                    OnlineText(
                                        text = formatPlayCount(currentArtist.fansCount) + " 粉丝",
                                        size = 12,
                                        color = LocalMusicColors.current.textTertiary,
                                    )
                                }
                                Spacer(Modifier.height(12.dp))
                                val description = currentArtist.briefDescription
                                if (description.isBlank()) {
                                    OnlineText(
                                        text = "暂无简介",
                                        size = 12,
                                        color = LocalMusicColors.current.textTertiary,
                                    )
                                } else {
                                    OnlineText(
                                        text = description,
                                        size = 12,
                                        lineHeight = 17,
                                        color = LocalMusicColors.current.textPrimary,
                                        maxLines = if (descExpanded) Int.MAX_VALUE else 6,
                                    )
                                    if (description.length > 160) {
                                        Spacer(Modifier.height(8.dp))
                                        OnlineText(
                                            text = if (descExpanded) "收起" else "展开全部",
                                            size = 12,
                                            color = LocalMusicColors.current.panelActionText,
                                            modifier = Modifier.clickable(
                                                interactionSource = remember {
                                                    MutableInteractionSource()
                                                },
                                                indication = null,
                                                onClick = smartisanClick {
                                                    descExpanded = !descExpanded
                                                },
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                        val mvList = mvs.orEmpty()
                        if (mvList.isNotEmpty()) {
                            item(key = "mv") {
                                OnlineSectionTitle("MV")
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    items((mvList).distinctBy { "mv-" + it.id }, key = { "mv-" + it.id }) { mv ->
                                        Column(
                                            Modifier
                                                .width(156.dp)
                                                .clickable(
                                                    interactionSource = remember {
                                                        MutableInteractionSource()
                                                    },
                                                    indication = null,
                                                    onClick = smartisanClick {
                                                        onOpen(
                                                            OnlineTarget.Mv(
                                                                mv.id,
                                                                mv.name,
                                                                mv.artistName,
                                                            )
                                                        )
                                                    },
                                                ),
                                        ) {
                                            Box(Modifier.size(width = 156.dp, height = 88.dp)) {
                                                NeteaseCover(
                                                    url = mv.coverUrl,
                                                    modifier = Modifier.fillMaxSize(),
                                                    cornerRadius = 6.dp,
                                                )
                                                Box(
                                                    Modifier
                                                        .align(Alignment.Center)
                                                        .size(28.dp)
                                                        .clip(CircleShape)
                                                        .background(Color.Black.copy(alpha = 0.45f)),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    DetailIconGlyph(
                                                        DetailIcon.Play,
                                                        Color.White,
                                                        Modifier.size(14.dp),
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            OnlineText(text = mv.name, size = 12, lineHeight = 15, maxLines = 2)
                                            val mvMeta = buildList {
                                                if (mv.durationMs > 0L) {
                                                    add(formatDuration(mv.durationMs))
                                                }
                                                if (mv.playCount > 0L) {
                                                    add(formatPlayCount(mv.playCount) + " 播放")
                                                }
                                            }.joinToString(" · ")
                                            if (mvMeta.isNotBlank()) {
                                                OnlineText(
                                                    text = mvMeta,
                                                    size = 11,
                                                    color = LocalMusicColors.current.textTertiary,
                                                )
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                            }
                        }
                        val similarList = similar.orEmpty()
                        if (similarList.isNotEmpty()) {
                            item(key = "similar") {
                                OnlineSectionTitle("更多艺人")
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    items((similarList).distinctBy { "sim-" + it.id }, key = { "sim-" + it.id }) { sim ->
                                        val simFollowed = similarFollowed[sim.id]
                                            ?: sim.followed
                                            ?: false
                                        Column(
                                            Modifier.width(80.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            NeteaseCover(
                                                url = sim.coverUrl,
                                                modifier = Modifier
                                                    .size(60.dp)
                                                    .clip(CircleShape)
                                                    .clickable(
                                                        interactionSource = remember {
                                                            MutableInteractionSource()
                                                        },
                                                        indication = null,
                                                        onClick = smartisanClick {
                                                            onOpen(
                                                                OnlineTarget.ArtistDetail(
                                                                    sim.id,
                                                                    sim.name,
                                                                ),
                                                            )
                                                        },
                                                    ),
                                                cornerRadius = 30.dp,
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            OnlineText(
                                                text = sim.name,
                                                size = 12,
                                                weight = FontWeight.Medium,
                                            )
                                            if (sim.fansCount > 0L) {
                                                OnlineText(
                                                    text = formatPlayCount(sim.fansCount) + " 粉丝",
                                                    size = 11,
                                                    color = LocalMusicColors.current.textTertiary,
                                                )
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Box(
                                                Modifier
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(
                                                        if (simFollowed) {
                                                            LocalMusicColors.current.surfaceRaised
                                                        } else {
                                                            LocalMusicColors.current.playingRed
                                                        },
                                                    )
                                                    .clickable(
                                                        interactionSource = remember {
                                                            MutableInteractionSource()
                                                        },
                                                        indication = null,
                                                        onClick = smartisanClick {
                                                            toggleFollow(sim.id, simFollowed) {
                                                                similarFollowed[sim.id] = it
                                                            }
                                                        },
                                                    )
                                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                            ) {
                                                OnlineText(
                                                    text = if (simFollowed) "已关注" else "关注",
                                                    size = 11,
                                                    weight = FontWeight.Medium,
                                                    color = if (simFollowed) {
                                                        LocalMusicColors.current.textTertiary
                                                    } else {
                                                        Color.White
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                            }
                        }
                    }
                }
                item(key = "bottom") { Spacer(Modifier.height(96.dp)) }
            }
            LocateCurrentFab(
                listState = listState,
                // 音乐 tab 才有歌曲行（header/sheet/play-all 三项在前）；
                // 当前曲在折叠的 10 首之外也显示，点了先展开再定位。
                targetListIndex = if (tab == 0 && currentHotIndex >= 0) {
                    currentHotIndex + 3
                } else {
                    null
                },
                onLocate = {
                    if (currentHotIndex >= 0) {
                        expanded = true
                        scope.launch {
                            delay(80L)
                            scope.locateToListIndex(listState, currentHotIndex + 3) {}
                        }
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 70.dp),
            )
            }
        }
    }
}

@Composable
internal fun OnlineRadioDetailPage(
    radioId: Long,
    fallbackTitle: String,
    playbackState: SongPlaybackState,
    onPlay: (List<NeteaseSong>, Int) -> Unit,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var programs by remember { mutableStateOf<List<NeteaseProgram>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }

    LaunchedEffect(radioId, reloadKey) {
        programs = null
        error = null
        NeteaseRepository
            .djPrograms(radioId, limit = 100)
            .onSuccess { programs = it }
            .onFailure {
                error = it.message ?: "播客加载失败"
                programs = emptyList()
            }
    }

    when {
        error != null ->
            OnlineStatusMessage(
                text = error!!,
                actionLabel = "重试",
                onAction = { reloadKey += 1 },
            )
        programs == null -> OnlineSongListSkeleton()
        else -> {
            val list = programs!!
            val songs =
                remember(list) {
                    list.mapNotNull { program ->
                        val songId = if (program.mainSongId > 0L) program.mainSongId else program.id
                        NeteaseSong(
                            id = songId,
                            name = program.name,
                            artistText = program.djName.ifBlank { program.radioName },
                            albumName = program.radioName,
                            coverUrl = program.coverUrl,
                            durationMs = program.durationMs,
                        )
                    }
                }
            val currentIndex = songs.indexOfFirst {
                playbackState.mediaId == onlineMediaId(it.id)
            }
            Box(Modifier.fillMaxSize().blurReveal(radioId to reloadKey)) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                item(key = "bar") {
                    OnlinePlayAllBar(
                        label = "播放全部（" + songs.size + " 集）",
                        enabled = songs.isNotEmpty(),
                        onPlayAll = { onPlay(songs, 0) },
                        onShuffle = { onPlay(songs, (0 until songs.size).random()) },
                    )
                }
                itemsIndexed(songs, key = { index, song -> "program-" + song.id + "-" + index }) { index, song ->
                    OnlineTrackRow(
                        index = index,
                        song = song,
                        playing = playbackState.mediaId == onlineMediaId(song.id),
                        liked = false,
                        showCover = true,
                        onClick = { onPlay(songs, index) },
                        onMoreClick = null,
                    )
                }
                item { Spacer(Modifier.height(96.dp)) }
            }
            LocateCurrentFab(
                listState = listState,
                targetListIndex = currentIndex.takeIf { it >= 0 }?.plus(1),
                onLocate = {
                    if (currentIndex >= 0) {
                        scope.locateToListIndex(listState, currentIndex + 1) {}
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 70.dp),
            )
            }
        }
    }
}

private const val ArtistSongPageSize = 50
