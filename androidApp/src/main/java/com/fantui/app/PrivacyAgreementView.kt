package com.fantui.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
import android.widget.TextView
import androidx.core.graphics.PathParser
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.hypot
import kotlin.math.roundToInt

internal object PrivacyConsent {
    private const val FILE_NAME = "privacy_agreement"
    private const val ACCEPTED_VERSION = "accepted_version"
    private const val CURRENT_VERSION = 3

    fun hasAccepted(context: Context): Boolean =
        context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
            .getInt(ACCEPTED_VERSION, 0) >= CURRENT_VERSION

    fun accept(context: Context) {
        context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE).edit()
            .putInt(ACCEPTED_VERSION, CURRENT_VERSION)
            .apply()
    }
}

internal class PrivacyAgreementView(
    context: Context,
    onDecline: () -> Unit,
    onAccept: () -> Unit,
) : LinearLayout(context) {
    private val ink = 0xfff2f4f9.toInt()
    private val secondary = 0xffb9c0ce.toInt()
    private val acceptLabel = text(R.string.privacy_accept, 17f, ink, 700).apply {
        gravity = Gravity.CENTER
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(0xff151515.toInt())
        val header = FrameLayout(context).apply {
            addView(text(R.string.privacy_decline, 13f, secondary, 600).apply {
                gravity = Gravity.CENTER
                setPaddingRelative(dp(10), 0, dp(10), 0)
                background = RippleDrawable(ColorStateList.valueOf(0x24ffffff), null, capsule(Color.WHITE))
                setOnClickListener { onDecline() }
            }, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(48), Gravity.END or Gravity.CENTER_VERTICAL))
        }
        addView(header, row().apply { marginEnd = dp(14) })
        val agreement = ScrollView(context).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            background = AgreementPaper(dp(20).toFloat(), dp(6).toFloat())
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                setPaddingRelative(dp(17), dp(22), dp(17), dp(20))
                addView(ImageView(context).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setImageResource(R.mipmap.ic_launcher)
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LayoutParams(dp(42), dp(42)))
                addView(text(R.string.privacy_agreement_title, 24f, ink, 750).apply {
                    ViewCompat.setAccessibilityHeading(this, true)
                }, row(12))
                val privacyBody = if (BuildConfig.IS_DEMO) R.string.privacy_demo_body else R.string.privacy_agreement_body
                addView(text(privacyBody, 15f, ink, 400).apply {
                    setLineSpacing(dp(3).toFloat(), 1f)
                }, row(12))
                addView(Space(context), LayoutParams(1, 0, 1f))
                addView(View(context).apply {
                    setBackgroundColor(0xff41454f.toInt())
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LayoutParams(LayoutParams.MATCH_PARENT, dp(1)).apply { topMargin = dp(26) })
                addView(acceptLabel, row(23))
                addView(text(R.string.privacy_hold_hint, 13f, secondary, 500).apply {
                    gravity = Gravity.CENTER
                }, row(6))
                addView(AgreementHoldButton(context, onPressChanged = { pressing ->
                    acceptLabel.setText(if (pressing) R.string.privacy_accept_in_progress else R.string.privacy_accept)
                }, onAccept), LayoutParams(dp(100), dp(100)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    topMargin = dp(13)
                })
            }, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        addView(agreement, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply {
            marginStart = dp(14)
            marginEnd = dp(14)
            topMargin = dp(4)
            bottomMargin = dp(14)
        })
        ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(this)
    }

    private fun text(resource: Int, size: Float, color: Int, weight: Int) = TextView(context).apply {
        setText(resource)
        textSize = size
        setTextColor(color)
        typeface = AppTypography.face(context, weight)
        includeFontPadding = false
    }

    private fun capsule(color: Int) = GradientDrawable().apply {
        cornerRadius = dp(24).toFloat()
        setColor(color)
    }

    private fun row(top: Int = 0) = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(top)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
}

private class AgreementHoldButton(
    context: Context,
    private val onPressChanged: (Boolean) -> Unit,
    private val onAccept: () -> Unit,
) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val track = RectF()
    private val ringWidth = 3f * density
    private val fingerprint = PathParser.createPathFromPathData(
        "M3.8,11.4C4.5,6.5 7.9,3.5 12,3.5c2.6,0 4.8,1 6.4,2.8 M20,8.7c.8,1.4 1.2,3 1.2,5v3.1 " +
            "M3.7,14.6v4 M6.7,20v-6.4c0,-1.6.4,-2.6 1.2,-3.6 M10.1,8.2c.6,-.2 1.2,-.3 1.9,-.3 " +
            "c3.4,0 5.3,2.4 5.3,5.5v6.5 M9.4,21v-7.5c0,-1.6 1,-2.7 2.6,-2.7c1.6,0 2.6,1 2.6,2.6v3.1 " +
            "M12,15v2.1 M12,20.2v.9 M14.6,19.4v1.7",
    )
    private var fill: LinearGradient? = null
    private var buttonRadius = 0f
    private var pointer = MotionEvent.INVALID_POINTER_ID
    private var startedAt: Long? = null
    private var progress = 0f
    private var accepted = false
    private val advance = Runnable { advanceHold() }

    init {
        contentDescription = context.getString(R.string.privacy_accept)
        isFocusable = true
        // Accessibility services and keyboard users can activate the button directly.
        setOnClickListener { startHold() }
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val availableRadius = (minOf(w, h) / 2f - ringWidth).coerceAtLeast(0f)
        buttonRadius = minOf(32f * density, availableRadius)
        val cx = w / 2f
        val cy = h / 2f
        val edge = buttonRadius + ringWidth / 2f
        track.set(cx - edge, cy - edge, cx + edge, cy + edge)
        if (buttonRadius <= 0f) return
        fill = LinearGradient(
            cx - buttonRadius, cy - buttonRadius, cx + buttonRadius, cy + buttonRadius,
            0xff2866d6.toInt(), 0xff4285f4.toInt(), Shader.TileMode.CLAMP,
        )
    }

    override fun onDraw(canvas: Canvas) {
        if (buttonRadius <= 0f) return
        val cx = width / 2f
        val cy = height / 2f
        paint.style = Paint.Style.FILL
        paint.shader = fill
        canvas.drawCircle(cx, cy, buttonRadius, paint)
        paint.shader = null

        val iconScale = buttonRadius * 0.98f / 24f
        val restore = canvas.save()
        canvas.translate(cx - 12f * iconScale, cy - 12f * iconScale)
        canvas.scale(iconScale, iconScale)
        paint.color = Color.WHITE
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.65f
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        canvas.drawPath(fingerprint, paint)
        canvas.restoreToCount(restore)

        if (startedAt != null || accepted) {
            paint.strokeWidth = ringWidth
            paint.color = 0x52ffffff
            canvas.drawOval(track, paint)
            paint.color = 0xffb9d6ff.toInt()
            canvas.drawArc(track, -90f, progress * 360f, false, paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!inside(event.x, event.y)) return false
                pointer = event.getPointerId(0)
                parent.requestDisallowInterceptTouchEvent(true)
                startHold()
            }
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(pointer)
                if (index < 0 || !inside(event.getX(index), event.getY(index))) cancelHold()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> cancelHold()
        }
        return true
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) cancelHold()
    }

    override fun onDetachedFromWindow() {
        cancelHold()
        super.onDetachedFromWindow()
    }

    private fun startHold() {
        if (accepted || startedAt != null) return
        startedAt = SystemClock.uptimeMillis()
        progress = 0f
        if (pointer != MotionEvent.INVALID_POINTER_ID) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        onPressChanged(true)
        invalidate()
        postOnAnimation(advance)
    }

    private fun advanceHold() {
        val started = startedAt ?: return
        progress = ((SystemClock.uptimeMillis() - started) / HOLD_DURATION_MS.toFloat()).coerceAtMost(1f)
        invalidate()
        if (progress < 1f) {
            postOnAnimation(advance)
        } else {
            accepted = true
            startedAt = null
            onAccept()
        }
    }

    private fun cancelHold() {
        pointer = MotionEvent.INVALID_POINTER_ID
        parent?.requestDisallowInterceptTouchEvent(false)
        if (startedAt == null) return
        removeCallbacks(advance)
        startedAt = null
        progress = 0f
        onPressChanged(false)
        invalidate()
    }

    private fun inside(x: Float, y: Float) =
        hypot(x - width / 2f, y - height / 2f) <= minOf(width, height) / 2f + 5f * density

    private companion object {
        const val HOLD_DURATION_MS = 1_800L
    }
}

private class AgreementPaper(private val radius: Float, private val rippleHeight: Float) : Drawable() {
    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xff282a2f.toInt() }

    override fun onBoundsChange(bounds: Rect) {
        val left = bounds.left.toFloat()
        val right = bounds.right.toFloat()
        val top = bounds.top.toFloat()
        val bottom = bounds.bottom.toFloat() - rippleHeight
        val pitch = (right - left) / 8f
        path.rewind()
        path.moveTo(left, bottom)
        path.lineTo(left, top + radius)
        path.quadTo(left, top, left + radius, top)
        path.lineTo(right - radius, top)
        path.quadTo(right, top, right, top + radius)
        path.lineTo(right, bottom)
        for (index in 8 downTo 1) {
            val edge = left + (index - 1) * pitch
            path.quadTo(edge + pitch / 2f, bottom + 2f * rippleHeight, edge, bottom)
        }
        path.close()
    }

    override fun draw(canvas: Canvas) = canvas.drawPath(path, paint)

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Android")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
