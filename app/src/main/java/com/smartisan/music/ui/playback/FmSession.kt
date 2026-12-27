package com.smartisan.music.ui.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.smartisan.music.data.online.NeteaseRepository
import com.smartisan.music.data.online.onlineNeteaseSongId
import com.smartisan.music.data.online.onlineSourceName
import com.smartisan.music.data.online.toOnlineMediaItems
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 漫游（私人FM）续拉：接口一批只给约三首，队列剩余 ≤3 首时连拉多批
 * 去重追加；切到漫游队列外的歌自动停用并摘监听。
 */
internal object FmSession {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var listener: Player.Listener? = null
    private var player: Player? = null
    private var fetching = false

    fun activate(controller: Player) {
        deactivate()
        player = controller
        val newListener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (mediaItem == null || onlineSourceName(mediaItem) != "私人FM") {
                    deactivate()
                    return
                }
                maybeRefill(controller)
            }
        }
        listener = newListener
        controller.addListener(newListener)
        maybeRefill(controller)
    }

    private fun maybeRefill(controller: Player) {
        if (fetching || player !== controller) return
        val remaining = controller.mediaItemCount - controller.currentMediaItemIndex - 1
        if (remaining > 3) return
        fetching = true
        scope.launch {
            // 续拉期间队列可被清空/替换、控制器可被释放；任何异常
            // 都不能带崩应用，fetching 必须复位否则永不再续拉。
            try {
                val known = mutableSetOf<Long>()
                for (index in 0 until controller.mediaItemCount) {
                    val item = runCatching { controller.getMediaItemAt(index) }.getOrNull()
                        ?: continue
                    onlineNeteaseSongId(item)?.let(known::add)
                }
                val fresh = linkedMapOf<Long, com.smartisan.music.data.online.NeteaseSong>()
                var attempts = 0
                while (fresh.size < 12 && attempts < 6) {
                    attempts++
                    NeteaseRepository.fmSongs().onSuccess { batch ->
                        batch.forEach { song ->
                            if (song.id !in known) fresh[song.id] = song
                        }
                    }
                }
                if (fresh.isNotEmpty() && player === controller) {
                    runCatching {
                        controller.addMediaItems(
                            fresh.values.toList().toOnlineMediaItems(0L, "私人FM"),
                        )
                    }
                }
            } catch (_: Exception) {
                // 续拉失败静默，下一首 transition 会再试。
            } finally {
                fetching = false
            }
        }
    }

    private fun deactivate() {
        listener?.let { player?.removeListener(it) }
        listener = null
        player = null
        fetching = false
    }
}
