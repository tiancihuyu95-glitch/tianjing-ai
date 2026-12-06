package com.fantui.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.view.View
import android.view.ViewTreeObserver
import androidx.annotation.RequiresApi
import kotlin.math.ceil

/** A bottom-edge blur whose radius changes continuously with distance from the edge. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class ProgressiveBottomBlur(context: Context, private val backdrop: View) : View(context) {
    private val density = resources.displayMetrics.density
    private val maxRadius = 25.5f * density
    private val prefilterRadius = 3.1f * density
    private val paddingAbove = ceil(maxRadius + 3 * prefilterRadius).toInt()
    private val horizontal = RuntimeShader(BLUR_SHADER)
    private val vertical = RuntimeShader(BLUR_SHADER)
    private val filteredPage = RenderNode("Bottom edge source")
    private val paddedLayer = RenderNode("Bottom edge padding").apply { setUseCompositingLayer(true, null) }
    private val viewPosition = IntArray(2)
    private val pagePosition = IntArray(2)
    private val redraw = BackdropFramePacer(this, ::invalidate)
    private val scrollListener = ViewTreeObserver.OnScrollChangedListener { redraw.request() }
    private var sampleWidth = 0
    private var sampleHeight = 0
    private var sampleScaleX = 1f
    private var sampleScaleY = 1f

    var halfResolution = false
        set(value) {
            if (field == value) return
            field = value
            updateFilter(width, height)
            invalidate()
        }

    var strength = 1f
        set(value) {
            if (field == value) return
            field = value
            updateFilter(width, height)
            invalidate()
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable = false
        isFocusable = false
    }

    fun setBackdropInterval(milliseconds: Long) = redraw.setInterval(milliseconds)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnScrollChangedListener(scrollListener)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnScrollChangedListener(scrollListener)
        redraw.cancel()
        filteredPage.discardDisplayList()
        paddedLayer.discardDisplayList()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateFilter(w, h)
    }

    private fun updateFilter(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val captureHeight = h + paddingAbove
        sampleWidth = if (halfResolution) (w + 1) / 2 else w
        sampleHeight = if (halfResolution) (captureHeight + 1) / 2 else captureHeight
        sampleScaleX = sampleWidth.toFloat() / w
        sampleScaleY = sampleHeight.toFloat() / captureHeight
        for (shader in listOf(horizontal, vertical)) {
            shader.setFloatUniform("captureSize", sampleWidth.toFloat(), sampleHeight.toFloat())
            shader.setFloatUniform("bandTop", paddingAbove * sampleScaleY)
            shader.setFloatUniform("bandHeight", h * sampleScaleY)
        }
        horizontal.setFloatUniform("maxRadius", maxRadius * strength * sampleScaleX)
        vertical.setFloatUniform("maxRadius", maxRadius * strength * sampleScaleY)
        horizontal.setFloatUniform("axis", 1f, 0f)
        horizontal.setFloatUniform("fadeHeight", 1f)
        vertical.setFloatUniform("axis", 0f, 1f)
        filteredPage.setPosition(0, 0, sampleWidth, sampleHeight)
        vertical.setFloatUniform("fadeHeight", 9f * density * sampleScaleY)

        // The Gaussian prefilter smooths thin text and stripes between the wider taps.
        val prefilterSize = prefilterRadius * (0.38f + 0.62f * strength)
        val prefilter = RenderEffect.createBlurEffect(prefilterSize * sampleScaleX, prefilterSize * sampleScaleY, Shader.TileMode.CLAMP)
        val horizontalBlur = RenderEffect.createRuntimeShaderEffect(horizontal, "page")
        val verticalBlur = RenderEffect.createRuntimeShaderEffect(vertical, "page")
        filteredPage.setRenderEffect(
            RenderEffect.createChainEffect(verticalBlur, RenderEffect.createChainEffect(horizontalBlur, prefilter)),
        )

        // Keep the padded sampling area available to the shaders before clipping to the visible strip.
        paddedLayer.setPosition(0, -paddingAbove, w, h)
        val recording = paddedLayer.beginRecording(w, captureHeight)
        try {
            recording.scale(1f / sampleScaleX, 1f / sampleScaleY)
            recording.drawRenderNode(filteredPage)
        } finally {
            paddedLayer.endRecording()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!canvas.isHardwareAccelerated || width <= 0 || height <= 0) return
        if (!paddedLayer.hasDisplayList()) updateFilter(width, height)

        getLocationInWindow(viewPosition)
        backdrop.getLocationInWindow(pagePosition)
        val recording = filteredPage.beginRecording(sampleWidth, sampleHeight)
        try {
            recording.scale(sampleScaleX, sampleScaleY)
            recording.translate(
                (pagePosition[0] - viewPosition[0]).toFloat(),
                (pagePosition[1] - viewPosition[1] + paddingAbove).toFloat(),
            )
            backdrop.draw(recording)
        } finally {
            filteredPage.endRecording()
        }

        val save = canvas.save()
        canvas.clipRect(0, 0, width, height)
        canvas.drawRenderNode(paddedLayer)
        canvas.restoreToCount(save)
    }

    private companion object {
        val BLUR_SHADER = """
            uniform shader page;
            uniform float2 captureSize;
            uniform float2 axis;
            uniform float bandTop;
            uniform float bandHeight;
            uniform float maxRadius;
            uniform float fadeHeight;

            half4 samplePage(float2 p) {
                return page.eval(clamp(p, float2(0.5), captureSize - 0.5));
            }

            half4 main(float2 p) {
                float distance = p.y - bandTop;
                float progress = clamp(distance / bandHeight, 0.0, 1.0);
                float radius = maxRadius * smoothstep(0.0, 1.0, progress);
                float opacity = mix(1.0, smoothstep(0.0, fadeHeight, distance), axis.y);
                if (radius < 0.35) return samplePage(p) * half(opacity);

                float2 step = axis * (radius * 0.2);
                half4 blurred = samplePage(p) * 0.236
                    + (samplePage(p + step) + samplePage(p - step)) * 0.197
                    + (samplePage(p + step * 2.0) + samplePage(p - step * 2.0)) * 0.119
                    + (samplePage(p + step * 3.0) + samplePage(p - step * 3.0)) * 0.049
                    + (samplePage(p + step * 4.0) + samplePage(p - step * 4.0)) * 0.013
                    + (samplePage(p + step * 5.0) + samplePage(p - step * 5.0)) * 0.004;
                return blurred * half(opacity);
            }
        """.trimIndent()
    }
}
