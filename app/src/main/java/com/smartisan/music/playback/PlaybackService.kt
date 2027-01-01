@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.smartisan.music.playback

import android.Manifest
import android.app.PendingIntent
import android.os.Handler
import android.os.Looper
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.smartisan.music.data.online.NeteaseCrypto
import com.smartisan.music.data.online.isOnlineNeteaseMediaItem
import com.smartisan.music.data.online.onlineNeteaseSongId
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import androidx.core.content.ContextCompat
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.ListeningExecutorService
import com.google.common.util.concurrent.MoreExecutors
import com.google.common.util.concurrent.SettableFuture
import com.smartisan.music.MainActivity
import com.smartisan.music.data.library.LibraryExclusions
import com.smartisan.music.data.library.LibraryExclusionsStore
import com.smartisan.music.data.online.NeteaseRepository
import com.smartisan.music.data.settings.TrafficUsageStore
import com.smartisan.music.data.online.onlineSourcePlaylistId
import com.smartisan.music.data.playback.PlayHistoryEntry
import com.smartisan.music.data.playback.PlayHistoryStore
import com.smartisan.music.data.playback.PlaybackStatsRepository
import com.smartisan.music.data.settings.PlaybackSettings
import com.smartisan.music.data.settings.PlaybackSettingsStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

class PlaybackService : MediaLibraryService() {

    private var player: ExoPlayer? = null
    private var mediaLibrarySession: MediaLibrarySession? = null
    private lateinit var localAudioLibrary: LocalAudioLibrary
    private lateinit var libraryExecutor: ListeningExecutorService
    private lateinit var libraryRefreshExecutor: ListeningExecutorService
    private lateinit var libraryExclusionsStore: LibraryExclusionsStore
    private lateinit var playbackSettingsStore: PlaybackSettingsStore
    private lateinit var playbackStatsRepository: PlaybackStatsRepository
    private lateinit var playbackSessionStateStore: PlaybackSessionStateStore
    private var playbackSessionStateCoordinator: PlaybackSessionStateCoordinator? = null
    private var playbackPlayCountTracker: PlaybackPlayCountTracker? = null
    private var playbackAudioFxController: PlaybackAudioFxController? = null
    private var lyricsOverlayController: LyricsOverlayController? = null
    private var overlaySettings: PlaybackSettings = PlaybackSettings()
    private var appliedAllowSimultaneousPlayback: Boolean? = null
    private var overlayLyricsMediaId: String? = null
    private var overlayLyrics: EmbeddedLyrics? = null
    private var overlayLyricsLoadAttemptMs = 0L
    private var overlayLyricsLoadToken = 0L
    private var trafficSampleTicks = 0
    private val lyricsOverlayTick = object : Runnable {
        override fun run() {
            // tick 链不能因一次异常断掉，否则悬浮歌词永久停更/消失。
            runCatching { updateLyricsOverlay() }
            // 听歌流量采样约每 4.5 秒一次（仅在线播放时计）。
            if (++trafficSampleTicks >= 15) {
                trafficSampleTicks = 0
                runCatching { sampleTrafficUsage() }
            }
            mainHandler.postDelayed(this, LyricsOverlayTickMillis)
        }
    }

    private fun sampleTrafficUsage() {
        val playbackPlayer = player ?: return
        val item = playbackPlayer.currentMediaItem
        if (!playbackPlayer.isPlaying || item == null ||
            !isOnlineNeteaseMediaItem(item)
        ) {
            // 非在线播放只更新基线，不把浏览等流量算进听歌。
            TrafficUsageStore.sample(this, null, null)
            return
        }
        val songId = onlineNeteaseSongId(item)
        val origin = songId?.let { OnlinePlaybackResolver.origins.value[it] }
        TrafficUsageStore.sample(this, item.mediaId, origin)
    }
    private var playbackMetadataPreloader: PlaybackMetadataPreloader? = null
    private var mediaSessionArtworkBitmapLoader: MediaSessionArtworkBitmapLoader? = null
    private var pendingStatsLibraryRefreshJob: Job? = null
    private var pendingRatingLibraryRefreshJob: Job? = null
    private var pendingPlaybackStartJob: Job? = null
    private var pendingPlaybackStartFuture: SettableFuture<SessionResult>? = null
    private val playbackStartRequestGeneration = AtomicLong()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val playbackStartFadeController = PlaybackStartFadeController(serviceScope)
    private val smartTransitionController = SmartTransitionController(serviceScope)
    @Volatile private var exclusionsSnapshot: LibraryExclusions = LibraryExclusions()
    private val exclusionsReady = CompletableDeferred<LibraryExclusions>()
    private val audioFxPlayerListener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            playbackAudioFxController?.setAudioSessionId(audioSessionId)
        }
    }
    private val playbackStartFadePlayerListener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            val playbackPlayer = player ?: return
            playbackStartFadeController.onPlayWhenReadyChanged(playbackPlayer, playWhenReady)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val playbackPlayer = player ?: return
            playbackStartFadeController.onIsPlayingChanged(playbackPlayer, isPlaying)
        }
    }
    // 在线播放错误分类：403/410 失效重解析一次；解析失败带原因提示；
    // 连续失败跳歌有上限防死循环。本地歌曲出错保持原行为。
    private var consecutiveOnlineFailures = 0
    private var retriedOnlineMediaId: String? = null

    // 最近播放历史：真正出声（isPlaying）才写入，失败跳过/试听（解析链
    // 不返回试听地址，根本播不起来）不会写入；同一首暂停恢复不重复写，
    // 单曲循环间隔足够才再记一次。登录时同步上报网易云听歌记录。
    private var lastHistoryKey: String? = null
    private var lastHistoryAtMs = 0L
    private val playHistoryListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) recordPlayHistoryIfNeeded(repeat = false)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (player?.isPlaying == true) {
                recordPlayHistoryIfNeeded(
                    repeat = reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT,
                )
            }
        }
    }

    private fun recordPlayHistoryIfNeeded(repeat: Boolean) {
        val playbackPlayer = player ?: return
        if (!playbackPlayer.isPlaying) return
        val item = playbackPlayer.currentMediaItem ?: return
        val entry = playHistoryEntryOf(item) ?: return
        val now = System.currentTimeMillis()
        if (entry.key == lastHistoryKey) {
            // 同一首：暂停恢复不刷屏；单曲循环播完一轮（间隔 >=60s）才再记。
            if (!repeat || now - lastHistoryAtMs < HistoryRepeatMinIntervalMs) return
        }
        lastHistoryKey = entry.key
        lastHistoryAtMs = now
        val stamped = entry.copy(playedAtMs = now)
        serviceScope.launch(Dispatchers.IO) {
            runCatching { PlayHistoryStore(this@PlaybackService).record(stamped) }
        }
        if (stamped.isOnline) {
            NeteaseRepository.initialize(this)
            NeteaseRepository.reportPlay(
                songId = stamped.onlineSongId,
                sourceId = onlineSourcePlaylistId(item) ?: 0L,
                playedSeconds = stamped.durationMs / 1000L,
            )
        }
    }

    private fun playHistoryEntryOf(item: MediaItem): PlayHistoryEntry? {
        val metadata = item.mediaMetadata
        val title = metadata.title?.toString()?.takeIf { it.isNotBlank() } ?: return null
        val artist = metadata.artist?.toString().orEmpty()
        val album = metadata.albumTitle?.toString().orEmpty()
        val durationMs = metadata.durationMs?.takeIf { it > 0L } ?: 0L
        return if (isOnlineNeteaseMediaItem(item)) {
            val songId = onlineNeteaseSongId(item) ?: return null
            // 试听不写入（解析链不返回试听地址，此为双保险）。
            if (OnlinePlaybackResolver.origins.value[songId]?.contains("试听") == true) {
                return null
            }
            PlayHistoryEntry(
                key = "online-$songId",
                onlineSongId = songId,
                title = title,
                artist = artist,
                album = album,
                coverUrl = metadata.artworkUri?.toString(),
                durationMs = durationMs,
            )
        } else {
            val localId = item.mediaId.trim()
            if (localId.toLongOrNull() == null) return null
            PlayHistoryEntry(
                key = "local-$localId",
                localMediaId = localId,
                title = title,
                artist = artist,
                album = album,
                coverUrl = metadata.artworkUri?.toString(),
                durationMs = durationMs,
            )
        }
    }
    private var prewarmJob: Job? = null
    private val onlinePlaybackErrorListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                consecutiveOnlineFailures = 0
                retriedOnlineMediaId = null
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // 下一首预解析（懒、限流、可取消）：只暖缓存，不抢当前播放。
            prewarmJob?.cancel()
            val playbackPlayer = player ?: return
            val nextIndex = playbackPlayer.nextMediaItemIndex
            if (nextIndex == C.INDEX_UNSET) return
            val nextItem = runCatching { playbackPlayer.getMediaItemAt(nextIndex) }.getOrNull()
                ?: return
            if (com.smartisan.music.data.lx.isChannelMediaItem(nextItem)) {
                prewarmJob = serviceScope.launch(Dispatchers.IO) {
                    delay(300L)
                    val song = com.smartisan.music.data.lx.channelSongFromItem(nextItem)
                        ?: com.smartisan.music.data.lx.ChannelSongStore
                            .find(this@PlaybackService, nextItem.mediaId)
                    if (song != null) {
                        runCatching {
                            OnlinePlaybackResolver.resolveChannel(this@PlaybackService, song)
                        }
                    }
                }
                return
            }
            if (!isOnlineNeteaseMediaItem(nextItem)) return
            val songId = onlineNeteaseSongId(nextItem) ?: return
            prewarmJob = serviceScope.launch(Dispatchers.IO) {
                delay(300L)
                runCatching {
                    OnlinePlaybackResolver.resolve(this@PlaybackService, songId, nextItem, prewarm = true)
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val playbackPlayer = player ?: return
            val failedItem = playbackPlayer.currentMediaItem ?: return
            if (!isOnlineNeteaseMediaItem(failedItem) &&
                !com.smartisan.music.data.lx.isChannelMediaItem(failedItem)
            ) {
                return
            }
            val songId = onlineNeteaseSongId(failedItem)
            val httpCode = generateSequence(error.cause) { it.cause }
                .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
                .firstOrNull()?.responseCode
            Log.w(
                PlaybackDiagnosticsTag,
                "Online track failed id=${failedItem.mediaId} http=$httpCode error=${error.message}",
            )
            val failedMediaId = failedItem.mediaId
            // 403/410：地址失效，清缓存重解析同一首一次。
            if ((httpCode == 403 || httpCode == 410) && retriedOnlineMediaId != failedMediaId) {
                retriedOnlineMediaId = failedMediaId
                if (songId != null) OnlinePlaybackResolver.invalidate(songId)
                mainHandler.post {
                    val p = player ?: return@post
                    if (p.currentMediaItem?.mediaId != failedMediaId) return@post
                    p.prepare()
                    p.play()
                }
                return
            }
            consecutiveOnlineFailures += 1
            val reason = songId?.let { OnlinePlaybackResolver.lastFailure(it) }
            if (!playbackPlayer.hasNextMediaItem() || consecutiveOnlineFailures > MaxConsecutiveSkips) {
                mainHandler.post {
                    Toast.makeText(
                        this@PlaybackService,
                        reason ?: "在线歌曲无法播放，已停止自动跳歌",
                        Toast.LENGTH_LONG,
                    ).show()
                }
                return
            }
            // Media3 在 onPlayerError 回调返回之后才切 IDLE，投递到下一消息循环再跳。
            mainHandler.post {
                val p = player ?: return@post
                if (p.currentMediaItem?.mediaId != failedMediaId) return@post
                p.seekToNextMediaItem()
                p.prepare()
                p.play()
                Toast.makeText(
                    this@PlaybackService,
                    reason?.let { "已跳过：$it" } ?: "已跳过无法播放的在线歌曲",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        serviceScope.launch(Dispatchers.IO) { OnlinePlaybackResolver.prewarmScripts(this@PlaybackService) }
        playbackStatsRepository = PlaybackStatsRepository.getInstance(this)
        localAudioLibrary = LocalAudioLibrary(
            context = this,
            playbackStatsProvider = playbackStatsRepository::getStats,
            playbackStatsByIdsProvider = playbackStatsRepository::getStats,
        )
        libraryExclusionsStore = LibraryExclusionsStore(this)
        // 本地优先：在线解析前先查本地库（隐藏/排除的不算“有”）。
        OnlinePlaybackResolver.localCandidatesProvider = {
            val exclusions = exclusionsSnapshot
            localAudioLibrary.getAudioItems().map { item ->
                val relativePath =
                    item.mediaMetadata.extras
                        ?.getString(LocalAudioLibrary.RelativePathExtraKey)
                LocalFirstMatcher.LocalCandidate(
                    mediaId = item.mediaId,
                    title = item.mediaMetadata.title?.toString().orEmpty(),
                    artist = item.mediaMetadata.artist?.toString().orEmpty(),
                    album = item.mediaMetadata.albumTitle?.toString().orEmpty(),
                    durationMs = item.mediaMetadata.durationMs ?: 0L,
                    uri = item.localConfiguration?.uri?.toString().orEmpty(),
                    hidden = exclusions.isMediaHidden(item.mediaId, relativePath),
                    format =
                        item.mediaMetadata.extras?.getString(
                            LocalAudioLibrary.AudioFormatExtraKey
                        )
                            ?: item.mediaMetadata.extras?.getString(
                                LocalAudioLibrary.AudioQualityBadgeExtraKey
                            ),
                )
            }
        }
        playbackSettingsStore = PlaybackSettingsStore(this)
        playbackSessionStateStore = PlaybackSessionStateStore(this)
        libraryExecutor = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())
        libraryRefreshExecutor = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        // Online (NetEase) streams redirect to an http CDN host, so cross-protocol redirects
        // must be allowed for playback to start. Unavailable tracks redirect to an HTML page
        // that HTTP 200 + text/html; refusing non-audio responses makes ExoPlayer fail fast
        // and lets onlinePlaybackErrorListener skip to the next track.
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent(NeteaseCrypto.UserAgent)
            .setContentTypePredicate { contentType ->
                val mime = contentType.substringBefore(';').trim().lowercase()
                // 无版权歌 302 到 HTML 404 页但仍是 HTTP 200，只接受音频 MIME 才能在
                // 打开阶段就失败并触发 onPlayerError → 自动跳下一首。
                // 正常 CDN 返回 audio/mpeg，兼容少数返回 application/octet-stream 的源。
                // Meting/LX CDN 常回空/binary/octet-stream 等非标准音频 MIME，
                // 只拒明确的 HTML/JSON/文本错误页，其余放行给解码器判定。
                mime.isEmpty() || mime.startsWith("audio/") ||
                    mime.contains("octet-stream") ||
                    (mime != "text/html" && mime != "application/json" &&
                        !mime.startsWith("text/"))
            }
        // 在线 outer/url 先经解析链（原生 song/url/v1 → LX 兜底）换成真实地址；
        // 本地与其它 URL 原样放行，本地播放路径零改动。解析出的 http(s)
        // 流经音乐磁盘缓存（存储空间页可清/设上限），本地文件不进缓存。
        val mediaSourceFactory = DefaultMediaSourceFactory(
            resolvingOnlineDataSourceFactory(
                context = this,
                upstream = MusicCachingDataSourceFactory(
                    this,
                    DefaultDataSource.Factory(this, httpDataSourceFactory),
                ),
                itemProvider = { songId -> OnlineQueueSnapshot.item(songId) },
            ),
        )

        val exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                setWakeMode(C.WAKE_MODE_LOCAL)
                setPreloadConfiguration(ExoPlayer.PreloadConfiguration(PlaylistPreloadDurationUs))
            }
        val artworkBitmapLoader = MediaSessionArtworkBitmapLoader(this)

        player = exoPlayer
        playbackAudioFxController = PlaybackAudioFxController().also { controller ->
            controller.setAudioSessionId(exoPlayer.audioSessionId)
        }
        exoPlayer.addListener(audioFxPlayerListener)
        exoPlayer.addListener(playbackStartFadePlayerListener)
        exoPlayer.addListener(onlinePlaybackErrorListener)
        exoPlayer.addListener(playHistoryListener)
        exoPlayer.addListener(smartTransitionController.listener { player })
        // 主线程维护在线队列快照，供 loader 线程解析时读元数据（禁止跨线程读 Player）。
        exoPlayer.addListener(
            object : Player.Listener {
                override fun onTimelineChanged(
                    timeline: androidx.media3.common.Timeline,
                    reason: Int,
                ) {
                    OnlineQueueSnapshot.refresh(exoPlayer)
                }

                override fun onMediaItemTransition(
                    mediaItem: MediaItem?,
                    reason: Int,
                ) {
                    OnlineQueueSnapshot.refresh(exoPlayer)
                }
            },
        )
        playbackMetadataPreloader = PlaybackMetadataPreloader(
            context = this,
            player = exoPlayer,
            scope = serviceScope,
        ).also { preloader ->
            preloader.start()
        }
        mediaSessionArtworkBitmapLoader = artworkBitmapLoader
        mediaLibrarySession = MediaLibrarySession.Builder(
            this,
            PlaybackStartFadePlayer(exoPlayer, playbackStartFadeController),
            PlaybackLibrarySessionCallback(),
        )
            .setSessionActivity(createSessionActivityPendingIntent())
            .setBitmapLoader(artworkBitmapLoader)
            .build()

        playbackPlayCountTracker = PlaybackPlayCountTracker(
            player = exoPlayer,
            repository = playbackStatsRepository,
            scope = serviceScope,
            onPlayCountChanged = {
                scheduleStatsLibraryRefresh()
            },
        ).also { tracker ->
            tracker.start()
        }

        playbackSessionStateCoordinator = PlaybackSessionStateCoordinator(
            context = this,
            player = exoPlayer,
            stateStore = playbackSessionStateStore,
            scope = serviceScope,
            canLoadLibraryItems = { hasAudioPermission() },
            loadLibraryItemsByQueueKeys = { queueKeys -> getAudioItemsByQueueKeys(queueKeys) },
        ).also { coordinator ->
            coordinator.start()
        }

        serviceScope.launch(Dispatchers.IO) {
            libraryExclusionsStore.exclusions.collect { exclusions ->
                exclusionsSnapshot = exclusions
                if (!exclusionsReady.isCompleted) {
                    exclusionsReady.complete(exclusions)
                }
                withContext(Dispatchers.Main.immediate) {
                    removeHiddenQueuedItems(exclusions)
                    mediaLibrarySession?.notifyChildrenChanged(
                        LocalAudioLibrary.ROOT_ID,
                        Int.MAX_VALUE,
                        null,
                    )
                }
            }
        }
        serviceScope.launch(Dispatchers.Main.immediate) {
            while (true) {
                try {
                    playbackSettingsStore.settings.collect { settings ->
                        // 先落状态栏设置；任一副作用异常不能杀掉收集，
                        // 否则开关明明开着、服务却永远停在默认关闭。
                        overlaySettings = settings
                        runCatching { playbackAudioFxController?.setSettings(settings) }
                        runCatching {
                            smartTransitionController.setEnabled(
                                settings.smartTransitionEnabled || settings.crossfadeEnabled,
                                player,
                            )
                        }
                        if (appliedAllowSimultaneousPlayback !=
                            settings.allowSimultaneousPlaybackEnabled
                        ) {
                            appliedAllowSimultaneousPlayback =
                                settings.allowSimultaneousPlaybackEnabled
                            runCatching {
                                player?.setAudioAttributes(
                                    AudioAttributes.Builder()
                                        .setUsage(C.USAGE_MEDIA)
                                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                                        .build(),
                                    !settings.allowSimultaneousPlaybackEnabled,
                                )
                            }
                        }
                        runCatching { updateLyricsOverlay() }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Throwable) {
                    delay(1_000L)
                }
            }
        }
        // 状态栏/桌面歌词悬浮窗：服务内定时刷新当前行（暂停时状态栏隐藏）。
        lyricsOverlayController = LyricsOverlayController(this) { x, y ->
            serviceScope.launch { playbackSettingsStore.setDesktopLyricsPosition(x, y) }
        }
        mainHandler.post(lyricsOverlayTick)
    }

    private fun updateLyricsOverlay() {
        val controller = lyricsOverlayController ?: return
        val settings = overlaySettings
        if (!settings.statusBarLyricsEnabled && !settings.desktopLyricsEnabled) {
            controller.update(settings, null, isPlaying = false)
            return
        }
        val playbackPlayer = player
        val item = playbackPlayer?.currentMediaItem
        if (playbackPlayer == null || item == null) {
            controller.update(settings, null, isPlaying = false)
            return
        }
        val lyricsKey = item.mediaId + "|" + (item.resolvedLocalUri()?.toString() ?: "")
        if (overlayLyricsMediaId != lyricsKey) {
            overlayLyricsMediaId = lyricsKey
            overlayLyrics = NowPlayingLyricsRepository.peek(item)
            overlayLyricsLoadAttemptMs = 0L
            overlayLyricsLoadToken++
        }
        if (overlayLyrics == null) {
            // 歌词页/预加载可能刚把歌词放进缓存，tick 直接取，不等重试。
            overlayLyrics = NowPlayingLyricsRepository.peek(item)
        }
        if (overlayLyrics?.isTimeSynced != true) {
            // 歌词页本地歌优先用轨道内嵌元数据，服务侧仓库加载却可能
            // 失败（URI/Retriever），出现歌词页有词、状态栏没词。直接
            // 从播放器当前轨道取同一份内嵌歌词兜底并回填缓存。
            val trackLyrics = runCatching {
                extractEmbeddedLyrics(playbackPlayer.currentTracks)
            }.getOrNull()
            if (trackLyrics != null &&
                trackLyrics.lines.any { it.text.isNotBlank() } &&
                (overlayLyrics == null || trackLyrics.isTimeSynced)
            ) {
                overlayLyrics = trackLyrics
                NowPlayingLyricsRepository.put(item, trackLyrics)
            }
        }
        val needsLyricsRetry = overlayLyrics == null ||
            overlayLyrics?.lines?.none {
                it.text.isNotBlank() || it.translation.isNotBlank()
            } == true ||
            overlayLyrics?.isTimeSynced != true
        // 关键：首次失败会被仓库记入 5 分钟缺失冷却，普通 load() 每
        // 10 秒重试也只会立刻返回 null，整首唱着没状态栏歌词。必须
        // reload() 绕过冷却；无时间轴歌词也周期尝试升级为时间轴版。
        val retryIntervalMs = if (overlayLyrics == null) {
            OverlayLyricsRetryMillis
        } else {
            OverlayLyricsUpgradeRetryMillis
        }
        if (needsLyricsRetry &&
            SystemClock.elapsedRealtime() - overlayLyricsLoadAttemptMs >= retryIntervalMs
        ) {
            overlayLyricsLoadAttemptMs = SystemClock.elapsedRealtime()
            overlayLyricsLoadToken++
            serviceScope.launch {
                val loaded = runCatching {
                    NowPlayingLyricsRepository.reload(this@PlaybackService, item)
                }.getOrNull()
                if (overlayLyricsMediaId == lyricsKey && loaded != null &&
                    (overlayLyrics == null || loaded.isTimeSynced ||
                        overlayLyrics?.isTimeSynced != true)
                ) {
                    overlayLyrics = loaded
                    runCatching { updateLyricsOverlay() }
                }
            }
        }
        val lyrics = overlayLyrics
        val positionMs = playbackPlayer.currentPosition.coerceAtLeast(0L)
        val displayLines = lyrics?.lines.orEmpty().filter {
            it.text.isNotBlank() || it.translation.isNotBlank()
        }
        val currentLine = when {
            displayLines.isEmpty() -> null
            lyrics?.isTimeSynced == true &&
                displayLines.any { it.timestampMs != null } -> {
                // 不假设行已排序：取时间戳不超过当前进度且最大的一行；
                // 前奏期先显示第一行，间奏保留上一行。
                displayLines.filter { (it.timestampMs ?: Long.MAX_VALUE) <= positionMs }
                    .maxByOrNull { it.timestampMs ?: Long.MIN_VALUE }
                    ?: displayLines.minByOrNull { it.timestampMs ?: Long.MAX_VALUE }
            }
            else -> {
                // 纯文本歌词没有时间轴也不能整首不显示：按播放进度
                // 比例推进行；时长未知时每 5 秒推进一行。
                val durationMs = playbackPlayer.duration
                val index = if (durationMs > 0L) {
                    ((positionMs.toDouble() / durationMs.toDouble()) * displayLines.size)
                        .toInt()
                } else {
                    (positionMs / 5_000L).toInt()
                }.coerceIn(0, displayLines.lastIndex)
                displayLines[index]
            }
        }
        controller.update(
            settings,
            currentLine?.text?.takeIf(String::isNotBlank)
                ?: currentLine?.translation?.takeIf(String::isNotBlank),
            currentLine?.translation?.takeIf {
                it.isNotBlank() && currentLine.text.isNotBlank()
            },
            // 缓冲/切歌过渡时 isPlaying 会短暂变 false，按它隐藏会闪没；
            // 以用户播放意图为准，暂停（playWhenReady=false）才隐藏。
            isPlaying = playbackPlayer.playWhenReady &&
                playbackPlayer.playbackState != Player.STATE_ENDED &&
                playbackPlayer.playbackState != Player.STATE_IDLE,
        )
    }

    override fun onGetSession(
        controllerInfo: MediaSession.ControllerInfo,
    ): MediaLibrarySession? = mediaLibrarySession

    override fun onDestroy() {
        if (!exclusionsReady.isCompleted) {
            exclusionsReady.complete(exclusionsSnapshot)
        }
        playbackSessionStateCoordinator?.let { coordinator ->
            runBlocking {
                coordinator.saveNow()
            }
            coordinator.stop()
        }
        playbackSessionStateCoordinator = null
        playbackPlayCountTracker?.let { tracker ->
            runBlocking {
                tracker.stopAndFlush()
            }
        }
        playbackPlayCountTracker = null
        pendingStatsLibraryRefreshJob?.cancel()
        pendingStatsLibraryRefreshJob = null
        pendingRatingLibraryRefreshJob?.cancel()
        pendingRatingLibraryRefreshJob = null
        playbackMetadataPreloader?.stop()
        playbackMetadataPreloader = null
        cancelPendingPlaybackStart()
        mainHandler.removeCallbacks(lyricsOverlayTick)
        lyricsOverlayController?.destroy()
        lyricsOverlayController = null
        serviceScope.cancel()
        PlaybackSleepTimer.cancel()
        player?.removeListener(audioFxPlayerListener)
        player?.removeListener(playbackStartFadePlayerListener)
        player?.removeListener(onlinePlaybackErrorListener)
        smartTransitionController.release(player)
        playbackStartFadeController.release(player)
        playbackAudioFxController?.release()
        playbackAudioFxController = null
        mediaLibrarySession?.release()
        mediaLibrarySession = null

        player?.release()
        player = null
        mediaSessionArtworkBitmapLoader?.shutdown()
        mediaSessionArtworkBitmapLoader = null
        libraryExecutor.shutdown()
        libraryRefreshExecutor.shutdown()

        super.onDestroy()
    }

    private fun hasAudioPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun getAudioItems(forceRefresh: Boolean = false): List<MediaItem> {
        if (!hasAudioPermission()) {
            return emptyList()
        }
        val exclusions = if (exclusionsReady.isCompleted) {
            exclusionsSnapshot
        } else {
            runBlocking { exclusionsReady.await() }
        }
        return localAudioLibrary.getAudioItems(forceRefresh = forceRefresh)
            .asSequence()
            .filter { item ->
                val relativePath = item.mediaMetadata.extras
                    ?.getString(LocalAudioLibrary.RelativePathExtraKey)
                !exclusions.isMediaHidden(item.mediaId, relativePath)
            }
            .toList()
    }

    private fun getAudioItemsByIds(mediaIds: List<String>): List<MediaItem> {
        if (!hasAudioPermission() || mediaIds.isEmpty()) {
            return emptyList()
        }
        val exclusions = if (exclusionsReady.isCompleted) {
            exclusionsSnapshot
        } else {
            runBlocking { exclusionsReady.await() }
        }
        return localAudioLibrary.getAudioItemsByIds(mediaIds)
            .asSequence()
            .filter { item ->
                val relativePath = item.mediaMetadata.extras
                    ?.getString(LocalAudioLibrary.RelativePathExtraKey)
                !exclusions.isMediaHidden(item.mediaId, relativePath)
            }
            .toList()
    }

    private fun resolveSessionPlaybackMediaItems(mediaItems: List<MediaItem>): MutableList<MediaItem> {
        mediaItems.resolveDirectSessionPlaybackItemsOrNull()?.let { directItems ->
            return directItems
        }
        val localItemsById = getAudioItemsByIds(
            mediaItems
                .filterNot(MediaItem::canResolveDirectSessionPlaybackItem)
                .map(MediaItem::mediaId),
        ).associateBy(MediaItem::mediaId)
        return mediaItems.mapNotNullTo(mutableListOf()) { item ->
            item.toDirectSessionPlaybackItemOrNull() ?: localItemsById[item.mediaId]
        }
    }

    private fun replaceResolvedQueueAndPlay(
        mediaItems: List<MediaItem>,
        startIndex: Int,
        shuffleModeEnabled: Boolean,
    ): SessionResult {
        val safeStartIndex = playbackQueueStartIndex(
            itemCount = mediaItems.size,
            startIndex = startIndex,
        ) ?: return SessionResult(SessionError.ERROR_BAD_VALUE)
        val playbackPlayer = player ?: return SessionResult(SessionError.ERROR_UNKNOWN)
        playbackStartFadeController.protectNextPlayback(playbackPlayer)
        playbackPlayer.replaceQueueAndPlayDirect(
            mediaItems = mediaItems,
            startIndex = safeStartIndex,
            shuffleModeEnabled = shuffleModeEnabled,
        )
        return SessionResult(SessionResult.RESULT_SUCCESS)
    }

    private fun replaceQueueAndPlayFromSessionCommand(args: Bundle): ListenableFuture<SessionResult> {
        val mediaItems = args.decodeReplaceQueueAndPlayMediaItems()
        val startIndex = args.getInt(ReplaceQueueStartIndexKey, 0)
        val shuffleModeEnabled = args.getBoolean(ReplaceQueueShuffleModeKey, false)
        val safeStartIndex = playbackQueueStartIndex(
            itemCount = mediaItems.size,
            startIndex = startIndex,
        ) ?: return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
        val requestGeneration = playbackStartRequestGeneration.incrementAndGet()
        cancelPendingPlaybackStart()

        val resultFuture = SettableFuture.create<SessionResult>()
        pendingPlaybackStartFuture = resultFuture
        lateinit var startJob: Job
        startJob = serviceScope.launch {
            val result = try {
                val resolvedItems = withContext(Dispatchers.IO) {
                    resolveSessionPlaybackMediaItems(mediaItems)
                }
                if (playbackStartRequestGeneration.get() != requestGeneration) {
                    SessionResult(SessionResult.RESULT_SUCCESS)
                } else {
                    replaceResolvedQueueAndPlay(
                        mediaItems = resolvedItems,
                        startIndex = safeStartIndex,
                        shuffleModeEnabled = shuffleModeEnabled,
                    )
                }
            } catch (_: CancellationException) {
                SessionResult(SessionResult.RESULT_SUCCESS)
            } catch (error: Exception) {
                Log.w(
                    PlaybackDiagnosticsTag,
                    "Playback start resolution failed type=${error.javaClass.simpleName} " +
                        "message=${error.message}",
                )
                SessionResult(SessionError.ERROR_UNKNOWN)
            }
            if (!resultFuture.isDone) {
                resultFuture.set(result)
            }
            if (pendingPlaybackStartJob === startJob) {
                pendingPlaybackStartJob = null
                pendingPlaybackStartFuture = null
            }
        }
        pendingPlaybackStartJob = startJob
        resultFuture.addListener(
            {
                if (resultFuture.isCancelled) {
                    startJob.cancel()
                }
            },
            MoreExecutors.directExecutor(),
        )
        return resultFuture
    }

    private fun cancelPendingPlaybackStart() {
        pendingPlaybackStartJob?.cancel()
        pendingPlaybackStartJob = null
        pendingPlaybackStartFuture
            ?.takeUnless(SettableFuture<SessionResult>::isDone)
            ?.set(SessionResult(SessionResult.RESULT_SUCCESS))
        pendingPlaybackStartFuture = null
    }

    private suspend fun getAudioItemsByQueueKeys(queueKeys: List<PlaybackQueueSnapshotItem>): List<MediaItem> {
        if (queueKeys.isEmpty()) {
            return emptyList()
        }
        return if (hasAudioPermission()) {
            val exclusions = if (exclusionsReady.isCompleted) {
                exclusionsSnapshot
            } else {
                exclusionsReady.await()
            }
            localAudioLibrary.getAudioItemsByQueueKeys(queueKeys)
                .asSequence()
                .filter { item ->
                    val relativePath = item.mediaMetadata.extras
                        ?.getString(LocalAudioLibrary.RelativePathExtraKey)
                    !exclusions.isMediaHidden(item.mediaId, relativePath)
                }
                .toList()
        } else {
            emptyList()
        }
    }

    private fun createSessionActivityPendingIntent(): PendingIntent {
        return PendingIntent.getActivity(
            this,
            PlaybackSessionActivityRequestCode,
            MainActivity.createOpenPlaybackIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun removeHiddenQueuedItems(exclusions: LibraryExclusions) {
        player.removeMediaItemsMatching { item ->
            val relativePath = item.mediaMetadata.extras
                ?.getString(LocalAudioLibrary.RelativePathExtraKey)
            exclusions.isMediaHidden(item.mediaId, relativePath)
        }
    }

    private inner class PlaybackLibrarySessionCallback : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                .buildUpon()
                .add(ScratchSeekModeCommand)
                .add(StartSleepTimerCommand)
                .add(CancelSleepTimerCommand)
                .add(RefreshLibraryCommand)
                .add(InvalidateLibraryCommand)
                .add(SetTrackRatingCommand)
                .add(ReplaceQueueAndPlayCommand)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
                .build()
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            return Futures.immediateFuture(
                LibraryResult.ofItem(localAudioLibrary.getRootItem(), params),
            )
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            return libraryExecutor.submitOrFailed<LibraryResult<ImmutableList<MediaItem>>> {
                if (parentId != LocalAudioLibrary.ROOT_ID) {
                    return@submitOrFailed LibraryResult.ofError(SessionError.ERROR_BAD_VALUE, params)
                }

                val items = getAudioItems()
                if (items.isEmpty() && !hasAudioPermission()) {
                    return@submitOrFailed LibraryResult.ofError(
                        SessionError.ERROR_PERMISSION_DENIED,
                        params,
                    )
                }

                val fromIndex = (page.toLong() * pageSize).coerceIn(0L, items.size.toLong()).toInt()
                val toIndex = (fromIndex.toLong() + pageSize).coerceIn(fromIndex.toLong(), items.size.toLong()).toInt()
                LibraryResult.ofItemList(items.subList(fromIndex, toIndex), params)
            }
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            return libraryExecutor.submitOrFailed<LibraryResult<MediaItem>> {
                if (!hasAudioPermission() && mediaId != LocalAudioLibrary.ROOT_ID) {
                    return@submitOrFailed LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED)
                }

                val item = if (mediaId == LocalAudioLibrary.ROOT_ID) {
                    localAudioLibrary.getRootItem()
                } else {
                    getAudioItemsByIds(listOf(mediaId)).firstOrNull()
                }
                if (item == null) {
                    LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
                } else {
                    LibraryResult.ofItem(item, null)
                }
            }
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            mediaItems.resolveDirectSessionPlaybackItemsOrNull()?.let { resolvedItems ->
                return Futures.immediateFuture(resolvedItems)
            }
            return libraryExecutor.submitOrFailed<MutableList<MediaItem>> {
                resolveSessionPlaybackMediaItems(mediaItems)
            }
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: androidx.media3.session.SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == ScratchSeekModeAction) {
                val enabled = args.getBoolean(ScratchSeekModeEnabledKey, false)
                player?.setSeekParameters(
                    if (enabled) SeekParameters.EXACT else SeekParameters.DEFAULT,
                )
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            if (customCommand.customAction == StartSleepTimerAction) {
                val durationMs = args.getLong(SleepTimerDurationMsKey, 0L)
                if (durationMs <= 0L) {
                    return Futures.immediateFuture(
                        SessionResult(SessionError.ERROR_BAD_VALUE),
                    )
                }
                PlaybackSleepTimer.start(durationMs) {
                    player?.pause()
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            if (customCommand.customAction == CancelSleepTimerAction) {
                PlaybackSleepTimer.cancel()
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            if (customCommand.customAction == ReplaceQueueAndPlayAction) {
                return replaceQueueAndPlayFromSessionCommand(args)
            }
            if (customCommand.customAction == RefreshLibraryAction) {
                return libraryRefreshExecutor.submitOrFailed<SessionResult> {
                    if (!hasAudioPermission()) {
                        return@submitOrFailed SessionResult(SessionError.ERROR_PERMISSION_DENIED)
                    }

                    val result = localAudioLibrary.refreshAudioItems()
                    mediaLibrarySession?.notifyChildrenChanged(
                        LocalAudioLibrary.ROOT_ID,
                        result.items.size,
                        null,
                    )
                    serviceScope.launch {
                        playbackSessionStateCoordinator?.restoreIfQueueEmpty()
                    }
                    SessionResult(
                        if (result.successful) {
                            SessionResult.RESULT_SUCCESS
                        } else {
                            SessionError.ERROR_UNKNOWN
                        },
                    )
                }
            }
            if (customCommand.customAction == InvalidateLibraryAction) {
                return libraryRefreshExecutor.submitOrFailed<SessionResult> {
                    if (!hasAudioPermission()) {
                        return@submitOrFailed SessionResult(SessionError.ERROR_PERMISSION_DENIED)
                    }

                    val items = getAudioItems(forceRefresh = true)
                    mediaLibrarySession?.notifyChildrenChanged(
                        LocalAudioLibrary.ROOT_ID,
                        items.size,
                        null,
                    )
                    serviceScope.launch {
                        playbackSessionStateCoordinator?.restoreIfQueueEmpty()
                    }
                    SessionResult(SessionResult.RESULT_SUCCESS)
                }
            }
            if (customCommand.customAction == SetTrackRatingAction) {
                val mediaId = args.getString(TrackRatingMediaIdKey)?.trim().orEmpty()
                val score = args.getInt(TrackRatingScoreKey, -1)
                if (mediaId.isBlank() || score !in TrackRatingMinScore..TrackRatingMaxScore) {
                    return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
                }
                return libraryRefreshExecutor.submitOrFailed<SessionResult> {
                    val savedScore = runBlocking {
                        playbackStatsRepository.setScore(mediaId, score)
                    } ?: return@submitOrFailed SessionResult(SessionError.ERROR_UNKNOWN)
                    runBlocking(Dispatchers.Main.immediate) {
                        updateQueuedTrackRating(mediaId, savedScore)
                        scheduleRatingLibraryRefresh()
                    }
                    SessionResult(SessionResult.RESULT_SUCCESS)
                }
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }
    }

    private fun scheduleStatsLibraryRefresh() {
        serviceScope.launch(Dispatchers.Main.immediate) {
            pendingStatsLibraryRefreshJob?.cancel()
            pendingStatsLibraryRefreshJob = serviceScope.launch(Dispatchers.Main.immediate) {
                delay(StatsLibraryRefreshDebounceMs)
                refreshStatsLibrary()
            }
        }
    }

    private fun scheduleRatingLibraryRefresh() {
        pendingRatingLibraryRefreshJob?.cancel()
        pendingRatingLibraryRefreshJob = serviceScope.launch(Dispatchers.Main.immediate) {
            delay(RatingLibraryRefreshDebounceMs)
            pendingStatsLibraryRefreshJob?.cancel()
            pendingStatsLibraryRefreshJob = null
            refreshStatsLibrary()
        }
    }

    private fun refreshStatsLibrary() {
        localAudioLibrary.invalidateAudioItems()
        mediaLibrarySession?.notifyChildrenChanged(
            LocalAudioLibrary.ROOT_ID,
            Int.MAX_VALUE,
            null,
        )
    }

    private fun updateQueuedTrackRating(mediaId: String, score: Int) {
        val playbackPlayer = player ?: return
        for (index in 0 until playbackPlayer.mediaItemCount) {
            val item = playbackPlayer.getMediaItemAt(index)
            if (item.mediaId == mediaId) {
                playbackPlayer.replaceMediaItem(index, item.withPlaybackRating(score))
            }
        }
    }

    private companion object {
        private const val PlaybackSessionActivityRequestCode = 1001
        private const val StatsLibraryRefreshDebounceMs = 600L
        private const val RatingLibraryRefreshDebounceMs = 250L
        private const val PlaylistPreloadDurationUs = 30_000_000L
    }
}


/**
 * 智能过渡（队列弹层开关，持久化在 PlaybackSettings）：开启后当前曲最后
 * 约 3 秒音量渐弱、下一曲开头约 2 秒渐强；手动切歌只做短淡入。暂停、
 * seek 回中段、关开关都恢复满音量。单曲循环不淡出（下一曲就是自己）。
 * 与 PlaybackStartFadeController 共用 player.volume：后者只在长暂停恢复
 * 时短暂接管，两者同时触发时以最后写入为准，结束后都回到 1f。
 */
private class SmartTransitionController(
    private val scope: CoroutineScope,
) {
    private var enabled = false
    private var pollJob: Job? = null
    private var fadeInJob: Job? = null
    private var fadingOut = false

    fun setEnabled(value: Boolean, playbackPlayer: Player?) {
        if (enabled == value) return
        enabled = value
        if (!value) {
            stopJobs()
            fadingOut = false
            playbackPlayer?.volume = 1f
        } else if (playbackPlayer?.isPlaying == true) {
            startPolling(playbackPlayer)
        }
    }

    fun listener(playerProvider: () -> Player?): Player.Listener =
        object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                val playbackPlayer = playerProvider() ?: return
                if (!enabled) return
                if (isPlaying) {
                    startPolling(playbackPlayer)
                } else {
                    stopJobs()
                    if (fadingOut) {
                        fadingOut = false
                        playbackPlayer.volume = 1f
                    }
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val playbackPlayer = playerProvider() ?: return
                if (!enabled || mediaItem == null) return
                val wasFadingOut = fadingOut
                fadingOut = false
                if (playbackPlayer.playWhenReady &&
                    (wasFadingOut || reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
                ) {
                    fadeIn(playbackPlayer, if (wasFadingOut) FadeInMs else ManualFadeInMs)
                } else if (wasFadingOut) {
                    playbackPlayer.volume = 1f
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                val playbackPlayer = playerProvider() ?: return
                if (!enabled || reason != Player.DISCONTINUITY_REASON_SEEK) return
                if (fadingOut) {
                    fadingOut = false
                    playbackPlayer.volume = 1f
                }
            }
        }

    fun release(playbackPlayer: Player?) {
        stopJobs()
        fadingOut = false
        playbackPlayer?.volume = 1f
    }

    private fun startPolling(playbackPlayer: Player) {
        if (pollJob?.isActive == true) return
        pollJob = scope.launch {
            while (enabled && playbackPlayer.isPlaying) {
                val duration = playbackPlayer.duration
                val remaining =
                    if (duration > 0L) duration - playbackPlayer.currentPosition else Long.MAX_VALUE
                val hasNext =
                    playbackPlayer.nextMediaItemIndex != C.INDEX_UNSET &&
                        playbackPlayer.nextMediaItemIndex != playbackPlayer.currentMediaItemIndex
                if (hasNext && remaining in 0..FadeOutMs && fadeInJob?.isActive != true) {
                    fadingOut = true
                    playbackPlayer.volume =
                        (remaining.toFloat() / FadeOutMs).coerceIn(MinVolume, 1f)
                } else if (fadingOut && remaining > FadeOutMs) {
                    fadingOut = false
                    playbackPlayer.volume = 1f
                }
                delay(PollIntervalMs)
            }
        }
    }

    private fun fadeIn(playbackPlayer: Player, durationMs: Long) {
        fadeInJob?.cancel()
        val steps = (durationMs / PollIntervalMs).toInt().coerceAtLeast(1)
        playbackPlayer.volume = MinVolume
        fadeInJob = scope.launch {
            repeat(steps) { step ->
                delay(PollIntervalMs)
                if (!enabled) return@launch
                playbackPlayer.volume =
                    (MinVolume + (1f - MinVolume) * (step + 1).toFloat() / steps)
                        .coerceAtMost(1f)
            }
            playbackPlayer.volume = 1f
        }
    }

    private fun stopJobs() {
        pollJob?.cancel()
        pollJob = null
        fadeInJob?.cancel()
        fadeInJob = null
    }

    private companion object {
        const val FadeOutMs = 3_000L
        const val FadeInMs = 2_000L
        const val ManualFadeInMs = 800L
        const val PollIntervalMs = 200L
        const val MinVolume = 0.05f
    }
}

private class PlaybackStartFadePlayer(
    private val playbackPlayer: Player,
    private val fadeController: PlaybackStartFadeController,
) : ForwardingPlayer(playbackPlayer) {

    override fun play() {
        fadeController.protectResumeIfNeeded(playbackPlayer)
        super.play()
    }

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (playWhenReady) {
            fadeController.protectResumeIfNeeded(playbackPlayer)
        }
        super.setPlayWhenReady(playWhenReady)
    }
}

private class PlaybackStartFadeController(
    private val scope: CoroutineScope,
) {
    private var fadeJob: Job? = null
    private var fadeArmTimeoutJob: Job? = null
    private var fadeArmed = false
    private var lastPausedAtMs: Long = 0L
    private var lastPausedMediaId: String? = null
    private var hasPlayed = false

    fun onPlayWhenReadyChanged(playbackPlayer: Player, playWhenReady: Boolean) {
        if (playWhenReady) {
            protectResumeIfNeeded(playbackPlayer)
            return
        }
        cancel(playbackPlayer, resetVolumeToFull = true)
        val currentMediaItem = playbackPlayer.currentMediaItem
        if (hasPlayed && currentMediaItem != null) {
            lastPausedAtMs = SystemClock.elapsedRealtime()
            lastPausedMediaId = currentMediaItem.mediaId
        }
    }

    fun onIsPlayingChanged(playbackPlayer: Player, isPlaying: Boolean) {
        if (isPlaying) {
            hasPlayed = true
            startFadeIfArmed(playbackPlayer)
        }
    }

    fun protectResumeIfNeeded(playbackPlayer: Player) {
        if (fadeJob != null || fadeArmed || !shouldProtectResume(playbackPlayer)) {
            return
        }
        lastPausedAtMs = 0L
        lastPausedMediaId = null
        armFade(playbackPlayer, startImmediatelyIfPlaying = true)
    }

    fun protectNextPlayback(playbackPlayer: Player) {
        lastPausedAtMs = 0L
        lastPausedMediaId = null
        hasPlayed = false
        armFade(playbackPlayer, startImmediatelyIfPlaying = false)
    }

    fun release(playbackPlayer: Player?) {
        cancel(playbackPlayer, resetVolumeToFull = true)
    }

    private fun shouldProtectResume(playbackPlayer: Player): Boolean {
        val currentMediaItem = playbackPlayer.currentMediaItem ?: return false
        if (lastPausedAtMs <= 0L) {
            return false
        }
        val pausedMediaId = lastPausedMediaId
        if (!pausedMediaId.isNullOrBlank() && currentMediaItem.mediaId != pausedMediaId) {
            return false
        }
        return SystemClock.elapsedRealtime() - lastPausedAtMs >= ResumeFadeThresholdMs
    }

    private fun armFade(
        playbackPlayer: Player,
        startImmediatelyIfPlaying: Boolean,
    ) {
        cancel(playbackPlayer = null, resetVolumeToFull = false)
        fadeArmed = true
        playbackPlayer.volume = 0f
        fadeArmTimeoutJob = scope.launch {
            delay(StartFadeArmTimeoutMs)
            if (fadeArmed && fadeJob == null) {
                playbackPlayer.volume = 1f
                fadeArmed = false
                fadeArmTimeoutJob = null
            }
        }
        if (startImmediatelyIfPlaying && playbackPlayer.isPlaying) {
            startFadeIfArmed(playbackPlayer)
        }
    }

    private fun startFadeIfArmed(playbackPlayer: Player) {
        if (!fadeArmed || fadeJob != null) {
            return
        }
        fadeArmTimeoutJob?.cancel()
        fadeArmTimeoutJob = null
        val steps = (ResumeFadeDurationMs / ResumeFadeStepIntervalMs)
            .toInt()
            .coerceIn(ResumeFadeMinSteps, ResumeFadeMaxSteps)
        val stepDelay = (ResumeFadeDurationMs / steps).coerceAtLeast(1L)
        fadeJob = scope.launch {
            repeat(steps) { step ->
                delay(stepDelay)
                playbackPlayer.volume = ((step + 1).toFloat() / steps).coerceAtMost(1f)
            }
            playbackPlayer.volume = 1f
            fadeJob = null
            fadeArmed = false
            lastPausedMediaId = null
        }
    }

    private fun cancel(
        playbackPlayer: Player?,
        resetVolumeToFull: Boolean,
    ) {
        val shouldRestoreVolume = resetVolumeToFull &&
            (fadeArmed || fadeJob?.isActive == true || fadeArmTimeoutJob?.isActive == true)
        fadeJob?.cancel()
        fadeJob = null
        fadeArmTimeoutJob?.cancel()
        fadeArmTimeoutJob = null
        fadeArmed = false
        if (shouldRestoreVolume) {
            playbackPlayer?.volume = 1f
        }
    }

    private companion object {
        private const val ResumeFadeThresholdMs = 800L
        private const val ResumeFadeDurationMs = 120L
        private const val ResumeFadeStepIntervalMs = 40L
        private const val StartFadeArmTimeoutMs = 5_000L
        private const val ResumeFadeMinSteps = 4
        private const val ResumeFadeMaxSteps = 30
    }
}

private const val PlaybackDiagnosticsTag = "SmartisanPlayback"

private const val MaxConsecutiveSkips = 5

/** 单曲循环再记一次历史的最小间隔，防短歌循环刷屏。 */
private const val HistoryRepeatMinIntervalMs = 60_000L

/** 执行器已关停时 submit 不抛 RejectedExecutionException，返回失败 Future。 */
private fun <T> com.google.common.util.concurrent.ListeningExecutorService.submitOrFailed(
    task: () -> T,
): com.google.common.util.concurrent.ListenableFuture<T> =
    try {
        submit(java.util.concurrent.Callable<T> { task() })
    } catch (error: java.util.concurrent.RejectedExecutionException) {
        com.google.common.util.concurrent.Futures.immediateFailedFuture(error)
    }

private const val LyricsOverlayTickMillis = 300L
private const val OverlayLyricsRetryMillis = 10_000L
private const val OverlayLyricsUpgradeRetryMillis = 60_000L
