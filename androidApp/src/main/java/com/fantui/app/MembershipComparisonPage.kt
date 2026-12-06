package com.fantui.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.InsetDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.Insets

internal class MembershipComparisonPage(
    context: Context, onBack: () -> Unit, catalog: MembershipCatalog, selectedKey: String?,
) : ProfileSubpageView(context) {
    private val surface = context.getColor(R.color.membership_comparison_page)
    private val primary = context.getColor(R.color.membership_comparison_primary)
    private val muted = context.getColor(R.color.membership_comparison_secondary)
    private val blue = context.getColor(R.color.membership_comparison_accent)
    private val rowSurface = context.getColor(R.color.membership_comparison_row)
    private val alternateRow = context.getColor(R.color.membership_comparison_alternate_row)
    private val border = context.getColor(R.color.membership_comparison_border)
    private val proSurface = context.getColor(R.color.membership_comparison_pro_column)
    private val proBorder = context.getColor(R.color.membership_comparison_pro_border)
    private var noticeSheet: PurchaseNoticeSheet? = null
    private val plan = catalog.plans.find { it.key == selectedKey } ?: catalog.plans.firstOrNull()

    // The visible bar is 36dp high; the two actions keep the full 48dp touch target.
    private val toolbarBottomInset = dp(12)
    private val toolbar = addToolbar("权益详情", 0, onBack, primary,
        titleSizeSp = 15f, contentBottomInset = toolbarBottomInset)
    private val scroll = ScrollView(context)

    init {
        setBackgroundColor(surface)
        toolbar.apply {
            background = InsetDrawable(ColorDrawable(context.getColor(R.color.membership_comparison_toolbar)),
                0, 0, 0, toolbarBottomInset)
            addView(label("购买须知", 12f, muted).apply {
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, toolbarBottomInset)
                setOnClickListener {
                    if (noticeSheet?.isShowing == true) return@setOnClickListener
                    val notices = catalog.notices.ifEmpty { listOf(PurchaseNotice("购买须知", "暂无购买须知")) }
                    noticeSheet = PurchaseNoticeSheet(context, notices).apply {
                        setOnDismissListener { noticeSheet = null }
                        show()
                    }
                }
            }, FrameLayout.LayoutParams(dp(84), MATCH_PARENT, Gravity.END))
        }
        val body = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(16), dp(2), dp(16), dp(24))
            if (catalog.comparisons.isEmpty()) addView(label("暂无权益对比", 12f, muted).apply {
                gravity = Gravity.CENTER
            }, LayoutParams(MATCH_PARENT, dp(112)))
            if (plan != null && catalog.comparisons.any { section -> section.rows.any { it.values.length() > 0 } }) {
                addView(label("当前套餐 · ${plan.title}", 12f, muted))
            }
            catalog.comparisons.forEach { section ->
                val heading = "${section.quantity} 项${section.name}"
                val headingGap = if (childCount == 0) dp(17) - toolbarBottomInset else dp(17)
                addView(label(heading, 14f, primary, true).apply {
                    text = SpannableString(heading).apply {
                        setSpan(ForegroundColorSpan(blue), 0, section.quantity.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    setPadding(0, headingGap, 0, dp(8))
                    androidx.core.view.ViewCompat.setAccessibilityHeading(this, true)
                })
                addView(table(section), LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            }
        }
        addView(scroll.apply {
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            addView(body)
        }, LayoutParams(MATCH_PARENT, 0, 1f))
    }

    override fun applyInsets(insets: Insets) {
        toolbar.setPadding(insets.left, insets.top, insets.right, 0)
        val height = dp(48) + insets.top
        if (toolbar.layoutParams.height != height) {
            toolbar.layoutParams = toolbar.layoutParams.apply { this.height = height }
        }
        scroll.setPadding(insets.left, 0, insets.right, insets.bottom)
    }

    private fun table(section: ComparisonSection) = ComparisonTable().apply {
        addView(row().apply {
            addView(label("权益", 12f, blue).center(), column())
            addView(label("普通用户", 12f, blue).center(), column())
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER
                addView(icon(ProfileIcon.CROWN, blue, 15), LayoutParams(dp(15), dp(15)))
                addView(label("PRO", 14f, blue, true).apply {
                    typeface = Typeface.create(typeface, Typeface.BOLD_ITALIC)
                }, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(4) })
                contentDescription = "PRO 会员"
            }, column())
        })
        section.rows.forEach { item ->
            addView(row().apply {
                addView(LinearLayout(context).apply {
                    orientation = VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(7), dp(9), dp(7), dp(9))
                    addView(label(item.name, 12f, primary).center())
                    if (item.detail.isNotBlank()) addView(label(item.detail, 11f, muted).center().apply {
                        setPadding(0, dp(3), 0, 0)
                    })
                }, column())
                addView(valueCell(item.free, false), column())
                addView(valueCell(plan?.let(item::value) ?: item.member, true), column())
            })
        }
    }

    // Paint both surfaces from the measured rows so a wrapped value moves all three columns together.
    private inner class ComparisonTable : LinearLayout(context) {
        private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
        private val outline = Path()
        private val radius = dp(9).toFloat()

        init {
            orientation = VERTICAL
            setPadding(0, dp(8), 0, dp(8))
            setWillNotDraw(false)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val header = getChildAt(0) as LinearLayout
            val split = header.getChildAt(2).left.toFloat()
            val right = width.toFloat() - 0.5f
            val top = header.top.toFloat()
            val bottom = getChildAt(childCount - 1).bottom.toFloat()

            outline.rewind()
            outline.addRoundRect(0.5f, top, split + radius, bottom, radius, radius, Path.Direction.CW)
            brush.color = rowSurface
            canvas.drawPath(outline, brush)
            val save = canvas.save()
            canvas.clipPath(outline)
            brush.color = alternateRow
            for (i in 1 until childCount step 2) {
                val row = getChildAt(i)
                canvas.drawRect(0f, row.top.toFloat(), split, row.bottom.toFloat(), brush)
            }
            canvas.restoreToCount(save)
            brush.style = Paint.Style.STROKE
            brush.strokeWidth = 1f
            brush.color = border
            canvas.drawPath(outline, brush)
            brush.style = Paint.Style.FILL

            brush.color = proSurface
            canvas.drawRoundRect(split, 0.5f, right, height - 0.5f, radius, radius, brush)
            brush.style = Paint.Style.STROKE
            brush.color = proBorder
            canvas.drawRoundRect(split, 0.5f, right, height - 0.5f, radius, radius, brush)
            brush.style = Paint.Style.FILL
        }
    }

    private fun row() = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        isBaselineAligned = false
        minimumHeight = dp(42)
    }

    private fun column() = LayoutParams(0, WRAP_CONTENT, 1f)

    private fun valueCell(value: String, pro: Boolean) = FrameLayout(context).apply {
        val mark = when (value) {
            "✓", "✔", "√" -> ProfileIcon.CHECK
            "×", "✗", "✕" -> ProfileIcon.CLOSE
            else -> null
        }
        if (mark == null) {
            addView(label(value, 12f, if (pro) blue else primary).center().apply {
                setPadding(dp(7), dp(9), dp(7), dp(9))
            }, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER))
        } else {
            val included = mark == ProfileIcon.CHECK
            val size = if (included) 18 else 17
            addView(icon(mark, if (included) blue else context.getColor(R.color.membership_comparison_unavailable), size),
                FrameLayout.LayoutParams(dp(size), dp(size), Gravity.CENTER))
            contentDescription = if (included) "支持" else "不支持"
        }
    }

    private fun icon(shape: ProfileIcon, color: Int, size: Int) = ImageView(context).apply {
        setImageDrawable(shape.drawable(color, dp(size)))
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun TextView.center() = apply { gravity = Gravity.CENTER }

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        text = value
        textSize = size
        typeface = AppTypography.face(context, if (bold) 700 else 450)
        setTextColor(color)
        gravity = Gravity.CENTER_VERTICAL
        includeFontPadding = false
    }

    override fun onDetachedFromWindow() {
        noticeSheet?.dismiss()
        super.onDetachedFromWindow()
    }
}
