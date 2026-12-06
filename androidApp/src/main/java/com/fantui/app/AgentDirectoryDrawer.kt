package com.fantui.app

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

internal class AgentDirectoryDrawer(
    private val ctx: Context, private val startOnModels: Boolean, private val agentTitle: String,
    private val newConversation: (String) -> Unit, private val dismiss: () -> Unit, showMore: () -> Unit,
) : LinearLayout(ctx) {
    private fun dp(n: Int) = ctx.loginDp(n)
    private val dark = ctx.isDarkTheme
    private val paper = if (dark) 0xff1b1c20.toInt() else Color.WHITE
    private val ink = if (dark) 0xfff3f4f6.toInt() else 0xff191b20.toInt()
    private val muted = if (dark) 0xffafb3be.toInt() else 0xff666b71.toInt()
    private val track = if (dark) 0xff2c2e33.toInt() else 0xfff1f2f4.toInt()
    private val border = if (dark) 0xff42454d.toInt() else 0xffe6e8eb.toInt()
    private val blue = ctx.getColor(R.color.brand_google_blue)
    private val panes = FrameLayout(ctx)
    private val modelPane = LinearLayout(ctx).apply { orientation = VERTICAL }
    private val conversations by lazy {
        AgentConversationsPanel(ctx, agentTitle, { selectTab(true) }, showMore, newConversation, dismiss)
    }
    private val segments = LinearLayout(ctx)
    private val filters = LinearLayout(ctx)
    private val searchBar = LinearLayout(ctx)
    private val vendors = label("全部厂商", 12).apply { gravity = Gravity.CENTER }
    private val search = EditText(ctx)
    private val list = RecyclerView(ctx)
    private val empty = label("", 13, muted).apply { gravity = Gravity.CENTER }
    private val adapter = Rows()
    private val userToken = AccountApi.token(ctx)
    private var modelTab = true
    private var category = "全部"
    private var vendor: String? = null
    private var models = emptyList<AgentDirectoryModel>()
    private var filtered = emptyList<AgentDirectoryModel>()
    private var modelError = false
    private var modelsLoaded = false
    private var loadingModels = false
    private var used: Set<AgentModelKey>? = null
    private var usedLoading = false
    private var usedError = false
    private var modelQuery = ""
    private var bottomInset = 0

    private fun label(value: String, size: Int, color: Int = ink, bold: Boolean = false) = TextView(ctx).apply {
        text = value
        textSize = size.toFloat()
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        setTextColor(color)
        gravity = Gravity.CENTER_VERTICAL
        includeFontPadding = false
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }
    private fun rounded(color: Int, radius: Int, stroke: Boolean = false) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        if (stroke) setStroke(dp(1), border)
    }
    private fun icon(shape: ProfileIcon, size: Int, color: Int = muted) = ImageView(ctx).apply {
        setImageDrawable(shape.drawable(color, dp(size)))
        scaleType = ImageView.ScaleType.CENTER
    }
    private fun weight(height: Int = -1) = LinearLayout.LayoutParams(0, height, 1f)
    private fun spaced(width: Int, height: Int, start: Int = 0) =
        LinearLayout.LayoutParams(width, height).apply { marginStart = dp(start) }

    init {
        orientation = VERTICAL
        setBackgroundColor(paper)
        isClickable = true
        isFocusableInTouchMode = true
        ViewCompat.setAccessibilityPaneTitle(this, "模型和会话")
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            setPadding(bars.left, bars.top, 0, if (insets.isVisible(WindowInsetsCompat.Type.ime())) ime else 0)
            bottomInset = if (ime > bars.bottom) 0 else bars.bottom
            list.setPadding(dp(10), dp(3), dp(10), dp(12) + bottomInset)
            if (!modelTab) conversations.applyBottomInset(bottomInset)
            insets
        }
        buildHeader()
        panes.addView(modelPane, -1, -1)
        addView(panes, LinearLayout.LayoutParams(-1, 0, 1f))
        val content = FrameLayout(ctx)
        list.layoutManager = LinearLayoutManager(ctx)
        list.adapter = adapter
        list.itemAnimator = null
        list.setPadding(dp(10), dp(3), dp(10), dp(12))
        list.clipToPadding = false
        content.addView(list)
        content.addView(empty, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = dp(60) })
        modelPane.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ViewCompat.requestApplyInsets(this)
        selectTab(startOnModels)
    }

    private fun buildHeader() {
        val header = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), 0, dp(6), 0) }
        segments.apply {
            background = rounded(track, 30)
            setPadding(dp(3), dp(3), dp(3), dp(3))
            for ((index, title) in listOf("模型", "会话").withIndex()) {
                addView(label(title, 13, bold = true).apply {
                    gravity = Gravity.CENTER
                    setOnClickListener { if (!isSelected) selectTab(index == 0) }
                }, weight())
            }
        }
        header.addView(segments, weight(dp(32)))
        header.addView(icon(ProfileIcon.CLOSE, 18, ink).apply {
            contentDescription = "关闭侧栏"
            setOnClickListener { dismiss() }
        }, spaced(dp(40), dp(44), 4))
        addView(header, -1, dp(54))
        filters.apply {
            setPadding(dp(2), dp(2), dp(2), dp(2))
            background = rounded(track, 10)
            for (title in listOf("全部","聊天","图片","视频","音频","我的")) {
                addView(label(title, 12).apply {
                    gravity = Gravity.CENTER
                    setOnClickListener {
                        category = title
                        updateFilters()
                        if (title == "我的") loadUsed()
                        list.scrollToPosition(0)
                        render()
                    }
                }, weight())
            }
        }
        modelPane.addView(filters, LinearLayout.LayoutParams(-1, dp(30)).apply { leftMargin = dp(12); rightMargin = dp(12) })
        searchBar.apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(4), 0)
        }
        vendors.apply {
            setPadding(dp(5),0,dp(4),0)
            background = rounded(paper, 9, true)
            setCompoundDrawablesWithIntrinsicBounds(null,null,ProfileIcon.CHEVRON_DOWN.drawable(muted, dp(11)),null)
            setOnClickListener { pickVendor() }
        }
        searchBar.addView(vendors, dp(77), dp(34))
        val field = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(paper, 9, true)
            setPadding(dp(8), 0, dp(3), 0)
            addView(icon(ProfileIcon.SEARCH, 15), dp(18), -1)
        }
        search.apply {
            setSingleLine()
            textSize = 13f
            setTextColor(ink)
            setHintTextColor(muted)
            setPadding(dp(4), 0, 0, 0)
            background = null
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEARCH) {
                    ctx.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken,0)
                    true
                } else false
            }
            doAfterTextChanged {
                modelQuery = it.toString()
                list.scrollToPosition(0)
                render()
            }
        }
        field.addView(search, weight())
        searchBar.addView(field, weight(dp(34)).apply { marginStart = dp(6) })
        searchBar.addView(icon(ProfileIcon.INFO, 15).apply {
            contentDescription = "列表说明"
            setOnClickListener {
                AlertDialog.Builder(ctx).setTitle("模型目录")
                    .setMessage("模型百分比按近 7 天实际调用计算。「渠道」百分比按该服务商近 7 个自然日的目录检查计算。点开模型可看样本次数。「我的」显示当前账号用过的模型。")
                    .setPositiveButton("知道了", null).show()
            }
        }, dp(32), dp(38))
        modelPane.addView(searchBar, -1, dp(48))
        modelPane.addView(View(ctx).apply { setBackgroundColor(border) }, -1, 1)
    }

    private fun selectTab(modelsSelected: Boolean) {
        modelTab = modelsSelected
        setBackgroundColor(if (modelTab) paper else conversations.panelColor)
        ctx.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
        requestFocus()
        for (i in 0..1) {
            val chosen = (i == 0) == modelTab
            val tab = segments.getChildAt(i) as TextView
            tab.isSelected = chosen
            tab.background = if (chosen) rounded(paper, 24) else null
            tab.setTextColor(if (chosen) blue else muted)
        }
        modelPane.visibility = if (modelTab) VISIBLE else GONE
        if (!modelTab) {
            conversations.visibility = VISIBLE
            if (conversations.parent == null) panes.addView(conversations, -1, -1)
            else conversations.refresh()
            conversations.applyBottomInset(bottomInset)
            return
        }
        if (panes.childCount > 1) conversations.visibility = GONE
        if (!modelsLoaded && !loadingModels) loadModels()
        search.hint = "搜索模型 / 描述"
        updateFilters()
        render()
    }

    private fun updateFilters() {
        for (i in 0 until filters.childCount) {
            val chip = filters.getChildAt(i) as TextView
            val chosen = chip.text == category
            chip.isSelected = chosen
            chip.background = if (chosen) rounded(paper, 8) else null
            chip.setTextColor(if (chosen) blue else muted)
        }
        vendors.text = vendor ?: "全部厂商"
    }

    private fun pickVendor() {
        val names = listOf("全部厂商") + models.map { it.vendor }.distinct().sortedBy(String::lowercase)
        AlertDialog.Builder(ctx).setTitle("选择厂商").setSingleChoiceItems(names.toTypedArray(), names.indexOf(vendor ?: names.first())) { dialog, index ->
            vendor = names[index].takeUnless { index == 0 }
            updateFilters()
            list.scrollToPosition(0)
            render()
            dialog.dismiss()
        }.setNegativeButton("取消", null).show()
    }

    private fun loadModels() {
        if (loadingModels) return
        loadingModels = true
        modelError = false
        fun show(items: List<AgentDirectoryModel>) {
            models = items.sortedWith(compareByDescending<AgentDirectoryModel> { it.matchesCategory("聊天") }
                .thenByDescending { it.successRate }.thenBy { it.title.lowercase() }.thenBy { it.key.source })
            if (models.none { it.vendor == vendor }) vendor = null
            updateFilters()
            render()
        }
        AgentModelDirectory.load(ctx, { if (isAttachedToWindow) show(it) }) { result ->
            if (!isAttachedToWindow) return@load
            loadingModels = false
            modelsLoaded = result.isSuccess
            modelError = result.isFailure
            result.onSuccess(::show)
            render()
        }
    }

    private fun loadUsed() {
        if (usedLoading || used != null || userToken.isBlank() || userToken != AccountApi.token(ctx)) return
        usedLoading = true
        usedError = false
        AccountApi.async({ AccountApi.request(ctx, userToken, AppApi.usedModels, null)
            .getJSONArray("items").objects().map { AgentModelKey(it.getString("providerId"), it.getString("modelId")) }.toSet() }) { result ->
            if (!isAttachedToWindow || userToken != AccountApi.token(ctx)) return@async
            usedLoading = false
            usedError = result.isFailure
            used = result.getOrNull()
            render()
        }
    }

    private fun render() {
        val mine = category == "我的"
        val authenticated = userToken.isNotEmpty() && userToken == AccountApi.token(ctx)
        filtered = models.filter { m -> m.matchesCategory(category) && (vendor == null || m.vendor == vendor)
            && (!mine || (authenticated && used?.contains(m.key) == true)) && m.searchable.contains(modelQuery.trim(), true) }
        val hasRows = filtered.isNotEmpty()
        val message = when {
            mine && !authenticated -> "登录后查看用过的模型"
            modelError && models.isEmpty() -> "模型加载失败，点此重试"
            mine && usedError -> "使用记录加载失败，点此重试"
            loadingModels && !modelsLoaded || mine && usedLoading -> "正在加载…"
            mine && used.isNullOrEmpty() -> "还没有用过的模型"
            else -> "没有符合条件的模型"
        }
        empty.text = message
        empty.visibility = if (hasRows) View.GONE else View.VISIBLE
        empty.setOnClickListener {
            when {
                !authenticated && mine -> { dismiss(); LoginActivity.open(ctx) }
                modelError -> loadModels()
                usedError -> loadUsed()
            }
        }
        adapter.notifyDataSetChanged()
    }

    private fun details(model: AgentDirectoryModel) {
        val rates = buildList {
            add(model.successRate?.let { "模型调用成功率　${it}%（近 7 天共 ${model.modelCalls} 次）" } ?: "模型调用成功率　近 7 天暂无样本")
            model.channelRate?.let { add("渠道目录检查成功率　${it}%（近 7 个自然日共 ${model.channelChecks} 次）") }
        }.joinToString("\n")
        val text = listOf(model.summary, rates, model.key.id, "厂商　" + model.vendor, "来源　" + model.source,
            (listOf(model.typeLabel) + model.tags).filter(String::isNotBlank).joinToString(" · ")).filter(String::isNotBlank).distinct().joinToString("\n\n")
        AlertDialog.Builder(ctx).setTitle(model.title).setMessage(text).setPositiveButton("完成", null).show()
    }

    private inner class Rows : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = filtered.size
        override fun onCreateViewHolder(parent: ViewGroup, type: Int) = Holder()
        override fun onBindViewHolder(holder: Holder, position: Int) = with(holder) {
            val m = filtered[position]
            title.text = m.title
            subtitle.text = m.summary
            ModelArtwork.bind(mark, m.key.id, m.icon, dp(25), blue)
            val rate = m.successRate ?: m.channelRate
            indicator.text = when {
                m.successRate != null -> "● ${m.successRate}%"
                m.channelRate != null -> "渠道 ${m.channelRate}%"
                else -> "待统计"
            }
            indicator.setTextColor(when { rate == null -> muted; rate >= 95 -> if (dark) 0xff70c69b.toInt() else 0xff167848.toInt(); else -> muted })
            itemView.setOnClickListener { details(m) }
        }
    }

    private inner class Holder : RecyclerView.ViewHolder(LinearLayout(ctx)) {
        val mark = ImageView(ctx)
        val title = label("", 13, ink, true)
        val subtitle = label("", 11, muted)
        val indicator = label("", 10, muted)
        init {
            val row = itemView as LinearLayout
            row.layoutParams = RecyclerView.LayoutParams(-1, -2)
            row.minimumHeight = dp(65)
            row.setPadding(dp(3), dp(7), dp(2), dp(7))
            row.gravity = Gravity.CENTER_VERTICAL
            mark.scaleType = ImageView.ScaleType.FIT_CENTER
            mark.setPadding(dp(4),dp(4),dp(4),dp(4))
            mark.background = rounded(if (dark) track else paper, 9)
            mark.elevation = dp(1).toFloat()
            row.addView(mark, dp(32), dp(32))
            val column = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            row.addView(column, weight(-2).apply { marginStart = dp(10) })
            val top = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
            top.addView(title, weight(-2))
            top.addView(indicator, spaced(-2, -2, 4))
            column.addView(top, -1, -2)
            subtitle.maxLines = 2
            subtitle.textSize = 12f
            subtitle.setLineSpacing(dp(1).toFloat(),1f)
            column.addView(subtitle, LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(3) })
        }
    }
}
