package com.smartisan.music.ui.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.isActive

/**
 * 针位映射角 -> 视觉转角（正值=顺时针，右下伸出的针臂向盘心方向摆落）。
 * 停靠姿态（映射 0°）按图一绘制；落针到映射 12° 时视觉转 +22° 对齐图二，
 * 针头落在黑色唱片外圈沟槽（距盘心约 0.369W，封面半径约 0.304W）；
 * 之后沟槽段每映射 1° 只转 0.12°，整首歌针头中心只内移至约 0.351W，
 * 针头内端仍在封面之外，针尖始终落在黑色区域、不压封面。
 */
internal fun needleVisualRotationDegrees(rotationDegrees: Float): Float {
    val clamped =
        rotationDegrees.coerceIn(NeedleRestRotationDegrees, NeedlePlaybackEndRotationDegrees)
    return if (clamped <= NeedlePlaybackStartRotationDegrees) {
        (clamped / NeedlePlaybackStartRotationDegrees) * NeedleVisualDropDegrees
    } else {
        NeedleVisualDropDegrees +
            (clamped - NeedlePlaybackStartRotationDegrees) * NeedleVisualSweepFactor
    }
}

/** 视觉转角对映射角的导数绝对值：拖针时指针角增量除以它换算回映射角，针头跟手。 */
internal fun needleVisualFactor(rotationDegrees: Float): Float =
    if (rotationDegrees <= NeedlePlaybackStartRotationDegrees) {
        NeedleVisualDropDegrees / NeedlePlaybackStartRotationDegrees
    } else {
        NeedleVisualSweepFactor
    }

private const val NeedleVisualDropDegrees = 22f
private const val NeedleVisualSweepFactor = 0.12f

/** 停靠姿态针臂方向（枢轴->针头，相对正下方向顺时针约 59°）。 */
private const val NeedleRestArmAngleFromVerticalDegrees = 58f

/** 枢轴位置（顶部居中，图一/图二）。containerSize 为舞台像素尺寸。 */
internal fun needlePivot(containerSize: IntSize): Offset =
    Offset(containerSize.width / 2f, containerSize.width * NeedlePivotYRatio)

/** 针头中心位置（随映射角绕枢轴旋转），拖针命中与绘制共用同一几何。 */
internal fun needleHeadCenter(containerSize: IntSize, rotationDegrees: Float): Offset {
    val width = containerSize.width.toFloat()
    val pivot = needlePivot(containerSize)
    // 停靠针头中心：盘外右上（312/360W, 90/360W），与绘制一致。
    val restHead = Offset(width * (312f / 360f), width * (90f / 360f))
    val offset = rotateOffset(
        offset = Offset(restHead.x - pivot.x, restHead.y - pivot.y),
        rotationDegrees = needleVisualRotationDegrees(rotationDegrees),
    )
    return Offset(pivot.x + offset.x, pivot.y + offset.y)
}

/** 针臂弯折点（停靠 242/360W, 72/360W），随针臂同转。 */
internal fun needleBendPoint(containerSize: IntSize, rotationDegrees: Float): Offset {
    val width = containerSize.width.toFloat()
    val pivot = needlePivot(containerSize)
    val restBend = Offset(width * (242f / 360f), width * (72f / 360f))
    val offset = rotateOffset(
        offset = Offset(restBend.x - pivot.x, restBend.y - pivot.y),
        rotationDegrees = needleVisualRotationDegrees(rotationDegrees),
    )
    return Offset(pivot.x + offset.x, pivot.y + offset.y)
}

/**
 * 唱片旋转：转速一阶惯性渐变，启转/停转都平滑（时间常数约 0.5s/0.65s），
 * 不硬转硬停；停转后转速衰减到近零才停帧循环。搓盘手动偏移照常叠加。
 */
@Composable
internal fun rememberSmoothDiscRotation(
    running: Boolean,
    cycleDurationMs: Float,
    manualRotationOffsetDegrees: Float,
): State<Float> {
    val rotation = remember { mutableFloatStateOf(0f) }
    var velocityDegreesPerMs by remember { mutableFloatStateOf(0f) }
    var lastManualRotationOffsetDegrees by remember {
        mutableFloatStateOf(manualRotationOffsetDegrees)
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(running, cycleDurationMs, lifecycle) {
        if (!cycleDurationMs.isFinite() || cycleDurationMs <= 0f) return@LaunchedEffect
        val targetVelocity =
            if (running) DiscRotationDegrees / cycleDurationMs else 0f
        val tauMs = if (running) DiscSpinUpTauMs else DiscSpinDownTauMs
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var previousFrameTimeNanos: Long? = null
            while (isActive) {
                var settled = false
                withFrameNanos { frameTimeNanos ->
                    val previous = previousFrameTimeNanos
                    previousFrameTimeNanos = frameTimeNanos
                    if (previous != null) {
                        val elapsedMs =
                            ((frameTimeNanos - previous) / 1_000_000f).coerceIn(0f, 50f)
                        val alpha = 1f - exp(-elapsedMs / tauMs)
                        velocityDegreesPerMs +=
                            (targetVelocity - velocityDegreesPerMs) * alpha
                        if (!running &&
                            velocityDegreesPerMs < DiscSettledVelocityDegreesPerMs
                        ) {
                            velocityDegreesPerMs = 0f
                            settled = true
                        } else {
                            rotation.floatValue =
                                (rotation.floatValue + elapsedMs * velocityDegreesPerMs) %
                                    DiscRotationDegrees
                        }
                    }
                }
                if (settled) break
            }
        }
    }

    LaunchedEffect(manualRotationOffsetDegrees) {
        val deltaDegrees = manualRotationOffsetDegrees - lastManualRotationOffsetDegrees
        lastManualRotationOffsetDegrees = manualRotationOffsetDegrees
        if (deltaDegrees != 0f) {
            rotation.floatValue = (rotation.floatValue + deltaDegrees) % DiscRotationDegrees
        }
    }

    return rotation
}

private const val DiscSpinUpTauMs = 500f
private const val DiscSpinDownTauMs = 650f
private const val DiscSettledVelocityDegreesPerMs = 0.0004f

internal fun discCenter(size: IntSize): Offset =
    Offset(size.width / 2f, size.width * PlaybackDiscCenterYRatio)

/** 唱片可见半径（0.422W）外加一圈光晕余量，搓盘/点按判定用。 */
internal fun discRadius(size: IntSize): Float = size.width * 0.45f

private fun isWithinDisc(
    point: Offset,
    center: Offset,
    radius: Float,
): Boolean {
    if (radius <= 0f) {
        return false
    }
    val dx = point.x - center.x
    val dy = point.y - center.y
    return sqrt((dx * dx) + (dy * dy)) <= radius
}

internal fun isWithinScratchRegion(
    point: Offset,
    center: Offset,
    radius: Float,
): Boolean {
    if (radius <= 0f) {
        return false
    }
    val dx = point.x - center.x
    val dy = point.y - center.y
    val distance = sqrt((dx * dx) + (dy * dy))
    return distance in (radius * ScratchHubDeadZoneRatio)..radius
}

internal fun isDiscTapWithinSlop(
    initialPosition: Offset,
    finalPosition: Offset,
    maxMoveDistance: Float,
    center: Offset,
    radius: Float,
    tapTouchSlop: Float,
): Boolean {
    return maxMoveDistance <= tapTouchSlop &&
        isWithinDisc(initialPosition, center, radius) &&
        isWithinDisc(finalPosition, center, radius)
}

internal fun scratchStartPosition(
    positionMs: Long,
    durationMs: Long,
): Long = positionMs.coerceIn(0L, durationMs)

internal fun scratchFlingDurationMs(
    velocityDegreesPerSecond: Float,
    resumePlaybackAfterDrag: Boolean,
): Long {
    var duration = kotlin.math.abs(velocityDegreesPerSecond) * ScratchFlingDurationMultiplier
    if (velocityDegreesPerSecond < 0f && resumePlaybackAfterDrag) {
        duration *= ScratchFlingPlayingRewindDurationScale
    }
    return duration.roundToLong().coerceAtLeast(1L)
}

internal fun scratchFlingVelocityKeyframes(
    velocityDegreesPerSecond: Float,
    resumePlaybackAfterDrag: Boolean,
): FloatArray {
    return when {
        velocityDegreesPerSecond < 0f && resumePlaybackAfterDrag ->
            floatArrayOf(
                velocityDegreesPerSecond,
                (2f * velocityDegreesPerSecond) / 3f,
                velocityDegreesPerSecond / 3f,
                0f,
                -velocityDegreesPerSecond * 0.2f,
            )
        velocityDegreesPerSecond < 0f -> floatArrayOf(velocityDegreesPerSecond, 0f)
        else -> floatArrayOf(velocityDegreesPerSecond, ScratchPlaybackVelocityDegreesPerSecond)
    }
}

internal fun scratchFlingVelocityAt(
    keyframes: FloatArray,
    elapsedMs: Float,
    durationMs: Long,
): Float {
    if (keyframes.isEmpty()) {
        return 0f
    }
    if (keyframes.size == 1 || durationMs <= 0L) {
        return keyframes.last()
    }
    val scaledFraction = (elapsedMs / durationMs.toFloat()).coerceIn(0f, 1f) * (keyframes.size - 1)
    val startIndex = scaledFraction.toInt().coerceAtMost(keyframes.size - 2)
    val segmentFraction = scaledFraction - startIndex
    return keyframes[startIndex] +
        ((keyframes[startIndex + 1] - keyframes[startIndex]) * segmentFraction)
}

internal fun scratchPositionAfterAngle(
    positionMs: Long,
    deltaAngleDegrees: Float,
    durationMs: Long,
): Long {
    return (positionMs + (deltaAngleDegrees / DiscRotationDegrees) * ScratchCycleDurationMs)
        .roundToLong()
        .coerceIn(0L, durationMs)
}

internal fun playbackNeedleGeometry(
    containerSize: IntSize,
    densityPxPerDp: Float,
    turntableScale: Float,
    rotationDegrees: Float,
): PlaybackNeedleGeometry {
    val pivot = needlePivot(containerSize)
    return PlaybackNeedleGeometry(
        left = 0f,
        top = 0f,
        width = containerSize.width.toFloat(),
        height = containerSize.height.toFloat(),
        pivotLocal = pivot,
        pivot = pivot,
    )
}

/** 拖针命中：点到针臂两段（枢轴->弯折->针头）的距离在阈值内，或贴近针头。 */
internal fun isWithinNeedleSeekRegion(
    point: Offset,
    containerSize: IntSize,
    densityPxPerDp: Float,
    turntableScale: Float,
    rotationDegrees: Float,
): Boolean {
    if (containerSize.width <= 0 || containerSize.height <= 0 || densityPxPerDp <= 0f) {
        return false
    }
    val pivot = needlePivot(containerSize)
    val bend = needleBendPoint(containerSize, rotationDegrees)
    val head = needleHeadCenter(containerSize, rotationDegrees)
    val armThresholdPx = NeedleSeekArmThresholdDp * densityPxPerDp
    val headThresholdPx = NeedleSeekHeadThresholdDp * densityPxPerDp
    return distanceToSegment(point, bend, head) <= armThresholdPx ||
        distanceBetween(point, head) <= headThresholdPx ||
        distanceToSegment(point, pivot, bend) <= armThresholdPx * 0.7f
}

private const val NeedleSeekArmThresholdDp = 30f
private const val NeedleSeekHeadThresholdDp = 40f

private fun distanceToSegment(point: Offset, start: Offset, end: Offset): Float {
    val dx = end.x - start.x
    val dy = end.y - start.y
    val lengthSquared = dx * dx + dy * dy
    if (lengthSquared <= 0f) return distanceBetween(point, start)
    val t = (((point.x - start.x) * dx) + ((point.y - start.y) * dy)) / lengthSquared
    val clamped = t.coerceIn(0f, 1f)
    return distanceBetween(point, Offset(start.x + dx * clamped, start.y + dy * clamped))
}

/** 指针位置 -> 映射角：相对停靠臂方向的转角按视觉映射反解，钳制在停靠..终点。 */
internal fun needleSeekRotationFromPoint(
    point: Offset,
    containerSize: IntSize,
    densityPxPerDp: Float,
    turntableScale: Float,
): Float {
    if (containerSize.width <= 0 || containerSize.height <= 0 || densityPxPerDp <= 0f) {
        return NeedleRestRotationDegrees
    }
    val pivot = needlePivot(containerSize)
    // angleDegrees 以正右为 0°、顺时针为正；停靠臂方向约 38°。
    val pointerAngle = angleDegrees(point, pivot)
    val visualRotation =
        normalizeAngleDelta(
            pointerAngle - (90f - NeedleRestArmAngleFromVerticalDegrees)
        )
    val mapping =
        if (visualRotation <= NeedleVisualDropDegrees) {
            (visualRotation / NeedleVisualDropDegrees) * NeedlePlaybackStartRotationDegrees
        } else {
            NeedlePlaybackStartRotationDegrees +
                (visualRotation - NeedleVisualDropDegrees) / NeedleVisualSweepFactor
        }
    return mapping.coerceIn(NeedleRestRotationDegrees, NeedlePlaybackEndRotationDegrees)
}

internal fun needleLocalPoint(
    point: Offset,
    geometry: PlaybackNeedleGeometry,
    rotationDegrees: Float,
): Offset {
    val unrotatedOffset =
        rotateOffset(
            offset =
                Offset(
                    x = point.x - geometry.pivot.x,
                    y = point.y - geometry.pivot.y,
                ),
            rotationDegrees = -needleVisualRotationDegrees(rotationDegrees),
        )
    return Offset(
        x = geometry.pivotLocal.x + unrotatedOffset.x,
        y = geometry.pivotLocal.y + unrotatedOffset.y,
    )
}

internal fun needleSeekPositionFromRotation(
    rotationDegrees: Float,
    durationMs: Long,
): Long? {
    if (durationMs <= 0L || rotationDegrees < NeedlePlaybackStartRotationDegrees) {
        return null
    }
    val fraction =
        ((rotationDegrees - NeedlePlaybackStartRotationDegrees) / NeedlePlaybackSweepDegrees)
            .coerceIn(0f, 1f)
    return (durationMs.toFloat() * fraction).roundToLong().coerceIn(0L, durationMs)
}

internal fun shouldStartNeedleSeekDrag(
    initialPositionMs: Long?,
    candidatePositionMs: Long?,
    maxMoveDistance: Float,
    outsideActivationDistancePx: Float,
): Boolean {
    if (initialPositionMs == null) {
        return true
    }
    val movingToOutsideOrStart =
        candidatePositionMs == null || candidatePositionMs <= NeedleSeekStartPositionGuardMs
    return !movingToOutsideOrStart || maxMoveDistance >= outsideActivationDistancePx
}

internal fun angleDegrees(
    point: Offset,
    center: Offset,
): Float =
    Math.toDegrees(
            atan2(
                y = (point.y - center.y).toDouble(),
                x = (point.x - center.x).toDouble(),
            )
        )
        .toFloat()

internal fun normalizeAngleDelta(deltaDegrees: Float): Float {
    var normalized = deltaDegrees
    while (normalized > 180f) {
        normalized -= 360f
    }
    while (normalized < -180f) {
        normalized += 360f
    }
    return normalized
}

private fun rotateOffset(
    offset: Offset,
    rotationDegrees: Float,
): Offset {
    val radians = Math.toRadians(rotationDegrees.toDouble())
    val cosValue = cos(radians).toFloat()
    val sinValue = sin(radians).toFloat()
    return Offset(
        x = (offset.x * cosValue) - (offset.y * sinValue),
        y = (offset.x * sinValue) + (offset.y * cosValue),
    )
}

internal fun distanceBetween(
    first: Offset,
    second: Offset,
): Float {
    val dx = first.x - second.x
    val dy = first.y - second.y
    return sqrt((dx * dx) + (dy * dy))
}
