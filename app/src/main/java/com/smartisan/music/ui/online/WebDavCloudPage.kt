package com.smartisan.music.ui.online

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smartisan.music.data.webdav.WebDavClient
import com.smartisan.music.data.webdav.WebDavEntry
import com.smartisan.music.data.webdav.WebDavListing
import com.smartisan.music.data.webdav.WebDavQuality
import com.smartisan.music.data.webdav.WebDavQualityTier
import com.smartisan.music.data.webdav.WebDavStore
import com.smartisan.music.data.webdav.probeWebDavQuality
import com.smartisan.music.data.webdav.webDavProvisionalQuality
import com.smartisan.music.data.webdav.toWebDavMediaItem
import com.smartisan.music.data.webdav.webDavMediaId
import com.smartisan.music.data.webdav.webDavTitleArtist
import com.smartisan.music.playback.LocalAudioLibrary
import com.smartisan.music.ui.components.DetailIcon
import com.smartisan.music.ui.components.DetailIconButton
import com.smartisan.music.ui.components.DetailIconGlyph
import com.smartisan.music.ui.components.SheetPlayAllRow
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.songs.SongPlaybackState
import com.smartisan.music.ui.theme.LocalMusicColors
import kotlinx.coroutines.launch

/**
 * 自定义网盘页签：用户自挂 WebDAV。容量认服务器 quota（不给不编），
 * 递归扫描所有子文件夹平铺歌曲（不显示文件夹），播放全部/多选同网盘页样式。
 */
@Composable
internal fun WebDavCloudContent(
    playbackState: SongPlaybackState,
    onOpenSettings: () -> Unit,
    keyword: String = "",
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val browser = com.smartisan.music.playback.LocalPlaybackBrowser.current
    val config = remember { WebDavStore.load(context) }
    var listing by remember { mutableStateOf<WebDavListing?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    var multiMode by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<List<String>>>(emptySet()) }
    var uploadStatus by remember { mutableStateOf<String?>(null) }
    var pendingUploads by remember { mutableStateOf<List<android.net.Uri>>(emptyList()) }
    var duplicateNames by remember { mutableStateOf<List<String>>(emptyList()) }
    // 本地已有歌曲（标题+歌手归一化），行内显示蓝色钩钩同 wyy 云端。
    var localKeys by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(Unit) {
        localKeys = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                LocalAudioLibrary(context.applicationContext).getAudioItems()
                    .mapNotNull { item ->
                        val title = item.mediaMetadata.title?.toString().orEmpty()
                        val artist = item.mediaMetadata.artist?.toString().orEmpty()
                        if (title.isBlank()) {
                            null
                        } else {
                            localSongKey(title, artist)
                        }
                    }
                    .toSet()
            }.getOrDefault(emptySet())
        }
    }

    LaunchedEffect(config, reloadKey) {
        if (config == null) return@LaunchedEffect
        listing = null
        error = null
        WebDavClient.listAllSongs(config)
            .onSuccess { listing = it }
            .onFailure {
                error = it.message ?: "网盘加载失败"
                listing = WebDavListing(emptyList(), null, null)
            }
    }

    if (config == null) {
        OnlineStatusMessage(
            text = "还没有挂载自己的网盘\n在设置里填写 WebDAV 地址和账号后，这里直接显示网盘里的全部歌曲",
            actionLabel = "去设置登录",
            onAction = onOpenSettings,
        )
        return
    }

    val allSongs = listing?.entries.orEmpty()
    // 自定义页搜索只过滤自定义平铺歌曲（歌名/歌手/文件名），与 wyy 搜索互不影响。
    val songs = if (keyword.isBlank()) {
        allSongs
    } else {
        val key = keyword.trim().lowercase()
        allSongs.filter { entry ->
            val (title, artist) = webDavTitleArtist(entry.name)
            title.lowercase().contains(key) || artist.lowercase().contains(key) ||
                entry.name.lowercase().contains(key)
        }
    }

    fun startUpload(uris: List<android.net.Uri>, overwrite: Boolean) {
        if (uris.isEmpty() || config == null) return
        scope.launch {
            // 目标 music 文件夹（根目录已是 music 时传根目录）；建不了回退根目录并提示。
            val rootIsMusic = config.rootSegments.lastOrNull()
                ?.equals("music", ignoreCase = true) == true
            var targetDir: List<String> = if (rootIsMusic) emptyList() else listOf("music")
            if (!rootIsMusic && !WebDavClient.ensureDirectory(config, targetDir)) {
                targetDir = emptyList()
                showOnlineToast(context, "music 文件夹创建失败，改传到网盘根目录")
            }
            val existing = allSongs.map { it.name.lowercase() }.toSet()
            var ok = 0
            var skipped = 0
            var failed = 0
            uris.forEachIndexed { index, uri ->
                val (name, size) = queryPickedFile(context, uri)
                if (name.isBlank()) { failed += 1; return@forEachIndexed }
                if (!overwrite && name.lowercase() in existing) {
                    skipped += 1
                    return@forEachIndexed
                }
                uploadStatus = "上传中 ${index + 1}/${uris.size}：$name"
                val result = WebDavClient.upload(
                    config, targetDir + name, size,
                    openInput = { context.contentResolver.openInputStream(uri) },
                ) { sent, total ->
                    if (total > 0) {
                        uploadStatus = "上传中 ${index + 1}/${uris.size}：$name " +
                            (sent * 100 / total) + "%"
                    }
                }
                if (result.isSuccess) ok += 1 else failed += 1
            }
            uploadStatus = null
            showOnlineToast(
                context,
                "上传完成 $ok 首" +
                    (if (skipped > 0) "，跳过重名 $skipped 首" else "") +
                    (if (failed > 0) "，失败 $failed 首可重试" else ""),
            )
            if (ok > 0) reloadKey += 1
        }
    }

    val uploadLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            val existing = allSongs.map { it.name.lowercase() }.toSet()
            val dupes = uris.mapNotNull { uri ->
                queryPickedFile(context, uri).first.takeIf {
                    it.isNotBlank() && it.lowercase() in existing
                }
            }
            if (dupes.isEmpty()) {
                startUpload(uris, overwrite = false)
            } else {
                pendingUploads = uris
                duplicateNames = dupes
            }
        }
    }

    fun playSongs(list: List<WebDavEntry>, index: Int) {
        val playbackBrowser = browser
        if (playbackBrowser == null) {
            showOnlineToast(context, "播放器未就绪")
            return
        }
        if (list.isEmpty()) return
        playbackBrowser.setMediaItems(list.map { it.toWebDavMediaItem() }, index, 0L)
        playbackBrowser.prepare()
        playbackBrowser.play()
    }

    Column(Modifier.fillMaxSize()) {
        when {
            error != null -> OnlineStatusMessage(
                text = error ?: "",
                actionLabel = "重试",
                onAction = { reloadKey += 1 },
            )
            listing == null -> OnlineSongListSkeleton()
            else -> {
                LazyColumn(Modifier.weight(1f)) {
                    item(key = "capacity") {
                        val used = listing?.quotaUsedBytes
                        val available = listing?.quotaAvailableBytes
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                            OnlineText(
                                text = when {
                                    used != null && available != null ->
                                        "容量：" + formatCloudSize(used) + "/" +
                                            formatCloudSize(used + available)
                                    used != null ->
                                        "已用：" + formatCloudSize(used) + "（总量未知）"
                                    else -> "容量：服务器未提供"
                                },
                                size = 12,
                                color = LocalMusicColors.current.textTertiary,
                            )
                            if (used != null && available != null && used + available > 0) {
                                Spacer(Modifier.height(6.dp))
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(LocalMusicColors.current.dividerSoft),
                                ) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth(
                                                (used.toFloat() / (used + available))
                                                    .coerceIn(0f, 1f),
                                            )
                                            .height(3.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(LocalMusicColors.current.playingRed),
                                    )
                                }
                            }
                        }
                    }
                    item(key = "play-all") {
                        SheetPlayAllRow(
                            title = "播放全部",
                            meta = "(" + songs.size + ")",
                            enabled = songs.isNotEmpty(),
                            onPlayAll = { playSongs(songs, 0) },
                        ) {
                            DetailIconButton(
                                DetailIcon.Upload,
                                "上传歌曲",
                                LocalMusicColors.current.textPrimary,
                                onClick = {
                                    uploadLauncher.launch(arrayOf("audio/*"))
                                },
                            )
                            DetailIconButton(
                                DetailIcon.MultiSelect,
                                "多选",
                                if (multiMode) {
                                    LocalMusicColors.current.playingRed
                                } else {
                                    LocalMusicColors.current.textPrimary
                                },
                                onClick = {
                                    multiMode = !multiMode
                                    if (!multiMode) selected = emptySet()
                                },
                            )
                        }
                    }
                    uploadStatus?.let { status ->
                        item(key = "upload-status") {
                            OnlineText(
                                text = status,
                                size = 12,
                                color = LocalMusicColors.current.playingRed,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                        }
                    }
                    if (songs.isEmpty()) {
                        item(key = "empty") {
                            OnlineStatusMessage(text = if (keyword.isBlank()) "网盘里没有歌曲" else "自定义网盘里没有匹配的歌曲")
                        }
                    }
                    if (listing?.truncated == true) {
                        item(key = "truncated") {
                            OnlineText(
                                text = "网盘较大，已显示先扫到的 " + songs.size + " 首，可能不全",
                                size = 12,
                                color = LocalMusicColors.current.textTertiary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                        }
                    }
                    itemsIndexed(
                        songs,
                        key = { index, entry ->
                            "song-" + entry.segments.joinToString("/") + "-" + index
                        },
                    ) { index, entry ->
                        val playing =
                            playbackState.mediaId == webDavMediaId(entry.segments)
                        val (title, artist) = webDavTitleArtist(entry.name)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(
                                    if (playing) {
                                        LocalMusicColors.current.playingRed.copy(alpha = 0.07f)
                                    } else {
                                        Color.Transparent
                                    },
                                )
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = smartisanClick {
                                        if (multiMode) {
                                            selected = if (entry.segments in selected) {
                                                selected - setOf(entry.segments)
                                            } else {
                                                selected + setOf(entry.segments)
                                            }
                                        } else {
                                            playSongs(songs, index)
                                        }
                                    },
                                )
                                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (multiMode) {
                                SongSelectCheck(entry.segments in selected)
                                Spacer(Modifier.width(10.dp))
                            } else {
                                OnlineText(
                                    text = (index + 1).toString(),
                                    size = 12,
                                    color = LocalMusicColors.current.textTertiary,
                                    modifier = Modifier.width(28.dp),
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                OnlineText(
                                    text = title.ifBlank { entry.name },
                                    size = 14,
                                    lineHeight = 18,
                                    weight = if (playing) {
                                        FontWeight.Bold
                                    } else {
                                        FontWeight.Normal
                                    },
                                    color = if (playing) {
                                        LocalMusicColors.current.playingRed
                                    } else {
                                        LocalMusicColors.current.textEmphasis
                                    },
                                )
                                Spacer(Modifier.height(2.dp))
                                // 同 wyy 云端行：蓝钩（本地已有）+ 音质徽标 + 歌手，不显示大小。
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (localSongKey(title, artist) in localKeys) {
                                        Box(
                                            Modifier
                                                .size(13.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFF3E9BE9)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            DetailIconGlyph(
                                                DetailIcon.Check,
                                                Color.White,
                                                Modifier.size(9.dp),
                                            )
                                        }
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    var quality by remember(entry.segments) {
                                        mutableStateOf(webDavProvisionalQuality(entry))
                                    }
                                    LaunchedEffect(entry.segments) {
                                        quality = probeWebDavQuality(config, entry)
                                    }
                                    SongBadge(quality.label, qualityColor(quality))
                                    Spacer(Modifier.width(4.dp))
                                    OnlineText(
                                        text = artist.ifBlank { "自定义网盘" },
                                        size = 11,
                                        lineHeight = 14,
                                        color = LocalMusicColors.current.textTertiary,
                                    )
                                }
                            }
                        }
                    }
                    item(key = "footer") {
                        Spacer(Modifier.height(96.dp))
                    }
                }
            }
        }
        if (duplicateNames.isNotEmpty()) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = {
                    duplicateNames = emptyList()
                    pendingUploads = emptyList()
                },
                title = { OnlineText(text = "有重名歌曲", size = 16) },
                text = {
                    OnlineText(
                        text = duplicateNames.joinToString("、") +
                            " 已在网盘中。跳过重名只传其余，覆盖会替换网盘里的同名文件。",
                        size = 14,
                    )
                },
                confirmButton = {
                    OnlineText(
                        text = "覆盖",
                        size = 14,
                        color = LocalMusicColors.current.playingRed,
                        modifier = Modifier.clickable {
                            val uris = pendingUploads
                            duplicateNames = emptyList()
                            pendingUploads = emptyList()
                            startUpload(uris, overwrite = true)
                        }.padding(8.dp),
                    )
                },
                dismissButton = {
                    OnlineText(
                        text = "跳过重名",
                        size = 14,
                        modifier = Modifier.clickable {
                            val uris = pendingUploads
                            duplicateNames = emptyList()
                            pendingUploads = emptyList()
                            startUpload(uris, overwrite = false)
                        }.padding(8.dp),
                    )
                },
            )
        }
        if (multiMode) {
            SongMultiSelectBar(
                selectedCount = selected.size,
                totalCount = songs.size,
                onSelectAll = {
                    selected = if (selected.size >= songs.size) {
                        emptySet()
                    } else {
                        songs.map { it.segments }.toSet()
                    }
                },
                onDone = {
                    multiMode = false
                    selected = emptySet()
                },
                onPlayNext = {
                    val chosen = songs.filter { it.segments in selected }
                    val playbackBrowser = browser
                    if (playbackBrowser == null) {
                        showOnlineToast(context, "播放器未就绪")
                    } else if (chosen.isNotEmpty()) {
                        val mediaItems = chosen.map { it.toWebDavMediaItem() }
                        if (playbackBrowser.mediaItemCount == 0) {
                            playbackBrowser.setMediaItems(mediaItems)
                            playbackBrowser.prepare()
                            playbackBrowser.play()
                        } else {
                            playbackBrowser.addMediaItems(
                                playbackBrowser.currentMediaItemIndex + 1,
                                mediaItems,
                            )
                        }
                        showOnlineToast(context, "已将 ${chosen.size} 首加入下一首播放")
                        multiMode = false
                        selected = emptySet()
                    }
                },
                onAddToPlaylist = null,
                onDownload = {
                    val chosen = songs.filter { it.segments in selected }
                    if (chosen.isNotEmpty()) {
                        showOnlineToast(context, "开始下载 ${chosen.size} 首到 Download/SmartisanMusic")
                        scope.launch {
                            var ok = 0
                            chosen.forEach { entry ->
                                if (downloadWebDavSong(context, config, entry)) ok += 1
                            }
                            showOnlineToast(
                                context,
                                "下载完成 $ok/${chosen.size} 首，可在本地库查看",
                            )
                        }
                        multiMode = false
                        selected = emptySet()
                    }
                },
                onDelete = null,
            )
        }
    }
}

/** 不同音质不同颜色：Hi-Res 紫、无损金、极高蓝、较高青、标准/格式灰。 */
private fun qualityColor(quality: WebDavQuality): Color = when (quality.tier) {
    WebDavQualityTier.HiRes -> Color(0xFF7D5BA6)
    WebDavQualityTier.Lossless -> Color(0xFFC08A2D)
    WebDavQualityTier.Exhigh -> Color(0xFF3E7CB1)
    WebDavQualityTier.Higher -> Color(0xFF2E8B7A)
    WebDavQualityTier.Standard -> Color(0xFF8A8A8A)
    WebDavQualityTier.FormatOnly -> Color(0xFF8A8A8A)
}

/** 本地匹配键：标题+歌手归一化（去空格标点、转小写）。 */
private fun localSongKey(title: String, artist: String): String {
    fun normalize(text: String): String = text.lowercase()
        .replace(Regex("[\\s\\p{Punct}·・]"), "")
    return normalize(title) + "|" + normalize(artist)
}

/** 直连下载到 Download/SmartisanMusic（带 Authorization），成功返回 true。 */
private suspend fun downloadWebDavSong(
    context: android.content.Context,
    config: com.smartisan.music.data.webdav.WebDavConfig,
    entry: WebDavEntry,
): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
    runCatching {
        val url = WebDavClient.urlFor(config, entry.segments, directory = false)
        val connection = (java.net.URL(url).openConnection() as java.net.HttpURLConnection)
            .apply {
                setRequestProperty("Authorization", WebDavClient.authorizationHeader(config))
                connectTimeout = 15_000
                readTimeout = 60_000
            }
        if (connection.responseCode !in 200..299) return@runCatching false
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, entry.name)
            put(
                android.provider.MediaStore.MediaColumns.MIME_TYPE,
                entry.contentType.ifBlank { "application/octet-stream" },
            )
            put(
                android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                android.os.Environment.DIRECTORY_DOWNLOADS + "/SmartisanMusic",
            )
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(
            android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            values,
        ) ?: return@runCatching false
        resolver.openOutputStream(uri)?.use { output ->
            connection.inputStream.use { input -> input.copyTo(output) }
        } ?: return@runCatching false
        connection.disconnect()
        true
    }.getOrDefault(false)
}

/** 系统选择器文件显示名/大小。 */
private fun queryPickedFile(
    context: android.content.Context,
    uri: android.net.Uri,
): Pair<String, Long> {
    var name = ""
    var size = -1L
    runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(
                android.provider.OpenableColumns.DISPLAY_NAME,
                android.provider.OpenableColumns.SIZE,
            ),
            null, null, null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                name = cursor.getString(0).orEmpty()
                size = if (cursor.isNull(1)) -1L else cursor.getLong(1)
            }
        }
    }
    if (name.isBlank()) name = uri.lastPathSegment?.substringAfterLast('/').orEmpty()
    return name to size
}
