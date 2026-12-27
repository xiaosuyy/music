package com.smartisan.music.ui.playback

import com.smartisan.music.ui.theme.LocalMusicColors

import androidx.compose.animation.core.Easing
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R

internal val PlaybackPageBackground: Color
    @Composable get() = LocalMusicColors.current.pageBackground
private val PlaybackTitleColor: Color
    @Composable get() = LocalMusicColors.current.playingTitleText
private val PlaybackSubtitleColor: Color
    @Composable get() = LocalMusicColors.current.playingSubtitleText
private val PlaybackTimeColor: Color
    @Composable get() = LocalMusicColors.current.playingTimeText

internal const val PlaybackDiscCycleDurationMs = 15_500f
internal const val ScratchCycleDurationMs = 1_800f
internal const val DiscRotationDegrees = 360f
internal const val ScratchHubDeadZoneRatio = 0.06f
internal const val PlaybackScratchMinMotionDegrees = 0.18f
internal const val PlaybackScratchMaxDeltaTimeMs = 72L
internal const val ScratchMaxAngleStepDegrees = 54f
internal const val ScratchVelocityMaxDegreesPerSecond = 1_000f
internal const val ScratchFlingMinVelocityDegreesPerSecond = 160f
internal const val ScratchFlingReleaseTimeoutMs = 120L
internal const val ScratchFlingVelocitySampleWindowMs = 120L
internal const val ScratchFlingMinVelocitySampleMs = 16L
internal const val ScratchFlingDurationMultiplier = 1.5f
internal const val ScratchFlingPlayingRewindDurationScale = 1.2f
internal const val ScratchFlingFrameDivisor = 1_700f
internal const val ScratchPixelFlingDivisor = 40f
internal const val ScratchWarmupRefreshMs = 3_000L
internal const val ScratchPlaybackVelocityDegreesPerSecond =
    DiscRotationDegrees * 1_000f / PlaybackDiscCycleDurationMs
internal const val CoverPreviewTimeoutMs = 260L
internal const val CoverPreviewSettleToleranceMs = 24L
internal const val NeedleSeekSettleHoldTimeoutMs = 900L
internal const val NeedleLiftHoldAfterReleaseMs = 250L
internal const val OriginalTurntableBaseWidthDp = 360f
internal const val NeedleSeekOutsideActivationDistanceDp = 36f
internal const val NeedleSeekStartPositionGuardMs = 1_000L
// 针位映射角（拖针 seek 语义，勿改数值）：0=抬起停靠（图一，针头盘外右上），
// 12=落针到外圈沟槽（图二），34.3=内圈终点。视觉转角见 needleVisualRotationDegrees：
// 落针段放大到约 22° 对齐两图，沟槽段大幅放缓，针尖整首歌都落在黑色唱片区、不压封面。
internal const val NeedleRestRotationDegrees = 0f
internal const val NeedlePlaybackStartRotationDegrees = 12f
internal const val NeedlePlaybackSweepDegrees = 22.3f
internal const val NeedlePlaybackEndRotationDegrees =
    NeedlePlaybackStartRotationDegrees + NeedlePlaybackSweepDegrees
internal const val NeedleLiftScaleY = 0.98f
// 参考图几何（舞台宽 W 为基准）：唱片可见直径约 0.844W、约屏宽 84%
// （舞台宽约屏宽 99.5%，见 playbackVisualStageWidth 的双约束）；
// 枢轴在顶部居中，盘心在枢轴下方约 1.62 倍唱片半径处。针臂/枢轴/落针
// 坐标全部以 W 为基准等比缩放，放大唱片时相对姿态不变。
internal const val PlaybackDiscDiameterRatio = 0.844f
internal const val PlaybackDiscScreenWidthRatio = 0.84f
internal const val NeedlePivotYRatio = 0.020f
internal const val PlaybackDiscCenterYRatio = 0.615f
internal const val PlaybackDiscTopOffsetRatio = 0.120f
// 官方图：中心圆形封面约占唱片直径 72%，黑圈相应变薄。
internal const val PlaybackAlbumArtDiameterRatio = 0.72f * PlaybackDiscDiameterRatio
internal const val PlaybackTurntableAxisDiameterRatio = 0.035f
internal const val PlaybackTurntableAxisSourceDiameterPx = 60

internal val PlaybackVisualStageTopPadding = 0.dp
// Music 8.1.0: audio_player.xml and the source xxhdpi playback assets.
internal val PlaybackSeekBarHeight = 41.dp
internal val PlaybackSeekBarHorizontalPadding = 51.299988.dp
internal val PlaybackSeekTrackDrawableHeight = (41f / 3f).dp
internal val PlaybackSeekThumbWidth = (67f / 3f).dp
internal val PlaybackSeekThumbHeight = 41.dp
internal val PlaybackSeekBarDividerHeight = 0.7.dp
internal val PlaybackVolumeBarHeight = 60.dp
internal val PlaybackVolumeHorizontalPadding = 26.5.dp
internal val PlaybackVolumeThumbOffset = 5.dp
internal val PlaybackActionButtonSize = 31.dp
internal val PlaybackMinimumTouchTargetSize = 48.dp
internal val PlaybackControlEntranceOffset = 186.dp
internal val PlaybackControlButtonsTopPadding = 6.dp
internal val PlaybackBottomControlsVolumeTopPadding = 18.dp
internal val PlaybackBottomControlsContentBottomPadding = 19.dp
internal val PlaybackBottomControlsBottomSpacing = 14.dp
internal val PlaybackBottomControlsMinimumBottomSpacing = 16.dp

internal const val PlaybackEntranceTotalDurationMillis = 980
internal const val PlaybackTurntableEntranceDurationMillis = 300
internal const val PlaybackControlEntranceDurationMillis = 240
internal const val PlaybackPlayButtonEntranceDelayMillis = 100
internal const val PlaybackSideButtonEntranceDelayMillis = 150
internal const val PlaybackVolumeEntranceDelayMillis = 155
internal const val PlaybackOuterButtonAlphaDelayMillis = 500
internal const val PlaybackOuterButtonAlphaDurationMillis = 480
internal const val PlaybackVisualPageEnterDurationMillis = 240
internal const val PlaybackVisualPageExitDurationMillis = 180
internal const val PlaybackVisualPageEnterDelayMillis = 40
internal const val PlaybackLyricsActionEnterDelayMillis = 70

internal val PlaybackControlEasing = Easing { fraction ->
    val inverse = 1f - fraction.coerceIn(0f, 1f)
    1f - inverse * inverse * inverse
}

internal fun playbackEntranceProgress(
    timeMillis: Float,
    delayMillis: Int,
    durationMillis: Int,
): Float {
    if (durationMillis <= 0) {
        return 1f
    }
    val linear = ((timeMillis - delayMillis.toFloat()) / durationMillis.toFloat()).coerceIn(0f, 1f)
    val inverse = 1f - linear
    return 1f - inverse * inverse * inverse
}

internal val PlaybackTitleStyle: TextStyle
    @Composable
    get() =
        TextStyle(
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = PlaybackTitleColor,
        )
internal val PlaybackArtistStyle: TextStyle
    @Composable
    get() =
        TextStyle(
            fontSize = 11.sp,
            color = PlaybackSubtitleColor,
        )
internal val PlaybackTimeStyle: TextStyle
    @Composable
    get() =
        TextStyle(
            fontSize = 12.sp,
            fontWeight = FontWeight.Normal,
            color = PlaybackTimeColor,
        )
