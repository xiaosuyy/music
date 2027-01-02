package com.smartisan.music.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import com.smartisan.music.R
import com.smartisan.music.ui.components.SmartisanTitleBar
import com.smartisan.music.ui.components.SmartisanTitleBarAction
import com.smartisan.music.ui.shell.titlebar.TitleBarShadow
import com.smartisan.music.ui.shell.titlebar.TitleBarTransition

@Composable
internal fun SettingsTitleStack(
    page: SettingsSecondaryPage?,
    depth: Int = if (page == null) 0 else 1,
    onClose: () -> Unit,
    onBack: () -> Unit,
) {
    val shadowHeight = dimensionResource(R.dimen.title_bar_shadow_height)
    Box(Modifier.fillMaxSize()) {
        TitleBarTransition(
            page,
            Modifier.fillMaxSize(),
            secondaryDepth = depth,
            primaryContent = {
                // 左上角返回键，右上角不放钩。
                SmartisanTitleBar(
                    stringResource(R.string.setting),
                    showShadow = false,
                    navigationIcon =
                        SmartisanTitleBarAction(
                            R.drawable.standard_icon_back_selector,
                            stringResource(R.string.back),
                            onClose,
                        ),
                )
            },
            secondaryContent = { target ->
                SmartisanTitleBar(
                    stringResource(
                        when (target) {
                            SettingsSecondaryPage.Account -> R.string.account_and_security
                            SettingsSecondaryPage.General -> R.string.general_settings
                            SettingsSecondaryPage.Notifications -> R.string.notifications_settings
                            SettingsSecondaryPage.Privacy -> R.string.privacy_and_permissions
                            SettingsSecondaryPage.AudioSource -> R.string.audio_quality
                            SettingsSecondaryPage.AudioFx -> R.string.audio_fx
                            SettingsSecondaryPage.PlaybackDownload -> R.string.playback_and_download
                            SettingsSecondaryPage.Traffic -> R.string.traffic_usage
                            SettingsSecondaryPage.BackgroundProtection ->
                                R.string.background_playback_protection
                            SettingsSecondaryPage.MorePlayback -> R.string.more_playback_settings
                            SettingsSecondaryPage.Theme -> R.string.theme_settings
                            SettingsSecondaryPage.AppIconAndSplash -> R.string.app_icon_and_splash
                            SettingsSecondaryPage.StatusBarLyrics -> R.string.status_bar_lyrics
                            SettingsSecondaryPage.DesktopLyrics -> R.string.desktop_lyrics
                            SettingsSecondaryPage.Storage -> R.string.storage_space
                            SettingsSecondaryPage.WebDav -> R.string.webdav_music_login
                            SettingsSecondaryPage.About -> R.string.about_music
                        }
                    ),
                    navigationIcon =
                        SmartisanTitleBarAction(
                            R.drawable.standard_icon_back_selector,
                            stringResource(R.string.back),
                            onBack,
                        ),
                    showShadow = false,
                )
            },
        )
        // The title transition clips moving icons; its shadow must live outside those bounds.
        TitleBarShadow(
            Modifier.align(Alignment.BottomCenter)
                .offset(y = shadowHeight)
                .fillMaxWidth()
                .height(shadowHeight)
        )
    }
}
