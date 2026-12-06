package com.fantui.app

import android.app.Activity
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File

internal data class AndroidRelease(
    val code: Int, val version: String, val notes: String, val download: Uri, val forced: Boolean,
    val title: String, val notesTitle: String, val updateLabel: String, val laterLabel: String,
    val apkSize: Long, val sha256: String, val hasCompletionPoster: Boolean = false,
) {
    companion object {
        fun fromSnapshot(snapshot: JSONObject): AndroidRelease? {
            if (!snapshot.getBoolean("hasUpdate")) return null
            val item = snapshot.getJSONObject("release")
            val code = item.getInt("versionCode")
            if (code <= BuildConfig.VERSION_CODE) return null
            val link = item.getString("downloadUrl")
            val download = if (link == "${AppApi.androidUpdates}/$code/apk") Uri.parse(AppApi.url(link))
                else Uri.parse(link).also { require(it.scheme == "https" && !it.host.isNullOrBlank()) }
            fun label(key: String, fallback: String) = item.optString(key).ifBlank { fallback }
            return AndroidRelease(code, item.getString("versionName"), item.getString("notes"), download,
                item.getBoolean("forceUpdate"), label("dialogTitle", "发现新版本"), label("notesTitle", "更新内容"),
                label("updateLabel", "立即体验新版本"), label("laterLabel", "稍后更新"),
                item.optLong("apkSize"), item.optString("sha256"), item.optString("completionPosterUrl").isNotBlank())
        }
    }
}

internal class AndroidUpdatePrompts(
    private val app: Application, private val pauseAnnouncements: (Boolean) -> Unit,
) : Application.ActivityLifecycleCallbacks {
    private val main = Handler(Looper.getMainLooper())
    private var host: Activity? = null
    private var stream: AppEventStream? = null
    private var generation = 0
    private var liveSnapshot = false
    private var release: AndroidRelease? = null
    private val postponed = mutableSetOf<Int>()
    private var prompt: VersionUpdatePrompt? = null
    private val downloader = UpdateApkDownload(app, ::renderDownload)
    private val prefs = app.getSharedPreferences("apk_install", Application.MODE_PRIVATE)
    private var prefetchedCode: Int? = null
    private var autoInstall: Int? = null
    private var openingPermissionSettings = false
    private val stop = Runnable {
        generation++
        stream?.close()
        stream = null
        release = null
    }

    override fun onActivityResumed(activity: Activity) {
        if (activity is LaunchActivity || activity is AccountBanActivity ||
            AccountRestriction.current() != null || !PrivacyConsent.hasAccepted(app)) return
        main.removeCallbacks(stop)
        host = activity
        if (stream == null) connect()
        present()
        continueAfterPermission()
    }

    private fun connect() {
        val id = ++generation
        liveSnapshot = false
        val query = "?versionCode=${BuildConfig.VERSION_CODE}"
        AccountApi.async({ AndroidRelease.fromSnapshot(AppApi.request(AppApi.androidUpdates + query)) }) { result ->
            if (generation == id && !liveSnapshot) result.onSuccess(::update)
        }
        stream = AppEventStream(AppApi.androidUpdates + "/stream" + query) { name, data ->
            if (name == "android.update") {
                val snapshot = runCatching { AndroidRelease.fromSnapshot(JSONObject(data)) }
                main.post {
                    if (generation == id) snapshot.onSuccess { liveSnapshot = true; update(it) }
                }
            }
        }.also { it.start() }
    }

    private fun update(next: AndroidRelease?) {
        downloader.select(next)
        if (autoInstall != next?.code) autoInstall = null
        if (prefs.contains("permissionCode") && prefs.getInt("permissionCode", 0) != next?.code)
            prefs.edit().remove("permissionCode").apply()
        if (release != next) {
            release = next
            clearWindow()
        }
        present()
        continueAfterPermission()
    }

    private fun present() {
        val activity = host ?: return
        val item = release ?: return
        if (activity.isFinishing || activity.isDestroyed || AccountRestriction.current() != null ||
            prompt != null || (!item.forced && item.code in postponed)) return
        pauseAnnouncements(true)
        prompt = versionUpdateDialog(activity, item, onLater = {
            postponed.add(item.code)
            autoInstall = null
            downloader.cancel()
            clearWindow()
        }, onUpdate = { requestInstall(item) }).also { it.dialog.show() }
        renderDownload()
    }

    private fun continueAfterPermission() {
        val item = release ?: return
        if (openingPermissionSettings || host == null || prompt == null || prefs.getInt("permissionCode", 0) != item.code) return
        prefs.edit().remove("permissionCode").apply()
        if (Build.VERSION.SDK_INT < 26 || app.packageManager.canRequestPackageInstalls()) requestInstall(item)
    }

    private fun requestInstall(item: AndroidRelease) {
        if (item.hasCompletionPoster && prefetchedCode != item.code) {
            prefetchedCode = item.code
            UpgradeCompletionPoster.prefetch(app, item.code)
        }
        autoInstall = item.code
        if (downloader.state is ApkDownloadState.Ready) renderDownload() else downloader.start()
    }

    private fun renderDownload() {
        val current = prompt ?: return
        val activity = host ?: return
        val item = release ?: return
        val state = downloader.state
        current.render(state)
        if (state is ApkDownloadState.Ready && autoInstall == item.code) {
            autoInstall = null
            openInstaller(activity, item, state.file)
        }
    }

    private fun openInstaller(activity: Activity, item: AndroidRelease, file: File) {
        if (!file.isFile) {
            autoInstall = item.code
            downloader.start()
            return
        }
        try {
            if (Build.VERSION.SDK_INT >= 26 && !app.packageManager.canRequestPackageInstalls()) {
                openingPermissionSettings = true
                prefs.edit().putInt("permissionCode", item.code).apply()
                activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}")))
                return
            }
            val uri = FileProvider.getUriForFile(activity, "${app.packageName}.chat-captures", file)
            activity.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                clipData = ClipData.newRawUri("APK", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (_: ActivityNotFoundException) {
            openingPermissionSettings = false
            prefs.edit().remove("permissionCode").apply()
            Toast.makeText(activity, "无法打开系统安装界面，请检查安装权限后重试", Toast.LENGTH_LONG).show()
        } catch (_: SecurityException) {
            openingPermissionSettings = false
            prefs.edit().remove("permissionCode").apply()
            Toast.makeText(activity, "系统未允许安装，请检查安装权限后重试", Toast.LENGTH_LONG).show()
        }
    }

    private fun clearWindow() {
        prompt?.dialog?.dismiss()
        prompt = null
        pauseAnnouncements(false)
    }

    override fun onActivityPaused(activity: Activity) {
        if (host !== activity) return
        openingPermissionSettings = false
        host = null
        clearWindow()
        main.removeCallbacks(stop)
        main.postDelayed(stop, 350L)
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) {}
    override fun onActivityStarted(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}
}
