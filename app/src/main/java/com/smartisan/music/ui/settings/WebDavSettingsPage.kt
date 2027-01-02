package com.smartisan.music.ui.settings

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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.data.webdav.WebDavClient
import com.smartisan.music.data.webdav.WebDavConfig
import com.smartisan.music.data.webdav.WebDavStore
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.theme.LocalMusicColors
import kotlinx.coroutines.launch

/** 网盘音乐登录：WebDAV 地址/账号/密码/根目录，保存后测试连接。密码加密存本机。 */
@Composable
internal fun WebDavSettingsPage(
    active: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val existing = remember { WebDavStore.load(context) }
    var server by remember { mutableStateOf(existing?.serverUrl.orEmpty()) }
    var username by remember { mutableStateOf(existing?.username.orEmpty()) }
    var password by remember { mutableStateOf(existing?.password.orEmpty()) }
    var rootPath by remember { mutableStateOf(existing?.rootPath.orEmpty()) }
    var status by remember {
        mutableStateOf(
            if (existing != null) "已保存，点保存并测试连接可重新验证" else "",
        )
    }
    var testing by remember { mutableStateOf(false) }

    SettingsScaffold(active, "网盘音乐登录", onClose, modifier) {
        SettingsGap()
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(LocalMusicColors.current.surfaceCard)
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            BasicText(
                "挂载自己的 WebDAV 网盘，歌曲在「我的-网盘-自定义」里浏览播放。密码加密保存在本机。",
                style = settingsTextStyle(summary = true),
            )
            Spacer(Modifier.height(14.dp))
            WebDavField("服务器地址", server, "如 https://www.now61.com/dav") { server = it }
            WebDavField("账号", username, "网盘账号（邮箱）") { username = it }
            WebDavField("密码", password, "WebDAV 专用密码", isPassword = true) {
                password = it
            }
            WebDavField("根目录（可选）", rootPath, "如 music，留空为网盘根目录") {
                rootPath = it
            }
            if (status.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                BasicText(
                    status,
                    style = TextStyle(
                        color = LocalMusicColors.current.textTertiary,
                        fontSize = 13.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                )
            }
        }
        SettingsGap()
        Box(
            Modifier
                .fillMaxWidth()
                .height(50.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(LocalMusicColors.current.playingRed)
                .clickable(
                    remember { MutableInteractionSource() },
                    null,
                    enabled = !testing,
                    onClick = smartisanClick {
                        val config = WebDavConfig(server, username, password, rootPath)
                        if (!config.configured) {
                            status = "请填写服务器地址和账号"
                            return@smartisanClick
                        }
                        testing = true
                        status = "正在测试连接…"
                        scope.launch {
                            WebDavClient.testConnection(config)
                                .onSuccess { listing ->
                                    WebDavStore.save(context, config)
                                    val songs = listing.entries.count { it.isAudio }
                                    val folders = listing.entries.count { it.isDirectory }
                                    status = "连接成功并已保存：根目录 $folders 个文件夹、" +
                                        "$songs 首歌曲。到「我的-网盘-自定义」查看"
                                }
                                .onFailure {
                                    status = "连接失败：" + (it.message ?: "未知错误") +
                                        "（未保存）"
                                }
                            testing = false
                        }
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                if (testing) "测试中…" else "保存并测试连接",
                style = TextStyle(
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            )
        }
        if (existing != null) {
            SettingsGap()
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(LocalMusicColors.current.surfaceCard)
                    .clickable(
                        remember { MutableInteractionSource() },
                        null,
                        onClick = smartisanClick {
                            WebDavStore.clear(context)
                            server = ""; username = ""; password = ""; rootPath = ""
                            status = "已清除网盘登录"
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    "清除网盘登录",
                    style = TextStyle(
                        color = LocalMusicColors.current.playingRed,
                        fontSize = 16.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                )
            }
        }
        SettingsGap()
    }
}

@Composable
private fun WebDavField(
    label: String,
    value: String,
    hint: String,
    isPassword: Boolean = false,
    onChange: (String) -> Unit,
) {
    Column(Modifier.padding(bottom = 12.dp)) {
        BasicText(label, style = settingsTextStyle(summary = true))
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(LocalMusicColors.current.textPrimary.copy(alpha = 0.06f))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            if (value.isEmpty()) {
                BasicText(
                    hint,
                    style = TextStyle(
                        color = LocalMusicColors.current.textTertiary,
                        fontSize = 15.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                visualTransformation = if (isPassword) {
                    PasswordVisualTransformation()
                } else {
                    VisualTransformation.None
                },
                textStyle = TextStyle(
                    color = LocalMusicColors.current.textPrimary,
                    fontSize = 15.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                cursorBrush = SolidColor(LocalMusicColors.current.playingRed),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
