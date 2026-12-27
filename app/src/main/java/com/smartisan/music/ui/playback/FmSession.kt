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
            val known = mutableSetOf<Long>()
            for (index in 0 until controller.mediaItemCount) {
                onlineNeteaseSongId(controller.getMediaItemAt(index))?.let(known::add)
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
                controller.addMediaItems(
                    fresh.values.toList().toOnlineMediaItems(0L, "私人FM"),
                )
            }
            fetching = false
        }
    }

    private fun deactivate() {
        listener?.let { player?.removeListener(it) }
        listener = null
        player = null
        fetching = false
    }
}
