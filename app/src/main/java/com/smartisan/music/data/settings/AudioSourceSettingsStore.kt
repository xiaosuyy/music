package com.smartisan.music.data.settings

import android.content.Context

/** 原生网易音质档位（song/url/v1 的 level）。 */
enum class NativeQuality(val level: String, val label: String, val lxQuality: String) {
    Standard("standard", "标准", "128k"),
    Exhigh("exhigh", "极高", "320k"),
    Lossless("lossless", "无损", "flac"),
    ;

    companion object {
        fun fromPreference(value: String?): NativeQuality =
            entries.firstOrNull { it.level == value } ?: Exhigh
    }
}

data class AudioSourceSettings(
    val quality: NativeQuality = NativeQuality.Exhigh,
    /** 自动换源兜底：开才允许跨平台搜索并把歌名/歌手发给脚本与第三方搜索。 */
    val autoFallback: Boolean = true,
    /** 当前同时启用的 LX 脚本 id（按启用顺序；可多个同时竞速）。 */
    val enabledScriptIds: List<String> = emptyList(),
    /** 本地优先：在线歌曲先查本地库，同一首歌本地有就播本地文件。 */
    val localFirst: Boolean = true,
    /** Meting API 音源开关（需填服务地址）。 */
    val metingEnabled: Boolean = false,
    /** Meting 服务地址（用户自填，可为自建端点）。 */
    val metingEndpoint: String = "",
    /** Meting 鉴权参数（可选，对应 auth）。 */
    val metingAuth: String = "",
    /** Meting 优先级：true = 原生失败后先 Meting 再 LX；false = 先 LX 再 Meting。 */
    val metingBeforeLx: Boolean = false,
)

/**
 * 音源设置：同步 SharedPreferences，播放解析在 loader 线程上要同步读。
 */
class AudioSourceSettingsStore(context: Context) {
    private val preferences =
        context.applicationContext.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)

    fun current(): AudioSourceSettings =
        AudioSourceSettings(
            quality = NativeQuality.fromPreference(preferences.getString(QualityKey, null)),
            autoFallback = true, // 恒开（ro 定：无开关）
            enabledScriptIds = readEnabledScriptIds(),
            localFirst = true, // 恒开（ro 定：无开关）
            metingEnabled = preferences.getBoolean(MetingEnabledKey, false),
            metingEndpoint = preferences.getString(MetingEndpointKey, "").orEmpty(),
            metingAuth = preferences.getString(MetingAuthKey, "").orEmpty(),
            metingBeforeLx = preferences.getBoolean(MetingBeforeLxKey, false),
        )

    fun setQuality(quality: NativeQuality) {
        preferences.edit().putString(QualityKey, quality.level).apply()
    }

    fun setAutoFallback(enabled: Boolean) {
        preferences.edit().putBoolean(AutoFallbackKey, enabled).apply()
    }

    fun setLocalFirst(enabled: Boolean) {
        preferences.edit().putBoolean(LocalFirstKey, enabled).apply()
    }

    /** 单独开关一个脚本，不影响其它已启用脚本。 */
    fun setScriptEnabled(scriptId: String, enabled: Boolean) {
        synchronized(EnabledScriptsLock) {
            val updated = readEnabledScriptIds().toMutableList()
            if (enabled) {
                if (scriptId !in updated) updated += scriptId
            } else {
                updated.remove(scriptId)
            }
            preferences.edit().apply {
                if (updated.isEmpty()) {
                    remove(EnabledScriptsKey)
                    remove(EnabledScriptKey)
                } else {
                    putString(EnabledScriptsKey, updated.joinToString(","))
                    // 旧单脚本键保留首个启用项，旧版本降级时仍有一个可用脚本。
                    putString(EnabledScriptKey, updated.first())
                }
            }.apply()
        }
    }

    private fun readEnabledScriptIds(): List<String> {
        val stored = preferences.getString(EnabledScriptsKey, null)
        if (stored != null) {
            return stored.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        }
        // 旧版本只存一个启用脚本，升级后原样迁移为单元素集合。
        return listOfNotNull(preferences.getString(EnabledScriptKey, null)?.takeIf { it.isNotBlank() })
    }

    fun setMetingEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(MetingEnabledKey, enabled).apply()
    }

    fun setMetingEndpoint(endpoint: String) {
        preferences.edit().putString(MetingEndpointKey, endpoint.trim()).apply()
    }

    fun setMetingAuth(auth: String) {
        preferences.edit().putString(MetingAuthKey, auth.trim()).apply()
    }

    fun setMetingBeforeLx(beforeLx: Boolean) {
        preferences.edit().putBoolean(MetingBeforeLxKey, beforeLx).apply()
    }

    private companion object {
        const val PreferencesName = "audio_source_settings"
        const val QualityKey = "native_quality"
        const val AutoFallbackKey = "auto_fallback"
        const val EnabledScriptKey = "enabled_lx_script"
        const val EnabledScriptsKey = "enabled_lx_scripts"
        private val EnabledScriptsLock = Any()
        const val LocalFirstKey = "local_first"
        const val MetingEnabledKey = "meting_enabled"
        const val MetingEndpointKey = "meting_endpoint"
        const val MetingAuthKey = "meting_auth"
        const val MetingBeforeLxKey = "meting_before_lx"
    }
}
