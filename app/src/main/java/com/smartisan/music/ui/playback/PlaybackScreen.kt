package com.smartisan.music.ui.playback

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.smartisan.music.R
import com.smartisan.music.data.favorite.FavoriteSongsRepository
import com.smartisan.music.data.settings.ArtistSettings
import com.smartisan.music.ui.artist.artistNormalizedKey
import com.smartisan.music.ui.artist.toArtistDisplayNames
import com.smartisan.music.ui.artist.toArtistDisplayText
import com.smartisan.music.data.online.NeteaseRepository
import com.smartisan.music.data.online.isOnlineNeteaseMediaItem
import com.smartisan.music.data.online.onlineFee
import com.smartisan.music.data.online.onlineSourceName
import com.smartisan.music.data.online.NeteaseSong
import com.smartisan.music.data.online.onlineNeteaseSongId
import com.smartisan.music.data.settings.PlaybackSettings
import com.smartisan.music.isExternalAudioLaunchItem
import com.smartisan.music.playback.EmbeddedLyrics
import com.smartisan.music.playback.resolvedLocalUri
import com.smartisan.music.playback.LocalPlaybackController
import com.smartisan.music.playback.localOriginLabel
import com.smartisan.music.playback.NowPlayingLyricsRepository
import com.smartisan.music.playback.PlaybackSleepTimer
import com.smartisan.music.playback.artworkRequestKey
import com.smartisan.music.playback.cancelSleepTimer
import com.smartisan.music.playback.actualStreamLabel
import com.smartisan.music.playback.extractEmbeddedLyrics
import com.smartisan.music.playback.setScratchSeekModeEnabled
import com.smartisan.music.playback.startSleepTimer
import com.smartisan.music.ui.components.LightStatusBarIcons
import com.smartisan.music.ui.components.SmartisanTouchShield
import com.smartisan.music.ui.components.loadEmbeddedArtwork
import com.smartisan.music.ui.components.peekArtworkThumbnail
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private data class PlaybackCoverPageState(
    val dragMode: CoverDragMode = CoverDragMode.None,
    val previewPositionMs: Long? = null,
    val resumePlaybackAfterDrag: Boolean = false,
    val needlePreviewRotationDegrees: Float? = null,
    val needleSettlingPositionMs: Long? = null,
    val needleParkedOutside: Boolean = false,
)

@Composable
fun PlaybackScreen(
    playbackSettings: PlaybackSettings,
    onScratchEnabledChange: (Boolean) -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
    onRequestAddToPlaylist: (List<MediaItem>) -> Unit = {},
    onRequestAddToQueue: (List<MediaItem>) -> Unit = {},
    onLibraryChanged: () -> Unit = {},
    onFavoriteToggle: ((MediaItem) -> Unit)? = null,
    showTopBar: Boolean = true,
    onCommentsRequested: (Long) -> Unit = {},
    onQueueClick: () -> Unit = {},
    /** 点歌手名：在线歌跳在线歌手详情（真实 artistId），本地歌跳本地歌手页。 */
    onOpenOnlineArtist: (Long, String) -> Unit = { _, _ -> },
    onOpenLocalArtist: (String) -> Unit = {},
    /** 更多弹层专辑行：在线跳在线专辑详情，本地跳本地专辑页（分组键+标题）。 */
    onOpenOnlineAlbum: (Long, String) -> Unit = { _, _ -> },
    onOpenLocalAlbum: (String, String) -> Unit = { _, _ -> },
    /** 更多弹层音效行：外壳打开设置音效页（盖在播放页上，返回回播放页）。 */
    onOpenAudioFx: () -> Unit = {},
    /** 百科页相关歌单行：打开在线歌单详情。 */
    onOpenOnlinePlaylist: (Long, String) -> Unit = { _, _ -> },
) {
    val controller = LocalPlaybackController.current
    val context = LocalContext.current
    val favoriteRepository =
        remember(context.applicationContext) {
            FavoriteSongsRepository.getInstance(context.applicationContext)
        }
    val entranceTimeMillis = remember { Animatable(0f) }
    val favoriteIds by favoriteRepository.observeFavoriteIds().collectAsState(initial = emptySet())
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val scratchSoundController =
        remember(context) {
            ScratchSoundController(context)
        }
    val popcornSoundController =
        remember(context) {
            VinylPopcornSoundController(context)
        }
    var volume by
        remember(context) {
            mutableFloatStateOf(context.musicStreamVolumeFraction())
        }
    // 倍速用 Compose 状态持有：点选/外部变化都实时刷新更多弹层显示，
    // 不能在组合里直读 controller（旧队列倍速不刷新就是这个原因）。
    var playbackSpeed by
        remember(controller) {
            mutableFloatStateOf(controller?.playbackParameters?.speed ?: 1f)
        }
    var state by
        remember(controller) {
            mutableStateOf(controller.snapshot(volume = volume))
        }
    val latestVolume by rememberUpdatedState(volume)
    var livePositionMs by
        remember(controller) {
            mutableLongStateOf(state.currentPositionMs)
        }
    var showMorePanel by rememberSaveable { mutableStateOf(false) }
    var showQualitySheet by rememberSaveable { mutableStateOf(false) }
    var qualityRestorePositionMs by remember { mutableLongStateOf(0L) }
    var showSongWiki by rememberSaveable { mutableStateOf(false) }
    var showSleepTimerDialog by rememberSaveable { mutableStateOf(false) }
    var currentVisualPage by rememberSaveable { mutableStateOf(PlaybackVisualPage.Cover) }
    var keepLyricsScreenAwake by rememberSaveable { mutableStateOf(false) }
    var showLyricsTranslation by rememberSaveable { mutableStateOf(true) }
    val neteaseSession by NeteaseRepository.session.collectAsState()
    val neteaseLikedIds by NeteaseRepository.likedSongIds.collectAsState()
    var commentCounts by remember { mutableStateOf<Map<Long, Long>>(emptyMap()) }
    val playbackOrigins by com.smartisan.music.playback.OnlinePlaybackResolver.origins.collectAsState()
    var sleepTimerWasActive by remember { mutableStateOf(false) }
    var coverPageState by
        remember(state.mediaItem?.mediaId) {
            mutableStateOf(PlaybackCoverPageState())
        }
    var scratchFlingJob by remember { mutableStateOf<Job?>(null) }
    // 切歌顺序：先暂停并完成唱针抬起→落下过渡，再播放、封面才转；
    // 暂停态切歌同样在过渡后自动播放。延迟任务不绑组合，收起播放页也不丢。
    var pendingTrackChange by remember { mutableStateOf(false) }
    val trackChangeHandler = remember { Handler(Looper.getMainLooper()) }
    var pendingTrackChangeRunnable by remember { mutableStateOf<Runnable?>(null) }
    fun switchTrack(next: Boolean) {
        val playbackController = controller ?: return
        val available = runCatching {
            if (next) {
                playbackController.hasNextMediaItem()
            } else {
                playbackController.hasPreviousMediaItem()
            }
        }.getOrDefault(false)
        if (!available) return
        pendingTrackChangeRunnable?.let(trackChangeHandler::removeCallbacks)
        pendingTrackChange = true
        runCatching {
            playbackController.pause()
            if (next) playbackController.seekToNext()
            else playbackController.seekToPrevious()
        }.onFailure {
            pendingTrackChange = false
            return
        }
        val runnable = Runnable {
            pendingTrackChange = false
            pendingTrackChangeRunnable = null
            runCatching { playbackController.play() }
        }
        pendingTrackChangeRunnable = runnable
        trackChangeHandler.postDelayed(runnable, 850L)
    }
    fun cancelPendingTrackChange() {
        pendingTrackChangeRunnable?.let(trackChangeHandler::removeCallbacks)
        pendingTrackChangeRunnable = null
        pendingTrackChange = false
    }
    var discManualRotationOffsetDegrees by remember { mutableFloatStateOf(0f) }
    val sleepTimerState by PlaybackSleepTimer.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        entranceTimeMillis.snapTo(0f)
        entranceTimeMillis.animateTo(
            targetValue = PlaybackEntranceTotalDurationMillis.toFloat(),
            animationSpec =
                tween(
                    durationMillis = PlaybackEntranceTotalDurationMillis,
                    easing = LinearEasing,
                ),
        )
    }

    BackHandler {
        if (showQualitySheet) {
            showQualitySheet = false
        } else if (showSongWiki) {
            // 百科盖在更多之上：返回只关百科，更多面板保留。
            showSongWiki = false
        } else if (showSleepTimerDialog) {
            showSleepTimerDialog = false
        } else if (showMorePanel) {
            showMorePanel = false
        } else {
            onCollapse()
        }
    }

    DisposableEffect(controller) {
        val playbackController = controller ?: return@DisposableEffect onDispose {}
        val listener =
            object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    val nextState = playbackController.snapshot(volume = latestVolume)
                    state = nextState
                    livePositionMs = nextState.currentPositionMs
                    playbackSpeed = player.playbackParameters.speed
                }

                override fun onPlaybackParametersChanged(
                    playbackParameters: androidx.media3.common.PlaybackParameters,
                ) {
                    playbackSpeed = playbackParameters.speed
                }
            }
        playbackController.addListener(listener)
        onDispose {
            playbackController.removeListener(listener)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_RESUME) {
                PlaybackSleepTimer.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(showSleepTimerDialog) {
        if (showSleepTimerDialog) {
            PlaybackSleepTimer.refresh()
        }
    }

    LaunchedEffect(sleepTimerState.isActive) {
        if (sleepTimerWasActive && !sleepTimerState.isActive) {
            showSleepTimerDialog = false
        }
        sleepTimerWasActive = sleepTimerState.isActive
    }

    fun resetCoverPageInteraction(resumePlayback: Boolean) {
        scratchFlingJob?.cancel()
        scratchFlingJob = null
        val shouldResumePlayback = resumePlayback && coverPageState.resumePlaybackAfterDrag
        coverPageState = PlaybackCoverPageState()
        if (shouldResumePlayback) {
            controller?.play()
        }
        controller?.setScratchSeekModeEnabled(false)
        scratchSoundController.stop()
    }

    fun finishDiscScratch(
        positionMs: Long,
        resumePlaybackAfterDrag: Boolean,
    ) {
        coverPageState =
            coverPageState.copy(
                dragMode = CoverDragMode.None,
                previewPositionMs = positionMs,
                resumePlaybackAfterDrag = false,
                needlePreviewRotationDegrees = null,
                needleSettlingPositionMs = null,
                needleParkedOutside = false,
            )
        controller?.seekTo(positionMs)
        if (resumePlaybackAfterDrag) {
            controller?.play()
        }
        controller?.setScratchSeekModeEnabled(false)
        scratchSoundController.stop()
    }

    fun launchDiscScratchFling(
        startPositionMs: Long,
        initialVelocityDegreesPerSecond: Float,
        resumePlaybackAfterDrag: Boolean,
        durationMs: Long,
    ) {
        scratchFlingJob?.cancel()
        scratchFlingJob = null
        val clampedVelocity =
            initialVelocityDegreesPerSecond.coerceIn(
                -ScratchVelocityMaxDegreesPerSecond,
                ScratchVelocityMaxDegreesPerSecond,
            )
        if (abs(clampedVelocity) < ScratchFlingMinVelocityDegreesPerSecond || durationMs <= 0L) {
            finishDiscScratch(startPositionMs, resumePlaybackAfterDrag)
            return
        }

        val flingDurationMs =
            scratchFlingDurationMs(
                velocityDegreesPerSecond = clampedVelocity,
                resumePlaybackAfterDrag = resumePlaybackAfterDrag,
            )
        val velocityKeyframes =
            scratchFlingVelocityKeyframes(
                velocityDegreesPerSecond = clampedVelocity,
                resumePlaybackAfterDrag = resumePlaybackAfterDrag,
            )
        coverPageState =
            coverPageState.copy(
                dragMode = CoverDragMode.DiscScratch,
                previewPositionMs = startPositionMs,
                resumePlaybackAfterDrag = resumePlaybackAfterDrag,
                needlePreviewRotationDegrees = null,
                needleSettlingPositionMs = null,
                needleParkedOutside = false,
            )
        scratchFlingJob = scope.launch {
            var positionMs = startPositionMs.coerceIn(0L, durationMs)
            var previousFrameNanos = Long.MIN_VALUE
            var previousVelocity = velocityKeyframes.first()
            var elapsedMs = 0f
            while (isActive && elapsedMs < flingDurationMs) {
                val frameNanos = withFrameNanos { it }
                if (previousFrameNanos == Long.MIN_VALUE) {
                    previousFrameNanos = frameNanos
                    continue
                }
                val frameDeltaMs =
                    ((frameNanos - previousFrameNanos) / 1_000_000f).coerceIn(
                        1f,
                        PlaybackScratchMaxDeltaTimeMs.toFloat(),
                    )
                previousFrameNanos = frameNanos
                elapsedMs = (elapsedMs + frameDeltaMs).coerceAtMost(flingDurationMs.toFloat())

                val currentVelocity =
                    scratchFlingVelocityAt(
                        keyframes = velocityKeyframes,
                        elapsedMs = elapsedMs,
                        durationMs = flingDurationMs,
                    )
                val deltaAngle =
                    ((previousVelocity + currentVelocity) * frameDeltaMs) / ScratchFlingFrameDivisor
                previousVelocity = currentVelocity

                if (abs(deltaAngle) >= PlaybackScratchMinMotionDegrees) {
                    discManualRotationOffsetDegrees += deltaAngle
                    val targetPosition =
                        scratchPositionAfterAngle(
                            positionMs = positionMs,
                            deltaAngleDegrees = deltaAngle,
                            durationMs = durationMs,
                        )
                    scratchSoundController.onScratchMotion(targetPosition, deltaAngle)
                    if (targetPosition != positionMs) {
                        positionMs = targetPosition
                        coverPageState = coverPageState.copy(previewPositionMs = positionMs)
                    }
                }
            }
            finishDiscScratch(positionMs, resumePlaybackAfterDrag)
            scratchFlingJob = null
        }
    }

    fun setVisualPage(targetPage: PlaybackVisualPage) {
        if (currentVisualPage == targetPage) {
            return
        }
        currentVisualPage = targetPage
        if (targetPage != PlaybackVisualPage.Cover) {
            resetCoverPageInteraction(resumePlayback = true)
        }
    }

    fun toggleVisualPage() {
        setVisualPage(
            if (currentVisualPage == PlaybackVisualPage.Cover) {
                PlaybackVisualPage.Lyrics
            } else {
                PlaybackVisualPage.Cover
            }
        )
    }

    DisposableEffect(controller) {
        val playbackController = controller
        onDispose {
            playbackController?.setScratchSeekModeEnabled(false)
        }
    }

    DisposableEffect(scratchSoundController) {
        onDispose {
            scratchFlingJob?.cancel()
            scratchSoundController.release()
        }
    }

    DisposableEffect(popcornSoundController) {
        onDispose {
            popcornSoundController.release()
        }
    }

    val keepLyricsScreenOn = keepLyricsScreenAwake
    DisposableEffect(context, keepLyricsScreenOn) {
        val window = context.findActivity()?.window
        if (keepLyricsScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(controller, state.mediaItem?.mediaId) {
        val playbackController = controller ?: return@LaunchedEffect
        while (isActive) {
            livePositionMs = playbackController.currentPosition.coerceAtLeast(0L)
            delay(
                if (playbackController.isPlaying) {
                    PlaybackPositionPlayingRefreshMs
                } else {
                    PlaybackPositionIdleRefreshMs
                }
            )
        }
    }

    LaunchedEffect(context) {
        while (isActive) {
            delay(PlaybackVolumeRefreshMs)
            val nextVolume = context.musicStreamVolumeFraction()
            if (abs(nextVolume - latestVolume) >= PlaybackVolumeChangeEpsilon) {
                volume = nextVolume
                state = state.copy(volume = nextVolume)
            }
        }
    }

    LaunchedEffect(controller, playbackSettings.scratchEnabled, currentVisualPage) {
        if (!playbackSettings.scratchEnabled || currentVisualPage != PlaybackVisualPage.Cover) {
            resetCoverPageInteraction(resumePlayback = true)
        }
    }

    LaunchedEffect(
        playbackSettings.popcornSoundEnabled,
        state.isPlaying,
        coverPageState.dragMode,
    ) {
        if (
            !playbackSettings.popcornSoundEnabled ||
                !state.isPlaying ||
                coverPageState.dragMode != CoverDragMode.None
        ) {
            popcornSoundController.stop()
            return@LaunchedEffect
        }
        try {
            while (isActive) {
                popcornSoundController.playRandomPop()
                delay(Random.nextLong(from = 860L, until = 1_640L))
            }
        } finally {
            popcornSoundController.stop()
        }
    }

    val mediaMetadata = state.mediaItem?.mediaMetadata
    val scratchSourceUri = state.mediaItem?.resolvedLocalUri()
    val title =
        mediaMetadata?.displayTitle?.toString()
            ?: mediaMetadata?.title?.toString()
            ?: stringResource(R.string.unknown_song_title)
    val artist =
        mediaMetadata?.subtitle?.toString()
            ?: mediaMetadata?.artist?.toString()
            ?: stringResource(R.string.unknown_artist)
    val durationMs = state.durationMs.takeIf { it > 0L } ?: mediaMetadata?.durationMs ?: 0L
    val currentMediaItem = state.mediaItem
    val currentMediaId = currentMediaItem?.mediaId
    val currentIsExternalAudio = currentMediaItem?.isExternalAudioLaunchItem() == true
    val currentOnlineSongId =
        currentMediaItem?.takeIf(::isOnlineNeteaseMediaItem)?.let(::onlineNeteaseSongId)
    // 渠道搜索歌曲：只能听和下载，爱心/收藏/百科/歌手专辑跳转全部关闭。
    val currentIsWebDav =
        currentMediaItem?.let { com.smartisan.music.data.webdav.isWebDavMediaItem(it) } == true
    val currentIsChannel =
        currentMediaItem?.let { com.smartisan.music.data.lx.isChannelMediaItem(it) } == true ||
            currentIsWebDav
    val channelOrigins by com.smartisan.music.playback.OnlinePlaybackResolver
        .channelOrigins.collectAsState()
    // 来源/音质标签只读实际解析结果：在线读解析链写入的 origins（原生实际
    // 档位/试听/LX 平台+协商档位/本地优先命中格式），尚未解析时只显示
    // 云音乐不编音质；本地读 MediaItem extras 的真实格式，拿不到只显示本地。
    val originLabel =
        if (currentOnlineSongId != null) {
            playbackOrigins[currentOnlineSongId]
                ?: stringResource(R.string.playback_source_cloud)
        } else if (currentIsWebDav) {
            "自定义网盘"
        } else if (currentIsChannel) {
            channelOrigins[currentMediaId].orEmpty()
        } else {
            localOriginLabel(
                mediaMetadata?.extras?.getString(
                    com.smartisan.music.playback.LocalAudioLibrary.AudioFormatExtraKey
                )
                    ?: mediaMetadata?.extras?.getString(
                        com.smartisan.music.playback.LocalAudioLibrary
                            .AudioQualityBadgeExtraKey
                    )
            )
        }
    val localFavoriteEnabled =
        !currentIsExternalAudio && !currentMediaId.isNullOrBlank() && currentMediaId in favoriteIds
    // 云歌曲爱心走网易云我喜欢（likedIds），本地走本地收藏，两边状态不混。
    val favoriteEnabled =
        when {
            currentIsChannel -> false
            currentOnlineSongId != null -> currentOnlineSongId in neteaseLikedIds
            else -> localFavoriteEnabled
        }
    LaunchedEffect(currentOnlineSongId) {
        val songId = currentOnlineSongId ?: return@LaunchedEffect
        if (songId in commentCounts) return@LaunchedEffect
        NeteaseRepository.comments(songId, offset = 0, limit = 1).getOrNull()?.let { page ->
            commentCounts = commentCounts + (songId to page.total.toLong())
        }
    }
    // 歌手关注药丸 + 点歌手名跳转共用 songDetail 的真实歌手列表（id+名一一对应）；
    // 跳转不要求登录，关注状态仍只在登录时判定，未登录/失败/本地歌药丸不显示。
    var followedArtistIds by
        remember(currentOnlineSongId) { mutableStateOf<Set<Long>?>(null) }
    var followBusyIds by remember(currentOnlineSongId) { mutableStateOf<Set<Long>>(emptySet()) }
    var onlineSongDetail by
        remember(currentOnlineSongId) { mutableStateOf<NeteaseSong?>(null) }
    var onlineArtists by
        remember(currentOnlineSongId) { mutableStateOf<List<Pair<Long, String>>>(emptyList()) }
    // 多歌手选择：在线存 (id,名)，本地存 (0,名) 走本地歌手页。
    var artistPicker by
        remember(currentOnlineSongId, currentMediaId) {
            mutableStateOf<List<Pair<Long, String>>?>(null)
        }
    LaunchedEffect(currentOnlineSongId, neteaseSession.loggedIn) {
        followedArtistIds = null
        onlineSongDetail = null
        onlineArtists = emptyList()
        val songId = currentOnlineSongId ?: return@LaunchedEffect
        val song = NeteaseRepository.songDetail(listOf(songId)).getOrNull()?.firstOrNull()
            ?: return@LaunchedEffect
        onlineSongDetail = song
        onlineArtists =
            song.artistIds.mapIndexedNotNull { index, id ->
                if (id <= 0L) null
                else id to (song.artistNames.getOrNull(index)?.takeIf { it.isNotBlank() }
                    ?: song.artistText)
            }.distinctBy { it.first }
        if (!neteaseSession.loggedIn) return@LaunchedEffect
        NeteaseRepository.followedArtistIds().onSuccess { ids ->
            followedArtistIds = ids
        }
    }
    // 信息区关注药丸认第一位歌手，与更多弹层逐个药丸共用同一份真实关注集合。
    val artistFollowed =
        onlineArtists.firstOrNull()?.first?.let { id -> followedArtistIds?.contains(id) }
    fun openArtistChoice(choices: List<Pair<Long, String>>) {
        when {
            choices.isEmpty() ->
                android.widget.Toast.makeText(
                    context,
                    "暂未获取到歌手信息",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            choices.size == 1 -> {
                val (id, name) = choices.first()
                if (id > 0L) onOpenOnlineArtist(id, name) else onOpenLocalArtist(name)
            }
            else -> artistPicker = choices
        }
    }
    fun onArtistNameClick() {
        val songId = currentOnlineSongId
        if (songId != null) {
            if (onlineArtists.isNotEmpty()) {
                openArtistChoice(onlineArtists)
            } else {
                // 详情还没拉到/拉失败时点按再拉一次，拿到真实 id 才跳，不猜。
                scope.launch {
                    val song =
                        NeteaseRepository.songDetail(listOf(songId)).getOrNull()?.firstOrNull()
                    val choices =
                        song?.artistIds.orEmpty().mapIndexedNotNull { index, id ->
                            if (id <= 0L) null
                            else id to (song?.artistNames?.getOrNull(index)
                                ?.takeIf { it.isNotBlank() } ?: song?.artistText.orEmpty())
                        }.distinctBy { it.first }
                    onlineSongDetail = song
                    onlineArtists = choices
                    openArtistChoice(choices)
                }
            }
            return
        }
        // 本地歌：按本地歌手页同一套拆分规则拆名，多歌手弹选择。
        val names =
            mediaMetadata?.artist.toArtistDisplayNames(
                artistSettings = ArtistSettings(),
                unknownArtistTitle = "",
            ).filter { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }
        openArtistChoice(names.map { 0L to it })
    }
    val artistClickable =
        !currentIsChannel && (currentOnlineSongId != null ||
            mediaMetadata?.artist?.toString()?.trim()
                ?.takeIf { it.isNotEmpty() && !it.equals("<unknown>", ignoreCase = true) } != null)
    fun toggleArtistFollow(artistId: Long) {
        val followed = followedArtistIds ?: return
        if (artistId in followBusyIds) return
        val current = artistId in followed
        val target = !current
        followedArtistIds = if (target) followed + artistId else followed - artistId
        followBusyIds = followBusyIds + artistId
        scope.launch {
            NeteaseRepository.setArtistFollowed(artistId, target)
                .onFailure {
                    followedArtistIds =
                        if (current) {
                            (followedArtistIds ?: emptySet()) + artistId
                        } else {
                            (followedArtistIds ?: emptySet()) - artistId
                        }
                    android.widget.Toast.makeText(
                        context,
                        it.message ?: "关注操作失败",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            followBusyIds = followBusyIds - artistId
        }
    }
    fun toggleFirstArtistFollow() {
        onlineArtists.firstOrNull()?.first?.let(::toggleArtistFollow)
    }
    // 真实试听判定：VIP 歌（fee==1）且播放器实际时长远短于歌曲时长 = 正在播试听片段。
    // 解析链拿到完整版时两时长一致不显示；不带任何购买文案。
    val metadataDurationMs = mediaMetadata?.durationMs ?: 0L
    val isTrialPlayback =
        currentOnlineSongId != null &&
            currentMediaItem?.let { onlineFee(it) } == 1 &&
            metadataDurationMs > 60_000L &&
            state.durationMs > 0L &&
            state.durationMs < metadataDurationMs * 3 / 5
    fun shareCurrent() {
        val mediaItem = state.mediaItem
        if (mediaItem != null && context.tryShareAudio(mediaItem)) return
        val songId = currentOnlineSongId
        if (songId != null) {
            com.smartisan.music.ui.online.shareCard(
                context,
                title,
                artist,
                onlineSongDetail?.coverUrl,
                "https://music.163.com/song?id=$songId",
            )
            return
        }
        context.toast(R.string.can_not_share_song)
    }
    fun toggleFavoriteCombined() {
        // 渠道歌爱心已隐藏，这里只做静默兜底不拦截提示。
        if (currentIsChannel) return
        val songId = currentOnlineSongId
        if (songId != null) {
            if (!neteaseSession.loggedIn) {
                android.widget.Toast.makeText(
                    context,
                    "请先登录网易云账号",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
                return
            }
            val target = songId !in neteaseLikedIds
            scope.launch {
                NeteaseRepository.setSongLiked(songId, target).onFailure {
                    android.widget.Toast.makeText(
                        context,
                        it.message ?: "操作失败",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            return
        }
        val currentItem = state.mediaItem
        val mediaId = currentMediaId
        if (currentItem != null && !mediaId.isNullOrBlank() && !currentIsExternalAudio) {
            if (onFavoriteToggle != null) {
                onFavoriteToggle(currentItem)
            } else {
                scope.launch { favoriteRepository.toggle(mediaId) }
            }
        }
    }
    val coverPreviewPositionMs = coverPageState.previewPositionMs
    val boundedLivePositionMs = livePositionMs.coerceIn(0L, durationMs.coerceAtLeast(0L))
    val rawDisplayPositionMs =
        if (currentVisualPage == PlaybackVisualPage.Cover) {
            coverPreviewPositionMs?.coerceIn(0L, durationMs.coerceAtLeast(0L))
                ?: boundedLivePositionMs
        } else {
            boundedLivePositionMs
        }
    // 切档缓冲期播放器进度可能短暂归零，显示保持切档前进度直到追上。
    val displayPositionMs =
        if (qualityRestorePositionMs > 0L &&
            boundedLivePositionMs < qualityRestorePositionMs - 2_000L
        ) {
            qualityRestorePositionMs.coerceIn(0L, durationMs.coerceAtLeast(0L))
        } else {
            rawDisplayPositionMs
        }
    val noLyricsLine = stringResource(R.string.playback_more_primary_line)
    val fallbackLyricsLines =
        remember(noLyricsLine) {
            listOf(noLyricsLine, "正在重新获取歌词…")
        }
    // 进歌词页且无歌词时自动重试一次（绕过缺失冷却），不空白干等。
    var lyricsRetryOverride by remember(state.mediaItem?.mediaId) {
        mutableStateOf<EmbeddedLyrics?>(null)
    }
    LaunchedEffect(currentVisualPage, state.mediaItem?.mediaId) {
        val item = state.mediaItem ?: return@LaunchedEffect
        if (currentVisualPage == PlaybackVisualPage.Lyrics &&
            NowPlayingLyricsRepository.peek(item) == null
        ) {
            lyricsRetryOverride = NowPlayingLyricsRepository.reload(context, item)
        }
    }
    val controllerTracks = controller?.currentTracks
    // 真实音质：读播放器当前选中音轨 format 的 mime/codecs/码率，
    // 不用请求档位（极高）冒充；拿不到实际值时在线/渠道不显示档位，
    // 本地保留真实格式标签。
    val actualQualityLabel =
        controllerTracks?.groups
            ?.firstOrNull { group ->
                group.type == androidx.media3.common.C.TRACK_TYPE_AUDIO && group.isSelected
            }
            ?.let { group ->
                (0 until group.length)
                    .firstOrNull { group.isTrackSelected(it) }
                    ?.let { group.getTrackFormat(it) }
            }
            ?.let { format ->
                actualStreamLabel(
                    format.sampleMimeType,
                    format.codecs,
                    format.bitrate,
                    format.averageBitrate,
                )
            }
    val displayOriginLabel =
        actualQualityLabel
            ?: if (currentOnlineSongId == null && !currentIsChannel) originLabel else ""

    // ---- 当前歌曲音质窗口：只列当前播放源实际提供的档位 ----
    val sourceInfos by com.smartisan.music.playback.OnlinePlaybackResolver
        .sourceInfos.collectAsState()
    val channelSourceInfos by com.smartisan.music.playback.OnlinePlaybackResolver
        .channelSourceInfos.collectAsState()
    val currentSourceInfo = when {
        currentOnlineSongId != null -> sourceInfos[currentOnlineSongId]
        currentIsChannel -> channelSourceInfos[currentMediaId]
        else -> null
    }
    var qualityOptions by remember(currentMediaId) {
        mutableStateOf<List<QualityOption>>(emptyList())
    }
    var qualityLoading by remember(currentMediaId) { mutableStateOf(false) }
    var qualitySwitchingId by remember(currentMediaId) { mutableStateOf<String?>(null) }
    var qualityEmptyText by remember(currentMediaId) {
        mutableStateOf("当前播放源未提供可切换音质")
    }
    val qualitySourceLabel = when {
        currentIsWebDav -> "自定义网盘"
        currentIsChannel -> currentMediaItem?.let {
            com.smartisan.music.data.lx.channelSongFromItem(it)?.source
        }?.uppercase() ?: "渠道"
        currentOnlineSongId != null -> when (currentSourceInfo?.kind) {
            com.smartisan.music.playback.OnlinePlaybackResolver.SourceKind.Lx ->
                currentSourceInfo.source?.uppercase() ?: "脚本"
            com.smartisan.music.playback.OnlinePlaybackResolver.SourceKind.Meting -> "Meting"
            com.smartisan.music.playback.OnlinePlaybackResolver.SourceKind.Local -> "本地"
            else -> "默认"
        }
        else -> "本地"
    }
    LaunchedEffect(showQualitySheet, currentMediaId, currentSourceInfo) {
        if (!showQualitySheet) return@LaunchedEffect
        qualityLoading = true
        val info = currentSourceInfo
        val songId = currentOnlineSongId
        val options = withContext(Dispatchers.IO) {
            runCatching {
                when {
                    currentIsChannel -> {
                        if (info?.kind ==
                            com.smartisan.music.playback.OnlinePlaybackResolver.SourceKind.Lx &&
                            info.scriptId != null && info.source != null
                        ) {
                            val declared = com.smartisan.music.playback
                                .OnlinePlaybackResolver.declaredLxQualities(
                                    context, info.scriptId, info.source,
                                )
                            LxQualityDisplayOrder.filter { it in declared }
                                .map(::lxQualityOption)
                        } else {
                            emptyList()
                        }
                    }
                    songId != null -> when (info?.kind) {
                        com.smartisan.music.playback.OnlinePlaybackResolver.SourceKind.Lx -> {
                            if (info.scriptId != null && info.source != null) {
                                val declared = com.smartisan.music.playback
                                    .OnlinePlaybackResolver.declaredLxQualities(
                                        context, info.scriptId, info.source,
                                    )
                                LxQualityDisplayOrder.filter { it in declared }
                                    .map(::lxQualityOption)
                            } else {
                                emptyList()
                            }
                        }
                        com.smartisan.music.playback.OnlinePlaybackResolver.SourceKind.Local,
                        com.smartisan.music.playback.OnlinePlaybackResolver.SourceKind.Meting,
                        -> listOf(
                            QualityOption(
                                id = info.qualityId ?: "current",
                                name = displayOriginLabel.ifBlank { "当前音质" },
                                english = "",
                                subtitle = "当前播放源不可切换音质",
                                enabled = false,
                            ),
                        )
                        else -> {
                            // 原生源（或尚未解析出源）：逐档真实探测，
                            // 只显示请求得到完整地址的档。
                            val probed = com.smartisan.music.playback
                                .OnlinePlaybackResolver.probeNativeQualities(songId)
                            val current = info?.qualityId?.let {
                                com.smartisan.music.data.settings.NativeQuality.fromLevel(it)
                            }
                            val all = (probed + listOfNotNull(current)).distinct()
                            NativeQualityDisplayOrder.filter { it in all }
                                .map(::nativeQualityOption)
                        }
                    }
                    else -> listOf(
                        QualityOption(
                            id = "local",
                            name = displayOriginLabel.ifBlank { "本地" },
                            english = "",
                            subtitle = "本地文件不可切换音质",
                            enabled = false,
                        ),
                    )
                }
            }.getOrDefault(emptyList())
        }
        qualityOptions = options
        qualityEmptyText = when {
            currentIsChannel && info == null -> "歌曲解析完成后可查看可用音质"
            else -> "当前播放源未提供可切换音质"
        }
        qualityLoading = false
    }
    fun selectQuality(option: QualityOption) {
        val info = currentSourceInfo
        if (!option.enabled || option.id == info?.qualityId ||
            qualitySwitchingId != null
        ) {
            return
        }
        val playbackController = controller ?: return
        val item = state.mediaItem ?: return
        // 记录点选时进度；预解析期间歌曲继续播，重载时取两者较大值。
        val clickPositionMs = playbackController.currentPosition
        qualitySwitchingId = option.id
        scope.launch {
            val store = com.smartisan.music.data.settings.AudioSourceSettingsStore(context)
            val previous = store.current()
            val isNative = !currentIsChannel && currentOnlineSongId != null &&
                info?.kind != com.smartisan.music.playback.OnlinePlaybackResolver.SourceKind.Lx
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (isNative) {
                        val quality = com.smartisan.music.data.settings.NativeQuality
                            .fromLevel(option.id)
                            ?: throw IllegalStateException("未知音质档位")
                        store.setQuality(quality)
                        com.smartisan.music.playback.OnlinePlaybackResolver
                            .requestOnlineQualitySwitch(
                                currentOnlineSongId!!,
                                com.smartisan.music.playback.OnlinePlaybackResolver
                                    .QualitySwitch(
                                        kind = com.smartisan.music.playback
                                            .OnlinePlaybackResolver.SourceKind.Native,
                                        qualityId = option.id,
                                    ),
                            )
                        com.smartisan.music.playback.OnlinePlaybackResolver.resolve(
                            context, currentOnlineSongId, item, prewarm = true,
                        )
                    } else {
                        // LX 档：记住 LX 偏好，原生档同步到最接近的一档。
                        store.setPreferredLxQuality(option.id)
                        val closest = com.smartisan.music.data.settings.NativeQuality.entries
                            .firstOrNull { it.lxQuality == option.id }
                        if (closest != null) {
                            store.setQuality(closest, clearLxQuality = false)
                        }
                        val switch = com.smartisan.music.playback.OnlinePlaybackResolver
                            .QualitySwitch(
                                kind = com.smartisan.music.playback.OnlinePlaybackResolver
                                    .SourceKind.Lx,
                                qualityId = option.id,
                                scriptId = info?.scriptId,
                                source = info?.source,
                                musicInfo = info?.musicInfo,
                                crossSource = info?.crossSource == true,
                            )
                        if (currentIsChannel) {
                            val song = com.smartisan.music.data.lx.channelSongFromItem(item)
                                ?: currentMediaId?.let {
                                    com.smartisan.music.data.lx.ChannelSongStore.find(context, it)
                                }
                                ?: throw IllegalStateException("渠道歌曲信息已失效")
                            com.smartisan.music.playback.OnlinePlaybackResolver
                                .requestChannelQualitySwitch(song.mediaId, switch)
                            com.smartisan.music.playback.OnlinePlaybackResolver
                                .resolveChannel(context, song)
                        } else {
                            com.smartisan.music.playback.OnlinePlaybackResolver
                                .requestOnlineQualitySwitch(currentOnlineSongId!!, switch)
                            com.smartisan.music.playback.OnlinePlaybackResolver.resolve(
                                context, currentOnlineSongId, item, prewarm = true,
                            )
                        }
                    }
                }
            }
            qualitySwitchingId = null
            result.onSuccess {
                // 预解析成功才重载当前曲，进度与播放状态保持。
                val position = maxOf(clickPositionMs, playbackController.currentPosition)
                qualityRestorePositionMs = position
                val wasPlaying = playbackController.playWhenReady
                val index = playbackController.currentMediaItemIndex
                // 同条目 replace 会被播放器当作未变化不重新取流（音质切了流没切）；
                // 换唯一 customCacheKey 并整队重设，强制按新档重新解析取流，
                // 位置直接落在原进度，缓冲不回开头。
                val reloadedItem = item.buildUpon()
                    .setCustomCacheKey(
                        item.mediaId + "|q|" + option.id + "|" +
                            System.currentTimeMillis(),
                    )
                    .build()
                val queue = (0 until playbackController.mediaItemCount).map { i ->
                    if (i == index) reloadedItem
                    else playbackController.getMediaItemAt(i)
                }
                playbackController.setMediaItems(queue, index, position)
                playbackController.prepare()
                if (wasPlaying) playbackController.play()
                showQualitySheet = false
                android.widget.Toast.makeText(
                    context,
                    "音质已切换为" + option.name,
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }.onFailure {
                // 切失败回退原偏好，当前播放不动。
                store.setQuality(previous.quality, clearLxQuality = false)
                store.setPreferredLxQuality(previous.preferredLxQuality)
                android.widget.Toast.makeText(
                    context,
                    "切换失败，已保持原音质",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }
    val trackLyrics =
        remember(state.mediaItem?.mediaId, controllerTracks) {
            val item = state.mediaItem
            if (item != null && isOnlineNeteaseMediaItem(item)) {
                null // 云歌曲走网络歌词，不用轨道内嵌元数据
            } else {
                controllerTracks?.let(::extractEmbeddedLyrics)
            }
        }
    // 轨道内嵌歌词回填仓库缓存，服务侧状态栏歌词才能 peek 到同一份。
    LaunchedEffect(state.mediaItem?.mediaId, trackLyrics) {
        val item = state.mediaItem
        if (item != null && trackLyrics != null) {
            NowPlayingLyricsRepository.put(item, trackLyrics)
        }
    }
    val embeddedLyrics by
        produceState<EmbeddedLyrics?>(
            initialValue = trackLyrics ?: state.mediaItem?.let(NowPlayingLyricsRepository::peek),
            key1 = state.mediaItem?.mediaId,
            key2 = state.mediaItem?.resolvedLocalUri(),
            key3 = trackLyrics,
        ) {
            val mediaItem = state.mediaItem
            value = trackLyrics ?: mediaItem?.let(NowPlayingLyricsRepository::peek)
            if (trackLyrics == null && mediaItem != null) {
                value = NowPlayingLyricsRepository.load(context, mediaItem)
            }
        }
    val artworkRequestKey = state.mediaItem?.artworkRequestKey()
    val albumArtwork by
        produceState<ImageBitmap?>(
            initialValue = state.mediaItem?.let(::peekArtworkThumbnail),
            artworkRequestKey,
        ) {
            val mediaItem = state.mediaItem
            if (mediaItem == null) {
                value = null
                return@produceState
            }
            value = peekArtworkThumbnail(mediaItem) ?: value
            value = loadEmbeddedArtwork(context, mediaItem)
        }

    LaunchedEffect(
        currentVisualPage,
        coverPageState.dragMode,
        coverPageState.previewPositionMs,
        boundedLivePositionMs,
    ) {
        if (currentVisualPage != PlaybackVisualPage.Cover) {
            return@LaunchedEffect
        }
        val previewPosition = coverPageState.previewPositionMs ?: return@LaunchedEffect
        if (
            coverPageState.dragMode == CoverDragMode.None &&
                abs(boundedLivePositionMs - previewPosition) <= CoverPreviewSettleToleranceMs
        ) {
            coverPageState = coverPageState.copy(previewPositionMs = null)
        }
    }

    LaunchedEffect(
        currentVisualPage,
        coverPageState.dragMode,
        coverPageState.previewPositionMs,
    ) {
        if (currentVisualPage != PlaybackVisualPage.Cover) {
            return@LaunchedEffect
        }
        val previewPosition = coverPageState.previewPositionMs ?: return@LaunchedEffect
        if (coverPageState.dragMode != CoverDragMode.None) {
            return@LaunchedEffect
        }
        delay(CoverPreviewTimeoutMs)
        if (
            coverPageState.dragMode == CoverDragMode.None &&
                coverPageState.previewPositionMs == previewPosition
        ) {
            coverPageState = coverPageState.copy(previewPositionMs = null)
        }
    }

    LaunchedEffect(
        currentVisualPage,
        coverPageState.dragMode,
        coverPageState.needleSettlingPositionMs,
        boundedLivePositionMs,
    ) {
        if (currentVisualPage != PlaybackVisualPage.Cover) {
            return@LaunchedEffect
        }
        val settlingPosition = coverPageState.needleSettlingPositionMs ?: return@LaunchedEffect
        if (
            coverPageState.dragMode == CoverDragMode.None &&
                abs(boundedLivePositionMs - settlingPosition) <= CoverPreviewSettleToleranceMs
        ) {
            coverPageState =
                coverPageState.copy(
                    needlePreviewRotationDegrees = null,
                    needleSettlingPositionMs = null,
                )
        }
    }

    LaunchedEffect(
        currentVisualPage,
        coverPageState.dragMode,
        coverPageState.needleSettlingPositionMs,
    ) {
        if (currentVisualPage != PlaybackVisualPage.Cover) {
            return@LaunchedEffect
        }
        val settlingPosition = coverPageState.needleSettlingPositionMs ?: return@LaunchedEffect
        if (coverPageState.dragMode != CoverDragMode.None) {
            return@LaunchedEffect
        }
        delay(NeedleSeekSettleHoldTimeoutMs)
        if (
            coverPageState.dragMode == CoverDragMode.None &&
                coverPageState.needleSettlingPositionMs == settlingPosition
        ) {
            coverPageState =
                coverPageState.copy(
                    needlePreviewRotationDegrees = null,
                    needleSettlingPositionMs = null,
                )
        }
    }

    val latestScratchWarmupPositionMs by rememberUpdatedState(boundedLivePositionMs)
    LaunchedEffect(scratchSourceUri, playbackSettings.scratchEnabled) {
        scratchFlingJob?.cancel()
        scratchFlingJob = null
        scratchSoundController.stop()
        if (scratchSourceUri == null || !playbackSettings.scratchEnabled) {
            scratchSoundController.prepareSource(null, 0L)
            return@LaunchedEffect
        }
        while (isActive) {
            scratchSoundController.prepareSource(
                sourceUri = scratchSourceUri,
                positionMs = latestScratchWarmupPositionMs,
            )
            delay(ScratchWarmupRefreshMs)
        }
    }

    LightStatusBarIcons()
    val playbackBackground =
        rememberPlaybackBackgroundColor(albumArtwork, state.mediaItem?.mediaId)
    BoxWithConstraints(modifier = modifier.fillMaxSize().background(playbackBackground)) {
        val density = LocalDensity.current
        val screenHeightPx =
            with(density) {
                maxHeight.roundToPx()
            }
        val topInset =
            with(density) {
                WindowInsets.safeDrawing.getTop(this).toDp()
            }
        val bottomInset =
            with(density) {
                WindowInsets.safeDrawing.getBottom(this).toDp()
            }
        var turntableWidth by
            remember(maxWidth, maxHeight) {
                mutableStateOf<Dp?>(null)
            }
        // 矮屏（如 360x640dp）舞台按高度收紧：否则弹性间距归零后
        // 唱针压顶部渠道字、底排歌词/定时/更多被裁掉。
        val isShortScreen = maxHeight < 700.dp
        val stageHeight = (maxWidth * 1.055f).coerceAtMost(
            maxHeight * if (maxHeight < 700.dp) 0.48f else 0.54f,
        )
        val bottomControlsMinimumWidth = PlaybackBottomControlsMinimumWidth.coerceAtMost(maxWidth)
        val bottomControlsWidth =
            turntableWidth?.coerceIn(bottomControlsMinimumWidth, maxWidth) ?: maxWidth
        val turntableEntranceProgress =
            playbackEntranceProgress(
                timeMillis = entranceTimeMillis.value,
                delayMillis = 0,
                durationMillis = PlaybackTurntableEntranceDurationMillis,
            )

        // 参考图背景：上浅下深的取色渐变（深浅模式同构）。
        Box(
            Modifier.fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.10f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.30f),
                        )
                    )
                )
        )
        SmartisanTouchShield()
        Column(modifier = Modifier.fillMaxSize()) {
            PlaybackFigureTopBar(
                topInset = topInset,
                lyricsPage = currentVisualPage == PlaybackVisualPage.Lyrics,
                title = title,
                artist = artist,
                // 顶部居中显示搜索渠道文字（无图标）：渠道歌显示渠道代码，
                // 默认渠道在线歌显示「默认」，本地歌保留原来源名。
                sourceName = when {
                    currentIsWebDav -> "自定义"
                    currentIsChannel -> currentMediaItem?.let {
                        com.smartisan.music.data.lx.channelSongFromItem(it)?.source
                            ?: it.mediaMetadata.extras?.getString(
                                com.smartisan.music.data.lx.ChannelSourceKey,
                            )
                            ?: it.requestMetadata.extras?.getString(
                                com.smartisan.music.data.lx.ChannelSourceKey,
                            )
                            ?: com.smartisan.music.data.lx.ChannelSongStore
                                .find(context, it.mediaId)?.source
                    }?.uppercase()
                    currentOnlineSongId != null -> "默认"
                    else -> currentMediaItem?.let { queueSourceName(context, it) }
                },
                modeLabel = playbackModeLabel(state.repeatMode, state.shuffleEnabled),
                shareEnabled = currentMediaItem != null && !currentIsChannel,
                showShare = !currentIsChannel,
                onCollapse = onCollapse,
                onShareClick = ::shareCurrent,
                artistFollowed = artistFollowed,
                onFollowClick = ::toggleFirstArtistFollow,
            )
            // 纵向分布对照参考图：剩余空间分到唱片上方与控制行下方，
            // 歌名区紧随唱片（约 28dp），不全挤底部、中间不留整块空白。
            Spacer(Modifier.weight(1f))
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .height(stageHeight)
                        .padding(top = PlaybackVisualStageTopPadding)
                        .graphicsLayer {
                            // 唱针+唱片整体上移一个爱心图标高（24dp），相对位置不变。
                            // 矮屏弹性间距不足，上移收紧免得唱针压顶部来源字。
                            val coverLiftPx =
                                if (currentVisualPage == PlaybackVisualPage.Cover) {
                                    (if (isShortScreen) 6.dp else 24.dp).toPx()
                                } else {
                                    0f
                                }
                            translationY =
                                (1f - turntableEntranceProgress) *
                                    screenHeightPx.toFloat() - coverLiftPx
                        },
                contentAlignment = Alignment.Center,
            ) {
                PlaybackVisualStage(
                    modifier = Modifier.fillMaxSize(),
                    currentVisualPage = currentVisualPage,
                    coverPositionMs = displayPositionMs,
                    lyricsPositionMs = boundedLivePositionMs,
                    durationMs = durationMs,
                    scratchEnabled = playbackSettings.scratchEnabled,
                    hidePlayerAxisEnabled = playbackSettings.hidePlayerAxisEnabled,
                    albumArtwork = albumArtwork,
                    keepLyricsScreenAwake = keepLyricsScreenAwake,
                    embeddedLyrics = embeddedLyrics ?: lyricsRetryOverride,
                    fallbackLyricsLines = fallbackLyricsLines,
                    hasMediaItem = state.mediaItem != null,
                    isPlaying = state.isPlaybackActive || pendingTrackChange,
                    // 黑胶只有真正播放才转，缓冲不转（惯性停由转盘速度积分保留）；
                    // 切歌过渡中音频未起、封面不转，唱针先完成抬落。
                    discSpinning = state.isPlaying && !pendingTrackChange,
                    coverDragMode = coverPageState.dragMode,
                    previewPositionMs = coverPageState.previewPositionMs,
                    needlePreviewRotationDegrees = coverPageState.needlePreviewRotationDegrees,
                    needleParkedOutside = coverPageState.needleParkedOutside,
                    discManualRotationOffsetDegrees = discManualRotationOffsetDegrees,
                    mediaId = state.mediaItem?.mediaId,
                    onVisualPageToggle = ::toggleVisualPage,
                    showLyricsTranslation = showLyricsTranslation,
                    onDiscScratchStart = {
                        scratchFlingJob?.cancel()
                        scratchFlingJob = null
                        val resumePlaybackAfterDrag =
                            state.isPlaybackActive || coverPageState.resumePlaybackAfterDrag
                        coverPageState =
                            coverPageState.copy(
                                dragMode = CoverDragMode.DiscScratch,
                                previewPositionMs = boundedLivePositionMs,
                                resumePlaybackAfterDrag = resumePlaybackAfterDrag,
                                needlePreviewRotationDegrees = null,
                                needleSettlingPositionMs = null,
                                needleParkedOutside = false,
                            )
                        if (resumePlaybackAfterDrag) {
                            controller?.pause()
                        }
                        controller?.setScratchSeekModeEnabled(true)
                        scratchSoundController.onScratchStart(
                            sourceUri = scratchSourceUri,
                            positionMs = boundedLivePositionMs,
                        )
                    },
                    onDiscScratchMotion = { positionMs, deltaAngle ->
                        discManualRotationOffsetDegrees += deltaAngle
                        scratchSoundController.onScratchMotion(positionMs, deltaAngle)
                    },
                    onDiscScratchPositionChange = { positionMs, _ ->
                        coverPageState = coverPageState.copy(previewPositionMs = positionMs)
                    },
                    onDiscScratchEnd = { positionMs, flingVelocityDegreesPerSecond ->
                        val resumePlaybackAfterDrag = coverPageState.resumePlaybackAfterDrag
                        launchDiscScratchFling(
                            startPositionMs = positionMs,
                            initialVelocityDegreesPerSecond = flingVelocityDegreesPerSecond,
                            resumePlaybackAfterDrag = resumePlaybackAfterDrag,
                            durationMs = durationMs,
                        )
                    },
                    onDiscScratchCancel = {
                        resetCoverPageInteraction(resumePlayback = true)
                    },
                    onNeedleSeekStart = { rotationDegrees, positionMs ->
                        PlaybackHaptics.vibrateEffect(context)
                        val resumePlaybackAfterDrag = state.isPlaybackActive
                        coverPageState =
                            coverPageState.copy(
                                dragMode = CoverDragMode.NeedleSeek,
                                previewPositionMs = positionMs ?: 0L,
                                resumePlaybackAfterDrag = resumePlaybackAfterDrag,
                                needlePreviewRotationDegrees = rotationDegrees,
                                needleSettlingPositionMs = null,
                                needleParkedOutside = false,
                            )
                        if (resumePlaybackAfterDrag) {
                            controller?.pause()
                            state =
                                state.copy(
                                    isPlaying = false,
                                    playWhenReady = false,
                                    isBuffering = false,
                                )
                        }
                        controller?.setScratchSeekModeEnabled(true)
                    },
                    onNeedleSeekPositionChange = { rotationDegrees, positionMs ->
                        coverPageState =
                            coverPageState.copy(
                                previewPositionMs = positionMs ?: 0L,
                                needlePreviewRotationDegrees = rotationDegrees,
                                needleSettlingPositionMs = null,
                            )
                    },
                    onNeedleSeekEnd = { rotationDegrees, positionMs ->
                        PlaybackHaptics.vibrateEffect(context)
                        val resumePlaybackAfterDrag = coverPageState.resumePlaybackAfterDrag
                        if (positionMs == null) {
                            coverPageState =
                                coverPageState.copy(
                                    dragMode = CoverDragMode.None,
                                    previewPositionMs = 0L,
                                    resumePlaybackAfterDrag = false,
                                    needlePreviewRotationDegrees = null,
                                    needleSettlingPositionMs = null,
                                    needleParkedOutside = true,
                                )
                            controller?.seekTo(0L)
                            controller?.pause()
                            livePositionMs = 0L
                            state =
                                state.copy(
                                    isPlaying = false,
                                    playWhenReady = false,
                                    isBuffering = false,
                                    currentPositionMs = 0L,
                                )
                        } else {
                            coverPageState =
                                coverPageState.copy(
                                    dragMode = CoverDragMode.None,
                                    previewPositionMs = positionMs,
                                    resumePlaybackAfterDrag = false,
                                    needlePreviewRotationDegrees = rotationDegrees,
                                    needleSettlingPositionMs = positionMs,
                                    needleParkedOutside = false,
                                )
                            controller?.seekTo(positionMs)
                            livePositionMs = positionMs
                            state =
                                state.copy(
                                    isPlaying = resumePlaybackAfterDrag,
                                    playWhenReady = resumePlaybackAfterDrag,
                                    isBuffering = false,
                                    currentPositionMs = positionMs,
                                )
                            if (resumePlaybackAfterDrag) {
                                controller?.play()
                            }
                        }
                        controller?.setScratchSeekModeEnabled(false)
                        scratchSoundController.stop()
                    },
                    onNeedleSeekCancel = {
                        PlaybackHaptics.vibrateEffect(context)
                        resetCoverPageInteraction(resumePlayback = true)
                    },
                    onTurntableWidthChanged = { resolvedWidth ->
                        turntableWidth = resolvedWidth
                    },
                )
            }
            if (isTrialPlayback && currentVisualPage == PlaybackVisualPage.Cover) {
                PlaybackTrialBanner()
            } else {
                Spacer(Modifier.height(28.dp))
            }
            PlaybackFigureInfoArea(
                lyricsPage = currentVisualPage == PlaybackVisualPage.Lyrics,
                title = title,
                artist = artist,
                favoriteEnabled = favoriteEnabled,
                isVip =
                    currentMediaItem?.let { isOnlineNeteaseMediaItem(it) && onlineFee(it) == 1 }
                        == true,
                artistFollowed = artistFollowed,
                onFollowClick = ::toggleFirstArtistFollow,
                onArtistClick = if (artistClickable) ::onArtistNameClick else null,
                commentsEnabled = currentOnlineSongId != null,
                commentCount = currentOnlineSongId?.let { commentCounts[it] },
                hasTranslation = embeddedLyrics?.hasTranslation == true,
                showTranslation = showLyricsTranslation,
                keepAwakeEnabled = keepLyricsScreenAwake,
                songInfoText =
                    listOfNotNull(
                            mediaMetadata?.albumTitle?.toString()?.takeIf { it.isNotBlank() },
                            artist.takeIf { it.isNotBlank() },
                            displayOriginLabel.takeIf { it.isNotBlank() },
                            formatPlaybackTime(durationMs).takeIf { durationMs > 0L },
                        )
                        .joinToString(" · ")
                        .takeIf { it.isNotBlank() },
                onFavoriteClick = ::toggleFavoriteCombined,
                onCommentsClick = { currentOnlineSongId?.let(onCommentsRequested) },
                onToggleTranslation = { showLyricsTranslation = !showLyricsTranslation },
                onKeepAwakeClick = {
                    val enabled = !keepLyricsScreenAwake
                    keepLyricsScreenAwake = enabled
                    context.toast(
                        if (enabled) R.string.screen_light_on else R.string.screen_light_off
                    )
                },
                onWikiClick = { if (!currentIsChannel) showSongWiki = true },
                onMoreClick = { showMorePanel = true },
                showFavorite = !currentIsChannel,
                showWiki = !currentIsChannel,
            )
            PlaybackFigureProgress(
                durationMs = durationMs,
                positionMs = displayPositionMs,
                centerLabel = displayOriginLabel.ifBlank { "音质" },
                onSeek = { positionMs -> controller?.seekTo(positionMs) },
                onCenterLabelClick = { showQualitySheet = true },
            )
            // 控制行居于进度条与底排正中间：上下弹性间距均分。
            Spacer(Modifier.weight(0.4f))
            PlaybackFigureControls(
                isPlaying = state.isPlaybackActive || pendingTrackChange,
                repeatMode = state.repeatMode,
                shuffleEnabled = state.shuffleEnabled,
                onModeClick = {
                    // 顺序 → 列表循环 → 单曲循环 → 随机 → 顺序。
                    when {
                        state.shuffleEnabled -> {
                            controller?.shuffleModeEnabled = false
                            controller?.repeatMode = Player.REPEAT_MODE_OFF
                            state =
                                state.copy(
                                    shuffleEnabled = false,
                                    repeatMode = Player.REPEAT_MODE_OFF,
                                )
                            context.toast(R.string.playback_mode_sequential)
                        }
                        state.repeatMode == Player.REPEAT_MODE_OFF -> {
                            controller?.repeatMode = Player.REPEAT_MODE_ALL
                            state = state.copy(repeatMode = Player.REPEAT_MODE_ALL)
                            context.toast(repeatToastRes(Player.REPEAT_MODE_ALL))
                        }
                        state.repeatMode == Player.REPEAT_MODE_ALL -> {
                            controller?.repeatMode = Player.REPEAT_MODE_ONE
                            state = state.copy(repeatMode = Player.REPEAT_MODE_ONE)
                            context.toast(repeatToastRes(Player.REPEAT_MODE_ONE))
                        }
                        else -> {
                            // 切随机必须关单曲循环，否则 repeat-one 压住随机不生效。
                            controller?.repeatMode = Player.REPEAT_MODE_OFF
                            controller?.shuffleModeEnabled = true
                            state = state.copy(
                                shuffleEnabled = true,
                                repeatMode = Player.REPEAT_MODE_OFF,
                            )
                            context.toast(shuffleToastRes(true))
                        }
                    }
                },
                onPreviousClick = { switchTrack(next = false) },
                onPlayPauseClick = {
                    if (pendingTrackChange) {
                        cancelPendingTrackChange()
                        controller?.pause()
                    } else if (state.isPlaybackActive) {
                        controller?.pause()
                    } else {
                        controller?.play()
                    }
                },
                onNextClick = { switchTrack(next = true) },
                onQueueClick = onQueueClick,
            )
            Spacer(Modifier.weight(0.4f))
            PlaybackFigureBottomIcons(
                lyricsPage = currentVisualPage == PlaybackVisualPage.Lyrics,
                sleepTimerActive = sleepTimerState.isActive,
                sleepTimerRemainingMs = sleepTimerState.remainingMs,
                bottomInset = bottomInset,
                onLyricsClick = ::toggleVisualPage,
                onSleepTimerClick = { showSleepTimerDialog = true },
                onMoreClick = { showMorePanel = true },
            )
        }

        // 更多弹层模型：全部取当前曲真实字段。专辑名在线认 songDetail、
        // 本地认元数据；音质认解析链实际标签/本地真实格式，拿不到不编。
        val moreAlbumName =
            if (currentOnlineSongId != null) {
                onlineSongDetail?.albumName?.takeIf { it.isNotBlank() }
                    ?: mediaMetadata?.albumTitle?.toString()?.takeIf { it.isNotBlank() }
            } else {
                mediaMetadata?.albumTitle?.toString()?.takeIf { it.isNotBlank() }
            }
        val moreArtists =
            if (currentOnlineSongId != null) {
                onlineArtists.map { (id, name) ->
                    PlaybackMoreArtist(
                        id = id,
                        name = name,
                        followed = followedArtistIds?.contains(id),
                    )
                }
            } else {
                mediaMetadata?.artist
                    .toArtistDisplayNames(
                        artistSettings = ArtistSettings(),
                        unknownArtistTitle = "",
                    )
                    .filter {
                        it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true)
                    }
                    .map { name -> PlaybackMoreArtist(id = 0L, name = name, followed = null) }
            }
        val moreQualityValue = displayOriginLabel.takeIf { it.isNotBlank() }
        val moreInfoRows = buildList {
            add("歌名" to title)
            onlineSongDetail?.alias?.takeIf { it.isNotBlank() }?.let { add("别名" to it) }
            if (artist.isNotBlank()) add("歌手" to artist)
            moreAlbumName?.let { add("专辑" to it) }
            mediaMetadata?.albumArtist?.toString()?.takeIf {
                it.isNotBlank() && it != artist
            }?.let { add("专辑歌手" to it) }
            if (durationMs > 0L) add("时长" to formatPlaybackTime(durationMs))
            moreQualityValue?.takeIf { it.isNotBlank() }?.let { add("音质" to it) }
            if (currentOnlineSongId != null) {
                onlineSongDetail?.qualityBadge?.let { add("音质徽标" to it) }
                if (currentMediaItem?.let { onlineFee(it) } == 1) {
                    add("歌曲类型" to "VIP 歌曲")
                }
                add(
                    "来源" to
                        (currentMediaItem?.let(::onlineSourceName) ?: "网易云音乐"),
                )
            } else if (currentIsWebDav) {
                add("来源" to "自定义网盘")
            } else if (currentIsChannel) {
                add(
                    "来源" to (
                        currentMediaItem?.let {
                            com.smartisan.music.data.lx.channelSongFromItem(it)?.source
                                ?: com.smartisan.music.data.lx.ChannelSongStore
                                    .find(context, it.mediaId)?.source
                        }?.uppercase() ?: "渠道"
                        ),
                )
            } else {
                mediaMetadata?.releaseYear?.takeIf { it > 0 }?.let {
                    add("年份" to it.toString())
                }
                mediaMetadata?.trackNumber?.let { it % 1000 }?.takeIf { it > 0 }?.let {
                    add("音轨" to it.toString())
                }
                mediaMetadata?.extras
                    ?.getString(
                        com.smartisan.music.playback.LocalAudioLibrary.RelativePathExtraKey,
                    )
                    ?.takeIf { it.isNotBlank() }
                    ?.let { add("路径" to it) }
                add("来源" to "本地音乐")
            }
        }
        PlaybackMoreActionOverlays(
            showMorePanel = showMorePanel,
            showSongWiki = showSongWiki,
            onWikiDismiss = { showSongWiki = false },
            moreModel =
                PlaybackMoreSheetModel(
                    title = title,
                    artist = artist,
                    cover = albumArtwork,
                    isVip =
                        currentMediaItem?.let {
                            isOnlineNeteaseMediaItem(it) && onlineFee(it) == 1
                        } == true,
                    onlineSong = onlineSongDetail,
                    onlineSongId = currentOnlineSongId,
                    albumName = moreAlbumName,
                    artists = moreArtists,
                    qualityValue = moreQualityValue,
                    qualitySelectable = true,
                    infoRows = moreInfoRows,
                    sleepTimerActive = sleepTimerState.isActive,
                    sleepTimerRemainingMs = sleepTimerState.remainingMs,
                    collectEnabled = !currentIsExternalAudio && !currentIsChannel &&
                        currentMediaItem != null,
                    channelSong = if (currentIsChannel) {
                        currentMediaItem?.let {
                            com.smartisan.music.data.lx.channelSongFromItem(it)
                        } ?: currentMediaId?.let {
                            com.smartisan.music.data.lx.ChannelSongStore.find(context, it)
                        }
                    } else {
                        null
                    },
                    shareEnabled = currentMediaItem != null && !currentIsChannel,
                    playbackSpeed = playbackSpeed,
                ),
            moreCallbacks =
                PlaybackMoreSheetCallbacks(
                    onCollectToLocalPlaylist = {
                        state.mediaItem?.let { onRequestAddToPlaylist(listOf(it)) }
                        showMorePanel = false
                    },
                    onShareClick = {
                        showMorePanel = false
                        shareCurrent()
                    },
                    onAlbumClick = {
                        showMorePanel = false
                        val albumName = moreAlbumName
                        if (currentOnlineSongId != null) {
                            val albumId = onlineSongDetail?.albumId ?: 0L
                            if (albumId > 0L && !albumName.isNullOrBlank()) {
                                onOpenOnlineAlbum(albumId, albumName)
                            } else {
                                android.widget.Toast.makeText(
                                    context,
                                    "暂未获取到专辑信息",
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                        } else if (!albumName.isNullOrBlank()) {
                            // 与 buildAlbumSummaries 同一分组键，本地专辑页按此定位。
                            val localAlbumId =
                                mediaMetadata?.extras
                                    ?.getLong(
                                        com.smartisan.music.playback.LocalAudioLibrary
                                            .AlbumIdExtraKey,
                                    )
                                    ?.takeIf { it > 0L }
                            val groupingKey =
                                localAlbumId?.let { "album:$it" }
                                    ?: (
                                        albumName.lowercase() + "|" +
                                            mediaMetadata?.albumArtist
                                                .toArtistDisplayText()
                                                ?.artistNormalizedKey()
                                                .orEmpty()
                                        )
                            onOpenLocalAlbum(groupingKey, albumName)
                        }
                    },
                    onArtistClick = { entry ->
                        showMorePanel = false
                        if (entry.id > 0L) {
                            onOpenOnlineArtist(entry.id, entry.name)
                        } else {
                            onOpenLocalArtist(entry.name)
                        }
                    },
                    onFollowToggle = { entry ->
                        if (entry.id > 0L) toggleArtistFollow(entry.id)
                    },
                    onAudioFxClick = {
                        showMorePanel = false
                        onOpenAudioFx()
                    },
                    onSleepTimerClick = {
                        showMorePanel = false
                        showSleepTimerDialog = true
                    },
                    onPlayNextClick = {
                        showMorePanel = false
                        val item = state.mediaItem
                        val playbackController = controller
                        when {
                            item == null || playbackController == null ->
                                android.widget.Toast.makeText(
                                    context,
                                    "播放器未就绪",
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            state.repeatMode == Player.REPEAT_MODE_ONE ->
                                context.toast(
                                    R.string.can_not_add_to_queue_single_repeat,
                                )
                            playbackController.mediaItemCount == 0 -> {
                                playbackController.setMediaItem(item)
                                playbackController.prepare()
                                playbackController.play()
                            }
                            else -> {
                                playbackController.addMediaItem(
                                    playbackController.currentMediaItemIndex + 1,
                                    item,
                                )
                                android.widget.Toast.makeText(
                                    context,
                                    "已加入下一首播放",
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    },
                    onDismissRequest = { showMorePanel = false },
                    onOpenComments = onCommentsRequested,
                    onOpenPlaylist = onOpenOnlinePlaylist,
                    onOpenWiki = { showSongWiki = true },
                    onQualityClick = { showQualitySheet = true },
                    onPlaybackSpeedSelect = { speed ->
                        // 先乐观刷新显示，再落到播放器；监听器回调会再同步一次真实值。
                        playbackSpeed = speed
                        controller?.setPlaybackSpeed(speed)
                    },
                ),
            volume = volume,
            onVolumeChange = { targetVolume ->
                context.setMusicStreamVolumeFraction(targetVolume)
                val actualVolume = context.musicStreamVolumeFraction()
                volume = actualVolume
                state = state.copy(volume = actualVolume)
            },
            showSleepTimerDialog = showSleepTimerDialog,
            sleepTimerState = sleepTimerState,
            bottomInsetPx = (bottomInset.value * density.density).roundToInt(),
            onSleepTimerDismiss = {
                showSleepTimerDialog = false
            },
            onSleepTimerDurationSelected = { selectedDurationMs ->
                showSleepTimerDialog = false
                if (selectedDurationMs > 0L) {
                    controller?.startSleepTimer(selectedDurationMs)
                } else {
                    controller?.cancelSleepTimer()
                    if (sleepTimerState.isActive) {
                        context.toast(R.string.sleep_timer_stopped)
                    }
                }
            },
        )

    if (showQualitySheet) {
        PlaybackQualitySheet(
            sourceLabel = qualitySourceLabel,
            options = qualityOptions,
            selectedId = currentSourceInfo?.qualityId
                ?: if (currentOnlineSongId == null && !currentIsChannel) "local" else null,
            loading = qualityLoading,
            switchingId = qualitySwitchingId,
            emptyText = qualityEmptyText,
            onSelect = ::selectQuality,
            onDismiss = { showQualitySheet = false },
        )
    }
    artistPicker?.let { choices ->
        ArtistPickerSheet(
            artistNames = choices.map { it.second },
            onPick = { index ->
                artistPicker = null
                val (id, name) = choices[index]
                if (id > 0L) onOpenOnlineArtist(id, name) else onOpenLocalArtist(name)
            },
            onDismiss = { artistPicker = null },
        )
    }
}
}

private tailrec fun Context.findActivity(): Activity? {
    return when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}

private const val PlaybackPositionPlayingRefreshMs = 250L
private const val PlaybackPositionIdleRefreshMs = 500L
private const val PlaybackVolumeRefreshMs = 200L
private const val PlaybackVolumeChangeEpsilon = 0.001f
