package com.fantui.app

import android.app.Activity
import android.app.Application
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import org.json.JSONArray
import kotlin.math.min
import kotlin.math.roundToInt

// The current activity owns the dialog window. The application owns the feed and dismissal history.
internal class AnnouncementPopups(private val app: Application) : Application.ActivityLifecycleCallbacks {
    private data class Poster(val revision: String, val title: String, val url: String)
    private val main = Handler(Looper.getMainLooper())
    private val prefs = app.getSharedPreferences("announcement_popups", Context.MODE_PRIVATE)
    private val dismissed = prefs.getStringSet("dismissed", emptySet()).orEmpty().toMutableSet()
    private var host: Activity? = null
    private var feed: AppEventStream? = null
    private var generation = 0
    private var queue = emptyList<Poster>()
    private var receivedSnapshot = false
    private val retryAt = mutableMapOf<String, Long>()
    private var current: Poster? = null
    private var target: CustomTarget<Drawable>? = null
    private var dialog: Dialog? = null
    private var updateVisible = false

    fun pauseForUpdate(visible: Boolean) {
        if (updateVisible == visible) return
        updateVisible = visible
        if (visible) clearWindow() else present()
    }
    private val retry = Runnable { present() }
    private val stop = Runnable {
        if (host == null) {
            generation++
            feed?.close()
            feed = null
            queue = emptyList()
            receivedSnapshot = false
            retryAt.clear()
        }
    }

    override fun onActivityResumed(activity: Activity) {
        if (activity is LaunchActivity || activity is AccountBanActivity || AccountRestriction.current() != null || !PrivacyConsent.hasAccepted(app)) return
        main.removeCallbacks(stop)
        if (host !== activity) clearWindow()
        host = activity
        if (feed == null) {
            val version = ++generation
            feed = AppEventStream(AppApi.popupStream) { name, data ->
                if (name == "popups.snapshot") {
                    val snapshot = runCatching {
                        val rows = JSONArray(data)
                        List(rows.length()) { index ->
                            val row = rows.getJSONObject(index)
                            Poster(row.getString("revision"), row.getString("title"), row.getString("imageUrl"))
                        }
                    }.getOrNull()
                    if (snapshot != null) main.post { if (version == generation) update(snapshot) }
                }
            }.also { it.start() }
        }
        present()
    }

    override fun onActivityPaused(activity: Activity) {
        if (activity !== host) return
        host = null
        clearWindow()
        main.removeCallbacks(retry)
        main.postDelayed(stop, 350)
    }

    private fun update(snapshot: List<Poster>) {
        // Signed-in users receive the same publication through their account inbox.
        if (receivedSnapshot && host != null && AccountApi.token(app).isEmpty() &&
            snapshot.any { it !in queue && it.revision !in dismissed }) {
            InboxNotifications.playForegroundSound(app)
        }
        receivedSnapshot = true
        queue = snapshot
        val active = snapshot.mapTo(mutableSetOf()) { it.revision }
        if (dismissed.retainAll(active)) saveDismissals()
        retryAt.keys.retainAll(active)
        if (current != null && current !in snapshot) clearWindow()
        present()
    }
    private fun saveDismissals() = prefs.edit().putStringSet("dismissed", dismissed.toSet()).apply()

    private fun clearWindow() {
        current = null
        dialog?.setOnDismissListener(null)
        dialog?.dismiss()
        dialog = null
        target?.let { Glide.with(app).clear(it) }
        target = null
    }

    private fun present() {
        val activity = host ?: return
        if (updateVisible || activity.isFinishing || activity.isDestroyed || current != null) return
        val now = SystemClock.uptimeMillis()
        val pending = queue.filter { it.revision !in dismissed }
        val poster = pending.firstOrNull { (retryAt[it.revision] ?: 0L) <= now }
        main.removeCallbacks(retry)
        if (poster == null) {
            pending.mapNotNull { retryAt[it.revision] }.minOrNull()?.let { main.postAtTime(retry, it) }
            return
        }
        val decor = activity.window.decorView
        val width = ((decor.width.takeIf { it>0 } ?: app.resources.displayMetrics.widthPixels)*0.84f).roundToInt().coerceAtLeast(1)
        val height = ((decor.height.takeIf { it>0 } ?: app.resources.displayMetrics.heightPixels)*0.68f).roundToInt().coerceAtLeast(1)
        current = poster
        val loader = object : CustomTarget<Drawable>(width, height) {
            override fun onResourceReady(resource: Drawable, transition: Transition<in Drawable>?) {
                if (current != poster || activity !== host || activity.isFinishing || activity.isDestroyed) return
                val ratio = resource.intrinsicWidth.coerceAtLeast(1).toFloat() / resource.intrinsicHeight.coerceAtLeast(1)
                val w = min(width.toFloat(), height * ratio).roundToInt().coerceAtLeast(1)
                show(activity, poster, resource, w, (w / ratio).roundToInt().coerceIn(1,height))
            }
            override fun onLoadFailed(errorDrawable: Drawable?) {
                main.post {
                    if (target !== this) return@post
                    retryAt[poster.revision] = SystemClock.uptimeMillis() + 15000
                    clearWindow()
                    present()
                }
            }
            override fun onLoadCleared(placeholder: Drawable?) {}
        }
        target = loader
        Glide.with(app).load(AccountApi.imageUrl(poster.url)).fitCenter().into(loader)
    }

    private fun show(activity: Activity, poster: Poster, image: Drawable, width: Int, height: Int) {
        fun dp(n: Int) = (n * activity.resources.displayMetrics.density).roundToInt()
        val windowDialog = Dialog(activity)
        windowDialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val content = LinearLayout(activity).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.VERTICAL
            addView(ImageView(activity).apply {
                contentDescription = poster.title
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageDrawable(image)
            }, LinearLayout.LayoutParams(width, height))
            val close = ImageButton(activity).apply {
                contentDescription = "关闭公告"
                background = null
                setImageDrawable(ProfileIcon.CLOSE.drawable(Color.WHITE, dp(18)))
                scaleType = ImageView.ScaleType.CENTER
                setOnClickListener { windowDialog.dismiss() }
            }
            val ring = View(activity).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(0x55000000); setStroke(dp(1), 0xbfffffff.toInt())
                }
            }
            addView(FrameLayout(activity).apply {
                addView(ring, FrameLayout.LayoutParams(dp(30),dp(30),Gravity.CENTER))
                addView(close, FrameLayout.LayoutParams(-1,-1))
            }, LinearLayout.LayoutParams(dp(48),dp(48)).apply { topMargin = dp(8) })
        }
        windowDialog.setContentView(content)
        windowDialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(width.coerceAtLeast(dp(48)), WindowManager.LayoutParams.WRAP_CONTENT)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.60f)
        }
        windowDialog.setCanceledOnTouchOutside(false)
        windowDialog.setOnDismissListener {
            if (dialog !== windowDialog) return@setOnDismissListener
            dismissed.add(poster.revision)
            saveDismissals()
            clearWindow()
            present()
        }
        dialog = windowDialog
        windowDialog.show()
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) {}
    override fun onActivityStarted(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}
}
