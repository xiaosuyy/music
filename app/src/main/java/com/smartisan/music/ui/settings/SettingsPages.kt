package com.smartisan.music.ui.settings

import com.smartisan.music.ui.theme.LocalMusicColors

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.data.settings.*
import com.smartisan.music.launcher.AppIcon
import com.smartisan.music.ui.components.*
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun SettingsRootPage(
    active: Boolean,
    playbackSettings: PlaybackSettings,
    onClose: () -> Unit,
    onAccountClick: () -> Unit = {},
    onAudioSourceClick: () -> Unit = {},
    onPlaybackDownloadClick: () -> Unit = {},
    onGeneralClick: () -> Unit = {},
    onNotificationsClick: () -> Unit = {},
    onPrivacyClick: () -> Unit = {},
    onStorageClick: () -> Unit = {},
    onAboutClick: () -> Unit = {},
    onWebDavClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // 简洁归类（对照参考图）：账号与安全单独卡；播放与下载/音质/通用/通知/
    // 隐私与权限/存储空间/关于一卡；底部切换账号/退出登录居中卡。
    // 现有功能归入对应分类页，根页不堆具体开关。
    SettingsScaffold(active, stringResource(R.string.setting), onClose, modifier) {
        val context = androidx.compose.ui.platform.LocalContext.current
        val session by com.smartisan.music.data.online.NeteaseRepository.session
            .collectAsState()
        val accountScope = rememberCoroutineScope()
        val loginLauncher =
            androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts
                    .StartActivityForResult(),
            ) { result ->
                val cookie =
                    com.smartisan.music.ui.online.NeteaseWebLoginActivity
                        .cookieFromResult(result.data)
                if (result.resultCode == android.app.Activity.RESULT_OK && cookie != null) {
                    accountScope.launch {
                        com.smartisan.music.data.online.NeteaseRepository
                            .signInWithCookie(cookie)
                            .onSuccess {
                                android.widget.Toast.makeText(
                                    context,
                                    "已登录：" + it.nickname,
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                            .onFailure {
                                android.widget.Toast.makeText(
                                    context,
                                    "登录失败：" + (it.message ?: "未知错误"),
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                    }
                }
            }
        fun launchLogin() {
            loginLauncher.launch(
                com.smartisan.music.ui.online.NeteaseWebLoginActivity.createIntent(context)
            )
        }
        SettingsGap()
        SettingsTextValueRow(
            "账号与安全",
            null,
            if (session.loggedIn) {
                session.profile?.nickname?.takeIf(String::isNotBlank) ?: "已登录"
            } else {
                "未登录"
            },
            RowShape.Single,
            onAccountClick,
        )
        SettingsGap()
        SettingsTextValueRow("播放与下载", null, "", RowShape.Top, onPlaybackDownloadClick)
        SettingsTextValueRow("音质", null, "", RowShape.Middle, onAudioSourceClick)
        SettingsTextValueRow(
            "网盘音乐登录",
            null,
            if (com.smartisan.music.data.webdav.WebDavStore.load(context) != null) {
                "已挂载"
            } else {
                "未登录"
            },
            RowShape.Middle,
            onWebDavClick,
        )
        SettingsTextValueRow("通用", null, "", RowShape.Middle, onGeneralClick)
        SettingsTextValueRow("通知", null, "", RowShape.Middle, onNotificationsClick)
        SettingsTextValueRow("隐私与权限", null, "", RowShape.Middle, onPrivacyClick)
        SettingsTextValueRow(
            stringResource(R.string.storage_space),
            null,
            "",
            RowShape.Middle,
            onStorageClick,
        )
        SettingsTextValueRow(
            stringResource(R.string.about_version),
            null,
            "",
            RowShape.Bottom,
            onAboutClick,
        )
        SettingsGap()
        if (session.loggedIn) {
            SettingsCenterTextRow("切换账号", RowShape.Top) {
                accountScope.launch {
                    com.smartisan.music.data.online.NeteaseRepository.signOut()
                    launchLogin()
                }
            }
            SettingsCenterTextRow("退出登录", RowShape.Bottom) {
                accountScope.launch {
                    com.smartisan.music.data.online.NeteaseRepository.signOut()
                    android.widget.Toast.makeText(
                        context,
                        "已退出网易云账号",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        } else {
            SettingsCenterTextRow("登录账号", RowShape.Single) { launchLogin() }
        }
        SettingsGap()
    }
}

@Composable
private fun SettingsCenterTextRow(title: String, shape: RowShape, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectSmartisanPressedAsState()
    Box(
        Modifier.fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(shape.clipShape())
            .background(
                if (pressed) LocalMusicColors.current.surfaceRaised
                else LocalMusicColors.current.surfaceCard,
            )
            .clickable(source, null, onClick = smartisanClick(onClick)),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            title,
            style = TextStyle(
                color = LocalMusicColors.current.textPrimary,
                fontSize = 16.sp,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
            maxLines = 1,
        )
    }
}

/** 居中文字行（退出登录卡）：白卡圆角，红字居中。 */
@Composable
private fun SettingsCenterRow(title: Int, shape: RowShape, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectSmartisanPressedAsState()
    Box(
        Modifier.fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(shape.clipShape())
            .background(
                if (pressed) LocalMusicColors.current.surfaceRaised
                else LocalMusicColors.current.surfaceCard,
            )
            .clickable(source, null, onClick = smartisanClick(onClick)),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            stringResource(title),
            style =
                TextStyle(
                    color = LocalMusicColors.current.playingRed,
                    fontSize = 16.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
        )
    }
}

private fun directorySize(dir: java.io.File?): Long {
    if (dir == null || !dir.exists()) return 0L
    return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}

private fun formatCacheSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 ->
        String.format(java.util.Locale.US, "%.1f GB", bytes / 1073741824.0)
    bytes >= 1024L * 1024 ->
        String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0)
    bytes >= 1024L ->
        String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}

@Composable
internal fun AudioFxSettingsPage(
    active: Boolean,
    playbackSettings: PlaybackSettings,
    onClose: () -> Unit,
    onAudioFxEnabledChange: (Boolean) -> Unit,
    onAudioFxPresetChange: (AudioFxPreset) -> Unit,
    onAudioFxCustomGainDbPointsChange: (List<Float>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalMusicColors.current
    val enabled = playbackSettings.audioFxEnabled
    val preset = if (enabled) playbackSettings.audioFxPreset else AudioFxPreset.Original
    // 当前五频段增益（预设或自定义），拖滑杆以此为基底切自定义。
    val gains =
        remember(preset, playbackSettings.audioFxCustomGainDbPoints) {
            preset.equalizerGainDbPoints(playbackSettings.audioFxCustomGainDbPoints).toList()
        }
    SettingsScaffold(active, stringResource(R.string.audio_fx), onClose, modifier) {
        SettingsGap()
        SettingsSwitchRow(
            R.string.audio_fx_enabled,
            enabled,
            RowShape.Single,
            onAudioFxEnabledChange,
            subtitle = "均衡器与低音增强，播放中实时生效",
        )
        SettingsGap()
        // 预设胶囊：两行三列，选中红底白字。
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceCard)
                .padding(14.dp)
                .alpha(if (enabled) 1f else 0.55f)
        ) {
            BasicText("预设", style = settingsTextStyle(summary = true))
            Spacer(Modifier.height(10.dp))
            AudioFxPreset.entries.chunked(3).forEachIndexed { rowIndex, rowItems ->
                if (rowIndex > 0) Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    rowItems.forEach { item ->
                        val selected = item == preset
                        Box(
                            Modifier.weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(
                                    if (selected) colors.playingRed
                                    else colors.textPrimary.copy(alpha = 0.06f)
                                )
                                .clickable(
                                    remember { MutableInteractionSource() },
                                    null,
                                    enabled = enabled,
                                    onClick = smartisanClick { onAudioFxPresetChange(item) },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                stringResource(item.labelRes()),
                                style =
                                    TextStyle(
                                        color =
                                            if (selected) Color.White else colors.textPrimary,
                                        fontSize = 14.sp,
                                        fontWeight =
                                            if (selected) FontWeight.Bold else FontWeight.Normal,
                                        platformStyle =
                                            PlatformTextStyle(includeFontPadding = true),
                                    ),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
        SettingsGap()
        // 五频段竖滑杆：拖动即切自定义并实时下发。
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceCard)
                .padding(start = 14.dp, top = 14.dp, end = 14.dp, bottom = 12.dp)
                .alpha(if (enabled) 1f else 0.55f)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BasicText("均衡器", Modifier.weight(1f), style = settingsTextStyle(summary = true))
                BasicText(
                    "重置",
                    Modifier.clickable(
                        remember { MutableInteractionSource() },
                        null,
                        enabled = enabled,
                        onClick =
                            smartisanClick {
                                onAudioFxCustomGainDbPointsChange(List(5) { 0f })
                            },
                    ).padding(horizontal = 6.dp, vertical = 2.dp),
                    style =
                        TextStyle(
                            color = colors.playingRed,
                            fontSize = 13.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                val labels = listOf("60Hz", "230Hz", "910Hz", "4kHz", "14kHz")
                labels.forEachIndexed { index, label ->
                    AudioFxBandSlider(
                        gainDb = gains[index],
                        label = label,
                        enabled = enabled,
                        onGainChange = { gain ->
                            onAudioFxCustomGainDbPointsChange(
                                gains.toMutableList().also { it[index] = gain }
                            )
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        SettingsGap()
    }
}

/** 单频段竖滑杆：中心 0dB，上下 ±12dB，0.5dB 步进，拖动实时回调。 */
@Composable
private fun AudioFxBandSlider(
    gainDb: Float,
    label: String,
    enabled: Boolean,
    onGainChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalMusicColors.current
    val callback by rememberUpdatedState(onGainChange)
    val currentGain by rememberUpdatedState(gainDb)
    var bandPressed by remember { mutableStateOf(false) }
    val bandThumbRadiusDp by animateDpAsState(
        targetValue = if (bandPressed) 11.dp else 5.5.dp,
        animationSpec = tween(140),
        label = "audio fx thumb",
    )
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        BasicText(
            if (gainDb == 0f) "0" else "%+.1f".format(gainDb),
            style =
                TextStyle(
                    color = if (gainDb == 0f) colors.textTertiary else colors.playingRed,
                    fontSize = 11.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
        )
        Spacer(Modifier.height(4.dp))
        Canvas(
            Modifier.fillMaxWidth().height(170.dp).pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val top = 12.dp.toPx()
                val bottom = size.height - 12.dp.toPx()
                fun gainAt(y: Float): Float {
                    val raw =
                        ((top + bottom) / 2f - y) / ((bottom - top) / 2f) * AudioFxMaxGainDb
                    return (raw.coerceIn(AudioFxMinGainDb, AudioFxMaxGainDb) * 2)
                        .roundToInt() / 2f
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    bandPressed = true
                    down.consume()
                    var last = currentGain
                    fun update(y: Float) {
                        val gain = gainAt(y)
                        if (gain != last) {
                            last = gain
                            callback(gain)
                        }
                    }
                    update(down.position.y)
                    do {
                        val change =
                            awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                ?: break
                        update(change.position.y)
                        change.consume()
                    } while (change.pressed)
                    bandPressed = false
                }
            }
        ) {
            val cx = size.width / 2f
            val top = 12.dp.toPx()
            val bottom = size.height - 12.dp.toPx()
            val centerY = (top + bottom) / 2f
            val thumbY =
                centerY -
                    gainDb.coerceIn(AudioFxMinGainDb, AudioFxMaxGainDb) / AudioFxMaxGainDb *
                        ((bottom - top) / 2f)
            // 轨道
            drawLine(
                colors.textPrimary.copy(alpha = 0.12f),
                Offset(cx, top),
                Offset(cx, bottom),
                4.dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
            // 中心刻度
            drawLine(
                colors.textPrimary.copy(alpha = 0.25f),
                Offset(cx - 7.dp.toPx(), centerY),
                Offset(cx + 7.dp.toPx(), centerY),
                1.5.dp.toPx(),
            )
            // 填充（中心到滑块）
            if (gainDb != 0f) {
                drawLine(
                    if (enabled) colors.playingRed else colors.textTertiary,
                    Offset(cx, centerY),
                    Offset(cx, thumbY),
                    4.dp.toPx(),
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                )
            }
            // 白圆钮：静止小一半，按住放大，红进度在轨道上。
            drawCircle(
                Color.Black.copy(alpha = 0.18f),
                bandThumbRadiusDp.toPx(),
                Offset(cx, thumbY + 1.5.dp.toPx()),
            )
            drawCircle(Color.White, bandThumbRadiusDp.toPx(), Offset(cx, thumbY))
        }
        Spacer(Modifier.height(4.dp))
        BasicText(
            label,
            style =
                TextStyle(
                    color = colors.textTertiary,
                    fontSize = 11.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
        )
    }
}

/** 设置页底色：浅色浅灰、深色近黑（参考图分组白卡样式）。 */
@Composable
internal fun settingsPageBackground(): Color =
    if (LocalMusicColors.current.isDark) LocalMusicColors.current.pageBackground
    else Color(0xFFF3F5F8)

@Composable
internal fun SettingsScaffold(
    active: Boolean,
    title: String,
    onClose: () -> Unit,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    Column(modifier.fillMaxSize().background(settingsPageBackground())) {
        if (active) {
            // 左上角返回键，右上角不放钩。
            SmartisanTitleBar(
                title,
                navigationIcon =
                    SmartisanTitleBarAction(
                        R.drawable.standard_icon_back_selector,
                        stringResource(R.string.back),
                        onClose,
                    ),
                action = null,
                showShadow = false,
                backgroundColor = settingsPageBackground(),
            )
            Column(
                Modifier.fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(scroll)
                    .padding(horizontal = 14.dp),
                content = content,
            )
        }
    }
}

@Composable
internal fun SettingsGap() {
    Spacer(Modifier.height(14.dp))
}

/** 分组小标题：白卡顶部一行灰字 + 发丝线（参考图「播放效果/播放」）。 */
@Composable
internal fun SettingsGroupHeader(title: String) {
    Column(
        Modifier.fillMaxWidth()
            .clip(RowShape.Top.clipShape())
            .background(LocalMusicColors.current.surfaceCard),
    ) {
        BasicText(
            title,
            Modifier.padding(start = 18.dp, top = 14.dp, bottom = 12.dp),
            style =
                TextStyle(
                    color = LocalMusicColors.current.textTertiary,
                    fontSize = 13.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
        )
        Box(
            Modifier.fillMaxWidth()
                .height(0.5.dp)
                .background(LocalMusicColors.current.dividerSoft),
        )
    }
}

@Composable
private fun SettingsChevron() {
    val color = LocalMusicColors.current.textTertiary
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        drawLine(
            color,
            Offset(w * 0.38f, h * 0.22f),
            Offset(w * 0.66f, h * 0.5f),
            strokeWidth = 1.8.dp.toPx(),
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            color,
            Offset(w * 0.66f, h * 0.5f),
            Offset(w * 0.38f, h * 0.78f),
            strokeWidth = 1.8.dp.toPx(),
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

/** 红开关（参考图）：开红轨白钮，关灰轨，拇指滑动动画。 */
@Composable
private fun SettingsRedSwitch(checked: Boolean, enabled: Boolean) {
    val trackColor =
        androidx.compose.animation.animateColorAsState(
            targetValue =
                when {
                    !enabled -> LocalMusicColors.current.dividerSoft
                    checked -> LocalMusicColors.current.playingRed
                    else -> Color(0xFFC9CCD1)
                },
            animationSpec = androidx.compose.animation.core.tween(200),
            label = "settings switch track",
        )
    val thumbOffset =
        androidx.compose.animation.core.animateDpAsState(
            targetValue = if (checked) 20.dp else 2.dp,
            animationSpec = androidx.compose.animation.core.tween(200),
            label = "settings switch thumb",
        )
    Box(
        Modifier.size(width = 42.dp, height = 24.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(trackColor.value),
    ) {
        Box(
            Modifier.padding(start = thumbOffset.value)
                .align(Alignment.CenterStart)
                .size(20.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(Color.White),
        )
    }
}

@Composable
private fun SettingsValueRow(
    title: Int,
    value: String,
    arrow: Boolean,
    shape: RowShape,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    // 值作灰副标题放在标题下方（参考图），右侧只留箭头。
    SettingsRow(
        title,
        value.takeIf { it.isNotBlank() },
        shape,
        true,
        source,
        Modifier.clickable(source, null, onClick = smartisanClick(onClick)),
    ) {
        if (arrow) SettingsChevron()
    }
}

@Composable
internal fun SettingsTextValueRow(
    title: String,
    subtitle: String? = null,
    value: String = "",
    shape: RowShape,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    SettingsTextRow(
        title,
        subtitle,
        shape,
        true,
        source,
        Modifier.clickable(source, null, onClick = smartisanClick(onClick)),
    ) {
        if (value.isNotBlank()) {
            BasicText(
                value,
                Modifier.padding(end = 4.dp),
                style = settingsTextStyle(summary = true),
                maxLines = 1,
            )
        }
        SettingsChevron()
    }
}

@Composable
internal fun SettingsTextSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    shape: RowShape,
    onChange: (Boolean) -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    SettingsTextRow(
        title,
        subtitle,
        shape,
        true,
        source,
        Modifier.toggleable(
            checked,
            source,
            null,
            role = Role.Switch,
            onValueChange = { onChange(it) },
        ),
    ) {
        SettingsRedSwitch(checked, true)
    }
}

@Composable
internal fun SettingsSwitchRow(
    title: Int,
    checked: Boolean,
    shape: RowShape,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    lockedSummary: String? = null,
    subtitle: String? = null,
) {
    val source = remember { MutableInteractionSource() }
    SettingsRow(
        title,
        subtitle ?: lockedSummary,
        shape,
        enabled || lockedSummary != null,
        source,
        Modifier.toggleable(
            checked,
            source,
            null,
            enabled = enabled,
            role = Role.Switch,
            onValueChange = { onChange(it) },
        ),
        titleAlpha = if (enabled || lockedSummary != null) 1f else 0.55f,
    ) {
        SettingsRedSwitch(checked, enabled)
    }
}

@Composable
private fun SettingsRow(
    title: Int,
    summary: String?,
    shape: RowShape,
    enabled: Boolean,
    source: MutableInteractionSource,
    modifier: Modifier,
    titleAlpha: Float = if (enabled) 1f else 0.62f,
    titleAccessoryGap: Dp? = null,
    accessory: @Composable RowScope.() -> Unit,
) {
    SettingsTextRow(
        stringResource(title),
        summary,
        shape,
        enabled,
        source,
        modifier,
        titleAlpha,
        titleAccessoryGap,
        accessory,
    )
}

@Composable
internal fun SettingsTextRow(
    title: String,
    summary: String?,
    shape: RowShape,
    enabled: Boolean,
    source: MutableInteractionSource,
    modifier: Modifier,
    titleAlpha: Float = if (enabled) 1f else 0.62f,
    titleAccessoryGap: Dp? = null,
    accessory: @Composable RowScope.() -> Unit,
) {
    val pressed by source.collectSmartisanPressedAsState()
    val localeDirection = LocalLayoutDirection.current
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            Modifier.fillMaxWidth()
                .clip(shape.clipShape())
                .background(
                    if (pressed && enabled) LocalMusicColors.current.surfaceRaised
                    else LocalMusicColors.current.surfaceCard,
                ),
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .then(modifier)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    Modifier.weight(1f)
                        .padding(end = titleAccessoryGap ?: 12.dp)
                        .alpha(titleAlpha),
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides localeDirection) {
                        BasicText(
                            title,
                            Modifier.fillMaxWidth(),
                            style = settingsTextStyle(),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (summary != null) {
                            BasicText(
                                summary,
                                Modifier.fillMaxWidth().padding(top = 3.dp),
                                style = settingsTextStyle(summary = true),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                accessory()
            }
            if (shape == RowShape.Top || shape == RowShape.Middle) {
                Box(
                    Modifier.fillMaxWidth()
                        .padding(start = 18.dp)
                        .height(0.5.dp)
                        .background(LocalMusicColors.current.dividerSoft),
                )
            }
        }
    }
}

@Composable
internal fun settingsTextStyle(summary: Boolean = false) =
    TextStyle(
        fontSize = if (summary) 13.sp else 16.sp,
        color =
            if (summary) LocalMusicColors.current.textTertiary
            else LocalMusicColors.current.textPrimary,
        platformStyle = PlatformTextStyle(includeFontPadding = true),
    )

internal enum class RowShape(val background: Int, val shadow: Int) {
    Single(R.drawable.group_list_item_bg_single, R.drawable.list_content_item_single_shadow),
    Top(R.drawable.group_list_item_bg_top, R.drawable.list_content_item_top_shadow),
    Middle(R.drawable.group_list_item_bg_mid, R.drawable.list_content_item_middle_shadow),
    Bottom(R.drawable.group_list_item_bg_bottom, R.drawable.list_content_item_bottom_shadow);

    /** 分组白卡圆角：卡首行上圆角、卡末行下圆角、单行全圆角。 */
    fun clipShape(): RoundedCornerShape =
        when (this) {
            Single -> RoundedCornerShape(14.dp)
            Top -> RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
            Middle -> RoundedCornerShape(0.dp)
            Bottom -> RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp)
        }

    companion object {
        fun at(index: Int, count: Int) =
            when {
                count == 1 -> Single
                index == 0 -> Top
                index == count - 1 -> Bottom
                else -> Middle
            }
    }
}

private fun AudioFxPreset.labelRes() =
    when (this) {
        AudioFxPreset.Original -> R.string.audio_fx_original
        AudioFxPreset.Bass -> R.string.audio_fx_bass
        AudioFxPreset.Clear -> R.string.audio_fx_clear
        AudioFxPreset.Vocal -> R.string.audio_fx_vocal
        AudioFxPreset.Rock -> R.string.audio_fx_rock
        AudioFxPreset.Custom -> R.string.audio_fx_custom
    }

private fun AudioFxPreset.summaryRes() =
    when (this) {
        AudioFxPreset.Original -> R.string.audio_fx_original_summary
        AudioFxPreset.Bass -> R.string.audio_fx_bass_summary
        AudioFxPreset.Clear -> R.string.audio_fx_clear_summary
        AudioFxPreset.Vocal -> R.string.audio_fx_vocal_summary
        AudioFxPreset.Rock -> R.string.audio_fx_rock_summary
        AudioFxPreset.Custom -> R.string.audio_fx_custom_summary
    }

/** 设置首页音源行副标题：脚本名（或 Meting）· 原生音质 · 本地优先。 */
@Composable
private fun audioSourceSummary(refreshKey: Any?): String {
    val context = androidx.compose.ui.platform.LocalContext.current
    // refreshKey 随二级页进出变化：从音源页返回根页时重读，不显示旧副标题。
    return remember(context, refreshKey) {
        val settings = AudioSourceSettingsStore(context).current()
        val scriptNames =
            com.smartisan.music.data.lx.LxScriptStore(context).list()
                .associateBy { it.id }
                .let { byId -> settings.enabledScriptIds.mapNotNull { byId[it]?.displayName } }
        val scriptName =
            when {
                scriptNames.isEmpty() -> null
                scriptNames.size == 1 -> scriptNames.first()
                else -> "${scriptNames.first()} 等${scriptNames.size}个脚本"
            }
        buildString {
            when {
                scriptName != null -> append(scriptName)
                settings.metingEnabled && settings.metingEndpoint.isNotBlank() ->
                    append("Meting")
                else -> append("原生")
            }
            append(" · ")
            append(settings.quality.label)
            append(" · 本地优先")
        }
    }
}


/** 关于 Music：大图标居中 + 仅三行（当前版本/版本更新/自动下载最新安装包）。 */
@Composable
internal fun AboutSettingsPage(
    active: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val versionName = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: ""
    }
    SettingsScaffold(active, "关于Music", onClose, modifier) {
        Spacer(Modifier.height(36.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            // ic_launcher_red 是 adaptive icon，painterResource 只支持
            // VectorDrawable/位图，加载它会抛 IllegalArgumentException 闪退。
            // 改用其 raster 背景图 + 前景图合成；前景留白使符号占比与桌面一致。
            Box(
                Modifier.size(112.dp).clip(RoundedCornerShape(24.dp)),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.foundation.Image(
                    painter = painterResource(R.drawable.ic_launcher_red_background_art),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
                androidx.compose.foundation.Image(
                    painter = painterResource(R.drawable.ic_launcher_red_foreground_art),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().padding(21.dp),
                    contentScale = ContentScale.Fit,
                )
            }
        }
        Spacer(Modifier.height(36.dp))
        var manualCheckSignal by remember { mutableIntStateOf(0) }
        val updateStore = remember(context) {
            com.smartisan.music.data.update.UpdateSettingsStore(context)
        }
        var autoDownload by remember { mutableStateOf(updateStore.autoDownload()) }
        SettingsValueRow(R.string.about_current_version, versionName, false, RowShape.Top) {}
        SettingsValueRow(
            R.string.about_version_update,
            "检查并下载最新版本",
            true,
            RowShape.Middle,
        ) {
            manualCheckSignal += 1
        }
        SettingsSwitchRow(
            R.string.about_auto_download,
            autoDownload,
            RowShape.Bottom,
            onChange = { enabled ->
                autoDownload = enabled
                updateStore.setAutoDownload(enabled)
            },
            subtitle = "启动发现新版时自动下载",
        )
        SettingsGap()
        com.smartisan.music.ui.update.AppUpdateHost(manualCheckSignal = manualCheckSignal)
    }
}

/** 歌手分隔符编辑：空格分隔输入，确认后归一化保存。 */
@Composable
internal fun ArtistSeparatorsDialog(
    initialSeparators: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit,
) {
    val colors = LocalMusicColors.current
    var text by remember(initialSeparators) {
        mutableStateOf(initialSeparators.sorted().joinToString(" "))
    }
    SmartisanModal(onDismiss = onDismiss, modifier = Modifier.fillMaxWidth(), bottom = true) {
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(colors.surfaceCard)
                .navigationBarsPadding()
                .padding(start = 20.dp, top = 18.dp, end = 20.dp, bottom = 16.dp)
        ) {
            BasicText(
                stringResource(R.string.artist_separators),
                style =
                    TextStyle(
                        color = colors.textPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
            )
            Spacer(Modifier.height(6.dp))
            BasicText(
                "多个歌手之间的分隔符，用空格分开，如 / & 、",
                style = settingsTextStyle(summary = true),
            )
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.textPrimary.copy(alpha = 0.06f))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                if (text.isEmpty()) {
                    BasicText(
                        "未设置",
                        style =
                            TextStyle(
                                color = colors.textTertiary,
                                fontSize = 15.sp,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                    )
                }
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle =
                        TextStyle(
                            color = colors.textPrimary,
                            fontSize = 15.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    cursorBrush = SolidColor(colors.playingRed),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.textPrimary.copy(alpha = 0.06f))
                        .clickable(
                            remember { MutableInteractionSource() },
                            null,
                            onClick = smartisanClick(onDismiss),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        "取消",
                        style =
                            TextStyle(
                                color = colors.textPrimary,
                                fontSize = 15.sp,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                    )
                }
                Box(
                    Modifier.weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.playingRed)
                        .clickable(
                            remember { MutableInteractionSource() },
                            null,
                            onClick =
                                smartisanClick {
                                    onConfirm(
                                        text.split(Regex("\\s+"))
                                            .map { it.trim() }
                                            .filter { it.isNotEmpty() }
                                            .toSet()
                                    )
                                },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        "完成",
                        style =
                            TextStyle(
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                    )
                }
            }
        }
    }
}
