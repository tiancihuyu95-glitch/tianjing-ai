package com.fantui.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.SystemClock
import android.text.InputFilter
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.util.Patterns
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.widget.AppCompatButton
import androidx.appcompat.widget.AppCompatCheckBox
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.view.ViewCompat
import androidx.core.widget.doAfterTextChanged

private const val CODE_LENGTH = 6

internal enum class LoginVerificationMode(@StringRes val title: Int) {
    SMS(R.string.login_sms_signin),
    EMAIL(R.string.login_email_signin),
}

internal class LoginVerificationForm(
    context: Context,
    val mode: LoginVerificationMode,
    dark: Boolean,
    private val ink: Int,
    private val muted: Int,
    private val accent: Int,
    initialAddress: String,
    initialSentAddress: String,
    initialResendAt: Long,
    initialEmailSignIn: Boolean,
    onEmailTabChanged: (Boolean) -> Unit,
    onOpenTerms: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenEmail: (Boolean) -> Unit,
    private val onAuthenticated: () -> Unit,
) : ScrollView(context) {
    private val email = mode == LoginVerificationMode.EMAIL
    var emailSignIn = initialEmailSignIn
        private set
    private val action: VerificationAction get() = when {
        !email -> VerificationAction.SMS
        emailSignIn -> VerificationAction.EMAIL_LOGIN
        else -> VerificationAction.EMAIL_REGISTER
    }
    private val fieldFill = if (dark) 0xff25272e.toInt() else 0xf5ffffff.toInt()
    private val border = if (dark) 0xff666d7d.toInt() else 0xff8b9cb7.toInt()
    private val fieldBorder = if (dark) 0xff3c414d.toInt() else 0xffd8e2f1.toInt()
    private val requestButtonFill = if (dark) Color.WHITE else Color.BLACK
    private val requestButtonInk = if (dark) Color.BLACK else Color.WHITE
    private val requestButtonRipple = if (dark) 0x18000000 else 0x32ffffff
    private val tabTrack = if (dark) 0xff25272e.toInt() else 0xffdde7f8.toInt()
    private val errorColor = if (dark) 0xffffb4ab.toInt() else 0xffa82228.toInt()
    private var requesting = false
    private var loggingIn = false
    var lastSentAddress = initialSentAddress
        private set
    var resendAt = initialResendAt
        private set
    private val addressInput = AppCompatEditText(context).apply { id = View.generateViewId() }
    private val requestButton = button(R.string.login_request_code, requestButtonInk, 600).apply {
        textSize = 11f
        val pill = RippleDrawable(
            ColorStateList.valueOf(requestButtonRipple), shape(12, requestButtonFill), null,
        )
        background = InsetDrawable(pill, 0, dp(8), 0, dp(8))
        setPadding(dp(8), 0, dp(8), 0)
        setOnClickListener { requestCode() }
    }
    private val countdownTick = Runnable { updateRequestButton() }
    private val status = label(12f, muted).apply {
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        visibility = GONE
    }
    private val codeInput = VerificationCodeInput(context, email, fieldFill, border, ink, accent)
    private val codeSection = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        visibility = if (initialAddress.isNotEmpty() && initialAddress == initialSentAddress) VISIBLE else GONE
        addView(label(13f, ink, 600).apply {
            setText(R.string.login_verification_code)
            labelFor = codeInput.editor.id
        }, row())
        addView(codeInput, row(height = 42, top = 8))
    }
    private val consent = AppCompatCheckBox(context).apply {
        contentDescription = context.getString(R.string.login_agreement_notice,
            context.getString(R.string.login_terms_title), context.getString(R.string.login_privacy_title))
        buttonTintList = null
        buttonDrawable = context.loginAgreementMark()
        setPadding(dp(4), 0, 0, 0)
        minWidth = 0
        minimumWidth = 0
        minimumHeight = 0
        setOnCheckedChangeListener { _, _ -> clearStatus() }
    }
    val address: String get() = addressInput.text?.toString().orEmpty()
    var agreed: Boolean
        get() = consent.isChecked
        set(value) { consent.isChecked = value }

    init {
        isFillViewport = true
        isVerticalScrollBarEnabled = false
        isFocusableInTouchMode = true
        descendantFocusability = FOCUS_BEFORE_DESCENDANTS

        val addressField = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(14), 0, dp(8), 0)
            background = fieldBackground(false)
            if (!email) {
                addView(label(13f, ink, 620).apply {
                    text = "+86"
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                addView(View(context).apply { setBackgroundColor(fieldBorder) },
                    LinearLayout.LayoutParams(dp(1), dp(15)).apply {
                        marginStart = dp(9)
                        marginEnd = dp(8)
                    })
            }
            addView(addressInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
            addView(requestButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT).apply {
                marginStart = dp(10)
            })
        }
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(21), dp(if (email) 3 else 13), dp(21), dp(24))
            val accountHint = label(12f, muted).apply {
                setText(if (email) R.string.login_email_account_hint else R.string.login_sms_account_hint)
                setPadding(dp(2), 0, dp(2), 0)
                visibility = if (!email || emailSignIn) VISIBLE else GONE
            }
            val submitButton = button(if (email && !emailSignIn) R.string.login_create_account else R.string.login_submit_signin,
                Color.WHITE, 650).apply {
                stateListAnimator = null
                background = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(0xff255de2.toInt(), 0xff4254d1.toInt()),
                ).apply { cornerRadius = dp(22).toFloat() }
                setOnClickListener { submit() }
            }
            if (email) addView(emailTabs {
                submitButton.setText(if (emailSignIn) R.string.login_submit_signin else R.string.login_create_account)
                accountHint.visibility = if (emailSignIn) VISIBLE else GONE
                onEmailTabChanged(emailSignIn)
            }, row(height = 42))
            addView(label(13f, ink, 600).apply {
                setText(if (email) R.string.login_email_address else R.string.login_phone_number)
                labelFor = addressInput.id
            }, row(top = if (email) 22 else 8))
            addView(addressField, row(height = 40, top = 8))
            addView(accountHint, row(top = 8))
            addView(codeSection, row(top = 18))
            addView(agreementRow(onOpenTerms, onOpenPrivacy), row(top = 16))
            addView(status, row(top = 4))
            addView(submitButton, row(height = 42, top = 10))
            if (!email) addView(button(R.string.login_email_method, accent, 500).apply {
                textSize = 13f
                stateListAnimator = null
                background = null
                setOnClickListener { if (!requesting && !loggingIn) onOpenEmail(agreed) }
            }, row(height = 44, top = 4))
        }
        addressInput.apply {
            setSingleLine()
            inputType = if (email) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                else InputType.TYPE_CLASS_PHONE
            imeOptions = EditorInfo.IME_ACTION_DONE
            hint = context.getString(if (email) R.string.login_email_placeholder else R.string.login_phone_placeholder)
            textSize = 14f
            includeFontPadding = false
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            typeface = AppTypography.face(context, 500)
            setTextColor(ink)
            setHintTextColor(muted)
            setPadding(0, 0, 0, 0)
            ViewCompat.setBackgroundTintList(this, null)
            background = null
            setOnFocusChangeListener { _, hasFocus -> addressField.background = fieldBackground(hasFocus) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                setAutofillHints(if (email) View.AUTOFILL_HINT_EMAIL_ADDRESS else View.AUTOFILL_HINT_PHONE)
            }
            setText(initialAddress)
            setOnEditorActionListener { _, action, _ ->
                if (action != EditorInfo.IME_ACTION_NEXT) return@setOnEditorActionListener false
                focusInput(codeInput.editor)
                true
            }
            doAfterTextChanged {
                updateDestination()
                clearStatus()
            }
        }
        codeInput.editor.apply {
            setOnEditorActionListener { _, action, _ ->
                if (action != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
                submit()
                true
            }
            doAfterTextChanged { clearStatus() }
        }
        addView(object : FrameLayout(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val maxWidth = minOf(MeasureSpec.getSize(widthMeasureSpec), dp(400))
                content.layoutParams.width = maxWidth
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            }
        }.apply {
            addView(content, FrameLayout.LayoutParams(dp(400), LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun emailTabs(onChange: () -> Unit) = LinearLayout(context).apply {
        setPadding(dp(3), dp(3), dp(3), dp(3))
        background = shape(21, tabTrack)
        val login = button(R.string.login_email_signin, muted, 540)
        val tabs = listOf(login, button(R.string.login_email_signup, muted, 540))
        fun render() {
            for (tab in tabs) {
                val selected = (tab === login) == emailSignIn
                tab.isSelected = selected
                tab.setTextColor(if (selected) Color.WHITE else muted)
                tab.typeface = AppTypography.face(context, if (selected) 640 else 540)
                tab.background = if (selected) shape(18, 0xff2861d4.toInt()) else null
            }
            onChange()
        }
        for (tab in tabs) {
            tab.stateListAnimator = null
            tab.textSize = 13f
            tab.setOnClickListener {
                if (tab.isSelected || requesting || loggingIn) return@setOnClickListener
                emailSignIn = tab === login
                clearStatus()
                render()
            }
            addView(tab, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        render()
    }

    private fun agreementRow(onOpenTerms: () -> Unit, onOpenPrivacy: () -> Unit) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(consent, LinearLayout.LayoutParams(dp(24), dp(44)))
        val terms = context.getString(R.string.login_terms_title)
        val privacy = context.getString(R.string.login_privacy_title)
        val notice = context.getString(R.string.login_agreement_notice, terms, privacy)
        val bodyColor = context.getColor(R.color.login_agreement)
        val linkColor = context.getColor(R.color.login_agreement_link)
        addView(label(12f, bodyColor).apply {
            text = SpannableString(notice).apply {
                fun link(value: String, color: Int, underline: Boolean, onClick: () -> Unit) {
                    val start = notice.indexOf(value)
                    if (start < 0 || value.isEmpty()) return
                    setSpan(object : ClickableSpan() {
                        override fun onClick(widget: View) = onClick()
                        override fun updateDrawState(ds: TextPaint) {
                            ds.color = color
                            ds.isUnderlineText = underline
                        }
                    }, start, start + value.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                link(notice.substringBefore('《'), bodyColor, false) { consent.toggle() }
                link("《${terms}》", linkColor, context.isDarkTheme, onOpenTerms)
                link("《${privacy}》", linkColor, context.isDarkTheme, onOpenPrivacy)
            }
            movementMethod = LinkMovementMethod.getInstance()
            highlightColor = Color.TRANSPARENT
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    }

    private fun fieldBackground(focused: Boolean) =
        shape(20, fieldFill).apply { setStroke(dp(1), if (focused) accent else fieldBorder) }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateDestination()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(countdownTick)
        super.onDetachedFromWindow()
    }

    private fun updateDestination() {
        val target = address.trim()
        recentSends[target]?.takeIf { it > SystemClock.elapsedRealtime() }?.let { deadline ->
            lastSentAddress = target
            resendAt = deadline
        }
        val sent = target.isNotEmpty() && target == lastSentAddress
        codeSection.visibility = if (sent) VISIBLE else GONE
        addressInput.imeOptions = if (sent) EditorInfo.IME_ACTION_NEXT else EditorInfo.IME_ACTION_DONE
        if (!sent) codeInput.editor.text?.clear()
        updateRequestButton()
    }

    private fun updateRequestButton() {
        removeCallbacks(countdownTick)
        val remaining = if (address.trim() == lastSentAddress) resendAt - SystemClock.elapsedRealtime() else 0L
        requestButton.isEnabled = !requesting && remaining <= 0L
        requestButton.text = when {
            requesting -> context.getString(R.string.login_code_sending)
            remaining > 0L -> context.getString(R.string.login_code_resend_in, (remaining + 999L) / 1000L)
            else -> context.getString(R.string.login_request_code)
        }
        if (remaining > 0L && isAttachedToWindow) {
            postDelayed(countdownTick, (remaining - 1L) % 1000L + 1L)
        }
    }

    private fun requestCode() {
        if (!requestButton.isEnabled || loggingIn || !validateAddress() || !validateAgreement()) return
        val target = address.trim()
        requesting = true
        clearStatus()
        updateRequestButton()
        val requestedAction = action
        (context as LoginActivity).runAccountRequest(R.string.account_sending_code, { AccountApi.sendLoginCode(requestedAction, target) }) { result ->
            requesting = false
            if (!isAttachedToWindow) return@runAccountRequest
            result.fold({ retryAfter ->
                val now = SystemClock.elapsedRealtime()
                recentSends.entries.removeAll { it.value <= now }
                lastSentAddress = target
                resendAt = now + retryAfter * 1000L
                recentSends[target] = resendAt
                updateDestination()
                if (target == address.trim() && isShown && hasWindowFocus()) {
                    focusInput(codeInput.editor)
                    val content = rootView.findViewById<FrameLayout>(android.R.id.content)
                    showLoginNotice(content, R.string.login_code_sent, centered = true)
                }
            }, { error ->
                updateRequestButton()
                if (target == address.trim()) feedback(error.localizedMessage ?: "发送失败，请重试", true)
            })
        }
    }

    private fun submit() {
        if (requesting || loggingIn || !validateAddress() || !validateAgreement()) return
        val target = address.trim()
        val code = codeInput.editor.text.toString()
        val ready = code.length == CODE_LENGTH && target == lastSentAddress
        if (!email && !ready) {
            feedback("请先获取并填写验证码", true)
            return
        }
        val requestedAction = action
        loggingIn = true
        val progress = when {
            !ready -> R.string.account_checking_email
            requestedAction == VerificationAction.EMAIL_REGISTER -> R.string.account_registering
            else -> R.string.account_logging_in
        }
        val activity = context as LoginActivity
        activity.runAccountRequest(progress, {
            if (ready) AccountApi.loginByCode(context, requestedAction, target, code)
            else AccountApi.checkEmail(requestedAction, target)
        }) { result ->
            loggingIn = false
            if (activity.isFinishing || activity.isDestroyed) return@runAccountRequest
            result.fold({
                if (ready) onAuthenticated()
                else if (address.trim() == target) feedback("请先获取并填写 6 位验证码。", true)
            }, { if (address.trim() == target) feedback(it.localizedMessage ?: "请求失败，请重试", true) })
        }
    }

    fun showCarrierFailure(reason: String) = feedback("$reason，可使用验证码登录。", true)

    private fun feedback(message: String, error: Boolean = false) {
        status.text = message
        status.setTextColor(if (error) errorColor else muted)
        status.visibility = VISIBLE
    }

    private fun validateAddress(): Boolean {
        val value = address.trim()
        val valid = if (email) Patterns.EMAIL_ADDRESS.matcher(value).matches() else MOBILE_NUMBER.matches(value)
        if (valid) return true

        focusInput(addressInput)
        showStatus(if (email) R.string.login_email_invalid else R.string.login_phone_invalid, error = true)
        return false
    }

    private fun validateAgreement(): Boolean {
        if (agreed) return true
        consent.requestRectangleOnScreen(android.graphics.Rect(0, 0, consent.width, consent.height))
        showStatus(R.string.login_agreement_required, error = true)
        return false
    }

    private fun focusInput(input: AppCompatEditText) {
        input.requestFocus()
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun clearStatus() {
        status.visibility = GONE
    }

    private fun showStatus(@StringRes message: Int, error: Boolean = false) {
        status.setTextColor(if (error) errorColor else muted)
        status.setText(message)
        status.visibility = VISIBLE
    }

    private fun label(size: Float, color: Int, weight: Int = 460) = TextView(context).apply {
        textSize = size
        setTextColor(color)
        typeface = AppTypography.face(context, weight)
        includeFontPadding = false
    }

    private fun button(@StringRes title: Int, color: Int, weight: Int) = AppCompatButton(context).apply {
        setText(title)
        textSize = 14f
        setTextColor(color)
        typeface = AppTypography.face(context, weight)
        isAllCaps = false
        includeFontPadding = false
        setPadding(0, 0, 0, 0)
        minWidth = 0
        minimumWidth = 0
        minimumHeight = 0
        ViewCompat.setBackgroundTintList(this, null)
    }

    private fun row(height: Int = LinearLayout.LayoutParams.WRAP_CONTENT, top: Int = 0) =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, if (height < 0) height else dp(height))
            .apply { topMargin = dp(top) }

    private fun shape(radius: Int, color: Int) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(color)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    private companion object {
        val MOBILE_NUMBER = Regex("1[3-9][0-9]{9}")
        val recentSends = mutableMapOf<String, Long>()
    }
}

private class VerificationCodeInput(
    context: Context,
    email: Boolean,
    private val fill: Int,
    private val border: Int,
    private val ink: Int,
    private val accent: Int,
) : FrameLayout(context) {
    private val cells = List(CODE_LENGTH) {
        TextView(context).apply {
            gravity = Gravity.CENTER
            textSize = 15f
            typeface = AppTypography.face(context, 650)
            includeFontPadding = false
            setTextColor(ink)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }

    val editor = AppCompatEditText(context).apply {
        id = View.generateViewId()
        contentDescription = context.getString(R.string.login_verification_digits)
        setSingleLine()
        inputType = InputType.TYPE_CLASS_NUMBER
        filters = arrayOf(InputFilter.LengthFilter(CODE_LENGTH))
        imeOptions = EditorInfo.IME_ACTION_DONE
        background = null
        setPadding(0, 0, 0, 0)
        setTextColor(Color.TRANSPARENT)
        highlightColor = Color.TRANSPARENT
        isCursorVisible = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !email) setAutofillHints("smsOTPCode")
        doAfterTextChanged { renderCells() }
        setOnFocusChangeListener { _, _ -> renderCells() }
    }


    init {
        layoutDirection = LAYOUT_DIRECTION_LTR
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            cells.forEachIndexed { index, cell ->
                if (index > 0) addView(Space(context), LinearLayout.LayoutParams(0, dp(1), 1f))
                addView(cell, LinearLayout.LayoutParams(dp(34), LinearLayout.LayoutParams.MATCH_PARENT))
            }
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(editor, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        renderCells()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val availableWidth = MeasureSpec.getSize(widthMeasureSpec)
        val cellWidth = minOf(dp(34), (availableWidth - dp(5) * (CODE_LENGTH - 1)).coerceAtLeast(0) / CODE_LENGTH)
        cells.forEach { it.layoutParams.width = cellWidth }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun renderCells() {
        val code = editor.text?.toString().orEmpty()
        cells.forEachIndexed { index, cell ->
            val digit = code.getOrNull(index)
            val active = editor.hasFocus() && index == code.length
            cell.text = digit?.toString().orEmpty()
            cell.background = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setColor(fill)
                val strokeColor = if (digit != null || active) accent else border
                if (digit != null) setStroke(dp(1), strokeColor)
                else setStroke(dp(1), strokeColor, dp(3).toFloat(), dp(2).toFloat())
            }
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

}
