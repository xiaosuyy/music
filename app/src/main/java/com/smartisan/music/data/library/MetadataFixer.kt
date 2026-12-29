package com.smartisan.music.data.library

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.media3.common.MediaItem
import com.smartisan.music.data.online.AudioTagWriter
import com.smartisan.music.data.online.DownloadTags
import com.smartisan.music.data.online.NeteaseApi
import com.smartisan.music.data.online.NeteaseSearchType
import com.smartisan.music.data.online.NeteaseSong
import com.smartisan.music.playback.loadArtworkBitmapSync
import com.smartisan.music.playback.loadEmbeddedLyrics
import com.smartisan.music.playback.resolvedLocalUri
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 一键获取封面歌词：只扫描封面或歌词缺失的本地歌曲；封面与歌词
 * 都能正常显示的歌曲直接跳过，不重复联网获取。候选歌曲按
 * 歌名+歌手+时长匹配在线歌曲，回写 MediaStore 歌名/歌手/专辑、
 * 封面缓存（ArtworkResolver 优先读）、同目录 .lrc，并尽量把标签
 * 写回文件本身（可写时）。进度可暂停/继续/停止，处理完由调用方刷新曲库。
 */
internal object MetadataFixer {

    /** 强命中阈值：达到即停止后续搜索，避免限流。 */
    private const val StrongMatchScore = 18.0

    /** 接受阈值：歌名基本对上 + 歌手/时长任一辅助对上即可。 */
    private const val AcceptMatchScore = 48.0

    private data class Candidate(
        val item: MediaItem,
        val missingCover: Boolean,
        val missingLyrics: Boolean,
    )

    data class Progress(
        val running: Boolean = false,
        val paused: Boolean = false,
        val stopped: Boolean = false,
        val total: Int = 0,
        val done: Int = 0,
        val fixed: Int = 0,
        val skipped: Int = 0,
        val currentTitle: String = "",
        val finished: Boolean = false,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _progress = MutableStateFlow(Progress())
    val progress: StateFlow<Progress> = _progress.asStateFlow()

    @Volatile private var pauseRequested = false
    @Volatile private var stopRequested = false

    fun coverFile(context: Context, mediaId: String): File =
        File(File(context.filesDir, "metadata-covers"), "$mediaId.jpg")

    fun start(context: Context, items: List<MediaItem>) {
        if (_progress.value.running) return
        pauseRequested = false
        stopRequested = false
        _progress.value = Progress(running = true)
        val appContext = context.applicationContext
        scope.launch {
            // 候选判定要查真实封面与歌词（内嵌/同目录都算完整），放 IO 线程。
            // 词图都完整的直接跳过，只处理缺封面或缺歌词的，避免每次全库重抓。
            val sidecarLyrics = sidecarLyricsIndex(appContext)
            val candidates = mutableListOf<Candidate>()
            for (item in items) {
                if (stopRequested) break
                candidateOf(appContext, item, sidecarLyrics)?.let(candidates::add)
            }
            _progress.update {
                it.copy(total = candidates.size, finished = candidates.isEmpty())
            }
            if (candidates.isEmpty()) {
                _progress.update { it.copy(running = false) }
                return@launch
            }
            for (candidate in candidates) {
                while (pauseRequested && !stopRequested) {
                    _progress.update { it.copy(paused = true) }
                    delay(300L)
                }
                _progress.update { it.copy(paused = false) }
                if (stopRequested) break
                val title = candidate.item.mediaMetadata.title?.toString().orEmpty()
                _progress.update { it.copy(currentTitle = title) }
                val fixed = runCatching { fixOne(appContext, candidate) }
                    .getOrDefault(false)
                // 节流：连续几百首不间断打接口会被限流成空结果。
                delay(100L)
                _progress.update {
                    it.copy(
                        done = it.done + 1,
                        fixed = it.fixed + if (fixed) 1 else 0,
                        skipped = it.skipped + if (fixed) 0 else 1,
                    )
                }
            }
            _progress.update {
                it.copy(
                    running = false,
                    paused = false,
                    stopped = stopRequested,
                    finished = true,
                    currentTitle = "",
                )
            }
        }
    }

    fun pause() {
        pauseRequested = true
        _progress.update { it.copy(paused = true) }
    }

    fun resume() {
        pauseRequested = false
        _progress.update { it.copy(paused = false) }
    }

    fun stop() {
        stopRequested = true
        pauseRequested = false
    }

    fun reset() {
        if (!_progress.value.running) _progress.value = Progress()
    }

    /**
     * 只处理缺项：封面或歌词任一缺失才联网获取；两者都完整显示时跳过。
     * 专辑名/专辑 id 缺失、歌名带分隔符等不再单独触发处理，避免词图
     * 明明完整的歌曲每次使用都全库重新获取。
     */
    private suspend fun candidateOf(
        context: Context,
        item: MediaItem,
        sidecarLyrics: Set<String>,
    ): Candidate? {
        val missingCover = !hasDisplayableCover(context, item)
        val missingLyrics = !hasDisplayableLyrics(context, item, sidecarLyrics)
        return if (missingCover || missingLyrics) {
            Candidate(item, missingCover, missingLyrics)
        } else {
            null
        }
    }

    /**
     * 按播放页实际封面链路判定：缓存图、artworkData、曲目/专辑
     * albumart 流解码、MediaStore 缩略图、内嵌图任一能显示即完整。
     * 不能只试 loadThumbnail——albumart URI 常不支持缩略图接口，
     * 但播放页开流能解码，只试缩略图会把完整封面全判缺失。
     */
    private fun hasDisplayableCover(context: Context, item: MediaItem): Boolean =
        runCatching {
            loadArtworkBitmapSync(context, item, Size(64, 64)) != null
        }.getOrDefault(false)

    /** 同目录 .lrc/.txt 与内嵌歌词都算完整。 */
    private suspend fun hasDisplayableLyrics(
        context: Context,
        item: MediaItem,
        sidecarLyrics: Set<String>,
    ): Boolean {
        if (hasIndexedSidecarLyrics(context, item, sidecarLyrics)) return true
        val lyrics = runCatching { loadEmbeddedLyrics(context, item) }
            .getOrNull() ?: return false
        return lyrics.lines.any { it.text.isNotBlank() }
    }

    /**
     * 一次批量索引全部同目录歌词文件。逐首按 DISPLAY_NAME +
     * RELATIVE_PATH 精确查询时，目录尾斜杠/大小写/索引差异都会
     * 把已有 .lrc 判成缺失；批量索引统一归一化后比对。
     */
    private fun sidecarLyricsIndex(context: Context): Set<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptySet()
        return runCatching {
            context.contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                arrayOf(
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.RELATIVE_PATH,
                ),
                MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ? OR " +
                    MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ? OR " +
                    MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?",
                arrayOf("%.lrc", "%.LRC", "%.txt"),
                null,
            )?.use { cursor ->
                buildSet {
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(0) ?: continue
                        val path = cursor.getString(1).orEmpty()
                        add(sidecarKey(path, name))
                    }
                }
            } ?: emptySet()
        }.getOrDefault(emptySet())
    }

    private fun hasIndexedSidecarLyrics(
        context: Context,
        item: MediaItem,
        sidecarLyrics: Set<String>,
    ): Boolean {
        if (sidecarLyrics.isEmpty()) return false
        val displayName = displayNameOf(context, item)
            ?.takeIf { it.isNotBlank() } ?: return false
        val relativePath = item.mediaMetadata.extras?.getString(
            com.smartisan.music.playback.LocalAudioLibrary.RelativePathExtraKey,
        ).orEmpty()
        val base = displayName.substringBeforeLast('.', displayName)
        return listOf("$base.lrc", "$base.LRC", "$base.txt").any { name ->
            sidecarKey(relativePath, name) in sidecarLyrics
        }
    }

    private fun sidecarKey(relativePath: String, displayName: String): String =
        relativePath.trim().trim('/').lowercase() + "/" +
            displayName.trim().lowercase()

    private fun isDecodableImageBytes(bytes: ByteArray): Boolean {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        return options.outWidth > 0 && options.outHeight > 0
    }

    private suspend fun fixOne(context: Context, candidate: Candidate): Boolean {
        val item = candidate.item
        val metadata = item.mediaMetadata
        var title = metadata.title?.toString()?.trim().orEmpty()
        var artist = metadata.artist?.toString()?.trim().orEmpty()
        val displayName = displayNameOf(context, item)
        val relativePath = metadata.extras?.getString(
            com.smartisan.music.playback.LocalAudioLibrary.RelativePathExtraKey,
        )
        // 本应用下载的歌先按下载记录/id 直达原曲，不靠搜索猜：
        // 持久记录（文件名+目录/歌名歌手时长）→ 下载任务内存记录。
        val durationMs = metadata.durationMs ?: 0L
        val recorded = com.smartisan.music.data.online.DownloadRecordStore.find(
            context, displayName, relativePath, title, artist, durationMs,
        )?.toSong() ?: com.smartisan.music.data.online.DownloadManager
            .songForLocal(title, artist, durationMs)
        if (recorded != null) {
            val direct = runCatching {
                NeteaseApi.songDetail(listOf(recorded.id)).firstOrNull()
            }.getOrNull() ?: recorded
            if (applyMatch(context, candidate, direct)) return true
            // 直达原曲仍补不齐缺项（原曲无歌词/封面下载失败）再走搜索兜底。
        }
        // 标题未知/文件名式时用真实文件名兜底拆「歌手 - 歌名」。
        if (title.isBlank() || title == "未知歌曲" ||
            title.endsWith(".mp3", true) || title.endsWith(".flac", true) ||
            title.endsWith(".m4a", true)
        ) {
            val fileTitle = displayName
                ?.substringBeforeLast('.', "")
                ?.trim().orEmpty()
            if (fileTitle.isNotBlank()) title = fileTitle
        }
        if (artist.isBlank() || artist == "未知歌手" ||
            artist == MediaStore.UNKNOWN_STRING
        ) {
            val split = title.split(Regex("\\s+-\\s+"), limit = 2)
            if (split.size == 2) {
                artist = split[0].trim()
                title = split[1].trim()
            }
        }
        title = title.removeSuffix(".mp3").removeSuffix(".flac")
            .removeSuffix(".m4a").trim()
        if (title.isBlank() || title == "未知歌曲") return false
        val cleanArtist = artist.takeIf {
            it.isNotBlank() && it != "未知歌手" && it != MediaStore.UNKNOWN_STRING
        }
        val cleanTitle = cleanSongTitle(title)
        val album = metadata.albumTitle?.toString()?.trim()?.takeIf {
            it.isNotBlank() && it != "SmartisanMusic" &&
                it != MediaStore.UNKNOWN_STRING
        }
        // 旧版下载没有持久记录：文件在下载目录（SmartisanMusic）或
        // 文件名是「歌手 - 歌名」时，歌名+歌手精确相等即认定原曲，
        // 不再被时长/版本评分误杀。命中后回写下载记录，下次按 id 直达。
        val fromDownloadDir = relativePath?.contains("SmartisanMusic") == true ||
            metadata.albumTitle?.toString() == "SmartisanMusic"
        val firstArtist = cleanArtist?.let(::firstArtistName)
        val titleVariants = titleVariants(title, cleanTitle)
        val queries = buildList {
            titleVariants.forEach { variant ->
                if (cleanArtist != null) add("$variant $cleanArtist")
                if (firstArtist != null && firstArtist != cleanArtist) {
                    add("$variant $firstArtist")
                }
            }
            addAll(titleVariants)
            if (album != null) add("$cleanTitle $album")
            if (cleanArtist != null && album != null) add("$cleanArtist $album")
        }.filter { it.isNotBlank() }.distinct()

        val scored = mutableListOf<Pair<NeteaseSong, Double>>()
        val seen = mutableSetOf<Long>()
        fun collect(results: List<NeteaseSong>) {
            for (song in results) {
                if (!seen.add(song.id)) continue
                scored += song to matchScore(
                    song, title, cleanTitle, cleanArtist, album, durationMs,
                )
            }
        }
        for ((index, query) in queries.withIndex()) {
            if (stopRequested) return false
            val results = searchWithRetry(query, retryEmpty = index == 0)
            collect(results)
            // 下载目录旧文件：精确歌名+歌手直接认定，不等评分。
            if (fromDownloadDir) {
                exactDownloadMatch(scored.map { it.first }, title, cleanTitle, cleanArtist, durationMs)
                    ?.let { exact ->
                        if (applyMatch(context, candidate, exact)) {
                            recordDownload(context, exact, displayName, relativePath)
                            return true
                        }
                    }
            }
            val bestScore = scored.minOfOrNull { it.second }
            if (bestScore != null && bestScore <= StrongMatchScore) break
            // 已有可接受候选就不再连发查询，避免限流拖垮后面的歌。
            if (index >= 1 && bestScore != null && bestScore <= AcceptMatchScore) break
            delay(120L)
        }
        // 歌名太常见时第一页全是同名歌：补查第二页。
        if (scored.none { it.second <= AcceptMatchScore } && !stopRequested) {
            collect(searchWithRetry(cleanTitle, offset = 30, retryEmpty = false))
        }
        // 排名靠前的候选逐个试：首选版本无歌词/封面时换下一版本补齐，
        // 不再一首失败就整首判未匹配。
        val ranked = scored
            .filter { it.second <= AcceptMatchScore }
            .sortedBy { it.second }
            .take(3)
        for ((song, _) in ranked) {
            if (stopRequested) return false
            if (applyMatch(context, candidate, song)) {
                if (fromDownloadDir) {
                    recordDownload(context, song, displayName, relativePath)
                }
                return true
            }
            delay(150L)
        }
        return false
    }

    private fun recordDownload(
        context: Context,
        song: NeteaseSong,
        displayName: String?,
        relativePath: String?,
    ) {
        if (displayName.isNullOrBlank()) return
        runCatching {
            com.smartisan.music.data.online.DownloadRecordStore.record(
                context, song, displayName, relativePath.orEmpty(),
            )
        }
    }

    /** 下载目录旧文件精确匹配：歌名相等且歌手相等/包含，时长最接近者胜。 */
    private fun exactDownloadMatch(
        songs: List<NeteaseSong>,
        title: String,
        cleanTitle: String,
        artist: String?,
        durationMs: Long,
    ): NeteaseSong? {
        val localTitles = listOf(title, cleanTitle).map(::normalize)
            .filter { it.isNotEmpty() }.toSet()
        val localArtists = artist?.let(::artistParts).orEmpty()
            .map(::normalize).filter { it.isNotEmpty() }
        return songs.filter { song ->
            val remoteTitles = listOf(song.name, cleanSongTitle(song.name), song.alias)
                .map(::normalize).filter { it.isNotEmpty() }
            val titleExact = remoteTitles.any { it in localTitles }
            if (!titleExact) return@filter false
            if (localArtists.isEmpty()) return@filter true
            val remoteArtists = (song.artistNames + song.artistText)
                .flatMap(::artistParts).map(::normalize)
                .filter { it.isNotEmpty() }
            localArtists.any { local ->
                remoteArtists.any { remote ->
                    local == remote || local.contains(remote) || remote.contains(local)
                }
            }
        }.minByOrNull {
            if (durationMs > 0 && it.durationMs > 0) {
                kotlin.math.abs(it.durationMs - durationMs)
            } else {
                Long.MAX_VALUE
            }
        }
    }

    /** 歌名变体：原名/清洗名/括号内副题/分隔符后段，去重保序。 */
    private fun titleVariants(title: String, cleanTitle: String): List<String> {
        val variants = mutableListOf(title, cleanTitle)
        Regex("[（(\\[【](.+?)[)）\\]】]").findAll(title).forEach { match ->
            variants += match.groupValues[1].trim()
        }
        title.split(Regex("\\s+[-–—/]\\s+")).forEach { part ->
            variants += cleanSongTitle(part)
        }
        return variants.map { it.trim() }
            .filter { it.length >= 2 }
            .distinctBy { normalize(it) }
            .take(4)
    }

    private fun artistParts(artist: String): List<String> =
        artist.split(Regex("[/、,&+]|\\bfeat\\.?\\b|\\bft\\.?\\b", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.isNotBlank() }

    private fun firstArtistName(artist: String): String? =
        artistParts(artist).firstOrNull()

    /**
     * 搜索重试：异常退避重试；空结果只在首路重试一次（限流时接口
     * 可能返回空），其余空结果直接放弃这一路，不连发打爆接口。
     */
    private suspend fun searchWithRetry(
        query: String,
        offset: Int = 0,
        retryEmpty: Boolean = true,
    ): List<NeteaseSong> {
        var waitMs = 700L
        repeat(3) { attempt ->
            val result = runCatching {
                NeteaseApi.search(query, NeteaseSearchType.Song, 30, offset).songs
            }
            val songs = result.getOrNull()
            if (!songs.isNullOrEmpty()) return songs
            val shouldRetry = result.isFailure || (retryEmpty && attempt == 0)
            if (!shouldRetry || attempt == 2 || stopRequested) return emptyList()
            delay(waitMs)
            waitMs *= 2
        }
        return emptyList()
    }

    /**
     * 匹配评分（越小越像）：歌名（含别名/译名）权重最高，
     * 歌手、专辑、时长辅助。歌手按拆分逐个比，时长惩罚封顶，
     * 歌名精确时歌手写法差异不再整首误杀。
     */
    private fun matchScore(
        song: NeteaseSong,
        title: String,
        cleanTitle: String,
        artist: String?,
        album: String?,
        durationMs: Long,
    ): Double {
        val localNames = titleVariants(title, cleanTitle)
            .map(::normalize).filter { it.isNotEmpty() }.distinct()
        val remoteNames = listOf(song.name, cleanSongTitle(song.name), song.alias)
            .map(::normalize).filter { it.isNotEmpty() }.distinct()
        var nameScore = 60.0
        for (local in localNames) {
            for (remote in remoteNames) {
                val score = when {
                    local == remote -> 0.0
                    local.contains(remote) || remote.contains(local) -> 6.0
                    else -> (1.0 - similarity(local, remote)) * 60.0
                }
                if (score < nameScore) nameScore = score
            }
        }
        var score = nameScore
        if (artist != null) {
            val localArtists = artistParts(artist)
                .map(::normalize).filter { it.isNotEmpty() }
            val remoteArtists = (song.artistNames + song.artistText)
                .flatMap(::artistParts)
                .map(::normalize).filter { it.isNotEmpty() }.distinct()
            val artistScore = localArtists.minOfOrNull { local ->
                remoteArtists.minOfOrNull { remote ->
                    when {
                        local == remote ||
                            local.contains(remote) ||
                            remote.contains(local) -> 0.0
                        else -> (1.0 - similarity(local, remote)) * 24.0
                    }
                } ?: 12.0
            } ?: 12.0
            // 歌名已精确时，歌手转写差异（日文/罗马字）只轻罚。
            score += if (nameScore == 0.0) artistScore * 0.5 else artistScore
        }
        if (album != null && song.albumName.isNotBlank()) {
            val localAlbum = normalize(album)
            val remoteAlbum = normalize(song.albumName)
            if (localAlbum == remoteAlbum ||
                localAlbum.contains(remoteAlbum) ||
                remoteAlbum.contains(localAlbum)
            ) {
                score -= 6.0
            }
        }
        if (durationMs > 0 && song.durationMs > 0) {
            val diffSec = kotlin.math.abs(song.durationMs - durationMs) / 1000.0
            score += when {
                diffSec <= 3.0 -> 0.0
                diffSec <= 8.0 -> diffSec * 0.5
                diffSec <= 20.0 -> 4.0 + (diffSec - 8.0) * 0.5
                else -> 10.0 + minOf(diffSec - 20.0, 20.0) * 0.5
            }
        }
        return score
    }

    /** 去括号后缀/feat/版本词，得到可搜可比的干净歌名。 */
    private fun cleanSongTitle(raw: String): String {
        var value = raw
            .replace(Regex("^\\d{1,3}[.、\\s]+"), " ")
            .replace(Regex("[（(\\[【].*?[)）\\]】]"), " ")
            .replace(Regex("(?i)\\b(feat\\.?|ft\\.?|with)\\b.*$"), " ")
            .replace(
                Regex("(?i)[\\-–—]\\s*(live|remix|伴奏|翻唱|cover|instrumental).*$"),
                " ",
            )
            .replace(Regex("\\s+"), " ")
            .trim()
        if (value.isBlank()) value = raw.trim()
        return value
    }

    /** 二元组 Dice 相似度，0..1。 */
    private fun similarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.length < 2 || b.length < 2) return 0.0
        val aGrams = a.windowed(2).toSet()
        val bGrams = b.windowed(2).toSet()
        val common = aGrams.intersect(bGrams).size
        return 2.0 * common / (aGrams.size + bGrams.size)
    }

    private fun resolvedUri(item: MediaItem): Uri? =
        item.resolvedLocalUri()

    private fun displayNameOf(context: Context, item: MediaItem): String? {
        item.mediaMetadata.extras?.getString(
            com.smartisan.music.playback.LocalAudioLibrary.DisplayNameExtraKey,
        )?.takeIf { it.isNotBlank() }?.let { return it }
        val uri = resolvedUri(item) ?: return null
        if (uri.scheme != "content") return uri.lastPathSegment
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                null, null, null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    private fun normalize(value: String): String {
        val folded = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFKC)
        val builder = StringBuilder(folded.length)
        for (char in folded.lowercase()) {
            builder.append(
                when (char) {
                    // 平假名→片假名统一，日文歌名两种写法可比。
                    in 'ぁ'..'ん' -> (char.code + 0x60).toChar()
                    // 常见繁体/日文汉字→简体，跨区写法可比。
                    '愛' -> '爱'; '樂' -> '乐'; '夢' -> '梦'; '櫻' -> '樱'
                    '風' -> '风'; '雲' -> '云'; '聲' -> '声'; '聽' -> '听'
                    '淚' -> '泪'; '戀' -> '恋'; '國' -> '国'; '時' -> '时'
                    '間' -> '间'; '這' -> '这'; '個' -> '个'; '們' -> '们'
                    '來' -> '来'; '還' -> '还'; '過' -> '过'; '遠' -> '远'
                    '邊' -> '边'; '裡' -> '里'; '裏' -> '里'; '無' -> '无'
                    '與' -> '与'; '為' -> '为'; '麼' -> '么'; '嗎' -> '吗'
                    '誰' -> '谁'; '讓' -> '让'; '說' -> '说'; '話' -> '话'
                    '語' -> '语'; '詞' -> '词'; '詩' -> '诗'; '書' -> '书'
                    '長' -> '长'; '門' -> '门'; '開' -> '开'; '關' -> '关'
                    '見' -> '见'; '貝' -> '贝'; '員' -> '员'; '頁' -> '页'
                    '飛' -> '飞'; '鳥' -> '鸟'; '魚' -> '鱼'; '馬' -> '马'
                    '龍' -> '龙'; '鳳' -> '凤'; '陽' -> '阳'; '陰' -> '阴'
                    '電' -> '电'; '車' -> '车'; '東' -> '东'; '絲' -> '丝'
                    '紅' -> '红'; '綠' -> '绿'; '藍' -> '蓝'; '黃' -> '黄'
                    '黒' -> '黑'; '白' -> '白'; '青' -> '青'; '雪' -> '雪'
                    else -> char
                },
            )
        }
        return builder.toString().replace(Regex("[\\s\\p{P}·・/\\-_]+"), "")
    }

    private suspend fun applyMatch(
        context: Context,
        candidate: Candidate,
        song: NeteaseSong,
    ): Boolean {
        val item = candidate.item
        val uri = resolvedUri(item)
        var mediaStoreUpdated = false
        var coverSaved = false
        var lyricsSaved = false
        var tagsWritten = false
        // 1) MediaStore 字段回写（本应用文件可写，他人文件可能被拒，忽略）。
        if (uri != null && uri.scheme == "content") {
            mediaStoreUpdated = runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.TITLE, song.name)
                    put(MediaStore.Audio.Media.ARTIST, song.artistText)
                    put(MediaStore.Audio.Media.ALBUM_ARTIST, song.artistText)
                    if (song.albumName.isNotBlank()) {
                        put(MediaStore.Audio.Media.ALBUM, song.albumName)
                    }
                }
                context.contentResolver.update(uri, values, null, null) > 0
            }.getOrDefault(false)
        }
        // 2) 只补缺失封面，已有完整封面不重新下载/覆盖。
        // 搜索结果偶尔无封面，补查歌曲详情；下载失败重试一次。
        val coverUrl = if (!candidate.missingCover) {
            null
        } else {
            song.coverUrl ?: runCatching {
                NeteaseApi.songDetail(listOf(song.id)).firstOrNull()?.coverUrl
            }.getOrNull()
        }
        var coverBytes = coverUrl?.let { downloadCoverWithFallbacks(it) }
        if (candidate.missingCover && coverBytes == null && coverUrl != null) {
            delay(500L)
            coverBytes = downloadCoverWithFallbacks(coverUrl)
        }
        if (coverBytes != null) {
            coverSaved = runCatching {
                val file = coverFile(context, item.mediaId)
                file.parentFile?.mkdirs()
                file.writeBytes(coverBytes)
                file.length() > 0L
            }.getOrDefault(false)
        }
        // 3) 只补缺失歌词，已有完整歌词不重新下载/覆盖。
        var lyrics = if (!candidate.missingLyrics) {
            ""
        } else {
            runCatching { NeteaseApi.lyricInfo(song.id).first }
                .getOrDefault("")
        }
        if (candidate.missingLyrics && lyrics.isBlank()) {
            delay(500L)
            lyrics = runCatching { NeteaseApi.lyricInfo(song.id).first }
                .getOrDefault("")
        }
        if (lyrics.isNotBlank() && uri != null) {
            lyricsSaved = runCatching {
                writeSidecar(context, uri, song, lyrics)
                hasSidecarLyrics(context, item)
            }.getOrDefault(false)
        }
        // 4) 尽量把标签写回文件本身（可写才成功，失败不影响上面三项）。
        // 只补一项时不整包重写标签，避免把已有完整封面/歌词擦掉；
        // 单项靠封面缓存/同目录 .lrc 显示，下次扫描即可跳过。
        if (uri != null && uri.scheme == "content" &&
            coverBytes != null && lyrics.isNotBlank()
        ) {
            tagsWritten = runCatching {
                rewriteTags(context, uri, item, song, lyrics, coverBytes)
            }.getOrDefault(false)
        }
        // 按缺项验收：缺封面必须真拿到封面，缺歌词必须真拿到歌词；
        // 只回写 MediaStore 字段不算成功，否则下次还要重复处理。
        val coverDone = !candidate.missingCover || coverSaved ||
            (tagsWritten && coverBytes != null)
        val lyricsDone = !candidate.missingLyrics || lyricsSaved ||
            (tagsWritten && lyrics.isNotBlank())
        return coverDone && lyricsDone
    }

    private fun hasSidecarLyrics(context: Context, item: MediaItem): Boolean {
        val uri = resolvedUri(item) ?: return false
        if (uri.scheme != "content" || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return false
        }
        val info = runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.RELATIVE_PATH,
                ),
                null, null, null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0) to cursor.getString(1)
                } else {
                    null
                }
            }
        }.getOrNull() ?: return false
        val audioName = info.first?.takeIf { it.isNotBlank() } ?: return false
        val relativePath = info.second?.takeIf { it.isNotBlank() } ?: return false
        val base = audioName.substringBeforeLast('.', audioName)
        return runCatching {
            context.contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                arrayOf(MediaStore.MediaColumns._ID),
                MediaStore.MediaColumns.DISPLAY_NAME + " IN (?, ?) AND " +
                    MediaStore.MediaColumns.RELATIVE_PATH + "=?",
                arrayOf("$base.lrc", "$base.LRC", relativePath),
                null,
            )?.use { it.moveToFirst() } ?: false
        }.getOrDefault(false)
    }

    /** 封面多尺寸兜底：800 图失败换 400/原图，并校验真能解码。 */
    private fun downloadCoverWithFallbacks(rawUrl: String): ByteArray? {
        val variants = listOf(rawUrl, rawUrl.replace("param=800y800", "param=400y400"))
            .distinct()
        for (variant in variants) {
            val bytes = downloadCover(variant)
            if (bytes != null && isDecodableImageBytes(bytes)) return bytes
        }
        return null
    }

    private fun downloadCover(rawUrl: String): ByteArray? {
        var url = rawUrl
        if (url.startsWith("http://")) url = "https://" + url.removePrefix("http://")
        if (url.contains("music.126.net") && !url.contains("param=")) {
            url += (if (url.contains("?")) "&" else "?") + "param=800y800"
        }
        return runCatching {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 20_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0")
            }
            try {
                if (connection.responseCode !in 200..299) return@runCatching null
                val bytes = connection.inputStream.use { it.readBytes() }
                if (bytes.size > 5 * 1024 * 1024) null else bytes
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    private fun writeSidecar(
        context: Context,
        audioUri: Uri,
        song: NeteaseSong,
        lyrics: String,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val info = context.contentResolver.query(
            audioUri,
            arrayOf(
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.RELATIVE_PATH,
            ),
            null, null, null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) to cursor.getString(1)
            else null
        } ?: return
        val audioName = info.first?.takeIf { it.isNotBlank() } ?: return
        val relativePath = info.second?.takeIf { it.isNotBlank() } ?: return
        val lrcName = audioName.substringBeforeLast('.', audioName) + ".lrc"
        val collection = MediaStore.Files.getContentUri("external")
        runCatching {
            context.contentResolver.delete(
                collection,
                MediaStore.MediaColumns.DISPLAY_NAME + "=? AND " +
                    MediaStore.MediaColumns.RELATIVE_PATH + "=?",
                arrayOf(lrcName, relativePath),
            )
        }
        val header = "[ti:${song.name}]\n[ar:${song.artistText}]\n"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, lrcName)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(collection, values) ?: return
        context.contentResolver.openOutputStream(uri)?.use {
            it.write((header + lyrics.trim() + "\n").toByteArray(Charsets.UTF_8))
        }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        context.contentResolver.update(uri, values, null, null)
    }

    private fun rewriteTags(
        context: Context,
        uri: Uri,
        item: MediaItem,
        song: NeteaseSong,
        lyrics: String,
        cover: ByteArray?,
    ): Boolean {
        val resolver = context.contentResolver
        val displayName = resolver.query(
            uri,
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
            null, null, null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }.orEmpty()
        val extension = displayName.substringAfterLast('.', "").lowercase()
        if (extension !in setOf("mp3", "flac", "m4a")) return false
        val tempDir = File(context.cacheDir, "metadata-fix").apply { mkdirs() }
        val raw = File.createTempFile("raw-", ".bin", tempDir)
        val tagged = File.createTempFile("tagged-", ".bin", tempDir)
        try {
            resolver.openInputStream(uri)?.use { input ->
                raw.outputStream().use { input.copyTo(it) }
            } ?: return false
            val written = AudioTagWriter.write(
                raw,
                tagged,
                extension,
                DownloadTags(
                    title = song.name,
                    artist = song.artistText,
                    album = song.albumName,
                    durationMs = item.mediaMetadata.durationMs ?: song.durationMs,
                    lyrics = lyrics,
                    cover = cover,
                    coverMime = "image/jpeg",
                ),
            )
            if (!written) return false
            // "wt" 截断重写；非本应用文件会被系统拒绝，runCatching 兜底。
            val output = resolver.openOutputStream(uri, "wt") ?: return false
            output.use { stream ->
                tagged.inputStream().use { it.copyTo(stream) }
            }
            return true
        } finally {
            raw.delete()
            tagged.delete()
        }
    }
}
