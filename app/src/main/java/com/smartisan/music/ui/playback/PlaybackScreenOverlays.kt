package com.smartisan.music.ui.playback

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.zIndex
import com.smartisan.music.playback.PlaybackSleepTimerState

/**
 * 播放页覆盖层：右下角「更多」底部列表弹层 + 歌曲百科页 + 定时关闭弹层。
 * 百科盖在更多面板之上（zIndex 更高），返回只关百科、回到更多面板；
 * 从歌词页药丸直达时更多未打开，返回回播放页。
 */
@Composable
internal fun PlaybackMoreActionOverlays(
    showMorePanel: Boolean,
    showSongWiki: Boolean,
    onWikiDismiss: () -> Unit,
    moreModel: PlaybackMoreSheetModel,
    moreCallbacks: PlaybackMoreSheetCallbacks,
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    showSleepTimerDialog: Boolean,
    sleepTimerState: PlaybackSleepTimerState,
    bottomInsetPx: Int,
    onSleepTimerDismiss: () -> Unit,
    onSleepTimerDurationSelected: (Long) -> Unit,
) {
    PlaybackMoreSheet(
        visible = showMorePanel,
        model = moreModel,
        callbacks = moreCallbacks,
        volume = volume,
        onVolumeChange = onVolumeChange,
        modifier = Modifier.fillMaxSize().zIndex(8f),
    )

    if (showSongWiki) {
        val context = LocalContext.current
        Box(Modifier.fillMaxSize().zIndex(10f)) {
            SongWikiPage(
                model = moreModel,
                song = moreModel.onlineSong,
                onDismiss = onWikiDismiss,
                onArtistClick = { artist ->
                    onWikiDismiss()
                    moreCallbacks.onArtistClick(artist)
                },
                onFollowToggle = moreCallbacks.onFollowToggle,
                onOpenComments = { songId ->
                    onWikiDismiss()
                    moreCallbacks.onDismissRequest()
                    moreCallbacks.onOpenComments(songId)
                },
                onOpenPlaylist = { playlistId, name ->
                    onWikiDismiss()
                    moreCallbacks.onDismissRequest()
                    moreCallbacks.onOpenPlaylist(playlistId, name)
                },
                onToast = { message ->
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                },
            )
        }
    }

    PlaybackSleepTimerDialog(
        visible = showSleepTimerDialog,
        state = sleepTimerState,
        bottomInsetPx = bottomInsetPx,
        onDismissRequest = onSleepTimerDismiss,
        onDurationSelected = onSleepTimerDurationSelected,
        modifier = Modifier.fillMaxSize().zIndex(9f),
    )
}
