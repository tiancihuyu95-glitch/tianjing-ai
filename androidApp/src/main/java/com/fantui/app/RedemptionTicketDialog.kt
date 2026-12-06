package com.fantui.app

import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.text.TextPaint
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.animation.doOnEnd
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import kotlin.math.roundToInt

internal class RedemptionTicketDialog(context: Context, private val onRedeemed: () -> Unit) : Dialog(context) {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        setContentView(RedemptionTicketView(context, onRedeemed, ::dismiss))
        setCanceledOnTouchOutside(true)
    }

    override fun onStart() {
        super.onStart()
        val widthDp = minOf(392, context.resources.configuration.screenWidthDp)
        val width = (widthDp * context.resources.displayMetrics.density).roundToInt()
        window?.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
    }
}

private class RedemptionTicketView(context: Context, private val onRedeemed: () -> Unit, onClose: () -> Unit) : ScrollView(context) {
    private val paper = 0xfffffefa.toInt()
    private val ink = 0xff16233c.toInt()
    private val secondary = 0xff57627a.toInt()
    private val accent = 0xff215dc7.toInt()
    private val border = 0xff24334d.toInt()
    private val rule = 0xffa9b1c0.toInt()
    private val density = resources.displayMetrics.density
    private val stubPaper = TicketPaper(density, true, 0xff1d58c6.toInt(), 0xff4285f4.toInt())
    private val bodyPaper = TicketPaper(density, false, paper, paper)
    private val ticketHeading = label("输入兑换码", 22f, ink, 750)
    private val status = label("", 12f, secondary).apply {
        gravity = Gravity.CENTER
        minimumHeight = dp(22)
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val input = EditText(context).apply {
        id = R.id.redemption_ticket_input
        hint = "请输入兑换码"
        setSingleLine()
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_DONE
        filters = arrayOf(InputFilter.LengthFilter(24))
        textSize = 16f
        typeface = AppTypography.face(context, 500)
        setTextColor(ink)
        setHintTextColor(secondary)
        includeFontPadding = false
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        minimumHeight = dp(PROFILE_INPUT_MIN_HEIGHT_DP)
        background = inputBackground(focused = false)
        setPaddingRelative(dp(15), dp(5), dp(15), dp(5))
        setOnFocusChangeListener { _, focused ->
            background = inputBackground(focused)
        }
        doAfterTextChanged { status.text = "" }
        setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_DONE) {
                submit()
                true
            } else false
        }
    }
    private val redeem = action("立即兑换", ::submit)
    private val seal = SuccessSeal(context)
    private val result = object : AppCompatTextView(context) {
        private val measuringPaint = TextPaint()

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val available = MeasureSpec.getSize(widthMeasureSpec) - compoundPaddingLeft - compoundPaddingRight
            if (available > 0 && text.isNotEmpty()) {
                measuringPaint.set(paint)
                val title = text.toString()
                val size = (14 downTo 11).firstOrNull { sp ->
                    measuringPaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp.toFloat(), resources.displayMetrics)
                    measuringPaint.measureText(title) <= available
                } ?: 11
                if (textSize != TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size.toFloat(), resources.displayMetrics)) {
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, size.toFloat())
                }
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }.apply {
        textSize = 14f
        typeface = AppTypography.face(context, 700)
        setTextColor(ink)
        includeFontPadding = false
        gravity = Gravity.CENTER
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val rewardDetails = label("", 12f, secondary).apply { gravity = Gravity.CENTER }
    private val success = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        visibility = INVISIBLE
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(seal, LinearLayout.LayoutParams(dp(56), dp(56)))
        addView(result, row(12))
        addView(rewardDetails, row(4))
        addView(action("完成", onClose), row(17))
    }
    private val form = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(input, row())
        addView(status, row(4))
        addView(redeem, row(4))
    }
    private val header = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(47)
        setPaddingRelative(dp(17), dp(11), dp(5), dp(6))
        addView(label("天境AI", 15f, Color.WHITE, 800), LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(label("兑换存根", 13f, Color.WHITE, 700), LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
    }
    private val stub = FrameLayout(context).apply {
        background = stubPaper
        addView(header, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            marginEnd = dp(46)
        })
        addView(ImageButton(context).apply {
            contentDescription = "关闭兑换弹窗"
            setImageDrawable(ProfileIcon.CLOSE.drawable(Color.WHITE, dp(18)))
            background = RippleDrawable(ColorStateList.valueOf(0x33ffffff), null, box(20, Color.WHITE))
            setOnClickListener { onClose() }
        }, FrameLayout.LayoutParams(dp(44), dp(43), Gravity.END or Gravity.CENTER_VERTICAL))
    }
    private var redeeming = false
    private var motion: ValueAnimator? = null

    init {
        isFillViewport = false
        isVerticalScrollBarEnabled = false
        isFocusableInTouchMode = true
        descendantFocusability = FOCUS_BEFORE_DESCENDANTS
        overScrollMode = OVER_SCROLL_NEVER
        clipChildren = false
        clipToPadding = false
        setPaddingRelative(dp(20), dp(12), dp(20), dp(14))
        val ticket = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            addView(stub, row())
            addView(buildBody(), row())
        }
        addView(ticket, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        requestFocus()
    }

    private fun buildBody() = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = bodyPaper
        setPaddingRelative(dp(15), dp(14), dp(15), dp(22))
        val inset = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = box(16, Color.TRANSPARENT, border)
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPaddingRelative(dp(13), dp(13), dp(13), dp(12))
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(label("REDEEM", 10f, accent, 700).apply { letterSpacing = 0.21f }, row())
                    addView(ticketHeading, row(3))
                }, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                addView(label("VIP", 17f, accent, 800).apply {
                    gravity = Gravity.CENTER
                    setPaddingRelative(dp(10), dp(6), dp(10), dp(6))
                    background = box(8, 0xffeaf1fd.toInt())
                }, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
            }, row())
            addView(View(context).apply { setBackgroundColor(border) },
                LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(1)))
            addView(FrameLayout(context).apply {
                minimumHeight = dp(173)
                setPadding(dp(13), dp(11), dp(13), dp(10))
                addView(form, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
                addView(success, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            }, row())
            addView(TicketPrint(context, rule, ink), LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(44)).apply {
                marginStart = dp(14)
                marginEnd = dp(14)
            })
            addView(label("天境AI · 兑换凭证", 11f, secondary).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, dp(14))
            }, row())
        }
        addView(inset, row())
    }

    private fun submit() {
        if (redeeming) return
        val code = input.text.toString().trim().uppercase(java.util.Locale.ROOT)
        when {
            code.isEmpty() -> showError("请输入兑换码")
            !CODE_PATTERN.matches(code) -> showError("请检查兑换码格式")
            else -> {
                hideKeyboard()
                status.setTextColor(secondary)
                status.text = "正在兑换…"
                redeeming = true
                redeem.isEnabled = false
                input.isEnabled = false
                accountRequest(AppApi.redeem, org.json.JSONObject().put("code", code)) { response ->
                    response.onSuccess { receipt ->
                        val days = receipt.optInt("days")
                        val credits = receipt.optLong("credits")
                        val planBonus = receipt.optLong("planBonusCredits")
                        val details = buildList {
                            if (days > 0) add(membershipDuration(days))
                            if (credits > 0) add(when {
                                planBonus == credits -> "套餐赠送 ${credits} 算力"
                                planBonus > 0 -> "到账 ${credits} 算力（含套餐赠送 ${planBonus}）"
                                else -> "到账 ${credits} 算力"
                            })
                        }
                        result.text = receipt.optString("planName").ifBlank { "兑换成功" }
                        rewardDetails.text = details.joinToString("\n")
                        onRedeemed()
                        tearStub()
                    }.onFailure {
                        redeeming = false
                        input.isEnabled = true
                        redeem.isEnabled = true
                        showError(it.accountMessage())
                    }
                }
            }
        }
    }

    private fun showError(message: String) {
        status.setTextColor(0xffa82c46.toInt())
        status.text = message
        input.requestFocus()
    }

    private fun tearStub() {
        redeeming = true
        hideKeyboard()
        input.isEnabled = false
        redeem.isEnabled = false
        status.text = ""
        stub.pivotX = stub.width * 0.82f
        stub.pivotY = stub.height.toFloat()
        motion = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 660
            interpolator = PathInterpolator(0.21f, 0.65f, 0.27f, 1f)
            addUpdateListener {
                val progress = it.animatedValue as Float
                bodyPaper.seamOpened = progress > 0.12f
                stubPaper.seamOpened = bodyPaper.seamOpened
                stub.translationX = dp(25) * progress * progress
                stub.translationY = -dp(88) * progress
                stub.rotation = -17f * progress
                stub.alpha = 1f - ((progress - 0.4f) / 0.6f).coerceIn(0f, 1f)
            }
            doOnEnd {
                stub.visibility = INVISIBLE
                showSuccess()
            }
            start()
        }
    }

    private fun showSuccess() {
        form.visibility = INVISIBLE
        ticketHeading.text = "兑换回执"
        success.visibility = VISIBLE
        success.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_AUTO
        motion = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 470
            addUpdateListener {
                val progress = it.animatedValue as Float
                seal.progress = progress
                result.alpha = (progress * 1.6f).coerceAtMost(1f)
            }
            doOnEnd { motion = null }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        motion?.removeAllListeners()
        motion?.cancel()
        motion = null
        super.onDetachedFromWindow()
    }

    private fun hideKeyboard() {
        ViewCompat.getWindowInsetsController(this)?.hide(WindowInsetsCompat.Type.ime())
        requestFocus()
    }

    private fun inputBackground(focused: Boolean) =
        box(PROFILE_INPUT_MIN_HEIGHT_DP, 0xfff0f4fa.toInt(), if (focused) accent else 0xffb0bed4.toInt())

    private fun action(title: String, activate: () -> Unit) = Button(context).apply {
        text = title
        isAllCaps = false
        textSize = 15f
        typeface = AppTypography.face(context, 700)
        setTextColor(Color.WHITE)
        minimumHeight = dp(42)
        setPadding(dp(8), dp(7), dp(8), dp(7))
        stateListAnimator = null
        background = RippleDrawable(ColorStateList.valueOf(0x35ffffff), box(22, 0xff235fcf.toInt()), null)
        setOnClickListener { activate() }
    }

    private fun box(radius: Int, fill: Int, edge: Int = Color.TRANSPARENT) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(fill)
        if (edge != Color.TRANSPARENT) setStroke(dp(1), edge)
    }

    private fun row(top: Int = 0) = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(top)
    }

    private fun label(value: String, size: Float, color: Int, weight: Int = 500) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = AppTypography.face(context, weight)
        includeFontPadding = false
    }

    private fun dp(value: Int) = (value * density).roundToInt()

    private companion object {
        val CODE_PATTERN = Regex("TJ[A-Z0-9]{7}|[A-Z2-7]{24}")
    }
}

private class SuccessSeal(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val check = Path()
    private val visibleCheck = Path()
    private val checkMeasure = PathMeasure()
    private val pop = OvershootInterpolator(1.1f)
    var progress = 0f
        set(value) {
            field = value
            invalidate()
        }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        check.rewind()
        check.moveTo(w * 0.28f, h * 0.51f)
        check.lineTo(w * 0.44f, h * 0.66f)
        check.lineTo(w * 0.73f, h * 0.35f)
        checkMeasure.setPath(check, false)
    }

    override fun onDraw(canvas: Canvas) {
        val size = minOf(width, height).toFloat()
        val scale = pop.getInterpolation((progress / 0.63f).coerceAtMost(1f))
        paint.color = 0xff169a59.toInt()
        paint.style = Paint.Style.FILL
        canvas.drawCircle(width / 2f, height / 2f, size * 0.46f * scale, paint)
        val length = checkMeasure.length * ((progress - 0.24f) / 0.7f).coerceIn(0f, 1f)
        if (length <= 0f) return
        visibleCheck.rewind()
        checkMeasure.getSegment(0f, length, visibleCheck, true)
        paint.color = Color.WHITE
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = size * 0.075f
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        canvas.drawPath(visibleCheck, paint)
    }
}
private class TicketPaper(
    private val density: Float,
    private val isStub: Boolean,
    private val start: Int,
    private val end: Int,
) : Drawable() {
    private val outline = Path()
    private val cuts = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stitch = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99d4e2fa.toInt() }
    var seamOpened = false
        set(value) {
            if (field == value) return
            field = value
            cutPaper()
            invalidateSelf()
        }

    override fun onBoundsChange(bounds: Rect) {
        if (bounds.isEmpty) return
        paint.shader = LinearGradient(bounds.left.toFloat(), 0f, bounds.right.toFloat(), 0f, start, end,
            Shader.TileMode.CLAMP)
        cutPaper()
    }

    private fun cutPaper() {
        if (bounds.isEmpty) return
        outline.rewind()
        cuts.rewind()
        val outer = 14f * density
        val upper = if (isStub) outer else 0f
        val lower = if (isStub) 0f else outer
        outline.addRoundRect(RectF(bounds), floatArrayOf(upper, upper, upper, upper, lower, lower, lower, lower),
            Path.Direction.CW)
        val left = bounds.left.toFloat()
        val top = bounds.top.toFloat()
        val bottom = bounds.bottom.toFloat()
        val pitch = bounds.width() / 13f
        for (index in 1..12) {
            val x = left + pitch * index
            cuts.addCircle(x, if (isStub) top else bottom, 3.2f * density, Path.Direction.CW)
        }
        if (seamOpened) {
            for (index in 1..25) {
                cuts.addCircle(left + bounds.width() * index / 26f, if (isStub) bottom else top,
                    1.6f * density, Path.Direction.CW)
            }
        }
        outline.op(cuts, Path.Op.DIFFERENCE)
    }

    override fun draw(canvas: Canvas) {
        canvas.drawPath(outline, paint)
        if (isStub && !seamOpened) {
            val y = bounds.bottom - density
            for (index in 1..25) canvas.drawCircle(bounds.left + bounds.width() * index / 26f, y,
                0.85f * density, stitch)
        }
    }

    override fun getOutline(outline: Outline) {
        outline.setRoundRect(bounds, 14f * density)
        outline.alpha = 0.7f
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Android") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

private class TicketPrint(context: Context, line: Int, ink: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotColor = line
    private val barColor = ink
    private val bars = intArrayOf(2, 1, 3, 1, 2, 4, 1, 2, 1, 4, 2, 1, 3, 1, 2)

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(canvas: Canvas) {
        val density = resources.displayMetrics.density
        paint.color = dotColor
        for (index in 0..27) canvas.drawCircle(width * (index + 0.5f) / 28f, density, density, paint)
        paint.color = barColor
        val unit = width * 0.83f / ((bars.sum() + bars.size * 2) * 2)
        var x = width * 0.085f
        for (index in 0 until bars.size * 2) {
            val thickness = bars[index % bars.size] * unit
            val top = if (index % 6 == 0) height * 0.36f else height * 0.43f
            canvas.drawRect(x, top, x + thickness, height.toFloat(), paint)
            x += thickness + unit * 2
        }
    }
}
