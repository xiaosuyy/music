package com.smartisan.music.ui.settings

import android.app.Activity
import android.content.ContentUris
import android.content.IntentSender
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.playback.MusicStreamCache
import com.smartisan.music.ui.components.SmartisanModal
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.theme.LocalMusicColors
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 存储空间页（按参考图）：Music 占用 + 手机已用/可用条，
 * 数据缓存/音乐缓存各自真实大小与清理，音乐缓存上限可改，
 * 下载的资源（Music/SmartisanMusic 真实文件）可管理删除，
 * 必要文件为应用包 + 私有数据真实大小。原设置页清理缓存入口移入此处。
 */
@Composable
internal fun StorageSettingsPage(
    active: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var stats by remember { mutableStateOf<StorageStats?>(null) }
    var downloads by remember { mutableStateOf<List<DownloadItem>>(emptyList()) }
    var busy by remember { mutableStateOf<String?>(null) }
    var showDownloads by remember { mutableStateOf(false) }
    var showLimitPicker by remember { mutableStateOf(false) }
    fun refresh() {
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                loadStorageStats(context) to loadDownloads(context)
            }
            stats = loaded.first
            downloads = loaded.second
        }
    }
    // 非本包名创建的下载（旧包名时期下载）MediaStore 直接删会被系统拒绝，
    // 必须走系统删除授权弹窗；授权后系统完成删除，这里只刷新结果。
    var pendingDeleteItem by remember { mutableStateOf<DownloadItem?>(null) }
    val deleteConsentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        busy = null
        Toast.makeText(
            context,
            if (result.resultCode == Activity.RESULT_OK) "已删除" else "已取消删除",
            Toast.LENGTH_SHORT,
        ).show()
        if (result.resultCode == Activity.RESULT_OK) {
            pendingDeleteItem?.let { item ->
                scope.launch(Dispatchers.IO) { deleteSidecarLyrics(context, item) }
            }
        }
        pendingDeleteItem = null
        refresh()
    }

    LaunchedEffect(active) { if (active) refresh() }
    BackHandler(enabled = active && showDownloads) { showDownloads = false }

    SettingsScaffold(active, "存储空间", onClose, modifier) {
        val current = stats
        if (showDownloads) {
            StorageDownloadsManager(
                downloads = downloads,
                busy = busy != null,
                onDelete = { item ->
                    if (busy == null) {
                        busy = "delete"
                        scope.launch {
                            val outcome = withContext(Dispatchers.IO) {
                                deleteDownload(context, item.uri)
                            }
                            when (outcome) {
                                is DeleteOutcome.Deleted -> {
                                    withContext(Dispatchers.IO) {
                                        deleteSidecarLyrics(context, item)
                                    }
                                    busy = null
                                    Toast.makeText(
                                        context, "已删除", Toast.LENGTH_SHORT,
                                    ).show()
                                    refresh()
                                }
                                is DeleteOutcome.NeedsConsent -> {
                                    pendingDeleteItem = item
                                    runCatching {
                                        deleteConsentLauncher.launch(
                                            IntentSenderRequest.Builder(
                                                outcome.intentSender,
                                            ).build(),
                                        )
                                    }.onFailure {
                                        busy = null
                                        pendingDeleteItem = null
                                        Toast.makeText(
                                            context, "删除失败", Toast.LENGTH_SHORT,
                                        ).show()
                                        refresh()
                                    }
                                }
                                DeleteOutcome.Failed -> {
                                    busy = null
                                    Toast.makeText(
                                        context, "删除失败", Toast.LENGTH_SHORT,
                                    ).show()
                                    refresh()
                                }
                            }
                        }
                    }
                },
            )
            SettingsGap()
            return@SettingsScaffold
        }

        SettingsGap()
        // Music 占用 + 手机空间条
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            BasicText("Music占用", style = storageText(15))
            Spacer(Modifier.height(6.dp))
            BasicText(
                current?.let { formatStorageSize(it.totalBytes) } ?: "计算中…",
                style = storageText(40, bold = true),
            )
            Spacer(Modifier.height(16.dp))
            StorageUsageBar(current)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                StorageLegend(
                    LocalMusicColors.current.playingRed,
                    current?.let {
                        val percent = if (it.phoneTotalBytes > 0) {
                            it.totalBytes * 100.0 / it.phoneTotalBytes
                        } else {
                            0.0
                        }
                        if (percent < 1.0) "Music占用不足1%"
                        else String.format(Locale.US, "Music占用%.1f%%", percent)
                    } ?: "Music占用",
                )
                StorageLegend(Color(0xFF6E6E74), "手机已用")
                StorageLegend(Color(0xFF3A3A3E), "手机可用")
            }
        }
        SettingsGap()

        // 分区卡：数据缓存 / 音乐缓存 / 下载的资源 / 必要文件
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(LocalMusicColors.current.surfaceCard)
                .padding(horizontal = 18.dp, vertical = 6.dp)
        ) {
            StorageSection(
                title = "数据缓存",
                sizeText = current?.let { formatStorageSize(it.dataCacheBytes) } ?: "计算中…",
                description = "使用 Music 过程中产生的临时数据，可提高使用的流畅性，清理后不会影响正常使用。",
                actionText = if (busy == "data") "清理中" else "清理",
                actionEnabled = busy == null && (current?.dataCacheBytes ?: 0L) > 0L,
                filledAction = true,
            ) {
                busy = "data"
                scope.launch {
                    val freed = withContext(Dispatchers.IO) { clearDataCache(context) }
                    busy = null
                    Toast.makeText(
                        context,
                        "已清理 " + formatStorageSize(freed),
                        Toast.LENGTH_SHORT,
                    ).show()
                    refresh()
                }
            }
            StorageDivider()
            StorageSection(
                title = "音乐缓存",
                sizeText = current?.let {
                    formatStorageSize(it.musicCacheBytes) +
                        if (it.musicCacheCount > 0) "（${it.musicCacheCount}首）" else ""
                } ?: "计算中…",
                description = "听歌过程中产生的歌曲缓存，可以提高听歌的流畅性，减少流量消耗。",
                actionText = if (busy == "music") "清理中" else "清理",
                actionEnabled = busy == null && (current?.musicCacheBytes ?: 0L) > 0L,
                filledAction = true,
            ) {
                busy = "music"
                scope.launch {
                    val freed = withContext(Dispatchers.IO) { MusicStreamCache.clear(context) }
                    busy = null
                    Toast.makeText(
                        context,
                        "已清理 " + formatStorageSize(freed),
                        Toast.LENGTH_SHORT,
                    ).show()
                    refresh()
                }
            }
            // 缓存上限行
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(LocalMusicColors.current.textPrimary.copy(alpha = 0.05f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    "缓存上限：" + (current?.limitLabel ?: "计算中…"),
                    Modifier.weight(1f),
                    style = storageText(13, summary = true),
                    maxLines = 1,
                )
                BasicText(
                    "修改上限",
                    Modifier.clickable(
                        remember { MutableInteractionSource() },
                        null,
                        onClick = smartisanClick { showLimitPicker = true },
                    ).padding(horizontal = 4.dp, vertical = 2.dp),
                    style = TextStyle(
                        color = LocalMusicColors.current.btnTextColorBlue,
                        fontSize = 13.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(14.dp))
            StorageDivider()
            StorageSection(
                title = "下载的资源",
                sizeText = current?.let {
                    formatStorageSize(it.downloadBytes) +
                        if (it.downloadCount > 0) "（${it.downloadCount}首）" else ""
                } ?: "计算中…",
                description = "下载到本地库的歌曲，存放在 Music/SmartisanMusic 目录，请谨慎清理。",
                actionText = "管理",
                actionEnabled = busy == null,
                filledAction = false,
            ) {
                showDownloads = true
            }
            StorageDivider()
            StorageSection(
                title = "必要文件",
                sizeText = current?.let { formatStorageSize(it.necessaryBytes) } ?: "计算中…",
                description = "Music 运行所需的必要文件，包含应用包大小。数据大小因当前使用情况而异。",
                actionText = null,
                actionEnabled = false,
                filledAction = false,
            ) {}
        }
        SettingsGap()
    }

    if (showLimitPicker) {
        StorageLimitPicker(
            currentSetting = MusicStreamCache.limitSetting(context),
            autoBytes = MusicStreamCache.autoLimitBytes(context),
            onDismiss = { showLimitPicker = false },
            onPick = { limit ->
                MusicStreamCache.setLimitSetting(context, limit)
                showLimitPicker = false
                refresh()
            },
        )
    }
}

@Composable
private fun storageText(size: Int, bold: Boolean = false, summary: Boolean = false) = TextStyle(
    color = if (summary) LocalMusicColors.current.textTertiary
    else LocalMusicColors.current.textPrimary,
    fontSize = size.sp,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
    platformStyle = PlatformTextStyle(includeFontPadding = true),
)

@Composable
private fun StorageUsageBar(stats: StorageStats?) {
    val colors = LocalMusicColors.current
    Row(
        Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))
            .background(Color(0xFF3A3A3E))
    ) {
        if (stats != null && stats.phoneTotalBytes > 0) {
            val appFraction = (stats.totalBytes.toFloat() / stats.phoneTotalBytes)
                .coerceIn(0.004f, 1f)
            val usedFraction = ((stats.phoneTotalBytes - stats.phoneAvailableBytes).toFloat() /
                stats.phoneTotalBytes).coerceIn(0f, 1f)
            Box(
                Modifier.fillMaxSize()
                    .weight(appFraction)
                    .background(colors.playingRed)
            )
            val restUsed = (usedFraction - appFraction).coerceAtLeast(0f)
            if (restUsed > 0f) {
                Box(Modifier.fillMaxSize().weight(restUsed).background(Color(0xFF6E6E74)))
            }
            val available = (1f - usedFraction).coerceAtLeast(0f)
            if (available > 0f) {
                Box(Modifier.fillMaxSize().weight(available).background(Color(0xFF3A3A3E)))
            }
        }
    }
}

@Composable
private fun StorageLegend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.size(6.dp))
        BasicText(text, style = storageText(12, summary = true), maxLines = 1)
    }
}

@Composable
private fun StorageDivider() {
    Box(
        Modifier.fillMaxWidth().height(0.5.dp)
            .background(LocalMusicColors.current.dividerSoft)
    )
}

@Composable
private fun StorageSection(
    title: String,
    sizeText: String,
    description: String,
    actionText: String?,
    actionEnabled: Boolean,
    filledAction: Boolean,
    onAction: () -> Unit,
) {
    val colors = LocalMusicColors.current
    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BasicText(title, Modifier.weight(1f), style = storageText(15), maxLines = 1)
            if (actionText != null) {
                val background = when {
                    !actionEnabled -> colors.textPrimary.copy(alpha = 0.08f)
                    filledAction -> colors.playingRed
                    else -> Color.Transparent
                }
                Box(
                    Modifier.clip(RoundedCornerShape(18.dp))
                        .background(background)
                        .then(
                            if (!filledAction && actionEnabled) {
                                Modifier.background(Color.Transparent)
                            } else {
                                Modifier
                            }
                        )
                        .clickable(
                            remember { MutableInteractionSource() },
                            null,
                            enabled = actionEnabled,
                            onClick = smartisanClick(onAction),
                        )
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        actionText,
                        style = TextStyle(
                            color = when {
                                !actionEnabled -> colors.textTertiary
                                filledAction -> Color.White
                                else -> colors.playingRed
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        BasicText(sizeText, style = storageText(28, bold = true), maxLines = 1)
        Spacer(Modifier.height(6.dp))
        BasicText(description, style = storageText(13, summary = true))
    }
}

@Composable
private fun StorageDownloadsManager(
    downloads: List<DownloadItem>,
    busy: Boolean,
    onDelete: (DownloadItem) -> Unit,
) {
    val colors = LocalMusicColors.current
    SettingsGap()
    BasicText("下载的资源", Modifier.padding(horizontal = 4.dp), style = storageText(15))
    Spacer(Modifier.height(6.dp))
    BasicText(
        "Music/SmartisanMusic 目录中的歌曲，删除后本地库不再显示。",
        Modifier.padding(horizontal = 4.dp),
        style = storageText(13, summary = true),
    )
    SettingsGap()
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceCard)
            .padding(horizontal = 18.dp, vertical = 6.dp)
    ) {
        if (downloads.isEmpty()) {
            BasicText(
                "暂无下载的资源",
                Modifier.padding(vertical = 18.dp),
                style = storageText(14, summary = true),
            )
        } else {
            downloads.forEachIndexed { index, item ->
                if (index > 0) StorageDivider()
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        BasicText(
                            item.displayName,
                            style = storageText(14),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        BasicText(
                            formatStorageSize(item.sizeBytes),
                            style = storageText(12, summary = true),
                            maxLines = 1,
                        )
                    }
                    BasicText(
                        "删除",
                        Modifier.clickable(
                            remember { MutableInteractionSource() },
                            null,
                            enabled = !busy,
                            onClick = smartisanClick { onDelete(item) },
                        ).padding(horizontal = 6.dp, vertical = 4.dp),
                        style = TextStyle(
                            color = if (busy) colors.textTertiary else colors.playingRed,
                            fontSize = 14.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun StorageLimitPicker(
    currentSetting: Long,
    autoBytes: Long,
    onDismiss: () -> Unit,
    onPick: (Long) -> Unit,
) {
    val colors = LocalMusicColors.current
    val options = listOf(
        0L to "自动（预估${formatLimitLabel(autoBytes)}）",
        512L * 1024 * 1024 to "512 MB",
        1024L * 1024 * 1024 to "1 GB",
        2L * 1024 * 1024 * 1024 to "2 GB",
        4L * 1024 * 1024 * 1024 to "4 GB",
        8L * 1024 * 1024 * 1024 to "8 GB",
        16L * 1024 * 1024 * 1024 to "16 GB",
    )
    SmartisanModal(onDismiss = onDismiss, modifier = Modifier.fillMaxWidth(), bottom = true) {
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(colors.surfaceCard)
                .padding(start = 20.dp, top = 18.dp, end = 20.dp, bottom = 16.dp)
        ) {
            BasicText("音乐缓存上限", style = storageText(17, bold = true))
            Spacer(Modifier.height(6.dp))
            BasicText(
                "超过上限时自动清理最久未听的缓存。",
                style = storageText(13, summary = true),
            )
            Spacer(Modifier.height(10.dp))
            options.forEach { (value, label) ->
                Row(
                    Modifier.fillMaxWidth()
                        .clickable(
                            remember { MutableInteractionSource() },
                            null,
                            onClick = smartisanClick { onPick(value) },
                        )
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(label, Modifier.weight(1f), style = storageText(15), maxLines = 1)
                    if (value == currentSetting) {
                        BasicText(
                            "✓",
                            style = TextStyle(
                                color = colors.playingRed,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                        )
                    }
                }
            }
        }
    }
}

private data class StorageStats(
    val dataCacheBytes: Long,
    val musicCacheBytes: Long,
    val musicCacheCount: Int,
    val downloadBytes: Long,
    val downloadCount: Int,
    val necessaryBytes: Long,
    val phoneTotalBytes: Long,
    val phoneAvailableBytes: Long,
    val limitLabel: String,
) {
    val totalBytes: Long =
        dataCacheBytes + musicCacheBytes + downloadBytes + necessaryBytes
}

private data class DownloadItem(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val relativePath: String = "",
)

private fun loadStorageStats(context: Context): StorageStats {
    val downloads = loadDownloads(context)
    val phone = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
    val setting = MusicStreamCache.limitSetting(context)
    return StorageStats(
        dataCacheBytes = dataCacheSize(context),
        musicCacheBytes = MusicStreamCache.sizeBytes(context),
        musicCacheCount = MusicStreamCache.resourceCount(context),
        downloadBytes = downloads.sumOf { it.sizeBytes },
        downloadCount = downloads.size,
        necessaryBytes = necessarySize(context),
        phoneTotalBytes = phone?.totalBytes ?: 0L,
        phoneAvailableBytes = phone?.availableBytes ?: 0L,
        limitLabel = if (setting > 0) {
            formatLimitLabel(setting)
        } else {
            "自动（预估${formatLimitLabel(MusicStreamCache.autoLimitBytes(context))}）"
        },
    )
}

/** 数据缓存 = cacheDir（不含音乐缓存）+ externalCacheDir。 */
private fun dataCacheSize(context: Context): Long {
    var total = 0L
    context.cacheDir.listFiles()?.forEach { file ->
        if (file.name != MusicStreamCache.DirName) total += fileSize(file)
    }
    total += fileSize(context.externalCacheDir)
    return total
}

private fun clearDataCache(context: Context): Long {
    val before = dataCacheSize(context)
    context.cacheDir.listFiles()?.forEach { file ->
        if (file.name != MusicStreamCache.DirName) file.deleteRecursively()
    }
    context.externalCacheDir?.listFiles()?.forEach { it.deleteRecursively() }
    return (before - dataCacheSize(context)).coerceAtLeast(0L)
}

/** 必要文件 = 应用包 + 私有数据（files/数据库/偏好/外部私有），不含缓存与下载。 */
private fun necessarySize(context: Context): Long {
    var total = 0L
    val appInfo = context.applicationInfo
    total += fileSize(File(appInfo.sourceDir))
    appInfo.splitSourceDirs?.forEach { total += fileSize(File(it)) }
    total += fileSize(context.filesDir)
    total += fileSize(context.noBackupFilesDir)
    total += fileSize(context.codeCacheDir)
    total += fileSize(context.getDatabasePath("placeholder").parentFile)
    total += fileSize(File(appInfo.dataDir, "shared_prefs"))
    total += fileSize(context.getExternalFilesDir(null))
    return total
}

private sealed interface DeleteOutcome {
    data object Deleted : DeleteOutcome
    data object Failed : DeleteOutcome
    data class NeedsConsent(val intentSender: IntentSender) : DeleteOutcome
}

/**
 * 删除下载资源：本应用创建的文件可直接删；旧包名/其他应用创建的
 * MediaStore 条目在 Android 10+ 直接删会失败或抛 RecoverableSecurityException，
 * 需向系统申请删除授权（Android 11+ createDeleteRequest）。
 */
private fun deleteDownload(context: Context, uri: Uri): DeleteOutcome {
    val resolver = context.contentResolver
    val exists = runCatching {
        resolver.query(uri, arrayOf(MediaStore.Audio.Media._ID), null, null, null)
            ?.use { it.moveToFirst() } ?: false
    }.getOrDefault(true)
    if (!exists) return DeleteOutcome.Deleted
    try {
        if (resolver.delete(uri, null, null) > 0) return DeleteOutcome.Deleted
    } catch (error: SecurityException) {
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q &&
            error is android.app.RecoverableSecurityException
        ) {
            return DeleteOutcome.NeedsConsent(error.userAction.actionIntent.intentSender)
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return DeleteOutcome.Failed
        }
        // Android 11+ 落到下方授权流程。
    } catch (_: Throwable) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return DeleteOutcome.Failed
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        return runCatching {
            DeleteOutcome.NeedsConsent(
                MediaStore.createDeleteRequest(resolver, listOf(uri)).intentSender,
            )
        }.getOrDefault(DeleteOutcome.Failed)
    }
    return DeleteOutcome.Failed
}

/** 音频删掉后同步删同目录同名 .lrc，避免歌词残留占空间。 */
private fun deleteSidecarLyrics(context: Context, item: DownloadItem) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
        item.relativePath.isBlank()
    ) {
        return
    }
    val base = item.displayName.substringBeforeLast('.', item.displayName)
    runCatching {
        context.contentResolver.delete(
            MediaStore.Files.getContentUri("external"),
            MediaStore.MediaColumns.DISPLAY_NAME + " IN (?, ?) AND " +
                MediaStore.MediaColumns.RELATIVE_PATH + "=?",
            arrayOf("$base.lrc", "$base.LRC", item.relativePath),
        )
    }
}

private fun loadDownloads(context: Context): List<DownloadItem> {
    val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    val projection = buildList {
        add(MediaStore.Audio.Media._ID)
        add(MediaStore.Audio.Media.DISPLAY_NAME)
        add(MediaStore.Audio.Media.SIZE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            add(MediaStore.MediaColumns.RELATIVE_PATH)
        }
    }.toTypedArray()
    val (selection, args) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        "(${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ? OR " +
            "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?)" to
            arrayOf(
                "${Environment.DIRECTORY_MUSIC}/SmartisanMusic/",
                "${Environment.DIRECTORY_DOWNLOADS}/SmartisanMusic/",
            )
    } else {
        @Suppress("DEPRECATION")
        "(${MediaStore.Audio.Media.DATA} LIKE ? OR " +
            "${MediaStore.Audio.Media.DATA} LIKE ?)" to
            arrayOf(
                "%/${Environment.DIRECTORY_MUSIC}/SmartisanMusic/%",
                "%/${Environment.DIRECTORY_DOWNLOADS}/SmartisanMusic/%",
            )
    }
    val items = mutableListOf<DownloadItem>()
    runCatching {
        context.contentResolver.query(
            collection,
            projection,
            selection,
            args,
            "${MediaStore.Audio.Media.DATE_ADDED} DESC",
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val pathIndex = cursor.getColumnIndex(
                MediaStore.MediaColumns.RELATIVE_PATH,
            )
            while (cursor.moveToNext()) {
                items += DownloadItem(
                    uri = ContentUris.withAppendedId(collection, cursor.getLong(idIndex)),
                    displayName = cursor.getString(nameIndex) ?: "未知文件",
                    sizeBytes = cursor.getLong(sizeIndex).coerceAtLeast(0L),
                    relativePath = if (pathIndex >= 0) {
                        cursor.getString(pathIndex).orEmpty()
                    } else {
                        ""
                    },
                )
            }
        }
    }
    return items
}

private fun fileSize(file: File?): Long {
    if (file == null || !file.exists()) return 0L
    if (file.isFile) return file.length()
    return file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}

/** 参考图格式：两位小数（1.59 GB / 599.67 MB / 0.00 KB）。 */
internal fun formatStorageSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 ->
        String.format(Locale.US, "%.2f GB", bytes / 1073741824.0)
    bytes >= 1024L * 1024 ->
        String.format(Locale.US, "%.2f MB", bytes / 1048576.0)
    bytes >= 1024L ->
        String.format(Locale.US, "%.2f KB", bytes / 1024.0)
    else -> String.format(Locale.US, "%.2f KB", bytes / 1024.0)
}

private fun formatLimitLabel(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> {
        val gb = bytes / 1073741824.0
        if (gb % 1.0 == 0.0) "${gb.toInt()}G"
        else String.format(Locale.US, "%.1fG", gb)
    }
    else -> "${(bytes / 1048576.0).toInt()}MB"
}
