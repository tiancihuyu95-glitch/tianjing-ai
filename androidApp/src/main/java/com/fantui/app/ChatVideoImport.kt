package com.fantui.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import java.io.File
import java.io.IOException

/** Copies the selected asset into the conversation's private cache so local playback can use it. */
internal class ChatVideoImport(
    private val context: Context,
    private val source: ChatAttachment,
) {
    sealed interface Status {
        data class Copying(val percent: Int?) : Status
        data class Ready(val attachment: ChatAttachment) : Status
        data object Failed : Status
    }

    private val main = Handler(Looper.getMainLooper())
    private val updates = MutableLiveData<Status>(Status.Copying(null))
    val status: LiveData<Status> get() = updates
    private var worker: Thread? = null
    private var cached: File? = null
    @Volatile private var closed = false

    fun start() {
        if (closed || worker != null || cached != null) return
        updates.value = Status.Copying(null)
        val startedAt = SystemClock.uptimeMillis()
        worker = Thread({
            val file = runCatching { copyVideo() }.getOrNull()
            val attachment = file?.let {
                runCatching {
                    val uri = FileProvider.getUriForFile(context, context.packageName + ".chat-captures", it)
                    source.copy(uri = uri)
                }.getOrNull()
            }
            if (attachment != null && !closed) updates.postValue(Status.Copying(100))
            main.postAtTime({
                worker = null
                if (closed || attachment == null) {
                    file?.delete()
                    if (!closed) updates.value = Status.Failed
                } else {
                    cached = file
                    updates.value = Status.Ready(attachment)
                }
            }, startedAt + MIN_FEEDBACK_MS)
        }, "chat-video-import").also { it.start() }
    }

    fun close() {
        closed = true
        worker?.interrupt()
        cached?.delete()
        cached = null
    }

    private fun copyVideo(): File {
        val directory = File(context.cacheDir, "chat-videos")
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
            throw IOException("Cannot create chat video cache")
        }
        val extension = source.mimeType?.let(MimeTypeMap.getSingleton()::getExtensionFromMimeType)
            ?: source.name.substringAfterLast('.', "mp4").takeIf { it.matches(Regex("[A-Za-z0-9]{1,8}")) }
            ?: "mp4"
        val target = File.createTempFile("video-", ".$extension", directory)
        var complete = false
        try {
            val asset = context.contentResolver.openAssetFileDescriptor(source.uri, "r")
                ?: throw IOException("Cannot read selected video")
            asset.use { descriptor ->
                val totalBytes = descriptor.length
                descriptor.createInputStream().use { input ->
                    target.outputStream().buffered().use { output ->
                        val buffer = ByteArray(128 * 1024)
                        var copied = 0L
                        var lastPercent = 0
                        var lastUpdate = SystemClock.uptimeMillis()
                        if (totalBytes > 0 && !closed) updates.postValue(Status.Copying(0))
                        while (!closed) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            copied += count
                            if (totalBytes > 0) {
                                val percent = (copied.toDouble() / totalBytes * 100).toInt().coerceIn(0, 99)
                                val now = SystemClock.uptimeMillis()
                                if (percent != lastPercent && now - lastUpdate >= 50) {
                                    updates.postValue(Status.Copying(percent))
                                    lastPercent = percent
                                    lastUpdate = now
                                }
                            }
                        }
                        if (closed || copied == 0L || (totalBytes > 0 && copied != totalBytes)) {
                            throw IOException("Incomplete video copy")
                        }
                    }
                }
            }
            complete = true
            return target
        } finally {
            if (!complete) target.delete()
        }
    }

    private companion object {
        const val MIN_FEEDBACK_MS = 650L
    }
}
