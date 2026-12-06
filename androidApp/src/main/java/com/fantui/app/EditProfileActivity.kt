package com.fantui.app

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.SystemClock
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.bumptech.glide.Glide
import org.json.JSONObject

private enum class EditField(val title: String) {
    OVERVIEW("编辑资料"), NAME("编辑昵称"), BIO("编辑简介"), PHONE("绑定号码")
}

internal class EditProfileActivity : AppCompatActivity() {
    private lateinit var page: EditorPage
    private var field = EditField.OVERVIEW
    private var waitingForLogin = false
    private var loaded = false
    private var pending = false
    private var retryAt = 0L
    private var retryPhone = ""
    private var timer: TextView? = null
    private val tick = object : Runnable {
        override fun run() {
            val button = timer ?: return
            val seconds = ((retryAt - SystemClock.elapsedRealtime() + 999) / 1000).coerceAtLeast(0)
            button.isEnabled = seconds == 0L
            button.alpha = if (button.isEnabled) 1f else 0.55f
            button.text = if (seconds == 0L) "获取验证码" else "${seconds} 秒后重发"
            if (seconds > 0) button.postDelayed(this, 250)
        }
    }
    private val pickPhoto = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri?.scheme == "content") {
            request(R.string.account_saving_profile, {
                val bytes = AccountApi.avatarJpeg(this, uri)
                val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
                AccountApi.update(this, JSONObject().put("avatarImage", "data:image/jpeg;base64,$encoded"))
            }) { saved() }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        supportFragmentManager.setFragmentResultListener(SignOutDialog.TAG, this) { _, _ ->
            request(R.string.account_logging_out, { AccountApi.logout(this) }) { finish() }
        }
        AccountApi.onSignedOut(this) { finish() }
        waitingForLogin = savedInstanceState?.getBoolean("waiting") ?: false
        retryAt = savedInstanceState?.getLong("retryAt") ?: 0
        retryPhone = savedInstanceState?.getString("retryPhone").orEmpty()
        field = EditField.valueOf(savedInstanceState?.getString("field") ?: EditField.OVERVIEW.name)
        render(field, savedInstanceState?.getString("draft"))
        window.styleNavigationBar(isDarkTheme)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !isDarkTheme
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = back()
        })
    }

    override fun onResume() {
        super.onResume()
        if (AccountApi.token(this).isBlank()) {
            if (waitingForLogin || loaded) finish()
            else {
                waitingForLogin = true
                LoginActivity.open(this)
            }
            return
        }
        waitingForLogin = false
        if (!loaded) {
            loaded = true
            request(R.string.account_loading_profile, { AccountApi.refresh(this) }) {
                if (field == EditField.OVERVIEW) render(EditField.OVERVIEW)
            }
        }
    }

    private fun back() {
        if (pending) return
        if (field == EditField.OVERVIEW) finish() else render(EditField.OVERVIEW)
    }

    private fun render(next: EditField, draft: String? = null) {
        if (::page.isInitialized) WindowCompat.getInsetsController(window, page).hide(WindowInsetsCompat.Type.ime())
        timer?.removeCallbacks(tick)
        timer = null
        field = next
        page = EditorPage(next, draft)
        setContentView(page)
        ViewCompat.setOnApplyWindowInsetsListener(page) { _, insets ->
            page.applyInsets(insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime()))
            insets
        }
        ViewCompat.requestApplyInsets(page)
    }

    private fun <T> request(message: Int, work: () -> T, success: (T) -> Unit) {
        if (pending) return
        pending = true
        runAccountRequest(message, work) { result ->
            pending = false
            if (isFinishing || isDestroyed) return@runAccountRequest
            result.fold(success) { error ->
                Toast.makeText(this, error.localizedMessage ?: "操作失败，请重试", Toast.LENGTH_LONG).show()
                if (AccountApi.token(this).isEmpty()) finish()
            }
        }
    }

    private fun saved() {
        render(EditField.OVERVIEW)
        Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("field", field.name)
        outState.putString("draft", page.input?.text?.toString())
        outState.putBoolean("waiting", waitingForLogin)
        outState.putLong("retryAt", retryAt)
        outState.putString("retryPhone", retryPhone)
    }

    override fun onDestroy() {
        timer?.removeCallbacks(tick)
        super.onDestroy()
    }

    private inner class EditorPage(mode: EditField, draft: String?) : ProfileSubpageView(this@EditProfileActivity) {
        private val secondary = if (dark) 0xffaab4c3.toInt() else 0xff637084.toInt()
        private val accent = if (dark) 0xff9bbdff.toInt() else 0xff245dcc.toInt()
        private val rows = LinearLayout(context).apply { orientation = VERTICAL }
        private val profile = AccountApi.profile(context)
        var input: EditText? = null
            private set

        init {
            setBackgroundColor(if (mode == EditField.OVERVIEW || dark) pageSurface else Color.WHITE)
            addSettingsToolbar(mode.title, R.drawable.settings_icon_back, ::back)
            val scroll = ScrollView(context).apply {
                isVerticalScrollBarEnabled = false
                addView(rows)
            }
            addView(scroll, LayoutParams(MATCH_PARENT, 0, 1f))
            when (mode) {
                EditField.OVERVIEW -> overview()
                EditField.NAME, EditField.BIO -> textEditor(mode, draft)
                EditField.PHONE -> phoneEditor(draft)
            }
        }

        private fun label(value: String, size: Float, color: Int = ink) = TextView(context).apply {
            text = value
            textSize = size
            typeface = AppTypography.face(context, 500)
            setTextColor(color)
            gravity = Gravity.CENTER_VERTICAL
        }

        private fun View.action(onClick: () -> Unit) {
            background = RippleDrawable(ColorStateList.valueOf(if (dark) 0x22ffffff else 0x10000000), null, android.graphics.drawable.ColorDrawable(Color.WHITE))
            setOnClickListener { onClick() }
        }

        private fun LinearLayout.rule(inset: Int = 20) {
            addView(View(context).apply { setBackgroundColor(context.getColor(R.color.card_divider)) },
                LayoutParams(MATCH_PARENT, 1).apply { setMargins(dp(inset), 0, dp(inset), 0) })
        }

        private fun LinearLayout.row(title: String, value: View, height: Int = 58, onClick: (() -> Unit)? = null) {
            if (childCount > 0) rule(16)
            val line = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(6), dp(16), dp(6))
                minimumHeight = dp(height)
                addView(label(title, 16f), LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
                addView(LinearLayout(context).apply {
                    gravity = Gravity.END or Gravity.CENTER_VERTICAL
                    addView(value)
                }, LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(12) })
                if (onClick != null) {
                    addView(ImageView(context).apply { setImageDrawable(ProfileIcon.CHEVRON.drawable(secondary, dp(14))) },
                        LayoutParams(dp(14), dp(18)).apply { marginStart = dp(8) })
                    action(onClick)
                }
            }
            addView(line, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }

        private fun value(text: String) = label(text, 14f, secondary).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }

        private fun overview() {
            val avatar = ImageView(context).apply {
                layoutParams = LayoutParams(dp(52), dp(52))
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(surfaceOutline) }
                clipToOutline = true
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = "当前头像"
            }
            val path = profile.optString("avatar")
            Glide.with(this@EditProfileActivity).load(path.takeIf { it.isNotBlank() }?.let(AccountApi::imageUrl))
                .circleCrop().placeholder(R.drawable.profile_avatar_thumbnail).fallback(R.drawable.profile_avatar_thumbnail)
                .error(R.drawable.profile_avatar_thumbnail).into(avatar)
            val details = LinearLayout(context).apply {
                orientation = VERTICAL
                background = GradientDrawable().apply {
                    setColor(context.getColor(R.color.card_background))
                    cornerRadius = dp(8).toFloat()
                    setStroke(1, surfaceOutline)
                }
                clipToOutline = true
                row("头像", avatar, 80) { pickPhoto.launch(arrayOf("image/*")) }
                row("昵称", value(profile.optString("name").ifBlank { "未设置" })) { render(EditField.NAME) }
                row("用户 ID", value(profile.optString("userId").ifBlank { "—" }))
                row("简介", value(profile.optString("bio").ifBlank { "未填写" })) { render(EditField.BIO) }
                row("IP 属地", value(appRegionLabel(profile.optString("region")).ifBlank { "未获取" }))
                val phone = profile.optString("maskedPhone")
                if (phone.isBlank()) row("绑定号码", value("去绑定")) { render(EditField.PHONE) }
                else row("绑定号码", value(phone))
            }
            rows.addView(details, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                setMargins(dp(16), dp(12), dp(16), 0)
            })
            val signOut = label(getString(R.string.account_logout), 16f, if (dark) 0xffff8787.toInt() else 0xffbb3838.toInt()).apply {
                gravity = Gravity.CENTER
                action {
                    if (supportFragmentManager.findFragmentByTag(SignOutDialog.TAG) == null) {
                        SignOutDialog().showNow(supportFragmentManager, SignOutDialog.TAG)
                    }
                }
            }
            rows.addView(signOut, LayoutParams(MATCH_PARENT, dp(56)).apply { topMargin = dp(22) })
        }

        private fun editor(hintText: String, initial: String, type: Int, max: Int, multiline: Boolean = false) =
            EditText(context).apply {
                hint = hintText
                inputType = type
                setSingleLine(!multiline)
                if (multiline) { minLines = 3; maxLines = 7 }
                filters = arrayOf(InputFilter.LengthFilter(max))
                textSize = 16f
                setTextColor(ink)
                setHintTextColor(secondary)
                background = null
                gravity = Gravity.START or Gravity.TOP
                setPadding(dp(20), dp(16), dp(20), dp(12))
                setText(initial)
                setSelection(length())
                rows.addView(this, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            }

        private fun actionText(title: String, onClick: () -> Unit) = label(title, 16f, accent).apply {
            gravity = Gravity.CENTER
            action(onClick)
            rows.addView(this, LayoutParams(MATCH_PARENT, dp(52)))
        }

        private fun textEditor(mode: EditField, draft: String?) {
            val bio = mode == EditField.BIO
            val key = if (bio) "bio" else "name"
            val limit = if (bio) 200 else 80
            val fieldType = InputType.TYPE_CLASS_TEXT or (if (bio) InputType.TYPE_TEXT_FLAG_MULTI_LINE else InputType.TYPE_TEXT_VARIATION_PERSON_NAME)
            val edit = editor(if (bio) "填写个人简介" else "输入昵称", draft ?: profile.optString(key), fieldType, limit * 2, bio)
            input = edit
            rows.rule()
            actionText("保存") {
                val text = edit.text.toString().trim()
                if (!bio && text.isBlank()) edit.error = "请输入昵称"
                else if (text.codePointCount(0, text.length) > limit) edit.error = "最多 $limit 个字符"
                else request(R.string.account_saving_profile, { AccountApi.update(context, JSONObject().put(key, text)) }) { saved() }
            }
        }

        private fun phoneEditor(draft: String?) {
            val phone = editor("输入手机号", draft ?: retryPhone, InputType.TYPE_CLASS_PHONE, 11)
            input = phone
            val code = editor("输入六位短信验证码", "", InputType.TYPE_CLASS_NUMBER, 6)
            rows.rule()
            timer = actionText("获取验证码") {
                val number = phone.text.toString().trim()
                if (!validPhone(phone, number)) return@actionText
                request(R.string.account_sending_code, { AccountApi.sendBindCode(context, number) }) { seconds ->
                    retryAt = SystemClock.elapsedRealtime() + seconds * 1000L
                    retryPhone = number
                    tick.run()
                    showLoginNotice(this@EditProfileActivity.findViewById<FrameLayout>(android.R.id.content), R.string.login_code_sent, centered = true)
                }
            }
            tick.run()
            actionText("确认绑定") {
                val number = phone.text.toString().trim()
                val otp = code.text.toString()
                if (!validPhone(phone, number)) return@actionText
                if (!otp.matches(Regex("[0-9]{6}"))) { code.error = "请输入六位验证码"; return@actionText }
                request(R.string.account_saving_profile, { AccountApi.bindPhone(context, number, otp) }) { saved() }
            }
        }

        private fun validPhone(view: EditText, text: String): Boolean {
            if (text.matches(Regex("1[3-9][0-9]{9}"))) return true
            view.error = "请输入有效的中国大陆手机号"
            return false
        }
    }
}
