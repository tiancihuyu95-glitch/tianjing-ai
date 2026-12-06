package com.fantui.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.bumptech.glide.Glide
import kotlin.math.min
import kotlin.math.roundToInt

internal class AppWatermark private constructor(
    val text: String, val image: Bitmap?, val position: String, val opacity: Int,
) {
    val positionName get() = when (position) {
        "topLeft" -> "左上角"
        "topRight" -> "右上角"
        "bottomLeft" -> "左下角"
        "center" -> "居中"
        else -> "右下角"
    }

    fun draw(canvas: Canvas, width: Int, height: Int) {
        val unit = min(width, height).toFloat()
        if (unit <= 0 || opacity == 0) return
        val alpha = (255 * opacity / 100f).roundToInt()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val w: Float
        val h: Float
        if (image != null) {
            val scale = min(width * .25f / image.width, height * .07f / image.height)
            w = image.width * scale
            h = image.height * scale
        } else {
            paint.color = Color.WHITE
            paint.textSize = unit * .042f
            val measured = paint.measureText(text)
            if (measured <= 0) return
            if (measured > width * .45f) paint.textSize *= width * .45f / measured
            w = paint.measureText(text)
            h = paint.descent() - paint.ascent()
            paint.setShadowLayer(unit * .0025f, 0f, unit * .001f, Color.argb(alpha, 0, 0, 0))
        }
        val margin = unit * .025f
        val x = when (position) {
            "center" -> (width - w) / 2f
            "topLeft", "bottomLeft" -> margin
            else -> width - margin - w
        }
        val y = when (position) {
            "center" -> (height - h) / 2f
            "topLeft", "topRight" -> margin
            else -> height - margin - h
        }
        paint.alpha = alpha
        if (image != null) canvas.drawBitmap(image, null, RectF(x, y, x + w, y + h), paint)
        else canvas.drawText(text, x, y - paint.ascent(), paint)
    }

    companion object {
        // Called on a worker thread for both previews and the exported bitmap.
        fun load(context: Context): AppWatermark? {
            val values = AppApi.request(AppApi.config).getJSONObject("watermark")
            if (!values.getBoolean("enabled")) return null
            val text = values.optString("text")
            val image = when (values.getString("watermarkType")) {
                "text" -> { require(text.isNotBlank()); null }
                "image", "external" -> {
                    val manager = Glide.with(context.applicationContext)
                    val bitmap = manager.asBitmap().load(AccountApi.imageUrl(values.getString("imageUrl")))
                        .disallowHardwareConfig()
                        .submit(720, 360)
                    try { bitmap.get().copy(Bitmap.Config.ARGB_8888, false) ?: error("水印读取失败") }
                    finally { manager.clear(bitmap) }
                }
                else -> error("未知水印类型")
            }
            return AppWatermark(text, image, values.getString("position"), values.getInt("opacity").coerceIn(0, 100))
        }
    }
}
