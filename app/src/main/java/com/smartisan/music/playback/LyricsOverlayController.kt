package com.smartisan.music.playback

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import com.smartisan.music.data.settings.PlaybackSettings
import kotlin.math.roundToInt

/**
 * 状态栏歌词 + 桌面歌词悬浮窗（TYPE_APPLICATION_OVERLAY，需悬浮窗权限）。
 *
 * 状态栏歌词：透明底单行，位置/宽度/颜色按设置，仅播放时由服务传入行文本。
 * 桌面歌词：未锁定时半透明底可拖动（松手回调保存位置），锁定后透明底、
 * 不可触摸固定位置。无悬浮窗权限时两窗都不显示，授权后服务下一 tick 自动出现。
 */
internal class LyricsOverlayController(
    context: Context,
    private val onDesktopMoved: (Int, Int) -> Unit,
) {
    private val appContext = context.applicationContext
    private val windowManager =
        appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density = appContext.resources.displayMetrics.density

    private var statusView: TextView? = null
    private var statusParams: WindowManager.LayoutParams? = null
    private var desktopView: TextView? = null
    private var desktopParams: WindowManager.LayoutParams? = null
    private var desktopLockedApplied: Boolean? = null

    fun update(
        settings: PlaybackSettings,
        line: String?,
        translation: String? = null,
        isPlaying: Boolean,
    ) {
        val canOverlay = Settings.canDrawOverlays(appContext)
        updateStatusBar(settings, if (canOverlay && isPlaying) line else null)
        updateDesktop(
            settings,
            if (canOverlay) line else null,
            if (canOverlay) translation else null,
        )
    }

    fun destroy() {
        removeView(statusView)
        removeView(desktopView)
        statusView = null
        desktopView = null
        statusParams = null
        desktopParams = null
    }

    private fun removeView(view: View?) {
        if (view != null && view.parent != null) {
            runCatching { windowManager.removeView(view) }
        }
    }

    private fun screenWidthPx(): Int = appContext.resources.displayMetrics.widthPixels

    private fun baseParams(width: Int, height: Int, touchable: Boolean) =
        WindowManager.LayoutParams(
            width,
            height,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

    private fun updateStatusBar(settings: PlaybackSettings, line: String?) {
        if (!settings.statusBarLyricsEnabled || line.isNullOrBlank()) {
            statusView?.visibility = View.GONE
            return
        }
        val screenWidth = screenWidthPx()
        // 宽度比例 0..1 映射屏宽 20%..85%，左右为中心位置比例，
        // 上下比例映射 -4dp..20dp 纵向偏移（状态栏高度内微调）。
        val widthPx = (screenWidth * (0.20f + settings.statusBarLyricsWidth * 0.65f))
            .roundToInt()
        val centerX = screenWidth * settings.statusBarLyricsOffsetX
        val x = (centerX - widthPx / 2f).roundToInt()
            .coerceIn(0, (screenWidth - widthPx).coerceAtLeast(0))
        val y = ((-4f + settings.statusBarLyricsOffsetY * 24f) * density).roundToInt()
        val heightPx = (28f * density).roundToInt()

        val view = statusView ?: TextView(appContext).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            // 宽度短、歌词长时跑马灯横向滚动看全，不截断成省略号。
            ellipsize = TextUtils.TruncateAt.MARQUEE
            marqueeRepeatLimit = -1
            isSingleLine = true
            setHorizontallyScrolling(true)
            textSize = 13f
            setShadowLayer(3f, 0f, 1f, Color.argb(160, 0, 0, 0))
            includeFontPadding = false
        }.also { statusView = it }
        if (view.text.toString() != line) {
            view.text = line
            // 换行重启跑马灯，从头滚。
            view.isSelected = false
            view.isSelected = true
        }
        if (!view.isSelected) view.isSelected = true
        view.setTextColor(settings.statusBarLyricsColorArgb)

        val params = statusParams ?: baseParams(widthPx, heightPx, touchable = false)
            .also { statusParams = it }
        params.width = widthPx
        params.height = heightPx
        params.x = x
        params.y = y
        view.visibility = View.VISIBLE
        if (view.parent == null) {
            runCatching { windowManager.addView(view, params) }
        } else {
            runCatching { windowManager.updateViewLayout(view, params) }
        }
    }

    private fun updateDesktop(settings: PlaybackSettings, line: String?, translation: String?) {
        if (!settings.desktopLyricsEnabled || line.isNullOrBlank()) {
            desktopView?.visibility = View.GONE
            return
        }
        val screenWidth = screenWidthPx()
        val widthPx = (screenWidth * 0.92f).roundToInt()
        val locked = settings.desktopLyricsLocked

        val view = desktopView ?: TextView(appContext).apply {
            gravity = Gravity.CENTER
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            typeface = Typeface.DEFAULT_BOLD
            setShadowLayer(4f, 0f, 1f, Color.argb(200, 0, 0, 0))
            val padH = (16f * density).roundToInt()
            val padV = (10f * density).roundToInt()
            setPadding(padH, padV, padH, padV)
        }.also { created ->
            desktopView = created
            created.setOnTouchListener { _, event -> onDesktopTouch(event) }
        }
        view.textSize = settings.desktopLyricsFontSizeSp
        view.setTextColor(settings.desktopLyricsColorArgb)
        val showTranslation = settings.desktopLyricsShowTranslation &&
            !translation.isNullOrBlank() && translation != line
        val displayText: CharSequence = if (showTranslation) {
            SpannableString(line + "\n" + translation).apply {
                setSpan(
                    RelativeSizeSpan(0.72f),
                    line.length + 1,
                    length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
        } else {
            line
        }
        if (view.text.toString() != displayText.toString()) view.text = displayText
        // 未锁定：半透明底提示可拖；锁定：透明底只剩歌词。
        view.background = if (locked) {
            null
        } else {
            GradientDrawable().apply {
                cornerRadius = 14f * density
                setColor(Color.argb(120, 0, 0, 0))
            }
        }

        val params = desktopParams ?: baseParams(
            widthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            touchable = !locked,
        ).also {
            it.x = if (settings.desktopLyricsX >= 0) {
                settings.desktopLyricsX
            } else {
                (screenWidth - widthPx) / 2
            }
            it.y = if (settings.desktopLyricsY >= 0) {
                settings.desktopLyricsY
            } else {
                (appContext.resources.displayMetrics.heightPixels * 0.72f).roundToInt()
            }
            desktopParams = it
        }
        params.width = widthPx
        if (desktopLockedApplied != locked) {
            desktopLockedApplied = locked
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                if (locked) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0
        }
        view.visibility = View.VISIBLE
        if (view.parent == null) {
            runCatching { windowManager.addView(view, params) }
        } else {
            runCatching { windowManager.updateViewLayout(view, params) }
        }
    }

    private var dragStartRawX = 0f
    private var dragStartRawY = 0f
    private var dragStartParamX = 0
    private var dragStartParamY = 0

    private fun onDesktopTouch(event: MotionEvent): Boolean {
        val view = desktopView ?: return false
        val params = desktopParams ?: return false
        if (desktopLockedApplied == true) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragStartRawX = event.rawX
                dragStartRawY = event.rawY
                dragStartParamX = params.x
                dragStartParamY = params.y
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                params.x = dragStartParamX + (event.rawX - dragStartRawX).roundToInt()
                params.y = dragStartParamY + (event.rawY - dragStartRawY).roundToInt()
                runCatching { windowManager.updateViewLayout(view, params) }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                onDesktopMoved(params.x, params.y)
                return true
            }
        }
        return false
    }
}
