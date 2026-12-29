package com.smartisan.music.ui.shell.tabs

import com.smartisan.music.ui.theme.LocalMusicColors

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.navigation.MusicDestination

/**
 * 固定两栏文字底栏（首页 / 我的），对照参考图：高约 50dp、文字约 14sp，
 * 选中黑/白加粗、未选中灰，无红点。没有长按编辑——两栏固定后不再提供假入口。
 */
@Composable
internal fun MusicBottomBar(
    currentDestination: MusicDestination,
    destinations: List<MusicDestination>,
    onDestinationSelected: (MusicDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .background(LocalMusicColors.current.surfaceCard)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        // 无顶部分隔线：胶囊与底栏之间不留色带分界。
        // 固定高度：子项 fillMaxHeight 在无上限约束下会把整栏撑满全屏盖住页面。
        Row(
            Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            destinations.forEach { destination ->
                val selected = destination == currentDestination
                // 语义色跟手动主题；colorResource 按系统夜间取色会白字压白底。
                val textColor by animateColorAsState(
                    targetValue =
                        if (selected) LocalMusicColors.current.textEmphasis
                        else LocalMusicColors.current.textTertiary,
                    animationSpec = tween(220),
                    label = "bottom tab color",
                )
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = 50.dp)
                            .semantics { this.selected = selected }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                                onClick = smartisanClick { onDestinationSelected(destination) },
                            )
                            .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    BasicText(
                        text = stringResource(destination.labelRes),
                        style =
                            TextStyle(
                                color = textColor,
                                fontSize = 16.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
