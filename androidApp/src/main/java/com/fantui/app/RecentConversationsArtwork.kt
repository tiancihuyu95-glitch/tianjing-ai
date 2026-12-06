package com.fantui.app

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Picture
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.cos
import kotlin.math.sin

internal object RecentConversationsArtwork {
    val banner by lazy { record(424, 170) { drawBanner() } }
    fun darkBanner(surface: Int) = record(424, 170) { drawBanner(surface) }
    val emptyState by lazy { record(260, 187) { drawEmptyState() } }
    val search by lazy {
        record(24, 24) {
            strokeOval(4f, 4f, 17f, 17f, 0xff7489ac, 1.55f)
            stroke(path { moveTo(15.4f, 15.4f); lineTo(20f, 20f) }, 0xff7489ac, 1.55f)
        }
    }
    val sun by lazy {
        record(32, 32) {
            oval(3f, 3f, 29f, 29f, glow(16f, 16f, 13f, 0x554a92ff, 0x004a92ff))
            oval(10.5f, 10.5f, 21.5f, 21.5f, gradient(11f, 11f, 22f, 22f, 0xff62c4ff, 0xff1670ff))
            for (index in 0 until 8) {
                val angle = (index * Math.PI / 4).toFloat()
                val dx = cos(angle)
                val dy = sin(angle)
                stroke(path {
                    moveTo(16f + 8f * dx, 16f + 8f * dy)
                    lineTo(16f + 9.6f * dx, 16f + 9.6f * dy)
                }, 0xff2d83ff, 1.15f)
            }
        }
    }
    val moon by lazy {
        record(32, 32) {
            oval(2f, 2f, 30f, 30f, glow(16f, 16f, 14f, 0x66598bff, 0x00598bff))
            fill(path {
                moveTo(18.5f, 6f)
                cubicTo(9.5f, 3f, 4.2f, 11.3f, 7.1f, 19.1f)
                cubicTo(10.3f, 27.5f, 20.9f, 28f, 25.1f, 20.7f)
                cubicTo(15.8f, 23f, 11.6f, 11.1f, 18.5f, 6f)
                close()
            }, gradient(8f, 6f, 24f, 25f, 0xffe0eeff, 0xff79afff))
            star(22f, 10f, 3.3f, 0xffb9ddff)
        }
    }
    val add by lazy {
        record(18, 18) {
            stroke(path {
                moveTo(3f, 9f)
                lineTo(15f, 9f)
                moveTo(9f, 3f)
                lineTo(9f, 15f)
            }, 0xfff1f7ff, 1.5f)
        }
    }

    val buttonShadow by lazy {
        record(171, 49) {
            canvas.save()
            canvas.translate(85.5f, 23f)
            canvas.scale(1f, 0.27f)
            oval(-85f, -85f, 85f, 85f, glow(0f, 0f, 85f, 0x75226aff, 0x43226aff, 0x00226aff))
            canvas.restore()
        }
    }

    fun pageBackground(height: Int): Picture = record(455, height) {
        val bottom = height.toFloat()
        val waveTop = bottom - 176f
        val base = gradient(0f, 0f, 165f, bottom, 0xffd9e7fc, 0xffe7eefc, 0xfff1f5fd)
        rect(0f, 0f, 455f, bottom, base)
        oval(-260f, -355f, 450f, 355f, glow(95f, 0f, 355f,
            0x986eb0fb, 0x006eb0fb))
        oval(73f, -195f, 523f, 255f, glow(298f, 30f, 225f,
            0x9affffff, 0x00ffffff))
        oval(65f, bottom - 570f, 665f, bottom + 30f, glow(365f, bottom - 270f, 300f,
            0x5cdee7fd, 0x00dee7fd))
        fill(path {
            moveTo(0f, 52f)
            cubicTo(85f, 76f, 129f, 2f, 220f, 6f)
            cubicTo(144f, 8f, 97f, 83f, 0f, 70f)
            close()
        }, gradient(0f, 5f, 0f, 78f, 0x05ffffff, 0x49ffffff, 0x11ffffff))

        canvas.save()
        // Compress the waves toward the bottom edge and keep their original curves.
        canvas.translate(0f, bottom)
        canvas.scale(1f, 0.42f)
        canvas.translate(0f, -bottom)
        val farWave = path {
            moveTo(0f, waveTop + 2f)
            cubicTo(107f, waveTop - 8f, 147f, waveTop + 77f, 254f, waveTop + 63f)
            cubicTo(334f, waveTop + 51f, 382f, waveTop - 3f, 455f, waveTop + 14f)
            lineTo(455f, bottom)
            lineTo(0f, bottom)
            close()
        }
        fill(farWave, gradient(48f, waveTop, 48f, bottom,
            0x61d4e2fa, 0x59dbe7fb, 0x00e9f1ff))
        stroke(path {
            moveTo(0f, waveTop + 2f)
            cubicTo(107f, waveTop - 8f, 147f, waveTop + 77f, 254f, waveTop + 63f)
            cubicTo(334f, waveTop + 51f, 382f, waveTop - 3f, 455f, waveTop + 14f)
        }, 0x44ffffff, 1.6f)
        fill(path {
            moveTo(0f, waveTop + 58f)
            cubicTo(130f, waveTop - 30f, 178f, waveTop + 71f, 288f, waveTop + 83f)
            cubicTo(370f, waveTop + 94f, 419f, waveTop + 81f, 455f, waveTop + 55f)
            lineTo(455f, bottom)
            lineTo(0f, bottom)
            close()
        }, gradient(5f, waveTop + 36f, 55f, bottom - 6f,
            0x64aec9f5, 0x47bdd3f3, 0x00d4e3fa))
        stroke(path {
            moveTo(0f, waveTop + 58f)
            cubicTo(130f, waveTop - 30f, 178f, waveTop + 71f, 288f, waveTop + 83f)
            cubicTo(370f, waveTop + 94f, 419f, waveTop + 81f, 455f, waveTop + 55f)
        }, 0x4affffff, 1.5f)
        fill(path {
            moveTo(0f, waveTop + 97f)
            cubicTo(69f, waveTop + 77f, 108f, waveTop + 27f, 180f, waveTop + 53f)
            cubicTo(272f, waveTop + 116f, 360f, waveTop + 114f, 455f, waveTop + 66f)
            lineTo(455f, bottom)
            lineTo(0f, bottom)
            close()
        }, gradient(355f, waveTop + 56f, 351f, bottom, 0x53b6ccf1, 0x00d8e7fc))
        canvas.restore()
    }

    private fun Art.drawBanner(darkSurface: Int? = null) {
        val mask = path { addRoundRect(0f, 0f, 424f, 170f, 11f, 11f, Path.Direction.CW) }
        canvas.clipPath(mask)
        if (darkSurface != null) {
            canvas.drawColor(darkSurface)
            strokeRound(0.5f, 0.5f, 423.5f, 169.5f, 10.5f, 0x33ffffff, 1f)
        } else {
            fill(mask, gradient(0f, 0f, 404f, 161f, 0xffe9f1ff, 0xffa9d7ff, 0xff3185f4))
            oval(-75f, -56f, 271f, 215f, glow(64f, 33f, 200f, 0xbaffffff, 0x00ffffff))
            oval(163f, -32f, 437f, 219f, glow(300f, 90f, 140f, 0xa1a9e7ff, 0x00a9e7ff))
            fill(path {
                moveTo(0f, 112f)
                cubicTo(94f, 139f, 169f, 172f, 251f, 155f)
                cubicTo(326f, 143f, 383f, 101f, 424f, 97f)
                lineTo(424f, 170f)
                lineTo(0f, 170f)
                close()
            }, gradient(44f, 65f, 365f, 173f, 0xff95b7ff, 0xcbb2d0fb, 0xff296ef5))
            stroke(path {
                moveTo(0f, 112f)
                cubicTo(94f, 139f, 169f, 172f, 251f, 155f)
                cubicTo(326f, 143f, 383f, 101f, 424f, 97f)
            }, 0xbaf8ffff, 1.7f)
        }

        drawRobot()

        stroke(path {
            moveTo(70f, 112f)
            cubicTo(98f, 105f, 124f, 105f, 157f, 109f)
            lineTo(134f, 116f)
        }, 0xff4a79ff, 1.65f)
    }

    private fun Art.drawRobot() {
        oval(257f, 9f, 433f, 164f, glow(345f, 78f, 85f, 0x99eaffff, 0x00eaffff))
        oval(291f, 108f, 406f, 153f, glow(349f, 132f, 52f, 0x95518bf0, 0x00518bf0))

        canvas.save()
        canvas.rotate(29f, 254f, 80f)
        round(236f, 61f, 272f, 98f, 7f, gradient(236f, 61f, 272f, 100f,
            0xb0effaff, 0xcd90bbf6, 0x9e649cff))
        strokeRound(236f, 61f, 272f, 98f, 7f, 0x9ee0fbff, 1f)
        text("AI", 254f, 88f, 20f, 0xffd9ffff)
        canvas.restore()

        val orbit = path {
            moveTo(276f, 113f)
            cubicTo(253f, 97f, 302f, 76f, 345f, 68f)
            cubicTo(387f, 57f, 426f, 59f, 411f, 77f)
            cubicTo(401f, 95f, 354f, 119f, 306f, 125f)
            cubicTo(286f, 127f, 273f, 122f, 276f, 113f)
        }
        stroke(orbit, 0x6ca7e5ff, 6f)
        stroke(orbit, 0xc6e6fdff, 1.1f)

        round(333f, 91f, 357f, 113f, 8f, gradient(337f, 92f, 355f, 115f,
            0xff557fca, 0xfff0f9ff, 0xff7daef7))
        val torso = path {
            moveTo(310f, 135f)
            cubicTo(309f, 121f, 319f, 109f, 331f, 105f)
            cubicTo(342f, 99f, 355f, 101f, 368f, 106f)
            cubicTo(383f, 111f, 392f, 122f, 390f, 134f)
            cubicTo(369f, 151f, 324f, 150f, 310f, 135f)
            close()
        }
        fill(torso, gradient(343f, 104f, 355f, 150f, 0xffdcecff, 0xff9bc8ff, 0xcadcf8ff))
        stroke(torso, 0x9ff4ffff, 1.1f)
        round(326f, 111f, 370f, 140f, 12f, gradient(333f, 110f, 369f, 146f,
            0xffa7cbff, 0xff5698ed, 0x73bbdeff))
        oval(326f, 105f, 372f, 150f, glow(349f, 128f, 23f, 0x9bb7fcff, 0x00b7fcff))
        stroke(path { moveTo(342f, 119f); quadTo(349f, 114f, 354f, 120f) }, 0xff9eeeff, 1.4f)

        oval(296f, 42f, 317f, 77f, gradient(298f, 44f, 312f, 73f, 0xffeafaff, 0xff5a9fff, 0xff2e67c3))
        val helmet = path {
            moveTo(302f, 63f)
            cubicTo(301f, 31f, 322f, 15f, 347f, 15f)
            cubicTo(374f, 14f, 394f, 32f, 394f, 59f)
            cubicTo(395f, 84f, 381f, 97f, 353f, 97f)
            cubicTo(323f, 98f, 302f, 84f, 302f, 63f)
            close()
        }
        fill(helmet, gradient(325f, 14f, 371f, 104f, 0xfffaffff, 0xffcedfff, 0xff7faff4, 0xffd9ebff))
        canvas.save()
        canvas.clipPath(helmet)
        oval(285f, 7f, 381f, 64f, glow(333f, 21f, 51f, 0xdfffffff, 0x00ffffff))
        oval(352f, 31f, 428f, 109f, glow(392f, 70f, 40f, 0x7e307bf7, 0x00307bf7))
        canvas.restore()
        stroke(helmet, 0xaaf4ffff, 1.05f)

        round(309f, 31f, 371f, 83f, 19f, gradient(313f, 34f, 367f, 83f,
            0xff759ad9, 0xffe9f5ff, 0xff80aef9))
        round(312f, 33f, 368f, 79f, 17f, gradient(317f, 34f, 362f, 82f,
            0xff152955, 0xff101d42, 0xff071732))
        oval(310f, 35f, 369f, 72f, glow(339f, 54f, 27f, 0xbe133f91, 0x00133f91))
        stroke(path { moveTo(320f, 43f); quadTo(337f, 34f, 355f, 39f) }, 0x7ea5ddff, 1.7f)
        drawEye(325f, 58f)
        drawEye(348f, 58f)

        oval(375f, 42f, 398f, 77f, gradient(378f, 42f, 397f, 74f,
            0xffe2f8ff, 0xff76adff, 0xff2f76e8))
        oval(381f, 46f, 397f, 74f, gradient(380f, 47f, 397f, 72f,
            0xff1a4b9e, 0xff123a97, 0xff448df4))
        strokeOval(384f, 48f, 394f, 72f, 0xff63e2ff, 1.9f)
        strokeOval(385f, 49f, 393f, 71f, 0xa9bffbff, 0.7f)
        stroke(path { moveTo(333f, 24f); quadTo(344f, 19f, 358f, 23f) }, 0xaaffffff, 2.2f)

        val lightRibbon = path {
            moveTo(277f, 129f)
            cubicTo(296f, 131f, 339f, 120f, 377f, 107f)
            cubicTo(401f, 99f, 414f, 90f, 419f, 80f)
            cubicTo(415f, 104f, 365f, 130f, 307f, 139f)
            cubicTo(289f, 142f, 281f, 137f, 277f, 129f)
            close()
        }
        fill(lightRibbon, gradient(285f, 135f, 421f, 88f, 0x45a9ceff, 0xbff3ffff, 0x26faffff))
        stroke(path {
            moveTo(276f, 113f)
            cubicTo(271f, 124f, 298f, 128f, 330f, 117f)
            cubicTo(377f, 104f, 408f, 88f, 413f, 74f)
        }, 0xc6e5ffff, 1.25f)
        star(386f, 120f, 8f, 0xe9f3ffff)
        star(268f, 43f, 4f, 0x9f83c2ff)
    }

    private fun Art.drawEye(x: Float, y: Float) {
        oval(x - 12f, y - 13f, x + 12f, y + 11f, glow(x, y - 2f, 12f, 0xcc0abfff, 0x000abfff))
        val eye = path {
            moveTo(x - 6f, y + 1f)
            cubicTo(x - 4f, y - 8f, x + 4f, y - 8f, x + 6f, y + 1f)
        }
        stroke(eye, 0xff18bfff, 4.2f)
        stroke(eye, 0xff95f9ff, 1.55f)
    }

    private fun Art.drawEmptyState() {
        oval(21f, 0f, 239f, 187f, glow(127f, 97f, 102f, 0xadc0d8fb, 0x00c0d8fb))
        oval(28f, 5f, 237f, 180f, glow(130f, 48f, 120f, 0x68a4c7fb, 0x00a4c7fb))
        stroke(path {
            moveTo(57f, 36f)
            cubicTo(99f, -9f, 184f, -10f, 217f, 48f)
        }, gradient(61f, 26f, 208f, 16f, 0x00ffffff, 0xc8ffffff, 0x64ffffff), 3.1f)

        canvas.save()
        canvas.rotate(-14f, 130f, 131f)
        val ring = RectF(11f, 109f, 249f, 153f)
        arc(ring, 180f, 180f, gradient(12f, 124f, 247f, 124f,
            0x50b2caf7, 0xa9f8ffff, 0x87a3bcf9), 2.5f)
        canvas.restore()

        canvas.save()
        canvas.rotate(7f, 148f, 106f)
        drawBubble(97f, 57f, 112f, 85f, 0xff7aa8ef)
        canvas.restore()
        canvas.save()
        canvas.rotate(4f, 117f, 120f)
        drawBubble(63f, 78f, 105f, 79f, 0xffa3c6f8)
        for (index in 0..2) {
            val x = 89f + index * 22.5f
            oval(x - 6.7f, 115f, x + 6.7f, 128.4f, glow(x - 2.5f, 117f, 10.5f,
                0xffe2f5ff, 0xff7fb6f8, 0xff4f8ce8))
        }
        canvas.restore()

        canvas.save()
        canvas.rotate(-14f, 130f, 131f)
        arc(ring, 0f, 180f, gradient(11f, 152f, 249f, 116f,
            0xb78aaafa, 0xc9ffffff, 0x28bfd7ff, 0x82a6c7fa), 3.5f)
        arc(ring, 29f, 108f, gradient(29f, 150f, 234f, 139f,
            0x26d5e6ff, 0xefffffff, 0x26ebf5ff), 1.25f)
        canvas.restore()

        star(20f, 81f, 7f, 0xff75a8fb)
        star(217f, 62f, 6f, 0xff92b5ff)
        star(214f, 97f, 7f, 0xfff8ffff)
        star(37f, 144f, 5f, 0xd9ffffff)
        star(189f, 149f, 5f, 0xb9ffffff)
    }

    private fun Art.drawBubble(x: Float, y: Float, w: Float, h: Float, blue: Long) {
        oval(x + 3f, y + 7f, x + w + 26f, y + h + 26f,
            glow(x + w * 0.65f, y + h * 0.59f, 63f, 0x5583b5ef, 0x0083b5ef))
        val bubble = path {
            moveTo(x + 18f, y)
            lineTo(x + w - 20f, y)
            quadTo(x + w, y, x + w, y + 20f)
            lineTo(x + w, y + h - 17f)
            quadTo(x + w, y + h, x + w - 17f, y + h)
            lineTo(x + w - 19f, y + h)
            lineTo(x + w - 18f, y + h + 15f)
            lineTo(x + w - 39f, y + h)
            lineTo(x + 18f, y + h)
            quadTo(x, y + h, x, y + h - 19f)
            lineTo(x, y + 19f)
            quadTo(x, y, x + 18f, y)
            close()
        }
        canvas.save()
        canvas.translate(5f, 3f)
        fill(bubble, gradient(x, y, x + w, y + h, 0x308dc2ff, 0x9d78a1e7, 0x69c5ddfe))
        stroke(bubble, 0x78d4e6ff, 1.6f)
        canvas.restore()
        fill(bubble, gradient(x + 9f, y, x + w * 0.77f, y + h * 0.93f,
            0xf2eef8ff, blue, 0xecdaedff))
        canvas.save()
        canvas.clipPath(bubble)
        oval(x - 32f, y - 37f, x + 80f, y + 75f,
            glow(x + 24f, y + 19f, 56f, 0xccffffff, 0x00ffffff))
        oval(x - 23f, y + h - 25f, x + 87f, y + h + 65f,
            glow(x + 17f, y + h, 61f, 0x94f0faff, 0x00f0faff))
        canvas.restore()
        stroke(bubble, gradient(x, y, x + w, y + h, 0xfbffffff, 0x58f3f9ff, 0xdef5ffff), 1.55f)
        stroke(path {
            moveTo(x + 6f, y + h - 17f)
            lineTo(x + 6f, y + 20f)
            quadTo(x + 6f, y + 5f, x + 21f, y + 5f)
            lineTo(x + w - 22f, y + 5f)
        }, 0xaff4fbff, 1.75f)
    }

    private fun record(width: Int, height: Int, draw: Art.() -> Unit) = Picture().apply {
        Art(beginRecording(width, height)).draw()
        endRecording()
    }

    private fun path(draw: Path.() -> Unit) = Path().apply(draw)

    private fun gradient(x1: Float, y1: Float, x2: Float, y2: Float, vararg colors: Long) =
        LinearGradient(x1, y1, x2, y2, colors.map(Long::toInt).toIntArray(), null, Shader.TileMode.CLAMP)

    private fun glow(x: Float, y: Float, radius: Float, vararg colors: Long) =
        RadialGradient(x, y, radius, colors.map(Long::toInt).toIntArray(), null, Shader.TileMode.CLAMP)

    private class Art(val canvas: Canvas) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        private fun fillPaint(shader: Shader) = paint.apply {
            color = Color.WHITE
            this.shader = shader
            style = Paint.Style.FILL
        }

        private fun solidPaint(color: Long, width: Float = 0f) = paint.apply {
            shader = null
            this.color = color.toInt()
            style = if (width > 0f) Paint.Style.STROKE else Paint.Style.FILL
            strokeWidth = width
        }

        private fun strokePaint(shader: Shader, width: Float) = fillPaint(shader).apply {
            style = Paint.Style.STROKE
            strokeWidth = width
        }

        fun fill(path: Path, shader: Shader) = canvas.drawPath(path, fillPaint(shader))
        fun stroke(path: Path, color: Long, width: Float) = canvas.drawPath(path, solidPaint(color, width))
        fun stroke(path: Path, shader: Shader, width: Float) = canvas.drawPath(path, strokePaint(shader, width))
        fun rect(l: Float, t: Float, r: Float, b: Float, shader: Shader) =
            canvas.drawRect(l, t, r, b, fillPaint(shader))
        fun oval(l: Float, t: Float, r: Float, b: Float, shader: Shader) =
            canvas.drawOval(l, t, r, b, fillPaint(shader))
        fun round(l: Float, t: Float, r: Float, b: Float, radius: Float, shader: Shader) =
            canvas.drawRoundRect(l, t, r, b, radius, radius, fillPaint(shader))
        fun strokeRound(l: Float, t: Float, r: Float, b: Float, radius: Float, color: Long, width: Float) =
            canvas.drawRoundRect(l, t, r, b, radius, radius, solidPaint(color, width))
        fun strokeOval(l: Float, t: Float, r: Float, b: Float, color: Long, width: Float) =
            canvas.drawOval(l, t, r, b, solidPaint(color, width))
        fun arc(bounds: RectF, start: Float, sweep: Float, shader: Shader, width: Float) =
            canvas.drawArc(bounds, start, sweep, false, strokePaint(shader, width))

        fun star(x: Float, y: Float, radius: Float, color: Long) {
            canvas.drawPath(path {
                moveTo(x, y - radius)
                quadTo(x + radius * 0.12f, y - radius * 0.12f, x + radius * 0.8f, y)
                quadTo(x + radius * 0.12f, y + radius * 0.12f, x, y + radius)
                quadTo(x - radius * 0.12f, y + radius * 0.12f, x - radius * 0.8f, y)
                quadTo(x - radius * 0.12f, y - radius * 0.12f, x, y - radius)
                close()
            }, solidPaint(color))
        }

        fun text(value: String, x: Float, y: Float, size: Float, color: Long) {
            val textPaint = solidPaint(color).apply {
                textSize = size
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create("sans-serif-medium", Typeface.ITALIC)
            }
            canvas.drawText(value, x, y, textPaint)
        }
    }
}
