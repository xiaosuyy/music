package com.smartisan.music.ui.settings

import com.smartisan.music.ui.theme.LocalMusicColors

import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import com.smartisan.music.R
import com.smartisan.music.data.settings.*
import com.smartisan.music.launcher.AppIcon
import com.smartisan.music.launcher.AppIconManager
import com.smartisan.music.ui.shell.PageStackTransition

@Composable
internal fun SettingsPage(
    active: Boolean,
    secondaryPage: SettingsSecondaryPage?,
    onSecondaryPageChange: (SettingsSecondaryPage?) -> Unit,
    secondaryDepth: Int = if (secondaryPage == null) 0 else 1,
    playbackSettings: PlaybackSettings,
    artistSettings: ArtistSettings,
    themeMode: ThemeMode,
    onClose: () -> Unit,
    onScratchEnabledChange: (Boolean) -> Unit,
    onHidePlayerAxisEnabledChange: (Boolean) -> Unit,
    onPopcornSoundEnabledChange: (Boolean) -> Unit,
    onAudioFxEnabledChange: (Boolean) -> Unit,
    onAudioFxPresetChange: (AudioFxPreset) -> Unit,
    onAudioFxCustomGainDbPointsChange: (List<Float>) -> Unit,
    onArtistSeparatorsChange: (Set<String>) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appIconManager = remember(context) { AppIconManager(context) }
    var appIcon by remember(appIconManager) { mutableStateOf(appIconManager.currentIcon()) }
    val splashStore = remember(context) { SplashSettingsStore(context) }
    var splashStyle by remember(splashStore) { mutableStateOf(splashStore.currentStyle()) }
    var customSplashConfigured by remember(splashStore) {
        mutableStateOf(splashStore.hasCustomImage())
    }
    val pickSplashImage =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null && splashStore.importCustomImage(uri)) {
                customSplashConfigured = true
                splashStore.setStyle(SplashStyle.Custom)
                splashStyle = SplashStyle.Custom
            }
        }
    var editingArtistSeparators by remember { mutableStateOf(false) }
    var artistSeparatorsInitialValues by remember { mutableStateOf(emptySet<String>()) }
    val latestOnArtistSeparatorsChange by rememberUpdatedState(onArtistSeparatorsChange)

    // onSecondaryPageChange(null) 是宿主导航栈的逐级返回信号：
    // 子页回上一级，直达二级页回原处，设置内二级页回根页。
    fun backFromSecondary() {
        onSecondaryPageChange(null)
    }
    BackHandler(enabled = active && secondaryPage != null) {
        backFromSecondary()
    }
    BackHandler(enabled = active && secondaryPage == null) {
        onClose()
    }

    PageStackTransition(
        secondaryKey = secondaryPage,
        secondaryDepth = secondaryDepth,
        modifier = modifier.fillMaxSize().background(settingsPageBackground()),
        label = "settings page stack",
        primaryContent = {
            SettingsRootPage(
                active = active,
                playbackSettings = playbackSettings,
                onClose = onClose,
                onAccountClick = {
                    onSecondaryPageChange(SettingsSecondaryPage.Account)
                },
                onAudioSourceClick = {
                    onSecondaryPageChange(SettingsSecondaryPage.AudioSource)
                },
                onPlaybackDownloadClick = {
                    onSecondaryPageChange(SettingsSecondaryPage.PlaybackDownload)
                },
                onGeneralClick = {
                    onSecondaryPageChange(SettingsSecondaryPage.General)
                },
                onNotificationsClick = {
                    onSecondaryPageChange(SettingsSecondaryPage.Notifications)
                },
                onPrivacyClick = {
                    onSecondaryPageChange(SettingsSecondaryPage.Privacy)
                },
                onStorageClick = {
                    onSecondaryPageChange(SettingsSecondaryPage.Storage)
                },
                onAboutClick = {
                    onSecondaryPageChange(SettingsSecondaryPage.About)
                },
                onWebDavClick = {
                    onSecondaryPageChange(SettingsSecondaryPage.WebDav)
                },
                modifier = Modifier.fillMaxSize(),
            )
        },
        secondaryContent = { page ->
            when (page) {
                SettingsSecondaryPage.AudioSource ->
                    AudioSourceSettingsPage(
                        active = active,
                        onClose = { backFromSecondary() },
                        modifier = Modifier.fillMaxSize(),
                    )
                SettingsSecondaryPage.AudioFx ->
                    AudioFxSettingsPage(
                        active = active,
                        playbackSettings = playbackSettings,
                        onClose = { backFromSecondary() },
                        onAudioFxEnabledChange = onAudioFxEnabledChange,
                        onAudioFxPresetChange = onAudioFxPresetChange,
                        onAudioFxCustomGainDbPointsChange = onAudioFxCustomGainDbPointsChange,
                        modifier = Modifier.fillMaxSize(),
                    )
                SettingsSecondaryPage.PlaybackDownload ->
                    PlaybackDownloadSettingsPage(
                        active = active,
                        playbackSettings = playbackSettings,
                        onClose = { backFromSecondary() },
                        onAudioFxClick = {
                            onSecondaryPageChange(SettingsSecondaryPage.AudioFx)
                        },
                        onTrafficClick = {
                            onSecondaryPageChange(SettingsSecondaryPage.Traffic)
                        },
                        onBackgroundProtectionClick = {
                            onSecondaryPageChange(SettingsSecondaryPage.BackgroundProtection)
                        },
                        onMorePlaybackClick = {
                            onSecondaryPageChange(SettingsSecondaryPage.MorePlayback)
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                SettingsSecondaryPage.Traffic ->
                    TrafficSettingsPage(
                        active = active,
                        onClose = { backFromSecondary() },
                        modifier = Modifier.fillMaxSize(),
                    )
                SettingsSecondaryPage.BackgroundProtection ->
                    BackgroundProtectionSettingsPage(
                        active = active,
                        onClose = { backFromSecondary() },
                        modifier = Modifier.fillMaxSize(),
                    )
                SettingsSecondaryPage.MorePlayback ->
                    MorePlaybackSettingsPage(
                        active = active,
                        playbackSettings = playbackSettings,
                        onClose = { backFromSecondary() },
                        onScratchEnabledChange = onScratchEnabledChange,
                        onPopcornSoundEnabledChange = onPopcornSoundEnabledChange,
                        modifier = Modifier.fillMaxSize(),
                    )
                SettingsSecondaryPage.Account ->
                    AccountSettingsPage(
                        active = active,
                        onClose = { backFromSecondary() },
                        modifier = Modifier.fillMaxSize(),
                    )
                SettingsSecondaryPage.General ->
                    GeneralSettingsPage(
                        active = active,
                        playbackSettings = playbackSettings,
                        artistSettings = artistSettings,
                        themeMode = themeMode,
                        appIcon = appIcon,
                        splashStyle = splashStyle,
                        onClose = { backFromSecondary() },
                        onArtistSeparatorsClick = {
                            artistSeparatorsInitialValues = artistSettings.separators
                            editingArtistSeparators = true
                        },
                        onIconAndSplashClick = {
                            onSecondaryPageChange(SettingsSecondaryPage.AppIconAndSplash)
                        },
                        onThemeClick = {
                            onSecondaryPageChange(SettingsSecondaryPage.Theme)
                        },
                        onStatusBarLyricsClick = {
                            onSecondaryPageChange(SettingsSecondaryPage.StatusBarLyrics)
                        },
                        onDesktopLyricsClick = {
                            onSecondaryPageChange(SettingsSecondaryPage.DesktopLyrics)
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                SettingsSecondaryPage.Notifications ->
                    NotificationsSettingsPage(
                        active = active,
                        onClose = { backFromSecondary() },
                        modifier = Modifier.fillMaxSize(),
                    )
                SettingsSecondaryPage.Privacy ->
                    PrivacySettingsPage(
                        active = active,
                        onClose = { backFromSecondary() },
                        modifier = Modifier.fillMaxSize(),
                    )
                SettingsSecondaryPage.Theme ->
                    ThemeSettingsPage(
                        active = active,
                        themeMode = themeMode,
                        onClose = { backFromSecondary() },
                        onThemeModeChange = onThemeModeChange,
                        modifier = Modifier.fillMaxSize(),
                    )
                SettingsSecondaryPage.StatusBarLyrics ->
                    StatusBarLyricsSettingsPage(
                        active = active,
                        playbackSettings = playbackSettings,
                        onClose = { backFromSecondary() },
                        modifier = Modifier.fillMaxSize(),
                    )
                SettingsSecondaryPage.DesktopLyrics ->
                    DesktopLyricsSettingsPage(
                        active = active,
                        playbackSettings = playbackSettings,
                        onClose = { backFromSecondary() },
                        modifier = Modifier.fillMaxSize(),
                    )
                SettingsSecondaryPage.Storage ->
                    StorageSettingsPage(
                        active = active,
                        onClose = { backFromSecondary() },
                        modifier = Modifier.fillMaxSize(),
                    )
                SettingsSecondaryPage.WebDav ->
                    WebDavSettingsPage(
                        active = active,
                        onClose = { backFromSecondary() },
                        modifier = Modifier.fillMaxSize(),
                    )
                SettingsSecondaryPage.About ->
                    AboutSettingsPage(
                        active = active,
                        onClose = { backFromSecondary() },
                        modifier = Modifier.fillMaxSize(),
                    )
                SettingsSecondaryPage.AppIconAndSplash ->
                    AppIconAndSplashSettingsPage(
                        active = active,
                        selectedIcon = appIcon,
                        selectedStyle = splashStyle,
                        customConfigured = customSplashConfigured,
                        customImagePath =
                            if (customSplashConfigured) splashStore.customImagePath() else null,
                        onClose = { backFromSecondary() },
                        onIconSelected = { selectedIcon ->
                            appIconManager.setIcon(selectedIcon)
                                .onSuccess { appliedIcon ->
                                    appIcon = appliedIcon
                                    // 换图标不联动启动页，保持用户当前选择。
                                }
                                .onFailure { error ->
                                    Log.e("AppIconSettings", "Failed to change launcher icon", error)
                                    Toast.makeText(context, R.string.app_icon_change_failed, Toast.LENGTH_SHORT).show()
                                }
                        },
                        onStyleSelected = { selected ->
                            splashStore.setStyle(selected)
                            splashStyle = selected
                        },
                        onCustomImagePicked = { pickSplashImage.launch("image/*") },
                        onCustomImageCleared = {
                            splashStore.clearCustomImage()
                            customSplashConfigured = false
                            splashStyle = splashStore.currentStyle()
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
            }
        },
    )

    if (editingArtistSeparators) {
        ArtistSeparatorsDialog(
            initialSeparators = artistSeparatorsInitialValues,
            onDismiss = { editingArtistSeparators = false },
            onConfirm = { separators ->
                editingArtistSeparators = false
                latestOnArtistSeparatorsChange(separators)
            },
        )
    }
}

internal enum class SettingsSecondaryPage {
    Account,
    General,
    Notifications,
    Privacy,
    AudioSource,
    AudioFx,
    PlaybackDownload,
    Traffic,
    BackgroundProtection,
    MorePlayback,
    Theme,
    AppIconAndSplash,
    StatusBarLyrics,
    DesktopLyrics,
    Storage,
    WebDav,
    About,
}
