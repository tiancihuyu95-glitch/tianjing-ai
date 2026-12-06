package com.fantui.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import android.view.animation.PathInterpolator
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.animation.doOnEnd
import kotlin.math.hypot

internal class LaunchArtworkView(context: Context) : AppCompatImageView(context) {
    private val feather = 54f * resources.displayMetrics.density
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    }
    private val maskColors = intArrayOf(Color.BLACK, Color.BLACK, Color.TRANSPARENT)
    private var dissolve: ValueAnimator? = null

    init {
        setBackgroundColor(context.getColor(R.color.launch_artwork_background))
        setImageResource(R.drawable.launch_artwork)
        scaleType = ScaleType.FIT_CENTER
        isClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun revealContent(durationMs: Long, onFinished: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) {
            onFinished()
            return
        }
        dissolve = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = PathInterpolator(0.35f, 0.15f, 0.35f, 1f)
            addUpdateListener {
                val centerX = width / 2f
                val centerY = height / 2f
                val outerRadius = (hypot(centerX, centerY) + feather) * it.animatedFraction
                if (outerRadius > 0f) {
                    val innerStop = (1f - feather / outerRadius).coerceAtLeast(0f)
                    maskPaint.shader = RadialGradient(
                        centerX, centerY, outerRadius, maskColors,
                        floatArrayOf(0f, innerStop, 1f), Shader.TileMode.CLAMP,
                    )
                    invalidate()
                }
            }
            doOnEnd {
                dissolve = null
                onFinished()
            }
            start()
        }
    }

    override fun draw(canvas: Canvas) {
        if (maskPaint.shader == null) {
            super.draw(canvas)
            return
        }
        // Erase the artwork layer with a feathered circle to reveal the screen underneath.
        val layer = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        super.draw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), maskPaint)
        canvas.restoreToCount(layer)
    }

    override fun onDetachedFromWindow() {
        dissolve?.removeAllListeners()
        dissolve?.cancel()
        dissolve = null
        super.onDetachedFromWindow()
    }
}
