package com.fantui.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.graphics.Insets
import kotlin.math.roundToInt

internal abstract class ProfileSubpageView(context: Context) : LinearLayout(context) {
    protected val dark = context.isDarkTheme
    protected val pageSurface = context.getColor(R.color.page_background)
    protected val surfaceOutline = context.getColor(R.color.surface_outline)
    protected val ink = if (dark) 0xffedf3ff.toInt() else 0xff152443.toInt()

    init {
        orientation = VERTICAL
        isClickable = true
        isFocusableInTouchMode = true
        setBackgroundResource(R.drawable.page_background)
    }

    open fun applyInsets(insets: Insets) {
        setPadding(insets.left, insets.top, insets.right, insets.bottom)
    }

    protected fun addSettingsToolbar(title: String, @DrawableRes backIcon: Int = 0, onBack: () -> Unit) =
        addToolbar(title, backIcon, onBack, contentBottomInset = dp(14))

    protected fun addToolbar(title: String, onBack: () -> Unit) = addToolbar(title, 0, onBack)

    protected fun addToolbar(
        title: String, @DrawableRes backIcon: Int, onBack: () -> Unit,
        foreground: Int = ink, titleSizeSp: Float = 17f, contentBottomInset: Int = 0, heightDp: Int = 48,
    ): FrameLayout {
        val toolbar = buildToolbar(title, backIcon, onBack, foreground, titleSizeSp, contentBottomInset)
        addView(toolbar, LayoutParams(LayoutParams.MATCH_PARENT, dp(heightDp)))
        return toolbar
    }

    protected fun buildToolbar(
        title: String, @DrawableRes backIcon: Int, onBack: () -> Unit,
        foreground: Int = ink, titleSizeSp: Float = 17f, contentBottomInset: Int = 0,
    ): FrameLayout =
        FrameLayout(context).apply {
            val label = TextView(context).apply {
                text = title
                textSize = titleSizeSp
                setPadding(0, 0, 0, contentBottomInset)
                setTextColor(foreground)
                typeface = AppTypography.face(context, 700)
                includeFontPadding = false
                gravity = Gravity.CENTER
            }
            addView(label, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.CENTER))
            val back = ImageButton(context).apply {
                contentDescription = "返回"
                if (backIcon == 0) {
                    setImageDrawable(ProfileIcon.CHEVRON.drawable(foreground, dp(22)))
                    scaleX = -1f
                } else setImageResource(backIcon)
                scaleType = ImageView.ScaleType.CENTER
                background = RippleDrawable(
                    ColorStateList.valueOf(if (dark) 0x397ab0ff else 0x2c4f78e8),
                    null,
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.WHITE)
                    },
                )
                if (contentBottomInset > 0) setPadding(0, 0, 0, contentBottomInset)
                setOnClickListener { onBack() }
            }
            addView(back, FrameLayout.LayoutParams(dp(48), LayoutParams.MATCH_PARENT, Gravity.START or Gravity.CENTER_VERTICAL))
        }

    protected fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
}
