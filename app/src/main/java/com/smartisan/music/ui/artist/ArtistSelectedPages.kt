package com.smartisan.music.ui.artist

import com.smartisan.music.ui.theme.LocalMusicColors

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.smartisan.music.ui.components.DetailCapsuleAction
import com.smartisan.music.ui.components.DetailIcon
import com.smartisan.music.ui.components.DetailIconButton
import com.smartisan.music.ui.components.DetailIconGlyph
import com.smartisan.music.ui.components.DetailMoreMenu
import com.smartisan.music.ui.components.LightStatusBarIcons
import com.smartisan.music.ui.components.SheetPlayAllRow
import com.smartisan.music.ui.components.formatTotalDuration
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.library.SmartisanMediaArtwork
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.smartisan.music.R
import com.smartisan.music.data.settings.ArtistSettings
import com.smartisan.music.playback.LocalPlaybackBrowser
import com.smartisan.music.playback.replaceQueueAndPlay
import com.smartisan.music.playback.replaceQueueAndPlayShuffled
import com.smartisan.music.ui.album.AlbumDetailPage
import com.smartisan.music.ui.album.AlbumSummary
import com.smartisan.music.ui.album.AlbumViewMode
import com.smartisan.music.ui.album.albumDetailArtistText
import com.smartisan.music.ui.album.buildAlbumSummaries
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter
import com.smartisan.music.ui.components.smartisanTextSize
import com.smartisan.music.ui.library.LibraryAlbumEntry
import com.smartisan.music.ui.library.LibraryDivider
import com.smartisan.music.ui.library.LibraryFooter
import com.smartisan.music.ui.online.LocateCurrentFab
import kotlinx.coroutines.launch
import com.smartisan.music.ui.online.locateToListIndex
import com.smartisan.music.ui.library.LibraryIconButton
import com.smartisan.music.ui.library.SmartisanAlbumCollection
import com.smartisan.music.ui.library.SmartisanAlbumTrackRow
import com.smartisan.music.ui.library.libraryTexture
import com.smartisan.music.ui.shell.PageStackTransition
import com.smartisan.music.ui.songs.rememberSongPlaybackState
import java.text.Collator
import java.util.Locale

@Composable
internal fun SelectedArtistPage(
    artist: ArtistSummary,
    albums: List<AlbumSummary>,
    target: ArtistTarget?,
    browser: Player?,
    albumViewMode: AlbumViewMode,
    modifier: Modifier = Modifier,
    onTargetChanged: (ArtistTarget?) -> Unit,
    onRequestAddToPlaylist: (List<MediaItem>) -> Unit,
    onRequestAddToQueue: (List<MediaItem>) -> Unit,
    onTrackMoreClick: (MediaItem) -> Unit,
    artistSettings: ArtistSettings = ArtistSettings(),
    onSearchClick: (() -> Unit)? = null,
) {
    val directAlbumTarget = target as? ArtistTarget.Album
    if (directAlbumTarget != null && !directAlbumTarget.fromArtistAlbums) {
        albums
            .firstOrNull { album -> album.id == directAlbumTarget.albumId }
            ?.let { album ->
                AlbumDetailPage(
                    album = album,
                    onRequestAddToPlaylist = onRequestAddToPlaylist,
                    onRequestAddToQueue = onRequestAddToQueue,
                    onTrackMoreClick = onTrackMoreClick,
                    artistSettings = artistSettings,
                    modifier = modifier,
                )
                return
            }
    }

    val nestedTarget = target?.takeIf { currentTarget ->
        currentTarget.artistId == artist.id && currentTarget !is ArtistTarget.Albums
    }
    val allSongsTitle = stringResource(R.string.artist_all_songs)
    val entries =
        remember(artist, albums, allSongsTitle) {
            buildArtistAlbumEntries(
                artist = artist,
                albums = albums,
                allSongsTitle = allSongsTitle,
            )
        }
    PageStackTransition(
        secondaryKey = nestedTarget,
        modifier = modifier,
        label = "selected artist transition",
        primaryContent = {
            ArtistAlbumsPage(
                artist = artist,
                albums = albums,
                browser = browser,
                onTargetChanged = onTargetChanged,
                onTrackMoreClick = onTrackMoreClick,
                onSearchClick = onSearchClick,
                modifier = Modifier.fillMaxSize(),
            )
        },
        secondaryContent = { detailTarget ->
            when (detailTarget) {
                is ArtistTarget.AllSongs -> {
                    ArtistAllSongsPage(
                        artistName = artist.name,
                        songs = artist.songs,
                        onTrackMoreClick = onTrackMoreClick,
                        artistSettings = artistSettings,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                is ArtistTarget.Album -> {
                    albums
                        .firstOrNull { album -> album.id == detailTarget.albumId }
                        ?.let { album ->
                            AlbumDetailPage(
                                album = album,
                                onRequestAddToPlaylist = onRequestAddToPlaylist,
                                onRequestAddToQueue = onRequestAddToQueue,
                                onTrackMoreClick = onTrackMoreClick,
                                artistSettings = artistSettings,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                }
                is ArtistTarget.Albums -> Unit
            }
        },
    )
}

@Composable
private fun ArtistAlbumsPage(
    artist: ArtistSummary,
    albums: List<AlbumSummary>,
    browser: Player?,
    onTargetChanged: (ArtistTarget?) -> Unit,
    onTrackMoreClick: (MediaItem) -> Unit,
    onSearchClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    LightStatusBarIcons()
    val context = LocalContext.current
    val playback = rememberSongPlaybackState(browser)
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var tab by remember(artist.id) { mutableStateOf(0) }
    var expanded by remember(artist.id) { mutableStateOf(false) }
    val songs = artist.songs
    val visibleSongs = if (expanded) songs else songs.take(10)
    val allSongsTitle = stringResource(R.string.artist_all_songs)
    Box(modifier.fillMaxSize()) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(LocalMusicColors.current.pageBackground),
    ) {
        item(key = "artist-header") {
            Box(Modifier.fillMaxWidth().background(Color(0xFF2A2D33))) {
                SmartisanMediaArtwork(
                    artist.representative,
                    with(density) { 360.dp.roundToPx() },
                    R.drawable.noalbumcover_220,
                    Modifier.matchParentSize().blur(28.dp),
                )
                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.38f),
                                    Color.Black.copy(alpha = 0.72f),
                                ),
                            ),
                        ),
                )
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DetailIconButton(
                            DetailIcon.Back,
                            stringResource(R.string.back),
                            Color.White,
                            onClick = { onTargetChanged(null) },
                        )
                        Spacer(Modifier.weight(1f))
                        if (onSearchClick != null) {
                            DetailIconButton(
                                DetailIcon.Search,
                                stringResource(R.string.tab_local_search),
                                Color.White,
                                onClick = onSearchClick,
                            )
                        }
                        DetailMoreMenu(
                            items = listOf(
                                "分享歌手" to {
                                    // 本地歌手无在线链接，分享真实统计文本。
                                    shareLocalArtistText(context, artist)
                                },
                            ),
                            color = Color.White,
                        )
                    }
                    Spacer(Modifier.height(32.dp))
                    BasicText(
                        artist.name,
                        style = TextStyle(
                            color = Color.White,
                            fontSize = 20.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.Bold,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                    Spacer(Modifier.height(6.dp))
                    BasicText(
                        songs.size.toString() + " 首歌曲 · " + albums.size + " 张专辑",
                        style = TextStyle(
                            color = Color.White.copy(alpha = 0.80f),
                            fontSize = 12.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DetailCapsuleAction(
                            label = "播放全部",
                            icon = DetailIcon.Play,
                            enabled = songs.isNotEmpty(),
                            onClick = { browser.replaceQueueAndPlay(songs, 0) },
                            modifier = Modifier.weight(1f),
                        )
                        DetailCapsuleAction(
                            label = "随机播放",
                            icon = DetailIcon.Shuffle,
                            enabled = songs.isNotEmpty(),
                            onClick = { browser.replaceQueueAndPlayShuffled(songs) },
                            modifier = Modifier.weight(1f),
                        )
                        DetailCapsuleAction(
                            label = allSongsTitle,
                            icon = DetailIcon.ListMusic,
                            onClick = {
                                onTargetChanged(
                                    ArtistTarget.AllSongs(
                                        artistId = artist.id,
                                        artistName = artist.name,
                                        title = allSongsTitle,
                                    ),
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        item(key = "artist-sheet") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .offset(y = (-12).dp)
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    .background(LocalMusicColors.current.pageBackground)
                    .padding(top = 12.dp),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    listOf("音乐", "专辑").forEachIndexed { index, label ->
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
                            BasicText(
                                label,
                                style = TextStyle(
                                    color = if (selected) {
                                        LocalMusicColors.current.textEmphasis
                                    } else {
                                        LocalMusicColors.current.textTertiary
                                    },
                                    fontSize = 14.sp,
                                    fontWeight = if (selected) {
                                        FontWeight.Bold
                                    } else {
                                        FontWeight.Normal
                                    },
                                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                                ),
                                maxLines = 1,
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
        if (tab == 0) {
            item(key = "artist-playall") {
                SheetPlayAllRow(
                    title = "播放全部",
                    meta = songs.size.toString() + "首" +
                        formatTotalDuration(songs.sumOf { it.mediaMetadata.durationMs ?: 0L })
                            .let { if (it.isBlank()) "" else " · " + it },
                    enabled = songs.isNotEmpty(),
                    onPlayAll = { browser.replaceQueueAndPlay(songs, 0) },
                ) {
                    DetailIconButton(
                        DetailIcon.Shuffle,
                        "随机播放",
                        LocalMusicColors.current.textPrimary,
                        onClick = { browser.replaceQueueAndPlayShuffled(songs) },
                        enabled = songs.isNotEmpty(),
                    )
                }
            }
            itemsIndexed(
                visibleSongs,
                key = { index, item -> "artist-song-" + item.mediaId + "-" + index },
            ) { index, item ->
                LocalArtistTrackRow(
                    rank = index + 1,
                    item = item,
                    playing = item.mediaId == playback.mediaId,
                    onClick = { browser.replaceQueueAndPlay(songs, index) },
                    onMoreClick = { onTrackMoreClick(item) },
                )
            }
            if (songs.size > 10) {
                item(key = "artist-expand") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = smartisanClick { expanded = !expanded },
                            )
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            if (expanded) "收起" else "全部歌曲（" + songs.size + " 首）",
                            style = TextStyle(
                                color = LocalMusicColors.current.panelActionText,
                                fontSize = 14.sp,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
        } else {
            if (albums.isEmpty()) {
                item(key = "artist-album-empty") {
                    BasicText(
                        "暂无专辑信息",
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        style = TextStyle(
                            color = LocalMusicColors.current.textTertiary,
                            fontSize = 14.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    )
                }
            } else {
                item(key = "artist-album-cards") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items((albums).distinctBy { "card-" + it.id }, key = { "card-" + it.id }) { album ->
                            Column(
                                Modifier
                                    .width(108.dp)
                                    .clickable(
                                        interactionSource = remember {
                                            MutableInteractionSource()
                                        },
                                        indication = null,
                                        onClick = smartisanClick {
                                            onTargetChanged(
                                                ArtistTarget.Album(
                                                    artistId = artist.id,
                                                    artistName = artist.name,
                                                    albumId = album.id,
                                                    title = album.title,
                                                    fromArtistAlbums = true,
                                                ),
                                            )
                                        },
                                    ),
                            ) {
                                Box(
                                    Modifier
                                        .size(108.dp)
                                        .clip(RoundedCornerShape(6.dp)),
                                ) {
                                    SmartisanMediaArtwork(
                                        album.representative,
                                        with(density) { 108.dp.roundToPx() },
                                        R.drawable.noalbumcover_220,
                                        Modifier.fillMaxSize(),
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                BasicText(
                                    album.title,
                                    style = TextStyle(
                                        color = LocalMusicColors.current.textEmphasis,
                                        fontSize = 12.sp,
                                        lineHeight = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        platformStyle = PlatformTextStyle(
                                            includeFontPadding = true,
                                        ),
                                    ),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                album.year?.let { year ->
                                    BasicText(
                                        year.toString(),
                                        style = TextStyle(
                                            color = LocalMusicColors.current.textTertiary,
                                            fontSize = 11.sp,
                                            platformStyle = PlatformTextStyle(
                                                includeFontPadding = true,
                                            ),
                                        ),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                items((albums).distinctBy { "album-" + it.id }, key = { "album-" + it.id }) { album ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = smartisanClick {
                                    onTargetChanged(
                                        ArtistTarget.Album(
                                            artistId = artist.id,
                                            artistName = artist.name,
                                            albumId = album.id,
                                            title = album.title,
                                            fromArtistAlbums = true,
                                        ),
                                    )
                                },
                            )
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(4.dp)),
                        ) {
                            SmartisanMediaArtwork(
                                album.representative,
                                with(density) { 44.dp.roundToPx() },
                                R.drawable.noalbumcover_120,
                                Modifier.fillMaxSize(),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            BasicText(
                                album.title,
                                style = TextStyle(
                                    color = LocalMusicColors.current.textEmphasis,
                                    fontSize = 14.sp,
                                    lineHeight = 18.sp,
                                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            BasicText(
                                album.trackCount.toString() + " 首" +
                                    (album.year?.let { " · " + it } ?: ""),
                                style = TextStyle(
                                    color = LocalMusicColors.current.textTertiary,
                                    fontSize = 11.sp,
                                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                                ),
                                maxLines = 1,
                            )
                        }
                        BasicText(
                            "›",
                            style = TextStyle(
                                color = LocalMusicColors.current.textTertiary,
                                fontSize = 16.sp,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                        )
                    }
                    LibraryDivider()
                }
            }
        }
        item(key = "artist-bottom") { Spacer(Modifier.height(96.dp)) }
    }
    val currentIndex = songs.indexOfFirst { it.mediaId == playback.mediaId }
    LocateCurrentFab(
        listState = listState,
        targetListIndex = if (tab == 0 && currentIndex >= 0) currentIndex + 3 else null,
        onLocate = {
            if (currentIndex >= 0) {
                expanded = true
                scope.launch {
                    kotlinx.coroutines.delay(80L)
                    scope.locateToListIndex(listState, currentIndex + 3) {}
                }
            }
        },
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 16.dp, bottom = 70.dp),
    )
    }
}

@Composable
private fun LocalArtistTrackRow(
    rank: Int,
    item: MediaItem,
    playing: Boolean,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
) {
    val density = LocalDensity.current
    val red = LocalMusicColors.current.playingRed
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (playing) red.copy(alpha = 0.07f) else Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = smartisanClick(onClick),
            )
            .padding(start = 16.dp, end = 0.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            rank.toString(),
            Modifier.width(22.dp),
            style = TextStyle(
                color = LocalMusicColors.current.textTertiary,
                fontSize = 12.sp,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
            maxLines = 1,
        )
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(4.dp)),
        ) {
            SmartisanMediaArtwork(
                item,
                with(density) { 40.dp.roundToPx() },
                R.drawable.noalbumcover_120,
                Modifier.fillMaxSize(),
            )
            if (playing) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center,
                ) {
                    DetailIconGlyph(DetailIcon.Play, Color.White, Modifier.size(16.dp))
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            BasicText(
                item.mediaMetadata.displayTitle?.toString()
                    ?: item.mediaMetadata.title?.toString()
                    ?: stringResource(R.string.unknown_song_title),
                style = TextStyle(
                    color = if (playing) red else LocalMusicColors.current.textEmphasis,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = if (playing) FontWeight.Bold else FontWeight.Normal,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            BasicText(
                item.mediaMetadata.albumTitle?.toString()?.takeIf(String::isNotBlank)
                    ?: item.mediaMetadata.artist?.toString().orEmpty(),
                style = TextStyle(
                    color = LocalMusicColors.current.textTertiary,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DetailIconButton(
            DetailIcon.MoreVert,
            stringResource(R.string.tab_more),
            LocalMusicColors.current.textTertiary,
            onClick = onMoreClick,
        )
    }
}

private fun shareLocalArtistText(context: Context, artist: ArtistSummary) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(
            Intent.EXTRA_TEXT,
            artist.name + " · " + artist.songs.size + " 首歌曲 · " + artist.albumCount + " 张专辑",
        )
    }
    runCatching { context.startActivity(Intent.createChooser(intent, "分享")) }
}

@Composable
private fun ArtistAllSongsPage(
    artistName: String,
    songs: List<MediaItem>,
    onTrackMoreClick: (MediaItem) -> Unit,
    artistSettings: ArtistSettings,
    modifier: Modifier = Modifier,
) {
    val browser = LocalPlaybackBrowser.current
    val playback = rememberSongPlaybackState()
    val sortedSongs = remember(songs) { songs.sortedWith(artistAllSongsComparator()) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    Box(modifier.fillMaxSize()) {
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().libraryTexture()) {
        item(key = "artist-all-header") {
            ArtistAllSongsHeader(artistName, sortedSongs.isNotEmpty()) {
                browser.replaceQueueAndPlayShuffled(sortedSongs)
            }
        }
        itemsIndexed(sortedSongs, key = { index, item -> "${item.mediaId}:$index" }) { index, item
            ->
            SmartisanAlbumTrackRow(
                item,
                (index + 1).toString(),
                item.albumDetailArtistText(artistSettings),
                showArtist = true,
                playback = playback,
                onClick = { browser.replaceQueueAndPlay(sortedSongs, index) },
                onMoreClick = onTrackMoreClick,
            )
            LibraryDivider()
        }
        item(key = "artist-all-footer") { LibraryFooter(R.plurals.track_count, sortedSongs.size) }
    }
    val currentIndex = sortedSongs.indexOfFirst { it.mediaId == playback.mediaId }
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

@Composable
private fun ArtistAllSongsHeader(artistName: String, enabled: Boolean, onShuffle: () -> Unit) {
    val coverSize = dimensionResource(R.dimen.gridview_item_ccontainer_height)
    Box(Modifier.fillMaxWidth().height(150.dp).libraryTexture(R.drawable.ablum_crosstexture_bg)) {
        Image(
            rememberSmartisanDrawablePainter(R.drawable.noalbumcover_all_songs2),
            null,
            Modifier.align(Alignment.CenterStart)
                .padding(start = dimensionResource(R.dimen.gridview_margin))
                .size(coverSize),
            contentScale = ContentScale.Crop,
        )
        Column(
            Modifier.align(Alignment.CenterStart)
                .padding(
                    start =
                        dimensionResource(R.dimen.gridview_margin) +
                            coverSize +
                            dimensionResource(R.dimen.alum_tile_paddingleft)
                )
        ) {
            BasicText(
                stringResource(R.string.artist_all_songs),
                style =
                    TextStyle(
                        color = LocalMusicColors.current.settingItemTextColor,
                        fontSize = smartisanTextSize(R.dimen.text_size_medium),
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                artistName,
                style =
                    TextStyle(
                        color = LocalMusicColors.current.settingItemTextColor,
                        fontSize = smartisanTextSize(R.dimen.text_size_small),
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        LibraryIconButton(
            R.drawable.btn_album_shuffle3_selector,
            stringResource(R.string.play_shuffle),
            onShuffle,
            Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 6.dp),
            enabled,
        )
        Image(
            rememberSmartisanDrawablePainter(R.drawable.ablum_crosstexture_bg_shadow),
            null,
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(6.dp),
            contentScale = ContentScale.FillBounds,
        )
    }
}

private sealed class ArtistAlbumEntry {
    abstract val stableId: String
    abstract val title: String
    abstract val songs: List<MediaItem>

    val trackCount: Int
        get() = songs.size

    data class AllSongs(
        override val stableId: String,
        override val title: String,
        override val songs: List<MediaItem>,
    ) : ArtistAlbumEntry()

    data class Album(val album: AlbumSummary) : ArtistAlbumEntry() {
        override val stableId: String = album.id
        override val title: String = album.title
        override val songs: List<MediaItem> = album.songs
    }
}

private fun buildArtistAlbumEntries(
    artist: ArtistSummary,
    albums: List<AlbumSummary>,
    allSongsTitle: String,
): List<ArtistAlbumEntry> {
    return listOf(
        ArtistAlbumEntry.AllSongs(
            stableId = "${artist.id}:all",
            title = allSongsTitle,
            songs = artist.songs,
        )
    ) + albums.map { album -> ArtistAlbumEntry.Album(album) }
}

private fun ArtistAlbumEntry.toTarget(
    artist: ArtistSummary,
    allSongsTitle: String,
): ArtistTarget {
    return when (this) {
        is ArtistAlbumEntry.AllSongs ->
            ArtistTarget.AllSongs(
                artistId = artist.id,
                artistName = artist.name,
                title = allSongsTitle,
            )
        is ArtistAlbumEntry.Album ->
            ArtistTarget.Album(
                artistId = artist.id,
                artistName = artist.name,
                albumId = album.id,
                title = album.title,
                fromArtistAlbums = true,
            )
    }
}

internal fun ArtistSummary.albumSummaries(
    context: Context,
    artistSettings: ArtistSettings = ArtistSettings(),
): List<AlbumSummary> {
    return buildAlbumSummaries(
        mediaItems = songs,
        unknownAlbumTitle = context.getString(R.string.unknown_album),
        multipleArtistsTitle = context.getString(R.string.many_artist),
        artistSettings = artistSettings,
    )
}

private fun artistAllSongsComparator(): Comparator<MediaItem> {
    val collator =
        Collator.getInstance(Locale.CHINA).apply {
            strength = Collator.PRIMARY
        }
    return Comparator { left, right ->
        val leftTitle = left.artistAllSongsSortTitle()
        val rightTitle = right.artistAllSongsSortTitle()
        val localized = collator.compare(leftTitle, rightTitle)
        if (localized != 0) {
            localized
        } else {
            leftTitle.lowercase(Locale.ROOT).compareTo(rightTitle.lowercase(Locale.ROOT))
        }
    }
}

private fun MediaItem.artistAllSongsSortTitle(): String {
    return (mediaMetadata.displayTitle ?: mediaMetadata.title)?.toString()?.trim()?.takeIf {
        it.isNotEmpty()
    } ?: mediaId
}
