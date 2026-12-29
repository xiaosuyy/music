package com.smartisan.music.ui.playback

import android.content.Context
import android.widget.Toast
import androidx.media3.common.Player
import com.smartisan.music.data.online.NeteaseRepository
import com.smartisan.music.data.online.isOnlineNeteaseMediaItem
import com.smartisan.music.data.online.onlineNeteaseSongId
import com.smartisan.music.data.online.onlineSourcePlaylistId
import com.smartisan.music.data.online.toOnlineMediaItems
import com.smartisan.music.playback.replaceQueueAndPlay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/** 心动模式起播后通知外壳打开播放详情页（点了立刻切到心动歌曲）。 */
internal object PlaybackOpenSignal {
    private val _requests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val requests: SharedFlow<Unit> = _requests.asSharedFlow()
    fun request() { _requests.tryEmit(Unit) }

    /** 「正在开启心动模式…」过渡浮层开关（官方形态：深色卡片+红心）。 */
    private val _intelligenceStarting = MutableStateFlow(false)
    val intelligenceStarting: StateFlow<Boolean> = _intelligenceStarting.asStateFlow()
    fun setIntelligenceStarting(value: Boolean) { _intelligenceStarting.value = value }
}

/** 心动模式恒可点（登录后真播）；保留此判断供图标高亮，不再当空壳门槛。 */
internal fun Player?.intelligenceAvailable(): Boolean =
    NeteaseRepository.session.value.loggedIn

/**
 * 心动模式唯一实现：首页大卡、「我喜欢的音乐」行、队列弹层底部、
 * 播放页入口、歌单详情心动共用。
 *
 * 种子：显式传入 > 当前在线歌 > 我喜欢的音乐最近一首（红心列表首曲）。
 * playlistId：显式传入 > 我喜欢歌单（specialType=5 或同名）> 当前来源歌单。
 * 点了立刻切到心动队列第一首并打开播放详情页，不等当前曲播完。
 * 播到尾部自动续拉（见 HeartModeSession）。
 * 未登录提示登录，失败明说原因，不再提示「需要从歌单播放」。
 */
internal fun launchIntelligenceMode(
    scope: CoroutineScope,
    context: Context,
    controller: Player?,
    seedSongId: Long? = null,
    playlistId: Long? = null,
) {
    if (!NeteaseRepository.session.value.loggedIn) {
        Toast.makeText(context, "请先登录网易云账号", Toast.LENGTH_SHORT).show()
        return
    }
    if (controller == null) {
        Toast.makeText(context, "播放器还没准备好，稍后再试", Toast.LENGTH_SHORT).show()
        return
    }
    PlaybackOpenSignal.setIntelligenceStarting(true)
    val startedAtMs = System.currentTimeMillis()
    scope.launch {
        runCatching {
            val currentItem = controller.currentMediaItem
            val currentSongId =
                currentItem?.takeIf(::isOnlineNeteaseMediaItem)?.let(::onlineNeteaseSongId)
            val likedIds = NeteaseRepository.refreshLikes().getOrNull().orEmpty()
            val seed = seedSongId ?: currentSongId ?: likedIds.firstOrNull()
                ?: error("我喜欢的音乐是空的，先红心几首歌")
            val likedPlaylistId =
                NeteaseRepository.userPlaylists().getOrNull()
                    ?.firstOrNull { it.specialType == 5 || it.name.contains("我喜欢") }
                    ?.id
            val pid = playlistId ?: likedPlaylistId
                ?: currentItem?.let(::onlineSourcePlaylistId)
                ?: error("没找到我喜欢的音乐歌单")
            val songs = NeteaseRepository.intelligenceSongs(pid, seed, 30)
                .getOrElse { error(it.message ?: "心动模式获取失败") }
                .filter { it.id != seed }
                .distinctBy { it.id }
            if (songs.isEmpty()) error("心动模式没有推荐歌曲")
            val items = songs.toOnlineMediaItems(pid, "心动模式")
            // 过渡卡片至少停留约 600ms，浮层收起时正好切到心动歌曲。
            val elapsedMs = System.currentTimeMillis() - startedAtMs
            if (elapsedMs < 600L) delay(600L - elapsedMs)
            // 立刻切到心动歌曲：整串心动队列替换当前队列并从第一首播，
            // 不再插到当前曲之后等下一首；同时打开播放详情页。
            controller.replaceQueueAndPlay(items, 0)
            HeartModeSession.activate(
                scope, controller, pid,
                known = setOf(seed) + songs.map { it.id },
            )
            PlaybackOpenSignal.setIntelligenceStarting(false)
            PlaybackOpenSignal.request()
        }.onFailure {
            PlaybackOpenSignal.setIntelligenceStarting(false)
            Toast.makeText(
                context,
                "心动模式失败：${it.message ?: "未知错误"}",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
}

/**
 * 心动续拉：队列快播完（剩余 ≤3 首）时以当前曲为种子再拉一串追加，
 * 去重已知歌曲；用户切到心动队列外的歌则自动停用并摘监听。
 */
private object HeartModeSession {
    private var listener: Player.Listener? = null
    private var player: Player? = null
    private var playlistId: Long = 0L
    private var knownIds: MutableSet<Long> = mutableSetOf()
    private var fetching = false

    fun activate(
        scope: CoroutineScope,
        controller: Player,
        playlistId: Long,
        known: Set<Long>,
    ) {
        deactivate()
        this.player = controller
        this.playlistId = playlistId
        this.knownIds = known.toMutableSet()
        val newListener = object : Player.Listener {
            override fun onMediaItemTransition(
                mediaItem: androidx.media3.common.MediaItem?,
                reason: Int,
            ) {
                val songId = mediaItem
                    ?.takeIf(::isOnlineNeteaseMediaItem)
                    ?.let(::onlineNeteaseSongId)
                if (songId == null || songId !in knownIds) {
                    deactivate()
                    return
                }
                val remaining =
                    controller.mediaItemCount - controller.currentMediaItemIndex - 1
                if (remaining > 3 || fetching) return
                fetching = true
                scope.launch {
                    try {
                        NeteaseRepository.intelligenceSongs(playlistId, songId, 30)
                            .onSuccess { songs ->
                                val fresh = songs.filter { it.id !in knownIds }
                                    .distinctBy { it.id }
                                if (fresh.isNotEmpty() && player === controller) {
                                    knownIds += fresh.map { it.id }
                                    runCatching {
                                        controller.addMediaItems(
                                            fresh.toOnlineMediaItems(playlistId, "心动模式")
                                        )
                                    }
                                }
                            }
                    } catch (_: Exception) {
                        // 续拉失败静默，下一首 transition 会再试。
                    } finally {
                        fetching = false
                    }
                }
            }
        }
        listener = newListener
        controller.addListener(newListener)
    }

    private fun deactivate() {
        listener?.let { player?.removeListener(it) }
        listener = null
        player = null
        fetching = false
    }
}
