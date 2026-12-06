package com.fantui.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Picture
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.PictureDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.util.TypedValue
import android.widget.FrameLayout
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.ViewModel
import kotlin.math.max
import kotlin.math.roundToInt

private const val REFERENCE_WIDTH = 455f
private const val INK = 0xff1b2a40.toInt()
private const val MUTED = 0xff64748c.toInt()
private const val HERO_INK = 0xff103e88.toInt()

internal class RecentHistoryState : ViewModel() {
    var owner = ""
        private set
    private var query = ""
    val rows = mutableListOf<RecentChat>()
    var page = 0
    var hasMore = false

    fun select(token: String, search: String) {
        if (owner == token && query == search) return
        owner = token
        query = search
        rows.clear()
        page = 0
        hasMore = false
    }
}

internal class RecentConversationsView(
    context: Context,
    private val history: RecentHistoryState,
    onToggleTheme: () -> Unit,
    private val onChooseTemplate: () -> Unit,
    private val onCreationSheetChanged: () -> Unit,
    private val showCreationChooser: (CreationSheet, () -> Unit) -> Unit,
) : LinearLayout(context) {
    private val content = RecentContent(context, ::openCreationOptions, onToggleTheme)
    private var backgroundArt: Picture? = null
    private var activeSheet: CreationSheet? = null
    private var customName = ""
    private var customRequirements = ""
    val isCreationSheetOpen: Boolean get() = activeSheet != null
    val isSearchFocused: Boolean get() = content.isSearchFocused

    private var generation = 0
    private var loading = false
    private val searchTask = Runnable { refresh() }
    private val tasksChanged: () -> Unit = {
        if (isShown) refresh()
    }

    init {
        content.onQueryChange = {
            generation++
            loading = false
            removeCallbacks(searchTask)
            showCurrentHistory()
            postDelayed(searchTask, 250)
        }
        orientation = VERTICAL
        setWillNotDraw(false)
        addView(content.pinnedHeader, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(ScrollView(context).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            addView(content, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
        isFocusableInTouchMode = true
    }

    fun refresh() {
        removeCallbacks(searchTask)
        generation++
        loading = false
        showCurrentHistory()
        if (history.owner.isNotEmpty()) loadPage(1)
    }

    private fun showCurrentHistory() {
        history.select(AccountApi.token(context), content.query.trim())
        content.showRows(visibleRows(), if (history.hasMore) ({ loadPage(history.page + 1) }) else null,
            { openRecentConversation(context, it) }, showEmpty = history.owner.isEmpty() || history.page > 0)
    }

    private fun loadPage(page: Int) {
        if (loading) return
        loading = true
        val ticket = generation
        val token = history.owner
        val query = content.query.trim()
        val app = context.applicationContext
        AccountApi.async({ ChatRepository.recent(app, token, query, page) }) { result ->
            if (!isAttachedToWindow || ticket != generation || token != AccountApi.token(app)) return@async
            loading = false
            result.onSuccess { (items, more) ->
                if (page == 1) history.rows.clear()
                val ids = history.rows.mapTo(mutableSetOf()) { it.id }
                history.rows.addAll(items.filter { ids.add(it.id) })
                history.page = page
                history.hasMore = more
                showCurrentHistory()
            }.onFailure {
                content.showRows(visibleRows(), { loadPage(page) }, { openRecentConversation(context, it) }, false, "加载失败，点击重试")
            }
        }
    }

    private fun visibleRows() = ChatReplyTasks.rows(history.owner, content.query.trim(), history.rows)

    fun applyInsets(top: Int, bottom: Int) {
        content.applyInsets(top, bottom)
    }

    fun saveState() = Bundle().apply {
        putString("query", content.query)
        putString("customName", customName)
        putString("customRequirements", customRequirements)
    }

    fun restoreState(state: Bundle?) {
        val query = state?.getString("query").orEmpty()
        if (content.query != query) content.query = query else showCurrentHistory()
        customName = state?.getString("customName").orEmpty()
        customRequirements = state?.getString("customRequirements").orEmpty()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ChatReplyTasks.observe(tasksChanged)
    }

    override fun onDetachedFromWindow() {
        ChatReplyTasks.removeObserver(tasksChanged)
        generation++
        removeCallbacks(searchTask)
        activeSheet?.dismiss()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!context.isDarkTheme && w > 0 && h > 0) {
            backgroundArt = RecentConversationsArtwork.pageBackground(
                (h * REFERENCE_WIDTH / w).roundToInt().coerceAtLeast(1),
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        backgroundArt?.let { picture ->
            val save = canvas.save()
            canvas.scale(width.toFloat() / picture.width, height.toFloat() / picture.height)
            canvas.drawPicture(picture)
            canvas.restoreToCount(save)
        }
        super.onDraw(canvas)
    }

    fun openCreationOptions() {
        if (isCreationSheetOpen || !LoginActivity.requireSession(context)) return
        if (content.isSearchFocused) {
            context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
            requestFocus()
        }
        val sheet = CreationSheet(context, "开始创作", displayTitle = true)
        sheet.addTemplateChoices(
            onChoose = { sheet.dismissAndThen(onChooseTemplate) },
            onCustomize = { sheet.dismissAndThen(::openCustomTemplate) },
        )
        present(sheet, showCreationChooser)
    }

    private fun openCustomTemplate() {
        if (isCreationSheetOpen || !LoginActivity.requireSession(context)) return
        val sheet = CreationSheet(context, "自定义模板")
        sheet.addInput("模板名称（选填）", customName) { customName = it }
        lateinit var useTemplate: Button
        sheet.addInput("填写题材、风格或创作要求", customRequirements, multiline = true) {
            customRequirements = it
            useTemplate.isEnabled = it.isNotBlank()
            useTemplate.alpha = if (useTemplate.isEnabled) 1f else 0.46f
        }
        useTemplate = sheet.addAction("使用此模板", enabled = customRequirements.isNotBlank()) {
            val name = customName.trim()
            val requirements = customRequirements.trim()
            val prompt = if (name.isEmpty()) requirements else "模板：$name\n\n$requirements"
            sheet.dismissAndThen { showDraft(prompt) }
        }
        present(sheet)
    }

    private fun showDraft(prompt: String) {
        if (isCreationSheetOpen) return
        val template = ModelTemplate(R.drawable.model_cover_01, customName.trim().ifEmpty { "自定义模板" }, "", customRequirements.trim(), "", groupName = "自定义模板")
        ModelTemplateChatActivity.launch(context, template, null, prompt)
    }

    private fun present(
        sheet: CreationSheet,
        show: (CreationSheet, () -> Unit) -> Unit = { item, onDismissed -> item.show(onDismissed) },
    ) {
        if (!isAttachedToWindow) return
        activeSheet = sheet
        show(sheet) {
            activeSheet = null
            onCreationSheetChanged()
        }
        onCreationSheetChanged()
    }

}

internal fun openRecentConversation(context: Context, row: RecentChat) {
    ChatReplyTasks.template(AccountApi.token(context), row.id)?.let { original ->
        ModelTemplateChatActivity.launch(context, original, row, null)
        return
    }
    if (row.videoReverseId.isNotEmpty()) {
        val entry = ModelTemplate(R.drawable.tab_video_filled, row.templateTitle, "", "", "",
            groupName = "视频反推", videoReverseId = row.videoReverseId)
        ModelTemplateChatActivity.launch(context, entry, row, null)
        return
    }
    val template = TemplateDirectory.builtIn.asSequence().flatMap { it.templates.asSequence() }
        .firstOrNull { row.templateId.isEmpty() && it.title == row.templateTitle }
        ?: ModelTemplate(R.drawable.model_cover_01, row.templateTitle, "", "", "", row.templateId,
            groupName = if (row.templateId.isEmpty()) "自定义模板" else "")
    ModelTemplateChatActivity.launch(context, template, row, null)
}

private class RecentContent(
    context: Context,
    onNewConversation: () -> Unit,
    onToggleTheme: () -> Unit,
) : ViewGroup(context) {
    private val dark = context.isDarkTheme
    private val ink = if (dark) 0xffe7efff.toInt() else INK
    private val muted = if (dark) 0xff9cb0ce.toInt() else MUTED
    private val heroInk = if (dark) 0xffe8f3ff.toInt() else HERO_INK
    // Positions use the same proportions as the reference. The empty state follows available height.
    private var scale = 1f
    private var styledScale = 0f
    private var topInset = 0
    private var bottomInset = 0
    private val banner = ArtworkView(
        context,
        if (dark) RecentConversationsArtwork.darkBanner(context.getColor(R.color.card_background))
        else RecentConversationsArtwork.banner,
    )
    private val themeToggle = ImageButton(context).apply {
        contentDescription = if (dark) "切换浅色模式" else "切换深色模式"
        scaleType = ImageView.ScaleType.FIT_CENTER
        background = RippleDrawable(
            ColorStateList.valueOf(if (dark) 0x387baeff else 0x224285f4),
            null,
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
            },
        )
        setOnClickListener { onToggleTheme() }
    }
    private val illustration = ArtworkView(context, RecentConversationsArtwork.emptyState)
    private val buttonShadow = ArtworkView(context, RecentConversationsArtwork.buttonShadow)
    private val initials = label("AI", 0xff3579ff.toInt(), bold = true).apply {
        typeface = AppTypography.face(context, 700)
    }
    private val bannerTitle = label("智能助手", heroInk, bold = true)
    private val bannerSubtitle = label("对话 · 创作 · 学习 · 办公", heroInk).apply {
        typeface = AppTypography.face(context, 500)
        letterSpacing = 0.115f
    }
    private val emptyTitle = label("暂无更多内容", ink, bold = true).apply { gravity = Gravity.CENTER }
    private val emptySubtitle = label("开始与 AI 对话，探索更多可能", muted).apply { gravity = Gravity.CENTER }
    private val history = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    var onQueryChange: () -> Unit = {}
    private val search = EditText(context).apply {
        hint = "搜索最近对话"
        setTextColor(ink)
        setHintTextColor(if (dark) 0xffa7bcda.toInt() else 0xff47566b.toInt())
        typeface = AppTypography.face(context, 500)
        isSingleLine = true
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
        inputType = InputType.TYPE_CLASS_TEXT
        imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_SEARCH) return@setOnEditorActionListener false
            context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
            clearFocus()
            true
        }
        doAfterTextChanged {
            onQueryChange()
            val searching = !it.isNullOrBlank()
            emptyTitle.text = if (searching) "未找到相关对话" else "暂无更多内容"
            emptySubtitle.text = if (searching) "试试其他关键词" else "开始与 AI 对话，探索更多可能"
        }
    }
    val isSearchFocused: Boolean get() = search.hasFocus()

    var query: String
        get() = search.text.toString()
        set(value) {
            search.setText(value)
        }

    private val newConversation = Button(context).apply {
        text = "新建对话"
        setTextColor(Color.WHITE)
        setAllCaps(false)
        includeFontPadding = false
        letterSpacing = 0f
        minimumWidth = 0
        minimumHeight = 0
        minWidth = 0
        minHeight = 0
        stateListAnimator = null
        typeface = AppTypography.face(context, 500)
        gravity = Gravity.CENTER
        setOnClickListener { onNewConversation() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            outlineAmbientShadowColor = 0xff568aff.toInt()
            outlineSpotShadowColor = 0xff2e69e8.toInt()
        }
    }

    val pinnedHeader = object : ViewGroup(context) {
        init { addView(search); addView(themeToggle) }
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            applyScale(w)
            size(search, 373f, 42f)
            size(themeToggle, 54f, 54f)
            setMeasuredDimension(w, headerTop() + unit(61f))
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            place(search, 16f, headerTop())
            place(themeToggle, 389f, headerTop() - unit(6f))
        }
    }

    init {
        clipChildren = false
        listOf(banner, initials, bannerTitle, bannerSubtitle, illustration,
            emptyTitle, emptySubtitle, buttonShadow, newConversation, history).forEach(::addView)
    }

    fun showRows(items: List<RecentChat>, next: (() -> Unit)?, open: (RecentChat) -> Unit, showEmpty: Boolean, action: String = "加载更多") {
        history.removeAllViews()
        val density = resources.displayMetrics.density
        fun dp(n: Int) = (n * density).roundToInt()
        for (item in items) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(48)
                setPadding(dp(13), dp(9), dp(13), dp(9))
                background = GradientDrawable().apply {
                    setColor(context.getColor(R.color.card_background))
                    cornerRadius = dp(10).toFloat()
                }
                addView(LinearLayout(context).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    isBaselineAligned = false
                    addView(label(item.title, ink, true).apply {
                        textSize = 13.5f
                        ellipsize = TextUtils.TruncateAt.END
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                    item.lastMessageAt?.let { at ->
                        val pattern = if (DateUtils.isToday(at)) "HH:mm" else "yyyy-MM-dd HH:mm"
                        addView(label(DateFormat.format(pattern, at).toString(), muted).apply {
                            textSize = 10.5f
                        }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) })
                    }
                    if (item.inProgress) addView(android.widget.ProgressBar(context, null, android.R.attr.progressBarStyleSmall).apply {
                        isIndeterminate = true
                        indeterminateTintList = ColorStateList.valueOf(if (dark) 0xff90b8ff.toInt() else 0xff2471dc.toInt())
                        contentDescription = "回复进行中"
                    }, LinearLayout.LayoutParams(dp(15), dp(15)).apply { marginStart = dp(8) })
                }, LinearLayout.LayoutParams(-1, -2))
                addView(label(item.subtitle, muted).apply {
                    textSize = 12f
                    ellipsize = TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3) })
                isFocusable = true
                setOnClickListener { open(item) }
            }
            history.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        }
        if (next != null) history.addView(label(action, ink).apply {
            textSize = 14f; gravity = Gravity.CENTER; minimumHeight = dp(44)
            setOnClickListener { next() }
        })
        val empty = showEmpty && items.isEmpty()
        listOf(illustration, emptyTitle, emptySubtitle, buttonShadow).forEach { it.visibility = if (empty) VISIBLE else GONE }
        requestLayout()
    }

    fun applyInsets(top: Int, bottom: Int) {
        if (topInset == top && bottomInset == bottom) return
        topInset = top
        bottomInset = bottom
        pinnedHeader.requestLayout()
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        applyScale(width)
        history.measure(MeasureSpec.makeMeasureSpec(unit(421f), MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED)
        val minimumHeight = max(unit(673f), unit(259f) + history.measuredHeight + unit(76f)) + bottomInset
        setMeasuredDimension(width, resolveSize(minimumHeight, heightMeasureSpec))
        size(banner, 424f, 170f)
        size(initials, 54f, 44f)
        size(bannerTitle, 168f, 44f)
        size(bannerSubtitle, 220f, 20f)
        size(illustration, 260f, 187f)
        size(emptyTitle, 385f, 29f)
        size(emptySubtitle, 385f, 23f)
        size(buttonShadow, 171f, 49f)
        size(newConversation, 138f, 36f)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val header = pinnedHeader.measuredHeight
        val hero = 0
        val art = max(unit(214f), ((height + header) * 0.378f).roundToInt() - header)
        place(banner, 16f, hero)
        place(initials, 44f, hero + unit(30f))
        place(bannerTitle, 96f, hero + unit(30f))
        place(bannerSubtitle, 44f, hero + unit(80f))
        center(illustration, art)
        center(emptyTitle, art + unit(195f))
        center(emptySubtitle, art + unit(229f))
        center(buttonShadow, art + unit(280f))
        center(newConversation, if (illustration.visibility == VISIBLE) art + unit(277f) else hero + unit(183f))
        place(history, 17f, hero + unit(232f))
    }

    private fun applyScale(width: Int) {
        scale = width.coerceAtLeast(1) / REFERENCE_WIDTH
        if (styledScale != scale) {
            styleControls()
            styledScale = scale
        }
    }

    private fun styleControls() {
        fun TextView.sizeOf(referenceSize: Float) = setTextSize(TypedValue.COMPLEX_UNIT_PX, referenceSize * scale)
        initials.sizeOf(37f)
        val initialsColors = if (dark) {
            intArrayOf(0xffc4d5ff.toInt(), 0xff8da0ff.toInt(), 0xff58b9ff.toInt())
        } else {
            intArrayOf(0xff8da0ff.toInt(), 0xff405bfa.toInt(), 0xff219bff.toInt())
        }
        initials.paint.shader = LinearGradient(
            0f, 7f * scale, 34f * scale, 35f * scale, initialsColors, null, Shader.TileMode.CLAMP,
        )
        bannerTitle.sizeOf(29f)
        bannerSubtitle.sizeOf(12.5f)
        emptyTitle.sizeOf(21f)
        emptySubtitle.sizeOf(15f)
        themeToggle.apply {
            val inset = unit(11f)
            setPadding(inset, inset, inset, inset)
            val artwork = if (dark) RecentConversationsArtwork.moon else RecentConversationsArtwork.sun
            setImageDrawable(icon(artwork, 32f))
        }
        search.apply {
            sizeOf(13f)
            background = GradientDrawable().apply {
                cornerRadius = 21f * scale
                setColor(if (dark) context.getColor(R.color.page_background) else 0xbbf9fcff.toInt())
                if (dark) setStroke(1, context.getColor(R.color.surface_outline))
            }
            setPaddingRelative(unit(14f), 0, unit(14f), 0)
            compoundDrawablePadding = unit(7f)
            setCompoundDrawablesRelative(icon(RecentConversationsArtwork.search, 20f), null, null, null)
        }
        newConversation.apply {
            sizeOf(15.5f)
            background = RippleDrawable(
                ColorStateList.valueOf(0x38ffffff),
                GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(0xff8095f9.toInt(), 0xff477bfc.toInt(), 0xff2471fc.toInt())).apply {
                    cornerRadius = 18f * scale
                },
                null,
            )
            setPaddingRelative(unit(25f), 0, unit(20f), 0)
            compoundDrawablePadding = unit(5f)
            setCompoundDrawablesRelative(icon(RecentConversationsArtwork.add, 16f), null, null, null)
            elevation = 5f * scale
        }
    }

    private fun icon(picture: Picture, size: Float) = object : PictureDrawable(picture) {
        override fun draw(canvas: Canvas) = canvas.drawPicture(picture, bounds)
    }.apply {
        setBounds(0, 0, unit(size), unit(size))
    }

    private fun headerTop() = max(unit(26f), topInset + unit(10f))
    private fun unit(value: Float) = (value * scale).roundToInt()

    private fun size(view: View, w: Float, h: Float) {
        view.measure(MeasureSpec.makeMeasureSpec(unit(w), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(unit(h), MeasureSpec.EXACTLY))
    }

    private fun center(view: View, y: Int) {
        val x = (width - view.measuredWidth) / 2
        view.layout(x, y, x + view.measuredWidth, y + view.measuredHeight)
    }

    private fun place(view: View, x: Float, y: Int) {
        val left = unit(x)
        view.layout(left, y, left + view.measuredWidth, y + view.measuredHeight)
    }

    private fun label(value: String, color: Int, bold: Boolean = false) = TextView(context).apply {
        text = value
        setTextColor(color)
        typeface = AppTypography.face(context, if (bold) 700 else 400)
        gravity = Gravity.CENTER_VERTICAL
        includeFontPadding = false
        isSingleLine = true
    }
}

private class ArtworkView(context: Context, private val artwork: Picture) : View(context) {
    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        val save = canvas.save()
        canvas.scale(width.toFloat() / artwork.width, height.toFloat() / artwork.height)
        canvas.drawPicture(artwork)
        canvas.restoreToCount(save)
    }
}
