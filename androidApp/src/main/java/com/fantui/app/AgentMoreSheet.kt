package com.fantui.app

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.customview.widget.ViewDragHelper
import kotlin.math.roundToInt

internal class AgentMoreSheet(
    ctx: Context,
    private val onSettings: () -> Unit,
    private val onLookChanged: (AgentBotLook) -> Unit,
) : Dialog(ctx, R.style.CreationSheetTheme) {
    private val dark = ctx.isDarkTheme
    private val paper = if (dark) 0xff1c1d20.toInt() else Color.WHITE
    private val group = if (dark) 0xff2b2c30.toInt() else 0xffeff0f0.toInt()
    private val ink = if (dark) 0xfff1f2f3.toInt() else 0xff171819.toInt()
    private val divider = if (dark) 0xff3c3d41.toInt() else 0xffdddfdf.toInt()
    private val title = label("更多", 17)
    private val choices = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private fun dp(n: Int) = context.loginDp(n)

    private fun label(value: String, size: Int) = TextView(context).apply {
        text = value
        textSize = size.toFloat()
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(ink)
        gravity = Gravity.CENTER_VERTICAL
        includeFontPadding = true
        setPadding(0, dp(2), 0, dp(2))
    }

    private fun rounded(fill: Int, radius: Int) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
    }

    private fun icon(symbol: ProfileIcon, size: Int) = ImageView(context).apply {
        setImageDrawable(symbol.drawable(ink, dp(size)))
        scaleType = ImageView.ScaleType.CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    init {
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val handle = View(context).apply {
            background = rounded(if (dark) 0xff636368.toInt() else 0xffd2d2d2.toInt(), 3)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        panel.addView(handle, LinearLayout.LayoutParams(dp(36), dp(5)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        val heading = FrameLayout(context)
        ViewCompat.setAccessibilityHeading(title, true)
        heading.addView(title, FrameLayout.LayoutParams(-2, -1, Gravity.START))
        val close = FrameLayout(context).apply {
            contentDescription = "关闭更多面板"
            isFocusable = true
            setOnClickListener { dismiss() }
            addView(icon(ProfileIcon.CLOSE, 17).apply { background = rounded(group, 20) },
                FrameLayout.LayoutParams(dp(32), dp(32), Gravity.END or Gravity.CENTER_VERTICAL))
        }
        heading.addView(close, FrameLayout.LayoutParams(dp(48), -1, Gravity.END))
        panel.addView(heading, -1, dp(65))
        choices.background = rounded(group, 16)
        panel.addView(choices, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })
        val scroll = ScrollView(context).apply {
            val r = dp(22).toFloat()
            background = rounded(paper, 0).apply {
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            isVerticalScrollBarEnabled = false
            isClickable = true
            addView(panel)
        }
        val root = DraggableAgentSheet(context, scroll, ::dismiss)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            root.bottomInset = bars.bottom
            root.setPadding(0, bars.top, 0, 0)
            panel.setPadding(dp(16) + bars.left, dp(8), dp(16) + bars.right, dp(16) + bars.bottom)
            insets
        }
        addRow("Agent 设置", icon(ProfileIcon.SETTINGS, 20), ProfileIcon.CHEVRON) {
            dismiss()
            onSettings()
        }
        addRow("编辑 Bot 形象", icon(ProfileIcon.SMILE, 20), ProfileIcon.CHEVRON, ::editLook)
        setContentView(root)
        window?.apply {
            WindowCompat.setDecorFitsSystemWindows(this, false)
            styleNavigationBar(dark)
            WindowCompat.getInsetsController(this, decorView).isAppearanceLightStatusBars = !dark
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(.34f)
            setWindowAnimations(android.R.style.Animation_InputMethod)
            setLayout(-1, -1)
        }
    }

    private fun addRow(name: String, leading: View, trailing: ProfileIcon?, action: () -> Unit) {
        if (choices.childCount > 0) choices.addView(View(context).apply { setBackgroundColor(divider) },
            LinearLayout.LayoutParams(-1, 1).apply { marginStart = dp(16); marginEnd = dp(16) })
        val row = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
            minimumHeight = dp(52)
            isFocusable = true
            contentDescription = name
            setOnClickListener { action() }
            addView(leading, dp(22), dp(24))
            addView(label(name, 15), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(11) })
            if (trailing != null) addView(icon(trailing, 15), dp(20), dp(22))
        }
        choices.addView(row, -1, -2)
    }

    private fun editLook() {
        title.text = "编辑 Bot 形象"
        choices.removeAllViews()
        val current = AgentBotLook.current(context)
        for (look in AgentBotLook.entries) {
            val preview = AgentBotView(context).apply { applyLook(look) }
            addRow(look.label, preview, if (current == look) ProfileIcon.CHECK else null) {
                AgentBotLook.save(context, look)
                onLookChanged(look)
                dismiss()
            }
        }
    }
}

/** Open at content height and retain any position chosen by dragging, including below the opening height. */
private class DraggableAgentSheet(
    context: Context,
    private val sheet: ScrollView,
    private val close: () -> Unit,
) : FrameLayout(context) {
    private val compactTop get() = (height - sheet.getChildAt(0).height).coerceAtLeast(paddingTop)
    var bottomInset = 0
    private var chosenPosition: Float? = null
    private var startedInSheet = false
    private var downY = 0f
    private var closing = false
    private val drag = ViewDragHelper.create(this, object : ViewDragHelper.Callback() {
        override fun tryCaptureView(child: View, pointerId: Int) = child === sheet && startedInSheet
        override fun getViewVerticalDragRange(child: View) = height - paddingTop
        override fun clampViewPositionHorizontal(child: View, left: Int, dx: Int) = 0
        override fun clampViewPositionVertical(child: View, top: Int, dy: Int) = top.coerceIn(paddingTop, height)

        override fun onViewPositionChanged(child: View, left: Int, top: Int, dx: Int, dy: Int) {
            chosenPosition = (top - paddingTop).toFloat() / (height - paddingTop).coerceAtLeast(1)
        }

    })

    init {
        addView(View(context).apply {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            setOnClickListener { close() }
        }, LayoutParams(-1, -1))
        addView(sheet, LayoutParams(-1, -1))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val previous = sheet.top
        super.onLayout(changed, l, t, r, b)
        val top = if (drag.viewDragState == ViewDragHelper.STATE_IDLE)
            chosenPosition?.let { paddingTop + ((height - paddingTop) * it).roundToInt() } ?: compactTop
        else previous.coerceIn(paddingTop, height)
        sheet.offsetTopAndBottom(top - sheet.top)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = ev.y
                startedInSheet = downY >= sheet.top
            }
            MotionEvent.ACTION_MOVE -> if (startedInSheet && sheet.top == paddingTop) {
                // Large text or a short window can make the menu itself scrollable.
                val direction = (downY - ev.y).compareTo(0f)
                if (direction != 0 && sheet.canScrollVertically(direction)) return false
            }
        }
        return startedInSheet && drag.shouldInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!startedInSheet) return super.onTouchEvent(event)
        val dragging = drag.viewDragState == ViewDragHelper.STATE_DRAGGING
        val index = event.findPointerIndex(drag.activePointerId)
        val y = if (index >= 0) event.getY(index) else event.y
        drag.processTouchEvent(event)
        if (!closing && dragging && (event.actionMasked == MotionEvent.ACTION_MOVE || event.actionMasked == MotionEvent.ACTION_UP)
            && sheet.top >= compactTop && y > downY + drag.touchSlop && y >= height - bottomInset - context.loginDp(2)) {
            closing = true
            close()
        }
        return true
    }
}
