package com.smartisan.music.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.data.settings.PlaybackSettings
import com.smartisan.music.data.settings.PlaybackSettingsStore
import com.smartisan.music.ui.components.ReferenceSlider
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.theme.LocalMusicColors
import kotlinx.coroutines.launch

/** 状态栏歌词颜色（对照参考图两行色板）。 */
private val StatusBarLyricsPalette = listOf(
    0xFFF08A6B, 0xFFF2A65A, 0xFFB7D94E, 0xFF5FD97A,
    0xFF3EC6A7, 0xFF5AB0F2, 0xFF8B7CF0,
    0xFFC48BF0, 0xFFF08AC2, 0xFFF27D9B, 0xFFF26D6D,
    0xFF6E6E6E, 0xFFFFFFFF, 0xFFE56BD8,
).map { it.toInt() }

private fun ensureOverlayPermission(
    context: android.content.Context,
    enabling: Boolean,
) {
    if (enabling && !Settings.canDrawOverlays(context)) {
        Toast.makeText(context, "请允许悬浮窗权限，歌词才能显示", Toast.LENGTH_LONG).show()
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + context.packageName),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}

/**
 * 状态栏歌词设置（对照参考图）：使用开关、位置与宽度（左右/上下/宽度调节）、
 * 歌词颜色色板；底部注明仅播放时展示。调节实时写入设置，播放中立即生效。
 */
@Composable
internal fun StatusBarLyricsSettingsPage(
    active: Boolean,
    playbackSettings: PlaybackSettings,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { PlaybackSettingsStore(context.applicationContext) }
    val colors = LocalMusicColors.current
    var offsetX by remember(playbackSettings.statusBarLyricsOffsetX) {
        mutableFloatStateOf(playbackSettings.statusBarLyricsOffsetX)
    }
    var offsetY by remember(playbackSettings.statusBarLyricsOffsetY) {
        mutableFloatStateOf(playbackSettings.statusBarLyricsOffsetY)
    }
    var width by remember(playbackSettings.statusBarLyricsWidth) {
        mutableFloatStateOf(playbackSettings.statusBarLyricsWidth)
    }
    fun saveLayout() {
        scope.launch { store.setStatusBarLyricsLayout(offsetX, offsetY, width) }
    }

    SettingsScaffold(active, stringResource(R.string.status_bar_lyrics), onClose, modifier) {
        SettingsGap()
        SettingsSwitchRow(
            R.string.use_status_bar_lyrics,
            playbackSettings.statusBarLyricsEnabled,
            RowShape.Single,
            { enabled ->
                ensureOverlayPermission(context, enabled)
                scope.launch { store.setStatusBarLyricsEnabled(enabled) }
            },
            subtitle = if (playbackSettings.statusBarLyricsEnabled &&
                !Settings.canDrawOverlays(context)
            ) {
                "悬浮窗权限未开启，歌词无法显示，关开一次去授权"
            } else {
                null
            },
        )
        SettingsGap()
        SettingsGroupHeader("位置与宽度")
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RowShape.Bottom.clipShape())
                .background(colors.surfaceCard)
                .padding(horizontal = 18.dp, vertical = 8.dp)
                .alpha(if (playbackSettings.statusBarLyricsEnabled) 1f else 0.55f),
        ) {
            LyricsLayoutSlider("左右调节", offsetX) {
                offsetX = it
                saveLayout()
            }
            LyricsLayoutSlider("上下调节", offsetY) {
                offsetY = it
                saveLayout()
            }
            LyricsLayoutSlider("宽度调节", width) {
                width = it
                saveLayout()
            }
        }
        SettingsGap()
        SettingsGroupHeader("歌词颜色")
        LyricsColorPalette(playbackSettings.statusBarLyricsColorArgb) { argb ->
            scope.launch { store.setStatusBarLyricsColorArgb(argb) }
        }
        Spacer(Modifier.height(22.dp))
        BasicText(
            "状态栏歌词仅在歌曲播放时展示",
            Modifier.fillMaxWidth(),
            style = TextStyle(
                fontSize = 13.sp,
                color = colors.textTertiary,
                textAlign = TextAlign.Center,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
            maxLines = 1,
        )
        SettingsGap()
    }
}

@Composable
private fun LyricsColorPalette(selectedArgb: Int, onSelect: (Int) -> Unit) {
    val colors = LocalMusicColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RowShape.Bottom.clipShape())
            .background(colors.surfaceCard)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        StatusBarLyricsPalette.chunked(7).forEach { rowColors ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                rowColors.forEach { argb ->
                    val selected = selectedArgb == argb
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .then(
                                if (selected) {
                                    Modifier.border(2.5.dp, Color(argb), CircleShape)
                                        .padding(3.dp)
                                } else {
                                    Modifier
                                },
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.RadioButton,
                                onClick = smartisanClick { onSelect(argb) },
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun LyricsLayoutSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
) {
    val colors = LocalMusicColors.current
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            label,
            Modifier.size(width = 76.dp, height = 20.dp),
            style = TextStyle(
                fontSize = 15.sp,
                color = colors.textPrimary,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
            maxLines = 1,
        )
        ReferenceSlider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onValueChange,
            valueRange = 0f..1f,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * 桌面歌词设置：使用开关 + 锁定开关。
 * 未锁定可拖动悬浮窗（松手保存位置），锁定后固定且不可触摸。
 */
@Composable
internal fun DesktopLyricsSettingsPage(
    active: Boolean,
    playbackSettings: PlaybackSettings,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { PlaybackSettingsStore(context.applicationContext) }
    val colors = LocalMusicColors.current

    SettingsScaffold(active, stringResource(R.string.desktop_lyrics), onClose, modifier) {
        SettingsGap()
        SettingsGroupHeader("桌面歌词")
        SettingsSwitchRow(
            R.string.use_desktop_lyrics,
            playbackSettings.desktopLyricsEnabled,
            RowShape.Middle,
            { enabled ->
                ensureOverlayPermission(context, enabled)
                scope.launch { store.setDesktopLyricsEnabled(enabled) }
            },
            subtitle = "播放时在桌面悬浮显示当前歌词",
        )
        SettingsSwitchRow(
            R.string.lock_desktop_lyrics,
            playbackSettings.desktopLyricsLocked,
            RowShape.Bottom,
            { locked ->
                scope.launch { store.setDesktopLyricsLocked(locked) }
            },
            enabled = playbackSettings.desktopLyricsEnabled,
            subtitle = if (playbackSettings.desktopLyricsLocked) {
                "已锁定，位置固定"
            } else {
                "未锁定，可拖动悬浮窗调整位置"
            },
        )
        SettingsGap()
        SettingsGroupHeader("字体与翻译")
        var fontSize by remember(playbackSettings.desktopLyricsFontSizeSp) {
            mutableFloatStateOf(playbackSettings.desktopLyricsFontSizeSp)
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RowShape.Middle.clipShape())
                .background(colors.surfaceCard)
                .padding(horizontal = 18.dp, vertical = 8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    "字体大小",
                    Modifier.size(width = 76.dp, height = 20.dp),
                    style = TextStyle(
                        fontSize = 15.sp,
                        color = colors.textPrimary,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                    maxLines = 1,
                )
                ReferenceSlider(
                    value = fontSize,
                    onValueChange = {
                        fontSize = it
                        scope.launch { store.setDesktopLyricsFontSizeSp(it) }
                    },
                    valueRange = com.smartisan.music.data.settings
                        .DesktopLyricsFontSizeMinSp..com.smartisan.music.data.settings
                        .DesktopLyricsFontSizeMaxSp,
                    modifier = Modifier.weight(1f),
                )
                BasicText(
                    fontSize.toInt().toString(),
                    style = TextStyle(
                        fontSize = 14.sp,
                        color = colors.textTertiary,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                    maxLines = 1,
                )
            }
            // 预览：字号/颜色/翻译实时跟随设置。
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF2A2D33))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    BasicText(
                        "桌面歌词预览",
                        style = TextStyle(
                            fontSize = fontSize.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            color = Color(playbackSettings.desktopLyricsColorArgb),
                            textAlign = TextAlign.Center,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                        maxLines = 1,
                    )
                    if (playbackSettings.desktopLyricsShowTranslation) {
                        BasicText(
                            "Desktop lyrics preview",
                            style = TextStyle(
                                fontSize = (fontSize * 0.72f).sp,
                                color = Color(playbackSettings.desktopLyricsColorArgb),
                                textAlign = TextAlign.Center,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        SettingsTextSwitchRow(
            "带翻译",
            "有译文时在歌词下方显示翻译行",
            playbackSettings.desktopLyricsShowTranslation,
            RowShape.Bottom,
        ) { show ->
            scope.launch { store.setDesktopLyricsShowTranslation(show) }
        }
        SettingsGap()
        SettingsGroupHeader("歌词颜色")
        LyricsColorPalette(playbackSettings.desktopLyricsColorArgb) { argb ->
            scope.launch { store.setDesktopLyricsColorArgb(argb) }
        }
        Spacer(Modifier.height(22.dp))
        BasicText(
            "未锁定时拖动歌词即可移动，锁定后固定不再响应触摸",
            Modifier.fillMaxWidth(),
            style = TextStyle(
                fontSize = 13.sp,
                color = colors.textTertiary,
                textAlign = TextAlign.Center,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
            maxLines = 1,
        )
        SettingsGap()
    }
}
