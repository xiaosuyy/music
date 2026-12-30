package com.smartisan.music.ui.playback

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.data.online.NeteaseArtist
import com.smartisan.music.data.online.NeteaseComment
import com.smartisan.music.data.online.NeteasePlaylist
import com.smartisan.music.data.online.NeteaseRepository
import com.smartisan.music.data.online.NeteaseSearchType
import com.smartisan.music.data.online.NeteaseSong
import com.smartisan.music.playback.LocalPlaybackBrowser
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.online.NeteaseCover
import com.smartisan.music.ui.online.OnlineText
import com.smartisan.music.ui.online.formatPlayCount
import com.smartisan.music.ui.online.playOnlineSongs
import com.smartisan.music.ui.theme.LocalMusicColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 歌曲百科页（对照参考图卡片式分区）：歌曲详情 / 关于艺人 / 歌曲评论 /
 * 喜欢这首歌的人也爱听 / 歌曲其他版本 / 相关歌单。
 *
 * 数据全部真实接口：详情行来自当前曲真实字段 + 专辑发行/简介，
 * 艺人走 artistDetail，评论走 comments，爱听走 similarSongs，
 * 其他版本走同名搜索过滤，相关歌单走 similarPlaylists。
 * 官方百科的曲风/BPM/乐器/AI解读等字段其接口已失效（实测 404），
 * 拿不到就不显示，不编造。本地歌只有歌曲详情卡。
 */
@Composable
internal fun SongWikiPage(
    model: PlaybackMoreSheetModel,
    song: NeteaseSong?,
    onDismiss: () -> Unit,
    onArtistClick: (PlaybackMoreArtist) -> Unit,
    onFollowToggle: (PlaybackMoreArtist) -> Unit,
    onOpenComments: (Long) -> Unit,
    onOpenPlaylist: (Long, String) -> Unit,
    onToast: (String) -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val browser = LocalPlaybackBrowser.current
    val songId = model.onlineSongId
    val primaryArtist = model.artists.firstOrNull { it.id > 0L }

    var detailSong by remember(songId) { mutableStateOf(song) }
    var albumPublishTime by remember(songId) { mutableStateOf(0L) }
    var albumDescription by remember(songId) { mutableStateOf("") }
    var artistDetail by remember(songId) { mutableStateOf<NeteaseArtist?>(null) }
    var artistLoaded by remember(songId) { mutableStateOf(false) }
    var followedOverride by remember(songId) { mutableStateOf<Boolean?>(null) }
    var commentTotal by remember(songId) { mutableStateOf<Int?>(null) }
    var hotComments by remember(songId) { mutableStateOf<List<NeteaseComment>?>(null) }
    var similar by remember(songId) { mutableStateOf<List<NeteaseSong>?>(null) }
    var versions by remember(songId) { mutableStateOf<List<NeteaseSong>?>(null) }
    var playlists by remember(songId) { mutableStateOf<List<NeteasePlaylist>?>(null) }

    LaunchedEffect(songId, song) {
        if (song != null) detailSong = song
        if (songId == null) return@LaunchedEffect
        if (detailSong == null) {
            detailSong = NeteaseRepository.songDetail(listOf(songId))
                .getOrNull()?.firstOrNull()
        }
        val albumId = detailSong?.albumId ?: 0L
        if (albumId > 0L) {
            NeteaseRepository.albumDetail(albumId).onSuccess { detail ->
                albumPublishTime = detail.album.publishTime
                albumDescription = detail.description
            }
        }
    }
    LaunchedEffect(songId, primaryArtist?.id) {
        val artistId = primaryArtist?.id ?: return@LaunchedEffect
        artistDetail = NeteaseRepository.artistDetail(artistId).getOrNull()
        artistLoaded = true
    }
    LaunchedEffect(songId) {
        if (songId == null) return@LaunchedEffect
        NeteaseRepository.comments(songId, offset = 0, limit = 20)
            .onSuccess { page ->
                commentTotal = page.total
                hotComments = page.hot.ifEmpty { page.comments }
                    .sortedByDescending { it.likedCount }
                    .take(2)
            }
            .onFailure { hotComments = emptyList() }
        similar = NeteaseRepository.similarSongs(songId).getOrDefault(emptyList())
            .filter { it.id != songId }
            .distinctBy { it.id }
            .take(10)
        playlists = NeteaseRepository.similarPlaylists(songId).getOrDefault(emptyList())
            .distinctBy { it.id }
            .take(5)
        // 其他版本：同名搜索，过滤同名（或同名加版本后缀）且非本曲。
        val title = model.title.trim()
        versions = if (title.isBlank()) {
            emptyList()
        } else {
            NeteaseRepository.search(title, NeteaseSearchType.Song, limit = 30)
                .getOrNull()?.songs.orEmpty()
                .filter { candidate ->
                    candidate.id != songId &&
                        (candidate.name.trim() == title ||
                            candidate.name.trim().startsWith("$title ") ||
                            candidate.name.trim().startsWith("$title(") ||
                            candidate.name.trim().startsWith("$title（"))
                }
                .distinctBy { it.id }
                .take(10)
        }
    }

    fun playSongs(songs: List<NeteaseSong>, index: Int, sourceName: String) {
        if (browser == null) {
            onToast("播放器未就绪")
        } else {
            playOnlineSongs(browser, songs, index, 0L, sourceName)
            onDismiss()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(LocalMusicColors.current.pageBackground)
            .statusBarsPadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                "‹",
                Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = smartisanClick(onDismiss),
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                style = TextStyle(
                    fontSize = 26.sp,
                    color = LocalMusicColors.current.textPrimary,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                maxLines = 1,
            )
            BasicText(
                "歌曲百科 · " + model.title,
                Modifier.weight(1f),
                style = TextStyle(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = LocalMusicColors.current.textEmphasis,
                    textAlign = TextAlign.Center,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(44.dp))
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            // 歌曲详情：真实字段行 + 专辑发行/简介（拿到才显示）。
            val detailRows = buildList {
                addAll(model.infoRows)
                if (albumPublishTime > 0L) {
                    add(
                        "发行" to SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
                            .format(Date(albumPublishTime)),
                    )
                }
                if (albumDescription.isNotBlank()) {
                    add("专辑简介" to albumDescription.trim())
                }
            }
            WikiCard(title = "歌曲详情") {
                detailRows.forEach { (label, value) ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 5.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        OnlineText(
                            text = "$label：",
                            size = 13,
                            color = LocalMusicColors.current.textTertiary,
                        )
                        OnlineText(
                            text = value,
                            size = 13,
                            color = LocalMusicColors.current.textPrimary,
                            maxLines = if (label == "专辑简介") 4 else 2,
                            lineHeight = 18,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (songId != null && primaryArtist != null) {
                Spacer(Modifier.height(14.dp))
                WikiArtistCard(
                    artist = artistDetail,
                    fallbackName = primaryArtist.name,
                    loaded = artistLoaded,
                    followed = followedOverride ?: artistDetail?.followed
                        ?: primaryArtist.followed,
                    onClick = { onArtistClick(primaryArtist) },
                    onFollowToggle = {
                        val current = followedOverride ?: artistDetail?.followed
                            ?: primaryArtist.followed
                        if (current != null) followedOverride = !current
                        onFollowToggle(primaryArtist)
                    },
                )
            }

            if (songId != null && (hotComments == null || hotComments!!.isNotEmpty())) {
                Spacer(Modifier.height(14.dp))
                WikiCard(
                    title = "歌曲评论",
                    trailing = commentTotal?.takeIf { it > 0 }
                        ?.let { "查看${it}条评论 ›" },
                    onTrailingClick = { onOpenComments(songId) },
                ) {
                    val comments = hotComments
                    if (comments == null) {
                        WikiLoadingText()
                    } else {
                        comments.forEachIndexed { index, comment ->
                            if (index > 0) Spacer(Modifier.height(14.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                NeteaseCover(
                                    url = comment.avatarUrl,
                                    modifier = Modifier.size(28.dp),
                                    cornerRadius = 14.dp,
                                )
                                Spacer(Modifier.width(8.dp))
                                OnlineText(
                                    text = comment.nickname,
                                    size = 13,
                                    color = LocalMusicColors.current.textTertiary,
                                    modifier = Modifier.weight(1f),
                                )
                                if (comment.likedCount > 0) {
                                    OnlineText(
                                        text = comment.likedCount.toString() + " ♡",
                                        size = 12,
                                        color = LocalMusicColors.current.textTertiary,
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            OnlineText(
                                text = comment.content,
                                size = 14,
                                color = LocalMusicColors.current.textPrimary,
                                maxLines = 4,
                                lineHeight = 20,
                            )
                        }
                    }
                }
            }

            if (songId != null && (similar == null || similar!!.isNotEmpty())) {
                Spacer(Modifier.height(14.dp))
                WikiSongListCard(
                    title = "喜欢这首歌的人也爱听",
                    songs = similar,
                    onPlayAll = { list -> playSongs(list, 0, "喜欢这首歌的人也爱听") },
                    onPlay = { list, index ->
                        playSongs(list, index, "喜欢这首歌的人也爱听")
                    },
                )
            }

            if (songId != null && (versions == null || versions!!.isNotEmpty())) {
                Spacer(Modifier.height(14.dp))
                WikiSongListCard(
                    title = "歌曲其他版本",
                    songs = versions,
                    onPlayAll = { list -> playSongs(list, 0, "歌曲其他版本") },
                    onPlay = { list, index -> playSongs(list, index, "歌曲其他版本") },
                )
            }

            if (songId != null && (playlists == null || playlists!!.isNotEmpty())) {
                Spacer(Modifier.height(14.dp))
                WikiPlaylistCard(
                    playlists = playlists,
                    onOpenPlaylist = onOpenPlaylist,
                )
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun WikiCard(
    title: String,
    trailing: String? = null,
    onTrailingClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(LocalMusicColors.current.surfaceCard)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OnlineText(
                text = title,
                size = 15,
                weight = FontWeight.Bold,
                color = LocalMusicColors.current.textEmphasis,
                modifier = Modifier.weight(1f),
            )
            if (trailing != null) {
                OnlineText(
                    text = trailing,
                    size = 12,
                    color = LocalMusicColors.current.textTertiary,
                    modifier = if (onTrailingClick != null) {
                        Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = smartisanClick(onTrailingClick),
                            )
                            .padding(vertical = 4.dp, horizontal = 2.dp)
                    } else {
                        Modifier
                    },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun WikiLoadingText() {
    OnlineText(
        text = "正在加载…",
        size = 13,
        color = LocalMusicColors.current.textTertiary,
    )
}

@Composable
private fun WikiArtistCard(
    artist: NeteaseArtist?,
    fallbackName: String,
    loaded: Boolean,
    followed: Boolean?,
    onClick: () -> Unit,
    onFollowToggle: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(LocalMusicColors.current.surfaceCard),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = smartisanClick(onClick),
                ),
        ) {
            NeteaseCover(
                url = artist?.coverUrl,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 0.dp,
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.25f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.55f),
                            ),
                        ),
                    ),
            )
            OnlineText(
                text = "关于艺人",
                size = 14,
                weight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OnlineText(
                        text = artist?.name?.ifBlank { fallbackName } ?: fallbackName,
                        size = 17,
                        weight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                    if (followed != null) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (followed) {
                                        Color.White.copy(alpha = 0.25f)
                                    } else {
                                        LocalMusicColors.current.playingRed
                                    },
                                )
                                .clickable(
                                    interactionSource = remember {
                                        MutableInteractionSource()
                                    },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = smartisanClick(onFollowToggle),
                                )
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        ) {
                            OnlineText(
                                text = if (followed) "已关注" else "+ 关注",
                                size = 12,
                                weight = FontWeight.Medium,
                                color = Color.White,
                            )
                        }
                    }
                }
                val meta = buildList {
                    if (artist != null && artist.fansCount > 0) {
                        add(formatPlayCount(artist.fansCount) + "粉丝")
                    }
                    if (artist != null && artist.musicSize > 0) {
                        add(artist.musicSize.toString() + "首歌曲")
                    }
                    if (artist != null && artist.albumSize > 0) {
                        add(artist.albumSize.toString() + "张专辑")
                    }
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    OnlineText(
                        text = meta,
                        size = 12,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }
        }
        val brief = artist?.briefDescription.orEmpty()
        if (!loaded) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                WikiLoadingText()
            }
        } else if (brief.isNotBlank()) {
            OnlineText(
                text = brief.trim(),
                size = 13,
                color = LocalMusicColors.current.textPrimary,
                maxLines = 3,
                lineHeight = 19,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun WikiSongListCard(
    title: String,
    songs: List<NeteaseSong>?,
    onPlayAll: (List<NeteaseSong>) -> Unit,
    onPlay: (List<NeteaseSong>, Int) -> Unit,
) {
    var expanded by remember(title) { mutableStateOf(false) }
    WikiCard(
        title = title,
        trailing = if (!songs.isNullOrEmpty()) "▶ 播放全部" else null,
        onTrailingClick = if (!songs.isNullOrEmpty()) {
            { onPlayAll(songs) }
        } else {
            null
        },
    ) {
        if (songs == null) {
            WikiLoadingText()
            return@WikiCard
        }
        val shown = if (expanded) songs else songs.take(3)
        shown.forEachIndexed { index, song ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = smartisanClick { onPlay(songs, index) },
                    )
                    .padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OnlineText(
                    text = (index + 1).toString(),
                    size = 13,
                    color = LocalMusicColors.current.textTertiary,
                    modifier = Modifier.width(24.dp),
                )
                OnlineText(
                    text = song.name,
                    size = 14,
                    color = LocalMusicColors.current.textPrimary,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (song.artistText.isNotBlank()) {
                    OnlineText(
                        text = " - " + song.artistText,
                        size = 12,
                        color = LocalMusicColors.current.textTertiary,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        if (songs.size > 3) {
            OnlineText(
                text = if (expanded) "收起 ⌃" else "全部 " + songs.size + " ⌄",
                size = 12,
                color = LocalMusicColors.current.textTertiary,
                align = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = smartisanClick { expanded = !expanded },
                    )
                    .padding(vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun WikiPlaylistCard(
    playlists: List<NeteasePlaylist>?,
    onOpenPlaylist: (Long, String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    WikiCard(title = "相关歌单") {
        if (playlists == null) {
            WikiLoadingText()
            return@WikiCard
        }
        val shown = if (expanded) playlists else playlists.take(3)
        shown.forEach { playlist ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = smartisanClick {
                            onOpenPlaylist(playlist.id, playlist.name)
                        },
                    )
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NeteaseCover(
                    url = playlist.coverUrl,
                    modifier = Modifier.size(46.dp),
                    cornerRadius = 6.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    OnlineText(
                        text = playlist.name,
                        size = 14,
                        color = LocalMusicColors.current.textPrimary,
                    )
                    val meta = buildList {
                        if (playlist.trackCount > 0) {
                            add(playlist.trackCount.toString() + "首")
                        }
                        if (playlist.playCount > 0) {
                            add(formatPlayCount(playlist.playCount) + "次播放")
                        }
                    }.joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        OnlineText(
                            text = meta,
                            size = 12,
                            color = LocalMusicColors.current.textTertiary,
                        )
                    }
                }
            }
        }
        if (playlists.size > 3) {
            OnlineText(
                text = if (expanded) "收起 ⌃" else "全部 " + playlists.size + " ⌄",
                size = 12,
                color = LocalMusicColors.current.textTertiary,
                align = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = smartisanClick { expanded = !expanded },
                    )
                    .padding(vertical = 8.dp),
            )
        }
    }
}
