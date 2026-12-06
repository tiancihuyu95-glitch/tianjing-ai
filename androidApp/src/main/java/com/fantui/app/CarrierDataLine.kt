package com.fantui.app

import android.app.Activity
import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.view.View
import android.view.ViewTreeObserver

internal data class CarrierDataLine(val subscription: Int, val enabled: Boolean) {
    val dataDisabled get() = subscription >= 0 && !enabled

    val issue: String? get() = when {
        subscription < 0 -> "没有可用的流量卡"
        !enabled -> "移动数据已关闭"
        else -> null
    }

    companion object {
        fun read(context: Context): CarrierDataLine {
            val subscription = SubscriptionManager.getDefaultDataSubscriptionId()
            val telephony = context.getSystemService(TelephonyManager::class.java)
            val enabled = if (subscription >= 0 && telephony != null && Build.VERSION.SDK_INT >= 26) {
                try {
                    telephony.createForSubscriptionId(subscription).isDataEnabled
                } catch (_: SecurityException) {
                    null
                } catch (_: UnsupportedOperationException) {
                    null
                }
            } else null
            // Android 7 and some older vendor builds lack a readable per-SIM telephony API.
            val resolver = context.contentResolver
            val dataOn = enabled ?: (Settings.Global.getInt(resolver, "mobile_data$subscription",
                Settings.Global.getInt(resolver, "mobile_data", 1)) != 0)
            return CarrierDataLine(subscription, dataOn)
        }
    }
}

/** Recheck the active SIM when its data setting changes, including after closing Quick Settings. */
internal class CarrierLineWatch(private val host: Activity, private val check: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    // Some devices never notify observers when the default data SIM is reassigned.
    // Only read local telephony state while the authorization window has focus.
    private val reconcile = object : Runnable {
        override fun run() {
            if (!host.hasWindowFocus()) return
            check()
            main.postDelayed(this, 1_000)
        }
    }
    private val focus = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
        main.removeCallbacks(reconcile)
        if (focused) reconcile.run()
    }
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = check()
    }

    fun start() {
        val sub = SubscriptionManager.getDefaultDataSubscriptionId()
        for (key in listOf("mobile_data", "mobile_data$sub", "multi_sim_data_call")) {
            host.contentResolver.registerContentObserver(Settings.Global.getUriFor(key), false, observer)
        }
        host.window.decorView.viewTreeObserver.addOnWindowFocusChangeListener(focus)
        if (host.hasWindowFocus()) reconcile.run() else check()
    }

    fun stop() {
        main.removeCallbacks(reconcile)
        host.contentResolver.unregisterContentObserver(observer)
        host.window.decorView.viewTreeObserver.let { if (it.isAlive) it.removeOnWindowFocusChangeListener(focus) }
    }
}

internal fun Activity.whenCarrierHostFocused(action: () -> Unit) {
    val decor = window.decorView
    if (isDestroyed || isFinishing || !decor.isAttachedToWindow) return
    if (hasWindowFocus()) { action(); return }
    // The outgoing carrier window still owns focus during its dismissal animation.
    val pending = object : ViewTreeObserver.OnWindowFocusChangeListener, View.OnAttachStateChangeListener {
        fun remove() {
            decor.removeOnAttachStateChangeListener(this)
            decor.viewTreeObserver.let { if (it.isAlive) it.removeOnWindowFocusChangeListener(this) }
        }
        override fun onWindowFocusChanged(focused: Boolean) {
            if (!focused) return
            remove()
            if (!isDestroyed && !isFinishing) action()
        }
        override fun onViewAttachedToWindow(view: View) = Unit
        override fun onViewDetachedFromWindow(view: View) = remove()
    }
    decor.addOnAttachStateChangeListener(pending)
    decor.viewTreeObserver.addOnWindowFocusChangeListener(pending)
}
