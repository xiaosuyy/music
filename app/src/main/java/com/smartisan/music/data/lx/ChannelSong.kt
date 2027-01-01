package com.smartisan.music.data.lx

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/**
 * 渠道搜索歌曲：来自已启用 LX 脚本声明渠道（kw/kg/tx/mg）的真实搜索结果。
 * 只可播放与下载，不进喜欢/歌单体系：mediaId/URI 与网易在线条目完全区分，
 * 不带网易 extra，喜欢/评论/百科/最近播放同步等网易路径不会误认它。
 * [musicInfo] 是喂给脚本 musicUrl 的扁平契约（与跨平台候选同一形状）。
 */
data class ChannelSong(
    val source: String,
    val songMid: String,
    val name: String,
    val singer: String,
    val albumName: String = "",
    val coverUrl: String? = null,
    val durationMs: Long = 0L,
    val musicInfo: Map<String, Any?> = emptyMap(),
) {
    val mediaId: String get() = channelMediaId(source, songMid)

    /** 解析拦截用 URI：lxchannel://<source>/<songMid 编码>。 */
    val uri: String
        get() = "$ChannelUriScheme://$source/${Uri.encode(songMid)}"

    fun toMediaItem(): MediaItem {
        val extras = Bundle().apply {
            putBoolean(ChannelExtraKey, true)
            putString(ChannelSourceKey, source)
            putString(ChannelSongMidKey, songMid)
            putString(ChannelSongJsonKey, toJson().toString())
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(name)
            .setArtist(singer)
            .setAlbumTitle(albumName)
            .setDurationMs(durationMs.takeIf { it > 0L })
            .setArtworkUri(coverUrl?.let(Uri::parse))
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setExtras(extras)
            .build()
        return MediaItem.Builder()
            .setMediaId(mediaId)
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

    fun toJson(): JSONObject = JSONObject()
        .put("source", source)
        .put("songMid", songMid)
        .put("name", name)
        .put("singer", singer)
        .put("albumName", albumName)
        .put("coverUrl", coverUrl ?: JSONObject.NULL)
        .put("durationMs", durationMs)
        .put("musicInfo", musicInfo.toJsonValue())

    companion object {
        fun fromJson(json: JSONObject): ChannelSong? {
            val source = json.optString("source")
            val songMid = json.optString("songMid")
            if (source.isBlank() || songMid.isBlank()) return null
            return ChannelSong(
                source = source,
                songMid = songMid,
                name = json.optString("name"),
                singer = json.optString("singer"),
                albumName = json.optString("albumName"),
                coverUrl = json.optString("coverUrl").takeIf { it.isNotBlank() },
                durationMs = json.optLong("durationMs"),
                musicInfo = (json.optJSONObject("musicInfo")?.toHostMap()).orEmpty(),
            )
        }
    }
}

const val ChannelUriScheme: String = "lxchannel"
const val ChannelMediaIdPrefix: String = "lx-channel-"
const val ChannelExtraKey: String = "com.smartisan.music.extra.LX_CHANNEL"
const val ChannelSourceKey: String = "com.smartisan.music.extra.LX_CHANNEL_SOURCE"
const val ChannelSongMidKey: String = "com.smartisan.music.extra.LX_CHANNEL_SONG_MID"
const val ChannelSongJsonKey: String = "com.smartisan.music.extra.LX_CHANNEL_SONG_JSON"

/** 可搜索渠道（有真实搜索实现的 LX 平台码；wy 为默认渠道不在此列）。 */
val SearchableChannelSources: List<String> = listOf("kw", "kg", "tx", "mg")

fun channelMediaId(source: String, songMid: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest("$source|$songMid".toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
        .take(24)
    return "$ChannelMediaIdPrefix$source-$digest"
}

fun isChannelMediaItem(item: MediaItem): Boolean {
    if (item.mediaId.startsWith(ChannelMediaIdPrefix)) return true
    return item.requestMetadata.extras?.getBoolean(ChannelExtraKey, false) == true ||
        item.mediaMetadata.extras?.getBoolean(ChannelExtraKey, false) == true
}

/** 从队列条目 extras 还原渠道歌曲（控制器往返后 extras 可能被剥，调用方再查存储）。 */
fun channelSongFromItem(item: MediaItem): ChannelSong? {
    val json = item.requestMetadata.extras?.getString(ChannelSongJsonKey)
        ?: item.mediaMetadata.extras?.getString(ChannelSongJsonKey)
        ?: return null
    return runCatching { ChannelSong.fromJson(JSONObject(json)) }.getOrNull()
}

/**
 * 渠道歌曲持久化：播放解析（loader 线程）与队列恢复时按 mediaId 取回
 * musicInfo，不依赖条目 extras 是否还在。上限 300 首，超出丢最旧。
 */
object ChannelSongStore {
    private const val PreferencesName = "lx_channel_songs"
    private const val IndexKey = "songs"
    private const val MaxSongs = 300

    @Synchronized
    fun remember(context: Context, songs: List<ChannelSong>) {
        if (songs.isEmpty()) return
        val preferences = prefs(context)
        val existing = readAll(preferences)
        val merged = LinkedHashMap<String, ChannelSong>()
        existing.forEach { merged[it.mediaId] = it }
        songs.forEach { merged[it.mediaId] = it }
        val kept = merged.values.toList().takeLast(MaxSongs)
        val array = JSONArray()
        kept.forEach { array.put(it.toJson()) }
        preferences.edit().putString(IndexKey, array.toString()).apply()
    }

    fun find(context: Context, mediaId: String): ChannelSong? =
        readAll(prefs(context)).firstOrNull { it.mediaId == mediaId }

    private fun prefs(context: Context) =
        context.applicationContext
            .getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)

    private fun readAll(
        preferences: android.content.SharedPreferences,
    ): List<ChannelSong> {
        val raw = preferences.getString(IndexKey, null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { ChannelSong.fromJson(it) }?.let(::add)
            }
        }
    }
}

// ---- musicInfo Map <-> JSON（只含 String/Number/Boolean/null/Map/List） ----

internal fun Map<String, Any?>.toJsonValue(): JSONObject {
    val obj = JSONObject()
    forEach { (key, value) -> obj.put(key, value.toJsonValue()) }
    return obj
}

private fun Any?.toJsonValue(): Any = when (this) {
    null -> JSONObject.NULL
    is Map<*, *> -> JSONObject().also { obj ->
        forEach { (k, v) -> obj.put(k.toString(), v.toJsonValue()) }
    }
    is List<*> -> JSONArray().also { array -> forEach { array.put(it.toJsonValue()) } }
    is String, is Number, is Boolean -> this
    else -> toString()
}

internal fun JSONObject.toHostMap(): Map<String, Any?> = buildMap {
    keys().forEach { key -> put(key, opt(key).toHostValue()) }
}

private fun Any?.toHostValue(): Any? = when (this) {
    null, JSONObject.NULL -> null
    is JSONObject -> toHostMap()
    is JSONArray -> buildList { for (i in 0 until length()) add(opt(i).toHostValue()) }
    else -> this
}
