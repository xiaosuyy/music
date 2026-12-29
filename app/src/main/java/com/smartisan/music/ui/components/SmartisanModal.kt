package com.smartisan.music.ui.components

import com.smartisan.music.ui.theme.LocalMusicColors

import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.smartisan.music.R

/** Compose owns the content; the public dialog window preserves dismissal and IME boundaries. */
@Composable
internal fun SmartisanModal(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    bottom: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties =
            DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = true),
    ) {
        val window = (LocalView.current.parent as DialogWindowProvider).window
        SideEffect {
            window.setBackgroundDrawableResource(android.R.color.transparent)
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(0.54f)
            window.setGravity(if (bottom) Gravity.BOTTOM else Gravity.CENTER)
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
            // The window survives composition removal for the platform's exit animation;
            // delaying the caller's confirmation would change the existing data/event order.
            if (bottom) window.setWindowAnimations(android.R.style.Animation_InputMethod)
        }
        Column(modifier, content = content)
    }
}


/** 新风格弹层底色：浅色浅灰、深色近黑，与设置页分组卡片一致。 */
@Composable
internal fun sheetPageBackground(): Color =
    if (LocalMusicColors.current.isDark) LocalMusicColors.current.pageBackground
    else Color(0xFFF3F5F8)

@Composable
internal fun SmartisanMenuTitleBar(
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (() -> Unit)? = null,
    confirmEnabled: Boolean = true,
) {
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .background(LocalMusicColors.current.surfaceCard)
    ) {
        Box(
            Modifier.align(Alignment.CenterHorizontally)
                .padding(top = 8.dp)
                .size(width = 36.dp, height = 4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(LocalMusicColors.current.dividerSoft)
        )
        Box(Modifier.fillMaxWidth().height(52.dp)) {
            BasicText(
                title,
                Modifier.align(Alignment.Center).padding(horizontal = 72.dp),
                style =
                    TextStyle(
                        color = LocalMusicColors.current.textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (onConfirm != null) {
                SheetTextAction(
                    stringResource(R.string.cancel),
                    LocalMusicColors.current.textTertiary,
                    onDismiss,
                    Modifier.align(AbsoluteAlignment.CenterLeft),
                )
                SheetTextAction(
                    stringResource(R.string.done),
                    if (confirmEnabled) LocalMusicColors.current.playingRed
                    else LocalMusicColors.current.textDisabledGray,
                    onConfirm,
                    Modifier.align(AbsoluteAlignment.CenterRight),
                    enabled = confirmEnabled,
                    bold = true,
                )
            } else {
                SheetTextAction(
                    "×",
                    LocalMusicColors.current.textTertiary,
                    onDismiss,
                    Modifier.align(AbsoluteAlignment.CenterRight),
                    fontSize = 22.sp,
                )
            }
        }
    }
}

@Composable
private fun SheetTextAction(
    text: String,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    bold: Boolean = false,
    fontSize: androidx.compose.ui.unit.TextUnit = 15.sp,
) {
    Box(
        modifier
            .clickable(
                remember { MutableInteractionSource() },
                null,
                enabled = enabled,
                onClick = smartisanClick(onClick),
            )
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text,
            style =
                TextStyle(
                    color = color,
                    fontSize = fontSize,
                    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
        )
    }
}

@Composable
internal fun SmartisanDialogButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    backgroundRes: Int = R.drawable.shrink_long_btn_red_selector,
    textColorRes: Int = android.R.color.white,
) {
    // 新风格：红实心主按钮 / 灰底次按钮，旧锤子按钮底图不再使用。
    val primary =
        backgroundRes == R.drawable.shrink_long_btn_red_selector ||
            textColorRes == R.color.blue_btn_text_color_selector
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectSmartisanPressedAsState()
    val background =
        when {
            !enabled -> LocalMusicColors.current.dividerSoft
            primary && pressed -> LocalMusicColors.current.playingRed.copy(alpha = 0.82f)
            primary -> LocalMusicColors.current.playingRed
            pressed -> LocalMusicColors.current.surfaceRaisedSoft
            else -> LocalMusicColors.current.surfaceRaised
        }
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .clickable(interaction, null, enabled = enabled, onClick = smartisanClick(onClick)),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text,
            style =
                TextStyle(
                    color =
                        when {
                            !enabled -> LocalMusicColors.current.textDisabledGray
                            primary -> Color.White
                            else -> LocalMusicColors.current.textPrimary
                        },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun SmartisanDeleteConfirmation(
    title: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    confirmText: String? = null,
) {
    // 新风格：屏幕居中圆角卡片（旧版贴底老样式位置不对），
    // 标题居中，下方取消/删除双按钮。
    SmartisanModal(onDismiss, modifier.fillMaxSize(), bottom = false) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 36.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(LocalMusicColors.current.surfaceCard)
                .padding(horizontal = 22.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(
                title,
                style = TextStyle(
                    color = LocalMusicColors.current.textEmphasis,
                    fontSize = 16.sp,
                    lineHeight = 23.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
            )
            Spacer(Modifier.height(20.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SmartisanDialogButton(
                    stringResource(R.string.cancel),
                    onDismiss,
                    Modifier.weight(1f),
                    backgroundRes = 0,
                )
                SmartisanDialogButton(
                    confirmText ?: stringResource(R.string.dialog_delete_conform),
                    onConfirm,
                    Modifier.weight(1f),
                )
            }
        }
        }
    }
}
