@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.smartisan.music.playback

import android.content.Context
import android.net.Uri
import android.os.StatFs
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/**
 * 在线播放的真实磁盘音乐缓存：http(s) 流经 SimpleCache 落
 * cacheDir/music-cache，LRU 按上限淘汰；本地文件/其它 scheme 原样走
 * upstream，不复制本地歌曲。存储空间页的音乐缓存大小/首数/清理/上限
 * 都以这里为准，不做假数字。
 */
internal object MusicStreamCache {
    const val DirName = "music-cache"

    private const val PrefsName = "music_cache"
    private const val KeyLimitBytes = "limit_bytes" // 0 = 自动

    @Volatile private var cache: SimpleCache? = null
    @Volatile private var evictor: AdjustableEvictor? = null

    fun dir(context: Context): File = File(context.cacheDir, DirName)

    /** 用户设定的上限（字节），0 表示自动。 */
    fun limitSetting(context: Context): Long =
        context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
            .getLong(KeyLimitBytes, 0L)

    /** 自动上限：可用空间的 1/8，夹在 256MB–4GB。 */
    fun autoLimitBytes(context: Context): Long {
        val available = runCatching {
            StatFs(context.cacheDir.path).availableBytes
        }.getOrDefault(0L)
        return (available / 8).coerceIn(256L * 1024 * 1024, 4L * 1024 * 1024 * 1024)
    }

    fun effectiveLimitBytes(context: Context): Long =
        limitSetting(context).takeIf { it > 0 } ?: autoLimitBytes(context)

    fun setLimitSetting(context: Context, limitBytes: Long) {
        context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
            .edit()
            .putLong(KeyLimitBytes, limitBytes)
            .apply()
        // 缓存已初始化时立即换淘汰上限，下一次写入即按新上限淘汰。
        evictor?.setMaxBytes(effectiveLimitBytes(context))
    }

    @Synchronized
    fun get(context: Context): SimpleCache {
        cache?.let { return it }
        val appContext = context.applicationContext
        val adjustable = AdjustableEvictor(effectiveLimitBytes(appContext))
        val created = SimpleCache(
            dir(appContext).apply { mkdirs() },
            adjustable,
            StandaloneDatabaseProvider(appContext),
        )
        evictor = adjustable
        cache = created
        return created
    }

    /** 音乐缓存真实占用（字节）。 */
    fun sizeBytes(context: Context): Long = runCatching { get(context).cacheSpace }
        .getOrElse { dirSize(dir(context)) }

    /** 已缓存资源数（近似首数，一首歌一个资源键）。 */
    fun resourceCount(context: Context): Int =
        runCatching { get(context).keys.size }.getOrDefault(0)

    /** 清空音乐缓存，返回释放字节。正在播放的 span 由缓存层保护。 */
    fun clear(context: Context): Long {
        val simpleCache = get(context)
        val before = simpleCache.cacheSpace
        simpleCache.keys.toList().forEach { key ->
            runCatching { simpleCache.removeResource(key) }
        }
        return (before - simpleCache.cacheSpace).coerceAtLeast(0L)
    }

    private fun dirSize(dir: File): Long =
        if (!dir.exists()) 0L
        else dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /** 可调上限的 LRU 淘汰器：换上限时替换内部 delegate。 */
    private class AdjustableEvictor(maxBytes: Long) : CacheEvictor {
        @Volatile private var delegate = LeastRecentlyUsedCacheEvictor(maxBytes)

        fun setMaxBytes(maxBytes: Long) {
            delegate = LeastRecentlyUsedCacheEvictor(maxBytes)
        }

        override fun onCacheInitialized() = delegate.onCacheInitialized()

        override fun onSpanAdded(cache: Cache, span: CacheSpan) =
            delegate.onSpanAdded(cache, span)

        override fun onSpanRemoved(cache: Cache, span: CacheSpan) =
            delegate.onSpanRemoved(cache, span)

        override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) =
            delegate.onSpanTouched(cache, oldSpan, newSpan)

        override fun requiresCacheSpanTouches(): Boolean =
            delegate.requiresCacheSpanTouches()

        override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) =
            delegate.onStartFile(cache, key, position, length)
    }
}

/**
 * 只缓存 http(s) 的 DataSource 工厂：在线流走音乐缓存，
 * 本地文件/content 等原样走 upstream（本地优先零改动）。
 * 缓存出错时忽略缓存直连 upstream，不因缓存层断播放。
 */
internal class MusicCachingDataSourceFactory(
    private val context: Context,
    private val upstream: DataSource.Factory,
) : DataSource.Factory {
    private val cacheFactory = CacheDataSource.Factory()
        .setCache(MusicStreamCache.get(context))
        .setUpstreamDataSourceFactory(upstream)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    override fun createDataSource(): DataSource = object : DataSource {
        private var delegate: DataSource? = null
        private val listeners = mutableListOf<TransferListener>()

        override fun addTransferListener(transferListener: TransferListener) {
            listeners += transferListener
            delegate?.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val scheme = dataSpec.uri.scheme?.lowercase()
            val chosen = if ((scheme == "http" || scheme == "https") &&
                com.smartisan.music.data.settings.PlaybackDownloadSettingsStore
                    .cacheWhilePlaying(context)
            ) {
                cacheFactory.createDataSource()
            } else {
                upstream.createDataSource()
            }
            listeners.forEach { chosen.addTransferListener(it) }
            delegate = chosen
            return chosen.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            delegate?.read(buffer, offset, length) ?: -1

        override fun getUri(): Uri? = delegate?.uri

        override fun getResponseHeaders(): Map<String, List<String>> =
            delegate?.responseHeaders ?: emptyMap()

        override fun close() {
            delegate?.close()
            delegate = null
        }
    }
}
