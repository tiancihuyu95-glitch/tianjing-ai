package com.fantui.app

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.ParsePosition
import java.util.Locale
import java.util.UUID

internal data class RecentChat(
    val id: String,
    val title: String,
    val subtitle: String,
    val lastMessage: String,
    val lastOutgoing: Boolean,
    val lastMessageAt: Long?,
    val templateTitle: String,
    val templateId: String,
    val videoReverseId: String,
    val inProgress: Boolean = false,
    val projectId: String = "",
    val pinned: Boolean = false,
    val archived: Boolean = false,
)
internal data class SavedMessage(val id: String, val row: ModelTemplateChatActivity.ChatMessage, val replyState: String, val error: String)

internal data class ChatProject(val id: String, val name: String, val count: Int)

internal object ChatRepository {
    private val fractionalSeconds = Regex("""\.\d+(?=Z|[+-])""")

    fun projects(c: Context, token: String): List<ChatProject> {
        val items = AccountApi.request(c, token, AppApi.chatProjects, null).getJSONArray("items")
        return List(items.length()) { index ->
            val row = items.getJSONObject(index)
            ChatProject(row.getString("id"), row.getString("name"), row.getInt("count"))
        }
    }

    fun createProject(c: Context, token: String, name: String): ChatProject {
        val row = AccountApi.request(c, token, AppApi.chatProjects, JSONObject().put("name", name))
        return ChatProject(row.getString("id"), row.getString("name"), 0)
    }

    fun moveToProject(c: Context, token: String, chatId: String, projectId: String) {
        AccountApi.request(c, token, "${AppApi.conversations}/$chatId/project", JSONObject().put("projectId", projectId))
    }

    fun updatePreferences(c: Context, token: String, id: String, title: String?, pinned: Boolean?, archived: Boolean?) {
        val body = JSONObject().put("title", title).put("pinned", pinned).put("archived", archived)
        AccountApi.request(c, token, "${AppApi.conversations}/$id/preferences", body)
    }

    fun recent(c: Context, token: String, query: String, page: Int, projectId: String = "", archived: Boolean = false): Pair<List<RecentChat>, Boolean> {
        val path = "${AppApi.conversations}?page=$page&pageSize=30&archived=$archived&projectId=${Uri.encode(projectId)}&q=${Uri.encode(query)}"
        val json = AccountApi.request(c, token, path, null)
        val items = json.getJSONArray("items")
        val timestamp = android.icu.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)
        return List(items.length()) { index ->
            val r = items.getJSONObject(index)
            val templateTitle = r.getString("templateTitle")
            val conversationTitle = r.getString("title").ifBlank { templateTitle }
            val lastMessage = r.getString("lastMessage")
            val assistant = r.optString("lastRole") == "assistant"
            val (heading, body) = if (assistant) ChatPromptSections.preview(lastMessage)
                else conversationTitle to lastMessage
            val title = r.optString("customTitle").ifBlank { heading.ifBlank { conversationTitle } }
            val excerpt = body.lineSequence().map(String::trim).firstOrNull(String::isNotEmpty).orEmpty()
            val stamp = fractionalSeconds.replace(r.optString("lastMessageAt"), "")
            RecentChat(
                id = r.getString("id"),
                title = title,
                subtitle = excerpt.takeIf { it.isNotEmpty() && it != title } ?: templateTitle,
                lastMessage = lastMessage,
                lastOutgoing = !assistant,
                pinned = r.optBoolean("pinned"),
                archived = r.optBoolean("archived"),
                lastMessageAt = timestamp.parse(stamp, ParsePosition(0))?.time,
                templateTitle = templateTitle,
                projectId = if (r.isNull("projectId")) "" else r.getString("projectId"),
                templateId = if (r.isNull("templateId")) "" else r.getString("templateId"),
                videoReverseId = if (r.isNull("videoReverseId")) "" else r.getString("videoReverseId"),
            )
        } to (page * 30 < json.getInt("total"))
    }

    fun messages(c: Context, token: String, id: String, from: String = ""): List<SavedMessage> {
        val rows = mutableListOf<SavedMessage>()
        var cursor = from
        while (true) {
            val data = AccountApi.request(c, token, "${AppApi.conversations}/$id/messages?after=$cursor", null)
            val items = data.getJSONArray("items")
            for (i in 0 until items.length()) {
                val m = items.getJSONObject(i)
                val path = m.optString("attachmentUrl")
                val attachment = if (path.isBlank()) null else {
                    val mime = m.getString("mime")
                    ChatAttachment(Uri.parse(AppApi.url(path)), m.getString("attachmentName"),
                        if (mime.startsWith("video/")) ChatMediaKind.VIDEO else ChatMediaKind.IMAGE, mimeType = mime)
                }
                cursor = m.getString("id")
                rows += SavedMessage(cursor, ModelTemplateChatActivity.ChatMessage(m.getString("text"), attachment,
                    outgoing = m.getString("role") == "user", model = m.optString("model"),
                    fullDraft = m.optString("fullDraft"), hasVideoAnalysis = m.optBoolean("hasVideoAnalysis")), m.getString("replyState"), m.optString("replyError"))
            }
            if (!data.getBoolean("hasMore") || items.length() == 0) return rows
        }
    }

    fun send(c: Context, token: String, id: String, key: String, template: ModelTemplate, text: String, file: ChatAttachment?, projectId: String, onUpload: (Int) -> Unit): String {
        val conversation = "${AppApi.conversations}/$id"
        val path = "$conversation/messages"
        val meta = JSONObject().put("requestKey", key).put("templateTitle", template.title).put("templateId", template.id).put("text", text)
        if (projectId.isNotBlank()) meta.put("projectId", projectId)
        if (template.videoReverseId.isNotBlank()) meta.put("videoReverseId", template.videoReverseId)
        val kind = when (file?.kind) {
            null -> "text"
            ChatMediaKind.VIDEO -> "video"
            else -> "image"
        }
        ChatSendDiagnostics.flush(c)
        return AccountApi.authorized(c, token) {
            val attempt = ChatSendAttempt(c, token, kind)
            try {
                if (file == null) AppApi.sendChatText(path, token, meta, attempt)
                else {
                    if (file.kind == ChatMediaKind.VIDEO) {
                        meta.put("video", videoInfo(c, file))
                        try { return@authorized ResumableChatVideo.send(c, token, conversation, key, meta, file, attempt, onUpload) }
                        catch (e: AppApi.ApiError) {
                            // An older API has only the original multipart endpoint.
                            if (e.status != 404 || e.message?.contains("接口不存在") != true) throw e
                        }
                    }
                    upload(c, token, path, meta, file, attempt, onUpload)
                }
            } catch (error: Exception) {
                if (error is AppApi.ApiError && error.status in 400..499) {
                    throw AppApi.ApiError(error.status, "${chatFailureText(error)}（排查编号 ${attempt.id.take(13)}）")
                }
                throw attempt.failure(error)
            }
        }
    }

    private fun videoInfo(c: Context, file: ChatAttachment): JSONObject {
        val measured = file.readVideoMetadata(c)
        val info = JSONObject().put("durationMillis", measured.durationMillis)
        measured.displaySize?.let { info.put("width", it.width).put("height", it.height) }
        measured.hasAudio?.let { info.put("hasAudio", it) }
        return info
    }

    private fun upload(c: Context, token: String, path: String, meta: JSONObject, file: ChatAttachment, attempt: ChatSendAttempt, onUpload: (Int) -> Unit): String {
        attempt.stage = "connect"
        val boundary = "tj-" + UUID.randomUUID()
        val connection = URL(AppApi.url(path)).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15000
            connection.readTimeout = 120000
            connection.setChunkedStreamingMode(64 * 1024)
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("X-Chat-Trace", attempt.id)
            connection.setRequestProperty("X-Chat-Kind", attempt.kind)
            connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            val name = file.name.replace(Regex("[\\p{Cntrl}\"\\\\/]"), "_").take(200)
            BufferedOutputStream(connection.outputStream).use { stream ->
                attempt.stage = "upload"
                fun line(s: String) = stream.write((s + "\r\n").toByteArray(Charsets.UTF_8))
                line("--$boundary")
                line("Content-Disposition: form-data; name=\"metadata\"")
                line("")
                line(meta.toString())
                line("--$boundary"); line("Content-Disposition: form-data; name=\"attachment\"; filename=\"$name\"")
                line("Content-Type: application/octet-stream"); line("")
                attempt.stage = "read_file"
                (c.contentResolver.openAssetFileDescriptor(file.uri, "r") ?: throw java.io.FileNotFoundException()).use { descriptor ->
                    val total = descriptor.length
                    file.kind.checkUploadSize(total)
                    attempt.total = total
                    descriptor.createInputStream().use { source ->
                        val buffer = ByteArray(64 * 1024)
                        var written = 0L
                        var reported = -1
                        var lastReport = 0L
                        while (true) {
                            attempt.stage = "read_file"
                            val count = source.read(buffer)
                            attempt.stage = "upload"
                            if (count < 0) break
                            file.kind.checkUploadSize(written + count)
                            stream.write(buffer, 0, count)
                            written += count
                            attempt.sent = written
                            if (total > 0) {
                                val percent = (written * 100 / total).coerceAtMost(99).toInt()
                                val now = android.os.SystemClock.elapsedRealtime()
                                if (percent != reported && (now - lastReport >= 100 || written == total)) {
                                    onUpload(percent)
                                    reported = percent
                                    lastReport = now
                                }
                            }
                        }
                    }
                }
                line(""); line("--$boundary--")
            }
            attempt.stage = "await_ack"
            return AppApi.response(connection,token, strictRead = true).getJSONObject("result").getString("messageId")
        } finally { connection.disconnect() }
    }
}
