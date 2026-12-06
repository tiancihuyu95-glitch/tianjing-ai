package com.fantui.app

import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

private const val INK = 0xff202020.toInt()

internal class ConfirmationDialog(
    context: Context,
    message: CharSequence,
    primary: Action,
    secondary: Action? = null,
    field: View? = null,
) : Dialog(context) {

    class Action(val label: String, val run: (Dialog) -> Unit = Dialog::dismiss)

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        val paper = ConfirmationPaper(context)
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply {
                text = message
                textSize = 15f
                typeface = AppTypography.face(context, 450)
                gravity = Gravity.CENTER
                setTextColor(INK)
                includeFontPadding = false
                setLineSpacing(dp(3).toFloat(), 1f)
                minHeight = dp(if (field == null) 108 else 54)
                setPadding(0, dp(14), 0, dp(14))
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            if (field != null) addView(field, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        paper.addView(ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(body)
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f))
        val buttons = LinearLayout(context)
        if (secondary != null) {
            buttons.addView(actionButton(secondary, filled = false),
                LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { marginEnd = dp(15) })
        }
        buttons.addView(actionButton(primary, filled = true), LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        paper.addView(buttons, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        setContentView(paper)
        setCanceledOnTouchOutside(true)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.CENTER)
            setDimAmount(0.64f)
        }
    }

    private fun dp(value: Int) = context.loginDp(value)

    private fun actionButton(action: Action, filled: Boolean): Button {
        fun capsule(fill: Int) = GradientDrawable().apply {
            setColor(fill)
            setStroke(dp(1), INK)
            cornerRadius = dp(100).toFloat()
        }
        // Static fills for touch and keyboard focus, with a full 48 dp hit target.
        val states = StateListDrawable().apply {
            val active = if (filled) 0xff434343.toInt() else 0xffededed.toInt()
            addState(intArrayOf(android.R.attr.state_pressed), capsule(active))
            addState(intArrayOf(android.R.attr.state_focused), capsule(active))
            addState(intArrayOf(), capsule(if (filled) INK else Color.WHITE))
        }
        return Button(context).apply {
            text = action.label
            textSize = 14f
            typeface = AppTypography.face(context, if (filled) 550 else 450)
            isAllCaps = false
            minWidth = 0
            minHeight = dp(48)
            includeFontPadding = false
            setPadding(dp(6), dp(8), dp(6), dp(8))
            gravity = Gravity.CENTER
            setTextColor(if (filled) Color.WHITE else INK)
            stateListAnimator = null
            backgroundTintList = null
            background = InsetDrawable(states, 0, dp(3), 0, dp(3))
            foreground = null
            if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
            setOnClickListener { action.run(this@ConfirmationDialog) }
        }
    }

    override fun onStart() {
        super.onStart()
        val width = (context.resources.configuration.screenWidthDp * 0.82f).toInt().coerceIn(1, 340)
        window?.setLayout(dp(width), WRAP_CONTENT)
    }
}

/** The rings sit across the upper edge of the sheet. Draw the silhouette as one surface. */
private class ConfirmationPaper(context: Context) : LinearLayout(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scale = resources.displayMetrics.density

    init {
        orientation = VERTICAL
        setWillNotDraw(false)
        setPadding(context.loginDp(29), context.loginDp(17), context.loginDp(29), context.loginDp(22))
        if (Build.VERSION.SDK_INT >= 29) isForceDarkAllowed = false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val save = canvas.save()
        canvas.scale(scale, scale)
        val right = width / scale - 1f
        val bottom = height / scale - 4f
        paint.color = INK
        canvas.drawRoundRect(1f, 10f, right, bottom + 2.5f, 18f, 18f, paint)
        canvas.drawRoundRect(1f, 8f, right, bottom, 18f, 18f, paint)
        paint.color = Color.WHITE
        canvas.drawRoundRect(1.8f, 8.8f, right - .8f, bottom - .8f, 17.2f, 17.2f, paint)
        drawRing(canvas, 32f)
        drawRing(canvas, 50f)
        canvas.restoreToCount(save)
    }

    private fun drawRing(canvas: Canvas, x: Float) {
        paint.color = INK
        canvas.drawOval(x - 6f, 17f, x + 6f, 27f, paint)
        canvas.drawRoundRect(x - 4.5f, 1f, x + 4.5f, 25f, 4.5f, 4.5f, paint)
        paint.color = Color.WHITE
        canvas.drawRoundRect(x - 3.3f, 2.2f, x + 3.3f, 23.8f, 3.3f, 3.3f, paint)
    }
}
