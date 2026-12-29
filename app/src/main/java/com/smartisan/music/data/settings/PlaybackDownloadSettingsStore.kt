package com.smartisan.music.data.settings

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * 播放与下载的同步开关（SharedPreferences，解析/下载线程可直接读）：
 * 移动网络播放/下载、边听边存、下载目录。
 */
internal object PlaybackDownloadSettingsStore {
    private const val PrefsName = "playback_download"
    private const val KeyMobilePlayback = "mobile_network_playback"
    private const val KeyMobileDownload = "mobile_network_download"
    private const val KeyCacheWhilePlaying = "cache_while_playing"
    private const val KeyDownloadDirectory = "download_directory"

    const val DirectoryMusic = "music"
    const val DirectoryDownload = "download"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)

    fun mobileNetworkPlayback(context: Context): Boolean =
        prefs(context).getBoolean(KeyMobilePlayback, true)

    fun setMobileNetworkPlayback(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KeyMobilePlayback, enabled).apply()
    }

    fun mobileNetworkDownload(context: Context): Boolean =
        prefs(context).getBoolean(KeyMobileDownload, false)

    fun setMobileNetworkDownload(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KeyMobileDownload, enabled).apply()
    }

    fun cacheWhilePlaying(context: Context): Boolean =
        prefs(context).getBoolean(KeyCacheWhilePlaying, true)

    fun setCacheWhilePlaying(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KeyCacheWhilePlaying, enabled).apply()
    }

    fun downloadDirectory(context: Context): String =
        prefs(context).getString(KeyDownloadDirectory, DirectoryMusic) ?: DirectoryMusic

    fun setDownloadDirectory(context: Context, directory: String) {
        prefs(context).edit().putString(KeyDownloadDirectory, directory).apply()
    }

    /** 当前是否走移动网络（蜂窝且无 Wi-Fi/以太网）。 */
    fun isOnCellular(context: Context): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java)
            ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
            !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }
}
