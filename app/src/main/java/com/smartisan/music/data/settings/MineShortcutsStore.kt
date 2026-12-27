package com.smartisan.music.data.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private const val MineShortcutsStoreName = "mine_shortcuts"

private val Context.mineShortcutsDataStore by preferencesDataStore(
    name = MineShortcutsStoreName,
)

/**
 * 云端「我的」快捷入口选择与顺序（最多 4 个），DataStore 持久化。
 * 只存功能 id 字符串，UI 层映射到真实入口；未知 id 在 UI 层过滤。
 */
class MineShortcutsStore(
    private val context: Context,
) {
    /** null = 从未编辑过，UI 用默认四项。 */
    val shortcutIds: Flow<List<String>?> = context.mineShortcutsDataStore.data
        .map { preferences ->
            preferences[ShortcutIdsKey]
                ?.split(",")
                ?.map(String::trim)
                ?.filter(String::isNotBlank)
                ?.distinct()
                ?.take(MaxMineShortcuts)
        }
        .distinctUntilChanged()

    suspend fun setShortcutIds(ids: List<String>) {
        val sanitized = ids.filter(String::isNotBlank).distinct().take(MaxMineShortcuts)
        context.mineShortcutsDataStore.edit { preferences ->
            preferences[ShortcutIdsKey] = sanitized.joinToString(",")
        }
    }

    companion object {
        const val MaxMineShortcuts = 4
        private val ShortcutIdsKey = stringPreferencesKey("shortcut_ids")
    }
}
