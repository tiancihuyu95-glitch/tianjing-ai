package com.fantui.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

internal sealed class ApkDownloadState {
    object Idle : ApkDownloadState()
    data class Downloading(val received: Long, val total: Long) : ApkDownloadState()
    object Checking : ApkDownloadState()
    data class Ready(val file: File) : ApkDownloadState()
    data class Failed(val reason: String) : ApkDownloadState()
}

internal class UpdateApkDownload(private val app: Context, private val changed: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val directory = File(app.cacheDir, "app-updates")
    @Volatile private var generation = 0
    private var release: AndroidRelease? = null
    var state: ApkDownloadState = ApkDownloadState.Idle
        private set

    init {
        worker.execute {
            directory.listFiles()?.forEach { file ->
                if (file.name.startsWith("pending-") || (file.nameWithoutExtension.toIntOrNull() ?: Int.MAX_VALUE) <= BuildConfig.VERSION_CODE) file.delete()
            }
        }
    }

    fun select(next: AndroidRelease?) {
        if (release == next) return
        generation++
        release = next
        state = ApkDownloadState.Idle
    }

    fun cancel() {
        generation++
        state = ApkDownloadState.Idle
    }

    fun start() {
        val item = release ?: return
        if (state is ApkDownloadState.Downloading || state is ApkDownloadState.Checking) return
        val id = ++generation
        state = ApkDownloadState.Downloading(0L, item.apkSize)
        changed()
        worker.execute {
            val apk = File(directory, "${item.code}.apk")
            val partial = File(directory, "pending-${item.code}.apk")
            try {
                if (id != generation) return@execute
                if (!directory.isDirectory && !directory.mkdirs()) throw IOException("无法创建下载目录")
                directory.listFiles()?.filter { it != apk && it != partial }?.forEach { it.delete() }
                if (apk.isFile && runCatching { verify(apk, item) }.isSuccess) {
                    publish(id, ApkDownloadState.Ready(apk))
                    return@execute
                }
                apk.delete()
                download(id, item, partial)
                if (id != generation) return@execute
                publish(id, ApkDownloadState.Checking)
                verify(partial, item)
                if (id != generation) return@execute
                if (!partial.renameTo(apk)) throw IOException("无法保存安装包")
                publish(id, ApkDownloadState.Ready(apk))
            } catch (e: Exception) {
                val reason = if (e is PackageError) e.message.orEmpty() else "下载中断，请检查网络和剩余空间后重试"
                publish(id, ApkDownloadState.Failed(reason))
            } finally {
                partial.delete()
            }
        }
    }

    private fun publish(id: Int, next: ApkDownloadState) = main.post {
        if (generation == id) {
            state = next
            changed()
        }
    }

    private fun download(id: Int, item: AndroidRelease, file: File) {
        var url = URL(item.download.toString())
        repeat(8) {
            if (id != generation) return
            val connection = url.openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 12_000
                connection.readTimeout = 30_000
                connection.setRequestProperty("Accept-Encoding", "identity")
                when (connection.responseCode) {
                    301, 302, 303, 307, 308 -> {
                        val target = connection.getHeaderField("Location") ?: throw IOException("Missing redirect")
                        val next = URL(url, target)
                        if (next.protocol != "https") throw PackageError("下载链接需要使用 HTTPS")
                        url = next
                    }
                    200 -> {
                        val total = item.apkSize.takeIf { it > 0 } ?: connection.contentLengthLong
                        var received = 0L
                        var lastUpdate = 0L
                        connection.inputStream.buffered().use { input ->
                            file.outputStream().buffered().use { output ->
                                val buffer = ByteArray(64 * 1024)
                                while (id == generation) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    output.write(buffer, 0, count)
                                    received += count
                                    if (total > 0 && received > total) throw PackageError("安装包大小与发布信息不符")
                                    val now = SystemClock.elapsedRealtime()
                                    if (now - lastUpdate >= 120) {
                                        publish(id, ApkDownloadState.Downloading(received, total))
                                        lastUpdate = now
                                    }
                                }
                            }
                        }
                        if (id == generation && total > 0 && received != total) throw PackageError("安装包下载不完整")
                        return
                    }
                    else -> throw PackageError("下载服务返回 ${connection.responseCode}，请稍后重试")
                }
            } finally { connection.disconnect() }
        }
        throw PackageError("安装包重定向过多")
    }

    private fun verify(file: File, item: AndroidRelease) {
        if (item.apkSize > 0 && file.length() != item.apkSize) throw PackageError("安装包大小与发布信息不符")
        if (item.sha256.isNotEmpty()) {
            val hash = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { stream ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = stream.read(buffer)
                    if (count < 0) break
                    hash.update(buffer, 0, count)
                }
            }
            val digest = hash.digest().joinToString("") { "%02x".format(it) }
            if (!digest.equals(item.sha256, ignoreCase = true)) throw PackageError("安装包校验失败，请重新下载")
        }
        @Suppress("DEPRECATION")
        val info = app.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
        if (info?.packageName != app.packageName) throw PackageError("下载的文件不是此应用的安装包")
        if (PackageInfoCompat.getLongVersionCode(info) != item.code.toLong()) throw PackageError("安装包的版本代码与发布版本不符")
    }

    private class PackageError(message: String) : IOException(message)
}
