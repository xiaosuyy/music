package com.smartisan.music.ui.playback

import com.smartisan.music.ui.theme.LocalMusicColors

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.smartisan.music.R
import com.smartisan.music.ui.components.gridCircle
import com.smartisan.music.ui.components.gridLine
import com.smartisan.music.ui.components.gridPath
import com.smartisan.music.ui.components.gridPolyline
import com.smartisan.music.ui.components.iconGrid
import com.smartisan.music.ui.components.smartisanClick
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

internal data class PlaybackQueueSnapshot(
    val history: List<PlaybackQueueTrack> = emptyList(),
    val current: PlaybackQueueTrack? = null,
    val upcoming: List<PlaybackQueueTrack> = emptyList(),
    val isCurrentFavorite: Boolean = false,
    val reorderEnabled: Boolean = true,
    /** 队列总曲数（当前播放上标）。 */
    val totalCount: Int = 0,
    /** 来源名（歌单名/每日推荐/专辑/本地音乐），真实字段拼出，见 PlaybackPage。 */
    val sourceName: String? = null,
    val isPlaying: Boolean = false,
    /** 播放模式文案（顺序/随机/单曲循环/列表循环），右上图标旁真实状态。 */
    val playModeLabel: String = "",
)

internal data class PlaybackQueueTrack(
    val queueIndex: Int,
    val mediaId: String,
    val title: String,
    val artist: String,
    val score: Int,
    val mediaItem: MediaItem,
    /** 网易 fee==1（VIP 专享）才为真，徽标只认真实字段。 */
    val isVip: Boolean = false,
)

private enum class QueueTab {
    Current,
    History,
}

/**
 * 播放队列底部弹层（参考图：当前播放+总数上标 / 历史播放 tab、来自来源、
 * VIP 徽标、当前行红字+均衡器、行尾删除与拖动手柄、底部心动模式/智能过渡）。
 * 弹层容器（遮罩/滑入/背景锁定）由 PlaybackPage 提供，这里只画面板内容；
 * 列表独立滚动，拖动排序只作用于待播区（随机/列表循环时禁用，与原语义一致）。
 */
@Composable
internal fun PlaybackQueueLayer(
    snapshot: PlaybackQueueSnapshot,
    onItemClick: (PlaybackQueueTrack) -> Unit,
    onRemoveItem: (PlaybackQueueTrack) -> Unit,
    onClearQueueClick: () -> Unit,
    onPlayModeClick: () -> Unit,
    onMoveRequest: (Int, Int) -> Unit,
    onHeartModeClick: () -> Unit,
    heartModeEnabled: Boolean,
    smartTransitionEnabled: Boolean,
    onSmartTransitionClick: () -> Unit,
    /** 点行内歌手名跳歌手详情；null 时歌手名不可点（整行仍是播放）。 */
    onArtistClick: ((PlaybackQueueTrack) -> Unit)? = null,
    /** 拖动顶部区域下滑关闭弹层。 */
    onDismiss: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var tab by remember { mutableStateOf(QueueTab.Current) }
    val sheetColor = LocalMusicColors.current.surfaceCard
    // 顶部拖动下滑关闭：面板跟手下移，拖过面板高度五分之一松开自动
    // 下滑关闭（或快甩），否则回弹。偏移同步写入普通状态，不经协程
    // snapTo 排队——旧写法松手判定读到旧值、回弹后待执行 snapTo 又把
    // 面板顶回半空悬停。关闭先滑出整面板再回调，不停在中间。
    val dragScope = rememberCoroutineScope()
    var sheetDragOffset by remember { mutableFloatStateOf(0f) }
    var sheetHeightPx by remember { mutableFloatStateOf(0f) }
    var settling by remember { mutableStateOf(false) }
    val headerDrag =
        Modifier.draggable(
            orientation = Orientation.Vertical,
            enabled = !settling,
            state =
                rememberDraggableState { delta ->
                    sheetDragOffset = (sheetDragOffset + delta).coerceAtLeast(0f)
                },
            onDragStopped = { velocity ->
                val threshold = sheetHeightPx / 5f
                settling = true
                dragScope.launch {
                    if (velocity > 900f ||
                        (threshold > 0f && sheetDragOffset > threshold)
                    ) {
                        Animatable(sheetDragOffset).animateTo(
                            sheetHeightPx.coerceAtLeast(sheetDragOffset),
                            tween(220),
                        ) { sheetDragOffset = value }
                        // 不重置偏移：退出动画期间面板保持滑出位置，
                        // 组合移除后 remember 自然清零，下次打开从 0 开始。
                        onDismiss()
                    } else {
                        Animatable(sheetDragOffset).animateTo(0f, tween(200)) {
                            sheetDragOffset = value
                        }
                    }
                    settling = false
                }
            },
        )
    Column(
        modifier
            .onSizeChanged { sheetHeightPx = it.height.toFloat() }
            .graphicsLayer { translationY = sheetDragOffset }
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .background(sheetColor)
            .navigationBarsPadding()
            .padding(bottom = 10.dp),
    ) {
        // 拖动条
        Box(
            Modifier
                .fillMaxWidth()
                .then(headerDrag)
                .padding(top = 8.dp, bottom = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(width = 32.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(LocalMusicColors.current.dividerSoft),
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .then(headerDrag)
                .padding(start = 16.dp, end = 4.dp, top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            QueueTabLabel(
                text = stringResource(R.string.queue_current_playing),
                superscript = snapshot.totalCount.takeIf { it > 0 }?.toString(),
                selected = tab == QueueTab.Current,
                onClick = { tab = QueueTab.Current },
            )
            Spacer(Modifier.width(20.dp))
            QueueTabLabel(
                text = stringResource(R.string.queue_history),
                superscript = null,
                selected = tab == QueueTab.History,
                onClick = { tab = QueueTab.History },
            )
            Spacer(Modifier.weight(1f))
            // 模式只留图标（文案进无障碍描述），避免与历史 tab 拥挤（参考图）。
            QueueGlyphButton(
                glyph = QueueGlyph.PlayMode,
                description =
                    stringResource(R.string.queue_play_mode) +
                        if (snapshot.playModeLabel.isBlank()) ""
                        else "：" + snapshot.playModeLabel,
                onClick = onPlayModeClick,
            )
            QueueGlyphButton(
                glyph = QueueGlyph.Trash,
                description = stringResource(R.string.queue_clear),
                onClick = onClearQueueClick,
            )
        }
        if (tab == QueueTab.Current && !snapshot.sourceName.isNullOrBlank()) {
            BasicText(
                stringResource(R.string.queue_from_source, snapshot.sourceName),
                Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp),
                style =
                    TextStyle(
                        color = LocalMusicColors.current.textTertiary,
                        fontSize = 12.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.weight(1f, fill = false)) {
            when (tab) {
                QueueTab.Current ->
                    QueueCurrentList(
                        snapshot = snapshot,
                        onItemClick = onItemClick,
                        onRemoveItem = onRemoveItem,
                        onMoveRequest = onMoveRequest,
                        onArtistClick = onArtistClick,
                    )
                QueueTab.History ->
                    QueueHistoryList(
                        snapshot = snapshot,
                        onItemClick = onItemClick,
                        onRemoveItem = onRemoveItem,
                        onArtistClick = onArtistClick,
                    )
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 渠道歌队列无心动模式（只能听和下载），隐藏后智能过渡占满。
            if (snapshot.current?.mediaId?.startsWith(
                    com.smartisan.music.data.lx.ChannelMediaIdPrefix,
                ) != true
            ) QueueBottomButton(
                text = stringResource(R.string.intelligence_mode),
                glyph = QueueGlyph.HeartSpark,
                active = heartModeEnabled,
                enabled = true,
                modifier = Modifier.weight(1f),
                onClick = onHeartModeClick,
            )
            QueueBottomButton(
                text =
                    stringResource(R.string.smart_transition) +
                        if (smartTransitionEnabled)
                            " · " + stringResource(R.string.smart_transition_on)
                        else "",
                glyph = QueueGlyph.Transition,
                active = smartTransitionEnabled,
                enabled = true,
                modifier = Modifier.weight(1f),
                onClick = onSmartTransitionClick,
            )
        }
    }
}

@Composable
private fun QueueTabLabel(
    text: String,
    superscript: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .heightIn(min = 36.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = smartisanClick(onClick),
            ),
        verticalAlignment = Alignment.Top,
    ) {
        BasicText(
            text,
            Modifier.align(Alignment.CenterVertically),
            style =
                TextStyle(
                    color =
                        if (selected) LocalMusicColors.current.textEmphasis
                        else LocalMusicColors.current.textTertiary,
                    fontSize = if (selected) 15.sp else 14.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
        )
        if (superscript != null) {
            BasicText(
                superscript,
                Modifier.padding(start = 2.dp, top = 3.dp),
                style =
                    TextStyle(
                        color =
                            if (selected) LocalMusicColors.current.textEmphasis
                            else LocalMusicColors.current.textTertiary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun QueueCurrentList(
    snapshot: PlaybackQueueSnapshot,
    onItemClick: (PlaybackQueueTrack) -> Unit,
    onRemoveItem: (PlaybackQueueTrack) -> Unit,
    onMoveRequest: (Int, Int) -> Unit,
    onArtistClick: ((PlaybackQueueTrack) -> Unit)? = null,
) {
    // 当前曲+待播区本地预览顺序（录屏可拖当前曲）：拖动中即时让位，
    // 松手才提交给播放器；历史区固定在上方不参与排序。
    val reorderable =
        remember(snapshot.current, snapshot.upcoming) {
            listOfNotNull(snapshot.current) + snapshot.upcoming
        }
    var preview by remember { mutableStateOf(reorderable) }
    var dragFromQueueIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    // 快照在播放中会频繁重建（onEvents）；拖拽中绝不把预览打回原顺序，
    // 否则掉帧+松手复位。非拖拽时按队列签名同步外部变化（切歌/删除/提交后）。
    val reorderSignature =
        reorderable.joinToString(",") { it.queueIndex.toString() + ":" + it.mediaId }
    LaunchedEffect(reorderSignature) {
        if (dragFromQueueIndex < 0) preview = reorderable
    }
    val rowHeightPx = with(androidx.compose.ui.platform.LocalDensity.current) { QueueRowHeight.toPx() }
    val listState = rememberLazyListState()
    // 防御：三区万一重叠（循环/随机绕回），同 queueIndex 只留一行，
    // 否则 LazyColumn key 重复直接闪退。
    val rows: List<Pair<PlaybackQueueTrack, Boolean>> =
        buildList {
            snapshot.history.forEach { add(it to false) }
            preview.forEach { add(it to (it.queueIndex == snapshot.current?.queueIndex)) }
        }.distinctBy { it.first.queueIndex }
    // 打开时滚到当前曲附近（历史在前时当前曲不在首行）。快照与预览
    // 同步有一帧差，目标下标必须按当前行数钳制，越界滚动会闪退。
    LaunchedEffect(snapshot.current?.queueIndex, rows.size) {
        val historySize = snapshot.history.size
        if (historySize > 0 && rows.isNotEmpty()) {
            // 执行时列表可能已缩短，越界滚动抛异常；钳制+兜底。
            runCatching {
                listState.scrollToItem(historySize.coerceAtMost(rows.lastIndex))
            }
        }
    }
    if (rows.isEmpty()) {
        QueueEmptyText(stringResource(R.string.queue_empty))
        return
    }
    LazyColumn(
        Modifier.fillMaxWidth(),
        state = listState,
        userScrollEnabled = dragFromQueueIndex < 0,
    ) {
        itemsIndexed(
            rows,
            key = { index, row -> "q:${row.first.queueIndex}:${row.first.mediaId}-$index" },
        ) { _, row ->
            val (track, isCurrent) = row
            val isReorderable = track.queueIndex >= (snapshot.current?.queueIndex ?: Int.MAX_VALUE)
            val dragging = dragFromQueueIndex == track.queueIndex
            QueueTrackRow(
                track = track,
                isCurrent = isCurrent,
                isPlaying = snapshot.isPlaying,
                showHandle = isReorderable && snapshot.reorderEnabled,
                modifier =
                    Modifier
                        .animateItem(
                            // 被拖行不参与 placement 动画，只跟手指走；其余行让位。
                            placementSpec = if (dragging) null else tween(180),
                        )
                        .zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (dragging) dragOffsetPx else 0f
                            shadowElevation = if (dragging) 16f else 0f
                            scaleX = if (dragging) 1.015f else 1f
                            scaleY = if (dragging) 1.015f else 1f
                        }
                        .background(
                            if (dragging) LocalMusicColors.current.surfaceRaised
                            else Color.Transparent,
                        ),
                onClick = { onItemClick(track) },
                onRemove = { onRemoveItem(track) },
                onArtistClick = onArtistClick?.let { handler -> { handler(track) } },
                onDragStart = {
                    dragFromQueueIndex = track.queueIndex
                    dragOffsetPx = 0f
                },
                onDrag = { delta ->
                    dragOffsetPx += delta
                    val fromPos =
                        preview.indexOfFirst { it.queueIndex == dragFromQueueIndex }
                    // 拖拽中队列被清空时 preview 可为空，coerceIn(0,-1) 会抛。
                    if (fromPos >= 0 && preview.isNotEmpty()) {
                        val shift = (dragOffsetPx / rowHeightPx).roundToInt()
                        val targetPos =
                            (fromPos + shift).coerceIn(0, preview.lastIndex)
                        if (targetPos != fromPos) {
                            preview =
                                preview.toMutableList().apply {
                                    add(targetPos, removeAt(fromPos))
                                }
                            dragOffsetPx -= (targetPos - fromPos) * rowHeightPx
                        }
                    }
                },
                onDragEnd = {
                    val fromQueueIndex = dragFromQueueIndex
                    val targetPos = preview.indexOfFirst {
                        it.queueIndex == fromQueueIndex
                    }
                    dragFromQueueIndex = -1
                    dragOffsetPx = 0f
                    if (targetPos >= 0) {
                        // 目标位置对应的原始队列下标：可排序区第 targetPos 位
                        // 原本的 queueIndex（排序前快照）。
                        val originalTarget =
                            reorderable.getOrNull(targetPos)?.queueIndex
                        if (originalTarget != null && originalTarget != fromQueueIndex) {
                            onMoveRequest(fromQueueIndex, originalTarget)
                        }
                    }
                },
                onDragCancel = {
                    dragFromQueueIndex = -1
                    dragOffsetPx = 0f
                    preview = reorderable
                },
            )
        }
    }
}

@Composable
private fun QueueHistoryList(
    snapshot: PlaybackQueueSnapshot,
    onItemClick: (PlaybackQueueTrack) -> Unit,
    onRemoveItem: (PlaybackQueueTrack) -> Unit,
    onArtistClick: ((PlaybackQueueTrack) -> Unit)? = null,
) {
    if (snapshot.history.isEmpty()) {
        QueueEmptyText(stringResource(R.string.queue_history_empty))
        return
    }
    LazyColumn(Modifier.fillMaxWidth()) {
        itemsIndexed(
            snapshot.history.distinctBy { it.queueIndex },
            key = { index, track -> "h:${track.queueIndex}:${track.mediaId}-$index" },
        ) { _, track ->
            QueueTrackRow(
                track = track,
                isCurrent = false,
                isPlaying = false,
                showHandle = false,
                modifier = Modifier.animateItem(),
                onClick = { onItemClick(track) },
                onRemove = { onRemoveItem(track) },
                onArtistClick = onArtistClick?.let { handler -> { handler(track) } },
                onDragStart = {},
                onDrag = {},
                onDragEnd = {},
                onDragCancel = {},
            )
        }
    }
}

@Composable
private fun QueueEmptyText(text: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 160.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text,
            style =
                TextStyle(
                    color = LocalMusicColors.current.textTertiary,
                    fontSize = 14.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
        )
    }
}

private val QueueRowHeight = 46.dp

@Composable
private fun QueueTrackRow(
    track: PlaybackQueueTrack,
    isCurrent: Boolean,
    isPlaying: Boolean,
    showHandle: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    onArtistClick: (() -> Unit)? = null,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    val red = LocalMusicColors.current.playingRed
    val haptics = LocalHapticFeedback.current
    Row(
        modifier
            .fillMaxWidth()
            .height(QueueRowHeight)
            .then(
                // 长按整行拖动（录屏手感）；手柄仍可直接拖。让位由 animateItem 完成。
                if (showHandle) {
                    Modifier.pointerInput(track.queueIndex) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onDragStart()
                            },
                            onDragEnd = onDragEnd,
                            onDragCancel = onDragCancel,
                            onDrag = { change, dragAmount ->
                                change.consume()
                                onDrag(dragAmount.y)
                            },
                        )
                    }
                } else {
                    Modifier
                }
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(start = 16.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isCurrent) {
            QueueEqualizerIcon(color = red, animated = isPlaying)
            Spacer(Modifier.width(6.dp))
        }
        if (track.isVip) {
            VipBadge()
            Spacer(Modifier.width(6.dp))
        }
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                track.title,
                Modifier.weight(1f, fill = false),
                style =
                    TextStyle(
                        color =
                            if (isCurrent) red else LocalMusicColors.current.textPrimary,
                        fontSize = 14.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (track.artist.isNotBlank()) {
                BasicText(
                    " · " + track.artist,
                    // 歌手名子热区优先于整行播放点击；无回调时纯文本。
                    modifier =
                        if (onArtistClick != null) {
                            Modifier
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = smartisanClick(onArtistClick),
                                )
                                .padding(vertical = 6.dp)
                        } else {
                            Modifier
                        },
                    style =
                        TextStyle(
                            color = LocalMusicColors.current.textTertiary,
                            fontSize = 12.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        QueueGlyphButton(
            glyph = QueueGlyph.Close,
            description = stringResource(R.string.queue_remove_track),
            onClick = onRemove,
            touchSize = 36.dp,
            iconSize = 16.dp,
            color = LocalMusicColors.current.textTertiary,
        )
        if (showHandle) {
            Box(
                Modifier
                    .size(width = 36.dp, height = 44.dp)
                    .pointerInput(track.queueIndex) {
                        detectVerticalDragGestures(
                            onDragStart = { onDragStart() },
                            onDragEnd = { onDragEnd() },
                            onDragCancel = { onDragCancel() },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                onDrag(dragAmount)
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                QueueGlyphIcon(
                    glyph = QueueGlyph.Handle,
                    color = LocalMusicColors.current.textTertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            Spacer(Modifier.width(36.dp))
        }
    }
}

@Composable
private fun VipBadge() {
    Box(
        Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(LocalMusicColors.current.playingRed.copy(alpha = 0.12f))
            .padding(horizontal = 3.dp, vertical = 1.dp),
    ) {
        BasicText(
            "VIP",
            style =
                TextStyle(
                    color = LocalMusicColors.current.playingRed,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
        )
    }
}

/** 当前播放行左侧红色小均衡器：播放时三柱跳动，暂停时静止。 */
@Composable
private fun QueueEqualizerIcon(color: Color, animated: Boolean) {
    val transition = rememberInfiniteTransition(label = "queue equalizer")
    val phase by
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(720, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            label = "queue equalizer phase",
        )
    Canvas(Modifier.size(width = 12.dp, height = 12.dp)) {
        val barWidth = size.width / 5f
        val heights =
            if (animated) {
                listOf(
                    0.45f + 0.4f * kotlin.math.abs(kotlin.math.sin(phase * 6.28f)),
                    0.9f - 0.45f * kotlin.math.abs(kotlin.math.sin(phase * 6.28f + 1.2f)),
                    0.55f + 0.35f * kotlin.math.abs(kotlin.math.cos(phase * 6.28f)),
                )
            } else {
                listOf(0.5f, 0.8f, 0.6f)
            }
        heights.forEachIndexed { index, fraction ->
            val x = barWidth * (index * 2 + 0.5f)
            val barHeight = size.height * fraction.coerceIn(0.15f, 1f)
            drawLine(
                color = color,
                start = Offset(x, size.height),
                end = Offset(x, size.height - barHeight),
                strokeWidth = barWidth,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun QueueBottomButton(
    text: String,
    glyph: QueueGlyph,
    active: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val contentColor =
        if (enabled) LocalMusicColors.current.textPrimary
        else LocalMusicColors.current.textTertiary
    val glyphColor =
        when {
            !enabled -> LocalMusicColors.current.textTertiary
            active -> LocalMusicColors.current.playingRed
            else -> LocalMusicColors.current.textPrimary
        }
    // 三钮等宽时按文案长度降字号，避免截断（参考图两钮 14sp）。
    val labelSize =
        when {
            text.length >= 9 -> 11.sp
            text.length >= 7 -> 12.sp
            text.length >= 6 -> 13.sp
            else -> 14.sp
        }
    Row(
        modifier
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(LocalMusicColors.current.surfaceRaised)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                enabled = enabled,
                onClick = smartisanClick(onClick),
            )
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QueueGlyphIcon(glyph, glyphColor, Modifier.size(17.dp))
        Spacer(Modifier.width(5.dp))
        BasicText(
            text,
            Modifier.weight(1f, fill = false),
            style =
                TextStyle(
                    color = contentColor,
                    fontSize = labelSize,
                    fontWeight = FontWeight.Medium,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun QueueGlyphButton(
    glyph: QueueGlyph,
    description: String,
    onClick: () -> Unit,
    touchSize: androidx.compose.ui.unit.Dp = 40.dp,
    iconSize: androidx.compose.ui.unit.Dp = 20.dp,
    color: Color? = null,
) {
    Box(
        Modifier
            .size(touchSize)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            ),
        contentAlignment = Alignment.Center,
    ) {
        QueueGlyphIcon(
            glyph = glyph,
            color = color ?: LocalMusicColors.current.textPrimary,
            modifier = Modifier.size(iconSize),
        )
        // 无障碍描述由 semantics 承载（图标本身无文本）。
        Box(
            Modifier
                .size(1.dp)
                .semantics {
                    contentDescription = description
                },
        )
    }
}

private enum class QueueGlyph {
    PlayMode,
    Trash,
    Close,
    Handle,
    HeartSpark,
    Transition,
}

/** 手绘线条图标：24 网格、描边 1.8/24，与详情页 DetailIcon 同风格。 */
@Composable
private fun QueueGlyphIcon(glyph: QueueGlyph, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val grid = iconGrid()
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            gridLine(grid, x1, y1, x2, y2, color)
        fun polyline(vararg points: Pair<Float, Float>) =
            gridPolyline(grid, points.toList(), color)
        when (glyph) {
            QueueGlyph.PlayMode -> {
                line(4f, 6.5f, 20f, 6.5f)
                line(4f, 12f, 16.5f, 12f)
                line(4f, 17.5f, 12.5f, 17.5f)
                // 右下小箭头（模式切换）
                polyline(15.5f to 15f, 20f to 19.5f)
                polyline(15.8f to 19.5f, 20f to 19.5f, 20f to 15.3f)
            }
            QueueGlyph.Trash -> {
                line(4.5f, 6.5f, 19.5f, 6.5f)
                polyline(9.5f to 6.5f, 9.5f to 4.2f, 14.5f to 4.2f, 14.5f to 6.5f)
                val bin = grid.path {
                    moveTo(6.2f, 6.5f)
                    lineTo(7.2f, 18.6f)
                    quadraticTo(7.4f, 20.2f, 9f, 20.2f)
                    lineTo(15f, 20.2f)
                    quadraticTo(16.6f, 20.2f, 16.8f, 18.6f)
                    lineTo(17.8f, 6.5f)
                }
                gridPath(grid, bin, color)
                line(10.2f, 10f, 10.5f, 16.8f)
                line(13.8f, 10f, 13.5f, 16.8f)
            }
            QueueGlyph.Close -> {
                line(6.5f, 6.5f, 17.5f, 17.5f)
                line(17.5f, 6.5f, 6.5f, 17.5f)
            }
            QueueGlyph.Handle -> {
                listOf(7f, 12f, 17f).forEach { cy -> line(4.5f, cy, 19.5f, cy) }
            }
            QueueGlyph.HeartSpark -> {
                // 心形轮廓（与 DetailIcon.Heart 同几何，略左移给右上小星留位）+ 小星
                val heart = grid.path {
                    moveTo(10.4f, 19.6f)
                    cubicTo(10.4f, 19.6f, 3.2f, 15.1f, 3.2f, 10.1f)
                    cubicTo(3.2f, 7.5f, 5.1f, 5.6f, 7.3f, 5.6f)
                    cubicTo(8.7f, 5.6f, 9.8f, 6.3f, 10.4f, 7.3f)
                    cubicTo(11f, 6.3f, 12.1f, 5.6f, 13.5f, 5.6f)
                    cubicTo(15.7f, 5.6f, 17.6f, 7.5f, 17.6f, 10.1f)
                    cubicTo(17.6f, 15.1f, 10.4f, 19.6f, 10.4f, 19.6f)
                    close()
                }
                gridPath(grid, heart, color, widthUnits = 1f)
                line(19.6f, 2.8f, 19.6f, 7.2f)
                line(17.4f, 5f, 21.8f, 5f)
            }
            QueueGlyph.Transition -> {
                // 双圆交叠（智能过渡）
                gridCircle(grid, 9f, 12f, 6.2f, color)
                gridCircle(grid, 15f, 12f, 6.2f, color)
            }
        }
    }
}


/**
 * 按队列快照行定位真实下标：快照构建后队列可能已被心动/漫游补歌、
 * 删除或清空替换，旧 queueIndex 可能越界（seekToDefaultPosition 直接
 * 抛 IllegalSeekPositionException 闪退）或指向另一首。先校验下标处
 * mediaId 一致，不一致按 mediaId 找回，找不到返回 -1 不动作。
 */
internal fun Player.resolveQueueTrackIndex(track: PlaybackQueueTrack): Int {
    val count = mediaItemCount
    if (count <= 0) return -1
    val index = track.queueIndex
    if (index in 0 until count &&
        runCatching { getMediaItemAt(index).mediaId }.getOrNull() == track.mediaId
    ) {
        return index
    }
    for (i in 0 until count) {
        if (runCatching { getMediaItemAt(i).mediaId }.getOrNull() == track.mediaId) {
            return i
        }
    }
    return -1
}

/** 点队列行播放：定位失败不 seek，避免越界闪退。返回是否已切歌。 */
internal fun Player.seekToQueueTrack(track: PlaybackQueueTrack): Boolean {
    val index = resolveQueueTrackIndex(track)
    if (index < 0) return false
    // 定位与 seek 之间队列仍可能被补歌/清空/控制器释放，
    // seek 越界或已释放抛异常不能带崩整个应用。
    return runCatching {
        seekToDefaultPosition(index)
        true
    }.getOrDefault(false)
}

/** 切下一首：确有下一首才 seek 并自动播放（暂停态切歌成功自动播放）。 */
internal fun Player.seekToNextAndPlay(): Boolean {
    if (!runCatching { hasNextMediaItem() }.getOrDefault(false)) return false
    return runCatching {
        seekToNext()
        play()
        true
    }.getOrDefault(false)
}

/** 切上一首：确有上一首才 seek 并自动播放；无上一首不重启当前曲。 */
internal fun Player.seekToPreviousAndPlay(): Boolean {
    if (!runCatching { hasPreviousMediaItem() }.getOrDefault(false)) return false
    return runCatching {
        seekToPrevious()
        play()
        true
    }.getOrDefault(false)
}
