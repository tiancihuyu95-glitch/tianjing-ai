package com.fantui.app

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.bumptech.glide.Glide

internal class CreationBarrageView(context: Context) : LinearLayout(context) {
    private data class Entry(val name: String, val message: String, val avatar: String)

    private val avatar = ImageView(context).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xdde8f2ff.toInt())
        }
        clipToOutline = true
        scaleType = ImageView.ScaleType.CENTER_CROP
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val label = TextView(context).apply {
        textSize = 10f
        setTextColor(Color.WHITE)
        setShadowLayer(context.loginDp(1).toFloat(), 0f, 0f, 0x660e1320)
        includeFontPadding = false
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
    }
    private var entries = emptyList<Entry>()
    private var active = false
    private var index = 0
    private var request = 0
    private val reload = Runnable { refresh() }
    private val advance = Runnable {
        if (active && entries.size > 1) {
            index = (index + 1) % entries.size
            showEntry()
        }
    }

    init {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = context.loginDp(22)
        setPaddingRelative(context.loginDp(4), context.loginDp(3), context.loginDp(9), context.loginDp(3))
        val size = context.loginDp(13)
        addView(avatar, LayoutParams(size, size))
        addView(label, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = context.loginDp(4) })
        visibility = GONE
    }

    fun setPageActive(value: Boolean) {
        if (active == value) return
        active = value
        if (active) refresh() else stop()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refresh()
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    private fun stop() {
        request++
        removeCallbacks(reload)
        removeCallbacks(advance)
        visibility = GONE
    }

    fun refresh() {
        if (!active || !isAttachedToWindow) return
        removeCallbacks(reload)
        val ticket = ++request
        AccountApi.async({
            val rows = AppApi.list(AppApi.barrages)
            List(rows.length()) { i ->
                val row = rows.getJSONObject(i)
                val url = row.getString("avatarUrl")
                val configuredId = row.optString("id").toLongOrNull()
                val avatar = if (configuredId == null) AccountApi.imageUrl(url)
                    else AccountApi.versionedImageUrl(url, "${AppApi.barrages}/$configuredId/avatar")
                Entry(row.getString("name"), row.getString("message"), avatar)
            }
        }) { result ->
            if (ticket != request) return@async
            result.onSuccess { latest ->
                if (latest != entries || visibility != VISIBLE) {
                    index = 0
                    entries = latest
                    showEntry()
                }
            }
            postDelayed(reload, 60_000L)
        }
    }

    private fun showEntry() {
        removeCallbacks(advance)
        val entry = entries.getOrNull(index)
        if (entry == null) {
            visibility = GONE
            return
        }
        label.text = if (entry.message.isBlank()) entry.name else "${entry.name} · ${entry.message}"
        Glide.with(avatar).load(entry.avatar.ifBlank { null })
            .fallback(R.drawable.profile_avatar_thumbnail).error(R.drawable.profile_avatar_thumbnail)
            .circleCrop().into(avatar)
        visibility = VISIBLE
        if (entries.size > 1) postDelayed(advance, 4_000L)
    }
}
