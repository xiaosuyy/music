package com.smartisan.music.playback

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.view.Choreographer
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

    // 状态栏歌词已应用状态缓存：服务每 300ms tick 一次，无变化时绝不
    // updateViewLayout / 重设文本，否则窗口重排会把横向滚动反复复位。
    private var statusLineApplied: String? = null
    private var statusWidthApplied = -1
    private var statusColorApplied: Int? = null
    private var statusGeometryApplied: List<Int>? = null
    // 窗口自愈：系统/ROM 可能悄悄移除悬浮窗（权限回收、后台限制），
    // view.parent 还在但已不 attached。记录挂载时间，超时未 attached
    // 就摘下重挂，避免歌词莫名消失后永不回来。
    private var statusAddedAtMs = 0L
    private var statusLastAssertMs = 0L
    private var desktopAddedAtMs = 0L
    private var desktopTextApplied: String? = null
    private var desktopColorApplied: Int? = null
    private var desktopFontApplied: Float? = null
    private var desktopWidthApplied = -1

    // 长句横向滚动：自绘 Choreographer 匀速滚动，不用 TextView 跑马灯
    // （跑马灯会被 tick 重排打断、卡顿复位，后半句永远滚不出来）。
    private val choreographer = Choreographer.getInstance()
    private var statusScrollOverflowPx = 0
    private var statusScrollStartNanos = 0L
    private var statusScrollRunning = false
    private val statusScrollFrame = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            val view = statusView
            if (!statusScrollRunning || view == null ||
                view.visibility != View.VISIBLE || statusScrollOverflowPx <= 0
            ) {
                statusScrollRunning = false
                return
            }
            if (statusScrollStartNanos == 0L) statusScrollStartNanos = frameTimeNanos
            val elapsedMs = (frameTimeNanos - statusScrollStartNanos) / 1_000_000L
            val scrollMs = (statusScrollOverflowPx / (45f * density) * 1000f)
                .toLong().coerceAtLeast(1200L)
            val cycleMs = STATUS_SCROLL_HOLD_START_MS + scrollMs +
                STATUS_SCROLL_HOLD_END_MS
            val phaseMs = elapsedMs % cycleMs
            val targetX = when {
                phaseMs < STATUS_SCROLL_HOLD_START_MS -> 0
                phaseMs < STATUS_SCROLL_HOLD_START_MS + scrollMs -> {
                    val fraction = (phaseMs - STATUS_SCROLL_HOLD_START_MS)
                        .toFloat() / scrollMs
                    (statusScrollOverflowPx * fraction).roundToInt()
                }
                else -> statusScrollOverflowPx
            }
            if (view.scrollX != targetX) view.scrollX = targetX
            choreographer.postFrameCallback(this)
        }
    }

    private fun stopStatusScroll(resetPosition: Boolean) {
        statusScrollRunning = false
        choreographer.removeFrameCallback(statusScrollFrame)
        if (resetPosition) statusView?.scrollX = 0
    }

    private fun restartStatusScroll(view: TextView, line: String, widthPx: Int) {
        stopStatusScroll(resetPosition = true)
        val textWidthPx = view.paint.measureText(line)
        statusScrollOverflowPx =
            (textWidthPx - widthPx + 2f * density).roundToInt()
        if (statusScrollOverflowPx <= 0) {
            statusScrollOverflowPx = 0
            view.gravity = Gravity.CENTER
            return
        }
        view.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        statusScrollStartNanos = 0L
        statusScrollRunning = true
        choreographer.postFrameCallback(statusScrollFrame)
    }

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
        stopStatusScroll(resetPosition = false)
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

    /**
     * 丢弃状态栏窗的旧 View/参数，下次 update 用全新 View 重新 add。
     * 系统/ROM 摘窗后旧 View 的 parent 可能还在、removeView 又抛错，
     * 只摘不换会让它永远挂不回去（歌词唱着消失且不再回来）。
     */
    private fun discardStatusView() {
        stopStatusScroll(resetPosition = false)
        removeView(statusView)
        statusView = null
        statusParams = null
        statusLineApplied = null
        statusWidthApplied = -1
        statusColorApplied = null
        statusGeometryApplied = null
        statusAddedAtMs = 0L
        statusLastAssertMs = 0L
        statusScrollOverflowPx = 0
    }

    private fun discardDesktopView() {
        removeView(desktopView)
        desktopView = null
        desktopParams = null
        desktopLockedApplied = null
        desktopAddedAtMs = 0L
        desktopTextApplied = null
        desktopColorApplied = null
        desktopFontApplied = null
        desktopWidthApplied = -1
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
            alpha = 1f
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                // 状态栏区域含刘海/挖孔时也允许绘制，避免被系统裁掉。
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        }

    private fun updateStatusBar(settings: PlaybackSettings, line: String?) {
        if (!settings.statusBarLyricsEnabled || line.isNullOrBlank()) {
            if (statusView?.visibility != View.GONE) {
                stopStatusScroll(resetPosition = true)
                statusView?.visibility = View.GONE
            }
            statusLineApplied = null
            // 再次显示时强制 updateViewLayout，避免 GONE 期间窗口被
            // 系统摘掉后只改 visibility 却不重排、歌词不回来。
            statusGeometryApplied = null
            return
        }
        // 窗口被系统摘掉的僵尸 View：parent 还在但长期不 attached，
        // 直接换全新 View，本 tick 就重新 add，不等下一轮。
        val existing = statusView
        if (existing != null && existing.parent != null &&
            !existing.isAttachedToWindow &&
            SystemClock.elapsedRealtime() - statusAddedAtMs > OverlayReattachGraceMs
        ) {
            discardStatusView()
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
        val heightPx = (maxOf(28f, 22f * appContext.resources.configuration.fontScale) * density)
            .roundToInt()

        val view = statusView ?: TextView(appContext).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            isSingleLine = true
            setHorizontallyScrolling(true)
            textSize = 13f
            setShadowLayer(3f, 0f, 1f, Color.argb(160, 0, 0, 0))
            includeFontPadding = false
        }.also { statusView = it }

        val lineChanged = statusLineApplied != line
        val widthChanged = statusWidthApplied != widthPx
        if (lineChanged) {
            view.text = line
            statusLineApplied = line
        }
        if (statusColorApplied != settings.statusBarLyricsColorArgb) {
            // 强制不透明，避免颜色 alpha 异常时歌词看不见。
            view.setTextColor(settings.statusBarLyricsColorArgb or 0xFF000000.toInt())
            statusColorApplied = settings.statusBarLyricsColorArgb
        }
        if (lineChanged || widthChanged || !statusScrollRunning &&
            statusScrollOverflowPx > 0
        ) {
            statusWidthApplied = widthPx
            restartStatusScroll(view, line, widthPx)
        }

        val geometry = listOf(widthPx, heightPx, x, y)
        val params = statusParams ?: baseParams(widthPx, heightPx, touchable = false)
            .also { statusParams = it }
        val nowMs = SystemClock.elapsedRealtime()
        view.alpha = 1f
        view.visibility = View.VISIBLE
        if (view.parent == null) {
            params.width = widthPx
            params.height = heightPx
            params.x = x
            params.y = y
            statusAddedAtMs = nowMs
            statusLastAssertMs = nowMs
            // 只有 add 成功才记几何；失败说明 View/令牌已坏，换全新
            // View 下一 tick 重试，不拿坏 View 反复 add。
            if (runCatching { windowManager.addView(view, params) }.isSuccess) {
                statusGeometryApplied = geometry
            } else {
                discardStatusView()
            }
        } else if (statusGeometryApplied != geometry ||
            nowMs - statusLastAssertMs >= OverlayAssertIntervalMs
        ) {
            // 几何变化才重排；另外周期做窗口存活断言：ROM 悄悄摘窗/
            // 令牌失效时 update 会抛错，换全新 View 下一 tick 重挂，
            // 避免 attached 假象下歌词永久消失。断言不改文本/scrollX，
            // 自定义滚动不复位。
            params.width = widthPx
            params.height = heightPx
            params.x = x
            params.y = y
            statusLastAssertMs = nowMs
            if (runCatching { windowManager.updateViewLayout(view, params) }.isSuccess) {
                statusGeometryApplied = geometry
            } else {
                discardStatusView()
            }
        }
    }

    private fun updateDesktop(settings: PlaybackSettings, line: String?, translation: String?) {
        if (!settings.desktopLyricsEnabled || line.isNullOrBlank()) {
            if (desktopView?.visibility != View.GONE) {
                desktopView?.visibility = View.GONE
            }
            desktopTextApplied = null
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
        if (desktopFontApplied != settings.desktopLyricsFontSizeSp) {
            view.textSize = settings.desktopLyricsFontSizeSp
            desktopFontApplied = settings.desktopLyricsFontSizeSp
        }
        if (desktopColorApplied != settings.desktopLyricsColorArgb) {
            view.setTextColor(settings.desktopLyricsColorArgb)
            desktopColorApplied = settings.desktopLyricsColorArgb
        }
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
        if (desktopTextApplied != displayText.toString()) {
            view.text = displayText
            desktopTextApplied = displayText.toString()
        }
        // 未锁定：半透明底提示可拖；锁定：透明底只剩歌词。
        // 只在锁定状态变化时换背景，tick 不反复新建 drawable 重排。
        if (desktopLockedApplied != locked) {
            view.background = if (locked) {
                null
            } else {
                GradientDrawable().apply {
                    cornerRadius = 14f * density
                    setColor(Color.argb(120, 0, 0, 0))
                }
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
        val widthChanged = desktopWidthApplied != widthPx
        params.width = widthPx
        desktopWidthApplied = widthPx
        if (desktopLockedApplied != locked) {
            desktopLockedApplied = locked
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                if (locked) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0
        }
        if (view.parent != null && !view.isAttachedToWindow &&
            SystemClock.elapsedRealtime() - desktopAddedAtMs > OverlayReattachGraceMs
        ) {
            // 僵尸窗换全新 View，下一 tick 重挂（同状态栏窗）。
            discardDesktopView()
            return
        }
        if (view.visibility != View.VISIBLE) view.visibility = View.VISIBLE
        if (view.parent == null) {
            desktopAddedAtMs = SystemClock.elapsedRealtime()
            if (runCatching { windowManager.addView(view, params) }.isFailure) {
                discardDesktopView()
            }
        } else if (widthChanged &&
            runCatching { windowManager.updateViewLayout(view, params) }.isFailure
        ) {
            discardDesktopView()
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

private const val OverlayReattachGraceMs = 1_500L
private const val OverlayAssertIntervalMs = 4_000L
private const val STATUS_SCROLL_HOLD_START_MS = 700L
private const val STATUS_SCROLL_HOLD_END_MS = 900L
