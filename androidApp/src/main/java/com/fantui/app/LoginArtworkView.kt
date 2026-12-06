package com.fantui.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val LOGIN_DETAIL_TEXT_SP = 12f
internal const val LOGIN_DETAIL_WEIGHT = 460

internal class LoginArtworkView(context: Context, private val ink: Int, muted: Int, private val accent: Int) : View(context) {
    private val title = context.getString(R.string.login_brand_english)
    private val subtitle = context.getString(R.string.login_tagline)
    private val density = resources.displayMetrics.density
    private val logo = ContextCompat.getDrawable(context, R.drawable.ic_launcher_art)?.mutate()
    private val logoBounds = RectF()
    private val logoClip = Path()
    private val logoParticlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val logoParticles = List(26) { index ->
        val angle = index * 2.399963
        LogoParticle(
            x = cos(angle).toFloat(),
            y = sin(angle).toFloat(),
            startRadius = .10f + .03f * (index % 4),
            travel = .24f + .062f * (index % 5),
            size = 1.15f + .37f * (index % 4),
            color = when (index % 4) {
                0 -> accent
                1 -> 0xff35a9e8.toInt()
                2 -> 0xff7777f1.toInt()
                else -> 0xff9a79eb.toInt()
            },
        )
    }
    private val droplet = Path()
    private val dropPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val letterAdvances = FloatArray(title.length)
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink
        textAlign = Paint.Align.CENTER
        typeface = AppTypography.face(context, 700)
        style = Paint.Style.FILL_AND_STROKE
        strokeWidth = .65f * density
        strokeJoin = Paint.Join.ROUND
    }
    private val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = muted
        textAlign = Paint.Align.CENTER
        typeface = AppTypography.face(context, LOGIN_DETAIL_WEIGHT)
    }
    private var emblemCenter = 0f
    private var dropStartY = 0f
    private var subtitleOffset = 0f
    private var titleBaseline = 0f
    private var subtitleBaseline = 0f
    private var titleWidth = 0f
    private val letterGaps = (title.count { !it.isWhitespace() } - 1).coerceAtLeast(0)
    private val letterIntervalMs = (875L / letterGaps.coerceAtLeast(1)).coerceIn(130L, 175L)
    private val titleSettlesAtMs = FIRST_DROP_MS + letterGaps * letterIntervalMs + LETTER_DURATION_MS
    val actionsRevealAtMs = titleSettlesAtMs + SUBTITLE_DURATION_MS + 10L

    var playhead = 0f
        set(value) {
            field = value
            invalidate()
        }

    init {
        contentDescription = "$title. $subtitle"
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val compact = h < 490 * density
        val centerX = w / 2f
        val iconSize = minOf((if (compact) 88 else 132) * density, w * 0.36f, h * 0.29f)
        emblemCenter = h * if (compact) 0.23f else 0.30f
        dropStartY = h * if (compact) 0.46f else 0.54f
        subtitleOffset = (if (compact) 32f else 49f) * density

        val left = centerX - iconSize / 2f
        val top = emblemCenter - iconSize / 2f
        logoBounds.set(left, top, left + iconSize, top + iconSize)
        logo?.setBounds(left.roundToInt(), top.roundToInt(), (left + iconSize).roundToInt(), (top + iconSize).roundToInt())

        titlePaint.textSize = minOf(sp(if (compact) 40f else 62f), w * 0.175f, h * 0.14f)
        subtitlePaint.textSize = sp(LOGIN_DETAIL_TEXT_SP)
        titlePaint.getTextWidths(title, letterAdvances)
        titleWidth = letterAdvances.sum()
        val maxTitleWidth = w * .84f
        if (titleWidth > maxTitleWidth) {
            titlePaint.textSize *= maxTitleWidth / titleWidth
            titlePaint.getTextWidths(title, letterAdvances)
            titleWidth = letterAdvances.sum()
        }
        titleBaseline = titlePaint.fontMetrics.let { -(it.ascent + it.descent) / 2f }
        subtitleBaseline = subtitlePaint.fontMetrics.let { -(it.ascent + it.descent) / 2f }
    }

    override fun onDraw(canvas: Canvas) {
        val centerX = width / 2f
        drawLogo(canvas)

        val titleLeft = centerX - titleWidth / 2f
        val dropStartX = titleLeft + letterAdvances.first() / 2f
        var glyphLeft = titleLeft
        var animatedIndex = 0
        for (index in title.indices) {
            val advance = letterAdvances[index]
            val glyphCenter = glyphLeft + advance / 2f
            glyphLeft += advance
            if (title[index].isWhitespace()) continue

            val phase = (playhead - FIRST_DROP_MS - animatedIndex * letterIntervalMs) / LETTER_DURATION_MS
            if (phase <= 0f) break
            animatedIndex++
            val travel = loginEase(phase / .60f)
            val glyph = loginEase((phase - .57f) / .43f)
            val x = dropStartX + (glyphCenter - dropStartX) * travel
            val y = dropStartY + (emblemCenter - dropStartY) * travel

            if (glyph < 1f) drawDrop(canvas, x, y, phase, glyph)
            if (glyph > 0f) {
                val save = canvas.save()
                canvas.scale(.72f + .28f * glyph, .90f + .10f * glyph, x, y)
                titlePaint.alpha = (glyph * 255).roundToInt()
                canvas.drawText(title, index, index + 1, x, y + titleBaseline, titlePaint)
                canvas.restoreToCount(save)
            }
        }

        val subtitleReveal = loginEase((playhead - titleSettlesAtMs) / SUBTITLE_DURATION_MS)
        if (subtitleReveal > 0f) {
            subtitlePaint.alpha = (255 * subtitleReveal).roundToInt()
            val subtitleCenter = emblemCenter + subtitleOffset + 7f * density * (1f - subtitleReveal)
            canvas.drawText(subtitle, centerX, subtitleCenter + subtitleBaseline, subtitlePaint)
        }
    }

    private fun drawLogo(canvas: Canvas) {
        val artwork = logo ?: return
        val elapsed = playhead - LOGO_HOLD_MS
        val scatter = ((elapsed - LOGO_ROUND_MS - LOGO_SHRINK_MS) / LOGO_SCATTER_MS).coerceIn(0f, 1f)
        if (scatter >= 1f) return
        val shrink = loginEase((elapsed - LOGO_ROUND_MS) / LOGO_SHRINK_MS)
        val roundness = loginEase(elapsed / LOGO_ROUND_MS)
        val remaining = 1f - loginEase(scatter / .68f)
        if (remaining > 0f) {
            val radius = logoBounds.width() * (.248f + .252f * roundness)
            logoClip.rewind()
            logoClip.addRoundRect(logoBounds, radius, radius, Path.Direction.CW)

            val scale = (1f - .16f * roundness) * (1f - .48f * shrink) * (.58f + .42f * remaining)
            val save = canvas.save()
            canvas.scale(scale, scale, logoBounds.centerX(), logoBounds.centerY())
            canvas.clipPath(logoClip)
            artwork.alpha = (255 * remaining).roundToInt()
            artwork.draw(canvas)
            canvas.restoreToCount(save)
        }
        if (scatter > 0f) drawLogoParticles(canvas, scatter)
    }

    private fun drawLogoParticles(canvas: Canvas, progress: Float) {
        val opacity = loginEase(progress / .18f) * (1f - loginEase((progress - .26f) / .74f))
        val spread = 1f - (1f - progress) * (1f - progress)
        val centerX = logoBounds.centerX()
        val centerY = logoBounds.centerY() - density * 9f * progress
        for (particle in logoParticles) {
            val distance = logoBounds.width() * (particle.startRadius + particle.travel * spread)
            logoParticlePaint.color = ColorUtils.setAlphaComponent(particle.color, (225 * opacity).roundToInt())
            canvas.drawCircle(centerX + particle.x * distance, centerY + particle.y * distance,
                particle.size * density * (1f - .46f * progress), logoParticlePaint)
        }
    }

    private fun drawDrop(canvas: Canvas, x: Float, y: Float, phase: Float, glyph: Float) {
        val radius = density * (6.6f + 6f * glyph)
        droplet.rewind()
        droplet.moveTo(x, y - 1.62f * radius)
        droplet.cubicTo(x + .46f * radius, y - .72f * radius, x + radius, y - .30f * radius, x + radius, y + .18f * radius)
        droplet.cubicTo(x + radius, y + 1.47f * radius, x - radius, y + 1.47f * radius, x - radius, y + .18f * radius)
        droplet.cubicTo(x - radius, y - .30f * radius, x - .46f * radius, y - .72f * radius, x, y - 1.62f * radius)
        droplet.close()
        val opacity = loginEase(phase / .13f) * (1f - glyph)
        dropPaint.color = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(accent, ink, glyph), (215f * opacity).roundToInt())
        canvas.drawPath(droplet, dropPaint)
    }

    private fun sp(value: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

    private data class LogoParticle(
        val x: Float,
        val y: Float,
        val startRadius: Float,
        val travel: Float,
        val size: Float,
        val color: Int,
    )

    private companion object {
        const val LOGO_HOLD_MS = 600L
        const val LOGO_ROUND_MS = 190L
        const val LOGO_SHRINK_MS = 170L
        const val LOGO_SCATTER_MS = 310L
        const val FIRST_DROP_MS = LOGO_HOLD_MS + LOGO_ROUND_MS + LOGO_SHRINK_MS + LOGO_SCATTER_MS + 30L
        const val LETTER_DURATION_MS = 390L
        const val SUBTITLE_DURATION_MS = 225L
    }
}

internal fun loginEase(value: Float): Float {
    val t = value.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

internal class LoginBackdrop(private val dark: Boolean) : Drawable() {
    private val wash = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fineLines = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = if (dark) 0x185e7194 else 0x224c79c7
    }
    private val paths = Path()

    override fun onBoundsChange(bounds: Rect) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return
        wash.shader = LinearGradient(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(),
            if (dark) intArrayOf(0xff202335.toInt(), 0xff15171f.toInt(), 0xff1a2231.toInt())
            else intArrayOf(0xffe5edfc.toInt(), 0xfffbfcff.toInt(), 0xffe8effc.toInt()),
            null, Shader.TileMode.CLAMP)
        fineLines.strokeWidth = (w / 530f).coerceAtLeast(1f)
        paths.rewind()
        val size = minOf(w, h)
        // Let the outer contours continue through both edges of the viewport.
        for (index in 0..16) {
            val t = index / 16f
            val cx = w * (.39f + .13f * t)
            val cy = h * .53f + size * (.055f * sin(t * Math.PI).toFloat() - .035f * t)
            paths.addCircle(cx, cy, w * (.085f + .55f * t), Path.Direction.CW)
        }
        for (index in 0..14) {
            val shift = index * h * .028f
            paths.moveTo(-w * .13f, h * .014f + shift)
            paths.cubicTo(w * .46f, -h * .044f + shift, w * .72f, h * .205f + shift, w * 1.07f, -h * .13f + shift)
            paths.moveTo(-w * .08f, h * .71f + shift)
            paths.cubicTo(w * .29f, h * .82f + shift, w * .68f, h * .55f + shift, w * 1.09f, h * .70f + shift)
        }
    }

    override fun draw(canvas: Canvas) {
        canvas.drawRect(bounds, wash)
        val save = canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.drawPath(paths, fineLines)
        canvas.restoreToCount(save)
    }

    override fun setAlpha(alpha: Int) { wash.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { wash.colorFilter = colorFilter; invalidateSelf() }
    @Deprecated("Legacy drawable opacity")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
