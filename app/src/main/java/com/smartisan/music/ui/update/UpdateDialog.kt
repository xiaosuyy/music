package com.smartisan.music.ui.update

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.window.Dialog
import com.smartisan.music.data.update.AppUpdater
import com.smartisan.music.data.update.ReleaseInfo
import com.smartisan.music.data.update.UpdateSettingsStore
import com.smartisan.music.ui.theme.LocalMusicColors
import kotlinx.coroutines.launch

private sealed interface UpdatePhase {
    data object Idle : UpdatePhase
    data class Available(val release: ReleaseInfo) : UpdatePhase
    data class Downloading(val release: ReleaseInfo, val percent: Int) : UpdatePhase
    data class Failed(val release: ReleaseInfo, val message: String) : UpdatePhase
}

/**
 * 更新检查宿主：启动时自动检查（[autoCheckOnLaunch]），或由 [manualCheckSignal]
 * 递增触发手动检查。有新版弹更新说明弹窗；开启自动下载时启动检查直接下载。
 * 弹窗样式跟随深浅色语义色，与设置分组卡一致。
 */
@Composable
fun AppUpdateHost(
    autoCheckOnLaunch: Boolean = false,
    manualCheckSignal: Int = 0,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf<UpdatePhase>(UpdatePhase.Idle) }
    var checking by remember { mutableStateOf(false) }

    fun startDownload(release: ReleaseInfo) {
        phase = UpdatePhase.Downloading(release, 0)
        scope.launch {
            runCatching {
                AppUpdater.download(context, release) { percent ->
                    val current = phase
                    if (current is UpdatePhase.Downloading &&
                        current.release == release
                    ) {
                        phase = current.copy(percent = percent)
                    }
                }
            }.onSuccess { apk ->
                phase = UpdatePhase.Idle
                if (!AppUpdater.install(context, apk)) {
                    Toast.makeText(
                        context,
                        "请允许安装未知应用后，再点立即下载",
                        Toast.LENGTH_LONG,
                    ).show()
                    phase = UpdatePhase.Available(release)
                }
            }.onFailure { error ->
                phase = UpdatePhase.Failed(
                    release,
                    error.message?.takeIf { it.isNotBlank() } ?: "下载失败，请稍后重试",
                )
            }
        }
    }

    fun check(manual: Boolean) {
        if (checking || phase is UpdatePhase.Downloading) return
        checking = true
        if (manual) {
            Toast.makeText(context, "正在检查更新…", Toast.LENGTH_SHORT).show()
        }
        scope.launch {
            runCatching { AppUpdater.checkForUpdate(context) }
                .onSuccess { release ->
                    checking = false
                    when {
                        release == null -> if (manual) {
                            Toast.makeText(context, "已是最新版本", Toast.LENGTH_SHORT).show()
                        }
                        !manual && UpdateSettingsStore(context).autoDownload() ->
                            startDownload(release)
                        else -> phase = UpdatePhase.Available(release)
                    }
                }
                .onFailure {
                    checking = false
                    if (manual) {
                        Toast.makeText(
                            context,
                            "检查更新失败，请检查网络后重试",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
        }
    }

    LaunchedEffect(Unit) {
        if (autoCheckOnLaunch) check(manual = false)
    }
    LaunchedEffect(manualCheckSignal) {
        if (manualCheckSignal > 0) check(manual = true)
    }

    when (val current = phase) {
        UpdatePhase.Idle -> Unit
        is UpdatePhase.Available -> UpdateDialog(
            title = "发现新版本 ${current.release.versionName}",
            notes = current.release.notes,
            primaryText = "立即下载",
            onPrimary = { startDownload(current.release) },
            onLater = { phase = UpdatePhase.Idle },
        )
        is UpdatePhase.Downloading -> UpdateDialog(
            title = "正在下载 ${current.release.versionName}",
            notes = current.release.notes,
            percent = current.percent,
            primaryText = null,
            onPrimary = {},
            onLater = null,
        )
        is UpdatePhase.Failed -> UpdateDialog(
            title = "下载失败",
            notes = current.message,
            primaryText = "重新下载",
            onPrimary = { startDownload(current.release) },
            onLater = { phase = UpdatePhase.Idle },
        )
    }
}

@Composable
private fun UpdateDialog(
    title: String,
    notes: String,
    percent: Int? = null,
    primaryText: String?,
    onPrimary: () -> Unit,
    onLater: (() -> Unit)?,
) {
    val colors = LocalMusicColors.current
    Dialog(onDismissRequest = { onLater?.invoke() }) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(colors.surfaceCard)
                .padding(start = 22.dp, top = 22.dp, end = 22.dp, bottom = 16.dp),
        ) {
            BasicText(
                title,
                style = TextStyle(
                    color = colors.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            )
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                BasicText(
                    notes.ifBlank { "本次更新包含体验优化与问题修复。" },
                    style = TextStyle(
                        color = colors.listItemSecondLine,
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                )
            }
            if (percent != null) {
                Spacer(Modifier.height(18.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(colors.surfaceRaised),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(percent.coerceIn(0, 100) / 100f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(colors.playingRed),
                    )
                }
                Spacer(Modifier.height(8.dp))
                BasicText(
                    "已下载 $percent%，完成后将自动打开安装界面",
                    style = TextStyle(
                        color = colors.listItemSecondLine,
                        fontSize = 13.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                )
            }
            if (primaryText != null || onLater != null) {
                Spacer(Modifier.height(18.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(Modifier.weight(1f))
                    if (onLater != null) {
                        DialogTextButton("稍后", colors.textPrimary, filled = false, onLater)
                        Spacer(Modifier.width(10.dp))
                    }
                    if (primaryText != null) {
                        DialogTextButton(primaryText, colors.surfaceCard, filled = true, onPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogTextButton(
    text: String,
    textColor: androidx.compose.ui.graphics.Color,
    filled: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalMusicColors.current
    Box(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (filled) colors.playingRed else colors.surfaceRaised)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text,
            style = TextStyle(
                color = if (filled) androidx.compose.ui.graphics.Color.White else textColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
        )
    }
}
