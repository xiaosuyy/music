package com.smartisan.music.ui.shell

import com.smartisan.music.ui.theme.LocalMusicColors

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.smartisan.music.R
import com.smartisan.music.data.online.NeteaseSession
import com.smartisan.music.data.settings.ArtistSettings
import com.smartisan.music.data.settings.AudioFxPreset
import com.smartisan.music.data.settings.PlaybackSettings
import com.smartisan.music.data.settings.ThemeMode
import com.smartisan.music.playback.PlaybackSleepTimerState
import com.smartisan.music.ui.components.IconStrokeUnits
import com.smartisan.music.ui.components.gridCircle
import com.smartisan.music.ui.components.gridLine
import com.smartisan.music.ui.components.gridPath
import com.smartisan.music.ui.components.gridPolyline
import com.smartisan.music.ui.components.gridRoundRect
import com.smartisan.music.ui.components.iconGrid
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.navigation.LocalSmartisanTitleVisible
import com.smartisan.music.ui.navigation.SmartisanFullScreenTransition
import com.smartisan.music.ui.online.NeteaseCover
import com.smartisan.music.ui.playback.formatSleepTimerRemaining
import com.smartisan.music.ui.settings.SettingsPage
import com.smartisan.music.ui.settings.SettingsSecondaryPage
import com.smartisan.music.ui.settings.SettingsTitleStack
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class DrawerIcon {
    Timer,
    AudioFx,
    IconSplash,
    Theme,
    Settings,
    AudioSource,
}

/**
 * shell 层统一抽屉：首页与「我的」汉堡打开同一个。版式参考图四（左侧滑出约
 * 82% 宽、右侧压暗、账号行、汇总卡、白色菜单卡、底部双按钮），内容只放本
 * App 真实功能。打开时遮罩拦截背景触摸/滚动，点遮罩或系统返回关闭，
 * 面板可左滑关闭（横向拖动不与菜单纵向滚动冲突）。
 */
@Composable
internal fun AppDrawer(
    visible: Boolean,
    session: NeteaseSession,
    localSummaryText: String,
    sleepTimerState: PlaybackSleepTimerState,
    themeMode: ThemeMode,
    onDismiss: () -> Unit,
    onAccountClick: () -> Unit,
    onSummaryClick: () -> Unit,
    onSleepTimerClick: () -> Unit,
    audioSourceSubtitle: String = "",
    onAudioSourceClick: () -> Unit = {},
    onAudioFxClick: () -> Unit,
    onIconAndSplashClick: () -> Unit,
    onThemeClick: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(enabled = visible) { onDismiss() }
    val dark = LocalMusicColors.current.isDark
    val scope = rememberCoroutineScope()
    val dragOffset = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) dragOffset.snapTo(0f)
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val panelWidth = minOf(356.dp, maxWidth * 0.86f)
        val panelWidthPx = with(LocalDensity.current) { panelWidth.toPx() }
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(240)),
            exit = fadeOut(tween(240)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                            Color.Black.copy(
                                alpha =
                                    0.45f *
                                        (1f + dragOffset.value / panelWidthPx).coerceIn(0f, 1f)
                            )
                        )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    )
            )
        }
        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { -it },
            exit = slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { -it },
            modifier = Modifier.fillMaxHeight().width(panelWidth),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationX = dragOffset.value }
                    .background(
                        if (dark) LocalMusicColors.current.pageBackground
                        else LocalMusicColors.current.surfaceRaisedSoft
                    )
                    .draggable(
                        orientation = Orientation.Horizontal,
                        state =
                            rememberDraggableState { delta ->
                                scope.launch {
                                    dragOffset.snapTo(
                                        (dragOffset.value + delta).coerceIn(-panelWidthPx, 0f)
                                    )
                                }
                            },
                        onDragStopped = { velocity ->
                            if (velocity < -900f || dragOffset.value < -panelWidthPx * 0.28f) {
                                onDismiss()
                            } else {
                                scope.launch { dragOffset.animateTo(0f, tween(200)) }
                            }
                        },
                    )
                    .padding(
                        top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
                        bottom =
                            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                    )
            ) {
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp)
                ) {
                    Spacer(Modifier.height(10.dp))
                    // 账号行：真实网易云 session，未登录显示默认头像 + 未登录。
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = smartisanClick(onAccountClick),
                            )
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(LocalMusicColors.current.dividerSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            // 占位音符垫底：头像加载中/失败时显示灰圆+音符，
                            // 不再是一片发白的空圆；头像好了盖在上面。
                            BasicText(
                                "♪",
                                style =
                                    TextStyle(
                                        color = LocalMusicColors.current.textTertiary,
                                        fontSize = 17.sp,
                                        platformStyle =
                                            PlatformTextStyle(includeFontPadding = true),
                                    ),
                            )
                            val avatarUrl = session.profile?.avatarUrl
                            if (session.loggedIn && !avatarUrl.isNullOrBlank()) {
                                NeteaseCover(
                                    url = avatarUrl,
                                    modifier = Modifier.fillMaxSize(),
                                    cornerRadius = 17.dp,
                                    placeholderColor = Color.Transparent,
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        BasicText(
                            if (session.loggedIn)
                                session.profile?.nickname?.takeIf(String::isNotBlank)
                                    ?: stringResource(R.string.not_logged_in)
                            else stringResource(R.string.not_logged_in),
                            modifier = Modifier.weight(1f),
                            style =
                                TextStyle(
                                    color = LocalMusicColors.current.textEmphasis,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                                ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Chevron(LocalMusicColors.current.textTertiary)
                    }
                    Spacer(Modifier.height(12.dp))
                    // 汇总卡（图四 VIP 卡位置）：本地音乐库真实概览，去「我的」hub。
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF4A4E6B), Color(0xFF2E3247))
                                )
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = smartisanClick(onSummaryClick),
                            )
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText(
                                stringResource(R.string.mine_local_library),
                                modifier = Modifier.weight(1f),
                                style =
                                    TextStyle(
                                        color = Color.White,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        platformStyle =
                                            PlatformTextStyle(includeFontPadding = true),
                                    ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Chevron(Color.White.copy(alpha = 0.8f))
                        }
                        Spacer(Modifier.height(5.dp))
                        BasicText(
                            localSummaryText,
                            style =
                                TextStyle(
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontSize = 12.sp,
                                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                                ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(LocalMusicColors.current.surfaceCard)
                            .padding(vertical = 6.dp)
                    ) {
                        DrawerRow(
                            DrawerIcon.AudioSource,
                            stringResource(R.string.audio_source),
                            subtitle = audioSourceSubtitle,
                            onClick = onAudioSourceClick,
                        )
                        DrawerRow(
                            DrawerIcon.Timer,
                            stringResource(R.string.sleep_timer_short),
                            trailing =
                                if (sleepTimerState.isActive)
                                    formatSleepTimerRemaining(sleepTimerState.remainingMs)
                                else stringResource(R.string.sleep_timer_off),
                            trailingColor =
                                if (sleepTimerState.isActive) LocalMusicColors.current.playingRed
                                else LocalMusicColors.current.textTertiary,
                            onClick = onSleepTimerClick,
                        )
                        DrawerRow(
                            DrawerIcon.AudioFx,
                            stringResource(R.string.audio_fx),
                            onClick = onAudioFxClick,
                        )
                        DrawerRow(
                            DrawerIcon.IconSplash,
                            stringResource(R.string.app_icon_and_splash),
                            onClick = onIconAndSplashClick,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    DrawerBottomButton(
                        DrawerIcon.Theme,
                        // 抽屉只显示/切换浅↔深，跟随系统在设置主题页选。
                        stringResource(
                            if (LocalMusicColors.current.isDark) R.string.theme_mode_dark
                            else R.string.theme_mode_light
                        ),
                        onClick = onThemeClick,
                        modifier = Modifier.weight(1f),
                    )
                    DrawerBottomButton(
                        DrawerIcon.Settings,
                        stringResource(R.string.setting),
                        onClick = onSettingsClick,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun Chevron(color: Color) {
    BasicText(
        "›",
        style =
            TextStyle(
                color = color,
                fontSize = 18.sp,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
    )
}

@Composable
private fun DrawerRow(
    icon: DrawerIcon,
    label: String,
    subtitle: String? = null,
    trailing: String? = null,
    trailingColor: Color = Color.Unspecified,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DrawerIconView(icon, LocalMusicColors.current.textPrimary)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            BasicText(
                label,
                style =
                    TextStyle(
                        color = LocalMusicColors.current.textPrimary,
                        fontSize = 15.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                BasicText(
                    subtitle,
                    style =
                        TextStyle(
                            color = LocalMusicColors.current.textTertiary,
                            fontSize = 11.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            BasicText(
                trailing,
                style =
                    TextStyle(
                        color =
                            if (trailingColor == Color.Unspecified)
                                LocalMusicColors.current.textTertiary
                            else trailingColor,
                        fontSize = 12.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
            )
            Spacer(Modifier.width(4.dp))
        }
    }
}

@Composable
private fun DrawerBottomButton(
    icon: DrawerIcon,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(LocalMusicColors.current.surfaceCard)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DrawerIconView(icon, LocalMusicColors.current.textPrimary, iconSize = 18.dp)
        Spacer(Modifier.width(6.dp))
        BasicText(
            label,
            // 长文案（如 Follow system）自动缩字号，不截断成省略号。
            modifier = Modifier.weight(1f, fill = false),
            style =
                TextStyle(
                    color = LocalMusicColors.current.textPrimary,
                    fontSize = if (label.length > 6) 12.5.sp else 14.sp,
                    fontWeight = FontWeight.Medium,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 抽屉菜单图标：24 网格线条图标，描边 1.8/24 与详情页图标同重量。 */
@Composable
private fun DrawerIconView(
    icon: DrawerIcon,
    color: Color,
    iconSize: androidx.compose.ui.unit.Dp = 20.dp,
) {
    Canvas(Modifier.size(iconSize)) {
        val grid = iconGrid()
        fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float = IconStrokeUnits) =
            gridLine(grid, x1, y1, x2, y2, color, width)
        fun polyline(vararg points: Pair<Float, Float>, width: Float = IconStrokeUnits) =
            gridPolyline(grid, points.toList(), color, width)
        when (icon) {
            DrawerIcon.Timer -> {
                gridCircle(grid, 12f, 13.2f, 7.2f, color)
                polyline(12f to 9.2f, 12f to 13.2f, 15f to 14.8f)
                line(9.2f, 3.4f, 14.8f, 3.4f, width = 2f)
                line(12f, 3.4f, 12f, 6f)
            }
            DrawerIcon.AudioSource -> {
                // 声波/音源：竖条波形
                listOf(
                    5.5f to 3.5f,
                    9.8f to 6.5f,
                    14.2f to 5f,
                    18.5f to 2.8f,
                ).forEach { (x, half) -> line(x, 12f - half, x, 12f + half, width = 2.2f) }
            }
            DrawerIcon.AudioFx -> {
                listOf(7f to 15.5f, 12f to 8.5f, 17f to 13f).forEach { (x, knobY) ->
                    line(x, 4.5f, x, knobY - 2.8f)
                    line(x, knobY + 2.8f, x, 19.5f)
                    gridCircle(grid, x, knobY, 2.6f, color)
                }
            }
            DrawerIcon.IconSplash -> {
                gridRoundRect(grid, 4f, 5.5f, 16f, 13f, 2.5f, color)
                gridCircle(grid, 8.5f, 10f, 1.8f, color)
                polyline(
                    4.8f to 17.8f,
                    9.5f to 12.8f,
                    13f to 15.6f,
                    15.5f to 13.2f,
                    19.2f to 17.8f,
                )
            }
            DrawerIcon.Theme ->
                gridPath(grid, grid.moonPath(), color)
            DrawerIcon.Settings -> {
                gridCircle(grid, 12f, 12f, 3.1f, color)
                for (i in 0 until 8) {
                    val angle = Math.toRadians(i * 45.0)
                    line(
                        12f + (5.6f * kotlin.math.cos(angle)).toFloat(),
                        12f + (5.6f * kotlin.math.sin(angle)).toFloat(),
                        12f + (8.4f * kotlin.math.cos(angle)).toFloat(),
                        12f + (8.4f * kotlin.math.sin(angle)).toFloat(),
                        width = 2.3f,
                    )
                }
            }
        }
    }
}

/**
 * shell 层统一设置宿主：抽屉可直达根页或任一二级页（音效/图标启动图/主题），
 * 返回先回设置根页、再关闭设置回到打开前的页面。打开时主壳隐藏底栏与播放胶囊。
 */
@Composable
internal fun SettingsHost(
    visible: Boolean,
    secondaryPage: SettingsSecondaryPage?,
    onSecondaryPageChange: (SettingsSecondaryPage?) -> Unit,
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
    // 设置导航栈：根页为空栈，二级/三级页逐级入栈，返回逐级出栈
    // （如后台播放保护→播放与下载→设置根页），不再一律落回根页。
    // 直达二级页栈底即该页，出栈直接关闭回到打开前页面。
    var pageStack by remember { mutableStateOf<List<SettingsSecondaryPage>>(emptyList()) }
    // 深层页的父页：栈丢了也按父页返回（如后台播放保护→播放与下载），
    // 不一律落回设置根页。直达入口不套父页，返回直接回打开前页面。
    fun parentOf(page: SettingsSecondaryPage): SettingsSecondaryPage? =
        when (page) {
            SettingsSecondaryPage.Traffic,
            SettingsSecondaryPage.BackgroundProtection,
            SettingsSecondaryPage.MorePlayback,
            SettingsSecondaryPage.AudioFx,
            -> SettingsSecondaryPage.PlaybackDownload
            SettingsSecondaryPage.Theme,
            SettingsSecondaryPage.AppIconAndSplash,
            SettingsSecondaryPage.StatusBarLyrics,
            SettingsSecondaryPage.DesktopLyrics,
            -> SettingsSecondaryPage.General
            else -> null
        }
    LaunchedEffect(visible) {
        if (visible) {
            val entry = secondaryPage
            pageStack =
                when {
                    entry == null -> emptyList()
                    directSecondaryEntry -> listOf(entry)
                    else -> listOfNotNull(parentOf(entry), entry)
                }
        } else if (pageStack.isNotEmpty()) {
            delay(360)
            pageStack = emptyList()
            onSecondaryPageChange(null)
        }
    }
    fun navigate(page: SettingsSecondaryPage?) {
        if (page != null) {
            // 同页不重复入栈，避免返回要按两次。
            if (pageStack.lastOrNull() != page) {
                pageStack = pageStack + page
            }
            onSecondaryPageChange(page)
        } else if (pageStack.size > 1) {
            val newStack = pageStack.dropLast(1)
            pageStack = newStack
            onSecondaryPageChange(newStack.last())
        } else if (directSecondaryEntry) {
            onClose()
        } else {
            val parent = pageStack.lastOrNull()?.let(::parentOf)
            if (parent != null) {
                pageStack = listOf(parent)
                onSecondaryPageChange(parent)
            } else {
                pageStack = emptyList()
                onSecondaryPageChange(null)
            }
        }
    }
    SmartisanFullScreenTransition(visible = visible, modifier = modifier) {
        val titleHeight =
            WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
                dimensionResource(R.dimen.title_bar_height)
        Column(Modifier.fillMaxSize().background(LocalMusicColors.current.pageBackground)) {
            Box(Modifier.fillMaxWidth().height(titleHeight).zIndex(1f)) {
                SettingsTitleStack(
                    page = pageStack.lastOrNull(),
                    depth = pageStack.size,
                    onClose = onClose,
                    onBack = { navigate(null) },
                )
            }
            CompositionLocalProvider(LocalSmartisanTitleVisible provides false) {
                SettingsPage(
                    secondaryPage = pageStack.lastOrNull(),
                    secondaryDepth = pageStack.size,
                    onSecondaryPageChange = { navigate(it) },
                    active = visible,
                    playbackSettings = playbackSettings,
                    artistSettings = artistSettings,
                    themeMode = themeMode,
                    onClose = onClose,
                    onScratchEnabledChange = onScratchEnabledChange,
                    onHidePlayerAxisEnabledChange = onHidePlayerAxisEnabledChange,
                    onPopcornSoundEnabledChange = onPopcornSoundEnabledChange,
                    onAudioFxEnabledChange = onAudioFxEnabledChange,
                    onAudioFxPresetChange = onAudioFxPresetChange,
                    onAudioFxCustomGainDbPointsChange = onAudioFxCustomGainDbPointsChange,
                    onArtistSeparatorsChange = onArtistSeparatorsChange,
                    onThemeModeChange = onThemeModeChange,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            }
        }
    }
}
