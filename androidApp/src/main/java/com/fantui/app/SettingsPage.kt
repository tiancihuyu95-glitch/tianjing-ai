package com.fantui.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.DrawableRes
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread

internal class SettingsPage(
    context: Context,
    onBack: () -> Unit,
    onAccount: () -> Unit,
    onOpenAlgorithm: () -> Unit,
    onOpenWatermark: () -> Unit,
    onAppearanceChange: (AppearanceMode) -> Boolean,
) : ProfileSubpageView(context) {
    private val actions = ProfileActions(this) {}
    private val secondary = if (dark) 0xffaabbd4.toInt() else 0xff5c6d87.toInt()
    private val dividerColor = context.getColor(R.color.card_divider)
    private val cacheSize = label("— MB", 12f, secondary)
    private var cacheRequest = 0
    private var clearingCache = false

    init {
        setBackgroundColor(if (dark) pageSurface else 0xfff2f3f5.toInt())
        addSettingsToolbar("设置", R.drawable.settings_icon_back, onBack)
        val rows = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(9), dp(4), dp(9), dp(18))
            addCard(
                actionRow("账号管理", R.drawable.settings_icon_account, onClick = onAccount),
                actionRow("水印管理", R.drawable.settings_icon_watermark, onClick = onOpenWatermark),
                appearanceRow(onAppearanceChange),
                actionRow("推送通知设置", R.drawable.settings_icon_notifications, onClick = actions::openNotificationSettings),
                actionRow("分享应用", R.drawable.settings_icon_share, onClick = actions::shareApp),
                actionRow("一键反馈", R.drawable.settings_icon_feedback, onClick = actions::feedback),
            )
            addCard(
                actionRow("算法公示", R.drawable.settings_icon_algorithm, onClick = onOpenAlgorithm),
                actionRow("隐私协议", R.drawable.settings_icon_privacy) {
                    actions.openAgreement(true)
                },
                actionRow("用户协议", R.drawable.settings_icon_terms) {
                    actions.openAgreement(false)
                },
            )
            addCard(actionRow("清理缓存", R.drawable.settings_icon_cache, cacheSize, ::confirmCacheClear))
            val version = "Version:${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE}.${BuildConfig.BUILD_DATE})"
            addView(label(version, 11f, secondary).apply {
                gravity = Gravity.CENTER
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16) })
        }
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            addView(rows, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateCache()
    }

    override fun onDetachedFromWindow() {
        actions.dismiss()
        super.onDetachedFromWindow()
    }

    private fun LinearLayout.addCard(vararg rows: View) {
        val card = LinearLayout(context).apply {
            orientation = VERTICAL
            background = rounded(10, context.getColor(R.color.card_background)).apply {
                if (dark) setStroke(1, surfaceOutline)
            }
            clipToOutline = true
            rows.forEachIndexed { index, row ->
                if (index > 0) {
                    val divider = View(context).apply { setBackgroundColor(dividerColor) }
                    addView(divider, LayoutParams(LayoutParams.MATCH_PARENT, 1).apply {
                        marginStart = dp(46)
                        marginEnd = dp(13)
                    })
                }
                addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dp(49)))
            }
        }
        addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            if (childCount > 0) topMargin = dp(12)
        })
    }

    private fun actionRow(title: String, @DrawableRes icon: Int, value: TextView? = null, onClick: () -> Unit) =
        baseRow(title, icon).apply {
            if (value != null) {
                addView(value, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT).apply {
                    marginEnd = dp(5)
                })
            }
            val chevron = ImageView(context).apply {
                setImageResource(R.drawable.settings_icon_chevron)
                setColorFilter(secondary)
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            addView(chevron, LayoutParams(dp(15), dp(15)))
            background = RippleDrawable(
                ColorStateList.valueOf(if (dark) 0x305a9fff else 0x264285f4),
                null,
                rounded(0, Color.WHITE),
            )
            isFocusable = true
            setOnClickListener { onClick() }
        }

    private fun appearanceRow(onChange: (AppearanceMode) -> Boolean) =
        baseRow("外观设置", R.drawable.settings_icon_appearance).apply {
            val capsule = LinearLayout(context).apply {
                setPadding(dp(2), dp(2), dp(2), dp(2))
                background = rounded(16, if (dark) pageSurface else 0xffe3ebf7.toInt()).apply {
                    if (dark) setStroke(1, surfaceOutline)
                }
            }
            val glyphColor = if (dark) 0xffb9c9e5.toInt() else 0xff3f5582.toInt()
            val choices = AppearanceMode.entries.associateWith { mode ->
                val icon = when (mode) {
                    AppearanceMode.AUTO -> R.drawable.settings_icon_mode_auto
                    AppearanceMode.DARK -> R.drawable.settings_icon_mode_dark
                    AppearanceMode.LIGHT -> R.drawable.settings_icon_mode_light
                }
                ImageButton(context).apply {
                    contentDescription = mode.label
                    setImageResource(icon)
                    scaleType = ImageView.ScaleType.CENTER
                    setPadding(0, 0, 0, 0)
                    isFocusable = true
                    capsule.addView(this, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
                }
            }
            fun showSelection(mode: AppearanceMode) {
                for ((choice, view) in choices) {
                    val selected = choice == mode
                    view.isSelected = selected
                    view.setColorFilter(if (selected) Color.WHITE else glyphColor)
                    view.background = if (selected) selectionCircle() else null
                }
            }
            for ((mode, button) in choices) {
                button.setOnClickListener { if (onChange(mode)) showSelection(mode) }
            }
            showSelection(AppAppearance.selection(context))
            addView(capsule, LayoutParams(dp(104), dp(32)).apply { marginStart = dp(8) })
        }

    private fun selectionCircle(): LayerDrawable {
        val circle = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xff4285f4.toInt())
        }
        return LayerDrawable(arrayOf(circle)).apply {
            setLayerSize(0, dp(26), dp(26))
            setLayerGravity(0, Gravity.CENTER)
        }
    }

    private fun baseRow(title: String, @DrawableRes symbol: Int) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(13), 0, dp(13), 0)
        val icon = ImageView(context).apply {
            setImageResource(symbol)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        addView(icon, LayoutParams(dp(24), dp(24)))
        addView(label(title, 14f, ink, 500), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply {
            marginStart = dp(9)
        })
    }

    private fun label(value: String, size: Float, color: Int, weight: Int = 400) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = AppTypography.face(context, weight)
        gravity = Gravity.CENTER_VERTICAL
        includeFontPadding = false
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

    private fun rounded(radius: Int, color: Int) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(color)
    }

    private fun confirmCacheClear() {
        if (clearingCache) return
        actions.confirm("将清理本应用的临时文件\n确认清理吗？", "清理") { updateCache(clear = true) }
    }

    private fun updateCache(clear: Boolean = false) {
        if (clearingCache) return
        clearingCache = clear
        val request = ++cacheRequest
        val application = context.applicationContext
        thread(name = "settings-cache") {
            val caches = listOfNotNull(application.cacheDir, application.externalCacheDir)
            val cleared = !clear || caches
                .map { runCatching { clearCacheDirectory(it.canonicalFile) }.getOrDefault(false) }
                .all { it }
            val bytes = runCatching { caches.sumOf { cacheBytes(it.canonicalFile) } }.getOrNull()
            Handler(Looper.getMainLooper()).post {
                if (request != cacheRequest) return@post
                clearingCache = false
                cacheSize.text = bytes?.let { context.getString(R.string.cache_size_mb, it / 1_000_000.0) } ?: "— MB"
                if (clear && isAttachedToWindow) {
                    val status = if (cleared) "缓存已清理" else "部分缓存未能清理"
                    Toast.makeText(application, status, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

private fun cacheBytes(directory: File): Long {
    val entries = directory.listFiles() ?: run {
        if (!directory.exists()) return 0
        throw IOException("Could not read cache directory")
    }
    return entries.sumOf { entry ->
        when {
            entry.canonicalFile != entry -> 0L
            entry.isDirectory -> cacheBytes(entry)
            entry.isFile -> entry.length()
            else -> 0L
        }
    }
}

private fun clearCacheDirectory(directory: File): Boolean {
    val entries = directory.listFiles() ?: return !directory.exists()
    return entries.map(::deleteCacheEntry).all { it }
}

private fun deleteCacheEntry(entry: File): Boolean {
    val childrenCleared = if (entry.isDirectory && entry.canonicalFile == entry) {
        clearCacheDirectory(entry)
    } else {
        true
    }
    return (entry.delete() || !entry.exists()) && childrenCleared
}
