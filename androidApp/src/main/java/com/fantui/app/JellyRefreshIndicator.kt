package com.fantui.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.os.Build
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.sin

// Jelly robot adapted from the Uiverse loader by sanjanaare_1029.
internal class JellyRefreshIndicator(context: Context) : View(context) {
    private val rainbow = SweepGradient(36f, 36f, intArrayOf(
        0xffff0055.toInt(), 0xffff7a00.toInt(), 0xffffee00.toInt(), 0xff00ff88.toInt(),
        0xff00d9ff.toInt(), 0xff006aff.toInt(), 0xffa000ff.toInt(), 0xffff00c8.toInt(), 0xffff0055.toInt(),
    ), null)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        shader = rainbow
    }
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(28f, 25f, 31f,
            intArrayOf(Color.WHITE, Color.WHITE, 0xfff3f3f3.toInt(), 0xffd4d4d4.toInt()),
            floatArrayOf(0f, 0.52f, 0.80f, 1f), Shader.TileMode.CLAMP)
    }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x35001430
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
    }
    private val face = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shape = Path()
    private var startedAt = 0L
    private var animate = false

    init {
        visibility = INVISIBLE
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun show(spinning: Boolean) {
        val shouldAnimate = spinning &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled())
        if (visibility == VISIBLE && animate == shouldAnimate) return
        if (shouldAnimate) startedAt = SystemClock.uptimeMillis()
        animate = shouldAnimate
        visibility = VISIBLE
        invalidate()
    }

    fun stop() {
        animate = false
        visibility = INVISIBLE
    }

    override fun onDraw(canvas: Canvas) {
        val elapsed = if (animate) SystemClock.uptimeMillis() - startedAt else 0L
        val wobble = sin((elapsed % 2200L) * (2.0 * PI / 2200.0)).toFloat()
        val morph = sin((elapsed % 1700L) * (2.0 * PI / 1700.0)).toFloat()
        val save = canvas.save()
        canvas.scale(width / 72f, height / 72f)
        canvas.translate(0f, -wobble)
        canvas.rotate(wobble * 1.5f, 36f, 36f)

        val ringSave = canvas.save()
        canvas.rotate((elapsed % 2200L) * (360f / 2200f), 36f, 36f)
        ring.alpha = 42
        ring.strokeWidth = 6f
        canvas.drawCircle(36f, 36f, 28f, ring)
        ring.alpha = 255
        ring.strokeWidth = 3f
        canvas.drawCircle(36f, 36f, 28f, ring)
        canvas.restoreToCount(ringSave)

        canvas.scale(1f + 0.04f * morph, 1f - 0.04f * morph, 36f, 36f)
        shape.rewind()
        shape.moveTo(35f, 17f)
        shape.cubicTo(47f, 16f + morph * 2f, 56f, 23f, 55f, 35f)
        shape.cubicTo(54f, 47f, 50f, 55f, 36f, 55f)
        shape.cubicTo(24f, 55f, 17f, 47f, 17f, 37f)
        shape.cubicTo(17f, 25f, 24f, 18f - morph * 2f, 35f, 17f)
        shape.close()
        canvas.drawPath(shape, outline)
        canvas.drawPath(shape, body)
        face.color = 0xff101017.toInt()
        canvas.drawOval(28f, 29f, 35f, 42f, face)
        canvas.drawOval(39f, 28f, 46f, 41f, face)
        face.color = Color.WHITE
        canvas.drawCircle(30.5f, 32f, 1.1f, face)
        canvas.drawCircle(41.5f, 31f, 1.1f, face)
        canvas.restoreToCount(save)

        if (animate && isShown && windowVisibility == VISIBLE) postInvalidateOnAnimation()
    }
}
