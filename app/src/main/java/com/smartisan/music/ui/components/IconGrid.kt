package com.smartisan.music.ui.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
import kotlin.math.sin

/**
 * 手绘图标统一几何层：所有图标都在 24 单位网格上设计，线条图标描边
 * 1.65/24、圆角端点/拐角，内容光学边界约 3.5..20.5，保证不同图标
 * 并排时视觉重量与比例一致。坐标一律用网格单位传入，这里换算像素。
 */
internal class IconGrid(size: Size) {
    private val unit: Float = size.minDimension / 24f
    private val originX: Float = (size.width - 24f * unit) / 2f
    private val originY: Float = (size.height - 24f * unit) / 2f

    fun x(value: Float): Float = originX + value * unit

    fun y(value: Float): Float = originY + value * unit

    fun offset(x: Float, y: Float): Offset = Offset(x(x), y(y))

    fun length(value: Float): Float = value * unit

    fun stroke(widthUnits: Float = IconStrokeUnits): Stroke =
        Stroke(width = length(widthUnits), cap = StrokeCap.Round, join = StrokeJoin.Round)

    /** 网格坐标路径构建：move/line/cubic/quad/arc 全部用网格单位。 */
    fun path(block: GridPath.() -> Unit): Path = GridPath(this).apply(block).path

    fun heartPath(): Path = path {
        moveTo(12f, 20.5f)
        cubicTo(12f, 20.5f, 3.5f, 15.2f, 3.5f, 9.3f)
        cubicTo(3.5f, 6.2f, 5.8f, 4f, 8.4f, 4f)
        cubicTo(10f, 4f, 11.3f, 4.8f, 12f, 6f)
        cubicTo(12.7f, 4.8f, 14f, 4f, 15.6f, 4f)
        cubicTo(18.2f, 4f, 20.5f, 6.2f, 20.5f, 9.3f)
        cubicTo(20.5f, 15.2f, 12f, 20.5f, 12f, 20.5f)
        close()
    }

    /** 云朵轮廓（底边平直），网盘/上传共用，箭头由调用方叠加。 */
    fun cloudPath(): Path = path {
        moveTo(6.8f, 18.2f)
        cubicTo(4.6f, 18.2f, 3f, 16.5f, 3f, 14.4f)
        cubicTo(3f, 12.5f, 4.4f, 11f, 6.2f, 10.7f)
        cubicTo(6.7f, 7.8f, 9.2f, 5.8f, 12.2f, 5.8f)
        cubicTo(14.9f, 5.8f, 17.1f, 7.5f, 17.9f, 10f)
        cubicTo(19.9f, 10.3f, 21.3f, 11.9f, 21.3f, 13.9f)
        cubicTo(21.3f, 16.2f, 19.5f, 18.2f, 17.2f, 18.2f)
        close()
    }

    /** 播放三角（圆角靠描边 join 柔化，调用方 fill+stroke 同色）。 */
    fun playPath(left: Float, top: Float, right: Float, bottom: Float): Path = path {
        moveTo(left, top)
        lineTo(right, (top + bottom) / 2f)
        lineTo(left, bottom)
        close()
    }

    fun starPath(centerX: Float, centerY: Float, outer: Float, inner: Float): Path = path {
        for (i in 0 until 10) {
            val angle = -Math.PI / 2 + i * Math.PI / 5
            val radius = if (i % 2 == 0) outer else inner
            val px = centerX + (radius * cos(angle)).toFloat()
            val py = centerY + (radius * sin(angle)).toFloat()
            if (i == 0) moveTo(px, py) else lineTo(px, py)
        }
        close()
    }

    /** 齿轮外轮廓：梯形齿 + 齿谷，圆角靠描边 join 柔化。 */
    fun gearPath(teeth: Int, outer: Float, valley: Float): Path = path {
        val step = 360f / teeth
        for (i in 0 until teeth) {
            val center = i * step
            val corners = listOf(
                center - step * 0.36f to valley,
                center - step * 0.24f to outer,
                center + step * 0.24f to outer,
                center + step * 0.36f to valley,
            )
            corners.forEachIndexed { index, (degrees, radius) ->
                val angle = Math.toRadians(degrees.toDouble())
                val px = 12f + (radius * cos(angle)).toFloat()
                val py = 12f + (radius * sin(angle)).toFloat()
                if (i == 0 && index == 0) moveTo(px, py) else lineTo(px, py)
            }
        }
        close()
    }

    /** 月牙：外圆弧 + 内切圆弧，两尖在右侧。 */
    fun moonPath(): Path = path {
        moveTo(19.03f, 16.56f)
        arcTo(left = 2.7f, top = 3.2f, right = 20.3f, bottom = 20.8f, start = 31.2f, sweep = 244.4f)
        arcTo(left = 9f, top = 2f, right = 24f, bottom = 17f, start = 236.5f, sweep = -166.1f)
        close()
    }

    inner class GridPath internal constructor(private val grid: IconGrid) {
        val path: Path = Path()

        fun moveTo(x: Float, y: Float) = path.moveTo(grid.x(x), grid.y(y))

        fun lineTo(x: Float, y: Float) = path.lineTo(grid.x(x), grid.y(y))

        fun cubicTo(
            x1: Float,
            y1: Float,
            x2: Float,
            y2: Float,
            x3: Float,
            y3: Float,
        ) = path.cubicTo(grid.x(x1), grid.y(y1), grid.x(x2), grid.y(y2), grid.x(x3), grid.y(y3))

        fun quadraticTo(x1: Float, y1: Float, x2: Float, y2: Float) =
            path.quadraticBezierTo(grid.x(x1), grid.y(y1), grid.x(x2), grid.y(y2))

        fun arcTo(
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            start: Float,
            sweep: Float,
        ) = path.arcTo(
            Rect(grid.x(left), grid.y(top), grid.x(right), grid.y(bottom)),
            start,
            sweep,
            false,
        )

        fun close() = path.close()
    }
}

internal const val IconStrokeUnits: Float = 1.65f

internal fun DrawScope.iconGrid(): IconGrid = IconGrid(size)

internal fun DrawScope.gridLine(
    grid: IconGrid,
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
    color: Color,
    widthUnits: Float = IconStrokeUnits,
) {
    drawLine(
        color,
        grid.offset(x1, y1),
        grid.offset(x2, y2),
        strokeWidth = grid.length(widthUnits),
        cap = StrokeCap.Round,
    )
}

/** 折线（箭头/对勾/返回等）：圆角拐角一次画完，避免分段接头粗细不一。 */
internal fun DrawScope.gridPolyline(
    grid: IconGrid,
    points: List<Pair<Float, Float>>,
    color: Color,
    widthUnits: Float = IconStrokeUnits,
) {
    val path = grid.path {
        points.forEachIndexed { index, (px, py) ->
            if (index == 0) moveTo(px, py) else lineTo(px, py)
        }
    }
    drawPath(path, color, style = grid.stroke(widthUnits))
}

internal fun DrawScope.gridCircle(
    grid: IconGrid,
    centerX: Float,
    centerY: Float,
    radius: Float,
    color: Color,
    filled: Boolean = false,
    widthUnits: Float = IconStrokeUnits,
) {
    if (filled) {
        drawCircle(color, grid.length(radius), grid.offset(centerX, centerY))
    } else {
        drawCircle(
            color,
            grid.length(radius),
            grid.offset(centerX, centerY),
            style = grid.stroke(widthUnits),
        )
    }
}

internal fun DrawScope.gridPath(
    grid: IconGrid,
    path: Path,
    color: Color,
    filled: Boolean = false,
    widthUnits: Float = IconStrokeUnits,
) {
    if (filled) {
        drawPath(path, color)
        // 同色圆角描边柔化尖角（三角/星形/齿轮），不改变光学尺寸。
        drawPath(path, color, style = grid.stroke(widthUnits))
    } else {
        drawPath(path, color, style = grid.stroke(widthUnits))
    }
}

internal fun DrawScope.gridRoundRect(
    grid: IconGrid,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    radius: Float,
    color: Color,
    filled: Boolean = false,
    widthUnits: Float = IconStrokeUnits,
) {
    if (filled) {
        drawRoundRect(
            color,
            topLeft = grid.offset(left, top),
            size = Size(grid.length(width), grid.length(height)),
            cornerRadius = CornerRadius(grid.length(radius)),
        )
    } else {
        drawRoundRect(
            color,
            topLeft = grid.offset(left, top),
            size = Size(grid.length(width), grid.length(height)),
            cornerRadius = CornerRadius(grid.length(radius)),
            style = grid.stroke(widthUnits),
        )
    }
}
