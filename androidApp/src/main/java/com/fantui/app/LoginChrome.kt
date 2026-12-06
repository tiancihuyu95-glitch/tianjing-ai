package com.fantui.app

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewTreeObserver
import android.view.accessibility.AccessibilityManager
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnDetach
import androidx.core.view.doOnPreDraw
import androidx.core.view.WindowCompat
import kotlin.math.roundToInt

internal fun Context.loginDp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

internal fun Window.styleLoginBars(dark: Boolean) {
    clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
    WindowCompat.setDecorFitsSystemWindows(this, false)
    statusBarColor = Color.TRANSPARENT
    styleNavigationBar(dark)
    WindowCompat.getInsetsController(this, decorView).isAppearanceLightStatusBars = !dark
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) isStatusBarContrastEnforced = false
}

// The carrier SDK hosts native activities outside AppCompat's night-mode override.
internal fun Context.carrierThemeContext(): Context {
    val dark = AppAppearance.selection(this).usesDarkTheme(this)
    if (dark == isDarkTheme) return this
    val config = Configuration(resources.configuration)
    val nightMode = if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
    config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
    return createConfigurationContext(config)
}

internal fun ImageView.styleLoginBackButton(tint: Int = context.getColor(R.color.login_primary)) {
    contentDescription = "返回"
    scaleType = ImageView.ScaleType.CENTER
    setPadding(0, 0, 0, 0)
    imageTintList = null
    clearColorFilter()
    setImageDrawable(ProfileIcon.BACK.drawable(tint, context.loginDp(22)))
    background = null
}

internal fun TextView.styleOtherLogin(tint: Int) {
    setText(R.string.login_other_methods)
    textSize = 14f
    typeface = AppTypography.face(context, 550)
    setTextColor(tint)
    gravity = Gravity.CENTER
    setSingleLine()
    includeFontPadding = false
    setPaddingRelative(context.loginDp(8), 0, context.loginDp(8), 0)
    isFocusable = true
    background = null
}

internal fun Context.loginAgreementMark(): StateListDrawable {
    val border = getColor(R.color.login_agreement_outline)
    val size = loginDp(16)
    val unchecked = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setSize(size, size)
        setColor(Color.TRANSPARENT)
        setStroke(loginDp(1), border)
    }
    val selectedFill = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setSize(size, size)
        setColor(0xff2861d4.toInt())
    }
    val checkSize = loginDp(14)
    val checked = LayerDrawable(arrayOf(selectedFill, ProfileIcon.CHECK.drawable(Color.WHITE, checkSize))).apply {
        setLayerSize(1, checkSize, checkSize)
        setLayerGravity(1, Gravity.CENTER)
    }
    return StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_checked), checked)
        addState(intArrayOf(), unchecked)
    }
}

/** A non-modal notice that finishes on the originating screen before navigation starts. */
internal fun showLoginNotice(
    content: FrameLayout,
    @StringRes message: Int,
    centered: Boolean = false,
    whileVisible: (() -> Boolean)? = null,
    afterNotice: () -> Unit = {},
) {
    val context = content.context
    val notice = TextView(context).apply {
        if (!centered) id = R.id.login_data_notice
        setText(message)
        textSize = 14f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(context.loginDp(18), context.loginDp(10), context.loginDp(18), context.loginDp(10))
        background = GradientDrawable().apply {
            cornerRadius = context.loginDp(22).toFloat()
            setColor(0xf02a2b30.toInt())
        }
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        elevation = context.loginDp(6).toFloat()
    }
    val position = if (centered) Gravity.CENTER else Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
    content.addView(notice, FrameLayout.LayoutParams(-2, -2, position).apply {
        if (!centered) {
            val insets = ViewCompat.getRootWindowInsets(content)?.getInsets(WindowInsetsCompat.Type.systemBars())
            bottomMargin = context.loginDp(80) + (insets?.bottom ?: 0)
        }
        marginStart = context.loginDp(16)
        marginEnd = context.loginDp(16)
    })
    val hide = Runnable {
        notice.animate().alpha(0f).setDuration(140).withEndAction {
            content.removeView(notice)
            afterNotice()
        }.start()
    }
    val focus = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
        if (!focused) content.removeView(notice)
    }
    // A tab or subpage can change underneath a non-modal notice without losing window focus.
    val layout = whileVisible?.let { visible ->
        ViewTreeObserver.OnGlobalLayoutListener { if (!visible()) content.removeView(notice) }
    }
    if (layout != null) notice.viewTreeObserver.addOnGlobalLayoutListener(layout)
    notice.viewTreeObserver.addOnWindowFocusChangeListener(focus)
    notice.doOnDetach {
        it.removeCallbacks(hide)
        it.animate().cancel()
        val observer = content.viewTreeObserver
        if (observer.isAlive) {
            observer.removeOnWindowFocusChangeListener(focus)
            if (layout != null) observer.removeOnGlobalLayoutListener(layout)
        }
    }
    notice.doOnPreDraw {
        val duration = if (Build.VERSION.SDK_INT >= 29) {
            context.getSystemService(AccessibilityManager::class.java)
                .getRecommendedTimeoutMillis(1600, AccessibilityManager.FLAG_CONTENT_TEXT)
        } else 1600
        notice.postDelayed(hide, duration.toLong())
    }
}
