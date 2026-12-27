package com.smartisan.music.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.smartisan.music.R

enum class MusicDestination(
    val route: String,
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val bottomIconRes: Int,
    @param:DrawableRes val overflowIconRes: Int,
    val movable: Boolean = true,
) {
    Playlist(
        route = "playlist",
        labelRes = R.string.tab_play_list,
        bottomIconRes = R.drawable.tabbar_playlist_selector,
        overflowIconRes = R.drawable.morepage_playlist_selector,
    ),
    Artist(
        route = "artist",
        labelRes = R.string.tab_artist,
        bottomIconRes = R.drawable.tabbar_artist_selector,
        overflowIconRes = R.drawable.morepage_artist_selector,
    ),
    Album(
        route = "album",
        labelRes = R.string.tab_album,
        bottomIconRes = R.drawable.tabbar_album_selector,
        overflowIconRes = R.drawable.morepage_album_selector,
    ),
    Songs(
        route = "songs",
        labelRes = R.string.tab_song,
        bottomIconRes = R.drawable.tabbar_song_selector,
        overflowIconRes = R.drawable.morepage_song_selector,
    ),
    Genre(
        route = "genre",
        labelRes = R.string.tab_style,
        bottomIconRes = R.drawable.tabbar_style_selector,
        overflowIconRes = R.drawable.morepage_style_selector,
    ),
    LovedSongs(
        route = "loved_songs",
        labelRes = R.string.collect_music,
        bottomIconRes = R.drawable.tabbar_like_selector,
        overflowIconRes = R.drawable.morepage_like_selector,
    ),
    Folder(
        route = "folder",
        labelRes = R.string.tab_directory,
        bottomIconRes = R.drawable.tabbar_folder_selector,
        overflowIconRes = R.drawable.morepage_folder_selector,
    ),
    Online(
        route = "online",
        labelRes = R.string.tab_home,
        bottomIconRes = R.drawable.tabbar_cloud_music_selector,
        overflowIconRes = R.drawable.morepage_cloud_music_selector,
    ),
    More(
        route = "more",
        labelRes = R.string.tab_mine,
        bottomIconRes = R.drawable.tabbar_more_selector,
        overflowIconRes = R.drawable.tabbar_more_selector,
        movable = false,
    );

    companion object {
        val movableEntries: List<MusicDestination> = entries.filter(MusicDestination::movable)

        /** 固定两栏：首页（在线）/ 我的（本地合并 hub），不再可自定义。 */
        val fixedBottomDestinations: List<MusicDestination> = listOf(Online, More)

        /** 「我的」hub 合并的全部本地目的地，顺序即 hub 列表顺序。 */
        val localHubDestinations: List<MusicDestination> =
            listOf(Playlist, Songs, Album, Artist, Genre, LovedSongs, Folder)

        fun fromRoute(route: String): MusicDestination? = entries.firstOrNull { it.route == route }
    }
}
