package com.fantui.app

import android.view.animation.PathInterpolator
import android.window.BackEvent
import androidx.annotation.RequiresApi
import kotlin.math.min

@RequiresApi(34)
internal class PredictiveBackSwipe(start: BackEvent, private val density: Float) {
    private val touchY = start.touchY
    private val direction = if (start.swipeEdge == BackEvent.EDGE_RIGHT) -1f else 1f

    fun frame(event: BackEvent, width: Int, height: Int): Frame {
        val margin = 8f * density
        val horizontalShift = (width * 0.05f - margin).coerceAtLeast(0f)
        val verticalLimit = min(24f * density, (height * 0.05f - margin).coerceAtLeast(0f))
        val verticalShift = ((event.touchY - touchY) * 0.22f).coerceIn(-verticalLimit, verticalLimit)
        return Frame(
            x = direction * horizontalShift,
            y = verticalShift,
            scale = 0.90f,
            corner = 22f * density,
            proportion = curve.getInterpolation(event.progress.coerceIn(0f, 1f)),
        )
    }

    data class Frame(val x: Float, val y: Float, val scale: Float, val corner: Float, val proportion: Float)

    private companion object {
        val curve = PathInterpolator(0.10f, 0.10f, 0f, 1f)
    }
}
