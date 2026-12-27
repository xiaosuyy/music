package com.smartisan.music.ui.playback

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.smartisan.music.R
import com.smartisan.music.playback.EmbeddedLyrics
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun PlaybackVisualStage(
    currentVisualPage: PlaybackVisualPage,
    coverPositionMs: Long,
    lyricsPositionMs: Long,
    durationMs: Long,
    scratchEnabled: Boolean,
    hidePlayerAxisEnabled: Boolean,
    albumArtwork: ImageBitmap?,
    keepLyricsScreenAwake: Boolean,
    embeddedLyrics: EmbeddedLyrics?,
    fallbackLyricsLines: List<String>,
    hasMediaItem: Boolean,
    isPlaying: Boolean,
    discSpinning: Boolean = isPlaying,
    coverDragMode: CoverDragMode,
    previewPositionMs: Long?,
    needlePreviewRotationDegrees: Float?,
    needleParkedOutside: Boolean,
    discManualRotationOffsetDegrees: Float,
    mediaId: String?,
    onVisualPageToggle: () -> Unit,
    showLyricsTranslation: Boolean = true,
    onDiscScratchStart: () -> Unit,
    onDiscScratchMotion: (Long, Float) -> Unit,
    onDiscScratchPositionChange: (Long, Float) -> Unit,
    onDiscScratchEnd: (Long, Float) -> Unit,
    onDiscScratchCancel: () -> Unit,
    onNeedleSeekStart: (Float, Long?) -> Unit,
    onNeedleSeekPositionChange: (Float, Long?) -> Unit,
    onNeedleSeekEnd: (Float, Long?) -> Unit,
    onNeedleSeekCancel: () -> Unit,
    modifier: Modifier = Modifier,
    onTurntableWidthChanged: (Dp) -> Unit = {},
) {
    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.TopCenter,
    ) {
        val turntableWidth = playbackVisualStageWidth(maxWidth, maxHeight)
        if (turntableWidth <= 0.dp) {
            return@BoxWithConstraints
        }
        LaunchedEffect(turntableWidth) {
            onTurntableWidthChanged(turntableWidth)
        }
        val scale = turntableWidth.value / OriginalTurntableBaseWidthDp
        val turntableHeight = turntableWidth * PlaybackTurntableHeightToWidthRatio

        // 唱片页与歌词页共用同一舞台盒（同宽同高同顶边），切换时尺寸/位置
        // 不跳变，歌词列宽与唱片直径对齐；矮屏时歌词随舞台一并收窄不溢出。
        Box(
            modifier =
                Modifier.width(turntableWidth)
                    .height(turntableWidth * PlaybackVisualStageHeightToWidthRatio)
        ) {
            Box(
                modifier =
                    Modifier.align(Alignment.TopCenter)
                        .width(turntableWidth)
                        .height(turntableHeight),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = currentVisualPage,
                    transitionSpec = {
                        playbackVisualPageTransform(
                            enteringLyrics = targetState == PlaybackVisualPage.Lyrics
                        )
                    },
                    label = "playbackVisualPage",
                    modifier = Modifier.matchParentSize(),
                ) { targetPage ->
                    when (targetPage) {
                        PlaybackVisualPage.Cover ->
                            PlaybackCoverPage(
                                turntableWidth = turntableWidth,
                                scale = scale,
                                currentPositionMs = coverPositionMs,
                                durationMs = durationMs,
                                scratchEnabled = scratchEnabled,
                                hidePlayerAxisEnabled = hidePlayerAxisEnabled,
                                albumArtwork = albumArtwork,
                                hasMediaItem = hasMediaItem,
                                isPlaying = isPlaying,
                                discSpinning = discSpinning,
                                coverDragMode = coverDragMode,
                                previewPositionMs = previewPositionMs,
                                needlePreviewRotationDegrees = needlePreviewRotationDegrees,
                                needleParkedOutside = needleParkedOutside,
                                discManualRotationOffsetDegrees = discManualRotationOffsetDegrees,
                                mediaId = mediaId,
                                onVisualPageToggle = onVisualPageToggle,
                                onDiscScratchStart = onDiscScratchStart,
                                onDiscScratchMotion = onDiscScratchMotion,
                                onDiscScratchPositionChange = onDiscScratchPositionChange,
                                onDiscScratchEnd = onDiscScratchEnd,
                                onDiscScratchCancel = onDiscScratchCancel,
                                onNeedleSeekStart = onNeedleSeekStart,
                                onNeedleSeekPositionChange = onNeedleSeekPositionChange,
                                onNeedleSeekEnd = onNeedleSeekEnd,
                                onNeedleSeekCancel = onNeedleSeekCancel,
                                modifier = Modifier.matchParentSize(),
                            )

                        PlaybackVisualPage.Lyrics ->
                            PlaybackLyricsPage(
                                mediaId = mediaId,
                                lyrics = embeddedLyrics,
                                fallbackLyricsLines = fallbackLyricsLines,
                                currentPositionMs = lyricsPositionMs,
                                onVisualPageToggle = onVisualPageToggle,
                                showTranslation = showLyricsTranslation,
                                modifier = Modifier.matchParentSize(),
                            )
                    }
                }
            }
        }
    }
}

/**
 * 舞台宽双约束取小：屏宽约束使唱片直径约屏宽 84%（playing_lp 可见直径
 * 约舞台宽 0.844，故舞台宽约屏宽 99.5%）；可用高度约束保证小屏/矮屏时
 * 舞台高（宽×1.06）不溢出，唱片随之等比缩小、针臂姿态不变。
 */
private fun playbackVisualStageWidth(maxWidth: Dp, maxHeight: Dp): Dp {
    val heightBoundWidth = maxHeight.value / PlaybackVisualStageHeightToWidthRatio
    val discBoundWidth =
        maxWidth.value * PlaybackDiscScreenWidthRatio / PlaybackDiscDiameterRatio
    val width =
        minOf(maxWidth.value, heightBoundWidth, discBoundWidth)
            .takeIf { it.isFinite() }
            ?.coerceAtLeast(0f) ?: 0f
    return width.dp
}

// 舞台高：盘顶偏移 0.12W + 唱片可见高约 0.877W + 底部余量约 0.06W。
// 原 1.23W 在矮屏（VM 360x640dp）把舞台宽压到约 228dp、唱片仅屏宽
// 约 55%，是上一轮 84% 没生效的根因；针臂/盘心同步上移后 1.06W 足够。
private const val PlaybackTurntableHeightToWidthRatio = 1.06f
private const val PlaybackVisualStageHeightToWidthRatio =
    PlaybackTurntableHeightToWidthRatio

private fun playbackVisualPageTransform(enteringLyrics: Boolean): ContentTransform {
    val enterOffsetDirection = if (enteringLyrics) 1 else -1
    val exitOffsetDirection = if (enteringLyrics) -1 else 1
    val enterScale = if (enteringLyrics) 0.985f else 1.015f
    val exitScale = if (enteringLyrics) 1.015f else 0.985f
    val enter =
        fadeIn(
            animationSpec =
                tween(
                    durationMillis = PlaybackVisualPageEnterDurationMillis,
                    delayMillis = PlaybackVisualPageEnterDelayMillis,
                    easing = PlaybackControlEasing,
                )
        ) +
            scaleIn(
                initialScale = enterScale,
                animationSpec =
                    tween(
                        durationMillis = PlaybackVisualPageEnterDurationMillis,
                        delayMillis = PlaybackVisualPageEnterDelayMillis,
                        easing = PlaybackControlEasing,
                    ),
            ) +
            slideInVertically(
                animationSpec =
                    tween(
                        durationMillis = PlaybackVisualPageEnterDurationMillis,
                        delayMillis = PlaybackVisualPageEnterDelayMillis,
                        easing = PlaybackControlEasing,
                    )
            ) { fullHeight ->
                enterOffsetDirection * (fullHeight / 36)
            }
    val exit =
        fadeOut(
            animationSpec =
                tween(
                    durationMillis = PlaybackVisualPageExitDurationMillis,
                    easing = PlaybackControlEasing,
                )
        ) +
            scaleOut(
                targetScale = exitScale,
                animationSpec =
                    tween(
                        durationMillis = PlaybackVisualPageExitDurationMillis,
                        easing = PlaybackControlEasing,
                    ),
            ) +
            slideOutVertically(
                animationSpec =
                    tween(
                        durationMillis = PlaybackVisualPageExitDurationMillis,
                        easing = PlaybackControlEasing,
                    )
            ) { fullHeight ->
                exitOffsetDirection * (fullHeight / 42)
            }

    return enter togetherWith exit
}

@Composable
private fun PlaybackCoverPage(
    turntableWidth: Dp,
    scale: Float,
    currentPositionMs: Long,
    durationMs: Long,
    scratchEnabled: Boolean,
    hidePlayerAxisEnabled: Boolean,
    albumArtwork: ImageBitmap?,
    hasMediaItem: Boolean,
    isPlaying: Boolean,
    discSpinning: Boolean = isPlaying,
    coverDragMode: CoverDragMode,
    previewPositionMs: Long?,
    needlePreviewRotationDegrees: Float?,
    needleParkedOutside: Boolean,
    discManualRotationOffsetDegrees: Float,
    mediaId: String?,
    onVisualPageToggle: () -> Unit,
    onDiscScratchStart: () -> Unit,
    onDiscScratchMotion: (Long, Float) -> Unit,
    onDiscScratchPositionChange: (Long, Float) -> Unit,
    onDiscScratchEnd: (Long, Float) -> Unit,
    onDiscScratchCancel: () -> Unit,
    onNeedleSeekStart: (Float, Long?) -> Unit,
    onNeedleSeekPositionChange: (Float, Long?) -> Unit,
    onNeedleSeekEnd: (Float, Long?) -> Unit,
    onNeedleSeekCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress =
        durationMs
            .takeIf { it > 0L }
            ?.let { currentPositionMs.toFloat() / it.toFloat() }
            ?.coerceIn(0f, 1f) ?: 0f
    // 图一/图二：暂停（且不在搓盘）针臂抬起停靠盘外；播放落到盘面随进度内移。
    // needleParkedOutside 只影响暂停停靠；一播放就落针回盘面。
    val needleOnDisc =
        hasMediaItem && (isPlaying || coverDragMode == CoverDragMode.DiscScratch)
    val baseTargetNeedleRotation =
        if (needleOnDisc) {
            NeedlePlaybackStartRotationDegrees + (progress * NeedlePlaybackSweepDegrees)
        } else {
            NeedleRestRotationDegrees
        }
    val needleSeekDragging = coverDragMode == CoverDragMode.NeedleSeek

    // 切歌（下一首/上一首/队列点歌）过渡：播放中换歌时唱针先走一次
    // 播放→暂停抬起停靠→播放落下，而不是直接从旧进度位滑到新歌起点。
    // 只改弹簧目标、不重启弹簧，Animatable 保留速度，抬落全程流畅可打断：
    // 途中暂停则停在停靠位，途中再切歌则继续抬起后落到最新一首，
    // 拖针则立即取消过渡跟手。暂停态切歌针本就在停靠位，播放时自然落下。
    var needleTrackChangePhase by
        remember { mutableStateOf(NeedleTrackChangePhase.None) }
    var previousMediaId by remember { mutableStateOf(mediaId) }
    var wasNeedleOnDisc by remember { mutableStateOf(needleOnDisc) }
    val needleAnimatable = remember { Animatable(baseTargetNeedleRotation) }

    SideEffect {
        if (previousMediaId == mediaId) {
            wasNeedleOnDisc = needleOnDisc
        }
    }
    LaunchedEffect(mediaId) {
        val previous = previousMediaId
        if (
            previous != null &&
                mediaId != null &&
                previous != mediaId &&
                needlePreviewRotationDegrees == null &&
                !needleSeekDragging &&
                (wasNeedleOnDisc ||
                    needleOnDisc ||
                    needleAnimatable.value >
                        NeedleRestRotationDegrees + NeedleLiftSwingThresholdDegrees)
        ) {
            needleTrackChangePhase = NeedleTrackChangePhase.Lifting
        }
        previousMediaId = mediaId
    }

    val targetNeedleRotation =
        needlePreviewRotationDegrees
            ?: if (needleTrackChangePhase == NeedleTrackChangePhase.Lifting) {
                NeedleRestRotationDegrees
            } else {
                baseTargetNeedleRotation
            }
    val latestBaseTargetNeedleRotation by rememberUpdatedState(baseTargetNeedleRotation)
    LaunchedEffect(needleTrackChangePhase, needleSeekDragging) {
        if (needleSeekDragging) {
            if (needleTrackChangePhase != NeedleTrackChangePhase.None) {
                needleTrackChangePhase = NeedleTrackChangePhase.None
            }
            return@LaunchedEffect
        }
        when (needleTrackChangePhase) {
            NeedleTrackChangePhase.None -> Unit
            NeedleTrackChangePhase.Lifting -> {
                // 等针真正抬到停靠位附近再落下；超时兜底防状态异常卡住。
                withTimeoutOrNull(NeedleTrackChangeLiftTimeoutMs) {
                    snapshotFlow { needleAnimatable.value }
                        .first {
                            it <=
                                NeedleRestRotationDegrees +
                                    NeedleTrackChangeSettleThresholdDegrees
                        }
                }
                if (needleTrackChangePhase == NeedleTrackChangePhase.Lifting) {
                    needleTrackChangePhase = NeedleTrackChangePhase.Dropping
                }
            }
            NeedleTrackChangePhase.Dropping -> {
                withTimeoutOrNull(NeedleTrackChangeDropTimeoutMs) {
                    snapshotFlow {
                            abs(needleAnimatable.value - latestBaseTargetNeedleRotation)
                        }
                        .first { it <= NeedleTrackChangeSettleThresholdDegrees }
                }
                if (needleTrackChangePhase == NeedleTrackChangePhase.Dropping) {
                    needleTrackChangePhase = NeedleTrackChangePhase.None
                }
            }
        }
    }

    var needleLiftHeldAfterSeek by remember { mutableStateOf(false) }

    LaunchedEffect(needleSeekDragging, needleParkedOutside) {
        if (needleSeekDragging) {
            needleLiftHeldAfterSeek = true
            return@LaunchedEffect
        }
        if (needleLiftHeldAfterSeek && !needleParkedOutside) {
            delay(NeedleLiftHoldAfterReleaseMs)
        }
        needleLiftHeldAfterSeek = false
    }

    // 抬针：拖针、松手保持、以及播放/暂停大角度摆动途中都微微抬起，
    // 接近落点（摆动距离变小）再缓缓放下，模拟真唱针先抬后落。
    val needleSwingDistance = abs(targetNeedleRotation - needleAnimatable.value)
    val needleLifted =
        needleSeekDragging ||
            needleLiftHeldAfterSeek ||
            needleTrackChangePhase == NeedleTrackChangePhase.Lifting ||
            needleSwingDistance > NeedleLiftSwingThresholdDegrees
    val needleLiftFraction by
        animateFloatAsState(
            targetValue = if (needleLifted) 1f else 0f,
            animationSpec =
                tween(
                    durationMillis = if (needleLifted) 160 else 300,
                    easing = NeedleLiftDropEasing,
                ),
            label = "needleLiftFraction",
        )

    // 单一弹簧全程驱动：落针/抬针大摆动与进度内移共用同一条弹簧，
    // 目标变化只改向不重启，Animatable 保留当前速度，中途反向
    // （播放中暂停、暂停中播放）丝滑可打断、不跳变。拖针时直接跟手。
    val latestTargetNeedleRotation by rememberUpdatedState(targetNeedleRotation)
    LaunchedEffect(needleSeekDragging) {
        snapshotFlow { latestTargetNeedleRotation }
            .collectLatest { target ->
                if (needleSeekDragging) {
                    needleAnimatable.snapTo(target)
                } else {
                    needleAnimatable.animateTo(
                        target,
                        animationSpec =
                            spring(
                                dampingRatio = 0.86f,
                                stiffness = 110f,
                                visibilityThreshold = 0.01f,
                            ),
                    )
                }
            }
    }

    val needleRotation = needleAnimatable.value
    val density = LocalDensity.current
    val densityPxPerDp = density.density
    var discSize by remember { mutableStateOf(IntSize.Zero) }
    val latestDiscSize by rememberUpdatedState(discSize)
    val latestVisualPageToggle by rememberUpdatedState(onVisualPageToggle)
    val scratchAvailable by rememberUpdatedState(scratchEnabled && durationMs > 0L)
    val needleSeekAvailable by
        rememberUpdatedState(scratchEnabled && hasMediaItem && durationMs > 0L)
    val latestNeedleRotation by rememberUpdatedState(needleRotation)
    val latestPositionMs by rememberUpdatedState(currentPositionMs)
    val latestDurationMs by rememberUpdatedState(durationMs)
    val latestDiscScratchStart by rememberUpdatedState(onDiscScratchStart)
    val latestDiscScratchMotion by rememberUpdatedState(onDiscScratchMotion)
    val latestDiscScratchPositionChange by rememberUpdatedState(onDiscScratchPositionChange)
    val latestDiscScratchEnd by rememberUpdatedState(onDiscScratchEnd)
    val latestDiscScratchCancel by rememberUpdatedState(onDiscScratchCancel)
    val latestNeedleSeekStart by rememberUpdatedState(onNeedleSeekStart)
    val latestNeedleSeekPositionChange by rememberUpdatedState(onNeedleSeekPositionChange)
    val latestNeedleSeekEnd by rememberUpdatedState(onNeedleSeekEnd)
    val latestNeedleSeekCancel by rememberUpdatedState(onNeedleSeekCancel)
    val discRunning = discSpinning && coverDragMode == CoverDragMode.None && previewPositionMs == null
    val discRotationCycleDurationMs =
        if (coverDragMode == CoverDragMode.DiscScratch) {
            ScratchCycleDurationMs
        } else {
            PlaybackDiscCycleDurationMs
        }

    Box(modifier = modifier) {
        PlaybackTurntableDisc(
            albumArtwork = albumArtwork,
            running = discRunning,
            rotationCycleDurationMs = discRotationCycleDurationMs,
            manualRotationOffsetDegrees = discManualRotationOffsetDegrees,
            hidePlayerAxisEnabled = hidePlayerAxisEnabled,
            turntableWidth = turntableWidth,
            modifier =
                Modifier.align(Alignment.TopCenter)
                    .offset(y = turntableWidth * PlaybackDiscTopOffsetRatio)
                    .width(turntableWidth)
                    .height(turntableWidth * (356.5938f / OriginalTurntableBaseWidthDp)),
        )
        Box(
            modifier =
                Modifier.matchParentSize()
                    .onSizeChanged { discSize = it }
                    .zIndex(3f)
                    .pointerInput(scratchAvailable, needleSeekAvailable, densityPxPerDp, scale) {
                        val tapTouchSlop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val size = latestDiscSize
                            val center = discCenter(size)
                            val radius = discRadius(size)
                            val withinNeedleSeekRegion =
                                needleSeekAvailable &&
                                    isWithinNeedleSeekRegion(
                                        point = down.position,
                                        containerSize = size,
                                        densityPxPerDp = densityPxPerDp,
                                        turntableScale = scale,
                                        rotationDegrees = latestNeedleRotation,
                                    )
                            val withinScratchRegion =
                                scratchAvailable &&
                                    isWithinScratchRegion(down.position, center, radius)
                            val dragMode =
                                when {
                                    withinNeedleSeekRegion -> CoverDragMode.NeedleSeek
                                    withinScratchRegion -> CoverDragMode.DiscScratch
                                    else -> CoverDragMode.None
                                }

                            when (dragMode) {
                                CoverDragMode.None -> {
                                    val initialPosition = down.position
                                    var finalPosition = initialPosition
                                    var maxMoveDistance = 0f
                                    val pointerId = down.id
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change =
                                            event.changes.firstOrNull { it.id == pointerId }
                                                ?: break
                                        finalPosition = change.position
                                        val moveDistance =
                                            distanceBetween(initialPosition, finalPosition)
                                        if (moveDistance > maxMoveDistance) {
                                            maxMoveDistance = moveDistance
                                        }
                                        if (!change.pressed) {
                                            if (
                                                maxMoveDistance <= tapTouchSlop &&
                                                    isDiscTapWithinSlop(
                                                        initialPosition = initialPosition,
                                                        finalPosition = finalPosition,
                                                        maxMoveDistance = maxMoveDistance,
                                                        center = center,
                                                        radius = radius,
                                                        tapTouchSlop = tapTouchSlop,
                                                    )
                                            ) {
                                                latestVisualPageToggle()
                                            }
                                            break
                                        }
                                    }
                                }

                                CoverDragMode.DiscScratch -> {
                                    val initialPosition = down.position
                                    var finalPosition = initialPosition
                                    var maxMoveDistance = 0f
                                    var scratchPositionMs = 0L
                                    var lastAngleDegrees = angleDegrees(initialPosition, center)
                                    var lastMotionUptimeMs = down.uptimeMillis
                                    var lastAngularVelocityDegreesPerSecond = 0f
                                    var lastScratchDirection = 0
                                    val scratchMotionSamples = ArrayDeque<ScratchMotionSample>()
                                    val pointerId = down.id
                                    var scratchStarted = false
                                    var cancelled = true
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change =
                                            event.changes.firstOrNull { it.id == pointerId }
                                        if (change == null) {
                                            break
                                        }
                                        finalPosition = change.position
                                        maxMoveDistance =
                                            max(
                                                maxMoveDistance,
                                                distanceBetween(initialPosition, finalPosition),
                                            )
                                        if (!change.pressed) {
                                            if (scratchStarted) {
                                                latestDiscScratchEnd(
                                                    scratchPositionMs,
                                                    scratchReleaseVelocityDegreesPerSecond(
                                                        angularVelocityDegreesPerSecond =
                                                            lastAngularVelocityDegreesPerSecond,
                                                        pixelFlingVelocityDegreesPerSecond =
                                                            scratchPixelFlingVelocityDegreesPerSecond(
                                                                samples = scratchMotionSamples,
                                                                releasePosition = change.position,
                                                                releaseUptimeMs =
                                                                    change.uptimeMillis,
                                                            ),
                                                        releaseDelayMs =
                                                            change.uptimeMillis -
                                                                lastMotionUptimeMs,
                                                        directionHint = lastScratchDirection,
                                                    ),
                                                )
                                                change.consume()
                                            } else if (
                                                isDiscTapWithinSlop(
                                                    initialPosition = initialPosition,
                                                    finalPosition = finalPosition,
                                                    maxMoveDistance = maxMoveDistance,
                                                    center = center,
                                                    radius = radius,
                                                    tapTouchSlop = tapTouchSlop,
                                                )
                                            ) {
                                                latestVisualPageToggle()
                                            }
                                            cancelled = false
                                            break
                                        }
                                        if (!scratchStarted) {
                                            if (maxMoveDistance <= tapTouchSlop) {
                                                continue
                                            }
                                            scratchStarted = true
                                            scratchPositionMs =
                                                scratchStartPosition(
                                                    positionMs = latestPositionMs,
                                                    durationMs = latestDurationMs,
                                                )
                                            lastAngleDegrees = angleDegrees(change.position, center)
                                            lastMotionUptimeMs = change.uptimeMillis
                                            lastAngularVelocityDegreesPerSecond = 0f
                                            lastScratchDirection = 0
                                            scratchMotionSamples.clear()
                                            recordScratchMotionSample(
                                                samples = scratchMotionSamples,
                                                position = change.position,
                                                uptimeMs = change.uptimeMillis,
                                            )
                                            latestDiscScratchStart()
                                            latestDiscScratchPositionChange(scratchPositionMs, 0f)
                                            change.consume()
                                            continue
                                        }

                                        val currentAngle = angleDegrees(change.position, center)
                                        val deltaAngle =
                                            normalizeAngleDelta(currentAngle - lastAngleDegrees)
                                                .coerceIn(
                                                    -ScratchMaxAngleStepDegrees,
                                                    ScratchMaxAngleStepDegrees,
                                                )
                                        lastAngleDegrees = currentAngle
                                        val deltaTimeMs =
                                            (change.uptimeMillis - lastMotionUptimeMs)
                                                .coerceAtLeast(1L)
                                        lastAngularVelocityDegreesPerSecond =
                                            (deltaAngle * 1_000f / deltaTimeMs.toFloat()).coerceIn(
                                                -ScratchVelocityMaxDegreesPerSecond,
                                                ScratchVelocityMaxDegreesPerSecond,
                                            )
                                        if (deltaAngle != 0f) {
                                            lastScratchDirection = if (deltaAngle < 0f) -1 else 1
                                        }
                                        lastMotionUptimeMs = change.uptimeMillis
                                        recordScratchMotionSample(
                                            samples = scratchMotionSamples,
                                            position = change.position,
                                            uptimeMs = change.uptimeMillis,
                                        )

                                        val targetPosition =
                                            scratchPositionAfterAngle(
                                                positionMs = scratchPositionMs,
                                                deltaAngleDegrees = deltaAngle,
                                                durationMs = latestDurationMs,
                                            )
                                        latestDiscScratchMotion(targetPosition, deltaAngle)
                                        if (targetPosition != scratchPositionMs) {
                                            scratchPositionMs = targetPosition
                                            latestDiscScratchPositionChange(
                                                targetPosition,
                                                deltaAngle,
                                            )
                                        }
                                        change.consume()
                                    }
                                    if (cancelled && scratchStarted) {
                                        latestDiscScratchCancel()
                                    }
                                }

                                CoverDragMode.NeedleSeek -> {
                                    val initialPosition = down.position
                                    var maxMoveDistance = 0f
                                    var needleRotationDegrees =
                                        latestNeedleRotation.coerceIn(
                                            NeedleRestRotationDegrees,
                                            NeedlePlaybackEndRotationDegrees,
                                        )
                                    var needlePositionMs =
                                        needleSeekPositionFromRotation(
                                            rotationDegrees = needleRotationDegrees,
                                            durationMs = latestDurationMs,
                                        )
                                    var needleSeekHadPlayablePosition = needlePositionMs != null
                                    var needlePivot =
                                        playbackNeedleGeometry(
                                                containerSize = size,
                                                densityPxPerDp = densityPxPerDp,
                                                turntableScale = scale,
                                                rotationDegrees = needleRotationDegrees,
                                            )
                                            .pivot
                                    var lastNeedleAngleDegrees =
                                        angleDegrees(initialPosition, needlePivot)
                                    val pointerId = down.id
                                    var needleSeekStarted = false
                                    var cancelled = true
                                    val outsideActivationDistancePx =
                                        NeedleSeekOutsideActivationDistanceDp * densityPxPerDp
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change =
                                            event.changes.firstOrNull { it.id == pointerId }
                                        if (change == null) {
                                            break
                                        }
                                        maxMoveDistance =
                                            max(
                                                maxMoveDistance,
                                                distanceBetween(initialPosition, change.position),
                                            )
                                        if (!change.pressed) {
                                            if (needleSeekStarted) {
                                                if (
                                                    needleSeekHadPlayablePosition ||
                                                        needlePositionMs != null
                                                ) {
                                                    latestNeedleSeekEnd(
                                                        needleRotationDegrees,
                                                        needlePositionMs,
                                                    )
                                                } else {
                                                    latestNeedleSeekCancel()
                                                }
                                                change.consume()
                                            }
                                            cancelled = false
                                            break
                                        }
                                        if (!needleSeekStarted) {
                                            if (maxMoveDistance <= tapTouchSlop) {
                                                continue
                                            }
                                            val candidateNeedleAngleDegrees =
                                                angleDegrees(change.position, needlePivot)
                                            val candidateDeltaNeedleAngle =
                                                normalizeAngleDelta(
                                                        candidateNeedleAngleDegrees -
                                                            lastNeedleAngleDegrees
                                                    )
                                                    .coerceIn(
                                                        -ScratchMaxAngleStepDegrees,
                                                        ScratchMaxAngleStepDegrees,
                                                    )
                                            val candidateNeedleRotationDegrees =
                                                (needleRotationDegrees +
                                                        candidateDeltaNeedleAngle /
                                                            needleVisualFactor(
                                                                needleRotationDegrees
                                                            ))
                                                    .coerceIn(
                                                        NeedleRestRotationDegrees,
                                                        NeedlePlaybackEndRotationDegrees,
                                                    )
                                            val candidateNeedlePositionMs =
                                                needleSeekPositionFromRotation(
                                                    rotationDegrees =
                                                        candidateNeedleRotationDegrees,
                                                    durationMs = latestDurationMs,
                                                )
                                            if (
                                                !shouldStartNeedleSeekDrag(
                                                    initialPositionMs = needlePositionMs,
                                                    candidatePositionMs = candidateNeedlePositionMs,
                                                    maxMoveDistance = maxMoveDistance,
                                                    outsideActivationDistancePx =
                                                        outsideActivationDistancePx,
                                                )
                                            ) {
                                                continue
                                            }
                                            needleSeekStarted = true
                                            needlePivot =
                                                playbackNeedleGeometry(
                                                        containerSize = size,
                                                        densityPxPerDp = densityPxPerDp,
                                                        turntableScale = scale,
                                                        rotationDegrees =
                                                            candidateNeedleRotationDegrees,
                                                    )
                                                    .pivot
                                            needleRotationDegrees = candidateNeedleRotationDegrees
                                            needlePositionMs = candidateNeedlePositionMs
                                            if (needlePositionMs != null) {
                                                needleSeekHadPlayablePosition = true
                                            }
                                            lastNeedleAngleDegrees =
                                                angleDegrees(change.position, needlePivot)
                                            latestNeedleSeekStart(
                                                needleRotationDegrees,
                                                needlePositionMs,
                                            )
                                            change.consume()
                                            continue
                                        }

                                        val currentNeedleAngleDegrees =
                                            angleDegrees(change.position, needlePivot)
                                        val deltaNeedleAngle =
                                            normalizeAngleDelta(
                                                    currentNeedleAngleDegrees -
                                                        lastNeedleAngleDegrees
                                                )
                                                .coerceIn(
                                                    -ScratchMaxAngleStepDegrees,
                                                    ScratchMaxAngleStepDegrees,
                                                )
                                        lastNeedleAngleDegrees = currentNeedleAngleDegrees
                                        needleRotationDegrees =
                                            (needleRotationDegrees +
                                                    deltaNeedleAngle /
                                                        needleVisualFactor(needleRotationDegrees))
                                                .coerceIn(
                                                NeedleRestRotationDegrees,
                                                NeedlePlaybackEndRotationDegrees,
                                            )
                                        needlePositionMs =
                                            needleSeekPositionFromRotation(
                                                rotationDegrees = needleRotationDegrees,
                                                durationMs = latestDurationMs,
                                            )
                                        if (needlePositionMs != null) {
                                            needleSeekHadPlayablePosition = true
                                        }
                                        latestNeedleSeekPositionChange(
                                            needleRotationDegrees,
                                            needlePositionMs,
                                        )
                                        change.consume()
                                    }
                                    if (cancelled && needleSeekStarted) {
                                        latestNeedleSeekCancel()
                                    }
                                }
                            }
                        }
                    }
        )
        OriginalNeedleStack(
            needleRotation = needleRotation,
            needleLiftFraction = needleLiftFraction,
            modifier = Modifier.matchParentSize().zIndex(2f),
        )
    }
}

@Composable
private fun PlaybackLyricsPage(
    mediaId: String?,
    lyrics: EmbeddedLyrics?,
    fallbackLyricsLines: List<String>,
    currentPositionMs: Long,
    onVisualPageToggle: () -> Unit,
    modifier: Modifier = Modifier,
    showTranslation: Boolean = true,
) {
    val latestVisualPageToggle by rememberUpdatedState(onVisualPageToggle)
    PlaybackLyricsOverlay(
        mediaId = mediaId,
        lyrics = lyrics,
        fallbackLines = fallbackLyricsLines,
        currentPositionMs = currentPositionMs,
        showTranslation = showTranslation,
        modifier =
            modifier.pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        latestVisualPageToggle()
                    }
                )
            },
    )
}

@Composable
private fun PlaybackTurntableDisc(
    albumArtwork: ImageBitmap?,
    running: Boolean,
    rotationCycleDurationMs: Float,
    manualRotationOffsetDegrees: Float,
    hidePlayerAxisEnabled: Boolean,
    turntableWidth: Dp,
    modifier: Modifier = Modifier,
) {
    val discRotation =
        rememberSmoothDiscRotation(
            running = running,
            cycleDurationMs = rotationCycleDurationMs,
            manualRotationOffsetDegrees = manualRotationOffsetDegrees,
        )

    Box(modifier = modifier) {
        Image(
            painter = painterResource(R.drawable.playing_lp),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.matchParentSize(),
        )
        Image(
            painter = painterResource(R.drawable.playing_cover_lp),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier =
                Modifier.matchParentSize().graphicsLayer {
                    rotationZ = discRotation.value
                },
        )
        // 黑胶三层：封面 → 黑色唱片 → 最外半透明银灰小环。
        // playing_lp 盘体本身是灰色，整盘黑填充盖掉，不留内灰环。
        Canvas(Modifier.matchParentSize()) {
            val stageWidthPx = turntableWidth.toPx()
            val discRadius = stageWidthPx * PlaybackDiscDiameterRatio / 2f
            drawCircle(
                color = Color(0xFF141416),
                radius = discRadius + stageWidthPx * 0.004f,
                center = center,
            )
            // 三层结构最外层：黑色唱片外一圈半透明环（官方图）。
            drawCircle(
                color = Color(0xFFC7CCD4).copy(alpha = 0.38f),
                radius = discRadius + stageWidthPx * 0.014f,
                center = center,
                style = Stroke(width = stageWidthPx * 0.028f),
            )
        }
        if (albumArtwork != null) {
            PlaybackTurntableAlbumArt(
                artwork = albumArtwork,
                turntableWidth = turntableWidth,
                discRotation = discRotation,
                modifier = Modifier.align(Alignment.Center).zIndex(1f),
            )
        }
    }
}

@Composable
private fun PlaybackTurntableAlbumArt(
    artwork: ImageBitmap,
    turntableWidth: Dp,
    discRotation: State<Float>,
    modifier: Modifier = Modifier,
) {
    Image(
        bitmap = artwork,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier =
            modifier
                .size(turntableWidth * PlaybackAlbumArtDiameterRatio)
                .graphicsLayer {
                    rotationZ = discRotation.value
                }
                .clip(CircleShape),
    )
}

@Composable
private fun PlaybackTurntableAxisOverlay(
    turntableWidth: Dp,
    modifier: Modifier = Modifier,
) {
    val axisBitmap = ImageBitmap.imageResource(id = R.drawable.playing_lp)
    val srcLeft = (axisBitmap.width - PlaybackTurntableAxisSourceDiameterPx) / 2
    val srcTop = (axisBitmap.height - PlaybackTurntableAxisSourceDiameterPx) / 2

    Canvas(
        modifier =
            modifier.size(turntableWidth * PlaybackTurntableAxisDiameterRatio).clip(CircleShape)
    ) {
        drawImage(
            image = axisBitmap,
            srcOffset = IntOffset(srcLeft, srcTop),
            srcSize =
                IntSize(
                    PlaybackTurntableAxisSourceDiameterPx,
                    PlaybackTurntableAxisSourceDiameterPx,
                ),
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        )
    }
}

/**
 * 参考图细白唱针：顶部居中小圆枢轴 + 细弯臂 + 小唱头。
 * 停靠姿态按图一绘制（针头盘外右上），播放时整臂绕枢轴顺时针转
 * needleVisualRotationDegrees 落到盘面（图二）；几何与拖针命中共用
 * needlePivot/needleBendPoint/needleHeadCenter 的同一套比例。
 */
@Composable
private fun OriginalNeedleStack(
    needleRotation: Float,
    needleLiftFraction: Float,
    modifier: Modifier = Modifier,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier) {
        // 基准舞台宽 360 单位，坐标与 Math 层比例一致（0.85W=306 等）。
        val unit = size.width / OriginalTurntableBaseWidthDp
        fun point(x: Float, y: Float): Offset =
            Offset((if (rtl) OriginalTurntableBaseWidthDp - x else x) * unit, y * unit)
        val pivot = point(180f, NeedlePivotYRatio * OriginalTurntableBaseWidthDp)
        val bend = point(220f, 76f)
        val headCenter = point(306f, 81f)
        val armPath =
            Path().apply {
                // 单条贝塞尔弧线：枢轴向下弯出再平滑收向唱头，无折点。
                moveTo(pivot.x, pivot.y)
                val c1 = point(186f, 34f)
                val c2 = point(214f, 82f)
                val tip = point(292f, 83f)
                cubicTo(c1.x, c1.y, c2.x, c2.y, tip.x, tip.y)
            }
        val liftedScaleY = 1f - ((1f - NeedleLiftScaleY) * needleLiftFraction)
        val visualRotation = needleVisualRotationDegrees(needleRotation)
        val rotation = if (rtl) -visualRotation else visualRotation
        rotate(rotation, pivot) {
            scale(1f, liftedScaleY, pivot) {
                translate(1.5f * unit, 2.5f * unit) {
                    drawPath(
                        armPath,
                        Color.Black.copy(alpha = 0.20f),
                        style =
                            Stroke(
                                width = 4.0f * unit,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                    )
                }
                drawPath(
                    armPath,
                    Color.White.copy(alpha = 0.96f),
                    style =
                        Stroke(
                            width = 3.6f * unit,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                )
                // 小唱头：停靠时微倾，落针后随臂转到与沟槽相切的角度。
                rotate(if (rtl) 16f else -16f, headCenter) {
                    val headWidth = 30f * unit
                    val headHeight = 11f * unit
                    drawRoundRect(
                        Color.White.copy(alpha = 0.97f),
                        topLeft =
                            Offset(
                                headCenter.x - headWidth / 2f,
                                headCenter.y - headHeight / 2f,
                            ),
                        size = Size(headWidth, headHeight),
                        cornerRadius = CornerRadius(3f * unit),
                    )
                    drawLine(
                        Color.Black.copy(alpha = 0.35f),
                        Offset(headCenter.x + headWidth * 0.18f, headCenter.y - headHeight / 2f),
                        Offset(headCenter.x + headWidth * 0.18f, headCenter.y + headHeight / 2f),
                        strokeWidth = 1.2f * unit,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        // 枢轴：光晕 + 白圆点（不随臂旋转）
        drawCircle(Color.White.copy(alpha = 0.14f), radius = 11f * unit, center = pivot)
        drawCircle(Color.White, radius = 6.5f * unit, center = pivot)
        drawCircle(Color.Black.copy(alpha = 0.18f), radius = 2f * unit, center = pivot)
    }
}

/** 摆动距离（映射角）超过此值视为抬落途中，唱针保持抬起。 */
private const val NeedleLiftSwingThresholdDegrees = 1.5f

/** 切歌过渡阶段：先抬到停靠位，再落回新歌播放位。 */
private enum class NeedleTrackChangePhase {
    None,
    Lifting,
    Dropping,
}

/** 切歌过渡判定位（映射角）：针到目标此范围内视为该阶段完成。 */
private const val NeedleTrackChangeSettleThresholdDegrees = 0.35f
private const val NeedleTrackChangeLiftTimeoutMs = 900L
private const val NeedleTrackChangeDropTimeoutMs = 1_200L
private val NeedleLiftDropEasing = CubicBezierEasing(0.33f, 0f, 0.2f, 1f)

private data class ScratchMotionSample(
    val position: Offset,
    val uptimeMs: Long,
)

private fun scratchReleaseVelocityDegreesPerSecond(
    angularVelocityDegreesPerSecond: Float,
    pixelFlingVelocityDegreesPerSecond: Float,
    releaseDelayMs: Long,
    directionHint: Int,
): Float {
    val recentAngularVelocity =
        if (releaseDelayMs <= ScratchFlingReleaseTimeoutMs) {
            angularVelocityDegreesPerSecond
        } else {
            0f
        }
    val direction =
        when {
            recentAngularVelocity < 0f -> -1
            recentAngularVelocity > 0f -> 1
            directionHint < 0 -> -1
            directionHint > 0 -> 1
            else -> 0
        }
    if (direction == 0) {
        return 0f
    }
    val blendedVelocity =
        (abs(recentAngularVelocity) + pixelFlingVelocityDegreesPerSecond.coerceAtLeast(0f)) / 2f
    if (blendedVelocity < ScratchFlingMinVelocityDegreesPerSecond) {
        return 0f
    }
    val signedVelocity = blendedVelocity * direction
    return signedVelocity.coerceIn(
        -ScratchVelocityMaxDegreesPerSecond,
        ScratchVelocityMaxDegreesPerSecond,
    )
}

private fun recordScratchMotionSample(
    samples: ArrayDeque<ScratchMotionSample>,
    position: Offset,
    uptimeMs: Long,
) {
    samples.addLast(ScratchMotionSample(position, uptimeMs))
    while (
        samples.size > 2 && uptimeMs - samples.first().uptimeMs > ScratchFlingVelocitySampleWindowMs
    ) {
        samples.removeFirst()
    }
}

private fun scratchPixelFlingVelocityDegreesPerSecond(
    samples: ArrayDeque<ScratchMotionSample>,
    releasePosition: Offset,
    releaseUptimeMs: Long,
): Float {
    val sample =
        samples.firstOrNull {
            val ageMs = releaseUptimeMs - it.uptimeMs
            ageMs in ScratchFlingMinVelocitySampleMs..ScratchFlingVelocitySampleWindowMs
        }
            ?: samples.lastOrNull {
                releaseUptimeMs - it.uptimeMs >= ScratchFlingMinVelocitySampleMs
            }
            ?: return 0f

    val deltaTimeMs = (releaseUptimeMs - sample.uptimeMs).coerceAtLeast(1L).toFloat()
    val velocityX = (releasePosition.x - sample.position.x) * 1_000f / deltaTimeMs
    val velocityY = (releasePosition.y - sample.position.y) * 1_000f / deltaTimeMs
    return ((abs(velocityX) + abs(velocityY)) / ScratchPixelFlingDivisor).coerceIn(
        0f,
        ScratchVelocityMaxDegreesPerSecond,
    )
}
