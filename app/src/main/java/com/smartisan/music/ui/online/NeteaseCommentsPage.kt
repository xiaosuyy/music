package com.smartisan.music.ui.online

import androidx.compose.ui.graphics.Color

import com.smartisan.music.ui.theme.LocalMusicColors

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.data.online.NeteaseComment
import com.smartisan.music.data.online.NeteaseCommentResource
import com.smartisan.music.data.online.NeteaseRepository
import com.smartisan.music.ui.components.collectSmartisanPressedAsState
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.components.smartisanPainterBackground
import com.smartisan.music.ui.components.smartisanStateColor
import com.smartisan.music.ui.components.smartisanTextSize
import com.smartisan.music.ui.library.libraryTexture
import kotlinx.coroutines.launch

/** 歌曲评论页（兼容旧调用）。 */
@Composable
internal fun OnlineCommentsPage(
    songId: Long,
    songTitle: String,
    artistText: String,
    coverUrl: String? = null,
) {
    OnlineResourceCommentsPage(
        resource = NeteaseCommentResource.Song,
        resourceId = songId,
        title = songTitle,
        subtitle = artistText,
        coverUrl = coverUrl,
    )
}

/**
 * 评论页：热门评论 + 最新评论，可点赞、分页加载与发布新评论。
 * 歌曲/歌单/专辑共用，thread 前缀由 [NeteaseCommentResource] 决定
 * （歌单 A_PL_0_，取自开源 module/comment_playlist.js）。
 */
@Composable
internal fun OnlineResourceCommentsPage(
    resource: NeteaseCommentResource,
    resourceId: Long,
    title: String,
    subtitle: String,
    coverUrl: String? = null,
) {
    val songId = resourceId
    val songTitle = title
    val artistText = subtitle
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var hot by remember(resource, songId) { mutableStateOf<List<NeteaseComment>>(emptyList()) }
    var comments by remember(resource, songId) { mutableStateOf<List<NeteaseComment>>(emptyList()) }
    var total by remember(resource, songId) { mutableStateOf(0) }
    var hasMore by remember(resource, songId) { mutableStateOf(false) }
    var loading by remember(resource, songId) { mutableStateOf(true) }
    var loadingMore by remember(resource, songId) { mutableStateOf(false) }
    var error by remember(resource, songId) { mutableStateOf<String?>(null) }
    var reloadKey by remember(resource, songId) { mutableStateOf(0) }
    var draft by remember(resource, songId) { mutableStateOf("") }
    var sending by remember(resource, songId) { mutableStateOf(false) }
    var sortTab by remember(resource, songId) { mutableStateOf(0) } // 0推荐 1最热 2最新
    var expandedId by remember(resource, songId) { mutableStateOf<Long?>(null) }
    var floorReplies by remember(resource, songId) { mutableStateOf<Map<Long, List<NeteaseComment>>>(emptyMap()) }
    var floorLoadingId by remember(resource, songId) { mutableStateOf<Long?>(null) }

    LaunchedEffect(resource, songId, reloadKey) {
        loading = true
        error = null
        NeteaseRepository
            .comments(resource, songId, 0, 20)
            .onSuccess {
                hot = it.hot
                comments = it.comments
                total = it.total
                hasMore = it.hasMore
            }
            .onFailure { error = it.message ?: "评论加载失败" }
        loading = false
    }

    fun loadMore() {
        if (loadingMore || !hasMore) return
        loadingMore = true
        scope.launch {
            NeteaseRepository
                .comments(resource, songId, comments.size, 20)
                .onSuccess { page ->
                    comments = comments + page.comments
                    total = if (page.total > 0) page.total else total
                    hasMore = page.hasMore
                }
                .onFailure { showOnlineToast(context, it.message ?: "加载更多评论失败") }
            loadingMore = false
        }
    }

    fun toggleLike(comment: NeteaseComment) {
        val target = !comment.liked
        scope.launch {
            NeteaseRepository
                .likeComment(resource, songId, comment.id, target)
                .onSuccess {
                    val transform: (NeteaseComment) -> NeteaseComment = { item ->
                        if (item.id != comment.id) {
                            item
                        } else {
                            item.copy(
                                liked = target,
                                likedCount =
                                    (item.likedCount + if (target) 1 else -1).coerceAtLeast(0),
                            )
                        }
                    }
                    hot = hot.map(transform)
                    comments = comments.map(transform)
                }
                .onFailure { showOnlineToast(context, it.message ?: "点赞失败") }
        }
    }

    fun toggleExpand(comment: NeteaseComment) {
        if (expandedId == comment.id) { expandedId = null; return }
        expandedId = comment.id
        if (floorReplies.containsKey(comment.id) || floorLoadingId == comment.id) return
        floorLoadingId = comment.id
        scope.launch {
            NeteaseRepository.floorComments(resource, songId, comment.id)
                .onSuccess { floorReplies = floorReplies + (comment.id to it) }
                .onFailure {
                    floorReplies = floorReplies + (comment.id to emptyList())
                    showOnlineToast(context, it.message ?: "回复加载失败")
                }
            floorLoadingId = null
        }
    }

    fun send() {
        val content = draft.trim()
        if (content.isEmpty() || sending) return
        sending = true
        scope.launch {
            NeteaseRepository
                .postComment(resource, songId, content)
                .onSuccess {
                    draft = ""
                    showOnlineToast(context, "评论已发布")
                    reloadKey += 1
                }
                .onFailure { showOnlineToast(context, it.message ?: "评论发送失败") }
            sending = false
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            item(key = "song") {
                Row(
                    Modifier.fillMaxWidth()
                        .background(LocalMusicColors.current.surfaceCard)
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(48.dp).clip(androidx.compose.foundation.shape.CircleShape)
                        .background(Color(0xFF141416)), contentAlignment = Alignment.Center) {
                        if (!coverUrl.isNullOrBlank()) {
                            NeteaseCover(url = coverUrl, modifier = Modifier.size(38.dp), cornerRadius = 19.dp)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    OnlineText(
                        text = if (artistText.isBlank()) songTitle else songTitle + " - " + artistText,
                        size = 15, maxLines = 1,
                    )
                }
                Box(Modifier.fillMaxWidth().height(8.dp).background(LocalMusicColors.current.pageBackground))
                Row(
                    Modifier.fillMaxWidth().background(LocalMusicColors.current.surfaceCard)
                        .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OnlineText(text = "评论(" + total + ")", size = 16, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    listOf("推荐", "最热", "最新").forEachIndexed { index, label ->
                        if (index > 0) Spacer(Modifier.width(18.dp))
                        OnlineText(
                            text = label, size = 14,
                            weight = if (sortTab == index) FontWeight.Bold else FontWeight.Normal,
                            color = if (sortTab == index) LocalMusicColors.current.textPrimary else LocalMusicColors.current.textTertiary,
                            modifier = Modifier.clickable(remember { MutableInteractionSource() }, null, onClick = smartisanClick { sortTab = index }).padding(vertical = 4.dp),
                        )
                    }
                }
            }
            when {
                loading && hot.isEmpty() && comments.isEmpty() ->
                    item(key = "loading") { OnlineStatusMessage(text = "正在加载评论…") }
                error != null ->
                    item(key = "error") {
                        OnlineStatusMessage(
                            text = error!!,
                            actionLabel = "重试",
                            onAction = { reloadKey += 1 },
                        )
                    }
                hot.isEmpty() && comments.isEmpty() ->
                    item(key = "empty") { OnlineStatusMessage(text = "还没有评论，快来抢沙发") }
                else -> {
                    val shown = when (sortTab) {
                        1 -> (hot + comments).distinctBy { it.id }.sortedByDescending { it.likedCount }
                        2 -> comments.sortedByDescending { it.time }
                        else -> (hot + comments).distinctBy { it.id }
                    }
                    items((shown).distinctBy { it.id }, key = { it.id }) { comment ->
                        CommentRow(
                            comment = comment,
                            expanded = expandedId == comment.id,
                            replies = floorReplies[comment.id],
                            repliesLoading = floorLoadingId == comment.id,
                            onLike = { toggleLike(comment) },
                            onToggleExpand = { toggleExpand(comment) },
                        )
                    }
                    if (hasMore && sortTab != 1) {
                        item(key = "more") {
                            Box(
                                Modifier.fillMaxWidth()
                                    .clickable(remember { MutableInteractionSource() }, null, onClick = smartisanClick { loadMore() })
                                    .padding(vertical = 14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                OnlineText(text = if (loadingMore) "正在加载…" else "加载更多评论", size = 13, color = LocalMusicColors.current.panelActionText)
                            }
                        }
                    } else if (shown.isNotEmpty()) {
                        item(key = "end") {
                            Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                                OnlineText(text = "没有更多评论了", size = 12, color = LocalMusicColors.current.textDisabledGray)
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
        OnlineDivider()
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(LocalMusicColors.current.surfaceCard)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(LocalMusicColors.current.surfaceRaised),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f).padding(start = 12.dp, end = 4.dp)) {
                    if (draft.isEmpty()) {
                        OnlineText(
                            text = "随乐而起，有爱评论",
                            size = 14,
                            color = LocalMusicColors.current.textPlaceholder,
                        )
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it.take(140) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        textStyle =
                            TextStyle(
                                color = LocalMusicColors.current.editorTextColor,
                                fontSize = 15.sp,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                        cursorBrush = SolidColor(LocalMusicColors.current.editorTextColor),
                    )
                }
                if (draft.isNotEmpty()) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = smartisanClick { draft = "" },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            rememberSmartisanDrawablePainter(R.drawable.quick_icon_delete),
                            contentDescription = "清空",
                            modifier = Modifier.size(22.dp),
                            contentScale = ContentScale.Inside,
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            CommentSendButton(enabled = draft.isNotBlank() && !sending) { send() }
        }
    }
}

/** 发送按钮：原版小号红胶囊（与「播放列表 / 随机播放」同一套底图与文字色）。 */
@Composable
private fun CommentSendButton(enabled: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectSmartisanPressedAsState()
    Box(
        Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(
                if (enabled) Color(0xFFE5484D)
                else LocalMusicColors.current.surfaceRaised
            )
            .clickable(
                interaction,
                null,
                enabled = enabled,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        OnlineText(
            text = "发送",
            modifier = Modifier.padding(bottom = .67.dp),
            color =
                if (enabled) Color.White else LocalMusicColors.current.textTertiary,
            size = 13,
            weight = FontWeight.Bold,
        )
    }
}

@Composable
private fun CommentRow(
    comment: NeteaseComment,
    expanded: Boolean = false,
    replies: List<NeteaseComment>? = null,
    repliesLoading: Boolean = false,
    onLike: () -> Unit,
    onToggleExpand: () -> Unit = {},
) {
    Column(Modifier.fillMaxWidth().background(LocalMusicColors.current.surfaceCard)
        .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            NeteaseCover(url = comment.avatarUrl, modifier = Modifier.size(40.dp), cornerRadius = 20.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        OnlineText(text = comment.nickname.ifBlank { "网易云用户" }, size = 14, weight = FontWeight.Medium, maxLines = 1)
                        OnlineText(text = formatCommentDate(comment.time), size = 11, color = LocalMusicColors.current.textTertiary)
                    }
                    Row(
                        Modifier.clickable(remember { MutableInteractionSource() }, null, onClick = smartisanClick(onLike)).padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (comment.likedCount > 0) {
                            OnlineText(text = comment.likedCount.toString(), size = 12,
                                color = if (comment.liked) LocalMusicColors.current.playingRed else LocalMusicColors.current.textTertiary)
                            Spacer(Modifier.width(4.dp))
                        }
                        OnlineText(text = "♡", size = 18,
                            color = if (comment.liked) LocalMusicColors.current.playingRed else LocalMusicColors.current.textTertiary)
                    }
                }
                Spacer(Modifier.height(8.dp))
                OnlineText(text = comment.content, size = 15, maxLines = 60)
                if (comment.replyCount > 0) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable(remember { MutableInteractionSource() }, null, onClick = smartisanClick(onToggleExpand)).padding(vertical = 2.dp)) {
                        Box(Modifier.width(28.dp).height(0.5.dp).background(LocalMusicColors.current.dividerSoft))
                        Spacer(Modifier.width(8.dp))
                        OnlineText(
                            text = if (expanded) "收起回复" else "展开" + comment.replyCount + "条回复⌄",
                            size = 13, color = Color(0xFF5B7FA6),
                        )
                    }
                }
                if (expanded) {
                    when {
                        repliesLoading -> OnlineText(text = "正在加载回复…", size = 13, color = LocalMusicColors.current.textTertiary, modifier = Modifier.padding(top = 8.dp))
                        replies.isNullOrEmpty() -> OnlineText(text = "暂无回复", size = 13, color = LocalMusicColors.current.textTertiary, modifier = Modifier.padding(top = 8.dp))
                        else -> replies.forEach { reply ->
                            Spacer(Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.Top) {
                                NeteaseCover(url = reply.avatarUrl, modifier = Modifier.size(28.dp), cornerRadius = 14.dp)
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    OnlineText(text = reply.nickname.ifBlank { "网易云用户" } + "  " + formatCommentDate(reply.time), size = 12, color = LocalMusicColors.current.textTertiary, maxLines = 1)
                                    Spacer(Modifier.height(3.dp))
                                    OnlineText(text = reply.content, size = 14, maxLines = 30)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatCommentDate(timeMs: Long): String {
    if (timeMs <= 0L) return ""
    return java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA).format(java.util.Date(timeMs))
}

private fun formatCommentTime(timeMs: Long): String {
    if (timeMs <= 0L) return ""
    val now = System.currentTimeMillis()
    val diff = now - timeMs
    if (diff < 0L) return ""
    val minute = 60_000L
    val hour = 60 * minute
    val day = 24 * hour
    if (diff < minute) return "刚刚"
    if (diff < hour) return (diff / minute).toString() + "分钟前"
    if (diff < day) return (diff / hour).toString() + "小时前"
    val then = java.util.Calendar.getInstance().apply { timeInMillis = timeMs }
    val current = java.util.Calendar.getInstance()
    val sameYear = then.get(java.util.Calendar.YEAR) == current.get(java.util.Calendar.YEAR)
    val format = java.text.SimpleDateFormat(if (sameYear) "M月d日" else "yyyy年M月d日", java.util.Locale.CHINA)
    return format.format(java.util.Date(timeMs))
}
