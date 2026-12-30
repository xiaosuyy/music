package com.smartisan.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalFirstMatcherTest {

    private fun candidate(
        title: String = "晴天",
        artist: String = "周杰伦",
        album: String = "叶惠美",
        durationMs: Long = 269_000,
        hidden: Boolean = false,
    ) =
        LocalFirstMatcher.LocalCandidate(
            mediaId = "1",
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            uri = "content://media/external/audio/media/1",
            hidden = hidden,
        )

    private val online =
        LocalFirstMatcher.OnlineSong("晴天", "周杰伦", "叶惠美", 269_000)

    @Test
    fun exactMatch() {
        assertEquals("1", LocalFirstMatcher.findMatch(online, listOf(candidate()))?.mediaId)
    }

    @Test
    fun traditionalAndFeatVariantsMatch() {
        val traditional =
            LocalFirstMatcher.OnlineSong("愛在西元前", "周杰倫", "范特西", 259_000)
        val local =
            candidate(
                title = "爱在西元前 (feat. Someone)",
                artist = "周杰伦",
                album = "范特西",
                durationMs = 260_000,
            )
        assertEquals("1", LocalFirstMatcher.findMatch(traditional, listOf(local))?.mediaId)
    }

    @Test
    fun durationTooFarDoesNotMatch() {
        assertNull(
            LocalFirstMatcher.findMatch(
                online,
                listOf(candidate(durationMs = 269_000 + 10_000)),
            )
        )
    }

    @Test
    fun versionWordMismatchDoesNotMatch() {
        assertNull(
            LocalFirstMatcher.findMatch(
                online,
                listOf(candidate(title = "晴天 (Live)")),
            )
        )
        assertNull(
            LocalFirstMatcher.findMatch(
                online.copy(title = "晴天 (伴奏)"),
                listOf(candidate()),
            )
        )
    }

    @Test
    fun hiddenFileDoesNotMatch() {
        assertNull(LocalFirstMatcher.findMatch(online, listOf(candidate(hidden = true))))
    }

    @Test
    fun wrongArtistDoesNotMatch() {
        assertNull(
            LocalFirstMatcher.findMatch(online, listOf(candidate(artist = "翻唱歌手")))
        )
    }
}
