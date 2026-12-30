package com.smartisan.music.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.smartisan.music.R
import com.smartisan.music.data.settings.ArtistSettings
import com.smartisan.music.data.settings.PlaybackSettings
import com.smartisan.music.data.settings.SplashStyle
import com.smartisan.music.data.settings.ThemeMode
import com.smartisan.music.launcher.AppIcon
import kotlinx.coroutines.launch

/** 从系统设置回来时刷新权限/通知状态。 */
@Composable
private fun rememberResumeRefresh(): Int {
    var tick by remember { mutableStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) tick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return tick
}

@Composable
internal fun AccountSettingsPage(
    active: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session by com.smartisan.music.data.online.NeteaseRepository.session
        .collectAsState()
    val loginLauncher =
        androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts
                .StartActivityForResult(),
        ) { result ->
            val cookie =
                com.smartisan.music.ui.online.NeteaseWebLoginActivity
                    .cookieFromResult(result.data)
            if (result.resultCode == android.app.Activity.RESULT_OK && cookie != null) {
                scope.launch {
                    com.smartisan.music.data.online.NeteaseRepository
                        .signInWithCookie(cookie)
                        .onSuccess {
                            Toast.makeText(
                                context,
                                "已登录：" + it.nickname,
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                        .onFailure {
                            Toast.makeText(
                                context,
                                "登录失败：" + (it.message ?: "未知错误"),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                }
            }
        }
    SettingsScaffold(active, "账号与安全", onClose, modifier) {
        SettingsGap()
        SettingsGroupHeader("账号")
        SettingsTextValueRow(
            "当前账号",
            null,
            if (session.loggedIn) {
                session.profile?.nickname?.takeIf(String::isNotBlank) ?: "已登录"
            } else {
                "未登录"
            },
            if (session.loggedIn) RowShape.Bottom else RowShape.Middle,
        ) {}
        if (!session.loggedIn) {
            SettingsTextValueRow("登录账号", null, "", RowShape.Bottom) {
                loginLauncher.launch(
                    com.smartisan.music.ui.online.NeteaseWebLoginActivity
                        .createIntent(context)
                )
            }
        }
        SettingsGap()
        BasicText(
            "登录信息仅保存在本机，退出登录后立即清除。切换账号与退出登录在设置首页底部。",
            Modifier.fillMaxWidth(),
            style = settingsTextStyle(summary = true),
        )
        SettingsGap()
    }
}

@Composable
internal fun GeneralSettingsPage(
    active: Boolean,
    playbackSettings: PlaybackSettings,
    artistSettings: ArtistSettings,
    themeMode: ThemeMode,
    appIcon: AppIcon,
    splashStyle: SplashStyle,
    onClose: () -> Unit,
    onArtistSeparatorsClick: () -> Unit,
    onIconAndSplashClick: () -> Unit,
    onThemeClick: () -> Unit,
    onStatusBarLyricsClick: () -> Unit,
    onDesktopLyricsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsScaffold(active, "通用", onClose, modifier) {
        SettingsGap()
        SettingsGroupHeader("外观")
        SettingsTextValueRow(
            stringResource(R.string.theme_settings),
            null,
            stringResource(themeMode.labelRes),
            RowShape.Middle,
            onThemeClick,
        )
        SettingsTextValueRow(
            stringResource(R.string.app_icon_and_splash),
            null,
            stringResource(appIcon.labelRes()) + " / " +
                stringResource(splashStyle.labelRes),
            RowShape.Bottom,
            onIconAndSplashClick,
        )
        SettingsGap()
        SettingsGroupHeader("桌面与歌词")
        SettingsTextValueRow(
            stringResource(R.string.status_bar_lyrics),
            null,
            if (playbackSettings.statusBarLyricsEnabled) "已开启" else "已关闭",
            RowShape.Middle,
            onStatusBarLyricsClick,
        )
        SettingsTextValueRow(
            stringResource(R.string.desktop_lyrics),
            null,
            when {
                !playbackSettings.desktopLyricsEnabled -> "已关闭"
                playbackSettings.desktopLyricsLocked -> "已开启 · 已锁定"
                else -> "已开启 · 可拖动"
            },
            RowShape.Bottom,
            onDesktopLyricsClick,
        )
        SettingsGap()
        SettingsGroupHeader("其他")
        SettingsTextValueRow(
            stringResource(R.string.artist_separators),
            null,
            artistSettings.separators.sorted().joinToString(" ").ifEmpty {
                stringResource(R.string.not_set)
            },
            RowShape.Bottom,
            onArtistSeparatorsClick,
        )
        SettingsGap()
    }
}

@Composable
internal fun NotificationsSettingsPage(
    active: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val tick = rememberResumeRefresh()
    val enabled = remember(tick) {
        NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
    SettingsScaffold(active, "通知", onClose, modifier) {
        SettingsGap()
        SettingsGroupHeader("通知")
        SettingsTextValueRow(
            "播放控制通知",
            if (enabled) "后台播放时显示播放控制" else "未开启，后台播放控制通知不会显示",
            if (enabled) "已开启" else "去设置",
            RowShape.Bottom,
        ) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                )
            }
        }
        SettingsGap()
    }
}

@Composable
internal fun PrivacySettingsPage(
    active: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val tick = rememberResumeRefresh()
    val audioPermission = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val audioGranted = remember(tick) {
        ContextCompat.checkSelfPermission(context, audioPermission) ==
            PackageManager.PERMISSION_GRANTED
    }
    val overlayGranted = remember(tick) { Settings.canDrawOverlays(context) }
    val notificationsEnabled = remember(tick) {
        NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
    fun openAppSettings() {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + context.packageName),
                )
            )
        }
    }
    SettingsScaffold(active, "隐私与权限", onClose, modifier) {
        SettingsGap()
        SettingsGroupHeader("权限")
        SettingsTextValueRow(
            "本地音乐",
            "读取本机音频文件组成本地库",
            if (audioGranted) "已允许" else "去设置",
            RowShape.Middle,
        ) { openAppSettings() }
        SettingsTextValueRow(
            "悬浮窗",
            "状态栏歌词与桌面歌词显示",
            if (overlayGranted) "已允许" else "去设置",
            RowShape.Middle,
        ) {
            runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + context.packageName),
                    )
                )
            }.onFailure { openAppSettings() }
        }
        SettingsTextValueRow(
            "通知",
            "后台播放控制通知",
            if (notificationsEnabled) "已允许" else "去设置",
            RowShape.Bottom,
        ) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                )
            }
        }
        SettingsGap()
        BasicText(
            "账号登录信息、播放记录与设置仅保存在本机；退出登录后登录信息立即清除。",
            Modifier.fillMaxWidth(),
            style = settingsTextStyle(summary = true),
        )
        Spacer(Modifier.height(14.dp))
    }
}

