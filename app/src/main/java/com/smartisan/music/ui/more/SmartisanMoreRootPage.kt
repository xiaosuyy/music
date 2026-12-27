package com.smartisan.music.ui.more

import com.smartisan.music.ui.theme.LocalMusicColors

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.ui.components.MenuButton
import com.smartisan.music.ui.components.SearchIconButton
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.navigation.MusicDestination
import com.smartisan.music.ui.online.OnlineVinylDisc

/**
 * 「我的」hub：本地音乐合并页。版式参考图二（沉浸式深色头部、左上汉堡、
 * 快捷卡、圆角内容区），内容全部是真实本地库计数与入口，不仿造账号/VIP 数据。
 * [counts] 为各目的地真实数量，null 表示仍在统计（如风格标签异步加载）。
 */
@Composable
internal fun SmartisanMoreRootPage(
    active: Boolean,
    destinations: List<MusicDestination>,
    counts: Map<MusicDestination, Int?> = emptyMap(),
    libraryLoaded: Boolean = true,
    onDestinationSelected: (MusicDestination) -> Unit,
    onMenuClick: () -> Unit,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    if (!active && !LocalInspectionMode.current) {
        Box(modifier = modifier.fillMaxSize())
        return
    }
    val dark = LocalMusicColors.current.isDark
    val headerTop = if (dark) Color(0xFF171A21) else Color(0xFF2B3242)
    val headerBottom = if (dark) Color(0xFF0E1014) else Color(0xFF171B24)
    val songCount = counts[MusicDestination.Songs]
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().background(headerBottom),
        contentPadding = PaddingValues(bottom = 0.dp),
    ) {
        item(key = "hub-header") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(headerTop, headerBottom)))
                    .padding(
                        top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 4.dp,
                        start = 8.dp,
                        end = 8.dp,
                        bottom = 18.dp,
                    )
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    MenuButton(color = Color.White, onClick = onMenuClick)
                    Spacer(Modifier.weight(1f))
                    SearchIconButton(
                        color = Color.White,
                        description = stringResource(R.string.tab_local_search),
                        onClick = onSearchClick,
                    )
                }
                Column(
                    Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    OnlineVinylDisc(Modifier.size(92.dp).clip(CircleShape))
                    Spacer(Modifier.height(12.dp))
                    BasicText(
                        stringResource(R.string.mine_music),
                        style =
                            TextStyle(
                                color = Color.White,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(5.dp))
                    BasicText(
                        text =
                            when {
                                !libraryLoaded -> stringResource(R.string.mine_local_library)
                                songCount == null -> stringResource(R.string.mine_local_library)
                                songCount == 0 -> stringResource(R.string.mine_empty_library)
                                else ->
                                    stringResource(R.string.mine_local_library) +
                                        " · " +
                                        pluralStringResource(
                                            R.plurals.hub_songs_count,
                                            songCount,
                                            songCount,
                                        )
                            },
                        style =
                            TextStyle(
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                }
                Spacer(Modifier.height(18.dp))
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    HubStat(counts[MusicDestination.Songs], stringResource(R.string.tab_song))
                    HubStat(counts[MusicDestination.Album], stringResource(R.string.tab_album))
                    HubStat(counts[MusicDestination.Artist], stringResource(R.string.tab_artist))
                    HubStat(
                        counts[MusicDestination.Playlist],
                        stringResource(R.string.tab_play_list),
                    )
                }
                Spacer(Modifier.height(16.dp))
                val quick =
                    listOf(
                        MusicDestination.Songs to R.string.tab_song,
                        MusicDestination.LovedSongs to R.string.mine_liked_short,
                        MusicDestination.Playlist to R.string.tab_play_list,
                        MusicDestination.Folder to R.string.tab_directory,
                    ).filter { (destination, _) -> destination in destinations }
                if (quick.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        quick.forEach { (destination, labelRes) ->
                            Column(
                                Modifier
                                    .weight(1f)
                                    .heightIn(min = 58.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.13f))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Button,
                                        onClick = smartisanClick {
                                            onDestinationSelected(destination)
                                        },
                                    )
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Image(
                                    painter =
                                        rememberSmartisanDrawablePainter(
                                            destination.overflowIconRes
                                        ),
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(Modifier.height(5.dp))
                                BasicText(
                                    stringResource(labelRes),
                                    style =
                                        TextStyle(
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            textAlign = TextAlign.Center,
                                            platformStyle =
                                                PlatformTextStyle(includeFontPadding = true),
                                        ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
        item(key = "hub-sheet") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .background(LocalMusicColors.current.pageBackground)
                    .padding(top = 10.dp, bottom = 28.dp)
            ) {
                if (libraryLoaded && songCount == 0) {
                    BasicText(
                        stringResource(R.string.mine_empty_library),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                        style =
                            TextStyle(
                                color = LocalMusicColors.current.textTertiary,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                    )
                }
                destinations.forEachIndexed { index, destination ->
                    HubDestinationRow(
                        destination = destination,
                        countText = hubCountText(destination, counts[destination]),
                        showDivider = index != destinations.lastIndex,
                        onClick = { onDestinationSelected(destination) },
                    )
                }
            }
        }
    }
}

@Composable
private fun HubStat(count: Int?, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BasicText(
            count?.toString() ?: "…",
            style =
                TextStyle(
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        BasicText(
            label,
            style =
                TextStyle(
                    color = Color.White.copy(alpha = 0.66f),
                    fontSize = 12.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun hubCountText(destination: MusicDestination, count: Int?): String {
    if (count == null) return "…"
    val plurals =
        when (destination) {
            MusicDestination.Playlist -> R.plurals.hub_playlists_count
            MusicDestination.Songs -> R.plurals.hub_songs_count
            MusicDestination.Album -> R.plurals.hub_albums_count
            MusicDestination.Artist -> R.plurals.hub_artists_count
            MusicDestination.Genre -> R.plurals.hub_genres_count
            MusicDestination.LovedSongs -> R.plurals.hub_loved_count
            MusicDestination.Folder -> R.plurals.hub_folders_count
            else -> R.plurals.hub_songs_count
        }
    return pluralStringResource(plurals, count, count)
}

@Composable
private fun HubDestinationRow(
    destination: MusicDestination,
    countText: String,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = smartisanClick(onClick),
                )
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(LocalMusicColors.current.surfaceRaised),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = rememberSmartisanDrawablePainter(destination.overflowIconRes),
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                )
            }
            Spacer(Modifier.size(14.dp))
            BasicText(
                stringResource(destination.labelRes),
                modifier = Modifier.weight(1f),
                style =
                    TextStyle(
                        color = LocalMusicColors.current.textPrimary,
                        fontSize = 16.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                countText,
                style =
                    TextStyle(
                        color = LocalMusicColors.current.textTertiary,
                        fontSize = 13.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
            )
            Spacer(Modifier.size(6.dp))
            BasicText(
                "›",
                style =
                    TextStyle(
                        color = LocalMusicColors.current.textTertiary,
                        fontSize = 20.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
            )
        }
        if (showDivider) {
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 74.dp, end = 18.dp)
                    .height(1.dp)
                    .background(LocalMusicColors.current.dividerSoft)
            )
        }
    }
}

@Preview(name = "Mine hub · day", widthDp = 360, heightDp = 740)
@Preview(
    name = "Mine hub · night",
    widthDp = 360,
    heightDp = 740,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Preview(name = "Mine hub · large text", widthDp = 360, heightDp = 740, fontScale = 1.5f)
@Composable
private fun SmartisanMoreRootPagePreview() {
    SmartisanMoreRootPage(
        active = true,
        destinations = MusicDestination.localHubDestinations,
        counts =
            mapOf(
                MusicDestination.Playlist to 3,
                MusicDestination.Songs to 128,
                MusicDestination.Album to 24,
                MusicDestination.Artist to 31,
                MusicDestination.Genre to 6,
                MusicDestination.LovedSongs to 12,
                MusicDestination.Folder to 5,
            ),
        onDestinationSelected = {},
        onMenuClick = {},
        onSearchClick = {},
    )
}
