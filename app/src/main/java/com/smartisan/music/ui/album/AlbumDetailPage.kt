package com.smartisan.music.ui.album

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.media3.common.MediaItem
import com.smartisan.music.R
import com.smartisan.music.data.settings.ArtistSettings
import com.smartisan.music.playback.LocalPlaybackBrowser
import com.smartisan.music.playback.replaceQueueAndPlay
import com.smartisan.music.playback.replaceQueueAndPlayShuffled
import com.smartisan.music.ui.artist.artistNormalizedKey
import com.smartisan.music.ui.artist.toArtistDisplayNames
import com.smartisan.music.ui.artwork.AlbumArtworkBrowserState
import com.smartisan.music.ui.artwork.LocalAlbumArtworkBrowser
import com.smartisan.music.ui.components.DetailCapsuleAction
import com.smartisan.music.ui.components.DetailIcon
import com.smartisan.music.ui.components.DetailIconButton
import com.smartisan.music.ui.components.DetailIconGlyph
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.library.SmartisanAlbumArtwork
import com.smartisan.music.ui.library.libraryDuration
import com.smartisan.music.ui.library.rememberAlbumArtworkLoader
import com.smartisan.music.ui.online.LocateCurrentFab
import com.smartisan.music.ui.online.locateToListIndex
import com.smartisan.music.ui.songs.SongPlaybackState
import com.smartisan.music.ui.songs.rememberSongPlaybackState
import com.smartisan.music.ui.theme.LocalMusicColors

/**
 * 本地专辑详情（新风格，与在线歌单/专辑详情同构）：
 * 大封面居中 + 标题/歌手/年份居中 + 胶囊动作，下方圆角列表卡，
 * 播放全部行与本地单曲页同款（红圆播放 + 播放全部 + (N)），
 * 歌曲行无分割线、深浅色语义色。封面点开大图、定位钮保留。
 */
@Composable
internal fun AlbumDetailPage(
    album: AlbumSummary,
    onRequestAddToPlaylist: (List<MediaItem>) -> Unit,
    onRequestAddToQueue: (List<MediaItem>) -> Unit,
    onTrackMoreClick: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
    artistSettings: ArtistSettings = ArtistSettings(),
) {
    val browser = LocalPlaybackBrowser.current
    val playback = rememberSongPlaybackState()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val artworkBrowser = LocalAlbumArtworkBrowser.current
    val artworkOwner = remember(album.id) { Any() }
    var coverVisible by remember(album.id) { mutableStateOf(true) }
    DisposableEffect(artworkBrowser, artworkOwner) {
        onDispose { artworkBrowser.removeOwner(artworkOwner) }
    }
    val showArtists =
        remember(album.songs, artistSettings) { album.songs.hasMultipleArtists(artistSettings) }
    val colors = LocalMusicColors.current
    // 新风格背景：封面主题色整幅，列表区随顶部背景色（同在线歌单）。
    val themeColor = rememberAlbumThemeColor(album)
    val bgTopTarget = when {
        themeColor == null -> colors.pageBackground
        colors.isDark -> themeColor.mixWith(Color.Black, 0.52f)
        else -> themeColor.mixWith(Color.White, 0.62f)
    }
    val bgTop by androidx.compose.animation.animateColorAsState(
        bgTopTarget,
        androidx.compose.animation.core.tween(400),
        label = "local album theme bg",
    )
    Box(modifier.fillMaxSize().background(bgTop)) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            item(key = "album-header") {
                AlbumDetailHeader(
                    album = album,
                    coverVisible = coverVisible,
                    onCoverClick = { bounds ->
                        artworkBrowser.open(
                            artworkOwner,
                            AlbumArtworkBrowserState(album, bounds) { coverVisible = it },
                        )
                    },
                    onShuffle = { browser.replaceQueueAndPlayShuffled(album.songs) },
                    onAddToPlaylist = { onRequestAddToPlaylist(album.songs) },
                    onAddToQueue = { onRequestAddToQueue(album.songs) },
                )
            }
            item(key = "album-sheet") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                        .background(bgTop)
                        .padding(top = 4.dp),
                ) {
                    AlbumPlayAllRow(
                        count = album.songs.size,
                        enabled = album.songs.isNotEmpty(),
                        onPlayAll = { browser.replaceQueueAndPlay(album.songs) },
                        onShuffle = { browser.replaceQueueAndPlayShuffled(album.songs) },
                    )
                }
            }
            itemsIndexed(album.songs, key = { index, item -> "${item.mediaId}:$index" }) {
                index,
                item ->
                AlbumTrackRow(
                    item = item,
                    playback = playback,
                    trackNumber = item.displayTrackNumber(),
                    showArtist = showArtists,
                    artist = item.albumDetailArtistText(artistSettings),
                    onClick = { browser.replaceQueueAndPlay(album.songs, index) },
                    onMoreClick = { onTrackMoreClick(item) },
                )
            }
            item(key = "album-track-footer") {
                Box(
                    Modifier.fillMaxWidth().background(bgTop)
                        .padding(vertical = 18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        "共 " + album.songs.size + " 首",
                        style = TextStyle(
                            color = colors.textTertiary,
                            fontSize = 12.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    )
                }
                Spacer(
                    Modifier.fillMaxWidth().height(72.dp).background(bgTop),
                )
            }
        }
        val currentIndex = album.songs.indexOfFirst { it.mediaId == playback.mediaId }
        LocateCurrentFab(
            listState = listState,
            targetListIndex = currentIndex.takeIf { it >= 0 }?.plus(2),
            onLocate = {
                if (currentIndex >= 0) {
                    scope.locateToListIndex(listState, currentIndex + 2) {}
                }
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 70.dp),
        )
    }
}

@Composable
private fun AlbumDetailHeader(
    album: AlbumSummary,
    coverVisible: Boolean,
    onCoverClick: (Rect) -> Unit,
    onShuffle: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onAddToQueue: () -> Unit,
) {
    val colors = LocalMusicColors.current
    val loader = rememberAlbumArtworkLoader()
    val coverSize = (LocalConfiguration.current.screenWidthDp * 0.42f).dp
    val coverPx = with(LocalDensity.current) { coverSize.roundToPx() }
    val enabled = album.songs.isNotEmpty()
    var sourceBounds by remember { mutableStateOf<Rect?>(null) }
    Column(
        Modifier.fillMaxWidth().padding(bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(18.dp))
        Box(
            Modifier
                .size(coverSize)
                .shadow(12.dp, RoundedCornerShape(10.dp))
                .clip(RoundedCornerShape(10.dp))
                .clickable(
                    remember { MutableInteractionSource() },
                    null,
                    onClick = smartisanClick { sourceBounds?.let(onCoverClick) },
                ),
        ) {
            SmartisanAlbumArtwork(
                album,
                coverPx,
                R.drawable.noalbumcover_220,
                Modifier.fillMaxSize()
                    .graphicsLayer { alpha = if (coverVisible) 1f else 0f }
                    .onGloballyPositioned {
                        sourceBounds = Rect(it.positionOnScreen(), it.size.toSize())
                    },
                loader,
                contentScale = ContentScale.Crop,
            )
        }
        Spacer(Modifier.height(22.dp))
        BasicText(
            album.title,
            Modifier.padding(horizontal = 32.dp),
            style = TextStyle(
                color = colors.textEmphasis,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (album.artist.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            BasicText(
                album.artist,
                Modifier.padding(horizontal = 32.dp),
                style = TextStyle(
                    color = colors.textPrimary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val meta = listOfNotNull(
            album.year?.toString(),
            album.songs.size.toString() + " 首",
            album.durationMs.takeIf { it > 0 }?.let { libraryDuration(it) },
        ).joinToString(" · ")
        Spacer(Modifier.height(5.dp))
        BasicText(
            meta,
            style = TextStyle(
                color = colors.textTertiary,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
            maxLines = 1,
        )
        Spacer(Modifier.height(18.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DetailCapsuleAction(
                label = "收藏到歌单",
                icon = DetailIcon.Collect,
                onClick = onAddToPlaylist,
                modifier = Modifier.weight(1f),
                enabled = enabled,
                lightSurface = !colors.isDark,
            )
            DetailCapsuleAction(
                label = "加入队列",
                icon = DetailIcon.ListMusic,
                onClick = onAddToQueue,
                modifier = Modifier.weight(1f),
                enabled = enabled,
                lightSurface = !colors.isDark,
            )
            DetailCapsuleAction(
                label = "随机播放",
                icon = DetailIcon.Shuffle,
                onClick = onShuffle,
                modifier = Modifier.weight(1f),
                enabled = enabled,
                lightSurface = !colors.isDark,
            )
        }
    }
}

/** 播放全部行：与本地单曲页同款（48dp、红圆 26dp、播放全部 16sp 粗、(N) 灰）。 */
@Composable
private fun AlbumPlayAllRow(
    count: Int,
    enabled: Boolean,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
) {
    val colors = LocalMusicColors.current
    Row(
        Modifier.fillMaxWidth().height(48.dp).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).fillMaxHeight()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = smartisanClick(onPlayAll),
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(26.dp).clip(CircleShape)
                    .background(colors.playingRed.copy(alpha = if (enabled) 1f else 0.35f)),
                contentAlignment = Alignment.Center,
            ) {
                DetailIconGlyph(DetailIcon.Play, Color.White, Modifier.size(14.dp))
            }
            Spacer(Modifier.width(10.dp))
            BasicText(
                "播放全部",
                style = TextStyle(
                    color = colors.textEmphasis,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                maxLines = 1,
            )
            Spacer(Modifier.width(6.dp))
            BasicText(
                "($count)",
                style = TextStyle(
                    color = colors.textTertiary,
                    fontSize = 13.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                maxLines = 1,
            )
        }
        DetailIconButton(
            DetailIcon.Shuffle,
            "随机播放",
            colors.textPrimary,
            onClick = onShuffle,
            enabled = enabled,
        )
    }
}

@Composable
private fun AlbumTrackRow(
    item: MediaItem,
    playback: SongPlaybackState,
    trackNumber: String,
    showArtist: Boolean,
    artist: String,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
) {
    val colors = LocalMusicColors.current
    val metadata = item.mediaMetadata
    val current = item.mediaId == playback.mediaId
    Row(
        Modifier.fillMaxWidth().height(56.dp)
            .clickable(
                remember { MutableInteractionSource() },
                null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(start = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            trackNumber,
            Modifier.width(36.dp),
            style = TextStyle(
                color = if (current) colors.playingRed else colors.textTertiary,
                fontSize = 14.sp,
                fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                textAlign = TextAlign.Center,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
            maxLines = 1,
        )
        Column(Modifier.weight(1f).padding(start = 6.dp, end = 8.dp)) {
            BasicText(
                (metadata.displayTitle ?: metadata.title)?.toString().orEmpty(),
                style = TextStyle(
                    color = if (current) colors.playingRed else colors.textEmphasis,
                    fontSize = 15.sp,
                    fontWeight = if (current) FontWeight.Medium else FontWeight.Normal,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (showArtist && artist.isNotBlank()) {
                BasicText(
                    artist,
                    style = TextStyle(
                        color = colors.textTertiary,
                        fontSize = 12.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        BasicText(
            metadata.durationMs?.let(::libraryDuration).orEmpty(),
            style = TextStyle(
                color = colors.textTertiary,
                fontSize = 12.sp,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
            maxLines = 1,
        )
        DetailIconButton(
            DetailIcon.MoreVert,
            "更多",
            colors.textTertiary,
            onClick = onMoreClick,
        )
    }
}

private fun List<MediaItem>.hasMultipleArtists(artistSettings: ArtistSettings): Boolean =
    flatMap { it.mediaMetadata.artist.toArtistDisplayNames(artistSettings, "") }
        .filter(String::isNotBlank)
        .distinctBy { it.artistNormalizedKey() }
        .size > 1

internal fun MediaItem.albumDetailArtistText(artistSettings: ArtistSettings): String =
    mediaMetadata.artist
        .toArtistDisplayNames(artistSettings, "")
        .filter(String::isNotBlank)
        .joinToString(" / ")
        .takeIf(String::isNotBlank)
        ?: mediaMetadata.albumArtist?.toString()?.trim()?.takeIf(String::isNotEmpty)
        ?: ""

private fun Color.mixWith(other: Color, fraction: Float): Color = Color(
    red = red + (other.red - red) * fraction,
    green = green + (other.green - green) * fraction,
    blue = blue + (other.blue - blue) * fraction,
    alpha = 1f,
)

/** 本地封面主题色：采样封面平均色（偏饱和像素加权），无封面返回 null。 */
@Composable
private fun rememberAlbumThemeColor(album: AlbumSummary): Color? {
    val loader = rememberAlbumArtworkLoader()
    val bitmap by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(
        initialValue = loader.cached(album),
        album,
    ) {
        value = loader.load(album, 96)
    }
    return androidx.compose.runtime.remember(bitmap) {
        val image = bitmap ?: return@remember null
        runCatching {
            var r = 0.0
            var g = 0.0
            var b = 0.0
            var weight = 0.0
            val stepX = maxOf(1, image.width / 24)
            val stepY = maxOf(1, image.height / 24)
            var y = 0
            while (y < image.height) {
                var x = 0
                while (x < image.width) {
                    val pixel = image.getPixel(x, y)
                    val pr = android.graphics.Color.red(pixel) / 255.0
                    val pg = android.graphics.Color.green(pixel) / 255.0
                    val pb = android.graphics.Color.blue(pixel) / 255.0
                    val saturation =
                        maxOf(pr, pg, pb) - minOf(pr, pg, pb)
                    val w = 0.25 + saturation * 2.0
                    r += pr * w
                    g += pg * w
                    b += pb * w
                    weight += w
                    x += stepX
                }
                y += stepY
            }
            if (weight <= 0.0) {
                null
            } else {
                Color(
                    red = (r / weight).toFloat(),
                    green = (g / weight).toFloat(),
                    blue = (b / weight).toFloat(),
                )
            }
        }.getOrNull()
    }
}
