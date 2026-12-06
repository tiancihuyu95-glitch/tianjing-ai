package com.fantui.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ComposeShader
import android.graphics.LightingColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import kotlin.math.roundToInt

internal const val PROFILE_INPUT_MIN_HEIGHT_DP = 40

internal abstract class ProfileFormPage(
    context: Context,
    @DrawableRes artwork: Int,
) : ProfileSubpageView(context) {
    protected val secondary = if (dark) 0xffbac3d2.toInt() else 0xff4b6080.toInt()
    private val backdrop = FormBackdrop(
        BitmapFactory.decodeResource(resources, artwork), dark, pageSurface,
    )
    private val fields = LinearLayout(context).apply { orientation = VERTICAL }
    private var backdropHeight = 0
    private var backdropWidth = 0

    init { background = backdrop }

    protected fun addForm(build: LinearLayout.() -> Unit) {
        fields.build()
        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            addView(fields, FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL,
            ))
        }
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        // Leave the backdrop anchored while the keyboard reduces the scrolling viewport.
        backdropHeight = if (width == backdropWidth) maxOf(height, backdropHeight) else height
        backdropWidth = width
        backdrop.viewportHeight = backdropHeight
        positionForm(width)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun positionForm(width: Int) {
        if (width <= 0) return
        val params = fields.layoutParams ?: return
        val formWidth = (width - paddingLeft - paddingRight).coerceIn(0, dp(465))
        if (params.width != formWidth) {
            params.width = formWidth
            fields.layoutParams = params
        }
        val top = ((backdropHeight * 0.372f).roundToInt() - paddingTop - dp(48))
            .coerceAtLeast(dp(8))
        if (fields.paddingTop != top) fields.setPaddingRelative(dp(22), top, dp(22), dp(28))
    }

    protected fun formRow(gap: Int = 0) = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(gap)
    }

    protected fun formLabel(value: String, size: Float, color: Int = ink, weight: Int = 500) =
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface = AppTypography.face(context, weight)
            includeFontPadding = false
        }

    protected fun LinearLayout.addFormHeading(title: String, description: String) {
        addView(formLabel(title, 34f, weight = 750), formRow())
        addView(formLabel(description, 16f, secondary), formRow(14))
    }

    protected fun formField(icon: ProfileIcon, editor: EditText) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(PROFILE_INPUT_MIN_HEIGHT_DP)
        setAddStatesFromChildren(true)
        setPaddingRelative(dp(14), 0, dp(14), 0)
        background = fieldBackground()
        addView(ImageView(context).apply {
            setImageDrawable(icon.drawable(secondary, dp(18)))
            scaleType = ImageView.ScaleType.CENTER
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(dp(18), dp(20)))
        addView(View(context).apply {
            setBackgroundColor(if (dark) context.getColor(R.color.card_divider) else 0xffb9c7dc.toInt())
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(dp(1), dp(16)).apply { marginStart = dp(10) })
        editor.apply {
            textSize = 16f
            typeface = AppTypography.face(context, 500)
            setTextColor(ink)
            setHintTextColor(secondary)
            includeFontPadding = false
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(PROFILE_INPUT_MIN_HEIGHT_DP)
            background = null
            setPadding(0, dp(5), 0, dp(5))
        }
        addView(editor, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(10)
        })
    }

    private fun fieldBackground() = StateListDrawable().apply {
        val fill = if (dark) context.getColor(R.color.card_background) else 0xfaffffff.toInt()
        fun box(border: Int) = GradientDrawable().apply {
            cornerRadius = dp(PROFILE_INPUT_MIN_HEIGHT_DP).toFloat()
            setColor(fill)
            setStroke(dp(1), border)
        }
        addState(intArrayOf(android.R.attr.state_focused), box(0xff4285f4.toInt()))
        addState(intArrayOf(), box(if (dark) surfaceOutline else Color.TRANSPARENT))
    }

    protected fun formAction(title: String, onClick: () -> Unit) = Button(context).apply {
        text = title
        isAllCaps = false
        textSize = 17f
        typeface = AppTypography.face(context, 700)
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        minimumHeight = dp(52)
        setPaddingRelative(dp(12), dp(10), dp(12), dp(10))
        stateListAnimator = null
        background = RippleDrawable(
            ColorStateList.valueOf(0x35ffffff),
            GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xff2869e7.toInt(), 0xff3475eb.toInt())).apply {
                cornerRadius = dp(50).toFloat()
            },
            null,
        )
        setOnClickListener { onClick() }
    }
}

private class FormBackdrop(
    private val bitmap: Bitmap,
    private val dark: Boolean,
    surface: Int,
) : Drawable() {
    private val image = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    private val matrix = Matrix()
    private val underlay = Paint().apply { color = surface }
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        if (dark) colorFilter = LightingColorFilter(0xffa5b6d3.toInt(), 0)
    }
    var viewportHeight = 0
        set(value) {
            if (field == value) return
            field = value
            updateShader()
            invalidateSelf()
        }

    override fun onBoundsChange(bounds: Rect) = updateShader()

    private fun updateShader() {
        val height = maxOf(bounds.height(), viewportHeight)
        if (bounds.isEmpty || height <= 0) return
        val scale = height.toFloat() / bitmap.height
        matrix.setScale(scale, scale)
        matrix.postTranslate(bounds.exactCenterX() - bitmap.width * scale / 2f, bounds.top.toFloat())
        image.setLocalMatrix(matrix)
        paint.shader = if (dark) {
            val mask = LinearGradient(
                0f, bounds.top.toFloat(), 0f, bounds.top + height.toFloat(),
                intArrayOf(0x16ffffff, 0x38ffffff, 0x96ffffff.toInt(), 0x71ffffff,
                    0x12ffffff, 0x08ffffff, 0x28ffffff),
                floatArrayOf(0f, 0.12f, 0.22f, 0.38f, 0.53f, 0.77f, 1f),
                Shader.TileMode.CLAMP,
            )
            ComposeShader(image, mask, PorterDuff.Mode.DST_IN)
        } else image
    }

    override fun draw(canvas: Canvas) {
        if (dark) canvas.drawRect(bounds, underlay)
        canvas.drawRect(bounds, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        underlay.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Android")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
