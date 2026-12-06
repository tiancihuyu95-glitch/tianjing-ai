package com.fantui.app

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.text.InputFilter
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.Insets
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.roundToInt

private const val AGENT_TOOLBAR_HEIGHT = 44
private const val AGENT_CATEGORIES_TOP = 550
private val creditSuffixes = listOf("", "K", "M", "B", "T", "P", "E")

internal class AgentHomePageView(
    context: Context,
    private val onRecent: () -> Unit,
    private val onProfile: () -> Unit,
    private val onRecharge: () -> Unit,
    private val onTutorial: () -> Unit,
    private val onOpenDirectory: (Boolean) -> Unit,
) : FrameLayout(context) {
    // The supplied artboard is 397 units wide. System bars sit outside these coordinates.
    private val scale = resources.configuration.screenWidthDp * resources.displayMetrics.density / 397f
    private fun u(n: Int) = (n * scale).roundToInt()
    private val dark = context.isDarkTheme
    private val paper = if (dark) 0xff151518.toInt() else Color.WHITE
    private val ink = if (dark) 0xfff5f4f7.toInt() else 0xff121313.toInt()
    private val secondary = if (dark) 0xffc4c3cb.toInt() else 0xff414141.toInt()
    private val neutral = if (dark) 0xff29292e.toInt() else 0xffeff0f0.toInt()
    private val line = if (dark) 0xff404046.toInt() else 0xffe6e6e6.toInt()
    private val brandBlue = context.getColor(R.color.brand_google_blue)

    private val toolbar = FrameLayout(context)
    private val sheet = FrameLayout(context)
    private val mascot = AgentBotView(context).apply { animateInViewport = false }
    private val mascotVisibleBounds = Rect()
    private val categories = LinearLayout(context)
    private val categoryScroll = HorizontalScrollView(context)
    private val walletButton = FrameLayout(context)
    private val balance = label("—", 12, Color.WHITE, true)
    private val avatar = image(R.drawable.agent_guest)
    private val modelName = label("自动选择模型", 13, ink)
    private val agentName = label("超级智能体", 15, ink, true)
    private val draft = EditText(context)
    private val sendButton = ImageView(context)
    private val modelMark = ImageView(context)
    private val catalogueAdapter = CatalogueAdapter()
    private val catalogue = RecyclerView(context)
    private val general = ModelTemplate(R.drawable.tab_courses_filled, "超级智能体", "", "", "")
    private var selected: ModelTemplate? = null
    private var snapshot: TemplateDirectory.Snapshot? = null
    private var group = TemplateDirectory.OVERVIEW
    private var rows = emptyList<ModelTemplate>()
    private var loading = false
    private var failed = false
    private var active = false
    private var launching = false
    private var lastOwner = AccountApi.profile(context).optString("userId")
    private var restoredId = ""
    private var restoredScroll = 0
    private var restoredOffset = 0

    init {
        setBackgroundColor(paper)
        isFocusableInTouchMode = true
        toolbar.setBackgroundColor(paper)
        buildToolbar()
        buildHeader()
        sheet.layoutParams = RecyclerView.LayoutParams(-1, u(AGENT_CATEGORIES_TOP + 57))
        val header = object : RecyclerView.Adapter<RowHolder>() {
            override fun getItemCount() = 1
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = RowHolder(sheet)
            override fun onBindViewHolder(holder: RowHolder, position: Int) = Unit
        }
        catalogue.apply {
            layoutManager = LinearLayoutManager(context)
            adapter = ConcatAdapter(header, catalogueAdapter)
            itemAnimator = null
            isVerticalScrollBarEnabled = true
            clipToPadding = false
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(view: RecyclerView, dx: Int, dy: Int) = updateMascotMotion()
            })
        }
        mascot.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateMascotMotion() }
        addView(catalogue, LayoutParams(-1,-1).apply { topMargin = u(AGENT_TOOLBAR_HEIGHT) })
        addView(toolbar, LayoutParams(-1,u(AGENT_TOOLBAR_HEIGHT)))
        renderModel()
        renderGroups()
    }

    private fun label(value: String, size: Int, color: Int, bold: Boolean = false) = TextView(context).apply {
        text = value
        includeFontPadding = false
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, size * scale)
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        gravity = Gravity.CENTER_VERTICAL
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

    private fun shape(fill: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = u(radius).toFloat()
        stroke?.let { setStroke(u(1).coerceAtLeast(1), it) }
    }

    private fun image(asset: Int, tint: Int? = null) = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        setImageResource(asset)
        if (tint != null) setColorFilter(tint)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun FrameLayout.place(view: View, x: Int, y: Int, w: Int, h: Int) {
        addView(view, LayoutParams(u(w), u(h), Gravity.TOP or Gravity.LEFT).apply {
            leftMargin = u(x)
            topMargin = u(y)
        })
    }

    private fun View.action(name: String, run: () -> Unit) {
        contentDescription = name
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        isFocusable = true
        setOnClickListener { run() }
    }

    private fun buildToolbar() = with(toolbar) {
        val menu = FrameLayout(context)
        place(menu, 4, 0, 42, AGENT_TOOLBAR_HEIGHT)
        menu.place(image(R.drawable.agent_menu, ink), 11, 12, 20, 20)
        menu.action("打开模型和会话侧栏") { openDirectory() }
        val nameButton = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(agentName, LinearLayout.LayoutParams(-2,-2))
            agentName.maxWidth = u(112)
            addView(ImageView(context).apply {
                setImageDrawable(ProfileIcon.CHEVRON_DOWN.drawable(secondary, u(12)))
            }, LinearLayout.LayoutParams(u(14),u(14)).apply { leftMargin = u(3) })
        }
        place(nameButton, 49, 0, 137, AGENT_TOOLBAR_HEIGHT)
        nameButton.action("打开智能体会话") { openDirectory(models = false) }

        val composeButton = FrameLayout(context)
        place(composeButton, 186, 0, 44, AGENT_TOOLBAR_HEIGHT)
        val compose = FrameLayout(context).apply { background = shape(neutral, 14, line) }
        composeButton.place(compose, 8, 8, 28, 28)
        compose.place(image(R.drawable.agent_compose, ink), 4, 4, 20, 20)
        composeButton.action("新建对话") { newConversation() }
        val wallet = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            background = shape(brandBlue, 13)
            addView(image(R.drawable.agent_bolt), LinearLayout.LayoutParams(u(14),u(16)))
            addView(balance)
            addView(View(context).apply { setBackgroundColor(0x66ffffff) },
                LinearLayout.LayoutParams(u(1),u(11)).apply { leftMargin = u(4); rightMargin = u(4) })
            addView(label("充值",12,Color.WHITE,true))
        }
        place(walletButton, 230, 0, 115, AGENT_TOOLBAR_HEIGHT)
        walletButton.place(wallet, 3, 9, 109, 26)
        walletButton.action("查看算力和充值", onRecharge)
        val profileButton = FrameLayout(context)
        place(profileButton, 345, 0, 44, AGENT_TOOLBAR_HEIGHT)
        profileButton.place(avatar, 8, 8, 28, 28)
        profileButton.action("我的账号", onProfile)
    }

    private fun buildHeader() = with(sheet) {
        place(mascot,154,54,88,89)
        place(label("今天想让 Agent 完成什么？", 23, ink, true).apply {
            gravity = Gravity.CENTER
        }, 16, 159, 355, 38)
        place(label("用一个 AI 会话，完成你的文案、图片、视频、音乐创作。", 14, secondary).apply {
            gravity = Gravity.CENTER
            maxLines = 2
            setLineSpacing(u(3).toFloat(), 1f)
        }, 31, 205, 335, 52)

        val model = FrameLayout(context).apply { background = shape(neutral, 10) }
        place(model,19,282,183,32)
        model.place(modelMark,6,7,19,18)
        model.place(modelName,28,0,132,32)
        model.place(ImageView(context).apply {
            setImageDrawable(ProfileIcon.CHEVRON_DOWN.drawable(secondary, u(12)))
        },163,10,12,12)
        model.action("查看模型目录") { openDirectory() }
        val network = chip("联网", R.drawable.agent_globe, false)
        place(network,208,282,62,32)
        network.action("联网搜索") { searchWeb() }
        val more = label("···",16,ink,true).apply { gravity = Gravity.CENTER; background = shape(neutral,10) }
        place(more,276,282,30,32)
        more.action("更多操作") {
            PopupMenu(context,more).apply {
                menu.add("最近对话").setOnMenuItemClickListener { onRecent(); true }
                menu.add("选择智能体").setOnMenuItemClickListener { pickAgent(); true }
                menu.add("查看教程").setOnMenuItemClickListener { onTutorial(); true }
            }.show()
        }
        val tutorial = chip("教程", R.drawable.agent_help, true)
        place(tutorial,314,282,61,32)
        tutorial.action("查看教程", onTutorial)
        buildComposer()
        shortcut(13,378,"应用","一句话做出能用的应用", R.drawable.agent_app) { browseCatalogue() }
        shortcut(203,378,"PPT","从主题到整套演示大纲", R.drawable.agent_ppt) {
            launchChat(general, "请帮我制作一份 PPT 大纲，主题是：")
        }
        shortcut(13,452,"画布","在画布上编排创作思路", R.drawable.agent_canvas) {
            launchChat(general, "请帮我规划一张创作画布，主题是：")
        }
        categoryScroll.isHorizontalScrollBarEnabled = false
        categoryScroll.clipToPadding = false
        categoryScroll.setPadding(u(13),0,u(13),0)
        categoryScroll.addView(categories)
        place(categoryScroll,0,AGENT_CATEGORIES_TOP,397,35)
    }

    private fun chip(title: String, asset: Int, outline: Boolean) = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        background = shape(if (outline) paper else neutral,10,if (outline) line else null)
        addView(image(asset, ink), LinearLayout.LayoutParams(u(19),u(20)))
        addView(label(title,13,ink))
    }

    private fun buildComposer() {
        val bar = FrameLayout(context).apply {
            background = shape(paper, 24, line)
            elevation = u(2).toFloat()
            if (android.os.Build.VERSION.SDK_INT >= 28) outlineSpotShadowColor = 0x22737373
        }
        sheet.place(bar,14,319,369,47)
        val attach = image(R.drawable.agent_clip,ink)
        bar.place(attach,7,5,36,36)
        attach.setPadding(u(6),u(5),u(6),u(5))
        attach.action("添加图片或视频") { openAttachments() }
        draft.apply {
            background = null
            setPadding(0,0,0,0)
            hint = "由一个想法或故事开始..."
            setTextColor(ink)
            setHintTextColor(if (dark) 0xffa5a5aa.toInt() else 0xff818181.toInt())
            includeFontPadding = false
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 15 * scale)
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_SEND
            filters = arrayOf(InputFilter.LengthFilter(16000))
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEND) { submitPrompt(); true } else false
            }
            doAfterTextChanged { updateSend() }
        }
        bar.place(draft,48,0,242,47)
        val plus = image(R.drawable.agent_plus, ink)
        bar.place(plus,288,3,39,40)
        plus.setPadding(u(8),u(10),u(8),u(10))
        plus.action("添加创作素材") { openAttachments() }
        bar.place(sendButton,327,0,41,47)
        sendButton.scaleType = ImageView.ScaleType.CENTER
        sendButton.setImageDrawable(StateListDrawable().apply {
            addState(intArrayOf(-android.R.attr.state_enabled), sendButtonFace(ready = false))
            addState(intArrayOf(), sendButtonFace(ready = true))
        })
        sendButton.action("发送") { submitPrompt() }
        updateSend()
    }

    private fun sendButtonFace(ready: Boolean): LayerDrawable {
        val rim = shape(paper, 16, if (ready) brandBlue else line).apply { setSize(u(31), u(31)) }
        val coreColor = when {
            ready && dark -> 0xffdae3ff.toInt()
            ready -> 0xffeaf0ff.toInt()
            dark -> 0xff50525a.toInt()
            else -> 0xff949595.toInt()
        }
        val core = shape(coreColor, 12)
        val whale = requireNotNull(context.getDrawable(R.drawable.agent_send_deepseek)).mutate().apply {
            if (!ready) setTint(0xffb2c2ff.toInt())
        }
        return LayerDrawable(arrayOf(rim, core, whale)).apply {
            paddingMode = LayerDrawable.PADDING_MODE_STACK
            setLayerSize(1, u(23), u(23))
            setLayerGravity(1, Gravity.CENTER)
            setLayerSize(2, u(17), u(13))
            setLayerGravity(2, Gravity.CENTER)
        }
    }

    private fun updateSend() {
        sendButton.isEnabled = draft.text.isNotBlank() && !launching
    }

    private fun shortcut(x: Int,y: Int,title: String,summary: String,asset: Int,run: () -> Unit) {
        val card = FrameLayout(context).apply { background = shape(paper,18,line) }
        sheet.place(card,x,y,180,64)
        val icon = FrameLayout(context).apply { background = shape(neutral,7) }
        card.place(icon,15,14,36,36)
        icon.place(image(asset,ink),5,5,26,26)
        card.place(label(title,14,ink,true),63,11,103,21)
        card.place(label(summary,12,secondary),63,32,100,19)
        card.action("$title，$summary", run)
    }

    fun applyInsets(bars: Insets) {
        setPadding(bars.left,bars.top,bars.right,0)
        catalogue.setPadding(0,0,0,bars.bottom + u(86))
    }

    fun syncIdentity() {
        val profile = AccountApi.profile(context)
        val owner = profile.optString("userId")
        if (lastOwner != owner) {
            draft.setText("")
            selected = null
            restoredId = ""
            renderModel()
        }
        lastOwner = owner
        mascot.applyLook(AgentBotLook.current(context))
        val credits = if (owner.isEmpty() || profile.isNull("availableCredits")) null else profile.optLong("availableCredits")
        balance.text = credits?.let(::compactCredits) ?: "—"
        walletButton.contentDescription = credits?.let { "可用算力 $it，充值" } ?: "查看算力和充值"
        val image = profile.optString("avatar")
        Glide.with(avatar).load(image.takeIf { it.isNotBlank() }?.let(AccountApi::imageUrl))
            .circleCrop().placeholder(R.drawable.agent_guest).fallback(R.drawable.agent_guest)
            .error(R.drawable.agent_guest).into(avatar)
    }

    fun setActive(value: Boolean) {
        if (active == value) return
        active = value
        updateMascotMotion()
        if (!value) return
        syncIdentity()
        if (lastOwner.isNotEmpty()) AccountApi.async({ AccountApi.refresh(context.applicationContext) }) {
            if (active && isAttachedToWindow) syncIdentity()
        }
        refresh()
    }

    private fun updateMascotMotion() {
        mascot.animateInViewport = active && mascot.getGlobalVisibleRect(mascotVisibleBounds)
    }

    fun showConversationOptions() {
        AgentMoreSheet(context,
            onSettings = { pickAgent("Agent 设置") },
            onLookChanged = mascot::applyLook,
        ).show()
    }

    private fun refresh() {
        if (loading) return
        loading = true
        failed = false
        if (snapshot == null) catalogueAdapter.notifyDataSetChanged()
        TemplateDirectory.load(context, ::showSnapshot) { result ->
            loading = false
            result.onSuccess(::showSnapshot)
            failed = result.isFailure
            if (snapshot == null && isAttachedToWindow) catalogueAdapter.notifyDataSetChanged()
        }
    }

    private fun showSnapshot(next: TemplateDirectory.Snapshot) {
        if (!isAttachedToWindow || snapshot === next) return
        snapshot = next
        val selection = restoredId.ifBlank { selected?.id.orEmpty() }
        selected = next.entries.firstOrNull { it.template.id == selection }?.template
        restoredId = ""
        if (next.sections.none { it.key == group }) group = TemplateDirectory.OVERVIEW
        renderModel()
        renderGroups()
        if (restoredScroll != 0 || restoredOffset != 0) {
            (catalogue.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(
                restoredScroll.coerceAtMost(rows.size), restoredOffset)
            restoredScroll = 0
            restoredOffset = 0
        }
    }

    private fun renderGroups() {
        categories.removeAllViews()
        val sections = snapshot?.sections ?: listOf(TemplateSection(TemplateDirectory.OVERVIEW,"推荐",emptyList()))
        for (section in sections) {
            val chosen = section.key == group
            val title = if (section.key == TemplateDirectory.OVERVIEW) "推荐" else section.title
            val button = label(title,13,if (chosen) Color.WHITE else secondary,chosen).apply {
                gravity = Gravity.CENTER
                setPadding(u(15),0,u(15),0)
                background = if (chosen) shape(brandBlue,20) else shape(paper,20,line)
                isSelected = chosen
                setOnClickListener {
                    group = section.key
                    renderGroups()
                }
            }
            categories.addView(button,LinearLayout.LayoutParams(-2,u(34)).apply { rightMargin = u(8) })
        }
        rows = sections.firstOrNull { it.key == group }?.templates.orEmpty()
        catalogueAdapter.notifyDataSetChanged()
    }

    private fun renderModel() {
        agentName.text = selected?.title ?: "超级智能体"
        val primary = selected?.models?.firstOrNull()
        modelName.text = primary?.name?.substringAfterLast('/') ?: "自动选择模型"
        if (isAttachedToWindow) Glide.with(modelMark).clear(modelMark)
        modelMark.clearColorFilter()
        when {
            primary != null && primary.iconUrl.isNotBlank() ->
                Glide.with(modelMark).load(AccountApi.imageUrl(primary.iconUrl)).into(modelMark)
            primary?.id?.contains("deepseek", ignoreCase = true) == true ->
                modelMark.setImageResource(R.drawable.agent_model)
            else -> {
                modelMark.setImageResource(R.drawable.tab_courses)
                modelMark.setColorFilter(brandBlue)
            }
        }
    }

    private fun compactCredits(value: Long): String {
        val amount = BigDecimal.valueOf(value)
        val magnitude = (amount.precision() - 1) / 3
        if (magnitude == 0) return value.toString()
        val short = amount.movePointLeft(3 * magnitude).setScale(2, RoundingMode.DOWN)
        return short.stripTrailingZeros().toPlainString() + creditSuffixes[magnitude]
    }

    private fun searchWeb() {
        val input = EditText(context).apply {
            setSingleLine(true)
            hint = "输入想查找的内容"
            setText(draft.text)
            setSelection(length())
        }
        val wrap = FrameLayout(context).apply {
            setPadding(u(24),u(10),u(24),0)
            addView(input)
        }
        val dialog = AlertDialog.Builder(context).setTitle("联网搜索")
            .setMessage("在浏览器中查资料，返回后可将需要的内容粘贴到对话。")
            .setView(wrap).setNegativeButton("取消", null).setPositiveButton("搜索",null).create()
        dialog.setOnShowListener {
            fun search() {
                val query = input.text.toString().trim()
                if (query.isEmpty()) { input.error = "请输入搜索内容"; return }
                try {
                    context.startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query))
                } catch (_: ActivityNotFoundException) {
                    val url = Uri.parse("https://cn.bing.com/search").buildUpon().appendQueryParameter("q",query).build()
                    try { context.startActivity(Intent(Intent.ACTION_VIEW,url)) }
                    catch (_: ActivityNotFoundException) {
                        Toast.makeText(context,"当前设备没有可用的浏览器",Toast.LENGTH_SHORT).show()
                        return
                    }
                }
                dialog.dismiss()
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { search() }
            input.imeOptions = EditorInfo.IME_ACTION_SEARCH
            input.setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEARCH) { search(); true } else false
            }
        }
        dialog.show()
    }

    private fun pickAgent(title: String = "选择智能体") {
        val options = listOf(general) + snapshot?.entries.orEmpty().map { it.template }
        val current = options.indexOfFirst { it.id == (selected ?: general).id }
        AlertDialog.Builder(context, R.style.AgentChoiceDialogTheme).setTitle(title)
            .setSingleChoiceItems(options.map { it.title }.toTypedArray(), current) { dialog, position ->
                selected = options[position].takeUnless { it === general }
                renderModel()
                dialog.dismiss()
            }.setNegativeButton("取消", null).show()
    }

    internal fun canStartDirectorySwipe(x: Int, y: Int): Boolean {
        val bounds = Rect()
        return !(categoryScroll.getGlobalVisibleRect(bounds) && bounds.contains(x, y)) &&
            !(draft.getGlobalVisibleRect(bounds) && bounds.contains(x, y))
    }

    internal val currentAgentTitle get() = (selected ?: general).title

    internal fun newConversation(projectId: String = "") = launchChat(selected ?: general, projectId = projectId)

    private fun openDirectory(models: Boolean = true) {
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
        onOpenDirectory(models)
    }

    private fun browseCatalogue() {
        group = TemplateDirectory.OVERVIEW
        renderGroups()
        (catalogue.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(0, -u(AGENT_CATEGORIES_TOP - 16))
    }

    private fun openAttachments() {
        launchChat(selected ?: general, draft.text.toString(), ModelTemplateChatActivity.EntryAction.ATTACH)
    }

    private fun submitPrompt() {
        if (draft.text.isBlank()) return
        launchChat(selected ?: general, draft.text.toString(), ModelTemplateChatActivity.EntryAction.SEND)
    }

    private fun launchChat(template: ModelTemplate, text: String = "", action: ModelTemplateChatActivity.EntryAction = ModelTemplateChatActivity.EntryAction.DRAFT, projectId: String = "") {
        if (launching || !LoginActivity.requireSession(context)) return
        launching = true
        updateSend()
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(windowToken,0)
        ModelTemplateChatActivity.launch(context, template, null, text, action, projectId) {
            launching = false
            if (action == ModelTemplateChatActivity.EntryAction.SEND && draft.text.toString() == text) draft.setText("")
            updateSend()
        }
    }

    fun saveState() = Bundle().apply {
        putString("owner", lastOwner)
        putString("group", group)
        putString("selected", selected?.id ?: restoredId)
        putString("draft", draft.text.toString())
        val manager = catalogue.layoutManager as LinearLayoutManager
        val pos = manager.findFirstVisibleItemPosition()
        if (pos >= 0) {
            putInt("position",pos)
            putInt("offset",manager.findViewByPosition(pos)?.top ?: 0)
        }
    }

    fun restoreState(saved: Bundle?) {
        if (saved == null || saved.getString("owner") != lastOwner) return
        group = saved.getString("group") ?: group
        restoredId = saved.getString("selected").orEmpty()
        draft.setText(saved.getString("draft").orEmpty())
        restoredScroll = saved.getInt("position")
        restoredOffset = saved.getInt("offset")
    }

    private class RowHolder(view: View) : RecyclerView.ViewHolder(view)
    private inner class CatalogueAdapter : RecyclerView.Adapter<RowHolder>() {
        override fun getItemCount() = rows.size.coerceAtLeast(1)
        override fun getItemViewType(position: Int) = if (rows.isEmpty()) 0 else 1
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowHolder {
            if (viewType == 1) return RowHolder(TemplateRow())
            return RowHolder(label("",14,secondary).apply {
                gravity = Gravity.CENTER
                layoutParams = RecyclerView.LayoutParams(-1,u(80))
            })
        }
        override fun onBindViewHolder(holder: RowHolder, position: Int) {
            if (rows.isNotEmpty()) {
                (holder.itemView as TemplateRow).bind(rows[position])
            } else with(holder.itemView as TextView) {
                text = when {
                    failed -> "智能体加载失败，点此重试"
                    loading && snapshot == null -> "正在加载智能体…"
                    else -> "这个分类还没有智能体"
                }
                setOnClickListener(if (failed) OnClickListener { refresh() } else null)
            }
        }
    }

    private inner class TemplateRow : FrameLayout(context) {
        private val box = FrameLayout(context).apply { background = shape(paper,18,line) }
        private val cover = ImageView(context).apply {
            background = shape(neutral,9)
            clipToOutline = true
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        private val name = label("",15,ink,true)
        private val summary = label("",13,secondary).apply {
            maxLines = 3
            gravity = Gravity.TOP
            setLineSpacing(u(3).toFloat(),1f)
        }
        private val use = label("使用",13,ink,true).apply {
            gravity = Gravity.CENTER
            background = shape(paper,16,line)
        }
        init {
            layoutParams = RecyclerView.LayoutParams(-1,u(124))
            place(box,13,0,369,116)
            box.place(cover,13,13,90,90)
            box.place(name,117,12,174,25)
            box.place(summary,117,43,235,65)
            box.place(use,302,13,54,28)
        }
        fun bind(item: ModelTemplate) {
            name.text = item.title
            summary.text = item.description
            Glide.with(cover).load(item.coverUrl.takeIf(String::isNotBlank)).centerCrop()
                .placeholder(R.drawable.agent_skill).fallback(R.drawable.agent_skill).error(R.drawable.agent_skill).into(cover)
            box.action(item.title) { launchChat(item) }
            use.action("使用${item.title}") { launchChat(item) }
        }
    }
}
