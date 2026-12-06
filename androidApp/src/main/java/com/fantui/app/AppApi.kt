package com.fantui.app

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal object AppApi {
    private val baseUrl = BuildConfig.API_BASE_OVERRIDE.ifBlank { "https://api.weixlink.cn" }
    private const val app = "/api/app"
    private const val auth = "$app/auth"
    const val config = "$app/config"
    const val me = "$app/me"
    const val plans = "$app/membership/plans"
    const val guide = "$app/membership/guide"
    const val products = "$app/recharges/products"
    const val wallet = "$app/wallet"
    const val quote = "$app/membership/quote"
    const val membershipOrders = "$app/membership/orders"
    const val rechargeOrders = "$app/recharges/orders"
    const val payments = "$app/payments"
    const val coupons = "$me/coupons"
    const val popupStream = "$app/announcements/popups/stream"
    const val androidUpdates = "$app/updates/android"
    const val messages = "$me/messages"
    const val records = "$me/records"
    const val redeem = "$app/redemptions"
    const val invite = "$app/invitations/code"
    const val bindInvite = "$app/invitations/bind"
    const val agencyApplication = "$app/agents/application"
    const val chatDiagnostics = "$app/chat/send-diagnostics"
    const val chatProjects = "$app/chat-projects"
    const val conversations = "$app/conversations"
    const val barrages = "$app/barrages"
    const val videoReverse = "$app/video-reverse"
    const val courses = "$app/courses"
    const val courseCategories = "$app/course-categories"
    const val agentModels = "$app/agent-models"
    const val usedModels = "$me/used-models"
    const val templates = "$app/templates"
    const val templateGroups = "$app/template-groups"
    const val faqs = "$app/faqs"
    const val accountSocket = "$app/account/socket"
    const val accountStatus = "$app/account/status"
    const val feedback = "$app/feedback"
    const val submitAgency = "$app/agents/applications"
    const val bindPhone = "$me/phone"
    const val bindPhoneCode = "$bindPhone/code"
    const val logout = "$auth/logout"
    const val phoneConfig = "$auth/phone/config"
    const val phoneLogin = "$auth/phone/login"
    const val smsCode = "$auth/sms/code"
    const val smsLogin = "$auth/sms/login"
    const val emailCheck = "$auth/email/check"
    const val emailRegister = "$auth/email/register"
    const val emailCode = "$auth/email/code"
    const val emailLogin = "$auth/email/login"
    const val terms = "$app/legal/terms"
    const val privacy = "$app/legal/privacy"

    fun url(path: String) = baseUrl + path
    class ApiError(val status: Int, message: String) : IOException(message)

    fun request(path: String, body: JSONObject? = null, token: String = "", method: String = if (body == null) "GET" else "POST"): JSONObject =
        envelope(path, body, token, method).optJSONObject("result") ?: JSONObject()

    fun sendChatText(path: String, token: String, body: JSONObject, attempt: ChatSendAttempt): String {
        val bytes = body.toString().toByteArray(Charsets.UTF_8)
        attempt.total = bytes.size.toLong()
        attempt.stage = "connect"
        val connection = connection(path, "POST")
        try {
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("X-Chat-Trace", attempt.id)
            connection.outputStream.use {
                attempt.stage = "upload"
                it.write(bytes)
                attempt.sent = bytes.size.toLong()
            }
            attempt.stage = "await_ack"
            return response(connection, token, strictRead = true).getJSONObject("result").getString("messageId")
        } finally { connection.disconnect() }
    }

    fun list(path: String): org.json.JSONArray = envelope(path, null, "", "GET").getJSONArray("result")

    data class CheckedList(val rows: org.json.JSONArray, val etag: String)

    fun checkedList(path: String, etag: String?): CheckedList? {
        val connection = connection(path, "GET")
        try {
            if (!etag.isNullOrEmpty()) connection.setRequestProperty("If-None-Match", etag)
            if (!etag.isNullOrEmpty() && connection.responseCode == HttpURLConnection.HTTP_NOT_MODIFIED) return null
            return CheckedList(response(connection).getJSONArray("result"), connection.getHeaderField("ETag").orEmpty())
        } finally { connection.disconnect() }
    }

    fun streamReply(path: String, token: String, onProgress: (String) -> Unit = {}, onChunk: (ReplyChunk) -> Unit) {
        val connection = connection(path, "POST")
        try {
            connection.setRequestProperty("Accept", "text/event-stream")
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            connection.outputStream.use { it.write("{}".toByteArray()) }
            if (connection.responseCode != 200 || connection.contentType?.startsWith("text/event-stream") != true) {
                response(connection,token)
                return
            }
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: throw IOException("回复连接中断，请重试")
                    if (!line.startsWith("data:")) continue
                    val event = JSONObject(line.substring(5).trimStart())
                    when (event.getString("type")) {
                        "delta" -> onChunk(ReplyChunk.Body(event.getString("value")))
                        "script_delta" -> onChunk(ReplyChunk.Scene(event.getString("value")))
                        "scripts_committed" -> onChunk(ReplyChunk.Commit)
                        "progress" -> event.optString("value").takeIf { it.isNotBlank() }?.let(onProgress)
                        "error" -> throw IOException(event.getString("value"))
                        "done" -> return
                    }
                }
            }
        } finally { connection.disconnect() }
    }

    internal fun connection(path: String, method: String) = (URL(url(path)).openConnection() as HttpURLConnection).apply {
        requestMethod = method
        instanceFollowRedirects = false
        connectTimeout = 12000
        readTimeout = if (path.endsWith("/reply")) 320000 else 20000
        useCaches = false
    }

    private fun envelope(path: String, body: JSONObject?, token: String, method: String): JSONObject {
        val connection = connection(path, method)
        try {
            if (token.isNotEmpty()) connection.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            return response(connection,token,path.startsWith("$auth/") && path.endsWith("/login"))
        } finally { connection.disconnect() }
    }

    fun response(connection: HttpURLConnection, token: String = "", login: Boolean = false, strictRead: Boolean = false): JSONObject {
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        val json = try {
            JSONObject(stream?.bufferedReader()?.use { it.readText() }.orEmpty())
        } catch (e: Exception) {
            if (strictRead && status in 200..299) throw e
            null
        }
        if (status == 403 && json?.optInt("code") == 40301) json.optJSONObject("result")?.let { AccountRestriction.report(token,it,login) }
        if (status !in 200..299 || json?.optInt("code") != 200) throw ApiError(status, json?.optString("message")?.takeIf { it.isNotBlank() } ?: "服务暂时不可用，请重试。")
        return json
    }

}
