package com.fantui.app

import android.content.Context
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged

internal class CouponPage(
    context: Context,
    onBack: () -> Unit,
) : ProfileFormPage(context, R.drawable.profile_form_coupon) {
    private val status = formLabel("", 12f, secondary).apply {
        visibility = GONE
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val input = EditText(context).apply {
        id = R.id.redemption_input
        hint = "请输入优惠码"
        setSingleLine()
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_DONE
        filters = arrayOf(InputFilter.LengthFilter(24))
        doAfterTextChanged { status.visibility = GONE }
        setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_DONE) {
                submit()
                true
            } else false
        }
    }

    private val action = formAction("立即兑换", ::submit)
    private val wallet = formLabel("", 13f, secondary).apply { setLineSpacing(dp(4).toFloat(), 1f) }
    private var revision = 0

    init {
        addToolbar("优惠码") {
            hideKeyboard()
            onBack()
        }
        addForm {
            addFormHeading("兑换优惠码", "输入优惠码，领取适用优惠")
            addView(formField(ProfileIcon.TICKET, input), formRow(44))
            addView(formLabel("支持 6–24 位字母或数字", 12f, secondary), formRow(13).apply {
                marginStart = dp(4)
            })
            addView(action, formRow(46))
            addView(status, formRow(10))
            addView(wallet, formRow(14))
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        loadWallet()
    }

    private fun discount(points: Int) = java.math.BigDecimal.valueOf(points.toLong(), 3)
        .stripTrailingZeros().toPlainString() + " 折"

    private fun loadWallet() {
        val current = ++revision
        accountRequest(AppApi.coupons) { result ->
            if (current != revision) return@accountRequest
            result.onSuccess { data ->
                val items = data.getJSONArray("items")
                wallet.text = (0 until items.length()).joinToString("\n") {
                    val item = items.getJSONObject(it)
                    val state = if (item.optBoolean("available")) discount(item.getInt("payBasisPoints")) else "不可用"
                    "${item.getString("code")}  ·  $state"
                }
                wallet.setTextIsSelectable(items.length() > 0)
                wallet.setOnClickListener(null)
            }.onFailure {
                wallet.text = "优惠列表加载失败，点击重试"
                wallet.setOnClickListener { loadWallet() }
            }
        }
    }

    private fun submit() {
        if (!action.isEnabled) return
        val code = input.text.toString().trim().uppercase(java.util.Locale.ROOT)
        status.visibility = VISIBLE
        if (!CODE_PATTERN.matches(code)) {
            status.text = if (code.isBlank()) "请输入优惠码" else "请检查优惠码格式"
            input.requestFocus()
            return
        }
        hideKeyboard()
        input.isEnabled = false
        action.isEnabled = false
        status.text = "正在领取…"
        accountRequest(AppApi.coupons, org.json.JSONObject().put("code", code)) { result ->
            action.isEnabled = true
            input.isEnabled = true
            result.onSuccess {
                status.text = if (it.getBoolean("newlyClaimed")) "领取成功 · ${discount(it.getInt("payBasisPoints"))}" else "你已领取过这个优惠码"
                loadWallet()
            }.onFailure { status.text = it.accountMessage() }
        }
    }

    private fun hideKeyboard() {
        ViewCompat.getWindowInsetsController(this)?.hide(WindowInsetsCompat.Type.ime())
        requestFocus()
    }

    private companion object {
        val CODE_PATTERN = Regex("[A-Z0-9]{6,24}")
    }
}
