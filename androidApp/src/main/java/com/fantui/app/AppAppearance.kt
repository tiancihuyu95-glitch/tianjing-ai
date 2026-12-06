package com.fantui.app

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.WindowCompat

internal val Context.isDarkTheme: Boolean
    get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

internal enum class AppearanceMode(val label: String, val nightMode: Int) {
    AUTO("自动", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM),
    DARK("深色", AppCompatDelegate.MODE_NIGHT_YES),
    LIGHT("浅色", AppCompatDelegate.MODE_NIGHT_NO);

    fun usesDarkTheme(context: Context): Boolean = when (this) {
        AUTO -> context.applicationContext.isDarkTheme
        DARK -> true
        LIGHT -> false
    }
}

internal object AppAppearance {
    private const val PREFERENCES = "appearance"
    private const val MODE = "mode"
    private const val LEGACY_DARK_THEME = "darkTheme"

    fun selection(context: Context): AppearanceMode {
        val prefs = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val saved = prefs.getString(MODE, null)
        return AppearanceMode.entries.firstOrNull { it.name == saved }
            ?: if (prefs.contains(LEGACY_DARK_THEME)) {
                if (prefs.getBoolean(LEGACY_DARK_THEME, false)) AppearanceMode.DARK else AppearanceMode.LIGHT
            } else AppearanceMode.AUTO
    }

    fun restore(context: Context) {
        AppCompatDelegate.setDefaultNightMode(selection(context).nightMode)
    }

    fun select(context: Context, mode: AppearanceMode) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit()
            .putString(MODE, mode.name)
            .apply()
        AppCompatDelegate.setDefaultNightMode(mode.nightMode)
    }
}

internal fun Window.styleNavigationBar(darkTheme: Boolean) {
    addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
    clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
    navigationBarColor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O || darkTheme) {
        Color.TRANSPARENT
    } else {
        0x66000000
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) navigationBarDividerColor = Color.TRANSPARENT
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) isNavigationBarContrastEnforced = false
    WindowCompat.getInsetsController(this, decorView)?.isAppearanceLightNavigationBars = !darkTheme
}
