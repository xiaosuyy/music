package com.smartisan.music.playback

import android.media.MediaMetadataRetriever
import android.util.Log
import java.net.URI

/**
 * LX/Meting 占位音频识别：中转源对无版权曲目返回 TTS 占位语音
 * （如「用户你好」），脚本只拦已知域名会漏。app 侧双重判定：
 * 1) 已知占位域名直接判失败；
 * 2) 探测音频实际时长，与歌曲时长严重不符（占位语音通常十几秒）
 *    判失败换源。探测失败不误杀，放行原 URL。
 */
internal object PlaceholderAudioGuard {

    private const val Tag = "PlaceholderGuard"

    /** 已知占位域名（含子域名）。 */
    private val PlaceholderHosts = listOf("liuyunidc.cn")

    fun isPlaceholderHost(url: String): Boolean {
        val host = runCatching { URI(url).host }.getOrNull()?.lowercase() ?: return false
        return PlaceholderHosts.any { host == it || host.endsWith(".$it") }
    }

    /**
     * 时长判定：歌曲 ≥60s 时，音频 <30s 或不足歌曲一半视为占位。
     * 歌曲时长未知（≤0）或音频时长未知（≤0）不判定。
     */
    fun isDurationMismatch(songDurationMs: Long, audioDurationMs: Long): Boolean {
        if (songDurationMs < 60_000 || audioDurationMs <= 0) return false
        return audioDurationMs < 30_000 || audioDurationMs * 2 < songDurationMs
    }

    private val probeExecutor = java.util.concurrent.Executors.newCachedThreadPool { task ->
        Thread(task, "placeholder-probe").apply { isDaemon = true }
    }

    /** 探测远程音频时长（毫秒），失败/超时返回 0。retriever 对慢源可能久挂，
     *  4 秒超时放弃，绝不拖住 loader 线程导致缓冲堆积切歌竞态。 */
    fun probeDurationMs(url: String, headers: Map<String, String>): Long {
        val future = probeExecutor.submit<Long> { probeDurationMsBlocking(url, headers) }
        return try {
            future.get(1_500L, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (error: Throwable) {
            future.cancel(false)
            0L
        }
    }

    private fun probeDurationMsBlocking(url: String, headers: Map<String, String>): Long {
        // 只探测 http(s)；畸形地址不进 native retriever。
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return 0L
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(url, headers)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
        } catch (error: Throwable) {
            // retriever 对畸形流可能抛 Error/RuntimeException，探测绝不能带崩播放链。
            Log.w(Tag, "probe failed: ${error.message}")
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun headContentLength(url: String, headers: Map<String, String>): Long {
        val future = probeExecutor.submit<Long> {
            runCatching {
                val connection = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                try {
                    connection.requestMethod = "HEAD"
                    connection.connectTimeout = 1_500
                    connection.readTimeout = 1_500
                    connection.instanceFollowRedirects = true
                    headers.forEach { (k, v) -> runCatching { connection.setRequestProperty(k, v) } }
                    if (connection.responseCode in 200..299) connection.contentLengthLong else 0L
                } finally { connection.disconnect() }
            }.getOrDefault(0L)
        }
        return try { future.get(1_800L, java.util.concurrent.TimeUnit.MILLISECONDS) }
        catch (error: Throwable) { future.cancel(false); 0L }
    }

    /** 返回占位原因，null 表示可用。 */
    fun placeholderReason(
        url: String,
        headers: Map<String, String>,
        songDurationMs: Long,
    ): String? {
        if (isPlaceholderHost(url)) return "占位音频域名"
        if (songDurationMs < 60_000) return null
        // 快速通道：HEAD 拿到足够大的文件直接放行，不再 retriever 探测数秒。
        val size = headContentLength(url, headers)
        if (size >= songDurationMs / 1000 * 3_000L) return null
        if (size in 1 until 128_000L) return "音频文件过小，疑似占位"
        val audioDurationMs = probeDurationMs(url, headers)
        return if (isDurationMismatch(songDurationMs, audioDurationMs)) {
            "音频时长 ${audioDurationMs / 1000}s 与歌曲 ${songDurationMs / 1000}s 不符，疑似占位"
        } else {
            null
        }
    }
}
