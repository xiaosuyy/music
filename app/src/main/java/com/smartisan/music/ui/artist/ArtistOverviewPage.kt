package com.smartisan.music.ui.artist

import com.smartisan.music.ui.theme.LocalMusicColors

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.components.smartisanVerticalScrollbar
import com.smartisan.music.ui.library.LibraryFooter
import com.smartisan.music.ui.library.SmartisanMediaArtwork
import com.smartisan.music.ui.library.libraryTexture
import com.smartisan.music.ui.library.rememberAlbumArtworkLoader
import com.smartisan.music.ui.songs.ScrollOnlyQuickBar
import com.smartisan.music.ui.songs.SongTitleNormalizer
import com.smartisan.music.ui.songs.sectionLetterFromSortKey
import kotlinx.coroutines.launch

/**
 * 本地歌手列表（录屏 0:24-0:26）：圆形头像（代表曲封面）+ 歌手名 +
 * 「N首」，右侧 A-Z 字母索引条滑动定位。无歌手菜单，行尾不放假三点。
 */
@Composable
internal fun ArtistOverviewPage(
    active: Boolean,
    artists: List<ArtistSummary>,
    onArtistSelected: (ArtistSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val loader = rememberAlbumArtworkLoader()
    val avatarPx = with(LocalDensity.current) { 46.dp.roundToPx() }
    val showQuickBar = artists.size > 8
    Box(modifier.fillMaxSize().libraryTexture()) {
        if (active) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().smartisanVerticalScrollbar(listState),
                contentPadding =
                    androidx.compose.foundation.layout.PaddingValues(
                        end = if (showQuickBar) 22.dp else 0.dp,
                    ),
            ) {
                items((artists).distinctBy { artist -> artist.id }, key = { artist -> artist.id }) { artist ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(60.dp)
                            .clickable(
                                interactionSource = androidx.compose.runtime.remember {
                                    MutableInteractionSource()
                                },
                                indication = null,
                                role = Role.Button,
                                onClick = smartisanClick { onArtistSelected(artist) },
                            )
                            .padding(start = 16.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(LocalMusicColors.current.surfaceRaised),
                        ) {
                            SmartisanMediaArtwork(
                                mediaItem = artist.representative,
                                sizePx = avatarPx,
                                fallbackRes = R.drawable.noalbumcover_120,
                                modifier = Modifier.fillMaxSize(),
                                loader = loader,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            BasicText(
                                artist.name,
                                style =
                                    TextStyle(
                                        color = LocalMusicColors.current.textPrimary,
                                        fontSize = 14.5.sp,
                                        platformStyle =
                                            PlatformTextStyle(includeFontPadding = true),
                                    ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(3.dp))
                            BasicText(
                                artist.trackCount.toString() + "首",
                                style =
                                    TextStyle(
                                        color = LocalMusicColors.current.textTertiary,
                                        fontSize = 11.sp,
                                        platformStyle =
                                            PlatformTextStyle(includeFontPadding = true),
                                    ),
                                maxLines = 1,
                            )
                        }
                    }
                }
                item(key = "artist-footer") {
                    LibraryFooter(R.plurals.library_artist_count, artists.size)
                }
            }
            if (showQuickBar) {
                ScrollOnlyQuickBar(
                    listState = listState,
                    onLetter = { letter ->
                        val index = artists.indexOfFirst { artist ->
                            val section =
                                SongTitleNormalizer.normalize(artist.name)
                                    .sectionLetterFromSortKey()
                            // 目标字母无歌手时落到其后第一个字母组（# 在最后）。
                            if (letter == "#") section == "#"
                            else section != "#" && section >= letter
                        }
                        val target = if (index >= 0) index else artists.lastIndex
                        if (target >= 0) scope.launch { if (target < listState.layoutInfo.totalItemsCount) listState.scrollToItem(target) }
                    },
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                )
            }
        }
    }
}
