package com.smartisan.music.data.online

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.smartisan.music.playback.OnlinePlaybackResolver
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * 把在线歌曲真实下载进本地库：走现有解析链（本地优先命中说明本地已有，
 * 直接提示不重复下），http 地址流式写入 MediaStore（API 29+，IS_PENDING），
 * 低版本写公共 Music 目录并触发媒体扫描。进度按字节回调，失败删半成品。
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
    ): Outcome {
        val resolved = OnlinePlaybackResolver.resolve(
            context,
            song.id,
            song.toOnlineMediaItem(),
        )
        if (!resolved.url.startsWith("http://") && !resolved.url.startsWith("https://")) {
            // 本地优先命中：本地库已有同一首歌，不重复下载。
            return Outcome.AlreadyLocal
        }
        val extension = extensionOf(resolved.url)
        val baseName = sanitizeFileName(
            song.artistText.ifBlank { "未知歌手" } + " - " + song.name.ifBlank { "未知歌曲" },
        )
        val displayName = "$baseName.$extension"
        val mime = mimeOf(extension)

        val connection = (URL(resolved.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36",
            )
            resolved.headers.forEach { (key, value) -> setRequestProperty(key, value) }
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("下载失败（HTTP $code）")
            }
            val total = connection.contentLengthLong
            connection.inputStream.use { input ->
                writeToLibrary(context, displayName, mime, song) { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    var lastPercent = -2
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        val percent =
                            if (total > 0) ((done * 100) / total).toInt() else -1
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
        } finally {
            connection.disconnect()
        }
        onProgress(100)
        return Outcome.Saved(displayName)
    }

    private fun writeToLibrary(
        context: Context,
        displayName: String,
        mime: String,
        song: NeteaseSong,
        write: (java.io.OutputStream) -> Unit,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.TITLE, song.name)
                put(MediaStore.Audio.Media.ARTIST, song.artistText)
                if (song.albumName.isNotBlank()) {
                    put(MediaStore.Audio.Media.ALBUM, song.albumName)
                }
                if (song.durationMs > 0) {
                    put(MediaStore.Audio.Media.DURATION, song.durationMs)
                }
                put(
                    MediaStore.Audio.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_MUSIC + "/SmartisanMusic",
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
            } catch (error: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw error
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_MUSIC,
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
