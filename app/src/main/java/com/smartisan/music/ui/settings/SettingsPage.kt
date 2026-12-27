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
    // 从侧边栏/快捷入口直达二级页时返回直接退出，不落到设置根页。
    directSecondaryEntry: Boolean = false,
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

    fun backFromSecondary() {
        if (directSecondaryEntry) onClose() else onSecondaryPageChange(null)
    }
    BackHandler(enabled = active && secondaryPage != null) {
        backFromSecondary()
    }
    BackHandler(enabled = active && secondaryPage == null) {
        onClose()
    }

    PageStackTransition(
        secondaryKey = secondaryPage,
        modifier = modifier.fillMaxSize().background(settingsPageBackground()),
        label = "settings page stack",
        primaryContent = {
            SettingsRootPage(
                active = active,
                playbackSettings = playbackSettings,
                artistSettings = artistSettings,
                themeMode = themeMode,
                appIcon = appIcon,
                splashStyle = splashStyle,
                onClose = onClose,
                onScratchEnabledChange = onScratchEnabledChange,
                onHidePlayerAxisEnabledChange = onHidePlayerAxisEnabledChange,
                onPopcornSoundEnabledChange = onPopcornSoundEnabledChange,
                onAudioSourceClick = {
                    onSecondaryPageChange(SettingsSecondaryPage.AudioSource)
                },
                onAudioFxClick = {
                    onSecondaryPageChange(SettingsSecondaryPage.AudioFx)
                },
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
                onAboutClick = {
                    onSecondaryPageChange(SettingsSecondaryPage.About)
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
                SettingsSecondaryPage.Theme ->
                    ThemeSettingsPage(
                        active = active,
                        themeMode = themeMode,
                        onClose = { backFromSecondary() },
                        onThemeModeChange = onThemeModeChange,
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
                                    // 红色图标不绑定启动页，保持用户当前选择。
                                    when (appliedIcon) {
                                        AppIcon.Original ->
                                            splashStore.setStyle(SplashStyle.Classic)
                                        AppIcon.Modern ->
                                            splashStore.setStyle(SplashStyle.Vinyl)
                                        AppIcon.Red -> Unit
                                    }
                                    splashStyle = splashStore.currentStyle()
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
    AudioSource,
    AudioFx,
    Theme,
    AppIconAndSplash,
    About,
}
