package com.fantui.app

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.Insets
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import kotlin.math.roundToInt

internal class CoursesPageView(context: Context) : PullRefreshLayout(context) {
    private val dark = context.isDarkTheme
    private val surface = context.getColor(R.color.page_background)
    private val ink = if (dark) Color.WHITE else 0xff21232a.toInt()
    private val muted = if (dark) 0xffaeb2be.toInt() else 0xff616977.toInt()
    private val card = if (dark) 0xff22242a.toInt() else Color.WHITE
    private val accent = if (dark) 0xffffcb84.toInt() else 0xff91530b.toInt()
    private val header = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val carousel = CourseCarousel(context)
    private val statusBarShade = View(context).apply {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        val tint = if (dark) Color.BLACK else Color.WHITE
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(
            ColorUtils.setAlphaComponent(tint, 178),
            ColorUtils.setAlphaComponent(tint, 146),
            ColorUtils.setAlphaComponent(tint, 0),
        ))
    }
    private var safeArea: Insets? = null
    private val grid = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val sectionTitle = context.courseText("全部课程", 19f, ink, 700)
    private val sectionCount = context.courseText("", 12f, muted)
    private val status = context.courseText("", 14f, muted).apply { gravity = Gravity.CENTER }
    private val adapter = CourseAdapter()
    private val list = RecyclerView(context).apply {
        layoutManager = LinearLayoutManager(context)
        adapter = this@CoursesPageView.adapter
        clipToPadding = false
        itemAnimator = null
    }
    private var categories = emptyList<CourseCategory>()
    private var courses = emptyList<Course>()
    private var visibleCourses = emptyList<Course>()
    private var categoryId = ""
    private var active = false
    private var loading = false
    private var received = false
    private var failed = false
    private var request = 0

    private fun px(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = px(radius).toFloat()
    }

    init {
        setBackgroundColor(surface)
        pageContent.addView(list, LayoutParams(-1,-1))
        addView(statusBarShade, LayoutParams(-1, 0, Gravity.TOP))
        header.addView(carousel, LinearLayout.LayoutParams(-1, px(188)))
        header.addView(grid, LinearLayout.LayoutParams(-1,-2))
        val section = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(18),px(13),px(18),px(12))
            addView(sectionTitle, LinearLayout.LayoutParams(0,-2,1f))
            addView(sectionCount)
        }
        header.addView(section)
        bindPullRefresh(list, "刷新课程", { active && !loading }, ::refresh)
    }
    fun applyInsets(bars: Insets) {
        if (safeArea == bars) return
        safeArea = bars
        setPadding(bars.left, 0, bars.right, 0)
        setRefreshTopInset(bars.top)
        carousel.layoutParams = carousel.layoutParams.apply { height = bars.top + px(188) }
        statusBarShade.layoutParams = statusBarShade.layoutParams.apply {
            height = if (bars.top > 0) bars.top + px(16) else 0
        }
        list.setPadding(0, 0, 0, px(78) + bars.bottom)
    }
    fun setActive(value: Boolean) {
        if (active == value) return
        active = value
        carousel.setActive(value)
        if (value) refresh()
    }
    override fun onDetachedFromWindow() {
        request++
        loading = false
        super.onDetachedFromWindow()
    }

    private fun refresh() {
        if (loading) return
        val generation = ++request
        loading = true
        failed = false
        if (!received) renderList()
        // Each section keeps its last successful response if another section is unavailable.
        var pending = 3
        fun finishSection(ok: Boolean) {
            if (!ok) failed = true
            if (--pending == 0) { loading = false; renderList() }
        }
        AccountApi.async({
            AppApi.request(AppApi.config + "?bannerPage=course").optJSONArray("banners").courseObjects().map { b ->
                CourseBanner(b.optString("title"),AccountApi.versionedImageUrl(b.getString("imageUrl"),
                    "/api/app/config/banners/" + b.getString("id") + "/image"),b.courseString("linkUrl"))
            }
        }) { result ->
            if (request == generation) { result.onSuccess(carousel::submit); finishSection(result.isSuccess) }
        }
        AccountApi.async({
            AppApi.list(AppApi.courseCategories).courseObjects().map { c ->
                val id = c.getString("id")
                CourseCategory(id,c.getString("name"),AccountApi.versionedImageUrl(c.getString("iconUrl"),
                    AppApi.courseCategories + "/" + id + "/icon"))
            }
        }) { result ->
            if (request == generation) {
                result.onSuccess {
                    categories = it
                    if (it.none { c -> c.id == categoryId }) categoryId = ""
                    drawGrid(); renderList()
                }
                finishSection(result.isSuccess)
            }
        }
        AccountApi.async({ AppApi.list(AppApi.courses).courseObjects().map { it.toCourse() } }) { result ->
            if (request == generation) {
                result.onSuccess { courses = it; received = true; renderList() }
                finishSection(result.isSuccess)
            }
        }
    }

    private fun drawGrid() {
        grid.removeAllViews()
        if (categories.isEmpty()) { grid.visibility = GONE; return }
        grid.visibility = VISIBLE
        grid.setPadding(px(8),px(12),px(8),0)
        val entries = listOf(CourseCategory("","全部","")) + categories
        for (group in entries.chunked(5)) {
            val row = LinearLayout(context)
            grid.addView(row, LinearLayout.LayoutParams(-1,-2))
            for (item in group) {
                val selected = item.id == categoryId
                val tile = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    setPadding(px(2), px(4), px(2), px(6)); contentDescription = item.name; isSelected = selected
                    setOnClickListener { categoryId = item.id; drawGrid(); renderList() }
                }
                val image = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    background = rounded(if (selected) (if (dark) 0xff40352a.toInt() else 0xfff9ecd8.toInt()) else card, 13)
                    setPadding(px(9),px(9),px(9),px(9))
                }
                if (item.icon.isEmpty()) image.setImageDrawable(ProfileIcon.LAYERS.drawable(accent,px(22)))
                else Glide.with(image).load(item.icon).error(ProfileIcon.LAYERS.drawable(muted,px(21))).into(image)
                tile.addView(image, LinearLayout.LayoutParams(px(46),px(46)))
                tile.addView(context.courseText(item.name, 12f, if (selected) accent else ink, if (selected) 650 else 450).apply {
                    gravity = Gravity.CENTER; maxLines = 1
                }, LinearLayout.LayoutParams(-1,-2).apply { topMargin = px(6) })
                row.addView(tile, LinearLayout.LayoutParams(0,-2,1f))
            }
            repeat(5-group.size) { row.addView(View(context), LinearLayout.LayoutParams(0,1,1f)) }
        }
    }
    private fun renderList() {
        visibleCourses = if (categoryId.isEmpty()) courses else courses.filter { it.categoryId == categoryId }
        sectionTitle.text = categories.firstOrNull { it.id == categoryId }?.name ?: "全部课程"
        sectionCount.text = if (received) "${visibleCourses.size} 门" else ""
        status.text = when {
            failed -> "部分课程内容加载失败 · 点击重试"
            !received && loading -> "正在加载课程…"
            categoryId.isEmpty() -> "暂无已发布的课程"
            else -> "该分类暂无课程"
        }
        status.setOnClickListener(if (failed) OnClickListener { refresh() } else null)
        status.isClickable = failed
        adapter.notifyDataSetChanged()
    }
    private inner class Holder(view: View) : RecyclerView.ViewHolder(view)
    private inner class CourseAdapter : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = 1 + visibleCourses.size + if (visibleCourses.isEmpty() || failed) 1 else 0
        override fun getItemViewType(position: Int) = when {
            position == 0 -> 0
            position <= visibleCourses.size -> 1
            else -> 2
        }
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder = when (viewType) {
            1 -> Holder(CourseRow())
            else -> Holder(FrameLayout(context).apply {
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            })
        }
        override fun onBindViewHolder(holder: Holder, position: Int) {
            when (getItemViewType(position)) {
                1 -> (holder.itemView as CourseRow).bind(visibleCourses[position-1])
                else -> {
                    val box = holder.itemView as FrameLayout
                    val child: View = if (position == 0) header else status
                    if (child.parent !== box) {
                        (child.parent as? ViewGroup)?.removeView(child)
                        box.removeAllViews()
                        box.addView(child, LayoutParams(-1, if (position == 0) -2 else px(116)))
                    }
                }
            }
        }
    }
    private inner class CourseRow : LinearLayout(context) {
        private val cover = ImageView(context)
        private val title = context.courseText("",15f,ink,650)
        private val subtitle = context.courseText("",12f,muted)
        private val price = context.courseText("",13f,accent,650)
        init {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(10),px(10),px(12),px(10))
            background = rounded(card, 13)
            layoutParams = RecyclerView.LayoutParams(-1, -2).apply { setMargins(px(16),0,px(16),px(10)) }
            cover.scaleType = ImageView.ScaleType.CENTER_CROP
            cover.background = rounded(if (dark) 0xff38332c.toInt() else 0xfff3e8d6.toInt(),9)
            cover.clipToOutline = true
            addView(cover, LinearLayout.LayoutParams(px(102),px(78)))
            val info = LinearLayout(context).apply {
                orientation = VERTICAL
                title.maxLines = 2; subtitle.maxLines = 1
                addView(title); addView(subtitle, LinearLayout.LayoutParams(-1,-2).apply { topMargin = px(4) })
                addView(price, LinearLayout.LayoutParams(-2,-2).apply { topMargin = px(6) })
            }
            addView(info, LinearLayout.LayoutParams(0,-2,1f).apply { marginStart = px(12) })
        }
        fun bind(course: Course) {
            title.text = course.title
            subtitle.text = course.summary.ifBlank { course.categoryName }
            subtitle.visibility = if (subtitle.text.isBlank()) GONE else VISIBLE
            price.text = course.price
            if (course.cover.isEmpty()) {
                Glide.with(cover).clear(cover)
                cover.scaleType = ImageView.ScaleType.CENTER
                cover.setImageDrawable(ProfileIcon.LAYERS.drawable(accent,px(26)))
            } else {
                cover.scaleType = ImageView.ScaleType.CENTER_CROP
                Glide.with(cover).load(course.cover).error(ProfileIcon.LAYERS.drawable(accent,px(26))).centerCrop().into(cover)
            }
            setOnClickListener { context.startActivity(Intent(context,CourseDetailsActivity::class.java).putExtra("courseId", course.id)) }
        }
    }
}

/** The course catalogue remains accessible from the agent workspace's tutorial button. */
internal class CourseLibraryPage(context: Context, onBack: () -> Unit) : ProfileSubpageView(context) {
    private val catalogue = CoursesPageView(context)
    init {
        addToolbar("教程", onBack)
        addView(catalogue, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (isAttachedToWindow) catalogue.setActive(visibility == VISIBLE)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        catalogue.setActive(windowVisibility == VISIBLE)
    }

    override fun onDetachedFromWindow() {
        catalogue.setActive(false)
        super.onDetachedFromWindow()
    }
}
