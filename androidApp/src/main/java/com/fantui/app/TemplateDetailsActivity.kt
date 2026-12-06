package com.fantui.app

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.IntentCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.bumptech.glide.Glide

internal class TemplateDetailsActivity : AppCompatActivity() {
    private lateinit var page: TemplateDetailsView
    private lateinit var navigation: PageBackNavigation
    private lateinit var template: ModelTemplate
    private val lastModel get() = intent.getStringExtra("lastModel").orEmpty()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        template = IntentCompat.getSerializableExtra(intent, "template", ModelTemplate::class.java)
            ?: run { finish(); return }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.styleNavigationBar(isDarkTheme)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !isDarkTheme
        page = TemplateDetailsView(this) { navigation.close() }
        navigation = PageBackNavigation(this, page)
        setContentView(page)
        ViewCompat.setOnApplyWindowInsetsListener(page) { _, insets ->
            page.applyInsets(insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()))
            insets
        }
        ViewCompat.requestApplyInsets(page)
        if (template.remote && !intent.getBooleanExtra("loaded", false)) refresh()
        else page.render(template, lastModel)
        if (savedInstanceState == null) navigation.enterFromRight()
    }

    private fun refresh() {
        page.render(template, lastModel, loading = true)
        AccountApi.async({ TemplateDirectory.detail(template) }) { result ->
            if (isDestroyed || isFinishing) return@async
            result.onSuccess {
                template = it
                page.render(it, lastModel)
            }.onFailure {
                if (it is AppApi.ApiError && it.status == 404) page.render(template, lastModel, notice = "模板已下架")
                else page.render(template, lastModel, notice = "模板详情暂未更新，点击重试", retry = ::refresh)
            }
        }
    }

    override fun onDestroy() {
        if (::navigation.isInitialized) navigation.dispose()
        super.onDestroy()
    }

    companion object {
        fun open(host: Activity, template: ModelTemplate, loaded: Boolean, lastModel: String) {
            val intent = Intent(host, TemplateDetailsActivity::class.java)
                .putExtra("template", template).putExtra("loaded", loaded).putExtra("lastModel", lastModel)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val options = ActivityOptions.makeCustomAnimation(host, R.anim.page_hold_frame, R.anim.page_hold_frame)
            host.startActivity(intent, options.toBundle())
        }
    }
}

private class TemplateDetailsView(context: Context, onBack: () -> Unit) : ProfileSubpageView(context) {
    private val muted = if (dark) 0xffaab2c0.toInt() else 0xff5e697a.toInt()
    private val surface = context.getColor(R.color.card_background)
    private val body = column()

    init {
        setBackgroundColor(pageSurface)
        addToolbar("模板详情", 0, onBack, titleSizeSp = 15f)
        body.setPadding(dp(20), dp(18), dp(20), dp(24))
        addView(ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(body)
        }, LayoutParams(MATCH_PARENT, 0, 1f))
    }

    fun render(template: ModelTemplate, lastModel: String, loading: Boolean = false, notice: String = "", retry: (() -> Unit)? = null) {
        body.removeAllViews()
        val header = LinearLayout(context)
        val cover = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(surface, 8)
            clipToOutline = true
            Glide.with(this).load(template.artwork).placeholder(template.cover).error(template.cover).into(this)
        }
        header.addView(cover, LayoutParams(dp(72), dp(72)))
        val identity = column()
        identity.addView(text(template.title, 17f, ink, 700))
        if (template.description.isNotBlank()) {
            identity.addView(text(template.description, 12f, muted).apply { setLineSpacing(dp(2).toFloat(), 1f) }, spaced(5))
        }
        val tags = listOf(template.badge to template.badgeColor, template.format to template.cornerColor)
            .filter { it.first.isNotBlank() }
        if (tags.isNotEmpty()) identity.addView(tagList(tags), spaced(8))
        header.addView(identity, LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(14) })
        body.addView(header)

        body.addView(text("服务信息", 14f, ink, 650), spaced(31))
        val rows = column().apply {
            background = rounded(surface, 8)
            setPadding(dp(14), dp(2), dp(14), dp(2))
        }
        body.addView(rows, spaced(10))
        val category = template.groupName.ifBlank {
            ModelTemplateCategory.entries.firstOrNull { group -> group.templates.any { it.key == template.key && it.title == template.title } }?.title ?: "未分组"
        }
        rows.addView(serviceRow("开发者", ProfileIcon.PERSON, value("天境AI")))
        rows.addView(divider())
        rows.addView(serviceRow("分类", ProfileIcon.LAYERS, value(category)))
        rows.addView(divider())
        rows.addView(serviceRow("版本", ProfileIcon.INFO, value(template.version)))
        rows.addView(divider())

        val models = template.models.ifEmpty { if (lastModel.isBlank()) emptyList() else listOf(TemplateModelInfo(lastModel)) }
        val modelList = column().apply { gravity = Gravity.END }
        if (models.isEmpty()) {
            val status = when {
                loading -> "正在加载"
                !template.remote -> "自动选择模型"
                notice.isNotBlank() -> "暂无信息"
                else -> "未配置模型"
            }
            modelList.addView(value(status))
        }
        val duplicates = models.groupingBy { it.name }.eachCount()
        models.forEachIndexed { index, model ->
            val name = if (duplicates.getValue(model.name) > 1 && model.source.isNotBlank()) "${model.name} · ${model.source}" else model.name
            val line = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.END }
            val icon = ImageView(context)
            ModelArtwork.bind(icon, model.id, model.iconUrl, dp(15), muted)
            line.addView(icon, LayoutParams(dp(15), dp(15)).apply { marginEnd = dp(5) })
            line.addView(value(name), LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            modelList.addView(line, spaced(if (index == 0) 0 else 8))
        }
        rows.addView(serviceRow("使用模型", ProfileIcon.CUBE, modelList))
        if (notice.isNotBlank()) body.addView(text(notice, 12f, muted).apply {
            if (retry != null) {
                minimumHeight = dp(44)
                gravity = Gravity.CENTER_VERTICAL
                setOnClickListener { retry() }
            }
        }, spaced(8))
    }

    private fun serviceRow(label: String, icon: ProfileIcon, content: View) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(43)
        setPadding(0, dp(10), 0, dp(10))
        addView(ImageView(context).apply { setImageDrawable(icon.drawable(muted, dp(14))) }, LayoutParams(dp(14), dp(14)))
        addView(text(label, 12f, muted), LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(6); marginEnd = dp(14) })
        addView(content, LayoutParams(0, WRAP_CONTENT, 1f))
    }

    private fun tagList(tags: List<Pair<String, String>>): LinearLayout {
        val gap = dp(6)
        val list = object : LinearLayout(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val available = MeasureSpec.getSize(widthMeasureSpec)
                val wanted = (0 until childCount).sumOf { index ->
                    val chip = getChildAt(index) as TextView
                    chip.paint.measureText(chip.text.toString()).toInt() + chip.paddingLeft + chip.paddingRight + if (index == 0) 0 else gap
                }
                val direction = if (wanted > available && available > 0) VERTICAL else HORIZONTAL
                if (orientation != direction) orientation = direction
                if (childCount > 1) (getChildAt(1).layoutParams as LayoutParams).apply {
                    marginStart = if (direction == HORIZONTAL) gap else 0
                    topMargin = if (direction == VERTICAL) gap else 0
                    resolveLayoutDirection(this@TemplateDetailsView.layoutDirection)
                }
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            }
        }
        for ((name, hex) in tags) {
            val paint = runCatching { Color.parseColor(hex) }.getOrDefault(0xffdbe8fa.toInt())
            val foreground = if (ColorUtils.calculateContrast(Color.WHITE, paint) > 4.5) Color.WHITE else 0xff171d27.toInt()
            list.addView(text(name, 10f, foreground, 600).apply {
                background = rounded(paint, 4)
                setPadding(dp(7), dp(3), dp(7), dp(3))
            }, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        }
        return list
    }

    private fun text(label: String, size: Float, color: Int, weight: Int = 400) = TextView(context).apply {
        text = label
        textSize = size
        typeface = AppTypography.face(context, weight)
        setTextColor(color)
        includeFontPadding = false
    }
    private fun value(label: String) = text(label, 12f, ink, 500).apply { gravity = Gravity.END }
    private fun column() = LinearLayout(context).apply { orientation = VERTICAL }
    private fun spaced(top: Int) = LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(top) }
    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun divider() = View(context).apply { setBackgroundColor(surfaceOutline); layoutParams = LayoutParams(MATCH_PARENT, 1) }
}
