package com.smartisan.music.data.lx

import com.smartisan.music.data.readBytesCapped

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject

/** 跨平台候选：source 为 LX 平台码，musicInfo 直接喂给脚本 musicUrl。 */
internal data class CrossCandidate(
val source: String,
val name: String,
val singer: String,
val durationMs: Long,
val musicInfo: Map<String, Any?>,
val score: Double,
)

/**
* 自动换源的跨平台搜索：各平台公开搜索接口按歌名+歌手查候选，
* 标题/歌手归一化 + 时长容差 + 版本词降权打分，拿不准宁可失败不播错歌。
* 只在用户开启自动换源时调用（歌名/歌手会发给第三方搜索接口）。
*/
internal object CrossPlatformSearch {

fun searchAll(
title: String,
artist: String,
durationMs: Long,
sources: List<String>,
): List<CrossCandidate> {
val keyword = listOf(title, artist).filter { it.isNotBlank()}.joinToString(" ")
val executor = java.util.concurrent.Executors.newFixedThreadPool(sources.size.coerceAtLeast(1)) { task ->
Thread(task, "cross-search").apply { isDaemon = true }
}
val candidates = try {
val futures = sources.map { source ->
executor.submit(java.util.concurrent.Callable {
val found =
runCatching {
when (source) {
"kw" -> searchKuwo(keyword)
"kg" -> searchKugou(keyword)
"tx" -> searchQq(keyword)
"mg" -> searchMigu(keyword)
else -> emptyList()
}
}
.getOrDefault(emptyList())
buildList {
found.forEach { candidate ->
val score = matchScore(title, artist, durationMs, candidate)
if (score >= MinAcceptScore) {
add(candidate.copy(score = score))
}
}
}
})
}
futures.flatMap { runCatching { it.get() }.getOrDefault(emptyList()) }
} finally {
executor.shutdownNow()
}
return candidates.sortedByDescending { it.score}
}

internal fun normalize(text: String): String =
text.lowercase()
.replace(Regex("""[\s\-_·・,，.。!！?？'’"“”()（）\[\]/\\|]+"""), "")
.trim()

private val VersionWords =
listOf("live", "现场", "伴奏", "翻唱", "cover", "remix", "dj", "加速", "慢速", "片段", "试听")

/**
* 打分 0..1：标题完全一致为强信号；歌手包含关系次之；时长差 >8s 重罚；
* 候选带版本词而原曲不带时降权。低于 [MinAcceptScore] 不接受。
*/
internal fun matchScore(
title: String,
artist: String,
durationMs: Long,
candidate: CrossCandidate,
): Double {
val wantedTitle = normalize(title)
val candidateTitle = normalize(candidate.name)
if (wantedTitle.isEmpty() || candidateTitle.isEmpty()) return 0.0
var score =
when {
candidateTitle == wantedTitle -> 0.62
candidateTitle.startsWith(wantedTitle) || wantedTitle.startsWith(candidateTitle) ->
0.45
candidateTitle.contains(wantedTitle) || wantedTitle.contains(candidateTitle) -> 0.34
else -> return 0.0
}
val wantedArtist = normalize(artist)
val candidateArtist = normalize(candidate.singer)
if (wantedArtist.isNotEmpty() && candidateArtist.isNotEmpty()) {
score +=
when {
candidateArtist == wantedArtist -> 0.28
candidateArtist.contains(wantedArtist) ||
wantedArtist.contains(candidateArtist) -> 0.2
wantedArtist.split('/').any { it.isNotEmpty() && candidateArtist.contains(it)} ->
0.14
else -> -0.18
}
}
if (durationMs > 0 && candidate.durationMs > 0) {
val diffSeconds = kotlin.math.abs(durationMs - candidate.durationMs) / 1000.0
score +=
when {
diffSeconds <= 2 -> 0.1
diffSeconds <= 5 -> 0.05
diffSeconds <= 8 -> 0.0
diffSeconds <= 15 -> -0.25
else -> -0.6
}
}
val wantedLower = title.lowercase()
val candidateLower = candidate.name.lowercase()
VersionWords.forEach { word ->
if (word in candidateLower && word!in wantedLower) score -= 0.22
}
return score.coerceIn(0.0, 1.0)
}

const val MinAcceptScore = 0.72

// ---- 平台搜索（公开接口，防御性解析；失败跳过该平台） ----

private fun getJson(url: String, headers: Map<String, String> = emptyMap()): JSONObject? {
val connection = URL(url).openConnection() as HttpURLConnection
return try {
connection.connectTimeout = 3_500
connection.readTimeout = 3_500
connection.setRequestProperty("User-Agent", SearchUserAgent)
headers.forEach { (name, value) -> connection.setRequestProperty(name, value)}
if (connection.responseCode!in 200..299) return null
val text =
connection.inputStream.use { input ->
val bytes = input.readBytesCapped(2 * 1024 * 1024) ?: return null
bytes.toString(Charsets.UTF_8)
}
val trimmed = text.trim()
val jsonText =
if (trimmed.startsWith("{")) {
trimmed
} else {
// JSONP 包裹
trimmed.substringAfter('(').substringBeforeLast(')')
}
runCatching { JSONObject(jsonText)}.getOrNull()
} catch (error: Exception) {
null
} finally {
connection.disconnect()
}
}

private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

private fun searchKuwo(keyword: String): List<CrossCandidate> {
val url =
"http://search.kuwo.cn/r.s?client=kt&all=${encode(keyword)}&pn=0&rn=10" +
"&uid=794762570&ver=kwplayer_ar_9.2.2.1&vipver=1&show_copyright_off=1&newver=1" +
"&ft=music&cluster=0&strategy=2012&encoding=utf8&rformat=json&vermerge=1&mobi=1&issubtitle=1"
val list = getJson(url)?.optJSONArray("abslist")?: return emptyList()
return buildList {
for (i in 0 until list.length()) {
val item = list.optJSONObject(i)?: continue
val rid = item.optString("MUSICRID").substringAfter('_')
.ifBlank { item.optString("DC_TARGETID")}
if (rid.isBlank()) continue
val name = item.optString("NAME")
val singer = item.optString("ARTIST")
val durationMs = item.optLong("DURATION") * 1000
add(
CrossCandidate(
source = "kw",
name = name,
singer = singer,
durationMs = durationMs,
musicInfo =
baseMusicInfo("kw", rid, name, singer, durationMs) +
mapOf("albumName" to item.optString("ALBUM")),
score = 0.0,
)
)
}
}
}

private fun searchKugou(keyword: String): List<CrossCandidate> {
val url =
"http://mobilecdn.kugou.com/api/v3/search/song?format=json&keyword=${encode(keyword)}" +
"&page=1&pagesize=10&showtype=1"
val list =
getJson(url)?.optJSONObject("data")?.optJSONArray("info")?: return emptyList()
return buildList {
for (i in 0 until list.length()) {
val item = list.optJSONObject(i)?: continue
val hash = item.optString("hash")
if (hash.isBlank()) continue
val name = item.optString("songname")
val singer = item.optString("singername")
val durationMs = item.optLong("duration") * 1000
add(
CrossCandidate(
source = "kg",
name = name,
singer = singer,
durationMs = durationMs,
musicInfo =
baseMusicInfo("kg", hash, name, singer, durationMs) +
mapOf(
"hash" to hash,
"albumId" to item.optString("album_id"),
"albumName" to item.optString("album_name"),
),
score = 0.0,
)
)
}
}
}

private fun searchQq(keyword: String): List<CrossCandidate> {
val url =
"https://c.y.qq.com/soso/fcgi-bin/client_search_cp?format=json&p=1&n=10" +
"&w=${encode(keyword)}&cr=1&g_tk=5381"
val list =
getJson(url, mapOf("Referer" to "https://y.qq.com"))
?.optJSONObject("data")
?.optJSONObject("song")
?.optJSONArray("list")?: return emptyList()
return buildList {
for (i in 0 until list.length()) {
val item = list.optJSONObject(i)?: continue
val songMid = item.optString("songmid")
if (songMid.isBlank()) continue
val name = item.optString("songname")
val singers = item.optJSONArray("singer")
val singer =
buildList {
if (singers!= null) {
for (j in 0 until singers.length()) {
singers.optJSONObject(j)?.optString("name")
?.takeIf { it.isNotBlank()}
?.let(::add)
}
}
}
.joinToString("/")
val durationMs = item.optLong("interval") * 1000
add(
CrossCandidate(
source = "tx",
name = name,
singer = singer,
durationMs = durationMs,
musicInfo =
baseMusicInfo("tx", songMid, name, singer, durationMs) +
mapOf(
"songId" to item.optLong("songid"),
"strMediaMid" to
item.optString("strMediaMid")
.ifBlank { item.optString("media_mid")}
.ifBlank { songMid},
"albumMid" to item.optString("albummid"),
"albumName" to item.optString("albumname"),
),
score = 0.0,
)
)
}
}
}

private fun searchMigu(keyword: String): List<CrossCandidate> {
val url =
"https://pd.musicapp.migu.cn/MIGUM2.0/v1.0/content/search_all.do" +
"?text=${encode(keyword)}&pageNo=1&pageSize=10" +
"&searchSwitch=${encode("""{"song":1}""")}"
val list =
getJson(url)?.optJSONObject("songResultData")?.optJSONArray("result")
?: return emptyList()
return buildList {
for (i in 0 until list.length()) {
val item = list.optJSONObject(i)?: continue
val copyrightId = item.optString("copyrightId")
if (copyrightId.isBlank()) continue
val name = item.optString("name")
val singers = item.optJSONArray("singers")
val singer =
buildList {
if (singers!= null) {
for (j in 0 until singers.length()) {
singers.optJSONObject(j)?.optString("name")
?.takeIf { it.isNotBlank()}
?.let(::add)
}
}
}
.joinToString("/")
val durationMs =
item.optLong("duration").let { if (it in 1..10_000) it * 1000 else it}
add(
CrossCandidate(
source = "mg",
name = name,
singer = singer,
durationMs = durationMs,
musicInfo =
baseMusicInfo("mg", copyrightId, name, singer, durationMs) +
mapOf("copyrightId" to copyrightId),
score = 0.0,
)
)
}
}
}

/** LX 扁平 musicInfo 契约字段（toOldMusicInfo 形状）。 */
internal fun baseMusicInfo(
source: String,
songMid: String,
name: String,
singer: String,
durationMs: Long,
): Map<String, Any?> {
val seconds = if (durationMs > 0) durationMs / 1000 else 0
return mapOf(
"name" to name,
"singer" to singer,
"source" to source,
"songmid" to songMid,
"interval" to
if (seconds > 0) "%02d:%02d".format(seconds / 60, seconds % 60) else null,
"albumName" to "",
"img" to "",
"typeUrl" to emptyMap<String, Any?>(),
"albumId" to "",
"types" to listOf(mapOf("type" to "320k", "size" to null)),
"_types" to mapOf("320k" to mapOf<String, Any?>("size" to null)),
"id" to songMid,
"mid" to songMid,
"title" to name,
"artist" to singer,
"duration" to if (seconds > 0) seconds else null,
"durationMs" to durationMs,
"meta" to mapOf(
"songId" to songMid,
"albumName" to "",
"albumId" to "",
"qualitys" to listOf(mapOf("type" to "320k", "size" to null)),
"_qualitys" to mapOf("320k" to mapOf<String, Any?>("size" to null)),
),
)
}

private const val SearchUserAgent =
"Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
}
