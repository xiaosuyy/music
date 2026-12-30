package com.smartisan.music.ui.online

import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smartisan.music.data.online.DownloadManager
import com.smartisan.music.ui.components.DetailIcon
import com.smartisan.music.ui.components.DetailIconButton
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.theme.LocalMusicColors

/**
 * 下载管理：队列任务封面/歌名/歌手/音质/每首进度，
 * 长按任务进入多选（全选/暂停/开始/删除）、全部暂停/全部开始。
 */
@Composable
internal fun DownloadManagerPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalMusicColors.current
    val tasks by DownloadManager.tasks.collectAsState()
    var multiMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    val downloading = tasks.count { it.state == DownloadManager.State.Downloading }
    val waiting = tasks.count { it.state == DownloadManager.State.Waiting }
    val paused = tasks.count { it.state == DownloadManager.State.Paused }
    val finished = tasks.count {
        it.state == DownloadManager.State.Done ||
            it.state == DownloadManager.State.AlreadyLocal
    }

    BackHandler(enabled = multiMode) {
        multiMode = false
        selectedIds = emptySet()
    }

    Column(
        Modifier.fillMaxSize().background(colors.pageBackground),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            OnlineText(
                text = "下载中 $downloading · 等待 $waiting · 已暂停 $paused · 已完成 $finished",
                size = 13,
                color = colors.textTertiary,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ManagerCapsule("全部暂停", downloading + waiting > 0, Modifier.weight(1f)) {
                    DownloadManager.pauseAll()
                }
                ManagerCapsule(
                    if (paused > 0) "全部继续" else "全部开始",
                    paused > 0 || tasks.any { it.state == DownloadManager.State.Failed },
                    Modifier.weight(1f),
                ) {
                    DownloadManager.resumeAll(context)
                }
                ManagerCapsule("清除已完成", finished > 0, Modifier.weight(1f)) {
                    DownloadManager.clearFinished()
                }
            }
        }

        if (tasks.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                OnlineText(
                    text = "还没有下载任务\n在歌单或歌曲更多里点下载就会出现在这里",
                    size = 14,
                    lineHeight = 22,
                    color = colors.textTertiary,
                    align = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 3,
                )
            }
        } else {
            // 先下载在前，完成沉底（组内保持原顺序）。
            val sortedTasks = tasks.sortedBy {
                when (it.state) {
                    DownloadManager.State.Downloading -> 0
                    DownloadManager.State.Waiting -> 1
                    DownloadManager.State.Paused -> 2
                    DownloadManager.State.Failed -> 3
                    DownloadManager.State.Done,
                    DownloadManager.State.AlreadyLocal -> 4
                }
            }
            // 不给行设 key：完成任务沉底重排时 LazyColumn 按下标锚定视口，
            // 用户窗口停在原处；带 key 会锚定首个可见任务、跟随它跳到底部。
            // 行本身无内部状态（选中态由 selectedIds 驱动），按下标复用安全。
            LazyColumn(Modifier.weight(1f)) {
                items(sortedTasks) { task ->
                    DownloadTaskRow(
                        task = task,
                        multiMode = multiMode,
                        selected = task.taskId in selectedIds,
                        onToggleSelect = {
                            selectedIds = if (task.taskId in selectedIds) {
                                selectedIds - task.taskId
                            } else {
                                selectedIds + task.taskId
                            }
                        },
                        onLongPress = {
                            if (multiMode) {
                                selectedIds = if (task.taskId in selectedIds) {
                                    selectedIds - task.taskId
                                } else {
                                    selectedIds + task.taskId
                                }
                            } else {
                                multiMode = true
                                selectedIds = setOf(task.taskId)
                            }
                        },
                        onPause = { DownloadManager.pause(listOf(task.taskId)) },
                        onResume = {
                            DownloadManager.resume(context, listOf(task.taskId))
                        },
                    )
                }
                item(key = "bottom") { Spacer(Modifier.height(84.dp)) }
            }
        }

        if (multiMode) {
            val allSelected = tasks.isNotEmpty() && selectedIds.size >= tasks.size
            // 多选期间壳层隐藏播放条；底栏背景与下载列表一致（页面底色）。
            com.smartisan.music.ui.components.ReportMultiSelectActive()
            val navBottom =
                WindowInsets.navigationBars.asPaddingValues()
                    .calculateBottomPadding()
            Row(
                Modifier.fillMaxWidth().background(colors.pageBackground)
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = 10.dp,
                        bottom = 10.dp + navBottom,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = smartisanClick {
                            selectedIds = if (allSelected) {
                                emptySet()
                            } else {
                                tasks.map { it.taskId }.toSet()
                            }
                        },
                    ).padding(top = 4.dp, bottom = 4.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SongSelectCheck(allSelected)
                    Spacer(Modifier.width(8.dp))
                    OnlineText(
                        text = if (allSelected) "取消全选" else "全选",
                        size = 14,
                        weight = FontWeight.Medium,
                        color = colors.textEmphasis,
                    )
                }
                OnlineText(
                    text = "已选 ${selectedIds.size} 首",
                    size = 13,
                    color = colors.textTertiary,
                )
                Spacer(Modifier.weight(1f))
                ManagerTextAction("暂停", selectedIds.isNotEmpty()) {
                    DownloadManager.pause(selectedIds)
                }
                Spacer(Modifier.width(10.dp))
                ManagerTextAction("开始/继续", selectedIds.isNotEmpty()) {
                    DownloadManager.resume(context, selectedIds)
                }
                Spacer(Modifier.width(10.dp))
                ManagerTextAction("删除", selectedIds.isNotEmpty()) {
                    DownloadManager.remove(selectedIds)
                    selectedIds = emptySet()
                }
                Spacer(Modifier.width(10.dp))
                ManagerTextAction("完成", true) {
                    multiMode = false
                    selectedIds = emptySet()
                }
            }
        }
    }
}

@Composable
private fun ManagerCapsule(
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalMusicColors.current
    Box(
        modifier
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surfaceRaised)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            ),
        contentAlignment = Alignment.Center,
    ) {
        OnlineText(
            text = label,
            size = 14,
            weight = FontWeight.Medium,
            color = if (enabled) colors.textEmphasis else colors.textTertiary,
        )
    }
}

@Composable
private fun ManagerTextAction(label: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = LocalMusicColors.current
    OnlineText(
        text = label,
        size = 15,
        weight = FontWeight.Medium,
        color = if (enabled) colors.playingRed else colors.textTertiary,
        modifier = Modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = smartisanClick(onClick),
            )
            .padding(vertical = 6.dp),
    )
}

@Composable
private fun DownloadTaskRow(
    task: DownloadManager.Task,
    multiMode: Boolean,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onLongPress: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
) {
    val colors = LocalMusicColors.current
    val song = task.song
    // 下载音质入队时按播放音质锁定，解析后显示实际来源音质，
    // 不随之后改设置而变。
    val downloadQuality = task.qualityLabel.ifBlank { "播放音质" }
    val finished = task.state == DownloadManager.State.Done ||
        task.state == DownloadManager.State.AlreadyLocal
    Row(
        Modifier.fillMaxWidth()
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = if (multiMode) Role.Checkbox else Role.Button,
                onClick = smartisanClick {
                    if (multiMode) {
                        onToggleSelect()
                    } else if (task.state == DownloadManager.State.Failed ||
                        task.state == DownloadManager.State.Paused
                    ) {
                        // 失败/暂停点整行即可手动重新下载，不必找小按钮。
                        onResume()
                    }
                },
                onLongClick = smartisanClick(onLongPress),
            )
            .padding(
                horizontal = 16.dp,
                vertical = if (finished) 8.dp else 10.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (multiMode) {
            SongSelectCheck(selected)
            Spacer(Modifier.width(12.dp))
        }
        NeteaseCover(
            url = song.coverUrl,
            modifier = Modifier.size(if (finished) 40.dp else 48.dp),
            cornerRadius = if (finished) 4.dp else 6.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            OnlineText(
                text = song.name.ifBlank { "未知歌曲" },
                size = 15,
                weight = FontWeight.Medium,
                color = colors.textEmphasis,
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            OnlineText(
                text = listOf(
                    song.artistText.ifBlank { "未知歌手" },
                    if (downloadQuality.endsWith("音质") ||
                        downloadQuality.contains("·")
                    ) {
                        downloadQuality
                    } else {
                        downloadQuality + "音质"
                    },
                ).joinToString(" · "),
                size = 12,
                color = colors.textTertiary,
                maxLines = 1,
            )
            val showProgress = task.state == DownloadManager.State.Downloading ||
                (task.state == DownloadManager.State.Paused && task.progress > 0)
            if (showProgress) {
            Spacer(Modifier.height(6.dp))
            val fraction = when (task.state) {
                DownloadManager.State.Done,
                DownloadManager.State.AlreadyLocal -> 1f
                else -> if (task.progress < 0) 0f else task.progress / 100f
            }
            Box(
                Modifier.fillMaxWidth().height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.dividerSoft),
            ) {
                Box(
                    Modifier.fillMaxWidth(fraction).height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (task.state == DownloadManager.State.Failed) {
                                colors.textTertiary
                            } else {
                                colors.playingRed
                            },
                        ),
                )
            }
            }
            if (!finished) {
            Spacer(Modifier.height(4.dp))
            OnlineText(
                text = when (task.state) {
                    DownloadManager.State.Waiting -> "等待下载"
                    DownloadManager.State.Downloading ->
                        if (task.progress < 0) "下载中…" else "下载中 ${task.progress}%"
                    DownloadManager.State.Paused ->
                        if (task.progress > 0) {
                            "已暂停 ${task.progress}%（继续将重新下载）"
                        } else {
                            "已暂停"
                        }
                    DownloadManager.State.Done -> "已完成 · 已保存到本地库"
                    DownloadManager.State.AlreadyLocal -> "本地库已有这首歌"
                    // 失败原因含内部解析细节（音源/切歌等），不直接展示。
                    DownloadManager.State.Failed -> "下载失败，点这首歌手动重新下载"
                },
                size = 12,
                color = if (task.state == DownloadManager.State.Failed) {
                    colors.playingRed
                } else {
                    colors.textTertiary
                },
                maxLines = 1,
            )
            }
        }
        if (!multiMode) {
            when (task.state) {
                DownloadManager.State.Downloading,
                DownloadManager.State.Waiting ->
                    DetailIconButton(
                        DetailIcon.Pause, "暂停", colors.textPrimary,
                        onClick = onPause,
                    )
                DownloadManager.State.Paused,
                DownloadManager.State.Failed ->
                    DetailIconButton(
                        DetailIcon.Play, "开始", colors.playingRed,
                        onClick = onResume,
                    )
                // 已完成歌曲按歌单列表行展示，右侧不放更多/状态图标。
                DownloadManager.State.Done,
                DownloadManager.State.AlreadyLocal -> Unit
            }
        }
    }
}
