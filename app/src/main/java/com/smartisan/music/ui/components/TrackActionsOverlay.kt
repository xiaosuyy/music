package com.smartisan.music.ui.components

import com.smartisan.music.ui.theme.LocalMusicColors

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import com.smartisan.music.R
import com.smartisan.music.playback.LocalAudioLibrary
import com.smartisan.music.ui.library.SmartisanMediaArtwork
import com.smartisan.music.ui.library.rememberAlbumArtworkLoader

private enum class LocalMoreGlyph {
    PlayNext,
    Heart,
    AddToPlaylist,
    Album,
    Info,
    Trash,
    OpenWith,
    Back,
}

/**
 * 本地歌曲更多弹层（录屏 0:20）：顶部封面+「歌曲：歌名」+歌手，
 * 列表行图标+文字：下一首播放/喜欢/收藏到歌单/专辑/查看歌曲信息/
 * 删除/用其他应用打开。上传网盘、设为铃声、升级音质无真实实现不放。
 * 删除/用其他应用打开由调用方按来源传 null 隐藏。
 */
@Composable
internal fun LocalTrackMoreSheet(
    item: MediaItem?,
    isFavorite: Boolean,
    onDismissRequest: () -> Unit,
    onPlayNext: (MediaItem) -> Unit,
    onToggleFavorite: (MediaItem) -> Unit,
    onAddToPlaylist: (MediaItem) -> Unit,
    onOpenAlbum: ((MediaItem) -> Unit)?,
    onDelete: ((MediaItem) -> Unit)?,
    onOpenWithOtherApp: ((MediaItem) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var retained by remember { mutableStateOf(item) }
    LaunchedEffect(item) { if (item != null) retained = item }
    val shown = item ?: retained
    var infoOpen by remember { mutableStateOf(false) }
    LaunchedEffect(item) { if (item != null) infoOpen = false }

    SmartisanAnimatedSheet(
        visible = item != null,
        onDismiss = onDismissRequest,
        modifier = modifier,
        scrim = Color.Black.copy(alpha = 0.45f),
        hiddenPanelAlpha = 0.92f,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(LocalMusicColors.current.surfaceCard)
                .navigationBarsPadding()
                .padding(bottom = 10.dp),
        ) {
            if (shown != null) {
                if (infoOpen) {
                    LocalSongInfoContent(shown) { infoOpen = false }
                } else {
                    LocalTrackMoreContent(
                        item = shown,
                        isFavorite = isFavorite,
                        onPlayNext = { onPlayNext(shown) },
                        onToggleFavorite = { onToggleFavorite(shown) },
                        onAddToPlaylist = { onAddToPlaylist(shown) },
                        onOpenAlbum = onOpenAlbum?.let { handler -> { handler(shown) } },
                        onShowInfo = { infoOpen = true },
                        onDelete = onDelete?.let { handler -> { handler(shown) } },
                        onOpenWithOtherApp =
                            onOpenWithOtherApp?.let { handler -> { handler(shown) } },
                    )
                }
            }
        }
    }
}

@Composable
private fun LocalTrackMoreContent(
    item: MediaItem,
    isFavorite: Boolean,
    onPlayNext: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onOpenAlbum: (() -> Unit)?,
    onShowInfo: () -> Unit,
    onDelete: (() -> Unit)?,
    onOpenWithOtherApp: (() -> Unit)?,
) {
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
    val loader = rememberAlbumArtworkLoader()
    val coverPx = with(LocalDensity.current) { 48.dp.roundToPx() }

    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(6.dp))) {
            SmartisanMediaArtwork(
                mediaItem = item,
                sizePx = coverPx,
                fallbackRes = R.drawable.noalbumcover_120,
                modifier = Modifier.size(48.dp),
                loader = loader,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            BasicText(
                "歌曲：" + title,
                style =
                    TextStyle(
                        color = LocalMusicColors.current.textEmphasis,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            BasicText(
                artist,
                style =
                    TextStyle(
                        color = LocalMusicColors.current.textTertiary,
                        fontSize = 12.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    LocalMoreRow(LocalMoreGlyph.PlayNext, "下一首播放", onClick = onPlayNext)
    LocalMoreRow(
        LocalMoreGlyph.Heart,
        if (isFavorite) "取消喜欢" else "喜欢",
        active = isFavorite,
        onClick = onToggleFavorite,
    )
    LocalMoreRow(LocalMoreGlyph.AddToPlaylist, "收藏到歌单", onClick = onAddToPlaylist)
    if (album != null && onOpenAlbum != null) {
        LocalMoreRow(LocalMoreGlyph.Album, "专辑：" + album, onClick = onOpenAlbum)
    }
    LocalMoreRow(LocalMoreGlyph.Info, "查看歌曲信息", onClick = onShowInfo)
    if (onDelete != null) {
        LocalMoreRow(LocalMoreGlyph.Trash, stringResource(R.string.delete), onClick = onDelete)
    }
    if (onOpenWithOtherApp != null) {
        LocalMoreRow(LocalMoreGlyph.OpenWith, "用其他应用打开", onClick = onOpenWithOtherApp)
    }
}

/** 歌曲信息：只列元数据里真实有的字段，缺失不编。 */
@Composable
private fun LocalSongInfoContent(item: MediaItem, onBack: () -> Unit) {
    val metadata = item.mediaMetadata
    val extras = metadata.extras
    val rows =
        buildList {
            add("歌名" to (metadata.displayTitle ?: metadata.title)?.toString())
            add("歌手" to (metadata.artist ?: metadata.subtitle)?.toString())
            add("专辑" to metadata.albumTitle?.toString())
            add("专辑歌手" to metadata.albumArtist?.toString())
            add(
                "时长" to metadata.durationMs?.takeIf { it > 0 }?.let { ms ->
                    val totalSeconds = ms / 1000
                    (totalSeconds / 60).toString() + ":" +
                        (totalSeconds % 60).toString().padStart(2, '0')
                },
            )
            add("音轨" to metadata.trackNumber?.takeIf { it > 0 }?.toString())
            add(
                "年份" to (metadata.releaseYear ?: metadata.recordingYear)
                    ?.takeIf { it > 0 }?.toString(),
            )
            add("格式" to extras?.getString(LocalAudioLibrary.AudioFormatExtraKey))
            add("路径" to extras?.getString(LocalAudioLibrary.RelativePathExtraKey))
        }.filter { !it.second.isNullOrBlank() }
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(999.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = smartisanClick(onBack),
                ),
            contentAlignment = Alignment.Center,
        ) {
            LocalMoreGlyphIcon(
                LocalMoreGlyph.Back,
                LocalMusicColors.current.textPrimary,
                filled = false,
            )
        }
        BasicText(
            stringResource(R.string.song_info),
            style =
                TextStyle(
                    color = LocalMusicColors.current.textEmphasis,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
        )
    }
    rows.forEach { (label, value) ->
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            BasicText(
                label,
                Modifier.width(64.dp),
                style =
                    TextStyle(
                        color = LocalMusicColors.current.textTertiary,
                        fontSize = 13.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
            )
            BasicText(
                value.orEmpty(),
                Modifier.weight(1f),
                style =
                    TextStyle(
                        color = LocalMusicColors.current.textPrimary,
                        fontSize = 13.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
            )
        }
    }
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun LocalMoreRow(
    glyph: LocalMoreGlyph,
    label: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val red = LocalMusicColors.current.playingRed
    Row(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LocalMoreGlyphIcon(
            glyph,
            if (active) red else LocalMusicColors.current.textPrimary,
            filled = active,
        )
        Spacer(Modifier.width(14.dp))
        BasicText(
            label,
            Modifier.weight(1f),
            style =
                TextStyle(
                    color = LocalMusicColors.current.textPrimary,
                    fontSize = 14.5.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 弹层行图标：24 网格线条，描边与详情页图标同重量。 */
@Composable
private fun LocalMoreGlyphIcon(glyph: LocalMoreGlyph, color: Color, filled: Boolean) {
    Canvas(Modifier.size(21.dp)) {
        val grid = iconGrid()
        fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float = IconStrokeUnits) =
            gridLine(grid, x1, y1, x2, y2, color, width)
        fun polyline(vararg points: Pair<Float, Float>, width: Float = IconStrokeUnits) =
            gridPolyline(grid, points.toList(), color, width)
        when (glyph) {
            LocalMoreGlyph.PlayNext -> {
                gridPath(
                    grid,
                    grid.playPath(left = 5f, top = 5.5f, right = 15f, bottom = 18.5f),
                    color,
                    filled = true,
                    widthUnits = 1.4f,
                )
                line(18.5f, 5.5f, 18.5f, 18.5f, width = 2.2f)
            }
            LocalMoreGlyph.Heart ->
                gridPath(grid, grid.heartPath(), color, filled = filled, widthUnits = 1f)
            LocalMoreGlyph.AddToPlaylist -> {
                gridRoundRect(grid, 4f, 5f, 16f, 14f, 3f, color)
                line(12f, 9f, 12f, 15f)
                line(9f, 12f, 15f, 12f)
            }
            LocalMoreGlyph.Album -> {
                gridCircle(grid, 12f, 12f, 8.4f, color)
                gridCircle(grid, 12f, 12f, 2.6f, color)
            }
            LocalMoreGlyph.Info -> {
                gridCircle(grid, 12f, 12f, 8.4f, color)
                line(12f, 11f, 12f, 16.5f, width = 2f)
                gridCircle(grid, 12f, 7.8f, 1.3f, color, filled = true)
            }
            LocalMoreGlyph.Trash -> {
                line(4.5f, 6.5f, 19.5f, 6.5f)
                polyline(9.5f to 6.5f, 9.5f to 4.2f, 14.5f to 4.2f, 14.5f to 6.5f)
                val bin = grid.path {
                    moveTo(6.2f, 6.5f)
                    lineTo(7.2f, 18.6f)
                    quadraticTo(7.4f, 20.2f, 9f, 20.2f)
                    lineTo(15f, 20.2f)
                    quadraticTo(16.6f, 20.2f, 16.8f, 18.6f)
                    lineTo(17.8f, 6.5f)
                }
                gridPath(grid, bin, color)
                line(10.2f, 10f, 10.5f, 16.8f)
                line(13.8f, 10f, 13.5f, 16.8f)
            }
            LocalMoreGlyph.OpenWith -> {
                val folder = grid.path {
                    moveTo(4f, 19f)
                    lineTo(4f, 7f)
                    lineTo(10f, 7f)
                    lineTo(12.4f, 9.8f)
                    lineTo(20f, 9.8f)
                    lineTo(20f, 19f)
                    close()
                }
                gridPath(grid, folder, color)
            }
            LocalMoreGlyph.Back -> {
                polyline(14.5f to 5f, 8f to 12f, 14.5f to 19f, width = 2f)
            }
        }
    }
}
