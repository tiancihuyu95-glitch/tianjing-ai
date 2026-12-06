package com.fantui.app

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import org.json.JSONObject
import java.util.UUID

internal class FeedbackActivity : AppCompatActivity() {
    private val submission by lazy { ViewModelProvider(this)[Submission::class.java] }
    private val legacyDraft by lazy { getSharedPreferences("profile", MODE_PRIVATE) }
    private lateinit var input: EditText

    internal class Submission(private val saved: SavedStateHandle) : ViewModel() {
        val state = MutableLiveData<State>(State.Editing)

        fun send(content: String, token: String) {
            if (state.value is State.Sending || state.value is State.Sent) return
            val key = if (content == saved.get<String>("lastContent")) saved.get<String>("key") else null
            val requestKey = key ?: UUID.randomUUID().toString()
            saved["key"] = requestKey
            saved["lastContent"] = content
            state.value = State.Sending
            AccountApi.async({
                if (token.isEmpty()) GuestFeedbackReceipts.remember(KRApplication.application, requestKey)
                AppApi.request(AppApi.feedback, JSONObject().put("requestKey", requestKey).put("content", content), token)
            }) { result ->
                state.value = result.fold({ State.Sent }, { State.Failed(it.accountMessage()) })
            }
        }
    }

    internal sealed interface State {
        data object Editing : State
        data object Sending : State
        data object Sent : State
        data class Failed(val message: String) : State
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        val back = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (submission.state.value !is State.Sending) finish()
            }
        }
        onBackPressedDispatcher.addCallback(this, back)
        val page = object : ProfileSubpageView(this@FeedbackActivity) {
            init {
                setBackgroundColor(pageSurface)
                addSettingsToolbar("一键反馈", R.drawable.settings_icon_back, back::handleOnBackPressed)
                val form = android.widget.LinearLayout(context).apply {
                    orientation = VERTICAL
                    setPadding(dp(18), dp(10), dp(18), dp(20))
                }
                val hintColor = if (dark) 0xffaabbd4.toInt() else 0xff5c6d87.toInt()
                input = EditText(context).apply {
                    hint = "描述你遇到的问题或建议"
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    gravity = Gravity.TOP or Gravity.START
                    setTextColor(ink)
                    setHintTextColor(hintColor)
                    textSize = 15f
                    typeface = AppTypography.face(context)
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    filters = arrayOf(InputFilter.LengthFilter(800))
                    minLines = 6
                    maxLines = 12
                    background = GradientDrawable().apply {
                        cornerRadius = dp(8).toFloat()
                        setColor(context.getColor(R.color.card_background))
                        setStroke(dp(1), surfaceOutline)
                    }
                    setText(savedInstanceState?.getString("draft") ?: legacyDraft.getString("feedback", ""))
                }
                form.addView(input)
                val detail = TextView(context).apply {
                    setTextColor(hintColor)
                    textSize = 12f
                    gravity = Gravity.END
                    setPadding(0, dp(7), 0, dp(14))
                }
                form.addView(detail)
                val errorLabel = TextView(context).apply {
                    setTextColor(ink)
                    accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                    setPadding(0, 0, 0, dp(10))
                    visibility = GONE
                }
                form.addView(errorLabel)
                val submit = Button(context).apply {
                    text = "提交反馈"
                    textSize = 15f
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setColor(0xff2468cb.toInt()) }
                    setOnClickListener {
                        WindowCompat.getInsetsController(window, this).hide(WindowInsetsCompat.Type.ime())
                        submission.send(input.text.toString().trim(), AccountApi.token(context))
                    }
                }
                fun updateForm() {
                    detail.text = "${input.length()} / 800"
                    val sending = submission.state.value is State.Sending
                    submit.isEnabled = !sending && input.text.isNotBlank()
                    submit.alpha = if (submit.isEnabled) 1f else 0.55f
                    submit.text = if (sending) "正在提交…" else "提交反馈"
                    input.isEnabled = !sending
                }
                input.doAfterTextChanged { errorLabel.visibility = GONE; updateForm() }
                form.addView(submit, LayoutParams(MATCH_PARENT, dp(48)))
                if (AccountApi.token(context).isEmpty()) {
                    form.addView(TextView(context).apply {
                        text="查看本机反馈记录";gravity=Gravity.CENTER;setTextColor(ink);isFocusable=true
                        setOnClickListener { GuestFeedbackReceipts.open(this@FeedbackActivity) }
                    }, LayoutParams(MATCH_PARENT,dp(44)))
                }
                addView(ScrollView(context).apply { addView(form) }, LayoutParams(MATCH_PARENT, 0, 1f))
                submission.state.observe(this@FeedbackActivity) { state ->
                    updateForm()
                    errorLabel.text = (state as? State.Failed)?.message
                    errorLabel.visibility = if (state is State.Failed) VISIBLE else GONE
                    if (state is State.Sent) {
                        legacyDraft.edit().remove("feedback").apply()
                        Toast.makeText(context, "反馈已提交", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                }
            }
        }
        setContentView(page)
        window.styleNavigationBar(isDarkTheme)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !isDarkTheme
        ViewCompat.setOnApplyWindowInsetsListener(page) { _, insets ->
            page.applyInsets(insets.getInsets(WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime()))
            insets
        }
        ViewCompat.requestApplyInsets(page)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("draft", input.text.toString())
        super.onSaveInstanceState(outState)
    }
}
