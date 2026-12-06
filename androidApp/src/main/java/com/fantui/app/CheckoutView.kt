package com.fantui.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.PathInterpolator
import android.widget.*
import androidx.core.graphics.Insets
import java.text.NumberFormat
import java.util.Locale

internal class CheckoutView(context: Context, onBack: () -> Unit) : ProfileSubpageView(context) {
    private val paper = if (dark) 0xff212327.toInt() else Color.WHITE
    private val backgroundColor = if (dark) 0xff161719.toInt() else 0xfff5f6f8.toInt()
    private val textColor = if (dark) 0xfff1f2f4.toInt() else 0xff202329.toInt()
    private val subtle = if (dark) 0xffadb0b6.toInt() else 0xff626872.toInt()
    private val rule = if (dark) 0xff36383d.toInt() else 0xffe9eaed.toInt()
    private val blue = 0xff245edb.toInt()
    private val body = column()
    private val scroll = ScrollView(context)
    private val dock = column()
    private var options: LinearLayout? = null
    private val pageShape = GradientDrawable().apply { setColor(backgroundColor) }
    private var pressProgress = 0f
    private var pressMotion: ValueAnimator? = null

    init {
        background = pageShape
        clipToOutline = true
        addToolbar("确认订单", 0, onBack, foreground = textColor)
        scroll.isVerticalScrollBarEnabled = false
        body.setPadding(dp(16), dp(14), dp(16), dp(24))
        scroll.addView(body)
        addView(scroll, LayoutParams(MATCH_PARENT, 0, 1f))
        dock.setBackgroundColor(paper)
        addView(dock, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    override fun applyInsets(insets: Insets) {
        setPadding(insets.left, insets.top, insets.right, 0)
        dock.setPadding(0, 0, 0, insets.bottom)
    }

    private fun column() = LinearLayout(context).apply { orientation = VERTICAL }
    private fun row() = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }
    private fun label(value: String, size: Int, weight: Int = 450, color: Int = textColor) = TextView(context).apply {
        text = value
        textSize = size.toFloat()
        typeface = AppTypography.face(context, weight)
        setTextColor(color)
        includeFontPadding = false
    }
    private fun icon(symbol: ProfileIcon, color: Int, size: Int) = ImageView(context).apply {
        setImageDrawable(symbol.drawable(color, dp(size)))
        scaleType = ImageView.ScaleType.CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private fun card(top: Int = 12) = column().also {
        it.background = shape(paper, 12)
        it.setPadding(dp(18), dp(16), dp(18), dp(16))
        body.addView(it, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(top) })
    }
    private fun divider(parent: LinearLayout, top: Int = 0, bottom: Int = 0) {
        parent.addView(View(context).apply { setBackgroundColor(rule) }, LayoutParams(MATCH_PARENT, 1).apply {
            topMargin = dp(top)
            bottomMargin = dp(bottom)
        })
    }
    private fun pair(parent: LinearLayout, name: String, value: String) {
        parent.addView(row().apply {
            minimumHeight = dp(30)
            addView(label(name, 14, color = subtle))
            addView(label(value, 14, 550).apply { gravity = Gravity.END }, LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dp(12) })
        })
    }
    private fun reset() {
        body.removeAllViews()
        dock.removeAllViews()
        options = null
    }

    fun order(title: String, group: String, member: Boolean, days: Int, credits: Long, accountId: String,
              features: List<String>, original: Long, due: Long) {
        reset()
        val product = card(0)
        product.addView(row().apply {
            val tint = if (dark) 0xff30343b.toInt() else 0xffeff1f5.toInt()
            addView(icon(if (member) ProfileIcon.CROWN else ProfileIcon.LAYERS, textColor, 23).apply {
                background = shape(tint, 10)
            }, LayoutParams(dp(44), dp(44)))
            addView(column().apply {
                addView(label(if (member) listOf("会员套餐", group).filter(String::isNotBlank).distinct().joinToString(" · ") else "算力增购", 12, color = subtle))
                addView(label(title, 21, 650), LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(3) })
            }, LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dp(12) })
        })
        divider(product, 16, 8)
        if (member) pair(product, "会员有效期", membershipDuration(days))
        pair(product, if (member) "赠送算力" else "到账算力", NumberFormat.getIntegerInstance(Locale.CHINA).format(credits) + " 算力")
        if (features.isNotEmpty()) {
            divider(product, 8, 6)
            features.filter(String::isNotBlank).forEach { value ->
                product.addView(row().apply {
                    addView(icon(ProfileIcon.CHECK, subtle, 13), LayoutParams(dp(16), dp(20)))
                    addView(label(value, 13, color = subtle), LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dp(6) })
                    setPadding(0, dp(4), 0, dp(4))
                })
            }
        }
        val bill = card()
        bill.addView(label("订单明细", 16, 630), LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(8) })
        pair(bill, "到账账号", "ID $accountId")
        pair(bill, "商品金额", "¥${yuan(original)}")
        if (original > due) pair(bill, "优惠抵扣", "−¥${yuan(original - due)}")
        options = bill
    }

    fun option(title: String, value: String, click: () -> Unit) {
        val parent = options ?: return
        divider(parent, 7)
        parent.addView(row().apply {
            minimumHeight = dp(44)
            isFocusable = true
            setOnClickListener { click() }
            addView(label(title, 14, color = subtle))
            addView(label(value, 14, 500).apply {
                gravity = Gravity.END
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }, LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dp(10) })
            addView(icon(ProfileIcon.CHEVRON, subtle, 12), LayoutParams(dp(16), dp(20)).apply { leftMargin = dp(4) })
        })
    }
    fun orderNumber(number: String) { options?.let { pair(it, "订单号", number) } }

    private fun actionButton(title: String, click: () -> Unit) = Button(context).apply {
        text = title
        textSize = 16f
        typeface = AppTypography.face(context, 600)
        setTextColor(Color.WHITE)
        backgroundTintList = null
        stateListAnimator = null
        background = shape(blue, 1000)
        minimumHeight = dp(48)
        minWidth = dp(120)
        setPadding(dp(18), dp(10), dp(18), dp(10))
        setOnClickListener { click() }
    }
    fun payBar(amount: Long, title: String, click: () -> Unit) {
        divider(dock)
        dock.addView(row().apply {
            setPadding(dp(20), dp(12), dp(16), dp(12))
            addView(column().apply {
                addView(label("实付金额", 12, color = subtle))
                addView(label("¥${yuan(amount)}", 25, 650))
            }, LayoutParams(0, WRAP_CONTENT, 1f))
            addView(actionButton(title, click), LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = dp(10) })
        })
    }

    fun status(message: String, action: String? = null, click: () -> Unit = {}) {
        reset()
        body.addView(column().apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(54), dp(16), dp(24))
            if (action == null) addView(ProgressBar(context), LayoutParams(dp(22), dp(22)))
            addView(label(message, 15, 500, subtle).apply { gravity = Gravity.CENTER },
                LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })
            if (action != null) addView(actionButton(action, click), LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(18) })
        })
    }

    fun choiceSheet(title: String, rows: List<CheckoutOption>, select: (String) -> Unit) =
        CheckoutSheet(context, title, null, select).apply { choices(rows); show() }

    fun paymentSheet(amount: Long, select: (String) -> Unit) =
        CheckoutSheet(context, "选择支付方式", amount, select).apply {
            setOnShowListener { animatePagePress(true) }
            setOnDismissListener { animatePagePress(false) }
            show()
        }

    private fun animatePagePress(pressed: Boolean) {
        pressMotion?.cancel()
        if (!isAttachedToWindow) return
        pressMotion = ValueAnimator.ofFloat(pressProgress, if (pressed) 1f else 0f).apply {
            duration = if (pressed) 230L else 200L
            interpolator = PathInterpolator(.22f, .72f, .25f, 1f)
            addUpdateListener {
                pressProgress = it.animatedValue as Float
                applySheetBackdropPress(pressProgress)
                pageShape.cornerRadius = dp(18) * pressProgress
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        pressMotion?.cancel()
        super.onDetachedFromWindow()
    }
}
