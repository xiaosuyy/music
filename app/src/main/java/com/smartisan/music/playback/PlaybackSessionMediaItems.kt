package com.smartisan.music.playback

import androidx.media3.common.MediaItem
import com.smartisan.music.data.lx.isChannelMediaItem
import com.smartisan.music.data.online.isOnlineNeteaseMediaItem
import com.smartisan.music.data.webdav.isWebDavMediaItem
import com.smartisan.music.isExternalAudioLaunchItem

internal fun MediaItem.canResolveDirectSessionPlaybackItem(): Boolean {
    return isExternalAudioLaunchItem() || isOnlineNeteaseMediaItem(this) || isChannelMediaItem(this) ||
        isWebDavMediaItem(this)
}

internal fun MediaItem.toDirectSessionPlaybackItemOrNull(): MediaItem? {
    return takeIf { it.isExternalAudioLaunchItem() || isOnlineNeteaseMediaItem(it) || isChannelMediaItem(it) ||
            isWebDavMediaItem(it) }
}

internal fun List<MediaItem>.resolveDirectSessionPlaybackItemsOrNull(): MutableList<MediaItem>? {
    val resolvedItems = ArrayList<MediaItem>(size)
    for (item in this) {
        resolvedItems += item.toDirectSessionPlaybackItemOrNull() ?: return null
    }
    return resolvedItems
}
