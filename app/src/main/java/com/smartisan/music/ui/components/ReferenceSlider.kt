package com.smartisan.music.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import com.smartisan.music.ui.theme.LocalMusicColors
import kotlin.math.roundToInt

/**
 * 参考图滑杆：细轨道、红色已走进度、白色圆钮。圆钮静止时小一半
 * （半径 6dp），按住/拖动时放大到半径 12dp，松手缩回。所有拖拉
 * 调节统一用它，不用 Material 默认竖条拇指。
 */
@Composable
internal fun ReferenceSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    inactiveColor: Color? = null,
) {
    val colors = LocalMusicColors.current
    val callback by rememberUpdatedState(onValueChange)
    var pressed by remember { mutableStateOf(false) }
    val thumbRadiusDp by animateDpAsState(
        targetValue = if (pressed) 12.dp else 6.dp,
        animationSpec = tween(140),
        label = "reference slider thumb",
    )
    val fraction = if (valueRange.endInclusive > valueRange.start) {
        ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start))
            .coerceIn(0f, 1f)
    } else {
        0f
    }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(32.dp)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = value,
                    range = valueRange,
                    steps = steps,
                )
                setProgress { target ->
                    callback(target.coerceIn(valueRange.start, valueRange.endInclusive))
                    true
                }
            }
            .pointerInput(valueRange, steps) {
                val thumbRadius = 12.dp.toPx()
                fun valueAt(x: Float): Float {
                    val usable = (size.width - thumbRadius * 2).coerceAtLeast(1f)
                    var f = ((x - thumbRadius) / usable).coerceIn(0f, 1f)
                    if (steps > 0) {
                        f = (f * (steps + 1)).roundToInt().toFloat() / (steps + 1)
                    }
                    return valueRange.start + f * (valueRange.endInclusive - valueRange.start)
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    down.consume()
                    callback(valueAt(down.position.x))
                    do {
                        val change = awaitPointerEvent().changes
                            .firstOrNull { it.id == down.id } ?: break
                        if (change.pressed) {
                            callback(valueAt(change.position.x))
                            change.consume()
                        }
                    } while (change.pressed)
                    pressed = false
                }
            },
    ) {
        // 轨道内缩按放大后的半径算，按住变大时圆心不跳。
        val inset = 12.dp.toPx()
        val thumbRadius = thumbRadiusDp.toPx()
        val startX = inset
        val endX = size.width - inset
        val centerY = size.height / 2f
        val thumbX = startX + fraction * (endX - startX)
        drawLine(
            inactiveColor ?: colors.dividerSoft,
            Offset(startX, centerY),
            Offset(endX, centerY),
            strokeWidth = 4.dp.toPx(),
            cap = StrokeCap.Round,
        )
        if (fraction > 0f) {
            drawLine(
                colors.playingRed,
                Offset(startX, centerY),
                Offset(thumbX, centerY),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        // 白圆钮带轻阴影/描边，深浅底都看得清。
        drawCircle(Color.Black.copy(alpha = 0.18f), thumbRadius, Offset(thumbX, centerY + 1.5.dp.toPx()))
        drawCircle(Color.White, thumbRadius, Offset(thumbX, centerY))
        drawCircle(
            Color.Black.copy(alpha = 0.08f),
            thumbRadius,
            Offset(thumbX, centerY),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.8.dp.toPx()),
        )
    }
}
