package com.fantui.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.view.View
import android.widget.TextView
import androidx.core.animation.doOnEnd
import androidx.core.view.ViewCompat
import kotlin.math.abs
import kotlin.math.roundToInt

internal open class PullRefreshLayout(context: Context) : FrameLayout(context) {
    protected val pageContent = FrameLayout(context).apply {
        clipChildren = false
        clipToPadding = false
        outlineProvider = ViewOutlineProvider.BOUNDS
    }
    private val indicator = JellyRefreshIndicator(context)
    private val feedbackHeight = dp(32)
    private val feedbackLabel = TextView(context).apply {
        text = "下拉刷新"
        textSize = 12f
        typeface = AppTypography.face(context, 550)
        includeFontPadding = false
        setTextColor(if (context.isDarkTheme) 0xffdbdde6.toInt() else 0xff526082.toInt())
        gravity = Gravity.CENTER_VERTICAL
    }
    private val feedback = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        pivotY = feedbackHeight.toFloat()
        addOnLayoutChangeListener { view, left, _, right, _, _, _, _, _ ->
            view.pivotX = (right - left) / 2f
        }
        addView(indicator, LinearLayout.LayoutParams(dp(28), dp(28)))
        addView(feedbackLabel, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT,
        ).apply { marginStart = dp(7) })
    }
    private val indicatorSlot = FrameLayout(context).apply {
        setBackgroundColor(context.getColor(R.color.page_background))
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        visibility = INVISIBLE
        addView(feedback, LayoutParams(LayoutParams.WRAP_CONTENT, feedbackHeight, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
    }
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val revealClip = Rect()
    private val triggerDistance = dp(100).toFloat()
    private var scroll: View? = null
    private var canRefresh: (() -> Boolean)? = null
    private var refresh: (() -> Unit)? = null
    private var topInset = 0
    private var startX = 0f
    private var startY = 0f
    private var mayPull = false
    private var pulling = false
    private var refreshing = false
    private var motion: ValueAnimator? = null
    protected var pullOffset = 0
        private set
    protected val pullCoversStatusBar get() = pullOffset > 0 && pullOffset >= topInset
    private val holdOffset get() = topInset + dp(48)

    private val finishRefresh = Runnable {
        refreshing = false
        settleTo(0)
    }

    init {
        addView(indicatorSlot, LayoutParams(LayoutParams.MATCH_PARENT, dp(76), Gravity.TOP))
        addView(pageContent, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    protected fun bindPullRefresh(
        scroll: View,
        accessibilityLabel: String,
        canRefresh: () -> Boolean,
        onRefresh: () -> Unit,
    ) {
        this.scroll = scroll
        this.canRefresh = canRefresh
        refresh = onRefresh
        ViewCompat.addAccessibilityAction(this, accessibilityLabel) { _, _ -> beginRefresh() }
    }

    protected fun setRefreshTopInset(inset: Int) {
        if (topInset == inset) return
        topInset = inset
        indicatorSlot.layoutParams = indicatorSlot.layoutParams.apply { height = inset + dp(76) }
        indicatorSlot.setPadding(0, inset, 0, 0)
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                mayPull = pullOffset == 0 && !refreshing && canStartRefresh()
                startX = event.x
                startY = event.y
            }
            MotionEvent.ACTION_MOVE -> if (mayPull) {
                val dx = abs(event.x - startX)
                val dy = event.y - startY
                if (dy > touchSlop && dy > dx && canStartRefresh()) {
                    pulling = true
                    updatePull(dy)
                    return true
                }
                if (dx > touchSlop || dy < -touchSlop) mayPull = false
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> mayPull = false
        }
        return super.onInterceptTouchEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!pulling) return super.onTouchEvent(event)
        val distance = event.y - startY
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> updatePull(distance)
            MotionEvent.ACTION_UP -> {
                pulling = false
                mayPull = false
                if (pullDistance(distance) < triggerDistance || !beginRefresh()) settleTo(0)
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                pulling = false
                mayPull = false
                settleTo(0)
            }
        }
        return true
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (!isVisible) resetPullRefresh()
    }

    override fun onDetachedFromWindow() {
        resetPullRefresh()
        super.onDetachedFromWindow()
    }

    protected fun resetPullRefresh() {
        mayPull = false
        pulling = false
        refreshing = false
        motion?.cancel()
        removeCallbacks(finishRefresh)
        if (pullOffset != 0) applyOffset(0)
    }

    protected open fun onPullOffsetChanged(statusBarCoverageChanged: Boolean) = Unit

    protected fun refreshNow() {
        beginRefresh()
    }

    private fun canStartRefresh() =
        canRefresh?.invoke() == true && scroll?.canScrollVertically(-1) == false

    private fun pullDistance(dy: Float) = (dy - touchSlop).coerceAtLeast(0f)

    private fun updatePull(dy: Float) {
        val progress = pullDistance(dy) / triggerDistance
        val prompt = if (progress >= 1f) "松手刷新" else "下拉刷新"
        if (feedbackLabel.text != prompt) feedbackLabel.text = prompt
        val offset = holdOffset * progress.coerceAtMost(1f) +
            dp(22) * ((progress - 1f) * 0.5f).coerceIn(0f, 1f)
        applyOffset(offset.roundToInt())
    }

    private fun beginRefresh(): Boolean {
        if (refreshing || !canStartRefresh()) return false
        refreshing = true
        feedbackLabel.text = "正在刷新"
        indicator.show(spinning = true)
        settleTo(holdOffset)
        refresh?.invoke()
        postDelayed(finishRefresh, 540L)
        return true
    }

    private fun settleTo(target: Int) {
        motion?.cancel()
        if (pullOffset == target || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled())) {
            applyOffset(target)
            return
        }
        motion = ValueAnimator.ofInt(pullOffset, target).apply {
            duration = 210L
            interpolator = DecelerateInterpolator()
            addUpdateListener { applyOffset(it.animatedValue as Int) }
            doOnEnd { motion = null }
        }
        motion?.start()
    }

    private fun applyOffset(offset: Int) {
        val covered = pullCoversStatusBar
        pullOffset = offset
        pageContent.clipToOutline = offset > 0
        pageContent.translationY = offset.toFloat()
        indicatorSlot.visibility = if (offset > 0) VISIBLE else INVISIBLE
        revealClip.set(0, 0, width, offset)
        indicatorSlot.clipBounds = revealClip
        if (offset > 0) {
            val feedbackBottom = offset - topInset - dp(7)
            val scale = (feedbackBottom / feedbackHeight.toFloat()).coerceIn(0f, 1f)
            feedback.translationY = (feedbackBottom - feedbackHeight).toFloat()
            feedback.scaleX = scale
            feedback.scaleY = scale
            feedback.alpha = scale
            indicator.show(spinning = refreshing)
        } else indicator.stop()
        onPullOffsetChanged(covered != pullCoversStatusBar)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
}
