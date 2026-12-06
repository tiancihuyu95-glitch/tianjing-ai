package com.fantui.app

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import androidx.core.graphics.PathParser

internal enum class ProfileIcon(val pathData: String, val filled: Boolean = false) {
    SUPPORT("M3.5,14v-2a8.5,8.5 0,0 1,17 0v2 M4,13h2a1,1 0,0 1,1 1v4a1,1 0,0 1,-1 1H4a1.5,1.5 0,0 1,-1.5 -1.5v-3A1.5,1.5 0,0 1,4 13z M20,13h-2a1,1 0,0 0,-1 1v4a1,1 0,0 0,1 1h2a1.5,1.5 0,0 0,1.5 -1.5v-3A1.5,1.5 0,0 0,20 13z M17.5,19v.5a2,2 0,0 1,-2 2h-3"),
    SETTINGS("M10,3.1h4l.65,2.45 1.48,.85 2.45,-.65 2,3.45-1.78,1.82v1.73l1.78,1.82-2,3.46-2.45,-.66-1.48,.86-.65,2.45h-4l-.65,-2.45-1.48,-.86-2.45,.66-2,-3.46 1.78,-1.82v-1.73L3.42,9.2l2,-3.45 2.45,.65 1.48,-.85z M15.15,12a3.15,3.15 0,1 1,-6.3 0a3.15,3.15 0,1 1,6.3 0z"),
    PERSON("M16,8a4,4 0,1 1,-8 0a4,4 0,0 1,8 0z M4,21v-1a5,5 0,0 1,5 -5h6a5,5 0,0 1,5 5v1"),
    INVITE("M14,8a4,4 0,1 1,-8 0a4,4 0,1 1,8 0z M3,21v-1a5,5 0,0 1,5 -5h4a5,5 0,0 1,5 5v1 M20,7v6 M17,10h6"),
    KEY("M21.5,8a5.5,5.5 0,0 1,-7.6 5.1L7,20H3v-4l7-7a5.5,5.5 0,1 1,11.5 -1z M17.2,7.9h.05 M8.7,14.2l2,2"),
    BELL("M5,16.5c1.1,-1.2 1.5,-2.7 1.5,-4.5v-2a5.5,5.5 0,0 1,11 0v2c0,1.8.4,3.3 1.5,4.5V18H5z M10,21h4 M12,2.8v1.7"),
    VOLUME_ON("M3,9h4l5,-4v14l-5,-4H3z M15,9a4,4 0,0 1,0 6 M18,6a8,8 0,0 1,0 12"),
    VOLUME_OFF("M3,9h4l1.3,-1.05 M11.7,5.2l.3,-.2v7 M12,16.5V19l-5,-4H3V9 M15.2,8.1a6.2,6.2 0,0 1,1.6 7 M18.4,5.2a10,10 0,0 1,2.1 13 M3.5,3.5l17,17"),
    CREATIVE_STARS("M9.5,2.7C10.7,7.4 12.2,9 16.8,10.2C12.2,11.4 10.7,13 9.5,17.7C8.3,13 6.8,11.4 2.2,10.2C6.8,9 8.3,7.4 9.5,2.7Z M18.5,12.5C19.1,15 20,15.9 22.5,16.5C20,17.1 19.1,18 18.5,20.5C17.9,18 17,17.1 14.5,16.5C17,15.9 17.9,15 18.5,12.5Z M18.3,3.9a1.5,1.5 0,1 1,0 3a1.5,1.5 0,1 1,0 -3Z", true),
    SEARCH("M16.5,10.5a6,6 0,1 1,-12 0a6,6 0,0 1,12 0z M15,15l5,5"),
    MORE("M5,10.5a1.5,1.5 0,1 0,0 3a1.5,1.5 0,1 0,0 -3z M12,10.5a1.5,1.5 0,1 0,0 3a1.5,1.5 0,1 0,0 -3z M19,10.5a1.5,1.5 0,1 0,0 3a1.5,1.5 0,1 0,0 -3z", true),
    SMILE("M22,12a10,10 0,1 1,-20 0a10,10 0,1 1,20 0z M7.7,13.6q4.3,5.3 8.6,0 M8.4,9.3h.1 M15.5,9.3h.1"),
    CLOSE("M6,6l12,12m0,-12L6,18"),
    BACK("M15,5l-7,7 7,7"),
    ADD("M12,5v14 M5,12h14"),
    ARROW_UP("M12,20V4 M5,11l7,-7 7,7"),
    PLAY("M7,4.5 20,12 7,19.5z", true),
    PAUSE("M7,5h3.5v14H7z M13.5,5H17v14h-3.5z", true),
    VIDEO_CAMERA("M4,6h11a2,2 0,0 1,2 2v8a2,2 0,0 1,-2 2H4a2,2 0,0 1,-2 -2V8a2,2 0,0 1,2 -2z M17,10l5,-3v10l-5,-3"),
    MIC("M9,6a3,3 0,0 1,6 0v6a3,3 0,0 1,-6 0z M5.5,11.5v.5a6.5,6.5 0,0 0,13 0v-.5 M12,18.5v3 M9,21.5h6"),
    CAMERA("M4,7h3l1.6,-2.5h6.8L17,7h3a2,2 0,0 1,2 2v9a2,2 0,0 1,-2 2H4a2,2 0,0 1,-2 -2V9a2,2 0,0 1,2 -2z M15.5,13a3.5,3.5 0,1 1,-7 0a3.5,3.5 0,1 1,7 0z"),
    PHOTO("M4,4h16a2,2 0,0 1,2 2v12a2,2 0,0 1,-2 2H4a2,2 0,0 1,-2 -2V6a2,2 0,0 1,2 -2z M3,17l5,-5 4,4 4.5,-5 4.5,4.5 M9,8.5a1.2,1.2 0,1 1,-2.4 0a1.2,1.2 0,1 1,2.4 0z"),
    MOON("M20.8,15.3a8.5,8.5 0,1 1,-11.9 -11.7a7.5,7.5 0,0 0,11.9 11.7z"),
    INFO("M21,12a9,9 0,1 1,-18 0a9,9 0,0 1,18 0z M12,11v6 M12,7.3h.01"),
    CHAT("M21,10.9c0,4.1-4,7.5-9,7.5-1.12,0-2.22,-.17-3.2,-.47L4.2,20l.62,-4.13A6.8,6.8 0,0 1,3 10.9C3,6.8 7.02,3.5 12,3.5s9,3.3 9,7.4z M8,11h.03m3.98,0h.03m3.98,0h.03"),
    CALENDAR("M5,5.5h14a2,2 0,0 1,2 2v11a2,2 0,0 1,-2 2H5a2,2 0,0 1,-2 -2v-11a2,2 0,0 1,2 -2z M7,3v5m10,-5v5M3,10h18m-13,4h7m-7,3h4"),
    LAYERS("M12,3l9.5,4.7-9.5,4.7L2.5,7.7 12,3z M2.5,12.4l9.5,4.7 9.5,-4.7M2.5,17.1l9.5,4.7 9.5,-4.7"),
    GIFT("M3,8.5h18v4H3z M4.5,12.5v8h15v-8M12,8.5v12 M12,8.5H8.6A2.5,2.5 0,1 1,11,5.4L12,8.5zm0,0h3.4A2.5,2.5 0,1 0,13 5.4z"),
    CROWN("M2.2,6.7l5.4,3.9L12,3.1l4.4,7.5 5.4,-3.9-2.5,12H4.7z M5,20.2h14v1.6H5z", true),
    FLAME("M13.75,2c.7,4.1 4.2,5.5 5.5,9.3 1.35,4.05-.85,9.45-6.9,10.5C6.9,22.6 3.6,19 3.8,14.9c.12-2.5 1.4-4.6 3.3-6.1-.03,1.7.6,2.9 1.55,3.35.2-3.85 2.8-6.25 5.1-10.15z M12.1,13.3c-.5,2.1-2.7,3.15-2.7,5a2.75,2.75 0,0 0,5.5 0c0-1.6-1.55-3.45-2.8-5z", true),
    BOLT("M12,2H5.8l-3,11h7.7L9,22l11.3,-13H13l3,-7z", true),
    VIP("M12,1a11,11 0,1 0,0 22a11,11 0,1 0,0 -22z M6.8,8h3.7l-.3,7.1L15,8h3.8l-7.3,11H7.9z", true),
    INFINITY("M12,12c-2.1,-2.9-3.5,-4.3-5.5,-4.3a4.3,4.3 0,1 0,0 8.6c2,0 3.4,-1.4 5.5,-4.3s3.5,-4.3 5.5,-4.3a4.3,4.3 0,1 1,0 8.6c-2,0-3.4,-1.4-5.5,-4.3z"),
    CUBE("M12,1 21.5,6.5v11L12,23l-9.5,-5.5v-11z M19.2,7.6 12,11.7 4.8,7.6l-.9,1.6 7.2,4.1v7h1.8v-7l7.2,-4.1z", true),
    NO_ADS("M8.1,4.1a6.4,6.4 0,0 1,10.1,5.3v2.8c0,1.7.6,2.5,1.8,3.8l-1.2,1.4z M5.4,7.4l11.5,11.5H4.4V17c1.2,-1.2 1.6,-2.4 1.6,-4V9.5a6.5,6.5 0,0 1,.2,-1.6z M9,20.2h6a3,3 0,0 1,-6,0z M3.2,4.8 4.7,3.3 21,19.6l-1.5,1.5z", true),
    WATERMARK("M5,4h14a2,2 0,0 1,2 2v12a2,2 0,0 1,-2 2H5a2,2 0,0 1,-2 -2V6a2,2 0,0 1,2 -2z M7,8.5l2.1,7 2.9,-5 2.9,5 2.1,-7"),
    SHARE("M21,5a3,3 0,1 1,-6 0a3,3 0,1 1,6 0z M9,12a3,3 0,1 1,-6 0a3,3 0,1 1,6 0z M21,19a3,3 0,1 1,-6 0a3,3 0,1 1,6 0z M8.7,10.5l6.6,-4 M8.7,13.5l6.6,4"),
    ALGORITHM("M8,3h8v5H8z M3,16h6v5H3z M15,16h6v5h-6z M12,8v4 M6,16v-4h12v4"),
    TRASH("M3.5,6h17 M9,6V3.5h6V6 M5.5,6l.85,14a1,1 0,0 0,1 .9h9.3a1,1 0,0 0,1 -.9l.85,-14 M10,10v7 M14,10v7"),
    NEXT_CIRCLE("M12,1a11,11 0,1 0,0 22a11,11 0,1 0,0 -22z M7.1,11.2h7.6l-2.9,-2.8 1.1,-1.2 4.9,4.8-4.9,4.8-1.1,-1.2 2.9,-2.8H7.1z", true),
    TICKET("M4,6h16a2,2 0,0 1,2 2v2a2,2 0,0 0,0 4v2a2,2 0,0 1,-2 2H4a2,2 0,0 1,-2 -2v-2a2,2 0,0 0,0 -4V8a2,2 0,0 1,2 -2z M9,10h6m-6,4h4"),
    EXCHANGE("M3,9a3,3 0,0 1,3 -3h14m-4,-4l4,4-4,4 M21,15a3,3 0,0 1,-3 3H4m4,-4l-4,4 4,4"),
    PROJECT_NOTE("M6,3h13v18H6z M3.5,6H8 M3.5,10H8 M3.5,14H8 M3.5,18H8 M11,8h5 M11,12h4"),
    PIN("M8,3h8l-1,6 3,3v2H6v-2l3,-3z M12,14v7"),
    PENCIL("M4,16.5 15.5,5l3.5,3.5L7.5,20 3,21z M14,6.5l3.5,3.5"),
    ARCHIVE("M3,4h18v4H3z M5,8v12h14V8 M10,12h4"),
    RESTORE("M3,9h7 M3,9V3 M4,8a8,8 0,1 1,-.2 8"),
    RECORDS("M9,4H6a2,2 0,0 0,-2 2v14a2,2 0,0 0,2 2h12a2,2 0,0 0,2 -2V6a2,2 0,0 0,-2 -2h-3 M10,2h4a1,1 0,0 1,1 1v2a1,1 0,0 1,-1 1h-4a1,1 0,0 1,-1 -1V3a1,1 0,0 1,1 -1z M8,11h8m-8,4h6"),
    COPY("M8,5H6a2,2 0,0 0,-2 2v11a2,2 0,0 0,2 2h8 M10,3h8a2,2 0,0 1,2 2v10a2,2 0,0 1,-2 2h-8a2,2 0,0 1,-2 -2V5a2,2 0,0 1,2 -2z"),
    DOCUMENT("M6,2h8l5,5v13a2,2 0,0 1,-2 2H6a2,2 0,0 1,-2 -2V4a2,2 0,0 1,2 -2z M14,2v5h5 M8,12h7m-7,4h5"),
    SHIELD("M12,2c2.6,2 5.4,2.65 8.4,3v6.5c0,5.5-3.1,8.6-8.4,10.5-5.3,-1.9-8.4,-5-8.4,-10.5V5c3,-.35 5.8,-1 8.4,-3z M8.5,12l2.6,2.5 4.7,-5"),
    CHEVRON("M9,5l7,7-7,7"),
    CHEVRON_DOWN("M5,9l7,7 7,-7"),
    CHECK("M4,12l5,5L20,6");

    fun drawable(color: Int, size: Int): Drawable = object : Drawable() {
        private val path = PathParser.createPathFromPathData(pathData).apply {
            if (filled) fillType = android.graphics.Path.FillType.EVEN_ODD
        }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = if (filled) Paint.Style.FILL else Paint.Style.STROKE
            strokeWidth = 1.7f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        override fun draw(canvas: Canvas) {
            val save = canvas.save()
            canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
            canvas.scale(bounds.width() / 24f, bounds.height() / 24f)
            canvas.drawPath(path, paint)
            canvas.restoreToCount(save)
        }

        override fun getIntrinsicWidth() = size
        override fun getIntrinsicHeight() = size
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
        @Deprecated("Deprecated in Android")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}
