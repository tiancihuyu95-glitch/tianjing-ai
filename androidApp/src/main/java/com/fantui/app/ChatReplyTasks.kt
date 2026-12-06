package com.fantui.app

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModel
import com.fantui.app.ModelTemplateChatActivity.ChatState
import kotlin.math.roundToInt

/** The screen owns its draft. An in-flight turn also owns the session, until its reply is saved. */
internal class ChatScreenState : ViewModel() {
    private var session: ChatState? = null

    fun bind(id: String, owner: String, create: () -> ChatState): ChatState {
        session?.let { return it }
        return (ChatReplyTasks.find(owner, id) ?: create()).also {
            it.screens++
            session = it
        }
    }

    override fun onCleared() {
        session?.let { it.screens--; it.releaseIfUnused() }
    }
}

internal object ChatReplyTasks {
    private data class Turn(val session: ChatState, val template: ModelTemplate, val row: RecentChat)
    private data class Notice(val owner: String, val template: ModelTemplate, val row: RecentChat, val success: Boolean)

    // Only the main thread mutates these maps, including all network completion callbacks.
    private val active = linkedMapOf<Pair<String, String>, Turn>()
    private val unsent = linkedMapOf<Pair<String, String>, Turn>()
    private val listeners = mutableSetOf<() -> Unit>()
    private val notices = ArrayDeque<Notice>()
    private val main = Handler(Looper.getMainLooper())
    private var host: Activity? = null
    private var banner: View? = null
    private val dismiss = Runnable { clearBanner(); present() }

    private fun turn(owner: String, id: String) = active[owner to id] ?: unsent[owner to id]
    fun find(owner: String, id: String) = turn(owner, id)?.session
    fun template(owner: String, id: String) = turn(owner, id)?.template

    val count get() = active.size

    fun observe(listener: () -> Unit) { listeners.add(listener) }
    fun removeObserver(listener: () -> Unit) { listeners.remove(listener) }

    fun begin(session: ChatState, template: ModelTemplate) {
        val key = session.owner to session.id
        if (active.containsKey(key)) return
        unsent.remove(key)
        val user = session.messages.lastOrNull { it.outgoing } ?: return
        val excerpt = user.text.ifBlank { user.attachment?.name.orEmpty() }
        val first = session.messages.firstOrNull { it.outgoing }
        val title = session.conversationTitle.ifBlank {
            first?.text.orEmpty().ifBlank { first?.attachment?.name.orEmpty() }.take(60).ifBlank { template.title }
        }
        val subtitle = excerpt.takeIf { it.isNotBlank() && it != title } ?: template.title
        val row = RecentChat(session.id, title, subtitle, excerpt, true,
            System.currentTimeMillis(), template.title, template.id, template.videoReverseId, inProgress = true, projectId = session.projectId)
        active[key] = Turn(session, template, row)
        changed()
    }

    fun awaitingReply(session: ChatState, message: String) {
        active[session.owner to session.id]?.let {
            ChatReceiptJob.remember(KRApplication.application, session.owner, it.row, message)
        }
    }

    fun end(session: ChatState, success: Boolean) {
        val key = session.owner to session.id
        val turn = active[key]?.takeIf { it.session === session } ?: return
        active.remove(key)
        val failedUpload = !success && session.messages.lastOrNull()?.delivery?.value?.failed == true
        if (failedUpload) {
            unsent[key] = turn.copy(row = turn.row.copy(inProgress = false, subtitle = "发送失败，点击重试"))
            while (unsent.size > 8) {
                val old = unsent.remove(unsent.keys.first())
                old?.session?.releaseIfUnused()
            }
        }
        changed()
        val app = KRApplication.application
        if (success || failedUpload || session.hasAcceptedMessage)
            announce(session.owner, turn.template, turn.row, success)
        ChatReceiptJob.forget(app, session.id)
    }

    fun announce(owner: String, template: ModelTemplate, row: RecentChat, success: Boolean, recovering: Boolean = false): Boolean {
        val app = KRApplication.application
        if (owner != AccountApi.token(app) || AccountRestriction.current() != null) return true
        val away = host == null || host?.isFinishing == true ||
            !app.getSystemService(android.os.PowerManager::class.java).isInteractive ||
            app.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked
        if (!away && viewing(row.id)) return true
        if (success && away && ChatReplyNotifications.complete(app, owner, template, row)) return true
        if (away && recovering) return false
        notices.addLast(Notice(owner, template, row, success))
        present()
        return true
    }

    fun updateActiveRow(owner: String, id: String, transform: (RecentChat) -> RecentChat) {
        val key = owner to id
        for (tasks in listOf(active, unsent)) {
            tasks[key]?.let { tasks[key] = it.copy(row = transform(it.row)) }
        }
    }

    fun rows(owner: String, query: String, saved: List<RecentChat>, archived: Boolean = false): List<RecentChat> {
        val local = (active.values + unsent.values).filter { it.session.owner == owner }
        if (local.isEmpty()) return saved
        val byId = local.associateBy { it.row.id }
        val merged = saved.map { row ->
            val turn = byId[row.id] ?: return@map row
            row.copy(inProgress = turn.row.inProgress,
                subtitle = if (turn.row.inProgress) row.subtitle else turn.row.subtitle,
                lastMessageAt = maxOf(row.lastMessageAt ?: 0L, turn.row.lastMessageAt ?: 0L))
        }
        val listed = saved.mapTo(hashSetOf()) { it.id }
        val extra = local.map { it.row }.filter { it.archived == archived && it.id !in listed && (query.isEmpty() ||
            listOf(it.title, it.templateTitle, it.subtitle).any { text -> text.contains(query, ignoreCase = true) }) }
        return (merged + extra).sortedWith(compareByDescending<RecentChat> { it.pinned }.thenByDescending { it.lastMessageAt })
    }

    fun resumed(activity: Activity) {
        host = activity
        if (active.isNotEmpty()) ChatTransferService.sync(activity.applicationContext, active.size)
        // onResume precedes the first layout; attach to the ready content of the same activity.
        activity.window.decorView.post { if (host === activity) present() }
    }

    fun paused(activity: Activity) {
        if (host !== activity) return
        clearBanner()
        host = null
    }

    fun signedOut(owner: String) {
        val obsolete = (active.values + unsent.values).filter { it.session.owner == owner }
        active.keys.removeAll { it.first == owner }
        unsent.keys.removeAll { it.first == owner }
        obsolete.forEach { it.session.dispose() }
        ChatReceiptJob.signedOut(KRApplication.application, owner)
        ChatMembershipCheck.forget(owner)
        ChatReplyNotifications.clear(KRApplication.application, owner)
        notices.removeAll { it.owner == owner }
        if (banner?.tag == owner) clearBanner()
        changed()
    }

    private fun viewing(id: String) = (host as? ModelTemplateChatActivity)?.let {
        !it.isFinishing && it.visibleConversation == id
    } == true

    private fun changed() {
        ChatMembershipCheck.tasksChanged()
        ChatTransferService.sync(KRApplication.application, active.size)
        listeners.toList().forEach { it() }
    }

    private fun clearBanner() {
        main.removeCallbacks(dismiss)
        banner?.let { (it.parent as? FrameLayout)?.removeView(it) }
        banner = null
    }

    private fun present() {
        val activity = host ?: return
        if (activity.isFinishing || activity.isDestroyed || activity is LaunchActivity ||
            activity is AccountBanActivity || AccountRestriction.current() != null || banner != null) return
        val root = activity.findViewById<FrameLayout>(android.R.id.content) ?: return
        val owner = AccountApi.token(activity)
        while (notices.isNotEmpty()) {
            val item = notices.removeFirst()
            if (item.owner != owner || viewing(item.row.id)) continue
            fun dp(n: Int) = (n * activity.resources.displayMetrics.density).roundToInt()
            val panel = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(50)
                setPadding(dp(16), dp(8), dp(16), dp(8))
                background = GradientDrawable().apply {
                    setColor(activity.getColor(R.color.card_background))
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), activity.getColor(R.color.surface_outline))
                }
                elevation = dp(6).toFloat()
                val message = if (item.success) "回复已完成" else "消息处理失败"
                addView(TextView(activity).apply {
                    text = "${item.row.title} · $message"
                    setTextColor(if (activity.isDarkTheme) Color.WHITE else 0xff202735.toInt())
                    textSize = 14f
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(TextView(activity).apply {
                    text = "查看"
                    textSize = 14f
                    setTextColor(if (activity.isDarkTheme) 0xff8fb9ff.toInt() else 0xff1669c9.toInt())
                }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(12) })
                tag = owner
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                isFocusable = true
                setOnClickListener {
                    clearBanner()
                    if (AccountApi.token(activity) == item.owner)
                        ModelTemplateChatActivity.launch(activity, item.template, item.row, null)
                }
            }
            val bars = ViewCompat.getRootWindowInsets(root)?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
            val location = IntArray(2).also(root::getLocationInWindow)
            root.addView(panel, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply {
                setMargins(dp(12), (bars - location[1]).coerceAtLeast(0) + dp(8), dp(12), 0)
            })
            banner = panel
            main.postDelayed(dismiss, 6500)
            return
        }
    }
}
