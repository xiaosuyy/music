package com.smartisan.music.ui.shell

import com.smartisan.music.ui.theme.LocalMusicColors

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.zIndex
import com.smartisan.music.R
import com.smartisan.music.ui.navigation.LocalNavigationTitleInline
import com.smartisan.music.ui.navigation.LocalProjectedNavigationTitle
import com.smartisan.music.ui.navigation.ProjectedNavigationTitle
import com.smartisan.music.ui.navigation.RenderProjectedNavigationTitle
import com.smartisan.music.ui.navigation.SmartisanNavigationMotion
import com.smartisan.music.ui.navigation.SmartisanTitleMotion

/**
 * Navigation state belongs to the caller; this host retains only the outgoing drawing.
 *
 * [secondaryDepth] distinguishes drilling deeper from returning to a parent page when
 * both pages are secondary pages (for example Settings → Playback & downloads →
 * Background playback protection). Forward: the new page slides in from the right.
 * Back: the current page slides out to the right, revealing its parent underneath.
 * Without the depth, a parent page was mistaken for a new page and slid in from
 * the right on back, which is the reversed direction users reported.
 */
@Composable
internal fun <T : Any> PageStackTransition(
    secondaryKey: T?,
    modifier: Modifier = Modifier,
    label: String = "page stack transition",
    sharedMotion: SmartisanNavigationMotion? = null,
    projectTitles: Boolean = false,
    titleProjectionEnabled: Boolean = true,
    secondaryDepth: Int = if (secondaryKey == null) 0 else 1,
    primaryContent: @Composable () -> Unit,
    secondaryContent: @Composable (T) -> Unit,
) {
    val localMotion = remember { SmartisanNavigationMotion(secondaryKey != null) }
    val motion = sharedMotion ?: localMotion
    val primaryTitle = remember { ProjectedNavigationTitle() }
    val secondaryTitle = remember { ProjectedNavigationTitle() }
    val parentTitle = LocalProjectedNavigationTitle.current
    val parentInline = LocalNavigationTitleInline.current

    // topKey is drawn above underlayKey (or the primary page when underlayKey is
    // null). During a transition motion.position goes 0 (underlay shown) → 1
    // (top shown) when pushing, and 1 → 0 when popping.
    var topKey by remember { mutableStateOf(secondaryKey) }
    var underlayKey by remember { mutableStateOf<T?>(null) }
    var transitioning by remember { mutableStateOf(false) }
    var previousDepth by remember { mutableIntStateOf(secondaryDepth) }

    LaunchedEffect(secondaryKey, secondaryDepth) {
        val oldTop = topKey
        val oldDepth = previousDepth
        previousDepth = secondaryDepth
        when {
            secondaryKey == oldTop -> {
                // Settled, or reversing a pop back to the page still on top.
                if (secondaryKey != null && transitioning) {
                    motion.animateTo(true)
                    underlayKey = null
                    transitioning = false
                }
            }
            secondaryKey != null && secondaryKey == underlayKey -> {
                // Reversing a push: slide the top page back out to the right.
                transitioning = true
                motion.animateTo(false)
                topKey = secondaryKey
                underlayKey = null
                transitioning = false
            }
            secondaryKey != null && oldTop != null && secondaryDepth < oldDepth -> {
                // Pop to a parent secondary page: current page exits right.
                underlayKey = secondaryKey
                transitioning = true
                motion.snapTo(true)
                motion.animateTo(false)
                topKey = secondaryKey
                underlayKey = null
                transitioning = false
            }
            secondaryKey != null && oldTop != null -> {
                // Push (or sibling switch): new page enters from the right.
                underlayKey = oldTop
                topKey = secondaryKey
                transitioning = true
                motion.snapTo(false)
                motion.animateTo(true)
                underlayKey = null
                transitioning = false
            }
            secondaryKey != null -> {
                underlayKey = null
                topKey = secondaryKey
                transitioning = true
                motion.snapTo(false)
                motion.animateTo(true)
                transitioning = false
            }
            oldTop != null -> {
                // Pop to the primary page: secondary page exits right.
                underlayKey = null
                transitioning = true
                motion.snapTo(true)
                motion.animateTo(false)
                topKey = null
                transitioning = false
            }
        }
    }

    BoxWithConstraints(modifier.clipToBounds()) {
        val width = with(LocalDensity.current) { maxWidth.toPx() }
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                translationX = when {
                    transitioning -> -width * motion.position.value
                    topKey != null -> -width
                    else -> 0f
                }
            }
        ) {
            CompositionLocalProvider(
                LocalProjectedNavigationTitle provides
                    if (projectTitles) primaryTitle else parentTitle,
                LocalNavigationTitleInline provides
                    if (projectTitles) !titleProjectionEnabled else parentInline,
            ) {
                val underlay = underlayKey
                if (underlay != null) {
                    secondaryContent(underlay)
                } else {
                    primaryContent()
                }
            }
        }
        topKey?.let { entry ->
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer {
                        translationX =
                            if (transitioning) {
                                width * (1f - motion.position.value)
                            } else {
                                0f
                            }
                    }
                    .zIndex(1f)
            ) {
                CompositionLocalProvider(
                    LocalProjectedNavigationTitle provides
                        if (projectTitles) secondaryTitle else parentTitle,
                    LocalNavigationTitleInline provides
                        if (projectTitles) !titleProjectionEnabled else parentInline,
                ) {
                    secondaryContent(entry)
                }
            }
        }
        if (projectTitles && titleProjectionEnabled) {
            val titleHeight =
                WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
                    dimensionResource(R.dimen.title_bar_height)
            Box(
                Modifier.fillMaxWidth()
                    .height(titleHeight)
                    .background(LocalMusicColors.current.titleBarBackground)
                    .zIndex(2f)
            ) {
                RenderProjectedNavigationTitle(primaryTitle, SmartisanTitleMotion(motion, false))
                RenderProjectedNavigationTitle(secondaryTitle, SmartisanTitleMotion(motion, true))
            }
        }
    }
}
