package com.fantui.app

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager.LayoutParams
import android.widget.FrameLayout
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import kotlin.math.roundToInt

internal fun Window.styleChatPreview() {
    WindowCompat.setDecorFitsSystemWindows(this, false)
    statusBarColor = Color.TRANSPARENT
    styleNavigationBar(darkTheme = true)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) isStatusBarContrastEnforced = false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        attributes = attributes.apply {
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }
    WindowCompat.getInsetsController(this, decorView).isAppearanceLightStatusBars = false
}

internal fun FrameLayout.addChatPreviewEdgeShades(placeControls: (Insets) -> Unit) {
    fun shade(gravity: Int, direction: GradientDrawable.Orientation, opacity: Int) = View(context).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        background = GradientDrawable(direction, intArrayOf(opacity shl 24, Color.TRANSPARENT))
        addView(this, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 0, gravity))
    }
    val topShade = shade(Gravity.TOP, GradientDrawable.Orientation.TOP_BOTTOM, 0x68)
    val bottomShade = shade(Gravity.BOTTOM, GradientDrawable.Orientation.BOTTOM_TOP, 0x58)
    val density = resources.displayMetrics.density
    ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
        val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        topShade.updateLayoutParams<FrameLayout.LayoutParams> { height = safe.top + (38 * density).roundToInt() }
        bottomShade.updateLayoutParams<FrameLayout.LayoutParams> { height = safe.bottom + (28 * density).roundToInt() }
        placeControls(safe)
        insets
    }
}
