package com.smartisan.music.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.smartisan.music.data.settings.PlaybackDownloadSettingsStore
import com.smartisan.music.data.settings.PlaybackSettings
import com.smartisan.music.data.settings.PlaybackSettingsStore
import com.smartisan.music.ui.components.SmartisanModal
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.theme.LocalMusicColors
import kotlinx.coroutines.launch

/**
 * 播放与下载页（按参考图分组卡片，去掉免流量听歌/跨端续播）：
 * 播放效果（音量均衡开关/音效/智能过渡/淡入淡出）、
 * 播放（移动网络播放/听歌流量/后台播放保护/更多播放设置）、
 * 下载（移动网络下载/边听边存开关/下载目录）。全部接真实功能。
 * 子页走设置导航栈，返回逐级回到本页，不落到设置根页。
 */
@Composable
internal fun PlaybackDownloadSettingsPage(
    active: Boolean,
    playbackSettings: PlaybackSettings,
    onClose: () -> Unit,
    onAudioFxClick: () -> Unit,
    onTrafficClick: () -> Unit,
    onBackgroundProtectionClick: () -> Unit,
    onMorePlaybackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { PlaybackSettingsStore(context) }
    var mobilePlayback by remember {
        mutableStateOf(PlaybackDownloadSettingsStore.mobileNetworkPlayback(context))
    }
    var mobileDownload by remember {
        mutableStateOf(PlaybackDownloadSettingsStore.mobileNetworkDownload(context))
    }
    var cacheWhilePlaying by remember {
        mutableStateOf(PlaybackDownloadSettingsStore.cacheWhilePlaying(context))
    }
    var downloadDirectory by remember {
        mutableStateOf(PlaybackDownloadSettingsStore.downloadDirectory(context))
    }
    var showDirectoryPicker by remember { mutableStateOf(false) }

    SettingsScaffold(active, "播放与下载", onClose, modifier) {
        SettingsGap()
        SettingsGroupHeader("播放效果")
        SettingsTextSwitchRow(
            "音量均衡",
            "平衡不同音频内容之间的音量大小",
            playbackSettings.volumeBalanceEnabled,
            RowShape.Middle,
        ) { enabled ->
            scope.launch { store.setVolumeBalanceEnabled(enabled) }
        }
        SettingsTextValueRow(
            "音效",
            null,
            "",
            RowShape.Middle,
            onAudioFxClick,
        )
        SettingsTextSwitchRow(
            "智能过渡",
            "智能分析音乐，让歌曲丝滑衔接，让听感更流畅",
            playbackSettings.smartTransitionEnabled,
            RowShape.Middle,
        ) { enabled ->
            scope.launch { store.setSmartTransitionEnabled(enabled) }
        }
        SettingsTextSwitchRow(
            "淡入淡出",
            "上一首声音渐弱，下一首声音渐强，交叉过渡",
            playbackSettings.crossfadeEnabled,
            RowShape.Bottom,
        ) { enabled ->
            scope.launch { store.setCrossfadeEnabled(enabled) }
        }
        SettingsGap()
        SettingsGroupHeader("播放")
        SettingsTextSwitchRow(
            "使用3G/4G/5G网络播放",
            null,
            mobilePlayback,
            RowShape.Middle,
        ) { enabled ->
            mobilePlayback = enabled
            PlaybackDownloadSettingsStore.setMobileNetworkPlayback(context, enabled)
        }
        SettingsTextValueRow(
            "听歌流量使用情况",
            null,
            "",
            RowShape.Middle,
            onTrafficClick,
        )
        SettingsTextValueRow(
            "后台播放保护",
            null,
            "",
            RowShape.Middle,
            onBackgroundProtectionClick,
        )
        SettingsTextValueRow(
            "更多播放设置",
            null,
            "",
            RowShape.Bottom,
            onMorePlaybackClick,
        )
        SettingsGap()
        SettingsGroupHeader("下载")
        SettingsTextSwitchRow(
            "使用3G/4G/5G网络下载",
            null,
            mobileDownload,
            RowShape.Middle,
        ) { enabled ->
            mobileDownload = enabled
            PlaybackDownloadSettingsStore.setMobileNetworkDownload(context, enabled)
        }
        SettingsTextSwitchRow(
            "边听边存",
            "听过的歌自动缓存，下次播放更流畅省流量",
            cacheWhilePlaying,
            RowShape.Middle,
        ) { enabled ->
            cacheWhilePlaying = enabled
            PlaybackDownloadSettingsStore.setCacheWhilePlaying(context, enabled)
        }
        SettingsTextValueRow(
            "设置下载目录",
            null,
            if (downloadDirectory ==
                PlaybackDownloadSettingsStore.DirectoryDownload
            ) {
                "Download/SmartisanMusic"
            } else {
                "Music/SmartisanMusic"
            },
            RowShape.Bottom,
        ) { showDirectoryPicker = true }
        SettingsGap()
    }

    if (showDirectoryPicker) {
        val colors = LocalMusicColors.current
        SmartisanModal(
            onDismiss = { showDirectoryPicker = false },
            modifier = Modifier.fillMaxWidth(),
            bottom = true,
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    .background(colors.surfaceCard)
                    .padding(start = 20.dp, top = 18.dp, end = 20.dp, bottom = 16.dp)
            ) {
                BasicText(
                    "设置下载目录",
                    style = TextStyle(
                        color = colors.textPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                )
                Spacer(Modifier.height(10.dp))
                listOf(
                    PlaybackDownloadSettingsStore.DirectoryMusic to "Music/SmartisanMusic",
                    PlaybackDownloadSettingsStore.DirectoryDownload to
                        "Download/SmartisanMusic",
                ).forEach { (value, label) ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable(
                                remember { MutableInteractionSource() },
                                null,
                                onClick = smartisanClick {
                                    downloadDirectory = value
                                    PlaybackDownloadSettingsStore.setDownloadDirectory(
                                        context,
                                        value,
                                    )
                                    showDirectoryPicker = false
                                },
                            )
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            label,
                            Modifier.weight(1f),
                            style = settingsTextStyle(),
                            maxLines = 1,
                        )
                        if (value == downloadDirectory) {
                            BasicText(
                                "✓",
                                style = TextStyle(
                                    color = colors.playingRed,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    platformStyle = PlatformTextStyle(
                                        includeFontPadding = true,
                                    ),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TrafficSettingsPage(
    active: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = LocalMusicColors.current
    var tab by remember { mutableStateOf(2) } // 默认本月（参考图）
    var reminderEnabled by remember {
        mutableStateOf(com.smartisan.music.data.settings.TrafficUsageStore
            .reminderEnabled(context))
    }
    var thresholdMb by remember {
        mutableStateOf(com.smartisan.music.data.settings.TrafficUsageStore
            .reminderThresholdMb(context))
    }
    var showThresholdPicker by remember { mutableStateOf(false) }
    val range = remember(tab) { trafficRange(tab) }
    val summary = remember(tab, range) {
        com.smartisan.music.data.settings.TrafficUsageStore
            .summary(context, range.first, range.second)
    }
    val dateFormat = remember {
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
    }
    SettingsScaffold(active, "听歌流量使用情况", onClose, modifier) {
        SettingsGap()
        Row(Modifier.fillMaxWidth(), horizontalArrangement =
            androidx.compose.foundation.layout.Arrangement.SpaceBetween) {
            listOf("今日", "近一周", "本月", "上月").forEachIndexed { index, label ->
                Box(
                    Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            if (tab == index) colors.surfaceRaised
                            else androidx.compose.ui.graphics.Color.Transparent
                        )
                        .clickable(
                            remember { MutableInteractionSource() },
                            null,
                            onClick = smartisanClick { tab = index },
                        )
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                ) {
                    BasicText(
                        label,
                        style = TextStyle(
                            fontSize = 15.sp,
                            color = if (tab == index) colors.textPrimary
                            else colors.textTertiary,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
        SettingsGap()
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceCard)
                .padding(18.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    "流量总览",
                    Modifier.weight(1f),
                    style = TextStyle(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                )
                BasicText(
                    dateFormat.format(range.first) + " ~ " + dateFormat.format(range.second),
                    style = settingsTextStyle(summary = true),
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    BasicText("使用总量", style = settingsTextStyle(summary = true))
                    BasicText(
                        formatStorageSize(summary.totalBytes),
                        style = TextStyle(
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                        maxLines = 1,
                    )
                }
                Column {
                    BasicText("播放歌曲", style = settingsTextStyle(summary = true))
                    BasicText(
                        summary.totalSongs.toString() + " 首",
                        style = TextStyle(
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
        SettingsGap()
        SettingsGroupHeader("通知设置")
        SettingsTextSwitchRow(
            "流量使用提醒",
            "本月听歌流量达到提醒值时通知",
            reminderEnabled,
            RowShape.Middle,
        ) { enabled ->
            reminderEnabled = enabled
            com.smartisan.music.data.settings.TrafficUsageStore
                .setReminderEnabled(context, enabled)
        }
        SettingsTextValueRow(
            "提醒值",
            null,
            thresholdMb.toString() + " MB",
            RowShape.Bottom,
        ) { showThresholdPicker = true }
        SettingsGap()
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceCard)
                .padding(18.dp),
        ) {
            BasicText(
                "使用明细",
                style = TextStyle(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            )
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth()) {
                BasicText("音质", Modifier.weight(1.2f),
                    style = settingsTextStyle(summary = true))
                BasicText("播放歌曲数", Modifier.weight(1f),
                    style = settingsTextStyle(summary = true))
                BasicText("使用流量", style = settingsTextStyle(summary = true))
            }
            if (summary.byQuality.isEmpty()) {
                Spacer(Modifier.height(14.dp))
                BasicText(
                    "暂无记录，播放在线歌曲后开始统计",
                    style = settingsTextStyle(summary = true),
                )
            }
            summary.byQuality.forEach { row ->
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth()) {
                    BasicText(row.quality, Modifier.weight(1.2f),
                        style = settingsTextStyle(), maxLines = 1)
                    BasicText(row.songs.toString(), Modifier.weight(1f),
                        style = settingsTextStyle(), maxLines = 1)
                    BasicText(formatStorageSize(row.bytes),
                        style = settingsTextStyle(), maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        BasicText(
            "注意：仅统计本机在线播放期间的接收流量，按实际音质归类；" +
                "本地播放不计，历史从统计启用后累计。",
            style = settingsTextStyle(summary = true),
        )
        SettingsGap()
    }
    if (showThresholdPicker) {
        SmartisanModal(
            onDismiss = { showThresholdPicker = false },
            modifier = Modifier.fillMaxWidth(),
            bottom = true,
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    .background(colors.surfaceCard)
                    .padding(start = 20.dp, top = 18.dp, end = 20.dp, bottom = 16.dp)
            ) {
                BasicText(
                    "流量提醒值",
                    style = TextStyle(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                )
                Spacer(Modifier.height(10.dp))
                listOf(100, 300, 500, 1000, 2000).forEach { mb ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable(
                                remember { MutableInteractionSource() },
                                null,
                                onClick = smartisanClick {
                                    thresholdMb = mb
                                    com.smartisan.music.data.settings.TrafficUsageStore
                                        .setReminderThresholdMb(context, mb)
                                    showThresholdPicker = false
                                },
                            )
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            mb.toString() + " MB",
                            Modifier.weight(1f),
                            style = settingsTextStyle(),
                        )
                        if (mb == thresholdMb) {
                            BasicText(
                                "✓",
                                style = TextStyle(
                                    color = colors.playingRed,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun trafficRange(tab: Int): Pair<Long, Long> {
    val now = System.currentTimeMillis()
    val calendar = java.util.Calendar.getInstance()
    fun startOfDay(): Long {
        calendar.set(java.util.Calendar.HOUR_OF_DAY, 0)
        calendar.set(java.util.Calendar.MINUTE, 0)
        calendar.set(java.util.Calendar.SECOND, 0)
        calendar.set(java.util.Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }
    return when (tab) {
        0 -> startOfDay() to now
        1 -> {
            calendar.add(java.util.Calendar.DAY_OF_YEAR, -6)
            startOfDay() to now
        }
        3 -> {
            calendar.set(java.util.Calendar.DAY_OF_MONTH, 1)
            val thisMonthStart = startOfDay()
            calendar.add(java.util.Calendar.MONTH, -1)
            calendar.timeInMillis to (thisMonthStart - 1)
        }
        else -> {
            calendar.set(java.util.Calendar.DAY_OF_MONTH, 1)
            startOfDay() to now
        }
    }
}

@Composable
internal fun BackgroundProtectionSettingsPage(
    active: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var ignoringBattery by remember { mutableStateOf(false) }
    var notificationsEnabled by remember { mutableStateOf(false) }
    fun refresh() {
        val power = context.getSystemService(PowerManager::class.java)
        ignoringBattery = power?.isIgnoringBatteryOptimizations(context.packageName) == true
        notificationsEnabled = NotificationManagerCompat.from(context)
            .areNotificationsEnabled()
    }
    // 从系统设置/授权弹窗回来（ON_RESUME）立即刷新，不用退出重进。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        refresh()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    SettingsScaffold(active, "后台播放保护", onClose, modifier) {
        SettingsGap()
        SettingsGroupHeader("后台播放")
        SettingsTextValueRow(
            "电池优化",
            if (ignoringBattery) "已忽略电池优化，后台播放更稳定" else "未忽略，可能被系统限制后台播放",
            if (ignoringBattery) "已开启" else "去设置",
            RowShape.Middle,
        ) {
            runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + context.packageName),
                    )
                )
            }.onFailure {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
        }
        SettingsTextValueRow(
            "应用通知",
            if (notificationsEnabled) {
                "后台播放控制通知已开启"
            } else {
                "后台播放控制通知未开启，开关在系统设置里"
            },
            if (notificationsEnabled) "已开启" else "去设置",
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
internal fun MorePlaybackSettingsPage(
    active: Boolean,
    playbackSettings: PlaybackSettings,
    onClose: () -> Unit,
    onScratchEnabledChange: (Boolean) -> Unit,
    onPopcornSoundEnabledChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var allowSimultaneous by remember(playbackSettings.allowSimultaneousPlaybackEnabled) {
        mutableStateOf(playbackSettings.allowSimultaneousPlaybackEnabled)
    }
    SettingsScaffold(active, "更多播放设置", onClose, modifier) {
        SettingsGap()
        SettingsGroupHeader("播放")
        SettingsTextSwitchRow(
            "允许与其他应用同时播放",
            "开启后不抢占音频焦点，其他应用播放时本应用不暂停",
            allowSimultaneous,
            RowShape.Middle,
        ) { enabled ->
            allowSimultaneous = enabled
            scope.launch {
                PlaybackSettingsStore(context)
                    .setAllowSimultaneousPlaybackEnabled(enabled)
            }
        }
        SettingsTextSwitchRow(
            "搓碟",
            "拖动唱片搓碟，松手恢复播放",
            playbackSettings.scratchEnabled,
            RowShape.Middle,
            onScratchEnabledChange,
        )
        SettingsTextSwitchRow(
            "唱盘爆豆音",
            "播放时加入唱盘爆豆声",
            playbackSettings.popcornSoundEnabled,
            RowShape.Bottom,
            onPopcornSoundEnabledChange,
        )
        SettingsGap()
    }
}
