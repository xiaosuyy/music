package com.smartisan.music.ui.playback

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.data.settings.NativeQuality
import com.smartisan.music.ui.components.SmartisanModal
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.theme.LocalMusicColors

/**
 * 音质档位选项：只来自当前播放源实际提供的档位（原生探测/脚本声明/
 * 本地真实格式），没有的档不构造、不显示。
 */
internal data class QualityOption(
    val id: String,
    val name: String,
    val english: String,
    val subtitle: String,
    val badge: String? = null,
    val enabled: Boolean = true,
)

internal fun nativeQualityOption(quality: NativeQuality): QualityOption =
    QualityOption(
        id = quality.level,
        name = quality.label,
        english = quality.english,
        subtitle = quality.subtitle,
        badge = quality.badge,
    )

internal fun lxQualityOption(quality: String): QualityOption =
    when (quality) {
        "128k" -> QualityOption(quality, "128k", "标准", "标准音质 · 128kbps")
        "192k" -> QualityOption(quality, "192k", "较高", "较高音质 · 192kbps")
        "320k" -> QualityOption(quality, "320k", "极高", "极高音质 · 320kbps")
        "flac" -> QualityOption(quality, "FLAC", "无损", "无损音质 · 最高48kHz/16bit")
        "flac24bit" -> QualityOption(quality, "FLAC 24bit", "无损", "24bit 无损音质")
        "hires" -> QualityOption(quality, "Hi-Res", "高解析度无损", "最高192kHz/24bit")
        "atmos" -> QualityOption(quality, "Atmos", "全景声", "沉浸式空间音频")
        "atmos_plus" -> QualityOption(quality, "Atmos Plus", "臻音全景声", "沉浸三维空间音频")
        "master" -> QualityOption(quality, "Master", "超清母带", "极致细节 192kHz/24bit")
        else -> QualityOption(quality, quality, "", "")
    }

/** 档位展示顺序：截图口径，环绕/母带在前，其余由高到低。 */
internal val NativeQualityDisplayOrder =
    listOf(
        NativeQuality.Sky,
        NativeQuality.JyMaster,
        NativeQuality.Vivid,
        NativeQuality.Dolby,
        NativeQuality.JyEffect,
        NativeQuality.Hires,
        NativeQuality.Lossless,
        NativeQuality.Exhigh,
        NativeQuality.Higher,
        NativeQuality.Standard,
    )

internal val LxQualityDisplayOrder =
    listOf("master", "atmos_plus", "atmos", "hires", "flac24bit", "flac", "320k", "192k", "128k")

private val Gold = Color(0xFFF2C14E)

/**
 * 当前歌曲音质窗口（参考截图）：标题 + 右侧播放源，顶部两张大卡，
 * 下面列表行，超过五档「展开全部」。深浅色走语义色，选中金边+勾。
 */
@Composable
internal fun PlaybackQualitySheet(
    sourceLabel: String,
    options: List<QualityOption>,
    selectedId: String?,
    loading: Boolean,
    switchingId: String?,
    emptyText: String,
    onSelect: (QualityOption) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalMusicColors.current
    var expanded by remember { mutableStateOf(false) }
    SmartisanModal(onDismiss = onDismiss, modifier = Modifier.fillMaxWidth(), bottom = true) {
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(colors.pageBackground)
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(top = 22.dp, bottom = 18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    "当前歌曲音质",
                    style = TextStyle(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                )
                Spacer(Modifier.weight(1f))
                BasicText(
                    sourceLabel,
                    style = TextStyle(
                        fontSize = 13.sp,
                        color = colors.textTertiary,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(18.dp))
            when {
                loading -> {
                    Box(
                        Modifier.fillMaxWidth().height(150.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            "正在获取可用音质…",
                            style = TextStyle(fontSize = 14.sp, color = colors.textTertiary),
                        )
                    }
                }
                options.isEmpty() -> {
                    Box(
                        Modifier.fillMaxWidth().height(120.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            emptyText,
                            style = TextStyle(
                                fontSize = 14.sp,
                                color = colors.textTertiary,
                                textAlign = TextAlign.Center,
                            ),
                        )
                    }
                }
                else -> {
                    val visible = if (expanded) options else options.take(5)
                    // 档位少时不硬摆双大卡：六档以上才大卡+列表，
                    // 少档全列表行，窗口随档位数收紧。
                    val useCards = options.size >= 6
                    val cards = if (useCards) visible.take(2) else emptyList()
                    val rows = if (useCards) visible.drop(2) else visible
                    Column(
                        Modifier.heightIn(max = 520.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        if (cards.isNotEmpty()) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                cards.forEach { option ->
                                    QualityCard(
                                        option = option,
                                        selected = option.id == selectedId,
                                        switching = option.id == switchingId,
                                        modifier = Modifier.weight(1f),
                                        onClick = { onSelect(option) },
                                    )
                                }
                                if (cards.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                        rows.forEach { option ->
                            QualityRow(
                                option = option,
                                selected = option.id == selectedId,
                                switching = option.id == switchingId,
                                onClick = { onSelect(option) },
                            )
                        }
                        if (!expanded && options.size > 5) {
                            Box(
                                Modifier.fillMaxWidth()
                                    .clickable(
                                        interactionSource = remember {
                                            MutableInteractionSource()
                                        },
                                        indication = null,
                                        role = Role.Button,
                                        onClick = smartisanClick { expanded = true },
                                    )
                                    .padding(vertical = 14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText(
                                    "展开全部 ⌄",
                                    style = TextStyle(
                                        fontSize = 14.sp,
                                        color = colors.textTertiary,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QualityBadge(badge: String) {
    val svip = badge == "SVIP"
    Row(
        Modifier.clip(RoundedCornerShape(4.dp))
            .background(if (svip) Color(0xFF3A2E14) else Color(0xFF2E2E33))
            .padding(horizontal = 5.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(7.dp).clip(CircleShape)
                .background(if (svip) Gold else Color(0xFFE64040)),
        )
        Spacer(Modifier.width(3.dp))
        BasicText(
            badge,
            style = TextStyle(
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = if (svip) Gold else Color(0xFFE8E8EA),
            ),
        )
    }
}

@Composable
private fun QualityGlyph(option: QualityOption, size: androidx.compose.ui.unit.Dp) {
    val colors = LocalMusicColors.current
    Box(
        Modifier.size(size).clip(CircleShape).background(colors.surfaceRaised),
        contentAlignment = Alignment.Center,
    ) {
        when {
            option.id == "lossless" || option.id == "flac" -> BasicText(
                "SQ",
                style = TextStyle(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFE8A0A0),
                ),
            )
            option.id == "exhigh" || option.id == "320k" -> BasicText(
                "HQ",
                style = TextStyle(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                ),
            )
            else -> Canvas(Modifier.size(size * 0.55f)) {
                val w = this.size.width
                val h = this.size.height
                // 三条波浪线（环绕/全景声意象）或竖条均衡器
                if (option.badge == "SVIP" || option.id.contains("atmos") ||
                    option.id == "sky" || option.id == "vivid" || option.id == "dolby"
                ) {
                    for (i in 0..2) {
                        val y = h * (0.28f + i * 0.22f)
                        drawLine(
                            Gold,
                            Offset(w * 0.08f, y),
                            Offset(w * 0.92f, y),
                            strokeWidth = h * 0.09f,
                            cap = StrokeCap.Round,
                        )
                    }
                } else {
                    val heights = listOf(0.35f, 0.7f, 1f, 0.55f)
                    heights.forEachIndexed { index, fraction ->
                        val x = w * (0.18f + index * 0.22f)
                        drawLine(
                            colors.textPrimary,
                            Offset(x, h * (1f - fraction) / 2f),
                            Offset(x, h * (1f + fraction) / 2f),
                            strokeWidth = w * 0.09f,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QualityCard(
    option: QualityOption,
    selected: Boolean,
    switching: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalMusicColors.current
    Column(
        modifier.heightIn(min = 132.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceCard)
            .then(
                if (selected) Modifier.border(1.5.dp, Gold, RoundedCornerShape(14.dp))
                else Modifier,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                enabled = option.enabled && !switching,
                onClick = smartisanClick(onClick),
            )
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            QualityGlyph(option, 44.dp)
            Spacer(Modifier.weight(1f))
            when {
                switching -> BasicText(
                    "切换中…",
                    style = TextStyle(fontSize = 11.sp, color = colors.textTertiary),
                )
                selected -> BasicText(
                    "✓",
                    style = TextStyle(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Gold,
                    ),
                )
                option.badge != null -> QualityBadge(option.badge)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                option.name,
                style = TextStyle(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) Gold else colors.textPrimary,
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (selected && option.badge != null) {
                Spacer(Modifier.width(6.dp))
                QualityBadge(option.badge)
            }
        }
        BasicText(
            option.english,
            style = TextStyle(
                fontSize = 15.sp,
                color = colors.textPrimary,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        BasicText(
            option.subtitle,
            style = TextStyle(
                fontSize = 11.sp,
                color = colors.textTertiary,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun QualityRow(
    option: QualityOption,
    selected: Boolean,
    switching: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalMusicColors.current
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(
                if (selected) {
                    Modifier.background(colors.surfaceCard)
                        .border(1.dp, Gold, RoundedCornerShape(12.dp))
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                enabled = option.enabled && !switching,
                onClick = smartisanClick(onClick),
            )
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QualityGlyph(option, 46.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    option.name + if (option.english.isNotBlank() &&
                        option.english != option.name
                    ) {
                        "  " + option.english
                    } else {
                        ""
                    },
                    style = TextStyle(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (selected) Gold else colors.textPrimary,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (option.badge != null) {
                    Spacer(Modifier.width(7.dp))
                    QualityBadge(option.badge)
                }
            }
            if (option.subtitle.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                BasicText(
                    option.subtitle,
                    style = TextStyle(
                        fontSize = 12.sp,
                        color = colors.textTertiary,
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        when {
            switching -> BasicText(
                "切换中…",
                style = TextStyle(fontSize = 12.sp, color = colors.textTertiary),
            )
            selected -> BasicText(
                "✓",
                style = TextStyle(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Gold,
                ),
            )
        }
    }
}
