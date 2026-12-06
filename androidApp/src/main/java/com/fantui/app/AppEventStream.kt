package com.fantui.app

import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

// A dedicated reader keeps a long-lived SSE connection off the account HTTP worker pool.
internal class AppEventStream(
    private val path: String,
    private val token: String = "",
    private val unauthorized: () -> Unit = {},
    private val receive: (String, String) -> Unit,
) {
    @Volatile private var closed = false
    @Volatile private var connection: HttpURLConnection? = null
    private lateinit var worker: Thread
    fun start() {
        worker = thread(isDaemon = true, name = "app-event-stream") {
            var delay = 1000L
            while (!closed) {
                try {
                    val conn = URL(AppApi.url(path)).openConnection() as HttpURLConnection
                    connection = conn
                    if (closed) break
                    conn.connectTimeout = 10000; conn.readTimeout = 35000
                    conn.instanceFollowRedirects = false
                    if (token.isNotEmpty()) conn.setRequestProperty("Authorization", "Bearer $token")
                    conn.setRequestProperty("Accept", "text/event-stream")
                    if (conn.responseCode == 401) { unauthorized(); break }
                    if (conn.responseCode == 403) AppApi.response(conn,token)
                    conn.inputStream.bufferedReader().use { reader ->
                        var event = ""
                        val data = StringBuilder()
                        while (!closed) {
                            val line = reader.readLine() ?: break
                            if (line.startsWith("event:")) event = line.substringAfter(':').trim()
                            if (line.startsWith("data:")) {
                                if (data.isNotEmpty()) data.append('\n')
                                data.append(line.substringAfter(':').removePrefix(" "))
                            }
                            if (line.isEmpty()) {
                                if (event.isNotEmpty() && !closed) { delay = 1000; receive(event, data.toString()) }
                                data.clear()
                                event = ""
                            }
                        }
                    }
                } catch (_: java.io.IOException) {
                    // Reconnect and receive an initial sync even for changes missed while offline.
                } finally { connection?.disconnect(); connection = null }
                if (!closed) try { Thread.sleep(delay) } catch (_: InterruptedException) { break }
                delay = (delay * 2).coerceAtMost(15000L)
            }
        }
    }
    fun close() {
        closed = true
        worker.interrupt()
        connection?.let { conn -> thread(isDaemon = true) { conn.disconnect() } }
    }
}
