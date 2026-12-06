package com.fantui.app

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Owned by the signed-in account, not by an Activity. All state transitions run on the main thread. */
internal object ChatMembershipCheck {
    private val app get() = KRApplication.application
    private val main = Handler(Looper.getMainLooper())
    private val client = OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS)
        .followRedirects(false).build()
    private val listeners = mutableSetOf<() -> Unit>()
    private var socket: WebSocket? = null
    private var owner = ""
    private var validUntil: Long? = null
    private var retryMs = 1000L
    private var generation = 0
    private var revision = 0L
    private var lastFallback: Long? = null
    private val reconnect = Runnable { connectIfNeeded() }
    private val expire = Runnable { changed(); socket?.send(SYNC) }
    private const val SYNC = "{\"type\":\"sync\"}"

    fun active(token: String): Boolean? {
        if (token != owner) return null
        return validUntil?.let { it == Long.MAX_VALUE || it > SystemClock.elapsedRealtime() }
    }

    fun observe(listener: () -> Unit) {
        listeners.add(listener)
        connectIfNeeded()
        listener()
    }

    fun remove(listener: () -> Unit) {
        listeners.remove(listener)
        tasksChanged()
    }

    fun tasksChanged() {
        if (listeners.isEmpty() && ChatReplyTasks.count == 0) disconnect()
        else connectIfNeeded()
    }

    fun foreground() {
        if (listeners.isEmpty() && ChatReplyTasks.count == 0) return
        connectIfNeeded()
        socket?.send(SYNC)
    }

    private fun connectIfNeeded() {
        if (listeners.isEmpty() && ChatReplyTasks.count == 0) return
        val token = AccountApi.token(app)
        if (token.isEmpty()) return
        if (owner != token) {
            disconnect()
            validUntil = null
            main.removeCallbacks(expire)
            owner = token
        }
        if (socket != null) return
        main.removeCallbacks(reconnect)
        val epoch = ++generation
        val request = Request.Builder().url(AppApi.url(AppApi.accountSocket))
            .header("Authorization", "Bearer $token").build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            private var firstSnapshot = true
            override fun onMessage(webSocket: WebSocket, text: String) {
                val snapshot = runCatching { JSONObject(text) }.getOrNull() ?: return
                main.post {
                    if (current(epoch, token)) {
                        retryMs = 1000
                        record(snapshot)
                        if (firstSnapshot && active(token) != null) {
                            android.util.Log.i("ChatMembership", "已接收账号长连接的会员状态")
                            firstSnapshot = false
                        }
                    }
                }
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, null)
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = lost()
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val unauthorized = response?.code == 401
                response?.close()
                main.post {
                    if (unauthorized && current(epoch, token)) AccountApi.sessionRejected(app, token)
                }
                lost()
            }
            private fun lost() {
                main.post {
                    if (!current(epoch, token)) return@post
                    socket = null
                    main.removeCallbacks(reconnect)
                    main.postDelayed(reconnect, retryMs)
                    retryMs = (retryMs * 2).coerceAtMost(15_000)
                    // Some networks permit HTTPS requests while blocking WebSocket upgrades.
                    val now = SystemClock.elapsedRealtime()
                    if (lastFallback?.let { now - it < 30_000 } == true) return@post
                    lastFallback = now
                    val atRevision = revision
                    AccountApi.async({ AccountApi.request(app, token, "${AppApi.wallet}?chatEntry=1", null) }) { r ->
                        if (owner == token && AccountApi.token(app) == token && revision == atRevision) {
                            r.getOrNull()?.let(::record)
                        }
                    }
                }
            }
        })
    }

    private fun current(epoch: Int, token: String) =
        epoch == generation && owner == token && AccountApi.token(app) == token

    private fun record(row: JSONObject) {
        val isMember = row.opt("membershipActive") as? Boolean ?: return
        val now = SystemClock.elapsedRealtime()
        val until = when {
            !isMember -> 0L
            row.optBoolean("membershipPermanent") -> Long.MAX_VALUE
            row.optLong("membershipRemainingMs", -1) >= 0 ->
                now + row.getLong("membershipRemainingMs").coerceIn(0, Long.MAX_VALUE - now)
            else -> return
        }
        val previous = active(owner)
        validUntil = until
        revision++
        main.removeCallbacks(expire)
        if (until > now && until != Long.MAX_VALUE) main.postDelayed(expire, until - now)
        if (previous != active(owner)) changed()
    }

    fun denied(token: String) {
        if (owner != token) return
        validUntil = 0
        revision++
        main.removeCallbacks(expire)
        changed()
        socket?.send(SYNC)
    }

    private fun changed() = listeners.toList().forEach { it() }

    private fun disconnect() {
        ++generation
        main.removeCallbacks(reconnect)
        socket?.cancel()
        socket = null
        retryMs = 1000
        lastFallback = null
    }

    fun forget(token: String) {
        if (token != owner) return
        disconnect()
        main.removeCallbacks(expire)
        validUntil = null
        revision++
        owner = ""
        changed()
    }
}
