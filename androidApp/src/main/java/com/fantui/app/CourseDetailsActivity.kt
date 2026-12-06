package com.fantui.app

import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.bumptech.glide.Glide
import org.json.JSONObject

internal class CourseDetailsActivity : AppCompatActivity() {
    private lateinit var navigation: PageBackNavigation

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra("courseId")?.toLongOrNull()
        if (id == null || id < 1) { finish(); return }
        WindowCompat.setDecorFitsSystemWindows(window,false)
        window.statusBarColor = Color.TRANSPARENT
        window.styleNavigationBar(isDarkTheme)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !isDarkTheme
        val page = DetailsPage(id)
        navigation = PageBackNavigation(this,page)
        setContentView(page)
        ViewCompat.setOnApplyWindowInsetsListener(page) { _, insets ->
            page.applyInsets(insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())); insets
        }
        navigation.enterFromRight()
        page.load()
    }
    override fun onDestroy() {
        if (::navigation.isInitialized) navigation.dispose()
        super.onDestroy()
    }

    private inner class DetailsPage(val courseId: Long) : ProfileSubpageView(this@CourseDetailsActivity) {
        private val body = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(20),dp(12),dp(20),dp(28))
        }
        init {
            addToolbar("课程详情") { navigation.close() }
            addView(ScrollView(context).apply { addView(body) }, LayoutParams(-1,0,1f))
        }
        fun load() {
            body.removeAllViews()
            body.addView(ProgressBar(context), LayoutParams(dp(28),dp(28)).apply { gravity = Gravity.CENTER_HORIZONTAL })
            AccountApi.async({ AppApi.request(AppApi.courses + "/" + courseId) }) { result ->
                if (isFinishing || isDestroyed) return@async
                body.removeAllViews()
                result.onSuccess(::showCourse).onFailure { error ->
                    val gone = (error as? AppApi.ApiError)?.status == 404
                    val label = line(if (gone) "课程已下架" else "课程加载失败 · 点击重试",15f)
                    if (!gone) label.setOnClickListener { load() }
                }
            }
        }
        private fun line(text: String, size: Float, weight: Int = 400) =
            context.courseText(text,size,ink,weight).apply {
                setLineSpacing(dp(3).toFloat(),1f)
                body.addView(this, LayoutParams(-1,-2).apply { bottomMargin = dp(12) })
            }

        private fun showCourse(data: JSONObject) {
            val course = data.toCourse()
            val assets = data.courseAssets()
            if (course.cover.isNotEmpty()) {
                val cover = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
                body.addView(cover,LayoutParams(-1,dp(164)).apply { bottomMargin = dp(16) })
                Glide.with(cover).load(course.cover).centerCrop().into(cover)
            }
            line(course.title, 22f, 720)
            line(listOf(course.categoryName, course.price).filter(String::isNotBlank).joinToString("   ·   "),14f,550)
            data.optJSONArray("detailBlocks").courseObjects().forEach { block ->
                when (block.optString("type")) {
                    "text" -> line(block.optString("text"),15f)
                    "image" -> assets[block.optString("assetId")]?.takeIf { it.url.isNotBlank() }?.let { asset ->
                        val photo = ImageView(context).apply {
                            adjustViewBounds = true; contentDescription = asset.name
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            setOnClickListener { preview(asset,false) }
                        }
                        body.addView(photo,LayoutParams(-1,-2).apply { bottomMargin=dp(12) })
                        Glide.with(photo).load(asset.url).into(photo)
                    }
                }
            }
            val materials = data.optJSONArray("materials").courseObjects()
            if (materials.isEmpty()) return
            line("课程素材",17f,650)
            if (course.cents > 0) { line("共 ${materials.size} 项素材",14f); return }
            materials.forEachIndexed { i, block ->
                if (block.optString("type") == "link") {
                    val link = block.courseString("url")
                    if (link.isNotBlank()) line("打开素材链接 ${i+1}",15f).setOnClickListener { context.openCourseLink(link) }
                } else assets[block.optString("assetId")]?.takeIf { it.url.isNotEmpty() }?.let { asset ->
                    val video = block.optString("type") == "video"
                    line((if (video) "视频" else "图片") + " · " + asset.name,15f).setOnClickListener { preview(asset,video) }
                }
            }
        }
        private fun preview(asset: CourseAsset, video: Boolean) {
            val attachment = ChatAttachment(Uri.parse(asset.url), asset.name, if(video) ChatMediaKind.VIDEO else ChatMediaKind.IMAGE)
            if (video) ChatVideoPreviewActivity.open(context,attachment) else ChatPhotoPreviewActivity.open(context,attachment)
        }
    }
}
