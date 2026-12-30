package com.smartisan.music.ui.songs

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.ui.theme.LocalMusicColors
import kotlinx.coroutines.delay

private val AlphabetLetters = ('A'..'Z').map(Char::toString) + "#"

/**
 * 字母索引：只在列表滚动时出现，不常驻；停下后保留 2.5 秒方便点选，
 * 手指按住/拖动期间不消失。点任意字母立即定位，按住上下拖连续换字，
 * 当前字母在左侧气泡放大显示。触摸区 36dp 宽，字母全量 A-Z/# 均可达。
 */
@Composable
internal fun ScrollOnlyQuickBar(
    listState: LazyListState,
    onLetter: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var visible by remember { mutableStateOf(false) }
    var interacting by remember { mutableStateOf(false) }
    var selectedIndex by remember { mutableIntStateOf(-1) }
    val latestOnLetter by rememberUpdatedState(onLetter)

    LaunchedEffect(listState.isScrollInProgress, interacting) {
        if (listState.isScrollInProgress || interacting) {
            visible = true
        } else if (visible) {
            delay(2_500L)
            if (!listState.isScrollInProgress && !interacting) {
                visible = false
                selectedIndex = -1
            }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(160)) + slideInHorizontally(tween(200)) { it / 2 },
        exit = fadeOut(tween(220)) + slideOutHorizontally(tween(220)) { it / 2 },
        modifier = modifier,
    ) {
        AlphabetIndexBar(
            selectedIndex = selectedIndex,
            interacting = interacting,
            onSelect = { index ->
                if (index != selectedIndex) {
                    selectedIndex = index
                    latestOnLetter(AlphabetLetters[index])
                }
            },
            onInteractingChange = { interacting = it },
            modifier = Modifier.fillMaxHeight(),
        )
    }
}

@Composable
private fun AlphabetIndexBar(
    selectedIndex: Int,
    interacting: Boolean,
    onSelect: (Int) -> Unit,
    onInteractingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalMusicColors.current
    var barSize by remember { mutableStateOf(IntSize.Zero) }
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestInteracting by rememberUpdatedState(onInteractingChange)

    fun indexAt(y: Float): Int {
        val height = barSize.height.coerceAtLeast(1)
        // 上下各留 12dp 视觉边距，触摸映射与字母排布一致。
        val top = height * 0.015f
        val usable = (height - top * 2f).coerceAtLeast(1f)
        return (((y - top) / usable) * AlphabetLetters.size)
            .toInt()
            .coerceIn(0, AlphabetLetters.lastIndex)
    }

    Box(
        modifier
            .width(92.dp)
            .fillMaxHeight(),
        contentAlignment = Alignment.CenterEnd,
    ) {
        if (interacting && selectedIndex >= 0) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = 2.dp)
                    .size(52.dp)
                    .shadow(8.dp, CircleShape)
                    .clip(CircleShape)
                    .background(colors.playingRed),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    AlphabetLetters[selectedIndex],
                    style = TextStyle(
                        color = androidx.compose.ui.graphics.Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                )
            }
        }
        Column(
            Modifier
                .width(36.dp)
                .fillMaxHeight()
                .padding(vertical = 6.dp)
                .shadow(6.dp, RoundedCornerShape(18.dp))
                .clip(RoundedCornerShape(18.dp))
                .background(colors.surfaceCard.copy(alpha = 0.94f))
                .onSizeChanged { barSize = it }
                .semantics {
                    contentDescription = "字母索引，点按或上下拖动选择字母"
                    customActions = AlphabetLetters.map { letter ->
                        CustomAccessibilityAction(letter) {
                            latestOnSelect(AlphabetLetters.indexOf(letter))
                            true
                        }
                    }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(
                            requireUnconsumed = false,
                            pass = PointerEventPass.Initial,
                        )
                        down.consume()
                        latestInteracting(true)
                        latestOnSelect(indexAt(down.position.y))
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes
                                    .firstOrNull { it.id == down.id } ?: break
                                change.consume()
                                if (!change.pressed) break
                                latestOnSelect(indexAt(change.position.y))
                            }
                        } finally {
                            latestInteracting(false)
                        }
                    }
                }
                .padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AlphabetLetters.forEachIndexed { index, letter ->
                val selected = index == selectedIndex
                Box(
                    Modifier
                        .width(28.dp)
                        .weight(1f)
                        .clip(CircleShape)
                        .background(
                            if (selected) colors.playingRed
                            else androidx.compose.ui.graphics.Color.Transparent,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        letter,
                        style = TextStyle(
                            color = if (selected) {
                                androidx.compose.ui.graphics.Color.White
                            } else {
                                colors.textTertiary
                            },
                            fontSize = 10.sp,
                            fontWeight = if (selected) {
                                FontWeight.Bold
                            } else {
                                FontWeight.Medium
                            },
                            textAlign = TextAlign.Center,
                            platformStyle = PlatformTextStyle(
                                includeFontPadding = false,
                            ),
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
