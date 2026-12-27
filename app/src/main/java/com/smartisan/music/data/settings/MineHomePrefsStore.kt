package com.smartisan.music.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private const val MineHomePrefsStoreName = "mine_home_prefs"

private val Context.mineHomePrefsDataStore by preferencesDataStore(
    name = MineHomePrefsStoreName,
)

/**
 * 云端「我的」首页本地偏好（按账号 uid 分键，换账号互不串扰）：
 * 听歌排行是否置顶、歌单置顶顺序（本地排序，不改云端歌单顺序）、
 * 每日签到日期（yyyy-MM-dd，跨天后与今天不一致即恢复「签到」按钮）。
 */
class MineHomePrefsStore(
    private val context: Context,
) {
    fun recordPinned(userId: Long): Flow<Boolean> =
        context.mineHomePrefsDataStore.data
            .map { preferences -> preferences[recordPinnedKey(userId)] ?: false }
            .distinctUntilChanged()

    suspend fun setRecordPinned(userId: Long, pinned: Boolean) {
        context.mineHomePrefsDataStore.edit { preferences ->
            preferences[recordPinnedKey(userId)] = pinned
        }
    }

    /** 置顶歌单 id（置顶先后顺序，列表排序时整体排在未置顶之前）。 */
    fun pinnedPlaylistIds(userId: Long): Flow<List<Long>> =
        context.mineHomePrefsDataStore.data
            .map { preferences ->
                preferences[pinnedPlaylistsKey(userId)]
                    ?.split(",")
                    ?.mapNotNull { it.trim().toLongOrNull() }
                    ?.filter { it > 0L }
                    ?.distinct()
                    .orEmpty()
            }
            .distinctUntilChanged()

    suspend fun setPlaylistPinned(userId: Long, playlistId: Long, pinned: Boolean) {
        if (playlistId <= 0L) return
        context.mineHomePrefsDataStore.edit { preferences ->
            val key = pinnedPlaylistsKey(userId)
            val current = preferences[key]
                ?.split(",")
                ?.mapNotNull { it.trim().toLongOrNull() }
                ?.filter { it > 0L }
                ?.distinct()
                .orEmpty()
            val updated = if (pinned) {
                if (playlistId in current) current else current + playlistId
            } else {
                current - playlistId
            }
            preferences[key] = updated.joinToString(",")
        }
    }

    /** 最近一次签到成功/已签到的本地日期（yyyy-MM-dd），未签过为 null。 */
    fun signedDate(userId: Long): Flow<String?> =
        context.mineHomePrefsDataStore.data
            .map { preferences -> preferences[signedDateKey(userId)] }
            .distinctUntilChanged()

    suspend fun setSignedDate(userId: Long, date: String) {
        context.mineHomePrefsDataStore.edit { preferences ->
            preferences[signedDateKey(userId)] = date
        }
    }

    private fun recordPinnedKey(userId: Long) =
        booleanPreferencesKey("record_pinned_$userId")

    private fun pinnedPlaylistsKey(userId: Long) =
        stringPreferencesKey("pinned_playlists_$userId")

    private fun signedDateKey(userId: Long) =
        stringPreferencesKey("signed_date_$userId")
}
