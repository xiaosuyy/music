package com.smartisan.music.data.lx

import com.smartisan.music.data.readBytesCapped
import com.smartisan.music.data.search.isSearchableSongDuration

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

/** 跨平台候选：source 为 LX 平台码，musicInfo 直接喂给脚本 musicUrl。 */
internal data class CrossCandidate(
val source: String,
val name: String,
val singer: String,
val durationMs: Long,
val musicInfo: Map<String, Any?>,
val score: Double,
val coverUrl: String? = null,
val albumName: String = "",
val songMid: String = "",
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


private fun postJson(url: String, body: JSONObject, headers: Map<String, String> = emptyMap()): JSONObject? {
val connection = URL(url).openConnection() as HttpURLConnection
return try {
connection.connectTimeout = 5_000
connection.readTimeout = 5_000
connection.requestMethod = "POST"
connection.doOutput = true
connection.setRequestProperty("User-Agent", SearchUserAgent)
connection.setRequestProperty("Content-Type", "application/json")
headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
if (connection.responseCode !in 200..299) return null
val text = connection.inputStream.use { input ->
val bytes = input.readBytesCapped(4 * 1024 * 1024) ?: return null
bytes.toString(Charsets.UTF_8)
}
runCatching { JSONObject(text.trim()) }.getOrNull()
} catch (error: Exception) {
null
} finally {
connection.disconnect()
}
}


private fun getJsonArray(url: String, headers: Map<String, String> = emptyMap()): JSONArray? {
val connection = URL(url).openConnection() as HttpURLConnection
return try {
connection.connectTimeout = 5_000
connection.readTimeout = 5_000
connection.setRequestProperty("User-Agent", SearchUserAgent)
headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
if (connection.responseCode !in 200..299) return null
val text = connection.inputStream.use { input ->
val bytes = input.readBytesCapped(4 * 1024 * 1024) ?: return null
bytes.toString(Charsets.UTF_8)
}
runCatching { JSONArray(text.trim()) }.getOrNull()
} catch (error: Exception) {
null
} finally {
connection.disconnect()
}
}

private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

private fun searchKuwo(keyword: String, limit: Int = 10, page: Int = 1): List<CrossCandidate> {
val url =
"http://search.kuwo.cn/r.s?client=kt&all=${encode(keyword)}&pn=${page - 1}&rn=$limit" +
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
coverUrl = item.optString("web_albumpic_short")
.takeIf { it.isNotBlank() }
?.let { "https://img1.kuwo.cn/star/albumcover/" + it.replaceFirst("120/", "500/") }
?: item.optString("hts_MVPIC").takeIf { it.isNotBlank() },
albumName = item.optString("ALBUM"),
songMid = rid,
)
)
}
}
}

private fun searchKugou(keyword: String, limit: Int = 10, page: Int = 1): List<CrossCandidate> {
val url =
"http://mobilecdn.kugou.com/api/v3/search/song?format=json&keyword=${encode(keyword)}" +
"&page=$page&pagesize=$limit&showtype=1"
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
coverUrl = item.optJSONObject("trans_param")?.optString("union_cover")
?.takeIf { it.isNotBlank() }?.replace("{size}", "400"),
albumName = item.optString("album_name"),
songMid = hash,
)
)
}
}
}

private fun searchQq(keyword: String, limit: Int = 10, page: Int = 1): List<CrossCandidate> {
// 旧 c.y.qq.com client_search_cp 现返回 500；改走 u.y.qq.com musicu 搜索
// （comm ct=26 实测有结果，ct=19/24 返回空列表）。
val body = JSONObject()
.put(
"comm", JSONObject()
.put("ct", "26").put("cv", "2010101").put("uin", "0").put("format", "json")
.put("inCharset", "utf-8").put("outCharset", "utf-8").put("notice", 0)
.put("platform", "yqq.json").put("needNewCode", 1)
)
.put(
"req_1", JSONObject()
.put("method", "DoSearchForQQMusicDesktop")
.put("module", "music.search.SearchCgiService")
.put(
"param", JSONObject()
.put("grp", 1).put("num_per_page", limit).put("page_num", page)
.put("query", keyword).put("search_type", 0)
)
)
val list =
postJson(
"https://u.y.qq.com/cgi-bin/musicu.fcg", body,
mapOf("Referer" to "https://y.qq.com"),
)?.optJSONObject("req_1")?.optJSONObject("data")?.optJSONObject("body")
?.optJSONObject("song")?.optJSONArray("list") ?: return emptyList()
return buildList {
for (i in 0 until list.length()) {
val item = list.optJSONObject(i) ?: continue
val songMid = item.optString("mid")
if (songMid.isBlank()) continue
val name = item.optString("name").ifBlank { item.optString("title") }
val singers = item.optJSONArray("singer")
val singer =
buildList {
if (singers != null) {
for (j in 0 until singers.length()) {
singers.optJSONObject(j)?.optString("name")
?.takeIf { it.isNotBlank() }
?.let(::add)
}
}
}.joinToString("/")
val singerMid = singers?.optJSONObject(0)?.optString("mid").orEmpty()
val album = item.optJSONObject("album")
val albumMid = album?.optString("mid").orEmpty()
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
"songId" to item.optLong("id"),
"strMediaMid" to (item.optJSONObject("file")?.optString("media_mid")
?.takeIf { it.isNotBlank() } ?: songMid),
"albumMid" to albumMid,
"albumName" to album?.optString("name").orEmpty(),
),
score = 0.0,
coverUrl = albumMid.takeIf { it.isNotBlank() }
?.let { "https://y.gtimg.cn/music/photo_new/T002R300x300M000" + it + ".jpg" }
?: singerMid.takeIf { it.isNotBlank() }
?.let { "https://y.gtimg.cn/music/photo_new/T001R300x300M000" + it + ".jpg" },
albumName = album?.optString("name").orEmpty(),
songMid = songMid,
)
)
}
}
}

private fun searchMigu(keyword: String, limit: Int = 10, page: Int = 1): List<CrossCandidate> {
// 旧 pd.musicapp search_all.do 现只回空 success；改走 app.u.nf.migu.cn
// pc/resource/song/item/search（免 cookie，实测有结果），旧接口作兜底。
val url =
"https://app.u.nf.migu.cn/pc/resource/song/item/search/v1.0" +
"?text=${encode(keyword)}&pageNo=$page&pageSize=$limit"
val list = getJsonArray(
url,
mapOf(
"appid" to "h5", "channel" to "014X031", "subchannel" to "014X031",
"platform" to "H5", "ua" to "Android_migu", "version" to "6.8.8",
"Referer" to "https://music.migu.cn/",
),
)
if (list != null && list.length() > 0) {
return buildList {
for (i in 0 until list.length()) {
val item = list.optJSONObject(i) ?: continue
val copyrightId = item.optString("copyrightId")
if (copyrightId.isBlank()) continue
val name = item.optString("songName").ifBlank { item.optString("name") }
val singers = item.optJSONArray("singerList")
val singer = buildList {
if (singers != null) {
for (j in 0 until singers.length()) {
singers.optJSONObject(j)?.optString("name")
?.takeIf { it.isNotBlank() }?.let(::add)
}
}
}.joinToString("/")
val durationMs = item.optLong("duration").let {
if (it in 1..10_000) it * 1000 else it
}
val img = item.optString("img1").ifBlank { item.optString("img2") }
add(
CrossCandidate(
source = "mg",
name = name,
singer = singer,
durationMs = durationMs,
musicInfo =
baseMusicInfo("mg", copyrightId, name, singer, durationMs) +
mapOf(
"copyrightId" to copyrightId,
"contentId" to item.optString("contentId"),
"songId" to item.optString("songId"),
),
score = 0.0,
coverUrl = img.takeIf { it.isNotBlank() }?.let {
if (it.startsWith("http")) it else "https://d.musicapp.migu.cn" + it
},
albumName = item.optString("album"),
songMid = copyrightId,
)
)
}
}
}
val legacyUrl =
"https://pd.musicapp.migu.cn/MIGUM2.0/v1.0/content/search_all.do" +
"?text=${encode(keyword)}&pageNo=$page&pageSize=$limit" +
"&searchSwitch=${encode("{\"song\":1}")}"
val legacy =
getJson(legacyUrl)?.optJSONObject("songResultData")?.optJSONArray("result")
?: return emptyList()
return buildList {
for (i in 0 until legacy.length()) {
val item = legacy.optJSONObject(i) ?: continue
val copyrightId = item.optString("copyrightId")
if (copyrightId.isBlank()) continue
val name = item.optString("name")
val singers = item.optJSONArray("singers")
val singer = buildList {
if (singers != null) {
for (j in 0 until singers.length()) {
singers.optJSONObject(j)?.optString("name")
?.takeIf { it.isNotBlank() }?.let(::add)
}
}
}.joinToString("/")
val durationMs = item.optLong("duration").let {
if (it in 1..10_000) it * 1000 else it
}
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
coverUrl = item.optJSONArray("imgItems")
?.optJSONObject(0)?.optString("img")
?.takeIf { it.isNotBlank() }
?: item.optString("img").takeIf { it.isNotBlank() }
?: singers?.optJSONObject(0)?.optString("img")?.takeIf { it.isNotBlank() },
albumName = item.optString("albumName"),
songMid = copyrightId,
)
)
}
}
}

/**
* 渠道搜索一页（已过滤 <1 分钟）：[nextPage] 为下次上拉应请求的原始页码，
* [hasMore] 按原始页是否满页判定，不受过滤后条数影响。
*/
data class ChannelSearchPage(
val songs: List<ChannelSong>,
val nextPage: Int,
val hasMore: Boolean,
)

/**
* 渠道搜索（用户在搜索页选定渠道时）：走该渠道真实公开搜索接口，
* 结果不打分；明确短于 1 分钟的片段/铃声过滤不显示，时长未知（0）保留。
* 一页全被过滤时自动续拉下一页（上限 [MaxShortOnlyPages] 页防死循环），
* 避免空白页假死；失败抛异常由 UI 提示重试，不编造结果。
* kg 搜索条目不带封面，过滤后按专辑 id 并行补专辑图，补不到留空占位。
*/
fun searchChannelPage(
source: String,
keyword: String,
limit: Int = 30,
page: Int = 1,
): ChannelSearchPage {
var currentPage = page.coerceAtLeast(1)
var attempts = 0
while (true) {
attempts += 1
val raw = when (source) {
"kw" -> searchKuwo(keyword, limit, currentPage)
"kg" -> searchKugou(keyword, limit, currentPage)
"tx" -> searchQq(keyword, limit, currentPage)
"mg" -> searchMigu(keyword, limit, currentPage)
else -> emptyList()
}
val kept = raw.filter { isSearchableSongDuration(it.durationMs) }
val hasMore = raw.size >= limit
if (kept.isNotEmpty() || !hasMore || attempts >= MaxShortOnlyPages) {
val found = fillMissingCovers(
if (source == "kg") withKugouCovers(kept) else kept,
)
return ChannelSearchPage(
songs = found.map { candidate ->
ChannelSong(
source = candidate.source,
songMid = candidate.songMid,
name = candidate.name,
singer = candidate.singer,
albumName = candidate.albumName,
coverUrl = candidate.coverUrl,
durationMs = candidate.durationMs,
musicInfo = candidate.musicInfo + mapOf(
"albumName" to candidate.albumName,
"img" to candidate.coverUrl.orEmpty(),
),
)
},
nextPage = currentPage + 1,
hasMore = hasMore,
)
}
currentPage += 1
}
}

private const val MaxShortOnlyPages = 20


/**
* 封面兜底：越往后翻，条目越常缺专辑图字段（kw web_albumpic_short 空、
* kg album_id 为 0）。缺图条目按歌名+歌手+时长去另一渠道同名匹配补图
* （打分门槛同跨平台换源，防错图），补不到留空走 UI 占位。结果进程内缓存。
*/
private val coverFillCache = java.util.concurrent.ConcurrentHashMap<String, String>()

private fun fillMissingCovers(candidates: List<CrossCandidate>): List<CrossCandidate> {
val missing = candidates.filter { it.coverUrl.isNullOrBlank() }
if (missing.isEmpty()) return candidates
val executor = java.util.concurrent.Executors.newFixedThreadPool(
missing.size.coerceAtMost(8),
) { task -> Thread(task, "cover-fill").apply { isDaemon = true } }
val filled = try {
val futures = missing.map { candidate ->
executor.submit(java.util.concurrent.Callable {
val key = normalize(candidate.name) + "|" + normalize(candidate.singer) +
"|" + candidate.durationMs
val cached = coverFillCache[key]
val cover = cached ?: run {
val keyword = listOf(candidate.name, candidate.singer)
.filter { it.isNotBlank() }.joinToString(" ")
val others = runCatching {
if (candidate.source == "kg") searchKuwo(keyword, 10, 1)
else searchKugou(keyword, 10, 1)
}.getOrDefault(emptyList())
others
.filter { !it.coverUrl.isNullOrBlank() }
.map { it to matchScore(candidate.name, candidate.singer, candidate.durationMs, it) }
.filter { it.second >= MinAcceptScore }
.maxByOrNull { it.second }?.first?.coverUrl
?.also { coverFillCache[key] = it }
}
candidate.songMid + "|" + candidate.source to cover
})
}
futures.mapNotNull { runCatching { it.get() }.getOrNull() }
.filter { it.second != null }
.associate { it.first to it.second }
} finally {
executor.shutdownNow()
}
if (filled.isEmpty()) return candidates
return candidates.map { candidate ->
if (candidate.coverUrl.isNullOrBlank()) {
candidate.copy(coverUrl = filled[candidate.songMid + "|" + candidate.source])
} else {
candidate
}
}
}

private fun withKugouCovers(candidates: List<CrossCandidate>): List<CrossCandidate> {
val albumIds = candidates
.filter { it.coverUrl.isNullOrBlank() }
.mapNotNull {
it.musicInfo["albumId"]?.toString()
?.takeIf { id -> id.isNotBlank() && id != "0" }
}
.distinct()
if (albumIds.isEmpty()) return candidates
val executor = java.util.concurrent.Executors.newFixedThreadPool(
albumIds.size.coerceAtMost(8),
) { task -> Thread(task, "kg-cover").apply { isDaemon = true } }
val covers = try {
val futures = albumIds.map { albumId ->
executor.submit(java.util.concurrent.Callable {
albumId to runCatching {
getJson("http://mobilecdn.kugou.com/api/v3/album/info?albumid=" + encode(albumId))
?.optJSONObject("data")?.optString("imgurl")
?.takeIf { it.isNotBlank() }
?.replace("{size}", "400")
}.getOrNull()
})
}
futures.mapNotNull { runCatching { it.get() }.getOrNull() }
.filter { it.second != null }
.associate { it.first to it.second }
} finally {
executor.shutdownNow()
}
return candidates.map { candidate ->
val albumId = candidate.musicInfo["albumId"]?.toString().orEmpty()
candidate.copy(coverUrl = covers[albumId] ?: candidate.coverUrl)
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
