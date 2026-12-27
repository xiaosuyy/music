package com.smartisan.music.ui.online

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.smartisan.music.data.online.NeteaseRepository
import com.smartisan.music.data.online.NeteaseSong
import com.smartisan.music.ui.components.SheetPlayAllRow
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.songs.SongPlaybackState
import com.smartisan.music.ui.theme.LocalMusicColors

/** 私人FM：新风格（同歌单详情：封面主题色头部 + 圆角列表卡）。 */
@Composable
internal fun OnlineFmPage(
    likedIds: Set<Long>,
    playbackState: SongPlaybackState,
    onPlay: (List<NeteaseSong>, Int) -> Unit,
    onTrackMore: (NeteaseSong) -> Unit,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var songs by remember { mutableStateOf<List<NeteaseSong>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }

    LaunchedEffect(reloadKey) {
        songs = null
        error = null
        val accumulated = linkedMapOf<Long, NeteaseSong>()
        var lastError: String? = null
        var attempts = 0
        while (accumulated.size < 18 && attempts < 8) {
            attempts++
            NeteaseRepository.fmSongs()
                .onSuccess { batch -> batch.forEach { accumulated[it.id] = it } }
                .onFailure { lastError = it.message ?: "私人FM加载失败" }
            if (accumulated.isEmpty() && lastError != null) break
        }
        if (accumulated.isEmpty()) {
            error = lastError ?: "私人FM加载失败"
            songs = emptyList()
        } else {
            songs = accumulated.values.toList()
        }
    }

    when {
        error != null ->
            OnlineStatusMessage(
                text = error!!,
                actionLabel = "重试",
                onAction = { reloadKey += 1 },
            )
        songs == null -> OnlineStatusMessage(text = "正在为你挑选歌曲…")
        songs!!.isEmpty() ->
            OnlineStatusMessage(
                text = "暂时没有推荐的歌曲",
                actionLabel = "换一批",
                onAction = { reloadKey += 1 },
            )
        else -> {
            val list = songs!!
            val currentIndex = list.indexOfFirst {
                playbackState.mediaId == onlineMediaId(it.id)
            }
            val dark = LocalMusicColors.current.isDark
            val themeColor = rememberCoverThemeColor(list.firstOrNull()?.coverUrl)
            val pageBg = LocalMusicColors.current.pageBackground
            val bgTopTarget = when {
                themeColor == null -> pageBg
                dark -> themeColor.mixWith(Color.Black, 0.52f)
                else -> themeColor.mixWith(Color.White, 0.62f)
            }
            val bgTop by androidx.compose.animation.animateColorAsState(
                bgTopTarget,
                androidx.compose.animation.core.tween(400),
                label = "fm theme bg",
            )
            Box(Modifier.fillMaxSize().background(bgTop)) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    item(key = "header") {
                        Column(
                            Modifier.fillMaxWidth().padding(bottom = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val coverSize =
                                (LocalConfiguration.current.screenWidthDp * 0.42f).dp
                            Spacer(Modifier.height(18.dp))
                            NeteaseCover(
                                url = list.firstOrNull()?.coverUrl,
                                modifier = Modifier.size(coverSize),
                                cornerRadius = 10.dp,
                            )
                            Spacer(Modifier.height(22.dp))
                            OnlineText(
                                text = "私人FM",
                                size = 20,
                                lineHeight = 26,
                                weight = FontWeight.Bold,
                                color = if (dark) Color.White else Color(0xFF161618),
                                align = TextAlign.Center,
                            )
                            Spacer(Modifier.height(8.dp))
                            OnlineText(
                                text = "根据你的口味，一首接一首地播放",
                                size = 13,
                                color =
                                    if (dark) Color.White.copy(alpha = 0.88f)
                                    else Color(0xFF3A3A3E),
                                align = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 32.dp),
                            )
                            Spacer(Modifier.height(18.dp))
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                FmCapsuleAction("换一批", dark, Modifier.weight(1f)) {
                                    reloadKey += 1
                                }
                                FmCapsuleAction("随机播放", dark, Modifier.weight(1f)) {
                                    onPlay(list, (0 until list.size).random())
                                }
                            }
                        }
                    }
                    item(key = "sheet-head") {
                        Box(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                                .background(LocalMusicColors.current.surfaceCard)
                                .padding(top = 8.dp),
                        ) {
                            SheetPlayAllRow(
                                title = "播放全部",
                                meta = list.size.toString() + "首",
                                enabled = list.isNotEmpty(),
                                onPlayAll = { onPlay(list, 0) },
                            )
                        }
                    }
                    itemsIndexed(
                        list,
                        key = { index, song -> "fm-" + song.id + "-" + index },
                    ) { index, song ->
                        Box(Modifier.background(LocalMusicColors.current.surfaceCard)) {
                            OnlineTrackRow(
                                index = index,
                                song = song,
                                playing = playbackState.mediaId == onlineMediaId(song.id),
                                liked = song.id in likedIds,
                                onClick = { onPlay(list, index) },
                                onMoreClick = { onTrackMore(song) },
                            )
                        }
                    }
                    item {
                        Box(
                            Modifier.fillMaxWidth()
                                .background(LocalMusicColors.current.surfaceCard)
                        ) {
                            Spacer(Modifier.height(96.dp))
                        }
                    }
                }
                LocateCurrentFab(
                    listState = listState,
                    targetListIndex = currentIndex.takeIf { it >= 0 }?.plus(2),
                    onLocate = {
                        if (currentIndex >= 0) {
                            scope.locateToListIndex(listState, currentIndex + 2) {}
                        }
                    },
                    modifier =
                        Modifier.align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 70.dp),
                )
            }
        }
    }
}

@Composable
private fun FmCapsuleAction(
    label: String,
    dark: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(
                if (dark) Color.White.copy(alpha = 0.14f)
                else Color.Black.copy(alpha = 0.06f)
            )
            .clickable(
                remember { MutableInteractionSource() },
                null,
                onClick = smartisanClick(onClick),
            ),
        contentAlignment = Alignment.Center,
    ) {
        OnlineText(
            text = label,
            size = 14,
            weight = FontWeight.Medium,
            color = if (dark) Color.White else Color(0xFF161618),
        )
    }
}
