package com.smartisan.music.data.settings

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.TrafficStats
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class TrafficQualityUsage(
    val quality: String,
    val songs: Int,
    val bytes: Long,
)

data class TrafficUsageSummary(
    val totalBytes: Long,
    val totalSongs: Int,
    val byQuality: List<TrafficQualityUsage>,
)

/**
 * 听歌流量真实统计：播放服务定时采样本 App UID 接收字节增量，
 * 按自然日 + 实际音质档位落盘。仅在线播放期间采样，本地播放不计。
 * 历史从本功能启用后开始累计，之前无记录不编造。
 */
internal object TrafficUsageStore {
    private const val PrefsName = "traffic_usage"
    private const val KeyLastRx = "last_rx"
    private const val KeyReminderEnabled = "reminder_enabled"
    private const val KeyReminderThresholdMb = "reminder_threshold_mb"
    private const val KeyReminderNotifiedMonth = "reminder_notified_month"

    private var pendingBytes = 0L
    private var pendingQuality: String? = null
    private var pendingDay: String? = null
    private var lastFlushMs = 0L
    private var countedMediaId: String? = null

    fun normalizeQuality(origin: String?): String? {
        if (origin.isNullOrBlank()) return null
        return when {
            origin.contains("本地") -> null
            origin.contains("超清母带") -> "超清母带"
            origin.contains("Hi-Res", ignoreCase = true) -> "Hi-Res"
            origin.contains("无损") -> "无损"
            origin.contains("极高") -> "极高（HQ）"
            origin.contains("较高") -> "较高"
            origin.contains("试听") -> "试听"
            origin.contains("标准") -> "标准"
            else -> origin.trim()
        }
    }

    /** 播放中采样；mediaId 变化且音质已知时记一首。 */
    @Synchronized
    fun sample(context: Context, mediaId: String?, origin: String?) {
        val quality = normalizeQuality(origin)
        val prefs = context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
        val rx = TrafficStats.getUidRxBytes(context.applicationInfo.uid)
        if (rx < 0) return
        val lastRx = prefs.getLong(KeyLastRx, -1L)
        val delta = when {
            lastRx < 0L -> 0L
            rx >= lastRx -> rx - lastRx
            else -> rx // 重启后计数器清零
        }
        prefs.edit().putLong(KeyLastRx, rx).apply()
        if (quality == null || mediaId == null) return
        val day = dayKey(System.currentTimeMillis())
        if (pendingQuality != quality || pendingDay != day) {
            flushLocked(context)
            pendingQuality = quality
            pendingDay = day
        }
        pendingBytes += delta
        if (countedMediaId != mediaId) {
            countedMediaId = mediaId
            val key = "songs|$day|$quality"
            prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
        }
        val now = System.currentTimeMillis()
        if (now - lastFlushMs >= 10_000L) {
            flushLocked(context)
            lastFlushMs = now
            maybeNotifyReminder(context)
        }
    }

    @Synchronized
    fun flush(context: Context) = flushLocked(context)

    private fun flushLocked(context: Context) {
        val quality = pendingQuality ?: return
        val day = pendingDay ?: return
        if (pendingBytes <= 0L) return
        val prefs = context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
        val key = "bytes|$day|$quality"
        prefs.edit().putLong(key, prefs.getLong(key, 0L) + pendingBytes).apply()
        pendingBytes = 0L
    }

    fun summary(context: Context, startMs: Long, endMs: Long): TrafficUsageSummary {
        flush(context)
        val prefs = context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
        val days = daysBetween(startMs, endMs)
        val byQuality = mutableMapOf<String, TrafficQualityUsage>()
        for ((key, value) in prefs.all) {
            val parts = key.split("|")
            if (parts.size != 3 || parts[1] !in days) continue
            val quality = parts[2]
            val current = byQuality[quality] ?: TrafficQualityUsage(quality, 0, 0L)
            byQuality[quality] = when (parts[0]) {
                "bytes" -> current.copy(bytes = current.bytes + (value as? Long ?: 0L))
                "songs" -> current.copy(songs = current.songs + (value as? Int ?: 0))
                else -> current
            }
        }
        val rows = byQuality.values
            .filter { it.bytes > 0L || it.songs > 0 }
            .sortedByDescending { it.bytes }
        return TrafficUsageSummary(
            totalBytes = rows.sumOf { it.bytes },
            totalSongs = rows.sumOf { it.songs },
            byQuality = rows,
        )
    }

    fun reminderEnabled(context: Context): Boolean =
        context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
            .getBoolean(KeyReminderEnabled, true)

    fun setReminderEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
            .edit().putBoolean(KeyReminderEnabled, enabled).apply()
    }

    fun reminderThresholdMb(context: Context): Int =
        context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
            .getInt(KeyReminderThresholdMb, 500)

    fun setReminderThresholdMb(context: Context, mb: Int) {
        context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
            .edit().putInt(KeyReminderThresholdMb, mb).apply()
    }

    private fun maybeNotifyReminder(context: Context) {
        if (!reminderEnabled(context)) return
        val calendar = Calendar.getInstance()
        val monthStart = calendar.apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val total = summary(context, monthStart, System.currentTimeMillis()).totalBytes
        val thresholdBytes = reminderThresholdMb(context).toLong() * 1024L * 1024L
        if (total < thresholdBytes) return
        val monthKey = SimpleDateFormat("yyyy-MM", Locale.US)
            .format(System.currentTimeMillis())
        val prefs = context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
        if (prefs.getString(KeyReminderNotifiedMonth, null) == monthKey) return
        prefs.edit().putString(KeyReminderNotifiedMonth, monthKey).apply()
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                "traffic_reminder",
                "流量使用提醒",
                NotificationManager.IMPORTANCE_DEFAULT,
            )
        )
        val notification = Notification.Builder(context, "traffic_reminder")
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("听歌流量提醒")
            .setContentText(
                "本月听歌流量已达 " + (total / 1048576.0).let {
                    String.format(Locale.US, "%.2f MB", it)
                }
            )
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(7301, notification) }
    }

    private fun dayKey(timeMs: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(timeMs)

    private fun daysBetween(startMs: Long, endMs: Long): Set<String> {
        val days = mutableSetOf<String>()
        val calendar = Calendar.getInstance().apply {
            timeInMillis = startMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        while (calendar.timeInMillis <= endMs) {
            days += dayKey(calendar.timeInMillis)
            calendar.add(Calendar.DAY_OF_YEAR, 1)
        }
        return days
    }
}
