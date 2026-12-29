package com.smartisan.music.ui.online

import com.smartisan.music.ui.theme.LocalMusicColors

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.data.online.NeteasePlaylist
import com.smartisan.music.data.online.NeteaseRecordEntry
import com.smartisan.music.data.online.NeteaseRepository
import com.smartisan.music.data.online.NeteaseSong
import com.smartisan.music.data.settings.MineHomePrefsStore
import com.smartisan.music.ui.components.SheetPlayAllRow
import com.smartisan.music.ui.components.SmartisanModal
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.songs.SongPlaybackState
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 「我的」歌单列表底部三行（对照参考图）：听歌排行 / 新建歌单 / 导入外部歌单，
 * 行样式与歌单行统一（48dp 圆角 6 方块、名 14sp、副 11sp），颜色全走
 * 深浅两版色板。未登录时点击走登录引导，不显示假计数。
 */

@Composable
internal fun MineRecordRow(
    loggedIn: Boolean,
    listenSongs: Long?,
    pinned: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
) {
    MineFooterRow(
        title = "听歌排行",
        subtitle = when {
            !loggedIn -> "登录后查看累计听歌与排行"
            listenSongs != null -> "累计听歌" + listenSongs + "首"
            else -> "最近一周与全部排行"
        },
        onClick = onClick,
        leading = { MineRecordCover() },
        trailing = if (loggedIn) {
            {
                OnlineText(
                    text = if (pinned) "不置顶" else "置顶",
                    size = 12,
                    color = LocalMusicColors.current.textTertiary,
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = smartisanClick(onTogglePin),
                        )
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                )
            }
        } else {
            null
        },
    )
}

@Composable
internal fun MineCreatePlaylistRow(onClick: () -> Unit) {
    MineFooterRow(
        title = "新建歌单",
        subtitle = null,
        badge = "NEW",
        onClick = onClick,
        leading = { MineFooterIconSquare(MineFooterGlyph.Plus) },
    )
}

@Composable
internal fun MineImportPlaylistRow(onClick: () -> Unit) {
    MineFooterRow(
        title = "导入外部歌单",
        subtitle = "链接 / 文字 / 图片 / 本地文件，导入为自建歌单",
        onClick = onClick,
        leading = { MineFooterIconSquare(MineFooterGlyph.Import) },
    )
}

@Composable
internal fun MineFooterRow(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
    badge: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OnlineText(
                    text = title,
                    size = 14,
                    color = LocalMusicColors.current.textEmphasis,
                )
                if (badge != null) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(LocalMusicColors.current.playingRed)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    ) {
                        OnlineText(
                            text = badge,
                            size = 9,
                            weight = FontWeight.Bold,
                            color = Color.White,
                        )
                    }
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                OnlineText(
                    text = subtitle,
                    size = 11,
                    color = LocalMusicColors.current.textTertiary,
                )
            }
        }
        trailing?.invoke()
    }
}

/** 听歌排行封面占位：深蓝灰渐变方块 + 白色柱状图（对照参考图封面语义）。 */
@Composable
internal fun MineRecordCover() {
    Box(
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(
                Brush.verticalGradient(listOf(Color(0xFF3B4257), Color(0xFF1E222E))),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(24.dp)) {
            val barWidth = size.width * 0.14f
            val gap = size.width * 0.13f
            val heights = listOf(0.42f, 0.78f, 0.58f)
            var x = (size.width - (barWidth * 3 + gap * 2)) / 2f
            heights.forEach { fraction ->
                val barHeight = size.height * fraction
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(x, size.height - barHeight),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                )
                x += barWidth + gap
            }
        }
    }
}

private enum class MineFooterGlyph { Plus, Import }

/** 新建/导入图标方块：浅灰底（深色版 surface_raised）+ 灰色细线图标。 */
@Composable
private fun MineFooterIconSquare(glyph: MineFooterGlyph) {
    val iconColor = LocalMusicColors.current.textTertiary
    Box(
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(LocalMusicColors.current.surfaceRaised),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(22.dp)) {
            val w = size.width
            val h = size.height
            val stroke = w * 0.07f
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
                drawLine(
                    iconColor,
                    Offset(w * x1, h * y1),
                    Offset(w * x2, h * y2),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
            when (glyph) {
                MineFooterGlyph.Plus -> {
                    line(0.5f, 0.18f, 0.5f, 0.82f)
                    line(0.18f, 0.5f, 0.82f, 0.5f)
                }
                MineFooterGlyph.Import -> {
                    // 方框缺口 + 箭头指向框内（对照参考图导入图标语义）。
                    val path = Path().apply {
                        moveTo(w * 0.82f, h * 0.34f)
                        lineTo(w * 0.82f, h * 0.82f)
                        lineTo(w * 0.18f, h * 0.82f)
                        lineTo(w * 0.18f, h * 0.18f)
                        lineTo(w * 0.56f, h * 0.18f)
                    }
                    drawPath(
                        path,
                        iconColor,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                    line(0.86f, 0.14f, 0.48f, 0.52f)
                    line(0.86f, 0.14f, 0.62f, 0.14f)
                    line(0.86f, 0.14f, 0.86f, 0.38f)
                }
            }
        }
    }
}

/**
 * 歌单行右侧三点更多弹层：只放真实项——置顶/取消置顶（本地排序）、分享、
 * 自建歌单的重命名/删除、收藏歌单的取消收藏。回调为 null 的项不显示。
 */
@Composable
internal fun MinePlaylistMoreSheet(
    playlist: NeteasePlaylist,
    pinned: Boolean,
    onDismiss: () -> Unit,
    onTogglePin: () -> Unit,
    onRename: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onUnsubscribe: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    SmartisanModal(onDismiss = onDismiss, modifier = Modifier.fillMaxWidth(), bottom = true) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(LocalMusicColors.current.surfaceCard)
                .navigationBarsPadding()
                .padding(bottom = 8.dp),
        ) {
            Box(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(width = 32.dp, height = 3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(LocalMusicColors.current.dividerSoft),
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NeteaseCover(
                    url = playlist.coverUrl,
                    modifier = Modifier.size(40.dp),
                    cornerRadius = 4.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    OnlineText(
                        text = playlist.name,
                        size = 14,
                        weight = FontWeight.Medium,
                        color = LocalMusicColors.current.textEmphasis,
                    )
                    Spacer(Modifier.height(2.dp))
                    OnlineText(
                        text = "歌单 · " + playlist.trackCount + "首" +
                            if (playlist.creatorName.isNotBlank()) {
                                " · " + playlist.creatorName
                            } else {
                                ""
                            },
                        size = 11,
                        color = LocalMusicColors.current.textTertiary,
                    )
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(LocalMusicColors.current.dividerSoft.copy(alpha = 0.5f)),
            )
            MineSheetAction(if (pinned) "取消置顶" else "置顶") {
                onDismiss()
                onTogglePin()
            }
            MineSheetAction("分享") {
                onDismiss()
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(
                        Intent.EXTRA_TEXT,
                        playlist.name +
                            "\nhttps://music.163.com/playlist?id=" + playlist.id,
                    )
                }
                runCatching {
                    context.startActivity(Intent.createChooser(intent, "分享"))
                }.onFailure { showOnlineToast(context, "没有可用的分享应用") }
            }
            if (onRename != null) {
                MineSheetAction("重命名") {
                    onDismiss()
                    onRename()
                }
            }
            if (onUnsubscribe != null) {
                MineSheetAction("取消收藏") {
                    onDismiss()
                    onUnsubscribe()
                }
            }
            if (onDelete != null) {
                MineSheetAction(
                    "删除歌单",
                    color = LocalMusicColors.current.playingRed,
                ) {
                    onDismiss()
                    onDelete()
                }
            }
        }
    }
}

@Composable
private fun MineSheetAction(
    label: String,
    color: Color = LocalMusicColors.current.textPrimary,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OnlineText(text = label, size = 14, color = color)
    }
}

/**
 * 导入外部歌单：四种方法——链接（网易歌单链接/ID）、文字（粘贴
 * 「歌名 - 歌手」列表逐行匹配）、图片（截图 OCR 识别歌名）、
 * 本地（txt/m3u/csv 文件）。深浅色全走 LocalMusicColors。
 */
@Composable
internal fun MineImportPlaylistDialog(
    importing: Boolean,
    onDismiss: () -> Unit,
    onImport: (String) -> Unit,
    onImportLines: (String, List<String>) -> Unit = { _, _ -> },
    onImportImage: (String, android.net.Uri) -> Unit = { _, _ -> },
    onImportFile: (android.net.Uri) -> Unit = {},
) {
    var tab by remember { mutableStateOf(0) }
    var linkText by remember { mutableStateOf("") }
    var linesText by remember { mutableStateOf("") }
    var playlistName by remember { mutableStateOf("") }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val colors = LocalMusicColors.current
    val pickImage = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null && !importing) onImportImage(playlistName, uri)
    }
    val pickFile = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null && !importing) onImportFile(uri)
    }
    SmartisanModal(
        onDismiss = { if (!importing) onDismiss() },
        modifier = Modifier.fillMaxWidth(),
        bottom = true,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(colors.surfaceCard)
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 16.dp),
        ) {
            OnlineText(
                text = "导入外部歌单",
                size = 15,
                weight = FontWeight.Bold,
                color = colors.textEmphasis,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceRaised)
                    .padding(4.dp),
            ) {
                listOf("链接", "文字", "图片", "本地").forEachIndexed { index, label ->
                    val selected = tab == index
                    Box(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) colors.playingRed else Color.Transparent)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                                onClick = smartisanClick { if (!importing) tab = index },
                            )
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        OnlineText(
                            text = label,
                            size = 13,
                            weight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) Color.White else colors.textTertiary,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            when (tab) {
                0 -> {
                    OnlineText(
                        text = "粘贴网易云歌单链接或歌单ID，将新建同名自建歌单并加入其中歌曲",
                        size = 12,
                        lineHeight = 16,
                        maxLines = 2,
                        color = colors.textTertiary,
                    )
                    Spacer(Modifier.height(10.dp))
                    ImportTextField(
                        value = linkText,
                        onValueChange = { linkText = it },
                        placeholder = "https://music.163.com/playlist?id=…",
                        maxLines = 3,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OnlineText(
                            text = "粘贴剪贴板",
                            size = 13,
                            color = colors.panelActionText,
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = smartisanClick {
                                        val pasted = clipboard.getText()?.text.orEmpty()
                                        if (pasted.isBlank()) {
                                            showOnlineToast(context, "剪贴板里没有文字")
                                        } else {
                                            linkText = pasted
                                        }
                                    },
                                )
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                        )
                        Spacer(Modifier.weight(1f))
                        ImportActionButtons(
                            importing = importing,
                            enabled = linkText.isNotBlank(),
                            onCancel = onDismiss,
                        ) { onImport(linkText) }
                    }
                }
                1 -> {
                    ImportTextField(
                        value = playlistName,
                        onValueChange = { playlistName = it },
                        placeholder = "歌单名称（可不填）",
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(10.dp))
                    ImportTextField(
                        value = linesText,
                        onValueChange = { linesText = it },
                        placeholder = "每行一首，如：\n心墙 - 郭静\n葡萄成熟时 - 陈奕迅",
                        maxLines = 8,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OnlineText(
                            text = "粘贴剪贴板",
                            size = 13,
                            color = colors.panelActionText,
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = smartisanClick {
                                        val pasted = clipboard.getText()?.text.orEmpty()
                                        if (pasted.isBlank()) {
                                            showOnlineToast(context, "剪贴板里没有文字")
                                        } else {
                                            linesText = pasted
                                        }
                                    },
                                )
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                        )
                        Spacer(Modifier.weight(1f))
                        ImportActionButtons(
                            importing = importing,
                            enabled = linesText.isNotBlank(),
                            onCancel = onDismiss,
                        ) {
                            onImportLines(
                                playlistName,
                                linesText.lines().map { it.trim() }
                                    .filter { it.isNotBlank() },
                            )
                        }
                    }
                }
                2 -> {
                    OnlineText(
                        text = "选择歌单截图，识别图片中的歌名并逐首匹配导入",
                        size = 12,
                        lineHeight = 16,
                        maxLines = 2,
                        color = colors.textTertiary,
                    )
                    Spacer(Modifier.height(10.dp))
                    ImportTextField(
                        value = playlistName,
                        onValueChange = { playlistName = it },
                        placeholder = "歌单名称（可不填）",
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(12.dp))
                    ImportPickButton(
                        label = if (importing) "识别导入中…" else "选择图片",
                        enabled = !importing,
                    ) { pickImage.launch("image/*") }
                    Spacer(Modifier.height(8.dp))
                    Row {
                        Spacer(Modifier.weight(1f))
                        OnlineText(
                            text = "取消",
                            size = 13,
                            color = colors.textTertiary,
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = smartisanClick { if (!importing) onDismiss() },
                                )
                                .padding(vertical = 8.dp, horizontal = 12.dp),
                        )
                    }
                }
                else -> {
                    OnlineText(
                        text = "选择本地 txt / m3u / m3u8 / csv 歌单文件，按歌名逐首匹配导入",
                        size = 12,
                        lineHeight = 16,
                        maxLines = 2,
                        color = colors.textTertiary,
                    )
                    Spacer(Modifier.height(12.dp))
                    ImportPickButton(
                        label = if (importing) "导入中…" else "选择文件",
                        enabled = !importing,
                    ) {
                        pickFile.launch(
                            arrayOf("text/*", "audio/x-mpegurl", "application/octet-stream"),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row {
                        Spacer(Modifier.weight(1f))
                        OnlineText(
                            text = "取消",
                            size = 13,
                            color = colors.textTertiary,
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = smartisanClick { if (!importing) onDismiss() },
                                )
                                .padding(vertical = 8.dp, horizontal = 12.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    maxLines: Int,
) {
    val colors = LocalMusicColors.current
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surfaceRaised)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        if (value.isEmpty()) {
            OnlineText(
                text = placeholder,
                size = 13,
                lineHeight = 18,
                maxLines = maxLines,
                color = colors.textPlaceholder,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = maxLines == 1,
            maxLines = maxLines,
            textStyle = TextStyle(color = colors.textEmphasis, fontSize = 13.sp),
            cursorBrush = SolidColor(colors.playingRed),
        )
    }
}

@Composable
private fun ImportActionButtons(
    importing: Boolean,
    enabled: Boolean,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = LocalMusicColors.current
    OnlineText(
        text = "取消",
        size = 13,
        color = colors.textTertiary,
        modifier = Modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick { if (!importing) onCancel() },
            )
            .padding(vertical = 8.dp, horizontal = 12.dp),
    )
    val importEnabled = enabled && !importing
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (importEnabled) colors.playingRed else colors.surfaceRaised)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                enabled = importEnabled,
                onClick = smartisanClick(onConfirm),
            )
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) {
        OnlineText(
            text = if (importing) "导入中…" else "导入",
            size = 13,
            weight = FontWeight.Bold,
            color = if (importEnabled) Color.White else colors.textTertiary,
        )
    }
}

@Composable
private fun ImportPickButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = LocalMusicColors.current
    Box(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (enabled) colors.playingRed else colors.surfaceRaised)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                enabled = enabled,
                onClick = smartisanClick(onClick),
            )
            .padding(vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        OnlineText(
            text = label,
            size = 14,
            weight = FontWeight.Bold,
            color = if (enabled) Color.White else colors.textTertiary,
        )
    }
}

/**
 * 听歌排行页：最近一周 / 全部排行双 tab，数据来自 play/record 真实列表，
 * 行复用歌曲列表页的 OnlineDetailTrackRow（名次 + 播放次数副标题），可整列播放。
 */
@Composable
internal fun ListenRecordPage(
    likedIds: Set<Long>,
    playbackState: SongPlaybackState,
    loggedIn: Boolean,
    onLogin: () -> Unit,
    onPlay: (List<NeteaseSong>, Int) -> Unit,
    onTrackMore: (NeteaseSong) -> Unit,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var weekly by remember { mutableStateOf(true) }
    var entries by remember { mutableStateOf<List<NeteaseRecordEntry>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }

    LaunchedEffect(weekly, reloadKey, loggedIn) {
        if (!loggedIn) {
            entries = null
            error = null
            return@LaunchedEffect
        }
        entries = null
        error = null
        NeteaseRepository.userRecord(weekly)
            .onSuccess { entries = it }
            .onFailure {
                error = it.message ?: "听歌排行加载失败"
                entries = emptyList()
            }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(true to "最近一周", false to "全部排行").forEachIndexed { index, (isWeekly, label) ->
                if (index > 0) Spacer(Modifier.width(24.dp))
                Column(
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Tab,
                        onClick = smartisanClick { weekly = isWeekly },
                    ),
                ) {
                    OnlineText(
                        text = label,
                        size = 14,
                        weight = if (weekly == isWeekly) {
                            FontWeight.Bold
                        } else {
                            FontWeight.Normal
                        },
                        color = if (weekly == isWeekly) {
                            LocalMusicColors.current.textEmphasis
                        } else {
                            LocalMusicColors.current.textTertiary
                        },
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        Modifier
                            .width(28.dp)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                if (weekly == isWeekly) {
                                    LocalMusicColors.current.textEmphasis
                                } else {
                                    Color.Transparent
                                },
                            ),
                    )
                }
            }
        }
        when {
            !loggedIn -> OnlineStatusMessage(
                text = "登录后查看听歌排行",
                actionLabel = "登录",
                onAction = onLogin,
            )
            error != null -> OnlineStatusMessage(
                text = error ?: "",
                actionLabel = "重试",
                onAction = { reloadKey += 1 },
            )
            entries == null -> OnlineStatusMessage(text = "正在加载听歌排行…")
            entries!!.isEmpty() -> OnlineStatusMessage(
                text = if (weekly) {
                    "最近一周还没有听歌记录"
                } else {
                    "还没有听歌记录"
                },
            )
            else -> {
                val list = entries!!
                val songs = list.map { it.song }
                val currentIndex = songs.indexOfFirst {
                    playbackState.mediaId == onlineMediaId(it.id)
                }
                Box(Modifier.fillMaxSize()) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    item(key = "play-all") {
                        SheetPlayAllRow(
                            title = "播放全部",
                            meta = songs.size.toString() + "首",
                            enabled = songs.isNotEmpty(),
                            onPlayAll = { onPlay(songs, 0) },
                        )
                    }
                    itemsIndexed(
                        list,
                        key = { index, entry -> "record-" + entry.song.id + "-" + index },
                    ) { index, entry ->
                        OnlineDetailTrackRow(
                            song = entry.song,
                            playing = playbackState.mediaId == onlineMediaId(entry.song.id),
                            liked = entry.song.id in likedIds,
                            rank = index + 1,
                            subtitleOverride = buildList {
                                if (entry.song.artistText.isNotBlank()) {
                                    add(entry.song.artistText)
                                }
                                if (entry.playCount > 0) {
                                    add("播放" + entry.playCount + "次")
                                }
                            }.joinToString(" · ").ifBlank { "未知歌手" },
                            onClick = { onPlay(songs, index) },
                            onMoreClick = { onTrackMore(entry.song) },
                        )
                    }
                    item(key = "bottom") { Spacer(Modifier.height(96.dp)) }
                }
                LocateCurrentFab(
                    listState = listState,
                    targetListIndex = currentIndex.takeIf { it >= 0 }?.plus(1),
                    onLocate = {
                        if (currentIndex >= 0) {
                            scope.locateToListIndex(listState, currentIndex + 1) {}
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 70.dp),
                )
                }
            }
        }
    }
}
