package com.smartisan.music.data.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private const val PlaybackSettingsStoreName = "playback_settings"

private val Context.playbackSettingsDataStore by preferencesDataStore(
    name = PlaybackSettingsStoreName,
)

data class PlaybackSettings(
    val scratchEnabled: Boolean = true,
    val hidePlayerAxisEnabled: Boolean = false,
    val popcornSoundEnabled: Boolean = false,
    val audioFxEnabled: Boolean = false,
    val audioFxPreset: AudioFxPreset = AudioFxPreset.Original,
    val audioFxCustomGainDbPoints: List<Float> = AudioFxDefaultCustomGainDbPoints,
    /** 智能过渡：曲尾淡出 + 下一曲淡入（音量渐变），队列弹层开关持久化。 */
    val smartTransitionEnabled: Boolean = false,
    /** 音量均衡（LoudnessEnhancer）。 */
    val volumeBalanceEnabled: Boolean = false,
    /** 淡入淡出：切歌/曲尾音量交叉过渡。 */
    val crossfadeEnabled: Boolean = false,
    /** 歌词字号（sp），播放详情更多里调节，上下限见 LyricsFontSizeMinSp/MaxSp。 */
    val lyricsFontSizeSp: Float = LyricsFontSizeDefaultSp,
    /** 状态栏歌词：开关/中心位置横向比例/纵向比例/宽度比例/颜色 ARGB。 */
    val statusBarLyricsEnabled: Boolean = false,
    val statusBarLyricsOffsetX: Float = 0.5f,
    val statusBarLyricsOffsetY: Float = 0.15f,
    val statusBarLyricsWidth: Float = 0.35f,
    val statusBarLyricsColorArgb: Int = StatusBarLyricsDefaultColorArgb,
    /** 桌面歌词悬浮窗：开关/锁定（锁定固定不可拖，未锁定可拖）/位置 px。 */
    val desktopLyricsEnabled: Boolean = false,
    val desktopLyricsLocked: Boolean = false,
    val desktopLyricsX: Int = -1,
    val desktopLyricsY: Int = -1,
    /** 桌面歌词字体大小 sp / 颜色 ARGB / 是否带翻译行。 */
    val desktopLyricsFontSizeSp: Float = DesktopLyricsFontSizeDefaultSp,
    val desktopLyricsColorArgb: Int = DesktopLyricsDefaultColorArgb,
    val desktopLyricsShowTranslation: Boolean = false,
    /** 允许与其他应用同时播放：开启后不请求/不响应音频焦点。 */
    val allowSimultaneousPlaybackEnabled: Boolean = false,
)

internal const val StatusBarLyricsDefaultColorArgb: Int = 0xFFF08A6B.toInt()
internal const val DesktopLyricsDefaultColorArgb: Int = 0xFFFFFFFF.toInt()
internal const val DesktopLyricsFontSizeMinSp = 12f
internal const val DesktopLyricsFontSizeMaxSp = 28f
internal const val DesktopLyricsFontSizeDefaultSp = 17f

internal const val LyricsFontSizeMinSp = 11f
internal const val LyricsFontSizeMaxSp = 22f
internal const val LyricsFontSizeDefaultSp = 14f

enum class AudioFxPreset(
    val preferenceValue: String,
) {
    Original("original"),
    Bass("bass"),
    Clear("clear"),
    Vocal("vocal"),
    Rock("rock"),
    Custom("custom");

    companion object {
        fun fromPreference(value: String?): AudioFxPreset {
            return entries.firstOrNull { preset -> preset.preferenceValue == value } ?: Original
        }
    }
}

internal const val AudioFxBandCount = 5
internal const val AudioFxMinGainDb = -12f
internal const val AudioFxMaxGainDb = 12f
internal val AudioFxDefaultCustomGainDbPoints = listOf(2.0f, 0.8f, 2.8f, 1.7f, 0.9f)

internal fun normalizeAudioFxGainDbPoints(gains: List<Float>): List<Float> {
    return List(AudioFxBandCount) { index ->
        (gains.getOrNull(index) ?: AudioFxDefaultCustomGainDbPoints[index])
            .coerceIn(AudioFxMinGainDb, AudioFxMaxGainDb)
    }
}

internal fun PlaybackSettings.activeAudioFxGainDbPoints(): FloatArray {
    return audioFxPreset.equalizerGainDbPoints(audioFxCustomGainDbPoints)
}

internal fun AudioFxPreset.equalizerGainDbPoints(
    customGainDbPoints: List<Float> = AudioFxDefaultCustomGainDbPoints,
): FloatArray {
    return when (this) {
        AudioFxPreset.Original -> floatArrayOf(0f, 0f, 0f, 0f, 0f)
        AudioFxPreset.Bass -> floatArrayOf(5.5f, 3.2f, 0.3f, -0.8f, 0f)
        AudioFxPreset.Clear -> floatArrayOf(-1.8f, -0.6f, 1.6f, 3.4f, 2.7f)
        AudioFxPreset.Vocal -> floatArrayOf(-1.2f, 0.5f, 3.4f, 2.1f, -0.7f)
        AudioFxPreset.Rock -> floatArrayOf(3.2f, 1.4f, -1.1f, 2.2f, 3.8f)
        AudioFxPreset.Custom -> normalizeAudioFxGainDbPoints(customGainDbPoints).toFloatArray()
    }
}

internal fun AudioFxPreset.bassBoostStrength(): Short {
    return when (this) {
        AudioFxPreset.Original -> 0
        AudioFxPreset.Bass -> 620
        AudioFxPreset.Clear -> 80
        AudioFxPreset.Vocal -> 120
        AudioFxPreset.Rock -> 320
        AudioFxPreset.Custom -> 0
    }.toShort()
}

class PlaybackSettingsStore(
    private val context: Context,
) {

    val settings: Flow<PlaybackSettings> = context.playbackSettingsDataStore.data
        .map { preferences ->
            PlaybackSettings(
                scratchEnabled = preferences[ScratchEnabledKey] ?: true,
                hidePlayerAxisEnabled = preferences[HidePlayerAxisEnabledKey] ?: false,
                popcornSoundEnabled = preferences[PopcornSoundEnabledKey] ?: false,
                audioFxEnabled = preferences[AudioFxEnabledKey] ?: false,
                audioFxPreset = AudioFxPreset.fromPreference(preferences[AudioFxPresetKey]),
                audioFxCustomGainDbPoints = parseAudioFxCustomGainDbPoints(
                    preferences[AudioFxCustomGainDbPointsKey],
                ),
                smartTransitionEnabled = preferences[SmartTransitionEnabledKey] ?: false,
                volumeBalanceEnabled = preferences[VolumeBalanceEnabledKey] ?: false,
                crossfadeEnabled = preferences[CrossfadeEnabledKey] ?: false,
                lyricsFontSizeSp = (preferences[LyricsFontSizeKey] ?: LyricsFontSizeDefaultSp)
                    .coerceIn(LyricsFontSizeMinSp, LyricsFontSizeMaxSp),
                statusBarLyricsEnabled = preferences[StatusBarLyricsEnabledKey] ?: false,
                statusBarLyricsOffsetX =
                    (preferences[StatusBarLyricsOffsetXKey] ?: 0.5f).coerceIn(0f, 1f),
                statusBarLyricsOffsetY =
                    (preferences[StatusBarLyricsOffsetYKey] ?: 0.15f).coerceIn(0f, 1f),
                statusBarLyricsWidth =
                    (preferences[StatusBarLyricsWidthKey] ?: 0.35f).coerceIn(0f, 1f),
                statusBarLyricsColorArgb = preferences[StatusBarLyricsColorKey]
                    ?: StatusBarLyricsDefaultColorArgb,
                desktopLyricsEnabled = preferences[DesktopLyricsEnabledKey] ?: false,
                desktopLyricsLocked = preferences[DesktopLyricsLockedKey] ?: false,
                desktopLyricsX = preferences[DesktopLyricsXKey] ?: -1,
                desktopLyricsY = preferences[DesktopLyricsYKey] ?: -1,
                desktopLyricsFontSizeSp =
                    (preferences[DesktopLyricsFontSizeKey] ?: DesktopLyricsFontSizeDefaultSp)
                        .coerceIn(DesktopLyricsFontSizeMinSp, DesktopLyricsFontSizeMaxSp),
                desktopLyricsColorArgb = preferences[DesktopLyricsColorKey]
                    ?: DesktopLyricsDefaultColorArgb,
                desktopLyricsShowTranslation =
                    preferences[DesktopLyricsShowTranslationKey] ?: false,
                allowSimultaneousPlaybackEnabled =
                    preferences[AllowSimultaneousPlaybackEnabledKey] ?: false,
            )
        }
        .distinctUntilChanged()

    suspend fun setLyricsFontSizeSp(sizeSp: Float) {
        context.playbackSettingsDataStore.edit { preferences ->
            preferences[LyricsFontSizeKey] =
                sizeSp.coerceIn(LyricsFontSizeMinSp, LyricsFontSizeMaxSp)
        }
    }

    suspend fun setStatusBarLyricsEnabled(enabled: Boolean) {
        setBoolean(StatusBarLyricsEnabledKey, enabled)
    }

    suspend fun setStatusBarLyricsLayout(offsetX: Float, offsetY: Float, width: Float) {
        context.playbackSettingsDataStore.edit { preferences ->
            preferences[StatusBarLyricsOffsetXKey] = offsetX.coerceIn(0f, 1f)
            preferences[StatusBarLyricsOffsetYKey] = offsetY.coerceIn(0f, 1f)
            preferences[StatusBarLyricsWidthKey] = width.coerceIn(0f, 1f)
        }
    }

    suspend fun setStatusBarLyricsColorArgb(argb: Int) {
        context.playbackSettingsDataStore.edit { preferences ->
            preferences[StatusBarLyricsColorKey] = argb
        }
    }

    suspend fun setDesktopLyricsEnabled(enabled: Boolean) {
        setBoolean(DesktopLyricsEnabledKey, enabled)
    }

    suspend fun setDesktopLyricsLocked(locked: Boolean) {
        setBoolean(DesktopLyricsLockedKey, locked)
    }

    suspend fun setDesktopLyricsFontSizeSp(sizeSp: Float) {
        context.playbackSettingsDataStore.edit { preferences ->
            preferences[DesktopLyricsFontSizeKey] =
                sizeSp.coerceIn(DesktopLyricsFontSizeMinSp, DesktopLyricsFontSizeMaxSp)
        }
    }

    suspend fun setDesktopLyricsColorArgb(argb: Int) {
        context.playbackSettingsDataStore.edit { preferences ->
            preferences[DesktopLyricsColorKey] = argb
        }
    }

    suspend fun setDesktopLyricsShowTranslation(show: Boolean) {
        setBoolean(DesktopLyricsShowTranslationKey, show)
    }

    suspend fun setDesktopLyricsPosition(x: Int, y: Int) {
        context.playbackSettingsDataStore.edit { preferences ->
            preferences[DesktopLyricsXKey] = x
            preferences[DesktopLyricsYKey] = y
        }
    }

    suspend fun setAllowSimultaneousPlaybackEnabled(enabled: Boolean) {
        setBoolean(AllowSimultaneousPlaybackEnabledKey, enabled)
    }

    suspend fun setSmartTransitionEnabled(enabled: Boolean) {
        setBoolean(SmartTransitionEnabledKey, enabled)
    }

    suspend fun setVolumeBalanceEnabled(enabled: Boolean) {
        setBoolean(VolumeBalanceEnabledKey, enabled)
    }

    suspend fun setCrossfadeEnabled(enabled: Boolean) {
        setBoolean(CrossfadeEnabledKey, enabled)
    }

    suspend fun setScratchEnabled(enabled: Boolean) {
        setBoolean(ScratchEnabledKey, enabled)
    }

    suspend fun setHidePlayerAxisEnabled(enabled: Boolean) {
        setBoolean(HidePlayerAxisEnabledKey, enabled)
    }

    suspend fun setPopcornSoundEnabled(enabled: Boolean) {
        setBoolean(PopcornSoundEnabledKey, enabled)
    }

    suspend fun setAudioFxEnabled(enabled: Boolean) {
        setBoolean(AudioFxEnabledKey, enabled)
    }

    suspend fun setAudioFxPreset(preset: AudioFxPreset) {
        context.playbackSettingsDataStore.edit { preferences ->
            preferences[AudioFxPresetKey] = preset.preferenceValue
            preferences[AudioFxEnabledKey] = preset != AudioFxPreset.Original
        }
    }

    suspend fun setAudioFxCustomGainDbPoints(gains: List<Float>) {
        context.playbackSettingsDataStore.edit { preferences ->
            preferences[AudioFxCustomGainDbPointsKey] = serializeAudioFxCustomGainDbPoints(gains)
            preferences[AudioFxPresetKey] = AudioFxPreset.Custom.preferenceValue
            preferences[AudioFxEnabledKey] = true
        }
    }

    private suspend fun setBoolean(
        key: Preferences.Key<Boolean>,
        value: Boolean,
    ) {
        context.playbackSettingsDataStore.edit { preferences ->
            preferences[key] = value
        }
    }
}

private fun parseAudioFxCustomGainDbPoints(value: String?): List<Float> {
    if (value.isNullOrBlank()) {
        return AudioFxDefaultCustomGainDbPoints
    }
    val parsed = value.split(",")
        .mapNotNull { item -> item.trim().toFloatOrNull() }
    return normalizeAudioFxGainDbPoints(parsed)
}

private fun serializeAudioFxCustomGainDbPoints(gains: List<Float>): String {
    return normalizeAudioFxGainDbPoints(gains).joinToString(",") { gain ->
        gain.toString()
    }
}

private val ScratchEnabledKey = booleanPreferencesKey("scratch_enabled")
private val HidePlayerAxisEnabledKey = booleanPreferencesKey("hide_player_axis_enabled")
private val PopcornSoundEnabledKey = booleanPreferencesKey("popcorn_sound_enabled")
private val AudioFxEnabledKey = booleanPreferencesKey("audio_fx_enabled")
private val AudioFxPresetKey = stringPreferencesKey("audio_fx_preset")
private val AudioFxCustomGainDbPointsKey = stringPreferencesKey("audio_fx_custom_gain_db_points")
private val SmartTransitionEnabledKey = booleanPreferencesKey("smart_transition_enabled")
private val VolumeBalanceEnabledKey = booleanPreferencesKey("volume_balance_enabled")
private val CrossfadeEnabledKey = booleanPreferencesKey("crossfade_enabled")
private val LyricsFontSizeKey = floatPreferencesKey("lyrics_font_size_sp")
private val StatusBarLyricsEnabledKey = booleanPreferencesKey("status_bar_lyrics_enabled")
private val StatusBarLyricsOffsetXKey = floatPreferencesKey("status_bar_lyrics_offset_x")
private val StatusBarLyricsOffsetYKey = floatPreferencesKey("status_bar_lyrics_offset_y")
private val StatusBarLyricsWidthKey = floatPreferencesKey("status_bar_lyrics_width")
private val StatusBarLyricsColorKey = intPreferencesKey("status_bar_lyrics_color_argb")
private val DesktopLyricsEnabledKey = booleanPreferencesKey("desktop_lyrics_enabled")
private val DesktopLyricsLockedKey = booleanPreferencesKey("desktop_lyrics_locked")
private val DesktopLyricsXKey = intPreferencesKey("desktop_lyrics_x")
private val DesktopLyricsYKey = intPreferencesKey("desktop_lyrics_y")
private val DesktopLyricsFontSizeKey = floatPreferencesKey("desktop_lyrics_font_size_sp")
private val DesktopLyricsColorKey = intPreferencesKey("desktop_lyrics_color_argb")
private val DesktopLyricsShowTranslationKey =
    booleanPreferencesKey("desktop_lyrics_show_translation")
private val AllowSimultaneousPlaybackEnabledKey =
    booleanPreferencesKey("allow_simultaneous_playback_enabled")
