package com.smartisan.music.ui.shell.titlebar

import com.smartisan.music.ui.theme.LocalMusicColors

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.dimensionResource
import com.smartisan.music.R
import com.smartisan.music.ui.navigation.LocalSmartisanTitleMotion
import com.smartisan.music.ui.navigation.ProjectableNavigationTitle
import com.smartisan.music.ui.navigation.SmartisanNavigationMotion
import com.smartisan.music.ui.navigation.SmartisanTitleMotion
import kotlinx.coroutines.flow.first

/** Keep the title background stationary; only the individual title and action slots animate. */
@Composable
internal fun <T : Any> TitleBarTransition(
    secondaryKey: T?,
    modifier: Modifier = Modifier,
    label: String = "title bar transition",
    sharedMotion: SmartisanNavigationMotion? = null,
    secondaryDepth: Int = if (secondaryKey == null) 0 else 1,
    primaryContent: @Composable () -> Unit,
    secondaryContent: @Composable (T) -> Unit,
) {
    val localMotion = remember { SmartisanNavigationMotion(secondaryKey != null) }
    val motion = sharedMotion ?: localMotion

    // topKey is drawn above underlayKey (or the primary title when underlayKey
    // is null). secondaryDepth tells a pop back to a parent secondary page
    // apart from a push to a deeper one, so the title moves the same way as
    // the page instead of always animating forward.
    var topKey by remember { mutableStateOf(secondaryKey) }
    var underlayKey by remember { mutableStateOf<T?>(null) }
    var previousDepth by remember { mutableIntStateOf(secondaryDepth) }

    LaunchedEffect(secondaryKey, secondaryDepth) {
        if (sharedMotion != null) {
            // PageStackTransition drives the shared motion; only retain the
            // outgoing title until it has closed.
            if (secondaryKey != null) {
                topKey = secondaryKey
            } else if (topKey != null) {
                snapshotFlow { motion.closed }.first { it }
                topKey = null
            }
            previousDepth = secondaryDepth
            return@LaunchedEffect
        }
        val oldTop = topKey
        val oldDepth = previousDepth
        previousDepth = secondaryDepth
        when {
            secondaryKey == oldTop -> {
                if (secondaryKey != null && underlayKey != null) {
                    motion.animateTo(true)
                    underlayKey = null
                }
            }
            secondaryKey != null && secondaryKey == underlayKey -> {
                motion.animateTo(false)
                topKey = secondaryKey
                underlayKey = null
                motion.snapTo(true)
            }
            secondaryKey != null && oldTop != null && secondaryDepth < oldDepth -> {
                // Pop to parent: deep title exits, parent title underneath.
                underlayKey = secondaryKey
                motion.snapTo(true)
                motion.animateTo(false)
                topKey = secondaryKey
                underlayKey = null
                motion.snapTo(true)
            }
            secondaryKey != null && oldTop != null -> {
                underlayKey = oldTop
                topKey = secondaryKey
                motion.snapTo(false)
                motion.animateTo(true)
                underlayKey = null
            }
            secondaryKey != null -> {
                underlayKey = null
                topKey = secondaryKey
                motion.snapTo(false)
                motion.animateTo(true)
            }
            oldTop != null -> {
                underlayKey = null
                motion.snapTo(true)
                motion.animateTo(false)
                topKey = null
            }
        }
    }
    val titleHeight =
        WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
            dimensionResource(R.dimen.title_bar_height)
    ProjectableNavigationTitle(modifier, titleHeight) { titleModifier ->
        val parentMotion = LocalSmartisanTitleMotion.current
        Box(
            titleModifier
                .clipToBounds()
                .then(
                    if (parentMotion == null)
                        Modifier.background(LocalMusicColors.current.titleBarBackground)
                    else Modifier
                )
        ) {
            CompositionLocalProvider(
                LocalSmartisanTitleMotion provides SmartisanTitleMotion(motion, false, parentMotion)
            ) {
                val underlay = underlayKey
                if (underlay != null) {
                    secondaryContent(underlay)
                } else {
                    primaryContent()
                }
            }
            topKey?.let { entry ->
                CompositionLocalProvider(
                    LocalSmartisanTitleMotion provides
                        SmartisanTitleMotion(motion, true, parentMotion)
                ) {
                    secondaryContent(entry)
                }
            }
        }
    }
}
