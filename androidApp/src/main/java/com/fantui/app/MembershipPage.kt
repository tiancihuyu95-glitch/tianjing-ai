package com.fantui.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.Insets
import androidx.core.widget.TextViewCompat
import com.bumptech.glide.Glide
import androidx.core.view.doOnLayout
import kotlin.math.abs
import kotlin.math.roundToInt

internal class MembershipPage(
    context: Context,
    val catalog: MembershipCatalog,
    onBack: () -> Unit,
    private val onStatusBarChanged: () -> Unit,
    private val onOpenComparison: () -> Unit,
) : ProfileSubpageView(context) {
    private val blue = if (dark) 0xff8ebcff.toInt() else 0xff1759e8.toInt()
    private val muted = if (dark) 0xffaebfdb.toInt() else 0xff4b5c7a.toInt()
    private val outline = if (dark) surfaceOutline else 0xe5ffffff.toInt()
    private val actions = ProfileActions(this) {}
    private val planCards = mutableListOf<View>()
    private val planDots = mutableListOf<View>()
    private lateinit var planCarousel: PlanCarousel
    private val contentOverlap = dp(16)
    private val hero = MembershipVideoHero(context, contentOverlap)
    private val heroLayout = LinearLayout.LayoutParams(MATCH_PARENT, dp(276) + contentOverlap)
    private val scroll = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
    }
    private val closeCircle = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(0x89000000.toInt())
    }
    private val closeButton = ImageButton(context).apply {
        contentDescription = "关闭会员页"
        scaleType = ImageView.ScaleType.CENTER
        setPadding(0, 0, 0, 0)
        setImageDrawable(ProfileIcon.CLOSE.drawable(Color.WHITE, dp(20)))
        background = InsetDrawable(RippleDrawable(ColorStateList.valueOf(0x38ffffff), closeCircle, null), dp(9))
        setOnClickListener { onBack() }
    }
    private val toolbarTitle = text("开通会员", 14f, ink, bold = true).apply {
        gravity = Gravity.CENTER
        visibility = View.INVISIBLE
        alpha = 0f
    }
    private val toolbar = FrameLayout(context).apply {
        addView(toolbarTitle, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
        addView(closeButton, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.START or Gravity.CENTER_VERTICAL).apply {
            marginStart = dp(8)
        })
    }
    private val toolbarLayout = FrameLayout.LayoutParams(MATCH_PARENT, dp(48), Gravity.TOP)
    private val featureButtons = mutableMapOf<MembershipFeature, TextView>()
    private val featureStrip = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        isFillViewport = true
        isHorizontalFadingEdgeEnabled = true
        setFadingEdgeLength(dp(12))
    }
    private var topInset = 0
    private var videoActive = false
    private var previewVisible = false
    private var touchingPreview = false
    private var videoFinished = false
    private val advancePreview = Runnable { stepFeature(1) }
    var showsVideoBehindStatusBar = true
        private set

    var selectedFeature = MembershipFeature.DRAMA
        private set
    private var section = MembershipSection.PLANS
    private var selectedPlan: ProfilePlan? = null
    private var requestedKey = section.name
    private var membershipActive = catalog.membershipActive
    private var refreshAfterPlanCheckout = false
    private var checkingPurchase = false
    private var purchaseRequest = 0
    private var buyButton: TextView? = null
    val selectionKey get() = selectedPlan?.key ?: requestedKey
    private val plans get() = if (section == MembershipSection.COMPUTE) catalog.products else catalog.plans
    private val panelSlot = stack()
    private val benefitsSlot = stack()

    init {
        setBackgroundColor(pageSurface)
        featureStrip.addView(featurePicker(), FrameLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT))
        hero.setCategoryPicker(featureStrip)
        hero.handlePreviewSwipe(::stepFeature)
        hero.onPlaybackFinished = {
            videoFinished = true
            schedulePreview()
        }
        hero.onPlaybackError = ::schedulePreview
        hero.onInteractionChanged = { touching ->
            touchingPreview = touching
            schedulePreview()
        }
        scroll.addView(stack().apply {
            addView(hero, heroLayout)
            addView(stack().apply {
                val corner = dp(18).toFloat()
                background = GradientDrawable().apply {
                    setColor(pageSurface)
                    cornerRadii = floatArrayOf(corner, corner, corner, corner, 0f, 0f, 0f, 0f)
                }
                setPadding(dp(14), dp(12), dp(14), dp(24))
                addView(panelSlot, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
                addView(membershipHighlights(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
                addView(benefitsSlot, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                    topMargin = dp(24)
                })
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                topMargin = -contentOverlap
            })
        }, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(FrameLayout(context).apply {
            addView(scroll, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(toolbar, toolbarLayout)
        }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        scroll.setOnScrollChangeListener { _, _, _, _, _ -> updateHero() }
    }

    override fun applyInsets(insets: Insets) {
        super.applyInsets(Insets.of(insets.left, 0, insets.right, insets.bottom))
        if (topInset != insets.top) {
            topInset = insets.top
            heroLayout.height = dp(276) + topInset + contentOverlap
            hero.layoutParams = heroLayout
            toolbarLayout.height = dp(48) + topInset
            toolbar.layoutParams = toolbarLayout
            toolbar.setPadding(0, topInset, 0, 0)
            updateHero()
        }
    }

    fun setVideoActive(active: Boolean) {
        if (videoActive == active) return
        videoActive = active
        updateHero()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        updateHero()
        if (hasWindowFocus && refreshAfterPlanCheckout) {
            refreshAfterPlanCheckout = false
            val app = context.applicationContext
            val session = AccountApi.token(app)
            if (session.isNotEmpty()) AccountApi.async({
                AccountApi.request(app, session, AppApi.wallet, null).getBoolean("membershipActive")
            }) { result ->
                if (isAttachedToWindow && session == AccountApi.token(app)) result.onSuccess {
                    membershipActive = it
                    updateBuyButton()
                }
            }
        }
    }

    private fun updateHero() {
        val remaining = (heroLayout.height - contentOverlap - scroll.scrollY).coerceAtLeast(0)
        val collapse = (scroll.scrollY.toFloat() / dp(48)).coerceIn(0f, 1f)
        val heightReduction = dp(16) * collapse
        toolbar.translationY = -heightReduction
        closeButton.translationY = heightReduction * 0.5f
        toolbarTitle.translationY = closeButton.translationY
        val headerHeight = toolbarLayout.height - heightReduction
        val surfaceOpacity = (1f - (remaining - headerHeight).toFloat() / dp(44)).coerceIn(0f, 1f)
        toolbar.setBackgroundColor(ColorUtils.setAlphaComponent(pageSurface, (255 * surfaceOpacity).roundToInt()))
        toolbarTitle.visibility = if (surfaceOpacity > 0f) View.VISIBLE else View.INVISIBLE
        toolbarTitle.alpha = surfaceOpacity
        val circleOpacity = 1f - (scroll.scrollY.toFloat() / dp(32)).coerceIn(0f, 1f)
        closeCircle.alpha = (255 * circleOpacity).roundToInt()
        val darkHeader = surfaceOpacity < 0.58f
        if (showsVideoBehindStatusBar != darkHeader) {
            showsVideoBehindStatusBar = darkHeader
            closeButton.setImageDrawable(ProfileIcon.CLOSE.drawable(if (darkHeader) Color.WHITE else ink, dp(20)))
            onStatusBarChanged()
        }
        val visible = videoActive && hasWindowFocus() && remaining > headerHeight
        if (previewVisible != visible) {
            previewVisible = visible
            hero.setActive(visible)
            schedulePreview()
        }
    }

    fun selectFeature(feature: MembershipFeature) {
        displayFeature(feature, 0)
    }

    private fun stepFeature(delta: Int) {
        val features = MembershipFeature.entries
        val index = (selectedFeature.ordinal + delta + features.size) % features.size
        displayFeature(features[index], delta)
    }

    private fun displayFeature(feature: MembershipFeature, direction: Int) {
        if (selectedFeature != feature) {
            videoFinished = false
        }
        selectedFeature = feature
        featureButtons.forEach { (item, button) -> button.isSelected = item == feature }
        hero.showFeature(feature, if (previewVisible) direction else 0)
        featureStrip.doOnLayout {
            val button = featureButtons.getValue(feature)
            if (direction == 0) {
                // Keep the tapped label under the finger; reveal only its clipped edge.
                val x = featureStrip.scrollX
                if (button.left < x) featureStrip.scrollTo(button.left, 0)
                else if (button.right > x + featureStrip.width) featureStrip.scrollTo(button.right - featureStrip.width, 0)
            } else {
                val center = ((button.left + button.right - featureStrip.width) / 2).coerceAtLeast(0)
                if (previewVisible) featureStrip.smoothScrollTo(center, 0)
                else featureStrip.scrollTo(center, 0)
            }
        }
        schedulePreview()
    }

    private fun schedulePreview() {
        removeCallbacks(advancePreview)
        if (!previewVisible || touchingPreview) return
        when {
            videoFinished -> post(advancePreview)
            hero.showingTimedPoster -> postDelayed(advancePreview, 8_000)
        }
    }

    private fun featurePicker(): LinearLayout = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(2), 0, dp(2), 0)
        val labelColors = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_selected), intArrayOf()),
            intArrayOf(0xffb3d4ff.toInt(), 0xbaffffff.toInt()),
        )
        MembershipFeature.entries.forEachIndexed { index, feature ->
            if (index > 0) {
                addView(View(context).apply { setBackgroundColor(0x70ffffff) },
                    LinearLayout.LayoutParams(dp(1), dp(10)))
            }
            val button = text(context.getString(feature.label), 12.5f, Color.WHITE, bold = true).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                isFocusable = true
                isSelected = feature == selectedFeature
                contentDescription = context.getString(feature.label)
                setTextColor(labelColors)
                setOnClickListener {
                    performHapticFeedback(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                        HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
                    selectFeature(feature)
                }
            }
            featureButtons[feature] = button
            addView(button, LinearLayout.LayoutParams(dp(if (feature == MembershipFeature.DEEPSEEK) 83 else 67), MATCH_PARENT))
        }
    }

    fun restorePlan(key: String) {
        requestedKey = key
        section = if (key.substringBefore(':') == MembershipSection.COMPUTE.name) MembershipSection.COMPUTE else MembershipSection.PLANS
        renderPlans()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        renderPlans()
    }

    private fun renderPlans() {
        purchaseRequest++
        checkingPurchase = false
        buyButton = null
        selectedPlan = plans.firstOrNull { it.key == requestedKey } ?: plans.firstOrNull()
        planCards.clear()
        planDots.clear()
        panelSlot.removeAllViews()
        panelSlot.addView(planPanel())
        benefitsSlot.removeAllViews()
        benefitsSlot.addView(membershipBenefits(catalog))
    }

    private fun openCheckout(plan: ProfilePlan) {
        val session = AccountApi.token(context)
        if (session.isEmpty()) {
            LoginActivity.open(context, showRequiredNotice = true)
            return
        }
        if (plan.section == MembershipSection.PLANS) {
            refreshAfterPlanCheckout = true
            MembershipCheckoutActivity.open(context, plan)
            return
        }
        if (!membershipActive || checkingPurchase) return
        checkingPurchase = true
        val ticket = ++purchaseRequest
        val app = context.applicationContext
        updateBuyButton()
        AccountApi.async({ AccountApi.request(app, session, AppApi.wallet, null).getBoolean("membershipActive") }) { result ->
            if (purchaseRequest != ticket || !isAttachedToWindow) return@async
            checkingPurchase = false
            if (session != AccountApi.token(app)) {
                updateBuyButton()
                if (AccountApi.token(app).isEmpty()) LoginActivity.open(context, showRequiredNotice = true)
                return@async
            }
            result.onSuccess { active ->
                membershipActive = active
                if (active && plan == selectedPlan) MembershipCheckoutActivity.open(context, plan)
            }.onFailure { Toast.makeText(context, it.accountMessage(), Toast.LENGTH_SHORT).show() }
            updateBuyButton()
        }
    }

    private fun updateBuyButton() {
        val button = buyButton ?: return
        val locked = section == MembershipSection.COMPUTE && !membershipActive
        button.text = when {
            section == MembershipSection.PLANS -> "开通所选套餐"
            locked -> "开通会员后才可购买"
            checkingPurchase -> "正在确认会员状态…"
            else -> "购买所选档位"
        }
        button.isEnabled = !locked && !checkingPurchase
        button.isClickable = button.isEnabled
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(advancePreview)
        actions.dismiss()
        super.onDetachedFromWindow()
    }

    private fun planPanel() = stack().apply {
        background = panel(17f)
        setPadding(dp(9), dp(8), dp(9), dp(8))
        val sectionHeader = row().apply {
            setPadding(dp(5), 0, dp(2), 0)
            addView(text(if (section == MembershipSection.PLANS) "选择套餐" else "算力增购", 15f, ink, bold = true).withIcon(if (section == MembershipSection.PLANS) ProfileIcon.CROWN else ProfileIcon.BOLT, 20, blue, 5),
                LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
            addView(text(if (section == MembershipSection.PLANS) "算力增购" else "会员套餐", 11f, blue, bold = true).apply {
                setPadding(dp(8), 0, dp(6), 0)
                compoundDrawablePadding = dp(3)
                setCompoundDrawablesRelativeWithIntrinsicBounds(
                    (if (section == MembershipSection.PLANS) ProfileIcon.BOLT else ProfileIcon.CROWN).drawable(blue, dp(15)), null,
                    ProfileIcon.CHEVRON.drawable(blue, dp(12)), null,
                )
                background = ripple(if (dark) rounded(15f, pageSurface).apply {
                    setStroke(1, surfaceOutline)
                } else gradient(15f, GradientDrawable.Orientation.TL_BR, 0xffdcefff.toInt(), 0xffe3e3fc.toInt()))
                setOnClickListener { restorePlan(if (section == MembershipSection.PLANS) "COMPUTE" else "PLANS") }
            }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(28)))
        }
        addView(sectionHeader, LinearLayout.LayoutParams(MATCH_PARENT, dp(37)))
        if (plans.isEmpty()) {
            val message = if (section == MembershipSection.COMPUTE) "暂无可购买的算力档位" else "暂无可购买的会员套餐"
            addView(text(message, 14f, muted).apply {
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(MATCH_PARENT, dp(100)))
            return@apply
        }
        val height = 156 + (plans.maxOf { it.features.size }.coerceIn(3, 6) - 3) * 13
        val products = row().apply {
            clipChildren = false
            clipToPadding = false
            plans.forEachIndexed { index, plan ->
                val card = if (plan.section == MembershipSection.COMPUTE) computeCard(plan, index) else planCard(plan)
                planCards += card
                val recommended = plan.badge.isNotEmpty()
                addView(card, LinearLayout.LayoutParams(dp(132), dp(if (recommended) height + 4 else height)).apply {
                    if (index > 0) marginStart = dp(7)
                })
            }
        }
        planCarousel = PlanCarousel(context, products, onVisiblePlan = { index ->
            plans.getOrNull(index)?.let { selectPlan(it, scrollToPlan = false) }
        }) { change ->
            val index = (plans.indexOf(selectedPlan) + change).coerceIn(0, plans.lastIndex)
            selectPlan(plans[index], scrollToPlan = false)
        }
        addView(planCarousel, LinearLayout.LayoutParams(MATCH_PARENT, dp(height + 8)).apply { topMargin = dp(5) })
        val indicator = row().apply {
            gravity = Gravity.CENTER
            plans.forEach { plan ->
                val dot = FrameLayout(context).apply {
                    contentDescription = "选择${plan.title}"
                    addView(View(context), FrameLayout.LayoutParams(dp(5), dp(5), Gravity.CENTER))
                    setOnClickListener { selectPlan(plan) }
                }
                planDots += dot.getChildAt(0)
                addView(dot, LinearLayout.LayoutParams(dp(16), dp(23)))
            }
        }
        addView(HorizontalScrollView(context).apply {
            isFillViewport = true
            isHorizontalScrollBarEnabled = false
            addView(indicator)
        }, LinearLayout.LayoutParams(MATCH_PARENT, dp(21)))
        addView(text("", 14f, Color.WHITE, bold = true).apply {
            gravity = Gravity.CENTER
            val disabled = intArrayOf(-android.R.attr.state_enabled)
            background = StateListDrawable().apply {
                addState(disabled, rounded(22f, if (dark) 0xff353537.toInt() else 0xffe5e5e8.toInt()))
                addState(intArrayOf(), ripple(gradient(22f, GradientDrawable.Orientation.LEFT_RIGHT,
                    0xff275de9.toInt(), 0xff338dff.toInt())))
            }
            setTextColor(ColorStateList(arrayOf(disabled, intArrayOf()),
                intArrayOf(if (dark) 0xffc1c1c5.toInt() else 0xff5e5e64.toInt(), Color.WHITE)))
            setOnClickListener { selectedPlan?.let(::openCheckout) }
            buyButton = this
            updateBuyButton()
        }, LinearLayout.LayoutParams(MATCH_PARENT, dp(44)).apply { setMargins(dp(4), dp(6), dp(4), 0) })
        addView(row().apply {
            gravity = Gravity.CENTER
            addView(text("用户协议", 11f, blue).apply {
                gravity = Gravity.CENTER
                setOnClickListener { actions.openAgreement(false) }
            }, LinearLayout.LayoutParams(dp(76), MATCH_PARENT))
            addView(text("·", 11f, muted), LinearLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT))
            addView(text("隐私政策", 11f, blue).apply {
                gravity = Gravity.CENTER
                setOnClickListener { actions.openAgreement(true) }
            }, LinearLayout.LayoutParams(dp(76), MATCH_PARENT))
        }, LinearLayout.LayoutParams(MATCH_PARENT, dp(36)))
        selectedPlan?.let { plan ->
            selectPlan(plan, scrollToPlan = false)
            planCarousel.doOnLayout { planCarousel.showPage(plans.indexOf(plan)) }
        }
    }

    private fun membershipHighlights() = stack().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(0, dp(6), 0, dp(12))
        addView(row().apply {
            gravity = Gravity.CENTER
            fun rule() = View(context).apply { setBackgroundColor(layer(muted, 130)) }
            addView(rule(), LinearLayout.LayoutParams(dp(18), dp(1)))
            addView(text("天境 AI 创作会员", 17f, ink, bold = true).apply {
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(30)).apply {
                marginStart = dp(12)
                marginEnd = dp(12)
            })
            addView(rule(), LinearLayout.LayoutParams(dp(18), dp(1)))
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val gold = if (dark) 0xffefc479.toInt() else 0xffb77e2e.toInt()
        val captionGold = if (dark) 0xffd4b788.toInt() else 0xff886b41.toInt()
        fun accolade(value: String, label: String, showStars: Boolean = false) = FrameLayout(context).apply {
            for (end in listOf(false, true)) {
                addView(asset(R.drawable.membership_laurel).apply {
                    scaleX = if (end) -1f else 1f
                }, FrameLayout.LayoutParams(dp(20), dp(40),
                    Gravity.CENTER_VERTICAL or (if (end) Gravity.END else Gravity.START)))
            }
            addView(stack().apply {
                minimumHeight = dp(58)
                gravity = Gravity.CENTER
                setPadding(dp(12), 0, dp(12), 0)
                addView(text(value, 14f, gold, bold = true).apply {
                    gravity = Gravity.CENTER
                    if (showStars) contentDescription = "${value} 分，满分 5 分"
                })
                if (showStars) {
                    addView(text("★★★★★", 10f, gold).apply {
                        gravity = Gravity.CENTER
                        letterSpacing = 0.06f
                        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                    })
                }
                addView(text(label, 10.5f, captionGold).apply { gravity = Gravity.CENTER },
                    LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(2) })
            }, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER))
        }
        addView(row().apply {
            for (award in listOf(
                accolade("人气推荐", "App Store"),
                accolade("超100万", "全球用户选择"),
                accolade("4.9", "App 评分", showStars = true),
            )) {
                addView(award, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                    setMargins(dp(4), 0, dp(4), 0)
                })
            }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(15) })
    }

    private fun membershipBenefits(data: MembershipCatalog) = stack().apply {
        addView(row().apply {
            val heading = SpannableString(data.benefitSectionTitle)
            for (count in Regex("[0-9]+[+＋]").findAll(heading)) {
                heading.setSpan(ForegroundColorSpan(0xff4285f4.toInt()), count.range.first,
                    count.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            addView(text(heading, 16f, ink).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
            addView(text("权益对比", 12f, blue).apply {
                setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, ProfileIcon.CHEVRON.drawable(blue, dp(12)), null)
                setPadding(dp(8), 0, dp(4), 0)
                background = ripple(null)
                setOnClickListener { onOpenComparison() }
            }, LinearLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT))
        }, LinearLayout.LayoutParams(MATCH_PARENT, dp(42)))
        data.benefitCards.chunked(4).forEach { group ->
            addView(row().apply {
                weightSum = 4f
                group.forEach { (title, caption, iconUrl) ->
                    addView(stack().apply {
                        gravity = Gravity.CENTER
                        addView(ImageView(context).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                            Glide.with(context).load(iconUrl).fitCenter().into(this)
                        }, LinearLayout.LayoutParams(dp(26), dp(26)))
                        addView(text(title, 12.5f, ink, bold = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
                            LinearLayout.LayoutParams(WRAP_CONTENT, dp(21)).apply { topMargin = dp(3) })
                        addView(text(caption, 10.5f, muted).apply {
                            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                            maxLines = 2
                            ellipsize = TextUtils.TruncateAt.END
                        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
                    }, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
                }
            }, LinearLayout.LayoutParams(MATCH_PARENT, dp(83)))
        }
    }

    private fun computeCard(plan: ProfilePlan, index: Int) = FrameLayout(context).apply {
        val (art, tint, base) = when (index % 3) {
            0 -> Triple(R.drawable.compute_prism, 0xff9cdef5.toInt(), 0xff02060e.toInt())
            1 -> Triple(R.drawable.compute_coil, 0xffffc483.toInt(), 0xff0b0807.toInt())
            else -> Triple(R.drawable.compute_stack, 0xffa6debe.toInt(), 0xff050908.toInt())
        }
        background = rounded(11f, base)
        clipToOutline = true
        addView(FrameLayout(context).apply {
            addView(asset(art).apply { scaleType = ImageView.ScaleType.CENTER_CROP },
                FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(View(context).apply {
                background = gradient(0f, GradientDrawable.Orientation.LEFT_RIGHT, base, layer(base, 0))
            }, FrameLayout.LayoutParams(dp(16), MATCH_PARENT))
        }, FrameLayout.LayoutParams(dp(125), MATCH_PARENT, Gravity.END))
        val details = stack().apply {
            setPadding(dp(10), 0, dp(10), dp(7))
            addView(text(plan.title, 11f, Color.WHITE).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setShadowLayer(dp(2).toFloat(), 0f, 0f, Color.BLACK)
            }, LinearLayout.LayoutParams(MATCH_PARENT, dp(18)))
            addView(text(plan.credits, 23f, Color.WHITE, bold = true).apply {
                maxLines = 1
                TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 9, 23, 1, TypedValue.COMPLEX_UNIT_SP)
            }, LinearLayout.LayoutParams(MATCH_PARENT, dp(29)))
            addView(text("到账算力", 9f, tint), LinearLayout.LayoutParams(MATCH_PARENT, dp(14)))
            addView(View(context).apply { setBackgroundColor(layer(tint, 62)) },
                LinearLayout.LayoutParams(MATCH_PARENT, dp(1)).apply { topMargin = dp(6) })
            addView(text("¥${plan.price}", 14f, Color.WHITE, bold = true).apply {
                maxLines = 1
                TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 9, 14, 1, TypedValue.COMPLEX_UNIT_SP)
            }, LinearLayout.LayoutParams(MATCH_PARENT, dp(23)))
        }
        addView(details, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
        val selectionMark = ImageView(context).apply {
            isDuplicateParentStateEnabled = true
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_selected), rounded(8f, tint))
            }
            setImageDrawable(StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_selected), ProfileIcon.CHECK.drawable(base, dp(10)))
            })
            scaleType = ImageView.ScaleType.CENTER
        }
        addView(selectionMark, FrameLayout.LayoutParams(dp(15), dp(15), Gravity.TOP or Gravity.START).apply {
            marginStart = dp(9)
            topMargin = dp(9)
        })
        foreground = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_selected), rounded(11f, Color.TRANSPARENT).apply { setStroke(dp(2), tint) })
        }
        contentDescription = "${plan.title}，到账 ${plan.credits} 算力，${plan.price} 元"
        setOnClickListener { selectPlan(plan) }
    }

    private fun planCard(plan: ProfilePlan) = FrameLayout(context).apply {
        val accent = if (dark) lighten(plan.accent) else plan.accent
        val priceInk = accent
        val info = stack().apply {
            setPadding(dp(8), dp(6), dp(8), 0)
            addView(row().apply {
                addView(asset(R.drawable.profile_membership_crown), LinearLayout.LayoutParams(dp(22), dp(19)))
                if (plan.group.isNotBlank() && plan.badge.isEmpty()) addView(text(plan.group, 9f, accent).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { marginStart = dp(3) })
            }, LinearLayout.LayoutParams(MATCH_PARENT, dp(19)))
            addView(text(plan.title, 10f, ink, bold = true).apply {
                maxLines = 1
                setHorizontallyScrolling(false)
                TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 8, 10, 1, TypedValue.COMPLEX_UNIT_SP)
            }, LinearLayout.LayoutParams(MATCH_PARENT, dp(19)).apply {
                topMargin = dp(if (plan.badge.isNotEmpty()) 6 else 3)
            })
            val price = row().apply {
                addView(text("¥", 9f, priceInk, bold = true), LinearLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT))
                addView(text(plan.price.toString(), 15f, priceInk, bold = true), LinearLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT))
                addView(text(if (plan.days > 0) " /${membershipDuration(plan.days)}" else "", 8.5f, muted).apply { maxLines = 1 }, LinearLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT))
            }
            addView(price, LinearLayout.LayoutParams(MATCH_PARENT, dp(20)))
            val summary = if (plan.features.size <= 6) plan.features else plan.features.take(5) + "共 ${plan.features.size} 项权益"
            summary.forEachIndexed { index, feature ->
                addView(text(feature, 8.75f, ink).withIcon(ProfileIcon.CHECK, 9, accent, 4).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(MATCH_PARENT, dp(13)).apply {
                    if (index == 0) topMargin = dp(6)
                })
            }
        }
        addView(info, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val reward = stack().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(4), 0)
            background = if (dark) rounded(8f, pageSurface).apply {
                setStroke(1, surfaceOutline)
            } else gradient(8f, GradientDrawable.Orientation.TL_BR, layer(accent, 12), layer(accent, 33))
            addView(text("赠送算力", 8.75f, ink).withIcon(ProfileIcon.GIFT, 11, accent, 3),
                LinearLayout.LayoutParams(MATCH_PARENT, dp(13)))
            addView(text(plan.credits, 13f, priceInk, bold = true).apply {
                maxLines = 1
                paint.shader = LinearGradient(0f, 0f, dp(88).toFloat(), 0f,
                    accent, priceInk, Shader.TileMode.CLAMP)
            }, LinearLayout.LayoutParams(MATCH_PARENT, dp(18)))
        }
        addView(reward, FrameLayout.LayoutParams(MATCH_PARENT, dp(33), Gravity.BOTTOM).apply {
            marginStart = dp(8)
            marginEnd = dp(8)
            bottomMargin = dp(if (plan.badge.isNotEmpty()) 8 else 6)
        })

        if (plan.badge.isNotEmpty()) {
            val fill = plan.badgeColor
            val end = plan.badgeEndColor
            val ink = if (fill == null) Color.WHITE else {
                val first = ColorUtils.calculateLuminance(fill)
                val last = end?.let(ColorUtils::calculateLuminance) ?: first
                if ((minOf(first, last) + 0.05) / 0.05 > 1.05 / (maxOf(first, last) + 0.05)) Color.BLACK else Color.WHITE
            }
            val ribbon = text(plan.badge, 9f, ink, bold = true).withIcon(ProfileIcon.FLAME, 10, ink, 2).apply {
                setPadding(dp(4), 0, dp(5), 0)
                val shape = when {
                    fill == null -> gradient(8f, GradientDrawable.Orientation.TL_BR, 0xfff85d61.toInt(), 0xfffc7860.toInt(), 0xffffaa55.toInt())
                    end == null -> rounded(8f, fill)
                    else -> gradient(8f, GradientDrawable.Orientation.TL_BR, fill, end)
                }
                background = shape.apply {
                    val small = dp(8).toFloat()
                    val corner = dp(12).toFloat()
                    cornerRadii = floatArrayOf(small, small, corner, corner, 0f, 0f, small, small)
                }
            }
            addView(ribbon, FrameLayout.LayoutParams(WRAP_CONTENT, dp(17), Gravity.TOP or Gravity.END))
        }
        elevation = dp(if (plan.badge.isNotEmpty()) 2 else 1).toFloat()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            outlineAmbientShadowColor = plan.accent
            outlineSpotShadowColor = plan.accent
        }
        background = ripple(MembershipCardBackground(context, plan))
        foreground = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_selected), rounded(12f, Color.TRANSPARENT).apply {
                setStroke(dp(1), blue)
            })
        }
        setOnClickListener { selectPlan(plan) }
    }

    private fun selectPlan(plan: ProfilePlan, scrollToPlan: Boolean = true) {
        selectedPlan = plan
        requestedKey = plan.key
        plans.forEachIndexed { index, item ->
            val active = plan == item
            planCards[index].isSelected = active
            val dot = planDots[index]
            dot.background = if (active) gradient(5f, GradientDrawable.Orientation.LEFT_RIGHT,
                0xff4c95fc.toInt(), 0xff7861ff.toInt()) else rounded(5f, if (dark) 0xff636363.toInt() else 0xffcad7ec.toInt())
            (dot.parent as View).isSelected = active
        }
        if (scrollToPlan) planCarousel.showPage(plans.indexOf(plan))
    }

    private fun asset(resource: Int) = ImageView(context).apply {
        setImageResource(resource)
        scaleType = ImageView.ScaleType.FIT_CENTER
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun TextView.withIcon(symbol: ProfileIcon, size: Int, color: Int = blue, gap: Int = 4) = apply {
        setCompoundDrawablesRelativeWithIntrinsicBounds(symbol.drawable(color, dp(size)), null, null, null)
        compoundDrawablePadding = dp(gap)
    }

    private fun text(value: CharSequence, size: Float, color: Int, bold: Boolean = false) = AppCompatTextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = AppTypography.face(context, if (bold) 700 else 400)
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun row() = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun stack() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    private fun panel(radius: Float) = (
        if (dark) rounded(radius, pageSurface) else gradient(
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

    private fun layer(color: Int, alpha: Int) = (color and 0xffffff) or (alpha shl 24)
    private fun lighten(color: Int) = androidx.core.graphics.ColorUtils.blendARGB(color, Color.WHITE, 0.37f)

}

private class PlanCarousel(
    context: Context,
    private val lane: LinearLayout,
    private val onVisiblePlan: (Int) -> Unit,
    private val onPageSwipe: (Int) -> Unit,
) : HorizontalScrollView(context) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val density = resources.displayMetrics.density
    private var downX = 0f
    private var downY = 0f
    private var swiping = false
    private var userScrolling = false

    init {
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        isFillViewport = false
        addView(lane, FrameLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val available = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        val visible = lane.childCount.coerceIn(1, 3)
        val gap = (7 * density).roundToInt()
        val cardWidth = ((available - gap * (visible - 1)) / visible).coerceAtLeast((96 * density).roundToInt())
        for (index in 0 until lane.childCount) {
            lane.getChildAt(index).layoutParams.width = cardWidth
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (scrollLimit() > 0) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) userScrolling = true
            return super.onInterceptTouchEvent(event)
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                swiping = false
                lane.animate().cancel()
                lane.translationX = 0f
            }
            MotionEvent.ACTION_MOVE -> {
                val travel = abs(event.x - downX)
                if (travel > touchSlop && travel > abs(event.y - downY)) {
                    swiping = true
                    parent.requestDisallowInterceptTouchEvent(true)
                    return true
                }
            }
        }
        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!swiping) return super.onTouchEvent(event)
        val travel = event.x - downX
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> lane.translationX = (travel * 0.13f).coerceIn(-10 * density, 10 * density)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val cancelled = event.actionMasked == MotionEvent.ACTION_CANCEL
                if (!cancelled && abs(travel) >= 18 * density) onPageSwipe(if (travel < 0) 1 else -1)
                lane.animate().translationX(0f).setDuration(170).start()
                parent.requestDisallowInterceptTouchEvent(false)
                swiping = false
            }
        }
        return true
    }

    override fun onScrollChanged(x: Int, y: Int, oldX: Int, oldY: Int) {
        super.onScrollChanged(x, y, oldX, oldY)
        val limit = scrollLimit()
        if (userScrolling && limit > 0 && lane.childCount > 0) {
            val index = (x.coerceIn(0, limit).toFloat() / limit * (lane.childCount - 1)).roundToInt()
            onVisiblePlan(index)
        }
    }

    fun showPage(index: Int) {
        userScrolling = false
        val card = lane.getChildAt(index) ?: return
        smoothScrollTo((card.left - (width - card.width) / 2).coerceIn(0, scrollLimit()), 0)
    }

    private fun scrollLimit() = (lane.width - (width - paddingLeft - paddingRight)).coerceAtLeast(0)
}
