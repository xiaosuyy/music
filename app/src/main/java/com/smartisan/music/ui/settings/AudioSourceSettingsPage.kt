package com.smartisan.music.ui.settings

import com.smartisan.music.data.readBytesCapped

import com.smartisan.music.ui.theme.LocalMusicColors

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.data.lx.LxHttpGuard
import com.smartisan.music.data.lx.LxScriptInfo
import com.smartisan.music.data.lx.LxScriptStore
import com.smartisan.music.data.settings.AudioSourceSettingsStore
import com.smartisan.music.data.settings.NativeQuality
import com.smartisan.music.ui.components.SmartisanTitleBar
import com.smartisan.music.ui.components.SmartisanTitleBarAction
import com.smartisan.music.ui.components.smartisanClick
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 音源设置页：原生音质、自动换源开关、LX 脚本导入（文件/链接）/启停/删除。
 * 抽屉「音源」与设置根页都直达这里。
 */
@Composable
internal fun AudioSourceSettingsPage(
    active: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val settingsStore = remember(context) { AudioSourceSettingsStore(context) }
    val scriptStore = remember(context) { LxScriptStore(context) }
    var settings by remember { mutableStateOf(settingsStore.current()) }
    var scripts by remember { mutableStateOf(scriptStore.list()) }
    var linkText by remember { mutableStateOf("") }
    var metingEndpointText by remember { mutableStateOf(settingsStore.current().metingEndpoint) }
    var metingAuthText by remember { mutableStateOf(settingsStore.current().metingAuth) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val linkBringIntoView = remember { BringIntoViewRequester() }
    val metingBringIntoView = remember { BringIntoViewRequester() }
    val authBringIntoView = remember { BringIntoViewRequester() }
    fun scrollFieldIntoView(requester: BringIntoViewRequester) {
        scope.launch {
            // 等键盘动画与 imePadding 布局稳定后再滚，避免滚到键盘后面。
            delay(280)
            requester.bringIntoView()
        }
    }

    fun refresh() {
        settings = settingsStore.current()
        scripts = scriptStore.list()
    }

    fun importSource(source: String) {
        scope.launch {
            busy = true
            val result =
                withContext(Dispatchers.IO) {
                    runCatching {
                        val info = scriptStore.import(source)
                        // 导入即启用（与 LX 习惯一致），用户可再停用。
                        settingsStore.setEnabledScriptId(info.id)
                        info
                    }
                }
            busy = false
            result
                .onSuccess {
                    Toast.makeText(context, "已导入并启用：${it.displayName}", Toast.LENGTH_SHORT).show()
                    refresh()
                }
                .onFailure {
                    Toast.makeText(context, "导入失败：${it.message}", Toast.LENGTH_LONG).show()
                }
        }
    }

    val pickScript =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                busy = true
                val text =
                    withContext(Dispatchers.IO) {
                        runCatching {
                                context.contentResolver.openInputStream(uri)?.use { input ->
                                    val bytes =
                                        input.readBytesCapped(LxScriptStore.MaxScriptChars)
                                            ?: throw IllegalStateException("脚本过大")
                                    bytes.toString(Charsets.UTF_8)
                                }
                            }
                            .getOrNull()
                    }
                busy = false
                if (text.isNullOrBlank()) {
                    Toast.makeText(context, "读取脚本失败", Toast.LENGTH_SHORT).show()
                } else {
                    importSource(text)
                }
            }
        }

    Column(modifier.fillMaxSize().background(settingsPageBackground())) {
        if (!active) return@Column
        SmartisanTitleBar(
            title = stringResource(R.string.audio_source),
            showShadow = false,
            backgroundColor = settingsPageBackground(),
            navigationIcon =
                SmartisanTitleBarAction(
                    R.drawable.standard_icon_back_selector,
                    stringResource(R.string.back),
                    onClose,
                ),
        )
        Column(
            Modifier.fillMaxWidth()
                .weight(1f)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            SectionTitle("原生音质（网易云）")
            Card {
                NativeQuality.entries.forEachIndexed { index, quality ->
                    ChoiceRow(
                        title = quality.label,
                        subtitle =
                            when (quality) {
                                NativeQuality.Standard -> "standard · 128k"
                                NativeQuality.Exhigh -> "exhigh · 320k"
                                NativeQuality.Lossless -> "lossless · FLAC（需会员权限）"
                            },
                        selected = settings.quality == quality,
                        showDivider = index < NativeQuality.entries.lastIndex,
                    ) {
                        settingsStore.setQuality(quality)
                        refresh()
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            SectionTitle("LX 自定义音源脚本")
            Card {
                if (scripts.isEmpty()) {
                    BasicText(
                        "未导入脚本。导入洛雪（LX）自定义音源 .js 后，无版权/试听歌曲可自动兜底。",
                        Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        style = rowSubtitleStyle(),
                    )
                } else {
                    scripts.forEachIndexed { index, info ->
                        ScriptRow(
                            info = info,
                            enabled = settings.enabledScriptId == info.id,
                            showDivider = index < scripts.lastIndex,
                            onToggle = { enable ->
                                settingsStore.setEnabledScriptId(if (enable) info.id else null)
                                refresh()
                            },
                            onDelete = {
                                if (settings.enabledScriptId == info.id) {
                                    settingsStore.setEnabledScriptId(null)
                                }
                                scriptStore.delete(info.id)
                                refresh()
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionButton(
                    text = if (busy) "处理中…" else "从文件导入",
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                ) {
                    pickScript.launch("*/*")
                }
            }
            Spacer(Modifier.height(12.dp))
            Card {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    BasicText("粘贴脚本链接下载", style = rowTitleStyle())
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(LocalMusicColors.current.surfaceRaised)
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                    ) {
                        if (linkText.isEmpty()) {
                            BasicText(
                                "https://…/source.js",
                                style = rowSubtitleStyle(),
                            )
                        }
                        BasicTextField(
                            value = linkText,
                            onValueChange = { linkText = it },
                            singleLine = true,
                            textStyle = rowTitleStyle(),
                            cursorBrush = SolidColor(LocalMusicColors.current.playingRed),
                            modifier =
                                Modifier.fillMaxWidth()
                                    .bringIntoViewRequester(linkBringIntoView)
                                    .onFocusChanged {
                                        if (it.isFocused) scrollFieldIntoView(linkBringIntoView)
                                    },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    ActionButton(
                        text = if (busy) "下载中…" else "下载并导入",
                        enabled = !busy && linkText.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val url = linkText.trim()
                        scope.launch {
                            busy = true
                            val text =
                                withContext(Dispatchers.IO) {
                                    runCatching { downloadScript(url) }.getOrNull()
                                }
                            busy = false
                            if (text.isNullOrBlank()) {
                                Toast.makeText(context, "下载失败，请检查链接", Toast.LENGTH_SHORT)
                                    .show()
                            } else {
                                linkText = ""
                                importSource(text)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            SectionTitle("Meting API 音源")
            Card {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            BasicText("启用 Meting 兜底", style = rowTitleStyle())
                            BasicText(
                                "填你的 Meting 服务地址，原生无版权/试听时用它解析播放地址（与 Lyra 同款）。",
                                style = rowSubtitleStyle(),
                            )
                        }
                        Switch(
                            colors = SwitchDefaults.colors(
                                checkedTrackColor = LocalMusicColors.current.playingRed,
                                checkedThumbColor = Color.White,
                                uncheckedTrackColor = LocalMusicColors.current.surfaceRaised,
                            ),
                            checked = settings.metingEnabled,
                            onCheckedChange = { enabled ->
                                settingsStore.setMetingEnabled(enabled)
                                refresh()
                            },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    BasicText("服务地址", style = rowSubtitleStyle())
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(LocalMusicColors.current.surfaceRaised)
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                    ) {
                        if (metingEndpointText.isEmpty()) {
                            BasicText("https://…/api.php 或自建 Meting 地址", style = rowSubtitleStyle())
                        }
                        BasicTextField(
                            value = metingEndpointText,
                            onValueChange = { metingEndpointText = it },
                            singleLine = true,
                            textStyle = rowTitleStyle(),
                            cursorBrush = SolidColor(LocalMusicColors.current.playingRed),
                            modifier =
                                Modifier.fillMaxWidth()
                                    .bringIntoViewRequester(metingBringIntoView)
                                    .onFocusChanged {
                                        if (it.isFocused) scrollFieldIntoView(metingBringIntoView)
                                    },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    BasicText("鉴权 auth（可选）", style = rowSubtitleStyle())
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(LocalMusicColors.current.surfaceRaised)
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                    ) {
                        if (metingAuthText.isEmpty()) {
                            BasicText("服务端要求时再填", style = rowSubtitleStyle())
                        }
                        BasicTextField(
                            value = metingAuthText,
                            onValueChange = { metingAuthText = it },
                            singleLine = true,
                            textStyle = rowTitleStyle(),
                            cursorBrush = SolidColor(LocalMusicColors.current.playingRed),
                            modifier =
                                Modifier.fillMaxWidth()
                                    .bringIntoViewRequester(authBringIntoView)
                                    .onFocusChanged {
                                        if (it.isFocused) scrollFieldIntoView(authBringIntoView)
                                    },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    ActionButton(
                        text = "保存 Meting 设置",
                        enabled = true,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        settingsStore.setMetingEndpoint(metingEndpointText)
                        settingsStore.setMetingAuth(metingAuthText)
                        if (metingEndpointText.isNotBlank()) settingsStore.setMetingEnabled(true)
                        refresh()
                        Toast.makeText(context, "Meting 设置已保存", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            BasicText(
                "脚本在本机隔离运行：只能访问公网 http/https，不能读文件或系统信息；" +
                    "脚本崩溃/超时不会影响本地播放。解析顺序：本地 → 官方完整音乐 → Meting → LX 脚本。",
                style = rowSubtitleStyle(),
            )
            Spacer(Modifier.height(28.dp))
        }
    }
}

private fun downloadScript(url: String): String {
    require(LxHttpGuard.isAllowedUrl(url)) { "链接不是公网 http/https 地址" }
    var current = url
    repeat(6) {
        val connection = URL(current).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 12_000
            connection.readTimeout = 12_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0 Safari/537.36",
            )
            val status = connection.responseCode
            if (status in 301..308 && status != 304) {
                val location = connection.getHeaderField("Location")
                    ?: throw IllegalStateException("重定向无地址")
                current = URL(URL(current), location).toString()
                require(LxHttpGuard.isAllowedUrl(current)) { "重定向到非公网地址" }
                return@repeat
            }
            require(status in 200..299) { "HTTP $status" }
            val bytes = connection.inputStream.use {
                it.readBytesCapped(LxScriptStore.MaxScriptChars)
            } ?: throw IllegalStateException("脚本过大")
            return bytes.toString(Charsets.UTF_8)
        } finally {
            connection.disconnect()
        }
    }
    throw IllegalStateException("重定向过多")
}

@Composable
private fun SectionTitle(text: String) {
    BasicText(
        text,
        Modifier.padding(start = 4.dp, bottom = 8.dp),
        style =
            TextStyle(
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = LocalMusicColors.current.textTertiary,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
    )
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(LocalMusicColors.current.surfaceCard)
    ) {
        content()
    }
}

@Composable
private fun rowTitleStyle(): TextStyle =
    TextStyle(
        fontSize = 16.sp,
        color = LocalMusicColors.current.textPrimary,
        platformStyle = PlatformTextStyle(includeFontPadding = true),
    )

@Composable
private fun rowSubtitleStyle(): TextStyle =
    TextStyle(
        fontSize = 13.sp,
        color = LocalMusicColors.current.textTertiary,
        platformStyle = PlatformTextStyle(includeFontPadding = true),
    )

@Composable
private fun ChoiceRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    Column {
        Row(
            Modifier.fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.RadioButton,
                    onClick = smartisanClick(onClick),
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                BasicText(title, style = rowTitleStyle())
                BasicText(subtitle, style = rowSubtitleStyle())
            }
            if (selected) {
                BasicText(
                    "✓",
                    style =
                        TextStyle(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = LocalMusicColors.current.playingRed,
                        ),
                )
            }
        }
        if (showDivider) Divider()
    }
}

@Composable
private fun ScriptRow(
    info: LxScriptInfo,
    enabled: Boolean,
    showDivider: Boolean,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                BasicText(
                    info.displayName,
                    style = rowTitleStyle(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta =
                    listOfNotNull(
                            info.metadata.version?.let { "v$it" },
                            info.metadata.author,
                            if (enabled) "已启用" else "未启用",
                        )
                        .joinToString(" · ")
                BasicText(meta, style = rowSubtitleStyle(), maxLines = 1)
            }
            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = LocalMusicColors.current.playingRed,
                    checkedThumbColor = Color.White,
                    uncheckedTrackColor = LocalMusicColors.current.surfaceRaised,
                ),
            )
            BasicText(
                stringResource(R.string.delete),
                Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = smartisanClick(onDelete),
                    )
                    .padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                style =
                    TextStyle(
                        fontSize = 14.sp,
                        color = LocalMusicColors.current.playingRed,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
            )
        }
        if (showDivider) Divider()
    }
}

@Composable
private fun Divider() {
    Box(
        Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(1.dp)
            .background(LocalMusicColors.current.dividerSoft)
    )
}

@Composable
private fun ActionButton(
    text: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (enabled) {
                    LocalMusicColors.current.playingRed
                } else {
                    LocalMusicColors.current.surfaceRaised
                }
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text,
            style =
                TextStyle(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color =
                        if (enabled) {
                            androidx.compose.ui.graphics.Color.White
                        } else {
                            LocalMusicColors.current.textTertiary
                        },
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
        )
    }
}
