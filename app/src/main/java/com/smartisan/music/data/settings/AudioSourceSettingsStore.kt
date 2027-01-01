package com.smartisan.music.data.settings

import android.content.Context

/**
 * 原生音质档位（song/url/v1 的 level）。
 * [english] / [subtitle] / [badge] 只作档位窗口展示，badge 是该档
 * 官方所需会员等级（截图口径），不代表当前账号已开通。
 */
enum class NativeQuality(
    val level: String,
    val label: String,
    val lxQuality: String,
    val english: String,
    val subtitle: String,
    val badge: String?,
) {
    Standard("standard", "标准", "128k", "Standard", "128kbps", null),
    Higher("higher", "较高", "320k", "Higher", "192kbps", null),
    Exhigh("exhigh", "极高", "320k", "HQ", "320kbps", null),
    Lossless("lossless", "无损", "flac", "SQ", "高保真无损音质，最高48kHz/16bit", "VIP"),
    Hires("hires", "Hi-Res", "hires", "Hi-Res", "高解析度无损，最高192kHz/24bit", "VIP"),
    JyEffect("jyeffect", "高清臻音", "atmos_plus", "Spatial Audio", "高频细节还原与清晰沉浸感，96kHz/24bit", "VIP"),
    Vivid("vivid", "臻音全景声", "atmos_plus", "Audio Vivid", "沉浸三维空间音频，最高7.1.4声道", "SVIP"),
    Dolby("dolby", "杜比全景声", "atmos", "Dolby Atmos", "沉浸式空间音频，最高7.1.4声道", "SVIP"),
    JyMaster("jymaster", "超清母带", "master", "Master", "极致细节 192kHz/24bit", "SVIP"),
    Sky("sky", "沉浸环绕声", "atmos", "Surround Audio", "环绕音感 最高5.1声道", "SVIP"),
    ;

    companion object {
        fun fromPreference(value: String?): NativeQuality =
            entries.firstOrNull { it.level == value } ?: Exhigh

        fun fromLevel(value: String?): NativeQuality? =
            entries.firstOrNull { it.level == value?.lowercase() }
    }
}

data class AudioSourceSettings(
    val quality: NativeQuality = NativeQuality.Exhigh,
    /** LX 档位偏好（播放页选 LX 档时写入；null 时按原生档映射）。 */
    val preferredLxQuality: String? = null,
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
            preferredLxQuality = preferences.getString(LxQualityKey, null)
                ?.takeIf { it.isNotBlank() },
            autoFallback = true, // 恒开（ro 定：无开关）
            enabledScriptIds = readEnabledScriptIds(),
            localFirst = true, // 恒开（ro 定：无开关）
            metingEnabled = preferences.getBoolean(MetingEnabledKey, false),
            metingEndpoint = preferences.getString(MetingEndpointKey, "").orEmpty(),
            metingAuth = preferences.getString(MetingAuthKey, "").orEmpty(),
            metingBeforeLx = preferences.getBoolean(MetingBeforeLxKey, false),
        )

    fun setQuality(quality: NativeQuality, clearLxQuality: Boolean = true) {
        preferences.edit().apply {
            putString(QualityKey, quality.level)
            if (clearLxQuality) remove(LxQualityKey)
        }.apply()
    }

    fun setPreferredLxQuality(quality: String?) {
        preferences.edit().apply {
            if (quality.isNullOrBlank()) remove(LxQualityKey)
            else putString(LxQualityKey, quality)
        }.apply()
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
        const val LxQualityKey = "preferred_lx_quality"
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
