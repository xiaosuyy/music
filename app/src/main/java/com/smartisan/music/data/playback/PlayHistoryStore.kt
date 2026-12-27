package com.smartisan.music.data.playback

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.smartisan.music.data.online.NeteaseSong
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

/**
 * 最近播放历史（本地持久化）。
 *
 * 每首歌真正开始播放后由 PlaybackService 写入：同一首去重移到最前，
 * 上限 200 首，记录播放时间。在线歌存网易云 id 与展示字段（最近播放页
 * 可直接点播、与云端 record 合并去重）；本地歌存本地 mediaId。
 */
data class PlayHistoryEntry(
    /** 去重键：在线 "online-<id>"，本地 "local-<mediaId>"。 */
    val key: String,
    val onlineSongId: Long = 0L,
    val localMediaId: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val coverUrl: String? = null,
    val durationMs: Long = 0L,
    val playedAtMs: Long = 0L,
) {
    val isOnline: Boolean get() = onlineSongId > 0L

    fun toNeteaseSong(): NeteaseSong = NeteaseSong(
        id = onlineSongId,
        name = title,
        artistText = artist,
        albumName = album,
        coverUrl = coverUrl,
        durationMs = durationMs,
    )
}

private val Context.playHistoryDataStore by preferencesDataStore(name = "play_history")

class PlayHistoryStore(context: Context) {

    private val appContext = context.applicationContext

    val entries: Flow<List<PlayHistoryEntry>> =
        appContext.playHistoryDataStore.data.map { preferences ->
            decodePlayHistory(preferences[EntriesKey].orEmpty())
        }

    suspend fun current(): List<PlayHistoryEntry> = entries.first()

    /** 写入一首刚开始播放的歌：去重移到最前，超上限截断。 */
    suspend fun record(entry: PlayHistoryEntry) {
        if (entry.key.isBlank() || entry.title.isBlank()) return
        appContext.playHistoryDataStore.edit { preferences ->
            val current = decodePlayHistory(preferences[EntriesKey].orEmpty())
            val merged = mergePlayHistoryEntry(current, entry)
            preferences[EntriesKey] = encodePlayHistory(merged)
        }
    }

    suspend fun clear() {
        appContext.playHistoryDataStore.edit { it.remove(EntriesKey) }
    }

    private companion object {
        val EntriesKey = stringPreferencesKey("entries")
    }
}

internal const val MaxPlayHistoryEntries = 200

internal fun mergePlayHistoryEntry(
    current: List<PlayHistoryEntry>,
    entry: PlayHistoryEntry,
): List<PlayHistoryEntry> =
    (listOf(entry) + current.filter { it.key != entry.key })
        .sortedByDescending { it.playedAtMs }
        .take(MaxPlayHistoryEntries)

internal fun encodePlayHistory(entries: List<PlayHistoryEntry>): String {
    val array = JSONArray()
    entries.take(MaxPlayHistoryEntries).forEach { entry ->
        array.put(
            JSONObject()
                .put("key", entry.key)
                .put("onlineId", entry.onlineSongId)
                .put("localId", entry.localMediaId)
                .put("title", entry.title)
                .put("artist", entry.artist)
                .put("album", entry.album)
                .put("cover", entry.coverUrl ?: JSONObject.NULL)
                .put("durationMs", entry.durationMs)
                .put("playedAtMs", entry.playedAtMs),
        )
    }
    return array.toString()
}

internal fun decodePlayHistory(raw: String): List<PlayHistoryEntry> {
    if (raw.isBlank()) return emptyList()
    val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
    val seen = mutableSetOf<String>()
    return buildList {
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val key = item.optString("key")
            if (key.isBlank() || !seen.add(key)) continue
            add(
                PlayHistoryEntry(
                    key = key,
                    onlineSongId = item.optLong("onlineId"),
                    localMediaId = item.optString("localId"),
                    title = item.optString("title"),
                    artist = item.optString("artist"),
                    album = item.optString("album"),
                    coverUrl = item.optString("cover").takeIf {
                        it.isNotBlank() && it != "null"
                    },
                    durationMs = item.optLong("durationMs"),
                    playedAtMs = item.optLong("playedAtMs"),
                ),
            )
        }
    }.sortedByDescending { it.playedAtMs }.take(MaxPlayHistoryEntries)
}

/**
 * 最近播放合并：本地历史（在线条目，带真实播放时间）与云端 record 合并，
 * 按歌曲 id 去重。本地条目在前（时间倒序，刚播的立即出现在最前），
 * 云端独有歌曲按云端顺序接在后面；本地条目优先用云端同 id 的完整字段
 * （封面/徽标等），本地字段只作云端缺失时的兜底。
 */
internal fun mergeRecentSongs(
    localEntries: List<PlayHistoryEntry>,
    cloudSongs: List<NeteaseSong>,
): List<NeteaseSong> {
    val cloudById = cloudSongs.associateBy { it.id }
    val seen = mutableSetOf<Long>()
    return buildList {
        localEntries
            .filter { it.isOnline }
            .sortedByDescending { it.playedAtMs }
            .forEach { entry ->
                if (seen.add(entry.onlineSongId)) {
                    add(cloudById[entry.onlineSongId] ?: entry.toNeteaseSong())
                }
            }
        cloudSongs.forEach { song ->
            if (seen.add(song.id)) add(song)
        }
    }
}
