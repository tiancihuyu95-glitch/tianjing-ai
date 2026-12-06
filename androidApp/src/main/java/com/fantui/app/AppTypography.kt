package com.fantui.app

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import androidx.core.content.res.ResourcesCompat

internal object AppTypography {
    private val weights = mutableMapOf<Int, Typeface>()

    @Synchronized
    fun face(context: Context, weight: Int = 400): Typeface = weights.getOrPut(weight) {
        val family = ResourcesCompat.getFont(context, R.font.alimama_fangyuan) ?: Typeface.SANS_SERIF
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(family, weight, false)
        } else {
            Typeface.create(family, if (weight >= 650) Typeface.BOLD else Typeface.NORMAL)
        }
    }
}
