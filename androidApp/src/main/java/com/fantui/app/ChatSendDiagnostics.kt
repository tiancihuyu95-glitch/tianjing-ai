package com.fantui.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.util.Log
import org.json.JSONObject
import java.io.EOFException
import java.io.FileNotFoundException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLException

internal fun chatFailureReason(error: Throwable): String {
    val chain = generateSequence(error) { it.cause }.take(8).toList()
    return when {
        chain.any { it.message.orEmpty().contains("broken pipe", true) || it.message.orEmpty().contains("EPIPE", true) } -> "broken_pipe"
        chain.any { it is SocketTimeoutException } -> "timeout"
        chain.any { it is UnknownHostException } -> "dns"
        chain.any { it is SSLException } -> "tls"
        chain.any { it is ConnectException } -> "connect"
        chain.any { it is FileNotFoundException || it is SecurityException } -> "file"
        chain.any { it is SocketException || it is EOFException } -> "reset"
        error is AppApi.ApiError -> "http"
        error is org.json.JSONException -> "invalid_ack"
        else -> "io"
    }
}

internal fun chatFailureText(error: Throwable): String {
    if (error is ChatSendFailure) return error.message.orEmpty()
    val reason = chatFailureReason(error)
    return when (reason) {
        "broken_pipe", "reset" -> "网络连接中断"
        "timeout" -> "网络连接超时"
        "dns", "connect" -> "暂时连不上服务器，请检查网络"
        "tls" -> "安全连接失败，请检查网络和系统时间"
        "file" -> "无法读取附件，请重新选择"
        else -> error.message?.takeIf { text -> text.any { it in '\u3400'..'\u9fff' } } ?: "请求未完成，请重试"
    }
}

internal class ChatSendFailure(message: String, cause: Throwable) : IOException(message, cause)

internal class ChatSendAttempt(private val c: Context, private val token: String, val kind: String) {
    val id = UUID.randomUUID().toString()
    var stage = "prepare"
    var confirmed = -1L
    var sent = 0L
    var total = -1L
    private val start = SystemClock.elapsedRealtime()
    private val network = runCatching {
        val manager = c.getSystemService(ConnectivityManager::class.java)
        val caps = manager.getNetworkCapabilities(manager.activeNetwork)
        when {
            caps == null -> "offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "vpn"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            else -> "other"
        }
    }.getOrDefault("unknown")

    fun failure(error: Exception): ChatSendFailure {
        val reason = chatFailureReason(error)
        val event = JSONObject().put("trace", id).put("kind", kind).put("stage", stage)
            .put("reason", reason).put("network", network).put("sentBytes", sent)
            .put("totalBytes", total).put("elapsedMs", SystemClock.elapsedRealtime() - start)
            .put("occurredMs", System.currentTimeMillis())
        if (confirmed >= 0) event.put("confirmedBytes", confirmed)
        ChatSendDiagnostics.record(c, token, event)
        val message = when {
            reason == "file" || stage == "read_file" -> "无法读取附件，请重新选择"
            kind == "video" && confirmed >= 0 && stage != "await_ack" && total > 0 ->
                chatFailureText(error) + "，已上传 ${confirmed * 100 / total}%，可继续上传"
            stage == "await_ack" -> chatFailureText(error) + "，尚未确认消息是否送达"
            kind == "video" && stage == "upload" -> chatFailureText(error) + "，视频上传中断"
            kind == "image" && stage == "upload" -> chatFailureText(error) + "，图片上传中断"
            else -> chatFailureText(error)
        }
        return ChatSendFailure("$message（排查编号 ${id.take(13)}）", error)
    }
}

// Keep only bounded, content-free reports. A session fingerprint prevents cross-account replay.
internal object ChatSendDiagnostics {
    private const val prefsName = "chat_send_diagnostics"
    private const val maxReports = 16
    private val executor = Executors.newSingleThreadExecutor()
    private val scheduled = AtomicBoolean()
    private fun owner(token: String) = MessageDigest.getInstance("SHA-256")
        .digest(token.toByteArray()).take(12).joinToString("") { "%02x".format(it) }

    private var listening = false

    @Synchronized fun resume(c: Context) {
        val app = c.applicationContext
        if (!listening) {
            listening = runCatching {
                app.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(
                    object : ConnectivityManager.NetworkCallback() {
                        override fun onAvailable(network: Network) { flush(app) }
                    }
                )
            }.isSuccess
        }
        flush(app)
    }

    @Synchronized fun record(c: Context, token: String, event: JSONObject) {
        val prefs = c.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val edit = prefs.edit()
        prefs.all.keys.sorted().take((prefs.all.size - maxReports + 1).coerceAtLeast(0)).forEach { edit.remove(it) }
        val key = "${System.currentTimeMillis()}-${event.getString("trace")}"
        edit.putString(key, JSONObject().put("owner", owner(token)).put("event", event).toString()).apply()
        Log.i("ChatSend", "trace=${event.getString("trace")} stage=${event.getString("stage")} reason=${event.getString("reason")} sent=${event.getLong("sentBytes")}")
        flush(c)
    }

    fun flush(c: Context) {
        val app = c.applicationContext
        val prefs = app.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        if (prefs.all.isEmpty() || !scheduled.compareAndSet(false, true)) return
        executor.execute {
            try {
                val token = AccountApi.token(app)
                if (token.isEmpty()) return@execute
                val currentOwner = owner(token)
                for ((key, raw) in prefs.all.toSortedMap()) {
                    val entry = runCatching { JSONObject(raw as String) }.getOrNull()
                    val event = entry?.optJSONObject("event")
                    if (event == null || System.currentTimeMillis() - event.optLong("occurredMs") > 3 * 86400000L) {
                        prefs.edit().remove(key).apply()
                        continue
                    }
                    if (entry.optString("owner") != currentOwner) continue
                    try {
                        AppApi.request(AppApi.chatDiagnostics, event, token)
                    } catch (e: AppApi.ApiError) {
                        if (e.status != 400) break
                    } catch (_: Exception) { break }
                    prefs.edit().remove(key).apply()
                }
            } finally { scheduled.set(false) }
        }
    }
}
