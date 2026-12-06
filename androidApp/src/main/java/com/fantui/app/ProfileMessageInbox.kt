package com.fantui.app

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class ProfileMessage(
    val id: String, val title: String, val content: String, val sender: String,
    val sentAt: Long, val category: String, val official: Boolean, val pinned: Boolean,
    val important: Boolean, val imageUrl: String, val read: Boolean,
) {
    val categoryName get() = when (category) {
        "registration" -> "注册成功通知"
        "feedback" -> "反馈处理通知"
        "redemption" -> "兑换通知"
        "recharge" -> "充值通知"
        "invitation" -> "邀请好友通知"
        else -> "其他通知"
    }
    fun time(full: Boolean) = SimpleDateFormat(if (full) "yyyy-MM-dd HH:mm" else "MM-dd HH:mm", Locale.CHINA).format(Date(sentAt))

    companion object {
        fun parse(row: JSONObject): ProfileMessage {
            val stamp = row.getString("sentAt").replace(Regex("""(\.\d{3})\d+"""), "$1")
            val date = android.icu.text.SimpleDateFormat(
                if (stamp.contains('.')) "yyyy-MM-dd'T'HH:mm:ss.SSSXXX" else "yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US
            ).parse(stamp)
            return ProfileMessage(row.getString("id"), row.getString("title"), row.getString("content"),
                row.getString("sender"), date.time, row.getString("category"), row.getBoolean("official"),
                row.getBoolean("pinned"), row.getBoolean("important"), row.optString("imageUrl"), row.getBoolean("isRead"))
        }
    }
}

internal class ProfileMessageInbox(ctx: Context) {
    private val context = ctx.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var key = ""
    private var feed: AppEventStream? = null
    private var generation = 0
    private var pending = false
    private var latest: ProfileMessage? = null
    private val observers = mutableSetOf<() -> Unit>()
    val onSync = mutableSetOf<() -> Unit>()
    var unreadCount = 0
        private set
    var items: List<ProfileMessage> = emptyList()
        private set
    var cursor = ""
        private set
    var error: String? = null
        private set
    var loading = false
        private set

    fun observe(callback: () -> Unit) { observers.add(callback); callback() }
    fun remove(callback: () -> Unit) { observers.remove(callback) }
    private fun changed() = observers.toList().forEach { it() }

    fun start() {
        val token = AccountApi.token(context)
        if (key.isNotEmpty() && token != key) clear()
        if (token.isEmpty() || feed != null) return
        key = token
        refresh()
        val sync = {
            main.post {
                if (feed != null && key == token && AccountApi.token(context) == token) {
                    refresh()
                    onSync.toList().forEach { it() }
                }
            }
            Unit
        }
        feed = AppEventStream(AppApi.messages + "/stream", token, sync) { name, _ ->
            if (name == "inbox.sync") sync()
        }.also { it.start() }
    }

    fun stop() {
        feed?.close()
        feed = null
        generation++
        loading = false
        pending = false
        latest = null
    }

    fun clear() {
        stop()
        key = ""; cursor = ""; error = null; items = emptyList()
        unreadCount = 0
        InboxNotifications.clear(context)
        changed()
    }

    fun refresh() {
        if (loading) { pending = true; return }
        load(append = false)
    }
    fun more() { if (!loading && cursor.isNotEmpty()) load(append = true) }

    private data class Page(val rows: List<ProfileMessage>, val next: String, val unread: Int, val newest: ProfileMessage?)
    private fun load(append: Boolean) {
        val token = key
        if (token.isEmpty()) return
        val version = ++generation
        val firstCursor = if (append) cursor else ""
        val target = if (append) 1 else items.size.coerceAtLeast(1)
        loading = true; error = null; changed()
        AccountApi.async({
            val rows = mutableListOf<ProfileMessage>()
            var next = firstCursor
            var unread = 0
            var newest: ProfileMessage? = null
            do {
                val uri = Uri.parse(AppApi.messages).buildUpon()
                if (next.isNotEmpty()) uri.appendQueryParameter("cursor", next)
                val page = AccountApi.request(context, token, uri.toString(), null)
                if (rows.isEmpty()) {
                    unread = page.getInt("unreadCount")
                    newest = page.optJSONObject("latest")?.let(ProfileMessage::parse)
                }
                val list = page.getJSONArray("items")
                for (i in 0 until list.length()) rows.add(ProfileMessage.parse(list.getJSONObject(i)))
                next = page.optString("nextCursor")
            } while (next.isNotEmpty() && rows.size < target)
            Page(rows, next, unread, newest)
        }) { result ->
            if (version != generation || token != AccountApi.token(context)) return@async
            loading = false
            result.onSuccess { page ->
                items = if (append) (items + page.rows).distinctBy { it.id } else page.rows
                cursor = page.next
                unreadCount = page.unread
                val old = latest
                val new = page.newest
                if (new != null && (old == null || new.sentAt > old.sentAt || (new.sentAt == old.sentAt && new.id > old.id))) {
                    latest = new
                    if (old != null && !new.read && feed != null) InboxNotifications.show(context, new)
                }
            }.onFailure { error = it.accountMessage() }
            changed()
            if (pending) { pending = false; refresh() }
        }
    }

    // A message is marked only after the detail request succeeds for the active account.
    fun detail(id: String, present: (Result<ProfileMessage>) -> Unit, visible: () -> Boolean) {
        val token = AccountApi.token(context)
        val path = AppApi.messages + "/" + Uri.encode(id)
        AccountApi.async({ ProfileMessage.parse(AccountApi.request(context, token, path, null)) }) { result ->
            if (token.isEmpty() || token != AccountApi.token(context) || !visible()) return@async
            present(result)
            val msg = result.getOrNull() ?: return@async
            if (!msg.read) AccountApi.async({ AccountApi.request(context, token, "$path/read", JSONObject()) }) { saved ->
                if (token != AccountApi.token(context)) return@async
                saved.onSuccess { refresh() }.onFailure { if (visible()) present(Result.failure(it)) }
            }
        }
    }
}
