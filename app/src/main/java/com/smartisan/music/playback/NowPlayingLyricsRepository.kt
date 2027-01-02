package com.smartisan.music.playback

import android.content.Context
import android.os.SystemClock
import android.util.LruCache
import androidx.media3.common.MediaItem
import com.smartisan.music.data.online.NeteaseRepository
import com.smartisan.music.data.online.isOnlineNeteaseMediaItem
import com.smartisan.music.data.online.onlineNeteaseSongId
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal object NowPlayingLyricsRepository {
    private val cache = object : LruCache<LyricsRequestKey, EmbeddedLyrics>(MaxCachedLyricsLines) {
        override fun sizeOf(key: LyricsRequestKey, value: EmbeddedLyrics): Int {
            return value.lines.size.coerceAtLeast(1)
        }
    }
    private val missingKeys = LruCache<LyricsRequestKey, Long>(MissingLyricsCacheSize)
    private val inFlightLoads = ConcurrentHashMap<LyricsRequestKey, Deferred<EmbeddedLyrics?>>()
    private val loadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 歌词页重试：清掉缺失冷却后重新加载。 */
    suspend fun reload(context: Context, mediaItem: MediaItem): EmbeddedLyrics? {
        val key = mediaItem.lyricsRequestKey()
        missingKeys.remove(key)
        // 无时间轴/空歌词缓存会让状态栏整首无行可显示；重试时允许重新
        // 拉取时间轴版本，调用方保留旧值直到拿到更好的结果。
        val cached = cache.get(key)
        if (cached != null && (!cached.isTimeSynced ||
                cached.lines.none { it.text.isNotBlank() || it.translation.isNotBlank() })
        ) {
            cache.remove(key)
        }
        return load(context, mediaItem, rememberMissing = false)
    }

    fun peek(mediaItem: MediaItem): EmbeddedLyrics? {
        return cache.get(mediaItem.lyricsRequestKey())
    }

    /**
     * 歌词页从轨道内嵌元数据拿到的歌词也进同一缓存：服务侧状态栏
     * 歌词只查仓库，歌词页有词而仓库没词时状态栏会整首不显示。
     */
    fun put(mediaItem: MediaItem, lyrics: EmbeddedLyrics) {
        if (lyrics.lines.none { it.text.isNotBlank() || it.translation.isNotBlank() }) {
            return
        }
        val key = mediaItem.lyricsRequestKey()
        val cached = cache.get(key)
        if (cached == null || (lyrics.isTimeSynced && !cached.isTimeSynced)) {
            cache.put(key, lyrics)
        }
        missingKeys.remove(key)
    }

    suspend fun load(
        context: Context,
        mediaItem: MediaItem,
        rememberMissing: Boolean = true,
    ): EmbeddedLyrics? {
        val appContext = context.applicationContext
        val key = mediaItem.lyricsRequestKey()
        cache.get(key)?.let { return it }
        if (isRecentlyMissing(key)) {
            return null
        }

        val lyrics = loadCoalesced(key) {
            if (isOnlineNeteaseMediaItem(mediaItem)) {
                loadOnlineLyrics(appContext, mediaItem)
            } else if (com.smartisan.music.data.webdav.isWebDavMediaItem(mediaItem)) {
                loadWebDavLyrics(appContext, mediaItem)
            } else if (com.smartisan.music.data.lx.isChannelMediaItem(mediaItem)) {
                loadChannelLyrics(appContext, mediaItem)
            } else {
                loadEmbeddedLyrics(appContext, mediaItem)
            }
        }
        if (lyrics != null) {
            cache.put(key, lyrics)
            missingKeys.remove(key)
        } else if (rememberMissing) {
            missingKeys.put(key, SystemClock.elapsedRealtime())
        }
        return lyrics
    }

    private fun isRecentlyMissing(key: LyricsRequestKey): Boolean {
        val missingAtMs = missingKeys.get(key) ?: return false
        return SystemClock.elapsedRealtime() - missingAtMs < MissingLyricsCooldownMs
    }

    private suspend fun loadCoalesced(
        key: LyricsRequestKey,
        loader: suspend () -> EmbeddedLyrics?,
    ): EmbeddedLyrics? {
        val newLoad = loadScope.async(start = CoroutineStart.LAZY) {
            cache.get(key) ?: withTimeoutOrNull(
                // 渠道歌四级串行兜底比单接口慢，20s 易截断后进缺失冷却。
                if (key.mediaId?.startsWith(
                        com.smartisan.music.data.lx.ChannelMediaIdPrefix,
                    ) == true ||
                    key.mediaId?.startsWith(
                        com.smartisan.music.data.webdav.WebDavMediaIdPrefix,
                    ) == true
                ) {
                    ChannelLyricsLoadTimeoutMs
                } else {
                    LyricsLoadTimeoutMs
                },
            ) { loader() }
        }
        val activeLoad = inFlightLoads.putIfAbsent(key, newLoad)
        val load = activeLoad ?: newLoad.also { pendingLoad ->
            pendingLoad.invokeOnCompletion {
                inFlightLoads.remove(key, pendingLoad)
            }
            pendingLoad.start()
        }
        if (activeLoad != null) {
            newLoad.cancel()
        }
        return load.await()
    }

    /** 自定义网盘歌：歌名+歌手匹配歌词（默认渠道/其他渠道/LRCLIB）。 */
    private suspend fun loadWebDavLyrics(
        context: Context,
        mediaItem: MediaItem,
    ): EmbeddedLyrics? {
        val title = mediaItem.mediaMetadata.title?.toString().orEmpty()
        val artist = mediaItem.mediaMetadata.artist?.toString().orEmpty()
            .takeUnless { it == "自定义网盘" }.orEmpty()
        val pair = withContext(Dispatchers.IO) {
            com.smartisan.music.data.online.ChannelLyrics.fetchByTitleArtist(
                title,
                artist,
                mediaItem.mediaMetadata.durationMs ?: 0L,
            )
        } ?: return null
        return mergeLyricsTranslation(
            parseEmbeddedLyricsText(pair.first, hintedByKey = true),
            pair.second,
        )
    }

    /** 渠道歌曲：脚本 lyric 竞速优先，无声明则默认渠道同曲匹配兜底（见 ChannelLyrics）。 */
    private suspend fun loadChannelLyrics(
        context: Context,
        mediaItem: MediaItem,
    ): EmbeddedLyrics? {
        val song = com.smartisan.music.data.lx.channelSongFromItem(mediaItem)
            ?: com.smartisan.music.data.lx.ChannelSongStore.find(context, mediaItem.mediaId)
            ?: return null
        val lx = withContext(Dispatchers.IO) {
            com.smartisan.music.data.online.ChannelLyrics.fetch(context, song)
        } ?: return null
        return mergeLyricsTranslation(
            parseEmbeddedLyricsText(lx.first, hintedByKey = true),
            lx.second,
        )
    }

    /** 云歌曲：从网络取 LRC 文本，复用本地那套解析器转成同一模型。 */
    private suspend fun loadOnlineLyrics(
        context: Context,
        mediaItem: MediaItem,
    ): EmbeddedLyrics? {
        val songId = onlineNeteaseSongId(mediaItem) ?: return null
        NeteaseRepository.initialize(context)
        val native = NeteaseRepository.lyricInfo(songId).getOrNull()
        if (native != null && native.third) {
            return EmbeddedLyrics(
                lines = listOf(EmbeddedLyricsLine("纯音乐，请欣赏")),
                isTimeSynced = false,
            )
        }
        if (native != null && native.first.isNotBlank()) {
            return mergeLyricsTranslation(
                parseEmbeddedLyricsText(native.first, hintedByKey = true),
                native.second,
            )
        }
        // 原生歌词缺失：LX 脚本 lyric 动作兜底（含译文字段若有）。
        val lx = OnlinePlaybackResolver.resolveLyricViaLx(context, songId, mediaItem)
            ?: return null
        return mergeLyricsTranslation(
            parseEmbeddedLyricsText(lx.first, hintedByKey = true),
            lx.second,
        )
    }
}

private data class LyricsRequestKey(
    val mediaId: String?,
    val mediaUri: String?,
)

private fun MediaItem.lyricsRequestKey(): LyricsRequestKey {
    // key 归一化：UI 侧条目经 MediaController 后 localConfiguration/
    // URI 可能被剥，服务侧条目带真实 URI，两边 key 不一致会让歌词页
    // 缓存的歌词服务侧 peek 不到（歌词页有词、状态栏没词）。
    // 在线歌只认 songId，本地歌只认数字 mediaId，其余才用 URI。
    onlineNeteaseSongId(this)?.let { songId ->
        return LyricsRequestKey(mediaId = "online-netease-$songId", mediaUri = null)
    }
    val trimmedId = mediaId.trim()
    if (trimmedId.toLongOrNull() != null) {
        return LyricsRequestKey(mediaId = trimmedId, mediaUri = null)
    }
    return LyricsRequestKey(
        mediaId = trimmedId.takeIf(String::isNotEmpty),
        mediaUri = resolvedLocalUri()?.toString(),
    )
}

private const val MaxCachedLyricsLines = 8_000
private const val MissingLyricsCacheSize = 128
private const val MissingLyricsCooldownMs = 5 * 60 * 1000L
private const val LyricsLoadTimeoutMs = 20_000L
private const val ChannelLyricsLoadTimeoutMs = 45_000L
