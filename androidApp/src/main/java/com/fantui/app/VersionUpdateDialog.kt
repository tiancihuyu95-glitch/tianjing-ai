package com.fantui.app

import android.app.Activity
import android.app.Dialog
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.min
import kotlin.math.roundToInt

internal class VersionUpdatePrompt(val dialog: Dialog, val render: (ApkDownloadState) -> Unit)

internal fun versionUpdateDialog(
    activity: Activity, release: AndroidRelease, onLater: () -> Unit, onUpdate: () -> Unit,
): VersionUpdatePrompt {
    fun dp(value: Int) = (value * activity.resources.displayMetrics.density).roundToInt()
    val decor = activity.window.decorView
    val visible = Rect().also(decor::getWindowVisibleDisplayFrame)
    val availableWidth = visible.width().takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
    val availableHeight = visible.height().takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels
    val width = min(dp(360), (availableWidth * 0.89f).roundToInt())
    val maxHeight = (availableHeight * 0.90f).roundToInt()
    val dark = activity.isDarkTheme
    val ink = if (dark) 0xfff4f6ff.toInt() else 0xff15171c.toInt()
    val body = if (dark) 0xffd2d7e2.toInt() else 0xff353940.toInt()
    val blue = 0xff0757ff.toInt()
    val link = if (dark) 0xff94b6ff.toInt() else 0xff125bea.toInt()
    fun rounded(radius: Int, color: Int) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(color)
    }
    fun text(value: String, size: Float, weight: Int, color: Int) = TextView(activity).apply {
        text = value
        textSize = size
        typeface = AppTypography.face(activity, weight)
        setTextColor(color)
        includeFontPadding = false
    }
    val root = object : FrameLayout(activity) {
        override fun onMeasure(w: Int, h: Int) {
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(min(maxHeight, MeasureSpec.getSize(h).takeIf { it > 0 } ?: maxHeight), MeasureSpec.AT_MOST))
        }
    }
    val shortScreen = maxHeight < dp(350)
    val overhang = dp(if (shortScreen) 12 else 30)
    root.background = InsetDrawable(rounded(18, if (dark) 0xff20232c.toInt() else Color.WHITE), 0, overhang, 0, 0)
    root.setPadding(0, 0, 0, 0)

    val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    root.addView(column, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    val scroll = object : ScrollView(activity) {
        override fun dispatchDraw(canvas: Canvas) {
            val saved = canvas.save()
            // Scrolled text stays on the card. At rest the pilot can rise above its rim.
            canvas.clipRect(0, scrollY + min(scrollY, overhang), width, scrollY + height)
            super.dispatchDraw(canvas)
            canvas.restoreToCount(saved)
        }
    }.apply {
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
    }
    val content = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    scroll.addView(content)
    column.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f))

    val hero = FrameLayout(activity).apply { clipChildren = false; clipToPadding = false }
    content.clipChildren = false
    content.clipToPadding = false
    val artWidth = min((width * 0.55f).roundToInt(), dp(if (shortScreen) 100 else 190))
    val artHeight = (artWidth * 0.90f).roundToInt()
    hero.addView(ImageView(activity).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        setImageResource(R.drawable.version_update_saucer)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }, FrameLayout.LayoutParams(artWidth, artHeight, Gravity.TOP or Gravity.END))
    val heading = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    val name = release.version
    heading.addView(text(release.title, 26f, 800, ink))
    heading.addView(text(if (name.startsWith("v", ignoreCase = true)) name else "V$name", 25f, 750, ink),
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(3) })
    hero.addView(heading, FrameLayout.LayoutParams((width * 0.53f).roundToInt(), WRAP_CONTENT).apply {
        leftMargin = dp(21)
        topMargin = overhang + dp(if (shortScreen) 12 else 22)
        bottomMargin = dp(14)
    })
    // The light beam extends below the heading, beside the release-notes label.
    content.addView(hero, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = -min(overhang, dp(15)) })
    val notes = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(22), 0, dp(22), dp(5))
        addView(text(release.notesTitle, 17f, 700, ink))
        addView(text(release.notes, 15f, 400, body).apply { setLineSpacing(dp(3).toFloat(), 1f) },
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(9) })
    }
    content.addView(notes)

    val actions = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(32), dp(if (shortScreen) 8 else 17), dp(32), dp(if (release.forced) 22 else 8))
    }
    val fill = ClipDrawable(ColorDrawable(0xff0844cc.toInt()), Gravity.LEFT, ClipDrawable.HORIZONTAL)
    val update = text(release.updateLabel, 17f, 700, Color.WHITE).apply {
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(9), dp(12), dp(9))
        minHeight = dp(47)
        background = LayerDrawable(arrayOf(rounded(30, blue), fill))
        clipToOutline = true
        isFocusable = true
        setOnClickListener { onUpdate() }
    }
    val error = text("", 13f, 400, body).apply {
        gravity = Gravity.CENTER
        setPadding(0, 0, 0, dp(8))
        visibility = View.GONE
    }
    actions.addView(error)
    actions.addView(update, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    if (!release.forced) actions.addView(text(release.laterLabel, 15f, 500, link).apply {
        gravity = Gravity.CENTER
        minHeight = dp(46)
        setPadding(dp(8), dp(6), dp(8), dp(6))
        isFocusable = true
        setOnClickListener { onLater() }
    }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    column.addView(actions)
    val dialog = Dialog(activity).apply {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(root)
        setCancelable(!release.forced)
        setCanceledOnTouchOutside(false)
        if (!release.forced) setOnCancelListener { onLater() }
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(width, WRAP_CONTENT)
            setGravity(Gravity.CENTER)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(if (dark) 0.65f else 0.43f)
        }
    }
    return VersionUpdatePrompt(dialog) { state ->
        val transfer = state as? ApkDownloadState.Downloading
        val percent = transfer?.takeIf { it.total > 0 }?.let { ((it.received.toDouble() / it.total) * 100).toInt().coerceIn(0, 100) }
        fill.level = (percent ?: 0) * 100
        update.isEnabled = transfer == null && state !is ApkDownloadState.Checking
        update.text = when (state) {
            ApkDownloadState.Idle -> release.updateLabel
            is ApkDownloadState.Downloading -> when {
                percent != null -> "正在下载  $percent%"
                state.received == 0L -> "正在连接下载…"
                else -> "已下载  ${Formatter.formatShortFileSize(activity, state.received)}"
            }
            ApkDownloadState.Checking -> "正在校验安装包…"
            is ApkDownloadState.Ready -> "立即安装"
            is ApkDownloadState.Failed -> "重新下载"
        }
        error.visibility = if (state is ApkDownloadState.Failed) View.VISIBLE else View.GONE
        if (state is ApkDownloadState.Failed) error.text = state.reason
    }
}
