package com.smartisan.music.ui.playback

import com.smartisan.music.ui.theme.LocalMusicColors

import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.data.online.NeteaseRepository
import com.smartisan.music.data.online.NeteaseSong
import com.smartisan.music.data.online.SongDownloader
import com.smartisan.music.data.settings.AudioSourceSettingsStore
import com.smartisan.music.data.settings.LyricsFontSizeDefaultSp
import com.smartisan.music.data.settings.LyricsFontSizeMaxSp
import com.smartisan.music.data.settings.LyricsFontSizeMinSp
import com.smartisan.music.data.settings.NativeQuality
import com.smartisan.music.data.settings.PlaybackSettings
import com.smartisan.music.data.settings.PlaybackSettingsStore
import com.smartisan.music.ui.components.SmartisanModal
import com.smartisan.music.ui.components.ReferenceSlider
import com.smartisan.music.ui.components.gridCircle
import com.smartisan.music.ui.components.gridLine
import com.smartisan.music.ui.components.gridPath
import com.smartisan.music.ui.components.gridPolyline
import com.smartisan.music.ui.components.gridRoundRect
import com.smartisan.music.ui.components.iconGrid
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.online.NeteasePlaylistPickerDialog
import com.smartisan.music.ui.online.SimilarSongsDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** 更多弹层歌手行：id>0 在线歌手（可关注），id==0 本地歌手（无关注药丸）。 */
internal data class PlaybackMoreArtist(
    val id: Long,
    val name: String,
    /** 真实关注状态：null=拿不到（未登录/接口失败/本地歌），不显示药丸不编状态。 */
    val followed: Boolean?,
)

/**
 * 更多弹层展示模型。所有字段都来自当前曲真实元数据/解析结果：
 * [qualityValue] 是实际播放来源/音质标签（解析链 origins 或本地真实格式），
 * 拿不到为 null，行内只显示「音质」不编档位；[infoRows] 只含拿得到的字段。
 */
internal data class PlaybackMoreSheetModel(
    val title: String,
    val artist: String,
    val cover: ImageBitmap?,
    val isVip: Boolean,
    /** 在线歌真实详情（专辑/下载/相似/收藏到网易歌单用）；本地歌为 null。 */
    val onlineSong: NeteaseSong?,
    val onlineSongId: Long?,
    val albumName: String?,
    val artists: List<PlaybackMoreArtist>,
    val qualityValue: String?,
    /** 在线歌可点开音质选择切设置；本地歌只显示真实格式不可点。 */
    val qualitySelectable: Boolean,
    val infoRows: List<Pair<String, String>>,
    val sleepTimerActive: Boolean,
    val sleepTimerRemainingMs: Long,
    val collectEnabled: Boolean,
    val shareEnabled: Boolean,
    /** 渠道搜索歌曲：只能播放/下载，收藏/百科/歌手/专辑行不显示。 */
    val channelSong: com.smartisan.music.data.lx.ChannelSong? = null,
    /** 当前实际播放倍速（状态持有，点选实时刷新）。 */
    val playbackSpeed: Float = 1f,
)

internal data class PlaybackMoreSheetCallbacks(
    /** 本地歌收藏到本地歌单（在线歌走网易歌单选择，弹层内接线）。 */
    val onCollectToLocalPlaylist: () -> Unit,
    val onShareClick: () -> Unit,
    val onAlbumClick: () -> Unit,
    val onArtistClick: (PlaybackMoreArtist) -> Unit,
    val onFollowToggle: (PlaybackMoreArtist) -> Unit,
    val onAudioFxClick: () -> Unit,
    val onSleepTimerClick: () -> Unit,
    val onPlayNextClick: () -> Unit,
    val onDismissRequest: () -> Unit,
    /** 倍速点选：立即生效并实时刷新显示。 */
    val onPlaybackSpeedSelect: (Float) -> Unit = {},
    /** 百科页「查看N条评论」：打开歌曲评论页。 */
    val onOpenComments: (Long) -> Unit = {},
    /** 百科页相关歌单行：打开歌单详情。 */
    val onOpenPlaylist: (Long, String) -> Unit = { _, _ -> },
    /** 查看歌曲百科：百科页由播放页层渲染，盖在更多面板之上。 */
    val onOpenWiki: () -> Unit = {},
)

/**
 * 播放页右下角「更多」底部弹层（参考图一）：圆角深灰/白底、拖动条、
 * 头部小封面+歌名+VIP 徽标（真实 fee）+歌手；快捷行收藏/下载/分享/推荐
 * （下载、推荐仅在线歌，均为真实功能）；列表行专辑/歌手（逐个+关注红药丸）/
 * 查看歌曲百科/音质/倍速/音效/定时关闭/歌词大小/加入歌单/下一首播放/音量。
 * 无单曲购买/SVIP/装扮/横屏/一起听等假项。遮罩锁定背景，列表独立滚动
 * 不穿透；拖动头部、点遮罩、返回键（播放页 BackHandler）均可关闭。
 */
@Composable
internal fun PlaybackMoreSheet(
    visible: Boolean,
    model: PlaybackMoreSheetModel,
    callbacks: PlaybackMoreSheetCallbacks,
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rendered by remember { mutableStateOf(visible) }
    val fraction = remember { Animatable(0f) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(visible) {
        if (visible) {
            rendered = true
            dragOffsetPx = 0f
        }
        fraction.animateTo(
            if (visible) 1f else 0f,
            tween(300, easing = { 1f - (1f - it) * (1f - it) }),
        )
        if (!visible) rendered = false
    }
    if (!rendered) return

    // 在线详情可能还没拉到：弹层打开时补拉一次，下载/相似/收藏/专辑都认它。
    var song by remember(model.onlineSongId) { mutableStateOf(model.onlineSong) }
    LaunchedEffect(model.onlineSong, model.onlineSongId, visible) {
        if (model.onlineSong != null) {
            song = model.onlineSong
        } else if (visible && model.onlineSongId != null && song == null) {
            song =
                NeteaseRepository.songDetail(listOf(model.onlineSongId))
                    .getOrNull()
                    ?.firstOrNull()
        }
    }
    var similarVisible by remember { mutableStateOf(false) }
    var pickerVisible by remember { mutableStateOf(false) }
    var qualityVisible by remember { mutableStateOf(false) }
    var speedVisible by remember { mutableStateOf(false) }
    var lyricsSizeVisible by remember { mutableStateOf(false) }
    val playbackSettingsStore =
        remember(context) { PlaybackSettingsStore(context.applicationContext) }
    val playbackSettings by playbackSettingsStore.settings
        .collectAsState(initial = PlaybackSettings())

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun collect() {
        if (model.onlineSongId != null) {
            if (song == null) toast("暂未获取到歌曲信息") else pickerVisible = true
        } else {
            callbacks.onCollectToLocalPlaylist()
        }
    }

    fun download() {
        val channel = model.channelSong
        if (channel != null) {
            val added = com.smartisan.music.data.online.DownloadManager
                .enqueueChannel(context, listOf(channel))
            toast(
                if (added > 0) {
                    "已加入下载队列，可在「我的-下载」查看进度"
                } else {
                    "这首歌已下载或已在下载队列中，未重复下载"
                },
            )
            callbacks.onDismissRequest()
            return
        }
        val target = song
        if (target == null) {
            toast("暂未获取到歌曲信息")
            return
        }
        val added = com.smartisan.music.data.online.DownloadManager
            .enqueue(context, listOf(target))
        toast(
            if (added > 0) {
                "已加入下载队列，可在「我的-下载」查看进度"
            } else {
                "这首歌已下载或已在下载队列中，未重复下载"
            },
        )
        callbacks.onDismissRequest()
    }

    val dismissDragThresholdPx = with(LocalDensity.current) { 110.dp.toPx() }
    Box(modifier) {
        Box(
            Modifier.matchParentSize()
                .graphicsLayer { alpha = fraction.value }
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(
                    remember { MutableInteractionSource() },
                    null,
                    onClick = smartisanClick(callbacks.onDismissRequest),
                )
                .semantics { contentDescription = "关闭更多" },
        )
        Column(
            Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(if (model.channelSong != null) 0.62f else 0.86f)
                .graphicsLayer {
                    translationY = size.height * (1f - fraction.value) + dragOffsetPx
                }
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                .background(LocalMusicColors.current.surfaceCard)
                // 空白处点按不穿透到遮罩误关。
                .clickable(remember { MutableInteractionSource() }, null, onClick = {}),
        ) {
            // 头部（拖动条+歌名行+快捷行）整体可下拉关闭，列表区独立滚动。
            Column(
                Modifier.fillMaxWidth()
                    .pointerInput(dismissDragThresholdPx) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dragOffsetPx > dismissDragThresholdPx) {
                                    callbacks.onDismissRequest()
                                } else {
                                    scope.launch {
                                        Animatable(dragOffsetPx).animateTo(0f, tween(180)) {
                                            dragOffsetPx = value
                                        }
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    Animatable(dragOffsetPx).animateTo(0f, tween(180)) {
                                        dragOffsetPx = value
                                    }
                                }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                dragOffsetPx = (dragOffsetPx + dragAmount).coerceAtLeast(0f)
                            },
                        )
                    },
            ) {
                Box(
                    Modifier.fillMaxWidth().padding(top = 9.dp, bottom = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(width = 36.dp, height = 4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(LocalMusicColors.current.dividerSoft),
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(52.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(LocalMusicColors.current.surfaceRaised),
                    ) {
                        model.cover?.let { bitmap ->
                            Image(
                                bitmap = bitmap,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText(
                                model.title,
                                Modifier.weight(1f, fill = false),
                                style =
                                    TextStyle(
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = LocalMusicColors.current.textEmphasis,
                                        platformStyle =
                                            PlatformTextStyle(includeFontPadding = true),
                                    ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (model.isVip) {
                                Spacer(Modifier.width(6.dp))
                                Box(
                                    Modifier.clip(RoundedCornerShape(3.dp))
                                        .background(
                                            LocalMusicColors.current.playingRed
                                                .copy(alpha = 0.12f),
                                        )
                                        .padding(horizontal = 4.dp, vertical = 1.dp),
                                ) {
                                    BasicText(
                                        "VIP",
                                        style =
                                            TextStyle(
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = LocalMusicColors.current.playingRed,
                                                platformStyle =
                                                    PlatformTextStyle(includeFontPadding = true),
                                            ),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        BasicText(
                            model.artist,
                            style =
                                TextStyle(
                                    fontSize = 13.sp,
                                    color = LocalMusicColors.current.textTertiary,
                                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                                ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                // 渠道歌快捷区：下载+下一首播放并排（收藏/分享/推荐隐藏），
                // 不再只剩下载居中孤悬；行列表不再重复这两项。
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    if (model.channelSong == null) {
                        MoreQuickAction(
                            glyph = MoreGlyph.Collect,
                            label = "收藏",
                            enabled = model.collectEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = ::collect,
                        )
                    }
                    if (model.onlineSongId != null || model.channelSong != null) {
                        MoreQuickAction(
                            glyph = MoreGlyph.Download,
                            label = "下载",
                            enabled = true,
                            modifier = Modifier.weight(1f),
                            onClick = ::download,
                        )
                    }
                    if (model.channelSong != null) {
                        MoreQuickAction(
                            glyph = MoreGlyph.Next,
                            label = "下一首播放",
                            enabled = true,
                            modifier = Modifier.weight(1f),
                            onClick = callbacks.onPlayNextClick,
                        )
                    }
                    if (model.channelSong == null) {
                        MoreQuickAction(
                            glyph = MoreGlyph.Share,
                            label = "分享",
                            enabled = model.shareEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = callbacks.onShareClick,
                        )
                    }
                    if (model.onlineSongId != null) {
                        MoreQuickAction(
                            glyph = MoreGlyph.Recommend,
                            label = "推荐",
                            enabled = true,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (song == null) toast("暂未获取到歌曲信息")
                                else similarVisible = true
                            },
                        )
                    }
                }
                Box(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 18.dp)
                        .height(0.5.dp)
                        .background(LocalMusicColors.current.dividerSoft),
                )
            }
            val rows = buildMoreSheetRows(
                model = model,
                callbacks = callbacks,
                onCollect = ::collect,
                onInfoClick = callbacks.onOpenWiki,
                onQualityClick = { qualityVisible = true },
                onSpeedClick = { speedVisible = true },
                lyricsFontSizeSp = playbackSettings.lyricsFontSizeSp,
                onLyricsSizeClick = { lyricsSizeVisible = true },
                onDownload = ::download,
            )
            LazyColumn(
                Modifier.fillMaxWidth()
                    .weight(1f)
                    .nestedScroll(remember { ConsumeOverscrollConnection })
                    .navigationBarsPadding()
                    .padding(bottom = 10.dp),
            ) {
                items((rows).distinctBy { it.key }, key = { it.key }) { row ->
                    MoreSheetRow(row)
                }
                item(key = "volume") {
                    Row(
                        Modifier.fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MoreGlyphIcon(
                            MoreGlyph.Volume,
                            LocalMusicColors.current.textPrimary,
                            Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(16.dp))
                        BasicText(
                            "音量",
                            style = moreRowTextStyle(LocalMusicColors.current.textPrimary),
                            maxLines = 1,
                        )
                        ReferenceSlider(
                            value = volume.coerceIn(0f, 1f),
                            onValueChange = onVolumeChange,
                            modifier = Modifier.weight(1f).padding(start = 18.dp),
                        )
                    }
                }
            }
        }
    }

    if (similarVisible) {
        song?.let { target ->
            SimilarSongsDialog(
                song = target,
                onDismiss = {
                    similarVisible = false
                    callbacks.onDismissRequest()
                },
                onToast = ::toast,
            )
        }
    }
    if (pickerVisible) {
        song?.let { target ->
            NeteasePlaylistPickerDialog(
                songIds = listOf(target.id),
                onDismiss = {
                    pickerVisible = false
                    callbacks.onDismissRequest()
                },
                onToast = ::toast,
            )
        }
    }
    if (qualityVisible) {
        MoreQualityDialog(
            onDismiss = { qualityVisible = false },
            onToast = ::toast,
        )
    }
    if (speedVisible) {
        MoreSpeedDialog(
            currentSpeed = model.playbackSpeed,
            onSelect = callbacks.onPlaybackSpeedSelect,
            onDismiss = { speedVisible = false },
        )
    }
    if (lyricsSizeVisible) {
        MoreLyricsSizeDialog(
            title = model.title,
            artist = model.artist,
            currentSizeSp = playbackSettings.lyricsFontSizeSp,
            onSizeChange = { sizeSp ->
                scope.launch { playbackSettingsStore.setLyricsFontSizeSp(sizeSp) }
            },
            onDismiss = { lyricsSizeVisible = false },
        )
    }

}

/** 列表滚到头尾后把剩余滚动吃掉，绝不链到背景播放页。 */
private object ConsumeOverscrollConnection : NestedScrollConnection {
    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset = available
}

private data class MoreSheetRowData(
    val key: String,
    val glyph: MoreGlyph,
    val label: String,
    val trailing: String? = null,
    val active: Boolean = false,
    val enabled: Boolean = true,
    /** 本地音质行不可点但仍是真实信息展示，不灰掉。 */
    val dimWhenDisabled: Boolean = true,
    val artist: PlaybackMoreArtist? = null,
    val onFollowToggle: ((PlaybackMoreArtist) -> Unit)? = null,
    val onClick: () -> Unit,
)

private fun buildMoreSheetRows(
    model: PlaybackMoreSheetModel,
    callbacks: PlaybackMoreSheetCallbacks,
    onCollect: () -> Unit,
    onInfoClick: () -> Unit,
    onQualityClick: () -> Unit,
    onSpeedClick: () -> Unit,
    lyricsFontSizeSp: Float,
    onLyricsSizeClick: () -> Unit,
    onDownload: () -> Unit = {},
): List<MoreSheetRowData> = buildList {
    if (model.channelSong == null && !model.albumName.isNullOrBlank()) {
        add(
            MoreSheetRowData(
                key = "album",
                glyph = MoreGlyph.Album,
                label = "专辑：" + model.albumName,
                onClick = callbacks.onAlbumClick,
            ),
        )
    }
    (if (model.channelSong == null) model.artists else emptyList()).forEach { artist ->
        add(
            MoreSheetRowData(
                key = "artist-" + artist.id + "-" + artist.name,
                glyph = MoreGlyph.Artist,
                label = "歌手：" + artist.name,
                artist = artist,
                onFollowToggle = callbacks.onFollowToggle,
                onClick = { callbacks.onArtistClick(artist) },
            ),
        )
    }
    if (model.channelSong == null) {
        add(
            MoreSheetRowData(
                key = "info",
                glyph = MoreGlyph.Info,
                label = "查看歌曲百科",
                onClick = onInfoClick,
            ),
        )
    }
    add(
        MoreSheetRowData(
            key = "quality",
            glyph = MoreGlyph.Quality,
            label =
                if (model.qualityValue.isNullOrBlank()) "音质"
                else "音质：" + model.qualityValue,
            trailing = if (model.qualitySelectable) "›" else null,
            enabled = model.qualitySelectable,
            dimWhenDisabled = false,
            onClick = onQualityClick,
        ),
    )
    add(
        MoreSheetRowData(
            key = "speed",
            glyph = MoreGlyph.Speed,
            label = "倍速：" + formatPlaybackSpeed(model.playbackSpeed),
            trailing = "›",
            active = model.playbackSpeed != 1f,
            onClick = onSpeedClick,
        ),
    )
    add(
        MoreSheetRowData(
            key = "audio-fx",
            glyph = MoreGlyph.AudioFx,
            label = "音效",
            onClick = callbacks.onAudioFxClick,
        ),
    )
    add(
        MoreSheetRowData(
            key = "sleep-timer",
            glyph = MoreGlyph.Timer,
            label = "定时关闭",
            trailing =
                if (model.sleepTimerActive) {
                    formatSleepTimerRemaining(model.sleepTimerRemainingMs)
                } else {
                    null
                },
            active = model.sleepTimerActive,
            onClick = callbacks.onSleepTimerClick,
        ),
    )
    add(
        MoreSheetRowData(
            key = "lyrics-size",
            glyph = MoreGlyph.Lyrics,
            label = "歌词大小",
            trailing = formatLyricsFontSize(lyricsFontSizeSp) + " ›",
            // 字号值已在右侧显示，不再整行染红（像异常选中态）；默认/渠道一致。
            active = false,
            onClick = onLyricsSizeClick,
        ),
    )
    if (model.channelSong == null) {
        add(
            MoreSheetRowData(
                key = "add-to-playlist",
                glyph = MoreGlyph.Playlist,
                label = "收藏到歌单",
                enabled = model.collectEnabled,
                onClick = onCollect,
            ),
        )
    }
    if (model.channelSong == null) {
        add(
            MoreSheetRowData(
                key = "play-next",
                glyph = MoreGlyph.Next,
                label = "下一首播放",
                onClick = callbacks.onPlayNextClick,
            ),
        )
    }
}

@Composable
private fun moreRowTextStyle(color: Color): TextStyle =
    TextStyle(
        fontSize = 15.sp,
        color = color,
        platformStyle = PlatformTextStyle(includeFontPadding = true),
    )

@Composable
private fun MoreSheetRow(row: MoreSheetRowData) {
    val color =
        when {
            !row.enabled && row.dimWhenDisabled -> LocalMusicColors.current.textTertiary
            row.active -> LocalMusicColors.current.playingRed
            else -> LocalMusicColors.current.textPrimary
        }
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 54.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = row.enabled,
                role = Role.Button,
                onClick = smartisanClick(row.onClick),
            )
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MoreGlyphIcon(row.glyph, color, Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        BasicText(
            row.label,
            Modifier.weight(1f, fill = false),
            style = moreRowTextStyle(color),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val artist = row.artist
        if (artist?.followed != null && row.onFollowToggle != null) {
            Spacer(Modifier.width(10.dp))
            val followed = artist.followed
            Box(
                Modifier.clip(RoundedCornerShape(13.dp))
                    .background(
                        if (followed) LocalMusicColors.current.surfaceRaised
                        else LocalMusicColors.current.playingRed,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = smartisanClick { row.onFollowToggle(artist) },
                    )
                    .padding(horizontal = 12.dp, vertical = 5.dp)
                    .semantics {
                        contentDescription =
                            if (followed) "已关注" + artist.name + "，点击取消"
                            else "关注" + artist.name
                    },
            ) {
                BasicText(
                    if (followed) "已关注" else "+ 关注",
                    style =
                        TextStyle(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color =
                                if (followed) LocalMusicColors.current.textTertiary
                                else Color.White,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
            }
        }
        if (row.trailing != null) {
            Spacer(Modifier.width(8.dp))
            BasicText(
                row.trailing,
                style =
                    TextStyle(
                        fontSize = if (row.trailing == "›") 18.sp else 13.sp,
                        color = LocalMusicColors.current.textTertiary,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MoreQuickAction(
    glyph: MoreGlyph,
    label: String,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val color =
        if (enabled) LocalMusicColors.current.textPrimary
        else LocalMusicColors.current.textTertiary
    Column(
        modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(vertical = 6.dp)
            .semantics { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MoreGlyphIcon(glyph, color, Modifier.size(27.dp))
        Spacer(Modifier.height(6.dp))
        BasicText(
            label,
            style =
                TextStyle(
                    fontSize = 12.sp,
                    color = color,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
        )
    }
}

internal fun formatPlaybackSpeed(speed: Float): String =
    if (speed == speed.toInt().toFloat()) {
        speed.toInt().toString() + ".0x"
    } else {
        speed.toString() + "x"
    }

/**
 * 倍速选择（从队列底部移入更多弹层）：点选立即生效，
 * 本地 selected 与外层状态双写，勾选与更多行倍速实时刷新，不用退出再进。
 */
@Composable
private fun MoreSpeedDialog(
    currentSpeed: Float,
    onSelect: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember(currentSpeed) { mutableFloatStateOf(currentSpeed) }
    SmartisanModal(onDismiss = onDismiss, modifier = Modifier.fillMaxWidth(), bottom = true) {
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(LocalMusicColors.current.surfaceCard)
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            MoreSubSheetTitle("倍速播放")
            listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { speed ->
                Row(
                    Modifier.fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick =
                                smartisanClick {
                                    selected = speed
                                    onSelect(speed)
                                },
                        )
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        formatPlaybackSpeed(speed),
                        Modifier.weight(1f),
                        style =
                            moreRowTextStyle(
                                if (selected == speed) {
                                    LocalMusicColors.current.playingRed
                                } else {
                                    LocalMusicColors.current.textPrimary
                                },
                            ),
                        maxLines = 1,
                    )
                    if (selected == speed) {
                        Canvas(Modifier.size(20.dp)) {
                            val grid = iconGrid()
                            gridPolyline(
                                grid,
                                listOf(4.5f to 12.5f, 9.5f to 17.5f, 19.5f to 6.5f),
                                Color(0xFFE64040),
                                widthUnits = 1.65f,
                            )
                        }
                    }
                }
            }
        }
    }
}


internal fun formatLyricsFontSize(sizeSp: Float): String =
    if (sizeSp == sizeSp.toInt().toFloat()) {
        sizeSp.toInt().toString()
    } else {
        sizeSp.toString()
    }

/**
 * 歌词大小调节：滑杆上下限 [LyricsFontSizeMinSp]–[LyricsFontSizeMaxSp]sp，
 * 0.5sp 一档；拖动即写入设置，弹层内三行预览（歌手/歌名/示例行）按当前
 * 字号实时变大变小，歌词页在弹层后也同步生效，边调边看。
 */
@Composable
private fun MoreLyricsSizeDialog(
    title: String,
    artist: String,
    currentSizeSp: Float,
    onSizeChange: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var sizeSp by remember(currentSizeSp) {
        mutableFloatStateOf(
            currentSizeSp.coerceIn(LyricsFontSizeMinSp, LyricsFontSizeMaxSp),
        )
    }
    fun applySize(value: Float) {
        val clamped = value.coerceIn(LyricsFontSizeMinSp, LyricsFontSizeMaxSp)
        sizeSp = clamped
        onSizeChange(clamped)
    }
    SmartisanModal(onDismiss = onDismiss, modifier = Modifier.fillMaxWidth(), bottom = true) {
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(LocalMusicColors.current.surfaceCard)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            MoreSubSheetTitle("歌词大小")
            // 预览区：固定高度，字号变化时行距随之增减但弹层不跳动。
            Column(
                Modifier.fillMaxWidth()
                    .height(132.dp)
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BasicText(
                    artist.ifBlank { "上一句歌词" },
                    style =
                        TextStyle(
                            fontSize = sizeSp.sp,
                            color = LocalMusicColors.current.textPrimary
                                .copy(alpha = 0.55f),
                            textAlign = TextAlign.Center,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(10.dp))
                BasicText(
                    title.ifBlank { "当前歌词" },
                    style =
                        TextStyle(
                            fontSize = sizeSp.sp,
                            fontWeight = FontWeight.Medium,
                            color = LocalMusicColors.current.textEmphasis,
                            textAlign = TextAlign.Center,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(10.dp))
                BasicText(
                    "下一句歌词预览",
                    style =
                        TextStyle(
                            fontSize = sizeSp.sp,
                            color = LocalMusicColors.current.textPrimary
                                .copy(alpha = 0.55f),
                            textAlign = TextAlign.Center,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    "A",
                    style =
                        TextStyle(
                            fontSize = 12.sp,
                            color = LocalMusicColors.current.textTertiary,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
                ReferenceSlider(
                    value = sizeSp,
                    onValueChange = ::applySize,
                    valueRange = LyricsFontSizeMinSp..LyricsFontSizeMaxSp,
                    steps =
                        ((LyricsFontSizeMaxSp - LyricsFontSizeMinSp) / 0.5f).toInt() - 1,
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                )
                BasicText(
                    "A",
                    style =
                        TextStyle(
                            fontSize = 20.sp,
                            color = LocalMusicColors.current.textTertiary,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    "恢复默认",
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = smartisanClick { applySize(LyricsFontSizeDefaultSp) },
                    ).padding(vertical = 8.dp, horizontal = 4.dp),
                    style =
                        TextStyle(
                            fontSize = 13.sp,
                            color = LocalMusicColors.current.textTertiary,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
                BasicText(
                    formatLyricsFontSize(sizeSp) + "sp",
                    style =
                        TextStyle(
                            fontSize = 13.sp,
                            color = LocalMusicColors.current.textTertiary,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
            }
        }
    }
}

/** 音质选择：真实切换 AudioSourceSettingsStore 的原生音质设置，下一首解析生效。 */
@Composable
private fun MoreQualityDialog(
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
) {
    val context = LocalContext.current
    val store = remember(context) { AudioSourceSettingsStore(context.applicationContext) }
    var selected by remember { mutableStateOf(store.current().quality) }
    SmartisanModal(onDismiss = onDismiss, modifier = Modifier.fillMaxWidth(), bottom = true) {
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(LocalMusicColors.current.surfaceCard)
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            MoreSubSheetTitle("音质选择")
            NativeQuality.entries.forEach { quality ->
                Row(
                    Modifier.fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick =
                                smartisanClick {
                                    store.setQuality(quality)
                                    selected = quality
                                    onToast("音质已切换为" + quality.label + "，下一首生效")
                                    onDismiss()
                                },
                        )
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        BasicText(
                            quality.label,
                            style =
                                moreRowTextStyle(
                                    if (selected == quality) {
                                        LocalMusicColors.current.playingRed
                                    } else {
                                        LocalMusicColors.current.textPrimary
                                    },
                                ),
                            maxLines = 1,
                        )
                        BasicText(
                            when (quality) {
                                NativeQuality.Standard -> "standard · 128k"
                                NativeQuality.Exhigh -> "exhigh · 320k"
                                NativeQuality.Lossless -> "lossless · FLAC（需会员权限）"
                            },
                            style =
                                TextStyle(
                                    fontSize = 12.sp,
                                    color = LocalMusicColors.current.textTertiary,
                                    platformStyle =
                                        PlatformTextStyle(includeFontPadding = true),
                                ),
                            maxLines = 1,
                        )
                    }
                    if (selected == quality) {
                        Canvas(Modifier.size(20.dp)) {
                            val grid = iconGrid()
                            gridPolyline(
                                grid,
                                listOf(4.5f to 12.5f, 9.5f to 17.5f, 19.5f to 6.5f),
                                Color(0xFFE64040),
                                widthUnits = 1.65f,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MoreSubSheetTitle(title: String) {
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(LocalMusicColors.current.dividerSoft),
            )
        }
        BasicText(
            title,
            Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            style =
                TextStyle(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = LocalMusicColors.current.textEmphasis,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
        )
        Box(
            Modifier.fillMaxWidth()
                .padding(horizontal = 18.dp)
                .height(0.5.dp)
                .background(LocalMusicColors.current.dividerSoft),
        )
    }
}

private enum class MoreGlyph {
    Collect,
    Download,
    Share,
    Recommend,
    Album,
    Artist,
    Info,
    Quality,
    Speed,
    AudioFx,
    Timer,
    Lyrics,
    Playlist,
    Next,
    Volume,
}

/** 更多弹层图标：24 网格细线图标（IconGrid 几何，描边 1.8/24），并排视觉重量一致。 */
@Composable
private fun MoreGlyphIcon(
    glyph: MoreGlyph,
    color: Color,
    modifier: Modifier,
) {
    Canvas(modifier) {
        val grid = iconGrid()
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            gridLine(grid, x1, y1, x2, y2, color)
        fun polyline(vararg points: Pair<Float, Float>) =
            gridPolyline(grid, points.toList(), color)
        when (glyph) {
            MoreGlyph.Collect -> {
                gridRoundRect(grid, 4f, 4.5f, 16f, 15f, 3.5f, color)
                line(12f, 8.5f, 12f, 15.5f)
                line(8.5f, 12f, 15.5f, 12f)
            }
            MoreGlyph.Download -> {
                line(12f, 4.5f, 12f, 14.5f)
                polyline(7.8f to 10.5f, 12f to 14.7f, 16.2f to 10.5f)
                polyline(4.5f to 15.5f, 4.5f to 19.5f, 19.5f to 19.5f, 19.5f to 15.5f)
            }
            MoreGlyph.Share -> {
                line(12f, 15f, 12f, 4.8f)
                polyline(8f to 8.6f, 12f to 4.6f, 16f to 8.6f)
                polyline(5f to 11.5f, 5f to 19f, 19f to 19f, 19f to 11.5f)
            }
            MoreGlyph.Recommend -> {
                // 竖大拇指（参考图推荐图标）。
                val thumb = grid.path {
                    moveTo(7f, 20.5f)
                    lineTo(7f, 10.5f)
                    lineTo(9.8f, 10.5f)
                    cubicTo(10.6f, 7.6f, 11.8f, 4.8f, 13.6f, 3.8f)
                    cubicTo(14.6f, 3.3f, 15.6f, 4f, 15.5f, 5.2f)
                    cubicTo(15.4f, 6.6f, 15f, 8.2f, 14.6f, 9.5f)
                    lineTo(19f, 9.5f)
                    cubicTo(20.2f, 9.5f, 21f, 10.6f, 20.7f, 11.8f)
                    lineTo(19.3f, 18.6f)
                    cubicTo(19f, 19.8f, 18f, 20.5f, 16.7f, 20.5f)
                    close()
                }
                gridPath(grid, thumb, color)
                line(7f, 10.5f, 4f, 10.5f)
                line(4f, 10.5f, 4f, 20.5f)
            }
            MoreGlyph.Album -> {
                gridCircle(grid, 12f, 12f, 8.4f, color)
                gridCircle(grid, 12f, 12f, 2f, color, filled = true)
            }
            MoreGlyph.Artist -> {
                gridCircle(grid, 12f, 8.6f, 4f, color)
                val shoulders = grid.path {
                    moveTo(4.6f, 20f)
                    cubicTo(5.4f, 15.6f, 8.6f, 14f, 12f, 14f)
                    cubicTo(15.4f, 14f, 18.6f, 15.6f, 19.4f, 20f)
                }
                gridPath(grid, shoulders, color)
            }
            MoreGlyph.Info -> {
                gridCircle(grid, 12f, 12f, 8.4f, color)
                gridCircle(grid, 12f, 8f, 1.1f, color, filled = true)
                line(12f, 11.2f, 12f, 16.4f)
            }
            MoreGlyph.Quality -> {
                // 声波圆环：外圈 + 中心点 + 右上弧线。
                gridCircle(grid, 12f, 12f, 4.2f, color)
                gridCircle(grid, 12f, 12f, 1.2f, color, filled = true)
                val arc = grid.path {
                    arcTo(
                        left = 3.6f,
                        top = 3.6f,
                        right = 20.4f,
                        bottom = 20.4f,
                        start = -50f,
                        sweep = 250f,
                    )
                }
                gridPath(grid, arc, color)
            }
            MoreGlyph.Speed -> {
                // 仪表盘：半圆弧 + 指针 + 中心点。
                val arc = grid.path {
                    arcTo(
                        left = 3.6f,
                        top = 6f,
                        right = 20.4f,
                        bottom = 22.8f,
                        start = 180f,
                        sweep = 180f,
                    )
                }
                gridPath(grid, arc, color)
                line(12f, 14.4f, 16.2f, 9.2f)
                gridCircle(grid, 12f, 14.4f, 1.5f, color, filled = true)
                line(4.6f, 19.6f, 19.4f, 19.6f)
            }
            MoreGlyph.AudioFx -> {
                // 三根推子（音效）。
                line(6.5f, 4.5f, 6.5f, 19.5f)
                line(12f, 4.5f, 12f, 19.5f)
                line(17.5f, 4.5f, 17.5f, 19.5f)
                gridCircle(grid, 6.5f, 15f, 2.4f, color, filled = true)
                gridCircle(grid, 12f, 8.5f, 2.4f, color, filled = true)
                gridCircle(grid, 17.5f, 13f, 2.4f, color, filled = true)
            }
            MoreGlyph.Timer -> {
                gridCircle(grid, 12f, 13f, 7.6f, color)
                polyline(12f to 9f, 12f to 13f, 15f to 15f)
                line(9.5f, 3.8f, 14.5f, 3.8f)
            }
            MoreGlyph.Lyrics -> {
                line(5f, 6.5f, 19f, 6.5f)
                line(5f, 12f, 16f, 12f)
                line(5f, 17.5f, 19f, 17.5f)
            }
            MoreGlyph.Playlist -> {
                listOf(6.5f, 12f).forEach { cy ->
                    gridCircle(grid, 5f, cy, 1.6f, color, filled = true)
                    line(9.5f, cy, 20f, cy)
                }
                gridCircle(grid, 5f, 17.5f, 1.6f, color, filled = true)
                line(9.5f, 17.5f, 14f, 17.5f)
                line(18f, 14.8f, 18f, 20.2f)
                line(15.3f, 17.5f, 20.7f, 17.5f)
            }
            MoreGlyph.Next -> {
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
            MoreGlyph.Volume -> {
                val speaker = grid.path {
                    moveTo(4f, 9.5f)
                    lineTo(8f, 9.5f)
                    lineTo(14f, 5f)
                    lineTo(14f, 19f)
                    lineTo(8f, 14.5f)
                    lineTo(4f, 14.5f)
                    close()
                }
                gridPath(grid, speaker, color)
                val wave = grid.path {
                    arcTo(
                        left = 12.5f,
                        top = 7.5f,
                        right = 21f,
                        bottom = 16.5f,
                        start = -55f,
                        sweep = 110f,
                    )
                }
                gridPath(grid, wave, color)
            }
        }
    }
}
