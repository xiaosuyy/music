package com.smartisan.music.playback

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import com.smartisan.music.data.lx.ChannelSong
import com.smartisan.music.data.lx.ChannelSongStore
import com.smartisan.music.data.lx.CrossPlatformSearch
import com.smartisan.music.data.lx.SearchableChannelSources
import com.smartisan.music.data.lx.channelMediaId
import com.smartisan.music.data.lx.channelSongFromItem
import com.smartisan.music.data.lx.isChannelMediaItem
import com.smartisan.music.data.lx.LxRuntime
import com.smartisan.music.data.lx.LxScriptStore
import com.smartisan.music.data.meting.MetingResolver
import com.smartisan.music.data.online.NeteaseApi
import com.smartisan.music.data.online.NeteaseRepository
import com.smartisan.music.data.online.isOnlineNeteaseMediaItem
import com.smartisan.music.data.online.onlineNeteaseSongId
import com.smartisan.music.data.settings.AudioSourceSettingsStore
import com.smartisan.music.data.settings.PlaybackDownloadSettingsStore
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.StateFlow

/**
 * 在线歌曲播放解析链（大致对齐 Lyra）：
 * 原生 song/url/v1（试听不算成功）→ LX 脚本 wy 同 id →（开了自动换源）
 * LX 跨平台搜索匹配后 musicUrl。关掉自动换源绝不把歌名/歌手发给脚本/第三方：
 * wy 同 id 只传 id 与占位字段。
 *
 * 接入点是 ResolvingDataSource：只拦截网易 outer/url，本地路径零改动；
 * 队列/随机/循环语义不变。解析在 loader 线程同步执行，带全链 deadline；
 * 快速切歌时旧解析结果只进缓存、不覆盖新歌（ExoPlayer 取消旧 load）。
 */
internal object OnlinePlaybackResolver {

    /** 当前实际播放源种类（音质窗口只列该源真实提供的档位）。 */
    enum class SourceKind { Native, Lx, Meting, Local }

    data class SourceInfo(
        val kind: SourceKind,
        /** 实际档位 id：原生 level / LX quality / 本地格式。 */
        val qualityId: String?,
        val scriptId: String? = null,
        val source: String? = null,
        /** LX 获胜 lane 的 musicInfo，选档时原样重取链。 */
        val musicInfo: Map<String, Any?>? = null,
        val crossSource: Boolean = false,
    )

    data class Resolved(
        val url: String,
        val headers: Map<String, String> = emptyMap(),
        val origin: String,
        val sourceInfo: SourceInfo? = null,
    )

    /** 播放页选档的一次性强制解析：只走指定源/档，失败抛错不降档冒充。 */
    data class QualitySwitch(
        val kind: SourceKind,
        val qualityId: String,
        val scriptId: String? = null,
        val source: String? = null,
        val musicInfo: Map<String, Any?>? = null,
        val crossSource: Boolean = false,
    )

    private data class CacheEntry(val resolved: Resolved, val expiresAtMs: Long)

    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val failures = ConcurrentHashMap<Long, String>()
    private val resolveLocks = ConcurrentHashMap<String, Any>()

    /** 本地候选提供者（PlaybackService 注册；含隐藏标记）。 */
    @Volatile
    var localCandidatesProvider: (() -> List<LocalFirstMatcher.LocalCandidate>)? = null

    /** 在线 id → 本地 mediaId 匹配缓存，键含本地库指纹，库变化自动失效。 */
    private val localMatchCache = ConcurrentHashMap<String, String>()

    private val originsState = MutableStateFlow<Map<Long, String>>(emptyMap())

    /** 每首在线歌曲最近一次实际解析来源/音质（本地格式/原生实际档位/试听/LX 平台+协商档位），播放页标签用。 */
    val origins: StateFlow<Map<Long, String>> = originsState

    private val channelOriginsState = MutableStateFlow<Map<String, String>>(emptyMap())

    /** 渠道歌曲 mediaId → 实际解析来源/音质标签（播放页用）。 */
    val channelOrigins: StateFlow<Map<String, String>> = channelOriginsState

    private val sourceInfosState = MutableStateFlow<Map<Long, SourceInfo>>(emptyMap())
    val sourceInfos: StateFlow<Map<Long, SourceInfo>> = sourceInfosState

    private val channelSourceInfosState =
        MutableStateFlow<Map<String, SourceInfo>>(emptyMap())
    val channelSourceInfos: StateFlow<Map<String, SourceInfo>> = channelSourceInfosState

    private val pendingOnlineSwitch = ConcurrentHashMap<Long, QualitySwitch>()
    private val pendingChannelSwitch = ConcurrentHashMap<String, QualitySwitch>()

    fun requestOnlineQualitySwitch(songId: Long, switch: QualitySwitch) {
        pendingOnlineSwitch[songId] = switch
    }

    fun requestChannelQualitySwitch(mediaId: String, switch: QualitySwitch) {
        pendingChannelSwitch[mediaId] = switch
    }

    private fun recordOrigin(songId: Long, origin: String) {
        // 并发下载/播放同时写时用 update 原子合并，不丢更新。
        originsState.update { it + (songId to origin) }
    }

    private fun recordResolved(songId: Long, resolved: Resolved) {
        recordOrigin(songId, resolved.origin)
        resolved.sourceInfo?.let { info ->
            sourceInfosState.update { it + (songId to info) }
        }
    }

    private fun recordChannelResolved(mediaId: String, resolved: Resolved) {
        channelOriginsState.update { it + (mediaId to resolved.origin) }
        resolved.sourceInfo?.let { info ->
            channelSourceInfosState.update { it + (mediaId to info) }
        }
    }

    /**
     * 原生档位探测：逐档真实请求 song/url/v1，只认回了完整地址且
     * 返回 level 与请求一致的档（降档/试听不算该档可用）。
     * 同步网络，调用方放 IO 线程。
     */
    fun probeNativeQualities(
        songId: Long,
    ): List<com.smartisan.music.data.settings.NativeQuality> {
        val levels = com.smartisan.music.data.settings.NativeQuality.entries
        val executor = java.util.concurrent.Executors.newFixedThreadPool(5) { task ->
            Thread(task, "native-quality-probe").apply { isDaemon = true }
        }
        return try {
            val futures = levels.map { quality ->
                executor.submit(java.util.concurrent.Callable {
                    val result = runCatching {
                        NeteaseApi.songUrlV1(songId, quality.level)
                    }.getOrNull()
                    quality.takeIf {
                        result?.url != null && !result.isTrial &&
                            result.level.lowercase() == quality.level
                    }
                })
            }
            futures.mapNotNull { runCatching { it.get() }.getOrNull() }
        } finally {
            executor.shutdownNow()
        }
    }

    /** 已启用脚本中指定脚本/渠道实际声明的 LX 档位；脚本缺失返回空。IO 线程调用。 */
    fun declaredLxQualities(context: Context, scriptId: String, source: String): List<String> {
        val store = LxScriptStore(context)
        val info = store.list().firstOrNull { it.id == scriptId } ?: return emptyList()
        val scriptSource = store.source(scriptId) ?: return emptyList()
        return runCatching {
            LxRuntime.session(scriptId, scriptSource, info.metadata, source)
                .declaredQualities(source)
        }.getOrDefault(emptyList())
    }

    /** 最近一次失败原因（给 UI toast 用，区分哪一环失败）。 */
    fun lastFailure(songId: Long): String? = failures[songId]

    fun invalidate(songId: Long) {
        cache.keys.removeAll { it.startsWith("$songId|") }
    }

    /**
     * 同步解析（loader 线程调用）。[item] 为队列中对应条目（拿歌名/歌手/时长），
     * 找不到时只用 id 走原生 + wy。失败抛 IOException 带明确原因。
     */
    /** 最新一次真实播放解析代次：缓冲中切歌后旧解析在阶段间快速放弃，
     *  不再堆 loader 线程与 LX lane 队列（竞态闪退/卡死源头）。 */
    private val resolveGeneration = java.util.concurrent.atomic.AtomicLong(0L)

    fun resolve(
        context: Context,
        songId: Long,
        item: MediaItem?,
        prewarm: Boolean = false,
        /** 下载解析独立通道：不参与播放切歌代次，多首并发下载互不判「已切歌」，
         *  也不打断正在播放歌曲的解析。 */
        forDownload: Boolean = false,
    ): Resolved {
        val generation =
            if (prewarm || forDownload) {
                resolveGeneration.get()
            } else {
                resolveGeneration.incrementAndGet()
            }
        fun stale(): Boolean =
            !prewarm && !forDownload && resolveGeneration.get() != generation
        val settings = AudioSourceSettingsStore(context).current()
        val accountKey = if (NeteaseRepository.session.value.loggedIn) "in" else "out"
        val cacheKey =
            "$songId|${settings.quality.level}|${settings.preferredLxQuality.orEmpty()}|$accountKey|${settings.enabledScriptIds.joinToString(",")}|${settings.localFirst}" +
                "|${settings.metingEnabled}|${settings.metingEndpoint}|${settings.metingBeforeLx}"
        if (!pendingOnlineSwitch.containsKey(songId)) {
            cache[cacheKey]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }?.let {
                recordResolved(songId, it.resolved)
                return it.resolved
            }
        }
        val lock = resolveLocks.computeIfAbsent(cacheKey) { Any() }
        return synchronized(lock) {
            val switch = pendingOnlineSwitch.remove(songId)
            if (switch == null) {
                cache[cacheKey]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }?.let {
                    recordResolved(songId, it.resolved)
                    return@synchronized it.resolved
                }
            } else {
                val resolved = resolveQualitySwitch(context, songId, item, switch)
                recordResolved(songId, resolved)
                return@synchronized remember(cacheKey, resolved, LxCacheTtlMs)
            }
            val deadlineMs = System.currentTimeMillis() + ResolveDeadlineMs
            val reasons = mutableListOf<String>()

            // 0) 本地优先：同一首歌本地有就播本地文件（队列条目不变，只换音频源）。
            if (settings.localFirst && item != null) {
                val local =
                    runCatching { resolveLocalFirst(context, songId, item) }
                        .onFailure {
                            Log.w(Tag, "local-first failed: ${it.message}")
                        }
                        .getOrNull()
                if (local != null) {
                    recordResolved(songId, local)
                    return@synchronized remember(cacheKey, local, LxCacheTtlMs)
                }
            }

            if (stale()) throw IOException("已切歌，放弃旧解析")
            // 移动网络播放关闭且当前走蜂窝：本地已优先命中到这里说明
            // 本地没有，不再走网络解析（Wi-Fi 不受影响）。
            if (!forDownload &&
                !PlaybackDownloadSettingsStore.mobileNetworkPlayback(context) &&
                PlaybackDownloadSettingsStore.isOnCellular(context)
            ) {
                failures[songId] = "已关闭使用移动网络播放"
                throw IOException("已关闭使用移动网络播放")
            }
            // 1) 原生 song/url/v1
            var trialOnly = false
            runCatching { NeteaseApi.songUrlV1(songId, settings.quality.level) }
                .onSuccess { result ->
                    when {
                        result.url != null && !result.isTrial -> {
                            val ttlMs =
                                (result.expiSeconds * 1000).coerceIn(60_000L, MaxCacheTtlMs)
                            // 标签只认服务端实际返回的 level/br，不读设置档位：
                            // 设置极高但实际只给标准时显示原生标准。
                            val resolved =
                                Resolved(
                                    result.url,
                                    origin =
                                        nativeOriginLabel(
                                            level = result.level,
                                            bitrate = result.bitrate,
                                            type = result.type,
                                            isTrial = false,
                                        ),
                                    sourceInfo = SourceInfo(
                                        kind = SourceKind.Native,
                                        qualityId = result.level.lowercase()
                                            .takeIf { it.isNotBlank() }
                                            ?: settings.quality.level,
                                    ),
                                )
                            recordResolved(songId, resolved)
                            return@synchronized remember(cacheKey, resolved, ttlMs)
                        }
                        result.isTrial -> {
                            trialOnly = true
                            // 试听不算解析成功（继续走 LX），但标签先记试听；
                            // LX 成功会覆盖成 LX 实际来源/音质。
                            recordOrigin(
                                songId,
                                nativeOriginLabel(
                                    level = result.level,
                                    bitrate = result.bitrate,
                                    type = result.type,
                                    isTrial = true,
                                ),
                            )
                        }
                        else -> reasons += "原生无版权/无地址"
                    }
                }
                .onFailure { reasons += "原生解析失败：${it.message ?: "网络错误"}" }
            if (trialOnly) reasons += "原生仅试听片段"

            // 2) 官方完整音乐拿不到时，Meting 与每一个已启用的 LX 脚本
            // 全部同时异步竞速：先返回完整可用地址者胜，败者立即取消，
            // 不再等某一路超时/失败后才开始下一路。每个脚本有独立运行时线程。
            val scriptStore = LxScriptStore(context)
            val scriptInfosById = scriptStore.list().associateBy { it.id }
            val enabledScripts = settings.enabledScriptIds.mapNotNull { scriptInfosById[it] }
            fun tryMeting(): Pair<Resolved?, List<String>> {
                val localReasons = mutableListOf<String>()
                if (!settings.metingEnabled || settings.metingEndpoint.isBlank()) {
                    localReasons += "Meting 未启用或未填地址"
                    return null to localReasons
                }
                if (System.currentTimeMillis() >= deadlineMs) return null to localReasons
                val url = runCatching {
                        MetingResolver.resolve(
                            settings.metingEndpoint, settings.metingAuth, songId, settings.quality,
                        )
                    }
                    .onFailure {
                        localReasons += "Meting 失败：${it.message ?: "未知错误"}"
                    }
                    .getOrNull()
                if (url == null) {
                    if (localReasons.none { it.startsWith("Meting") }) {
                        localReasons += "Meting 未返回可用地址"
                    }
                    return null to localReasons
                }
                val placeholder = PlaceholderAudioGuard.placeholderReason(
                    url, emptyMap(), item?.mediaMetadata?.durationMs ?: 0L,
                )
                if (placeholder != null) {
                    localReasons += "Meting 返回$placeholder"
                    return null to localReasons
                }
                return Resolved(
                    url,
                    origin = settings.quality.label,
                    sourceInfo = SourceInfo(SourceKind.Meting, settings.quality.level),
                ) to localReasons
            }
            fun tryLx(
                script: com.smartisan.music.data.lx.LxScriptInfo,
            ): Pair<Resolved?, List<String>> {
                val localReasons = mutableListOf<String>()
                val label = "LX「${script.displayName}」"
                if (System.currentTimeMillis() >= deadlineMs) {
                    localReasons += "$label 解析超时（全链 25 秒）"
                    return null to localReasons
                }
                lastLxError.set(null)
                val lxResult =
                    runCatching {
                            resolveViaLx(context, script.id, songId, item, settings.autoFallback,
                                (settings.preferredLxQuality ?: settings.quality.lxQuality), deadlineMs)
                        }
                        .onFailure {
                            localReasons += "$label 失败：${it.message ?: "未知错误"}"
                        }
                        .getOrNull()
                if (lxResult == null && localReasons.none { it.startsWith(label) }) {
                    localReasons += "$label 未返回可用地址" +
                        (lastLxError.get()?.let { "（$it）" } ?: "")
                }
                return lxResult to localReasons
            }
            if (stale()) throw IOException("已切歌，放弃旧解析")
            val racers = buildList {
                add("Meting" to ::tryMeting)
                if (enabledScripts.isEmpty()) {
                    add(
                        "LX" to {
                            null to listOf(
                                if (settings.enabledScriptIds.isEmpty()) {
                                    "LX 未导入/未启用脚本"
                                } else {
                                    "LX 已启用脚本文件缺失"
                                },
                            )
                        },
                    )
                } else {
                    // 键用脚本 id 防同名脚本互相覆盖失败原因；每个脚本各占一席竞速。
                    enabledScripts.forEach { script ->
                        add("LX:${script.id}" to { tryLx(script) })
                    }
                }
            }
            val raceReasons = mutableMapOf<String, List<String>>()
            val executor = java.util.concurrent.Executors.newFixedThreadPool(racers.size) { task ->
                Thread(task, "audio-source-race").apply { isDaemon = true }
            }
            try {
                val completion = java.util.concurrent.ExecutorCompletionService<
                    Pair<String, Pair<Resolved?, List<String>>>,
                >(executor)
                val futures = racers.map { (name, attempt) ->
                    completion.submit(
                        java.util.concurrent.Callable { name to attempt() },
                    )
                }
                var remaining = futures.size
                while (remaining > 0) {
                    if (stale()) {
                        futures.forEach { it.cancel(true) }
                        throw IOException("已切歌，放弃旧解析")
                    }
                    val waitMs = deadlineMs - System.currentTimeMillis()
                    if (waitMs <= 0L) break
                    val completed = completion.poll(
                        minOf(waitMs, 100L),
                        java.util.concurrent.TimeUnit.MILLISECONDS,
                    ) ?: continue
                    remaining--
                    val (name, outcome) = runCatching { completed.get() }
                        .getOrElse { error ->
                            val failedKey = racers.firstOrNull { (candidate, _) ->
                                candidate !in raceReasons
                            }?.first ?: "音源"
                            val failedName =
                                if (failedKey.startsWith("LX:")) {
                                    val failedScript =
                                        scriptInfosById[failedKey.removePrefix("LX:")]
                                    "LX「${failedScript?.displayName ?: "脚本"}」"
                                } else {
                                    failedKey
                                }
                            failedKey to (null to listOf(
                                "$failedName 解析失败：${error.cause?.message ?: error.message ?: "未知错误"}",
                            ))
                        }
                    raceReasons[name] = outcome.second
                    val resolved = outcome.first
                    if (resolved != null) {
                        futures.forEach { it.cancel(true) }
                        recordResolved(songId, resolved)
                        return@synchronized remember(cacheKey, resolved, LxCacheTtlMs)
                    }
                }
                futures.forEach { it.cancel(true) }
            } finally {
                executor.shutdownNow()
            }
            // 失败原因按 Meting、各 LX 脚本启用顺序拼，不随竞速完成先后变化。
            racers.forEach { (name, _) ->
                reasons += raceReasons[name].orEmpty()
            }

            val reason =
                when {
                    trialOnly && enabledScripts.isEmpty() && !settings.metingEnabled ->
                        "该歌曲仅提供试听片段（可在侧边栏音源里导入 LX 脚本或填 Meting 地址兜底）"
                    reasons.isNotEmpty() -> reasons.joinToString("；")
                    else -> "无法播放"
                }
            // 解析最终失败：清掉旧标签免得挂着上次的音质（试听已记的保留）。
            if (!trialOnly) {
                originsState.update { it - songId }
            }
            failures[songId] = reason
            throw IOException(reason)
        }
    }


    /** 选档强制解析（在线）：只走指定源/档，拿不到抛错，绝不降档冒充。 */
    private fun resolveQualitySwitch(
        context: Context,
        songId: Long,
        item: MediaItem?,
        switch: QualitySwitch,
    ): Resolved {
        return when (switch.kind) {
            SourceKind.Native -> {
                val result = NeteaseApi.songUrlV1(songId, switch.qualityId)
                val url = result.url
                if (url == null || result.isTrial ||
                    result.level.lowercase() != switch.qualityId.lowercase()
                ) {
                    throw IOException("该音质档位当前不可用")
                }
                Resolved(
                    url,
                    origin = nativeOriginLabel(
                        result.level, result.bitrate, result.type, isTrial = false,
                    ),
                    sourceInfo = SourceInfo(SourceKind.Native, switch.qualityId.lowercase()),
                )
            }
            SourceKind.Lx -> {
                val scriptId = switch.scriptId ?: throw IOException("播放源信息已失效")
                val source = switch.source ?: throw IOException("播放源信息已失效")
                val store = LxScriptStore(context)
                val info = store.list().firstOrNull { it.id == scriptId }
                    ?: throw IOException("脚本已不存在")
                val scriptSource = store.source(scriptId)
                    ?: throw IOException("脚本文件缺失")
                val runtime = LxRuntime.session(scriptId, scriptSource, info.metadata, source)
                val musicInfo = switch.musicInfo ?: CrossPlatformSearch.baseMusicInfo(
                    source,
                    songId.toString(),
                    item?.mediaMetadata?.title?.toString().orEmpty(),
                    item?.mediaMetadata?.artist?.toString().orEmpty(),
                    item?.mediaMetadata?.durationMs ?: 0L,
                )
                val resolved = callMusicUrl(
                    scriptId, runtime, source, switch.qualityId, musicInfo,
                    item?.mediaMetadata?.durationMs ?: 0L,
                    crossSource = switch.crossSource,
                ) ?: throw IOException("该音质档位取链失败")
                if (resolved.sourceInfo?.qualityId != switch.qualityId) {
                    throw IOException("该音质档位当前不可用")
                }
                resolved
            }
            else -> throw IOException("当前播放源不可切换音质")
        }
    }

    /** 选档强制解析（渠道歌）：只走获胜脚本/渠道的指定档。 */
    private fun resolveChannelQualitySwitch(
        context: Context,
        song: ChannelSong,
        switch: QualitySwitch,
    ): Resolved {
        if (switch.kind != SourceKind.Lx) throw IOException("当前播放源不可切换音质")
        val scriptId = switch.scriptId ?: throw IOException("播放源信息已失效")
        val source = switch.source ?: song.source
        val store = LxScriptStore(context)
        val info = store.list().firstOrNull { it.id == scriptId }
            ?: throw IOException("脚本已不存在")
        val scriptSource = store.source(scriptId) ?: throw IOException("脚本文件缺失")
        val runtime = LxRuntime.session(scriptId, scriptSource, info.metadata, source)
        val resolved = callMusicUrl(
            scriptId, runtime, source, switch.qualityId,
            switch.musicInfo ?: song.musicInfo, song.durationMs,
            crossSource = switch.crossSource,
        ) ?: throw IOException("该音质档位取链失败")
        if (resolved.sourceInfo?.qualityId != switch.qualityId) {
            throw IOException("该音质档位当前不可用")
        }
        return resolved
    }

    private fun resolveLocalFirst(
        context: Context,
        songId: Long,
        item: MediaItem,
    ): Resolved? {
        val provider = localCandidatesProvider ?: return null
        val candidates = provider()
        if (candidates.isEmpty()) return null
        val fingerprint =
            candidates.size * 31 + candidates.sumOf { it.mediaId.hashCode() } +
                candidates.count { it.hidden } * 131
        val matchKey = "$songId|$fingerprint"
        val cachedMediaId = localMatchCache[matchKey]
        val match =
            if (cachedMediaId != null) {
                candidates.firstOrNull { it.mediaId == cachedMediaId && !it.hidden }
            } else {
                val metadata = item.mediaMetadata
                LocalFirstMatcher.findMatch(
                    LocalFirstMatcher.OnlineSong(
                        title = metadata.title?.toString().orEmpty(),
                        artist = metadata.artist?.toString().orEmpty(),
                        album = metadata.albumTitle?.toString().orEmpty(),
                        durationMs = metadata.durationMs ?: 0L,
                    ),
                    candidates,
                )?.also { localMatchCache[matchKey] = it.mediaId }
            } ?: return null
        if (!isReadable(context, match.uri)) {
            localMatchCache.remove(matchKey)
            return null
        }
        return Resolved(
            match.uri,
            origin = localOriginLabel(match.format),
            sourceInfo = SourceInfo(SourceKind.Local, match.format),
        )
    }

    private fun isReadable(context: Context, uri: String): Boolean {
        val parsed = Uri.parse(uri)
        return when (parsed.scheme) {
            "content" ->
                runCatching {
                        context.contentResolver.openFileDescriptor(parsed, "r")?.use { true }
                            ?: false
                    }
                    .getOrDefault(false)
            "file" -> parsed.path?.let { File(it).canRead() } ?: false
            else -> false
        }
    }

    private fun remember(cacheKey: String, resolved: Resolved, ttlMs: Long): Resolved {
        cache[cacheKey] = CacheEntry(resolved, System.currentTimeMillis() + ttlMs)
        return resolved
    }


    /**
     * 搜索页可切换渠道：已启用 LX 脚本 inited 实际声明 ∩ 有真实搜索实现的
     * 渠道（kw/kg/tx/mg），按固定顺序。脚本未声明/未启用就不显示，不猜渠道。
     * 同步加载脚本运行时（可能慢），调用方放 IO 线程。
     */
    fun availableSearchChannels(context: Context): List<String> {
        val settings = AudioSourceSettingsStore(context).current()
        if (settings.enabledScriptIds.isEmpty()) return emptyList()
        val store = LxScriptStore(context)
        val infosById = store.list().associateBy { it.id }
        val declared = mutableSetOf<String>()
        settings.enabledScriptIds.forEach { id ->
            val info = infosById[id] ?: return@forEach
            val source = store.source(id) ?: return@forEach
            runCatching { LxRuntime.session(id, source, info.metadata) }
                .getOrNull()
                ?.let { declared += it.declaredSources() }
        }
        return SearchableChannelSources.filter { it in declared }
    }

    /**
     * 渠道歌曲取链：与现有播放竞速一致——所有已启用 LX 脚本并行竞速，
     * 首个完整可用链接胜出。搜索渠道只决定搜哪里的歌，不限定取链脚本：
     * 每个脚本先用歌曲所属渠道直达（声明了该渠道时），同时跨其他已声明
     * 渠道按歌名/歌手/时长搜索候选竞速（自动换源恒开时）。
     */
    fun resolveChannel(
        context: Context,
        song: ChannelSong,
        forDownload: Boolean = false,
    ): Resolved {
        val settings = AudioSourceSettingsStore(context).current()
        val cacheKey =
            "channel|${song.mediaId}|${settings.quality.level}|${settings.preferredLxQuality.orEmpty()}|" +
                settings.enabledScriptIds.joinToString(",")
        if (!pendingChannelSwitch.containsKey(song.mediaId)) {
            cache[cacheKey]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }?.let {
                recordChannelResolved(song.mediaId, it.resolved)
                return it.resolved
            }
        }
        val lock = resolveLocks.computeIfAbsent(cacheKey) { Any() }
        return synchronized(lock) {
            val switch = pendingChannelSwitch.remove(song.mediaId)
            if (switch == null) {
                cache[cacheKey]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }?.let {
                    recordChannelResolved(song.mediaId, it.resolved)
                    return@synchronized it.resolved
                }
            } else {
                val resolved = resolveChannelQualitySwitch(context, song, switch)
                recordChannelResolved(song.mediaId, resolved)
                return@synchronized remember(cacheKey, resolved, LxCacheTtlMs)
            }
            if (!forDownload &&
                !PlaybackDownloadSettingsStore.mobileNetworkPlayback(context) &&
                PlaybackDownloadSettingsStore.isOnCellular(context)
            ) {
                throw IOException("已关闭使用移动网络播放")
            }
            val store = LxScriptStore(context)
            val infosById = store.list().associateBy { it.id }
            val enabledScripts = settings.enabledScriptIds.mapNotNull { infosById[it] }
            if (enabledScripts.isEmpty()) {
                throw IOException("未启用脚本，无法播放该渠道歌曲")
            }
            val deadlineMs = System.currentTimeMillis() + ResolveDeadlineMs
            val reasons = mutableListOf<String>()
            val racers = enabledScripts.map { script ->
                script to {
                    lastLxError.set(null)
                    val result = runCatching {
                        resolveChannelViaLx(
                            context, script.id, song,
                            settings.autoFallback, (settings.preferredLxQuality ?: settings.quality.lxQuality), deadlineMs,
                        )
                    }.getOrNull()
                    result to lastLxError.get()
                }
            }
            val executor = java.util.concurrent.Executors.newFixedThreadPool(racers.size) { task ->
                Thread(task, "channel-source-race").apply { isDaemon = true }
            }
            try {
                val completion = java.util.concurrent.ExecutorCompletionService<
                    Pair<com.smartisan.music.data.lx.LxScriptInfo, Pair<Resolved?, String?>>,
                >(executor)
                val futures = racers.map { (script, attempt) ->
                    completion.submit(java.util.concurrent.Callable { script to attempt() })
                }
                var remaining = futures.size
                while (remaining > 0) {
                    val waitMs = deadlineMs - System.currentTimeMillis()
                    if (waitMs <= 0L) break
                    val completed = completion.poll(
                        waitMs, java.util.concurrent.TimeUnit.MILLISECONDS,
                    ) ?: break
                    remaining--
                    val (script, outcome) = runCatching { completed.get() }.getOrNull()
                        ?: continue
                    val resolved = outcome.first
                    if (resolved != null) {
                        futures.forEach { it.cancel(true) }
                        recordChannelResolved(song.mediaId, resolved)
                        return@synchronized remember(cacheKey, resolved, LxCacheTtlMs)
                    }
                    reasons += "LX「${script.displayName}」未返回可用地址" +
                        (outcome.second?.let { "（$it）" } ?: "")
                }
                futures.forEach { it.cancel(true) }
            } finally {
                executor.shutdownNow()
            }
            throw IOException(
                reasons.ifEmpty { listOf("无法播放该渠道歌曲") }.joinToString("；"),
            )
        }
    }

    /** 单脚本内：所属渠道直达与跨渠道候选并行竞速（与 resolveViaLx 同构）。 */
    private fun resolveChannelViaLx(
        context: Context,
        scriptId: String,
        song: ChannelSong,
        autoFallback: Boolean,
        lxQuality: String,
        deadlineMs: Long,
    ): Resolved? {
        val store = LxScriptStore(context)
        val info = store.list().firstOrNull { it.id == scriptId } ?: return null
        val source = store.source(scriptId) ?: return null
        fun runtimeFor(lane: String) = LxRuntime.session(scriptId, source, info.metadata, lane)
        val baseRuntime = runtimeFor(song.source)
        val attempts = mutableListOf<() -> Resolved?>()
        if (baseRuntime.supportsSource(song.source) &&
            baseRuntime.supportsAction(song.source, "musicUrl")
        ) {
            attempts += {
                callMusicUrl(
                    scriptId, baseRuntime, song.source, lxQuality, song.musicInfo, song.durationMs,
                )
            }
        }
        if (autoFallback && song.name.isNotBlank()) {
            val sources = SearchableChannelSources.filter {
                it != song.source &&
                    baseRuntime.supportsSource(it) &&
                    baseRuntime.supportsAction(it, "musicUrl")
            }
            if (sources.isNotEmpty()) {
                attempts += {
                    val candidates = CrossPlatformSearch.searchAll(
                        song.name, song.singer, song.durationMs, sources,
                    )
                    raceCandidates(candidates.take(MaxCrossAttempts), deadlineMs) { candidate ->
                        callMusicUrl(
                            scriptId, runtimeFor(candidate.source), candidate.source, lxQuality,
                            candidate.musicInfo, song.durationMs, crossSource = true,
                        )
                    }
                }
            }
        }
        if (attempts.isEmpty()) return null
        if (attempts.size == 1) return attempts.first()()
        return raceCandidates(attempts, deadlineMs) { it() }
    }

    /** 渠道歌曲歌词：已启用脚本中声明了该渠道 lyric 的并行竞速，无声明返回 null。 */
    fun resolveChannelLyricViaLx(context: Context, song: ChannelSong): Pair<String, String>? {
        val settings = AudioSourceSettingsStore(context).current()
        if (settings.enabledScriptIds.isEmpty()) return null
        val store = LxScriptStore(context)
        val infosById = store.list().associateBy { it.id }
        val scripts = settings.enabledScriptIds.mapNotNull { infosById[it] }
        fun tryScript(
            info: com.smartisan.music.data.lx.LxScriptInfo,
        ): Pair<String, String>? = runCatching {
            val source = store.source(info.id) ?: return@runCatching null
            val runtime = LxRuntime.session(info.id, source, info.metadata, song.source)
            if (!runtime.supportsSource(song.source) ||
                !runtime.supportsAction(song.source, "lyric")
            ) {
                return@runCatching null
            }
            when (val result = runtime.callAction("lyric", song.source, "128k", song.musicInfo)) {
                is String -> result.takeIf { it.isNotBlank() }?.let { it to "" }
                is Map<*, *> -> {
                    val lyric = result["lyric"]?.toString().orEmpty()
                    val tlyric =
                        (result["tlyric"] ?: result["translation"])?.toString().orEmpty()
                    lyric.takeIf { it.isNotBlank() }?.let { it to tlyric }
                }
                else -> null
            }
        }.getOrNull()
        if (scripts.isEmpty()) return null
        if (scripts.size == 1) return tryScript(scripts.first())
        val executor = java.util.concurrent.Executors.newFixedThreadPool(scripts.size) { task ->
            Thread(task, "channel-lyric-race").apply { isDaemon = true }
        }
        return try {
            val completion =
                java.util.concurrent.ExecutorCompletionService<Pair<String, String>?>(executor)
            val futures = scripts.map { info ->
                completion.submit(java.util.concurrent.Callable { tryScript(info) })
            }
            var remaining = futures.size
            var winner: Pair<String, String>? = null
            while (remaining > 0 && winner == null) {
                val completed = completion.take()
                remaining--
                winner = runCatching { completed.get() }.getOrNull()
            }
            futures.forEach { it.cancel(true) }
            winner
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            null
        } finally {
            executor.shutdownNow()
        }
    }

    private fun resolveViaLx(
        context: Context,
        scriptId: String,
        songId: Long,
        item: MediaItem?,
        autoFallback: Boolean,
        lxQuality: String,
        deadlineMs: Long,
    ): Resolved? {
        val store = LxScriptStore(context)
        val info = store.list().firstOrNull { it.id == scriptId } ?: return null
        val source = store.source(scriptId) ?: return null
        val title = item?.mediaMetadata?.title?.toString().orEmpty()
        val artist = item?.mediaMetadata?.artist?.toString().orEmpty()
        val album = item?.mediaMetadata?.albumTitle?.toString().orEmpty()
        val durationMs = item?.mediaMetadata?.durationMs ?: 0L
        // 每平台独立运行时 lane：wy 与跨平台同时竞速，不再 wy 慢线等完才搜跨平台。
        fun runtimeFor(lane: String) = LxRuntime.session(scriptId, source, info.metadata, lane)
        val baseRuntime = runtimeFor("wy")
        val attempts = mutableListOf<() -> Resolved?>()
        if (baseRuntime.supportsSource("wy") && baseRuntime.supportsAction("wy", "musicUrl")) {
            val musicInfo =
                if (autoFallback) {
                    CrossPlatformSearch.baseMusicInfo("wy", songId.toString(), title, artist, durationMs) +
                        mapOf("albumName" to album)
                } else {
                    CrossPlatformSearch.baseMusicInfo("wy", songId.toString(), "", "", 0L)
                }
            attempts += { callMusicUrl(scriptId, baseRuntime, "wy", lxQuality, musicInfo, durationMs) }
        }
        if (autoFallback && title.isNotBlank()) {
            val sources = listOf("kw", "kg", "tx", "mg").filter {
                baseRuntime.supportsSource(it) && baseRuntime.supportsAction(it, "musicUrl")
            }
            if (sources.isNotEmpty()) {
                attempts += {
                    val candidates = CrossPlatformSearch.searchAll(title, artist, durationMs, sources)
                    raceCandidates(candidates.take(MaxCrossAttempts), deadlineMs) { candidate ->
                        callMusicUrl(
                            scriptId, runtimeFor(candidate.source), candidate.source, lxQuality,
                            candidate.musicInfo, durationMs, crossSource = true,
                        )
                    }
                }
            }
        }
        if (attempts.isEmpty()) return null
        if (attempts.size == 1) return attempts.first()()
        return raceCandidates(attempts, deadlineMs) { it() }
    }

    private fun <T> raceCandidates(
        items: List<T>,
        deadlineMs: Long,
        attempt: (T) -> Resolved?,
    ): Resolved? {
        if (items.isEmpty()) return null
        if (items.size == 1) return runCatching { attempt(items.first()) }.getOrNull()
        val executor = java.util.concurrent.Executors.newFixedThreadPool(items.size) { task ->
            Thread(task, "lx-source-race").apply { isDaemon = true }
        }
        return try {
            val completion = java.util.concurrent.ExecutorCompletionService<Resolved?>(executor)
            val futures = items.map { item ->
                completion.submit(java.util.concurrent.Callable {
                    runCatching { attempt(item) }.getOrNull()
                })
            }
            var remaining = futures.size
            var winner: Resolved? = null
            while (remaining > 0 && winner == null) {
                val waitMs = deadlineMs - System.currentTimeMillis()
                if (waitMs <= 0) break
                val completed = completion.poll(waitMs, java.util.concurrent.TimeUnit.MILLISECONDS)
                    ?: break
                remaining--
                winner = runCatching { completed.get() }.getOrNull()
            }
            futures.forEach { it.cancel(true) }
            winner
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt(); null
        } finally {
            executor.shutdownNow()
        }
    }

    /** 启动时预热已启用脚本运行时，首次点击不再付脚本加载时间。 */
    fun prewarmScripts(context: Context) {
        runCatching {
            val settings = AudioSourceSettingsStore(context).current()
            val store = LxScriptStore(context)
            val infos = store.list().associateBy { it.id }
            settings.enabledScriptIds.forEach { id ->
                val info = infos[id] ?: return@forEach
                val source = store.source(id) ?: return@forEach
                listOf("wy", "kw", "kg", "tx", "mg").forEach { lane ->
                    runCatching { LxRuntime.session(id, source, info.metadata, lane) }
                }
            }
        }
    }

    /** 并发解析各自记录 LX 错误，共享变量会串话。 */
    private val lastLxError = ThreadLocal<String?>()

    private fun callMusicUrl(
        scriptId: String,
        runtime: LxRuntime,
        source: String,
        requestedQuality: String,
        musicInfo: Map<String, Any?>,
        songDurationMs: Long = 0L,
        crossSource: Boolean = false,
    ): Resolved? {
        val quality = runtime.qualityFor(source, requestedQuality)
        val result =
            runCatching { runtime.callAction("musicUrl", source, quality, musicInfo) }
                .onFailure {
                    Log.w(Tag, "LX musicUrl $source failed: ${it.message}")
                    lastLxError.set("$source：${it.message ?: "脚本错误"}")
                }
                .getOrNull() ?: return null
        val (url, headers) =
            when (result) {
                is String -> result to emptyMap()
                is Map<*, *> -> {
                    val nested = result["data"] as? Map<*, *>
                    val foundUrl =
                        listOf(result["url"], nested?.get("url"))
                            .mapNotNull { it?.toString() }
                            .firstOrNull {
                                it.startsWith("http://") || it.startsWith("https://")
                            }
                    val rawHeaders =
                        listOf(result["headers"], nested?.get("headers"))
                            .firstOrNull { it is Map<*, *> } as? Map<*, *>
                    foundUrl to sanitizeHeaders(rawHeaders, foundUrl.orEmpty())
                }
                else -> null to emptyMap()
            }
        if (url.isNullOrBlank()) return null
        val placeholder = PlaceholderAudioGuard.placeholderReason(url, headers, songDurationMs)
        if (placeholder != null) {
            Log.w(Tag, "LX $source placeholder rejected: $placeholder")
            lastLxError.set("$source：返回$placeholder")
            return null
        }
        // 标签：平台 + 实际协商档位（quality 为与脚本声明协商后的结果，
        // 脚本声明更低实际档位时按更低显示），不读设置档位。
        val declared = lxDeclaredQuality(result)
        return Resolved(
            url,
            headers,
            origin =
                lxOriginLabel(
                    source = source,
                    negotiatedQuality = quality,
                    declaredQuality = declared,
                    crossSource = crossSource,
                ),
            sourceInfo = SourceInfo(
                kind = SourceKind.Lx,
                qualityId = effectiveLxQuality(quality, declared) ?: quality,
                scriptId = scriptId,
                source = source,
                musicInfo = musicInfo,
                crossSource = crossSource,
            ),
        )
    }

    /** 脚本回的播放头白名单：Referer/Cookie/UA/Origin/Accept，防注入。 */
    internal fun sanitizeHeaders(raw: Map<*, *>?, url: String): Map<String, String> {
        if (raw == null) return emptyMap()
        val https = url.startsWith("https://", ignoreCase = true)
        val sanitized = linkedMapOf<String, String>()
        for ((name, value) in raw) {
            val canonical =
                when (name?.toString()?.trim()?.lowercase()) {
                    "referer" -> "Referer"
                    "cookie" -> "Cookie"
                    "user-agent" -> "User-Agent"
                    "origin" -> "Origin"
                    "accept" -> "Accept"
                    else -> continue
                }
            if (canonical in sanitized) continue
            val text = value?.toString()?.trim().orEmpty()
            if (text.isEmpty() || text.any { it.code < 0x20 || it.code == 0x7f }) continue
            val accepted =
                when (canonical) {
                    "Cookie" -> https && text.length <= 4096
                    "Referer", "Origin" -> text.length <= 2048
                    else -> text.length <= 512
                }
            if (accepted) sanitized[canonical] = text
        }
        return sanitized
    }

    /** LX 歌词兜底（原生无歌词时）：所有已启用脚本同时竞速，返回 lyric to tlyric。 */
    fun resolveLyricViaLx(context: Context, songId: Long, item: MediaItem?): Pair<String, String>? {
        val settings = AudioSourceSettingsStore(context).current()
        if (settings.enabledScriptIds.isEmpty()) return null
        val store = LxScriptStore(context)
        val infosById = store.list().associateBy { it.id }
        val scripts = settings.enabledScriptIds.mapNotNull { infosById[it] }
        if (scripts.isEmpty()) return null
        val title = item?.mediaMetadata?.title?.toString().orEmpty()
        val artist = item?.mediaMetadata?.artist?.toString().orEmpty()
        val musicInfo =
            if (settings.autoFallback) {
                CrossPlatformSearch.baseMusicInfo("wy", songId.toString(), title, artist, 0L)
            } else {
                CrossPlatformSearch.baseMusicInfo("wy", songId.toString(), "", "", 0L)
            }
        fun tryScript(
            info: com.smartisan.music.data.lx.LxScriptInfo,
        ): Pair<String, String>? = runCatching {
            val source = store.source(info.id) ?: return@runCatching null
            val runtime = LxRuntime.session(info.id, source, info.metadata)
            if (!runtime.supportsSource("wy") || !runtime.supportsAction("wy", "lyric")) {
                return@runCatching null
            }
            when (val result = runtime.callAction("lyric", "wy", "128k", musicInfo)) {
                is String -> result.takeIf { it.isNotBlank() }?.let { it to "" }
                is Map<*, *> -> {
                    val lyric = result["lyric"]?.toString().orEmpty()
                    val tlyric =
                        (result["tlyric"] ?: result["translation"])?.toString().orEmpty()
                    lyric.takeIf { it.isNotBlank() }?.let { it to tlyric }
                }
                else -> null
            }
        }.getOrNull()
        if (scripts.size == 1) return tryScript(scripts.first())
        val executor = java.util.concurrent.Executors.newFixedThreadPool(scripts.size) { task ->
            Thread(task, "lx-lyric-race").apply { isDaemon = true }
        }
        return try {
            val completion =
                java.util.concurrent.ExecutorCompletionService<Pair<String, String>?>(executor)
            val futures = scripts.map { info ->
                completion.submit(java.util.concurrent.Callable { tryScript(info) })
            }
            var remaining = futures.size
            var winner: Pair<String, String>? = null
            while (remaining > 0 && winner == null) {
                val completed = completion.take()
                remaining--
                winner = runCatching { completed.get() }.getOrNull()
            }
            futures.forEach { it.cancel(true) }
            winner
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            null
        } finally {
            executor.shutdownNow()
        }
    }

    private const val Tag = "OnlinePlaybackResolver"
    private const val ResolveDeadlineMs = 25_000L
    private const val MaxCacheTtlMs = 30 * 60_000L
    private const val LxCacheTtlMs = 20 * 60_000L
    private const val MaxCrossAttempts = 4
}

/** 渠道歌曲 URI（lxchannel://<source>/<songMid>）解析，非渠道返回 null。 */
internal fun channelUriSong(uri: Uri): Pair<String, String>? {
    if (uri.scheme != com.smartisan.music.data.lx.ChannelUriScheme) return null
    val source = uri.host?.takeIf { it.isNotBlank() } ?: return null
    val songMid = uri.pathSegments.firstOrNull()?.takeIf { it.isNotBlank() } ?: return null
    return source to songMid
}

/** 是否网易 outer/url（解析链只拦截它，本地/其它 URL 原样放行）。 */
internal fun outerUrlSongId(uri: Uri): Long? {
    if (uri.host != "music.163.com") return null
    if (uri.path?.contains("/song/media/outer/url") != true) return null
    return uri.getQueryParameter("id")?.toLongOrNull()
}

/**
 * ResolvingDataSource 包装：outer/url 在打开前解析成真实地址；
 * 解析失败抛 IOException（带原因），由服务层错误分类处理。
 * [itemProvider] 按 songId 从当前队列找条目元数据。
 */
internal fun resolvingOnlineDataSourceFactory(
    context: Context,
    upstream: androidx.media3.datasource.DataSource.Factory,
    itemProvider: (Long) -> MediaItem?,
): ResolvingDataSource.Factory {
    val appContext = context.applicationContext
    return ResolvingDataSource.Factory(upstream) { dataSpec ->
        com.smartisan.music.data.webdav.webDavUriSegments(dataSpec.uri)?.let { segments ->
            val config = com.smartisan.music.data.webdav.WebDavStore.load(appContext)
                ?: throw IOException("网盘未登录，请在设置-网盘音乐登录里填写")
            return@Factory dataSpec
                .buildUpon()
                .setUri(
                    Uri.parse(
                        com.smartisan.music.data.webdav.WebDavClient
                            .urlFor(config, segments, directory = false),
                    ),
                )
                .setHttpRequestHeaders(
                    mapOf(
                        "Authorization" to com.smartisan.music.data.webdav.WebDavClient
                            .authorizationHeader(config),
                    ),
                )
                .build()
        }
        channelUriSong(dataSpec.uri)?.let { (source, songMid) ->
            val mediaId = channelMediaId(source, songMid)
            val song = OnlineQueueSnapshot.channelSong(mediaId)
                ?: ChannelSongStore.find(appContext, mediaId)
                ?: throw IOException("渠道歌曲信息已失效，请重新搜索播放")
            val resolved = OnlinePlaybackResolver.resolveChannel(appContext, song)
            return@Factory dataSpec
                .buildUpon()
                .setUri(Uri.parse(resolved.url))
                .setHttpRequestHeaders(resolved.headers)
                .build()
        }
        val songId = outerUrlSongId(dataSpec.uri) ?: return@Factory dataSpec
        val resolved = OnlinePlaybackResolver.resolve(appContext, songId, itemProvider(songId))
        dataSpec
            .buildUpon()
            .setUri(Uri.parse(resolved.url))
            .setHttpRequestHeaders(resolved.headers)
            .build()
    }
}

/**
 * 在线队列条目快照：解析发生在 ExoPlayer loader 线程，绝不能直接读 Player
 * （wrong-thread 会让所有在线歌 Source error）。主线程在队列变化时刷新快照，
 * loader 线程只读这份不可变 map。
 */
internal object OnlineQueueSnapshot {
    @Volatile
    private var items: Map<Long, MediaItem> = emptyMap()

    @Volatile
    private var channelSongs: Map<String, ChannelSong> = emptyMap()

    /** 只能在主线程调用（Player 监听回调）。 */
    fun refresh(player: androidx.media3.common.Player) {
        val map = HashMap<Long, MediaItem>()
        for (index in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(index)
            if (isOnlineNeteaseMediaItem(item)) {
                onlineNeteaseSongId(item)?.let { map[it] = item }
            }
        }
        items = map
        val channels = HashMap<String, ChannelSong>()
        for (index in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(index)
            if (isChannelMediaItem(item)) {
                channelSongFromItem(item)?.let { channels[item.mediaId] = it }
            }
        }
        channelSongs = channels
    }

    fun item(songId: Long): MediaItem? = items[songId]

    fun channelSong(mediaId: String): ChannelSong? = channelSongs[mediaId]
}
