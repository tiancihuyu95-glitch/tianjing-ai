package com.fantui.app

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import org.json.JSONObject
import java.util.concurrent.Executors

internal enum class VerificationAction(val codePath: String, val sessionPath: String, val emailPurpose: String? = null) {
    SMS(AppApi.smsCode, AppApi.smsLogin),
    EMAIL_LOGIN(AppApi.emailCode, AppApi.emailLogin, "login"),
    EMAIL_REGISTER(AppApi.emailCode, AppApi.emailRegister, "register");

    fun destination(address: String) = JSONObject().put("address", address).put("purpose", emailPurpose)
}

internal object AccountApi {
    private val workers = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())
    private fun prefs(c: Context) = c.getSharedPreferences("app_session", Context.MODE_PRIVATE)
    private const val EXPIRY = "sessionExpiresAtMs"
    private var expiryCheck: Runnable? = null

    @Synchronized fun token(c: Context): String {
        val preferences = prefs(c)
        val token = preferences.getString("token", "").orEmpty()
        val deadline = preferences.getLong(EXPIRY, 0)
        if (token.isNotEmpty() && deadline > 0 && System.currentTimeMillis() >= deadline) {
            clear(c, token)
            return ""
        }
        return token
    }

    @Synchronized fun profile(c: Context): JSONObject {
        if (token(c).isEmpty()) return JSONObject()
        return JSONObject(prefs(c).getString("profile", "{}") ?: "{}")
    }

    // Handler delays pause in deep sleep. Recheck the persisted deadline on launch and resume.
    @Synchronized fun checkExpiry(c: Context) {
        expiryCheck?.let(main::removeCallbacks)
        expiryCheck = null
        if (token(c).isEmpty()) return
        val deadline = prefs(c).getLong(EXPIRY, 0)
        if (deadline > 0) {
            val app = c.applicationContext
            val check = Runnable { checkExpiry(app) }
            expiryCheck = check
            main.postDelayed(check, (deadline - System.currentTimeMillis()).coerceAtLeast(0))
        }
    }

    fun restore(c: Context) {
        checkExpiry(c)
        // Older installations already have a token but never stored its deadline.
        if (token(c).isNotEmpty() && prefs(c).getLong(EXPIRY, 0) == 0L) {
            async({ refresh(c.applicationContext) }) {}
        }
    }

    fun onSignedOut(owner: AppCompatActivity, action: () -> Unit) {
        val preferences = prefs(owner)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { store, key ->
            if (key == "token" && store.getString("token", "").isNullOrEmpty()) {
                main.post {
                    if (!owner.isFinishing && !owner.isDestroyed && token(owner).isEmpty()) action()
                }
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                preferences.unregisterOnSharedPreferenceChangeListener(listener)
            }
        })
    }

    fun imageUrl(path: String) = if (path.startsWith("/api/")) AppApi.url(path) else path

    private val uploadedImagePath = Regex("""(?:.*/)?tianjing/media/([a-f0-9]{64})\.(?:png|jpg|webp)""")

    private val ossSignatureParams = setOf(
        "x-oss-signature", "x-oss-signature-version", "x-oss-credential", "x-oss-date",
        "x-oss-expires", "x-oss-security-token", "x-oss-additional-headers",
    )

    // An OSS signature expires after five minutes. Cache by the uploaded bytes and fetch
    // through the public image route, which issues a fresh redirect on a cache miss.
    fun versionedImageUrl(url: String, publicImagePath: String): String {
        if (!url.startsWith("https://", ignoreCase = true)) return imageUrl(url)
        val uri = Uri.parse(url)
        val digest = uploadedImagePath.matchEntire(uri.encodedPath.orEmpty())?.groupValues?.get(1)
        if (digest == null || uri.getQueryParameter("x-oss-signature").isNullOrEmpty()) return url
        if (!ossSignatureParams.containsAll(uri.queryParameterNames)) return url
        return AppApi.url("$publicImagePath?v=$digest")
    }

    fun carrierAppKey() = AppApi.request(AppApi.phoneConfig).getString("appKey")

    fun checkEmail(action: VerificationAction, address: String) {
        AppApi.request(AppApi.emailCheck, action.destination(address))
    }

    fun sendLoginCode(action: VerificationAction, address: String): Long =
        AppApi.request(action.codePath, action.destination(address)).getLong("retryAfter")

    fun loginByCode(context: Context, action: VerificationAction, address: String, code: String) {
        login(context, action.sessionPath, JSONObject().put("address", address).put("code", code))
    }

    fun loginByCarrier(context: Context, token: String, opToken: String, operator: String) {
        login(context, AppApi.phoneLogin, JSONObject().put("token", token).put("opToken", opToken).put("operator", operator))
    }

    fun agreement(privacy: Boolean): String = AppApi.request(AppApi.config)
        .getJSONObject("basic").optString(if (privacy) "privacyPolicy" else "userAgreement")

    fun <T> async(work: () -> T, done: (Result<T>) -> Unit) {
        workers.execute {
            val result = runCatching(work)
            main.post { done(result) }
        }
    }

    private fun login(c: Context, path: String, payload: JSONObject) {
        val device = listOf(Build.BRAND, Build.MODEL).filter { it.isNotBlank() }.distinct().joinToString(" ").take(128)
        val requestedAt = System.currentTimeMillis()
        val session = AppApi.request(path, payload.put("device", device))
        val token = session.getString("token")
        val profile = try {
            AppApi.request(AppApi.me, token = token)
        } catch (error: Exception) {
            runCatching { AppApi.request(AppApi.logout, JSONObject(), token) }
            throw error
        }
        val deadline = profile.optLong(EXPIRY).takeIf { it > 0 }
            ?: (requestedAt + session.getLong("expiresIn") * 1000L)
        synchronized(this) {
            prefs(c).edit().remove("accountBan").putString("token", token).putString("profile", profile.toString())
                .putLong(EXPIRY, deadline).apply()
            checkExpiry(c)
        }
    }

    fun refresh(c: Context) {
        val key = token(c)
        if (key.isEmpty()) return
        authenticated(c, key) { AppApi.request(AppApi.me, token = key) }
    }

    fun update(c: Context, body: JSONObject) {
        val key = token(c)
        authenticated(c, key) { AppApi.request(AppApi.me, body, key, "PATCH") }
    }

    fun sendBindCode(c: Context, address: String): Long {
        val key = token(c)
        if (key.isBlank()) throw AppApi.ApiError(401, "请先登录")
        return try {
            AppApi.request(AppApi.bindPhoneCode, JSONObject().put("address", address), key).getLong("retryAfter")
        } catch (error: AppApi.ApiError) {
            if (error.status == 401) clear(c, key)
            throw error
        }
    }

    fun bindPhone(c: Context, address: String, code: String) {
        val key = token(c)
        authenticated(c, key) {
            AppApi.request(AppApi.bindPhone, JSONObject().put("address", address).put("code", code), key)
        }
    }

    fun avatarJpeg(c: Context, uri: Uri): ByteArray {
        val loader = com.bumptech.glide.Glide.with(c.applicationContext)
        val target = loader.asBitmap().load(uri).submit(512, 512)
        return try {
            java.io.ByteArrayOutputStream().use { out ->
                check(target.get().compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out))
                out.toByteArray()
            }
        } finally { loader.clear(target) }
    }

    fun request(c: Context, key: String, path: String, body: JSONObject?): JSONObject {
        return authorized(c, key) { AppApi.request(path, body, key) }
    }

    fun <T> authorized(c: Context, key: String, call: () -> T): T {
        if (key.isEmpty() || token(c) != key) throw AppApi.ApiError(401, "请重新登录")
        return try {
            call()
        } catch (error: AppApi.ApiError) {
            if (error.status == 401) clear(c, key)
            throw error
        }
    }

    private fun authenticated(c: Context, key: String, call: () -> JSONObject) {
        if (key.isEmpty()) throw AppApi.ApiError(401, "请先登录")
        try {
            val data = call()
            synchronized(this) {
                if (token(c) == key) {
                    val edit = prefs(c).edit().putString("profile", data.toString())
                    val deadline = data.optLong(EXPIRY)
                    if (deadline > 0) edit.putLong(EXPIRY, deadline)
                    edit.apply()
                    checkExpiry(c)
                }
            }
        } catch (e: AppApi.ApiError) {
            if (e.status == 401) clear(c, key)
            throw e
        }
    }

    @Synchronized private fun clear(c: Context, key: String) {
        val preferences = prefs(c)
        if (preferences.getString("token", "") != key) return
        expiryCheck?.let(main::removeCallbacks)
        expiryCheck = null
        preferences.edit().remove("accountBan").remove("token").remove("profile").remove(EXPIRY).apply()
        main.post { ChatReplyTasks.signedOut(key) }
    }

    fun sessionRejected(c: Context, token: String) = clear(c, token)

    fun logout(c: Context) {
        val key = token(c)
        if (key.isEmpty()) return
        try { AppApi.request(AppApi.logout, JSONObject(), key) } catch (e: AppApi.ApiError) { if (e.status != 401) throw e }
        clear(c, key)
    }
}

// Capture the session at the tap, before this request enters the worker queue.
internal fun android.view.View.accountRequest(
    path: String, body: JSONObject? = null, done: (Result<JSONObject>) -> Unit,
) {
    val app = context.applicationContext
    val key = AccountApi.token(app)
    AccountApi.async({ AccountApi.request(app, key, path, body) }) { result ->
        if (isAttachedToWindow && key.isNotEmpty() && AccountApi.token(app) == key) done(result)
    }
}

internal fun Throwable.accountMessage() =
    (this as? AppApi.ApiError)?.message ?: "网络连接失败，请重试"
