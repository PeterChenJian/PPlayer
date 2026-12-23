// PlayerStage.kt v1.9.25 | author: Peter | copyright (c) 2026 Peter
// created: 2026-12-15T09:37:00+08:00
// updated: 2026-12-23T15:49:57+08:00
// desc: 保留峰值停留时间，将播放和暂停时的回落速度统一提高至每秒 30 格。

package net.tech30.pplayer

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.audiofx.Visualizer
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.*

internal const val PEAK_ROWS_PER_MS = .030f

class PlayerStage(context: Context, attrs: AttributeSet) : FrameLayout(context, attrs) {
    private val prefs = context.getSharedPreferences("stage", Context.MODE_PRIVATE)
    var spectrum = prefs.getBoolean("eq", false)
        private set
    var onSwitch: (() -> Unit)? = null
    private var offset = if (spectrum) 1f else 0f
    private var animator: ValueAnimator? = null
    private var downY = 0f
    private var down = 0f
    private var origin = 0f
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var effect: Visualizer? = null
    private var session = 0
    private var running = false
    private val fft = ByteArray(1024)
    private val centers = intArrayOf(50,100,160,250,315,400,500,750,1000,1500,2000,3000,4000,6000,8000,12000,16000)
    private val labels = centers.map {
        when {
            it < 1000 -> it.toString()
            it % 1000 == 0 -> "${it/1000}K"
            else -> "${it/1000f}K"
        }
    } + "HIGH"
    private val levels = FloatArray(labels.size)
    private val ends = IntArray(centers.size)
    private var highStart = 0
    private val caption = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    private val peaks = FloatArray(levels.size)
    private val holdUntil = LongArray(levels.size)
    private var lastFrame = 0L
    private var fallStartMs: Long? = null

    /** 根据所选页面更新辅助功能提示。返回 Unit，无异常。 */
    private fun describePage() {
        contentDescription = context.getString(if (spectrum) R.string.eq_page else R.string.vinyl_page)
    }

    init {
        isClickable = true
        describePage()
    }

    /**
     * 跟随手指横移，松手吸附到目标页。
     * @param event 触摸事件
     * @return 是否消费事件，无异常
     */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) downY = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                animator?.cancel()
                down = event.x
                origin = offset
            }
            MotionEvent.ACTION_MOVE -> {
                offset = (origin + (down - event.x) / width).coerceIn(0f, 1f)
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                val dx = down - event.x
                if (abs(dx) > max(slop * 2f, width * .12f)) settle(dx > 0)
                else if (resources.configuration.smallestScreenWidthDp >= 600 && abs(dx) <= slop && abs(event.y-downY) <= slop) performClick()
                else settle(spectrum)
            }
            MotionEvent.ACTION_CANCEL -> settle(spectrum)
        }
        return true
    }

    /** 点击平板指示器选择对应页，其他点击切页。@return 已处理，无异常 */
    override fun performClick(): Boolean {
        super.performClick()
        if (resources.configuration.smallestScreenWidthDp >= 600 && down in (width/2f-50*density)..(width/2f+50*density) && downY >= height-42*density)
            settle(down > width/2f)
        else settle(!spectrum)
        return true
    }

    /**
     * 平滑切页并保存样式。
     * @param eq 是否显示频谱
     * @return Unit，无异常
     */
    private fun settle(eq: Boolean) {
        animator?.cancel()
        spectrum = eq
        prefs.edit().putBoolean("eq", eq).apply()
        describePage()
        animator = ValueAnimator.ofFloat(offset, if (eq) 1f else 0f).apply {
            duration = 210
            addUpdateListener { offset = it.animatedValue as Float; invalidate() }
            start()
        }
        onSwitch?.invoke()
    }

    /**
     * 绑定音频会话并按采样率划分频点，开始或换源时清除峰值计时。
     * @param playing 是否需要动态频谱
     * @param id 已获授权的会话号，零表示不采样
     * @return Unit，无异常，效果器不可用时内部降级
     */
    fun listen(playing: Boolean, id: Int) {
        val next = if (playing && id > 0) id else 0
        if (running == playing && session == next) return
        if (playing && (!running || session != next)) {
            levels.fill(0f)
            peaks.fill(0f)
            holdUntil.fill(0L)
            lastFrame = 0L
        }
        running = playing
        session = next
        runCatching { effect?.release() }
        effect = null
        fallStartMs = if (playing) null else SystemClock.uptimeMillis()
        if (next != 0) {
            try {
                effect = Visualizer(next)
                effect?.captureSize = fft.size
                effect?.enabled = true
                // Visualizer reports millihertz. Exclude DC and the packed Nyquist value.
                val rate = requireNotNull(effect).samplingRate
                require(rate > 0)
                val binHz = rate / (1000.0 * fft.size)
                for (i in centers.indices) {
                    val upper = sqrt(centers[i].toDouble() * centers.getOrElse(i+1) { 24000 })
                    ends[i] = ceil(upper/binHz).toInt().coerceAtMost(fft.size/2)
                }
                highStart = ceil(min(8000/binHz,fft.size/3.0)).toInt()
            } catch (_: RuntimeException) {
                runCatching { effect?.release() }
                effect = null
            }
        }
        invalidate()
    }

    /**
     * 绘制相邻两页，手机使用圆点，平板使用桌面唱盘与频谱图标。
     * @param canvas 舞台画布
     * @return Unit，无异常
     */
    override fun dispatchDraw(canvas: Canvas) {
        if (offset < 1f) {
            canvas.save()
            canvas.translate(-width * offset, 0f)
            super.dispatchDraw(canvas)
            canvas.restore()
        }
        if (offset > 0f) {
            canvas.save()
            canvas.translate(width * (1f - offset), 0f)
            canvas.clipRect(0, 0, width, height)
            canvas.drawColor(0xff041414.toInt())
            drawSpectrum(canvas)
            canvas.restore()
        }
        if (resources.configuration.smallestScreenWidthDp >= 600) {
            val cx = width / 2f
            val y = height - 21 * density
            val radius = 16 * density
            paint.color = 0xff0a0c10.toInt()
            canvas.drawRoundRect(cx - 50*density, y-radius, cx+50*density, y+radius, radius, radius, paint)
            paint.color = 0xff1d292e.toInt()
            val active = cx + (offset*48-24)*density
            canvas.drawRoundRect(active-22*density,y-13*density,active+22*density,y+13*density,radius,radius,paint)
            paint.color = if (!spectrum) 0xff62ead5.toInt() else 0xffa3a6b0.toInt()
            canvas.drawCircle(cx-24*density,y,7*density,paint)
            paint.color = if (!spectrum) 0xff1d292e.toInt() else 0xff0a0c10.toInt()
            canvas.drawCircle(cx-24*density,y,6*density,paint)
            paint.color = if (!spectrum) 0xff62ead5.toInt() else 0xffa3a6b0.toInt()
            canvas.drawCircle(cx-24*density,y,2*density,paint)
            paint.color = if (spectrum) 0xff62ead5.toInt() else 0xffa3a6b0.toInt()
            for (i in -2..2) {
                val h = (7-2*abs(i))*density
                val x = cx+(24+3*i)*density
                canvas.drawRect(x-density*.65f,y-h,x+density*.65f,y+h,paint)
            }
            return
        }
        val y = height - 12 * density
        paint.color = 0x55ffffff
        for (i in 0..1) canvas.drawCircle(width / 2f + (i * 14 - 7) * density, y, 3 * density, paint)
        paint.color = if (spectrum) 0xff41ebfa.toInt() else Color.WHITE
        canvas.drawCircle(width / 2f + (offset * 14 - 7) * density, y, 3 * density, paint)
    }

    /**
     * 各列峰值独立保持 200 毫秒再每秒下降 30 格，暂停时重新保持，小屏单行保留 HIGH。
     * @param canvas 频谱页画布
     * @return Unit，无异常，采样失败时不显示虚构频率
     */
    private fun drawSpectrum(canvas: Canvas) {
        val live = running && runCatching { effect?.getFft(fft) == Visualizer.SUCCESS }.getOrDefault(false)
        val now = SystemClock.uptimeMillis()
        val elapsed = if (lastFrame == 0L) 0L else now-lastFrame
        // 暂停期间保留原始高度，每帧只按经过时间缩放，避免矮柱提前消失。
        val scale = if (running) 1f else fallStartMs?.let {
            (1f - (now - it) / 500f).coerceIn(0f, 1f)
        } ?: 0f
        val drop = fallStartMs?.let { (now - it - 200L).coerceAtLeast(0L) * PEAK_ROWS_PER_MS } ?: 0f
        var visiblePeak = false
        val w = min(width * .92f, height * 1.28f)
        val col = w / levels.size
        val rows = 63
        val narrow = w < 450*density
        val font = min(12*density, col * if (narrow) .52f else .39f)
        val indicator = if (resources.configuration.smallestScreenWidthDp >= 600) 42*density else 24*density
        val reserved = indicator + font * 2f
        val row = min(w / 115f, (height - reserved).coerceAtLeast(1f)/76f)
        val baseline = min(height / 2f + row * 20, height - reserved - row*10)
        val captionY = baseline + 10*row + font
        var start = 1
        for (i in levels.indices) {
            if (running) {
                val end = if (i == levels.lastIndex) {
                    start = highStart
                    fft.size/2
                } else ends[i]
                var power = 0
                if (live) for (bin in start until end) {
                    val re = fft[2 * bin].toInt()
                    val im = fft[2 * bin + 1].toInt()
                    power = max(power, re * re + im * im)
                }
                start = end
                val target = if (live) 1f + 2.2f * ln(1f + power) else 0f
                levels[i] = max(levels[i] - elapsed * .020f, target.coerceIn(0f, 21f))
                val fallingMs = (now - max(lastFrame,holdUntil[i])).coerceAtLeast(0L)
                val nextPeak = peaks[i] - fallingMs * PEAK_ROWS_PER_MS
                val rowsNow = levels[i] * 3f
                if (rowsNow >= nextPeak) {
                    peaks[i] = rowsNow
                    holdUntil[i] = now + 200
                } else peaks[i] = nextPeak
            }
            val treble = i == levels.lastIndex
            val lit = (levels[i] * 3 * scale).roundToInt()
            val peak = (peaks[i] - drop).coerceAtLeast(0f).roundToInt()
            val left = (width - w) / 2 + i * col + col * .08f
            val right = left + col * .84f
            for (j in 0 until rows) {
                val y = baseline - j * row
                paint.color = when {
                    j < lit && treble -> 0xffffdc32.toInt()
                    j < lit -> Color.rgb((255 * j / 30).coerceAtMost(255), min(255, 219 + j * 2), 250)
                    else -> 0xff09262e.toInt()
                }
                canvas.drawRect(left, y - row * .67f, right, y, paint)
                if (j < 10) {
                    paint.alpha = 40 - j * 4
                    canvas.drawRect(left, baseline + (j + .33f) * row, right, baseline + (j + 1) * row, paint)
                }
            }
            if (peak > 0) {
                visiblePeak = true
                val y = baseline - row * peak
                paint.color = if (treble) 0xfffff092.toInt() else 0xfff3feff.toInt()
                canvas.drawRect(left, y - row * .5f, right, y, paint)
            }
            if (narrow && i % 2 == 1 && !treble) continue
            caption.color = if (treble) 0xffffdc32.toInt() else 0xffc6d6de.toInt()
            caption.textSize = font
            caption.textScaleX = 1f
            caption.textScaleX = min(1f, col * .88f / caption.measureText(labels[i]))
            canvas.drawText(labels[i], (left+right)/2, captionY, caption)
        }
        lastFrame = now
        if (running) postInvalidateDelayed(33) else if (scale > 0f || visiblePeak) postInvalidateOnAnimation()
    }
}
