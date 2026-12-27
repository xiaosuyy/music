package com.smartisan.music.ui.playback

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import com.smartisan.music.playback.PlaybackSleepTimerState

/** 播放页覆盖层：右下角「更多」底部列表弹层 + 定时关闭弹层（盖在更多之上）。 */
@Composable
internal fun PlaybackMoreActionOverlays(
    showMorePanel: Boolean,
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

    PlaybackSleepTimerDialog(
        visible = showSleepTimerDialog,
        state = sleepTimerState,
        bottomInsetPx = bottomInsetPx,
        onDismissRequest = onSleepTimerDismiss,
        onDurationSelected = onSleepTimerDurationSelected,
        modifier = Modifier.fillMaxSize().zIndex(9f),
    )
}
