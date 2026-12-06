package com.fantui.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.Window
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import androidx.core.animation.doOnEnd
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.ViewModel
import kotlin.math.hypot

/** Retains the outgoing window pixels through AppCompat's theme recreation. */
internal class ThemeSweepState : ViewModel() {
    var snapshot: Bitmap? = null

    fun takeSnapshot(): Bitmap? = snapshot.also { snapshot = null }
}

internal fun captureThemeSnapshot(window: Window, content: View, onCaptured: (Bitmap?) -> Unit) {
    if (content.width <= 0 || content.height <= 0 ||
        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled())
    ) {
        onCaptured(null)
        return
    }

    val bitmap = Bitmap.createBitmap(content.width, content.height, Bitmap.Config.ARGB_8888)
    fun drawFallback() {
        bitmap.eraseColor(Color.TRANSPARENT)
        try {
            content.draw(Canvas(bitmap))
        } catch (_: RuntimeException) {
            bitmap.recycle()
            onCaptured(null)
            return
        }
        onCaptured(bitmap)
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val location = IntArray(2)
        content.getLocationInWindow(location)
        val bounds = Rect(location[0], location[1], location[0] + content.width, location[1] + content.height)
        try {
            PixelCopy.request(window, bounds, bitmap, { result ->
                if (result == PixelCopy.SUCCESS) onCaptured(bitmap) else drawFallback()
            }, Handler(Looper.getMainLooper()))
            return
        } catch (_: IllegalArgumentException) {
            // The window surface may have been replaced between the tap and capture.
        }
    }
    drawFallback()
}

internal fun FrameLayout.revealTheme(previous: Bitmap, window: Window, dark: Boolean) {
    val sweep = ThemeSweepView(context, previous, dark)
    addView(sweep, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    sweep.doOnPreDraw {
        val insets = ViewCompat.getRootWindowInsets(this)
        val bars = insets?.getInsets(WindowInsetsCompat.Type.systemBars())
        sweep.play(
            statusY = (bars?.top ?: 0) / 2f,
            navigationY = sweep.height - (bars?.bottom ?: 0) / 2f,
            onProgress = { statusRevealed, navigationRevealed ->
                controller?.isAppearanceLightStatusBars = if (statusRevealed) !dark else dark
                controller?.isAppearanceLightNavigationBars = if (navigationRevealed) !dark else dark
            },
            onFinished = { sweep.post { removeView(sweep) } },
        )
    }
}

private class ThemeSweepView(context: Context, snapshot: Bitmap, private val dark: Boolean) : View(context) {
    // Night opens from the upper right, and light opens from the lower left.
    private val originX: Float get() = if (dark) width.toFloat() else 0f
    private val originY: Float get() = if (dark) 0f else height.toFloat()
    private val feather = 24f * resources.displayMetrics.density
    private val maskColors = intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.WHITE)
    private var fullRadius = 0f
    private val image = BitmapShader(snapshot, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var progress = 0f
    private var motion: ValueAnimator? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Clear the snapshot before passing the user's next tap to the new theme.
        if (event.actionMasked == MotionEvent.ACTION_DOWN) motion?.end()
        return false
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        fullRadius = hypot(w.toFloat(), h.toFloat()) + feather
    }

    override fun onDraw(canvas: Canvas) {
        val radius = fullRadius * progress
        paint.shader = if (radius > 0f) {
            val edgeStart = ((radius - feather) / radius).coerceAtLeast(0f)
            val mask = RadialGradient(
                originX, originY, radius, maskColors, floatArrayOf(0f, edgeStart, 1f), Shader.TileMode.CLAMP,
            )
            ComposeShader(image, mask, PorterDuff.Mode.DST_IN)
        } else {
            image
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }

    fun play(
        statusY: Float,
        navigationY: Float,
        onProgress: (Boolean, Boolean) -> Unit,
        onFinished: () -> Unit,
    ) {
        val centerX = width / 2f
        val statusDistance = hypot(centerX - originX, statusY - originY)
        val navigationDistance = hypot(centerX - originX, navigationY - originY)
        var statusRevealed = false
        var navigationRevealed = false
        onProgress(statusRevealed, navigationRevealed)
        motion = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 580L
            interpolator = PathInterpolator(0.26f, 0.16f, 0.32f, 1f)
            addUpdateListener {
                progress = it.animatedValue as Float
                val edge = fullRadius * progress - feather / 2f
                val status = edge >= statusDistance
                val navigation = edge >= navigationDistance
                if (status != statusRevealed || navigation != navigationRevealed) {
                    statusRevealed = status
                    navigationRevealed = navigation
                    onProgress(status, navigation)
                }
                invalidate()
            }
            doOnEnd {
                motion = null
                onProgress(true, true)
                onFinished()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        motion?.removeAllListeners()
        motion?.cancel()
        motion = null
        super.onDetachedFromWindow()
    }
}
