package com.smartisan.music.ui.online

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.smartisan.music.ui.theme.LocalMusicColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * 「我的」页下雪：多层景深细雪粒子（池复用）+ 音乐框顶部细粒度高度图堆积。
 *
 * 积雪本体画在音乐框 stickyHeader 内部（[MineSnowPile]，锚定框顶、向上溢出绘制），
 * 因此滚动、吸顶、下拉 overscroll 图层平移时都与框严格同行，不浮空；
 * 全页覆盖层（[MineSnowOverlay]）只画飘雪与崩落雪块，落点坐标逐帧轮询框位置。
 *
 * 堆积缓慢：单片落雪只加一层薄薄的高斯 mound，约一两分钟堆到崩落量级；
 * 坡度松弛 + 扩散平滑让表面成软丘，绘制带微起伏、羽化边缘与影层次。
 * 纯 Canvas 不拦截触摸；离开我的页组合销毁，帧循环随之停止。
 */
internal class MineSnowEngine {
    // 雪花池：定长数组复用，逐帧零分配。数量多、单片小，五档景深。
    private val flakeCount = 260
    private val fx = FloatArray(flakeCount)
    private val fy = FloatArray(flakeCount)
    private val fr = FloatArray(flakeCount)
    private val fSpeed = FloatArray(flakeCount)
    private val fPhase = FloatArray(flakeCount)
    private val fSwayAmp = FloatArray(flakeCount)
    private val fSwayFreq = FloatArray(flakeCount)
    private val fAlpha = FloatArray(flakeCount)
    private val fDepth = FloatArray(flakeCount) // 0 远 … 1 近
    // 圆弧段滑落状态：落到框顶圆弧的雪花不积存，带向外速度滑下框侧。
    private val fSlideVx = FloatArray(flakeCount)
    private val fSlidingOff = BooleanArray(flakeCount)

    // 崩落雪块池。
    private val clumpCount = 36
    private val cx = FloatArray(clumpCount)
    private val cy = FloatArray(clumpCount)
    private val cvx = FloatArray(clumpCount)
    private val cvy = FloatArray(clumpCount)
    private val cr = FloatArray(clumpCount)
    private val cAlpha = FloatArray(clumpCount)
    private val cDecay = FloatArray(clumpCount)
    private val cActive = BooleanArray(clumpCount)

    // 积雪高度图：每列高度（px），列宽约 2.5dp，细粒度。
    private var heights = FloatArray(0)
    private var colWidth = 1f

    private var width = 0f
    private var height = 0f
    private var density = 1f
    private var initialized = false
    private var timeSec = 0f
    private var nextCollapseAt = 0f
    private val random = Random(System.nanoTime())

    private fun respawn(i: Int, anywhere: Boolean) {
        // 景深偏向远层：小雪花占多数，近层大而稀。
        val depth = random.nextFloat().let { it * it } // 平方分布偏小
        fDepth[i] = depth
        fr[i] = (0.55f + depth * 1.75f) * (0.8f + random.nextFloat() * 0.45f) * density
        fSpeed[i] = (17f + depth * 46f) * (0.75f + random.nextFloat() * 0.55f) * density
        fSwayAmp[i] = (4f + depth * 13f) * (0.6f + random.nextFloat() * 0.8f) * density
        fSwayFreq[i] = 0.55f + random.nextFloat() * 1.15f
        fPhase[i] = random.nextFloat() * (2f * PI).toFloat()
        fAlpha[i] = (0.30f + depth * 0.62f) * (0.75f + random.nextFloat() * 0.25f)
        fSlideVx[i] = 0f
        fSlidingOff[i] = false
        fx[i] = random.nextFloat() * max(width, 1f)
        fy[i] = if (anywhere) random.nextFloat() * max(height, 1f)
        else -fr[i] * 2f - random.nextFloat() * 30f * density
    }

    fun resize(w: Float, h: Float, dens: Float) {
        if (w <= 0f || h <= 0f) return
        density = dens
        val sizeChanged = w != width || h != height
        width = w
        height = h
        val cols = max(48, (w / (2.5f * dens)).toInt())
        if (cols != heights.size) {
            val old = heights
            heights = FloatArray(cols)
            if (old.isNotEmpty()) {
                for (i in heights.indices) {
                    heights[i] = old[(i.toFloat() / cols * old.size).toInt()
                        .coerceIn(0, old.lastIndex)]
                }
            } else {
                seedInitialPile()
            }
        }
        colWidth = w / heights.size
        if (!initialized) {
            initialized = true
            for (i in 0 until flakeCount) respawn(i, anywhere = true)
        } else if (sizeChanged) {
            for (i in 0 until flakeCount) {
                if (fx[i] > width) fx[i] = random.nextFloat() * width
            }
        }
    }

    /**
     * 进页面预置一层自然薄积雪：基底约 2.4dp + 多层正弦起伏 + 几处随机软丘，
     * 之后落雪再慢慢增厚、崩落，不从零开始堆。
     */
    private fun seedInitialPile() {
        if (heights.isEmpty()) return
        val phase1 = random.nextFloat() * 6.28f
        val phase2 = random.nextFloat() * 6.28f
        val phase3 = random.nextFloat() * 6.28f
        // 随机软丘：位置/宽度/高度各异。
        val mounds = Array(5) {
            floatArrayOf(
                random.nextFloat(), // 相对位置 0..1
                0.06f + random.nextFloat() * 0.13f, // 相对宽度
                0.7f + random.nextFloat() * 1.5f, // 高度 dp
            )
        }
        for (i in heights.indices) {
            val t = i.toFloat() / max(1, heights.size - 1)
            var h = 2.4f +
                sin(t * 9.4f + phase1) * 0.55f +
                sin(t * 23.7f + phase2) * 0.32f +
                sin(t * 51.3f + phase3) * 0.16f
            for (m in mounds) {
                val d = (t - m[0]) / m[1]
                h += m[2] * exp(-d * d * 2.2f)
            }
            heights[i] = h.coerceIn(1.1f, 5.2f) * density * supportEnvelope((i + 0.5f) * colWidthSeed())
        }
    }

    private fun colWidthSeed(): Float =
        if (heights.isEmpty()) 1f else width / heights.size

    /**
     * 积雪支撑包络：音乐框顶两端是 16dp 圆弧，圆弧段不能堆雪——
     * 包络在圆弧段恒为 0，只在中间平段为 1，平段靠圆弧一侧用约 24dp
     * 平滑收尾（smoothstep），雪堆自然羽化结束在圆弧起点，不压圆弧。
     */
    private fun supportEnvelope(x: Float): Float {
        val radius = CORNER_RADIUS_DP * density
        val feather = 24f * density
        val flatDist = min(x, width - x) - radius // 距圆弧起点的平段距离
        if (flatDist <= 0f) return 0f
        val t = (flatDist / feather).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** 圆弧段表面 y（相对框顶线向下为正的偏移）；平段返回 0。 */
    private fun arcDropAt(x: Float): Float {
        val radius = CORNER_RADIUS_DP * density
        val dx = when {
            x < radius -> radius - x
            x > width - radius -> x - (width - radius)
            else -> return 0f
        }.coerceIn(0f, radius)
        return radius - kotlin.math.sqrt(radius * radius - dx * dx)
    }

    private fun heightAt(x: Float): Float {
        if (heights.isEmpty()) return 0f
        // 列间线性插值，落点表面连续不跳格。
        val pos = (x / colWidth - 0.5f).coerceIn(0f, (heights.size - 1).toFloat())
        val i = pos.toInt()
        val frac = pos - i
        val a = heights[i]
        val b = heights[min(i + 1, heights.lastIndex)]
        return a + (b - a) * frac
    }

    /**
     * 落雪加 mound：高斯形薄层（σ≈4.5dp），振幅小——堆积慢而匀，
     * 不再一落一坨。近层大雪花贡献略多。
     */
    private fun addMound(x: Float, depth: Float) {
        if (heights.isEmpty()) return
        val maxH = MAX_PILE_DP * density
        val amplitude = (0.055f + depth * 0.085f) * density
        val sigma = 4.5f * density
        val reach = (sigma * 2.6f / colWidth).toInt() + 1
        val center = (x / colWidth).toInt()
        for (c in (center - reach)..(center + reach)) {
            if (c !in heights.indices) continue
            val cx = (c + 0.5f) * colWidth
            val dx = cx - x
            val w = exp(-(dx * dx) / (2f * sigma * sigma))
            // 圆弧段包络为 0：落雪不积存；收尾段按包络限高。
            val cap = maxH * supportEnvelope(cx)
            heights[c] = min(cap, heights[c] + amplitude * w * supportEnvelope(cx))
        }
    }

    /**
     * 坡度松弛 + 轻扩散：相邻列高差超过安息角时向低处挪一小部分，
     * 再做一遍三点平滑，表面成连绵软丘、无尖刺无台阶。
     */
    private fun relax(dt: Float) {
        if (heights.size < 2) return
        val maxSlope = 0.42f * density // 每 2.5dp 列允许高差
        val rate = (dt * 2.4f).coerceIn(0f, 0.5f)
        for (i in 0 until heights.lastIndex) {
            val diff = heights[i] - heights[i + 1]
            if (diff > maxSlope) {
                val move = (diff - maxSlope) * rate
                heights[i] -= move
                heights[i + 1] += move
            } else if (-diff > maxSlope) {
                val move = (-diff - maxSlope) * rate
                heights[i] += move
                heights[i + 1] -= move
            }
        }
        // 扩散平滑（原地近似，量小不塌堆）。
        var prev = heights[0]
        for (i in 1 until heights.lastIndex) {
            val cur = heights[i]
            heights[i] = cur + (prev + heights[i + 1] - 2f * cur) * 0.06f
            prev = cur
        }
        // 松弛/扩散不得把雪推上圆弧：逐列按支撑包络限高，圆弧段清零。
        val maxH = MAX_PILE_DP * density
        for (i in heights.indices) {
            val cap = maxH * supportEnvelope((i + 0.5f) * colWidth)
            if (heights[i] > cap) heights[i] = cap
        }
    }

    /** 随机一小段崩落：扣减该段高度（边缘渐变），生成雪块粒子掉落。 */
    private fun collapse(boxTop: Float) {
        if (heights.isEmpty()) return
        val threshold = COLLAPSE_DP * density
        var center = -1
        // 崩落只发生在中间平段的厚雪处，不选圆弧/收尾段。
        val marginCols = ((CORNER_RADIUS_DP + 10f) * density / colWidth).toInt()
        repeat(16) {
            if (heights.size <= marginCols * 2) return@repeat
            val c = marginCols + random.nextInt(heights.size - marginCols * 2)
            if (heights[c] >= threshold) {
                center = c
                return@repeat
            }
        }
        if (center < 0) {
            var best = 0
            for (i in heights.indices) if (heights[i] > heights[best]) best = i
            if (heights[best] < threshold) return
            center = best
        }
        val halfCols = max(4, ((16f + random.nextFloat() * 22f) * density / colWidth).toInt())
        val dropRatio = 0.38f + random.nextFloat() * 0.28f
        var spawned = 0
        for (c in (center - halfCols)..(center + halfCols)) {
            if (c !in heights.indices) continue
            val t = abs(c - center).toFloat() / (halfCols + 1)
            val falloff = (1f - t * t).coerceIn(0f, 1f)
            val removed = heights[c] * dropRatio * falloff
            heights[c] -= removed
            if (removed > 0.7f * density && c % 3 == 0) {
                spawnClump(
                    x = (c + 0.5f) * colWidth,
                    y = boxTop - heights[c],
                    r = (1.7f + removed / density * 0.42f) * density,
                )
                spawned++
            }
        }
        if (spawned == 0) {
            spawnClump((center + 0.5f) * colWidth, boxTop - heights[center], 2.6f * density)
        }
    }

    private fun spawnClump(
        x: Float, y: Float, r: Float,
        vx: Float? = null, vy: Float? = null,
        alpha: Float = 0.95f, decay: Float = 0.5f,
    ) {
        for (i in 0 until clumpCount) {
            if (cActive[i]) continue
            cActive[i] = true
            cx[i] = x + (random.nextFloat() - 0.5f) * 5f * density
            cy[i] = y
            cvx[i] = vx ?: (random.nextFloat() - 0.5f) * 18f * density
            cvy[i] = vy ?: (4f + random.nextFloat() * 16f) * density
            cr[i] = r * (0.7f + random.nextFloat() * 0.65f)
            cAlpha[i] = alpha
            cDecay[i] = decay
            return
        }
    }

    fun step(dt: Float, boxTop: Float?) {
        if (!initialized || width <= 0f) return
        timeSec += dt
        // 微风：两层正弦叠加的缓慢阵风，近层雪花受风更明显。
        val wind = (sin(timeSec * 0.21f) * 7f + sin(timeSec * 0.073f + 1.7f) * 5f) * density
        for (i in 0 until flakeCount) {
            val prevY = fy[i]
            // 下落速度带轻微呼吸感，不匀速直坠。
            val flutter = 1f + sin(timeSec * fSwayFreq[i] * 1.6f + fPhase[i] * 2f) * 0.14f
            if (fSlidingOff[i]) {
                // 已从圆弧滑落：向外漂移 + 加速下坠，绕过框顶不再碰撞。
                fSpeed[i] += 260f * density * dt
                fy[i] += fSpeed[i] * dt
                fx[i] += fSlideVx[i] * dt
                if (fy[i] - fr[i] > height) respawn(i, anywhere = false)
                continue
            }
            fy[i] += fSpeed[i] * flutter * dt
            val swayVel = cos(timeSec * fSwayFreq[i] + fPhase[i]) * fSwayAmp[i] * fSwayFreq[i]
            fx[i] += (wind * (0.35f + fDepth[i] * 0.65f) + swayVel * 0.5f) * dt
            if (fx[i] < -8f) fx[i] += width + 16f
            if (fx[i] > width + 8f) fx[i] -= width + 16f
            val arcDrop = if (boxTop != null) arcDropAt(fx[i]) else 0f
            if (boxTop != null && prevY < boxTop + arcDrop) {
                if (arcDrop > 0f) {
                    // 落在圆弧段：雪存不住，顺弧面向外滑落，不并入积雪。
                    if (fy[i] >= boxTop + arcDrop) {
                        fy[i] = boxTop + arcDrop
                        fSlidingOff[i] = true
                        val dir = if (fx[i] < width / 2f) -1f else 1f
                        fSlideVx[i] = dir * (16f + fDepth[i] * 30f) * density
                        continue
                    }
                } else {
                    val surface = boxTop - heightAt(fx[i])
                    if (fy[i] >= surface) {
                        addMound(fx[i], fDepth[i])
                        // 近层大雪花落入雪面溅起一小团雪雾，随即消散。
                        if (fDepth[i] > 0.5f && random.nextFloat() < 0.4f) {
                            spawnClump(
                                x = fx[i], y = surface,
                                r = 1.1f * density,
                                vx = (random.nextFloat() - 0.5f) * 10f * density,
                                vy = -(5f + random.nextFloat() * 9f) * density,
                                alpha = 0.5f, decay = 2.2f,
                            )
                        }
                        respawn(i, anywhere = false)
                        continue
                    }
                }
            }
            if (fy[i] - fr[i] > height) respawn(i, anywhere = false)
        }
        relax(dt)
        if (boxTop != null && timeSec >= nextCollapseAt) {
            val maxH = heights.maxOrNull() ?: 0f
            if (maxH >= COLLAPSE_DP * density) {
                collapse(boxTop)
                nextCollapseAt = timeSec + 4.5f + random.nextFloat() * 5f
            } else {
                nextCollapseAt = timeSec + 1.2f
            }
        }
        // 阵风强时堆顶浮雪被吹起一缕，顺风飘散。
        if (boxTop != null && abs(wind) > 9f * density && heights.isNotEmpty() &&
            random.nextFloat() < dt * 2.4f
        ) {
            val c = random.nextInt(heights.size)
            if (heights[c] > 3f * density) {
                spawnClump(
                    x = (c + 0.5f) * colWidth, y = boxTop - heights[c],
                    r = 0.9f * density,
                    vx = wind * 2.3f, vy = -(4f + random.nextFloat() * 8f) * density,
                    alpha = 0.45f, decay = 1.6f,
                )
            }
        }
        for (i in 0 until clumpCount) {
            if (!cActive[i]) continue
            cvy[i] += 480f * density * dt
            cvx[i] *= (1f - 0.7f * dt).coerceIn(0f, 1f) // 空气阻力，雪块不直坠
            cx[i] += cvx[i] * dt
            cy[i] += cvy[i] * dt
            cAlpha[i] -= dt * cDecay[i]
            if (cAlpha[i] <= 0f || cy[i] - cr[i] > height) cActive[i] = false
        }
    }

    /** 绘制包络与支撑包络一致：圆弧段无雪，平段靠弧侧平滑收尾。 */
    private fun taper(x: Float): Float = supportEnvelope(x)

    /** 表面微起伏：确定性噪声（不随帧跳），幅度随堆高，营造真实雪面颗粒感。 */
    private fun microBump(col: Int, h: Float): Float {
        if (h <= 0f) return 0f
        val n = sin(col * 12.9898f) * 43758.5453f
        val hash = n - kotlin.math.floor(n) // 0..1
        val wave = sin(col * 0.55f) * 0.35f + sin(col * 0.173f + 2.1f) * 0.65f
        val amp = min(h * 0.10f, 0.55f * density)
        return (wave * 0.6f + (hash - 0.5f) * 0.8f) * amp
    }

    private fun surfaceY(col: Int, boxTop: Float): Float {
        val x = (col + 0.5f) * colWidth
        val h = heights[col] * taper(x)
        return boxTop - h - microBump(col, h)
    }

    private fun pilePath(boxTop: Float): Path? {
        if (heights.isEmpty() || width <= 0f) return null
        if ((heights.maxOrNull() ?: 0f) < 0.35f * density) return null
        val radius = CORNER_RADIUS_DP * density
        val path = Path()
        // 雪堆足迹只在中间平段：两端止于圆弧起点，不覆盖圆弧。
        // 底边压入框顶的深度随支撑包络收薄：两端雪高趋零处底边回到框顶线，
        // 厚度归零，不留一条等厚的白色横带（两端“线条”的来源）。
        path.moveTo(radius, boxTop)
        for (i in 1 until heights.size) {
            val prevX = (i - 0.5f) * colWidth
            val x = (i + 0.5f) * colWidth
            val midX = (prevX + x) / 2f
            path.quadraticTo(
                prevX, surfaceY(i - 1, boxTop),
                midX, (surfaceY(i - 1, boxTop) + surfaceY(i, boxTop)) / 2f,
            )
        }
        path.lineTo(width - radius, boxTop)
        // 底边自右向左逐列采样，压边深度 = 1.2dp × 包络，两端自然收没。
        for (i in heights.lastIndex downTo 0) {
            val x = (i + 0.5f) * colWidth
            path.lineTo(x, boxTop + 1.2f * density * taper(x))
        }
        path.close()
        return path
    }

    private fun surfacePath(boxTop: Float): Path? {
        if (heights.isEmpty() || width <= 0f) return null
        if ((heights.maxOrNull() ?: 0f) < 0.35f * density) return null
        val radius = CORNER_RADIUS_DP * density
        val path = Path()
        path.moveTo(radius, surfaceY(0, boxTop))
        for (i in 1 until heights.size) {
            val prevX = (i - 0.5f) * colWidth
            val x = (i + 0.5f) * colWidth
            val midX = (prevX + x) / 2f
            path.quadraticTo(
                prevX, surfaceY(i - 1, boxTop),
                midX, (surfaceY(i - 1, boxTop) + surfaceY(i, boxTop)) / 2f,
            )
        }
        path.lineTo(width - radius, surfaceY(heights.lastIndex, boxTop))
        return path
    }

    /**
     * 绘制积雪（坐标系内 boxTop 为框顶线）。三层：底部蓝灰影、主体竖向渐变
     * （顶亮白→底微蓝灰）、表面高光描边 + 零星雪面闪点。
     */
    fun drawPile(scope: DrawScope, boxTop: Float, isDark: Boolean) {
        val pile = pilePath(boxTop) ?: return
        with(scope) {
            // 整堆画进离屏层，最后用水平 alpha 渐变罩两端：圆弧段全透明、
            // 羽化段渐显，雪堆/影/高光的端头都自然化开，不留横线断头。
            val radius = CORNER_RADIUS_DP * density
            val fadeEnd = ((radius + 24f * density) / max(width, 1f)).coerceIn(0f, 0.45f)
            drawContext.canvas.saveLayer(
                Rect(0f, 0f, size.width, boxTop + 2.5f * density),
                Paint(),
            )
            // 影层：下移露出底部影边；裁到框顶线附近，影不落在框面白底上成线。
            clipRect(bottom = boxTop + 0.6f * density) {
                drawContext.canvas.save()
                drawContext.canvas.translate(0f, 1.6f * density)
                drawPath(
                    path = pile,
                    color = Color(0xFF7E97B8).copy(alpha = if (isDark) 0.30f else 0.42f),
                )
                drawContext.canvas.restore()
            }
            // 主体：竖向渐变，顶部受光、底部透出冷色。
            val maxH = MAX_PILE_DP * density
            drawPath(
                path = pile,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.98f),
                        Color(0xFFF2F6FC).copy(alpha = 0.97f),
                        Color(0xFFDCE7F4).copy(alpha = 0.95f),
                    ),
                    startY = boxTop - maxH,
                    endY = boxTop + 2.5f * density,
                ),
            )
            // 表面下蓝灰次表层影：雪堆有厚度感，不是一片白纸。
            drawContext.canvas.save()
            drawContext.canvas.translate(0f, 2.1f * density)
            surfacePath(boxTop)?.let { surface ->
                drawPath(
                    path = surface,
                    color = Color(0xFFB9CBE2).copy(alpha = 0.35f),
                    style = Stroke(width = 2.4f * density),
                )
            }
            drawContext.canvas.restore()
            // 表面高光线。
            surfacePath(boxTop)?.let { surface ->
                drawPath(
                    path = surface,
                    color = Color.White.copy(alpha = 0.9f),
                    style = Stroke(width = 1.1f * density),
                )
            }
            // 雪面闪点：位置由列哈希固定，亮度随时间缓闪。
            var col = 2
            while (col < heights.size - 2) {
                val x = (col + 0.5f) * colWidth
                val h = heights[col] * taper(x)
                if (h > 2.2f * density) {
                    val n = sin(col * 78.233f) * 12543.21f
                    val hash = n - kotlin.math.floor(n)
                    val twinkle = 0.5f + 0.5f * sin(timeSec * 1.9f + hash * 40f)
                    if (twinkle > 0.72f) {
                        drawCircle(
                            color = Color.White.copy(alpha = (twinkle - 0.72f) * 2.6f),
                            radius = 0.85f * density,
                            center = Offset(x, surfaceY(col, boxTop) + 0.8f * density),
                        )
                    }
                }
                col += 3
            }
            // 两端 alpha 羽化罩：只保留中间平段，羽化段渐隐、圆弧段全隐。
            drawRect(
                brush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0f to Color.Transparent,
                        fadeEnd to Color.Black,
                        (1f - fadeEnd) to Color.Black,
                        1f to Color.Transparent,
                    ),
                ),
                size = androidx.compose.ui.geometry.Size(size.width, boxTop + 2.5f * density),
                blendMode = BlendMode.DstIn,
            )
            drawContext.canvas.restore()
        }
    }

    /** 飘雪：远层小而透，近层带柔光晕，形状柔和不生硬。 */
    fun drawFlakes(scope: DrawScope, isDark: Boolean) {
        with(scope) {
            for (i in 0 until flakeCount) {
                val x = fx[i]
                val y = fy[i]
                val r = fr[i]
                val alpha = fAlpha[i]
                if (!isDark) {
                    drawCircle(
                        color = Color(0xFF8FA8C4).copy(alpha = 0.30f * alpha),
                        radius = r,
                        center = Offset(x, y + r * 0.45f),
                    )
                }
                if (fDepth[i] > 0.45f) {
                    // 近层柔光晕。
                    drawCircle(
                        color = Color.White.copy(alpha = alpha * 0.16f),
                        radius = r * 2.1f,
                        center = Offset(x, y),
                    )
                }
                drawCircle(Color.White.copy(alpha = alpha), r, Offset(x, y))
                if (fDepth[i] > 0.45f) {
                    drawCircle(
                        Color.White.copy(alpha = alpha * 0.55f),
                        r * 0.55f,
                        Offset(x - r * 0.25f, y - r * 0.25f),
                    )
                    // 近层雪花带六角晶形细枝，缓转，不只是圆点。
                    val rot = fPhase[i] + timeSec * (0.25f + fDepth[i] * 0.4f)
                    val arm = r * 1.55f
                    for (k in 0 until 3) {
                        val a = rot + k * (PI / 3).toFloat()
                        val dx = cos(a) * arm
                        val dy = sin(a) * arm
                        drawLine(
                            color = Color.White.copy(alpha = alpha * 0.5f),
                            start = Offset(x - dx, y - dy),
                            end = Offset(x + dx, y + dy),
                            strokeWidth = 0.55f * density,
                        )
                    }
                }
            }
        }
    }

    fun drawClumps(scope: DrawScope) {
        with(scope) {
            for (i in 0 until clumpCount) {
                if (!cActive[i]) continue
                val x = cx[i]
                val y = cy[i]
                val r = cr[i]
                val alpha = cAlpha[i].coerceIn(0f, 1f)
                drawCircle(
                    color = Color(0xFF9FB4CC).copy(alpha = 0.28f * alpha),
                    radius = r,
                    center = Offset(x, y + r * 0.35f),
                )
                drawCircle(Color.White.copy(alpha = alpha), r, Offset(x, y))
                drawCircle(
                    Color.White.copy(alpha = alpha * 0.9f),
                    r * 0.6f,
                    Offset(x - r * 0.55f, y + r * 0.3f),
                )
                drawCircle(
                    Color.White.copy(alpha = alpha * 0.9f),
                    r * 0.52f,
                    Offset(x + r * 0.55f, y + r * 0.35f),
                )
            }
        }
    }

    private companion object {
        const val MAX_PILE_DP = 12f
        const val COLLAPSE_DP = 7f
        // 音乐框顶部圆角半径（与 NeteaseOnlinePage stickyHeader 的 16dp 一致）。
        const val CORNER_RADIUS_DP = 16f
    }
}

/**
 * 全页飘雪 + 崩落雪块覆盖层。积雪本体不在此绘制（见 [MineSnowPile]），
 * 避免与音乐框位置脱节。boxTop 逐帧轮询，供落雪并入积雪定位。
 */
@Composable
internal fun MineSnowOverlay(
    engine: MineSnowEngine,
    modifier: Modifier = Modifier,
    boxTop: () -> Float?,
) {
    var frame by remember { mutableIntStateOf(0) }
    val isDark = LocalMusicColors.current.isDark

    LaunchedEffect(engine) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) {
                    val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    engine.step(dt, boxTop())
                    frame++
                }
                last = now
            }
        }
    }

    Canvas(modifier) {
        @Suppress("UNUSED_EXPRESSION")
        frame
        engine.resize(size.width, size.height, density)
        engine.drawClumps(this)
        engine.drawFlakes(this, isDark)
    }
}

/**
 * 积雪层：放在音乐框 stickyHeader 内部、锚定框顶向上溢出绘制，
 * 滚动/吸顶/下拉 overscroll 都与框严格同行。调用方给它框宽 × 约 20dp，
 * 并 offset 到框顶上方（其底边与框顶重合，内部再留 2.5dp 压边）。
 */
@Composable
internal fun MineSnowPile(
    engine: MineSnowEngine,
    modifier: Modifier = Modifier,
) {
    var frame by remember { mutableIntStateOf(0) }
    val isDark = LocalMusicColors.current.isDark

    LaunchedEffect(engine) {
        while (true) {
            withFrameNanos { frame++ }
        }
    }

    Canvas(modifier) {
        @Suppress("UNUSED_EXPRESSION")
        frame
        // 底边上方 2.5dp 为框顶线，积雪向下压边贴合框顶圆角。
        engine.drawPile(this, size.height - 2.5f * density, isDark)
    }
}
