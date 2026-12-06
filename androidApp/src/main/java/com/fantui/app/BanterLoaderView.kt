package com.fantui.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator

// Motion adapted from Uiverse.io by Nawsome.
internal class BanterLoaderView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val segmentEase = PathInterpolator(0.25f, 0.1f, 0.25f, 1f)
    private var frame = 0f
    private val motion = ValueAnimator.ofFloat(0f, 11f).apply {
        duration = 4_000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            frame = it.animatedValue as Float
            invalidate()
        }
    }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()) {
            motion.start()
        }
    }

    override fun onDetachedFromWindow() {
        motion.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val size = minOf(width, height)
        val scale = size / 72f
        val segment = frame.toInt().coerceIn(0, 10)
        // CSS's default ease applies separately between adjacent keyframes.
        val amount = segmentEase.getInterpolation(frame - segment)
        val saved = canvas.save()
        canvas.translate((width - size) / 2f, (height - size) / 2f)
        canvas.scale(scale, scale)
        for (box in boxes) {
            val start = box.frames[segment]
            val end = box.frames[segment + 1]
            val x = box.x + 26f * (start.x + (end.x - start.x) * amount)
            val y = box.y + 26f * (start.y + (end.y - start.y) * amount)
            canvas.drawRect(x, y, x + 20f, y + 20f, paint)
        }
        canvas.restoreToCount(saved)
    }

    private data class Offset(val x: Int, val y: Int)
    private data class Box(val x: Int, val y: Int, val frames: Array<Offset>)

    private companion object {
        val still = Offset(0, 0)
        val left = Offset(-1, 0)
        val right = Offset(1, 0)
        val up = Offset(0, -1)
        val down = Offset(0, 1)
        val upLeft = Offset(-1, -1)
        val upRight = Offset(1, -1)
        val downLeft = Offset(-1, 1)
        val downRight = Offset(1, 1)
        val farLeft = Offset(-2, 0)

        val boxes = arrayOf(
            Box(26, 0, arrayOf(still, left, still, still, right, downRight, downRight, downRight, right, still, left, still)),
            Box(26, 0, arrayOf(still, still, right, still, right, downRight, downRight, downRight, downRight, down, down, still)),
            Box(52, 52, arrayOf(still, left, left, still, left, left, left, left, left, upLeft, up, still)),
            Box(26, 26, arrayOf(still, left, left, upLeft, up, still, up, up, up, upLeft, left, still)),
            Box(26, 26, arrayOf(still, still, still, still, right, right, right, right, right, upRight, up, still)),
            Box(52, 26, arrayOf(still, still, left, left, still, still, still, still, down, downLeft, left, still)),
            Box(0, 52, arrayOf(still, right, right, right, still, up, upRight, up, up, still, right, still)),
            Box(26, 52, arrayOf(still, still, left, upLeft, up, up, up, up, up, upRight, right, still)),
            Box(52, 52, arrayOf(still, left, left, still, left, still, still, left, left, farLeft, left, still)),
        )
    }
}
