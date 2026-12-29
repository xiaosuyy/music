package com.smartisan.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackOriginLabelTest {

    @Test
    fun nativeUsesActualLevelNotSetting() {
        // 设置极高但服务端实际只给标准：显示标准。
        assertEquals(
            "原生标准",
            nativeOriginLabel(level = "standard", bitrate = 128_000, type = "mp3", isTrial = false),
        )
        assertEquals(
            "原生极高",
            nativeOriginLabel(level = "exhigh", bitrate = 320_000, type = "mp3", isTrial = false),
        )
        assertEquals(
            "原生无损",
            nativeOriginLabel(
                level = "lossless", bitrate = 900_000, type = "flac", isTrial = false
            ),
        )
    }

    @Test
    fun nativeBitrateCapsClaimedLevel() {
        // level 声称极高但 br 只有 128k：按 br 封顶显示标准。
        assertEquals(
            "原生标准",
            nativeOriginLabel(level = "exhigh", bitrate = 128_000, type = "mp3", isTrial = false),
        )
        // level 缺失时只凭 br 判档。
        assertEquals(
            "原生较高",
            nativeOriginLabel(level = "", bitrate = 192_000, type = "mp3", isTrial = false),
        )
        // 高码率 FLAC 即使 level 没报无损也按无损。
        assertEquals(
            "原生无损",
            nativeOriginLabel(level = "exhigh", bitrate = 900_000, type = "flac", isTrial = false),
        )
    }

    @Test
    fun nativeUnknownQualityShowsSourceOnly() {
        assertEquals(
            "原生",
            nativeOriginLabel(level = "", bitrate = 0, type = "", isTrial = false),
        )
        assertEquals(
            "原生试听",
            nativeOriginLabel(level = "standard", bitrate = 128_000, type = "mp3", isTrial = true),
        )
    }

    @Test
    fun lxUsesNegotiatedQualityAndPlatform() {
        // 只写档位，不写 lx/平台码/320k。
        assertEquals("极高", lxOriginLabel("wy", negotiatedQuality = "320k"))
        assertEquals("标准", lxOriginLabel("kw", "128k", crossSource = true))
        assertEquals("无损", lxOriginLabel("tx", negotiatedQuality = "flac"))
        assertEquals("Hi-Res", lxOriginLabel("tx", negotiatedQuality = "flac24bit"))
        // 脚本声明实际更低档位时按更低显示；声明更高不采信。
        assertEquals(
            "标准",
            lxOriginLabel("kg", negotiatedQuality = "320k", declaredQuality = "128k"),
        )
        assertEquals(
            "标准",
            lxOriginLabel("mg", negotiatedQuality = "128k", declaredQuality = "flac"),
        )
        // 协商档位拿不到时不编档位。
        assertEquals("", lxOriginLabel("kw", negotiatedQuality = null))
    }

    @Test
    fun lxDeclaredQualityExtraction() {
        assertEquals("320k", lxDeclaredQuality(mapOf("url" to "https://x", "quality" to "320k")))
        assertEquals("128k", lxDeclaredQuality(mapOf("data" to mapOf("br" to 128_000))))
        assertEquals("flac", lxDeclaredQuality(mapOf("type" to "flac")))
        // mp3 只是格式不是档位；纯字符串 URL 无声明。
        assertNull(lxDeclaredQuality(mapOf("type" to "mp3")))
        assertNull(lxDeclaredQuality("https://x/a.mp3"))
    }

    @Test
    fun localFormatFromExtensionOrMime() {
        assertEquals("FLAC", localFormatLabel("晴天.flac", "audio/flac"))
        assertEquals("MP3", localFormatLabel("晴天.MP3", null))
        assertEquals("MP3", localFormatLabel("晴天", "audio/mpeg"))
        assertEquals("M4A", localFormatLabel(null, "audio/mp4"))
        assertNull(localFormatLabel("Mr. Brightside", null))
        assertNull(localFormatLabel(null, null))
        assertEquals("本地 FLAC", localOriginLabel("flac"))
        assertEquals("本地", localOriginLabel(null))
    }
}
