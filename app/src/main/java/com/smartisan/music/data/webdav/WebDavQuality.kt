package com.smartisan.music.data.webdav

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * 自定义网盘歌曲音质徽标：读文件头真实判定，不编。
 * FLAC/WAV 读采样率+位深（>48kHz 或 >16bit 为 Hi-Res，其余无损）；
 * MP3 读帧头码率（320 极高 / 192+ 较高 / 其余标准）；
 * APE/AIFF/ALAC 等无损格式标无损；其余拿不到只标格式名。
 */
enum class WebDavQualityTier { HiRes, Lossless, Exhigh, Higher, Standard, FormatOnly }

data class WebDavQuality(val label: String, val tier: WebDavQualityTier)

private val LosslessExtensions = setOf("flac", "wav", "ape", "aiff", "aif", "alac", "wv")

/** 探测前可确定的徽标：无损格式先标无损（真实），其余先标格式名，探测后升级。 */
fun webDavProvisionalQuality(entry: WebDavEntry): WebDavQuality {
    val ext = entry.name.substringAfterLast('.', "").lowercase()
    return if (ext in LosslessExtensions) {
        WebDavQuality("无损", WebDavQualityTier.Lossless)
    } else {
        WebDavQuality(ext.uppercase().ifBlank { "音频" }, WebDavQualityTier.FormatOnly)
    }
}

private val probeSemaphore = Semaphore(4)
private val probeCache = mutableMapOf<String, WebDavQuality>()

/** Range 读文件头 128KB 判定音质；失败返回暂定徽标。结果进程内缓存。 */
suspend fun probeWebDavQuality(
    config: WebDavConfig,
    entry: WebDavEntry,
): WebDavQuality {
    val key = entry.segments.joinToString("/")
    synchronized(probeCache) { probeCache[key]?.let { return it } }
    val quality = probeSemaphore.withPermit {
        withContext(Dispatchers.IO) {
            runCatching {
                val url = WebDavClient.urlFor(config, entry.segments, directory = false)
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    setRequestProperty("Authorization", WebDavClient.authorizationHeader(config))
                    setRequestProperty("Range", "bytes=0-131071")
                    connectTimeout = 10_000
                    readTimeout = 15_000
                }
                try {
                    if (connection.responseCode !in 200..299) return@runCatching null
                    val bytes = connection.inputStream.use { it.readBytes() }
                    parseQualityHeader(entry.name, bytes)
                        ?: mp3FrameOffset(bytes)?.let { offset ->
                            // ID3 内嵌封面过大时帧头在 128KB 之外，跳到帧头处再读一段。
                            val frameConnection =
                                (URL(url).openConnection() as HttpURLConnection).apply {
                                    setRequestProperty(
                                        "Authorization",
                                        WebDavClient.authorizationHeader(config),
                                    )
                                    setRequestProperty(
                                        "Range",
                                        "bytes=$offset-${offset + 65535}",
                                    )
                                    connectTimeout = 10_000
                                    readTimeout = 15_000
                                }
                            try {
                                if (frameConnection.responseCode !in 200..299) {
                                    null
                                } else {
                                    parseMp3(
                                        frameConnection.inputStream.use { it.readBytes() },
                                    )
                                }
                            } finally {
                                frameConnection.disconnect()
                            }
                        }
                } finally {
                    connection.disconnect()
                }
            }.getOrNull()
        }
    } ?: webDavProvisionalQuality(entry)
    synchronized(probeCache) { probeCache[key] = quality }
    return quality
}

internal fun parseQualityHeader(fileName: String, bytes: ByteArray): WebDavQuality? {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return when {
        bytes.startsWithAscii("fLaC") -> parseFlac(bytes)
        bytes.startsWithAscii("RIFF") -> parseWav(bytes)
        ext == "mp3" || bytes.startsWithAscii("ID3") -> parseMp3(bytes)
        ext in LosslessExtensions -> WebDavQuality("无损", WebDavQualityTier.Lossless)
        ext == "m4a" && bytes.containsAscii("alac") ->
            WebDavQuality("无损", WebDavQualityTier.Lossless)
        else -> null
    }
}

private fun parseFlac(bytes: ByteArray): WebDavQuality? {
    // STREAMINFO: "fLaC"(4) + block header(4) + blocksize(4) + framesize(6)，
    // 其后 20bit 采样率、3bit 声道-1、5bit 位深-1。
    if (bytes.size < 22) return null
    val sampleRate = (bytes.u(18) shl 12) or (bytes.u(19) shl 4) or (bytes.u(20) shr 4)
    val bitsPerSample = (((bytes.u(20) and 0x01) shl 4) or (bytes.u(21) shr 4)) + 1
    if (sampleRate <= 0) return null
    return if (sampleRate > 48_000 || bitsPerSample > 16) {
        WebDavQuality("Hi-Res", WebDavQualityTier.HiRes)
    } else {
        WebDavQuality("无损", WebDavQualityTier.Lossless)
    }
}

private fun parseWav(bytes: ByteArray): WebDavQuality? {
    // RIFF/WAVE 后找 fmt chunk：声道(2) 采样率(4) 字节率(4) 块对齐(2) 位深(2)。
    var offset = 12
    while (offset + 8 <= bytes.size) {
        val chunkId = bytes.ascii(offset, 4)
        val chunkSize = bytes.le32(offset + 4)
        if (chunkId == "fmt " && offset + 8 + 16 <= bytes.size) {
            val sampleRate = bytes.le32(offset + 8 + 4)
            val bitsPerSample = bytes.le16(offset + 8 + 14)
            if (sampleRate <= 0) return null
            return if (sampleRate > 48_000 || bitsPerSample > 16) {
                WebDavQuality("Hi-Res", WebDavQualityTier.HiRes)
            } else {
                WebDavQuality("无损", WebDavQualityTier.Lossless)
            }
        }
        if (chunkSize < 0) return null
        offset += 8 + chunkSize + (chunkSize % 2)
    }
    return null
}

private val Mp3BitratesV1L3 = intArrayOf(
    0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0,
)
private val Mp3BitratesV2L3 = intArrayOf(
    0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0,
)

/** ID3 标签总长（帧头偏移）；无 ID3 或已在已读范围内返回 null。 */
private fun mp3FrameOffset(bytes: ByteArray): Int? {
    if (!bytes.startsWithAscii("ID3") || bytes.size < 10) return null
    val size = (bytes.u(6) shl 21) or (bytes.u(7) shl 14) or
        (bytes.u(8) shl 7) or bytes.u(9)
    val offset = 10 + size + if (bytes.u(5) and 0x10 != 0) 10 else 0
    return offset.takeIf { it >= bytes.size }
}

private fun parseMp3(bytes: ByteArray): WebDavQuality? {
    var start = 0
    if (bytes.startsWithAscii("ID3") && bytes.size >= 10) {
        // ID3v2 头 10 字节，大小 syncsafe；有 footer 再加 10。
        val size = (bytes.u(6) shl 21) or (bytes.u(7) shl 14) or
            (bytes.u(8) shl 7) or bytes.u(9)
        start = 10 + size + if (bytes.u(5) and 0x10 != 0) 10 else 0
    }
    // 扫描帧头收集码率（VBR 取众数偏高者，避免 Xing 首帧误判）。
    val bitrates = mutableListOf<Int>()
    var i = start
    while (i + 4 <= bytes.size && bitrates.size < 40) {
        if (bytes.u(i) == 0xFF && bytes.u(i + 1) and 0xE0 == 0xE0) {
            val version = (bytes.u(i + 1) shr 3) and 0x03 // 3=V1, 2=V2, 0=V2.5
            val layer = (bytes.u(i + 1) shr 1) and 0x03 // 1=Layer III
            val bitrateIndex = (bytes.u(i + 2) shr 4) and 0x0F
            val sampleRateIndex = (bytes.u(i + 2) shr 2) and 0x03
            if (version != 1 && layer == 1 && bitrateIndex in 1..14 &&
                sampleRateIndex != 3
            ) {
                val table = if (version == 3) Mp3BitratesV1L3 else Mp3BitratesV2L3
                bitrates += table[bitrateIndex]
                i += 4
                continue
            }
        }
        i += 1
    }
    if (bitrates.isEmpty()) return null
    val bitrate = bitrates.groupingBy { it }.eachCount()
        .maxWithOrNull(compareBy({ it.value }, { it.key }))?.key ?: return null
    return when {
        bitrate >= 320 -> WebDavQuality("极高", WebDavQualityTier.Exhigh)
        bitrate >= 192 -> WebDavQuality("较高", WebDavQualityTier.Higher)
        else -> WebDavQuality("标准", WebDavQualityTier.Standard)
    }
}

private fun ByteArray.u(index: Int): Int = this[index].toInt() and 0xFF

private fun ByteArray.startsWithAscii(text: String): Boolean =
    size >= text.length && ascii(0, text.length) == text

private fun ByteArray.containsAscii(text: String): Boolean {
    val needle = text.toByteArray(Charsets.US_ASCII)
    if (size < needle.size) return false
    outer@ for (i in 0..size - needle.size) {
        for (j in needle.indices) if (this[i + j] != needle[j]) continue@outer
        return true
    }
    return false
}

private fun ByteArray.ascii(offset: Int, length: Int): String =
    String(this, offset, length, Charsets.US_ASCII)

private fun ByteArray.le16(offset: Int): Int = u(offset) or (u(offset + 1) shl 8)

private fun ByteArray.le32(offset: Int): Int =
    u(offset) or (u(offset + 1) shl 8) or (u(offset + 2) shl 16) or (u(offset + 3) shl 24)
