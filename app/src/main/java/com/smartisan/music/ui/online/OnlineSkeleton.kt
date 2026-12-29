package com.smartisan.music.ui.online

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.smartisan.music.ui.theme.LocalMusicColors

/**
 * 扫光骨架屏：先按真内容摆灰色占位块，再盖一层半透明光带，
 * 左→右匀速平移、每扫 1000ms 无限重复。光带只在绘制阶段平移，
 * 不参与布局、不触发重组/重排；SrcAtop 混合让光只落在占位块上，
 * 不扫过页面背景，也不会把占位块擦掉。
 */
@Composable
internal fun rememberSkeletonSweep(): State<Float> {
    val transition = rememberInfiniteTransition(label = "skeleton sweep")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "skeleton sweep progress",
    )
}

@Composable
internal fun SkeletonShimmer(
    sweep: State<Float>,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val dark = LocalMusicColors.current.isDark
    val shine = Color.White.copy(alpha = if (dark) 0.16f else 0.55f)
    Box(
        modifier
            .onSizeChanged { size = it }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                if (size.width > 0 && size.height > 0) {
                    // 光宽为原 60% 容器宽缩小五分之四，即容器宽的 12%。
                    val bandWidth = size.width * 0.12f
                    val left = -bandWidth + sweep.value * (size.width + bandWidth)
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, shine, Color.Transparent),
                            startX = left,
                            endX = left + bandWidth,
                        ),
                        topLeft = androidx.compose.ui.geometry.Offset(left, 0f),
                        size = androidx.compose.ui.geometry.Size(
                            bandWidth,
                            size.height.toFloat(),
                        ),
                        blendMode = BlendMode.SrcAtop,
                    )
                }
            },
    ) {
        content()
    }
}

@Composable
internal fun SkeletonBlock(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(6.dp),
) {
    val dark = LocalMusicColors.current.isDark
    Box(
        modifier
            .clip(shape)
            .background(if (dark) Color(0xFF3A3A42) else Color(0xFFD9D9E2)),
    )
}

private val rowTitleFractions = listOf(0.52f, 0.68f, 0.44f, 0.60f, 0.38f, 0.64f, 0.50f, 0.58f, 0.42f)
private val rowSubFractions = listOf(0.34f, 0.42f, 0.28f, 0.38f, 0.30f, 0.45f, 0.32f, 0.36f, 0.26f)

/** 歌曲行骨架：小封面 + 歌名/歌手两行 + 右侧更多占位，与真行同高。 */
@Composable
internal fun SkeletonSongRows(rows: Int = 8) {
    Column(Modifier.fillMaxWidth()) {
        repeat(rows) { index ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkeletonBlock(Modifier.size(44.dp), RoundedCornerShape(5.dp))
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    SkeletonBlock(
                        Modifier
                            .fillMaxWidth(rowTitleFractions[index % rowTitleFractions.size])
                            .height(15.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    SkeletonBlock(
                        Modifier
                            .fillMaxWidth(rowSubFractions[index % rowSubFractions.size])
                            .height(12.dp),
                    )
                }
                SkeletonBlock(Modifier.size(4.dp, 16.dp), RoundedCornerShape(2.dp))
            }
        }
    }
}

/** 播放全部行骨架：红圈位置的圆 + 标题/计数行。 */
@Composable
private fun SkeletonPlayAllRow() {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SkeletonBlock(Modifier.size(36.dp), CircleShape)
        Spacer(Modifier.width(12.dp))
        Column {
            SkeletonBlock(Modifier.width(84.dp).height(16.dp))
            Spacer(Modifier.height(6.dp))
            SkeletonBlock(Modifier.width(120.dp).height(11.dp))
        }
    }
}

/** 通用歌曲列表骨架（列表页/网盘/电台节目等加载态复用）。 */
@Composable
internal fun OnlineSongListSkeleton(rows: Int = 9, playAll: Boolean = true) {
    val sweep = rememberSkeletonSweep()
    SkeletonShimmer(sweep, Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            if (playAll) SkeletonPlayAllRow()
            SkeletonSongRows(rows)
        }
    }
}

/**
 * 歌单/专辑详情骨架：与真页同构——顶部栏（真按钮可返回）、
 * 大封面居中、标题/副标题/简介居中、三药丸，下方圆角卡里
 * 播放全部 + 歌曲行。
 */
@Composable
internal fun OnlineDetailSkeleton(
    onBack: () -> Unit,
    onSearch: () -> Unit,
    circleCover: Boolean = false,
) {
    val sweep = rememberSkeletonSweep()
    val dark = LocalMusicColors.current.isDark
    Column(
        Modifier
            .fillMaxSize()
            .background(LocalMusicColors.current.pageBackground),
    ) {
        ImmersiveTopBar(
            onBack = onBack,
            onSearch = onSearch,
            moreItems = emptyList(),
            lightSurface = !dark,
        )
        SkeletonShimmer(sweep, Modifier.fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().padding(bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val coverSize = (LocalConfiguration.current.screenWidthDp * 0.42f).dp
                Spacer(Modifier.height(18.dp))
                SkeletonBlock(
                    Modifier.size(coverSize),
                    if (circleCover) CircleShape else RoundedCornerShape(10.dp),
                )
                Spacer(Modifier.height(22.dp))
                SkeletonBlock(Modifier.fillMaxWidth(0.55f).height(22.dp))
                Spacer(Modifier.height(10.dp))
                SkeletonBlock(Modifier.fillMaxWidth(0.40f).height(14.dp))
                Spacer(Modifier.height(8.dp))
                SkeletonBlock(Modifier.fillMaxWidth(0.70f).height(12.dp))
                Spacer(Modifier.height(18.dp))
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    repeat(3) {
                        SkeletonBlock(
                            Modifier.weight(1f).height(40.dp),
                            RoundedCornerShape(20.dp),
                        )
                    }
                }
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                .background(LocalMusicColors.current.surfaceCard)
                .padding(top = 8.dp),
        ) {
            SkeletonShimmer(sweep, Modifier.fillMaxSize()) {
                // 歌曲列表灰色占位块：播放全部行 + 一整屏歌曲行，
                // 与真列表同构，不能只有头部骨架、列表区空白。
                Column(Modifier.fillMaxSize()) {
                    SkeletonPlayAllRow()
                    SkeletonSongRows(10)
                }
            }
        }
    }
}

/** 评论列表骨架：圆形头像 + 昵称行 + 正文两行。 */
@Composable
internal fun OnlineCommentsSkeleton(rows: Int = 6) {
    val sweep = rememberSkeletonSweep()
    SkeletonShimmer(sweep, Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        ) {
            repeat(rows) { index ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                ) {
                    SkeletonBlock(Modifier.size(36.dp), CircleShape)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        SkeletonBlock(Modifier.width(96.dp).height(13.dp))
                        Spacer(Modifier.height(8.dp))
                        SkeletonBlock(
                            Modifier
                                .fillMaxWidth(rowTitleFractions[index % rowTitleFractions.size] + 0.25f)
                                .height(13.dp),
                        )
                        Spacer(Modifier.height(6.dp))
                        SkeletonBlock(
                            Modifier
                                .fillMaxWidth(rowSubFractions[index % rowSubFractions.size] + 0.20f)
                                .height(13.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 加载完成后的模糊→清晰揭示：内容从模糊 + 透明开始，模糊半径与
 * 透明度在 700ms 内一起回到正常。动画值只在 graphicsLayer 里读，
 * 只失效图层交给显卡，不触发重组/重排。API 31 以下无 RenderEffect，
 * 只做透明度过渡。key 变化（换页/重试加载）时重播。
 */
@Composable
internal fun Modifier.blurReveal(key: Any?): Modifier {
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
        )
    }
    return this.graphicsLayer {
        val p = progress.value
        alpha = p
        renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && p < 1f) {
            val radius = (1f - p) * 24.dp.toPx()
            if (radius > 0.5f) {
                AndroidRenderEffect
                    .createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
                    .asComposeRenderEffect()
            } else {
                null
            }
        } else {
            null
        }
    }
}
