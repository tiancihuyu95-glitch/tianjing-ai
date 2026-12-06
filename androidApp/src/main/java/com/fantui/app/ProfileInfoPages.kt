package com.fantui.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

internal class AgencyApplicationPage(context: Context, onBack: () -> Unit) :
    ProfileFormPage(context, R.drawable.profile_form_agency) {
    private val status = formLabel("", 12f, secondary).apply {
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val applicant = field("称呼", 30)
    private val contact = field("联系方式", 120)
    private val submit = formAction("提交申请", ::send)
    private var loading = true

    init {
        addToolbar("申请代理") { hideKeyboard(); onBack() }
        applicant.imeOptions = EditorInfo.IME_ACTION_NEXT
        contact.imeOptions = EditorInfo.IME_ACTION_DONE
        contact.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_DONE) { send(); true } else false
        }
        addForm {
            addFormHeading("代理申请", "填写称呼与联系方式，提交后可在这里查看审核进度")
            addView(formField(ProfileIcon.PERSON, applicant), formRow(44))
            addView(formField(ProfileIcon.CHAT, contact), formRow(13))
            addView(submit, formRow(39))
            addView(status, formRow(12))
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        load()
    }

    private fun field(label: String, limit: Int) = AppCompatEditText(context).apply {
        hint = label
        setSingleLine()
        filters = arrayOf(InputFilter.LengthFilter(limit))
    }

    private fun load() {
        loading = true
        submit.isEnabled = false
        status.text = "正在查询申请…"
        status.setOnClickListener(null)
        accountRequest(AppApi.agencyApplication) { result ->
            result.onSuccess(::showApplication).onFailure {
                status.text = "${it.accountMessage()} · 点击重试"
                status.setOnClickListener { load() }
            }
        }
    }

    private fun showApplication(data: org.json.JSONObject) {
        loading = false
        val state = data.optString("status")
        val editable = state != "pending" && state != "approved"
        for (field in listOf(applicant, contact, submit)) field.isEnabled = editable
        val note = data.optString("reason")
        applicant.setText(note.takeIf { it.startsWith("称呼：") }?.removePrefix("称呼：").orEmpty())
        contact.setText(data.optString("contact"))
        status.text = when (state) {
            "pending" -> "申请已提交，等待审核"
            "approved" -> "代理申请已通过"
            "rejected" -> listOf("申请未通过", data.optString("reviewNote")).filter { it.isNotBlank() }.joinToString(" · ")
            else -> ""
        }
    }

    private fun send() {
        if (loading || !submit.isEnabled) return
        if (applicant.text.isNullOrBlank()) { applicant.error = "请输入称呼"; return }
        if (contact.text.isNullOrBlank()) { contact.error = "请输入联系方式"; return }
        hideKeyboard()
        loading = true
        submit.isEnabled = false
        status.text = "提交中…"
        val body = org.json.JSONObject().put("reason", "称呼：${applicant.text.toString().trim()}").put("contact", contact.text.toString().trim())
        accountRequest(AppApi.submitAgency, body) { result ->
            result.onSuccess(::showApplication).onFailure {
                loading = false
                submit.isEnabled = true
                status.text = it.accountMessage()
            }
        }
    }

    private fun hideKeyboard() {
        ViewCompat.getWindowInsetsController(this)?.hide(WindowInsetsCompat.Type.ime())
        requestFocus()
    }
}

internal class ProfileFaqPage(context: Context, onBack: () -> Unit) : ProfileSubpageView(context) {
    private val secondary = if (dark) 0xffbec3ce.toInt() else 0xff576781.toInt()

    private val group = LinearLayout(context).apply {
        orientation = VERTICAL
        background = rounded(context.getColor(R.color.card_background), dp(10))
        clipToOutline = true
    }

    init {
        addToolbar(context.getString(R.string.profile_faq), onBack)
        addView(ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(group, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(14), dp(8), dp(14), dp(18))
            })
        }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        load()
    }

    private fun load() {
        showStatus("正在加载…")
        AccountApi.async({
            val rows = AppApi.list(AppApi.faqs)
            (0 until rows.length()).map { i ->
                val row = rows.getJSONObject(i)
                row.getString("question") to row.getString("answer")
            }
        }) { result ->
            if (!isAttachedToWindow) return@async
            result.onSuccess { questions ->
                group.removeAllViews()
                if (questions.isEmpty()) showStatus("暂无常见问题")
                questions.forEachIndexed { index, (question, answer) ->
                    if (index > 0) group.addView(View(context).apply {
                        setBackgroundColor(context.getColor(R.color.card_divider))
                    }, LayoutParams(LayoutParams.MATCH_PARENT, 1).apply { setMargins(dp(15), 0, dp(15), 0) })
                    group.addView(questionRow(question, answer))
                }
            }.onFailure { showStatus("加载失败，点击重试", ::load) }
        }
    }

    private fun showStatus(message: String, retry: (() -> Unit)? = null) {
        group.removeAllViews()
        group.addView(context.infoText(message, 14f, secondary).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(64)
            if (retry != null) setOnClickListener { retry() }
        })
    }

    private fun questionRow(question: String, answer: String) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val detail = context.infoText(answer, 13f, secondary).apply {
            visibility = GONE
            setLineSpacing(dp(4).toFloat(), 1f)
            setPadding(dp(15), 0, dp(15), dp(14))
        }
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(49)
            setPadding(dp(15), dp(10), dp(15), dp(10))
            addView(context.infoText(question, 14f, ink, 620),
                LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            val chevron = ImageView(context).apply {
                setImageDrawable(ProfileIcon.CHEVRON_DOWN.drawable(secondary, dp(15)))
                scaleType = ImageView.ScaleType.CENTER
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            addView(chevron, LayoutParams(dp(20), dp(20)).apply { marginStart = dp(10) })
            background = RippleDrawable(ColorStateList.valueOf(0x2085a5ec), null, rounded(Color.WHITE, 0))
            isFocusable = true
            setOnClickListener {
                val expand = detail.visibility != VISIBLE
                detail.visibility = if (expand) VISIBLE else GONE
                chevron.rotation = if (expand) 180f else 0f
            }
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(detail, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }
}

private fun Context.infoText(value: String, size: Float, color: Int, weight: Int = 500) = TextView(this).apply {
    text = value
    textSize = size
    setTextColor(color)
    typeface = AppTypography.face(context, weight)
    includeFontPadding = false
}

private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radius.toFloat()
}
