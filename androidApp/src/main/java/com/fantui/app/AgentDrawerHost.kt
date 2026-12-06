package com.fantui.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Outline
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.roundToInt

/** Keeps the directory and the home page on one touch stream, including when a drag reverses. */
internal class AgentDrawerHost(
    context: Context,
    content: View,
    private val agentTitle: () -> String,
    private val showMore: () -> Unit,
    private val newConversation: (String) -> Unit,
    private val canOpen: () -> Boolean,
    private val canStartSwipe: (Int, Int) -> Boolean,
    private val onModalChanged: (Boolean) -> Unit,
) : FrameLayout(context) {
    private fun dp(value: Int) = context.loginDp(value)
    private val page = FrameLayout(context).apply {
        addView(content)
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, dp(18).toFloat())
            }
        }
    }
    private val scrim = View(context).apply {
        setBackgroundColor(0x42000000)
        contentDescription = "关闭侧栏遮罩"
        setOnClickListener { close() }
    }
    private val panel = FrameLayout(context).apply {
        elevation = dp(12).toFloat()
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val radius = dp(20)
                // Only the exposed edge is rounded. Its outline also casts the shadow.
                outline.setRoundRect(-radius, 0, view.width, view.height, radius.toFloat())
            }
        }
    }
    private var progress = 0f
    private var animation: ValueAnimator? = null
    var isOpenOrDragging = false
        private set
    private var activePointer = -1
    private var downX = 0f
    private var downY = 0f
    private var origin = 0f
    private var dragging = false
    private var velocity: VelocityTracker? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var previousFocus: View? = null
    private val panelWidth get() = minOf((width * .87f).roundToInt(), dp(370)).coerceAtLeast(1)

    init {
        setBackgroundColor(if (context.isDarkTheme) 0xff101115.toInt() else 0xffdfe2e7.toInt())
        addView(page)
        addView(scrim)
        addView(panel, LayoutParams(1, -1))
        showLayers(false)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        panel.layoutParams.width = minOf((width * .87f).roundToInt(), dp(370))
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        render(progress)
    }

    private fun showLayers(visible: Boolean) {
        val state = if (visible) VISIBLE else INVISIBLE
        scrim.visibility = state
        panel.visibility = state
    }

    private fun begin(models: Boolean = true) {
        if (isOpenOrDragging) return
        isOpenOrDragging = true
        previousFocus = page.findFocus()
        previousFocus?.let { context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0) }
        page.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        page.descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        page.clipToOutline = true
        showLayers(true)
        val directory = AgentDirectoryDrawer(context, models, agentTitle(), newConversation, ::close) {
            hideKeyboard()
            settle(false) { if (isAttachedToWindow && canOpen()) showMore() }
        }
        panel.addView(directory)
        directory.requestFocus()
        onModalChanged(true)
        render(0f)
    }

    private fun render(value: Float) {
        progress = value.coerceIn(0f, 1f)
        panel.translationX = (progress - 1f) * panelWidth
        scrim.alpha = progress
        val scale = 1f - .045f * progress
        page.scaleX = scale
        page.scaleY = scale
        page.translationY = dp(8) * progress
    }

    private fun finishClose() {
        if (!isOpenOrDragging) return
        isOpenOrDragging = false
        showLayers(false)
        panel.removeAllViews()
        page.clipToOutline = false
        page.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_AUTO
        page.descendantFocusability = FOCUS_BEFORE_DESCENDANTS
        previousFocus?.takeIf { it.isAttachedToWindow && it !is android.widget.EditText }?.requestFocus()
        previousFocus = null
        onModalChanged(false)
    }

    fun open(models: Boolean = true) {
        if (!canOpen()) return
        begin(models)
        settle(true)
    }

    fun close() {
        if (!isOpenOrDragging) return
        hideKeyboard()
        settle(false)
    }

    private fun hideKeyboard() {
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
    }

    fun closeImmediately() {
        cancelMotion()
        resetTouch()
        render(0f)
        finishClose()
    }

    private fun cancelMotion() {
        animation?.removeAllListeners()
        animation?.cancel()
        animation = null
    }

    private fun settle(open: Boolean, afterClose: (() -> Unit)? = null) {
        fun complete() {
            if (!open) {
                finishClose()
                afterClose?.invoke()
            }
        }
        cancelMotion()
        val target = if (open) 1f else 0f
        if (target == progress) {
            complete()
            return
        }
        animation = ValueAnimator.ofFloat(progress, target).apply {
            interpolator = DecelerateInterpolator()
            duration = (90 + 150 * abs(target - progress)).toLong()
            addUpdateListener { render(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animator: Animator) {
                    animation = null
                    complete()
                }
            })
            start()
        }
    }

    private fun resetTouch() {
        velocity?.recycle()
        velocity = null
        activePointer = -1
        dragging = false
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            resetTouch()
            if (isOpenOrDragging || (canOpen() && event.y < height - dp(96) &&
                    canStartSwipe(event.x.toInt(), event.y.toInt()))) {
                activePointer = event.getPointerId(0)
                downX = event.x
                downY = event.y
                origin = progress
                velocity = VelocityTracker.obtain()
            }
        }
        if (activePointer == -1) return super.dispatchTouchEvent(event)
        velocity?.addMovement(event)
        val index = event.findPointerIndex(activePointer)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (index >= 0) {
                val dx = event.getX(index) - downX
                val dy = event.getY(index) - downY
                if (!dragging) {
                    if (abs(dy) > slop && abs(dy) >= abs(dx)) {
                        resetTouch()
                        return super.dispatchTouchEvent(event)
                    }
                    if (abs(dx) > slop && abs(dx) > abs(dy) * 1.25f && (isOpenOrDragging || dx > 0)) {
                        val cancel = MotionEvent.obtain(event)
                        cancel.action = MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancel)
                        cancel.recycle()
                        cancelMotion()
                        origin = progress
                        begin()
                        dragging = true
                    }
                }
                if (dragging) {
                    render(origin + dx / panelWidth)
                    return true
                }
            }
            MotionEvent.ACTION_POINTER_UP -> if (event.actionIndex == index) {
                val next = if (index == 0) 1 else 0
                activePointer = event.getPointerId(next)
                downX = event.getX(next)
                downY = event.getY(next)
                origin = progress
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val consumed = dragging
                if (dragging) {
                    velocity?.computeCurrentVelocity(1000)
                    val vx = velocity?.getXVelocity(activePointer) ?: 0f
                    val forward = if (event.actionMasked == MotionEvent.ACTION_CANCEL) origin >= .5f
                        else if (abs(vx) >= dp(500)) vx > 0 else progress >= .5f
                    if (forward) settle(true) else close()
                }
                resetTouch()
                if (consumed) return true
            }
        }
        return if (dragging) true else super.dispatchTouchEvent(event) || activePointer != -1
    }

    override fun onDetachedFromWindow() {
        closeImmediately()
        super.onDetachedFromWindow()
    }
}
