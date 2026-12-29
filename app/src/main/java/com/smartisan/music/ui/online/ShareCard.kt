package com.smartisan.music.ui.online

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 官方方式分享：生成分享卡片图（封面 + 标题 + 副标题 + 链接），
 * 以图片分享并附链接文本；复制链接单独保留。
 */
internal fun shareCard(
    context: Context,
    title: String,
    subtitle: String,
    coverUrl: String?,
    link: String,
) {
    CoroutineScope(Dispatchers.Main).launch {
        val bitmap = withContext(Dispatchers.IO) {
            runCatching { buildShareCardBitmap(title, subtitle, coverUrl, link) }.getOrNull()
        }
        if (bitmap == null) {
            sharePlainText(context, "$title - $subtitle\n$link")
            return@launch
        }
        val uri = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.cacheDir, "share").apply { mkdirs() }
                val file = File(dir, "share-card.png")
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                FileProvider.getUriForFile(
                    context,
                    context.packageName + ".fileprovider",
                    file,
                )
            }.getOrNull()
        }
        if (uri == null) {
            sharePlainText(context, "$title - $subtitle\n$link")
            return@launch
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "$title - $subtitle\n$link")
            clipData = ClipData.newRawUri(title, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(
                Intent.createChooser(intent, "分享").apply {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
            )
        }.onFailure { showOnlineToast(context, "没有可用的分享应用") }
    }
}

internal fun copyShareLink(context: Context, link: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("link", link))
    showOnlineToast(context, "链接已复制")
}

private fun sharePlainText(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching { context.startActivity(Intent.createChooser(intent, "分享")) }
        .onFailure { showOnlineToast(context, "没有可用的分享应用") }
}

private fun buildShareCardBitmap(
    title: String,
    subtitle: String,
    coverUrl: String?,
    link: String,
): Bitmap {
    val width = 900
    val height = 1200
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(Color.rgb(24, 24, 28))

    val cover = coverUrl?.let { loadBitmap(it) }
    val coverRect = RectF(60f, 60f, width - 60f, 60f + (width - 120f))
    val clip = android.graphics.Path().apply {
        addRoundRect(coverRect, 36f, 36f, android.graphics.Path.Direction.CW)
    }
    canvas.save()
    canvas.clipPath(clip)
    if (cover != null) {
        val src = centerCropRect(cover.width, cover.height)
        canvas.drawBitmap(cover, src, coverRect, Paint(Paint.FILTER_BITMAP_FLAG))
    } else {
        canvas.drawColor(Color.rgb(52, 52, 60))
    }
    canvas.restore()

    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 52f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(190, 190, 198)
        textSize = 38f
    }
    val linkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(150, 150, 160)
        textSize = 30f
    }
    canvas.drawText(ellipsize(title, titlePaint, width - 120f), 60f, 960f, titlePaint)
    canvas.drawText(ellipsize(subtitle, subPaint, width - 120f), 60f, 1024f, subPaint)
    canvas.drawText(ellipsize(link, linkPaint, width - 120f), 60f, 1110f, linkPaint)
    return bitmap
}

private fun centerCropRect(w: Int, h: Int): Rect {
    val size = minOf(w, h)
    val left = (w - size) / 2
    val top = (h - size) / 2
    return Rect(left, top, left + size, top + size)
}

private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
    if (paint.measureText(text) <= maxWidth) return text
    var end = text.length
    while (end > 0 && paint.measureText(text.substring(0, end) + "…") > maxWidth) end--
    return text.substring(0, end) + "…"
}

private fun loadBitmap(url: String): Bitmap? {
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.connectTimeout = 8000
    connection.readTimeout = 8000
    connection.instanceFollowRedirects = true
    return connection.inputStream.use { BitmapFactory.decodeStream(it) }
}
