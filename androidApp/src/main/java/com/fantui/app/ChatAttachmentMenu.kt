package com.fantui.app

import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.animation.doOnEnd
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.roundToInt

internal class ChatAttachmentMenu(
    private val host: FrameLayout,
    private val anchor: View,
    private val onExpandedChanged: (Boolean) -> Unit,
    private val onProgress: (Float) -> Unit,
    private val onAction: (Action) -> Unit,
) : FrameLayout(host.context) {
    enum class Action(val title: String, val icon: ProfileIcon) {
        PHOTO("图片", ProfileIcon.PHOTO),
        VIDEO("视频", ProfileIcon.VIDEO_CAMERA),
        CAMERA("拍摄", ProfileIcon.CAMERA),
    }

    private val anchorBounds = Rect()
    private val tipWidth = dp(14)
    private val tipHeight = dp(8)
    private val scrim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val scrimShape = Path()
    private val panelShape = Path()
    private val panel = object : LinearLayout(context) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xd51b1b1e.toInt() }

        init {
            orientation = VERTICAL
            setPadding(0, 0, 0, tipHeight)
            setWillNotDraw(false)
            isClickable = true
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        override fun onDraw(canvas: Canvas) = canvas.drawPath(panelShape, fill)
    }
    private var phase = 0f
    var expanded = false
        private set
    private val animation = ValueAnimator.ofFloat(0f, 1f).apply {
        interpolator = PathInterpolator(0.24f, 0.70f, 0.27f, 1f)
        addUpdateListener { applyPhase(it.animatedValue as Float) }
        doOnEnd { if (!expanded && phase == 0f) visibility = GONE }
    }

    init {
        visibility = GONE
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        clipChildren = false
        setWillNotDraw(false)
        setOnClickListener { setExpanded(false) }

        val options = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(12).toFloat())
                }
            }
            clipToOutline = true
            Action.entries.forEachIndexed { index, action ->
                if (index > 0) addView(View(context).apply {
                    setBackgroundColor(0x25ffffff)
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(1)))
                addView(option(action), LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(43)))
            }
        }
        panel.addView(options, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(panel, LayoutParams(dp(130), LayoutParams.WRAP_CONTENT))
        applyPhase(0f)
    }

    fun setExpanded(show: Boolean, animate: Boolean = true) {
        if (expanded == show && animate) return
        expanded = show
        animation.cancel()
        onExpandedChanged(show)
        panel.importantForAccessibility = if (show) IMPORTANT_FOR_ACCESSIBILITY_NO else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        if (show) visibility = VISIBLE
        val target = if (show) 1f else 0f
        if (!animate) {
            applyPhase(target)
            if (!show) visibility = GONE
            return
        }
        animation.setFloatValues(phase, target)
        animation.duration = if (show) 220 else 150
        animation.start()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        anchorBounds.set(0, 0, anchor.width, anchor.height)
        host.offsetDescendantRectToMyCoords(anchor, anchorBounds)
        val center = anchorBounds.centerX()
        val panelWidth = panel.measuredWidth
        val panelHeight = panel.measuredHeight
        val bars = ViewCompat.getRootWindowInsets(host)?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        val minLeft = (bars?.left ?: 0) + dp(8)
        val maxLeft = (width - (bars?.right ?: 0) - dp(8) - panelWidth).coerceAtLeast(minLeft)
        val desiredLeft = if (anchor.layoutDirection == LAYOUT_DIRECTION_RTL) center - dp(26) else center - panelWidth + dp(26)
        val panelLeft = desiredLeft.coerceIn(minLeft, maxLeft)
        val panelTop = (anchorBounds.top + dp(2) - panelHeight).coerceAtLeast((bars?.top ?: 0) + dp(4))
        val tipCenter = (center - panelLeft).coerceIn(tipWidth, (panelWidth - tipWidth).coerceAtLeast(tipWidth))
        panel.layout(panelLeft, panelTop, panelLeft + panelWidth, panelTop + panelHeight)
        panel.pivotX = tipCenter.toFloat()
        panel.pivotY = panelHeight.toFloat()
        val radius = dp(12).toFloat()
        val tipBase = (panelHeight - tipHeight).toFloat()
        panelShape.rewind()
        panelShape.addRoundRect(0f, 0f, panelWidth.toFloat(), tipBase, radius, radius, Path.Direction.CW)
        panelShape.moveTo(tipCenter - tipWidth / 2f, tipBase - 1f)
        panelShape.lineTo(tipCenter + tipWidth / 2f, tipBase - 1f)
        panelShape.lineTo(tipCenter.toFloat(), panelHeight.toFloat())
        panelShape.close()
        panel.invalidate()

        scrimShape.rewind()
        scrimShape.fillType = Path.FillType.EVEN_ODD
        scrimShape.addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
        val buttonRadius = (minOf(anchorBounds.width(), anchorBounds.height()) / 2f - dp(6)).coerceAtLeast(0f)
        scrimShape.addCircle(anchorBounds.exactCenterX(), anchorBounds.exactCenterY(), buttonRadius, Path.Direction.CW)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) = canvas.drawPath(scrimShape, scrim)

    private fun applyPhase(progress: Float) {
        phase = progress
        panel.alpha = progress
        panel.scaleX = 0.88f + 0.12f * progress
        panel.scaleY = panel.scaleX
        panel.translationY = dp(6) * (1f - progress)
        scrim.alpha = (110 * progress).roundToInt()
        invalidate()
        onProgress(progress)
    }

    private fun option(action: Action) = TextView(context).apply {
        text = action.title
        textSize = 14f
        typeface = AppTypography.face(context, 600)
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        setPaddingRelative(dp(13), 0, dp(12), 0)
        compoundDrawablePadding = dp(11)
        setCompoundDrawablesRelativeWithIntrinsicBounds(
            action.icon.drawable(0xffe3e6ed.toInt(), dp(19)), null, null, null,
        )
        background = RippleDrawable(ColorStateList.valueOf(0x25ffffff), null,
            GradientDrawable().apply { setColor(Color.WHITE) })
        setOnClickListener {
            if (expanded) {
                setExpanded(false)
                onAction(action)
            }
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
}
