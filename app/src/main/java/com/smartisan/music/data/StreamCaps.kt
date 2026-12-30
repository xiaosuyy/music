package com.smartisan.music.data

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * 限量读取：最多读 maxBytes，超限返回 null。
 * 避免服务端/文件返回超大内容时整包读入内存 OOM（上限检查必须在读的过程中）。
 */
internal fun InputStream.readBytesCapped(maxBytes: Int): ByteArray? {
    val out = ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
    val buffer = ByteArray(16 * 1024)
    var total = 0
    while (true) {
        val read = read(buffer)
        if (read < 0) break
        total += read
        if (total > maxBytes) return null
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}
