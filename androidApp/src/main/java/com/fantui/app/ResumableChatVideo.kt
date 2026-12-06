package com.fantui.app

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.Closeable
import java.io.EOFException
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

internal object ResumableChatVideo {
    fun send(c: Context, token: String, conversation: String, key: String, meta: JSONObject, file: ChatAttachment,
             attempt: ChatSendAttempt, progress: (Int) -> Unit): String {
        attempt.stage = "read_file"
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(128 * 1024)
        var size = 0L
        open(c, file.uri).use { source ->
            while (true) {
                val n = source.read(buffer)
                if (n < 0) break
                size += n
                ChatMediaKind.VIDEO.checkUploadSize(size)
                digest.update(buffer, 0, n)
            }
        }
        if (size == 0L) throw AppApi.ApiError(400, "所选视频为空")
        attempt.total = size
        attempt.confirmed = 0
        val name = file.name.replace(Regex("[\\p{Cntrl}\"\\\\/]"), "_").trim().take(200).ifBlank { "视频" }
        val spec = JSONObject().put("name", name).put("size", size)
            .put("sha256", digest.digest().joinToString("") { "%02x".format(it) })
        val parts = "$conversation/video-uploads/$key"
        fun exchange(target: String, method: String, payload: ByteArray, binary: Boolean = false, finish: Boolean = false): JSONObject {
            attempt.stage = "connect"
            val conn = AppApi.connection(target, method)
            try {
                conn.doOutput = true
                conn.readTimeout = if (finish) 330000 else 90000
                conn.setFixedLengthStreamingMode(payload.size)
                conn.setRequestProperty("Authorization", "Bearer $token")
                conn.setRequestProperty("X-Chat-Trace", attempt.id)
                conn.setRequestProperty("X-Chat-Kind", "video")
                if (target == parts && method == "POST") {
                    conn.setRequestProperty("X-Video-Duration-Millis", meta.getJSONObject("video").getLong("durationMillis").toString())
                }
                conn.setRequestProperty("Content-Type", if (binary) "application/octet-stream" else "application/json; charset=utf-8")
                conn.outputStream.use {
                    attempt.stage = "upload"
                    it.write(payload)
                    if (binary) attempt.sent = attempt.confirmed + payload.size
                }
                attempt.stage = if (finish) "await_ack" else "part_ack"
                return AppApi.response(conn, token, strictRead = true).getJSONObject("result")
            } finally { conn.disconnect() }
        }
        val initial = retryVideoControl { exchange(parts, "POST", spec.toString().toByteArray()).getLong("offset") }
        fun confirmed(offset: Long) {
            attempt.confirmed = offset
            attempt.sent = maxOf(attempt.sent, offset)
            progress((offset * 100 / size).coerceIn(0, 99).toInt())
        }
        check(initial in 0..size) { "视频续传位置无效" }
        confirmed(initial)
        VideoSource { open(c, file.uri) }.use { source ->
            uploadVideoParts(size, initial, read = { offset, len ->
                attempt.stage = "read_file"
                source.readAt(offset, len)
            }, send = { offset, bytes ->
                exchange("$parts?offset=$offset", "PUT", bytes, binary = true).getLong("offset")
            }, progress = ::confirmed)
        }
        val message = JSONObject(meta.toString()).put("upload", spec).toString().toByteArray()
        return retryVideoControl { exchange("$conversation/messages", "POST", message, finish = true).getString("messageId") }
    }

    private fun open(c: Context, uri: Uri): InputStream =
        c.contentResolver.openInputStream(uri) ?: throw FileNotFoundException()
}

private class VideoSource(val open: () -> InputStream) : Closeable {
    private var stream: InputStream? = null
    private var position = 0L

    fun readAt(offset: Long, size: Int): ByteArray {
        if (stream == null || offset < position) {
            stream?.close()
            stream = open()
            position = 0
        }
        val input = checkNotNull(stream)
        while (position < offset) {
            val n = input.skip(offset - position)
            if (n > 0) position += n
            else if (input.read() >= 0) position++ else throw EOFException("视频文件已更改")
        }
        val part = ByteArray(size)
        var n = 0
        while (n < size) {
            val count = input.read(part, n, size - n)
            if (count < 0) throw EOFException("视频文件已更改")
            n += count
        }
        position += n
        return part
    }

    override fun close() { stream?.close() }
}

private fun transientVideoError(e: IOException): Boolean = when (e) {
    is AppApi.ApiError -> e.status in setOf(408, 502, 503, 504) ||
        (e.status == 400 && e.message.orEmpty().contains("未收完整"))
    is FileNotFoundException, is javax.net.ssl.SSLHandshakeException -> false
    else -> true
}

private fun <T> retryVideoControl(call: () -> T): T {
    for (retry in 0..2) {
        try { return call() }
        catch (e: IOException) {
            if (retry == 2 || !transientVideoError(e)) throw e
            Thread.sleep(400L shl retry)
        }
    }
    error("视频上传请求未完成")
}

internal fun uploadVideoParts(size: Long, start: Long, read: (Long, Int) -> ByteArray,
                             send: (Long, ByteArray) -> Long, progress: (Long) -> Unit,
                             wait: (Long) -> Unit = Thread::sleep, clock: () -> Long = System::nanoTime) {
    var offset = start
    var segment = 16 * 1024
    var retries = 0
    while (offset < size) {
        val data = read(offset, minOf(size - offset, segment.toLong()).toInt())
        val began = clock()
        val next = try { send(offset, data) }
        catch (e: IOException) {
            if (retries >= 4 || !transientVideoError(e)) throw e
            segment = maxOf(8 * 1024, segment / 2)
            wait(400L shl retries++)
            continue
        }
        check(next in (offset + 1)..size) { "服务器未确认视频上传进度，请重试" }
        retries = 0
        val elapsed = (clock() - began) / 1_000_000
        segment = when {
            elapsed < 1500 -> minOf(512 * 1024, segment * 2)
            elapsed > 6000 -> maxOf(8 * 1024, segment / 2)
            else -> segment
        }
        offset = next
        progress(offset)
    }
}
