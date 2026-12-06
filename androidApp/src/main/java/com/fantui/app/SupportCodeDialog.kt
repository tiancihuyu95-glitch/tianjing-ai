package com.fantui.app

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import kotlin.math.roundToInt

internal data class SupportContact(val mode: String, val qr: String, val detail: String, val url: String, val hours: String) {
    companion object {
        fun load(): SupportContact {
            val data = AppApi.request(AppApi.config).getJSONObject("customerService")
            val mode = data.optString("serviceMode", "disabled")
            val value = when (mode) {
                "phone" -> data.optString("servicePhone")
                "email" -> data.optString("serviceEmail")
                "other" -> listOf("serviceContact", "servicePhone", "serviceEmail", "serviceUrl")
                    .map(data::optString).firstOrNull { it.isNotBlank() }.orEmpty()
                else -> ""
            }
            val image = data.optString("qrImageUrl").takeIf { mode != "disabled" && it.isNotBlank() }
                ?.let { AccountApi.versionedImageUrl(it, "${AppApi.config}/customer-service/qr") }.orEmpty()
            val hours = data.optString("serviceHours").trim().takeUnless { mode == "disabled" }.orEmpty()
            return SupportContact(mode, image, value, data.optString("serviceUrl"), hours)
        }
    }
}

/** One return action. On chat denial both system back and this button leave the chat. */
internal class SupportCodeDialog(context: Context, private val membership: Boolean, contact: SupportContact?) : Dialog(context) {
    private fun dp(n: Int) = (n * context.resources.displayMetrics.density).roundToInt()
    private val dark = context.isDarkTheme
    private val blue = 0xff1a73e8.toInt()
    private val muted = when {
        membership -> 0xff5f6368.toInt()
        dark -> 0xffc3bbb0.toInt()
        else -> 0xff676055.toInt()
    }
    private fun shape(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun text(content: String, size: Float, weight: Int, color: Int) = TextView(context).apply {
        text = content; textSize = size; typeface = AppTypography.face(context, weight)
        setTextColor(color); gravity = Gravity.CENTER; includeFontPadding = false
    }
    private val card = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
    }
    private val qr = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        background = shape(Color.WHITE, 8); setPadding(dp(12), dp(12), dp(12), dp(12))
        contentDescription = "客服二维码"
    }
    private val message = text("", 14f, 450, muted)
    private val caption = text("", 13f, 450, muted)
    private val hoursLabel = text("", 13f, 450, muted)
    private val qrSize = dp(if (context.resources.configuration.screenHeightDp < 480) 112 else 164)
    private var imageRequest: CustomTarget<Drawable>? = null

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setCanceledOnTouchOutside(false)
        if (membership) addMembershipHeader() else addContactHeader()
        card.addView(message, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
        card.addView(qr, LinearLayout.LayoutParams(qrSize, qrSize).apply { topMargin = dp(16) })
        card.addView(caption, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
        card.addView(hoursLabel, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
        bindContact(contact, loading = membership && contact == null)
        val button = Button(context).apply {
            text = "返回"; isAllCaps = false; textSize = 15f; typeface = AppTypography.face(context, 650)
            backgroundTintList = null
            if (membership) {
                val fill = 0xffe8f0fe.toInt()
                val active = 0xffd2e3fc.toInt()
                val pill = shape(fill, 24).apply {
                    color = ColorStateList(
                        arrayOf(intArrayOf(android.R.attr.state_pressed), intArrayOf(android.R.attr.state_focused), intArrayOf()),
                        intArrayOf(active, active, fill)
                    )
                }
                background = InsetDrawable(pill, 0, dp(4), 0, dp(4))
                setTextColor(0xff1967d2.toInt())
            } else {
                setTextColor(if (dark) 0xff30291f.toInt() else Color.WHITE)
                background = shape(if (dark) 0xffeddbb9.toInt() else 0xff332e26.toInt(), 12)
            }
            stateListAnimator = null; setPadding(0, 0, 0, 0)
            setOnClickListener { cancel() }
        }
        val cardScroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(card)
        }
        if (membership) {
            setContentView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                if (android.os.Build.VERSION.SDK_INT >= 29) isForceDarkAllowed = false
                addView(cardScroll, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f))
                addView(button, LinearLayout.LayoutParams(dp(120), dp(48)).apply { topMargin = dp(12) })
            })
        } else {
            card.addView(button, LinearLayout.LayoutParams(MATCH_PARENT, dp(46)).apply { topMargin = dp(20) })
            setContentView(cardScroll)
        }
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(if (membership) .42f else .58f)
        }
    }

    private fun addMembershipHeader() {
        card.background = shape(Color.WHITE, 14)
        card.setPadding(dp(22), dp(22), dp(22), dp(20))
        val heading = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(View(context).apply {
                background = shape(blue, 2)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(3), dp(15)))
            addView(text("开通会员后即可聊天", 19f, 650, 0xff202124.toInt()).apply {
                gravity = Gravity.START
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(8) })
        }
        card.addView(heading, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        message.gravity = Gravity.START
    }

    private fun addContactHeader() {
        card.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            if (dark) intArrayOf(0xff342f29.toInt(), 0xff222222.toInt()) else intArrayOf(0xfffff4df.toInt(), Color.WHITE)).apply {
            cornerRadius = dp(20).toFloat()
        }
        card.setPadding(dp(20), dp(22), dp(20), dp(14))
        val short = context.resources.configuration.screenHeightDp < 480
        card.addView(ImageView(context).apply {
            setImageDrawable(ProfileIcon.SUPPORT.drawable(0xff885b20.toInt(), dp(if (short) 20 else 27)))
            scaleType = ImageView.ScaleType.CENTER
            background = shape(0xffffe4ae.toInt(), 14)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(if (short) 36 else 48), dp(if (short) 36 else 48)))
        card.addView(text("联系客服", 20f, 720, if (dark) 0xfff3f0ed.toInt() else 0xff252322.toInt()),
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })
    }

    fun bindContact(contact: SupportContact?, loading: Boolean = false) {
        val image = contact?.qr.orEmpty()
        message.text = when {
            loading -> "正在获取客服信息…"
            image.isNotBlank() && membership -> "扫码联系客服，了解会员开通方式。"
            image.isNotBlank() -> "扫描下方二维码，联系天境AI客服。"
            membership -> "聊天与视频反推需开通会员。可返回「我的」查看会员套餐。"
            else -> "天境AI客服"
        }
        caption.text = contact?.detail.orEmpty()
        caption.visibility = if (caption.text.isBlank()) View.GONE else View.VISIBLE
        val hours = contact?.hours.orEmpty()
        hoursLabel.text = if (hours.isEmpty()) "" else "服务时间  $hours"
        hoursLabel.visibility = if (hours.isEmpty()) View.GONE else View.VISIBLE
        qr.visibility = if (image.isBlank()) View.GONE else View.VISIBLE
        imageRequest?.let { Glide.with(context.applicationContext).clear(it) }
        imageRequest = null
        if (image.isBlank()) return
        val target = object : CustomTarget<Drawable>(qrSize, qrSize) {
            override fun onResourceReady(resource: Drawable, transition: Transition<in Drawable>?) {
                qr.setImageDrawable(resource)
            }
            override fun onLoadCleared(placeholder: Drawable?) { qr.setImageDrawable(null) }
            override fun onLoadFailed(errorDrawable: Drawable?) {
                qr.visibility = View.GONE
                caption.text = listOf("二维码暂时无法显示", contact?.detail.orEmpty()).filter(String::isNotBlank).joinToString("\n")
                caption.visibility = View.VISIBLE
            }
        }
        imageRequest = target
        Glide.with(context).load(image).fitCenter().into(target)
    }

    override fun onStart() {
        super.onStart()
        window?.setLayout(minOf(dp(if (membership) 308 else 330), context.resources.displayMetrics.widthPixels - dp(40)), WRAP_CONTENT)
    }

    override fun onStop() {
        imageRequest?.let { Glide.with(context.applicationContext).clear(it) }
        super.onStop()
    }
}
