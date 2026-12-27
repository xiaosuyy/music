package com.smartisan.music.ui.playback

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.ui.theme.LocalMusicColors
import kotlin.math.abs
import kotlinx.coroutines.launch

internal val SleepTimerWheelItemHeight = 44.dp
internal const val SleepTimerWheelVisibleRows = 5

internal fun sleepTimerDurationMs(hours: Int, minutes: Int, seconds: Int): Long =
    ((hours.coerceIn(0, 23) * 3600L) +
        (minutes.coerceIn(0, 59) * 60L) +
        seconds.coerceIn(0, 59)) * 1_000L

/**
 * 单列拨轮：惯性甩动（snap fling）+ 吸附居中 + 逐格震动刻度感。
 * 距中心越远字越小越淡，中心行由外部高亮带衬托。
 */
@Composable
internal fun SleepTimerWheelColumn(
    values: IntRange,
    initialValue: Int,
    unit: String,
    onValueChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalMusicColors.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val itemHeightPx = with(density) { SleepTimerWheelItemHeight.toPx() }
    val list = remember(values) { values.toList() }
    val initialIndex = (initialValue - values.first).coerceIn(0, list.lastIndex)
    val state = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    val scope = rememberCoroutineScope()

    // 当前居中项：与视口中心距离最近的一项。
    val centeredIndex by remember {
        derivedStateOf {
            val info = state.layoutInfo
            if (info.visibleItemsInfo.isEmpty()) {
                initialIndex
            } else {
                val viewportCenter =
                    (info.viewportStartOffset + info.viewportEndOffset) / 2f
                info.visibleItemsInfo.minByOrNull {
                    abs((it.offset + it.size / 2f) - viewportCenter)
                }?.index ?: initialIndex
            }
        }
    }

    var lastReported by remember { mutableIntStateOf(initialIndex) }
    LaunchedEffect(centeredIndex) {
        if (centeredIndex != lastReported) {
            lastReported = centeredIndex
            onValueChanged(list[centeredIndex])
            // 刻度感：每过一格轻震一下。
            PlaybackHaptics.vibrateEffect(context)
        }
    }

    Box(modifier.height(SleepTimerWheelItemHeight * SleepTimerWheelVisibleRows)) {
        LazyColumn(
            state = state,
            flingBehavior = rememberSnapFlingBehavior(state),
            contentPadding =
                PaddingValues(
                    vertical = SleepTimerWheelItemHeight * ((SleepTimerWheelVisibleRows - 1) / 2)
                ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(list) { value ->
                val index = value - values.first
                Box(
                    Modifier.fillMaxWidth()
                        .height(SleepTimerWheelItemHeight)
                        .clickable(
                            remember { MutableInteractionSource() },
                            null,
                        ) {
                            scope.launch { state.animateScrollToItem(index) }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    // 距中心格数（连续值），驱动缩放/透明度。
                    val distance by remember {
                        derivedStateOf {
                            val info = state.layoutInfo
                            val viewportCenter =
                                (info.viewportStartOffset + info.viewportEndOffset) / 2f
                            val item =
                                info.visibleItemsInfo.firstOrNull { it.index == index }
                            if (item == null) {
                                3f
                            } else {
                                abs((item.offset + item.size / 2f) - viewportCenter) /
                                    itemHeightPx
                            }
                        }
                    }
                    val fraction = (1f - distance).coerceIn(0f, 1f)
                    BasicText(
                        "%02d".format(value),
                        Modifier.graphicsLayer {
                            val scale = 0.82f + 0.28f * fraction
                            scaleX = scale
                            scaleY = scale
                            alpha = 0.32f + 0.68f * fraction
                        },
                        style =
                            TextStyle(
                                color =
                                    if (distance < 0.5f) colors.textPrimary
                                    else colors.textTertiary,
                                fontSize = 22.sp,
                                fontWeight =
                                    if (distance < 0.5f) FontWeight.Bold
                                    else FontWeight.Normal,
                                platformStyle =
                                    PlatformTextStyle(includeFontPadding = true),
                            ),
                        maxLines = 1,
                    )
                }
            }
        }
        // 单位固定在中心行数字右侧。
        BasicText(
            unit,
            Modifier.align(Alignment.Center).offset(x = 34.dp),
            style =
                TextStyle(
                    color = colors.textTertiary,
                    fontSize = 13.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
        )
    }
}

/** 三列拨轮背后的中心高亮带，与弹层同底色一体，不套卡片。 */
@Composable
internal fun SleepTimerWheelCenterBand(modifier: Modifier = Modifier) {
    val colors = LocalMusicColors.current
    Box(
        modifier
            .height(SleepTimerWheelItemHeight)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.textPrimary.copy(alpha = 0.05f))
    )
}
