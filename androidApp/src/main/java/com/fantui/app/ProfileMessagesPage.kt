package com.fantui.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat

private const val MATCH = -1
private const val WRAP = -2
private const val BLUE = 0xff4285f4.toInt()
private const val YELLOW = 0xffffdf69.toInt()

internal class ProfileMessagesPage(
    context: Context,
    private val inbox: ProfileMessageInbox,
    onBack: () -> Unit,
    private val onOpenMessage: (String) -> Unit,
) : ProfileSubpageView(context) {
    private val card = context.getColor(R.color.card_background)
    private val secondary = if (dark) 0xffacb1bc.toInt() else 0xff646976.toInt()
    private val toolbar = FrameLayout(context).apply {
        val title = context.messageText(17f, ink, 700).apply {
            text = "消息中心"
            gravity = Gravity.CENTER
        }
        val titleHeight = maxOf(dp(36), title.lineHeight + dp(4))
        val touchHeight = maxOf(dp(48), titleHeight + dp(8))
        val gap = touchHeight - titleHeight
        background = InsetDrawable(ColorDrawable(card), 0, 0, 0, gap)
        addView(title, FrameLayout.LayoutParams(WRAP, titleHeight, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        addView(ImageButton(context).apply {
            contentDescription = "返回"
            background = null
            setPadding(0, 0, 0, gap)
            setImageDrawable(ProfileIcon.CHEVRON.drawable(ink, dp(22)))
            scaleType = ImageView.ScaleType.CENTER
            scaleX = -1f
            setOnClickListener { onBack() }
        }, FrameLayout.LayoutParams(dp(48), touchHeight, Gravity.START or Gravity.TOP))
    }
    private val column = LinearLayout(context)
    private val rows = LinearLayout(context).apply { orientation = VERTICAL }
    private val observe = { render() }
    private var rendered: List<ProfileMessage>? = null
    private val footer = context.messageText(13f, secondary).apply {
        gravity = Gravity.CENTER
        setPadding(0, dp(18), 0, dp(18))
    }

    init {
        setBackgroundColor(if (dark) pageSurface else 0xfff6f7f9.toInt())
        addView(toolbar, LayoutParams(MATCH, WRAP))
        column.apply {
            orientation = VERTICAL
            addView(rows, LayoutParams(MATCH, WRAP))
            addView(footer, LayoutParams(MATCH, WRAP))
        }
        addView(ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(column)
        }, LayoutParams(MATCH, 0, 1f))
    }

    override fun applyInsets(insets: Insets) {
        setPadding(0, 0, 0, insets.bottom)
        toolbar.setPadding(insets.left, insets.top, insets.right, 0)
        column.setPadding(dp(16) + insets.left, 0, dp(16) + insets.right, dp(12))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        inbox.observe(observe)
        inbox.refresh()
    }
    override fun onDetachedFromWindow() {
        inbox.remove(observe)
        super.onDetachedFromWindow()
    }

    private fun icon(glyph: ProfileIcon, color: Int, size: Int) = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER
        setImageDrawable(glyph.drawable(color, dp(size)))
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun render() {
        if (rendered != inbox.items) {
            rendered = inbox.items
            rows.removeAllViews()
            inbox.items.forEach { msg -> rows.addView(messageCard(msg), LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(9) }) }
        }
        footer.text = when {
            inbox.error != null -> inbox.error + " · 点击重试"
            inbox.loading && inbox.items.isEmpty() -> "正在加载消息…"
            inbox.items.isEmpty() -> "暂无消息"
            inbox.cursor.isNotEmpty() -> if (inbox.loading) "正在加载…" else "加载更多"
            else -> ""
        }
        footer.visibility = if (footer.text.isEmpty()) GONE else VISIBLE
        footer.setOnClickListener { if (inbox.error != null) inbox.refresh() else inbox.more() }
        footer.isClickable = !inbox.loading && (inbox.error != null || inbox.cursor.isNotEmpty())
    }

    private fun messageCard(msg: ProfileMessage) = LinearLayout(context).apply {
        orientation = VERTICAL
        background = messageSurface(card, dp(12))
        isFocusable = true
        ViewCompat.setStateDescription(this, if (msg.read) "已读" else "未读")
        setOnClickListener { onOpenMessage(msg.id) }

        val head = LinearLayout(context).apply {
            setPadding(dp(12), dp(10), dp(12), dp(6))
            gravity = Gravity.CENTER_VERTICAL
        }
        val avatar = FrameLayout(context)
        if (msg.official) {
            avatar.addView(ImageView(context).apply {
                setImageResource(R.mipmap.ic_launcher)
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = messageSurface(card, dp(24)); clipToOutline = true
            }, FrameLayout.LayoutParams(MATCH, MATCH))
        } else {
            avatar.addView(context.messageText(16f, 0xff315085.toInt(), 700).apply {
                text = msg.sender.take(1); gravity = Gravity.CENTER
                background = messageSurface(0xffe3edfc.toInt(), dp(24))
            }, FrameLayout.LayoutParams(MATCH, MATCH))
        }
        if (!msg.read) avatar.addView(profileMessageDot(context).apply { visibility = VISIBLE },
            FrameLayout.LayoutParams(dp(6), dp(6), Gravity.TOP or Gravity.END))
        head.addView(avatar, LayoutParams(dp(36), dp(36)))
        val column = LinearLayout(context).apply { orientation = VERTICAL }
        val sender = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        sender.addView(context.messageText(15f, ink, 700).apply {
            text = msg.sender; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; maxWidth = dp(145)
        })
        if (msg.official) sender.addView(OfficialBadge(context), LayoutParams(WRAP, WRAP).apply { marginStart = dp(5) })
        column.addView(sender)
        column.addView(context.messageText(14f, ink, 550).apply {
            text = msg.title; maxLines = 2; ellipsize = TextUtils.TruncateAt.END
        }, LayoutParams(MATCH, WRAP).apply { topMargin = dp(3) })
        head.addView(column, LayoutParams(0, WRAP, 1f).apply { marginStart = dp(8) })
        head.addView(context.messageText(10f, secondary).apply { text = msg.time(false) },
            LayoutParams(WRAP, WRAP).apply { gravity = Gravity.TOP; marginStart = dp(4) })
        addView(head)
        addView(context.messageText(13f, secondary).apply {
            visibility = if (msg.content.isBlank()) GONE else VISIBLE
            text = msg.content; maxLines = 2; ellipsize = TextUtils.TruncateAt.END
            setLineSpacing(dp(2).toFloat(), 1f)
            setPadding(dp(12), 0, dp(12), dp(8))
        })
        addView(View(context).apply { setBackgroundColor(context.getColor(R.color.card_divider)) }, LayoutParams(MATCH, dp(1)))
        val tags = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(6), dp(10), dp(6))
        }
        if (msg.pinned) tags.addView(pill("置顶", if (dark) 0xff263854.toInt() else 0xffe9f0fd.toInt(),
            if (dark) 0xffa6c9ff.toInt() else 0xff315ca1.toInt()), tagParams())
        if (msg.important) tags.addView(pill("重要", if (dark) 0xff44332f.toInt() else 0xfffae8e3.toInt(),
            if (dark) 0xfff6bbac.toInt() else 0xff944731.toInt()), tagParams())
        tags.addView(View(context), LayoutParams(0, 1, 1f))
        tags.addView(pill(msg.categoryName, YELLOW, 0xff342b16.toInt()))
        tags.addView(icon(ProfileIcon.CHEVRON, secondary, 14), LayoutParams(dp(18), dp(18)))
        addView(tags, LayoutParams(MATCH, WRAP))
    }
    private fun tagParams() = LayoutParams(WRAP, WRAP).apply { marginStart = dp(5) }
    private fun pill(value: String, fill: Int, color: Int) = context.messageText(11f, color, 650).apply {
        text = value; setPadding(dp(7), dp(2), dp(7), dp(2))
        background = messageSurface(fill, dp(12))
    }
}

private class OfficialBadge(context: Context) : AppCompatTextView(context) {
    private val density = resources.displayMetrics.density
    private val sweep = Paint(Paint.ANTI_ALIAS_FLAG)
    init {
        text = "官方"; textSize = 10f; setTextColor(Color.WHITE)
        typeface = AppTypography.face(context, 650); includeFontPadding = false
        setPadding((6*density).toInt(), (2*density).toInt(), (6*density).toInt(), (2*density).toInt())
        background = messageSurface(BLUE, (20*density).toInt()); clipToOutline = true
        val span = 14*density
        sweep.shader = LinearGradient(0f, 0f, span, -span*0.26f, intArrayOf(0x00ffffff, 0x80ffffff.toInt(), 0x00ffffff),
            null, Shader.TileMode.CLAMP)
    }
    override fun onDraw(canvas: Canvas) {
        if (isShown && (android.os.Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled())) {
            val elapsed = SystemClock.uptimeMillis() % 3200
            if (elapsed < 1150) {
                val offset = (width+24*density) * elapsed / 1150f - 18*density
                val count = canvas.save()
                canvas.translate(offset, 0f)
                canvas.drawRect(-width.toFloat(), 0f, width*2f, height.toFloat(), sweep)
                canvas.restoreToCount(count)
                postInvalidateOnAnimation()
            } else postInvalidateDelayed(3200L-elapsed)
        }
        super.onDraw(canvas)
    }
}

internal class ProfileMessageDetailPage(
    context: Context, val messageId: String, private val inbox: ProfileMessageInbox, onBack: () -> Unit,
) : ProfileSubpageView(context) {
    private val article = LinearLayout(context).apply {
        orientation = VERTICAL; setPadding(dp(20), dp(20), dp(20), dp(26))
    }
    private var revision = 0
    private val sync = { load() }
    init {
        setBackgroundColor(context.getColor(R.color.card_background))
        addToolbar("消息详情", onBack)
        addView(ScrollView(context).apply { addView(article) }, LayoutParams(MATCH, 0, 1f))
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        inbox.onSync.add(sync)
        load()
    }
    override fun onDetachedFromWindow() { inbox.onSync.remove(sync); revision++; super.onDetachedFromWindow() }
    private fun load() {
        val version = ++revision
        if (article.childCount == 0) line("正在加载消息…", 14f, ink)
        inbox.detail(messageId, { result ->
            article.removeAllViews()
            result.onSuccess { msg ->
                val neutral = if (dark) 0xffaeb7c3.toInt() else 0xff656b74.toInt()
                line(msg.title, 22f, ink, 700)
                val byline = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
                byline.addView(context.messageText(14f, ink, 600).apply { text = msg.sender })
                if (msg.official) byline.addView(OfficialBadge(context), LayoutParams(WRAP, WRAP).apply { marginStart = dp(6) })
                article.addView(byline, LayoutParams(MATCH, WRAP).apply { topMargin = dp(16) })
                line(listOfNotNull(msg.time(true), msg.categoryName,
                    "置顶".takeIf { msg.pinned }, "重要".takeIf { msg.important }).joinToString(" · "), 12f, neutral)
                article.addView(View(context).apply { setBackgroundColor(context.getColor(R.color.card_divider)) },
                    LayoutParams(MATCH, dp(1)).apply { topMargin = dp(16); bottomMargin = dp(12) })
                if (msg.imageUrl.isNotEmpty()) {
                    val image = ImageView(context).apply {
                        contentDescription = msg.title
                        adjustViewBounds = true
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    }
                    article.addView(image, LayoutParams(MATCH, WRAP))
                    com.bumptech.glide.Glide.with(image).load(AccountApi.imageUrl(msg.imageUrl)).into(image)
                }
                if (msg.content.isNotBlank()) line(msg.content, 15f, ink).setTextIsSelectable(true)
            }.onFailure {
                line(it.accountMessage(), 15f, ink)
                line("重新加载", 14f, BLUE).setOnClickListener { load() }
            }
        }, { isAttachedToWindow && version == revision })
    }
    private fun line(value: String, size: Float, color: Int, weight: Int = 500) =
        context.messageText(size, color, weight).apply {
            text = value; setLineSpacing(dp(4).toFloat(), 1f)
            article.addView(this, LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) })
        }
}
internal const val PROFILE_MESSAGE_DOT_DP = 6
internal val PROFILE_MESSAGE_BADGE_COLOR = 0xffdf2936.toInt()

internal fun profileMessageDot(context: Context) = View(context).apply {
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    visibility = View.GONE
    background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(PROFILE_MESSAGE_BADGE_COLOR)
    }
}

private fun messageSurface(color: Int, radius: Int) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radius.toFloat()
}

private fun Context.messageText(size: Float, color: Int, weight: Int = 500) = TextView(this).apply {
    textSize = size
    setTextColor(color)
    typeface = AppTypography.face(context, weight)
    includeFontPadding = false
}
