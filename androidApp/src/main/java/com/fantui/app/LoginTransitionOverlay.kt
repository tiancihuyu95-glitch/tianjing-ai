package com.fantui.app

import android.os.SystemClock
import androidx.core.view.doOnPreDraw

/** An in-window modal so the carrier SDK can still check the calling activity's window focus. */
internal class LoginTransitionOverlay(private val host: KuiklyRenderActivity) :
    AccountProgressLayer(host, R.string.login_transition) {
    private var earliestNavigation = 0L
    private var pendingNavigation: Runnable? = null
    private var leaving = false

    init {
        id = R.id.login_transition
        alpha = 0f
    }

    private val origin = host.loginOrigin
    val isHostActive: () -> Boolean = {
        host.hasWindowFocus() && origin != null && host.loginOrigin == origin && !host.isFinishing && !host.isDestroyed
    }

    fun show(onStart: () -> Unit) {
        attach(::dismiss)
        doOnPreDraw {
            earliestNavigation = SystemClock.uptimeMillis() + 1_500L
            animate().alpha(1f).setDuration(140L).start()
            if (isHostActive()) onStart() else dismiss()
        }
    }

    // Start the carrier check immediately. Only the handoff waits for a readable animation.
    fun afterMinimumDisplay(action: () -> Unit) {
        if (leaving || !isAttachedToWindow || !isHostActive()) {
            dismiss()
            return
        }
        val remaining = earliestNavigation - SystemClock.uptimeMillis()
        if (remaining <= 0L) {
            action()
            return
        }
        val task = Runnable {
            pendingNavigation = null
            if (!leaving && isHostActive()) action() else dismiss()
        }
        pendingNavigation?.let(::removeCallbacks)
        pendingNavigation = task
        postDelayed(task, remaining)
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus && !leaving) {
            leaving = true
            MobileVerification.cancelPendingAuthorization(isHostActive)
            animate().alpha(0f).setDuration(180L).withEndAction { dismiss() }.start()
        }
    }

    override fun onDetachedFromWindow() {
        leaving = true
        pendingNavigation?.let(::removeCallbacks)
        pendingNavigation = null
        animate().cancel()
        MobileVerification.cancelPendingAuthorization(isHostActive)
        super.onDetachedFromWindow()
    }
}
