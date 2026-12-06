package com.fantui.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Shader
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import androidx.appcompat.widget.AppCompatTextView
import kotlin.math.roundToInt

internal class ProfileNicknameView(
    context: Context, sizeSp: Float, normalColor: Int, private val onCover: Boolean,
) : AppCompatTextView(context) {
    private val density = resources.displayMetrics.density
    private val band = 46f * density
    private val lightHeader = !onCover && !context.isDarkTheme
    private val gold = LinearGradient(
        0f, 0f, band, band * 0.18f,
        if (lightHeader) intArrayOf(0xff734825.toInt(), 0xff956430.toInt(), 0xffad742d.toInt(), 0xff956430.toInt(), 0xff734825.toInt())
        else intArrayOf(0xfff1c988.toInt(), 0xfff8d9a1.toInt(), 0xfffff4d8.toInt(), 0xfff8d9a1.toInt(), 0xfff1c988.toInt()),
        floatArrayOf(0f, 0.30f, 0.52f, 0.74f, 1f), Shader.TileMode.CLAMP,
    )
    private val transform = Matrix()
    private var member = false

    init {
        textSize = sizeSp
        setTextColor(normalColor)
        typeface = AppTypography.face(context, 700)
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        compoundDrawablePadding = (4 * density).roundToInt()
    }

    fun bind(nickname: String, isMember: Boolean) {
        if (!TextUtils.equals(text, nickname)) text = nickname
        contentDescription = if (isMember) "$nickname，VIP 会员" else null
        if (member == isMember) return
        member = isMember
        setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, if (member) R.drawable.profile_vip_badge else 0, 0)
        paint.shader = if (member) gold else null
        if (member && onCover) setShadowLayer(1.5f * density, 0f, density * 0.5f, 0x99533721.toInt())
        else setShadowLayer(0f, 0f, 0f, 0)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (member) {
            val elapsed = drawingTime % 4400L
            val motion = Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled()
            val progress = if (motion) (elapsed / 1450f).coerceAtMost(1f) else 0.5f
            val visibleTextWidth = width - compoundPaddingLeft - compoundPaddingRight
            transform.setTranslate(-band + (visibleTextWidth + 2 * band) * progress, 0f)
            gold.setLocalMatrix(transform)
            if (motion && isShown && windowVisibility == VISIBLE) {
                if (elapsed < 1450L) postInvalidateOnAnimation() else postInvalidateDelayed(4400L - elapsed)
            }
        }
        super.onDraw(canvas)
    }
}
