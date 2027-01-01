package com.smartisan.music.ui.online

import com.smartisan.music.data.readBytesCapped

import com.smartisan.music.ui.theme.LocalMusicColors

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import com.smartisan.music.R
import com.smartisan.music.data.online.NeteaseCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** 在线封面缓存：网易云封面是普通 https 图片，仓库没有引入图片库，这里自己抓字节解码。 */
internal object NeteaseCoverCache {
    private const val MaxCacheKb = 16 * 1024
    private const val MaxPixelSize = 720

    private val memoryCache =
        object : LruCache<String, Bitmap>(MaxCacheKb) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
        }

    private val failedUrls = HashMap<String, Long>()

    /** 同 URL 内容已换（换背景/头像）时失效缓存并触发重载。 */
    val version = kotlinx.coroutines.flow.MutableStateFlow(0)

    fun evict(url: String?) {
        if (!url.isNullOrBlank()) memoryCache.remove(url)
        version.value += 1
    }
    private const val FailedRetryDelayMs = 30_000L

    suspend fun loadBitmap(url: String?): Bitmap? {
        if (url.isNullOrBlank()) return null
        memoryCache.get(url)?.let { return it }
        if (syncLocked(url)) return null
        val bitmap =
            withContext(Dispatchers.IO) {
                // 渠道封面来自各平台 CDN：Referer 只给网易域名（外站 Referer
                // 可能被防盗链拦）；http 图失败再试 https 同路径。
                val candidates = buildList {
                    add(url)
                    if (url.startsWith("http://")) {
                        add("https://" + url.removePrefix("http://"))
                    }
                }
                var result: Bitmap? = null
                for (candidate in candidates) {
                    result = runCatching {
                        val connection = URL(candidate).openConnection() as HttpURLConnection
                        connection.connectTimeout = 12_000
                        connection.readTimeout = 20_000
                        connection.setRequestProperty("User-Agent", NeteaseCrypto.UserAgent)
                        val host = runCatching { URL(candidate).host }.getOrDefault("")
                        if (host.endsWith("163.com") || host.endsWith("126.net") ||
                            host.endsWith("127.net")
                        ) {
                            connection.setRequestProperty(
                                "Referer", "https://music.163.com/",
                            )
                        }
                        if (connection.responseCode !in 200..299) {
                            connection.disconnect()
                            return@runCatching null
                        }
                        connection.inputStream.use { stream ->
                            val bytes = stream.readBytesCapped(8 * 1024 * 1024) ?: return@runCatching null
                            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                            var sampleSize = 1
                            while (
                                options.outWidth / (sampleSize * 2) >= MaxPixelSize ||
                                    options.outHeight / (sampleSize * 2) >= MaxPixelSize
                            ) {
                                sampleSize *= 2
                            }
                            BitmapFactory.decodeByteArray(
                                bytes,
                                0,
                                bytes.size,
                                BitmapFactory.Options().apply { inSampleSize = sampleSize },
                            )
                        }
                    }
                    .getOrNull()
                    if (result != null) break
                }
                result
            }
        if (bitmap == null) {
            synchronized(failedUrls) { failedUrls[url] = System.currentTimeMillis() }
            return null
        }
        memoryCache.put(url, bitmap)
        return bitmap
    }

    suspend fun loadImage(url: String?): ImageBitmap? = loadBitmap(url)?.asImageBitmap()

    /** 滑回已缓存封面时同步取图，不闪占位。 */
    fun peekImage(url: String?): ImageBitmap? =
        url?.takeIf { it.isNotBlank() }?.let { memoryCache.get(it) }?.asImageBitmap()

    fun prefetch(urls: List<String?>) = Unit

    private fun syncLocked(url: String): Boolean =
        synchronized(failedUrls) {
            val failedAt = failedUrls[url] ?: return@synchronized false
            if (System.currentTimeMillis() - failedAt >= FailedRetryDelayMs) {
                failedUrls.remove(url)
                false
            } else {
                true
            }
        }
}

/** 在线内容封面统一圆角（与歌曲页浅红按钮的 6dp 圆角保持一致）。 */
internal val OnlineCoverCorner = 6.dp

@Composable
internal fun NeteaseCover(
    url: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = OnlineCoverCorner,
    placeholderColor: Color? = null,
) {
    val cacheVersion by NeteaseCoverCache.version.collectAsState()
    val image by
        produceState<ImageBitmap?>(
            initialValue = NeteaseCoverCache.peekImage(url),
            key1 = url,
            key2 = cacheVersion,
        ) {
            value = NeteaseCoverCache.loadImage(url) ?: value
        }
    BoxWithConstraints(
        modifier.clip(RoundedCornerShape(cornerRadius))
            .background(placeholderColor ?: LocalMusicColors.current.surfaceRaised),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        val bitmap = image
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            // 无图/加载失败占位：灰底+音符，不留空白块。
            val noteSize = (minOf(maxWidth, maxHeight).value * 0.45f)
                .coerceIn(12f, 64f)
            BasicText(
                text = "♪",
                style = TextStyle(
                    fontSize = noteSize.sp,
                    color = LocalMusicColors.current.textTertiary,
                ),
            )
        }
    }
}

/** 我的页本地背景图：有本地图返回 true 并铺满显示；订阅 version 即时刷新。 */
@Composable
internal fun MineLocalBackground(modifier: Modifier = Modifier): Boolean {
    val context = androidx.compose.ui.platform.LocalContext.current
    val version by com.smartisan.music.data.settings.MineBackgroundStore.version
        .collectAsState()
    val image by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = version,
    ) {
        value = withContext(Dispatchers.IO) {
            val path = com.smartisan.music.data.settings.MineBackgroundStore
                .localPath(context) ?: return@withContext null
            runCatching {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, options)
                var sampleSize = 1
                while (
                    options.outWidth / (sampleSize * 2) >= 1080 ||
                        options.outHeight / (sampleSize * 2) >= 1080
                ) {
                    sampleSize *= 2
                }
                BitmapFactory.decodeFile(
                    path,
                    BitmapFactory.Options().apply { inSampleSize = sampleSize },
                )?.asImageBitmap()
            }.getOrNull()
        }
    }
    if (!com.smartisan.music.data.settings.MineBackgroundStore.hasLocal(context)) {
        return false
    }
    image?.let { bitmap ->
        Image(
            bitmap = bitmap,
            contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Crop,
        )
    }
    return true
}
