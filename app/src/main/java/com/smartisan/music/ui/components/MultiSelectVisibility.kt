package com.smartisan.music.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 多选底栏可见计数：任一多选底栏在场时壳层隐藏播放条，
 * 退出多选（底栏消失）后播放条自动恢复。
 */
internal object MultiSelectVisibility {
    private val _activeCount = MutableStateFlow(0)
    val activeCount: StateFlow<Int> = _activeCount.asStateFlow()

    fun acquire() {
        _activeCount.update { it + 1 }
    }

    fun release() {
        _activeCount.update { (it - 1).coerceAtLeast(0) }
    }
}

/** 多选底栏内调用：底栏存在期间上报，消失即释放。 */
@Composable
internal fun ReportMultiSelectActive() {
    DisposableEffect(Unit) {
        MultiSelectVisibility.acquire()
        onDispose { MultiSelectVisibility.release() }
    }
}
