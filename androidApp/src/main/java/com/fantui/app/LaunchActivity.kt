package com.fantui.app

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.Drawable
import androidx.core.graphics.ColorUtils
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.core.view.WindowCompat
import androidx.core.view.doOnPreDraw

internal const val LAUNCH_ARTWORK_STARTED_AT = "launchArtworkStartedAt"
internal const val LAUNCH_DURATION_MS = 2_000L
internal const val LAUNCH_DISSOLVE_MS = 280L

class LaunchActivity : Activity() {
    private var posterTarget: CustomTarget<Bitmap>? = null
    private var awaitingPoster = false
    private var posterVisible = false
    private val posterTimeout = Runnable {
        if (awaitingPoster && !isFinishing && !isDestroyed) openHome(0L)
    }
    private var openingHome = false
    private var privacyRequired = false
    private var showingPrivacy = false
    private var unregisterPrivacyBack: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        val container = FrameLayout(this)
        privacyRequired = !PrivacyConsent.hasAccepted(this)
        if (privacyRequired) registerPrivacyBack()
        if (privacyRequired && savedInstanceState?.getBoolean(PRIVACY_VISIBLE) == true) {
            setContentView(container)
            showPrivacy(container)
            return
        }
        window.styleNavigationBar(darkTheme = false)
        WindowCompat.getInsetsController(window, window.decorView)?.isAppearanceLightStatusBars = true

        val artwork = LaunchArtworkView(this)
        var artworkStartedAt = 0L
        var launchScheduled = false
        val continueLaunch = Runnable {
            if (launchScheduled || !artwork.isAttachedToWindow || isFinishing || isDestroyed) return@Runnable
            launchScheduled = true
            if (privacyRequired) {
                val delay = (artworkStartedAt + LAUNCH_DURATION_MS - LAUNCH_DISSOLVE_MS
                    - SystemClock.uptimeMillis()).coerceAtLeast(0L)
                artwork.postDelayed({
                    if (artwork.isAttachedToWindow && !isFinishing && !isDestroyed) {
                        showPrivacy(container, artwork)
                    }
                }, delay)
            } else {
                completeLaunch(container, artworkStartedAt)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { preview ->
                preview.remove()
                if (!launchScheduled) {
                    artworkStartedAt = SystemClock.uptimeMillis()
                    artwork.removeCallbacks(continueLaunch)
                    artwork.postOnAnimation(continueLaunch)
                }
            }
        }

        container.addView(artwork, fullScreen())
        setContentView(container)
        artwork.doOnPreDraw {
            artworkStartedAt = SystemClock.uptimeMillis()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Some older devices do not dispatch an exit callback for a solid-color splash.
                artwork.postDelayed(continueLaunch, 500L)
            } else {
                artwork.postOnAnimation(continueLaunch)
            }
        }
    }

    private fun showPrivacy(container: FrameLayout, artwork: LaunchArtworkView? = null) {
        showingPrivacy = true
        val privacy = PrivacyAgreementView(this, onDecline = ::finishAndRemoveTask) {
            if (!openingHome && !isFinishing && !isDestroyed) {
                PrivacyConsent.accept(this)
                privacyRequired = false
                showingPrivacy = false
                unregisterPrivacyBack?.invoke()
                unregisterPrivacyBack = null
                completeLaunch(container, 0L)
            }
        }
        container.addView(privacy, 0, fullScreen())
        if (artwork == null) {
            stylePrivacyBars()
        } else {
            privacy.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            privacy.doOnPreDraw {
                artwork.revealContent(LAUNCH_DISSOLVE_MS) {
                    container.removeView(artwork)
                    privacy.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                    stylePrivacyBars()
                }
            }
        }
    }

    private fun completeLaunch(container: FrameLayout, startedAt: Long) {
        if (awaitingPoster || posterVisible || openingHome) return
        if (!UpgradeCompletionPoster.shouldCheck(this)) {
            openHome(startedAt)
            return
        }
        awaitingPoster = true
        // A weak network must not trap the user on the launch artwork.
        window.decorView.postDelayed(posterTimeout, 5500L)
        val app = applicationContext
        AccountApi.async({ UpgradeCompletionPoster.fetch(app, BuildConfig.VERSION_CODE) }) { result ->
            if (isFinishing || isDestroyed || !awaitingPoster) return@async
            val file = result.getOrNull()
            if (file == null) {
                if (result.isSuccess) UpgradeCompletionPoster.markHandled(this)
                openHome(startedAt)
                return@async
            }
            val display = resources.displayMetrics
            val target = object : CustomTarget<Bitmap>(display.widthPixels, display.heightPixels) {
                override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                    if (isFinishing || isDestroyed || !awaitingPoster) return
                    awaitingPoster = false
                    window.decorView.removeCallbacks(posterTimeout)
                    posterVisible = true
                    val bars = WindowCompat.getInsetsController(window, container)
                    bars.isAppearanceLightStatusBars = ColorUtils.calculateLuminance(resource.getPixel(resource.width / 2, 0)) > 0.45
                    bars.isAppearanceLightNavigationBars = ColorUtils.calculateLuminance(resource.getPixel(resource.width / 2, resource.height - 1)) > 0.45
                    container.removeAllViews()
                    container.addView(UpgradePosterView(this@LaunchActivity, resource).apply {
                        setOnClickListener { enterFromPoster() }
                    }, fullScreen())
                }
                override fun onLoadFailed(errorDrawable: Drawable?) {
                    file.delete()
                    if (awaitingPoster && !isFinishing && !isDestroyed) openHome(startedAt)
                }
                override fun onLoadCleared(placeholder: Drawable?) {}
            }
            posterTarget = target
            Glide.with(this).asBitmap().load(file).fitCenter().disallowHardwareConfig().into(target)
        }
    }

    private fun enterFromPoster() {
        if (!posterVisible || openingHome) return
        UpgradeCompletionPoster.markHandled(this)
        openHome(0L)
    }

    private fun stylePrivacyBars() {
        window.styleNavigationBar(darkTheme = true)
        WindowCompat.getInsetsController(window, window.decorView)?.isAppearanceLightStatusBars = false
    }

    private fun registerPrivacyBack() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val callback = OnBackInvokedCallback {}
            val dispatcher = onBackInvokedDispatcher
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
            unregisterPrivacyBack = { dispatcher.unregisterOnBackInvokedCallback(callback) }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(PRIVACY_VISIBLE, showingPrivacy)
    }

    @Deprecated("Legacy Android back dispatch")
    override fun onBackPressed() {
        if (posterVisible) enterFromPoster() else if (!privacyRequired) super.onBackPressed()
    }

    override fun onDestroy() {
        awaitingPoster = false
        window.decorView.removeCallbacks(posterTimeout)
        posterTarget?.let { Glide.with(applicationContext).clear(it) }
        unregisterPrivacyBack?.invoke()
        super.onDestroy()
    }

    private fun openHome(startedAt: Long) {
        if (openingHome) return
        awaitingPoster = false
        window.decorView.removeCallbacks(posterTimeout)
        openingHome = true
        startActivity(Intent(this, KuiklyRenderActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
            putExtra(LAUNCH_ARTWORK_STARTED_AT, startedAt)
        })
    }

    private fun fullScreen() = FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT,
    )

    override fun onStop() {
        super.onStop()
        // Keep displaying the artwork until the home window has covered this one.
        if (openingHome) finish()
    }

    private companion object {
        const val PRIVACY_VISIBLE = "privacyVisible"
    }
}
