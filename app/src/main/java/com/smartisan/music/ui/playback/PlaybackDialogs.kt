package com.smartisan.music.ui.playback

import com.smartisan.music.ui.theme.LocalMusicColors

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.playback.PlaybackSleepTimerState
import com.smartisan.music.ui.components.SmartisanMenuTitleBar
import com.smartisan.music.ui.components.SmartisanModal
import com.smartisan.music.ui.components.SmartisanTouchShield
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.components.smartisanPainterBackground

// 播放页「更多」已改为底部列表弹层（PlaybackMoreSheet），原锤子风
// 「选择操作」网格（PlaybackMoreActionsOverlay）已删除，无其他入口依赖。

@Composable
internal fun PlaybackSleepTimerDialog(
    visible: Boolean,
    state: PlaybackSleepTimerState,
    bottomInsetPx: Int,
    onDismissRequest: () -> Unit,
    onDurationSelected: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    PlaybackBottomPanel(visible, onDismissRequest, modifier) {
        // 拨轮初值：倒计时中取剩余时长，否则默认 30 分钟。
        val initialTotalSeconds =
            if (state.isActive) {
                ((state.remainingMs + 999L) / 1_000L).coerceIn(0L, 23L * 3600L + 3599L)
            } else {
                30L * 60L
            }
        var hours by remember(state.isActive) {
            mutableIntStateOf((initialTotalSeconds / 3600L).toInt())
        }
        var minutes by remember(state.isActive) {
            mutableIntStateOf(((initialTotalSeconds % 3600L) / 60L).toInt())
        }
        var seconds by remember(state.isActive) {
            mutableIntStateOf((initialTotalSeconds % 60L).toInt())
        }
        val totalMs = sleepTimerDurationMs(hours, minutes, seconds)
        val title =
            if (state.isActive) {
                "${stringResource(R.string.remain_time)} ${formatSleepTimerRemaining(state.remainingMs)}"
            } else stringResource(R.string.setting_stop_time)
        SmartisanMenuTitleBar(
            title,
            onDismissRequest,
            onConfirm = { onDurationSelected(totalMs) },
            // 倒计时中拨到 0 确认为关闭定时；未开启时 0 不可确认。
            confirmEnabled = totalMs > 0L || state.isActive,
        )
        // 时/分/秒三列拨轮直接铺在弹层上（与标题栏同底色），不套内层卡片。
        Box(
            Modifier.fillMaxWidth()
                .background(LocalMusicColors.current.surfaceCard)
                .padding(horizontal = 28.dp)
        ) {
            SleepTimerWheelCenterBand(
                Modifier.align(Alignment.Center).fillMaxWidth()
            )
            Row(Modifier.fillMaxWidth()) {
                SleepTimerWheelColumn(
                    values = 0..23,
                    initialValue = hours,
                    unit = "小时",
                    onValueChanged = { hours = it },
                    modifier = Modifier.weight(1f),
                )
                SleepTimerWheelColumn(
                    values = 0..59,
                    initialValue = minutes,
                    unit = "分钟",
                    onValueChanged = { minutes = it },
                    modifier = Modifier.weight(1f),
                )
                SleepTimerWheelColumn(
                    values = 0..59,
                    initialValue = seconds,
                    unit = "秒",
                    onValueChanged = { seconds = it },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Box(
            Modifier.fillMaxWidth()
                .background(LocalMusicColors.current.surfaceCard)
                .padding(bottom = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                if (totalMs == 0L) {
                    if (state.isActive) "关闭定时" else "拨动选择时长"
                } else {
                    buildString {
                        append("定时 ")
                        if (hours > 0) append("${hours}小时")
                        if (minutes > 0) append("${minutes}分钟")
                        if (seconds > 0) append("${seconds}秒")
                        append(" 后停止播放")
                    }
                },
                style =
                    TextStyle(
                        color = LocalMusicColors.current.textTertiary,
                        fontSize = 13.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
            )
        }
        Spacer(
            Modifier.fillMaxWidth()
                .background(LocalMusicColors.current.surfaceCard)
                .height(with(LocalDensity.current) { bottomInsetPx.toDp() })
        )
    }
}

@Composable
private fun PlaybackBottomPanel(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    var rendered by remember { mutableStateOf(visible) }
    val fraction = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) rendered = true
        fraction.animateTo(
            if (visible) 1f else 0f,
            tween(300, easing = { 1f - (1f - it) * (1f - it) }),
        )
        if (!visible) rendered = false
    }
    if (rendered) {
        Box(modifier) {
            Box(
                Modifier.matchParentSize()
                    .graphicsLayer { alpha = fraction.value }
                    .background(LocalMusicColors.current.transparentBlack)
                    .clickable(
                        remember { MutableInteractionSource() },
                        null,
                        onClick = smartisanClick(onDismissRequest),
                    )
            )
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().graphicsLayer {
                    translationY = size.height * (1f - fraction.value)
                    alpha = 0.92f + 0.08f * fraction.value
                }
            ) {
                SmartisanTouchShield()
                Column(Modifier.fillMaxWidth(), content = content)
            }
        }
    }
}

/**
 * 多歌手选择弹层：点播放页/队列歌手名且真实歌手不止一位时逐个列出，
 * 选中跳对应歌手详情。背景由 SmartisanModal 压暗锁定。
 */
@Composable
internal fun ArtistPickerSheet(
    artistNames: List<String>,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    SmartisanModal(onDismiss = onDismiss, modifier = Modifier.fillMaxWidth(), bottom = true) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(LocalMusicColors.current.surfaceCard)
                .navigationBarsPadding()
                .padding(bottom = 10.dp),
        ) {
            SmartisanMenuTitleBar("选择歌手", onDismiss)
            artistNames.forEachIndexed { index, name ->
                BasicText(
                    name,
                    Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = smartisanClick { onPick(index) },
                        )
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    style =
                        TextStyle(
                            fontSize = 15.sp,
                            color = LocalMusicColors.current.textPrimary,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

