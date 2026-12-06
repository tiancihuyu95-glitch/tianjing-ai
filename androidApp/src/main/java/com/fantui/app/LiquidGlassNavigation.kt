package com.fantui.app

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.example.liquidglass.GlassMaterial
import com.example.liquidglass.LiquidGlassView
import com.example.liquidglass.ScrollEdgeBlurView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private const val RAIL_HEIGHT_DP = 52
private const val VIDEO_GAP_DP = 8
private const val LENS_OVERFLOW_DP = 10
private const val DOCK_HEIGHT_DP = RAIL_HEIGHT_DP + LENS_OVERFLOW_DP * 2
private const val RAIL_BOTTOM_GAP_DP = 12
internal const val HOME_DOCK_TOP_ABOVE_NAV_BAR_DP = RAIL_HEIGHT_DP + RAIL_BOTTOM_GAP_DP
private const val EDGE_BLUR_OVERLAP_DP = 16
private const val LIFT_SCALE = 1.46f
internal const val GLASS_PRESS_SCALE = 1.12f

internal class LiquidGlassNavigation(
    context: Context,
    sceneBackdrop: FrameLayout,
    private val pageBackdrop: FrameLayout,
    initialTab: HomeTab,
    onOpenVideoReverse: () -> Unit,
    onTabSelected: (HomeTab) -> Unit,
) : FrameLayout(context) {
    private val continuousBlur = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        runCatching { ProgressiveBottomBlur(context, pageBackdrop) }.getOrNull()
    } else null
    private val bottomBlur: View = continuousBlur ?: ScrollEdgeBlurView(context).apply {
        edge = ScrollEdgeBlurView.Edge.BOTTOM
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        bindScrollView(pageBackdrop)
    }
    private val rail = makeRail(context, pageBackdrop)
    private val videoGlass = makeRail(context, pageBackdrop)
    private val railArea = GlassDockSlot(context, rail, videoGlass, rowHeight = dp(RAIL_HEIGHT_DP))
    private val dock = GlassTabDock(context, sceneBackdrop, initialTab) { tab ->
        updateGlassFor(tab)
        onTabSelected(tab)
    }
    private val videoAction = makeDockButton(context, HomeTab.VIDEO, onClick = onOpenVideoReverse)
    private val dockArea = GlassDockSlot(
        context,
        DockPressTarget(context, dock, rail),
        DockPressTarget(context, videoAction, videoGlass),
    )

    private var hiddenForKeyboard = false
    private var routeReveal = 1f

    init {
        clipChildren = false
        clipToPadding = false
        // The continuous edge blur and the glass rail sample the unfiltered page independently.
        val blurParent = if (continuousBlur != null) sceneBackdrop else pageBackdrop
        blurParent.addView(bottomBlur, LayoutParams(
            LayoutParams.MATCH_PARENT,
            dp(RAIL_BOTTOM_GAP_DP),
            Gravity.BOTTOM,
        ))
        // The moving lens refracts the original rail edge from the scene underneath it.
        sceneBackdrop.addView(railArea, LayoutParams(LayoutParams.MATCH_PARENT, dp(DOCK_HEIGHT_DP), Gravity.BOTTOM))
        addView(dockArea, LayoutParams(LayoutParams.MATCH_PARENT, dp(DOCK_HEIGHT_DP), Gravity.BOTTOM))
        updateGlassFor(initialTab)
    }

    fun select(tab: HomeTab) = dock.select(tab)

    private fun updateGlassFor(tab: HomeTab) {
        val profile = tab == HomeTab.PROFILE
        val standardTint = if (context.isDarkTheme) 0.55f else 0.40f
        for (surface in listOf(rail, videoGlass)) {
            surface.blurAmount = if (profile) 0.13f else 0.64f
            surface.refractionHeight = dp(if (profile) 23 else 20).toFloat()
            surface.dispersionStrength = if (profile) 0.075f else 0.05f
            surface.setGlassTint(context.getColor(R.color.glass_rail_tint), if (profile) standardTint * 0.76f else standardTint)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            continuousBlur?.halfResolution = tab == HomeTab.MODELS
            continuousBlur?.strength = if (profile) 0.43f else 0.82f
        }
        (bottomBlur as? ScrollEdgeBlurView)?.maxBlurRadius = dp(if (profile) 7 else 13).toFloat()
    }

    fun applyWindowInsets(insets: WindowInsetsCompat, hideForKeyboard: Boolean = true) {
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        val railMargin = bars.bottom + dp(RAIL_BOTTOM_GAP_DP)
        val slotMargin = railMargin - dp(LENS_OVERFLOW_DP)
        setDockInsets(railArea, bars.left, bars.right, slotMargin)
        setDockInsets(dockArea, bars.left, bars.right, slotMargin)
        // Start the fade slightly behind the rail's lower edge to avoid a seam in the gap.
        val blurHeight = railMargin + if (continuousBlur != null) dp(EDGE_BLUR_OVERLAP_DP) else 0
        val blurParams = bottomBlur.layoutParams
        if (blurParams.height != blurHeight) {
            blurParams.height = blurHeight
            bottomBlur.layoutParams = blurParams
        }
        hiddenForKeyboard = hideForKeyboard && insets.isVisible(WindowInsetsCompat.Type.ime())
        updateVisibility()
    }

    fun setRouteReveal(reveal: Float) {
        if (routeReveal == reveal) return
        routeReveal = reveal
        val opacity = reveal.coerceIn(0f, 1f)
        val shift = (1f - reveal) * dp(28)
        railArea.translationY = shift
        dockArea.translationY = shift
        railArea.alpha = opacity
        dockArea.alpha = opacity
        bottomBlur.alpha = opacity * opacity
        updateVisibility()
    }

    fun setProfileUnreadCount(count: Int) = dock.setProfileUnreadCount(count)

    fun setLiveGlassEnabled(enabled: Boolean) {
        for (surface in listOf(rail, videoGlass)) {
            surface.enableDynamicBackground = enabled
            surface.enableSensorHighlight = enabled
        }
        dock.setLiveGlassEnabled(enabled)
    }

    fun setModelsScrolling(scrolling: Boolean) {
        val interval = if (scrolling) 24L else 0L
        rail.setBackdropInterval(interval)
        videoGlass.setBackdropInterval(interval)
        dock.setBackdropInterval(interval)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) continuousBlur?.setBackdropInterval(interval)
    }

    private fun updateVisibility() {
        val visibility = when {
            hiddenForKeyboard -> GONE
            routeReveal <= 0f -> INVISIBLE
            else -> VISIBLE
        }
        railArea.visibility = visibility
        dockArea.visibility = visibility
        bottomBlur.visibility = visibility
    }

    private fun setDockInsets(area: FrameLayout, left: Int, right: Int, bottom: Int) {
        area.setPadding(left + dp(12), 0, right + dp(12), 0)
        val params = area.layoutParams as LayoutParams
        if (params.bottomMargin != bottom) {
            params.bottomMargin = bottom
            area.layoutParams = params
        }
    }
}

// Both the material and control layers use the same geometry, including on tablets and cutout screens.
private class GlassDockSlot(context: Context, primary: View, video: View, rowHeight: Int = MATCH_PARENT) : FrameLayout(context) {
    private val row = LinearLayout(context).apply {
        layoutDirection = LAYOUT_DIRECTION_LTR
        gravity = Gravity.CENTER_VERTICAL
        clipChildren = false
        clipToPadding = false
        addView(primary, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(video, LinearLayout.LayoutParams(dp(RAIL_HEIGHT_DP), dp(RAIL_HEIGHT_DP)).apply {
            leftMargin = dp(VIDEO_GAP_DP)
        })
    }

    init {
        clipChildren = false
        clipToPadding = false
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, rowHeight, Gravity.CENTER))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val available = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        row.layoutParams.width = available.coerceIn(0, dp(440))
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}

// The touch targets stay stationary while the controls and their separate glass backdrops deform together.
private class DockPressTarget(
    context: Context,
    control: View,
    private val surface: View,
) : FrameLayout(context) {
    // Keep a visible gap beside the wide capsule even at full lift.
    private val maxExtraWidth = 2f * dp(VIDEO_GAP_DP - 2)
    private val depth = FloatValueHolder(0f)
    private val springMotion = SpringAnimation(depth).apply {
        spring = SpringForce(0f).apply { stiffness = 650f }
        setMinimumVisibleChange(0.003f)
        addUpdateListener { _, value, _ -> drawDepth(value) }
    }
    private var held = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    init {
        clipChildren = false
        clipToPadding = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(control, LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> if (motionEnabled()) {
                held = true
                springMotion.cancel()
                // Give even a down/up within one display frame a visible lift.
                depth.value = depth.value.coerceAtLeast(0.65f)
                drawDepth(depth.value)
                springMotion.spring.dampingRatio = SpringForce.DAMPING_RATIO_NO_BOUNCY
                springMotion.animateToFinalPosition(1f)
            }
            MotionEvent.ACTION_MOVE -> if (event.x < -slop || event.x > width + slop ||
                event.y < -slop || event.y > height + slop) release()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> release()
        }
        return super.dispatchTouchEvent(event)
    }

    private fun release() {
        if (!held) return
        held = false
        if (motionEnabled()) {
            springMotion.spring.dampingRatio = 0.39f
            springMotion.animateToFinalPosition(0f)
        } else resetScale()
    }

    private fun drawDepth(value: Float) {
        val growth = GLASS_PRESS_SCALE - 1f
        val horizontalGrowth = minOf(growth, maxExtraWidth / width.coerceAtLeast(1))
        surface.scaleX = 1f + horizontalGrowth * value
        surface.scaleY = 1f + growth * value
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        val save = canvas.save()
        canvas.scale(surface.scaleX, surface.scaleY, width * 0.5f, height * 0.5f)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(save)
    }

    private fun resetScale() {
        held = false
        springMotion.cancel()
        depth.value = 0f
        drawDepth(0f)
    }

    override fun onDetachedFromWindow() {
        resetScale()
        super.onDetachedFromWindow()
    }
}

private class DockGlassView(context: Context) : LiquidGlassView(context) {
    private var redraw: BackdropFramePacer? = null

    fun setBackdropInterval(milliseconds: Long) {
        if (redraw == null && milliseconds > 0) redraw = BackdropFramePacer(this) { super.invalidate() }
        redraw?.setInterval(milliseconds)
    }

    override fun invalidate() {
        val pacer = redraw
        if (pacer == null) super.invalidate() else pacer.request()
    }

    override fun onDetachedFromWindow() {
        redraw?.cancel()
        super.onDetachedFromWindow()
    }
}

private fun makeRail(context: Context, backdrop: View) = DockGlassView(context).apply {
    backdropSource = backdrop
    material = GlassMaterial.REGULAR
    saturation = 145f
    cornerRadius = dp(RAIL_HEIGHT_DP / 2).toFloat()
    bevelWidth = dp(14).toFloat()
    edgeSoftness = dp(2).toFloat()
    enableDynamicBackground = true
    enableSensorHighlight = true
    enablePressEffect = false
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, dp(RAIL_HEIGHT_DP / 2).toFloat())
            outline.alpha = 0.20f
        }
    }
    elevation = dp(6).toFloat()
    foreground = GradientDrawable().apply {
        setColor(Color.TRANSPARENT)
        cornerRadius = dp(RAIL_HEIGHT_DP / 2).toFloat()
        setStroke((resources.displayMetrics.density * 0.55f).roundToInt().coerceAtLeast(1), context.getColor(R.color.glass_rail_outline))
    }
}

private class GlassTabDock(
    context: Context,
    backdrop: View,
    initialTab: HomeTab,
    private val onTabSelected: (HomeTab) -> Unit,
) : FrameLayout(context) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val edge = dp(5)
    private val restingLensHeight = dp(RAIL_HEIGHT_DP) - 2 * edge
    private val resizeLensBounds = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    private val lensTint = context.getColor(R.color.glass_lens_tint)
    private val lensTintOpacity = if (context.isDarkTheme) 0.16f else 0.08f
    private var restingLensWidth = 0
    private var lensLeft = 0f
    private var lensScaleX = 1f
    private var lensScaleY = 1f
    private var selectedTab = initialTab
    private var dragTab = initialTab
    private var downX = 0f
    private var downY = 0f
    private var dragX = 0f
    private var dragOffset = 0f
    private var dragging = false
    private var canDrag = false
    private var motion: ValueAnimator? = null

    private val indicator = DockGlassView(context).apply {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        // The entire rail, including its outline, is the source behind the moving lens.
        backdropSource = backdrop
        enablePressEffect = false
        enableBackdropBlur = false
        enableDynamicBackground = true
        material = GlassMaterial.REGULAR
        setGlassTint(lensTint, lensTintOpacity)
        cornerRadius = 999f
        bevelWidth = dp(14).toFloat()
        refractionOutward = true
        // Keep the refraction monotonic so the rail outline is not folded into a second ring.
        refractionFalloff = 0f
        refractionNoFold = true
        edgeSoftness = dp(1).toFloat()
        enableSensorHighlight = true
    }
    private val profileMessageBadge = TextView(context).apply {
        gravity = Gravity.CENTER
        textSize = 9f
        typeface = AppTypography.face(context, 700)
        includeFontPadding = false
        setTextColor(Color.WHITE)
        minWidth = dp(15)
        setPadding(dp(3), 0, dp(3), 0)
        isSingleLine = true
        background = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            setColor(PROFILE_MESSAGE_BADGE_COLOR)
        }
        visibility = GONE
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val tabs = listOf(HomeTab.RECENT, HomeTab.MODELS, HomeTab.COURSES, HomeTab.PROFILE)
    private val buttons = tabs.associateWith { tab ->
        makeDockButton(context, tab, badge = profileMessageBadge.takeIf { tab == HomeTab.PROFILE }) {
            settle(tab, tap = true)
        }
    }

    fun setProfileUnreadCount(count: Int) {
        profileMessageBadge.text = if (count > 99) "99+" else count.toString()
        profileMessageBadge.visibility = if (count > 0) VISIBLE else GONE
        ViewCompat.setStateDescription(
            buttons.getValue(HomeTab.PROFILE),
            if (count > 0) context.getString(R.string.profile_unread_message_count, count) else null,
        )
    }

    fun setLiveGlassEnabled(enabled: Boolean) {
        indicator.enableDynamicBackground = enabled
        indicator.enableSensorHighlight = enabled
    }

    fun setBackdropInterval(milliseconds: Long) = indicator.setBackdropInterval(milliseconds)

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutDirection = LAYOUT_DIRECTION_LTR
        clipChildren = false
        clipToPadding = false
        isHapticFeedbackEnabled = false
        addView(indicator, LayoutParams(0, restingLensHeight, Gravity.CENTER_VERTICAL or Gravity.LEFT))

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(edge, 0, edge, 0)
            buttons.values.forEach { addView(it, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)) }
        }
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dp(RAIL_HEIGHT_DP), Gravity.CENTER_VERTICAL))
        updateButtons(selectedTab)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val inner = (MeasureSpec.getSize(widthMeasureSpec) - 2 * edge).coerceAtLeast(0)
        restingLensWidth = (inner / buttons.size - dp(2)).coerceAtLeast(0)
        indicator.layoutParams.width = restingLensWidth
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (!dragging && motion?.isRunning != true) {
            placeIndicator(indicatorPosition(selectedTab), 1f, 1f)
        } else {
            placeIndicator(lensLeft, lensScaleX, lensScaleY)
        }
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> recordDown(event)
            MotionEvent.ACTION_MOVE -> return startDragIfNeeded(event)
            MotionEvent.ACTION_POINTER_DOWN -> canDrag = false
        }
        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> recordDown(event)
            MotionEvent.ACTION_MOVE -> {
                if (dragging || startDragIfNeeded(event)) moveIndicator(event.x)
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    moveIndicator(event.x)
                    settle(dragTab, tap = false)
                }
                canDrag = false
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                canDrag = false
                if (dragging) settle(selectedTab, tap = false)
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        motion?.cancel()
        dragging = false
        canDrag = false
        super.onDetachedFromWindow()
    }

    private fun recordDown(event: MotionEvent) {
        downX = event.x
        downY = event.y
        canDrag = true
    }

    private fun startDragIfNeeded(event: MotionEvent): Boolean {
        val dx = abs(event.x - downX)
        if (!canDrag || event.pointerCount != 1 || dx <= touchSlop || dx <= abs(event.y - downY)) return false

        motion?.cancel()
        dragging = true
        dragTab = selectedTab
        val center = lensLeft + restingLensWidth / 2f
        dragOffset = if (abs(downX - center) <= restingLensWidth / 2f) center - downX else 0f
        parent.requestDisallowInterceptTouchEvent(true)
        moveIndicator(event.x)
        return true
    }

    private fun moveIndicator(fingerX: Float) {
        val first = indicatorPosition(tabs.first())
        val last = indicatorPosition(tabs.last())
        dragX = (fingerX + dragOffset - restingLensWidth / 2f).coerceIn(first, last)
        if (motionEnabled()) placeIndicator(dragX, LIFT_SCALE, LIFT_SCALE)
        else placeIndicator(dragX, 1f, 1f)
        val nearestTab = tabs.minBy { abs(indicatorPosition(it) - dragX) }
        if (nearestTab != dragTab) {
            dragTab = nearestTab
            updateButtons(dragTab)
        }
    }

    fun select(tab: HomeTab) {
        if (tab in tabs) settle(tab, tap = true)
    }

    private fun settle(tab: HomeTab, tap: Boolean) {
        if (dragging) parent.requestDisallowInterceptTouchEvent(false)
        dragging = false
        motion?.cancel()
        updateButtons(tab)
        if (selectedTab != tab) {
            selectedTab = tab
            onTabSelected(tab)
        }

        val target = indicatorPosition(tab)
        if (!motionEnabled()) {
            placeIndicator(target, 1f, 1f)
            return
        }

        if (tap) placeIndicator(target, 1f, 1f)
        val startX = lensLeft
        val scaleX = lensScaleX
        val scaleY = lensScaleY
        val overshoot = OvershootInterpolator(0.9f)
        motion = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (tap) 420L else 250L
            interpolator = LinearInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                val swell = if (tap) sin(PI * t).toFloat() else 0f
                val x = if (tap) target else mix(startX, target, overshoot.getInterpolation(t))
                val sx = (mix(scaleX, 1f, t) + (LIFT_SCALE - 1f) * swell).coerceAtMost(LIFT_SCALE)
                val sy = (mix(scaleY, 1f, t) + (LIFT_SCALE - 1f) * swell).coerceAtMost(LIFT_SCALE)
                if (t == 1f) placeIndicator(indicatorPosition(selectedTab), 1f, 1f)
                else placeIndicator(x, sx, sy)
            }
            start()
        }
    }

    private fun placeIndicator(x: Float, scaleX: Float, scaleY: Float) {
        lensScaleX = scaleX
        lensScaleY = scaleY
        val lift = ((scaleY - 1f) / (LIFT_SCALE - 1f)).coerceIn(0f, 1f)
        val bulge = ((scaleX - 1f) * restingLensWidth / 2f).coerceAtLeast(0f)
        val maxX = width - restingLensWidth - bulge
        lensLeft = if (maxX >= bulge) x.coerceIn(bulge, maxX) else x
        val lensWidth = (restingLensWidth * scaleX).roundToInt()
        val lensHeight = (restingLensHeight * scaleY).roundToInt()
        val left = (lensLeft + (restingLensWidth - lensWidth) / 2f).roundToInt()
        val top = (height - lensHeight) / 2
        indicator.setGlassTint(lensTint, lensTintOpacity - 0.055f * lift)
        indicator.refractionHeight = dp(5) + dp(5) * lift
        indicator.dispersionStrength = 0.04f + 0.05f * lift
        indicator.edgeHighlightOpacity = 38f + 53f * lift
        if (resizeLensBounds) {
            // Grow the lens geometry in screen space to keep the captured page stationary.
            if (indicator.measuredWidth != lensWidth || indicator.measuredHeight != lensHeight) {
                indicator.measure(
                    MeasureSpec.makeMeasureSpec(lensWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(lensHeight, MeasureSpec.EXACTLY),
                )
            }
            indicator.layout(left, top, left + lensWidth, top + lensHeight)
        } else {
            indicator.translationX = lensLeft
            indicator.scaleX = scaleX
            indicator.scaleY = scaleY
        }
        indicator.invalidate()
    }

    private fun indicatorPosition(tab: HomeTab): Float {
        val button = buttons.getValue(tab)
        return button.left + (button.width - restingLensWidth) / 2f
    }

    private fun updateButtons(tab: HomeTab) {
        buttons.forEach { (buttonTab, button) -> button.isSelected = buttonTab == tab }
        indicator.invalidate()
    }

    private fun mix(from: Float, to: Float, progress: Float) = from + (to - from) * progress
}

private fun makeDockButton(
    context: Context,
    tab: HomeTab,
    badge: TextView? = null,
    onClick: () -> Unit,
): LinearLayout {
    val accent = context.getColor(R.color.glass_tab_selected)
    val colors = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_selected), intArrayOf()),
        intArrayOf(accent, context.getColor(R.color.glass_tab_idle)),
    )
    val filledIcon = when (tab) {
        HomeTab.RECENT -> R.drawable.tab_conversations_filled
        HomeTab.VIDEO -> R.drawable.tab_video_filled
        HomeTab.MODELS -> R.drawable.tab_models_filled
        HomeTab.COURSES -> R.drawable.tab_courses_filled
        HomeTab.PROFILE -> R.drawable.tab_profile_filled
    }
    val outlineIcon = when (tab) {
        HomeTab.RECENT -> R.drawable.tab_conversations
        HomeTab.VIDEO -> R.drawable.tab_video
        HomeTab.MODELS -> R.drawable.tab_models
        HomeTab.COURSES -> R.drawable.tab_courses
        HomeTab.PROFILE -> R.drawable.tab_profile
    }
    return object : LinearLayout(context) {
        override fun getAccessibilityClassName(): CharSequence = Button::class.java.name
    }.apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        contentDescription = tab.label
        isFocusable = true
        isHapticFeedbackEnabled = false
        setPadding(dp(2), 0, dp(2), 0)
        val icon = ImageView(context).apply {
            setImageDrawable(StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_selected), AppCompatResources.getDrawable(context, filledIcon))
                addState(intArrayOf(), AppCompatResources.getDrawable(context, outlineIcon))
            })
            imageTintList = if (tab == HomeTab.MODELS) ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_selected), intArrayOf()),
                intArrayOf(context.getColor(R.color.tab_models_selected), colors.defaultColor),
            ) else colors
            isDuplicateParentStateEnabled = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        if (badge != null) {
            clipChildren = false
            addView(FrameLayout(context).apply {
                clipChildren = false
                clipToPadding = false
                isDuplicateParentStateEnabled = true
                addView(icon, FrameLayout.LayoutParams(dp(19), dp(19), Gravity.CENTER))
                addView(badge, FrameLayout.LayoutParams(WRAP_CONTENT, dp(15),
                    Gravity.TOP or Gravity.END).apply { topMargin = -dp(5) })
            }, LinearLayout.LayoutParams(dp(43), dp(19)))
        } else {
            addView(icon, LinearLayout.LayoutParams(dp(19), dp(19)))
        }
        addView(TextView(context).apply {
            text = tab.label
            textSize = 10f
            typeface = AppTypography.face(context, 500)
            gravity = Gravity.CENTER
            includeFontPadding = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(colors)
            isDuplicateParentStateEnabled = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = dp(2)
        })
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focusHighlight())
            addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
        }
        setOnClickListener { onClick() }
    }
}

private fun View.focusHighlight() = GradientDrawable().apply {
    cornerRadius = dp(RAIL_HEIGHT_DP / 2).toFloat()
    setColor(0x52ffffff)
    setStroke(dp(1), 0xff245889.toInt())
}

private fun View.dp(dp: Int) = (dp * resources.displayMetrics.density).roundToInt()

private fun motionEnabled(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()
