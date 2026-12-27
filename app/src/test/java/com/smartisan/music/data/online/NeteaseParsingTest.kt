package com.smartisan.music.data.online

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NeteaseParsingTest {

    @Test
    fun playlistCountsPresentAndMissing() {
        val full =
            NeteaseApi.parsePlaylist(
                JSONObject(
                    """{"id":1,"name":"p","shareCount":12,"commentCount":34,
                       "subscribedCount":56,"subscribed":true,"tags":["摇滚"],
                       "creator":{"userId":9,"nickname":"作者","avatarUrl":"https://x/a.jpg"}}"""
                )
            )
        assertEquals(12L, full.shareCount)
        assertEquals(34L, full.commentCount)
        assertEquals(56L, full.subscribedCount)
        assertTrue(full.subscribed)
        assertEquals(listOf("摇滚"), full.tags)
        assertEquals("https://x/a.jpg?param=200y200", full.creatorAvatarUrl)

        val bare = NeteaseApi.parsePlaylist(JSONObject("""{"id":2,"name":"q"}"""))
        assertNull(bare.shareCount)
        assertNull(bare.commentCount)
        assertNull(bare.subscribedCount)
    }

    @Test
    fun artistDetailFollowedAndFallbacks() {
        val artist =
            NeteaseApi.parseArtistDetail(
                JSONObject(
                    """{"id":7,"name":"歌手","followed":true,"musicSize":100,
                       "albumSize":5,"mvSize":3,"fansCount":999,
                       "alias":["别名"],"briefDesc":"简介"}"""
                ),
                fallbackId = 7,
            )
        assertEquals(true, artist.followed)
        assertEquals(100, artist.musicSize)
        assertEquals(3, artist.mvSize)
        assertEquals(999L, artist.fansCount)

        val unknown =
            NeteaseApi.parseArtistDetail(JSONObject("""{"id":8,"name":"x"}"""), fallbackId = 8)
        assertNull(unknown.followed)
        assertNull(unknown.coverUrl)

        // 人物图字段链 + http 升级 https + 头部大图 param。
        val withCover =
            NeteaseApi.parseArtistDetail(
                JSONObject(
                    """{"id":9,"name":"y","cover":"http://p1.music.126.net/a.jpg"}"""
                ),
                fallbackId = 9,
            )
        assertEquals("https://p1.music.126.net/a.jpg?param=720y720", withCover.coverUrl)
        val avatarOnly =
            NeteaseApi.parseArtistDetail(
                JSONObject("""{"id":10,"name":"z","img1v1Url":"https://p2.music.126.net/b.jpg"}"""),
                fallbackId = 10,
                fallback = JSONObject("""{"avatar":"https://p2.music.126.net/c.jpg"}"""),
            )
        assertEquals("https://p2.music.126.net/b.jpg?param=720y720", avatarOnly.coverUrl)
    }

    @Test
    fun hotSongsMultiPath() {
        val song = """{"id":11,"name":"歌","ar":[{"id":1,"name":"歌手"}],"al":{"id":2,"name":"专辑"}}"""
        assertEquals(
            listOf(11L),
            NeteaseApi.parseArtistHotSongs(JSONObject("""{"hotSongs":[$song]}""")).map { it.id },
        )
        assertEquals(
            listOf(11L),
            NeteaseApi.parseArtistHotSongs(JSONObject("""{"data":{"hotSongs":[$song]}}"""))
                .map { it.id },
        )
        assertTrue(NeteaseApi.parseArtistHotSongs(JSONObject("""{"code":200}""")).isEmpty())
    }

    @Test
    fun followedArtistIdsPaths() {
        assertEquals(
            setOf(1L, 2L),
            NeteaseApi.parseFollowedArtistIds(
                JSONObject("""{"data":[{"id":1},{"id":2},{"id":0}]}""")
            ),
        )
        assertEquals(
            setOf(3L),
            NeteaseApi.parseFollowedArtistIds(JSONObject("""{"artists":[{"id":3}]}""")),
        )
    }

    @Test
    fun mvParsing() {
        val mvs =
            NeteaseApi.parseMvArray(
                JSONArray(
                    """[{"id":5,"name":"MV","imgurl":"https://x/m.jpg","duration":213000,
                        "playCount":12345,"artistName":"歌手"}]"""
                )
            )
        assertEquals(1, mvs.size)
        assertEquals(213000L, mvs[0].durationMs)
        assertEquals(12345L, mvs[0].playCount)
    }

    @Test
    fun intelligenceSongsParsing() {
        val songs =
            NeteaseApi.parseIntelligenceSongs(
                JSONObject(
                    """{"data":[{"id":21,"songInfo":{"id":21,"name":"心动歌",
                        "ar":[{"id":1,"name":"歌手"}],"al":{"id":2,"name":"专辑"}}}]}"""
                )
            )
        assertEquals(listOf(21L), songs.map { it.id })
        assertTrue(NeteaseApi.parseIntelligenceSongs(JSONObject("""{"data":[]}""")).isEmpty())
    }

    @Test
    fun commentResourceThreadPrefixes() {
        assertEquals("R_SO_4_", NeteaseCommentResource.Song.threadPrefix)
        assertEquals("A_PL_0_", NeteaseCommentResource.Playlist.threadPrefix)
        assertEquals("R_AL_3_", NeteaseCommentResource.Album.threadPrefix)
    }

    @Test
    fun songUrlV1TrialAndExpiry() {
        val trial =
            NeteaseApi.parseSongUrlV1(
                JSONObject(
                    """{"code":200,"data":[{"id":1,"url":"https://x/t.mp3","br":128000,
                        "type":"mp3","level":"standard","expi":1200,"code":200,
                        "freeTrialInfo":{"start":0,"end":30}}]}"""
                )
            )
        assertTrue(trial.isTrial)
        assertEquals(1200L, trial.expiSeconds)

        val full =
            NeteaseApi.parseSongUrlV1(
                JSONObject(
                    """{"code":200,"data":[{"id":1,"url":"https://x/f.flac","br":900000,
                        "type":"flac","level":"lossless","expi":3600,"code":200}]}"""
                )
            )
        assertFalse(full.isTrial)
        assertEquals("lossless", full.level)

        val none =
            NeteaseApi.parseSongUrlV1(
                JSONObject("""{"code":200,"data":[{"id":1,"url":null,"code":-110}]}""")
            )
        assertNull(none.url)
    }

    @Test
    fun userRecordParsingWeekAndAll() {
        val song = """{"id":31,"name":"排行歌","ar":[{"id":1,"name":"歌手"}],"al":{"id":2,"name":"专辑"}}"""
        val json = JSONObject(
            """{"code":200,"weekData":[{"playCount":9,"score":80,"song":$song},
               {"playCount":9,"score":80,"song":$song}],
               "allData":[{"playCount":99,"score":100,"song":$song}]}"""
        )
        val week = NeteaseApi.parseUserRecord(json, weekly = true)
        assertEquals(1, week.size)
        assertEquals(31L, week[0].song.id)
        assertEquals(9, week[0].playCount)
        assertEquals(80, week[0].score)
        val all = NeteaseApi.parseUserRecord(json, weekly = false)
        assertEquals(99, all[0].playCount)
        assertTrue(
            NeteaseApi.parseUserRecord(JSONObject("""{"code":200}"""), weekly = true).isEmpty()
        )
    }

    @Test
    fun dailySigninParsingStates() {
        val ok = NeteaseApi.parseDailySignin(JSONObject("""{"code":200,"point":3}"""))
        assertFalse(ok.alreadySigned)
        assertEquals(3, ok.point)
        val already = NeteaseApi.parseDailySignin(JSONObject("""{"code":-2}"""))
        assertTrue(already.alreadySigned)
        val failed = runCatching {
            NeteaseApi.parseDailySignin(JSONObject("""{"code":400,"msg":"参数错误"}"""))
        }
        assertTrue(failed.isFailure)
        assertEquals("参数错误", failed.exceptionOrNull()?.message)
    }

    @Test
    fun playlistIdFromTextParsing() {
        assertEquals(123L, NeteaseApi.parsePlaylistIdFromText("123"))
        assertEquals(
            456L,
            NeteaseApi.parsePlaylistIdFromText(
                "分享歌单 https://music.163.com/playlist?id=456&userid=7"
            ),
        )
        assertEquals(
            789L,
            NeteaseApi.parsePlaylistIdFromText("https://music.163.com/#/playlist?id=789"),
        )
        assertEquals(
            101L,
            NeteaseApi.parsePlaylistIdFromText("https://y.music.163.com/m/playlist/101"),
        )
        assertNull(NeteaseApi.parsePlaylistIdFromText("https://163cn.tv/abc"))
        assertNull(NeteaseApi.parsePlaylistIdFromText("不是链接"))
        assertNull(NeteaseApi.parsePlaylistIdFromText(""))
    }
}
