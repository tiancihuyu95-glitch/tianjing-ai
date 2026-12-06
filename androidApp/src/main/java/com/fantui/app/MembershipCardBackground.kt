package com.fantui.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.core.graphics.ColorUtils

internal class MembershipCardBackground(
    context: Context,
    private val plan: ProfilePlan,
) : Drawable() {
    private val dark = context.isDarkTheme
    private val pageSurface = context.getColor(R.color.page_background)
    private val density = context.resources.displayMetrics.density
    private val corner = 12f * density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val body = Path()
    private val crest = Path()
    private val reflection = Path()
    private var opacity = 255
    private var backgroundShader: Shader? = null
    private var crestShader: Shader? = null
    private var reflectionShader: Shader? = null

    override fun onBoundsChange(bounds: Rect) {
        if (bounds.isEmpty) return
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        fun tint(amount: Float) = ColorUtils.blendARGB(android.graphics.Color.WHITE, plan.accent, amount)
        val top = if (dark) pageSurface else tint(.18f)
        val base = if (dark) pageSurface else tint(.045f)
        val crestCenter = if (dark) ColorUtils.blendARGB(pageSurface, plan.accent, .5f) else tint(.65f)
        val crestEnd = ColorUtils.blendARGB(top, crestCenter, .32f)
        backgroundShader = LinearGradient(0f, 0f, w * 0.2f, h * 0.79f, top, base, Shader.TileMode.CLAMP)
        crestShader = LinearGradient(0f, h * 0.18f, w, 0f,
            intArrayOf(crestEnd, crestCenter, crestEnd), floatArrayOf(0f, 0.36f, 1f), Shader.TileMode.CLAMP)
        reflectionShader = LinearGradient(0f, 0f, w * 0.8f, h * 0.22f,
            if (dark) 0x29ffffff else 0x55ffffff.toInt(), 0x00ffffff, Shader.TileMode.CLAMP)

        body.rewind()
        body.addRoundRect(0f, 0f, w, h, corner, corner, Path.Direction.CW)
        crest.rewind()
        crest.moveTo(0f, 0f)
        crest.lineTo(w, 0f)
        crest.lineTo(w, h * 0.12f)
        crest.cubicTo(w * 0.63f, h * 0.045f, w * 0.24f, h * 0.11f, 0f, h * 0.184f)
        crest.close()
        reflection.rewind()
        reflection.moveTo(0f, 0f)
        reflection.lineTo(w * 0.87f, 0f)
        reflection.cubicTo(w * 0.64f, h * 0.02f, w * 0.4f, h * 0.14f, 0f, h * 0.178f)
        reflection.close()
    }

    override fun draw(canvas: Canvas) {
        val save = canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.clipPath(body)
        paint.style = Paint.Style.FILL
        paint.alpha = opacity
        paint.shader = backgroundShader
        canvas.drawPath(body, paint)
        paint.shader = crestShader
        canvas.drawPath(crest, paint)
        paint.shader = reflectionShader
        canvas.drawPath(reflection, paint)
        paint.shader = null
        canvas.restoreToCount(save)
    }

    override fun getOutline(outline: Outline) {
        outline.setRoundRect(bounds, corner)
        outline.alpha = 0.28f
    }

    override fun setAlpha(alpha: Int) { opacity = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Android")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
