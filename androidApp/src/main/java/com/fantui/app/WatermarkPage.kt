package com.fantui.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

internal class WatermarkPage(context: Context, onBack: () -> Unit) : ProfileSubpageView(context) {
    private val status = TextView(context).apply {
        textSize = 14f
        typeface = AppTypography.face(context)
        setTextColor(ink)
        gravity = Gravity.CENTER_VERTICAL
        minHeight = dp(56)
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private var watermark: AppWatermark? = null
    private val preview = object : View(context) {
        override fun onDraw(canvas: Canvas) { watermark?.draw(canvas, width, height) }
    }.apply {
        contentDescription = "水印预览"
        visibility = GONE
        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(
            0xff52768f.toInt(), 0xff274358.toInt(), 0xff142a3b.toInt()
        )).apply { cornerRadius = dp(8).toFloat() }
    }

    init {
        setBackgroundColor(pageSurface)
        addSettingsToolbar("水印管理", onBack = onBack)
        addView(ScrollView(context).apply {
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                setPadding(dp(20), dp(6), dp(20), dp(20))
                addView(status)
                addView(preview, LayoutParams(LayoutParams.MATCH_PARENT, dp(232)))
            })
        }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        load()
    }

    private fun load() {
        status.text = "正在加载…"
        status.setOnClickListener(null)
        preview.visibility = GONE
        AccountApi.async({ AppWatermark.load(context) }) { result ->
            if (!isAttachedToWindow) return@async
            result.onSuccess { mark ->
                watermark = mark
                status.text = if (mark == null) "水印未开启" else {
                    val kind = if (mark.image == null) "文字水印" else "图片水印"
                    "$kind · ${mark.positionName} · 不透明度 ${mark.opacity}%"
                }
                preview.visibility = if (mark == null) GONE else VISIBLE
                preview.invalidate()
            }.onFailure {
                status.text = "水印加载失败，点击重试"
                status.setOnClickListener { load() }
            }
        }
    }
}
