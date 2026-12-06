package com.fantui.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.TextUtils
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal

internal data class CourseCategory(val id: String, val name: String, val icon: String)
internal data class CourseBanner(val title: String, val image: String, val link: String)
internal data class CourseAsset(val role: String, val name: String, val url: String)
internal data class Course(val id: String, val title: String, val categoryId: String, val categoryName: String,
                           val cents: Int, val summary: String, val cover: String) {
    val price: String get() = if (cents == 0) "免费" else "¥" + BigDecimal.valueOf(cents.toLong(), 2).stripTrailingZeros().toPlainString()
}
internal fun JSONArray?.courseObjects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

internal fun JSONObject.courseString(key: String) = if (isNull(key)) "" else optString(key)
internal fun JSONObject.courseAssets() = optJSONArray("assets").courseObjects().associate { asset ->
    asset.getString("id") to CourseAsset(asset.getString("role"), asset.optString("name"), AccountApi.imageUrl(asset.courseString("url")))
}
internal fun JSONObject.toCourse(): Course {
    val assets = courseAssets().values
    val cover = assets.firstOrNull { it.role == "cover" } ?: assets.firstOrNull { it.role == "detail_image" }
    return Course(getString("id"), getString("title"), courseString("categoryId"), courseString("categoryName"),
        getInt("priceCents"), optJSONArray("detailBlocks").courseObjects().firstOrNull { it.optString("type") == "text" }
            ?.optString("text") ?: courseString("details"), cover?.url.orEmpty())
}
internal fun Context.courseText(value: String, size: Float, color: Int, weight: Int = 400) = TextView(this).apply {
    text = value
    textSize = size
    setTextColor(color)
    typeface = AppTypography.face(context, weight)
    includeFontPadding = false
    ellipsize = TextUtils.TruncateAt.END
}
internal fun Context.openCourseLink(link: String) {
    val uri = Uri.parse(link)
    if (uri.scheme !in listOf("http", "https") || uri.host.isNullOrBlank()) return
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        .onFailure { Toast.makeText(this, "暂时无法打开链接", Toast.LENGTH_SHORT).show() }
}
