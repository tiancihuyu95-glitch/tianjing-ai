package com.fantui.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** The snake follows copy progress and chases a dot at the next tenth of the ring. */
internal class ChatVideoProgressView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val ring = RectF()
    private val arrow = ProfileIcon.ARROW_UP.drawable(Color.WHITE, (19 * density).roundToInt())
    private var target: Int? = null
    private var start = 0f
    private var startedAt = 0L
    private var transitionMs = 0L
    private var animateMotion = true

    init {
        visibility = GONE
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun update(percent: Int?) {
        val next = percent?.coerceIn(0, 100)
        if (visibility == VISIBLE && target == next) return
        val now = SystemClock.uptimeMillis()
        start = if (visibility == VISIBLE && target != null) progressAt(now) else 0f
        target = next
        startedAt = now
        animateMotion = Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()
        transitionMs = if (animateMotion && next != null) {
            (100 + abs(next - start) * 3f).toLong().coerceAtMost(400L)
        } else 0L
        visibility = VISIBLE
        invalidate()
    }

    fun hide() {
        visibility = GONE
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val cx = w / 2f
        val cy = h / 2f
        val radius = minOf(cx, cy) - 4f * density
        ring.set(cx - radius, cy - radius, cx + radius, cy + radius)
        val halfArrow = arrow.intrinsicWidth / 2f
        arrow.setBounds((cx - halfArrow).roundToInt(), (cy - halfArrow).roundToInt(),
            (cx + halfArrow).roundToInt(), (cy + halfArrow).roundToInt())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = SystemClock.uptimeMillis()
        val known = target != null
        val sweep = if (known) progressAt(now) * 3.6f else {
            if (animateMotion) ((now - startedAt) % LOOP_MS) * 360f / LOOP_MS else 128f
        }
        val head = -90f + sweep
        val tailLength = if (known) minOf(84f, sweep) else 84f

        paint.style = Paint.Style.FILL
        paint.color = 0xa6000000.toInt()
        canvas.drawCircle(ring.centerX(), ring.centerY(), ring.width() / 2f - 4.5f * density, paint)
        arrow.draw(canvas)

        arc(canvas, -90f, 360f, 3.5f, 0x77000000)
        arc(canvas, -90f, 360f, 2f, 0x61ffffff)
        if (known) arc(canvas, -90f, sweep, 2.3f, 0xff5591ff.toInt())
        arc(canvas, head - tailLength, tailLength, 2.4f, 0xff6397ff.toInt())
        arc(canvas, head - tailLength * 0.65f, tailLength * 0.65f, 2.9f, 0xff7db3ff.toInt())
        arc(canvas, head - tailLength * 0.29f, tailLength * 0.29f, 3.5f, 0xffabdcff.toInt())
        dot(canvas, head, 2.1f, 0xffc8eaff.toInt())

        if (!known || sweep < 359.9f) {
            val nextMarker = (sweep / 36f).toInt() + 1
            val bait = -90f + nextMarker * 36f
            dot(canvas, bait, 3f, 0x99000000.toInt())
            dot(canvas, bait, 1.9f, 0xffffdc81.toInt())
        }

        if (animateMotion && (!known || now - startedAt < transitionMs) && isShown && windowVisibility == VISIBLE) {
            postInvalidateOnAnimation()
        }
    }

    private fun progressAt(now: Long): Float {
        val end = target?.toFloat() ?: return 0f
        if (transitionMs == 0L) return end
        val phase = ((now - startedAt).toFloat() / transitionMs).coerceIn(0f, 1f)
        return start + (end - start) * phase
    }

    private fun arc(canvas: Canvas, angle: Float, sweep: Float, width: Float, color: Int) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width * density
        paint.color = color
        canvas.drawArc(ring, angle, sweep, false, paint)
    }

    private fun dot(canvas: Canvas, angle: Float, size: Float, color: Int) {
        val radians = angle * (Math.PI / 180.0)
        val radius = ring.width() / 2f
        paint.style = Paint.Style.FILL
        paint.color = color
        canvas.drawCircle(ring.centerX() + radius * cos(radians).toFloat(),
            ring.centerY() + radius * sin(radians).toFloat(), size * density, paint)
    }

    private companion object {
        const val LOOP_MS = 1_120L
    }
}
