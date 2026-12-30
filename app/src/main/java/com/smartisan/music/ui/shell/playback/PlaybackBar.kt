package com.smartisan.music.ui.shell.playback

import com.smartisan.music.ui.theme.LocalMusicColors

import android.content.Context
import android.graphics.Bitmap
import android.util.Size
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.smartisan.music.R
import com.smartisan.music.playback.NowPlayingArtworkRepository
import com.smartisan.music.ui.components.SmartisanTouchShield
import com.smartisan.music.ui.components.gridLine
import com.smartisan.music.ui.components.gridPath
import com.smartisan.music.ui.components.gridRoundRect
import com.smartisan.music.ui.components.iconGrid
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter
import com.smartisan.music.ui.components.smartisanClick

/**
 * 悬浮胶囊播放条（参考图纤细版）：高约 42dp、左右边距 10dp、
 * 下沿贴近底栏上方约 4dp 不留间隙，胶囊左端藏在圆形封面后不露边；
 * 左侧黑胶式圆形封面，中间
 * 「歌名 - 歌手」12.5sp 整行跑马灯滚动（歌名歌手同串，不重叠），右侧只有
 * 播放/暂停圆圈描边钮 + 队列图标（无上一首/下一首，播放页内有）。
 * 点封面/文字进播放页，点队列图标单独开队列弹层（onQueueClick）。
 * 无歌曲时由主壳不占位。
 */
/**
 * 播放条背景覆盖：歌单详情页打开时设为歌单主题背景色，
 * 播放条与歌单背景同色连成一体；离开歌单清掉恢复默认。
 */
internal object PlaybackBarBackgroundState {
    var color by mutableStateOf<Color?>(null)
}

@Composable
internal fun PlaybackBar(
    snapshot: PlaybackBarSnapshot,
    shown: Boolean,
    favoriteIds: Set<String>,
    artworkBitmap: Bitmap?,
    onHidden: () -> Unit,
    onOpenPlayback: () -> Unit,
    onToggleFavorite: (MediaItem) -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onQueueClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    bottomDividerVisible: Boolean = true,
    /** 二级页无底栏时胶囊贴手势条：底部安全区高度，遮罩延伸到屏幕底。 */
    bottomInset: Dp = 0.dp,
) {
    // 收藏入口保留在播放页；参数保留以兼容调用方与既有测试接线。
    @Suppress("UNUSED_EXPRESSION")
    favoriteIds
    @Suppress("UNUSED_EXPRESSION")
    onToggleFavorite
    @Suppress("UNUSED_EXPRESSION")
    bottomDividerVisible
    // 胶囊按参考图去掉上一首/下一首，参数保留兼容调用方与既有测试接线。
    @Suppress("UNUSED_EXPRESSION")
    onPrevious
    @Suppress("UNUSED_EXPRESSION")
    onNext
    val offset = remember { Animatable(1f) }
    val latestOnHidden = rememberUpdatedState(onHidden)
    LaunchedEffect(shown) {
        if (!shown && offset.value == 1f) {
            latestOnHidden.value()
            return@LaunchedEffect
        }
        offset.animateTo(
            if (shown) 0f else 1f,
            tween(
                300,
                easing = {
                    val inverse = it - 1f
                    inverse * inverse * inverse + 1f
                },
            ),
        )
        if (!shown) latestOnHidden.value()
    }
    var retainedItem by remember { mutableStateOf(snapshot.mediaItem) }
    SideEffect { snapshot.mediaItem?.let { retainedItem = it } }
    val mediaItem = snapshot.mediaItem ?: retainedItem
    val active = shown || offset.value < 1f
    val configuration = LocalViewConfiguration.current
    val exactTargets =
        remember(configuration) {
            object : ViewConfiguration by configuration {
                override val minimumTouchTargetSize = DpSize.Zero
            }
        }
    // 封面旋转：只有真正播放（isPlaying）才转，缓冲不转；
    // 速度跨状态保留，暂停/缓冲惯性滑停。速度平滑趋近目标，启停不跳变。
    var coverAngle by remember { mutableFloatStateOf(0f) }
    var coverVelocity by remember { mutableFloatStateOf(0f) }
    val spinning = snapshot.isPlaying
    LaunchedEffect(spinning) {
        var velocity = coverVelocity
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = (frameNanos - lastNanos) / 1_000_000_000f
                    val target = if (spinning) 30f else 0f
                    velocity += (target - velocity) * (1f - kotlin.math.exp(-dt * 3.5f))
                    coverAngle = (coverAngle + velocity * dt) % 360f
                    if (!spinning && velocity < 0.05f) velocity = 0f
                    coverVelocity = velocity
                }
                lastNanos = frameNanos
            }
            if (!spinning && velocity == 0f) break
        }
    }
    Box(modifier.clipToBounds()) {
        if (active && mediaItem != null) {
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Ltr,
                LocalViewConfiguration provides exactTargets,
            ) {
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        translationY = size.height * offset.value
                    }
                ) {
                    SmartisanTouchShield()
                    // 底部同色遮罩：胶囊顶线以下到屏幕底不透明同底色，
                    // 与底栏连成一体无缝，二级页内容也不从胶囊下透出；
                    // 圆形封面探出遮罩顶线之上。
                    val barBackground = PlaybackBarBackgroundState.color
                        ?: LocalMusicColors.current.surfaceCard
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(56.dp + bottomInset)
                            .background(barBackground)
                    )
                    val dividerColor = if (PlaybackBarBackgroundState.color != null) {
                        barBackground
                    } else {
                        LocalMusicColors.current.dividerSoft
                    }
                    val open = smartisanClick(onOpenPlayback)
                    Box(Modifier.fillMaxSize()) {
                    Row(
                        Modifier
                            .align(Alignment.BottomCenter)
                            // 左端推到封面圆心后：左边缘被圆形封面盖住不显示；
                            // 下沿距容器底 4dp，贴近底栏/导航安全区。
                            .padding(bottom = bottomInset)
                            .fillMaxWidth()
                            .height(56.dp)
                            // 整条播放栏（不用胶囊形）：全宽同底色，
                            // 顶部一条细分隔线，与底栏连成一体。
                            .background(barBackground)
                            .drawBehind {
                                drawLine(
                                    color = dividerColor,
                                    start = Offset(0f, 0f),
                                    end = Offset(size.width, 0f),
                                    strokeWidth = 0.8.dp.toPx(),
                                )
                            }
                            .padding(start = 70.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val metadata = mediaItem.mediaMetadata
                        val title =
                            metadata.displayTitle?.toString()
                                ?: metadata.title?.toString()
                                ?: stringResource(R.string.unknown_song_title)
                        val artist =
                            if (snapshot.isPlaybackBuffering)
                                stringResource(R.string.playback_buffering)
                            else
                                metadata.subtitle?.toString()
                                    ?: metadata.artist?.toString()
                                    ?: stringResource(R.string.unknown_artist)
                        val titleColor = LocalMusicColors.current.textEmphasis
                        val artistColor = LocalMusicColors.current.textTertiary
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clipToBounds()
                                .clickable(
                                    remember { MutableInteractionSource() },
                                    null,
                                    role = Role.Button,
                                    onClick = open,
                                ),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            BasicText(
                                text =
                                    buildAnnotatedString {
                                        withStyle(
                                            SpanStyle(
                                                color = titleColor,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        ) {
                                            append(title)
                                        }
                                        withStyle(SpanStyle(color = artistColor)) {
                                            append(" - ")
                                            append(artist)
                                        }
                                    },
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(end = 6.dp)
                                        .basicMarquee(iterations = Int.MAX_VALUE),
                                style =
                                    TextStyle(
                                        fontSize = 14.sp,
                                        color = titleColor,
                                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                                    ),
                                maxLines = 1,
                            )
                        }
                        PlayProgressButton(
                            description =
                                stringResource(
                                    if (snapshot.isPlaybackActive) R.string.pause else R.string.play
                                ),
                            progress = snapshot.progressFraction,
                            onClick = onPlayPause,
                        ) { color ->
                            if (snapshot.isPlaybackActive) PauseIcon(color) else PlayIcon(color)
                        }
                        CapsuleButton(
                            description = stringResource(R.string.playqueue_btn_show_content_description),
                            onClick = onQueueClick ?: onOpenPlayback,
                            size = 40.dp,
                        ) { color -> QueueIcon(color) }
                    }
                    // 左侧封面 = 缩小版播放详情黑胶三层：最外透明环 +
                    // 黑色唱片 + 中间封面圆（尺寸不变），
                    // 播放旋转、暂停平滑停转（coverAngle 速度积分）。
                    Box(
                        Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 8.dp, bottom = bottomInset + 1.dp)
                            .size(54.dp)
                            .graphicsLayer { rotationZ = coverAngle }
                            .clip(CircleShape)
                            .border(2.dp, Color(0xFFC7CCD4).copy(alpha = 0.55f), CircleShape)
                            .clickable(
                                remember { MutableInteractionSource() },
                                null,
                                role = Role.Button,
                                onClick = open,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF141416)),
                            contentAlignment = Alignment.Center,
                        ) {
                        Box(
                            Modifier
                                .size(39.dp)
                                .clip(CircleShape)
                                .background(LocalMusicColors.current.surfaceRaised)
                        ) {
                            if (artworkBitmap != null) {
                                Image(
                                    artworkBitmap.asImageBitmap(),
                                    null,
                                    Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                )
                            } else {
                                Image(
                                    rememberSmartisanDrawablePainter(R.drawable.noalbumcover_220),
                                    null,
                                    Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                )
                            }
                        }
                        }
                    }
                    }
                }
            }
        }
    }
}

/** 播放键：外圈细环显示播放进度（官方样式），环底浅灰、进度深色。 */
@Composable
private fun PlayProgressButton(
    description: String,
    progress: Float,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit,
) {
    val color = LocalMusicColors.current.textPrimary
    val ringTrack = LocalMusicColors.current.dividerSoft
    Box(
        Modifier
            .size(34.dp)
            .semantics { contentDescription = description }
            .clip(CircleShape)
            .clickable(
                remember { MutableInteractionSource() },
                null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(30.dp)) {
            val stroke = 1.6.dp.toPx()
            drawArc(
                color = ringTrack,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            if (progress > 0f) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * progress.coerceIn(0f, 1f),
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        icon(color)
    }
}

@Composable
private fun CapsuleButton(
    description: String,
    onClick: () -> Unit,
    circled: Boolean = false,
    size: Dp = 38.dp,
    icon: @Composable (Color) -> Unit,
) {
    val color = LocalMusicColors.current.textPrimary
    Box(
        Modifier
            .size(size)
            .semantics { contentDescription = description }
            .then(
                if (circled)
                    Modifier.border(1.dp, LocalMusicColors.current.textTertiary, CircleShape)
                else Modifier
            )
            .clip(CircleShape)
            .clickable(
                remember { MutableInteractionSource() },
                null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            ),
        contentAlignment = Alignment.Center,
    ) {
        icon(color)
    }
}

@Composable
private fun PlayIcon(color: Color) {
    Canvas(Modifier.size(14.dp)) {
        val grid = iconGrid()
        gridPath(
            grid,
            grid.playPath(left = 7.8f, top = 5.2f, right = 18.6f, bottom = 18.8f),
            color,
            filled = true,
            widthUnits = 1.5f,
        )
    }
}

@Composable
private fun PauseIcon(color: Color) {
    Canvas(Modifier.size(14.dp)) {
        val grid = iconGrid()
        gridRoundRect(grid, 6.9f, 5.4f, 3.4f, 13.2f, 1.7f, color, filled = true)
        gridRoundRect(grid, 13.7f, 5.4f, 3.4f, 13.2f, 1.7f, color, filled = true)
    }
}

@Composable
private fun QueueIcon(color: Color) {
    Canvas(Modifier.size(24.dp)) {
        val grid = iconGrid()
        // 左侧小三角 + 三条横线（24 网格，描边 1.9/24），参考图队列图标。
        gridPath(
            grid,
            grid.playPath(left = 3.6f, top = 4.6f, right = 8.6f, bottom = 10.4f),
            color,
            filled = true,
            widthUnits = 1.2f,
        )
        gridLine(grid, 11f, 7.5f, 20.6f, 7.5f, color, 1.9f)
        gridLine(grid, 4f, 13f, 20.6f, 13f, color, 1.9f)
        gridLine(grid, 4f, 18.5f, 20.6f, 18.5f, color, 1.9f)
    }
}

internal data class PlaybackBarSnapshot(
    val mediaItem: MediaItem? = null,
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    val isPlaybackActive: Boolean
        get() = isPlaying || (playWhenReady && isBuffering)

    val isPlaybackBuffering: Boolean
        get() = playWhenReady && isBuffering
}

internal fun Player?.playbackBarSnapshot(): PlaybackBarSnapshot {
    val player = this ?: return PlaybackBarSnapshot()
    return PlaybackBarSnapshot(
        mediaItem = player.currentMediaItem,
        isPlaying = player.isPlaying,
        playWhenReady = player.playWhenReady,
        isBuffering = player.playbackState == Player.STATE_BUFFERING,
        positionMs = player.currentPosition.coerceAtLeast(0L),
        durationMs = player.duration.takeIf { it > 0L } ?: 0L,
    )
}

internal suspend fun loadArtworkBitmap(
    context: android.content.Context,
    mediaItem: MediaItem,
): Bitmap? = NowPlayingArtworkRepository.load(context, mediaItem, PlaybackBarArtworkDecodeSize)

internal fun peekArtworkBitmap(mediaItem: MediaItem): Bitmap? =
    NowPlayingArtworkRepository.peek(mediaItem, PlaybackBarArtworkDecodeSize)

private val PlaybackBarArtworkDecodeSize = Size(128, 128)
