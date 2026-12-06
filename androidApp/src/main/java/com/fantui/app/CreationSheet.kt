package com.fantui.app

import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.animation.doOnEnd
import androidx.appcompat.widget.AppCompatImageView
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.core.widget.doAfterTextChanged
import com.bumptech.glide.Glide
import kotlin.math.roundToInt

internal class CreationSheet(
    private val context: Context,
    title: String,
    displayTitle: Boolean = false,
) {
    private val dark = context.isDarkTheme
    private val ink = if (dark) 0xfff4f4f4.toInt() else 0xff16243d.toInt()
    private val muted = if (dark) 0xffbcbcbc.toInt() else 0xff526681.toInt()
    private val fieldColor = if (dark) 0xff262626.toInt() else 0xffedf3fd.toInt()
    private var close: (() -> Unit)? = null
    private var nextAction: (() -> Unit)? = null
    private val mask = View(context).apply {
        setBackgroundColor(0x85000000.toInt())
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val root = object : FrameLayout(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val params = panel.layoutParams as LayoutParams
            val availableWidth = MeasureSpec.getSize(widthMeasureSpec) - params.leftMargin - params.rightMargin
            params.width = availableWidth.coerceIn(1, px(420))
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }.apply {
        isFocusableInTouchMode = true
        setOnClickListener { dismiss() }
        ViewCompat.setAccessibilityPaneTitle(this, title)
    }
    private val body = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(px(16), px(11), px(16), px(16))
    }
    private val panel = ScrollView(context).apply {
        isFillViewport = true
        isClickable = true
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        background = if (displayTitle) {
            GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                if (dark) intArrayOf(0xff2b2c3e.toInt(), 0xff22232d.toInt())
                else intArrayOf(0xffeeeffb.toInt(), 0xfff9faff.toInt()),
            ).apply { cornerRadius = px(24).toFloat() }
        } else rounded(24, context.getColor(R.color.card_background))
        clipToOutline = true
        addView(body, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
    }

    init {
        root.addView(mask, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        root.addView(panel, FrameLayout.LayoutParams(px(420), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        val heading = FrameLayout(context).apply {
            minimumHeight = px(if (displayTitle) 47 else 43)
            val headingText = if (displayTitle) styledTitle(title) else label(title, 18f, ink, 700)
            ViewCompat.setAccessibilityHeading(headingText, true)
            addView(headingText, FrameLayout.LayoutParams(
                if (displayTitle) FrameLayout.LayoutParams.WRAP_CONTENT else FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                if (displayTitle) Gravity.CENTER else Gravity.CENTER_VERTICAL,
            ).apply {
                marginStart = px(if (displayTitle) 44 else 4)
                marginEnd = px(if (displayTitle) 44 else 39)
            })
            addView(ImageButton(context).apply {
                contentDescription = "关闭弹窗"
                scaleType = ImageView.ScaleType.CENTER
                setPadding(0, 0, 0, 0)
                val iconColor = if (displayTitle) ink else muted
                setImageDrawable(ProfileIcon.CLOSE.drawable(iconColor, px(15)))
                background = if (displayTitle) {
                    val gray = if (dark) 0x647b7c86 else 0x629699a4
                    val circle = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(gray)
                    }
                    InsetDrawable(RippleDrawable(ColorStateList.valueOf(0x30ffffff), circle, null), px(7))
                } else InsetDrawable(touchBackground(17, fieldColor), px(3))
                setOnClickListener { dismiss() }
            }, FrameLayout.LayoutParams(
                px(if (displayTitle) 44 else 38), px(if (displayTitle) 44 else 38), Gravity.CENTER_VERTICAL or Gravity.END,
            ))
        }
        body.addView(heading, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime())
            val left = bars.left + px(14)
            val right = bars.right + px(14)
            val top = bars.top + px(12)
            val bottom = maxOf(keyboard.bottom, bars.bottom) + px(10)
            val params = panel.layoutParams as FrameLayout.LayoutParams
            if (params.leftMargin != left || params.rightMargin != right ||
                params.topMargin != top || params.bottomMargin != bottom
            ) {
                params.setMargins(left, top, right, bottom)
                panel.requestLayout()
            }
            insets
        }
    }

    private fun createDialog() = Dialog(context, R.style.CreationSheetTheme).also { dialog ->
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setWindowAnimations(0)
            WindowCompat.setDecorFitsSystemWindows(this, false)
            statusBarColor = Color.TRANSPARENT
            styleNavigationBar(darkTheme = true)
            WindowCompat.getInsetsController(this, decorView).isAppearanceLightStatusBars = false
            setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN,
            )
        }
    }

    fun addTemplateChoices(onChoose: () -> Unit, onCustomize: () -> Unit) {
        val row = LinearLayout(context).apply {
            addView(choice("选择模板", CHOOSE_ARTWORK,
                if (dark) 0xff282e43.toInt() else 0xffedf4ff.toInt(), onChoose),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(choice("自定义模板", CUSTOM_ARTWORK,
                if (dark) 0xff312941.toInt() else 0xfff4edff.toInt(), onCustomize),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(10) })
        }
        add(row, 11)
    }

    private fun choice(title: String, @DrawableRes artwork: Int, surfaceColor: Int, onClick: () -> Unit) =
        object : LinearLayout(context) {
            override fun getAccessibilityClassName(): CharSequence = Button::class.java.name
        }.apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(15, surfaceColor)
            foreground = touchBackground(15, Color.TRANSPARENT)
            clipToOutline = true
            isFocusable = true
            val illustration = ArtworkView(context, ART_WIDTH, ART_HEIGHT).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            addView(illustration, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            sheetArtwork(context, artwork, ART_WIDTH, ART_HEIGHT).into(illustration)
            val caption = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = px(46)
                setPaddingRelative(px(11), px(6), px(9), px(6))
                addView(label(title, 14f, ink, 700),
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(iconView(ProfileIcon.CHEVRON, muted, 14), LinearLayout.LayoutParams(px(15), px(20)))
            }
            addView(caption, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            setOnClickListener { onClick() }
        }

    fun addInput(
        hint: String,
        value: String,
        multiline: Boolean = false,
        onChanged: (String) -> Unit,
    ) {
        val input = AppCompatEditText(context).apply {
            this.hint = hint
            setTextColor(ink)
            setHintTextColor(muted)
            textSize = 14f
            typeface = AppTypography.face(context, 450)
            setSingleLine(!multiline)
            inputType = InputType.TYPE_CLASS_TEXT or if (multiline) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0
            if (multiline) {
                minLines = 3
                maxLines = 6
                gravity = Gravity.TOP or Gravity.START
            } else minimumHeight = px(44)
            background = rounded(13, fieldColor)
            setPaddingRelative(px(13), px(11), px(13), px(11))
            setText(value)
            setSelection(length())
            doAfterTextChanged { onChanged(it?.toString().orEmpty()) }
        }
        add(input, 10)
    }

    fun addAction(title: String, enabled: Boolean = true, onClick: () -> Unit): Button {
        val action = Button(context).apply {
            text = title
            textSize = 14f
            typeface = AppTypography.face(context, 700)
            setTextColor(Color.WHITE)
            setAllCaps(false)
            includeFontPadding = false
            minHeight = px(46)
            minimumHeight = px(46)
            stateListAnimator = null
            setPadding(px(12), px(8), px(12), px(8))
            background = RippleDrawable(
                ColorStateList.valueOf(0x33ffffff),
                GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(0xff215dcf.toInt(), 0xff357eed.toInt())).apply { cornerRadius = px(28).toFloat() },
                null,
            )
            isEnabled = enabled
            alpha = if (enabled) 1f else 0.46f
            setOnClickListener { onClick() }
        }
        add(action, 13)
        return action
    }

    fun show(onDismissed: () -> Unit) {
        val dialog = createDialog()
        close = dialog::dismiss
        dialog.setOnDismissListener { finishDismiss(onDismissed) }
        val animate = animationsEnabled()
        if (animate) {
            mask.alpha = 0f
            panel.alpha = 0f
            panel.translationY = px(22).toFloat()
        }
        dialog.show()
        dialog.window?.setLayout(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        root.requestFocus()
        ViewCompat.requestApplyInsets(root)
        if (animate) {
            mask.animate().alpha(1f).setDuration(220).start()
            panel.animate().alpha(1f).translationY(0f)
                .setInterpolator(DecelerateInterpolator()).setDuration(240).start()
        }
    }

    fun showIn(host: FrameLayout, onProgress: (Float) -> Unit, onDismissed: () -> Unit) {
        var progress = 0f
        var motion: ValueAnimator? = null
        val animate = animationsEnabled()

        fun applyProgress(value: Float) {
            progress = value
            val safeBottom = (panel.layoutParams as FrameLayout.LayoutParams).bottomMargin
            panel.translationY = (panel.height + safeBottom) * (1f - value)
            mask.alpha = value
            onProgress(value)
        }

        fun animateTo(target: Float, timeMs: Long, end: () -> Unit = {}) {
            motion?.cancel()
            if (!animate || timeMs == 0L || progress == target) {
                applyProgress(target)
                end()
                return
            }
            motion = ValueAnimator.ofFloat(progress, target).apply {
                duration = timeMs
                interpolator = PathInterpolator(0.22f, 0.65f, 0.3f, 1f)
                addUpdateListener { applyProgress(it.animatedValue as Float) }
                doOnEnd { end() }
                start()
            }
        }

        close = {
            close = null
            // A choice leads immediately to the editor or the template search.
            val timeMs = if (nextAction == null) 220L else 0L
            animateTo(0f, timeMs) {
                host.removeView(root)
                finishDismiss(onDismissed)
            }
        }
        mask.alpha = 0f
        panel.visibility = View.INVISIBLE
        host.addView(root, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        root.requestFocus()
        ViewCompat.requestApplyInsets(root)
        root.doOnPreDraw {
            if (close != null) {
                applyProgress(0f)
                panel.visibility = View.VISIBLE
                animateTo(1f, 285L)
            }
        }
    }

    fun dismiss() {
        close?.invoke()
    }

    fun dismissAndThen(action: () -> Unit) {
        val dismiss = close ?: return
        nextAction = action
        dismiss()
    }

    private fun finishDismiss(onDismissed: () -> Unit) {
        close = null
        val continuation = nextAction
        nextAction = null
        onDismissed()
        continuation?.invoke()
    }

    private fun add(view: View, margin: Int) {
        body.addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = px(margin)
        })
    }

    private fun iconView(symbol: ProfileIcon, color: Int, size: Int) = ImageView(context).apply {
        setImageDrawable(symbol.drawable(color, px(size)))
        scaleType = ImageView.ScaleType.CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun label(value: String, size: Float, color: Int, weight: Int) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = AppTypography.face(context, weight)
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun styledTitle(title: String) = object : AppCompatTextView(context) {
        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (h <= 0) return
            val start = if (dark) 0xffe2efff.toInt() else 0xff253d85.toInt()
            val end = if (dark) 0xffa29aff.toInt() else 0xff5345ae.toInt()
            paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), start, end, Shader.TileMode.CLAMP)
        }
    }.apply {
        text = title
        textSize = 24f
        typeface = AppTypography.face(context, 850)
        setTextColor(ink)
        includeFontPadding = false
        gravity = Gravity.CENTER
        letterSpacing = 0.04f
        paint.textSkewX = -0.12f
        val starColor = if (dark) 0xffc4baff.toInt() else 0xff5548b8.toInt()
        setCompoundDrawablesRelativeWithIntrinsicBounds(
            ProfileIcon.CREATIVE_STARS.drawable(starColor, px(22)), null, null, null,
        )
        compoundDrawablePadding = px(7)
    }

    private fun rounded(radius: Int, color: Int) = GradientDrawable().apply {
        cornerRadius = px(radius).toFloat()
        setColor(color)
    }

    private fun touchBackground(radius: Int, color: Int) = RippleDrawable(
        ColorStateList.valueOf(if (dark) 0x28ffffff else 0x264285f4),
        if (color == Color.TRANSPARENT) null else rounded(radius, color),
        if (color == Color.TRANSPARENT) rounded(radius, Color.WHITE) else null,
    )

    private fun animationsEnabled() =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()

    private fun px(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()

    private class ArtworkView(context: Context, private val artWidth: Int, private val artHeight: Int) : AppCompatImageView(context) {
        init { scaleType = ScaleType.CENTER_CROP }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val width = MeasureSpec.getSize(widthMeasureSpec)
            setMeasuredDimension(width, width * artHeight / artWidth)
        }
    }

    companion object {
        private const val CHOOSE_ARTWORK = R.drawable.creation_choose_template
        private const val CUSTOM_ARTWORK = R.drawable.creation_custom_template
        private const val ART_WIDTH = 540
        private const val ART_HEIGHT = 360

        fun preloadChoiceArtwork(context: Context) {
            sheetArtwork(context, CHOOSE_ARTWORK, ART_WIDTH, ART_HEIGHT).preload()
            sheetArtwork(context, CUSTOM_ARTWORK, ART_WIDTH, ART_HEIGHT).preload()
        }

        private fun sheetArtwork(context: Context, @DrawableRes resource: Int, width: Int, height: Int) = Glide.with(context)
            .load(resource)
            .override(width, height)
            .dontTransform()
            .dontAnimate()
    }
}

internal fun View.applySheetBackdropPress(progress: Float) {
    val shrink = 0.025f * progress
    val scale = 1f - shrink
    val topDisplacement = 12f * resources.displayMetrics.density * progress
    scaleX = scale
    scaleY = scale
    // Offset the center pivot so the top edge follows the intended short drop.
    translationY = topDisplacement - shrink * pivotY
}
