package com.fantui.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.doOnLayout
import androidx.core.view.doOnPreDraw
import androidx.core.widget.TextViewCompat
import com.bumptech.glide.Glide
import com.example.liquidglass.GlassMaterial
import com.example.liquidglass.LiquidGlassView
import kotlin.math.roundToInt

internal class ProfileCenterView(
    context: Context,
    private val onOpenSettings: () -> Unit,
    private val onOpenRecords: () -> Unit,
    private val onOpenMembership: (MembershipSection) -> Unit,
    private val onOpenCoupon: () -> Unit,
    private val onOpenLogin: () -> Unit,
    private val onLoginRequired: () -> Unit,
    private val onOpenInvite: () -> Unit,
    private val onOpenAgency: () -> Unit,
    private val onOpenPermissions: () -> Unit,
    private val onOpenFaq: () -> Unit,
    private val onOpenAbout: () -> Unit,
    private val onOpenMessages: () -> Unit,
    onModalChanged: () -> Unit,
) : PullRefreshLayout(context) {
    private lateinit var footerCopyright: TextView
    private var footerLoading = false
    private val dark = context.isDarkTheme
    private val pageSurface = context.getColor(R.color.page_background)
    private val cardBackground = context.getColor(R.color.card_background)
    private val ink = if (dark) 0xffedf3ff.toInt() else 0xff121d43.toInt()
    private val muted = if (dark) 0xffaebfdb.toInt() else 0xff4b5c7a.toInt()
    private val blue = if (dark) 0xff8ebcff.toInt() else 0xff1759e8.toInt()
    private val rule = if (dark) context.getColor(R.color.card_divider) else 0x3f7194be
    private val outline = if (dark) context.getColor(R.color.surface_outline) else 0xe5ffffff.toInt()
    private val actions = ProfileActions(this, onModalChanged)
    private val sheetColor = if (dark) pageSurface else 0xfff2f7ff.toInt()
    private val profileName = ProfileNicknameView(context, 19f, Color.WHITE, onCover = true).apply {
        setOnClickListener { openIdentity() }
    }
    private val accountDetails = text("", 11f, 0xffeaf3ff.toInt())
    private val hero = ImageView(context).apply {
        adjustViewBounds = true
        scaleType = ImageView.ScaleType.FIT_CENTER
        setImageResource(R.drawable.profile_cover_preview)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        val shade = if (dark) {
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT,
                ColorUtils.setAlphaComponent(pageSurface, 0x16), ColorUtils.setAlphaComponent(pageSurface, 0x70))
        } else {
            intArrayOf(0x0e101b31, 0x04101b31, 0x31132447, 0xb407142e.toInt())
        }
        foreground = gradient(0f, GradientDrawable.Orientation.TOP_BOTTOM, *shade)
    }
    private val avatarImages = mutableListOf<ImageView>()
    private val metrics = mutableMapOf<String, TextView>()
    private val cover = buildCover()
    private val column = stack().apply {
        setPadding(dp(12), dp(15), dp(12), dp(94))
        val radius = dp(SHEET_CORNER_DP).toFloat()
        val cornerHeight = dp(SHEET_CORNER_HEIGHT_DP).toFloat()
        background = (if (dark) rounded(0f, sheetColor) else gradient(
            0f, GradientDrawable.Orientation.TOP_BOTTOM, sheetColor, 0xffe7f0ff.toInt(),
        )).apply {
            cornerRadii = floatArrayOf(radius, cornerHeight, radius, cornerHeight, 0f, 0f, 0f, 0f)
        }
    }
    private val scroll = ScrollView(context).apply {
        isFillViewport = true
        isVerticalScrollBarEnabled = false
        clipToPadding = false
        overScrollMode = OVER_SCROLL_NEVER
        val sections = stack().apply {
            addView(cover, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(column, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f).apply {
                topMargin = -dp(13)
            })
        }
        addView(sections, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }
    private val headerSurface = ProfileHeaderSurface(
        context, if (dark) pageSurface else 0xffdfebfa.toInt(),
        dp(SHEET_OVERLAP_DP), dp(SHEET_CORNER_DP), dp(SHEET_CORNER_HEIGHT_DP),
    )
    private val headerTitle = text("个人中心", 16f, ink, bold = true)
    private val compactName = ProfileNicknameView(context, 14f, ink, onCover = false).apply {
        maxWidth = dp(150)
    }
    private val compactIdentity = row().apply {
        addView(loginAvatar(24), LinearLayout.LayoutParams(dp(24), dp(24)))
        addView(compactName, LinearLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT).apply { marginStart = dp(7) })
        setOnClickListener { openIdentity() }
    }
    private val messageBadge = profileMessageDot(context)
    private val messageButton = ImageButton(context).apply {
        contentDescription = context.getString(R.string.profile_messages)
        setImageResource(R.drawable.profile_message_envelope)
        imageTintList = ColorStateList.valueOf(if (dark) 0xffd6deec.toInt() else Color.BLACK)
        scaleType = ImageView.ScaleType.CENTER
        background = ripple(null)
        setOnClickListener { onOpenMessages() }
    }
    private val headerMessages = FrameLayout(context).apply {
        addView(messageButton, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(messageBadge, LayoutParams(dp(PROFILE_MESSAGE_DOT_DP), dp(PROFILE_MESSAGE_DOT_DP),
            Gravity.TOP or Gravity.END).apply {
            topMargin = dp(4)
            marginEnd = dp(4)
        })
    }
    private val headerMenu = buildHeaderMenu()
    private val compactMenu = buildHeaderControls(buttonWidth = 32, expanded = false)
    private val header = buildHeader()
    val isModalOpen get() = actions.isModalOpen
    val isRedemptionOpen get() = actions.isRedemptionOpen
    private val membershipBanner = MembershipBannerView(context) { onOpenMembership(MembershipSection.PLANS) }

    init {
        isFocusableInTouchMode = true
        clipChildren = false
        pageContent.addView(scroll, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        pageContent.addView(headerSurface, LayoutParams(MATCH_PARENT, dp(HEADER_DP), Gravity.TOP))
        pageContent.addView(header, LayoutParams(MATCH_PARENT, dp(HEADER_DP), Gravity.TOP))
        bindPullRefresh(scroll, "刷新个人资料", canRefresh = { isShown && !isModalOpen }, onRefresh = ::syncIdentity)
        scroll.setOnScrollChangeListener { _, _, scrollY, _, _ -> updateHeader(scrollY) }
        scroll.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateSheetHeight() }
        column.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateHeader(scroll.scrollY) }
        addSection(membershipBanner, WRAP_CONTENT)
        addSection(metricCard(), 71, 12)
        refreshIdentity()
        addSection(profileList(), WRAP_CONTENT, 12)
        addSection(legalFooter(), WRAP_CONTENT, 16)
        updateHeader(0)
        hero.doOnLayout { view ->
            if (view.width > 0 && view.height > 0) {
                Glide.with(hero)
                    .load(if (dark) R.drawable.profile_cover_night else R.drawable.profile_cover_day)
                    .override(view.width, view.height)
                    .placeholder(hero.drawable)
                    .disallowHardwareConfig()
                    .dontAnimate()
                    .into(hero)
            }
        }
    }

    fun applyInsets(top: Int, bottom: Int) {
        setRefreshTopInset(top)
        val headerParams = header.layoutParams as LayoutParams
        if (headerParams.topMargin != top) {
            headerParams.topMargin = top
            header.layoutParams = headerParams
        }
        val contentTop = top + dp(HEADER_DP)
        val surfaceParams = headerSurface.layoutParams as LayoutParams
        if (surfaceParams.height != contentTop) {
            surfaceParams.height = contentTop
            headerSurface.layoutParams = surfaceParams
        }
        val bottomClearance = bottom + dp(83)
        if (column.paddingBottom != bottomClearance) {
            column.setPadding(column.paddingLeft, column.paddingTop, column.paddingRight, bottomClearance)
        }
        updateSheetHeight()
    }

    fun setMessageUnread(unread: Boolean) {
        messageBadge.visibility = if (unread) VISIBLE else GONE
        ViewCompat.setStateDescription(messageButton, if (unread) context.getString(R.string.profile_unread_message) else null)
    }

    fun refreshFromTop() {
        doOnPreDraw {
            if (!isShown) return@doOnPreDraw
            scroll.scrollTo(0, 0)
            scroll.fling(0)
            refreshNow()
        }
    }

    private fun updateSheetHeight() {
        val heightBelowHeader = (scroll.height - headerSurface.layoutParams.height + dp(SHEET_OVERLAP_DP))
            .coerceAtLeast(0)
        if (column.minimumHeight != heightBelowHeader) column.minimumHeight = heightBelowHeader
    }

    private fun updateHeader(scrollY: Int) {
        val progress = ((scrollY - dp(7)).toFloat() / dp(48)).coerceIn(0f, 1f)
        headerSurface.updateScroll(progress, column.top - scrollY)
        val identityStart = 0.30f
        headerTitle.showWithAlpha((1f - progress * 1.5f).coerceAtLeast(0f))
        headerMenu.showWithAlpha((1f - progress * 2f).coerceAtLeast(0f))
        compactMenu.showWithAlpha(((progress - 0.5f) * 2f).coerceIn(0f, 1f))
        compactIdentity.showWithAlpha(((progress - identityStart) / (1f - identityStart)).coerceIn(0f, 1f))
    }

    private fun View.showWithAlpha(opacity: Float) {
        alpha = opacity
        visibility = if (opacity > 0f) VISIBLE else INVISIBLE
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) refreshIdentity()
    }

    override fun onDetachedFromWindow() {
        actions.dismiss()
        super.onDetachedFromWindow()
    }

    private fun buildHeader() = FrameLayout(context).apply {
        clipChildren = false
        clipToPadding = false
        addView(headerTitle, LayoutParams(WRAP_CONTENT, MATCH_PARENT, Gravity.CENTER))
        addView(compactIdentity, LayoutParams(WRAP_CONTENT, dp(COMPACT_HEADER_DP), Gravity.START or Gravity.TOP).apply {
            marginStart = dp(14)
        })
        addView(headerMenu, LayoutParams(dp(92), dp(27), Gravity.END or Gravity.CENTER_VERTICAL).apply {
            marginEnd = dp(13)
        })
        addView(compactMenu, LayoutParams(dp(64), dp(COMPACT_HEADER_DP), Gravity.END or Gravity.TOP).apply {
            marginEnd = dp(12)
        })
    }

    private fun buildHeaderControls(buttonWidth: Int, expanded: Boolean) = row().apply {
        if (expanded) {
            addView(headerMessages, LinearLayout.LayoutParams(dp(buttonWidth), MATCH_PARENT))
            addView(divider(), LinearLayout.LayoutParams(dp(1), dp(13)))
        }
        addView(iconButton(ProfileIcon.SUPPORT, "客服", actions::support), LinearLayout.LayoutParams(dp(buttonWidth), MATCH_PARENT))
        if (expanded) addView(divider(), LinearLayout.LayoutParams(dp(1), dp(13)))
        addView(iconButton(ProfileIcon.SETTINGS, "设置", onOpenSettings), LinearLayout.LayoutParams(dp(buttonWidth), MATCH_PARENT))
    }

    private fun buildHeaderMenu() = ProfileGlassMenu(context, cover).apply {
        addView(buildHeaderControls(buttonWidth = 30, expanded = true), FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    private fun buildCover() = FrameLayout(context).apply {
        addView(hero, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val identity = row().apply {
            addView(loginAvatar(49), LinearLayout.LayoutParams(dp(49), dp(49)))

            val details = stack().apply {
                addView(profileName, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
                addView(accountDetails, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                    topMargin = dp(5)
                })
            }
            addView(details, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                marginStart = dp(11)
            })
        }
        addView(identity, LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM).apply {
            marginStart = dp(17)
            marginEnd = dp(17)
            bottomMargin = dp(32)
        })
    }

    private fun loginAvatar(size: Int) = FrameLayout(context).apply {
        contentDescription = context.getString(R.string.login_title)
        isFocusable = true
        setOnClickListener { openIdentity() }
        background = gradient(size / 2f, GradientDrawable.Orientation.TL_BR,
            0xffd4ebff.toInt(), 0xff739bff.toInt(), 0xff4e63bc.toInt()).apply {
            setStroke(dp(1), 0xe2ffffff.toInt())
        }
        clipToOutline = true
        val margin = dp(if (size > 30) 3 else 1)
        addView(ImageView(context).apply {
            avatarImages.add(this)
            setImageResource(R.drawable.profile_avatar_thumbnail)
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(MATCH_PARENT, MATCH_PARENT).apply {
            setMargins(margin, margin, margin, -margin)
        })
    }

    private fun metricCard() = row().apply {
        background = panel(10f)
        fun item(title: String, icon: ProfileIcon, isCreditBalance: Boolean = false, onTap: () -> Unit) = stack().apply {
            gravity = Gravity.CENTER
            val value = text("0", if (isCreditBalance) 15f else 18f, ink, bold = true).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                if (isCreditBalance) TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 8, 15, 1, TypedValue.COMPLEX_UNIT_SP)
            }
            metrics[title] = value
            addView(value, LinearLayout.LayoutParams(MATCH_PARENT, dp(28)))
            addView(text(title, if (isCreditBalance) 11.5f else 12f, muted).withIcon(icon, 15, blue, 5),
                LinearLayout.LayoutParams(WRAP_CONTENT, dp(20)))
            background = ripple(null)
            setOnClickListener { if (actions.hasAccount) onTap() else onLoginRequired() }
        }
        addView(item("可用天数", ProfileIcon.CALENDAR) {
            val profile = AccountApi.profile(context)
            actions.info("可用天数", if (profile.optBoolean("membershipPermanent")) "当前为永久会员。" else "当前可用天数为 ${profile.optInt("remainingDays")} 天。可以在会员套餐中查看套餐。")
        }, weighted())
        addView(divider(), LinearLayout.LayoutParams(dp(1), dp(26)))
        addView(item("可用算力", ProfileIcon.LAYERS, isCreditBalance = true) { onOpenMembership(MembershipSection.COMPUTE) }, weighted())
        addView(divider(), LinearLayout.LayoutParams(dp(1), dp(26)))
        addView(item("邀请奖励", ProfileIcon.GIFT) {
            actions.info("邀请奖励", "累计邀请奖励为 ${AccountApi.profile(context).optLong("inviteRewards")} 算力。")
        }, weighted())
    }

    private fun profileList() = stack().apply {
        background = rounded(10f, cardBackground)
        clipToOutline = true
        val entries = listOf(
            Triple("优惠码", ProfileIcon.TICKET, onOpenCoupon),
            Triple("兑换码", ProfileIcon.EXCHANGE, { if (actions.hasAccount) actions.redeemCode(::syncIdentity) else onLoginRequired() }),
            Triple("充值记录", ProfileIcon.RECORDS, onOpenRecords),
            Triple("邀请好友", ProfileIcon.INVITE, onOpenInvite),
            Triple("申请代理", ProfileIcon.PERSON, onOpenAgency),
            Triple("系统权限管理", ProfileIcon.KEY, onOpenPermissions),
            Triple("用户协议", ProfileIcon.DOCUMENT) { actions.openAgreement(false) },
            Triple("隐私政策", ProfileIcon.SHIELD) { actions.openAgreement(true) },
            Triple(context.getString(R.string.profile_faq), ProfileIcon.CHAT, onOpenFaq),
            Triple("关于我们", ProfileIcon.INFO, onOpenAbout),
        )
        entries.forEachIndexed { index, (title, symbol, open) ->
            if (index > 0) {
                addView(divider(), LinearLayout.LayoutParams(MATCH_PARENT, 1).apply {
                    marginStart = dp(43)
                    marginEnd = dp(13)
                })
            }
            val entry = row().apply {
                setPadding(dp(13), 0, dp(13), 0)
                addView(icon(symbol, 19, blue), LinearLayout.LayoutParams(dp(20), dp(20)))
                addView(text(title, 13f, ink), LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply {
                    marginStart = dp(10)
                })
                addView(icon(ProfileIcon.CHEVRON, 15, muted), LinearLayout.LayoutParams(dp(15), dp(16)))
                background = ripple(null)
                isFocusable = true
                setOnClickListener { open() }
            }
            addView(entry, LinearLayout.LayoutParams(MATCH_PARENT, dp(47)))
        }
    }

    private fun legalFooter() = row().apply {
        gravity = Gravity.CENTER
        setPaddingRelative(dp(6), dp(3), dp(6), dp(3))
        addView(ImageView(context).apply {
            setImageResource(R.drawable.profile_footer_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(17), dp(12)))

        footerCopyright = text("", 10.5f, muted).apply {
            gravity = Gravity.CENTER
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
        }
        addView(footerCopyright, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            marginStart = dp(5)
        })
    }

    fun manageAccount() {
        context.startActivity(android.content.Intent(context, EditProfileActivity::class.java))
    }

    private fun openIdentity() {
        if (actions.hasAccount) manageAccount() else onOpenLogin()
    }

    fun showSignedOut() {
        actions.dismiss()
        refreshIdentity()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refreshFooter()
    }

    private fun refreshFooter() {
        if (footerLoading || !isAttachedToWindow) return
        footerLoading = true
        AccountApi.async(AboutConfig::load) { result ->
            footerLoading = false
            result.onSuccess { footerCopyright.text = it.footer }
        }
    }

    fun syncIdentity() {
        refreshFooter()
        refreshIdentity()
        if (!actions.hasAccount) return
        AccountApi.async({ AccountApi.refresh(context) }) { if (isAttachedToWindow) refreshIdentity() }
    }

    private fun refreshIdentity() {
        val profile = AccountApi.profile(context)
        val avatar = profile.optString("avatar")
        for (image in avatarImages) {
            (image.parent as View).contentDescription = if (actions.hasAccount) "编辑资料" else context.getString(R.string.profile_login_now)
            val loader = com.bumptech.glide.Glide.with(image)
            if (avatar.isEmpty()) {
                loader.clear(image)
                image.setImageResource(R.drawable.profile_avatar_thumbnail)
            } else loader.load(AccountApi.imageUrl(avatar)).circleCrop().placeholder(R.drawable.profile_avatar_thumbnail).into(image)
        }
        val permanent = profile.optBoolean("membershipPermanent")
        val days = profile.optLong("remainingDays")
        membershipBanner.updateMembership(days, permanent)
        metrics["可用天数"]?.apply {
            textSize = if (permanent) 14f else 18f
            text = if (permanent) "永久" else days.toString()
        }
        metrics["可用算力"]?.text = profile.optLong("availableCredits").toString()
        metrics["邀请奖励"]?.text = profile.optLong("inviteRewards").toString()
        val nickname = actions.nickname
        val member = permanent || days > 0
        profileName.bind(nickname, member)
        compactName.bind(nickname, member)
        val id = actions.accountId
        val details = if (id.isEmpty()) {
            context.getString(R.string.profile_guest_tagline)
        } else {
            "ID：$id · IP 属地：${actions.ipRegion.ifBlank { "未获取" }}"
        }
        if (!TextUtils.equals(accountDetails.text, details)) accountDetails.text = details
    }

    private fun addSection(view: View, height: Int, gap: Int = 0) {
        column.addView(view, LinearLayout.LayoutParams(MATCH_PARENT, if (height > 0) dp(height) else height).apply {
            topMargin = dp(gap)
        })
    }

    private fun iconButton(symbol: ProfileIcon, description: String, action: () -> Unit) = ImageButton(context).apply {
        contentDescription = description
        background = ripple(null)
        setImageDrawable(symbol.drawable(ink, dp(16)))
        scaleType = ImageView.ScaleType.CENTER
        setOnClickListener { action() }
    }

    private fun icon(symbol: ProfileIcon, size: Int, color: Int) = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER
        setImageDrawable(symbol.drawable(color, dp(size)))
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun TextView.withIcon(symbol: ProfileIcon, size: Int, color: Int = blue, gap: Int = 4) = apply {
        setCompoundDrawablesRelativeWithIntrinsicBounds(symbol.drawable(color, dp(size)), null, null, null)
        compoundDrawablePadding = dp(gap)
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = AppCompatTextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = AppTypography.face(context, if (bold) 700 else 400)
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun row() = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun stack() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private fun divider() = View(context).apply { setBackgroundColor(rule) }
    private fun weighted() = LinearLayout.LayoutParams(0, MATCH_PARENT, 1f)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private fun panel(radius: Float) = (
        if (dark) rounded(radius, cardBackground) else gradient(
            radius, GradientDrawable.Orientation.TL_BR, 0xd9f9fbff.toInt(), 0xb7f4f8ff.toInt(),
        )
    ).apply { setStroke(dp(1), outline) }

    private fun ripple(drawable: android.graphics.drawable.Drawable?) = RippleDrawable(
        ColorStateList.valueOf(if (dark) 0x4a83aeff else 0x314772e6),
        drawable,
        if (drawable == null) rounded(10f, Color.WHITE) else null,
    )

    private fun rounded(radius: Float, color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius * resources.displayMetrics.density
    }

    private fun gradient(radius: Float, orientation: GradientDrawable.Orientation, vararg color: Int) =
        GradientDrawable(orientation, color).apply { cornerRadius = radius * resources.displayMetrics.density }


    private companion object {
        const val HEADER_DP = 40
        const val COMPACT_HEADER_DP = 28
        const val SHEET_CORNER_DP = 16
        const val SHEET_CORNER_HEIGHT_DP = 11
        const val SHEET_OVERLAP_DP = 10
    }
}

private class ProfileGlassMenu(context: Context, backdrop: View) : LiquidGlassView(context) {
    init {
        backdropSource = backdrop
        material = GlassMaterial.REGULAR
        val dark = context.isDarkTheme
        setGlassTint(if (dark) context.getColor(R.color.page_background) else 0xffd7e7ff.toInt(),
            if (dark) 0.24f else 0.29f)
        cornerRadius = 999f
        blurAmount = 0.11f
        saturation = 137f
        bevelWidth = 9f * resources.displayMetrics.density
        refractionHeight = 12f * resources.displayMetrics.density
        dispersionStrength = 0.055f
        edgeSoftness = 0.8f * resources.displayMetrics.density
        edgeHighlightOpacity = 67f
        enableDynamicBackground = true
        enablePressEffect = true
        enableSensorHighlight = true
        pressScale = GLASS_PRESS_SCALE
        elasticity = 0.16f
        isClickable = false
        isHapticFeedbackEnabled = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        // Feed the glass renderer the same gesture before the individual buttons handle their clicks.
        super.onTouchEvent(event)
        return super.dispatchTouchEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent) = true
}

private class ProfileHeaderSurface(
    context: Context,
    private val surfaceColor: Int,
    private val overlap: Int,
    cornerRadius: Int,
    cornerHeight: Int,
) : View(context) {
    private val clip = Path()
    private val sheetCorners = floatArrayOf(
        cornerRadius.toFloat(), cornerHeight.toFloat(), cornerRadius.toFloat(), cornerHeight.toFloat(),
        0f, 0f, 0f, 0f,
    )
    private var surfaceAlpha = 0
    private var sheetTop = Int.MAX_VALUE

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    fun updateScroll(progress: Float, top: Int) {
        val opacity = (progress * 255).roundToInt()
        if (surfaceAlpha == opacity && sheetTop == top) return
        surfaceAlpha = opacity
        sheetTop = top
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (surfaceAlpha == 0) return
        val saved = canvas.save()
        canvas.clipRect(0, 0, width, height)
        if (sheetTop < height) {
            clip.rewind()
            clip.fillType = Path.FillType.EVEN_ODD
            clip.addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
            clip.addRoundRect(
                0f, sheetTop.coerceAtLeast(height - overlap).toFloat(),
                width.toFloat(), (height + overlap).toFloat(), sheetCorners, Path.Direction.CW,
            )
            canvas.clipPath(clip)
        }
        canvas.drawColor(ColorUtils.setAlphaComponent(surfaceColor, surfaceAlpha))
        canvas.restoreToCount(saved)
    }
}
