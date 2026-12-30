package com.smartisan.music.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import com.smartisan.music.ui.components.SmartisanTouchShield

/**
 * 从侧边栏进入的全屏页（含设置）：向左滑入（右侧进），返回向右滑出，
 * 与抽屉左滑入/左滑关的方向感一致，不再从底部升起。
 */
@Composable
internal fun SmartisanFullScreenTransition(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible,
        modifier.fillMaxSize().clipToBounds(),
        enter = slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it },
        exit = slideOutHorizontally(tween(300, easing = FastOutSlowInEasing)) { it },
    ) {
        Box(Modifier.fillMaxSize()) {
            SmartisanTouchShield()
            CompositionLocalProvider(
                LocalProjectedNavigationTitle provides null,
                LocalSmartisanTitleMotion provides null,
                LocalSmartisanTitleVisible provides true,
                content = content,
            )
        }
    }
}
