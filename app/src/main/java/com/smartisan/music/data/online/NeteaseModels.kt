package com.smartisan.music.data.online

/** 在线歌曲。durationMs 为毫秒，coverUrl 已带 `?param=` 缩放参数。 */
data class NeteaseSong(
    val id: Long,
    val name: String,
    val artistText: String,
    val artistIds: List<Long> = emptyList(),
    val albumId: Long = 0L,
    val albumName: String = "",
    val coverUrl: String? = null,
    val durationMs: Long = 0L,
    val fee: Int = 0,
    val noCopyright: Boolean = false,
    /** 别名/译名（alia/tns 首项），歌曲行灰色括号副标题；无则空。 */
    val alias: String = "",
    /** 歌手名列表（与 artistIds 对应），更多弹层逐个列歌手入口。 */
    val artistNames: List<String> = emptyList(),
    /**
     * 音质徽标文案（超清母带/Hi-Res/无损），只来自 privilege 的
     * maxBrLevel/playMaxBrLevel 真实字段；字段缺失或档位低时为 null 不显示。
     */
    val qualityBadge: String? = null,
    /** 推荐徽标（超N%人收藏/NO.N热歌榜等），只来自接口 reason 真实字段。 */
    val recommendBadge: String? = null,
)

data class NeteasePlaylist(
    val id: Long,
    val name: String,
    val coverUrl: String? = null,
    val trackCount: Int = 0,
    val creatorName: String = "",
    val description: String = "",
    val playCount: Long = 0L,
    val subscribed: Boolean = false,
    val creatorId: Long = 0L,
    val creatorAvatarUrl: String? = null,
    /** 以下计数响应缺失时为 null，UI 只显示文字不编数字。 */
    val shareCount: Long? = null,
    val commentCount: Long? = null,
    val subscribedCount: Long? = null,
    val tags: List<String> = emptyList(),
    val specialType: Int = 0,
)

data class NeteasePlaylistDetail(
    val playlist: NeteasePlaylist,
    val songs: List<NeteaseSong>,
)

data class NeteaseArtist(
    val id: Long,
    val name: String,
    val coverUrl: String? = null,
    val albumSize: Int = 0,
    val fansCount: Long = 0L,
    val briefDescription: String = "",
    val aliases: List<String> = emptyList(),
    val musicSize: Int = 0,
    /** null 表示响应未给出关注状态，需用收藏歌手列表判定。 */
    val followed: Boolean? = null,
    val mvSize: Int = 0,
)

data class NeteaseMv(
    val id: Long,
    val name: String,
    val coverUrl: String? = null,
    val durationMs: Long = 0L,
    val playCount: Long = 0L,
    val artistName: String = "",
)

data class NeteaseAlbum(
    val id: Long,
    val name: String,
    val coverUrl: String? = null,
    val artistName: String = "",
    val artistId: Long = 0L,
    val publishTime: Long = 0L,
    val trackCount: Int = 0,
    val subscribed: Boolean? = null,
    val commentCount: Long? = null,
    val shareCount: Long? = null,
)

data class NeteaseAlbumDetail(
    val album: NeteaseAlbum,
    val description: String = "",
    val songs: List<NeteaseSong> = emptyList(),
)

data class NeteaseBanner(
    val id: Long,
    val imageUrl: String,
    val title: String,
    val targetId: Long = 0L,
    val targetType: Int = 0,
)

/** 播客（电台）与单集节目。 */
data class NeteaseRadio(
    val id: Long,
    val name: String,
    val coverUrl: String? = null,
    val description: String = "",
    val programCount: Int = 0,
    val djName: String = "",
)

data class NeteaseProgram(
    val id: Long,
    val name: String,
    val coverUrl: String? = null,
    val durationMs: Long = 0L,
    val radioId: Long = 0L,
    val radioName: String = "",
    val djName: String = "",
    val mainSongId: Long = 0L,
)

data class NeteaseProfile(
    val userId: Long,
    val nickname: String,
    val avatarUrl: String? = null,
    val signature: String = "",
    val vipType: Int = 0,
    /** 以下来自 account profile / user detail 真实字段，缺失为 null，UI 不显示。 */
    val backgroundUrl: String? = null,
    val follows: Long? = null,
    val followeds: Long? = null,
    val level: Int? = null,
    val listenSongs: Long? = null,
    /** 资料页真实字段：性别 1男/2女/0保密，生日/创建毫秒，省市代码。 */
    val gender: Int? = null,
    val birthday: Long? = null,
    val province: Long? = null,
    val city: Long? = null,
    val createTime: Long? = null,
    val ipLocation: String? = null,
)

data class NeteaseSession(
    val loggedIn: Boolean = false,
    val profile: NeteaseProfile? = null,
)

/** 歌曲评论。time 为毫秒时间戳；回复某条评论时 repliedNickname / repliedContent 有值。 */
data class NeteaseComment(
    val id: Long,
    val userId: Long = 0L,
    val nickname: String = "",
    val avatarUrl: String? = null,
    val content: String = "",
    val time: Long = 0L,
    val likedCount: Int = 0,
    val liked: Boolean = false,
    val repliedNickname: String? = null,
    val repliedContent: String? = null,
    val replyCount: Int = 0,
)

data class NeteaseArtistSongPage(
    val songs: List<NeteaseSong> = emptyList(),
    val total: Int = 0,
    val hasMore: Boolean = false,
)

data class NeteaseCommentPage(
    val hot: List<NeteaseComment> = emptyList(),
    val comments: List<NeteaseComment> = emptyList(),
    val total: Int = 0,
    val hasMore: Boolean = false,
)

/** 搜索类型，与网易云 `type` 参数一致。 */
enum class NeteaseSearchType(val value: Int) {
    Song(1),
    Album(10),
    Artist(100),
    Playlist(1000),
    Radio(1009),
    Mv(1004),
}

data class NeteaseSearchResult(
    val songs: List<NeteaseSong> = emptyList(),
    val artists: List<NeteaseArtist> = emptyList(),
    val albums: List<NeteaseAlbum> = emptyList(),
    val playlists: List<NeteasePlaylist> = emptyList(),
    val radios: List<NeteaseRadio> = emptyList(),
    val mvs: List<NeteaseMv> = emptyList(),
    val hasMore: Boolean = false,
)

/** 评论资源类型：threadId 前缀取自开源 module/comment.js 的 resourceTypeMap。 */
enum class NeteaseCommentResource(val threadPrefix: String, val typeValue: Int) {
    Song("R_SO_4_", 0),
    Playlist("A_PL_0_", 2),
    Album("R_AL_3_", 3),
}

/**
 * 我的音乐网盘一条：song 来自 data[].simpleSong，fileSize/bitrate/addTime
 * 来自条目本身真实字段，缺失为 0，UI 不显示对应信息。
 */
data class NeteaseCloudItem(
    val song: NeteaseSong,
    val fileName: String = "",
    val fileSize: Long = 0L,
    val bitrate: Long = 0L,
    val addTime: Long = 0L,
)

/** 网盘一页：count/size/maxSize 为容量真实字段，缺失为 null 不显示容量行。 */
data class NeteaseCloudPage(
    val items: List<NeteaseCloudItem> = emptyList(),
    val count: Long? = null,
    val usedSize: Long? = null,
    val maxSize: Long? = null,
    val hasMore: Boolean = false,
)

/** song/url/v1 解析结果。freeTrialInfo 非空 = 试听片段，不算成功。 */
data class NeteaseSongUrl(
    val url: String?,
    val bitrate: Long = 0L,
    val type: String = "",
    val level: String = "",
    /** 服务端给的 URL 有效秒数（expi）。 */
    val expiSeconds: Long = 0L,
    val isTrial: Boolean = false,
    val code: Int = 0,
)

/** 关注/粉丝列表一条（真实字段，缺失为空）。 */
data class NeteaseUserSummary(
    val userId: Long,
    val nickname: String,
    val avatarUrl: String? = null,
    val signature: String = "",
    val followed: Boolean = false,
)

/** 热搜词（searchWord/score/content 真实字段）。 */
data class NeteaseHotWord(
    val word: String,
    val score: Long = 0L,
    val content: String = "",
    /** 接口真实徽标类型与图标地址（爆/热等由服务端图标呈现，不本地编造）。 */
    val iconType: Int = 0,
    val iconUrl: String = "",
)

/** 电台分类（id/name 真实字段）。 */
data class NeteaseRadioCategory(
    val id: Long,
    val name: String,
)

/** 听歌排行一条：song + playCount/score 均来自 play/record 响应真实字段。 */
data class NeteaseRecordEntry(
    val song: NeteaseSong,
    val playCount: Int = 0,
    val score: Int = 0,
)

/**
 * 每日签到结果：code=200 为本次签到成功，code=-2 为今天已签到，
 * 两者都应把按钮置为「已签到」；其余 code 以异常返回保持可重试。
 */
data class NeteaseDailySigninResult(
    val message: String,
    val alreadySigned: Boolean = false,
    val point: Int = 0,
)

/**
 * 导入外部歌单结果：sourceCount 为源歌单歌曲数，importedCount 为导入后
 * 回读新歌单详情核实的实际首数（回读失败时为接口接受的尝试数），
 * 两者不一致时 UI 如实提示部分导入。
 */
data class NeteaseImportedPlaylist(
    val playlistId: Long,
    val name: String,
    val sourceCount: Int,
    val importedCount: Int,
)
