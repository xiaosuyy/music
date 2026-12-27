package com.smartisan.music.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** 一次发布的信息：版本号、更新说明与安装包下载地址。 */
data class ReleaseInfo(
    val versionName: String,
    val notes: String,
    val apkUrl: String,
    val apkName: String,
    val apkSize: Long,
)

/**
 * 应用更新：检查公开仓库的最新发布，多渠道测速后下载安装包，
 * 下载完成跳转系统安装界面。直连不可用时自动走镜像渠道。
 */
object AppUpdater {
    private const val Repo = "xiaosuyy/music"
    private const val ApiLatest = "https://api.github.com/repos/$Repo/releases/latest"
    private const val AtomLatest = "https://github.com/$Repo/releases.atom"

    /** 镜像前缀：拼在完整下载地址之前。直连排第一，测速后按速度排序。 */
    private val MirrorPrefixes = listOf(
        "",
        "https://gh-proxy.com/",
        "https://ghfast.top/",
        "https://ghproxy.net/",
        "https://mirror.ghproxy.com/",
        "https://ghps.cc/",
        "https://hub.gitmirror.com/",
    )

    private const val ProbeBytes = 256 * 1024
    private const val ProbeTimeoutMs = 6_000L

    fun currentVersionName(context: Context): String =
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: ""

    /** 返回比当前版本更新的发布；已是最新返回 null；检查失败抛异常。 */
    suspend fun checkForUpdate(context: Context): ReleaseInfo? {
        val latest = fetchLatestRelease()
        val current = currentVersionName(context)
        return latest.takeIf { compareVersions(it.versionName, current) > 0 }
    }

    private suspend fun fetchLatestRelease(): ReleaseInfo = withContext(Dispatchers.IO) {
        // 先直连接口；失败再经镜像读发布订阅源兜底。
        runCatching { fetchFromApi() }.getOrElse { apiError ->
            runCatching { fetchFromAtom() }.getOrElse { throw apiError }
        }
    }

    private fun fetchFromApi(): ReleaseInfo {
        val text = httpGetText(ApiLatest, accept = "application/vnd.github+json")
        val json = JSONObject(text)
        val tag = json.optString("tag_name").trim()
        val version = tag.removePrefix("v").removePrefix("V")
        require(version.isNotBlank()) { "发布信息不完整" }
        val assets = json.optJSONArray("assets")
        var apkUrl = ""
        var apkName = ""
        var apkSize = 0L
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apkName = name
                    apkUrl = asset.optString("browser_download_url")
                    apkSize = asset.optLong("size")
                    break
                }
            }
        }
        if (apkUrl.isBlank()) {
            apkName = "Music-$version.apk"
            apkUrl = "https://github.com/$Repo/releases/download/$tag/$apkName"
        }
        return ReleaseInfo(
            versionName = version,
            notes = json.optString("body").trim(),
            apkUrl = apkUrl,
            apkName = apkName,
            apkSize = apkSize,
        )
    }

    private suspend fun fetchFromAtom(): ReleaseInfo = coroutineScope {
        val attempts = MirrorPrefixes.drop(1).map { prefix ->
            async(Dispatchers.IO) {
                runCatching { parseAtom(httpGetText(prefix + AtomLatest)) }.getOrNull()
            }
        }
        attempts.awaitAll().firstOrNull { it != null }
            ?: error("暂时无法获取更新信息")
    }

    private fun parseAtom(xml: String): ReleaseInfo {
        val entry = Regex("<entry>(.*?)</entry>", RegexOption.DOT_MATCHES_ALL)
            .find(xml)?.groupValues?.get(1) ?: error("发布信息不完整")
        val link = Regex("""<link[^>]*href="([^"]+/releases/tag/([^"]+))"""")
            .find(entry) ?: error("发布信息不完整")
        val tag = Uri.decode(link.groupValues[2])
        val version = tag.removePrefix("v").removePrefix("V")
        val content = Regex("<content[^>]*>(.*?)</content>", RegexOption.DOT_MATCHES_ALL)
            .find(entry)?.groupValues?.get(1).orEmpty()
        val notes = unescapeXml(content)
            .replace(Regex("<[^>]+>"), "\n")
            .lines().map { it.trim() }.filter { it.isNotEmpty() }
            .joinToString("\n")
        val apkName = "Music-$version.apk"
        return ReleaseInfo(
            versionName = version,
            notes = notes,
            apkUrl = "https://github.com/$Repo/releases/download/$tag/$apkName",
            apkName = apkName,
            apkSize = 0L,
        )
    }

    private fun unescapeXml(text: String): String = text
        .replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&amp;", "&")

    /**
     * 多渠道并行测速（各拉一小段），按速度从快到慢依次尝试完整下载；
     * [onProgress] 回报 0..100 百分比。成功返回安装包文件。
     */
    suspend fun download(
        context: Context,
        release: ReleaseInfo,
        onProgress: (Int) -> Unit,
    ): File {
        val dir = File(context.cacheDir, "update").apply { mkdirs() }
        val target = File(dir, release.apkName)
        if (target.isFile && release.apkSize > 0 && target.length() == release.apkSize) {
            onProgress(100)
            return target
        }
        val candidates = MirrorPrefixes.map { it + release.apkUrl }
        val ranked = rankBySpeed(candidates)
        var lastError: Throwable? = null
        for (url in ranked) {
            try {
                downloadFrom(url, target, release.apkSize, onProgress)
                onProgress(100)
                return target
            } catch (e: Exception) {
                lastError = e
                target.delete()
            }
        }
        throw lastError ?: IllegalStateException("下载失败")
    }

    /** 并行探测各渠道速度，成功的按耗时升序，失败的排最后兜底。 */
    private suspend fun rankBySpeed(urls: List<String>): List<String> = coroutineScope {
        val probes = urls.map { url ->
            async(Dispatchers.IO) {
                val elapsed = withTimeoutOrNull(ProbeTimeoutMs) {
                    runCatching { probe(url) }.getOrNull()
                }
                url to elapsed
            }
        }.awaitAll()
        val ok = probes.filter { it.second != null }.sortedBy { it.second }
        val failed = probes.filter { it.second == null }
        (ok + failed).map { it.first }
    }

    /** 拉取前 [ProbeBytes] 字节计时；校验响应确为安装包内容。 */
    private fun probe(url: String): Long {
        val start = System.nanoTime()
        val connection = open(url, readTimeoutMs = ProbeTimeoutMs.toInt())
        try {
            connection.setRequestProperty("Range", "bytes=0-${ProbeBytes - 1}")
            val code = connection.responseCode
            require(code == HttpURLConnection.HTTP_OK || code == HttpURLConnection.HTTP_PARTIAL) {
                "渠道不可用（$code）"
            }
            connection.inputStream.use { input ->
                val buffer = ByteArray(16 * 1024)
                var total = 0
                var first = true
                while (total < ProbeBytes) {
                    val read = input.read(buffer, 0, minOf(buffer.size, ProbeBytes - total))
                    if (read < 0) break
                    if (first) {
                        require(read >= 2 && buffer[0] == 'P'.code.toByte() &&
                            buffer[1] == 'K'.code.toByte()) { "渠道返回内容异常" }
                        first = false
                    }
                    total += read
                }
                require(total > 0) { "渠道无数据" }
            }
        } finally {
            connection.disconnect()
        }
        return (System.nanoTime() - start) / 1_000_000
    }

    private suspend fun downloadFrom(
        url: String,
        target: File,
        expectedSize: Long,
        onProgress: (Int) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val connection = open(url, readTimeoutMs = 30_000)
        try {
            val code = connection.responseCode
            require(code == HttpURLConnection.HTTP_OK) { "下载失败（$code）" }
            val total = when {
                expectedSize > 0 -> expectedSize
                connection.contentLengthLong > 0 -> connection.contentLengthLong
                else -> 0L
            }
            val tmp = File(target.parentFile, target.name + ".part")
            tmp.delete()
            var downloaded = 0L
            var lastPercent = -1
            connection.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (downloaded == 0L) {
                            require(read >= 2 && buffer[0] == 'P'.code.toByte() &&
                                buffer[1] == 'K'.code.toByte()) { "下载内容异常" }
                        }
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (total > 0) {
                            val percent = (downloaded * 100 / total).toInt().coerceIn(0, 99)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                withContext(Dispatchers.Main) { onProgress(percent) }
                            }
                        }
                    }
                }
            }
            require(downloaded > 0) { "下载内容为空" }
            if (expectedSize > 0) {
                require(downloaded == expectedSize) { "下载不完整，请重试" }
            }
            target.delete()
            check(tmp.renameTo(target)) { "保存安装包失败" }
        } finally {
            connection.disconnect()
        }
    }

    /** 跳转系统安装界面；未允许安装未知应用时先去系统设置开启。 */
    fun install(context: Context, apk: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val settings = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(settings) }
            return false
        }
        val uri = runCatching {
            FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
                apk,
            )
        }.getOrNull() ?: return false
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    private fun httpGetText(url: String, accept: String? = null): String {
        val connection = open(url, readTimeoutMs = 10_000)
        try {
            if (accept != null) connection.setRequestProperty("Accept", accept)
            val code = connection.responseCode
            require(code == HttpURLConnection.HTTP_OK) { "请求失败（$code）" }
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun open(url: String, readTimeoutMs: Int): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = readTimeoutMs
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Music-Android")
        }

    /** 点分数字版本比较：a>b 返回正数，相等 0，a<b 负数。 */
    fun compareVersions(a: String, b: String): Int {
        fun parts(v: String) = v.trim().removePrefix("v").removePrefix("V")
            .split('.', '-', '_')
            .map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val pa = parts(a)
        val pb = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val diff = pa.getOrElse(i) { 0 } - pb.getOrElse(i) { 0 }
            if (diff != 0) return diff
        }
        return 0
    }
}

/** 自动下载最新安装包开关（同步偏好，启动检查时直接读）。 */
class UpdateSettingsStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "update_settings",
        Context.MODE_PRIVATE,
    )

    fun autoDownload(): Boolean = preferences.getBoolean(KeyAutoDownload, false)

    fun setAutoDownload(enabled: Boolean) {
        preferences.edit().putBoolean(KeyAutoDownload, enabled).apply()
    }

    private companion object {
        const val KeyAutoDownload = "auto_download"
    }
}
