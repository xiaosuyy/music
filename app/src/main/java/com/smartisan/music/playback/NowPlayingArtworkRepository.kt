package com.smartisan.music.playback

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.LruCache
import android.util.Size
import androidx.media3.common.MediaItem
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

internal object NowPlayingArtworkRepository {
    private val cache = object : LruCache<ArtworkCacheKey, Bitmap>(artworkCacheSizeKb()) {
        override fun sizeOf(key: ArtworkCacheKey, value: Bitmap): Int {
            return value.byteCount / 1024
        }
    }
    private val missingIdentities = LruCache<ArtworkRequestKey, Long>(MissingArtworkIdentityCacheSize)
    private val inFlightLoads = ConcurrentHashMap<ArtworkCacheKey, Deferred<Bitmap?>>()
    private val loadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun peek(
        mediaItem: MediaItem,
        size: Size,
        allowAnySize: Boolean = true,
    ): Bitmap? {
        val identity = mediaItem.artworkRequestKey()
        val exactKey = ArtworkCacheKey(identity, size.width, size.height)
        cache.get(exactKey)?.let { return it }
        if (!allowAnySize) {
            return null
        }
        return cache.snapshot()
            .asSequence()
            .filter { (key, _) -> key.identity == identity }
            .map { (_, bitmap) -> bitmap }
            .maxByOrNull { bitmap -> bitmap.width * bitmap.height }
    }

    suspend fun load(
        context: Context,
        mediaItem: MediaItem,
        size: Size,
        rememberMissing: Boolean = true,
    ): Bitmap? {
        val appContext = context.applicationContext
        val identity = mediaItem.artworkRequestKey()
        val cacheKey = ArtworkCacheKey(identity, size.width, size.height)
        cache.get(cacheKey)?.let { return it }
        val reusableBitmap = peek(mediaItem, size)
        if (isRecentlyMissing(identity)) {
            return reusableBitmap
        }

        val bitmap = loadCoalesced(cacheKey) {
            loadBitmap(appContext, mediaItem, size)
        }?.also { loaded ->
            loaded.prepareToDraw()
            cache.put(cacheKey, loaded)
            missingIdentities.remove(identity)
        }
        if (bitmap == null && rememberMissing) {
            missingIdentities.put(identity, SystemClock.elapsedRealtime())
        }
        return bitmap ?: reusableBitmap
    }

    suspend fun preload(context: Context, mediaItem: MediaItem) {
        for (size in NowPlayingArtworkPreloadSizes) {
            load(
                context = context,
                mediaItem = mediaItem,
                size = size,
                rememberMissing = false,
            )
        }
    }

    private suspend fun loadBitmap(
        context: Context,
        mediaItem: MediaItem,
        size: Size,
    ): Bitmap? {
        val metadata = mediaItem.mediaMetadata
        return decodeArtworkData(metadata.artworkData, size)
            ?: loadWebDavArtwork(context, mediaItem, size)
            ?: loadArtworkBitmapSync(context, mediaItem, size)
    }

    private fun isRecentlyMissing(identity: ArtworkRequestKey): Boolean {
        val missingAtMs = missingIdentities.get(identity) ?: return false
        return SystemClock.elapsedRealtime() - missingAtMs < MissingArtworkCooldownMs
    }

    private suspend fun loadCoalesced(
        cacheKey: ArtworkCacheKey,
        loader: suspend () -> Bitmap?,
    ): Bitmap? {
        val newLoad = loadScope.async(start = CoroutineStart.LAZY) {
            cache.get(cacheKey) ?: loader()
        }
        val activeLoad = inFlightLoads.putIfAbsent(cacheKey, newLoad)
        val load = activeLoad ?: newLoad.also { pendingLoad ->
            pendingLoad.invokeOnCompletion {
                inFlightLoads.remove(cacheKey, pendingLoad)
            }
            pendingLoad.start()
        }
        if (activeLoad != null) {
            newLoad.cancel()
        }
        return load.await()
    }
}

private data class ArtworkCacheKey(
    val identity: ArtworkRequestKey,
    val width: Int,
    val height: Int,
)

private fun artworkCacheSizeKb(): Int {
    val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024).toInt()
    return (maxMemoryKb / 16).coerceAtLeast(4 * 1024)
}

private val NowPlayingArtworkPreloadSizes = listOf(
    Size(512, 512),
    Size(128, 128),
)
private const val MissingArtworkIdentityCacheSize = 128
private const val MissingArtworkCooldownMs = 5 * 60 * 1000L

/**
 * 自定义网盘封面：先读文件内嵌封面（带 Authorization 的远程 retriever），
 * 没有再按歌名+歌手匹配在线封面（标题须一致，歌手对不上不乱配）。
 */
private suspend fun loadWebDavArtwork(
    context: Context,
    mediaItem: MediaItem,
    size: Size,
): Bitmap? {
    if (!com.smartisan.music.data.webdav.isWebDavMediaItem(mediaItem)) return null
    val config = com.smartisan.music.data.webdav.WebDavStore.load(context)
    val path = mediaItem.mediaMetadata.extras
        ?.getString(com.smartisan.music.data.webdav.WebDavPathKey)
        ?: mediaItem.requestMetadata.extras
            ?.getString(com.smartisan.music.data.webdav.WebDavPathKey)
    if (config != null && !path.isNullOrBlank()) {
        val segments = path.split('/').filter { it.isNotEmpty() }
        val url = com.smartisan.music.data.webdav.WebDavClient
            .urlFor(config, segments, directory = false)
        val embedded = runCatching {
            val retriever = android.media.MediaMetadataRetriever()
            try {
                retriever.setDataSource(
                    url,
                    mapOf(
                        "Authorization" to com.smartisan.music.data.webdav.WebDavClient
                            .authorizationHeader(config),
                    ),
                )
                retriever.embeddedPicture
            } finally {
                runCatching { retriever.release() }
            }
        }.getOrNull()
        decodeArtworkData(embedded, size)?.let { return it }
    }
    val title = mediaItem.mediaMetadata.title?.toString().orEmpty()
    val artist = mediaItem.mediaMetadata.artist?.toString().orEmpty()
        .takeUnless { it == "自定义网盘" }.orEmpty()
    if (title.isBlank()) return null
    val keyword = listOf(title, artist).filter { it.isNotBlank() }.joinToString(" ")
    val songs = com.smartisan.music.data.online.NeteaseRepository.search(
        keyword,
        com.smartisan.music.data.online.NeteaseSearchType.Song,
        limit = 10,
    ).getOrNull()?.songs.orEmpty()
    val match = songs.firstOrNull { song ->
        song.name.equals(title, ignoreCase = true) &&
            (artist.isBlank() || song.artistText.contains(artist, ignoreCase = true))
    }
    // 搜索结果常不带封面，再查歌曲详情拿封面。
    val cover = match?.coverUrl?.takeIf { it.isNotBlank() }
        ?: match?.let {
            com.smartisan.music.data.online.NeteaseRepository.songDetail(listOf(it.id))
                .getOrNull()?.firstOrNull()?.coverUrl?.takeIf { url -> url.isNotBlank() }
        }
        // 默认渠道没配上时跨渠道搜封面（同渠道歌封面补全链路）。
        ?: com.smartisan.music.data.lx.CrossPlatformSearch.searchAll(
            title, artist, 0L, listOf("kw", "kg", "tx", "mg"),
        ).firstOrNull { !it.coverUrl.isNullOrBlank() }?.coverUrl
        ?: return null
    return loadArtworkUriBitmap(context, android.net.Uri.parse(cover), size)
}
