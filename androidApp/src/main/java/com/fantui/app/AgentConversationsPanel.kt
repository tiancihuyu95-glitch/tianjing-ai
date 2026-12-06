package com.fantui.app

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputFilter
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

internal class AgentConversationsPanel(
    private val ctx: Context, agentTitle: String, showModels: () -> Unit, showMore: () -> Unit,
    private val newConversation: (String) -> Unit, private val dismiss: () -> Unit,
) : LinearLayout(ctx) {
    private fun dp(value: Int) = ctx.loginDp(value)
    private val dark = ctx.isDarkTheme
    val panelColor = if (dark) 0xff1b1c20.toInt() else 0xfff7f7f8.toInt()
    private val surface = if (dark) 0xff27282e.toInt() else 0xffefeff1.toInt()
    private val border = if (dark) 0xff404248.toInt() else 0xffdadce1.toInt()
    private val ink = if (dark) 0xfff4f5f7.toInt() else 0xff202124.toInt()
    private val muted = if (dark) 0xffadb1ba.toInt() else 0xff696d73.toInt()
    private val accent = ctx.getColor(R.color.brand_google_blue)
    private val token = AccountApi.token(ctx)
    private fun authenticated() = token.isNotBlank() && token == AccountApi.token(ctx)
    private fun active() = isAttachedToWindow && authenticated()
    private val search = EditText(ctx)
    private val list = RecyclerView(ctx)
    private val primary: TextView
    private var projects = emptyList<ChatProject>()
    private var selected: ChatProject? = null
    private var pickingFor: ChatProject? = null
    private var projectsExpanded = false
    private var projectFailure = false
    private var projectTicket = 0
    private var history = emptyList<RecentChat>()
    private var page = 0
    private var more = false
    private var loading = false
    private var failed = false
    private var generation = 0
    private var moving = false
    private var viewingArchive = false
    private var actionChatId: String? = null
    private val query get() = search.text.toString().trim()
    private val reload = Runnable { loadHistory() }
    private val onTasksChanged: () -> Unit = { if (isShown) render() }

    private enum class Kind { SECTION, PROJECT, CHAT, ACTION, STATUS }
    private data class Line(
        val title: String, val trailing: String = "", val kind: Kind,
        val busy: Boolean = false, val click: (() -> Unit)? = null, val hold: (() -> Unit)? = null,
        val actionRow: RecentChat? = null
    )

    private var rows = emptyList<Line>()
    private val adapter = Lines()

    private fun label(value: String, size: Int, color: Int = ink) = TextView(ctx).apply {
        text = value; textSize = size.toFloat(); setTextColor(color)
        includeFontPadding = false; gravity = Gravity.CENTER_VERTICAL
        maxLines = 1; ellipsize = TextUtils.TruncateAt.END
    }

    private fun rounded(color: Int, radius: Int, stroke: Boolean = false) =
        GradientDrawable().apply {
            setColor(color); cornerRadius = dp(radius).toFloat()
            if (stroke) setStroke(dp(1), border)
        }

    private fun LinearLayout.weight() = LayoutParams(0, -1, 1f)
    init {
        orientation = VERTICAL
        setBackgroundColor(panelColor)
        val header = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), 0, dp(4), 0)
        }
        val identity = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(AgentBotView(ctx), dp(24), dp(24))
            addView(label(agentTitle, 14).apply {
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(6), 0, dp(4), 0)
            }, weight())
            contentDescription = "$agentTitle，查看模型目录"
            setOnClickListener { showModels() }
        }
        header.addView(identity, header.weight())
        header.addView(ImageButton(ctx).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setImageDrawable(ProfileIcon.MORE.drawable(muted, dp(20)))
            contentDescription = "会话选项"
            setOnClickListener { showMore() }
        }, dp(46), -1)
        addView(header, -1, dp(47))
        val field = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL; background = rounded(surface, 10, true); setPadding(
            dp(10),
            0,
            dp(6),
            0
        )
            addView(ImageView(ctx).apply {
                setImageDrawable(
                    ProfileIcon.SEARCH.drawable(
                        muted,
                        dp(15)
                    )
                )
            }, dp(18), dp(18))
        }
        search.apply {
            hint = "搜索会话"; setSingleLine(); textSize = 14f; background =
            null; setTextColor(ink); setHintTextColor(muted)
            setPadding(dp(5), 0, 0, 0); imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEARCH) hideKeyboard()
                action == EditorInfo.IME_ACTION_SEARCH
            }
            doAfterTextChanged {
                resetHistory(); this@AgentConversationsPanel.postDelayed(
                reload,
                240
            )
            }
        }
        field.addView(search, field.weight())
        addView(field, LayoutParams(-1, dp(38)).apply { setMargins(dp(14), dp(5), dp(14), dp(6)) })
        primary = label("新建会话", 13, accent).apply {
            setPadding(dp(17), 0, dp(12), 0)
            setOnClickListener {
                val target = pickingFor
                if (viewingArchive) scope(null)
                else if (target != null) scope(target)
                else {
                    dismiss(); newConversation(selected?.id.orEmpty())
                }
            }
        }
        addView(primary, -1, dp(43))
        list.layoutManager = LinearLayoutManager(ctx)
        list.adapter = adapter
        list.clipToPadding = false; list.itemAnimator = null
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0 && more && !failed && (rv.layoutManager as LinearLayoutManager).findLastVisibleItemPosition() >= rows.size - 4) loadHistory()
            }
        })
        addView(list, LayoutParams(-1, 0, 1f))
    }

    fun applyBottomInset(inset: Int) = list.setPadding(dp(12), 0, dp(12), dp(10) + inset)
    private fun hideKeyboard() =
        ctx.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow(); ChatReplyTasks.observe(onTasksChanged); refresh()
    }

    override fun onDetachedFromWindow() {
        generation++; projectTicket++; removeCallbacks(reload); ChatReplyTasks.removeObserver(
            onTasksChanged
        )
        super.onDetachedFromWindow()
    }

    fun refresh() {
        loadProjects()
        if (page == 0) loadHistory()
        render()
    }

    private fun loadProjects() {
        if (!active()) return
        val ticket = ++projectTicket
        AccountApi.async({ ChatRepository.projects(ctx, token) }) { result ->
            if (!active() || ticket != projectTicket) return@async
            projectFailure = result.isFailure
            result.onSuccess { projects = it }
            render()
        }
    }

    private fun resetHistory() {
        generation++; removeCallbacks(reload)
        history = emptyList(); more = false; loading = false; page = 0; failed = false
        list.scrollToPosition(0); render()
    }

    private fun loadHistory() {
        if (!active() || loading) return
        val ticket = generation
        val next = page + 1
        val term = query
        val projectId = selected?.id.orEmpty()
        val archived = viewingArchive
        failed = false; loading = true
        AccountApi.async({ ChatRepository.recent(ctx, token, term, next, projectId, archived) }) { result ->
            if (!active() || ticket != generation) return@async
            loading = false; failed = result.isFailure
            result.onSuccess { (items, hasMore) ->
                history = (history + items).distinctBy { it.id }; more = hasMore; page = next
            }
            render()
        }
    }

    private fun scope(project: ChatProject?, picking: ChatProject? = null, archive: Boolean = false) {
        viewingArchive = archive; actionChatId = null
        selected = project; pickingFor = picking
        hideKeyboard()
        if (search.length() > 0) search.setText("")
        resetHistory(); loadHistory()
    }

    private fun requireAccount(): Boolean {
        if (authenticated()) return true
        dismiss(); LoginActivity.requireSession(ctx); return false
    }

    private fun createProject(chat: RecentChat? = null) {
        if (!requireAccount()) return
        val input = EditText(ctx).apply {
            setSingleLine(); hint = "项目名称"; filters = arrayOf(InputFilter.LengthFilter(40))
        }
        val wrap = FrameLayout(ctx).apply { setPadding(dp(20), 0, dp(20), 0); addView(input) }
        val dialog = AlertDialog.Builder(ctx).setTitle("新建项目").setView(wrap)
            .setNegativeButton("取消", null).setPositiveButton("创建", null).create()
        dialog.setOnShowListener {
            val button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            button.setOnClickListener {
                val name = input.text.toString().trim()
                if (name.isEmpty()) {
                    input.error = "请输入项目名称"; return@setOnClickListener
                }
                button.isEnabled = false
                AccountApi.async({ ChatRepository.createProject(ctx, token, name) }) { result ->
                    if (!active()) {
                        dialog.dismiss(); return@async
                    }
                    button.isEnabled = true
                    result.onSuccess { project ->
                        projects = listOf(project) + projects.filterNot { it.id == project.id }
                        if (dialog.isShowing) {
                            dialog.dismiss()
                            if (chat == null) scope(project) else move(chat, project)
                        }
                        loadProjects()
                    }.onFailure {
                        if (dialog.isShowing) input.error = it.message ?: "创建失败，请重试"
                    }
                }
            }
        }
        dialog.show()
    }

    private fun move(row: RecentChat, project: ChatProject?) {
        if (moving || !active()) return
        moving = true
        AccountApi.async({
            ChatRepository.moveToProject(
                ctx,
                token,
                row.id,
                project?.id.orEmpty()
            )
        }) { result ->
            if (!active()) return@async
            moving = false
            result.onSuccess {
                ChatReplyTasks.updateActiveRow(token, row.id) { it.copy(projectId = project?.id.orEmpty()) }
                scope(pickingFor ?: selected, archive = viewingArchive); loadProjects()
                Toast.makeText(
                    ctx,
                    if (project == null) "已移出项目" else "已加入「${project.name}」",
                    Toast.LENGTH_SHORT
                ).show()
            }.onFailure {
                Toast.makeText(
                    ctx,
                    it.message ?: "移动失败，请重试",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun chooseProject(row: RecentChat) {
        val choices = projects.filter { it.id != row.projectId }
        val actions = choices.map { it.name }.toMutableList()
        if (row.projectId.isNotBlank()) actions.add("移出项目")
        if (actions.isEmpty()) {
            createProject(row); return
        }
        AlertDialog.Builder(ctx).setTitle("移动会话")
            .setItems(actions.toTypedArray()) { _, i -> move(row, choices.getOrNull(i)) }
            .setNegativeButton("取消", null).show()
    }

    private fun rename(chat: RecentChat) {
        val input = EditText(ctx).apply {
            setSingleLine()
            filters = arrayOf(InputFilter.LengthFilter(80))
            setText(chat.title)
            selectAll()
            hint = "会话名称"
        }
        val wrap = FrameLayout(ctx).apply { setPadding(dp(20), 0, dp(20), 0); addView(input) }
        val dialog = AlertDialog.Builder(ctx).setTitle("重命名会话").setView(wrap)
            .setNegativeButton("取消", null).setPositiveButton("保存", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val title = input.text.toString().trim()
                if (title.isEmpty()) input.error = "请输入会话名称"
                else update(chat, title = title, done = dialog::dismiss)
            }
        }
        dialog.show()
    }

    private fun update(chat: RecentChat, title: String? = null, pinned: Boolean? = null,
                       archived: Boolean? = null, done: () -> Unit = {}) {
        if (moving || !active()) return
        moving = true
        AccountApi.async({ ChatRepository.updatePreferences(ctx, token, chat.id, title, pinned, archived) }) { result ->
            moving = false
            if (!active()) return@async
            result.onSuccess {
                ChatReplyTasks.updateActiveRow(token, chat.id) { row ->
                    row.copy(title = title ?: row.title, pinned = pinned ?: row.pinned, archived = archived ?: row.archived)
                }
                done()
                actionChatId = if (archived == null) chat.id else null
                resetHistory()
                loadHistory()
                if (archived != null) {
                    loadProjects()
                    Toast.makeText(ctx, if (archived) "已归档，可在已归档会话中恢复" else "已恢复会话", Toast.LENGTH_SHORT).show()
                }
            }.onFailure { Toast.makeText(ctx, it.message ?: "保存失败，请重试", Toast.LENGTH_SHORT).show() }
        }
    }

    private fun render() {
        val project = selected
        val target = pickingFor
        primary.text = when { viewingArchive -> "返回全部会话"; target != null -> "返回「${target.name}」"; else -> "新建会话" }
        primary.setCompoundDrawablesWithIntrinsicBounds(
            (if (target == null && !viewingArchive) ProfileIcon.ADD else ProfileIcon.BACK).drawable(
                accent,
                dp(15)
            ), null, null, null
        )
        primary.compoundDrawablePadding = dp(5)
        val items = if (authenticated()) ChatReplyTasks.rows(token, query, history, viewingArchive).filter {
            it.archived == viewingArchive && (project == null || it.projectId == project.id)
        } else emptyList()
        val persisted = history.mapTo(hashSetOf()) { it.id }
        val selectedId = actionChatId?.takeIf { id -> items.any { it.id == id } }
            ?: items.firstOrNull { it.id in persisted }?.id
        rows = buildList {
            if (viewingArchive) add(Line("已归档会话", kind = Kind.SECTION))
            else if (target != null) add(Line("选择要加入「${target.name}」的会话", kind = Kind.SECTION))
            else if (project != null) {
                add(Line("全部会话", "返回", Kind.ACTION, click = { scope(null) }))
                add(
                    Line(
                        project.name,
                        "＋ 添加已有会话",
                        Kind.SECTION,
                        click = { scope(null, project) })
                )
            } else if (query.isEmpty()) {
                add(Line("项目", "＋", Kind.SECTION, click = { createProject() }))
                val shown = if (projectsExpanded) projects else projects.take(3)
                shown.forEach { p ->
                    add(
                        Line(
                            p.name,
                            p.count.toString(),
                            Kind.PROJECT,
                            click = { scope(p) })
                    )
                }
                if (projects.size > 3) add(
                    Line(
                        if (projectsExpanded) "收起项目" else "查看全部项目（${projects.size}）",
                        kind = Kind.ACTION,
                        click = { projectsExpanded = !projectsExpanded; render() })
                )
                if (projectFailure) add(
                    Line(
                        "项目加载失败，点此重试",
                        kind = Kind.STATUS,
                        click = ::loadProjects
                    )
                )
            }
            if (authenticated() && !viewingArchive && project == null && target == null && query.isEmpty())
                add(Line("已归档会话", "›", Kind.ACTION, click = { scope(null, archive = true) }))
            val midnight = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(
                Calendar.SECOND,
                0
            ); set(Calendar.MILLISECOND, 0)
            }
            val today = midnight.timeInMillis
            midnight.add(Calendar.DATE, -1);
            val yesterday = midnight.timeInMillis
            midnight.add(Calendar.DATE, -5);
            val week = midnight.timeInMillis
            val clock = android.text.format.DateFormat.getTimeFormat(ctx)
            val date = SimpleDateFormat("yyyy/M/d", Locale.CHINA)
            var previous = ""
            items.forEach { row ->
                val stamp = row.lastMessageAt
                val group = when {
                    row.pinned -> "置顶"; stamp == null -> "更早"; stamp >= today -> "今天"; stamp >= yesterday -> "昨天"; stamp >= week -> "近七天"; else -> "更早"
                }
                if (group != previous) {
                    add(Line(group, kind = Kind.SECTION)); previous = group
                }
                val time =
                    stamp?.let { (if (it >= today) clock else date).format(Date(it)) }.orEmpty()
                add(Line(row.title, time, Kind.CHAT, row.inProgress, click = {
                    if (target != null) move(row, target)
                    else if (requireAccount()) {
                        dismiss(); openRecentConversation(ctx, row)
                    }
                }, hold = if (target == null && row.id in persisted) ({
                    actionChatId = row.id
                    render()
                }) else null, actionRow = row.takeIf { target == null && row.id == selectedId && row.id in persisted }))
            }
            when {
                !authenticated() -> add(
                    Line(
                        "登录后查看最近会话",
                        kind = Kind.STATUS,
                        click = { requireAccount() })
                )

                failed -> add(
                    Line(
                        "会话加载失败，点此重试",
                        kind = Kind.STATUS,
                        click = ::loadHistory
                    )
                )

                items.isEmpty() -> add(
                    Line(
                        when {
                            page == 0 -> "正在加载会话…"; query.isNotEmpty() -> "没有找到相关会话"; viewingArchive -> "暂无已归档会话"; project != null -> "此项目暂无会话"; else -> "暂无会话"
                        }, kind = Kind.STATUS
                    )
                )
            }
        }
        adapter.notifyDataSetChanged()
    }

    private inner class Lines : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = rows.size
        override fun onCreateViewHolder(parent: ViewGroup, type: Int) = Holder()
        override fun onBindViewHolder(h: Holder, position: Int) = with(h) {
            val line = rows[position]
            title.text = line.title; end.text = line.trailing
            val section = line.kind == Kind.SECTION
            title.textSize = if (section || line.kind == Kind.STATUS) 12f else 13f
            title.setTextColor(
                when (line.kind) {
                    Kind.SECTION, Kind.STATUS -> muted; Kind.ACTION -> accent; else -> ink
                }
            )
            title.typeface = if (section) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            title.setCompoundDrawablesWithIntrinsicBounds(
                if (line.kind == Kind.PROJECT) ProfileIcon.LAYERS.drawable(
                    muted,
                    dp(14)
                ) else null, null, null, null
            )
            title.compoundDrawablePadding = dp(6)
            end.textSize = if (line.trailing == "＋") 18f else 11f
            val chat = line.actionRow
            row.background = if (chat != null) rounded(if (dark) 0xff35363c.toInt() else 0xffe4e5e7.toInt(), 10) else null
            title.typeface = if (section || chat != null) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            actions.removeAllViews()
            actions.visibility = if (chat != null) VISIBLE else GONE
            end.visibility = if (chat == null) VISIBLE else GONE
            end.setOnClickListener(line.hold?.let { select -> View.OnClickListener { select() } })
            end.isClickable = line.hold != null
            end.contentDescription = if (line.hold == null) null else "${line.trailing}，会话操作"
            if (chat != null) {
                button("移入项目", ProfileIcon.PROJECT_NOTE) { chooseProject(chat) }
                button(if (chat.pinned) "取消置顶" else "置顶会话", ProfileIcon.PIN, chat.pinned) { update(chat, pinned = !chat.pinned) }
                button("重命名会话", ProfileIcon.PENCIL) { rename(chat) }
                if (viewingArchive) button("恢复会话", ProfileIcon.RESTORE) { update(chat, archived = false) }
                else button("归档会话", ProfileIcon.ARCHIVE) { update(chat, archived = true) }
            }
            busy.visibility = if (line.busy) VISIBLE else GONE
            row.contentDescription = if (section && line.trailing == "＋") "项目，新建项目" else null
            row.setOnClickListener(line.click?.let { action -> View.OnClickListener { action() } })
            row.isClickable = line.click != null
            row.setOnLongClickListener(line.hold?.let { action -> View.OnLongClickListener { action(); true } })
            row.isLongClickable = line.hold != null
        }
    }

    private inner class Holder(val row: LinearLayout = LinearLayout(ctx)) :
        RecyclerView.ViewHolder(row) {
        val title = label("", 13)
        val end = label("", 11, muted).apply { minWidth = dp(36); gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        val actions = LinearLayout(ctx)
        fun button(name: String, symbol: ProfileIcon, selected: Boolean = false, click: () -> Unit) {
            actions.addView(ImageButton(ctx).apply {
                setBackgroundColor(Color.TRANSPARENT)
                setPadding(0, 0, 0, 0)
                scaleType = ImageView.ScaleType.CENTER
                setImageDrawable(symbol.drawable(if (selected) accent else ink, dp(15)))
                contentDescription = name
                isSelected = selected
                setOnClickListener { click() }
            }, dp(30), -1)
        }
        val busy = ProgressBar(
            ctx,
            null,
            android.R.attr.progressBarStyleSmall
        ).apply { contentDescription = "回复进行中" }

        init {
            row.gravity = Gravity.CENTER_VERTICAL; row.setPadding(dp(6), 0, dp(4), 0)
            row.layoutParams = RecyclerView.LayoutParams(-1, dp(39))
            row.addView(title, row.weight())
            row.addView(busy, LayoutParams(dp(13), dp(13)).apply { marginStart = dp(4) })
            row.addView(end, LayoutParams(-2, -1).apply { marginStart = dp(6) })
            row.addView(actions, LayoutParams(-2, -1))
        }
    }
}
