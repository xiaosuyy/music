package com.smartisan.music.ui.online

import com.smartisan.music.ui.theme.LocalMusicColors

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import com.smartisan.music.R
import com.smartisan.music.data.online.NeteaseSong
import com.smartisan.music.data.online.toOnlineMediaItem
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.components.smartisanPainterBackground
import com.smartisan.music.ui.components.smartisanStateColor
import com.smartisan.music.ui.library.libraryTexture
import com.smartisan.music.ui.library.LibraryDivider
import com.smartisan.music.ui.library.LibraryPlayActions
import com.smartisan.music.ui.library.LibrarySummaryRow
import com.smartisan.music.ui.songs.SmartisanSongRow
import com.smartisan.music.ui.songs.rememberSongPlaybackState

internal val OnlinePagePadding = 16.dp

/** 列表左侧文字缩进，与原版列表一致。 */
internal val OnlineTextInset: Dp = 18.dp

@Composable
internal fun OnlineText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = LocalMusicColors.current.textPrimary,
    size: Int = 14,
    weight: FontWeight = FontWeight.Normal,
    maxLines: Int = 1,
    align: TextAlign = TextAlign.Start,
    lineHeight: Int? = null,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style =
            TextStyle(
                color = color,
                fontSize = size.sp,
                lineHeight = lineHeight?.sp ?: TextUnit.Unspecified,
                fontWeight = weight,
                textAlign = align,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** 分组标题：语义色背景（旧 smartlist_header_bg 位图浅色下是黑带，已弃用），右侧可带动作。 */
@Composable
internal fun OnlineSectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(36.dp)
            .background(LocalMusicColors.current.pageBackground)
            .padding(
                start = dimensionResource(R.dimen.listview_items_margin_left),
                end = 12.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            title,
            Modifier.weight(1f),
            style =
                TextStyle(
                    color = LocalMusicColors.current.textEmphasis,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (action != null && onActionClick != null) {
            Row(
                Modifier
                    .fillMaxHeight()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = smartisanClick(onActionClick),
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    action,
                    style =
                        TextStyle(
                            color = LocalMusicColors.current.panelActionText,
                            fontSize = 12.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
                BasicText(
                    "›",
                    Modifier.padding(start = 2.dp),
                    style =
                        TextStyle(
                            color = LocalMusicColors.current.panelActionText,
                            fontSize = 13.5.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
            }
        }
    }
}

/** 网格卡片：方形封面 + 两行标题 + 副标题，无卡片、无圆角（原版专辑网格的形态）。 */
@Composable
internal fun OnlineCell(
    coverUrl: String?,
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    coverSize: Dp = 108.dp,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .width(coverSize)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = smartisanClick(onClick),
            )
    ) {
        Box(
            Modifier
                .size(coverSize)
                .clip(RoundedCornerShape(OnlineCoverCorner))
        ) {
            NeteaseCover(url = coverUrl, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(5.dp))
        BasicText(
            title,
            style =
                TextStyle(
                    color = LocalMusicColors.current.settingItemTextColor,
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            BasicText(
                subtitle,
                style =
                    TextStyle(
                        color = LocalMusicColors.current.listTextColorSmall,
                        fontSize = 11.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 列表形态：紧凑行 + 40dp 封面（圆角 4）+ 细分割线。 */
@Composable
internal fun OnlineCellRow(
    coverUrl: String?,
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    localArtworkItem: MediaItem? = null,
) {
    // 与云端歌曲行统一：48dp 封面圆角 6、歌名 14、副标题 11 灰、语义色背景。
    // 本地歌封面走 NowPlayingArtworkRepository 真实加载，不用白占位。
    val context = androidx.compose.ui.platform.LocalContext.current
    val localBitmap by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(
        initialValue = null,
        key1 = localArtworkItem?.mediaId,
    ) {
        value = localArtworkItem?.let {
            com.smartisan.music.playback.NowPlayingArtworkRepository.load(
                context, it, android.util.Size(144, 144),
            )
        }
    }
    Row(
        modifier
            .fillMaxWidth()
            .background(LocalMusicColors.current.pageBackground)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(LocalMusicColors.current.surfaceRaised)
        ) {
            if (localBitmap != null) {
                Image(
                    bitmap = localBitmap!!.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                NeteaseCover(url = coverUrl, modifier = Modifier.fillMaxSize())
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            OnlineText(
                text = title,
                size = 14,
                weight = FontWeight.Medium,
                color = LocalMusicColors.current.textEmphasis,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                OnlineText(
                    text = subtitle,
                    size = 11,
                    color = LocalMusicColors.current.textTertiary,
                )
            }
        }
    }
    LibraryDivider()
}

/** 分类 tab：文字 + 红下划线（旧锤子灰底分段控件已清理）。 */
@Composable
internal fun OnlineSegmentedBar(
    labels: List<String>,
    selected: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            val activated = selected == index
            Column(
                Modifier
                    .clickable(
                        remember { MutableInteractionSource() },
                        null,
                        role = Role.Tab,
                        onClick = smartisanClick { if (selected != index) onSelected(index) },
                    )
                    .semantics { this.selected = activated }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BasicText(
                    label,
                    style = TextStyle(
                        fontSize = 15.sp,
                        fontWeight = if (activated) FontWeight.Bold else FontWeight.Normal,
                        color = if (activated) {
                            LocalMusicColors.current.textEmphasis
                        } else {
                            LocalMusicColors.current.textTertiary
                        },
                        textAlign = TextAlign.Center,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                    maxLines = 1,
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .width(20.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (activated) {
                                LocalMusicColors.current.playingRed
                            } else {
                                Color.Transparent
                            },
                        ),
                )
            }
        }
    }
}

@Composable
internal fun OnlineStatusMessage(
    text: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = OnlineTextInset, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText(
            text,
            style =
                TextStyle(
                    color = LocalMusicColors.current.textDisabledGray,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            BasicText(
                actionLabel,
                Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = smartisanClick(onAction),
                    )
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                style =
                    TextStyle(
                        color = LocalMusicColors.current.panelActionText,
                        fontSize = 14.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
            )
        }
    }
}

/** 在线歌曲行：直接复用本地歌曲行，保证行高、配色、播放态和「···」都一致。 */
@Composable
internal fun OnlineTrackRow(
    index: Int,
    song: NeteaseSong,
    playing: Boolean,
    liked: Boolean,
    showCover: Boolean = false,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
) {
    // 与歌单详情同一行骨架：小封面+歌名(别名)+徽标/歌手-专辑+竖三点。
    OnlineDetailTrackRow(
        song = song,
        playing = playing,
        liked = liked,
        onClick = onClick,
        onMoreClick = onMoreClick,
    )
}

@Composable
internal fun OnlinePlayAllBar(
    label: String,
    enabled: Boolean,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
) {
    LibraryPlayActions(enabled = enabled, onPlay = onPlayAll, onShuffle = onShuffle)
}

/** 详情页头部：88dp 封面（圆角 8）+ 16sp 标题 + 紧凑动作条，与歌单详情对齐。 */
@Composable
internal fun OnlineDetailHeader(
    coverUrl: String?,
    title: String,
    subtitle: String?,
    meta: String?,
    songCount: Int,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    onSubtitleClick: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    artworkOverride: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth().libraryTexture(R.drawable.ablum_crosstexture_bg)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(dimensionResource(R.dimen.album_header_height)),
            verticalAlignment = Alignment.Top,
        ) {
            val coverSize = 88.dp
            Box(
                Modifier
                    .padding(
                        start = dimensionResource(R.dimen.gridview_margin),
                        top = dimensionResource(R.dimen.gridview_margin),
                    )
                    .size(coverSize)
                    .clip(RoundedCornerShape(8.dp))
            ) {
                if (artworkOverride != null) {
                    artworkOverride()
                } else {
                    NeteaseCover(url = coverUrl, modifier = Modifier.fillMaxSize())
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .padding(
                        start = dimensionResource(R.dimen.alum_tile_paddingleft),
                        top = dimensionResource(R.dimen.album_detail_text_margin_top),
                        end = 12.dp,
                    )
            ) {
                BasicText(
                    title,
                    style =
                        TextStyle(
                            color = LocalMusicColors.current.textEmphasis,
                            fontSize = 16.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Bold,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(5.dp))
                    BasicText(
                        subtitle,
                        Modifier.let { base ->
                            if (onSubtitleClick != null)
                                base.clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = smartisanClick(onSubtitleClick),
                                )
                            else base
                        },
                        style =
                            TextStyle(
                                color = LocalMusicColors.current.panelActionText,
                                fontSize = 12.sp,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!meta.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    BasicText(
                        meta,
                        style =
                            TextStyle(
                                color = LocalMusicColors.current.textTertiary,
                                fontSize = 11.sp,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .height(40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onRename != null) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = smartisanClick(onRename),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        rememberSmartisanDrawablePainter(R.drawable.rename_playlist_selector),
                        null,
                        Modifier.size(20.dp),
                    )
                }
            }
            if (onDelete != null) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = smartisanClick(onDelete),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        rememberSmartisanDrawablePainter(R.drawable.titlebar_btn_delete_selector),
                        null,
                        Modifier.size(20.dp),
                    )
                }
            }
            DetailAction(
                stringResource(R.string.cd_play_all),
                R.drawable.btn_icon_play_selector,
                songCount > 0,
                onPlayAll,
                Modifier.weight(1f),
            )
            Image(
                rememberSmartisanDrawablePainter(R.drawable.line_between),
                null,
                Modifier.fillMaxHeight(),
            )
            DetailAction(
                stringResource(R.string.cd_shuffle),
                R.drawable.btn_icon_shuffle_selector,
                songCount > 0,
                onShuffle,
                Modifier.weight(1f),
            )
        }
        LibraryDivider()
    }
}

@Composable
private fun DetailAction(
    title: String,
    icon: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .fillMaxHeight()
            .clickable(
                interaction,
                null,
                enabled = enabled,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            rememberSmartisanDrawablePainter(icon, enabled = enabled),
            null,
            Modifier.padding(end = 6.dp),
        )
        BasicText(
            title,
            style =
                TextStyle(
                    color = LocalMusicColors.current.settingItemTextColor,
                    fontSize = 13.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
        )
    }
}

@Composable
internal fun OnlineDivider() {
    LibraryDivider()
}

internal fun formatPlayCount(count: Long): String {
    return when {
        count >= 100_000_000L -> String.format("%.1f", count / 100_000_000.0) + "亿"
        count >= 10_000L -> String.format("%.1f", count / 10_000.0) + "万"
        else -> count.toString()
    }
}

internal fun formatDuration(durationMs: Long): String {
    if (durationMs <= 0L) return ""
    val totalSeconds = durationMs / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return minutes.toString() + ":" + seconds.toString().padStart(2, '0')
}

/** 原版在线页顶部的胶囊分页：选中为淡粉底红字，未选中为深灰字。 */
@Composable
internal fun OnlinePillTabs(
    labels: List<String>,
    icons: List<Int>,
    selected: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .background(LocalMusicColors.current.onlineSurface)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            val active = index == selected
            val tint =
                if (active) LocalMusicColors.current.playingRed
                else LocalMusicColors.current.onlinePillText
            Row(
                Modifier
                    .weight(1f)
                    .height(28.dp)
                    .background(
                        if (active) LocalMusicColors.current.onlinePillSelected else Color.Transparent,
                        RoundedCornerShape(6.dp),
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = smartisanClick { onSelected(index) },
                    ),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                icons.getOrNull(index)?.let { icon ->
                    Image(
                        rememberSmartisanDrawablePainter(icon),
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(tint),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                BasicText(
                    label,
                    Modifier.padding(bottom = .67.dp),
                    style =
                        TextStyle(
                            color = tint,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                )
            }
        }
    }
}

/** 原版「今日推荐」粉色卡片：左侧星期/标题/数量，右侧三张叠放封面。 */
@Composable
internal fun OnlineFeatureCard(
    label: String,
    title: String,
    subtitle: String,
    covers: List<String?>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .background(LocalMusicColors.current.onlineFeatureCard, RoundedCornerShape(8.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = smartisanClick(onClick),
            )
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(
                label,
                style =
                    TextStyle(
                        color = LocalMusicColors.current.playingRed,
                        fontSize = 11.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
            )
            Spacer(Modifier.height(7.dp))
            BasicText(
                title,
                style =
                    TextStyle(
                        color = LocalMusicColors.current.onlineFeatureText,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(7.dp))
            BasicText(
                subtitle,
                style =
                    TextStyle(
                        color = LocalMusicColors.current.onlineFeatureSub,
                        fontSize = 11.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy((-14).dp)) {
            covers.take(3).forEachIndexed { index, url ->
                Box(
                    Modifier
                        .size(56.dp)
                        .border(1.5.dp, Color.White, RoundedCornerShape(OnlineCoverCorner))
                ) {
                    NeteaseCover(
                        url = url,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

/** 锤子拟物黑胶唱片：原版 playing_lp 唱片盘 + playing_cover_lp 红色 SMARTISAN 盘芯。 */
@Composable
internal fun OnlineVinylDisc(modifier: Modifier = Modifier) {
    Box(modifier) {
        Image(
            painter = painterResource(R.drawable.playing_lp),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.matchParentSize(),
        )
        Image(
            painter = painterResource(R.drawable.playing_cover_lp),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.matchParentSize(),
        )
    }
}

/** 私人FM：锤子唱机风卡片（左文案 + 右原版黑胶唱片），与上方今日推荐卡片区分。 */
@Composable
internal fun OnlineFmCard(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .height(100.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(LocalMusicColors.current.surfaceRaised)
            .border(1.dp, LocalMusicColors.current.dividerSoft, RoundedCornerShape(8.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = smartisanClick(onClick),
            )
    ) {
        OnlineVinylDisc(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp)
                .size(84.dp)
        )
        Column(
            Modifier
                .align(Alignment.CenterStart)
                .padding(start = 16.dp, end = 120.dp)
        ) {
            BasicText(
                "私人FM",
                style =
                    TextStyle(
                        color = LocalMusicColors.current.playingRed,
                        fontSize = 11.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
            )
            Spacer(Modifier.height(7.dp))
            BasicText(
                "漫游模式",
                style =
                    TextStyle(
                        color = LocalMusicColors.current.onlineFeatureText,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
            )
            Spacer(Modifier.height(7.dp))
            BasicText(
                "不重复地为你挑歌，可随时换一批",
                style =
                    TextStyle(
                        color = LocalMusicColors.current.onlineFeatureSub,
                        fontSize = 11.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
            )
        }
    }
}

/** 横向推荐卡片：圆角小封面 + 两行标题 + 副标题。 */
@Composable
internal fun OnlineCoverCard(
    coverUrl: String?,
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    width: Dp = 104.dp,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .width(width)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = smartisanClick(onClick),
            )
    ) {
        NeteaseCover(
            url = coverUrl,
            modifier = Modifier.size(width),
        )
        Spacer(Modifier.height(7.dp))
        BasicText(
            title,
            style =
                TextStyle(
                    color = LocalMusicColors.current.onlineFeatureText,
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            BasicText(
                subtitle,
                style =
                    TextStyle(
                        color = LocalMusicColors.current.onlineFeatureSub,
                        fontSize = 11.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
