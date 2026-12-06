package com.fantui.app

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.OnBackPressedCallback
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity

internal open class AccountProgressLayer(
    private val activity: Activity,
    @StringRes message: Int,
) : FrameLayout(activity) {
    private val content = activity.findViewById<FrameLayout>(android.R.id.content)
    private var unregisterBack: (() -> Unit)? = null
    private val card: LinearLayout

    init {
        isClickable = true
        isFocusableInTouchMode = true
        card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = context.loginDp(12).toFloat()
                setColor(0xc4000000.toInt())
            }
            val diameter = context.loginDp(32)
            addView(LoginSpokesView(context), LinearLayout.LayoutParams(diameter, diameter))
            addView(TextView(context).apply {
                setText(message)
                textSize = 12f
                typeface = AppTypography.face(context, 500)
                includeFontPadding = false
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
            }, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = context.loginDp(9)
            })
        }
        val size = context.loginDp(96)
        addView(card, LayoutParams(size, size, Gravity.CENTER))
    }

    fun attach(onBack: () -> Unit) {
        content.addView(this, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        requestFocus()
        if (Build.VERSION.SDK_INT >= 33) {
            val callback = OnBackInvokedCallback { onBack() }
            val dispatcher = activity.onBackInvokedDispatcher
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback)
            unregisterBack = { dispatcher.unregisterOnBackInvokedCallback(callback) }
        } else if (activity is AppCompatActivity) {
            val callback = object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = onBack()
            }
            activity.onBackPressedDispatcher.addCallback(activity, callback)
            unregisterBack = { callback.remove() }
        } else {
            setOnKeyListener { _, key, event ->
                if (key != KeyEvent.KEYCODE_BACK) false else {
                    if (event.action == KeyEvent.ACTION_UP) onBack()
                    true
                }
            }
        }
    }

    private var shownAt = 0L
    private val reveal = Runnable {
        shownAt = SystemClock.uptimeMillis()
        card.apply {
            alpha = 0f
            visibility = View.VISIBLE
            animate().alpha(1f).setDuration(120L).start()
        }
    }

    fun attachForNavigation(onBack: () -> Unit) {
        attach(onBack)
        reveal.run()
    }

    fun attachForRequest(onBack: () -> Unit = {}) {
        card.visibility = View.INVISIBLE
        attach(onBack)
        postDelayed(reveal, 160L)
    }

    fun whenRequestEnds(action: () -> Unit) {
        removeCallbacks(reveal)
        val remaining = shownAt + 1_000L - SystemClock.uptimeMillis()
        if (shownAt != 0L && remaining > 0L && isAttachedToWindow && hasWindowFocus()) {
            Handler(Looper.getMainLooper()).postDelayed({ action() }, remaining)
        } else action()
    }

    fun dismiss() { content.removeView(this) }

    override fun onDetachedFromWindow() {
        removeCallbacks(reveal)
        unregisterBack?.invoke()
        unregisterBack = null
        super.onDetachedFromWindow()
    }
}

/** Protect the pending action immediately. Show the card only if the network takes a moment. */
internal fun <T> AppCompatActivity.runAccountRequest(
    @StringRes message: Int,
    work: () -> T,
    done: (Result<T>) -> Unit,
) {
    val layer = AccountProgressLayer(this, message)
    layer.id = R.id.account_request_progress
    layer.attachForRequest()
    AccountApi.async(work) { result ->
        layer.whenRequestEnds {
            layer.dismiss()
            done(result)
        }
    }
}

// Radial pulse adapted from Uiverse.io by PriyanshuGupta28.
private class LoginSpokesView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val ease = PathInterpolator(0.25f, 0.1f, 0.25f, 1f)
    private var phase = 0f
    private val motion = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1_000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()) motion.start()
    }

    override fun onDetachedFromWindow() {
        motion.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val bar = minOf(width, height) / 5.6f
        val saved = canvas.save()
        canvas.translate(width / 2f, height / 2f)
        for (spoke in 1..10) {
            canvas.rotate(36f)
            val t = (phase + 1f - spoke / 10f) % 1f
            val pulse = when {
                t < 0.3f || t >= 0.6f -> 0f
                t < 0.5f -> ease.getInterpolation((t - 0.3f) / 0.2f)
                else -> 1f - ease.getInterpolation((t - 0.5f) / 0.1f)
            }
            val radius = bar * (1.5f + 0.75f * pulse)
            canvas.drawRect(-bar / 6f, radius - bar / 2f, bar / 6f, radius + bar / 2f, paint)
        }
        canvas.restoreToCount(saved)
    }
}
