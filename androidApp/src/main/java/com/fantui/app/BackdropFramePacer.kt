package com.fantui.app

import android.os.SystemClock
import android.view.View

/** Coalesces repeated backdrop redraws while the foreground is scrolling. */
internal class BackdropFramePacer(private val view: View, private val redraw: () -> Unit) {
    private var interval = 0L
    private var lastRedraw = 0L
    private var scheduled = false
    private val frame = Runnable {
        scheduled = false
        lastRedraw = SystemClock.uptimeMillis()
        redraw()
    }

    fun setInterval(milliseconds: Long) {
        if (interval == milliseconds) return
        interval = milliseconds
        cancel()
        if (milliseconds == 0L) redraw()
    }

    fun request() {
        if (interval == 0L || !view.isAttachedToWindow) {
            redraw()
            return
        }
        if (scheduled) return
        val delay = (lastRedraw + interval - SystemClock.uptimeMillis()).coerceAtLeast(0L)
        if (delay == 0L) {
            frame.run()
        } else {
            scheduled = true
            view.postDelayed(frame, delay)
        }
    }

    fun cancel() {
        if (!scheduled) return
        view.removeCallbacks(frame)
        scheduled = false
    }
}
