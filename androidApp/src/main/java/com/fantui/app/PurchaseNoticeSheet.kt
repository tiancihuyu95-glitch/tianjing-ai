package com.fantui.app

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.roundToInt

internal class PurchaseNoticeSheet(context: Context, notices: List<PurchaseNotice>) :
    Dialog(context, R.style.CreationSheetTheme) {

    init {
        val dark = context.isDarkTheme
        val root = FrameLayout(context)
        val dismissArea = View(context).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setOnClickListener { dismiss() }
        }
        root.addView(dismissArea, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            val r = dp(24).toFloat()
            background = GradientDrawable().apply {
                setColor(context.getColor(R.color.card_background))
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
        }
        val document = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        notices.forEachIndexed { index, notice ->
            document.addView(TextView(context).apply {
                text = notice.title
                textSize = 18f
                typeface = AppTypography.face(context, 650)
                setTextColor(if (dark) Color.WHITE else 0xff192236.toInt())
                gravity = Gravity.CENTER
                setPadding(0, if (index == 0) 0 else dp(22), 0, dp(16))
                ViewCompat.setAccessibilityHeading(this, true)
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            document.addView(TextView(context).apply {
                text = notice.content
                textSize = 14f
                setTextColor(if (dark) 0xffededed.toInt() else 0xff303643.toInt())
                setLineSpacing(dp(2).toFloat(), 1f)
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        panel.addView(ScrollView(context).apply {
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(document)
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f))

        val acknowledge = Button(context).apply {
            setText(R.string.membership_notice_acknowledge)
            textSize = 16f
            typeface = AppTypography.face(context, 600)
            setTextColor(Color.WHITE)
            isAllCaps = false
            minHeight = dp(48)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            stateListAnimator = null
            backgroundTintList = null
            background = RippleDrawable(ColorStateList.valueOf(0x38ffffff), GradientDrawable().apply {
                setColor(0xff1969e3.toInt())
                cornerRadius = dp(10).toFloat()
            }, null)
            setOnClickListener { dismiss() }
        }
        panel.addView(acknowledge, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(18) })
        root.addView(panel, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val params = panel.layoutParams as FrameLayout.LayoutParams
            if (params.topMargin != safe.top + dp(48)) {
                params.topMargin = safe.top + dp(48)
                panel.layoutParams = params
            }
            panel.setPadding(safe.left + dp(18), dp(22), safe.right + dp(18), safe.bottom + dp(14))
            insets
        }
        setContentView(root)
        window?.apply {
            WindowCompat.setDecorFitsSystemWindows(this, false)
            styleNavigationBar(dark)
            WindowCompat.getInsetsController(this, decorView).isAppearanceLightStatusBars = false
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(.66f)
            setWindowAnimations(android.R.style.Animation_InputMethod)
            setLayout(MATCH_PARENT, MATCH_PARENT)
        }
    }

    private fun dp(value: Int) = (context.resources.displayMetrics.density * value).roundToInt()
}
