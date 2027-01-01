package com.smartisan.music.playback

import java.util.Locale

/**
 * 播放页来源/音质标签文案：只认实际解析结果，绝不读设置值。
 * 拿不到实际音质时只显示来源，不编档位。
 */

/**
 * 原生网易云标签：以 song/url/v1 实际返回的 level/br 为准。
 * 设置极高但服务端只给标准（level=standard 或 br=128k）就显示标准；
 * level 声称的档位高于 br 能支撑的档位时按 br 封顶（降档不报高）。
 */
internal fun nativeOriginLabel(
    level: String,
    bitrate: Long,
    type: String,
    isTrial: Boolean,
): String {
    if (isTrial) return "原生试听"
    val levelRank =
        when (level.lowercase(Locale.ROOT)) {
            "standard" -> 1
            "higher" -> 2
            "exhigh" -> 3
            "lossless" -> 4
            "hires" -> 5
            "jyeffect" -> 7
            "vivid" -> 8
            "dolby" -> 9
            "jymaster" -> 6
            "sky" -> 10
            else -> null
        }
    // br 封顶：128k 档最高标准、192k 档最高较高、320k 档最高极高。
    val bitrateCap =
        when {
            bitrate <= 0L -> null
            bitrate <= 160_000L -> 1
            bitrate <= 256_000L -> 2
            bitrate <= 400_000L -> 3
            else -> 10
        }
    val isFlac = type.lowercase(Locale.ROOT).contains("flac")
    val rank =
        when {
            // 实际回了高码率 FLAC，即使 level 没报无损也按无损算。
            isFlac && bitrate > 400_000L && (levelRank == null || levelRank < 4) -> 4
            levelRank != null && bitrateCap != null -> minOf(levelRank, bitrateCap)
            levelRank != null -> levelRank
            bitrateCap != null && bitrateCap < 10 -> bitrateCap
            else -> null
        }
    val label =
        when (rank) {
            1 -> "标准"
            2 -> "较高"
            3 -> "极高"
            4 -> "无损"
            5 -> "Hi-Res"
            6 -> "超清母带"
            7 -> "高清臻音"
            8 -> "臻音全景声"
            9 -> "杜比全景声"
            10 -> "沉浸环绕声"
            else -> null
        }
    return if (label == null) "原生" else "原生$label"
}

/**
 * LX 脚本标签：只写对应档位（标准/较高/极高/无损/Hi-Res/超清母带），
 * 不写 lx/平台码/320k 等原始串。
 * [negotiatedQuality] 是与脚本声明协商后的请求档位（qualityFor 结果）；
 * 脚本声明更低实际档位（[declaredQuality]）按更低显示，
 * 声明高于协商档位的不采信（不报没协商到的音质）。
 * 拿不到档位返回空串，标签处不显示。
 */
internal fun lxOriginLabel(
    source: String,
    negotiatedQuality: String?,
    declaredQuality: String? = null,
    crossSource: Boolean = false,
): String {
    val quality = effectiveLxQuality(negotiatedQuality, declaredQuality)
    return when (quality) {
        null -> ""
        "flac" -> "无损"
        "flac24bit", "hires" -> "Hi-Res"
        "atmos", "atmos_plus", "master" -> "超清母带"
        else -> {
            val kbps = quality.removeSuffix("k").toIntOrNull() ?: 0
            when {
                kbps <= 160 -> "标准"
                kbps <= 256 -> "较高"
                else -> "极高"
            }
        }
    }
}

/** LX 实际档位：协商档与脚本声明实际档取更低者，不报没拿到的。 */
internal fun effectiveLxQuality(negotiatedQuality: String?, declaredQuality: String?): String? {
    val negotiated = normalizeLxQuality(negotiatedQuality)
    val declared = normalizeLxQuality(declaredQuality)
    return when {
        negotiated != null && declared != null ->
            if (lxQualityRank(declared) <= lxQualityRank(negotiated)) declared
            else negotiated
        else -> declared ?: negotiated
    }
}

/** 从 LX musicUrl 返回（String 或 Map）里取脚本声明的实际音质，没有返回 null。 */
internal fun lxDeclaredQuality(result: Any?): String? {
    val map = result as? Map<*, *> ?: return null
    val nested = map["data"] as? Map<*, *>
    for (candidate in listOfNotNull(map, nested)) {
        for (key in listOf("quality", "type", "br", "bitrate")) {
            val raw = candidate[key] ?: continue
            declaredLxQuality(raw)?.let {
                return it
            }
        }
    }
    return null
}

private fun declaredLxQuality(raw: Any): String? =
    when (raw) {
        is Number -> bitrateToLxQuality(raw.toLong())
        is String -> {
            val text = raw.trim().lowercase(Locale.ROOT)
            when {
                normalizeLxQuality(text) != null -> normalizeLxQuality(text)
                text.all { it.isDigit() } && text.isNotEmpty() ->
                    bitrateToLxQuality(text.toLongOrNull() ?: 0L)
                // "mp3" 之类只是格式不是音质档位，不采信。
                else -> null
            }
        }
        else -> null
    }

private fun bitrateToLxQuality(bitrate: Long): String? {
    // 超过 320k 档的码率无法只凭数字断定格式/档位，不编，交给协商档位。
    if (bitrate <= 0L || bitrate > 400_000L) return null
    val kbps = (bitrate / 1000L).toInt()
    return if (kbps > 0) "${kbps}k" else null
}

private val LxNamedQualityRanks =
    mapOf(
        "flac" to 1000,
        "flac24bit" to 1100,
        "hires" to 1200,
        "atmos" to 1300,
        "atmos_plus" to 1400,
        "master" to 1500,
    )

private fun normalizeLxQuality(quality: String?): String? {
    val text = quality?.trim()?.lowercase(Locale.ROOT).orEmpty()
    if (text.isEmpty()) return null
    if (text in LxNamedQualityRanks) return text
    if (text == "flac24") return "flac24bit"
    val kbps = text.removeSuffix("k").toIntOrNull() ?: return null
    if (!text.endsWith("k") || kbps !in 16..400) return null
    return "${kbps}k"
}

private fun lxQualityRank(quality: String): Int =
    LxNamedQualityRanks[quality] ?: quality.removeSuffix("k").toIntOrNull() ?: 0

private val LocalAudioExtensions =
    setOf(
        "aac", "aif", "aiff", "alac", "amr", "ape", "dff", "dsf", "flac",
        "m4a", "m4b", "mid", "midi", "mka", "mp2", "mp3", "oga", "ogg",
        "opus", "tta", "wav", "wma", "wv",
    )

/**
 * 本地文件真实格式（大写，如 FLAC/MP3）：优先文件扩展名，其次 MIME。
 * 两者都拿不到/不认识返回 null，标签只显示「本地」。
 */
internal fun localFormatLabel(displayName: String?, mimeType: String?): String? {
    val extension =
        displayName
            ?.substringAfterLast('.', missingDelimiterValue = "")
            ?.trim()
            ?.lowercase(Locale.ROOT)
            .orEmpty()
    if (extension in LocalAudioExtensions) {
        return if (extension == "aif") "AIFF" else extension.uppercase(Locale.ROOT)
    }
    val subtype =
        mimeType
            ?.substringAfter('/', missingDelimiterValue = "")
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.ROOT)
            .orEmpty()
    return when (subtype) {
        "mpeg", "mp3" -> "MP3"
        "flac", "x-flac" -> "FLAC"
        "mp4", "m4a", "x-m4a" -> "M4A"
        "aac", "x-aac" -> "AAC"
        "ogg" -> "OGG"
        "opus" -> "OPUS"
        "wav", "x-wav", "wave" -> "WAV"
        "aiff", "x-aiff" -> "AIFF"
        "ape", "x-ape", "monkeys-audio" -> "APE"
        "alac", "x-alac" -> "ALAC"
        "amr" -> "AMR"
        "wma", "x-ms-wma" -> "WMA"
        "midi" -> "MIDI"
        else -> null
    }
}

/** 本地标签：「本地」或「本地 FLAC」。[format] 为 [localFormatLabel] 结果。 */
internal fun localOriginLabel(format: String?): String {
    val normalized = format?.trim()?.takeIf { it.isNotEmpty() } ?: return "本地"
    return "本地 ${normalized.uppercase(Locale.ROOT)}"
}

/**
 * 实际播放流标签：只认播放器 format 的真实 mime/codecs 与码率，
 * 如 FLAC · 900kbps / MP3 · 320kbps / 128kbps。码率拿不到只写格式，
 * 格式也拿不到返回 null（调用方不显示，不拿请求档位冒充）。
 */
internal fun actualStreamLabel(
    sampleMimeType: String?,
    codecs: String?,
    bitrate: Int,
    averageBitrate: Int,
): String? {
    val mime = sampleMimeType?.lowercase(Locale.ROOT).orEmpty()
    val codec = codecs?.lowercase(Locale.ROOT).orEmpty()
    val format =
        when {
            mime.contains("flac") || codec.contains("flac") -> "FLAC"
            mime.contains("mpeg") || codec.contains("mp3") -> "MP3"
            mime.contains("mp4a") || codec.contains("mp4a") || mime.contains("aac") -> "AAC"
            mime.contains("opus") || codec.contains("opus") -> "OPUS"
            mime.contains("vorbis") || codec.contains("vorbis") -> "OGG"
            mime.contains("alac") || codec.contains("alac") -> "ALAC"
            mime.contains("wav") || mime.contains("wave") -> "WAV"
            mime.contains("ape") -> "APE"
            else -> null
        }
    val bps = when {
        bitrate > 0 -> bitrate
        averageBitrate > 0 -> averageBitrate
        else -> 0
    }
    val kbps = if (bps > 0) "${(bps + 500) / 1000}kbps" else null
    return when {
        format != null && kbps != null -> "$format · $kbps"
        format != null -> format
        kbps != null -> kbps
        else -> null
    }
}
