package com.fantui.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import kotlin.math.roundToInt

internal class MembershipBannerView(context: Context, onOpen: () -> Unit) : FrameLayout(context) {
    private val headline = label("升级高级会员，解锁全部功能", Color.WHITE, 700)
    private val action = label("新人体验", 0xfffff4ea.toInt(), 640).apply {
        gravity = Gravity.CENTER
        setOnClickListener { onOpen() }
    }
    private val benefits = listOf(
        ProfileIcon.VIP to "VIP功能",
        ProfileIcon.BOLT to "优先通道",
        ProfileIcon.INFINITY to "抢先体验",
        ProfileIcon.CUBE to "高级模型",
        ProfileIcon.NO_ADS to "去广告",
    ).map { (symbol, title) ->
        val icon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        Benefit(symbol, icon, label(title, 0xffc1dbff.toInt(), 500).apply { gravity = Gravity.CENTER })
    }
    private val layers = buildList {
        add(Layer(headline, 27f, 18f, 352f, 40f))
        add(Layer(action, 396f, 18f, 115f, 39f))
        benefits.forEachIndexed { index, benefit ->
            val center = 56f + index * 104f
            add(Layer(benefit.icon, center - 15f, 73f, 30f, 29f))
            add(Layer(benefit.text, center - 47f, 103f, 94f, 25f))
        }
    }
    private val decoration = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rays = listOf(
        Path().apply {
            moveTo(368f, -14f)
            lineTo(402f, -3f)
            lineTo(454f, 38f)
            lineTo(502f, -10f)
            lineTo(524f, 11f)
            lineTo(454f, 62f)
            lineTo(387f, 14f)
            lineTo(392f, 83f)
            lineTo(376f, 80f)
            close()
        } to 0x196cbaff,
        Path().apply {
            moveTo(466f, -10f)
            lineTo(482f, -4f)
            lineTo(504f, 28f)
            lineTo(538f, 16f)
            lineTo(512f, 105f)
            lineTo(489f, 98f)
            lineTo(518f, 30f)
            lineTo(483f, 37f)
            close()
        } to 0x268abaff,
    )
    private var scale = 0f

    init {
        clipToOutline = true
        setWillNotDraw(false)
        layers.forEach { addView(it.view) }
        setOnClickListener { onOpen() }
    }

    fun updateMembership(days: Long, permanent: Boolean) {
        headline.text = if (permanent) "永久会员" else if (days > 0) "会员生效中 · 剩余 ${days} 天" else "升级高级会员，解锁全部功能"
        action.text = if (days > 0) "查看套餐" else "新人体验"
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val newScale = width.coerceAtLeast(1) / DESIGN_WIDTH
        if (scale != newScale) {
            scale = newScale
            style()
        }
        setMeasuredDimension(width, resolveSize(px(DESIGN_HEIGHT), heightMeasureSpec))
        layers.forEach {
            it.view.measure(
                MeasureSpec.makeMeasureSpec(px(it.width), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(px(it.height), MeasureSpec.EXACTLY),
            )
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        for ((view, x, y, _, _) in layers) {
            val viewLeft = px(x)
            val viewTop = px(y)
            view.layout(viewLeft, viewTop, viewLeft + view.measuredWidth, viewTop + view.measuredHeight)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val saved = canvas.save()
        canvas.scale(scale, scale)
        for ((path, color) in rays) {
            decoration.color = color
            canvas.drawPath(path, decoration)
        }
        decoration.color = 0x188bd1ff
        canvas.drawRoundRect(7f, 6f, 525f, 8f, 1f, 1f, decoration)
        canvas.drawRoundRect(9f, 139f, 523f, 141f, 1f, 1f, decoration)
        canvas.restoreToCount(saved)
    }

    private fun style() {
        background = fill(17f, 0xff387ffd.toInt(), 0xff1962f8.toInt()).apply {
            setStroke(px(1f).coerceAtLeast(1), 0x506dadff)
        }
        foreground = RippleDrawable(ColorStateList.valueOf(0x22ffffff), null,
            fill(17f, Color.WHITE, Color.WHITE))
        headline.setTextSize(TypedValue.COMPLEX_UNIT_PX, 20f * scale)
        action.setTextSize(TypedValue.COMPLEX_UNIT_PX, 17f * scale)
        action.background = RippleDrawable(ColorStateList.valueOf(0x44ffffff),
            fill(20f, 0xfff16d46.toInt(), 0xfff18245.toInt()), null)
        action.setPadding(px(12f), 0, px(11f), 0)
        action.compoundDrawablePadding = px(5f)
        action.setCompoundDrawablesRelativeWithIntrinsicBounds(
            null, null, ProfileIcon.NEXT_CIRCLE.drawable(0xfffff7ec.toInt(), px(16f)), null,
        )
        for (benefit in benefits) {
            benefit.text.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15f * scale)
            benefit.icon.setImageDrawable(benefit.symbol.drawable(0xffc2e0ff.toInt(), px(28f)))
        }
    }

    private fun fill(radius: Float, start: Int, end: Int) =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(start, end)).apply {
            cornerRadius = radius * scale
        }

    private fun label(value: String, color: Int, weight: Int) = TextView(context).apply {
        text = value
        setTextColor(color)
        typeface = AppTypography.face(context, weight)
        gravity = Gravity.CENTER_VERTICAL
        includeFontPadding = false
        maxLines = 1
    }

    private fun px(design: Float) = (design * scale).roundToInt()

    private data class Benefit(val symbol: ProfileIcon, val icon: ImageView, val text: TextView)
    private data class Layer(val view: View, val x: Float, val y: Float, val width: Float, val height: Float)

    private companion object {
        const val DESIGN_WIDTH = 532f
        const val DESIGN_HEIGHT = 146f
    }
}
