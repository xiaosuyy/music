package com.smartisan.music.data.online

import org.json.JSONArray
import org.json.JSONObject

/**
 * 网易云接口映射。接口路径与参数取自 3.0.1 版本 APK 的实际调用，配合 [NeteaseHttp] 的 weapi/eapi 封装。
 */
internal object NeteaseApi {

    private const val InterfaceHost = "interface.music.163.com"
    private const val CoverSize = 500

    /** 歌手详情沉浸头部大图：全宽展示，500 太糊；720 与封面缓存解码上限对齐。 */
    private const val ArtistCoverSize = 720

    fun account(): NeteaseProfile? {
        val json = NeteaseHttp.postWeapi("/api/nuser/account/get", JSONObject())
        val profile = json.optJSONObject("profile") ?: return null
        return parseProfile(profile)
    }

    /**
     * 用户详情（开源 NeteaseCloudMusicApi user_detail.js ->
     * /weapi/v1/user/detail/{uid}）：level/listenSongs 与 profile 里的
     * follows/followeds/backgroundUrl。字段缺失保持 null，UI 整行不显示。
     */
    fun userDetail(userId: Long): NeteaseProfile? {
        val json = NeteaseHttp.postWeapi("/api/v1/user/detail/$userId", JSONObject())
        val profile = json.optJSONObject("profile") ?: return null
        return parseProfile(profile).copy(
            level = if (json.has("level") && !json.isNull("level")) json.optInt("level") else null,
            listenSongs =
                if (json.has("listenSongs") && !json.isNull("listenSongs"))
                    json.optLong("listenSongs")
                else null,
        )
    }

    /**
     * 更新资料（开源 user_update.js -> /weapi/user/profile/update）：
     * 昵称/签名/性别/生日/省/市全量提交，未改字段传现值防清空。
     */
    fun updateProfile(
        nickname: String,
        signature: String,
        gender: Int,
        birthday: Long,
        province: Long,
        city: Long,
    ): Boolean {
        val payload = JSONObject()
            .put("nickname", nickname)
            .put("signature", signature)
            .put("gender", gender)
            .put("birthday", birthday)
            .put("province", province)
            .put("city", city)
        val json = NeteaseHttp.postWeapi("/api/user/profile/update", payload)
        return requireOk(json, "资料更新失败")
    }

    /** 头像上传绑定（开源 avatar_upload.js -> /weapi/user/avatar/upload/v1，imgid）。 */
    fun uploadAvatar(jpeg: ByteArray, width: Int, height: Int): Boolean {
        val imgId = uploadImage(jpeg, width, height)
        val json = NeteaseHttp.postWeapi(
            "/api/user/avatar/upload/v1",
            JSONObject().put("imgid", imgId),
        )
        return requireOk(json, "头像更换失败")
    }

    /**
     * 个人主页背景上传绑定：同 NOS 上传链，绑定端点按头像同构
     * /weapi/user/background/upload/v1（开源文档未收录此端点，
     * 服务端拒绝时把 code 明说给用户，不假装成功）。
     */
    fun uploadBackground(jpeg: ByteArray, width: Int, height: Int): Boolean {
        val imgId = uploadImage(jpeg, width, height, squareCrop = false)
        val json = NeteaseHttp.postWeapi(
            "/api/user/background/upload/v1",
            JSONObject().put("imgid", imgId),
        )
        return requireOk(json, "背景更换失败")
    }

    /**
     * NOS 图片上传链（开源 plugins/upload.js 端点事实）：
     * nos/token/alloc 取 objectKey/token/docId -> nosup 直传 ->
     * /upload/img/op 居中方形裁剪取 imgId。
     */
    private fun uploadImage(jpeg: ByteArray, width: Int, height: Int, squareCrop: Boolean = true): Long {
        val alloc = NeteaseHttp.postWeapi(
            "/api/nos/token/alloc",
            JSONObject()
                .put("bucket", "yyimgs")
                .put("ext", "jpg")
                .put("filename", "image.jpg")
                .put("local", false)
                .put("nos_product", 0)
                .put("return_body", "{\"code\":200,\"size\":\"$(ObjectSize)\"}")
                .put("type", "other"),
        )
        val result = alloc.optJSONObject("result")
            ?: throw IllegalStateException("图片上传失败：未拿到上传凭证")
        val objectKey = result.optString("objectKey")
        val token = result.optString("token")
        val docId = result.optLong("docId")
        if (objectKey.isBlank() || token.isBlank() || docId <= 0L) {
            throw IllegalStateException("图片上传失败：上传凭证不完整")
        }
        NeteaseHttp.postImageBytes(
            "https://nosup-hz1.127.net/yyimgs/" + objectKey +
                "?offset=0&complete=true&version=1.0",
            jpeg,
            token,
        )
        // 头像居中方形裁剪；背景图整幅保留，不方形裁掉上下/左右。
        val cropW = if (squareCrop) minOf(width, height).coerceAtLeast(1) else width.coerceAtLeast(1)
        val cropH = if (squareCrop) cropW else height.coerceAtLeast(1)
        val imgX = ((width - cropW) / 2).coerceAtLeast(0)
        val imgY = ((height - cropH) / 2).coerceAtLeast(0)
        val crop = NeteaseHttp.postWeapiUrl(
            "https://music.163.com/upload/img/op?id=" + docId +
                "&op=" + imgX + "y" + imgY + "y" + cropW + "y" + cropH,
            JSONObject(),
        )
        val imgId = crop.optLong("id")
        if (imgId <= 0L) {
            throw IllegalStateException(
                "图片处理失败（code=" + crop.optInt("code") + "）",
            )
        }
        return imgId
    }

    fun recommendSongs(limit: Int = 30): List<NeteaseSong> {
        val payload = JSONObject()
            .put("limit", limit)
            .put("total", true)
            .put("n", 1000)
        val json = NeteaseHttp.postEapi(InterfaceHost, "/v3/discovery/recommend/songs", payload)
        val data = json.optJSONObject("data") ?: return emptyList()
        return parseSongArray(data.optJSONArray("dailySongs"))
    }

    fun songDetail(ids: List<Long>): List<NeteaseSong> {
        if (ids.isEmpty()) return emptyList()
        val array = JSONArray()
        ids.forEach { array.put(JSONObject().put("id", it)) }
        val payload = JSONObject().put("c", array.toString())
        val json = NeteaseHttp.postEapi(InterfaceHost, "/v3/song/detail", payload)
        return parseSongArray(json.optJSONArray("songs"), json.optJSONArray("privileges"))
    }

    private fun songDetailPaged(ids: List<Long>): List<NeteaseSong> = buildList {
        for (chunk in ids.chunked(400)) {
            addAll(songDetail(chunk))
        }
    }

    fun songUrl(songId: Long): String = "https://music.163.com/song/media/outer/url?id=$songId"

    /**
     * 原生播放地址：module/song_url_v1.js -> eapi /song/enhance/player/url/v1，
     * payload ids="[id]"/level/encodeType=flac。响应 data[0] 含 url/br/type/level/expi/freeTrialInfo。
     */
    fun songUrlV1(songId: Long, level: String): NeteaseSongUrl {
        val payload = JSONObject()
            .put("ids", "[$songId]")
            .put("level", level)
            .put("encodeType", "flac")
        // 沉浸环绕声需带 immerseType 才回 5.1 声道流（开源实现口径）。
        if (level == "sky") payload.put("immerseType", "c51")
        val json = NeteaseHttp.postEapi(InterfaceHost, "/song/enhance/player/url/v1", payload)
        return parseSongUrlV1(json)
    }

    internal fun parseSongUrlV1(json: JSONObject): NeteaseSongUrl {
        val item = json.optJSONArray("data")?.optJSONObject(0)
            ?: return NeteaseSongUrl(url = null, code = json.optInt("code"))
        val trial = item.optJSONObject("freeTrialInfo")
        return NeteaseSongUrl(
            url = item.optString("url").takeIf { it.isNotBlank() && it != "null" },
            bitrate = item.optLong("br"),
            type = item.optString("type"),
            level = item.optString("level"),
            expiSeconds = item.optLong("expi"),
            isTrial = trial != null && trial.length() > 0,
            code = item.optInt("code", json.optInt("code")),
        )
    }

    fun lyric(songId: Long): String = lyricWithTranslation(songId).first

    /** 原文 + 译文（tlyric）。请求带 tv=1，译文按时间戳在歌词层合并。 */
    /** 原文/译文/纯音乐标记（nolyric=true 或 lrc 为空且 uncollected）。 */
    fun lyricInfo(songId: Long): Triple<String, String, Boolean> {
        val payload = JSONObject()
            .put("id", songId)
            .put("cp", false)
            .put("lv", 1)
            .put("kv", 1)
            .put("tv", 1)
            .put("rv", 1)
        val json = NeteaseHttp.postWeapi("/api/song/lyric", payload)
        val lrc = json.optJSONObject("lrc")?.optString("lyric").orEmpty()
        val tlyric = json.optJSONObject("tlyric")?.optString("lyric").orEmpty()
        val noLyric = json.optBoolean("nolyric", false) ||
            (lrc.isBlank() && json.optBoolean("uncollected", false))
        return Triple(lrc, tlyric, noLyric)
    }

    fun lyricWithTranslation(songId: Long): Pair<String, String> {
        val info = lyricInfo(songId)
        return info.first to info.second
    }

    fun banners(): List<NeteaseBanner> {
        val payload = JSONObject().put("clientType", "pc")
        val json = NeteaseHttp.postWeapi("/api/v2/banner/get", payload)
        val array = json.optJSONArray("banners") ?: return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val image = item.optString("imageUrl").ifBlank { item.optString("pic") }
                if (image.isBlank()) continue
                add(
                    NeteaseBanner(
                        id = item.optLong("bannerId"),
                        imageUrl = artwork(image, CoverSize) ?: image,
                        title = item.optString("typeTitle"),
                        targetId = item.optLong("targetId"),
                        targetType = item.optInt("targetType"),
                    ),
                )
            }
        }
    }

    fun personalizedPlaylists(limit: Int = 12): List<NeteasePlaylist> {
        val payload = JSONObject()
            .put("limit", limit)
            .put("total", true)
            .put("n", 1000)
        val json = NeteaseHttp.postWeapi("/api/personalized/playlist", payload)
        return parsePlaylistArray(json.optJSONArray("result"))
    }

    fun newAlbums(): List<NeteaseAlbum> {
        val payload = JSONObject()
            .put("area", "ALL")
            .put("limit", 20)
            .put("offset", 0)
            .put("total", true)
        val json = NeteaseHttp.postWeapi("/api/album/new", payload)
        return parseAlbumArray(json.optJSONArray("albums"))
    }

    fun topLists(): List<NeteasePlaylist> {
        val json = NeteaseHttp.postWeapi("/api/toplist/detail", JSONObject())
        return parsePlaylistArray(json.optJSONArray("list"))
    }

    fun topArtists(limit: Int = 30): List<NeteaseArtist> {
        val payload = JSONObject()
            .put("limit", limit)
            .put("offset", 0)
            .put("total", true)
        val json = NeteaseHttp.postWeapi("/api/artist/top", payload)
        val artists = json.optJSONArray("artists") ?: return emptyList()
        return buildList {
            for (index in 0 until artists.length()) {
                val item = artists.optJSONObject(index) ?: continue
                val name = item.optString("name")
                if (name.isBlank()) continue
                val aliasArray = item.optJSONArray("alias")
                val aliases =
                    buildList {
                        if (aliasArray != null) {
                            for (i in 0 until aliasArray.length()) {
                                val alias = aliasArray.optString(i)
                                if (alias.isNotBlank()) add(alias)
                            }
                        }
                    }
                add(
                    NeteaseArtist(
                        id = item.optLong("id"),
                        name = name,
                        coverUrl = artwork(item.optString("picUrl"), CoverSize),
                        albumSize = item.optInt("albumSize"),
                        aliases = aliases,
                        musicSize = item.optInt("musicSize"),
                    )
                )
            }
        }
    }

    fun search(keyword: String, type: NeteaseSearchType, limit: Int, offset: Int): NeteaseSearchResult {
        val payload = JSONObject()
            .put("s", keyword)
            .put("type", type.value)
            .put("limit", limit)
            .put("offset", offset)
            .put("total", true)
        val json = NeteaseHttp.postWeapi("/api/cloudsearch/pc", payload)
        val result = json.optJSONObject("result") ?: return NeteaseSearchResult()
        return NeteaseSearchResult(
            songs = parseSongArray(result.optJSONArray("songs")),
            artists = parseArtistArray(result.optJSONArray("artists")),
            albums = parseAlbumArray(result.optJSONArray("albums")),
            playlists = parsePlaylistArray(result.optJSONArray("playlists")),
            radios = parseRadioArray(result.optJSONArray("djRadios")),
            mvs = parseMvArray(result.optJSONArray("mvs")),
            hasMore = result.optBoolean("more"),
        )
    }

    fun likedSongIds(): List<Long> {
        val json = NeteaseHttp.postWeapi("/api/song/like/get", JSONObject())
        val ids = json.optJSONArray("ids") ?: return emptyList()
        return buildList {
            for (index in 0 until ids.length()) {
                val value = ids.optLong(index)
                if (value > 0) add(value)
            }
        }
    }

    fun setSongLiked(songId: Long, liked: Boolean): Boolean {
        val payload = JSONObject()
            .put("trackId", songId)
            .put("like", liked)
            .put("timestamp", System.currentTimeMillis())
        val json = NeteaseHttp.postWeapi("/api/song/like", payload)
        return json.optInt("code") == 200
    }

    fun userPlaylists(userId: Long): List<NeteasePlaylist> {
        // 分页拉全：服务端单页有上限，收藏的排行榜等靠后歌单
        // 只拉第一页会漏掉，我的收藏里看不见。
        val all = mutableListOf<NeteasePlaylist>()
        var offset = 0
        while (true) {
            val payload = JSONObject()
                .put("uid", userId)
                .put("limit", 100)
                .put("offset", offset)
                .put("includeVideo", false)
            val json = NeteaseHttp.postWeapi("/api/user/playlist", payload)
            val page = parsePlaylistArray(json.optJSONArray("playlist"))
            if (page.isEmpty()) break
            all += page
            if (!json.optBoolean("more")) break
            offset += page.size
        }
        return all.distinctBy { it.id }
    }

    fun playlistDetail(playlistId: Long): NeteasePlaylistDetail? {
        val payload = JSONObject()
            .put("id", playlistId)
            .put("n", 1000)
            .put("s", 8)
        val json = NeteaseHttp.postWeapi("/api/v6/playlist/detail", payload)
        val playlist = json.optJSONObject("playlist") ?: return null
        val tracks = parseSongArray(playlist.optJSONArray("tracks"), json.optJSONArray("privileges")).toMutableList()
        val expectedCount = playlist.optInt("trackCount")
        if (expectedCount > tracks.size) {
            val ids = playlist.optJSONArray("trackIds")
            val allIds = buildList {
                if (ids != null) {
                    for (index in 0 until ids.length()) {
                        val id = ids.optJSONObject(index)?.optLong("id") ?: 0L
                        if (id > 0L) add(id)
                    }
                }
            }
            if (allIds.isNotEmpty()) {
                val full = songDetailPaged(allIds)
                if (full.size > tracks.size) return NeteasePlaylistDetail(
                    playlist = parsePlaylist(playlist),
                    songs = full,
                )
            }
        }
        return NeteasePlaylistDetail(
            playlist = parsePlaylist(playlist),
            songs = tracks,
        )
    }

    fun createPlaylist(name: String): Long? {
        val payload = JSONObject().put("name", name)
        val json = NeteaseHttp.postWeapi("/api/playlist/create", payload)
        return json.optJSONObject("playlist")?.optLong("id")?.takeIf { it > 0 }
    }

    fun deletePlaylist(playlistId: Long): Boolean {
        val payload = JSONObject().put("ids", "[$playlistId]")
        val json = NeteaseHttp.postWeapi("/api/playlist/remove", payload)
        return json.optInt("code") == 200
    }

    fun manipulatePlaylistTracks(playlistId: Long, songIds: List<Long>, add: Boolean): Boolean {
        if (songIds.isEmpty()) return false
        val payload = JSONObject()
            .put("op", if (add) "add" else "del")
            .put("pid", playlistId)
            .put("trackIds", songIds.joinToString(prefix = "[", postfix = "]"))
            .put("imme", true)
        val json = NeteaseHttp.postWeapi("/api/playlist/manipulate/tracks", payload)
        return json.optInt("code") == 200 ||
            json.optInt("status") == 200
    }

    fun artistDetail(artistId: Long): NeteaseArtist? {
        val payload = JSONObject().put("id", artistId)
        val json = NeteaseHttp.postWeapi("/api/artist/head/info/get", payload)
        val data = json.optJSONObject("data") ?: json.optJSONObject("artist") ?: return null
        val artist = data.optJSONObject("artist") ?: data
        // 封面字段偶尔只挂在 data 层（artist 层为空），把 data 一并作兜底来源。
        return parseArtistDetail(artist, artistId, fallback = data)
    }

    internal fun parseArtistDetail(
        artist: JSONObject,
        fallbackId: Long,
        fallback: JSONObject? = null,
    ): NeteaseArtist {
        val brief = artist.optJSONObject("briefDesc")
        return NeteaseArtist(
            id = artist.optLong("id", fallbackId).takeIf { it > 0 } ?: fallbackId,
            name = artist.optString("name"),
            // 人物图字段各接口不统一：head/info 用 cover/avatar，
            // 旧 artist 接口用 picUrl/img1v1Url，逐个兜底不漏。
            coverUrl = artwork(
                artistCoverField(artist).ifBlank { fallback?.let(::artistCoverField).orEmpty() },
                ArtistCoverSize,
            ),
            albumSize = artist.optInt("albumSize"),
            fansCount = artist.optLong("fansCount")
                .takeIf { it > 0 } ?: artist.optLong("followeds"),
            briefDescription = brief?.textOrEmpty("briefDesc").orEmpty()
                .ifBlank { artist.textOrEmpty("briefDesc") },
            aliases = parseStringArray(artist.optJSONArray("alias"))
                .ifEmpty { parseStringArray(artist.optJSONArray("alia")) },
            musicSize = artist.optInt("musicSize"),
            followed = if (artist.has("followed") && !artist.isNull("followed")) {
                artist.optBoolean("followed")
            } else {
                null
            },
            mvSize = artist.optInt("mvSize"),
        )
    }

    private fun parseStringArray(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                array.optString(index).takeIf(String::isNotBlank)?.let(::add)
            }
        }
    }

    fun artistAlbums(artistId: Long, limit: Int = 30, offset: Int = 0): List<NeteaseAlbum> {
        val payload = JSONObject()
            .put("limit", limit)
            .put("offset", offset)
            .put("total", true)
        val json = NeteaseHttp.postWeapi("/api/artist/albums/$artistId", payload)
        return parseAlbumArray(json.optJSONArray("hotAlbums"))
    }

    fun albumDetail(albumId: Long): NeteaseAlbumDetail? {
        val json = NeteaseHttp.postWeapi("/api/v1/album/$albumId", JSONObject())
        val album = json.optJSONObject("album") ?: return null
        return NeteaseAlbumDetail(
            album = parseAlbum(album),
            description = album.textOrEmpty("description"),
            songs = parseSongArray(json.optJSONArray("songs"), json.optJSONArray("privileges")),
        )
    }

    fun radioRecommend(limit: Int = 12): List<NeteaseRadio> {
        val payload = JSONObject()
            .put("limit", limit)
            .put("offset", 0)
        val json = NeteaseHttp.postWeapi("/api/djradio/recommend/v1", payload)
        return parseRadioArray(json.optJSONArray("djRadios"))
    }

    /** 私人FM：一次性返回若干首推荐歌曲。 */
    fun fmSongs(): List<NeteaseSong> {
        val json = NeteaseHttp.postWeapi("/api/v1/radio/get", JSONObject())
        val code = json.optInt("code")
        if (code != 200) {
            throw IllegalStateException(if (code == 301) "请先登录网易云账号" else "私人FM获取失败（code=$code）")
        }
        return parseSongArray(json.optJSONArray("data"))
    }

    fun renamePlaylist(playlistId: Long, name: String): Boolean {
        val payload = JSONObject()
            .put("id", playlistId)
            .put("name", name)
        val json = NeteaseHttp.postWeapi("/api/playlist/update/name", payload)
        val code = json.optInt("code")
        if (code != 200) {
            throw IllegalStateException(if (code == 301) "请先登录网易云账号" else "歌单重命名失败（code=$code）")
        }
        return true
    }

    // ---- 歌曲评论（贴吧/云村）----

    fun comments(songId: Long, offset: Int = 0, limit: Int = 20): NeteaseCommentPage =
        comments(NeteaseCommentResource.Song, songId, offset, limit)

    fun comments(
        resource: NeteaseCommentResource,
        resourceId: Long,
        offset: Int = 0,
        limit: Int = 20,
    ): NeteaseCommentPage {
        val threadId = resource.threadPrefix + resourceId
        val payload = JSONObject()
            .put("rid", threadId)
            .put("offset", offset)
            .put("total", true)
            .put("limit", limit)
            .put("csrf_token", "")
        val json = NeteaseHttp.postWeapi("/api/v1/resource/comments/$threadId", payload)
        return parseCommentPage(json)
    }

    internal fun parseCommentPage(json: JSONObject): NeteaseCommentPage =
        NeteaseCommentPage(
            hot = parseCommentArray(json.optJSONArray("hotComments")),
            comments = parseCommentArray(json.optJSONArray("comments")),
            total = json.optInt("total"),
            hasMore = json.optBoolean("more"),
        )


    /** 楼层回复（展开回复）：parentCommentId + threadId，取自开源 comment_floor。 */
    fun floorComments(
        resource: NeteaseCommentResource,
        resourceId: Long,
        parentCommentId: Long,
        limit: Int = 20,
    ): List<NeteaseComment> {
        val payload = JSONObject()
            .put("parentCommentId", parentCommentId)
            .put("threadId", resource.threadPrefix + resourceId)
            .put("time", -1)
            .put("limit", limit)
        val json = NeteaseHttp.postWeapi("/api/v1/resource/comments/floor", payload)
        val data = json.optJSONObject("data")
        return parseCommentArray(data?.optJSONArray("comments") ?: json.optJSONArray("comments"))
    }

    fun postComment(songId: Long, content: String): Boolean =
        postComment(NeteaseCommentResource.Song, songId, content)

    fun postComment(
        resource: NeteaseCommentResource,
        resourceId: Long,
        content: String,
    ): Boolean {
        val payload = JSONObject()
            .put("threadId", resource.threadPrefix + resourceId)
            .put("content", content)
        val json = NeteaseHttp.postWeapi("/api/resource/comments/add", payload)
        val code = json.optInt("code")
        if (code != 200) {
            throw IllegalStateException(if (code == 301) "请先登录网易云账号" else "评论发送失败（code=$code）")
        }
        return true
    }

    /** 点赞/取消点赞评论：接口要求同时带 threadId，否则返回 400 参数错误。 */
    fun likeComment(songId: Long, commentId: Long, like: Boolean): Boolean =
        likeComment(NeteaseCommentResource.Song, songId, commentId, like)

    fun likeComment(
        resource: NeteaseCommentResource,
        resourceId: Long,
        commentId: Long,
        like: Boolean,
    ): Boolean {
        val payload = JSONObject()
            .put("threadId", resource.threadPrefix + resourceId)
            .put("commentId", commentId)
            .put("like", like)
        val json = NeteaseHttp.postWeapi("/api/v1/comment/like", payload)
        val code = json.optInt("code")
        if (code != 200) {
            throw IllegalStateException(if (code == 301) "请先登录网易云账号" else "评论点赞失败（code=$code）")
        }
        return true
    }

    private fun parseCommentArray(array: JSONArray?): List<NeteaseComment> {
        if (array == null) return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val comment = parseComment(item) ?: continue
                add(comment)
            }
        }
    }

    private fun parseComment(json: JSONObject): NeteaseComment? {
        val id = json.optLong("commentId")
        if (id <= 0L) return null
        val user = json.optJSONObject("user")
        val replied = json.optJSONArray("beReplied")?.optJSONObject(0)
        return NeteaseComment(
            id = id,
            userId = user?.optLong("userId") ?: 0L,
            nickname = user?.optString("nickname").orEmpty(),
            avatarUrl = artwork(user?.optString("avatarUrl"), 120),
            content = json.textOrEmpty("content"),
            time = json.optLong("time"),
            likedCount = json.optInt("likedCount"),
            liked = json.optBoolean("liked"),
            repliedNickname =
                replied?.optJSONObject("user")?.optString("nickname").orEmpty().ifBlank { null },
            repliedContent = replied?.optString("content").orEmpty().ifBlank { null },
            replyCount = json.optInt("replyCount"),
        )
    }

    // ---- 收藏/关注/相似/MV/热门/心动 ----
    // 端点路径与参数核对自开源 Binaryify/NeteaseCloudMusicApi 的 module/*.js
    // （artist_sub.js、artist_sublist.js、playlist_subscribe.js、album_sub.js、
    // simi_artist.js、artist_mv.js、artists.js、playmode_intelligence_list.js），
    // 只借鉴端点事实；本 App 的 postWeapi 把 /api/X 映射到 /weapi/X。

    /** 歌手热门歌曲：module/artists.js -> /weapi/v1/artist/<id>，响应 hotSongs。 */
    fun artistHotSongs(artistId: Long): List<NeteaseSong> {
        val json = NeteaseHttp.postWeapi("/api/v1/artist/$artistId", JSONObject())
        return parseArtistHotSongs(json)
    }

    /**
     * 歌手全部歌曲分页：module/artist_songs.js -> /weapi/v1/artist/songs，
     * 参数 id/private_cloud/work_type/order=hot/offset/limit。
     * 热门接口 hotSongs 服务端固定最多 50 首，全部歌曲必须走此分页接口。
     */
    fun artistSongs(artistId: Long, limit: Int = 50, offset: Int = 0): NeteaseArtistSongPage {
        val payload = JSONObject()
            .put("id", artistId)
            .put("private_cloud", true)
            .put("work_type", 1)
            .put("order", "hot")
            .put("offset", offset)
            .put("limit", limit)
        val json = NeteaseHttp.postWeapi("/api/v1/artist/songs", payload)
        requireOk(json, "歌手歌曲加载失败")
        return parseArtistSongPage(json, limit, offset)
    }

    internal fun parseArtistSongPage(
        json: JSONObject,
        limit: Int,
        offset: Int,
    ): NeteaseArtistSongPage {
        val data = json.optJSONObject("data")
        val songs = parseSongArray(
            json.optJSONArray("songs") ?: data?.optJSONArray("songs"),
            json.optJSONArray("privileges") ?: data?.optJSONArray("privileges"),
        )
        val total = json.optInt("total").takeIf { it > 0 }
            ?: data?.optInt("total")?.takeIf { it > 0 }
            ?: 0
        val more = when {
            json.has("more") -> json.optBoolean("more")
            data?.has("more") == true -> data.optBoolean("more")
            total > 0 -> offset + songs.size < total
            else -> songs.size >= limit
        }
        return NeteaseArtistSongPage(songs = songs, total = total, hasMore = more)
    }

    internal fun parseArtistHotSongs(json: JSONObject): List<NeteaseSong> {
        val array = json.optJSONArray("hotSongs")
            ?: json.optJSONObject("data")?.optJSONArray("hotSongs")
            ?: json.optJSONArray("songs")
            ?: json.optJSONObject("data")?.optJSONArray("songs")
        return parseSongArray(array)
    }

    fun setArtistFollowed(artistId: Long, followed: Boolean): Boolean {
        val payload = JSONObject()
            .put("artistId", artistId)
            .put("artistIds", "[$artistId]")
        val path = if (followed) "/api/artist/sub" else "/api/artist/unsub"
        return requireOk(NeteaseHttp.postWeapi(path, payload), "歌手关注操作失败")
    }

    fun followedArtistIds(limit: Int = 1000): Set<Long> {
        val payload = JSONObject()
            .put("limit", limit)
            .put("offset", 0)
            .put("total", true)
        val json = NeteaseHttp.postWeapi("/api/artist/sublist", payload)
        return parseFollowedArtistIds(json)
    }

    internal fun parseFollowedArtistIds(json: JSONObject): Set<Long> {
        val array = json.optJSONArray("data") ?: json.optJSONArray("artists")
        if (array == null) return emptySet()
        return buildSet {
            for (index in 0 until array.length()) {
                val id = array.optJSONObject(index)?.optLong("id") ?: 0L
                if (id > 0L) add(id)
            }
        }
    }

    fun setPlaylistSubscribed(playlistId: Long, subscribed: Boolean): Boolean {
        val payload = JSONObject().put("id", playlistId)
        val path = if (subscribed) "/api/playlist/subscribe" else "/api/playlist/unsubscribe"
        return requireOk(NeteaseHttp.postWeapi(path, payload), "歌单收藏操作失败")
    }

    fun setAlbumSubscribed(albumId: Long, subscribed: Boolean): Boolean {
        val payload = JSONObject().put("id", albumId)
        val path = if (subscribed) "/api/album/sub" else "/api/album/unsub"
        return requireOk(NeteaseHttp.postWeapiRawPath(path, payload), "专辑收藏操作失败")
    }

    /** 相似歌手：module/simi_artist.js -> /weapi/discovery/simiArtist，参数 artistid。 */
    fun similarArtists(artistId: Long): List<NeteaseArtist> {
        val payload = JSONObject().put("artistid", artistId)
        val json = NeteaseHttp.postWeapi("/api/discovery/simiArtist", payload)
        return parseArtistArray(json.optJSONArray("artists"))
    }

    /** 歌手 MV：module/artist_mv.js -> /weapi/artist/mvs，参数 artistId/total/offset/limit。 */
    fun artistMvs(artistId: Long, limit: Int = 20, offset: Int = 0): List<NeteaseMv> {
        val payload = JSONObject()
            .put("artistId", artistId)
            .put("total", true)
            .put("offset", offset)
            .put("limit", limit)
        val json = NeteaseHttp.postWeapi("/api/artist/mvs", payload)
        return parseMvArray(json.optJSONArray("mvs"))
    }

    internal fun parseMvArray(array: JSONArray?): List<NeteaseMv> {
        if (array == null) return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optLong("id")
                if (id <= 0L) continue
                add(
                    NeteaseMv(
                        id = id,
                        name = item.optString("name"),
                        coverUrl = artwork(
                            item.optString("imgurl").ifBlank { item.optString("cover") },
                            CoverSize,
                        ),
                        durationMs = item.optLong("duration"),
                        playCount = item.optLong("playCount"),
                        artistName = item.optString("artistName")
                            .ifBlank { item.optJSONObject("artist")?.optString("name").orEmpty() },
                    ),
                )
            }
        }
    }

    /**
     * 心动模式：module/playmode_intelligence_list.js ->
     * /weapi/playmode/intelligence/list，参数 playlistId/startMusicId/sid/count。
     * 响应 data[].songInfo 为歌曲对象。
     */
    fun intelligenceSongs(playlistId: Long, startMusicId: Long, count: Int = 30): List<NeteaseSong> {
        // module/playmode_intelligence_list.js: songId/type=fromPlayOne/playlistId/startMusicId/count
        val payload = JSONObject()
            .put("songId", startMusicId)
            .put("type", "fromPlayOne")
            .put("playlistId", playlistId)
            .put("startMusicId", startMusicId)
            .put("count", count)
        val json = NeteaseHttp.postWeapi("/api/playmode/intelligence/list", payload)
        val code = json.optInt("code")
        if (code != 200) {
            throw IllegalStateException(
                if (code == 301) "请先登录网易云账号" else "心动模式获取失败（code=$code）",
            )
        }
        return parseIntelligenceSongs(json)
    }

    internal fun parseIntelligenceSongs(json: JSONObject): List<NeteaseSong> {
        val array = json.optJSONArray("data") ?: return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val songJson = item.optJSONObject("songInfo") ?: item
                parseSong(songJson)?.let(::add)
            }
        }
    }

    /**
     * 我的音乐网盘列表：开源 module/user_cloud.js -> /weapi/v1/cloud/get，
     * 参数 limit/offset。响应 data[] 含 simpleSong/fileSize/bitrate/addTime/
     * fileName，顶层 count/size/maxSize 为容量，hasMore 标记翻页；
     * 字段缺失保持 null/0，UI 不显示。
     */
    fun cloudList(limit: Int = 100, offset: Int = 0): NeteaseCloudPage {
        val payload = JSONObject()
            .put("limit", limit)
            .put("offset", offset)
        val json = NeteaseHttp.postWeapi("/api/v1/cloud/get", payload)
        val code = json.optInt("code")
        if (code != 200) {
            throw IllegalStateException(
                if (code == 301) "请先登录网易云账号" else "音乐网盘加载失败（code=$code）",
            )
        }
        return parseCloudPage(json, limit)
    }

    internal fun parseCloudPage(json: JSONObject, limit: Int): NeteaseCloudPage {
        val array = json.optJSONArray("data")
        val items = buildList {
            if (array != null) {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val songJson = item.optJSONObject("simpleSong") ?: continue
                    val song = parseSong(songJson) ?: continue
                    val bitrate = item.optLong("bitrate")
                    add(
                        NeteaseCloudItem(
                            song = song.copy(
                                qualityBadge = song.qualityBadge
                                    ?: cloudQualityBadge(bitrate),
                            ),
                            fileName = item.textOrEmpty("fileName"),
                            fileSize = item.optLong("fileSize"),
                            bitrate = bitrate,
                            addTime = item.optLong("addTime"),
                        ),
                    )
                }
            }
        }
        fun longOrNull(key: String): Long? =
            if (json.has(key) && !json.isNull(key)) json.optLong(key) else null
        return NeteaseCloudPage(
            items = items,
            count = longOrNull("count"),
            usedSize = longOrNull("size"),
            maxSize = longOrNull("maxSize"),
            hasMore = json.optBoolean("hasMore", items.size >= limit && limit > 0),
        )
    }

    /** 网盘条目真实 bitrate -> 徽标：>=900k Hi-Res，>=320k SQ，低码率不标。 */
    internal fun cloudQualityBadge(bitrate: Long): String? = when {
        bitrate >= 900_000L -> "Hi-Res"
        bitrate >= 320_000L -> "SQ"
        else -> null
    }

    /**
     * 最近播放：开源 module/record_recent_song.js ->
     * /weapi/play-record/song/list，参数 limit。响应 data.list[].data
     * 为歌曲对象（部分版本直接 data[]），两种形态都解析。
     */
    fun recentSongs(limit: Int = 100): List<NeteaseSong> {
        val payload = JSONObject().put("limit", limit)
        val json = NeteaseHttp.postWeapi("/api/play-record/song/list", payload)
        val code = json.optInt("code")
        if (code != 200) {
            throw IllegalStateException(
                if (code == 301) "请先登录网易云账号" else "最近播放加载失败（code=$code）",
            )
        }
        return parseRecentSongs(json)
    }

    internal fun parseRecentSongs(json: JSONObject): List<NeteaseSong> {
        val data = json.optJSONObject("data")
        val array = data?.optJSONArray("list") ?: json.optJSONArray("data") ?: return emptyList()
        val seen = mutableSetOf<Long>()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val songJson = item.optJSONObject("data") ?: item
                val song = parseSong(songJson) ?: continue
                if (seen.add(song.id)) add(song)
            }
        }
    }

    /**
     * 听歌记录上报（打卡）：开源 module/scrobble.js ->
     * /weapi/feedback/weblog，参数 logs 为 JSON 数组字符串，
     * 每项 action=play，json 含 id/time（秒）/type=song/sourceId 等。
     * 只取端点与参数事实；失败由调用方静默处理，不影响播放。
     */
    fun scrobble(songId: Long, sourceId: Long, playedSeconds: Long) {
        val logJson = JSONObject()
            .put("download", 0)
            .put("end", "playend")
            .put("id", songId)
            .put("sourceId", sourceId)
            .put("time", playedSeconds.coerceAtLeast(0L))
            .put("type", "song")
            .put("wifi", 0)
            .put("source", "list")
            .put("mainsite", 1)
            .put("content", "")
        val logs = JSONArray().put(
            JSONObject().put("action", "play").put("json", logJson),
        )
        val payload = JSONObject().put("logs", logs.toString())
        NeteaseHttp.postWeapi("/api/feedback/weblog", payload)
    }

    /**
     * 热搜榜：原 /weapi/search/hot/detail 已下线（实测 404 接口未找到），
     * 改用明文 /api/search/hot（type=1111），返回 result.hots[].first/iconType。
     */
    fun hotSearchWords(): List<NeteaseHotWord> {
        val json = NeteaseHttp.postForm(
            "https://music.163.com/api/search/hot",
            mapOf("type" to "1111"),
        )
        val code = json.optInt("code")
        if (code != 200) throw IllegalStateException("热搜榜接口返回 code=" + code)
        val array = json.optJSONObject("result")?.optJSONArray("hots")
            ?: throw IllegalStateException("热搜榜接口无 hots")
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val word = item.textOrEmpty("first").ifBlank { item.textOrEmpty("searchWord") }
                if (word.isBlank()) continue
                add(
                    NeteaseHotWord(
                        word = word,
                        score = item.optLong("score"),
                        content = item.textOrEmpty("content"),
                        iconType = item.optInt("iconType"),
                        iconUrl = item.textOrEmpty("iconUrl"),
                    ),
                )
            }
        }
    }

    /** 搜索建议：module/search_suggest.js -> /weapi/search/suggest/web，参数 s。 */
    fun searchSuggest(keyword: String): NeteaseSearchResult {
        val payload = JSONObject().put("s", keyword)
        val json = NeteaseHttp.postWeapi("/api/search/suggest/web", payload)
        val result = json.optJSONObject("result") ?: return NeteaseSearchResult()
        return NeteaseSearchResult(
            songs = parseSongArray(result.optJSONArray("songs")),
            artists = parseArtistArray(result.optJSONArray("artists")),
            albums = parseAlbumArray(result.optJSONArray("albums")),
            playlists = parsePlaylistArray(result.optJSONArray("playlists")),
        )
    }

    /**
     * 听歌排行：module/user_record.js -> /weapi/v1/play/record，
     * 参数 uid/type（1=最近一周 weekData，0=全部 allData），
     * 每条含 playCount/score/song 真实字段。
     */
    fun userRecord(userId: Long, weekly: Boolean): List<NeteaseRecordEntry> {
        val payload = JSONObject()
            .put("uid", userId)
            .put("type", if (weekly) 1 else 0)
        val json = NeteaseHttp.postWeapi("/api/v1/play/record", payload)
        val code = json.optInt("code")
        if (code != 200) {
            throw IllegalStateException(
                if (code == 301) "请先登录网易云账号" else "听歌排行加载失败（code=$code）",
            )
        }
        return parseUserRecord(json, weekly)
    }

    internal fun parseUserRecord(json: JSONObject, weekly: Boolean): List<NeteaseRecordEntry> {
        val array = json.optJSONArray(if (weekly) "weekData" else "allData")
            ?: return emptyList()
        val seen = mutableSetOf<Long>()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val song = item.optJSONObject("song")?.let { parseSong(it) } ?: continue
                if (!seen.add(song.id)) continue
                add(
                    NeteaseRecordEntry(
                        song = song,
                        playCount = item.optInt("playCount"),
                        score = item.optInt("score"),
                    ),
                )
            }
        }
    }

    /**
     * 从粘贴文本解析网易云歌单 id：纯数字 id、music.163.com/playlist?id=、
     * /playlist/<id>、#/playlist?id= 及整段分享文案里的歌单链接。
     * 短链接（163cn 等）无法本地解析，返回 null 由 UI 如实提示改贴完整链接。
     */
    internal fun parsePlaylistIdFromText(text: String): Long? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.all(Char::isDigit)) {
            return trimmed.toLongOrNull()?.takeIf { it > 0L }
        }
        val patterns = listOf(
            Regex("""playlist\?[^\s]*?id=(\d+)"""),
            Regex("""playlist/(\d+)"""),
        )
        for (pattern in patterns) {
            val id = pattern.find(trimmed)?.groupValues?.getOrNull(1)?.toLongOrNull()
            if (id != null && id > 0L) return id
        }
        if (trimmed.contains("163.com")) {
            val id = Regex("""[?&]id=(\d+)""").find(trimmed)
                ?.groupValues?.getOrNull(1)?.toLongOrNull()
            if (id != null && id > 0L) return id
        }
        return null
    }

    /** 每日签到：module/daily_signin.js -> /weapi/point/dailyTask，type=0。 */
    fun dailySignin(): NeteaseDailySigninResult {
        val payload = JSONObject().put("type", 0)
        val json = NeteaseHttp.postWeapi("/api/point/dailyTask", payload)
        return parseDailySignin(json)
    }

    internal fun parseDailySignin(json: JSONObject): NeteaseDailySigninResult {
        return when (val code = json.optInt("code")) {
            200 -> {
                val point = json.optInt("point")
                NeteaseDailySigninResult(
                    message = if (point > 0) "签到成功，+$point 积分" else "签到成功",
                    alreadySigned = false,
                    point = point,
                )
            }
            -2 -> NeteaseDailySigninResult(
                message = "今天已经签到过了",
                alreadySigned = true,
            )
            301 -> throw IllegalStateException("请先登录网易云账号")
            else -> throw IllegalStateException(
                json.textOrEmpty("msg").ifBlank { "签到失败（code=$code）" },
            )
        }
    }

    /** 关注列表：module/user_follows.js -> /weapi/user/getfollows/{uid}。 */
    fun userFollows(userId: Long, limit: Int = 100, offset: Int = 0): List<NeteaseUserSummary> {
        val payload = JSONObject()
            .put("offset", offset)
            .put("limit", limit)
            .put("order", true)
        val json = NeteaseHttp.postWeapi("/api/user/getfollows/$userId", payload)
        return parseUserSummaries(json.optJSONArray("follow"))
    }

    /** 粉丝列表：module/user_followeds.js -> /weapi/user/getfolloweds/{uid}。 */
    fun userFolloweds(userId: Long, limit: Int = 100, offset: Int = 0): List<NeteaseUserSummary> {
        val payload = JSONObject()
            .put("offset", offset)
            .put("limit", limit)
            .put("order", true)
        val json = NeteaseHttp.postWeapi("/api/user/getfolloweds/$userId", payload)
        return parseUserSummaries(json.optJSONArray("followeds"))
    }

    private fun parseUserSummaries(array: JSONArray?): List<NeteaseUserSummary> {
        if (array == null) return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optLong("userId")
                if (id <= 0L) continue
                add(
                    NeteaseUserSummary(
                        userId = id,
                        nickname = item.textOrEmpty("nickname"),
                        avatarUrl = artwork(item.textOrEmpty("avatarUrl"), CoverSize),
                        signature = item.textOrEmpty("signature"),
                        followed = item.optBoolean("followed"),
                    ),
                )
            }
        }
    }

    /** 相似歌曲：module/simi_song.js -> /weapi/v1/discovery/simiSong，参数 songid。 */
    fun similarSongs(songId: Long): List<NeteaseSong> {
        val payload = JSONObject().put("songid", songId)
        val json = NeteaseHttp.postWeapi("/api/v1/discovery/simiSong", payload)
        return parseSongArray(json.optJSONArray("songs"))
    }

    /**
     * 相关歌单：module/simi_playlist.js -> /weapi/discovery/simiPlaylist，
     * 参数 songid，响应 playlists[]（含 coverImgUrl/trackCount/playCount）。
     */
    fun similarPlaylists(songId: Long): List<NeteasePlaylist> {
        val payload = JSONObject().put("songid", songId)
        val json = NeteaseHttp.postWeapi("/api/discovery/simiPlaylist", payload)
        return parsePlaylistArray(json.optJSONArray("playlists"))
    }

    /**
     * 歌单广场分类：module/top_playlist.js -> /weapi/playlist/list，
     * 参数 cat/order/limit/offset。cat 为真实分类名（全部/华语/流行等）。
     */
    fun playlistsByCategory(
        category: String,
        limit: Int = 30,
        offset: Int = 0,
    ): List<NeteasePlaylist> {
        val payload = JSONObject()
            .put("cat", category)
            .put("order", "hot")
            .put("limit", limit)
            .put("offset", offset)
            .put("total", true)
        val json = NeteaseHttp.postWeapi("/api/playlist/list", payload)
        return parsePlaylistArray(json.optJSONArray("playlists"))
    }

    /** 电台分类：module/dj_catelist.js -> /weapi/djradio/category/get。 */
    fun radioCategories(): List<NeteaseRadioCategory> {
        val json = NeteaseHttp.postWeapi("/api/djradio/category/get", JSONObject())
        val array = json.optJSONArray("categories") ?: return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val name = item.textOrEmpty("name")
                if (name.isBlank()) continue
                add(NeteaseRadioCategory(id = item.optLong("id"), name = name))
            }
        }
    }

    /** 分类电台推荐：module/dj_recommend_type.js -> /weapi/djradio/recommend，参数 type。 */
    fun radiosByCategory(categoryId: Long): List<NeteaseRadio> {
        val payload = JSONObject().put("type", categoryId)
        val json = NeteaseHttp.postWeapi("/api/djradio/recommend", payload)
        return parseRadioArray(json.optJSONArray("djRadios"))
    }

    /** 新歌速递：module/top_song.js -> /weapi/v1/discovery/new/songs，type=0 全部。 */
    fun newSongs(limit: Int = 30): List<NeteaseSong> {
        val payload = JSONObject()
            .put("areaId", 0)
            .put("limit", limit)
            .put("offset", 0)
            .put("total", true)
        val json = NeteaseHttp.postWeapi("/api/v1/discovery/new/songs", payload)
        return parseSongArray(json.optJSONArray("data"))
    }

    /** MV 排行榜：module/top_mv.js -> /weapi/mv/toplist，参数 limit/offset/area。 */
    fun topMvs(limit: Int = 20, offset: Int = 0): List<NeteaseMv> {
        val payload = JSONObject()
            .put("limit", limit)
            .put("offset", offset)
            .put("area", "")
            .put("total", true)
        val json = NeteaseHttp.postWeapi("/api/mv/toplist", payload)
        return parseMvArray(json.optJSONArray("data"))
    }

    /**
     * MV 播放地址：module/mv_detail.js -> /weapi/mv/detail（brs 清晰度表），
     * module/mv_url.js -> /weapi/mv/url（id/r，响应 data.url）。
     * 取最高可用清晰度，逐档回退；都取不到抛错明说，不跳浏览器。
     */
    fun mvPlayUrl(mvId: Long): String {
        val resolutions = linkedSetOf<Int>()
        runCatching {
            val detail = NeteaseHttp.postWeapi(
                "/api/mv/detail",
                JSONObject().put("id", mvId),
            )
            val brs = detail.optJSONObject("data")?.optJSONObject("brs")
            brs?.keys()?.forEach { key -> key.toIntOrNull()?.let(resolutions::add) }
        }
        resolutions.addAll(listOf(1080, 720, 480, 240))
        for (r in resolutions.sortedDescending()) {
            val json = runCatching {
                NeteaseHttp.postWeapi(
                    "/api/mv/url",
                    JSONObject().put("id", mvId).put("r", r),
                )
            }.getOrNull() ?: continue
            val url = json.optJSONObject("data")?.optString("url").orEmpty()
            if (url.startsWith("http")) return url.replaceFirst("http://", "https://")
        }
        throw IllegalStateException("取不到 MV 播放地址，可能需要登录或版权限制")
    }

    private fun requireOk(json: JSONObject, failureMessage: String): Boolean {
        val code = json.optInt("code")
        if (code != 200) {
            throw IllegalStateException(
                if (code == 301) "请先登录网易云账号" else "$failureMessage（code=$code）",
            )
        }
        return true
    }

    fun djPrograms(radioId: Long, limit: Int = 50): List<NeteaseProgram> {
        val payload = JSONObject()
            .put("radioId", radioId)
            .put("limit", limit)
            .put("offset", 0)
            .put("asc", false)
        val json = NeteaseHttp.postWeapi("/api/dj/program/byradio", payload)
        val array = json.optJSONArray("programs") ?: return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val mainSong = item.optJSONObject("mainSong")
                add(
                    NeteaseProgram(
                        id = item.optLong("id"),
                        name = item.optString("name"),
                        coverUrl = artwork(item.optString("coverUrl"), CoverSize),
                        durationMs = item.optLong("duration"),
                        radioId = item.optJSONObject("radio")?.optLong("id") ?: radioId,
                        radioName = item.optJSONObject("radio")?.optString("name").orEmpty(),
                        djName = item.optJSONObject("dj")?.optString("nickname").orEmpty(),
                        mainSongId = mainSong?.optLong("id") ?: 0L,
                    ),
                )
            }
        }
    }

    // ---- 解析辅助 ----

    private fun parseProfile(json: JSONObject): NeteaseProfile {
        fun longOrNull(key: String): Long? =
            if (json.has(key) && !json.isNull(key)) json.optLong(key) else null
        return NeteaseProfile(
            userId = json.optLong("userId"),
            nickname = json.optString("nickname"),
            avatarUrl = artwork(json.optString("avatarUrl"), 200),
            signature = json.optString("signature"),
            vipType = json.optInt("vipType"),
            backgroundUrl = artworkRect(json.optString("backgroundUrl"), 1080, 810),
            follows = longOrNull("follows"),
            followeds = longOrNull("followeds"),
            gender = longOrNull("gender")?.toInt(),
            birthday = longOrNull("birthday")?.takeIf { it > 0L },
            province = longOrNull("province")?.takeIf { it > 0L },
            city = longOrNull("city")?.takeIf { it > 0L },
            createTime = longOrNull("createTime")?.takeIf { it > 0L },
            ipLocation = json.optString("ipLocation").takeIf { it.isNotBlank() },
        )
    }

    private fun parseSongArray(
        array: JSONArray?,
        privileges: JSONArray? = null,
    ): List<NeteaseSong> {
        if (array == null) return emptyList()
        // privileges 与 tracks/songs 平行数组（同序同 id），按 id 对齐防错位。
        val privilegeById = buildMap {
            if (privileges != null) {
                for (index in 0 until privileges.length()) {
                    val item = privileges.optJSONObject(index) ?: continue
                    val id = item.optLong("id")
                    if (id > 0L) put(id, item)
                }
            }
        }
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val song = parseSong(item, privilegeById[item.optLong("id")]) ?: continue
                add(song)
            }
        }
    }

    /** privilege 音质档位 -> 徽标；只认真实字段，低档位不标。 */
    internal fun qualityBadgeOf(privilege: JSONObject?): String? {
        if (privilege == null) return null
        val level =
            privilege.optString("maxBrLevel").ifBlank {
                privilege.optString("playMaxBrLevel")
            }.lowercase()
        return when (level) {
            "sky" -> "沉浸环绕声"
            "jymaster" -> "超清母带"
            "vivid" -> "臻音全景声"
            "dolby" -> "杜比全景声"
            "jyeffect" -> "高清臻音"
            "hires" -> "Hi-Res"
            "lossless" -> "无损"
            else -> null
        }
    }

    private fun parseSong(json: JSONObject, privilege: JSONObject? = null): NeteaseSong? {
        val id = json.optLong("id")
        if (id <= 0L) return null
        val artists = json.optJSONArray("ar") ?: json.optJSONArray("artists")
        val album = json.optJSONObject("al") ?: json.optJSONObject("album")
        val artistIds = mutableListOf<Long>()
        val artistNames = mutableListOf<String>()
        if (artists != null) {
            for (index in 0 until artists.length()) {
                val artist = artists.optJSONObject(index) ?: continue
                artist.optLong("id").takeIf { it > 0 }?.let(artistIds::add)
                artist.optString("name").takeIf(String::isNotBlank)?.let(artistNames::add)
            }
        }
        val cover = album?.optString("picUrl").orEmpty()
        return NeteaseSong(
            id = id,
            name = json.optString("name"),
            artistText = artistNames.joinToString("/"),
            artistIds = artistIds,
            albumId = album?.optLong("id") ?: 0L,
            albumName = album?.optString("name").orEmpty(),
            coverUrl = artwork(cover, CoverSize),
            durationMs = json.optLong("dt").takeIf { it > 0 } ?: json.optLong("duration"),
            fee = json.optInt("fee"),
            noCopyright = json.optJSONObject("noCopyrightRcmd") != null,
            alias =
                json.optJSONArray("alia")?.optString(0).orEmpty()
                    .ifBlank { json.optJSONArray("alias")?.optString(0).orEmpty() }
                    .ifBlank { json.optJSONArray("tns")?.optString(0).orEmpty() },
            artistNames = artistNames,
            qualityBadge =
                qualityBadgeOf(privilege ?: json.optJSONObject("privilege")),
            recommendBadge =
                listOf(
                    json.textOrEmpty("reason"),
                    json.textOrEmpty("recommendReason"),
                    json.optJSONObject("recommend")?.textOrEmpty("reason").orEmpty(),
                ).firstOrNull { it.isNotBlank() && it.length <= 14 },
        )
    }

    /** org.json reports a JSON null as the literal text "null"; those fields are absent text. */
    private fun JSONObject.textOrEmpty(key: String): String =
        if (isNull(key)) "" else optString(key)

    private fun parsePlaylistArray(array: JSONArray?): List<NeteasePlaylist> {
        if (array == null) return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                add(parsePlaylist(item))
            }
        }
    }

    internal fun parsePlaylist(json: JSONObject): NeteasePlaylist {
        val creator = json.optJSONObject("creator")
        fun countOrNull(key: String): Long? =
            if (json.has(key) && !json.isNull(key)) json.optLong(key) else null
        return NeteasePlaylist(
            id = json.optLong("id"),
            name = json.optString("name"),
            coverUrl = artwork(
                json.optString("coverImgUrl").ifBlank { json.optString("picUrl") },
                CoverSize,
            ),
            trackCount = json.optInt("trackCount"),
            creatorName = creator?.optString("nickname").orEmpty(),
            description = json.textOrEmpty("description"),
            playCount = json.optLong("playCount"),
            subscribed = json.optBoolean("subscribed"),
            creatorId = creator?.optLong("userId") ?: 0L,
            creatorAvatarUrl = artwork(creator?.optString("avatarUrl"), 200),
            shareCount = countOrNull("shareCount"),
            commentCount = countOrNull("commentCount"),
            subscribedCount = countOrNull("subscribedCount"),
            tags = parseStringArray(json.optJSONArray("tags")),
            specialType = json.optInt("specialType"),
        )
    }

    private fun parseAlbumArray(array: JSONArray?): List<NeteaseAlbum> {
        if (array == null) return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                add(parseAlbum(item))
            }
        }
    }

    private fun parseRadioArray(array: JSONArray?): List<NeteaseRadio> {
        if (array == null) return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                add(
                    NeteaseRadio(
                        id = item.optLong("id"),
                        name = item.optString("name"),
                        coverUrl = artwork(item.optString("picUrl"), CoverSize),
                        description = item.textOrEmpty("desc"),
                        programCount = item.optInt("programCount"),
                        djName = item.optJSONObject("dj")?.optString("nickname").orEmpty(),
                    ),
                )
            }
        }
    }

    private fun parseAlbum(json: JSONObject): NeteaseAlbum {
        val artist = json.optJSONObject("artist")
            ?: json.optJSONArray("artists")?.optJSONObject(0)
        return NeteaseAlbum(
            id = json.optLong("id"),
            name = json.optString("name"),
            coverUrl = artwork(json.optString("picUrl"), CoverSize),
            artistName = artist?.optString("name").orEmpty(),
            artistId = artist?.optLong("id") ?: 0L,
            publishTime = json.optLong("publishTime"),
            trackCount = json.optInt("size").takeIf { it > 0 } ?: json.optInt("trackCount"),
            subscribed = if (json.has("subscribed") && !json.isNull("subscribed")) {
                json.optBoolean("subscribed")
            } else {
                null
            },
            commentCount = if (json.has("commentCount") && !json.isNull("commentCount")) {
                json.optLong("commentCount")
            } else {
                null
            },
            shareCount = if (json.has("shareCount") && !json.isNull("shareCount")) {
                json.optLong("shareCount")
            } else {
                null
            },
        )
    }

    internal fun parseArtistArray(array: JSONArray?): List<NeteaseArtist> {
        if (array == null) return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optLong("id")
                if (id <= 0) continue
                add(
                    NeteaseArtist(
                        id = id,
                        name = item.optString("name"),
                        coverUrl = artwork(artistCoverField(item), CoverSize),
                        albumSize = item.optInt("albumSize"),
                        fansCount = item.optLong("fansCount")
                            .takeIf { it > 0 } ?: item.optLong("followeds"),
                        aliases = parseStringArray(item.optJSONArray("alias"))
                            .ifEmpty { parseStringArray(item.optJSONArray("alia")) },
                        musicSize = item.optInt("musicSize"),
                        followed = if (item.has("followed") && !item.isNull("followed")) {
                            item.optBoolean("followed")
                        } else {
                            null
                        },
                        mvSize = item.optInt("mvSize"),
                    ),
                )
            }
        }
    }

    /** 歌手人物图字段链：cover/avatar/avatarUrl/picUrl/img1v1Url，任一非空即用。 */
    private fun artistCoverField(item: JSONObject): String =
        item.optString("cover")
            .ifBlank { item.optString("avatar") }
            .ifBlank { item.optString("avatarUrl") }
            .ifBlank { item.optString("picUrl") }
            .ifBlank { item.optString("img1v1Url") }

    fun artwork(url: String?, size: Int): String? {
        var raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return null
        if (!raw.startsWith("http")) return null
        // 部分封面仍是 http://p*.music.126.net，明文流量被系统拦截会空白；
        // 图片域支持 https，统一升级。已有 param 的不重复追加（服务端取首个）。
        if (raw.startsWith("http://")) raw = "https://" + raw.removePrefix("http://")
        if (raw.contains("param=")) return raw
        return if (raw.contains('?')) "$raw&param=${size}y$size" else "$raw?param=${size}y$size"
    }

    /** 非方形图（用户背景）：按宽高比取图，不方形裁切。 */
    fun artworkRect(url: String?, width: Int, height: Int): String? {
        var raw = url?.trim().orEmpty()
        if (raw.isEmpty() || !raw.startsWith("http")) return null
        if (raw.startsWith("http://")) raw = "https://" + raw.removePrefix("http://")
        val base = raw.substringBefore("?param=").substringBefore("&param=")
        return if (base.contains('?')) "$base&param=${width}y$height" else "$base?param=${width}y$height"
    }
}
