package com.fantui.app

import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.ImageView
import android.widget.RelativeLayout
import androidx.annotation.Keep
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.updateLayoutParams
import cn.fly.verify.FlyVerify
import cn.fly.verify.datatype.UiSettings
import cn.fly.verify.ui.AgreementAdapter
import cn.fly.verify.ui.component.LoginAdapter

internal object CarrierLoginAppearance {
    fun apply(activity: Activity) {
        val theme = activity.carrierThemeContext()
        val primary = theme.getColor(R.color.login_primary)
        val consent = theme.getColor(R.color.login_agreement)
        val link = theme.getColor(R.color.login_agreement_link)
        val config = activity.resources.configuration
        val compact = config.screenHeightDp < 530
        val bottom = if (compact) 9 else 29
        val button = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(0xff255de2.toInt(), 0xff4254d1.toInt())).apply {
            cornerRadius = 22 * activity.resources.displayMetrics.density
        }
        val ui = UiSettings.Builder()
            .setNavTextId("").setNavTransparent(true).setLogoHidden(true)
            .setImmersiveTheme(true, false).setNeedFitsSystemWindow(false)
            .setImmersiveStatusTextColorBlack(!theme.isDarkTheme).setVirtualButtonTransparent(true)
            .setStartActivityTransitionAnim(R.anim.login_slide_enter, R.anim.login_slide_hold)
            .setFinishActivityTransitionAnim(R.anim.login_slide_hold, R.anim.login_slide_exit)
            .setNavCloseImgWidth(48).setNavCloseImgHeight(48).setNavCloseImgOffsetX(8)
            .setBackgroundImgId(LoginBackdrop(theme.isDarkTheme))
            .setLoginBtnTextId(activity.getString(R.string.login_phone))
            .setLoginBtnImgId(button).setLoginBtnWidth((config.screenWidthDp - 48).coerceIn(100, 320))
            .setLoginBtnHeight(42).setLoginBtnOffsetBottomY(bottom + 48).setLoginBtnTextSize(15)
            .setSwitchAccHidden(false).setSwitchAccText(activity.getString(R.string.login_other_methods))
            .setSloganOffsetBottomY(bottom + 100).setNumberOffsetBottomY(bottom + 121)
            .setAgreementOffsetBottomY(bottom).setAgreementOffsetX(18).setAgreementOffsetRightX(18)
            .setAgreementTextSize(12).setCheckboxDefaultState(false)
            .setNumberColorId(primary).setSloganTextColor(consent)
            .setAgreementBaseTextColorId(consent).setAgreementColorId(link)
            .setCusAgreementColor1(link).setCusAgreementColor2(link)
            .setAgreementTextWithUnderLine(theme.isDarkTheme)
            .setCheckboxImgId(theme.loginAgreementMark())
            .setCusAgreementNameId1("《用户协议》").setCusAgreementUrl1(AppApi.url(AppApi.terms + "?embedded=1"))
            .setCusAgreementNameId2("《隐私政策》").setCusAgreementUrl2(AppApi.url(AppApi.privacy + "?embedded=1"))
            .build()
        FlyVerify.setUiSettings(ui)
        FlyVerify.setAdapterClass(CarrierLoginAdapter::class.java)
        FlyVerify.setAgreementAdapterClass(CarrierAgreementAdapter::class.java)
    }
}

@Keep
class CarrierLoginAdapter : LoginAdapter() {
    private var animation: ValueAnimator? = null
    private var lineWatch: CarrierLineWatch? = null
    override fun onCreate() {
        super.onCreate()
        val host = activity ?: return
        val theme = host.carrierThemeContext()
        val dark = theme.isDarkTheme
        host.window.styleLoginBars(dark)
        if (Build.VERSION.SDK_INT >= 34) {
            host.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, R.anim.login_slide_enter, R.anim.login_slide_hold)
            host.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, R.anim.login_slide_hold, R.anim.login_slide_exit)
        }

        // Give controls their safe area while the page background fills the entire window.
        val stack = titlelayout?.parent as? ViewGroup
        if (stack != null) {
            ViewCompat.setOnApplyWindowInsetsListener(stack) { view, insets ->
                val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
                insets
            }
            ViewCompat.requestApplyInsets(stack)
        }
        titlelayout?.apply {
            setPadding(0, 0, 0, 0)
            updateLayoutParams<ViewGroup.LayoutParams> { height = host.loginDp(48) }
        }
        val ink = theme.getColor(R.color.login_primary)
        val muted = theme.getColor(R.color.login_secondary)
        val accent = theme.getColor(R.color.login_accent)
        leftCloseImage?.styleCarrierBackButton(ink)
        titlelayout?.let { bar ->
            switchAccText?.let { action ->
                (action.parent as? ViewGroup)?.removeView(action)
                action.styleOtherLogin(ink)
                bar.addView(action, RelativeLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, host.loginDp(48)).apply {
                    addRule(RelativeLayout.ALIGN_PARENT_END)
                    marginEnd = host.loginDp(8)
                })
            }
        }
        val art = LoginArtworkView(host, ink, muted, accent)
        bodyView?.addView(art, 0, ViewGroup.LayoutParams(-1, -1))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) {
            art.playhead = art.actionsRevealAtMs.toFloat()
        } else art.doOnPreDraw {
            animation = ValueAnimator.ofFloat(0f, art.actionsRevealAtMs.toFloat()).apply {
                duration = art.actionsRevealAtMs
                interpolator = LinearInterpolator()
                addUpdateListener { art.playhead = it.animatedValue as Float }
                start()
            }
        }
        lineWatch = CarrierLineWatch(host) {
            if (!MobileVerification.checkDisplayedLine(host.hasWindowFocus())) {
                securityPhoneText?.visibility = View.INVISIBLE
                loginBtn?.isEnabled = false
            }
        }.also { it.start() }
        securityPhoneText?.setTextColor(ink)
        sloganText?.setTextColor(theme.getColor(R.color.login_agreement))
        loginBtn?.apply { setTextColor(Color.WHITE); typeface = AppTypography.face(host, 650) }
        agreementText?.apply {
            setTextColor(theme.getColor(R.color.login_agreement))
            setLinkTextColor(theme.getColor(R.color.login_agreement_link))
        }
        agreementCheckbox?.apply {
            buttonTintList = null
            buttonDrawable = theme.loginAgreementMark()
        }
    }
    override fun onClick(view: View?) {
        super.onClick(view)
        if (view != null && view === loginBtn && agreementCheckbox?.isChecked == true) {
            loginBtn?.setText(R.string.account_verifying_phone)
        }
    }

    override fun onDestroy() {
        lineWatch?.stop()
        animation?.cancel()
        super.onDestroy()
    }
}

private fun ImageView.styleCarrierBackButton(tint: Int) {
    styleLoginBackButton(tint)
    layoutParams = RelativeLayout.LayoutParams(context.loginDp(48), context.loginDp(48)).apply {
        addRule(RelativeLayout.ALIGN_PARENT_START)
        marginStart = context.loginDp(8)
    }
}

@Keep
class CarrierAgreementAdapter : AgreementAdapter() {
    override fun onCreate() {
        super.onCreate()
        val host = activity ?: return
        val bar = titleBar ?: return
        val theme = host.carrierThemeContext()
        val dark = theme.isDarkTheme
        val background = theme.getColor(R.color.page_background)
        val documentBackground = theme.getColor(R.color.carrier_agreement_surface)
        host.window.setBackgroundDrawable(ColorDrawable(background))
        host.window.styleLoginBars(dark)
        // Paint the document area before WebView receives its first frame from the operator.
        (progressBar?.parent as? ViewGroup)?.setBackgroundColor(documentBackground)
        agreementWv?.setBackgroundColor(documentBackground)
        val stack = bar.parent as? ViewGroup ?: return
        stack.setBackgroundColor(background)
        ViewCompat.setOnApplyWindowInsetsListener(stack) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(stack)
        transparentView?.visibility = View.GONE
        bar.setBackgroundColor(background)
        bar.setPadding(0, 0, 0, 0)
        bar.updateLayoutParams<ViewGroup.LayoutParams> { height = host.loginDp(AGREEMENT_BAR_DP) }
        centerText?.apply {
            layoutParams = RelativeLayout.LayoutParams(-1, -1).apply {
                marginStart = host.loginDp(60)
                marginEnd = host.loginDp(60)
            }
            gravity = Gravity.CENTER
            setSingleLine()
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(theme.getColor(R.color.login_primary))
            textSize = 15f
            typeface = AppTypography.face(host, 650)
        }
        leftCloseImage?.apply {
            styleCarrierBackButton(theme.getColor(R.color.login_primary))
            updateLayoutParams<RelativeLayout.LayoutParams> { height = host.loginDp(AGREEMENT_BAR_DP) }
        }
    }
}
