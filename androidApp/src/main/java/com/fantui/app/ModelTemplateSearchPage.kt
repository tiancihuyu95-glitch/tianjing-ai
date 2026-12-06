package com.fantui.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.graphics.Insets
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged

internal class ModelTemplateSearchPage(
    context: Context,
    onBack: () -> Unit,
    onOpenTemplate: (ModelTemplate, View) -> Unit,
) : ProfileSubpageView(context) {
    private val cardBackground = context.getColor(R.color.card_background)
    private val secondaryInk = if (dark) 0xffc5c5c5.toInt() else 0xff52617c.toInt()
    private val typeInk = if (dark) 0xffb5d3ff.toInt() else 0xff2258a7.toInt()
    private val titleWeight = AppTypography.face(context, 700)
    private val bodyWeight = AppTypography.face(context, 450)
    private val typeWeight = AppTypography.face(context, 650)
    private var entries = emptyList<TemplateDirectory.SearchEntry>()
    private enum class LoadState { LOADING, READY, FAILED }
    private var loadState = LoadState.LOADING
    private var requestId = 0
    private val whitespace = Regex("\\s+")
    private val adapter = ResultsAdapter()
    private val searchField = AppCompatEditText(context).apply {
        hint = "搜索名称、类型或关键词"
        inputType = InputType.TYPE_CLASS_TEXT
        setSingleLine()
        imeOptions = EditorInfo.IME_ACTION_SEARCH
        textSize = 14f
        typeface = bodyWeight
        setTextColor(ink)
        setHintTextColor(secondaryInk)
        background = rounded(22, cardBackground)
        setPaddingRelative(dp(14), dp(9), dp(14), dp(9))
        setCompoundDrawablesRelativeWithIntrinsicBounds(ProfileIcon.SEARCH.drawable(secondaryInk, dp(17)), null, null, null)
        compoundDrawablePadding = dp(8)
        setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_SEARCH) return@setOnEditorActionListener false
            hideKeyboard()
            true
        }
    }
    private val results = ListView(context).apply {
        adapter = this@ModelTemplateSearchPage.adapter
        divider = ColorDrawable(Color.TRANSPARENT)
        dividerHeight = dp(9)
        selector = ColorDrawable(Color.TRANSPARENT)
        clipToPadding = false
        setPaddingRelative(dp(16), 0, dp(16), dp(14))
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        setOnItemClickListener { _, row, position, _ ->
            hideKeyboard()
            onOpenTemplate(this@ModelTemplateSearchPage.adapter.getItem(position), row)
        }
    }
    private val emptyMessage = textLabel("没有找到匹配的模板", 14f, secondaryInk, bodyWeight).apply {
        gravity = Gravity.CENTER
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        setOnClickListener { if (loadState == LoadState.FAILED) loadEntries() }
    }

    val query: String get() = searchField.text?.toString().orEmpty()

    init {
        addToolbar("搜索模板") {
            hideKeyboard()
            onBack()
        }
        addView(searchField, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(16)
            marginEnd = dp(16)
            topMargin = dp(6)
            bottomMargin = dp(12)
        })
        addView(results, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(emptyMessage, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        searchField.doAfterTextChanged { updateResults() }
        updateResults()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        loadEntries()
    }

    override fun onDetachedFromWindow() {
        requestId++
        super.onDetachedFromWindow()
    }

    private fun loadEntries() {
        val request = ++requestId
        if (entries.isEmpty()) {
            loadState = LoadState.LOADING
            updateResults()
        }
        fun display(snapshot: TemplateDirectory.Snapshot) {
            if (!isAttachedToWindow || request != requestId) return
            if (loadState == LoadState.READY && entries == snapshot.entries) return
            entries = snapshot.entries
            loadState = LoadState.READY
            updateResults()
        }
        TemplateDirectory.load(context, ::display) { result ->
            if (!isAttachedToWindow || request != requestId) return@load
            result.onSuccess(::display).onFailure {
                if (loadState != LoadState.READY) {
                    loadState = LoadState.FAILED
                    updateResults()
                }
            }
        }
    }

    fun restoreQuery(value: String) {
        searchField.setText(value)
        searchField.setSelection(searchField.length())
    }

    override fun applyInsets(insets: Insets) {
        super.applyInsets(Insets.of(insets.left, insets.top, insets.right, 0))
        results.setPaddingRelative(dp(16), 0, dp(16), insets.bottom + dp(14))
    }

    private fun updateResults() {
        val keywords = query.trim().split(whitespace).filter(String::isNotEmpty)
        val matches = entries.asSequence()
            .filter { entry -> keywords.all { entry.keywords.contains(it, ignoreCase = true) } }
            .map { it.template }
            .distinctBy(ModelTemplate::key)
            .toList()
        adapter.submit(matches)
        results.isVisible = matches.isNotEmpty()
        emptyMessage.text = when (loadState) {
            LoadState.LOADING -> "正在加载模板…"
            LoadState.FAILED -> "模板加载失败，点击重试"
            LoadState.READY -> if (entries.isEmpty()) "暂无上架模板" else "没有找到匹配的模板"
        }
        emptyMessage.isClickable = loadState == LoadState.FAILED
        emptyMessage.isFocusable = emptyMessage.isClickable
        emptyMessage.isVisible = matches.isEmpty()
        if (matches.isNotEmpty()) results.setSelection(0)
    }

    private fun hideKeyboard() {
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(searchField.windowToken, 0)
        searchField.clearFocus()
    }

    private inner class ResultsAdapter : BaseAdapter() {
        private var templates = emptyList<ModelTemplate>()

        fun submit(items: List<ModelTemplate>) {
            templates = items
            notifyDataSetChanged()
        }

        override fun getCount() = templates.size
        override fun getItem(position: Int) = templates[position]
        override fun getItemId(position: Int) = getItem(position).key.hashCode().toLong()
        override fun hasStableIds() = true

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
            ((convertView as? ResultRow) ?: ResultRow()).apply { bind(getItem(position)) }
    }

    private inner class ResultRow : LinearLayout(context) {
        private val artwork = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(8, pageSurface)
            clipToOutline = true
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        private val title = textLabel("", 14f, ink, titleWeight).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        private val description = textLabel("", 11.5f, secondaryInk, bodyWeight).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        private val type = textLabel("", 10f, typeInk, typeWeight).apply {
            maxLines = 1
            gravity = Gravity.CENTER
            setPaddingRelative(dp(7), dp(4), dp(7), dp(4))
            background = rounded(8, if (dark) 0xff293c57.toInt() else 0xffeaf2ff.toInt())
        }

        init {
            layoutParams = AbsListView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(10), dp(10), dp(10), dp(10))
            background = RippleDrawable(
                ColorStateList.valueOf(if (dark) 0x30ffffff else 0x194285f4),
                rounded(12, cardBackground), null,
            )
            addView(artwork, LayoutParams(dp(60), dp(60)))
            val summary = LinearLayout(context).apply {
                orientation = VERTICAL
                addView(title, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
                addView(description, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(4)
                })
            }
            addView(summary, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(10)
                marginEnd = dp(8)
            })
            addView(type, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.TOP
                topMargin = dp(2)
            })
        }

        fun bind(template: ModelTemplate) {
            com.bumptech.glide.Glide.with(artwork).load(template.artwork).into(artwork)
            title.text = template.title
            description.text = template.description
            type.text = template.format
        }
    }

    private fun textLabel(value: String, size: Float, color: Int, face: android.graphics.Typeface) =
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface = face
            includeFontPadding = false
        }

    private fun rounded(radius: Int, color: Int) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(color)
    }
}
