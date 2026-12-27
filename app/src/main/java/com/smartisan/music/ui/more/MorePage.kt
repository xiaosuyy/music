package com.smartisan.music.ui.more

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.media3.common.MediaItem
import com.smartisan.music.R
import com.smartisan.music.data.favorite.FavoriteSongRecord
import com.smartisan.music.data.genre.GenreTagRepository
import com.smartisan.music.data.library.LibraryExclusions
import com.smartisan.music.data.settings.ArtistSettings
import com.smartisan.music.ui.album.buildAlbumSummaries
import com.smartisan.music.ui.artist.buildArtistSummaries
import com.smartisan.music.ui.folder.buildDirectoryEntries
import com.smartisan.music.ui.folder.filterDirectoryEntriesForDisplay
import com.smartisan.music.ui.genre.buildGenreSummaries
import com.smartisan.music.ui.loved.buildLovedSongEntries
import com.smartisan.music.ui.navigation.MusicDestination

/**
 * 「我的」hub 宿主：只负责真实本地计数与入口分发。设置/抽屉已提升到 shell 层
 * 共用（首页与我的汉堡打开同一抽屉），本地二级页仍由主壳 presentedFromMore 栈呈现。
 *
 * 计数口径与各页一致：可见歌曲 = 资料库减直接隐藏 id；专辑/艺术家用现有
 * buildAlbumSummaries/buildArtistSummaries（未知专辑/艺术家与艺术家分隔符设置
 * 同各页）；我喜欢 = 收藏记录与可见歌曲的交集；文件夹 = 目录条目按非编辑模式
 * 过滤（隐藏目录与无可见歌曲目录不计）；风格 = 异步读取 genre 标签后分组，
 * 加载完成前显示占位而不是假数字；歌单数由 shell 传入。
 */
@Composable
internal fun MorePage(
    active: Boolean,
    destinations: List<MusicDestination>,
    mediaItems: List<MediaItem>,
    favoriteRecords: List<FavoriteSongRecord>,
    playlistCount: Int,
    hiddenMediaIds: Set<String>,
    libraryExclusions: LibraryExclusions,
    libraryLoaded: Boolean,
    artistSettings: ArtistSettings,
    onDestinationSelected: (MusicDestination) -> Unit,
    onMenuClick: () -> Unit,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val visibleSongs =
        remember(mediaItems, hiddenMediaIds) {
            mediaItems.filterNot { it.mediaId in hiddenMediaIds }
        }
    val unknownAlbumTitle = stringResource(R.string.unknown_album)
    val unknownArtistTitle = stringResource(R.string.unknown_artist)
    val multipleArtistsTitle = stringResource(R.string.many_artist)
    val unknownGenreTitle = stringResource(R.string.unknown_style)
    val albumCount =
        remember(visibleSongs, unknownAlbumTitle, multipleArtistsTitle, artistSettings) {
            buildAlbumSummaries(
                mediaItems = visibleSongs,
                unknownAlbumTitle = unknownAlbumTitle,
                multipleArtistsTitle = multipleArtistsTitle,
                artistSettings = artistSettings,
            ).size
        }
    val artistCount =
        remember(visibleSongs, unknownArtistTitle, unknownAlbumTitle, artistSettings) {
            buildArtistSummaries(
                mediaItems = visibleSongs,
                unknownArtistTitle = unknownArtistTitle,
                unknownAlbumTitle = unknownAlbumTitle,
                artistSettings = artistSettings,
            ).size
        }
    val lovedCount =
        remember(favoriteRecords, visibleSongs) {
            buildLovedSongEntries(favoriteRecords, visibleSongs).size
        }
    val folderCount =
        remember(mediaItems, libraryExclusions) {
            filterDirectoryEntriesForDisplay(
                entries =
                    buildDirectoryEntries(
                        mediaItems = mediaItems,
                        exclusions = libraryExclusions,
                        storageLabel = "Phone Storage",
                    ),
                editMode = false,
            ).size
        }
    val genreRepository =
        remember(context.applicationContext) { GenreTagRepository(context.applicationContext) }
    var genreCount by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(active, libraryLoaded, visibleSongs) {
        if (!active || !libraryLoaded) {
            genreCount = null
            return@LaunchedEffect
        }
        genreCount = null
        val genreMap = genreRepository.loadGenres(visibleSongs)
        genreCount =
            buildGenreSummaries(
                mediaItems = visibleSongs,
                genreMap = genreMap,
                unknownGenreTitle = unknownGenreTitle,
            ).size
    }
    val counts =
        mapOf<MusicDestination, Int?>(
            MusicDestination.Playlist to playlistCount,
            MusicDestination.Songs to visibleSongs.size,
            MusicDestination.Album to albumCount,
            MusicDestination.Artist to artistCount,
            MusicDestination.Genre to genreCount,
            MusicDestination.LovedSongs to lovedCount,
            MusicDestination.Folder to folderCount,
        )
    Box(modifier = modifier.fillMaxSize()) {
        SmartisanMoreRootPage(
            active = active,
            destinations = destinations,
            counts = counts,
            libraryLoaded = libraryLoaded,
            onDestinationSelected = onDestinationSelected,
            onMenuClick = onMenuClick,
            onSearchClick = onSearchClick,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
