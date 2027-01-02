package com.smartisan.music.data.webdav

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import java.security.MessageDigest

/**
 * 自定义网盘歌曲：URI 用 musicwebdav:// 拦截 scheme，播放解析时
 * 按当前配置拼真实地址并注入 Authorization 头（密码不进条目/队列快照）。
 * mediaId 只含路径哈希，不带服务器与账号信息。
 */
const val WebDavUriScheme: String = "musicwebdav"
const val WebDavMediaIdPrefix: String = "webdav-"
const val WebDavExtraKey: String = "com.smartisan.music.extra.WEBDAV"
const val WebDavPathKey: String = "com.smartisan.music.extra.WEBDAV_PATH"

fun webDavMediaId(segments: List<String>): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(segments.joinToString("/").toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
        .take(24)
    return WebDavMediaIdPrefix + digest
}

fun isWebDavMediaItem(item: MediaItem): Boolean {
    if (item.mediaId.startsWith(WebDavMediaIdPrefix)) return true
    return item.requestMetadata.extras?.getBoolean(WebDavExtraKey, false) == true ||
        item.mediaMetadata.extras?.getBoolean(WebDavExtraKey, false) == true
}

/** 文件名去扩展名作歌名；「歌手 - 歌名」形态拆歌手。 */
fun webDavTitleArtist(fileName: String): Pair<String, String> {
    val base = fileName.substringBeforeLast('.', fileName).trim()
    val parts = base.split(" - ", limit = 2)
    return if (parts.size == 2 && parts.all { it.isNotBlank() }) {
        parts[1].trim() to parts[0].trim()
    } else {
        base to ""
    }
}

fun WebDavEntry.toWebDavMediaItem(): MediaItem {
    val (title, artist) = webDavTitleArtist(name)
    val uri = "$WebDavUriScheme:///" +
        segments.joinToString("/") { Uri.encode(it) }
    val extras = Bundle().apply {
        putBoolean(WebDavExtraKey, true)
        putString(WebDavPathKey, segments.joinToString("/"))
        putString(
            com.smartisan.music.data.online.OnlineSourceNameKey,
            "自定义网盘",
        )
    }
    val metadata = MediaMetadata.Builder()
        .setTitle(title.ifBlank { name })
        .setArtist(artist.ifBlank { "自定义网盘" })
        .setAlbumTitle(segments.dropLast(1).lastOrNull().orEmpty())
        .setIsBrowsable(false)
        .setIsPlayable(true)
        .setExtras(extras)
        .build()
    return MediaItem.Builder()
        .setMediaId(webDavMediaId(segments))
        .setUri(uri)
        .setMediaMetadata(metadata)
        .setRequestMetadata(
            MediaItem.RequestMetadata.Builder()
                .setMediaUri(Uri.parse(uri))
                .setExtras(extras)
                .build(),
        )
        .build()
}

/** 解析拦截：musicwebdav URI → 相对路径段，非网盘返回 null。 */
fun webDavUriSegments(uri: Uri): List<String>? {
    if (uri.scheme != WebDavUriScheme) return null
    val segments = uri.pathSegments.orEmpty().filter { it.isNotEmpty() }
    return segments.takeIf { it.isNotEmpty() }
}
