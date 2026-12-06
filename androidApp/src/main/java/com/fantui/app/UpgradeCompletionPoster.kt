package com.fantui.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal object UpgradeCompletionPoster {
    private const val MAX_BYTES = 8 * 1024 * 1024
    private const val PREFERENCES = "upgrade_completion"
    private const val HANDLED = "handledVersion"

    fun shouldCheck(context: Context): Boolean {
        val code = BuildConfig.VERSION_CODE
        val handled = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getInt(HANDLED, 0)
        if (handled != 0) return code > handled
        // Older builds did not save a last-run version. PackageManager distinguishes an
        // in-place update from a clean install when migrating those installations.
        @Suppress("DEPRECATION")
        val pkg = context.packageManager.getPackageInfo(context.packageName, 0)
        if (pkg.lastUpdateTime > pkg.firstInstallTime) return true
        markHandled(context)
        return false
    }

    fun markHandled(context: Context) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit().putInt(HANDLED, BuildConfig.VERSION_CODE).apply()
    }

    private fun directory(context: Context) = File(context.cacheDir, "upgrade-completion")
    private fun file(context: Context, code: Int) = File(directory(context), "v$code")

    fun prefetch(context: Context, code: Int) {
        AccountApi.async({ fetch(context, code) }) { /* Installation also works without artwork. */ }
    }

    @Synchronized
    fun fetch(context: Context, code: Int): File? {
        val folder = directory(context)
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("无法写入升级完成图")
        // Keep at most the installed release and the release about to be installed.
        folder.listFiles()?.filter { it.name.substringBefore('.').removePrefix("v").toIntOrNull()?.let { n ->
            n != code && n != BuildConfig.VERSION_CODE
        } == true }?.forEach { it.delete() }
        val cached = file(context, code)
        if (cached.length() > 0) return cached
        // A release may ship its own artwork so upgrades from clients without prefetch also work offline.
        if (code == BuildConfig.VERSION_CODE) {
            val artwork = try {
                context.assets.open("upgrade/v$code.png")
            } catch (_: FileNotFoundException) {
                null
            }
            if (artwork != null) {
                val pending = File(folder, "v$code.part")
                try {
                    artwork.use { source -> pending.outputStream().use { target -> source.copyTo(target) } }
                    if (!pending.renameTo(cached)) throw IOException("无法保存升级完成图")
                } finally {
                    pending.delete()
                }
                return cached
            }
        }
        val connection = URL(AppApi.url("${AppApi.androidUpdates}/$code/completion-poster"))
            .openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 3500
            connection.readTimeout = 4500
            when (connection.responseCode) {
                404, 410 -> return null
                200 -> Unit
                else -> throw IOException("无法获取升级完成图")
            }
            if (connection.contentLength > MAX_BYTES || connection.contentType?.startsWith("image/") != true)
                throw IOException("升级完成图无效")
            val pending = File(folder, "v$code.part")
            try {
                pending.outputStream().use { output ->
                    connection.inputStream.use { input ->
                        val buffer = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            total += n
                            if (total > MAX_BYTES) throw IOException("升级完成图过大")
                            output.write(buffer, 0, n)
                        }
                        if (total == 0 || connection.contentLength >= 0 && total != connection.contentLength)
                            throw IOException("升级完成图不完整")
                    }
                }
                if (!pending.renameTo(cached)) throw IOException("无法保存升级完成图")
            } finally {
                pending.delete()
            }
            return cached
        } finally {
            connection.disconnect()
        }
    }
}

/** Fits all of the artwork and extends its edge colors into any unused screen area. */
internal class UpgradePosterView(context: Context, private val bitmap: Bitmap) : View(context) {
    private val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { shader = this@UpgradePosterView.shader }

    init {
        contentDescription = "升级完成，立即体验，进入首页"
        isFocusable = true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val transform = Matrix()
        transform.setRectToRect(RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat()),
            RectF(0f, 0f, w.toFloat(), h.toFloat()), Matrix.ScaleToFit.CENTER)
        shader.setLocalMatrix(transform)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
}
