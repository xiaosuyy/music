package com.smartisan.music.ui.playback

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.data.settings.LyricsFontSizeDefaultSp
import com.smartisan.music.data.settings.PlaybackSettings
import com.smartisan.music.data.settings.PlaybackSettingsStore
import com.smartisan.music.playback.EmbeddedLyrics
import com.smartisan.music.playback.EmbeddedLyricsLine
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first

// Reverse resources:
// - lrc_layout.xml: full-height ListView with 80dp vertical fading edges
// - lrc_item_layout.xml: text_size_lryric=15sp and lineSpacingExtra=6dp
// - values-xxhdpi-v4/dimens.xml: lrc_horizontal_padding=53.599976dp
// 图七全幅歌词：封面取色背景上白字，当前行大字亮白、上下渐暗。
private fun playbackLyricsPrimaryStyle(fontSizeSp: Float): TextStyle =
    TextStyle(
        fontSize = fontSizeSp.sp,
        fontWeight = FontWeight.Medium,
        color = Color.White,
        textAlign = TextAlign.Center,
    )

private fun playbackLyricsSecondaryStyle(fontSizeSp: Float): TextStyle =
    TextStyle(
        fontSize = fontSizeSp.sp,
        color = Color.White,
        textAlign = TextAlign.Center,
    )

private fun playbackLyricsTranslationStyle(fontSizeSp: Float): TextStyle =
    TextStyle(
        fontSize = (fontSizeSp - 2f).coerceAtLeast(10f).sp,
        color = Color.White,
        textAlign = TextAlign.Center,
    )
private val PlaybackLyricsHorizontalPadding = 32.dp
private val PlaybackLyricsLineSpacing = 10.dp
private val PlaybackLyricsRowHeight = 26.dp
private val PlaybackLyricsParagraphGap = 16.dp
private const val PlaybackLyricsSmoothScrollMaxLineJump = 4
private const val PlaybackLyricsManualScrollResumeDelayMillis = 2_800L
private const val PlaybackLyricsManualScrollMarkIntervalMillis = 220L

@Composable
internal fun PlaybackBottomControls(
    width: Dp,
    bottomInset: Dp,
    state: PlaybackScreenState,
    entranceTimeMillis: Float,
    onRepeatClick: () -> Unit,
    onPreviousClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onShuffleClick: () -> Unit,
    onVolumeChange: (Float) -> Unit,
) {
    val density = LocalDensity.current
    val bottomSpacing = playbackBottomControlsBottomSpacing(bottomInset)
    val volumeEntranceProgress =
        playbackEntranceProgress(
            timeMillis = entranceTimeMillis,
            delayMillis = PlaybackVolumeEntranceDelayMillis,
            durationMillis = PlaybackControlEntranceDurationMillis,
        )
    val controlEntranceOffsetPx =
        with(density) {
            PlaybackControlEntranceOffset.roundToPx().toFloat()
        }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier =
                Modifier.width(width).padding(bottom = PlaybackBottomControlsContentBottomPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PlaybackControlButtons(
                isPlaying = state.isPlaybackActive,
                repeatMode = state.repeatMode,
                shuffleEnabled = state.shuffleEnabled,
                controlWidth = width,
                entranceTimeMillis = entranceTimeMillis,
                onRepeatClick = onRepeatClick,
                onPreviousClick = onPreviousClick,
                onPlayPauseClick = onPlayPauseClick,
                onNextClick = onNextClick,
                onShuffleClick = onShuffleClick,
            )
            PlaybackVolumeBar(
                modifier =
                    Modifier.padding(top = PlaybackBottomControlsVolumeTopPadding).graphicsLayer {
                        translationY = (1f - volumeEntranceProgress) * controlEntranceOffsetPx
                    },
                width = width,
                value = state.volume.coerceIn(0f, 1f),
                onValueChange = onVolumeChange,
            )
        }
        Spacer(modifier = Modifier.height(bottomSpacing))
    }
}

private fun playbackBottomControlsBottomSpacing(bottomInset: Dp): Dp {
    return (PlaybackBottomControlsBottomSpacing + bottomInset).coerceAtLeast(
        PlaybackBottomControlsMinimumBottomSpacing
    )
}

@Composable
internal fun PlaybackLyricsOverlay(
    mediaId: String?,
    lyrics: EmbeddedLyrics?,
    fallbackLines: List<String>,
    currentPositionMs: Long,
    modifier: Modifier = Modifier,
    showTranslation: Boolean = true,
) {
    // 歌词字号持久化设置：更多弹层里拖动调节时经 DataStore 实时下发，
    // 歌词页在弹层后同步变大变小，边调边看。
    val context = LocalContext.current
    val settingsStore = remember(context) { PlaybackSettingsStore(context.applicationContext) }
    val playbackSettings by settingsStore.settings
        .collectAsState(initial = PlaybackSettings())
    val lyricsFontSizeSp = playbackSettings.lyricsFontSizeSp
    val lyricsTimingKey = if (lyrics?.isTimeSynced == true) currentPositionMs else Long.MIN_VALUE
    val renderModel =
        remember(lyrics, fallbackLines, lyricsTimingKey) {
            buildPlaybackLyricsRenderModel(
                lyrics = lyrics,
                fallbackLines = fallbackLines,
                currentPositionMs = currentPositionMs,
            )
        }

    key(mediaId, lyrics, fallbackLines) {
        val listState = rememberLazyListState()
        val autoFollowState = remember { PlaybackLyricsAutoFollowState() }
        val manualScrollConnection =
            remember(renderModel.mode, autoFollowState) {
                object : NestedScrollConnection {
                    override fun onPreScroll(
                        available: Offset,
                        source: NestedScrollSource,
                    ): Offset {
                        if (
                            renderModel.mode == PlaybackLyricsMode.Timed &&
                                source == NestedScrollSource.UserInput &&
                                available.y != 0f
                        ) {
                            autoFollowState.suspendForManualScroll()
                        }
                        return Offset.Zero
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        if (renderModel.mode == PlaybackLyricsMode.Timed && available.y != 0f) {
                            autoFollowState.suspendForManualScroll()
                        }
                        return Velocity.Zero
                    }
                }
            }

        BoxWithConstraints(modifier = modifier) {
            val centerPadding =
                remember(maxHeight, renderModel, lyricsFontSizeSp, showTranslation) {
                    val focusRowHeight =
                        renderModel.lines.getOrNull(renderModel.focusIndex)
                            ?.rowHeight(showTranslation, lyricsFontSizeSp)
                            ?: playbackLyricsRowHeight(lyricsFontSizeSp)
                    ((maxHeight - focusRowHeight) / 2f).coerceAtLeast(0.dp)
                }
            val visualCenterIndex by
                remember(listState, renderModel) {
                    derivedStateOf {
                        if (
                            renderModel.mode != PlaybackLyricsMode.Static &&
                                !autoFollowState.suspended
                        ) {
                            renderModel.alphaAnchorIndex
                        } else {
                            listState.centeredVisibleItemIndex(renderModel.alphaAnchorIndex)
                        }
                    }
                }

            LaunchedEffect(
                autoFollowState.suspended,
                autoFollowState.manualScrollGeneration,
                renderModel.mode,
            ) {
                if (autoFollowState.suspended && renderModel.mode == PlaybackLyricsMode.Timed) {
                    snapshotFlow { listState.isScrollInProgress }
                        .filter { scrolling -> !scrolling }
                        .first()
                    delay(PlaybackLyricsManualScrollResumeDelayMillis)
                    autoFollowState.resume()
                }
            }

            LaunchedEffect(
                renderModel.focusIndex,
                renderModel.mode,
                autoFollowState.suspended,
            ) {
                if (renderModel.focusIndex !in 0 until listState.layoutInfo.totalItemsCount) {
                    return@LaunchedEffect
                }
                when (renderModel.mode) {
                    PlaybackLyricsMode.Timed -> {
                        if (autoFollowState.suspended) return@LaunchedEffect
                        if (autoFollowState.shouldAnimateTo(renderModel.focusIndex)) {
                            listState.animateScrollToItem(index = renderModel.focusIndex)
                        } else {
                            listState.scrollToItem(index = renderModel.focusIndex)
                        }
                    }
                    PlaybackLyricsMode.Fallback -> {
                        autoFollowState.resetFocusTracking()
                        listState.scrollToItem(index = renderModel.focusIndex)
                    }
                    PlaybackLyricsMode.Static -> {
                        autoFollowState.resetFocusTracking()
                    }
                }
            }

            LazyColumn(
                modifier =
                    Modifier.fillMaxSize()
                        .nestedScroll(manualScrollConnection)
                        .padding(horizontal = PlaybackLyricsHorizontalPadding),
                state = listState,
                userScrollEnabled = renderModel.mode != PlaybackLyricsMode.Fallback,
                contentPadding = PaddingValues(vertical = centerPadding),
                verticalArrangement = Arrangement.spacedBy(PlaybackLyricsLineSpacing),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                itemsIndexed(
                    items = renderModel.lines,
                    key = { index, line -> "${renderModel.mode}-$index-${line.text}" },
                ) { index, line ->
                    val highlighted = renderModel.highlightedIndex == index
                    val style =
                        if (highlighted) {
                            playbackLyricsPrimaryStyle(lyricsFontSizeSp)
                        } else {
                            playbackLyricsSecondaryStyle(lyricsFontSizeSp)
                        }
                    Box(
                        modifier = Modifier.fillMaxWidth()
                            .height(line.rowHeight(showTranslation, lyricsFontSizeSp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (line.text.isNotBlank()) {
                            PlaybackLyricsLineText(
                                line = line,
                                showTranslation = showTranslation,
                                style =
                                    style.copy(
                                        color =
                                            style.color.copy(
                                                alpha =
                                                    alphaForDistance(abs(index - visualCenterIndex))
                                            )
                                    ),
                                highlighted = highlighted,
                                fontSizeSp = lyricsFontSizeSp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaybackLyricsLineText(
    line: PlaybackLyricsLineRenderModel,
    style: TextStyle,
    highlighted: Boolean,
    showTranslation: Boolean = true,
    fontSizeSp: Float = LyricsFontSizeDefaultSp,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val text =
            if (highlighted && line.tokens.isNotEmpty()) {
                line.toAnnotatedString(
                    activeColor = Color.White.copy(alpha = style.color.alpha),
                    pendingColor = Color.White.copy(alpha = style.color.alpha),
                )
            } else {
                AnnotatedString(line.text)
            }
        val isCreditLine =
            line.text.startsWith("作词") || line.text.startsWith("作曲") ||
                line.text.startsWith("词：") || line.text.startsWith("曲：") ||
                line.text.startsWith("词:") || line.text.startsWith("曲:")
        Text(
            text = text,
            style =
                if (isCreditLine) {
                    style.copy(
                        fontSize = (fontSizeSp - 2f).coerceAtLeast(10f).sp,
                        fontWeight = FontWeight.Normal,
                        color = style.color.copy(alpha = style.color.alpha * 0.85f),
                    )
                } else {
                    style
                },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        if (showTranslation && line.translation.isNotBlank()) {
            Text(
                text = line.translation,
                style =
                    playbackLyricsTranslationStyle(fontSizeSp).copy(
                        color = Color.White.copy(alpha = style.color.alpha * 0.85f)
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            )
        }
    }
}

private fun playbackLyricsRowHeight(fontSizeSp: Float): Dp =
    (fontSizeSp * 1.9f).dp.coerceAtLeast(PlaybackLyricsRowHeight)

private fun PlaybackLyricsLineRenderModel.rowHeight(
    showTranslation: Boolean = true,
    fontSizeSp: Float = LyricsFontSizeDefaultSp,
): Dp {
    return when {
        text.isBlank() -> PlaybackLyricsParagraphGap
        showTranslation && translation.isNotBlank() ->
            playbackLyricsRowHeight(fontSizeSp) +
                ((fontSizeSp - 2f).coerceAtLeast(10f) * 1.6f).dp
        else -> playbackLyricsRowHeight(fontSizeSp)
    }
}

private fun PlaybackLyricsLineRenderModel.toAnnotatedString(
    activeColor: Color,
    pendingColor: Color,
): AnnotatedString = buildAnnotatedString {
    tokens.forEach { token ->
        withStyle(SpanStyle(color = if (token.active) activeColor else pendingColor)) {
            append(token.text)
        }
    }
}

internal enum class PlaybackLyricsMode {
    Timed,
    Static,
    Fallback,
}

internal data class PlaybackLyricsRenderModel(
    val mode: PlaybackLyricsMode,
    val lines: List<PlaybackLyricsLineRenderModel>,
    val focusIndex: Int,
    val alphaAnchorIndex: Int,
    val highlightedIndex: Int?,
)

internal data class PlaybackLyricsLineRenderModel(
    val text: String,
    val tokens: List<PlaybackLyricsTokenRenderModel> = emptyList(),
    val activeTokenIndex: Int? = null,
    val translation: String = "",
)

internal data class PlaybackLyricsTokenRenderModel(
    val text: String,
    val active: Boolean,
)

private class PlaybackLyricsAutoFollowState {
    var suspended by mutableStateOf(false)
        private set

    var manualScrollGeneration by mutableIntStateOf(0)
        private set

    private var lastManualScrollMarkMillis = 0L
    private var lastFocusIndex: Int? = null

    fun suspendForManualScroll() {
        val now = SystemClock.uptimeMillis()
        if (now - lastManualScrollMarkMillis >= PlaybackLyricsManualScrollMarkIntervalMillis) {
            manualScrollGeneration += 1
            lastManualScrollMarkMillis = now
        }
        suspended = true
    }

    fun resume() {
        suspended = false
    }

    fun resetFocusTracking() {
        lastFocusIndex = null
    }

    fun shouldAnimateTo(focusIndex: Int): Boolean {
        val previousIndex = lastFocusIndex
        lastFocusIndex = focusIndex
        return previousIndex != null &&
            abs(focusIndex - previousIndex) <= PlaybackLyricsSmoothScrollMaxLineJump
    }
}

internal fun buildPlaybackLyricsRenderModel(
    lyrics: EmbeddedLyrics?,
    fallbackLines: List<String>,
    currentPositionMs: Long,
): PlaybackLyricsRenderModel {
    if (lyrics == null || lyrics.lines.isEmpty()) {
        return buildFallbackPlaybackLyricsRenderModel(fallbackLines)
    }

    return if (lyrics.isTimeSynced) {
        buildTimedPlaybackLyricsRenderModel(lyrics, currentPositionMs)
    } else {
        buildStaticPlaybackLyricsRenderModel(lyrics)
    }
}

private fun buildFallbackPlaybackLyricsRenderModel(
    fallbackLines: List<String>
): PlaybackLyricsRenderModel {
    val focusIndex = fallbackLines.lastIndex.coerceAtLeast(0).coerceAtMost(2)
    return PlaybackLyricsRenderModel(
        mode = PlaybackLyricsMode.Fallback,
        lines = fallbackLines.map { line -> PlaybackLyricsLineRenderModel(text = line) },
        focusIndex = focusIndex,
        alphaAnchorIndex = focusIndex,
        highlightedIndex = focusIndex,
    )
}

private fun buildTimedPlaybackLyricsRenderModel(
    lyrics: EmbeddedLyrics,
    currentPositionMs: Long,
): PlaybackLyricsRenderModel {
    val activeIndex =
        lyrics.lines.indexOfLast { (it.timestampMs ?: Long.MAX_VALUE) <= currentPositionMs }
    val focusIndex = activeIndex.takeIf { it >= 0 } ?: 0
    return PlaybackLyricsRenderModel(
        mode = PlaybackLyricsMode.Timed,
        lines =
            lyrics.lines.mapIndexed { index, line ->
                line.toRenderModel(
                    currentPositionMs = currentPositionMs,
                    includeTokenProgress = index == activeIndex,
                )
            },
        focusIndex = focusIndex,
        alphaAnchorIndex = focusIndex,
        highlightedIndex = activeIndex.takeIf { it >= 0 },
    )
}

private fun buildStaticPlaybackLyricsRenderModel(
    lyrics: EmbeddedLyrics
): PlaybackLyricsRenderModel =
    PlaybackLyricsRenderModel(
        mode = PlaybackLyricsMode.Static,
        lines =
            lyrics.lines.map { line ->
                line.toRenderModel(currentPositionMs = 0L, includeTokenProgress = false)
            },
        focusIndex = 0,
        alphaAnchorIndex = 0,
        highlightedIndex = null,
    )

private fun EmbeddedLyricsLine.toRenderModel(
    currentPositionMs: Long,
    includeTokenProgress: Boolean,
): PlaybackLyricsLineRenderModel {
    val activeTokenIndex =
        if (includeTokenProgress && tokens.isNotEmpty()) {
            tokens
                .indexOfLast { token -> token.timestampMs <= currentPositionMs }
                .takeIf { index -> index >= 0 }
        } else {
            null
        }
    return PlaybackLyricsLineRenderModel(
        text = text,
        translation = translation,
        tokens =
            tokens.mapIndexed { index, token ->
                PlaybackLyricsTokenRenderModel(
                    text = token.text,
                    active = activeTokenIndex != null && index <= activeTokenIndex,
                )
            },
        activeTokenIndex = activeTokenIndex,
    )
}

private fun alphaForDistance(distance: Int): Float =
    when (distance) {
        0 -> 1f
        1 -> 0.62f
        2 -> 0.48f
        3 -> 0.36f
        4 -> 0.26f
        else -> 0.18f
    }

private fun LazyListState.centeredVisibleItemIndex(fallbackIndex: Int): Int {
    val layoutInfo = layoutInfo
    val visibleItems = layoutInfo.visibleItemsInfo
    if (visibleItems.isEmpty()) {
        return fallbackIndex
    }
    val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
    return visibleItems
        .minByOrNull { item ->
            abs((item.offset + (item.size / 2)) - viewportCenter)
        }
        ?.index ?: fallbackIndex
}
