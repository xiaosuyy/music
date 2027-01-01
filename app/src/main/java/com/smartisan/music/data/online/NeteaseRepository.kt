package com.smartisan.music.data.online

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.smartisan.music.data.search.isSearchableSongDuration
import kotlinx.coroutines.withContext

/**
 * 网易云仓库：会话状态 + 所有接口调用。
 *
 * 全部方法在 IO 线程执行，失败以 [Result] 返回，调用方负责展示错误。
 */
object NeteaseRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var store: NeteaseStore? = null

    private val _session = MutableStateFlow(NeteaseSession())
    val session: StateFlow<NeteaseSession> = _session.asStateFlow()

    private val _likedSongIds = MutableStateFlow<Set<Long>>(emptySet())
    val likedSongIds: StateFlow<Set<Long>> = _likedSongIds.asStateFlow()

    private val _profile = MutableStateFlow<NeteaseProfile?>(null)
    val profile: StateFlow<NeteaseProfile?> = _profile.asStateFlow()

    fun initialize(context: Context) {
        if (store != null) return
        val created = NeteaseStore(context.applicationContext)
        store = created
        scope.launch {
            created.cookie.collect { cookie ->
                if (cookie.isBlank()) {
                    NeteaseHttp.clearCookie()
                } else {
                    NeteaseHttp.replaceCookie(cookie)
                }
                _session.value = NeteaseSession(
                    loggedIn = cookie.isNotBlank(),
                    profile = _profile.value,
                )
                // 启动/登录后主动刷新账号资料，避免侧边栏长期显示旧昵称/旧头像，
                // 与「我的」页拉到的最新详情不一致。失败保留缓存，不打扰用户。
                if (cookie.isNotBlank()) refreshProfile()
            }
        }
        scope.launch {
            created.profile.collect { cached ->
                _profile.value = cached
                _session.value = _session.value.copy(profile = cached)
            }
        }
        scope.launch {
            created.likedSongIds.collect { _likedSongIds.value = it }
        }
    }

    val isLoggedIn: Boolean
        get() = NeteaseHttp.cookie().isNotBlank()

    suspend fun signInWithCookie(cookie: String): Result<NeteaseProfile> = runCatchingIo {
        val normalized = cookie.trim()
        require(normalized.isNotEmpty()) { "登录信息为空" }
        NeteaseHttp.replaceCookie(normalized)
        val fetched = NeteaseApi.account() ?: error("登录信息已失效，请重新登录")
        store?.commitCookie(NeteaseHttp.cookie())
        store?.commitProfile(fetched)
        _profile.value = fetched
        _session.value = NeteaseSession(loggedIn = true, profile = fetched)
        refreshLikedIds()
        fetched
    }

    suspend fun signOut() = withContext(Dispatchers.IO) {
        NeteaseHttp.clearCookie()
        store?.clear()
        _profile.value = null
        _likedSongIds.value = emptySet()
        _session.value = NeteaseSession()
    }

    suspend fun refreshProfile(): NeteaseProfile? = withContext(Dispatchers.IO) {
        runCatching {
            val fetched = NeteaseApi.account() ?: return@runCatching null
            store?.commitProfile(fetched)
            _profile.value = fetched
            _session.value = _session.value.copy(loggedIn = true, profile = fetched)
            fetched
        }.getOrNull()
    }

    private suspend fun refreshLikedIds() {
        runCatching { NeteaseApi.likedSongIds().toSet() }
            .onSuccess { ids ->
                _likedSongIds.value = ids
                store?.commitLikedIds(ids)
            }
    }

    suspend fun recommendSongs(limit: Int = 30): Result<List<NeteaseSong>> =
        runCatchingIo { NeteaseApi.recommendSongs(limit) }

    suspend fun banners(): Result<List<NeteaseBanner>> = runCatchingIo { NeteaseApi.banners() }

    suspend fun personalizedPlaylists(limit: Int = 12): Result<List<NeteasePlaylist>> =
        runCatchingIo { NeteaseApi.personalizedPlaylists(limit) }

    suspend fun newAlbums(): Result<List<NeteaseAlbum>> = runCatchingIo { NeteaseApi.newAlbums() }

    suspend fun topLists(): Result<List<NeteasePlaylist>> = runCatchingIo { NeteaseApi.topLists() }

    suspend fun topArtists(limit: Int = 30): Result<List<NeteaseArtist>> =
        runCatchingIo { NeteaseApi.topArtists(limit) }

    /**
     * [filterShortSongs] 仅搜索页传 true：明确 <1 分钟的单曲过滤不显示
     * （时长未知 0 保留）；整页全被过滤且还有下一页时自动续拉（上限
     * 20 页），避免空白结果。内部匹配类调用保持默认 false 不受影响。
     */
    suspend fun search(
        keyword: String,
        type: NeteaseSearchType,
        limit: Int = 30,
        offset: Int = 0,
        filterShortSongs: Boolean = false,
    ): Result<NeteaseSearchResult> = runCatchingIo {
        if (!filterShortSongs) {
            NeteaseApi.search(keyword, type, limit, offset)
        } else {
            var currentOffset = offset
            var attempts = 0
            var page: NeteaseSearchResult
            do {
                attempts += 1
                page = NeteaseApi.search(keyword, type, limit, currentOffset)
                val kept = page.songs.filter {
                    isSearchableSongDuration(it.durationMs)
                }
                if (kept.isNotEmpty() || page.songs.isEmpty() ||
                    !page.hasMore || attempts >= 20
                ) {
                    page = page.copy(songs = kept)
                    break
                }
                currentOffset += page.songs.size
            } while (true)
            page
        }
    }

    suspend fun songDetail(ids: List<Long>): Result<List<NeteaseSong>> =
        runCatchingIo { NeteaseApi.songDetail(ids) }

    suspend fun lyric(songId: Long): Result<String> = runCatchingIo { NeteaseApi.lyric(songId) }

    suspend fun lyricWithTranslation(songId: Long): Result<Pair<String, String>> =
        runCatchingIo { NeteaseApi.lyricWithTranslation(songId) }

    suspend fun lyricInfo(songId: Long): Result<Triple<String, String, Boolean>> =
        runCatchingIo { NeteaseApi.lyricInfo(songId) }

    suspend fun refreshLikes(): Result<Set<Long>> = runCatchingIo {
        val ids = NeteaseApi.likedSongIds().toSet()
        _likedSongIds.value = ids
        store?.commitLikedIds(ids)
        ids
    }

    suspend fun setSongLiked(songId: Long, liked: Boolean): Result<Boolean> = runCatchingIo {
        val ok = NeteaseApi.setSongLiked(songId, liked)
        if (ok) {
            val updated = if (liked) _likedSongIds.value + songId else _likedSongIds.value - songId
            _likedSongIds.value = updated
            store?.commitLikedIds(updated)
        }
        ok
    }

    /**
     * 用户详情（等级/听歌数/关注粉丝/背景图），失败返回 failure，UI 不显示该行。
     * 成功后同步回全局 session/缓存：侧边栏与「我的」页共用同一份最新
     * 昵称/头像，不再出现一处新、一处旧。
     */
    suspend fun userDetail(): Result<NeteaseProfile> = runCatchingIo {
        val cached = _profile.value ?: error("请先登录网易云账号")
        val fetched = NeteaseApi.userDetail(cached.userId) ?: error("用户详情为空")
        val merged = fetched.copy(
            nickname = fetched.nickname.ifBlank { cached.nickname },
            avatarUrl = fetched.avatarUrl?.takeIf(String::isNotBlank) ?: cached.avatarUrl,
            level = fetched.level ?: cached.level,
            listenSongs = fetched.listenSongs ?: cached.listenSongs,
        )
        store?.commitProfile(merged)
        _profile.value = merged
        _session.value = _session.value.copy(loggedIn = true, profile = merged)
        merged
    }

    /** 更新昵称/签名/性别/生日（省市传现值），成功后刷新资料。 */
    suspend fun updateProfile(
        nickname: String,
        signature: String,
        gender: Int,
        birthday: Long,
    ): Result<NeteaseProfile> = runCatchingIo {
        val cached = _profile.value ?: error("请先登录网易云账号")
        // 省市等未改字段必须传服务端现值，先拉详情防把地区清掉。
        val current = runCatching { NeteaseApi.userDetail(cached.userId) }
            .getOrNull() ?: cached
        NeteaseApi.updateProfile(
            nickname = nickname,
            signature = signature,
            gender = gender,
            birthday = birthday,
            province = current.province ?: 0L,
            city = current.city ?: 0L,
        )
        refreshProfile() ?: current.copy(
            nickname = nickname,
            signature = signature,
            gender = gender,
            birthday = birthday.takeIf { it > 0L },
        )
    }

    suspend fun uploadAvatar(jpeg: ByteArray, width: Int, height: Int): Result<Unit> =
        runCatchingIo {
            NeteaseApi.uploadAvatar(jpeg, width, height)
            refreshProfile()
            Unit
        }

    suspend fun uploadBackground(jpeg: ByteArray, width: Int, height: Int): Result<Unit> =
        runCatchingIo {
            val oldBackground = _profile.value?.backgroundUrl?.substringBefore('?')
            NeteaseApi.uploadBackground(jpeg, width, height)
            // 服务端背景绑定有传播延迟，account 也不一定带 backgroundUrl：
            // 轮询 userDetail 直到背景真正变了并同步 session，我的页实时更新，
            // 不用重进。最多约 6 秒，仍未变也保留最后一次详情。
            var attempt = 0
            while (attempt < 6) {
                val detail = userDetail().getOrNull()
                val now = detail?.backgroundUrl?.substringBefore('?')
                if (!now.isNullOrBlank() && now != oldBackground) break
                attempt++
                if (attempt < 6) kotlinx.coroutines.delay(1000)
            }
            Unit
        }

    suspend fun userPlaylists(): Result<List<NeteasePlaylist>> = runCatchingIo {
        val userId = _profile.value?.userId ?: error("请先登录网易云账号")
        NeteaseApi.userPlaylists(userId)
    }

    suspend fun playlistDetail(playlistId: Long): Result<NeteasePlaylistDetail> =
        runCatchingIo { NeteaseApi.playlistDetail(playlistId) ?: error("歌单不存在") }

    suspend fun createPlaylist(name: String): Result<Long> =
        runCatchingIo { NeteaseApi.createPlaylist(name) ?: error("创建歌单失败") }

    suspend fun deletePlaylist(playlistId: Long): Result<Boolean> =
        runCatchingIo { NeteaseApi.deletePlaylist(playlistId) }

    suspend fun updatePlaylistTracks(
        playlistId: Long,
        songIds: List<Long>,
        add: Boolean,
    ): Result<Boolean> = runCatchingIo {
        NeteaseApi.manipulatePlaylistTracks(playlistId, songIds, add)
    }

    suspend fun artistDetail(artistId: Long): Result<NeteaseArtist> =
        runCatchingIo { NeteaseApi.artistDetail(artistId) ?: error("歌手不存在") }

    suspend fun artistAlbums(artistId: Long, limit: Int = 30, offset: Int = 0): Result<List<NeteaseAlbum>> =
        runCatchingIo { NeteaseApi.artistAlbums(artistId, limit, offset) }

    suspend fun albumDetail(albumId: Long): Result<NeteaseAlbumDetail> =
        runCatchingIo { NeteaseApi.albumDetail(albumId) ?: error("专辑不存在") }

    suspend fun radioRecommend(limit: Int = 12): Result<List<NeteaseRadio>> =
        runCatchingIo { NeteaseApi.radioRecommend(limit) }

    suspend fun djPrograms(radioId: Long, limit: Int = 50): Result<List<NeteaseProgram>> =
        runCatchingIo { NeteaseApi.djPrograms(radioId, limit) }

    suspend fun comments(songId: Long, offset: Int = 0, limit: Int = 20): Result<NeteaseCommentPage> =
        runCatchingIo { NeteaseApi.comments(songId, offset, limit) }

    suspend fun comments(
        resource: NeteaseCommentResource,
        resourceId: Long,
        offset: Int = 0,
        limit: Int = 20,
    ): Result<NeteaseCommentPage> =
        runCatchingIo { NeteaseApi.comments(resource, resourceId, offset, limit) }

    suspend fun floorComments(
        resource: NeteaseCommentResource,
        resourceId: Long,
        parentCommentId: Long,
    ): Result<List<NeteaseComment>> =
        runCatchingIo { NeteaseApi.floorComments(resource, resourceId, parentCommentId) }

    suspend fun postComment(songId: Long, content: String): Result<Boolean> =
        runCatchingIo { NeteaseApi.postComment(songId, content) }

    suspend fun postComment(
        resource: NeteaseCommentResource,
        resourceId: Long,
        content: String,
    ): Result<Boolean> =
        runCatchingIo { NeteaseApi.postComment(resource, resourceId, content) }

    suspend fun likeComment(songId: Long, commentId: Long, like: Boolean): Result<Boolean> =
        runCatchingIo { NeteaseApi.likeComment(songId, commentId, like) }

    suspend fun likeComment(
        resource: NeteaseCommentResource,
        resourceId: Long,
        commentId: Long,
        like: Boolean,
    ): Result<Boolean> =
        runCatchingIo { NeteaseApi.likeComment(resource, resourceId, commentId, like) }

    suspend fun artistHotSongs(artistId: Long): Result<List<NeteaseSong>> =
        runCatchingIo { NeteaseApi.artistHotSongs(artistId) }

    suspend fun artistSongs(
        artistId: Long,
        limit: Int = 50,
        offset: Int = 0,
    ): Result<NeteaseArtistSongPage> =
        runCatchingIo { NeteaseApi.artistSongs(artistId, limit, offset) }

    suspend fun setArtistFollowed(artistId: Long, followed: Boolean): Result<Boolean> =
        runCatchingIo { NeteaseApi.setArtistFollowed(artistId, followed) }

    suspend fun followedArtistIds(): Result<Set<Long>> =
        runCatchingIo { NeteaseApi.followedArtistIds() }

    suspend fun setPlaylistSubscribed(playlistId: Long, subscribed: Boolean): Result<Boolean> =
        runCatchingIo { NeteaseApi.setPlaylistSubscribed(playlistId, subscribed) }

    suspend fun setAlbumSubscribed(albumId: Long, subscribed: Boolean): Result<Boolean> =
        runCatchingIo { NeteaseApi.setAlbumSubscribed(albumId, subscribed) }

    suspend fun similarArtists(artistId: Long): Result<List<NeteaseArtist>> =
        runCatchingIo { NeteaseApi.similarArtists(artistId) }

    suspend fun artistMvs(artistId: Long, limit: Int = 20): Result<List<NeteaseMv>> =
        runCatchingIo { NeteaseApi.artistMvs(artistId, limit) }

    suspend fun intelligenceSongs(
        playlistId: Long,
        startMusicId: Long,
        count: Int = 30,
    ): Result<List<NeteaseSong>> =
        runCatchingIo { NeteaseApi.intelligenceSongs(playlistId, startMusicId, count) }

    suspend fun mvPlayUrl(mvId: Long): Result<String> =
        runCatchingIo { NeteaseApi.mvPlayUrl(mvId) }

    suspend fun fmSongs(): Result<List<NeteaseSong>> = runCatchingIo { NeteaseApi.fmSongs() }

    suspend fun renamePlaylist(playlistId: Long, name: String): Result<Boolean> =
        runCatchingIo { NeteaseApi.renamePlaylist(playlistId, name) }

    /** 我的音乐网盘一页（limit/offset 真实翻页）。 */
    suspend fun cloudList(limit: Int = 100, offset: Int = 0): Result<NeteaseCloudPage> =
        runCatchingIo { NeteaseApi.cloudList(limit, offset) }

    /** 最近播放歌曲（账号播放记录）。 */
    suspend fun recentSongs(limit: Int = 100): Result<List<NeteaseSong>> =
        runCatchingIo { NeteaseApi.recentSongs(limit) }

    /**
     * 播放上报到网易云听歌记录：登录时才报，失败静默（不弹错、不影响播放）。
     * 本地历史由 PlayHistoryStore 单独持久化，未登录只存本地。
     */
    fun reportPlay(songId: Long, sourceId: Long, playedSeconds: Long) {
        if (songId <= 0L || !isLoggedIn) return
        scope.launch {
            runCatching { NeteaseApi.scrobble(songId, sourceId, playedSeconds) }
        }
    }

    suspend fun hotSearchWords(): Result<List<NeteaseHotWord>> =
        runCatchingIo { NeteaseApi.hotSearchWords() }

    suspend fun searchSuggest(keyword: String): Result<NeteaseSearchResult> =
        runCatchingIo {
            val result = NeteaseApi.searchSuggest(keyword)
            result.copy(
                songs = result.songs.filter {
                    isSearchableSongDuration(it.durationMs)
                },
            )
        }

    suspend fun dailySignin(): Result<NeteaseDailySigninResult> =
        runCatchingIo { NeteaseApi.dailySignin() }

    /** 听歌排行：weekly=true 最近一周，false 全部。 */
    suspend fun userRecord(weekly: Boolean): Result<List<NeteaseRecordEntry>> =
        runCatchingIo {
            val userId = _profile.value?.userId ?: error("请先登录网易云账号")
            NeteaseApi.userRecord(userId, weekly)
        }

    /**
     * 导入外部歌单：解析粘贴的歌单链接/ID，读源歌单详情后新建同名自建歌单
     * 并分批加入全部歌曲，最后回读新歌单核实实际首数。任一步失败以
     * Result.failure 返回；已创建但部分加入时 importedCount < sourceCount。
     */
    suspend fun importPlaylistFromText(text: String): Result<NeteaseImportedPlaylist> =
        runCatchingIo {
            val sourceId = NeteaseApi.parsePlaylistIdFromText(text)
                ?: error("无法识别歌单链接，请粘贴完整的网易云歌单链接或歌单ID（短链接请先打开复制完整链接）")
            val detail = NeteaseApi.playlistDetail(sourceId)
                ?: error("歌单不存在或无法访问")
            val songs = detail.songs
            if (songs.isEmpty()) error("这个歌单没有可导入的歌曲")
            val name = detail.playlist.name.ifBlank { "导入的歌单" }
            val newId = NeteaseApi.createPlaylist(name) ?: error("创建歌单失败")
            var accepted = 0
            songs.map { it.id }.chunked(500).forEach { chunk ->
                if (NeteaseApi.manipulatePlaylistTracks(newId, chunk, add = true)) {
                    accepted += chunk.size
                } else {
                    // 整批被拒（常见于含下架/重复歌曲）时逐首重试，能加多少加多少，
                    // 最终以回读核实的首数为准如实提示。
                    chunk.forEach { songId ->
                        if (NeteaseApi.manipulatePlaylistTracks(
                                newId,
                                listOf(songId),
                                add = true,
                            )
                        ) {
                            accepted += 1
                        }
                    }
                }
            }
            val verified = runCatching {
                NeteaseApi.playlistDetail(newId)?.songs?.size
            }.getOrNull()
            NeteaseImportedPlaylist(
                playlistId = newId,
                name = name,
                sourceCount = songs.size,
                importedCount = verified ?: accepted,
            )
        }

    /**
     * 文字/图片/本地文件导入：每行「歌名 - 歌手」逐行搜索匹配，
     * 匹配上的新建歌单加入；sourceCount 为总行数，importedCount 为
     * 回读核实首数，未匹配行如实计入差额。
     */
    suspend fun importPlaylistFromSongLines(
        name: String,
        lines: List<String>,
    ): Result<NeteaseImportedPlaylist> = runCatchingIo {
        val cleaned = lines.map { it.trim() }
            .filter { it.isNotBlank() }
            .take(200)
        if (cleaned.isEmpty()) error("没有可导入的歌曲文字")
        val matchedIds = mutableListOf<Long>()
        cleaned.forEach { line ->
            val keyword = line.replace(Regex("^\\d+[.、)）]\\s*"), "")
            val candidates = runCatching {
                NeteaseApi.search(keyword, NeteaseSearchType.Song, 10, 0).songs
            }.getOrDefault(emptyList())
            val best = candidates.maxByOrNull { song -> matchScore(keyword, song) }
            if (best != null && matchScore(keyword, best) > 0 && best.id !in matchedIds) {
                matchedIds += best.id
            }
        }
        if (matchedIds.isEmpty()) error("没有匹配到歌曲，请检查歌名/歌手写法")
        val playlistName = name.ifBlank { "导入的歌单" }
        val newId = NeteaseApi.createPlaylist(playlistName) ?: error("创建歌单失败")
        var accepted = 0
        matchedIds.chunked(500).forEach { chunk ->
            if (NeteaseApi.manipulatePlaylistTracks(newId, chunk, add = true)) {
                accepted += chunk.size
            } else {
                chunk.forEach { songId ->
                    if (NeteaseApi.manipulatePlaylistTracks(newId, listOf(songId), add = true)) {
                        accepted += 1
                    }
                }
            }
        }
        val verified = runCatching {
            NeteaseApi.playlistDetail(newId)?.songs?.size
        }.getOrNull()
        NeteaseImportedPlaylist(
            playlistId = newId,
            name = playlistName,
            sourceCount = cleaned.size,
            importedCount = verified ?: accepted,
        )
    }

    private fun matchScore(line: String, song: NeteaseSong): Int {
        fun normalize(text: String): String =
            text.lowercase().replace(Regex("[\\s\\p{Punct}]+"), "")
        val normalizedLine = normalize(line)
        val title = normalize(song.name)
        val artist = normalize(song.artistText)
        var score = 0
        if (title.isNotBlank() && normalizedLine.contains(title)) score += 2
        if (artist.isNotBlank() && normalizedLine.contains(artist)) score += 2
        if (score == 0 && title.isNotBlank() && title.contains(normalizedLine)) score += 1
        return score
    }

    suspend fun userFollows(offset: Int = 0): Result<List<NeteaseUserSummary>> =
        runCatchingIo {
            val userId = _profile.value?.userId ?: error("请先登录网易云账号")
            NeteaseApi.userFollows(userId, offset = offset)
        }

    suspend fun userFolloweds(offset: Int = 0): Result<List<NeteaseUserSummary>> =
        runCatchingIo {
            val userId = _profile.value?.userId ?: error("请先登录网易云账号")
            NeteaseApi.userFolloweds(userId, offset = offset)
        }

    suspend fun similarSongs(songId: Long): Result<List<NeteaseSong>> =
        runCatchingIo { NeteaseApi.similarSongs(songId) }

    suspend fun similarPlaylists(songId: Long): Result<List<NeteasePlaylist>> =
        runCatchingIo { NeteaseApi.similarPlaylists(songId) }

    suspend fun playlistsByCategory(
        category: String,
        offset: Int = 0,
    ): Result<List<NeteasePlaylist>> =
        runCatchingIo { NeteaseApi.playlistsByCategory(category, offset = offset) }

    suspend fun radioCategories(): Result<List<NeteaseRadioCategory>> =
        runCatchingIo { NeteaseApi.radioCategories() }

    suspend fun radiosByCategory(categoryId: Long): Result<List<NeteaseRadio>> =
        runCatchingIo { NeteaseApi.radiosByCategory(categoryId) }

    suspend fun newSongs(): Result<List<NeteaseSong>> =
        runCatchingIo { NeteaseApi.newSongs() }

    suspend fun topMvs(): Result<List<NeteaseMv>> =
        runCatchingIo { NeteaseApi.topMvs() }

    /** 当前账号 uid（关注/粉丝页用）。 */
    val currentUserId: Long
        get() = _profile.value?.userId ?: 0L

    private suspend fun <T> runCatchingIo(block: suspend () -> T): Result<T> =
        withContext(Dispatchers.IO) {
            runCatching { block() }
                .onFailure { error ->
                    android.util.Log.e("NeteaseRepo", "request failed: " + error.javaClass.name + " / " + error.message, error)
                }
        }
}
