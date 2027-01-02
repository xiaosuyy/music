package com.smartisan.music.playback

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.media3.common.Player
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private const val PlaybackSessionStateStoreName = "playback_session_state"
private const val MediaIdSeparator = "\n"
private const val QueueItemSeparator = "\n"
private const val QueueItemFieldSeparator = "\t"

private val Context.playbackSessionStateDataStore by
    preferencesDataStore(name = PlaybackSessionStateStoreName)

internal data class PlaybackSessionSnapshot(
    val mediaIds: List<String> = emptyList(),
    val queueItems: List<PlaybackQueueSnapshotItem> = mediaIds.map { mediaId ->
        PlaybackQueueSnapshotItem(mediaId = mediaId)
    },
    val currentMediaId: String? = null,
    val currentIndex: Int = 0,
    val positionMs: Long = 0L,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val shuffleModeEnabled: Boolean = false,
)

internal data class PlaybackQueueSnapshotItem(
    val mediaId: String,
    val stableKey: String = "",
    // 在线歌曲元数据：本地库查不到在线条目，只存 mediaId 重启后队列
    // 恢复为空。存下重建 MediaItem 所需真实字段（标题/歌手/专辑/封面/
    // 时长/fee/来源），恢复时本地走曲库、在线按此重建。
    val onlineSongId: Long = 0L,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val coverUrl: String = "",
    val durationMs: Long = 0L,
    val fee: Int = 0,
    val sourcePlaylistId: Long = 0L,
    val sourceName: String = "",
    // 自定义网盘歌曲相对路径（重启后按此重建条目）。
    val webDavPath: String = "",
)

internal class PlaybackSessionStateStore(private val context: Context) {

    val snapshot: Flow<PlaybackSessionSnapshot> =
        context.playbackSessionStateDataStore.data.map { preferences ->
            val mediaIds = preferences[MediaIdsKey].orEmpty().decodeMediaIds()
            PlaybackSessionSnapshot(
                mediaIds = mediaIds,
                queueItems =
                    preferences[QueueItemsKey]
                        ?.decodeQueueItemsFromStore()
                        ?.takeIf(List<PlaybackQueueSnapshotItem>::isNotEmpty)
                        ?: mediaIds.map { mediaId -> PlaybackQueueSnapshotItem(mediaId = mediaId) },
                currentMediaId = preferences[CurrentMediaIdKey]?.takeIf(String::isNotBlank),
                currentIndex = preferences[CurrentIndexKey] ?: 0,
                positionMs = preferences[PositionMsKey] ?: 0L,
                repeatMode = preferences[RepeatModeKey] ?: Player.REPEAT_MODE_OFF,
                shuffleModeEnabled = preferences[ShuffleModeEnabledKey] ?: false,
            )
        }

    suspend fun load(): PlaybackSessionSnapshot = snapshot.first()

    suspend fun save(snapshot: PlaybackSessionSnapshot) {
        context.playbackSessionStateDataStore.edit { preferences ->
            preferences[MediaIdsKey] = snapshot.mediaIds.encodeMediaIds()
            preferences[QueueItemsKey] = snapshot.queueItems.encodeQueueItemsForStore()
            snapshot.currentMediaId?.let { currentMediaId ->
                preferences[CurrentMediaIdKey] = currentMediaId
            } ?: preferences.remove(CurrentMediaIdKey)
            preferences[CurrentIndexKey] = snapshot.currentIndex
            preferences[PositionMsKey] = snapshot.positionMs.coerceAtLeast(0L)
            preferences[RepeatModeKey] = snapshot.repeatMode
            preferences[ShuffleModeEnabledKey] = snapshot.shuffleModeEnabled
        }
    }
}

private fun List<String>.encodeMediaIds(): String {
    return asSequence().map(String::trim).filter(String::isNotEmpty).joinToString(MediaIdSeparator)
}

private fun String.decodeMediaIds(): List<String> {
    return lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
}

internal fun List<PlaybackQueueSnapshotItem>.encodeQueueItemsForStore(): String {
    val array = JSONArray()
    asSequence()
        .filter { item -> item.mediaId.isNotBlank() }
        .forEach { item ->
            array.put(
                JSONObject()
                    .put(QueueItemMediaIdKey, item.mediaId.trim())
                    .put(QueueItemStableKeyKey, item.stableKey.trim())
                    .put(QueueItemOnlineSongIdKey, item.onlineSongId)
                    .put(QueueItemTitleKey, item.title)
                    .put(QueueItemArtistKey, item.artist)
                    .put(QueueItemAlbumKey, item.album)
                    .put(QueueItemCoverUrlKey, item.coverUrl)
                    .put(QueueItemDurationMsKey, item.durationMs)
                    .put(QueueItemFeeKey, item.fee)
                    .put(QueueItemSourcePlaylistIdKey, item.sourcePlaylistId)
                    .put(QueueItemSourceNameKey, item.sourceName)
                    .put(QueueItemWebDavPathKey, item.webDavPath)
            )
        }
    return array.toString()
}

internal fun String.decodeQueueItemsFromStore(): List<PlaybackQueueSnapshotItem> {
    val rawValue = trim()
    if (rawValue.isEmpty()) {
        return emptyList()
    }
    if (rawValue.startsWith("[")) {
        return decodeJsonQueueItems(rawValue)
    }
    return decodeVersionOneQueueItems()
}

private fun String.decodeVersionOneQueueItems(): List<PlaybackQueueSnapshotItem> {
    return lineSequence()
        .mapNotNull { line ->
            val parts = line.split(QueueItemFieldSeparator, limit = 2)
            val mediaId = parts.getOrNull(0)?.trim().orEmpty()
            if (mediaId.isBlank()) {
                null
            } else {
                PlaybackQueueSnapshotItem(
                    mediaId = mediaId,
                    stableKey = parts.getOrNull(1)?.trim().orEmpty(),
                )
            }
        }
        .toList()
}

private fun decodeJsonQueueItems(rawValue: String): List<PlaybackQueueSnapshotItem> {
    val array = runCatching { JSONArray(rawValue) }.getOrNull() ?: return emptyList()
    return buildList {
        for (index in 0 until array.length()) {
            val root = array.optJSONObject(index) ?: continue
            val mediaId = root.optString(QueueItemMediaIdKey).trim()
            if (mediaId.isBlank()) {
                continue
            }
            add(
                PlaybackQueueSnapshotItem(
                    mediaId = mediaId,
                    stableKey = root.optString(QueueItemStableKeyKey).trim(),
                    onlineSongId = root.optLong(QueueItemOnlineSongIdKey),
                    title = root.optString(QueueItemTitleKey),
                    artist = root.optString(QueueItemArtistKey),
                    album = root.optString(QueueItemAlbumKey),
                    coverUrl = root.optString(QueueItemCoverUrlKey),
                    durationMs = root.optLong(QueueItemDurationMsKey),
                    fee = root.optInt(QueueItemFeeKey),
                    sourcePlaylistId = root.optLong(QueueItemSourcePlaylistIdKey),
                    sourceName = root.optString(QueueItemSourceNameKey),
                    webDavPath = root.optString(QueueItemWebDavPathKey),
                )
            )
        }
    }
}

private val MediaIdsKey = stringPreferencesKey("media_ids")
private val QueueItemsKey = stringPreferencesKey("queue_items")
private val CurrentMediaIdKey = stringPreferencesKey("current_media_id")
private val CurrentIndexKey = intPreferencesKey("current_index")
private val PositionMsKey = longPreferencesKey("position_ms")
private val RepeatModeKey = intPreferencesKey("repeat_mode")
private val ShuffleModeEnabledKey = booleanPreferencesKey("shuffle_mode_enabled")

private const val QueueItemMediaIdKey = "mediaId"
private const val QueueItemStableKeyKey = "stableKey"
private const val QueueItemOnlineSongIdKey = "onlineSongId"
private const val QueueItemTitleKey = "title"
private const val QueueItemArtistKey = "artist"
private const val QueueItemAlbumKey = "album"
private const val QueueItemCoverUrlKey = "coverUrl"
private const val QueueItemDurationMsKey = "durationMs"
private const val QueueItemFeeKey = "fee"
private const val QueueItemSourcePlaylistIdKey = "sourcePlaylistId"
private const val QueueItemSourceNameKey = "sourceName"
private const val QueueItemWebDavPathKey = "webDavPath"
