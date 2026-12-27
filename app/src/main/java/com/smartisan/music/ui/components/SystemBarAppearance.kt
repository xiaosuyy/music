package com.smartisan.music.ui.components

import com.smartisan.music.ui.theme.LocalMusicColors

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

internal fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

/**
 * 沉浸式深色头部页（歌单/歌手详情、播放页）用浅色状态栏图标；
 * 离开页面恢复为随主题的默认（浅色主题深图标、深色主题浅图标）。
 */
@Composable
internal fun LightStatusBarIcons() {
    val view = LocalView.current
    val dark = LocalMusicColors.current.isDark
    DisposableEffect(view, dark) {
        val window = view.context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.isAppearanceLightStatusBars = false
        onDispose {
            controller?.isAppearanceLightStatusBars = !dark
        }
    }
}
