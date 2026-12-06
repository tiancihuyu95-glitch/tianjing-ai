package com.fantui.app

import android.animation.ValueAnimator
import android.graphics.Outline
import android.os.Build
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.PathInterpolator
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.OnBackPressedCallback
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.core.animation.doOnEnd
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw

/** Transforms a page in a translucent window so a back gesture can reveal the calling activity. */
internal class PageBackNavigation(
    private val activity: AppCompatActivity,
    private val page: View,
) {
    private var presentation = Presentation()
    private var gesture: Pair<Presentation, PredictiveBackSwipe>? = null
    private var transition: ValueAnimator? = null
    private var opening = false
    private var closing = false
    private val unregister = when {
        Build.VERSION.SDK_INT >= 34 -> registerAnimatedBack()
        Build.VERSION.SDK_INT >= 33 -> registerPlatformBack { close() }
        else -> {
            val legacy = object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = close()
            }
            activity.onBackPressedDispatcher.addCallback(activity, legacy)
            val clear: () -> Unit = { legacy.remove() }
            clear
        }
    }

    init {
        page.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, presentation.corner)
            }
        }
        page.clipToOutline = true
    }

    fun enterFromRight(onShown: () -> Unit = {}) {
        if (!motionEnabled()) {
            onShown()
            return
        }
        opening = true
        page.doOnPreDraw {
            if (closing) return@doOnPreDraw
            render(Presentation(x = page.width.toFloat()))
            animateTo(Presentation(), SLIDE_DURATION_MS) {
                opening = false
                onShown()
            }
        }
    }

    fun close() = close(predictive = false)

    fun dispose() {
        unregister()
        cancelTransition()
    }

    private fun close(predictive: Boolean) {
        if (closing) return
        closing = true
        WindowCompat.getInsetsController(activity.window, page).hide(WindowInsetsCompat.Type.ime())
        if (page.width == 0 || !motionEnabled()) {
            finishWindow()
            return
        }
        val previewing = predictive && gesture != null && presentation.scale < 1f
        gesture = null
        if (previewing) {
            animateTo(presentation.copy(scale = 0.90f, opacity = 0f), 175, ::finishWindow)
        } else {
            render(Presentation(x = presentation.x.coerceAtLeast(0f)))
            animateTo(Presentation(x = page.width.toFloat()), SLIDE_DURATION_MS, ::finishWindow)
        }
    }

    @RequiresApi(34)
    private fun registerAnimatedBack(): () -> Unit =
        registerPlatformBack(object : OnBackAnimationCallback {
            override fun onBackStarted(backEvent: BackEvent) {
                if (opening || closing || !motionEnabled()) return
                cancelTransition()
                gesture = presentation to PredictiveBackSwipe(backEvent, page.resources.displayMetrics.density)
                onBackProgressed(backEvent)
            }

            override fun onBackProgressed(backEvent: BackEvent) {
                val (start, swipe) = gesture ?: return
                val frame = swipe.frame(backEvent, page.width, page.height)
                render(start.interpolate(Presentation(frame.x, frame.y, frame.scale, frame.corner), frame.proportion))
            }

            override fun onBackCancelled() {
                if (closing || gesture == null) return
                gesture = null
                animateTo(Presentation(), 190)
            }

            override fun onBackInvoked() = close(predictive = true)
        })

    @RequiresApi(33)
    private fun registerPlatformBack(callback: OnBackInvokedCallback): () -> Unit {
        val dispatcher = activity.onBackInvokedDispatcher
        dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
        return { dispatcher.unregisterOnBackInvokedCallback(callback) }
    }

    private fun animateTo(target: Presentation, durationMs: Long, finished: () -> Unit = {}) {
        cancelTransition()
        val start = presentation
        transition = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = PathInterpolator(0.20f, 0.68f, 0.30f, 1f)
            addUpdateListener { render(start.interpolate(target, it.animatedValue as Float)) }
            doOnEnd {
                transition = null
                finished()
            }
            start()
        }
    }

    private fun cancelTransition() {
        transition?.removeAllListeners()
        transition?.cancel()
        transition = null
    }

    private fun render(next: Presentation) {
        val cornerChanged = presentation.corner != next.corner
        presentation = next
        page.translationX = next.x
        page.translationY = next.y
        page.scaleX = next.scale
        page.scaleY = next.scale
        page.alpha = next.opacity
        if (cornerChanged) page.invalidateOutline()
    }

    @Suppress("DEPRECATION")
    private fun finishWindow() {
        activity.finish()
        activity.overridePendingTransition(0, 0)
    }

    private fun motionEnabled() = Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()

    private companion object {
        const val SLIDE_DURATION_MS = 275L
    }

    private data class Presentation(
        val x: Float = 0f,
        val y: Float = 0f,
        val scale: Float = 1f,
        val corner: Float = 0f,
        val opacity: Float = 1f,
    ) {
        fun interpolate(target: Presentation, fraction: Float): Presentation {
            fun mix(from: Float, to: Float) = from + (to - from) * fraction
            return Presentation(
                x = mix(x, target.x),
                y = mix(y, target.y),
                scale = mix(scale, target.scale),
                corner = mix(corner, target.corner),
                opacity = mix(opacity, target.opacity),
            )
        }
    }
}
