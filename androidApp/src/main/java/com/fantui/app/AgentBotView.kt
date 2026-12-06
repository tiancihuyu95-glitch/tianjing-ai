package com.fantui.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.LightingColorFilter
import android.graphics.drawable.AnimatedVectorDrawable
import android.os.Build
import androidx.appcompat.widget.AppCompatImageView

internal enum class AgentBotLook(val label: String, val color: Int = 0) {
    CLASSIC("经典"), BLUE("天蓝", 0x2878ed), VIOLET("紫罗兰", 0x8755c8);

    companion object {
        private fun key(ctx: Context) = "look:" + AccountApi.profile(ctx).optString("userId")
        fun current(ctx: Context): AgentBotLook {
            val value = ctx.getSharedPreferences("agent_appearance", Context.MODE_PRIVATE).getString(key(ctx), null)
            return entries.firstOrNull { it.name == value } ?: CLASSIC
        }
        fun save(ctx: Context, look: AgentBotLook) {
            ctx.getSharedPreferences("agent_appearance", Context.MODE_PRIVATE).edit().putString(key(ctx), look.name).apply()
        }
    }
}

internal class AgentBotView(context: Context) : AppCompatImageView(context) {
    var animateInViewport = true
        set(value) { field = value; updateMotion() }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        scaleType = ScaleType.FIT_CENTER
        setImageResource(R.drawable.agent_mascot_motion)
        applyLook(AgentBotLook.current(context))
    }

    fun applyLook(look: AgentBotLook) {
        colorFilter = when {
            look == AgentBotLook.CLASSIC -> null
            context.isDarkTheme -> LightingColorFilter(look.color, 0)
            else -> LightingColorFilter(0xffffff - look.color, look.color)
        }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        updateMotion(isVisible)
    }

    private fun updateMotion(visible: Boolean = isShown && windowVisibility == VISIBLE) {
        val motion = drawable as? AnimatedVectorDrawable ?: return
        val enabled = Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()
        if (isAttachedToWindow && visible && animateInViewport && enabled) {
            if (!motion.isRunning) motion.start()
        } else if (motion.isRunning) motion.stop()
    }

    override fun onDetachedFromWindow() {
        (drawable as? AnimatedVectorDrawable)?.stop()
        super.onDetachedFromWindow()
    }
}
