package com.smartisan.music.ui.online

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.smartisan.music.data.online.NeteaseRepository
import com.smartisan.music.playback.LocalPlaybackController
import com.smartisan.music.ui.components.smartisanClick
import kotlinx.coroutines.delay

/**
 * 应用内 MV 播放页：ExoPlayer + SurfaceView，不跳浏览器。
 * 打开时暂停音乐播放；全屏切横屏，返回恢复竖屏并释放播放器。
 * 取不到地址明说原因 + 重试。
 */
@Composable
internal fun MvPlayerPage(
    mvId: Long,
    title: String,
    artistName: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val musicController = LocalPlaybackController.current
    var reloadKey by remember(mvId) { mutableStateOf(0) }
    var error by remember(mvId) { mutableStateOf<String?>(null) }
    var url by remember(mvId) { mutableStateOf<String?>(null) }
    var playing by remember(mvId) { mutableStateOf(false) }
    var positionMs by remember(mvId) { mutableLongStateOf(0L) }
    var durationMs by remember(mvId) { mutableLongStateOf(0L) }
    var fullscreen by remember(mvId) { mutableStateOf(false) }

    val player = remember(mvId) { ExoPlayer.Builder(context).build() }
    DisposableEffect(mvId) {
        musicController?.pause()
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onPlayerError(e: PlaybackException) {
                error = "MV 播放失败：" + (e.message ?: "未知错误")
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
            (context as? Activity)?.requestedOrientation =
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    LaunchedEffect(mvId, reloadKey) {
        error = null
        url = null
        NeteaseRepository.mvPlayUrl(mvId)
            .onSuccess { playUrl ->
                url = playUrl
                player.setMediaItem(MediaItem.fromUri(playUrl))
                player.prepare()
                player.play()
            }
            .onFailure { error = it.message ?: "取不到 MV 播放地址" }
    }
    LaunchedEffect(mvId) {
        while (true) {
            positionMs = player.currentPosition.coerceAtLeast(0L)
            durationMs = player.duration.coerceAtLeast(0L)
            delay(500L)
        }
    }
    BackHandler {
        if (fullscreen) {
            fullscreen = false
            (context as? Activity)?.requestedOrientation =
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } else {
            onBack()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .then(if (fullscreen) Modifier else Modifier.statusBarsPadding()),
    ) {
        if (!fullscreen) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MvTextButton("‹ 返回") { onBack() }
                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    BasicText(
                        title,
                        style = TextStyle(
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (artistName.isNotBlank()) {
                        BasicText(
                            artistName,
                            style = TextStyle(
                                color = Color.White.copy(alpha = 0.6f),
                                fontSize = 12.sp,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .then(
                    if (fullscreen) Modifier.weight(1f)
                    else Modifier.aspectRatio(16f / 9f)
                )
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            if (url != null) {
                AndroidView(
                    factory = { ctx ->
                        SurfaceView(ctx).also { player.setVideoSurfaceView(it) }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            when {
                error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    BasicText(
                        error.orEmpty(),
                        Modifier.padding(horizontal = 24.dp),
                        style = TextStyle(color = Color.White, fontSize = 14.sp),
                    )
                    Spacer(Modifier.height(12.dp))
                    MvTextButton("重试") { reloadKey += 1 }
                }
                url == null -> BasicText(
                    "正在加载 MV…",
                    style = TextStyle(color = Color.White, fontSize = 14.sp),
                )
            }
        }
        if (url != null) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Slider(
                    value = if (durationMs > 0) {
                        positionMs.toFloat() / durationMs.toFloat()
                    } else {
                        0f
                    },
                    onValueChange = { fraction ->
                        if (durationMs > 0) {
                            val target = (fraction * durationMs).toLong()
                            positionMs = target
                            player.seekTo(target)
                        }
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color(0xFFE60026),
                        inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                    ),
                )
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MvTextButton(if (playing) "❚❚ 暂停" else "▶ 播放") {
                        if (playing) player.pause() else player.play()
                    }
                    Spacer(Modifier.weight(1f))
                    BasicText(
                        formatMvTime(positionMs) + " / " + formatMvTime(durationMs),
                        style = TextStyle(
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 12.sp,
                        ),
                    )
                    Spacer(Modifier.weight(1f))
                    MvTextButton(if (fullscreen) "退出全屏" else "全屏") {
                        fullscreen = !fullscreen
                        (context as? Activity)?.requestedOrientation =
                            if (fullscreen) {
                                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                            }
                    }
                }
            }
        }
    }
}

@Composable
private fun MvTextButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        BasicText(text, style = TextStyle(color = Color.White, fontSize = 13.sp))
    }
}

private fun formatMvTime(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSeconds = ms / 1000L
    return (totalSeconds / 60L).toString() + ":" +
        (totalSeconds % 60L).toString().padStart(2, '0')
}
