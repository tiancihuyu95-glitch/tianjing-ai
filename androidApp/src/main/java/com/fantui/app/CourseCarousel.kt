package com.fantui.app

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.AlphaAnimation
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.ViewSwitcher
import com.bumptech.glide.Glide
import kotlin.math.abs
import kotlin.math.roundToInt

internal class CourseCarousel(context: Context) : FrameLayout(context) {
    private val dark = context.isDarkTheme
    private val surface = context.getColor(R.color.page_background)
    private val slides = ViewSwitcher(context)
    private val count = context.courseText("", 11f, Color.WHITE, 600)
    private var items = emptyList<CourseBanner>()
    private var index = 0
    private var active = false
    private var downX = 0f
    private var downY = 0f
    private val advance = Runnable { showSlide(index + 1) }
    private fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()

    init {
        slides.setFactory { Slide(context) }
        slides.inAnimation = AlphaAnimation(0f, 1f).apply { duration = 430 }
        slides.outAnimation = AlphaAnimation(1f, 0f).apply { duration = 430 }
        addView(slides, LayoutParams(-1,-1))
        // Blend every slide into the same surface as the category grid.
        addView(View(context).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(surface and 0x00ffffff, surface))
        }, LayoutParams(-1, dp(24), Gravity.BOTTOM))
        addView(count, LayoutParams(-2,-2, Gravity.BOTTOM or Gravity.END).apply {
            marginEnd = dp(19); bottomMargin = dp(26)
        })
        count.setPadding(dp(8),dp(3),dp(8),dp(3))
        count.background = GradientDrawable().apply { setColor(0x87000000.toInt()); cornerRadius = dp(12).toFloat() }
        showSlide(0, false)
    }

    private inner class Slide(context: Context) : FrameLayout(context) {
        val photo = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        val shade = View(context)
        val title = context.courseText("", 28f, Color.WHITE, 740).apply { maxLines = 2 }
        init {
            addView(photo, LayoutParams(-1,-1))
            addView(shade, LayoutParams(-1,-1))
            addView(title, LayoutParams(-1,-2,Gravity.START or Gravity.BOTTOM).apply {
                marginStart = dp(21); marginEnd = dp(58); bottomMargin = dp(32)
            })
        }
        fun bind(banner: CourseBanner?) {
            val image = banner?.image?.takeIf { it.isNotBlank() }
            Glide.with(photo).load(image ?: R.drawable.course_academy_cover)
                .placeholder(R.drawable.course_academy_cover).error(R.drawable.course_academy_cover).centerCrop().into(photo)
            val tinted = dark || banner != null
            shade.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(if (tinted) 0xae171414.toInt() else 0x14fff6eb, if (dark) 0x500c1017 else Color.TRANSPARENT))
            title.text = banner?.title?.takeIf { it.isNotBlank() } ?: "进阶课程"
            title.setTextColor(if (tinted) Color.WHITE else 0xff3b2b20.toInt())
        }
    }

    fun submit(entries: List<CourseBanner>) {
        if (items == entries) return
        val current = items.getOrNull(index)
        items = entries
        showSlide(entries.indexOf(current).coerceAtLeast(0), false)
    }

    private fun showSlide(position: Int, animate: Boolean = true) {
        index = if (items.isEmpty()) 0 else (position % items.size + items.size) % items.size
        val entry = items.getOrNull(index)
        if (animate) {
            (slides.nextView as Slide).bind(entry)
            slides.showNext()
        } else (slides.currentView as Slide).bind(entry)
        count.text = "${index + 1} / ${items.size}"
        count.visibility = if (items.size > 1) VISIBLE else GONE
        isClickable = items.size > 1 || !entry?.link.isNullOrBlank()
        contentDescription = entry?.title?.takeIf { it.isNotBlank() } ?: "进阶课程"
        restart()
    }

    fun setActive(value: Boolean) { active = value; restart() }
    private fun restart() {
        removeCallbacks(advance)
        if (active && isAttachedToWindow && items.size > 1) postDelayed(advance, 4800L)
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); restart() }
    override fun onDetachedFromWindow() { removeCallbacks(advance); super.onDetachedFromWindow() }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isClickable) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = event.x; downY = event.y; removeCallbacks(advance); return true }
            MotionEvent.ACTION_MOVE -> if (abs(event.x-downX) > dp(14) && abs(event.x-downX) > abs(event.y-downY)) {
                parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_UP -> {
                val dx = event.x - downX
                if (items.size > 1 && abs(dx) > dp(32) && abs(dx) > abs(event.y-downY))
                    showSlide(index + if (dx < 0) 1 else -1)
                else if (abs(dx) < dp(14) && abs(event.y-downY) < dp(14)) performClick()
                restart()
            }
            MotionEvent.ACTION_CANCEL -> restart()
        }
        return true
    }
    override fun performClick(): Boolean {
        super.performClick()
        val url = items.getOrNull(index)?.link.orEmpty()
        if (url.isNotBlank()) context.openCourseLink(url) else if (items.size > 1) showSlide(index+1)
        return true
    }
}
