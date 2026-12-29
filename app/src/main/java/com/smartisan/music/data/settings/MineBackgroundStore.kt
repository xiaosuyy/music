package com.smartisan.music.data.settings

import android.content.Context
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 我的页背景图本地换图：选图存 app 私有目录即时生效，不依赖服务端
 * backgroundUrl 同步（服务端绑定传播慢/不实时）。清除后恢复服务端背景。
 * [version] 供我的页/资料页订阅，保存/清除后立刻重组。
 */
object MineBackgroundStore {
    private const val FileName = "mine_background.jpg"

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    private fun file(context: Context): File =
        File(context.applicationContext.filesDir, FileName)

    fun hasLocal(context: Context): Boolean =
        runCatching { file(context).let { it.exists() && it.length() > 0L } }
            .getOrDefault(false)

    fun localPath(context: Context): String? =
        if (hasLocal(context)) file(context).absolutePath else null

    /** 保存选图 JPEG 字节，成功后 bump version 触发即时刷新。 */
    fun save(context: Context, jpeg: ByteArray): Boolean =
        runCatching {
            val target = file(context)
            val temp = File(target.parentFile, "$FileName.tmp")
            temp.writeBytes(jpeg)
            if (!temp.renameTo(target)) {
                target.writeBytes(jpeg)
                temp.delete()
            }
            _version.value += 1
            true
        }.getOrDefault(false)

    /** 清除本地背景，恢复显示服务端背景图。 */
    fun clear(context: Context) {
        runCatching { file(context).delete() }
        _version.value += 1
    }
}
