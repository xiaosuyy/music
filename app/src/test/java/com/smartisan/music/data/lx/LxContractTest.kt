package com.smartisan.music.data.lx

import com.smartisan.music.playback.OnlinePlaybackResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LxContractTest {

    @Test
    fun metadataHeaderParsing() {
        val metadata =
            LxScriptMetadata.parse(
                """
                /**
                 * @name 测试音源
                 * @version 1.2.3
                 * @author ro
                 * @description 说明
                 */
                const { EVENT_NAMES } = globalThis.lx
                """.trimIndent()
            )
        assertEquals("测试音源", metadata.name)
        assertEquals("1.2.3", metadata.version)
        assertEquals("ro", metadata.author)
    }

    @Test
    fun qualityNegotiationDowngradesOnly() {
        assertEquals("320k", negotiateLxQuality(listOf("128k", "320k"), "flac"))
        assertEquals("flac", negotiateLxQuality(listOf("128k", "flac"), "flac"))
        // 只声明更高档时不升档，保持请求名
        assertEquals("128k", negotiateLxQuality(listOf("flac24bit"), "128k"))
        assertEquals("320k", negotiateLxQuality(emptyList(), "320k"))
    }

    @Test
    fun httpGuardBlocksPrivateAndLoopback() {
        assertFalse(LxHttpGuard.isAllowedUrl("http://127.0.0.1:8080/x"))
        assertFalse(LxHttpGuard.isAllowedUrl("http://192.168.1.1/x"))
        assertFalse(LxHttpGuard.isAllowedUrl("http://10.0.0.5/x"))
        assertFalse(LxHttpGuard.isAllowedUrl("http://[::1]/x"))
        assertFalse(LxHttpGuard.isAllowedUrl("file:///etc/passwd"))
        assertFalse(LxHttpGuard.isAllowedUrl("http://localhost/x"))
        assertTrue(LxHttpGuard.isPublicIpv4(intArrayOf(8, 8, 8, 8)))
        // fake-IP 代理段 198.18/15 放行，避免误杀开代理用户
        assertTrue(LxHttpGuard.isPublicIpv4(intArrayOf(198, 18, 0, 5)))
        assertFalse(LxHttpGuard.isPublicIpv4(intArrayOf(172, 16, 0, 1)))
        assertFalse(LxHttpGuard.isPublicIpv4(intArrayOf(100, 64, 0, 1)))
    }

    @Test
    fun matchScoreAcceptsSameSongRejectsVersionAndWrongArtist() {
        fun candidate(name: String, singer: String, durationMs: Long) =
            CrossCandidate("kw", name, singer, durationMs, emptyMap(), 0.0)

        val exact =
            CrossPlatformSearch.matchScore("晴天", "周杰伦", 269_000, candidate("晴天", "周杰伦", 270_000))
        assertTrue("exact=$exact", exact >= CrossPlatformSearch.MinAcceptScore)

        val live =
            CrossPlatformSearch.matchScore(
                "晴天",
                "周杰伦",
                269_000,
                candidate("晴天 (Live)", "周杰伦", 320_000),
            )
        assertTrue("live=$live", live < CrossPlatformSearch.MinAcceptScore)

        val wrongArtist =
            CrossPlatformSearch.matchScore("晴天", "周杰伦", 269_000, candidate("晴天", "翻唱歌手", 269_000))
        assertTrue("wrongArtist=$wrongArtist", wrongArtist < CrossPlatformSearch.MinAcceptScore)

        val wrongDuration =
            CrossPlatformSearch.matchScore("晴天", "周杰伦", 269_000, candidate("晴天", "周杰伦", 120_000))
        assertTrue("wrongDuration=$wrongDuration", wrongDuration < CrossPlatformSearch.MinAcceptScore)
    }

    @Test
    fun playbackHeaderSanitization() {
        val headers =
            OnlinePlaybackResolver.sanitizeHeaders(
                mapOf(
                    "Referer" to "https://music.163.com/",
                    "Cookie" to "a=b",
                    "Authorization" to "Bearer secret",
                    "Host" to "evil.example",
                    "User-Agent" to "UA",
                ),
                "https://cdn.example/song.mp3",
            )
        assertEquals("https://music.163.com/", headers["Referer"])
        assertEquals("a=b", headers["Cookie"])
        assertFalse(headers.containsKey("Authorization"))
        assertFalse(headers.containsKey("Host"))

        // Cookie 不走明文 http
        val httpHeaders =
            OnlinePlaybackResolver.sanitizeHeaders(
                mapOf("Cookie" to "a=b"),
                "http://cdn.example/song.mp3",
            )
        assertFalse(httpHeaders.containsKey("Cookie"))
    }
}
