package com.smartisan.music.ui.playback

import com.smartisan.music.ui.theme.LocalMusicColors

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween as animationTween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.smartisan.music.R
import com.smartisan.music.ui.components.DetailIcon
import com.smartisan.music.ui.components.DetailIconGlyph
import com.smartisan.music.ui.components.gridCircle
import com.smartisan.music.ui.components.gridPath
import com.smartisan.music.ui.components.gridRoundRect
import com.smartisan.music.ui.components.iconGrid
import com.smartisan.music.ui.components.smartisanClick
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 图六/图七播放页 chrome：封面取色背景、顶栏、歌名区、进度、五键、底排小图标。
 * 全部白字压在取色深色背景上；播放核心/手势仍在 PlaybackScreen + TurntableStage。
 */

/** 封面平均色压暗降饱和后的背景色；无封面深棕灰兜底；深色模式再压一档。 */
@Composable
internal fun rememberPlaybackBackgroundColor(artwork: ImageBitmap?, mediaId: String?): Color {
    val dark = LocalMusicColors.current.isDark
    val sampled by
        produceState<Color?>(initialValue = null, artwork, mediaId) {
            value =
                if (artwork == null) {
                    null
                } else {
                    withContext(Dispatchers.Default) { sampleArtworkColor(artwork) }
                }
        }
    val target = (sampled ?: FallbackPlaybackBackground).darkenedForPlayback(dark)
    val animated by
        animateColorAsState(
            targetValue = target,
            animationSpec = tween(600),
            label = "playback background",
        )
    return animated
}

private val FallbackPlaybackBackground = Color(0xFF4A4038)

private fun sampleArtworkColor(artwork: ImageBitmap): Color? =
    runCatching {
            val bitmap = artwork.asAndroidBitmap()
            val stepX = max(1, bitmap.width / 24)
            val stepY = max(1, bitmap.height / 24)
            var r = 0L
            var g = 0L
            var b = 0L
            var count = 0L
            var y = stepY / 2
            while (y < bitmap.height) {
                var x = stepX / 2
                while (x < bitmap.width) {
                    val pixel = bitmap.getPixel(x, y)
                    r += android.graphics.Color.red(pixel)
                    g += android.graphics.Color.green(pixel)
                    b += android.graphics.Color.blue(pixel)
                    count++
                    x += stepX
                }
                y += stepY
            }
            if (count == 0L) {
                null
            } else {
                Color(
                    red = (r / count).toInt() / 255f,
                    green = (g / count).toInt() / 255f,
                    blue = (b / count).toInt() / 255f,
                )
            }
        }
        .getOrNull()

/** 降饱和 + 压暗到白字可读；纯函数便于单测思路核对。 */
internal fun Color.darkenedForPlayback(extraDark: Boolean): Color {
    val gray = (red + green + blue) / 3f
    val desat = 0.32f
    var r = red + (gray - red) * desat
    var g = green + (gray - green) * desat
    var b = blue + (gray - blue) * desat
    // 目标亮度上限：浅色封面也要压到深色
    val luminance = 0.299f * r + 0.587f * g + 0.114f * b
    val cap = if (extraDark) 0.19f else 0.27f
    if (luminance > cap) {
        val scale = cap / luminance
        r *= scale
        g *= scale
        b *= scale
    }
    val floorScale = if (extraDark) 0.82f else 1f
    return Color(
        red = (r * floorScale).coerceIn(0f, 1f),
        green = (g * floorScale).coerceIn(0f, 1f),
        blue = (b * floorScale).coerceIn(0f, 1f),
    )
}

@Composable
internal fun playbackModeLabel(repeatMode: Int, shuffleEnabled: Boolean): String =
    when {
        shuffleEnabled -> stringResource(R.string.playback_mode_shuffle)
        repeatMode == Player.REPEAT_MODE_ONE -> stringResource(R.string.repeat_single)
            .removeSuffix("已开启").removeSuffix(" is on")
        repeatMode == Player.REPEAT_MODE_ALL -> stringResource(R.string.repeat_all)
            .removeSuffix("已开启").removeSuffix(" is on")
        else -> stringResource(R.string.playback_mode_sequential)
    }


/** 参考图细线小图标：触控区 40dp、字形 20dp；计数为右上小字上标（无红底胶囊）。 */
@Composable
private fun FigureIconButton(
    icon: DetailIcon,
    description: String,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    glyphSize: Dp = 20.dp,
    filled: Boolean = false,
    enabled: Boolean = true,
    badge: String? = null,
    badgeColor: Color = Color.White.copy(alpha = 0.85f),
    horizontalMore: Boolean = false,
) {
    val glyphColor = if (enabled) color else color.copy(alpha = 0.35f)
    Box(
        modifier
            .size(40.dp)
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = smartisanClick(onClick),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (horizontalMore) {
            Canvas(Modifier.size(glyphSize)) {
                val grid = iconGrid()
                listOf(5.5f, 12f, 18.5f).forEach { cx ->
                    gridCircle(grid, cx, 12f, 1.7f, glyphColor, filled = true)
                }
            }
        } else {
            DetailIconGlyph(icon, glyphColor, Modifier.size(glyphSize), filled = filled)
        }
        if (!badge.isNullOrBlank()) {
            BasicText(
                badge,
                Modifier.align(Alignment.TopEnd).padding(top = 3.dp),
                style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = badgeColor),
                maxLines = 1,
            )
        }
    }
}

/** 参考图计数格式：900w+ / 10w+；无真实数时调用方传 null 不显示。 */
internal fun formatFigureCount(count: Long): String? = when {
    count <= 0L -> null
    count >= 100_000_000L -> "${count / 100_000_000L}亿+"
    count >= 10_000L -> "${count / 10_000L}w+"
    else -> count.toString()
}

/** 试听横幅：仅真实试听片段播放时显示，只写「正在试听」，无购买文案。 */
@Composable
internal fun PlaybackTrialBanner(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxWidth().height(34.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.clip(RoundedCornerShape(17.dp))
                .background(Color.White.copy(alpha = 0.16f))
                .padding(horizontal = 18.dp, vertical = 6.dp)
        ) {
            BasicText(
                "正在试听",
                style =
                    TextStyle(
                        fontSize = 13.sp,
                        color = Color.White.copy(alpha = 0.92f),
                    ),
                maxLines = 1,
            )
        }
    }
}

/** 顶栏：收起 / 来源名真正顶部居中（歌词态歌名+歌手）/ 分享。循环模式在控制行首位。 */
@Composable
internal fun PlaybackFigureTopBar(
    topInset: Dp,
    lyricsPage: Boolean,
    title: String,
    artist: String,
    sourceName: String?,
    modeLabel: String,
    shareEnabled: Boolean,
    /** 渠道歌只能听和下载：分享入口直接隐藏，不展示再拦截。 */
    showShare: Boolean = true,
    onCollapse: () -> Unit,
    onShareClick: () -> Unit,
    artistFollowed: Boolean? = null,
    onFollowClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // 中间层绝对居中：左右各留 96dp 给图标，右侧两个图标不会把来源名挤偏；
    // 长名在居中区域内省略。图标层在上，保证可点。
    Box(
        modifier = modifier.fillMaxWidth().padding(top = topInset, start = 12.dp, end = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 96.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (lyricsPage) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    BasicText(
                        title,
                        Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                        style =
                            TextStyle(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                            ),
                        maxLines = 1,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (artist.isNotBlank()) {
                            BasicText(
                                artist,
                                style =
                                    TextStyle(
                                        fontSize = 11.sp,
                                        color = Color.White.copy(alpha = 0.65f),
                                        textAlign = TextAlign.Center,
                                    ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (artistFollowed != null) {
                            Spacer(Modifier.width(6.dp))
                            Box(
                                Modifier.clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.16f))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Button,
                                        onClick = smartisanClick(onFollowClick),
                                    )
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                BasicText(
                                    if (artistFollowed) "已关注" else "关注",
                                    style = TextStyle(
                                        fontSize = 10.sp,
                                        color = Color.White.copy(alpha = 0.92f),
                                    ),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            } else {
                // 队列真实来源名顶部居中（如「我喜欢的音乐」）；拿不到时退回真实播放模式名。
                BasicText(
                    sourceName?.takeIf { it.isNotBlank() } ?: modeLabel,
                    Modifier.fillMaxWidth(),
                    style =
                        TextStyle(
                            fontSize = 14.sp,
                            color = Color.White.copy(alpha = 0.88f),
                            textAlign = TextAlign.Center,
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FigureIconButton(
                icon = DetailIcon.ChevronDown,
                description = stringResource(R.string.collapse_playback),
                color = Color.White,
                onClick = onCollapse,
            )
            Spacer(Modifier.weight(1f))
            if (showShare) FigureIconButton(
                icon = DetailIcon.Share,
                description = stringResource(R.string.share),
                color = Color.White.copy(alpha = if (shareEnabled) 0.92f else 0.35f),
                enabled = shareEnabled,
                onClick = onShareClick,
            )
        }
    }
}

/**
 * 唱片下方固定高度信息区（两态同高，底部不跳）：
 * 唱片态 = 歌名+收藏/评论+歌手；歌词态 = 歌曲信息胶囊 + 工具行（译/收藏/评论/常亮/更多）。
 */
@Composable
internal fun PlaybackFigureInfoArea(
    lyricsPage: Boolean,
    title: String,
    artist: String,
    favoriteEnabled: Boolean,
    isVip: Boolean = false,
    /** 真实关注状态：null=拿不到（未登录/接口失败/本地歌），不显示药丸不编状态。 */
    artistFollowed: Boolean? = null,
    onFollowClick: () -> Unit = {},
    /** 点歌手名跳歌手详情；null=歌手未知不可点。关注药丸是独立热区不触发跳转。 */
    onArtistClick: (() -> Unit)? = null,
    /** 真实喜欢总数：当前无接口来源，恒 null 不显示数字。 */
    likeCount: Long? = null,
    commentsEnabled: Boolean,
    commentCount: Long?,
    hasTranslation: Boolean,
    showTranslation: Boolean,
    keepAwakeEnabled: Boolean,
    songInfoText: String?,
    onFavoriteClick: () -> Unit,
    onCommentsClick: () -> Unit,
    onToggleTranslation: () -> Unit,
    onKeepAwakeClick: () -> Unit,
    onWikiClick: () -> Unit,
    onMoreClick: () -> Unit,
    /** 渠道歌只能听和下载：爱心/百科直接隐藏，排版自动补位。 */
    showFavorite: Boolean = true,
    showWiki: Boolean = true,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth().height(58.dp).padding(horizontal = 20.dp)) {
        if (!lyricsPage) {
            Column(
                Modifier.align(Alignment.CenterStart).fillMaxWidth()
                    .padding(
                        end = ((if (showFavorite) 40 else 0) +
                            (if (commentsEnabled) 40 else 0) + 12).dp,
                    )
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(
                        title,
                        Modifier.weight(1f, fill = false).basicMarquee(iterations = Int.MAX_VALUE),
                        style =
                            TextStyle(
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.95f),
                            ),
                        maxLines = 1,
                    )
                    if (isVip) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier.clip(RoundedCornerShape(3.dp))
                                .background(Color.White.copy(alpha = 0.18f))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            BasicText(
                                "VIP",
                                style =
                                    TextStyle(
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White.copy(alpha = 0.85f),
                                    ),
                                maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(
                        artist,
                        Modifier.weight(1f, fill = false)
                            .then(
                                if (onArtistClick != null) {
                                    Modifier
                                        .clickable(
                                            interactionSource =
                                                remember { MutableInteractionSource() },
                                            indication = null,
                                            role = Role.Button,
                                            onClick = smartisanClick(onArtistClick),
                                        )
                                        .padding(vertical = 4.dp)
                                        .semantics {
                                            contentDescription = "查看歌手：" + artist
                                        }
                                } else {
                                    Modifier
                                }
                            ),
                        style =
                            TextStyle(
                                fontSize = 13.sp,
                                color = Color.White.copy(alpha = 0.72f),
                            ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (artistFollowed != null) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier.clip(RoundedCornerShape(11.dp))
                                .background(Color.White.copy(alpha = 0.16f))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = smartisanClick(onFollowClick),
                                )
                                .padding(horizontal = 10.dp, vertical = 3.dp)
                                .semantics {
                                    contentDescription =
                                        if (artistFollowed) "已关注歌手，点击取消" else "关注歌手"
                                }
                        ) {
                            BasicText(
                                if (artistFollowed) "已关注" else "关注",
                                style =
                                    TextStyle(
                                        fontSize = 11.sp,
                                        color = Color.White.copy(alpha = 0.92f),
                                    ),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            Row(
                Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showFavorite) FigureIconButton(
                    icon = DetailIcon.Heart,
                    description =
                        stringResource(
                            if (favoriteEnabled) R.string.cancel_love else R.string.love
                        ),
                    color = if (favoriteEnabled) Color(0xFFFF4D4F) else Color.White,
                    glyphSize = 24.dp,
                    filled = favoriteEnabled,
                    badge = likeCount?.let(::formatFigureCount),
                    badgeColor = Color(0xFFFF4D4F),
                    onClick = onFavoriteClick,
                )
                if (commentsEnabled) {
                    FigureIconButton(
                        icon = DetailIcon.Comment,
                        description = stringResource(R.string.view_comments),
                        color = Color.White,
                        glyphSize = 23.dp,
                        badge = commentCount?.let(::formatFigureCount),
                        onClick = onCommentsClick,
                    )
                }
            }
        } else {
            Column(
                Modifier.align(Alignment.Center).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 歌曲百科药丸：直接进百科页，不绕更多弹层。渠道歌隐藏，
                    // 改显歌曲信息药丸补位，不留空洞。
                    if (!showWiki && !songInfoText.isNullOrBlank()) {
                        Box(
                            Modifier.clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.14f))
                                .padding(horizontal = 18.dp, vertical = 12.dp)
                        ) {
                            BasicText(
                                songInfoText,
                                style = TextStyle(
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.92f),
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (showWiki) Box(
                        Modifier.clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = smartisanClick(onWikiClick),
                            )
                            .padding(horizontal = 18.dp, vertical = 12.dp)
                            .semantics { contentDescription = "歌曲百科" }
                    ) {
                        BasicText(
                            "歌曲百科",
                            style = TextStyle(
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.92f),
                            ),
                            maxLines = 1,
                        )
                    }
                    if (showWiki || !songInfoText.isNullOrBlank()) {
                        Spacer(Modifier.width(8.dp))
                    }
                    if (hasTranslation) {
                        Box(
                            Modifier.size(width = 40.dp, height = 40.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = smartisanClick(onToggleTranslation),
                                )
                                .semantics {
                                    contentDescription = "译"
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier.border(
                                        0.8.dp,
                                        Color.White.copy(
                                            alpha = if (showTranslation) 0.85f else 0.4f
                                        ),
                                        RoundedCornerShape(11.dp),
                                    )
                                    .padding(horizontal = 9.dp, vertical = 2.dp)
                            ) {
                                BasicText(
                                    stringResource(R.string.lyrics_translate),
                                style =
                                    TextStyle(
                                        fontSize = 12.sp,
                                        color =
                                            Color.White.copy(
                                                alpha = if (showTranslation) 1f else 0.55f
                                            ),
                                    ),
                                )
                            }
                        }
                    }
                    if (showFavorite) FigureIconButton(
                        icon = DetailIcon.Heart,
                        description =
                            stringResource(
                                if (favoriteEnabled) R.string.cancel_love else R.string.love
                            ),
                        color = if (favoriteEnabled) Color(0xFFFF4D4F) else Color.White,
                        filled = favoriteEnabled,
                        onClick = onFavoriteClick,
                    )
                    if (commentsEnabled) {
                        FigureIconButton(
                            icon = DetailIcon.Comment,
                            description = stringResource(R.string.view_comments),
                            color = Color.White,
                            badge = commentCount?.let(::formatFigureCount),
                            onClick = onCommentsClick,
                        )
                    }
                }
            }
        }
    }
}

/** 细线进度 + 圆点拖柄；左当前、右总时长、中间真实来源/音质。拖动中预览时间。 */
@Composable
internal fun PlaybackFigureProgress(
    durationMs: Long,
    positionMs: Long,
    centerLabel: String,
    onSeek: (Long) -> Unit,
    onCenterLabelClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var dragFraction by remember { mutableFloatStateOf(-1f) }
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    val fraction =
        when {
            dragFraction >= 0f -> dragFraction
            durationMs > 0L -> (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
            else -> 0f
        }
    val displayMs =
        if (dragFraction >= 0f && durationMs > 0L) {
            (dragFraction * durationMs).toLong()
        } else {
            positionMs
        }
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Box(
            Modifier.fillMaxWidth()
                .height(14.dp)
                .onSizeChanged { trackWidthPx = max(1, it.width).toFloat() }
                .pointerInput(durationMs) {
                    if (durationMs <= 0L) return@pointerInput
                    detectTapGestures { offset ->
                        val f = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                        onSeek((f * durationMs).toLong())
                    }
                }
                .pointerInput(durationMs) {
                    if (durationMs <= 0L) return@pointerInput
                    detectDragGestures(
                        onDragStart = { offset ->
                            dragFraction = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            if (dragFraction >= 0f) onSeek((dragFraction * durationMs).toLong())
                            dragFraction = -1f
                        },
                        onDragCancel = { dragFraction = -1f },
                    ) { change, _ ->
                        change.consume()
                        dragFraction = (change.position.x / trackWidthPx).coerceIn(0f, 1f)
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Canvas(Modifier.fillMaxWidth().height(14.dp)) {
                val cy = size.height / 2f
                drawLine(
                    Color.White.copy(alpha = 0.32f),
                    Offset(0f, cy),
                    Offset(size.width, cy),
                    strokeWidth = 1.2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    Color.White,
                    Offset(0f, cy),
                    Offset(size.width * fraction, cy),
                    strokeWidth = 1.2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    Color.White,
                    radius = 3.dp.toPx(),
                    center = Offset(size.width * fraction, cy),
                )
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                formatPlaybackTime(displayMs),
                style = TextStyle(fontSize = 11.sp, color = Color.White.copy(alpha = 0.65f)),
            )
            BasicText(
                centerLabel,
                Modifier.weight(1f).then(
                    if (onCenterLabelClick != null) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = smartisanClick(onCenterLabelClick),
                        ).padding(horizontal = 12.dp, vertical = 4.dp)
                    } else {
                        Modifier
                    },
                ),
                style =
                    TextStyle(
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.65f),
                        textAlign = TextAlign.Center,
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                formatPlaybackTime(durationMs),
                style = TextStyle(fontSize = 11.sp, color = Color.White.copy(alpha = 0.65f)),
            )
        }
    }
}

/** 五键：循环模式/上一首/大播放暂停（无白圆底）/下一首/队列，细线图标。 */
@Composable
internal fun PlaybackFigureControls(
    isPlaying: Boolean,
    repeatMode: Int,
    shuffleEnabled: Boolean,
    onModeClick: () -> Unit,
    onPreviousClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onQueueClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 循环模式：顺序（暗）/列表循环/单曲循环/随机，点按依次切换。
        FigureIconButton(
            icon =
                when {
                    shuffleEnabled -> DetailIcon.Shuffle
                    repeatMode == Player.REPEAT_MODE_ONE -> DetailIcon.RepeatOne
                    else -> DetailIcon.Repeat
                },
            description = playbackModeLabel(repeatMode, shuffleEnabled),
            color =
                if (shuffleEnabled || repeatMode != Player.REPEAT_MODE_OFF) {
                    Color.White
                } else {
                    Color.White.copy(alpha = 0.55f)
                },
            glyphSize = 23.dp,
            onClick = onModeClick,
        )
        FigureIconButton(
            icon = DetailIcon.Previous,
            description = "上一首",
            color = Color.White,
            glyphSize = 24.dp,
            onClick = onPreviousClick,
        )
        Box(
            Modifier.size(52.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = smartisanClick(onPlayPauseClick),
                )
                .semantics { contentDescription = if (isPlaying) "暂停" else "播放" },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = isPlaying,
                transitionSpec = {
                    (fadeIn(animationTween(180)) +
                        scaleIn(initialScale = 0.82f, animationSpec = animationTween(220)))
                        .togetherWith(
                            fadeOut(animationTween(140)) +
                                scaleOut(targetScale = 0.82f, animationSpec = animationTween(180))
                        )
                },
                label = "playPauseIcon",
            ) { playing ->
                Canvas(Modifier.size(42.dp)) {
                    val grid = iconGrid()
                    if (playing) {
                        gridRoundRect(grid, 7.4f, 5.6f, 3.6f, 12.8f, 1.8f, Color.White, filled = true)
                        gridRoundRect(grid, 13f, 5.6f, 3.6f, 12.8f, 1.8f, Color.White, filled = true)
                    } else {
                        gridPath(
                            grid,
                            grid.playPath(left = 7.6f, top = 5.2f, right = 18.8f, bottom = 18.8f),
                            Color.White.copy(alpha = 0.95f),
                            filled = true,
                            widthUnits = 1.6f,
                        )
                    }
                }
            }
        }
        FigureIconButton(
            icon = DetailIcon.Next,
            description = "下一首",
            color = Color.White,
            glyphSize = 24.dp,
            onClick = onNextClick,
        )
        FigureIconButton(
            icon = DetailIcon.ListMusic,
            description = stringResource(R.string.playqueue_btn_show_content_description),
            color = Color.White,
            glyphSize = 23.dp,
            onClick = onQueueClick,
        )
    }
}

/** 底排三小图标：歌词 / 定时关闭 / 更多（加入歌单在更多里，常亮在歌词页工具行）。 */
@Composable
internal fun PlaybackFigureBottomIcons(
    lyricsPage: Boolean,
    sleepTimerActive: Boolean,
    sleepTimerRemainingMs: Long,
    bottomInset: Dp,
    onLyricsClick: () -> Unit,
    onSleepTimerClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier.fillMaxWidth()
                .padding(start = 48.dp, end = 48.dp, bottom = bottomInset + 18.dp, top = 0.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FigureIconButton(
            icon = DetailIcon.Lyrics,
            description = stringResource(R.string.lyrics),
            color = if (lyricsPage) Color.White else Color.White.copy(alpha = 0.75f),
            onClick = onLyricsClick,
        )
        FigureIconButton(
            icon = DetailIcon.Timer,
            description = stringResource(R.string.sleep_timer),
            color = if (sleepTimerActive) Color(0xFFFF6B5E) else Color.White.copy(alpha = 0.75f),
            badge =
                if (sleepTimerActive) formatSleepTimerRemaining(sleepTimerRemainingMs) else null,
            onClick = onSleepTimerClick,
        )
        FigureIconButton(
            icon = DetailIcon.MoreVert,
            description = stringResource(R.string.player_more_actions),
            color = Color.White.copy(alpha = 0.75f),
            horizontalMore = true,
            onClick = onMoreClick,
        )
    }
}
