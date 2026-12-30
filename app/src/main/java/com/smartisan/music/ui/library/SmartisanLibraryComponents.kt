package com.smartisan.music.ui.library

import com.smartisan.music.ui.theme.LocalMusicColors

import androidx.annotation.DrawableRes
import androidx.annotation.PluralsRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import com.smartisan.music.R
import com.smartisan.music.ui.components.smartisanPressedTextColor
import com.smartisan.music.ui.components.collectSmartisanPressedAsState
import com.smartisan.music.ui.album.AlbumSummary
import com.smartisan.music.ui.artwork.AlbumArtworkLoader
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.components.smartisanPainterBackground
import com.smartisan.music.ui.components.smartisanStateColor
import com.smartisan.music.ui.components.smartisanTextSize

@Composable
internal fun rememberAlbumArtworkLoader(): AlbumArtworkLoader {
    val context = LocalContext.current
    val loader =
        remember(context.applicationContext) { AlbumArtworkLoader(context.applicationContext) }
    DisposableEffect(loader) { onDispose { loader.clear() } }
    return loader
}

@Composable
internal fun SmartisanMediaArtwork(
    mediaItem: MediaItem?,
    sizePx: Int,
    @DrawableRes fallbackRes: Int,
    modifier: Modifier = Modifier,
    loader: AlbumArtworkLoader = rememberAlbumArtworkLoader(),
    contentScale: ContentScale = ContentScale.Crop,
) {
    val bitmap by
        key(loader, mediaItem, sizePx) {
            produceState(mediaItem?.let(loader::cached)) {
                value = mediaItem?.let { loader.load(it, sizePx.coerceAtLeast(1)) }
            }
        }
    val image = bitmap
    if (image != null) {
        Image(
            image.asImageBitmap(),
            contentDescription = null,
            modifier = modifier,
            contentScale = contentScale,
        )
    } else {
        Image(
            rememberSmartisanDrawablePainter(fallbackRes),
            null,
            modifier,
            contentScale = contentScale,
        )
    }
}

@Composable
internal fun SmartisanAlbumArtwork(
    album: AlbumSummary?,
    sizePx: Int,
    @DrawableRes fallbackRes: Int,
    modifier: Modifier = Modifier,
    loader: AlbumArtworkLoader = rememberAlbumArtworkLoader(),
    contentScale: ContentScale = ContentScale.Crop,
) {
    val bitmap by
        key(loader, album, sizePx) {
            produceState(album?.let(loader::cached)) {
                value = album?.let { loader.load(it, sizePx.coerceAtLeast(1)) }
            }
        }
    val image = bitmap
    if (image != null) {
        Image(image.asImageBitmap(), null, modifier, contentScale = contentScale)
    } else {
        Image(
            rememberSmartisanDrawablePainter(fallbackRes),
            null,
            modifier,
            contentScale = contentScale,
        )
    }
}

/** 旧锤子交叉纹理已清理：统一平整页面底色（近黑/白），resource 参数保留兼容旧调用。 */
@Composable
internal fun Modifier.libraryTexture(
    @DrawableRes resource: Int = R.drawable.account_background
): Modifier = background(LocalMusicColors.current.pageBackground)

@Composable
internal fun LibraryDivider(modifier: Modifier = Modifier) {
    Spacer(
        modifier
            .fillMaxWidth()
            .height(dimensionResource(R.dimen.listview_dividerHeight))
            .background(LocalMusicColors.current.listviewDividerColor)
    )
}

@Composable
internal fun LibraryFooter(@PluralsRes resource: Int, count: Int, modifier: Modifier = Modifier) {
    if (count < 8) return
    BasicText(
        pluralStringResource(resource, count, count),
        modifier
            .fillMaxWidth()
            // No opaque background: the footer sits on the page's shared line texture and a
            // separate fill would restart its tiling and show a seam.
            .padding(vertical = dimensionResource(R.dimen.footer_padding)),
        style =
            TextStyle(
                color = LocalMusicColors.current.footerTextColor,
                fontSize = smartisanTextSize(R.dimen.footer_text_size),
                textAlign = TextAlign.Center,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
    )
}

@Composable
internal fun LibraryBlank(
    @DrawableRes icon: Int,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxSize().libraryTexture(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            rememberSmartisanDrawablePainter(icon),
            null,
            Modifier.graphicsLayer { alpha = .42f }.padding(bottom = 16.dp),
        )
        BasicText(
            title,
            style =
                TextStyle(
                    color = LocalMusicColors.current.textDisabledGray,
                    fontSize = 25.sp,
                    textAlign = TextAlign.Center,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
        )
        if (subtitle.isNotBlank())
            BasicText(
                subtitle,
                Modifier.padding(top = 10.dp),
                style =
                    TextStyle(
                        color = LocalMusicColors.current.textDisabledGray,
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
            )
    }
}

@Composable
internal fun LibrarySummaryRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    showArrow: Boolean = false,
    primarySizeRes: Int = R.dimen.text_size_medium,
    secondarySizeRes: Int = R.dimen.text_size_small,
    lineSpacing: androidx.compose.ui.unit.Dp =
        dimensionResource(R.dimen.listview_items_margin_top1),
    titleColor: Color = LocalMusicColors.current.settingItemTextColor,
    leadingContent: (@Composable RowScope.() -> Unit)? = null,
    trailingContent: (@Composable RowScope.(pressed: Boolean) -> Unit)? = null,
    textInset: androidx.compose.ui.unit.Dp = dimensionResource(R.dimen.listview_items_margin_left),
    selected: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectSmartisanPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier
            .fillMaxWidth()
            .height(dimensionResource(R.dimen.listview_item_height))
            // 行背景与列表页底一致（本地专辑/歌手/文件夹列表），
            // 此前 surfaceCard 深色下比页底亮一截，成一条条旧卡片。
            .background(if (pressed) LocalMusicColors.current.surfaceRaised else LocalMusicColors.current.pageBackground)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onLongClick = onLongClick,
                onClick = smartisanClick(onClick),
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leadingContent?.invoke(this)
        Column(
            Modifier.weight(1f)
                .padding(
                    start = textInset,
                    end = dimensionResource(R.dimen.listview_items_padding_left_left1),
                )
        ) {
            BasicText(
                title,
                style =
                    TextStyle(
                        color = smartisanPressedTextColor(titleColor, pressed),
                        fontSize = smartisanTextSize(primarySizeRes),
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                subtitle,
                Modifier.padding(top = lineSpacing),
                style =
                    TextStyle(
                        color =
                            smartisanPressedTextColor(
                                LocalMusicColors.current.listTextColorSmall,
                                pressed,
                            ),
                        fontSize = smartisanTextSize(secondarySizeRes),
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailingContent?.invoke(this, pressed)
        if (showArrow)
            Image(
                rememberSmartisanDrawablePainter(
                    R.drawable.selector_list_content_item_arrow,
                    pressed = pressed,
                    focused = focused,
                ),
                null,
                Modifier.padding(end = 6.dp),
            )
    }
}

@Composable
internal fun LibraryPlayActions(
    enabled: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 新风格播放全部行（同本地单曲页）：红圆播放 + 播放全部 + 右侧随机。
    val colors = LocalMusicColors.current
    Row(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(colors.pageBackground)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .clickable(
                    remember { MutableInteractionSource() },
                    null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = smartisanClick(onPlay),
                )
                .padding(top = 8.dp, bottom = 8.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(26.dp).clip(CircleShape)
                    .background(
                        if (enabled) colors.playingRed else colors.surfaceRaised,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(14.dp)) {
                    val path = Path().apply {
                        moveTo(size.width * 0.32f, size.height * 0.22f)
                        lineTo(size.width * 0.78f, size.height * 0.5f)
                        lineTo(size.width * 0.32f, size.height * 0.78f)
                        close()
                    }
                    drawPath(path, Color.White)
                }
            }
            Spacer(Modifier.width(10.dp))
            BasicText(
                "播放全部",
                style = TextStyle(
                    color = if (enabled) colors.textEmphasis
                    else colors.textTertiary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                maxLines = 1,
            )
        }
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.size(40.dp)
                .clickable(
                    remember { MutableInteractionSource() },
                    null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = smartisanClick(onShuffle),
                ),
            contentAlignment = Alignment.Center,
        ) {
            val shuffleColor =
                if (enabled) colors.textPrimary else colors.textTertiary
            Canvas(Modifier.size(20.dp)) {
                val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = size.minDimension * 0.09f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                )
                val w = size.width
                val h = size.height
                drawPath(Path().apply {
                    moveTo(w * 0.08f, h * 0.28f)
                    cubicTo(w * 0.45f, h * 0.28f, w * 0.55f, h * 0.72f, w * 0.88f, h * 0.72f)
                }, shuffleColor, style = stroke)
                drawPath(Path().apply {
                    moveTo(w * 0.08f, h * 0.72f)
                    cubicTo(w * 0.45f, h * 0.72f, w * 0.55f, h * 0.28f, w * 0.88f, h * 0.28f)
                }, shuffleColor, style = stroke)
                drawPath(Path().apply {
                    moveTo(w * 0.72f, h * 0.14f)
                    lineTo(w * 0.92f, h * 0.28f)
                    lineTo(w * 0.72f, h * 0.42f)
                }, shuffleColor, style = stroke)
                drawPath(Path().apply {
                    moveTo(w * 0.72f, h * 0.58f)
                    lineTo(w * 0.92f, h * 0.72f)
                    lineTo(w * 0.72f, h * 0.86f)
                }, shuffleColor, style = stroke)
            }
        }
    }
}

@Composable
private fun LibraryRedAction(
    title: String,
    icon: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectSmartisanPressedAsState()
    Row(
        modifier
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
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            rememberSmartisanDrawablePainter(icon, enabled = enabled, pressed = pressed),
            null,
            Modifier.padding(end = 10.dp),
        )
        BasicText(
            title,
            Modifier.padding(bottom = .67.dp),
            style =
                TextStyle(
                    color = if (enabled) Color.White else LocalMusicColors.current.textTertiary,
                    fontSize = smartisanTextSize(R.dimen.settings_item_tips_text_size),
                    fontWeight = FontWeight.Bold,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
        )
    }
}

@Composable
internal fun LibraryIconButton(
    icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectSmartisanPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    Image(
        rememberSmartisanDrawablePainter(
            icon,
            enabled = enabled,
            pressed = pressed,
            focused = focused,
        ),
        description,
        modifier.clickable(
            interaction,
            null,
            enabled = enabled,
            role = Role.Button,
            onClick = smartisanClick(onClick),
        ),
    )
}
