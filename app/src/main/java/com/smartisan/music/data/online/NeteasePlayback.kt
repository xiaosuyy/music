package com.smartisan.music.data.online

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

/** 在线歌曲的 mediaId 前缀，播放会话据此把这类条目视为可直接播放的 URL 条目。 */
const val OnlineNeteaseMediaIdPrefix: String = "online-netease-"

/** 标记在线条目的 Bundle key，避免只靠字符串前缀判断。 */
const val OnlineNeteaseExtraKey: String = "com.smartisan.music.extra.ONLINE_NETEASE"

const val OnlineNeteaseSongIdKey: String = "com.smartisan.music.extra.ONLINE_NETEASE_SONG_ID"

/** 来源歌单 id（心动模式 intelligence 需要 playlistId+startMusicId）。 */
const val OnlineSourcePlaylistIdKey: String =
    "com.smartisan.music.extra.ONLINE_SOURCE_PLAYLIST_ID"

fun onlineSourcePlaylistId(item: MediaItem): Long? =
    (item.requestMetadata.extras?.getLong(OnlineSourcePlaylistIdKey) ?: 0L)
        .takeIf { it > 0L }

/** 歌曲 fee 原始字段（1=VIP 专享）；队列 VIP 徽标只认这个真实字段。 */
const val OnlineFeeKey: String = "com.smartisan.music.extra.ONLINE_FEE"

/** 队列来源名（歌单名/每日推荐/专辑名等，播放时由真实页面标题写入）。 */
const val OnlineSourceNameKey: String = "com.smartisan.music.extra.ONLINE_SOURCE_NAME"

fun onlineFee(item: MediaItem): Int =
    item.requestMetadata.extras?.getInt(OnlineFeeKey, 0) ?: 0

fun onlineSourceName(item: MediaItem): String? =
    item.requestMetadata.extras?.getString(OnlineSourceNameKey)?.takeIf { it.isNotBlank() }

fun isOnlineNeteaseMediaItem(item: MediaItem): Boolean {
    if (item.mediaId.startsWith(OnlineNeteaseMediaIdPrefix)) return true
    return item.requestMetadata.extras?.getBoolean(OnlineNeteaseExtraKey, false) == true
}

fun onlineNeteaseSongId(item: MediaItem): Long? {
    val direct = item.requestMetadata.extras?.getLong(OnlineNeteaseSongIdKey) ?: 0L
    if (direct > 0L) return direct
    return item.mediaId.removePrefix(OnlineNeteaseMediaIdPrefix).toLongOrNull()
}

/** 把在线歌曲转成可直接交给 Media3 的条目：媒体地址用网易云外链，封面走 CDN。 */
fun NeteaseSong.toOnlineMediaItem(sourcePlaylistId: Long = 0L, sourceName: String? = null): MediaItem {
    val extras = Bundle().apply {
        putBoolean(OnlineNeteaseExtraKey, true)
        putLong(OnlineNeteaseSongIdKey, id)
        if (sourcePlaylistId > 0L) putLong(OnlineSourcePlaylistIdKey, sourcePlaylistId)
        if (fee != 0) putInt(OnlineFeeKey, fee)
        sourceName?.takeIf { it.isNotBlank() }?.let { putString(OnlineSourceNameKey, it) }
    }
    val metadata = MediaMetadata.Builder()
        .setTitle(name)
        .setArtist(artistText)
        .setAlbumTitle(albumName)
        .setDurationMs(durationMs.takeIf { it > 0L })
        .setArtworkUri(coverUrl?.let(android.net.Uri::parse))
        .setIsBrowsable(false)
        .setIsPlayable(true)
        .setExtras(extras)
        .build()
    return MediaItem.Builder()
        .setMediaId(OnlineNeteaseMediaIdPrefix + id)
        .setUri(NeteaseApi.songUrl(id))
        .setMediaMetadata(metadata)
        .setRequestMetadata(
            MediaItem.RequestMetadata.Builder()
                .setMediaUri(android.net.Uri.parse(NeteaseApi.songUrl(id)))
                .setExtras(extras)
                .build(),
        )
        .build()
}

fun List<NeteaseSong>.toOnlineMediaItems(
    sourcePlaylistId: Long = 0L,
    sourceName: String? = null,
): List<MediaItem> = map { it.toOnlineMediaItem(sourcePlaylistId, sourceName) }
