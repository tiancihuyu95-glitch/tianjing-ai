package com.fantui.app

import android.animation.ValueAnimator
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.UnderlineSpan
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import kotlin.math.roundToInt

internal class LoginActivity : AppCompatActivity() {
    private lateinit var backNavigation: PageBackNavigation
    private var introduction: ValueAnimator? = null
    private var verificationForm: LoginVerificationForm? = null

    private val verification get() = intent.getBooleanExtra(EXTRA_VERIFICATION, false)
    private val ink get() = getColor(R.color.login_primary)
    private val muted get() = getColor(R.color.login_secondary)
    private val accent get() = getColor(R.color.login_accent)
    private val carrierHostActive = { hasWindowFocus() && !isFinishing && !isDestroyed }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, R.anim.page_hold_frame, R.anim.page_hold_frame)
        }
        val dark = isDarkTheme

        window.styleLoginBars(dark)

        val root = FrameLayout(this).apply { background = LoginBackdrop(dark) }
        val notices = ProfileActions(root) {}
        if (verification) {
            buildVerificationPage(root, notices, savedInstanceState)
            if (savedInstanceState == null) intent.getStringExtra(EXTRA_CARRIER_ERROR)?.let {
                verificationForm?.showCarrierFailure(it)
            }
        } else {
            buildLandingPage(root, notices, animateIntroduction = savedInstanceState == null)
        }

        val back = ImageButton(this).apply {
            styleLoginBackButton()
            setOnClickListener { backNavigation.close() }
        }
        root.addView(back, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP or Gravity.START).apply {
            marginStart = dp(8)
        })
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val imeBottom = if (verification) insets.getInsets(WindowInsetsCompat.Type.ime()).bottom else 0
            view.setPadding(safe.left, safe.top, safe.right, maxOf(safe.bottom, imeBottom))
            insets
        }
        backNavigation = PageBackNavigation(this, root)
        setContentView(root)
        if (savedInstanceState == null) backNavigation.enterFromRight()
        tryOnFocus = !verification && savedInstanceState == null
    }

    private var tryOnFocus = false
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && tryOnFocus && AccountApi.token(this).isEmpty()) {
            tryOnFocus = false
            tryCarrier(reportFailure = false)
        }
    }

    private fun buildLandingPage(root: FrameLayout, notices: ProfileActions, animateIntroduction: Boolean) {
        val artwork = LoginArtworkView(this, ink, muted, accent)
        root.addView(artwork, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(TextView(this).apply {
            styleOtherLogin(ink)
            setOnClickListener {
                tryOnFocus = false
                MobileVerification.cancelPendingAuthorization(carrierHostActive)
                open(this@LoginActivity, verification = true)
                finish()
            }
        }, FrameLayout.LayoutParams(WRAP, dp(48), Gravity.TOP or Gravity.END).apply { marginEnd = dp(8) })
        val phoneLogin = AppCompatButton(this).apply {
            text = getString(R.string.login_phone)
            textSize = 15f
            isAllCaps = false
            setTextColor(Color.WHITE)
            typeface = AppTypography.face(context, 650)
            includeFontPadding = false
            setPadding(dp(20), 0, dp(20), 0)
            minimumHeight = dp(48)
            ViewCompat.setBackgroundTintList(this, null)
            val pill = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xff255de2.toInt(), 0xff4254d1.toInt()),
            ).apply { cornerRadius = dp(22).toFloat() }
            background = InsetDrawable(RippleDrawable(ColorStateList.valueOf(0x38ffffff), pill, null),
                0, dp(3), 0, dp(3))
            setOnClickListener {
                tryCarrier(reportFailure = true)
            }
        }
        val termsTitle = getString(R.string.login_terms_title)
        val terms = detailLabel(getString(R.string.login_terms_notice, termsTitle), getColor(R.color.login_agreement)).apply {
            val offset = text.toString().indexOf(termsTitle)
            if (offset >= 0) {
                text = SpannableString(text).apply {
                    val end = offset + termsTitle.length
                    setSpan(ForegroundColorSpan(getColor(R.color.login_agreement_link)), offset, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    if (isDarkTheme) setSpan(UnderlineSpan(), offset, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            minimumHeight = dp(44)
            isFocusable = true
            setOnClickListener { notices.openAgreement(false) }
        }
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        actions.apply {
            addView(phoneLogin, LinearLayout.LayoutParams(MATCH, dp(48)).apply { topMargin = dp(2) })
            addView(terms, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        root.addView(actions, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        root.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left == oldRight - oldLeft && bottom - top == oldBottom - oldTop) return@addOnLayoutChangeListener
            val compact = bottom - top < dp(530)
            val width = minOf(dp(320), (right - left - root.paddingLeft - root.paddingRight - dp(48)).coerceAtLeast(1))
            val bottomGap = dp(if (compact) 9 else 29)
            actions.updateLayoutParams<FrameLayout.LayoutParams> {
                this.width = width
                bottomMargin = bottomGap
            }
        }

        fun render(time: Float) {
            artwork.playhead = time
            val reveal = loginEase((time - artwork.actionsRevealAtMs) / ACTION_REVEAL_MS)
            actions.visibility = if (reveal > 0f) View.VISIBLE else View.INVISIBLE
            actions.alpha = reveal
            actions.translationY = dp(14) * (1f - reveal)
        }
        val introDuration = artwork.actionsRevealAtMs + ACTION_REVEAL_MS
        val animate = animateIntroduction &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled())
        render(if (animate) 0f else introDuration.toFloat())
        if (animate) root.doOnPreDraw {
            introduction = ValueAnimator.ofFloat(0f, introDuration.toFloat()).apply {
                duration = introDuration
                interpolator = LinearInterpolator()
                addUpdateListener { render(it.animatedValue as Float) }
                start()
            }
        }
    }

    private fun buildVerificationPage(root: FrameLayout, notices: ProfileActions, savedInstanceState: Bundle?) {
        val page = savedInstanceState?.getString(STATE_MODE) ?: intent.getStringExtra(STATE_MODE)
        val mode = LoginVerificationMode.entries.firstOrNull { it.name == page } ?: LoginVerificationMode.SMS
        val title = detailLabel(getString(mode.title), ink).apply {
            textSize = 17f
            typeface = AppTypography.face(context, 650)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isAccessibilityHeading = true
        }
        val restored = savedInstanceState?.getBundle(STATE_ADDRESSES)
        val form = LoginVerificationForm(
            this, mode, isDarkTheme, ink, muted, accent,
            initialAddress = restored?.getString(mode.name).orEmpty(),
            initialSentAddress = restored?.getString(mode.name + ".sent").orEmpty(),
            initialResendAt = restored?.getLong(mode.name + ".resendAt") ?: 0L,
            initialEmailSignIn = savedInstanceState?.getBoolean(STATE_EMAIL_SIGN_IN, true) ?: true,
            onEmailTabChanged = { signIn ->
                title.setText(if (signIn) R.string.login_email_signin else R.string.login_email_signup)
            },
            onOpenTerms = { notices.openAgreement(false) },
            onOpenPrivacy = { notices.openAgreement(true) },
            onOpenEmail = { agreed ->
                WindowCompat.getInsetsController(window, root).hide(WindowInsetsCompat.Type.ime())
                open(this, verification = true, mode = LoginVerificationMode.EMAIL, agreed = agreed)
            },
            onAuthenticated = { afterLogin {} },
        )
        form.agreed = savedInstanceState?.getBoolean(STATE_AGREED) ?: intent.getBooleanExtra(STATE_AGREED, false)
        verificationForm = form
        root.addView(form, FrameLayout.LayoutParams(MATCH, MATCH).apply { topMargin = dp(51) })
        root.addView(title, FrameLayout.LayoutParams(WRAP, dp(48), Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        form.requestFocus()
    }

    private fun tryCarrier(reportFailure: Boolean) {
        MobileVerification.authorize(this, carrierHostActive,
            onManual = { open(this, verification = true); finish() },
            onDataDisabled = { showSmsFallbackNotice(this) },
            onCancel = { finish() },
            onError = { reason ->
                if (CarrierDataLine.read(this).issue != null) {
                    open(this, verification = true, carrierError = reason)
                    finish()
                } else if (reportFailure) {
                    android.widget.Toast.makeText(this, reason, android.widget.Toast.LENGTH_LONG).show()
                }
            },
            onLogin = ::afterLogin)
    }

    private fun afterLogin(releaseCarrier: () -> Unit) {
        WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.ime())
        ProfileSetupActivity.afterLogin(this) {
            releaseCarrier()
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        if (AccountApi.token(this).isNotBlank() && findViewById<View>(R.id.account_request_progress) == null) finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        verificationForm?.let { form ->
            outState.putBoolean(STATE_EMAIL_SIGN_IN, form.emailSignIn)
            outState.putString(STATE_MODE, form.mode.name)
            outState.putBoolean(STATE_AGREED, form.agreed)
            outState.putBundle(STATE_ADDRESSES, Bundle().apply {
                putString(form.mode.name, form.address)
                putString(form.mode.name + ".sent", form.lastSentAddress)
                putLong(form.mode.name + ".resendAt", form.resendAt)
            })
        }
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        introduction?.cancel()
        backNavigation.dispose()
        super.onDestroy()
    }

    private fun detailLabel(value: String, tint: Int) = TextView(this).apply {
        text = value
        textSize = LOGIN_DETAIL_TEXT_SP
        setTextColor(tint)
        typeface = AppTypography.face(context, LOGIN_DETAIL_WEIGHT)
        gravity = Gravity.CENTER
        includeFontPadding = false
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    // FragmentManager may restore the previous release's confirmation dialog by class name.
    class MobileDataOffDialog : Fragment() {
        override fun onResume() {
            super.onResume()
            val host = requireActivity() as AppCompatActivity
            parentFragmentManager.beginTransaction().remove(this).commit()
            showSmsFallbackNotice(host)
        }
    }

    companion object {
        private fun showSmsFallbackNotice(host: AppCompatActivity, loading: LoginTransitionOverlay? = null) {
            host.whenCarrierHostFocused {
                val content = loading?.takeIf { it.isAttachedToWindow && it.hasWindowFocus() }
                    ?: host.findViewById<FrameLayout>(android.R.id.content)
                if (content.findViewById<View>(R.id.login_data_notice) != null) return@whenCarrierHostFocused
                showLoginNotice(content, R.string.login_switching_to_sms) {
                    if (host.isFinishing || host.isDestroyed || !host.hasWindowFocus()) return@showLoginNotice
                    if (host is KuiklyRenderActivity && host.loginOrigin == null) return@showLoginNotice
                    if (AccountApi.token(host).isNotEmpty()) return@showLoginNotice
                    open(host, verification = true)
                    if (host is LoginActivity) host.finish()
                }
            }
        }

        private const val ACTION_REVEAL_MS = 310L
        private const val EXTRA_CARRIER_ERROR = "carrierError"
        private const val EXTRA_VERIFICATION = "verificationPage"
        private const val STATE_MODE = "verificationMode"
        private const val STATE_ADDRESSES = "verificationAddresses"
        private const val STATE_AGREED = "verificationAgreed"
        private const val STATE_EMAIL_SIGN_IN = "emailSignIn"
        private const val MATCH = FrameLayout.LayoutParams.MATCH_PARENT
        private const val WRAP = FrameLayout.LayoutParams.WRAP_CONTENT

        fun requireSession(context: Context, dismissSource: () -> Unit = {}): Boolean {
            if (AccountApi.token(context).isNotEmpty()) return true
            val host = context as? KuiklyRenderActivity
            val origin = host?.loginOrigin
            dismissSource()
            if (host == null) {
                open(context, showRequiredNotice = true)
            } else {
                host.whenCarrierHostFocused {
                    if (origin != null && host.loginOrigin == origin && AccountApi.token(host).isEmpty()) {
                        open(host, showRequiredNotice = true)
                    }
                }
            }
            return false
        }

        fun open(context: Context, showRequiredNotice: Boolean = false) {
            if (BuildConfig.IS_DEMO) {
                open(context, verification = true)
                return
            }
            if (MobileVerification.isAuthorizing) return
            val host = context as? KuiklyRenderActivity
            if (host == null) {
                open(context, verification = false)
                return
            }
            if (host.findViewById<View>(R.id.login_data_notice) != null ||
                host.findViewById<View>(R.id.login_transition) != null) return
            if (showRequiredNotice) {
                val content = host.findViewById<FrameLayout>(android.R.id.content)
                val origin = host.loginOrigin
                fun stillAtLoginOrigin() = origin != null && host.loginOrigin == origin && host.hasWindowFocus() &&
                    !host.isFinishing && !host.isDestroyed && AccountApi.token(host).isEmpty()
                if (stillAtLoginOrigin()) {
                    showLoginNotice(content, R.string.login_required_notice, whileVisible = ::stillAtLoginOrigin) {
                        if (stillAtLoginOrigin()) open(host)
                    }
                }
                return
            }
            val loading = LoginTransitionOverlay(host)
            loading.show {
                MobileVerification.authorize(host, loading.isHostActive,
                    onManual = { open(host, verification = true) },
                    onDataDisabled = { showSmsFallbackNotice(host, loading) },
                    onCancel = { loading.dismiss() },
                    onError = { reason -> open(host, verification = true, carrierError = reason) },
                    onLogin = { releaseCarrier ->
                        loading.dismiss()
                        ProfileSetupActivity.afterLogin(host) {
                            host.refreshAccount()
                            releaseCarrier()
                        }
                    },
                    beforeNavigation = loading::afterMinimumDisplay,
                )
            }
        }

        private fun open(
            context: Context,
            verification: Boolean,
            carrierError: String? = null,
            mode: LoginVerificationMode = LoginVerificationMode.SMS,
            agreed: Boolean = false,
        ) {
            val options = ActivityOptions.makeCustomAnimation(context, R.anim.page_hold_frame, R.anim.page_hold_frame)
            val intent = Intent(context, LoginActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra(EXTRA_VERIFICATION, verification)
                .putExtra(EXTRA_CARRIER_ERROR, carrierError)
                .putExtra(STATE_MODE, mode.name)
                .putExtra(STATE_AGREED, agreed)
            context.startActivity(intent, options.toBundle())
        }
    }
}
