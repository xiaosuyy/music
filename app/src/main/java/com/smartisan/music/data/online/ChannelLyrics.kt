package com.smartisan.music.data.online

import android.content.Context
import android.util.Base64
import com.smartisan.music.data.lx.ChannelSong
import com.smartisan.music.data.lx.CrossCandidate
import com.smartisan.music.data.lx.CrossPlatformSearch
import com.smartisan.music.data.readBytesCapped
import com.smartisan.music.playback.OnlinePlaybackResolver
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

/**
 * 渠道歌曲歌词多级兜底（阻塞调用，调用方放 IO 线程），返回 (lrc, 译文)：
 * ① 脚本声明了该渠道 lyric 时多脚本竞速；
 * ② 默认渠道按歌名+歌手+时长搜同曲匹配取词；
 * ③ 其他渠道（kw/kg/tx/mg）跨平台搜索匹配后走各渠道真实歌词接口；
 * ④ 开源歌词库 LRCLIB（lrclib.net 开放 API）搜索匹配取 syncedLyrics。
 * 每级都用同一打分（标题/歌手归一化+时长容差+版本词降权，阈值
 * [CrossPlatformSearch.MinAcceptScore]，时长差 >15s 直接拒绝）防错配；
 * 全部拿不到返回 null，老实暂无，不编造。
 */
internal object ChannelLyrics {
    fun fetch(context: Context, song: ChannelSong): Pair<String, String>? {
        runCatching {
            OnlinePlaybackResolver.resolveChannelLyricViaLx(context, song)
        }.getOrNull()?.let { return it }
        fromDefaultChannel(song)?.let { return it }
        fromOtherChannels(song)?.let { return it }
        return fromLrclib(song)
    }

    /** 自定义网盘歌：无脚本来源，按歌名+歌手走默认渠道/其他渠道/LRCLIB 匹配。 */
    fun fetchByTitleArtist(
        title: String,
        artist: String,
        durationMs: Long,
    ): Pair<String, String>? {
        if (title.isBlank()) return null
        val song = ChannelSong(
            source = "kg",
            songMid = "",
            name = title,
            singer = artist,
            durationMs = durationMs,
        )
        fromDefaultChannel(song)?.let { return it }
        fromOtherChannels(song)?.let { return it }
        return fromLrclib(song)
    }

    private fun acceptable(
        song: ChannelSong,
        name: String,
        singer: String,
        durationMs: Long,
    ): Double {
        if (song.durationMs > 0 && durationMs > 0 &&
            kotlin.math.abs(song.durationMs - durationMs) > 15_000
        ) return 0.0
        return CrossPlatformSearch.matchScore(
            song.name, song.singer, song.durationMs,
            CrossCandidate("wy", name, singer, durationMs, emptyMap(), 0.0),
        )
    }

    private fun fromDefaultChannel(song: ChannelSong): Pair<String, String>? =
        runCatching {
            val keyword = listOf(song.name, song.singer)
                .filter { it.isNotBlank() }.joinToString(" ")
            if (keyword.isBlank()) return@runCatching null
            val result = NeteaseApi.search(keyword, NeteaseSearchType.Song, 30, 0)
            val best = result.songs
                .map { it to acceptable(song, it.name, it.artistText, it.durationMs) }
                .filter { it.second >= CrossPlatformSearch.MinAcceptScore }
                .maxByOrNull { it.second }?.first ?: return@runCatching null
            val info = NeteaseApi.lyricInfo(best.id)
            if (info.third || info.first.isBlank()) null else info.first to info.second
        }.getOrNull()

    private fun fromOtherChannels(song: ChannelSong): Pair<String, String>? =
        runCatching {
            val candidates = CrossPlatformSearch.searchAll(
                song.name, song.singer, song.durationMs,
                listOf("kw", "kg", "tx", "mg"),
            )
            for (candidate in candidates) {
                val lyric = runCatching {
                    when (candidate.source) {
                        "kw" -> kuwoLyric(candidate.songMid)
                        "kg" -> kugouLyric(candidate, song)
                        "tx" -> qqLyric(candidate.songMid)
                        "mg" -> miguLyric(candidate.songMid)
                        else -> null
                    }
                }.getOrNull()
                if (lyric != null && lyric.first.isNotBlank()) return@runCatching lyric
            }
            null
        }.getOrNull()

    private fun kuwoLyric(rid: String): Pair<String, String>? {
        if (rid.isBlank()) return null
        val json = getJson(
            "https://m.kuwo.cn/newh5/singles/songinfoandlrc?musicId=" +
                encode(rid) + "&httpsStatus=1",
            referer = "https://m.kuwo.cn/",
        ) ?: return null
        val list = json.optJSONObject("data")?.optJSONArray("lrclist") ?: return null
        val lines = buildList {
            for (i in 0 until list.length()) {
                val item = list.optJSONObject(i) ?: continue
                val time = item.optString("time").toDoubleOrNull() ?: continue
                val text = item.optString("lineLyric")
                if (text.isBlank()) continue
                val totalMs = (time * 1000).toLong()
                add(
                    "[%02d:%02d.%02d]%s".format(
                        totalMs / 60000, (totalMs / 1000) % 60,
                        (totalMs % 1000) / 10, text,
                    ),
                )
            }
        }
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n")?.let { it to "" }
    }

    private fun kugouLyric(
        candidate: CrossCandidate,
        song: ChannelSong,
    ): Pair<String, String>? {
        val keyword = encode(song.singer + " - " + song.name)
        val duration = if (song.durationMs > 0) "&duration=" + song.durationMs else ""
        val search = getJson(
            "https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=" +
                keyword + duration + "&hash=" + encode(candidate.songMid),
        ) ?: return null
        val candidates = search.optJSONArray("candidates") ?: return null
        var chosen: JSONObject? = null
        for (i in 0 until candidates.length()) {
            val item = candidates.optJSONObject(i) ?: continue
            if (item.optString("id").isBlank() ||
                item.optString("accesskey").isBlank()
            ) continue
            val score = acceptable(
                song, item.optString("song"), item.optString("singer"),
                item.optLong("duration"),
            )
            if (score >= CrossPlatformSearch.MinAcceptScore) {
                chosen = item
                break
            }
        }
        val item = chosen ?: return null
        val download = getJson(
            "https://lyrics.kugou.com/download?ver=1&client=pc&id=" +
                encode(item.optString("id")) + "&accesskey=" +
                encode(item.optString("accesskey")) + "&fmt=lrc&charset=utf8",
        ) ?: return null
        val content = download.optString("content")
        if (content.isBlank()) return null
        val text = String(Base64.decode(content, Base64.DEFAULT), Charsets.UTF_8)
            .trimStart('﻿')
        return text.takeIf { it.contains("[") }?.let { it to "" }
    }

    private fun qqLyric(songMid: String): Pair<String, String>? {
        if (songMid.isBlank()) return null
        val json = getJson(
            "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=" +
                encode(songMid) + "&format=json&nobase64=1&g_tk=5381",
            referer = "https://y.qq.com/portal/player.html",
        ) ?: return null
        fun decode(raw: String): String {
            val unescaped = raw
                .replace("&#10;", "\n").replace("&quot;", "\"")
                .replace("&apos;", "'").replace("&lt;", "<")
                .replace("&gt;", ">").replace("&amp;", "&")
            return if (unescaped.contains("[")) unescaped
            else runCatching {
                String(Base64.decode(unescaped, Base64.DEFAULT), Charsets.UTF_8)
            }.getOrDefault(unescaped)
        }
        val lyric = decode(json.optString("lyric"))
        if (!lyric.contains("[")) return null
        return lyric to decode(json.optString("trans"))
            .takeIf { it.contains("[") }.orEmpty()
    }

    private fun miguLyric(copyrightId: String): Pair<String, String>? {
        if (copyrightId.isBlank()) return null
        val text = getText(
            "https://music.migu.cn/v3/api/music/audioPlayer/getLyric?copyrightId=" +
                encode(copyrightId),
            referer = "https://music.migu.cn/",
        ) ?: return null
        if (text.contains("[") && !text.trimStart().startsWith("{")) {
            return text to ""
        }
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
        fun find(obj: JSONObject): String? {
            for (key in listOf("lyric", "lrc", "lyrics", "lrcUrl")) {
                val value = obj.optString(key)
                if (value.contains("[")) return value
                if (value.startsWith("http")) {
                    getText(value, referer = "https://music.migu.cn/")
                        ?.takeIf { it.contains("[") }?.let { return it }
                }
            }
            val keys = obj.keys()
            while (keys.hasNext()) {
                val child = obj.optJSONObject(keys.next()) ?: continue
                find(child)?.let { return it }
            }
            return null
        }
        return find(json)?.let { it to "" }
    }

    /** 开源歌词库 LRCLIB：/api/search 匹配后取 syncedLyrics（无则 plainLyrics）。 */
    private fun fromLrclib(song: ChannelSong): Pair<String, String>? = runCatching {
        val keyword = listOf(song.name, song.singer)
            .filter { it.isNotBlank() }.joinToString(" ")
        if (keyword.isBlank()) return@runCatching null
        val text = getText(
            "https://lrclib.net/api/search?q=" + encode(keyword),
            userAgent = "Music/0.3.7.67 (Android)",
        ) ?: return@runCatching null
        val array = runCatching { JSONArray(text) }.getOrNull()
            ?: return@runCatching null
        var best: JSONObject? = null
        var bestScore = 0.0
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            if (item.optBoolean("instrumental")) continue
            val durationMs = (item.optDouble("duration", 0.0) * 1000).toLong()
            val score = acceptable(
                song, item.optString("trackName"),
                item.optString("artistName"), durationMs,
            )
            if (score >= CrossPlatformSearch.MinAcceptScore && score > bestScore) {
                best = item
                bestScore = score
            }
        }
        val item = best ?: return@runCatching null
        val synced = item.optString("syncedLyrics")
            .replace(Regex("<\\d{2}:\\d{2}\\.\\d{2,3}>"), "")
        val lyric = synced.takeIf { it.contains("[") }
            ?: item.optString("plainLyrics").takeIf { it.isNotBlank() }
            ?: return@runCatching null
        lyric to ""
    }.getOrNull()

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun getJson(url: String, referer: String? = null): JSONObject? =
        getText(url, referer)?.let { text ->
            val trimmed = text.trim()
            val jsonText = if (trimmed.startsWith("{")) trimmed
            else trimmed.substringAfter('(').substringBeforeLast(')')
            runCatching { JSONObject(jsonText) }.getOrNull()
        }

    private fun getText(
        url: String,
        referer: String? = null,
        userAgent: String = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36",
    ): String? {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 8_000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", userAgent)
            if (referer != null) connection.setRequestProperty("Referer", referer)
            if (connection.responseCode !in 200..299) return null
            val bytes = connection.inputStream.use { it.readBytesCapped(2 * 1024 * 1024) }
                ?: return null
            bytes.toString(Charsets.UTF_8)
        } catch (error: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }
}
