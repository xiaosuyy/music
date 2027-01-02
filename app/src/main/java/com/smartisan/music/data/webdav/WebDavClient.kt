package com.smartisan.music.data.webdav

import android.net.Uri
import android.util.Base64
import android.util.Xml
import java.io.IOException
import java.net.URL
import java.net.URLDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser

/** WebDAV 目录项：path 为相对配置根目录的解码路径段（文件夹以 / 结尾语义由 isDirectory 表达）。 */
data class WebDavEntry(
    val name: String,
    val segments: List<String>,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val contentType: String,
) {
    val isAudio: Boolean
        get() = !isDirectory && (
            contentType.startsWith("audio/") ||
                name.substringAfterLast('.', "").lowercase() in AudioExtensions
            )

    companion object {
        val AudioExtensions = setOf(
            "mp3", "flac", "m4a", "aac", "wav", "ogg", "opus", "ape", "wma", "aiff", "alac",
        )
    }
}

data class WebDavListing(
    val entries: List<WebDavEntry>,
    /** quota 已用/可用字节；服务器不给为 null（诚实不编）。 */
    val quotaUsedBytes: Long?,
    val quotaAvailableBytes: Long?,
    /** 递归扫描触及上限/超时、结果可能不全时为 true（界面诚实提示）。 */
    val truncated: Boolean = false,
)

/**
 * 最小 WebDAV 客户端：PROPFIND Depth:1 列目录 + quota，Basic Auth。
 * 只做读：列目录、容量、测试连接；播放走 ExoPlayer 带 Authorization 头直连。
 */
object WebDavClient {
    private const val PropfindBody =
        """<?xml version="1.0" encoding="utf-8"?>""" +
            """<d:propfind xmlns:d="DAV:"><d:prop>""" +
            """<d:displayname/><d:resourcetype/><d:getcontentlength/>""" +
            """<d:getcontenttype/><d:quota-used-bytes/><d:quota-available-bytes/>""" +
            """</d:prop></d:propfind>"""

    fun authorizationHeader(config: WebDavConfig): String =
        "Basic " + Base64.encodeToString(
            "${config.username}:${config.password}".toByteArray(Charsets.UTF_8),
            Base64.NO_WRAP,
        )

    /** 拼完整 URL：基址 + 根目录段 + 相对段，逐段编码。 */
    fun urlFor(config: WebDavConfig, segments: List<String>, directory: Boolean): String {
        val all = config.rootSegments + segments
        val path = all.joinToString("/") { Uri.encode(it) }
        val base = config.baseUrl
        return when {
            path.isEmpty() -> "$base/"
            directory -> "$base/$path/"
            else -> "$base/$path"
        }
    }

    /** MKCOL 建目录（已存在 405 视为成功）；失败返回 false 供回退。 */
    suspend fun ensureDirectory(config: WebDavConfig, segments: List<String>): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val code = rawRequest("MKCOL", urlFor(config, segments, true), config)
                code in 200..299 || code == 405
            }.getOrDefault(false)
        }

    /** PUT 上传（流式，onProgress 已传/总字节）；成功 200/201/204。 */
    suspend fun upload(
        config: WebDavConfig,
        segments: List<String>,
        sizeBytes: Long,
        openInput: () -> java.io.InputStream?,
        onProgress: (Long, Long) -> Unit,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val url = urlFor(config, segments, directory = false)
            val connection = (URL(url).openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "PUT"
                setRequestProperty("Authorization", authorizationHeader(config))
                setRequestProperty("Content-Type", "application/octet-stream")
                connectTimeout = 15_000
                readTimeout = 120_000
                doOutput = true
                if (sizeBytes > 0) setFixedLengthStreamingMode(sizeBytes)
                else setChunkedStreamingMode(64 * 1024)
            }
            val input = openInput() ?: throw IOException("无法读取所选文件")
            var sent = 0L
            input.use { ins ->
                connection.outputStream.use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = ins.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        sent += read
                        onProgress(sent, sizeBytes)
                    }
                }
            }
            val code = connection.responseCode
            connection.disconnect()
            if (code !in 200..299) throw IOException("上传失败（HTTP $code）")
        }
    }

    /** 无 body 原始请求（MKCOL 等 HttpURLConnection 不支持的方法）。 */
    private fun rawRequest(method: String, url: String, config: WebDavConfig): Int {
        val uri = java.net.URI(url)
        val https = uri.scheme.equals("https", true)
        val port = if (uri.port > 0) uri.port else if (https) 443 else 80
        val host = uri.host ?: throw IOException("服务器地址不正确")
        val socket = if (https) {
            javax.net.ssl.SSLSocketFactory.getDefault()
                .createSocket(host, port) as javax.net.ssl.SSLSocket
        } else {
            java.net.Socket(host, port)
        }
        socket.soTimeout = 30_000
        socket.use { sock ->
            val request = buildString {
                append(method).append(' ').append(uri.rawPath ?: "/").append(" HTTP/1.1\r\n")
                append("Host: ").append(host)
                if (uri.port > 0) append(":").append(uri.port)
                append("\r\n")
                append("Authorization: ").append(authorizationHeader(config)).append("\r\n")
                append("Content-Length: 0\r\nConnection: close\r\n\r\n")
            }
            sock.getOutputStream().apply {
                write(request.toByteArray(Charsets.UTF_8)); flush()
            }
            val statusLine = readLine(java.io.BufferedInputStream(sock.getInputStream()))
                ?: throw IOException("服务器无响应")
            return statusLine.split(" ").getOrNull(1)?.toIntOrNull()
                ?: throw IOException("服务器响应不正确")
        }
    }

    suspend fun testConnection(config: WebDavConfig): Result<WebDavListing> =
        list(config, emptyList())

    /**
     * 递归扫描根目录及所有子文件夹，平铺全部音频（界面不显示文件夹）。
     * 上限保护：最多访问 300 个目录、深度 10、歌曲 5000 首、总时长 45 秒；
     * 触限/超时返回已扫到的部分并标 truncated，不卡死、不假装扫完。
     * 子目录单个失败跳过，根目录失败才整体失败。
     */
    suspend fun listAllSongs(config: WebDavConfig): Result<WebDavListing> =
        withContext(Dispatchers.IO) {
            runCatching {
                val deadline = System.currentTimeMillis() + 45_000
                val queue = ArrayDeque<List<String>>()
                val visited = mutableSetOf<List<String>>()
                queue.add(emptyList())
                visited.add(emptyList())
                val songs = mutableListOf<WebDavEntry>()
                var quotaUsed: Long? = null
                var quotaAvailable: Long? = null
                var truncated = false
                var dirsVisited = 0
                while (queue.isNotEmpty()) {
                    if (dirsVisited >= 300 || songs.size >= 5000 ||
                        System.currentTimeMillis() > deadline
                    ) {
                        truncated = true
                        break
                    }
                    val dir = queue.removeFirst()
                    dirsVisited += 1
                    val listing = list(config, dir).getOrElse { e ->
                        if (dir.isEmpty()) throw e
                        truncated = true
                        continue
                    }
                    if (dir.isEmpty()) {
                        quotaUsed = listing.quotaUsedBytes
                        quotaAvailable = listing.quotaAvailableBytes
                    }
                    for (entry in listing.entries) {
                        when {
                            entry.isDirectory -> {
                                if (entry.segments.size <= 10 &&
                                    visited.add(entry.segments)
                                ) {
                                    queue.add(entry.segments)
                                }
                            }
                            entry.isAudio -> songs.add(entry)
                        }
                    }
                }
                if (queue.isNotEmpty()) truncated = true
                val sorted = songs
                    .distinctBy { it.segments }
                    .sortedBy { it.segments.joinToString("/").lowercase() }
                    .take(5000)
                WebDavListing(sorted, quotaUsed, quotaAvailable, truncated)
            }
        }

    suspend fun list(
        config: WebDavConfig,
        segments: List<String>,
    ): Result<WebDavListing> = withContext(Dispatchers.IO) {
        runCatching {
            val url = urlFor(config, segments, directory = true)
            val (code, body) = propfind(url, config)
            if (code == 401 || code == 403) {
                throw IOException("账号或密码不正确（HTTP $code）")
            }
            if (code !in 200..299) {
                throw IOException("服务器返回 HTTP $code，请检查地址与根目录")
            }
            parseMultistatus(body.inputStream(), config, segments)
        }
    }

    /**
     * PROPFIND 原始 HTTP 请求：Android HttpURLConnection 拒绝 PROPFIND 方法，
     * 故走 socket 手写 HTTP/1.1（支持 https、chunked、重定向跟随）。
     */
    private fun propfind(startUrl: String, config: WebDavConfig): Pair<Int, ByteArray> {
        var current = startUrl
        repeat(4) {
            val uri = java.net.URI(current)
            val https = uri.scheme.equals("https", true)
            val port = if (uri.port > 0) uri.port else if (https) 443 else 80
            val host = uri.host ?: throw IOException("服务器地址不正确")
            val path = buildString {
                append(uri.rawPath?.ifEmpty { "/" } ?: "/")
                uri.rawQuery?.let { append("?").append(it) }
            }
            val socket = if (https) {
                javax.net.ssl.SSLSocketFactory.getDefault()
                    .createSocket(host, port) as javax.net.ssl.SSLSocket
            } else {
                java.net.Socket(host, port)
            }
            socket.soTimeout = 30_000
            socket.use { sock ->
                val bodyBytes = PropfindBody.toByteArray(Charsets.UTF_8)
                val request = buildString {
                    append("PROPFIND ").append(path).append(" HTTP/1.1\r\n")
                    append("Host: ").append(host)
                    if (uri.port > 0) append(":").append(uri.port)
                    append("\r\n")
                    append("Depth: 1\r\n")
                    append("Content-Type: application/xml; charset=utf-8\r\n")
                    append("Authorization: ").append(authorizationHeader(config)).append("\r\n")
                    append("Content-Length: ").append(bodyBytes.size).append("\r\n")
                    append("Connection: close\r\n\r\n")
                }
                val out = sock.getOutputStream()
                out.write(request.toByteArray(Charsets.UTF_8))
                out.write(bodyBytes)
                out.flush()
                val input = java.io.BufferedInputStream(sock.getInputStream())
                val statusLine = readLine(input)
                    ?: throw IOException("服务器无响应")
                val code = statusLine.split(" ").getOrNull(1)?.toIntOrNull()
                    ?: throw IOException("服务器响应不正确")
                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = readLine(input) ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        headers[line.substring(0, idx).trim().lowercase()] =
                            line.substring(idx + 1).trim()
                    }
                }
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val location = headers["location"]
                        ?: throw IOException("服务器重定向缺少地址")
                    current = java.net.URI(current).resolve(location).toString()
                    return@repeat
                }
                val body = when {
                    headers["transfer-encoding"]?.contains("chunked", true) == true ->
                        readChunked(input)
                    headers["content-length"] != null -> {
                        val len = headers["content-length"]!!.toIntOrNull() ?: 0
                        readExactly(input, len)
                    }
                    else -> input.readBytes()
                }
                val decoded = if (headers["content-encoding"]?.contains("gzip", true) == true) {
                    java.util.zip.GZIPInputStream(body.inputStream()).readBytes()
                } else {
                    body
                }
                return code to decoded
            }
        }
        throw IOException("服务器重定向次数过多")
    }

    private fun readLine(input: java.io.InputStream): String? {
        val bytes = mutableListOf<Byte>()
        while (true) {
            val b = input.read()
            if (b < 0) return if (bytes.isEmpty()) null else String(bytes.toByteArray(), Charsets.UTF_8)
            if (b == '\n'.code) break
            if (b != '\r'.code) bytes.add(b.toByte())
        }
        return String(bytes.toByteArray(), Charsets.UTF_8)
    }

    private fun readExactly(input: java.io.InputStream, length: Int): ByteArray {
        val buffer = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(buffer, offset, length - offset)
            if (read < 0) break
            offset += read
        }
        return buffer.copyOf(offset)
    }

    private fun readChunked(input: java.io.InputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        while (true) {
            val sizeLine = readLine(input) ?: break
            val size = sizeLine.substringBefore(';').trim().toIntOrNull(16) ?: break
            if (size == 0) {
                // 尾部 trailer 行读到空行
                while (true) {
                    val line = readLine(input)
                    if (line.isNullOrEmpty()) break
                }
                break
            }
            out.write(readExactly(input, size))
            readLine(input) // chunk 后 CRLF
        }
        return out.toByteArray()
    }

    private fun parseMultistatus(
        input: java.io.InputStream,
        config: WebDavConfig,
        currentSegments: List<String>,
    ): WebDavListing {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(input, null)
        val entries = mutableListOf<WebDavEntry>()
        var quotaUsed: Long? = null
        var quotaAvailable: Long? = null

        var inResponse = false
        var href = ""
        var displayName = ""
        var isCollection = false
        var contentLength = -1L
        var contentType = ""
        var used = -1L
        var available = -1L
        var text = ""

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name.lowercase()) {
                    "response" -> {
                        inResponse = true
                        href = ""; displayName = ""; isCollection = false
                        contentLength = -1L; contentType = ""; used = -1L; available = -1L
                    }
                    "collection" -> isCollection = true
                }
                XmlPullParser.TEXT -> text = parser.text.orEmpty()
                XmlPullParser.END_TAG -> when (parser.name.lowercase()) {
                    "href" -> href = text.trim()
                    "displayname" -> displayName = text.trim()
                    "getcontentlength" -> contentLength = text.trim().toLongOrNull() ?: -1L
                    "getcontenttype" -> contentType = text.trim().lowercase()
                    "quota-used-bytes" -> used = text.trim().toLongOrNull() ?: -1L
                    "quota-available-bytes" -> available = text.trim().toLongOrNull() ?: -1L
                    "response" -> {
                        if (inResponse) {
                            val rel = relativeSegments(href, config)
                            if (rel != null && rel != currentSegments) {
                                val name = displayName.ifBlank {
                                    rel.lastOrNull().orEmpty()
                                }
                                if (name.isNotBlank()) {
                                    entries += WebDavEntry(
                                        name = name,
                                        segments = rel,
                                        isDirectory = isCollection,
                                        sizeBytes = contentLength,
                                        contentType = contentType,
                                    )
                                }
                            } else if (rel == currentSegments) {
                                if (used >= 0) quotaUsed = used
                                if (available >= 0) quotaAvailable = available
                            }
                        }
                        inResponse = false
                    }
                }
            }
            if (event == XmlPullParser.START_TAG || event == XmlPullParser.END_TAG) text = ""
            event = parser.next()
        }
        val sorted = entries.sortedWith(
            compareByDescending<WebDavEntry> { it.isDirectory }
                .thenBy { it.name.lowercase() },
        )
        return WebDavListing(sorted, quotaUsed, quotaAvailable)
    }

    /**
     * href（绝对 URL 或绝对路径）→ 相对配置根目录的解码段。
     * 基址路径前缀与根目录段都要剥掉；剥不掉返回 null（不属于本根）。
     */
    private fun relativeSegments(href: String, config: WebDavConfig): List<String>? {
        if (href.isBlank()) return null
        val path = runCatching {
            val uri = Uri.parse(href)
            uri.encodedPath ?: href
        }.getOrDefault(href)
        val decoded = path.split('/').filter { it.isNotEmpty() }.map {
            runCatching { URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }
                .getOrDefault(it)
        }
        val basePathSegments = Uri.parse(config.baseUrl).pathSegments.orEmpty()
        val prefix = basePathSegments + config.rootSegments
        if (decoded.size < prefix.size) return null
        if (decoded.subList(0, prefix.size) != prefix) {
            // 服务器 href 可能不带基址路径（如只回根以下）；退而只剥根目录段。
            val root = config.rootSegments
            if (root.isNotEmpty() && decoded.size >= root.size &&
                decoded.subList(0, root.size) == root
            ) {
                return decoded.drop(root.size)
            }
            return if (prefix.isEmpty()) decoded else null
        }
        return decoded.drop(prefix.size)
    }
}
