package com.smartisan.music.ui.online

import com.smartisan.music.ui.theme.LocalMusicColors

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import com.smartisan.music.R
import com.smartisan.music.data.online.NeteasePlaylist
import com.smartisan.music.data.online.NeteaseRepository
import com.smartisan.music.data.online.NeteaseSong
import com.smartisan.music.data.online.toOnlineMediaItem
import com.smartisan.music.ui.components.SmartisanDeleteConfirmation
import com.smartisan.music.ui.components.gridCircle
import com.smartisan.music.ui.components.gridLine
import com.smartisan.music.ui.components.gridPath
import com.smartisan.music.ui.components.gridPolyline
import com.smartisan.music.ui.components.iconGrid
import com.smartisan.music.ui.components.SmartisanMenuTitleBar
import com.smartisan.music.ui.components.SmartisanModal
import com.smartisan.music.ui.library.LibraryDivider
import com.smartisan.music.ui.library.LibrarySummaryRow
import com.smartisan.music.ui.playlist.PlaylistNameDialogOverlay
import com.smartisan.music.ui.playlist.PlaylistNameDialogRequest
import kotlinx.coroutines.launch

internal fun showOnlineToast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

/**
 * 歌曲更多底部弹层（参考图二）：头部小封面+「歌曲：歌名」+歌手，选项
 * 图标+文字。只放真实功能：下一首播放/喜欢/收藏到歌单/评论(真实数)/
 * 分享/歌手/专辑/下载到本地库/相似歌曲；无商业入口。背景由
 * SmartisanModal 压暗锁定，选项区独立滚动。
 */
@Composable
internal fun NeteaseSongActionSheet(
    song: NeteaseSong,
    liked: Boolean,
    removablePlaylistId: Long? = null,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
    onOpenComments: (() -> Unit)? = null,
    onOpenArtist: ((Long, String) -> Unit)? = null,
    onOpenAlbum: ((Long, String) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val browser = com.smartisan.music.playback.LocalPlaybackBrowser.current
    var busy by remember { mutableStateOf(false) }
    var pickerVisible by remember { mutableStateOf(false) }
    var commentCount by remember(song.id) { mutableStateOf<Int?>(null) }
    var similarVisible by remember { mutableStateOf(false) }

    LaunchedEffect(song.id) {
        NeteaseRepository.comments(song.id, offset = 0, limit = 1)
            .onSuccess { commentCount = it.total }
    }

    SmartisanModal(onDismiss = onDismiss, modifier = Modifier.fillMaxWidth(), bottom = true) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(
                    androidx.compose.foundation.shape.RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 16.dp,
                    ),
                )
                .background(LocalMusicColors.current.surfaceCard)
                .navigationBarsPadding()
                .padding(bottom = 8.dp),
        ) {
            Box(
                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 0.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(width = 32.dp, height = 3.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(2.dp))
                        .background(LocalMusicColors.current.dividerSoft),
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NeteaseCover(
                    url = song.coverUrl,
                    modifier = Modifier.size(40.dp),
                    cornerRadius = 4.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    OnlineText(
                        text = "歌曲：" + song.name +
                            if (song.alias.isNotBlank() && !song.name.contains(song.alias))
                                " (" + song.alias + ")"
                            else "",
                        size = 14,
                        lineHeight = 18,
                        weight = androidx.compose.ui.text.font.FontWeight.Medium,
                        color = LocalMusicColors.current.textEmphasis,
                    )
                    Spacer(Modifier.height(2.dp))
                    OnlineText(
                        text = song.artistText.ifBlank { "未知歌手" },
                        size = 11,
                        color = LocalMusicColors.current.textTertiary,
                    )
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(LocalMusicColors.current.dividerSoft.copy(alpha = 0.5f)),
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                SongSheetAction(SongSheetGlyph.Next, "下一首播放") {
                    val playbackBrowser = browser
                    if (playbackBrowser == null) {
                        onToast("播放器未就绪")
                    } else {
                        val item = song.toOnlineMediaItem()
                        if (playbackBrowser.mediaItemCount == 0) {
                            playbackBrowser.setMediaItem(item)
                            playbackBrowser.prepare()
                            playbackBrowser.play()
                        } else {
                            playbackBrowser.addMediaItem(
                                playbackBrowser.currentMediaItemIndex + 1,
                                item,
                            )
                        }
                        onToast("已加入下一首播放")
                    }
                    onDismiss()
                }
                SongSheetAction(
                    SongSheetGlyph.Heart,
                    if (liked) "取消喜欢" else "喜欢",
                    active = liked,
                ) {
                    if (busy) return@SongSheetAction
                    busy = true
                    scope.launch {
                        NeteaseRepository
                            .setSongLiked(song.id, !liked)
                            .onSuccess {
                                onToast(if (liked) "已取消喜欢" else "已加入我喜欢的音乐")
                            }
                            .onFailure { onToast(it.message ?: "操作失败") }
                        busy = false
                        onDismiss()
                    }
                }
                SongSheetAction(SongSheetGlyph.Collect, "收藏到歌单") {
                    pickerVisible = true
                }
                SongSheetAction(SongSheetGlyph.Download, "下载到本地库") {
                    val added = com.smartisan.music.data.online.DownloadManager
                        .enqueue(context, listOf(song))
                    onToast(
                        if (added > 0) {
                            "已加入下载队列，可在「我的-下载」查看进度"
                        } else {
                            "这首歌已下载或已在下载队列中，未重复下载"
                        },
                    )
                    onDismiss()
                }
                SongSheetAction(SongSheetGlyph.Similar, "相似歌曲") {
                    similarVisible = true
                }
                if (onOpenComments != null) {
                    SongSheetAction(
                        SongSheetGlyph.Comment,
                        "评论" + (commentCount?.let { "($it)" } ?: ""),
                    ) {
                        onDismiss()
                        onOpenComments()
                    }
                }
                SongSheetAction(SongSheetGlyph.Share, "分享") {
                    shareCard(
                        context,
                        song.name,
                        song.artistText,
                        song.coverUrl,
                        "https://music.163.com/song?id=" + song.id,
                    )
                    onDismiss()
                }
                SongSheetAction(SongSheetGlyph.Share, "复制链接") {
                    copyShareLink(context, "https://music.163.com/song?id=" + song.id)
                    onDismiss()
                }
                if (onOpenArtist != null) {
                    val artists =
                        song.artistIds.zip(
                            song.artistNames.ifEmpty {
                                song.artistText.split("/").map(String::trim)
                            },
                        ).filter { it.first > 0L && it.second.isNotBlank() }
                    artists.forEach { (artistId, artistName) ->
                        SongSheetAction(
                            SongSheetGlyph.Artist,
                            "歌手：" + artistName,
                        ) {
                            onDismiss()
                            onOpenArtist(artistId, artistName)
                        }
                    }
                }
                if (onOpenAlbum != null && song.albumId > 0L && song.albumName.isNotBlank()) {
                    SongSheetAction(SongSheetGlyph.Album, "专辑：" + song.albumName) {
                        onDismiss()
                        onOpenAlbum(song.albumId, song.albumName)
                    }
                }
                if (removablePlaylistId != null && removablePlaylistId > 0L) {
                    SongSheetAction(SongSheetGlyph.Remove, "从本歌单移除") {
                        if (busy) return@SongSheetAction
                        busy = true
                        scope.launch {
                            NeteaseRepository
                                .updatePlaylistTracks(
                                    removablePlaylistId,
                                    listOf(song.id),
                                    add = false,
                                )
                                .onSuccess { onToast("已从歌单移除") }
                                .onFailure { onToast(it.message ?: "移除失败") }
                            busy = false
                            onDismiss()
                        }
                    }
                }
            }
        }
    }
    if (similarVisible) {
        SimilarSongsDialog(
            song = song,
            onDismiss = {
                similarVisible = false
                onDismiss()
            },
            onToast = onToast,
        )
    }
    if (pickerVisible) {
        NeteasePlaylistPickerDialog(
            songIds = listOf(song.id),
            onDismiss = {
                pickerVisible = false
                onDismiss()
            },
            onToast = onToast,
        )
    }
}

/**
 * 渠道搜索歌曲更多弹层：只能听和下载——只有下一首播放/下载到本地库，
 * 无喜欢、无收藏到歌单、无评论/分享链接等网易入口。
 */
@Composable
internal fun ChannelSongActionSheet(
    song: com.smartisan.music.data.lx.ChannelSong,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val browser = com.smartisan.music.playback.LocalPlaybackBrowser.current
    SmartisanModal(onDismiss = onDismiss, modifier = Modifier.fillMaxWidth(), bottom = true) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(
                    androidx.compose.foundation.shape.RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 16.dp,
                    ),
                )
                .background(LocalMusicColors.current.surfaceCard)
                .navigationBarsPadding()
                .padding(bottom = 8.dp),
        ) {
            Box(
                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 0.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(width = 32.dp, height = 3.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(2.dp))
                        .background(LocalMusicColors.current.dividerSoft),
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NeteaseCover(
                    url = song.coverUrl,
                    modifier = Modifier.size(40.dp),
                    cornerRadius = 4.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    OnlineText(
                        text = "歌曲：" + song.name,
                        size = 14,
                        lineHeight = 18,
                        weight = androidx.compose.ui.text.font.FontWeight.Medium,
                        color = LocalMusicColors.current.textEmphasis,
                    )
                    Spacer(Modifier.height(2.dp))
                    OnlineText(
                        text = song.singer.ifBlank { "未知歌手" },
                        size = 11,
                        color = LocalMusicColors.current.textTertiary,
                    )
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(LocalMusicColors.current.dividerSoft.copy(alpha = 0.5f)),
            )
            SongSheetAction(SongSheetGlyph.Next, "下一首播放") {
                val playbackBrowser = browser
                if (playbackBrowser == null) {
                    onToast("播放器未就绪")
                } else {
                    com.smartisan.music.data.lx.ChannelSongStore
                        .remember(context, listOf(song))
                    val item = song.toMediaItem()
                    if (playbackBrowser.mediaItemCount == 0) {
                        playbackBrowser.setMediaItem(item)
                        playbackBrowser.prepare()
                        playbackBrowser.play()
                    } else {
                        playbackBrowser.addMediaItem(
                            playbackBrowser.currentMediaItemIndex + 1,
                            item,
                        )
                    }
                    onToast("已加入下一首播放")
                }
                onDismiss()
            }
            SongSheetAction(SongSheetGlyph.Download, "下载到本地库") {
                val added = com.smartisan.music.data.online.DownloadManager
                    .enqueueChannel(context, listOf(song))
                onToast(
                    if (added > 0) {
                        "已加入下载队列，可在「我的-下载」查看进度"
                    } else {
                        "这首歌已下载或已在下载队列中，未重复下载"
                    },
                )
                onDismiss()
            }
        }
    }
}

private enum class SongSheetGlyph {
    Download,
    Similar,
    Next,
    Heart,
    Collect,
    Comment,
    Share,
    Artist,
    Album,
    Remove,
}

@Composable
private fun SongSheetAction(
    glyph: SongSheetGlyph,
    label: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val color =
        if (active) LocalMusicColors.current.playingRed
        else LocalMusicColors.current.textPrimary
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = androidx.compose.ui.semantics.Role.Button,
                onClick = com.smartisan.music.ui.components.smartisanClick(onClick),
            )
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SongSheetGlyphIcon(glyph, color, Modifier.size(20.dp))
        Spacer(Modifier.width(16.dp))
        OnlineText(text = label, size = 14, color = color)
    }
}

/** 歌曲菜单图标：24 网格线条图标，描边 1.8/24 与详情页图标同重量。 */
@Composable
private fun SongSheetGlyphIcon(
    glyph: SongSheetGlyph,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier,
) {
    androidx.compose.foundation.Canvas(modifier) {
        val grid = iconGrid()
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            gridLine(grid, x1, y1, x2, y2, color)
        fun polyline(vararg points: Pair<Float, Float>) =
            gridPolyline(grid, points.toList(), color)
        when (glyph) {
            SongSheetGlyph.Download -> {
                line(12f, 4.5f, 12f, 14.5f)
                polyline(7.8f to 10.5f, 12f to 14.7f, 16.2f to 10.5f)
                polyline(4.5f to 15.5f, 4.5f to 19.5f, 19.5f to 19.5f, 19.5f to 15.5f)
            }
            SongSheetGlyph.Similar -> {
                // 三个节点两两相连：相似歌曲的关联感。
                line(7.5f, 8f, 16.5f, 8f)
                line(7.5f, 8f, 12f, 16.5f)
                line(16.5f, 8f, 12f, 16.5f)
                gridCircle(grid, 7.5f, 8f, 3.1f, color)
                gridCircle(grid, 16.5f, 8f, 3.1f, color)
                gridCircle(grid, 12f, 16.5f, 3.1f, color)
            }
            SongSheetGlyph.Next -> {
                gridPath(
                    grid,
                    grid.playPath(left = 3.6f, top = 4.6f, right = 8.6f, bottom = 10.4f),
                    color,
                    filled = true,
                    widthUnits = 1.2f,
                )
                line(11f, 7.5f, 20.6f, 7.5f)
                line(4f, 13f, 20.6f, 13f)
                line(4f, 18.5f, 20.6f, 18.5f)
            }
            SongSheetGlyph.Heart ->
                gridPath(grid, grid.heartPath(), color, widthUnits = 1.65f)
            SongSheetGlyph.Collect -> {
                listOf(6.5f, 12f).forEach { cy ->
                    gridCircle(grid, 5f, cy, 1.6f, color, filled = true)
                    line(9.5f, cy, 20f, cy)
                }
                gridCircle(grid, 5f, 17.5f, 1.6f, color, filled = true)
                line(9.5f, 17.5f, 14f, 17.5f)
                line(18f, 14.8f, 18f, 20.2f)
                line(15.3f, 17.5f, 20.7f, 17.5f)
            }
            SongSheetGlyph.Comment -> {
                val bubble = grid.path {
                    moveTo(7.5f, 5f)
                    lineTo(16.5f, 5f)
                    quadraticTo(20f, 5f, 20f, 8.5f)
                    lineTo(20f, 12.5f)
                    quadraticTo(20f, 16f, 16.5f, 16f)
                    lineTo(12.8f, 16f)
                    lineTo(8f, 20.3f)
                    lineTo(8.4f, 16f)
                    lineTo(7.5f, 16f)
                    quadraticTo(4f, 16f, 4f, 12.5f)
                    lineTo(4f, 8.5f)
                    quadraticTo(4f, 5f, 7.5f, 5f)
                    close()
                }
                gridPath(grid, bubble, color)
            }
            SongSheetGlyph.Share -> {
                line(12f, 15f, 12f, 4.8f)
                polyline(8f to 8.6f, 12f to 4.6f, 16f to 8.6f)
                polyline(5f to 11.5f, 5f to 19f, 19f to 19f, 19f to 11.5f)
            }
            SongSheetGlyph.Artist -> {
                gridCircle(grid, 12f, 8.6f, 4f, color)
                val shoulders = grid.path {
                    moveTo(4.6f, 20f)
                    cubicTo(5.4f, 15.6f, 8.6f, 14f, 12f, 14f)
                    cubicTo(15.4f, 14f, 18.6f, 15.6f, 19.4f, 20f)
                }
                gridPath(grid, shoulders, color)
            }
            SongSheetGlyph.Album -> {
                gridCircle(grid, 12f, 12f, 8.4f, color)
                gridCircle(grid, 12f, 12f, 2f, color, filled = true)
            }
            SongSheetGlyph.Remove -> {
                line(6.5f, 6.5f, 17.5f, 17.5f)
                line(17.5f, 6.5f, 6.5f, 17.5f)
            }
        }
    }
}

/**
 * 选择目标歌单：只列当前登录用户自己创建的歌单（收藏的别人歌单加不进歌），
 * 从歌单详情收藏时排除当前歌单，只给其他歌单。
 * [onPicked] 在选定目标（含新建并加入）后回调，与取消关闭区分。
 */
@Composable
internal fun NeteasePlaylistPickerDialog(
    songIds: List<Long>,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
    excludePlaylistId: Long? = null,
    onPicked: () -> Unit = {},
) {
    var playlists by remember { mutableStateOf<List<NeteasePlaylist>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        NeteaseRepository.userPlaylists()
            .onSuccess { playlists = it }
            .onFailure { error = it.message ?: "歌单加载失败" }
    }

    if (creating) {
        NeteaseCreatePlaylistDialog(
            onDismiss = {
                creating = false
                onDismiss()
            },
            onCreated = { name ->
                creating = false
                scope.launch {
                    // 新建后直接把所选歌曲加入新歌单，不让用户再选一遍。
                    NeteaseRepository.createPlaylist(name)
                        .onSuccess { newId ->
                            if (newId > 0L && songIds.isNotEmpty()) {
                                NeteaseRepository
                                    .updatePlaylistTracks(newId, songIds, add = true)
                                    .onSuccess { onToast("已加入「" + name + "」") }
                                    .onFailure {
                                        onToast(it.message ?: "收藏到歌单失败")
                                    }
                            } else {
                                onToast("已新建歌单：" + name)
                            }
                            onPicked()
                            onDismiss()
                        }
                        .onFailure { onToast(it.message ?: "新建歌单失败") }
                }
            },
        )
        return
    }

    SmartisanModal(onDismiss = onDismiss, modifier = Modifier.fillMaxWidth(), bottom = true) {
        SmartisanMenuTitleBar("选择歌单", onDismiss)
        when {
            error != null -> OnlineStatusMessage(text = error!!)
            playlists == null -> OnlineStatusMessage(text = "正在加载歌单…")
            else -> {
                val userId = NeteaseRepository.session.value.profile?.userId ?: 0L
                val list = playlists!!.filter { playlist ->
                    playlist.id != excludePlaylistId &&
                        if (userId > 0L) {
                            playlist.creatorId == userId
                        } else {
                            !playlist.subscribed
                        }
                }
                LazyColumn(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .background(LocalMusicColors.current.surfaceCard)
                ) {
                    item(key = "create") {
                        OnlineCellRow(
                            coverUrl = null,
                            title = "新建歌单…",
                            subtitle = null,
                            onClick = { creating = true },
                        )
                    }
                    if (list.isEmpty()) {
                        item(key = "empty") {
                            OnlineStatusMessage(
                                text = if (excludePlaylistId != null) {
                                    "还没有其他歌单，可新建歌单"
                                } else {
                                    "还没有歌单"
                                },
                            )
                        }
                    } else {
                        items((list).distinctBy { it.id }, key = { it.id }) { playlist ->
                            OnlineCellRow(
                                coverUrl = playlist.coverUrl,
                                title = playlist.name,
                                subtitle = playlist.trackCount.toString() + " 首",
                                onClick = {
                                    scope.launch {
                                        NeteaseRepository
                                            .updatePlaylistTracks(
                                                playlist.id,
                                                songIds,
                                                add = true,
                                            )
                                            .onSuccess { onToast("已加入「" + playlist.name + "」") }
                                            .onFailure { onToast(it.message ?: "收藏到歌单失败") }
                                    }
                                    onPicked()
                                    onDismiss()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun NeteaseDeletePlaylistDialog(
    playlistName: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    SmartisanDeleteConfirmation(
        title = "删除歌单「" + playlistName + "」？",
        onDismiss = onDismiss,
        onConfirm = onConfirm,
    )
}

/** 新建 / 重命名歌单：直接复用仓库标准改名对话框，样式与本地歌单完全一致。 */
@Composable
internal fun NeteaseCreatePlaylistDialog(
    onDismiss: () -> Unit,
    onCreated: (String) -> Unit,
) {
    PlaylistNameDialogOverlay(
        request = PlaylistNameDialogRequest.Create(initialName = ""),
        onDismiss = onDismiss,
        onConfirm = { _, name -> onCreated(name.trim()) },
    )
}

@Composable
internal fun NeteaseRenamePlaylistDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    PlaylistNameDialogOverlay(
        request =
            PlaylistNameDialogRequest.Rename(
                playlistId = "online",
                initialName = initialName,
            ),
        onDismiss = onDismiss,
        onConfirm = { _, name -> onConfirm(name.trim()) },
    )
}

/** 相似歌曲：simiSong 真实列表，点选整列播放（来源名「相似歌曲」）。播放页更多弹层「推荐」复用。 */
@Composable
internal fun SimilarSongsDialog(
    song: NeteaseSong,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
) {
    var songs by remember(song.id) { mutableStateOf<List<NeteaseSong>?>(null) }
    var failed by remember(song.id) { mutableStateOf(false) }
    val browser = com.smartisan.music.playback.LocalPlaybackBrowser.current
    LaunchedEffect(song.id) {
        NeteaseRepository.similarSongs(song.id)
            .onSuccess { songs = it }
            .onFailure { failed = true }
    }
    SmartisanModal(onDismiss = onDismiss, modifier = Modifier.fillMaxWidth(), bottom = true) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(
                    androidx.compose.foundation.shape.RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 16.dp,
                    ),
                )
                .background(LocalMusicColors.current.surfaceCard)
                .navigationBarsPadding()
                .padding(bottom = 8.dp),
        ) {
            OnlineText(
                text = "与「" + song.name + "」相似的歌曲",
                size = 14,
                weight = androidx.compose.ui.text.font.FontWeight.Bold,
                color = LocalMusicColors.current.textEmphasis,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
            LibraryDivider()
            val current = songs
            when {
                failed -> LibrarySummaryRow(
                    title = "相似歌曲加载失败",
                    subtitle = "请稍后重试",
                    onClick = onDismiss,
                )
                current == null -> LibrarySummaryRow(
                    title = "正在加载…",
                    subtitle = "",
                    onClick = {},
                )
                current.isEmpty() -> LibrarySummaryRow(
                    title = "没有找到相似歌曲",
                    subtitle = "",
                    onClick = onDismiss,
                )
                else -> LazyColumn(Modifier.heightIn(max = 440.dp)) {
                    items((current).distinctBy { "similar-" + it.id }, key = { "similar-" + it.id }) { item ->
                        LibrarySummaryRow(
                            title = item.name,
                            subtitle = item.artistText,
                            onClick = {
                                val playbackBrowser = browser
                                if (playbackBrowser == null) {
                                    onToast("播放器未就绪")
                                } else {
                                    playOnlineSongs(
                                        playbackBrowser,
                                        current,
                                        current.indexOf(item),
                                        0L,
                                        "相似歌曲",
                                    )
                                }
                                onDismiss()
                            },
                        )
                    }
                }
            }
        }
    }
}
