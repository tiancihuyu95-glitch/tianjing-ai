package com.fantui.app

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.accessibility.AccessibilityManager
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.Space
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.graphics.Insets
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.widget.TextViewCompat
import com.bumptech.glide.Glide
import kotlin.math.abs
import kotlin.math.roundToInt

internal class ModelTemplateCatalogView(
    context: Context,
    private val onSearch: () -> Unit,
    private val onUseTemplate: (ModelTemplate, onChatVisible: () -> Unit) -> Unit,
) : LinearLayout(context) {
    private val dark = context.isDarkTheme
    private val surface = context.getColor(R.color.card_background)
    private val ink = if (dark) 0xfff2f2f2.toInt() else 0xff152443.toInt()
    private val muted = if (dark) 0xffc5c5c5.toInt() else 0xff52617c.toInt()
    private val fan = ModelTemplateFan(context, ::showDetails)
    private var sections = emptyList<TemplateSection>()
    private val featured get() = sections.firstOrNull()?.templates.orEmpty().take(TRENDING_CAROUSEL_SIZE)
    private var refreshing = false
    private val fanVisibleBounds = Rect()
    private val gridVisibleBounds = Rect()
    private val prepareArtwork = Runnable { prepareNextArtworkRow() }
    private var artworkPending = false
    private var viewportScrolling = false
    private val dockScrim = View(context).apply {
        val page = context.getColor(R.color.page_background)
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0, 164, 211, 235).map { ColorUtils.setAlphaComponent(page, it) }.toIntArray())
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val gridHost = FrameLayout(context).apply { overlay.add(dockScrim) }
    private val grids = mutableMapOf<String, LinearLayout>()
    private val grid get() = grids[selected]
    private val gridLayout = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
        marginStart = px(16)
        marginEnd = px(16)
    }
    private var active = false
    private var detail: PopupWindow? = null
    private var selected = TemplateDirectory.OVERVIEW
    private val selectionInk = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_selected), intArrayOf()),
        intArrayOf(Color.WHITE, muted),
    )
    private val strip = LinearLayout(context)
    private val categories = mutableMapOf<String, android.widget.TextView>()
    private fun buildTabs() {
        strip.removeAllViews()
        categories.clear()
        sections.forEach { category ->
            val button = catalogButton(category.title, 10f, muted, 650).apply {
                setTextColor(selectionInk)
                TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 8, 10, 1, TypedValue.COMPLEX_UNIT_SP)
                background = StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_selected), actionBackground())
                    addState(intArrayOf(), ripple(null, 22))
                }
                setOnClickListener { select(category.key) }
            }
            categories[category.key] = button
            strip.addView(button, LayoutParams(px(61), LayoutParams.MATCH_PARENT, 1f))
        }
    }

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        strip.apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(4), px(3), px(4), px(3))
            background = rounded(18, surface)
            buildTabs()
        }
        val searchButton = ImageButton(context).apply {
            contentDescription = "搜索模板"
            scaleType = ImageView.ScaleType.CENTER
            setImageDrawable(ProfileIcon.SEARCH.drawable(ink, px(16)))
            setPadding(0, 0, 0, 0)
            background = InsetDrawable(ripple(surface, 18), px(4))
            setOnClickListener { onSearch() }
        }
        val toolbar = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(android.widget.HorizontalScrollView(context).apply {
                isFillViewport = true
                isHorizontalScrollBarEnabled = false
                addView(strip)
            }, LayoutParams(0, px(34), 1f))
            addView(searchButton, LayoutParams(px(42), px(42)).apply { marginStart = px(6) })
        }
        addView(toolbar, LayoutParams(LayoutParams.MATCH_PARENT, px(42)).apply {
            marginStart = px(16)
            marginEnd = px(16)
        })
        addView(fan, LayoutParams(LayoutParams.MATCH_PARENT, px(345)).apply { topMargin = px(21) })
        addView(gridHost, gridLayout)
        fan.visibility = GONE
        showStatus("正在加载模板…")
    }

    fun setActive(value: Boolean) {
        active = value
        fan.setActive(value && !viewportScrolling && selected == sections.firstOrNull()?.key && detail == null &&
            (!fan.isLaidOut || fan.getLocalVisibleRect(fanVisibleBounds)))
        if (value) requestArtwork() else cancelArtwork()
    }

    fun setViewportScrolling(value: Boolean) {
        viewportScrolling = value
        if (!value && active) setActive(true)
    }

    fun alignDockScrim(viewportBottomInCatalog: Int, bandHeight: Int) {
        val bottom = viewportBottomInCatalog - gridHost.top
        val top = bottom - bandHeight
        dockScrim.visibility = if (grid != null && bottom > 0 && top < gridHost.height) VISIBLE else INVISIBLE
        dockScrim.layout(0, top, gridHost.width, bottom)
    }

    fun checkTemplateUpdates() {
        if (refreshing) return
        refreshing = true
        TemplateDirectory.load(context, ::showCatalog) { result ->
            refreshing = false
            result.onSuccess(::showCatalog).onFailure {
                if (sections.isEmpty() && isAttachedToWindow) showStatus("模板加载失败，点击重试", ::checkTemplateUpdates)
            }
        }
    }

    private fun showCatalog(catalog: TemplateDirectory.Snapshot) {
        val next = catalog.sections
        if (!isAttachedToWindow || next == sections) return
        sections = next
        gridHost.removeAllViews()
        grids.clear()
        buildTabs()
        fan.setTemplates(featured)
        select(next.firstOrNull { it.key == selected }?.key ?: TemplateDirectory.OVERVIEW)
    }

    private fun showStatus(message: String, retry: (() -> Unit)? = null) {
        gridHost.removeAllViews()
        gridHost.addView(catalogLabel(message, 14f, muted, 500).apply {
            gravity = Gravity.CENTER
            if (retry != null) setOnClickListener { retry() }
        }, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, px(80)))
    }

    fun refreshTemplates() {
        checkTemplateUpdates()
        if (selected == sections.firstOrNull()?.key) fan.resetPosition()
        setActive(active)
    }

    override fun onDetachedFromWindow() {
        cancelArtwork()
        detail?.dismiss()
        super.onDetachedFromWindow()
    }

    private fun select(category: String) {
        if (selected == category && gridHost.childCount != 0) return
        categories[selected]?.isSelected = false
        selected = category
        categories.getValue(category).isSelected = true
        val isOverview = category == TemplateDirectory.OVERVIEW
        if (isOverview && gridHost.childCount != 0) fan.resetPosition()
        fan.visibility = if (isOverview && featured.isNotEmpty()) VISIBLE else GONE
        gridLayout.topMargin = px(if (isOverview) 7 else 13)
        gridHost.layoutParams = gridLayout
        val templates = sections.first { it.key == category }.templates
        if (templates.isEmpty()) {
            showStatus("暂无上架模板")
            setActive(active)
            return
        }
        val nextGrid = grids.getOrPut(category) { buildGrid(templates) }
        gridHost.removeAllViews()
        gridHost.addView(nextGrid, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        nextGrid.doOnLayout { if (active && grid === nextGrid) requestArtwork() }
        setActive(active)
    }

    private fun buildGrid(templates: List<ModelTemplate>) = LinearLayout(context).apply {
        orientation = VERTICAL
        templates.chunked(2).forEachIndexed { index, items ->
            addView(TemplateGridRow(items), LayoutParams(LayoutParams.MATCH_PARENT, px(GRID_CARD_HEIGHT)).apply {
                if (index > 0) topMargin = px(11)
            })
        }
    }

    private inner class TemplateGridRow(private val templates: List<ModelTemplate>) : LinearLayout(context) {
        val needsArtwork get() = childCount == 0

        fun showArtwork() {
            templates.forEachIndexed { column, template ->
                val card = TemplateCoverCard(context, template, deferArtwork = true).apply {
                    isFocusable = true
                    setOnClickListener { showDetails(template, this) }
                }
                addView(card, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply {
                    if (column == 1) marginStart = px(10)
                })
                card.loadArtwork()
            }
            if (templates.size == 1) {
                addView(Space(context), LayoutParams(0, 0, 1f).apply { marginStart = px(10) })
            }
        }
    }

    private fun requestArtwork() {
        if (artworkPending) return
        artworkPending = true
        postOnAnimation(prepareArtwork)
    }

    private fun cancelArtwork() {
        if (!artworkPending) return
        artworkPending = false
        removeCallbacks(prepareArtwork)
    }

    private fun prepareNextArtworkRow() {
        artworkPending = false
        if (!active) return
        val grid = grid ?: return
        if (!grid.isLaidOut || !grid.getLocalVisibleRect(gridVisibleBounds)) return
        val top = gridVisibleBounds.top
        val bottom = gridVisibleBounds.bottom
        val lookAhead = if (viewportScrolling) px(GRID_CARD_HEIGHT) * 2 else 0
        val nextRow = findUnboundRow(grid, top, bottom)
            ?: findUnboundRow(grid, top - lookAhead, bottom + lookAhead)
            ?: return
        nextRow.showArtwork()
        requestArtwork()
    }

    private fun findUnboundRow(grid: LinearLayout, top: Int, bottom: Int): TemplateGridRow? {
        for (index in 0 until grid.childCount) {
            val row = grid.getChildAt(index) as TemplateGridRow
            if (row.height == 0 || row.top >= bottom) break
            if (row.bottom > top && row.needsArtwork) return row
        }
        return null
    }

    fun showDetails(template: ModelTemplate, source: View) {
        if (detail != null || !source.isAttachedToWindow) return
        val fromCard = source is TemplateCoverCard
        val absolute = Build.VERSION.SDK_INT >= 29
        val decor = source.rootView
        val decorLocation = IntArray(2).also(decor::getLocationOnScreen)
        val popupBounds = Rect(decorLocation[0], decorLocation[1],
            decorLocation[0] + decor.width, decorLocation[1] + decor.height)
        if (!absolute) source.getWindowVisibleDisplayFrame(popupBounds)
        val bars = if (absolute) ViewCompat.getRootWindowInsets(source)?.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
        ) ?: Insets.NONE else Insets.NONE
        val frame = Rect(popupBounds.left + bars.left, popupBounds.top + bars.top,
            popupBounds.right - bars.right, popupBounds.bottom - bars.bottom)
        if (frame.width() <= 0 || frame.height() <= 0) return
        val width = minOf(px(256), (frame.width() - px(24)).coerceAtLeast(1))
        val popup = PopupWindow().apply {
            isFocusable = true
            isOutsideTouchable = true
            animationStyle = 0
            inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            if (Build.VERSION.SDK_INT >= 29) {
                setAttachedInDecor(false)
                setIsLaidOutInScreen(true)
                setIsClippedToScreen(true)
            }
        }
        val root = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            setOnClickListener { popup.dismiss() }
        }
        val mask = View(context).apply {
            setBackgroundColor(Color.BLACK)
            alpha = 0f
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        root.addView(mask, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val panel = FrameLayout(context).apply {
            isClickable = true
            cameraDistance = px(1500).toFloat()
        }
        val coverHeight = (width * 0.84f).roundToInt()
        var openingChat = false
        val back = detailContent(template, coverHeight, onClose = popup::dismiss) {
            if (!openingChat) {
                openingChat = true
                onUseTemplate(template, popup::dismiss)
            }
        }
        val backFace = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            background = rounded(19, surface)
            clipToOutline = true
            addView(back, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        panel.addView(backFace, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val front = TemplateCoverCard(context, template).apply {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        panel.addView(front, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        back.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(frame.height(), MeasureSpec.AT_MOST))
        val height = back.measuredHeight.coerceIn(1, frame.height())

        val location = IntArray(2).also(source::getLocationOnScreen)
        val center = floatArrayOf(0f, 0f, source.width / 2f, source.height / 2f)
        source.matrix.mapPoints(center)
        val sourceX = location[0] + center[2] - center[0]
        val sourceY = location[1] + center[3] - center[1]
        val left = frame.left + (frame.width() - width) / 2
        val top = frame.top + (frame.height() - height) / 2
        val originWidth = if (fromCard) source.width * source.scaleX else width * 0.73f
        val originHeight = if (fromCard) source.height * source.scaleY else height * 0.73f
        val startScaleX = originWidth / width
        val startScaleY = originHeight / height
        val offsetX = sourceX - left - width / 2f
        val offsetY = sourceY - top - height / 2f
        val raise = px(15).toFloat()
        val startTilt = if (fromCard) source.rotation else 0f
        val animate = animationsAllowed()
        root.addView(panel, FrameLayout.LayoutParams(width, height, Gravity.TOP or Gravity.LEFT).apply {
            leftMargin = left - popupBounds.left
            topMargin = top - popupBounds.top
        })
        front.visibility = if (animate) VISIBLE else GONE
        backFace.visibility = if (animate) INVISIBLE else VISIBLE
        mask.alpha = if (animate) 0f else MASK_OPACITY
        if (animate) {
            panel.translationX = offsetX
            panel.translationY = offsetY
            panel.scaleX = startScaleX
            panel.scaleY = startScaleY
            panel.rotation = startTilt
        }
        val sourceAlpha = source.alpha
        var animation: ValueAnimator? = null
        popup.contentView = root
        popup.width = popupBounds.width()
        popup.height = popupBounds.height()
        popup.setOnDismissListener {
            animation?.cancel()
            if (fromCard) source.alpha = sourceAlpha
            detail = null
            setActive(active)
        }
        detail = popup
        setActive(active)
        popup.showAtLocation(source, Gravity.TOP or Gravity.LEFT,
            if (absolute) popupBounds.left else 0, if (absolute) popupBounds.top else 0)
        panel.doOnLayout {
            if (!popup.isShowing) return@doOnLayout
            if (fromCard) source.alpha = 0f
            if (!animate) return@doOnLayout
            val liftEase = PathInterpolator(0.22f, 0.75f, 0.30f, 1f)
            val popupEase = PathInterpolator(0.24f, 0.70f, 0.25f, 1f)
            val flipEase = PathInterpolator(0.39f, 0.08f, 0.22f, 1f)
            animation = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1_230
                interpolator = LinearInterpolator()
                addUpdateListener {
                    val progress = it.animatedValue as Float
                    val lift = liftEase.getInterpolation((progress / 0.14f).coerceIn(0f, 1f))
                    val pop = popupEase.getInterpolation(((progress - 0.14f) / 0.26f).coerceIn(0f, 1f))
                    val flip = flipEase.getInterpolation(((progress - 0.49f) / 0.51f).coerceIn(0f, 1f))
                    val flipped = flip >= 0.5f
                    mask.alpha = MASK_OPACITY * pop
                    front.visibility = if (flipped) INVISIBLE else VISIBLE
                    backFace.visibility = if (flipped) VISIBLE else INVISIBLE
                    panel.translationX = offsetX * (1f - pop)
                    panel.translationY = (offsetY - lift * raise) * (1f - pop)
                    panel.scaleX = startScaleX + (1f - startScaleX) * pop
                    panel.scaleY = startScaleY + (1f - startScaleY) * pop
                    panel.rotation = startTilt * (1f - pop)
                    panel.rotationY = (if (flipped) flip - 1f else flip) * 180f
                }
                start()
            }
        }
    }

    private fun detailContent(
        template: ModelTemplate, coverHeight: Int, onClose: () -> Unit, onUse: () -> Unit,
    ) =
        LinearLayout(context).apply {
            orientation = VERTICAL
            val hero = coverHero(template).apply {
                val close = ImageButton(context).apply {
                    contentDescription = "关闭卡片"
                    scaleType = ImageView.ScaleType.CENTER
                    setImageDrawable(ProfileIcon.CLOSE.drawable(Color.WHITE, px(13)))
                    setPadding(0, 0, 0, 0)
                    background = InsetDrawable(ripple(0xc9121620.toInt(), 18), px(7))
                    setOnClickListener { onClose() }
                }
                addView(close, FrameLayout.LayoutParams(px(36), px(36), Gravity.TOP or Gravity.END).apply {
                    topMargin = px(4)
                    marginEnd = px(4)
                })
            }
            addView(hero, LayoutParams(LayoutParams.MATCH_PARENT, coverHeight))
            val body = LinearLayout(context).apply {
                orientation = VERTICAL
                val inset = px(17)
                setPadding(inset, px(14), inset, inset)
                addView(catalogLabel(template.title, 20f, ink, 720).apply {
                    setPadding(0, 0, 0, px(7))
                })
                addView(catalogLabel(template.description, 13f, muted, 450).apply {
                    gravity = Gravity.START
                    setLineSpacing(px(3).toFloat(), 1f)
                })
                if (template.badge.isNotBlank()) addView(templateBadge(template), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                    topMargin = px(9)
                })
                addView(catalogButton("开始创作", 14f, Color.WHITE, 700).apply {
                    background = actionBackground()
                    setOnClickListener { onUse() }
                }, LayoutParams(LayoutParams.MATCH_PARENT, px(46)).apply {
                    topMargin = px(15)
                })
            }
            addView(body, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }

    private fun actionBackground() = ripple(0xff246ce0.toInt(), 24)

    private companion object {
        const val TRENDING_CAROUSEL_SIZE = 9
        const val GRID_CARD_HEIGHT = 233
        const val MASK_OPACITY = 0.55f
    }
}

private class ModelTemplateFan(
    context: Context,
    private val onOpen: (ModelTemplate, View) -> Unit,
) : FrameLayout(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val shadowlessOutline = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            view.background?.getOutline(outline)
            outline.alpha = 0f
        }
    }
    private val reflectionMask = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val reflectionTop = px(281).toFloat()
    private var entries = emptyList<ModelTemplate>()
    private var position = 0f
    private var pitch = 1f
    private var animation: ValueAnimator? = null
    private var active = false
    private var touching = false
    private var dragging = false
    private var startX = 0f
    private var startY = 0f
    private var startPosition = 0f
    private val advance = Runnable { settleTo(position.roundToInt() + 1) }

    init {
        clipChildren = false
        clipToPadding = false
    }

    fun setTemplates(templates: List<ModelTemplate>) {
        stopMotion()
        entries = templates
        position = 0f
        removeAllViews()
        templates.forEach { template ->
            val card = TemplateCoverCard(context, template, deferArtwork = true).apply {
                isFocusable = true
                outlineProvider = shadowlessOutline
                setOnClickListener { onOpen(template, this) }
            }
            addView(card, LayoutParams(0, px(262), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = px(14)
            })
        }
        updatePositions()
        scheduleAdvance()
    }

    fun setActive(value: Boolean) {
        if (active == value) return
        active = value
        if (active) {
            updatePositions()
            scheduleAdvance()
        } else stopMotion()
    }

    fun resetPosition() {
        stopMotion()
        position = 0f
        updatePositions()
        scheduleAdvance()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        scheduleAdvance()
    }

    override fun onDetachedFromWindow() {
        stopMotion()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val cardWidth = (width * 0.50f).roundToInt().coerceAtMost(px(194))
        pitch = (width * 0.222f).coerceIn(1f, px(97).toFloat())
        for (index in 0 until childCount) getChildAt(index).layoutParams.width = cardWidth
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        updatePositions()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        reflectionMask.shader = LinearGradient(
            0f, reflectionTop, 0f, h.toFloat().coerceAtLeast(reflectionTop + 1f),
            intArrayOf(0x37ffffff, 0x18ffffff, 0x00ffffff),
            floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP,
        )
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (childCount > 0 && height > reflectionTop && canvas.isHardwareAccelerated) {
            val layer = canvas.saveLayer(0f, reflectionTop, width.toFloat(), height.toFloat(), null)
            val mirror = canvas.save()
            canvas.clipRect(0f, reflectionTop, width.toFloat(), height.toFloat())
            canvas.translate(0f, reflectionTop * (1f + REFLECTION_SCALE))
            canvas.scale(1f, -REFLECTION_SCALE)
            super.dispatchDraw(canvas)
            canvas.restoreToCount(mirror)
            canvas.drawRect(0f, reflectionTop, width.toFloat(), height.toFloat(), reflectionMask)
            canvas.restoreToCount(layer)
        }
        super.dispatchDraw(canvas)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            touching = true
            dragging = false
            startX = event.x
            startY = event.y
            stopMotion()
            startPosition = position
        }
        val handled = super.dispatchTouchEvent(event)
        if (!handled || event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            touching = false
            scheduleAdvance()
        }
        return handled
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_MOVE) {
            val dx = abs(event.x - startX)
            if (dx > slop && dx > abs(event.y - startY)) {
                dragging = true
                parent.requestDisallowInterceptTouchEvent(true)
                return true
            }
        }
        return super.onInterceptTouchEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!dragging) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                position = startPosition + (startX - event.x) / pitch
                updatePositions()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                parent.requestDisallowInterceptTouchEvent(false)
                settleTo(position.roundToInt())
            }
        }
        return true
    }

    private fun settleTo(destination: Int) {
        stopMotion()
        if (entries.size < 2) return
        if (!animationsAllowed(context) || abs(destination - position) < 0.001f) {
            position = wrap(destination.toFloat(), entries.size)
            updatePositions()
            scheduleAdvance()
            return
        }
        animation = ValueAnimator.ofFloat(position, destination.toFloat()).apply {
            duration = 520
            interpolator = PathInterpolator(0.25f, 0.72f, 0.25f, 1f)
            addUpdateListener {
                position = wrap(it.animatedValue as Float, entries.size)
                updatePositions()
                if (it.animatedFraction >= 1f) scheduleAdvance()
            }
            start()
        }
    }

    private fun updatePositions() {
        for (index in 0 until childCount) {
            val card = getChildAt(index) as TemplateCoverCard
            val delta = offset(index)
            val distance = abs(delta)
            if (active && distance < 3f) card.loadArtwork()
            val visible = distance < 2.55f
            card.visibility = if (visible) VISIBLE else INVISIBLE
            if (!visible) continue
            card.translationX = delta * pitch
            card.translationY = px(13) * distance + px(3) * distance * distance
            card.rotation = delta * 11f
            card.scaleX = (1f - distance * 0.115f).coerceAtLeast(0.69f)
            card.scaleY = card.scaleX
            card.alpha = (1f - (distance - 1.15f).coerceAtLeast(0f) * 0.49f).coerceAtLeast(0f)
            card.translationZ = px(12) * (2.55f - distance)
            card.isSelected = distance < 0.5f
        }
    }

    private fun offset(index: Int): Float {
        val half = entries.size / 2f
        return wrap(index - position + half, entries.size) - half
    }

    private fun scheduleAdvance() {
        removeCallbacks(advance)
        if (active && !touching && isAttachedToWindow && entries.size > 1 && animationsAllowed(context)) {
            postDelayed(advance, 3600)
        }
    }

    private fun stopMotion() {
        removeCallbacks(advance)
        animation?.cancel()
        animation = null
    }

    private companion object {
        const val REFLECTION_SCALE = 0.48f
    }
}

private class TemplateCoverCard(
    context: Context,
    private val template: ModelTemplate,
    deferArtwork: Boolean = false,
) : LinearLayout(context) {
    private val artwork = ImageView(context)
    private var artworkRequested = false

    init {
        orientation = VERTICAL
        val dark = context.isDarkTheme
        background = rounded(16, context.getColor(R.color.card_background)).apply {
            setStroke(px(1), if (dark) 0xff565656.toInt() else 0xffdce7f8.toInt())
        }
        clipToOutline = true
        contentDescription = "${template.title}，${template.format}。${template.description} 徽章：${template.badge}"
        addView(coverHero(template, artwork), LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        if (!deferArtwork) loadArtwork()
        val footer = LinearLayout(context).apply {
            orientation = VERTICAL
            setPaddingRelative(px(12), px(8), px(12), px(10))
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            addView(catalogLabel(template.title, 15f,
                if (dark) 0xfff4f4f4.toInt() else 0xff192842.toInt(), 700).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 10, 15, 1, TypedValue.COMPLEX_UNIT_SP)
            }, LayoutParams(LayoutParams.MATCH_PARENT, px(26)))
            addView(catalogLabel(template.description, 11.5f,
                if (dark) 0xffcecece.toInt() else 0xff52617c.toInt(), 450).apply {
                maxLines = 2
                minLines = 2
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.TOP or Gravity.START
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = px(2) })
            if (template.badge.isNotBlank()) addView(templateBadge(template), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = px(5)
            })
        }
        addView(footer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    fun loadArtwork() {
        if (artworkRequested) return
        artworkRequested = true
        Glide.with(artwork)
            .load(template.artwork)
            .override(384, 384)
            .disallowHardwareConfig()
            .dontAnimate()
            .into(artwork)
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name
}

private fun wrap(value: Float, size: Int): Float = ((value % size) + size) % size

private fun animationsAllowed(context: Context): Boolean =
    (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()) &&
        !context.getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled

private fun View.animationsAllowed() = animationsAllowed(context)

private fun View.coverHero(
    template: ModelTemplate,
    artwork: ImageView = ImageView(context).apply { Glide.with(this).load(template.artwork).into(this) },
) = FrameLayout(context).apply {
    artwork.apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    addView(artwork, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    val tag = catalogLabel(template.format, 11f, Color.WHITE, 680).apply {
        gravity = Gravity.CENTER
        setPaddingRelative(px(8), px(4), px(8), px(4))
        val fill = Color.parseColor(template.cornerColor)
        setTextColor(contrastInk(fill))
        background = rounded(18, fill)
    }
    if (template.format.isNotBlank()) addView(tag, FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START,
    ).apply {
        topMargin = px(10)
        marginStart = px(10)
    })
}

private fun contrastInk(color: Int): Int =
    if (androidx.core.graphics.ColorUtils.calculateContrast(Color.WHITE, color) >= 4.5) Color.WHITE else Color.BLACK

private fun View.templateBadge(template: ModelTemplate) = LinearLayout(context).apply {
    val dark = context.isDarkTheme
    gravity = Gravity.CENTER_VERTICAL
    setPaddingRelative(px(4), px(2), px(7), px(2))
    val color = Color.parseColor(template.badgeColor)
    val originalGold = color == 0xffffefc7.toInt()
    val fill = if (originalGold && dark) 0xff544022.toInt() else color
    val ink = if (originalGold) {
        if (dark) 0xffffdfa1.toInt() else 0xff684610.toInt()
    } else contrastInk(fill)
    background = rounded(6, fill)
    addView(ImageView(context).apply {
        setImageResource(R.drawable.model_template_badge)
        scaleType = ImageView.ScaleType.FIT_CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }, LinearLayout.LayoutParams(px(13), px(14)))
    addView(catalogLabel(template.badge, 10f, ink, 650).apply {
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
    ).apply { marginStart = px(3) })
}

private fun View.catalogLabel(value: String, size: Float, color: Int, weight: Int) =
    AppCompatTextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = AppTypography.face(context, weight)
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
    }

private fun View.catalogButton(value: String, size: Float, color: Int, weight: Int) =
    object : AppCompatTextView(context) {
        override fun getAccessibilityClassName(): CharSequence = Button::class.java.name
    }.apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = AppTypography.face(context, weight)
        includeFontPadding = false
        gravity = Gravity.CENTER
        maxLines = 1
        isFocusable = true
    }

private fun View.rounded(radius: Int, color: Int) = GradientDrawable().apply {
    cornerRadius = px(radius).toFloat()
    setColor(color)
}

private fun View.ripple(color: Int?, radius: Int) = RippleDrawable(
    ColorStateList.valueOf(0x30ffffff),
    color?.let { rounded(radius, it) },
    if (color == null) rounded(radius, Color.WHITE) else null,
)

private fun View.px(value: Int) = (value * resources.displayMetrics.density).roundToInt()
