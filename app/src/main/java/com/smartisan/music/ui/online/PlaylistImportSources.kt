package com.smartisan.music.ui.online

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import java.nio.charset.Charset
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** 图片导入：ML Kit 中文 OCR 识别截图文字行（歌单截图/歌名列表）。 */
internal suspend fun recognizePlaylistImageLines(context: Context, uri: Uri): List<String> {
    val bitmap = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input)
        } ?: error("无法读取这张图片")
    }
    val recognizer = TextRecognition.getClient(
        ChineseTextRecognizerOptions.Builder().build()
    )
    try {
        val text = suspendCancellableCoroutine { continuation ->
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { result ->
                    if (continuation.isActive) continuation.resume(result)
                }
                .addOnFailureListener { error ->
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
        }
        return text.textBlocks.flatMap { block -> block.lines.map { it.text } }
            .map { it.trim() }
            .filter { it.isNotBlank() }
    } finally {
        recognizer.close()
        bitmap.recycle()
    }
}

/**
 * 本地文件导入：读 txt/m3u/m3u8/csv 文本（上限 2MB，UTF-8 失败回退
 * GB18030），解析成「歌名 - 歌手」行。m3u 取 #EXTINF 标题，
 * 无标题时用文件名（去扩展名）。
 */
internal suspend fun readPlaylistFileLines(
    context: Context,
    uri: Uri,
): Pair<String, List<String>> = withContext(Dispatchers.IO) {
    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
        val buffer = ByteArray(2 * 1024 * 1024 + 1)
        var total = 0
        while (true) {
            val read = input.read(buffer, total, buffer.size - total)
            if (read < 0) break
            total += read
            if (total > 2 * 1024 * 1024) error("文件太大（上限 2MB）")
        }
        buffer.copyOf(total)
    } ?: error("无法读取这个文件")
    val text = runCatching {
        String(bytes, Charsets.UTF_8).also {
            if (it.contains('\uFFFD')) error("not utf8")
        }
    }.getOrElse { String(bytes, Charset.forName("GB18030")) }
    val displayName = queryDisplayName(context, uri)
    val playlistName = displayName.substringBeforeLast('.').ifBlank { "导入的歌单" }
    val lines = mutableListOf<String>()
    text.lineSequence().forEach { raw ->
        val line = raw.trim()
        when {
            line.isBlank() -> Unit
            line.startsWith("#EXTINF", ignoreCase = true) -> {
                val title = line.substringAfter(',', "").trim()
                if (title.isNotBlank()) lines += title
            }
            line.startsWith("#") -> Unit
            line.startsWith("http://") || line.startsWith("https://") -> {
                // m3u 里的直链不是歌名，跳过；网易链接走链接导入。
                if (line.contains("music.163.com")) lines += line
            }
            else -> {
                // csv：取前两列拼成「歌名 - 歌手」。
                val parts = line.split(',', '\t').map { it.trim().trim('"') }
                    .filter { it.isNotBlank() }
                lines += if (parts.size >= 2) parts[0] + " - " + parts[1] else line
            }
        }
    }
    playlistName to lines
}

private fun queryDisplayName(context: Context, uri: Uri): String {
    return runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0).orEmpty() else ""
        }.orEmpty()
    }.getOrDefault("")
}
