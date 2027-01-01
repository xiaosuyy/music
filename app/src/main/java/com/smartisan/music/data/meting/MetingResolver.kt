package com.smartisan.music.data.meting

import com.smartisan.music.data.settings.NativeQuality
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

/**
 * Meting API 音源：用户填自己的 Meting 服务地址，
 * 以 server=netease&type=url&id=<歌曲id> 请求播放地址，作为原生/LX 之外的兜底。
 * 同时带 source/types 参数兼容改版端点；未知参数对标准端点无副作用。
 * 地址由用户显式填写（可为自建服务），只校验 http/https 且不带账号信息。
 */
internal object MetingResolver {

    fun resolve(endpoint: String, auth: String, songId: Long, quality: NativeQuality): String? {
        val base = endpoint.trim()
        val uri = runCatching { URI(base) }.getOrNull() ?: return null
        if (uri.scheme?.lowercase() !in setOf("http", "https")) return null
        if (uri.host.isNullOrBlank() || uri.userInfo != null) return null
        val br = when (quality) {
            NativeQuality.Standard -> "128"
            NativeQuality.Higher -> "192"
            NativeQuality.Exhigh -> "320"
            else -> "999"
        }
        val params = linkedMapOf(
            "server" to "netease",
            "type" to "url",
            "source" to "netease",
            "types" to "url",
            "id" to songId.toString(),
            "br" to br,
            "level" to quality.level,
        )
        if (auth.isNotBlank()) params["auth"] = auth.trim()
        val query = params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        val separator = if (base.contains('?')) "&" else "?"
        val requestUrl = "$base$separator$query"
        // 源站偶发 503（Cloudflare 抖动），稍等重试一次。
        val body = runCatching { fetch(requestUrl) }.getOrElse { error ->
            if (error.message != "HTTP 503") throw error
            Thread.sleep(800)
            fetch(requestUrl)
        }
        return parseAudioUrl(body) ?: throw IllegalStateException(
            "响应无可用音频地址：" + body.take(120).replace(Regex("\\s+"), " "),
        )
    }

    private fun fetch(url: String): String {
        var current = url
        repeat(5) {
            val connection = runCatching { URL(current).openConnection() as HttpURLConnection }
                .getOrElse { throw IllegalStateException("连接失败：${it.message}") }
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            connection.instanceFollowRedirects = false
            // 部分 Meting 源（如 gdstudio）对裸 UA/默认 UA 回 503，须带完整浏览器 UA。
            connection.setRequestProperty("User-Agent", BrowserUserAgent)
            connection.setRequestProperty("Accept", "application/json, text/plain, */*")
            connection.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            try {
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location")
                        ?: throw IllegalStateException("重定向无地址 HTTP $code")
                    val target = URL(URL(current), location)
                    // 标准 Meting type=url 以 302 直达音频文件：Location 即播放链接，
                    // 跟随下载音频本体必然超响应上限。仅同主机同路径（http→https
                    // 之类协议升级）才继续跟随，其余重定向直接取 Location。
                    val currentUrl = URL(current)
                    val schemeUpgrade = target.host.equals(currentUrl.host, ignoreCase = true) &&
                        target.path == currentUrl.path
                    if (!schemeUpgrade) {
                        return validUrl(target.toString())
                            ?: throw IllegalStateException("重定向地址不可用 HTTP $code")
                    }
                    current = target.toString()
                    return@repeat
                }
                if (code !in 200..299) throw IllegalStateException("HTTP $code")
                // 限量读取：超上限即判过大，不把整个音频文件下完。
                val bytes = connection.inputStream.use { input ->
                    val buffer = ByteArray(MaxBodyBytes + 1)
                    var total = 0
                    while (total < buffer.size) {
                        val read = input.read(buffer, total, buffer.size - total)
                        if (read < 0) break
                        total += read
                    }
                    buffer.copyOf(total)
                }
                if (bytes.size > MaxBodyBytes) throw IllegalStateException("响应过大")
                return bytes.toString(Charsets.UTF_8)
            } catch (error: IllegalStateException) {
                throw error
            } catch (error: Exception) {
                throw IllegalStateException(error.message ?: "网络错误")
            } finally {
                connection.disconnect()
            }
        }
        throw IllegalStateException("重定向过多")
    }

    /** 响应可能是纯 URL 文本或 JSON（url/data.url 等字段），只认 http/https 音频地址。 */
    internal fun parseAudioUrl(body: String): String? {
        val text = body.trim()
        validUrl(text)?.let { return it }
        val json = runCatching {
            when {
                text.startsWith("{") -> JSONObject(text)
                text.startsWith("[") -> JSONArray(text)
                else -> null
            }
        }.getOrNull() ?: return null
        return extract(json, 0)
    }

    private fun extract(value: Any?, depth: Int): String? {
        if (depth > 6) return null
        return when (value) {
            is JSONObject -> {
                if (value.opt("success") == false) return null
                val code = value.opt("code")
                if (code is Number && code.toInt() !in setOf(0, 1, 200, 206)) return null
                listOf("url", "playUrl", "play_url", "audioUrl", "audio_url")
                    .asSequence()
                    .mapNotNull { value.opt(it) as? String }
                    .mapNotNull(::validUrl)
                    .firstOrNull()
                    ?: listOf("data", "result", "song", "songs", "items")
                        .asSequence()
                        .mapNotNull { extract(value.opt(it), depth + 1) }
                        .firstOrNull()
            }
            is JSONArray -> (0 until minOf(value.length(), 50)).asSequence()
                .mapNotNull { extract(value.opt(it), depth + 1) }.firstOrNull()
            is String -> validUrl(value)
            else -> null
        }
    }

    private fun validUrl(value: String): String? {
        val text = value.trim()
        val uri = runCatching { URI(text) }.getOrNull() ?: return null
        if (uri.scheme?.lowercase() !in setOf("http", "https")) return null
        if (uri.host.isNullOrBlank() || uri.userInfo != null) return null
        val ext = uri.path.orEmpty().substringAfterLast('.', "").lowercase()
        if (ext in setOf("jpg", "jpeg", "png", "webp", "gif", "svg", "lrc", "html", "json")) {
            return null
        }
        return text
    }

    private const val MaxBodyBytes = 256 * 1024

    private const val BrowserUserAgent =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
}
