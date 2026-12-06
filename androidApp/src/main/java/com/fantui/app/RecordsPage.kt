package com.fantui.app

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.widget.TextViewCompat
import kotlin.math.roundToInt

internal enum class RecordCategory(val title: String, val path: String) {
    RECHARGE("充值记录", "recharges"),
    PURCHASES("购买商品", "purchases"),
    USAGE("算力消耗", "consumptions"),
    INVITATIONS("邀请奖励", "invitation-rewards"),
    REDEMPTIONS("兑换记录", "redemption-rewards"),
}

internal class RecordsPage(context: Context, onBack: () -> Unit) : ProfileSubpageView(context) {
    private val tabs = RecordTabStrip(context)
    val selectedCategory get() = tabs.selectedCategory

    private val emptyLabel = TextView(context)
    private lateinit var emptyArea: FrameLayout
    private val rows = LinearLayout(context).apply {
        orientation = VERTICAL
        setPadding(dp(16), dp(8), dp(16), dp(12))
    }
    private val footer = TextView(context).apply { gravity = Gravity.CENTER; setTextColor(ink); minimumHeight = dp(48) }
    private var generation = 0
    private var count = 0

    init {
        addToolbar("充值记录", onBack)
        addView(tabs, LayoutParams(LayoutParams.MATCH_PARENT, dp(42)).apply {
            marginStart = dp(12)
            marginEnd = dp(12)
            topMargin = dp(7)
        })

        val empty = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val illustration = ImageView(context).apply {
                setImageResource(R.drawable.profile_records_empty)
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            addView(illustration, LayoutParams(dp(180), dp(147)))
            val label = emptyLabel.apply {
                textSize = 15f
                setTextColor(ink)
                typeface = AppTypography.face(context, 500)
                includeFontPadding = false
                gravity = Gravity.CENTER
            }
            addView(label, LayoutParams(LayoutParams.MATCH_PARENT, dp(26)).apply { topMargin = dp(12) })
        }
        emptyArea = FrameLayout(context).apply {
            minimumHeight = dp(240)
            // Center the empty state with more breathing room below it.
            setPadding(dp(16), 0, dp(16), dp(72))
            addView(empty, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        }
        val viewport = ScrollView(context).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                addView(rows)
                addView(footer)
                addView(emptyArea, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
            }, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        tabs.onChanged = { if (isAttachedToWindow) load(1) }
        addView(viewport, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        load(1)
    }

    private fun load(page: Int) {
        val category = selectedCategory
        val current = ++generation
        if (page == 1) {
            rows.removeAllViews()
            count = 0
        }
        rows.visibility = if (count == 0) GONE else VISIBLE
        emptyLabel.text = "暂无${category.title}"
        emptyArea.visibility = GONE
        footer.visibility = VISIBLE
        footer.text = "加载中…"
        footer.setOnClickListener(null)
        accountRequest("${AppApi.records}/${category.path}?page=$page&pageSize=20") { response ->
            if (current != generation) return@accountRequest
            response.onSuccess { data ->
                val items = data.getJSONArray("items")
                for (index in 0 until items.length()) addRecord(category, items.getJSONObject(index))
                count += items.length()
                rows.visibility = if (count == 0) GONE else VISIBLE
                emptyArea.visibility = if (count == 0) VISIBLE else GONE
                if (items.length() > 0 && count < data.getInt("total")) {
                    footer.text = "加载更多"
                    footer.setOnClickListener { load(page + 1) }
                } else footer.visibility = GONE
            }.onFailure {
                footer.text = "${it.accountMessage()} · 点击重试"
                footer.setOnClickListener { load(page) }
            }
        }
    }

    private fun addRecord(category: RecordCategory, record: org.json.JSONObject) {
        val (icon, type) = when (category) {
            RecordCategory.RECHARGE -> ProfileIcon.BOLT to "算力增购"
            RecordCategory.PURCHASES -> ProfileIcon.CROWN to "会员购买"
            RecordCategory.USAGE -> ProfileIcon.CHAT to "算力消耗"
            RecordCategory.INVITATIONS -> ProfileIcon.INVITE to "邀请奖励"
            RecordCategory.REDEMPTIONS -> ProfileIcon.TICKET to "卡密兑换"
        }
        val muted = if (dark) 0xffa4afbf.toInt() else 0xff617083.toInt()
        val accent = if (dark) 0xff93bbff.toInt() else 0xff345d99.toInt()
        val credit = record.optLong("creditsDelta")
        val signed = if (credit > 0) "+$credit" else credit.toString()
        val money = java.math.BigDecimal.valueOf(record.optLong("amountCents"), 2).toPlainString()
        val days = record.optInt("membershipDays")
        val duration = if (days == 9999) "永久会员" else "${days} 天会员"
        val primary = when {
            category == RecordCategory.PURCHASES -> "¥$money"
            credit != 0L -> "$signed 算力"
            days > 0 -> duration
            else -> ""
        }
        val card = LinearLayout(context).apply {
            orientation = VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(9).toFloat()
                setColor(context.getColor(R.color.card_background))
                setStroke(dp(1), surfaceOutline)
            }
            setPadding(dp(11), dp(8), dp(11), dp(8))
        }
        val header = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER
            setImageDrawable(icon.drawable(accent, dp(14)))
            background = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setColor(if (dark) 0xff253348.toInt() else 0xffedf3fc.toInt())
            }
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(dp(23), dp(23)))
        val title = record.optString("description").ifBlank { type }
        header.addView(recordLabel(title, 14f, ink, 650), LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(7); marginEnd = dp(6)
        })
        if (primary.isNotEmpty()) {
            val valueColor = if (credit > 0 && category != RecordCategory.PURCHASES) {
                if (dark) 0xff7cd7b5.toInt() else 0xff176c55.toInt()
            } else ink
            header.addView(recordLabel(primary, 14f, valueColor, 700).apply {
                maxWidth = (resources.displayMetrics.widthPixels * .4f).toInt()
                gravity = Gravity.END
            })
        }
        card.addView(header)
        val info = mutableListOf<String>()
        if (category == RecordCategory.RECHARGE) info += "实付 ¥$money"
        if (category == RecordCategory.PURCHASES && credit > 0) info += "赠送 $credit 算力"
        if (days > 0 && primary != duration) info += duration
        when (record.optString("provider")) {
            "wechat" -> info += "微信支付"
            "alipay" -> info += "支付宝"
        }
        when (record.optString("status")) {
            "paid" -> info += "已支付"
            "pending" -> info += "待支付"
            "expired" -> info += "已过期"
            "cancelled", "canceled" -> info += "已取消"
        }
        if (!record.isNull("model") && record.optString("model").isNotBlank()) info += record.getString("model")
        if (info.isNotEmpty()) card.addView(recordLabel(info.joinToString(" · "), 12f, ink), rowParams(3))
        val raw = record.optString("createdAt")
        val time = runCatching {
            val date = android.icu.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", java.util.Locale.US)
                .parse(raw.replace(Regex("\\.\\d+"), ""))
            java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(date)
        }.getOrDefault(raw)
        val serial = record.optString("serialNo")
        val metadata = listOfNotNull(serial.takeIf { it.isNotBlank() }?.let { "流水号 $it" },
            time.takeIf { it.isNotBlank() }).joinToString("  ·  ")
        if (metadata.isNotEmpty()) card.addView(recordLabel(metadata, 11f, muted), rowParams(4))
        rows.addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })
    }

    private fun rowParams(top: Int) = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(top)
    }

    private fun recordLabel(value: String, size: Float, color: Int, weight: Int = 400) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        includeFontPadding = false
        typeface = AppTypography.face(context, weight)
    }

    fun restoreCategory(category: RecordCategory) = tabs.select(category, animated = false)
}

private class RecordTabStrip(context: Context) : FrameLayout(context) {
    private val dark = context.isDarkTheme
    private val pageSurface = context.getColor(R.color.page_background)
    private val selection = View(context).apply {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        background = shape(
            if (dark) pageSurface else 0xfff9fcff.toInt(),
            if (dark) pageSurface else 0xffd7eaff.toInt(),
            if (dark) 0x80ffffff.toInt() else 0xedffffff.toInt(),
        )
    }
    private val row = LinearLayout(context)
    private val labelColors = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_selected), intArrayOf()),
        intArrayOf(
            if (dark) 0xffe5f1ff.toInt() else 0xff185ac1.toInt(),
            if (dark) 0xffbacbe5.toInt() else 0xff455c7d.toInt(),
        ),
    )
    private val buttons = RecordCategory.entries.map { category ->
        AppCompatTextView(context).apply {
            text = category.title
            gravity = Gravity.CENTER
            maxLines = 1
            setHorizontallyScrolling(false)
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 8, 11, 1, TypedValue.COMPLEX_UNIT_SP)
            setTextColor(labelColors)
            typeface = AppTypography.face(context, 500)
            isFocusable = true
            setOnClickListener { select(category, animated = true) }
        }
    }
    var onChanged: (() -> Unit)? = null
    var selectedCategory = RecordCategory.RECHARGE
        private set

    init {
        setPadding(dp(4), dp(4), dp(4), dp(4))
        background = shape(
            if (dark) pageSurface else 0xe9eff6ff.toInt(),
            if (dark) pageSurface else 0xf0e5f0fd.toInt(),
            if (dark) context.getColor(R.color.surface_outline) else 0xe6ffffff.toInt(),
        )
        addView(selection, LayoutParams(0, LayoutParams.MATCH_PARENT, Gravity.TOP or Gravity.LEFT))
        buttons.forEach { row.addView(it, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)) }
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        select(selectedCategory, animated = false)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.collectionInfo = AccessibilityNodeInfo.CollectionInfo.obtain(
            1, buttons.size, false, AccessibilityNodeInfo.CollectionInfo.SELECTION_MODE_SINGLE,
        )
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val contentWidth = (MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight).coerceAtLeast(0)
        selection.layoutParams.width = contentWidth / buttons.size
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (changed) positionSelection(animated = false)
    }

    fun select(category: RecordCategory, animated: Boolean) {
        val changed = selectedCategory != category
        selectedCategory = category
        if (changed) onChanged?.invoke()
        buttons.forEachIndexed { index, view ->
            val current = index == category.ordinal
            view.isSelected = current
            view.typeface = AppTypography.face(context, if (current) 700 else 500)
        }
        if (isLaidOut) positionSelection(animated)
    }

    private fun positionSelection(animated: Boolean) {
        val target = row.left + buttons[selectedCategory.ordinal].left - selection.left
        selection.animate().cancel()
        if (animated && (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled())) {
            selection.animate().translationX(target.toFloat()).setDuration(210)
                .setInterpolator(PathInterpolator(0.19f, 0.69f, 0.26f, 1f)).start()
        } else {
            selection.translationX = target.toFloat()
        }
    }

    private fun shape(start: Int, end: Int, outline: Int) =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(start, end)).apply {
            cornerRadius = dp(28).toFloat()
            setStroke(dp(1), outline)
        }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
}
