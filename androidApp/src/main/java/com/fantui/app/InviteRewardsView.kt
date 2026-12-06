package com.fantui.app

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import org.json.JSONObject
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

internal class InviteRewardsView(context: Context) : LinearLayout(context) {
    private val dark = context.isDarkTheme
    private val ink = if (dark) 0xffedf3ff.toInt() else 0xff19293d.toInt()
    private val muted = if (dark) 0xffb9c5d6.toInt() else 0xff516078.toInt()
    private val count = label("", 12f, muted, 550)
    private val cards = LinearLayout(context).apply { orientation = VERTICAL }

    init {
        orientation = VERTICAL
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(label("邀请奖励", 17f, ink, 750), LayoutParams(0, WRAP_CONTENT, 1f))
            addView(count, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        }, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(cards, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(9) })
    }

    fun showLoading() {
        count.text = ""
        showMessage("正在读取邀请信息…")
    }

    fun showError(message: String, retry: () -> Unit) {
        count.text = ""
        showMessage("$message · 点击重试").apply {
            minimumHeight = dp(44)
            setOnClickListener { retry() }
        }
    }

    fun showRewards(data: JSONObject) {
        val invited = data.getInt("invitedCount")
        count.text = "已邀请 ${invited} 人"
        val rule = data.getJSONObject("rewardRule")
        if (!rule.optBoolean("enabled")) {
            showMessage("当前未开启邀请奖励")
            return
        }

        val earned = data.optJSONArray("awardedMilestones")
        val awarded = buildSet {
            if (earned != null) for (i in 0 until earned.length()) add(earned.getJSONObject(i).getInt("inviteCount"))
        }
        val rewards = buildList {
            val inviter = rule.optInt("inviterCredits")
            if (inviter > 0) add(Reward("每邀请 1 人", inviter, "你可获得", Art.INVITER))
            val invitee = rule.optInt("inviteeCredits")
            if (invitee > 0) add(Reward("好友绑定邀请码", invitee, "好友可获得", Art.FRIEND))
            val tiers = rule.optJSONArray("milestones")
            if (tiers != null) for (i in 0 until tiers.length()) {
                val tier = tiers.getJSONObject(i)
                val target = tier.getInt("inviteCount")
                val status = when {
                    target in awarded -> "已获得"
                    invited < target -> "还差 ${target - invited} 人"
                    else -> "已达邀请人数"
                }
                add(Reward("累计邀请 ${target} 人", tier.getInt("credits"), "额外奖励 · $status", Art.MILESTONE))
            }
        }
        if (rewards.isEmpty()) {
            showMessage("暂无奖励档位")
            return
        }

        cards.removeAllViews()
        val config = resources.configuration
        val columns = if (config.screenWidthDp / config.fontScale >= 300) 2 else 1
        rewards.chunked(columns).forEachIndexed { index, group ->
            val row = LinearLayout(context)
            group.forEachIndexed { column, reward ->
                row.addView(rewardCard(reward), LayoutParams(0, MATCH_PARENT, 1f).apply {
                    if (column > 0) marginStart = dp(9)
                })
            }
            if (group.size < columns) row.addView(Space(context), LayoutParams(0, 1, 1f).apply { marginStart = dp(9) })
            cards.addView(row, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { if (index > 0) topMargin = dp(9) })
        }
    }

    private enum class Art(val image: Int, val paper: Int, val night: Int, val accent: Int, val lightInk: Int) {
        INVITER(R.drawable.invite_reward_inviter, 0xfff2f7ff.toInt(), 0xff212c40.toInt(), 0xff245ba7.toInt(), 0xffa9cdff.toInt()),
        FRIEND(R.drawable.invite_reward_friend, 0xffeff9f4.toInt(), 0xff20352f.toInt(), 0xff256a56.toInt(), 0xff9edbc4.toInt()),
        MILESTONE(R.drawable.invite_reward_milestone, 0xfffff7e9.toInt(), 0xff362e25.toInt(), 0xff80511e.toInt(), 0xffedc48d.toInt()),
    }

    private data class Reward(val title: String, val credits: Int, val caption: String, val art: Art)

    private fun rewardCard(reward: Reward) = LinearLayout(context).apply {
        val art = reward.art
        val accent = if (dark) art.lightInk else art.accent
        orientation = VERTICAL
        setPadding(dp(12), dp(7), dp(12), dp(10))
        background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(if (dark) art.night else art.paper)
            setStroke(dp(1), (accent and 0x00ffffff) or 0x22000000)
        }
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(label(reward.title, 12f, ink, 650), LayoutParams(0, WRAP_CONTENT, 1f))
            addView(ImageView(context).apply {
                setImageResource(art.image)
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LayoutParams(dp(39), dp(39)).apply { marginStart = dp(4) })
        }, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val value = when {
            reward.credits % 100_000_000 == 0 && reward.credits >= 100_000_000 -> "${reward.credits / 100_000_000}亿"
            reward.credits % 10_000 == 0 -> "${reward.credits / 10_000}万"
            else -> NumberFormat.getIntegerInstance(Locale.CHINA).format(reward.credits)
        }
        addView(label("", 23f, accent, 750).apply {
            text = SpannableString("$value 算力").apply {
                setSpan(RelativeSizeSpan(.50f), value.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(label(reward.caption, 11f, muted, 500), LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(3) })
    }

    private fun showMessage(message: String): TextView {
        cards.removeAllViews()
        return label(message, 13f, muted, 500).also {
            it.gravity = Gravity.CENTER_VERTICAL
            cards.addView(it, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
    }

    private fun label(value: String, size: Float, color: Int, weight: Int) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = AppTypography.face(context, weight)
        includeFontPadding = false
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
}
