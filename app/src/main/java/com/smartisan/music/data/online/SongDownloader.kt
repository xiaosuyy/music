package com.smartisan.music.data.online

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.smartisan.music.data.lx.ChannelSong
import com.smartisan.music.data.settings.PlaybackDownloadSettingsStore
import com.smartisan.music.playback.OnlinePlaybackResolver
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * 把在线歌曲真实下载进本地库：走现有解析链（本地优先命中说明本地已有，
 * 直接提示不重复下），先下到缓存临时文件，抓封面+歌词写标签
 * （MP3 ID3/FLAC Vorbis+Picture/M4A ilst），再写入 MediaStore
 * （API 29+，IS_PENDING），同目录同名 .lrc 一并落盘，
 * 系统下载/本地库/其他应用均可解析歌名艺人专辑封面时长歌词。
 * 低版本写公共 Music 目录并触发媒体扫描。失败删半成品。
 * 试听片段不会被下载（解析链对 trial 抛错/走 LX，拿不到完整地址就失败）。
 */
internal object SongDownloader {

    sealed interface Outcome {
        data object AlreadyLocal : Outcome

        data class Saved(val displayName: String) : Outcome
    }

    /** 同步下载（IO 线程调用）。[onProgress] 0..100，-1 表示总长未知。 */
    fun download(
        context: Context,
        song: NeteaseSong,
        onProgress: (Int) -> Unit,
        onResolvedQuality: (String) -> Unit = {},
    ): Outcome = downloadCore(
        context = context,
        title = song.name,
        artist = song.artistText,
        album = song.albumName,
        durationMs = song.durationMs,
        coverUrl = song.coverUrl,
        resolve = {
            // 下载音质与播放一致：同一解析链、同一音质设置，不单独设下载音质。
            OnlinePlaybackResolver.resolve(
                context, song.id, song.toOnlineMediaItem(), forDownload = true,
            )
        },
        fetchLyrics = { fetchLyrics(context, song) },
        recordDownload = { savedName ->
            // 持久化下载记录（在线 id + 落盘文件名/目录），获取封面歌词
            // 时按 id 直达原曲，不再靠搜索匹配。
            runCatching {
                DownloadRecordStore.record(
                    context, song, savedName, downloadRelativePath(context),
                )
            }
        },
        onProgress = onProgress,
        onResolvedQuality = onResolvedQuality,
    )

    /**
     * 渠道歌曲下载：取链走多脚本竞速（与播放一致），封面/歌词/标签/落盘
     * 与在线下载同一管线；歌词走 ChannelLyrics（脚本 lyric 优先，
     * 无声明默认渠道同曲匹配兜底），拿不到不编造。
     */
    fun downloadChannel(
        context: Context,
        song: ChannelSong,
        onProgress: (Int) -> Unit,
        onResolvedQuality: (String) -> Unit = {},
    ): Outcome = downloadCore(
        context = context,
        title = song.name,
        artist = song.singer,
        album = song.albumName,
        durationMs = song.durationMs,
        coverUrl = song.coverUrl,
        resolve = {
            OnlinePlaybackResolver.resolveChannel(context, song, forDownload = true)
        },
        fetchLyrics = {
            runCatching {
                ChannelLyrics.fetch(context, song)?.first.orEmpty()
            }.getOrDefault("")
        },
        recordDownload = {},
        onProgress = onProgress,
        onResolvedQuality = onResolvedQuality,
    )

    private fun downloadCore(
        context: Context,
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        coverUrl: String?,
        resolve: () -> OnlinePlaybackResolver.Resolved,
        fetchLyrics: () -> String,
        recordDownload: (String) -> Unit,
        onProgress: (Int) -> Unit,
        onResolvedQuality: (String) -> Unit,
    ): Outcome {
        if (!PlaybackDownloadSettingsStore.mobileNetworkDownload(context) &&
            PlaybackDownloadSettingsStore.isOnCellular(context)
        ) {
            throw IllegalStateException("已关闭使用移动网络下载")
        }
        val resolved = resolve()
        onResolvedQuality(resolved.origin)
        if (!resolved.url.startsWith("http://") && !resolved.url.startsWith("https://")) {
            // 本地优先命中：本地库已有同一首歌，不重复下载。
            return Outcome.AlreadyLocal
        }
        val urlExtension = extensionOf(resolved.url)
        val baseName = sanitizeFileName(
            artist.ifBlank { "未知歌手" } + " - " + title.ifBlank { "未知歌曲" },
        )

        // 手动跟随重定向：HttpURLConnection 不跟跨协议（https→http）302，
        // 压力测试实测 3 首因此下载失败。
        var connection: HttpURLConnection
        var currentUrl = resolved.url
        var redirects = 0
        while (true) {
            connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 60_000
                instanceFollowRedirects = false
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36",
                )
                resolved.headers.forEach { (key, value) -> setRequestProperty(key, value) }
            }
            val code = connection.responseCode
            if (code in 301..308 && code != 304) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                if (location.isNullOrBlank() || ++redirects > 5) {
                    throw IllegalStateException("下载失败（HTTP $code）")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                break
            }
        }
        val tempDir = File(context.cacheDir, "download-tagging").apply { mkdirs() }
        val rawFile = File.createTempFile("raw-", ".bin", tempDir)
        val taggedFile = File.createTempFile("tagged-", ".bin", tempDir)
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("下载失败（HTTP $code）")
            }
            val total = connection.contentLengthLong
            connection.inputStream.use { input ->
                rawFile.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    var lastPercent = -2
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        val percent = if (total > 0) {
                            ((done * 90) / total).toInt()
                        } else {
                            -1
                        }
                        if (percent != lastPercent) {
                            lastPercent = percent
                            onProgress(percent)
                        }
                    }
                    if (total > 0 && done < total) {
                        throw IllegalStateException("下载不完整，请重试")
                    }
                }
            }
            connection.disconnect()
            // 真实格式以文件头为准：URL 无扩展名/扩展名错位时，
            // 之前一律当 mp3 落盘，本地扫描按 mp3 解析自然识别不出。
            val extension = sniffExtension(rawFile) ?: urlExtension
            val displayName = "$baseName.$extension"
            val mime = mimeOf(extension)
            // 封面 + 歌词；抓不到不阻断下载。
            val lyrics = fetchLyrics()
            val cover = fetchCover(coverUrl)
            AudioTagWriter.write(
                rawFile,
                taggedFile,
                extension,
                DownloadTags(
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = durationMs,
                    lyrics = lyrics,
                    cover = cover?.first,
                    coverMime = cover?.second ?: "image/jpeg",
                ),
            )
            onProgress(95)
            val savedName = writeToLibrary(
                context, displayName, mime, title, artist, album, durationMs,
            ) { output ->
                taggedFile.inputStream().use { it.copyTo(output) }
            }
            if (lyrics.isNotBlank()) {
                runCatching {
                    writeSidecarLyrics(
                        context, savedName,
                        buildLrc(title, artist, album, durationMs, lyrics),
                    )
                }
            }
            recordDownload(savedName)
            onProgress(100)
            return Outcome.Saved(savedName)
        } finally {
            connection.disconnect()
            rawFile.delete()
            taggedFile.delete()
        }
    }

    private fun writeToLibrary(
        context: Context,
        displayName: String,
        mime: String,
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        write: (java.io.OutputStream) -> Unit,
    ): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.TITLE, title)
                put(MediaStore.Audio.Media.ARTIST, artist)
                put(MediaStore.Audio.Media.ALBUM_ARTIST, artist)
                if (album.isNotBlank()) {
                    put(MediaStore.Audio.Media.ALBUM, album)
                }
                if (durationMs > 0) {
                    put(MediaStore.Audio.Media.DURATION, durationMs)
                }
                put(
                    MediaStore.Audio.Media.RELATIVE_PATH,
                    downloadRelativePath(context),
                )
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                values,
            ) ?: throw IllegalStateException("无法写入本地音乐库")
            try {
                val output = resolver.openOutputStream(uri)
                    ?: throw IllegalStateException("无法写入本地音乐库")
                output.use(write)
                values.clear()
                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                // MediaStore 同名会自动加后缀，读回真实文件名给 .lrc 对齐。
                return runCatching {
                    resolver.query(
                        uri,
                        arrayOf(MediaStore.Audio.Media.DISPLAY_NAME),
                        null, null, null,
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    }
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: displayName
            } catch (error: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw error
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(
                    if (PlaybackDownloadSettingsStore.downloadDirectory(context) ==
                        PlaybackDownloadSettingsStore.DirectoryDownload
                    ) {
                        Environment.DIRECTORY_DOWNLOADS
                    } else {
                        Environment.DIRECTORY_MUSIC
                    },
                ),
                "SmartisanMusic",
            )
            if (!dir.exists()) dir.mkdirs()
            var file = File(dir, displayName)
            var suffix = 1
            while (file.exists()) {
                val dot = displayName.lastIndexOf('.')
                val stem = if (dot > 0) displayName.substring(0, dot) else displayName
                val ext = if (dot > 0) displayName.substring(dot) else ""
                file = File(dir, "$stem ($suffix)$ext")
                suffix += 1
            }
            try {
                file.outputStream().use(write)
            } catch (error: Throwable) {
                runCatching { file.delete() }
                throw error
            }
            MediaScannerConnection.scanFile(
                context,
                arrayOf(file.absolutePath),
                arrayOf(mime),
                null,
            )
            return file.name
        }
    }

    private fun fetchLyrics(context: Context, song: NeteaseSong): String {
        val native = runCatching { NeteaseApi.lyricInfo(song.id) }.getOrNull()
        if (native != null && native.first.isNotBlank()) return native.first
        if (native != null && native.third) return ""
        return runCatching {
            OnlinePlaybackResolver.resolveLyricViaLx(
                context, song.id, song.toOnlineMediaItem(),
            )?.first.orEmpty()
        }.getOrDefault("")
    }

    private fun fetchCover(coverUrl: String?): Pair<ByteArray, String>? {
        var url = coverUrl?.takeIf { it.isNotBlank() } ?: return null
        if (url.startsWith("http://")) url = "https://" + url.removePrefix("http://")
        url = if (url.contains("param=")) {
            url.replace(Regex("param=[^&]*"), "param=800y800")
        } else if (url.contains("music.126.net")) {
            url + (if (url.contains("?")) "&" else "?") + "param=800y800"
        } else {
            url
        }
        return runCatching {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 20_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0")
            }
            try {
                if (connection.responseCode !in 200..299) return@runCatching null
                val bytes = connection.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        if (out.size() > 5 * 1024 * 1024) return@runCatching null
                    }
                    out.toByteArray()
                }
                val mime = when {
                    bytes.size > 8 && bytes[0] == 0x89.toByte() &&
                        bytes[1] == 'P'.code.toByte() -> "image/png"
                    bytes.size > 3 && bytes[0] == 0xFF.toByte() &&
                        bytes[1] == 0xD8.toByte() -> "image/jpeg"
                    else -> return@runCatching null
                }
                bytes to mime
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    private fun buildLrc(
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        lyrics: String,
    ): String {
        val header = StringBuilder()
        if (!lyrics.contains("[ti:")) header.append("[ti:").append(title).append("]\n")
        if (!lyrics.contains("[ar:")) {
            header.append("[ar:").append(artist).append("]\n")
        }
        if (album.isNotBlank() && !lyrics.contains("[al:")) {
            header.append("[al:").append(album).append("]\n")
        }
        if (durationMs > 0 && !lyrics.contains("[length:")) {
            val totalSeconds = durationMs / 1000
            header.append("[length:")
                .append(String.format("%02d:%02d", totalSeconds / 60, totalSeconds % 60))
                .append("]\n")
        }
        return header.toString() + lyrics.trim() + "\n"
    }

    /** 同目录同名 .lrc：API 29+ 走 MediaStore Files 集合，低版本直写文件。 */
    private fun writeSidecarLyrics(context: Context, audioName: String, lrc: String) {
        val base = audioName.substringBeforeLast('.', audioName)
        val lrcName = "$base.lrc"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val relativePath = downloadRelativePath(context)
            val collection = MediaStore.Files.getContentUri("external")
            // 先删同名旧歌词，避免堆积 (1).lrc。
            runCatching {
                resolver.delete(
                    collection,
                    MediaStore.MediaColumns.DISPLAY_NAME + "=? AND " +
                        MediaStore.MediaColumns.RELATIVE_PATH + "=?",
                    arrayOf(
                        lrcName,
                        if (relativePath.startsWith(Environment.DIRECTORY_DOWNLOADS)) {
                            relativePath
                        } else {
                            Environment.DIRECTORY_DOWNLOADS + "/SmartisanMusic/"
                        },
                    ),
                )
            }
            // MediaStore Files 集合只允许 Download/Documents 主目录，
            // 音频在 Music/SmartisanMusic 时 .lrc 插入会被系统拒绝
            // （Primary directory Music not allowed）。此时歌词落
            // Download/SmartisanMusic，读取端 EmbeddedLyrics 同步兜底
            // 查该目录；内嵌标签歌词不受影响。
            val lrcRelativePath = if (relativePath.startsWith(
                    Environment.DIRECTORY_DOWNLOADS,
                )
            ) {
                relativePath
            } else {
                Environment.DIRECTORY_DOWNLOADS + "/SmartisanMusic"
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, lrcName)
                // text/plain 会让系统给 .lrc 追加 .txt 后缀，octet-stream 保原名。
                put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(MediaStore.MediaColumns.RELATIVE_PATH, lrcRelativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values)
                ?: throw IllegalStateException("无法写入歌词文件")
            try {
                val output = resolver.openOutputStream(uri)
                    ?: throw IllegalStateException("无法写入歌词文件")
                output.use { it.write(lrc.toByteArray(Charsets.UTF_8)) }
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (error: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw error
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(
                    if (PlaybackDownloadSettingsStore.downloadDirectory(context) ==
                        PlaybackDownloadSettingsStore.DirectoryDownload
                    ) {
                        Environment.DIRECTORY_DOWNLOADS
                    } else {
                        Environment.DIRECTORY_MUSIC
                    },
                ),
                "SmartisanMusic",
            )
            if (!dir.exists()) dir.mkdirs()
            File(dir, lrcName).writeText(lrc, Charsets.UTF_8)
        }
    }

    private fun downloadRelativePath(context: Context): String =
        if (PlaybackDownloadSettingsStore.downloadDirectory(context) ==
            PlaybackDownloadSettingsStore.DirectoryDownload
        ) {
            Environment.DIRECTORY_DOWNLOADS + "/SmartisanMusic"
        } else {
            Environment.DIRECTORY_MUSIC + "/SmartisanMusic"
        }

    /** 文件头嗅探真实格式：flac/m4a/mp3/ogg/wav。 */
    private fun sniffExtension(file: File): String? {
        val head = ByteArray(12)
        val read = runCatching {
            file.inputStream().use { it.read(head) }
        }.getOrDefault(0)
        if (read < 4) return null
        val ascii = { start: Int, length: Int ->
            String(head, start, length, Charsets.US_ASCII)
        }
        return when {
            ascii(0, 4) == "fLaC" -> "flac"
            read >= 8 && ascii(4, 4) == "ftyp" -> "m4a"
            ascii(0, 3) == "ID3" ||
                (head[0] == 0xFF.toByte() && (head[1].toInt() and 0xE0) == 0xE0) -> "mp3"
            ascii(0, 4) == "OggS" -> "ogg"
            ascii(0, 4) == "RIFF" -> "wav"
            else -> null
        }
    }

    private fun extensionOf(url: String): String {
        val path = runCatching { Uri.parse(url).path.orEmpty() }.getOrDefault("")
        val ext = path.substringAfterLast('.', "").lowercase()
        return if (ext in setOf("mp3", "flac", "m4a", "aac", "ogg", "wav", "ape")) {
            ext
        } else {
            "mp3"
        }
    }

    private fun mimeOf(extension: String): String = when (extension) {
        "flac" -> "audio/flac"
        "m4a", "aac" -> "audio/mp4"
        "ogg" -> "audio/ogg"
        "wav" -> "audio/wav"
        else -> "audio/mpeg"
    }

    private fun sanitizeFileName(name: String): String =
        name.replace(Regex("[/\\\\:*?\"<>|]"), " ").trim().ifBlank { "未知歌曲" }
}
