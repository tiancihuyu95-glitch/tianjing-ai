package com.fantui.app

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.Spannable
import android.text.SpannableString
import android.text.style.StyleSpan
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat

internal class AlgorithmDisclosurePage(context: Context, onBack: () -> Unit) : ProfileSubpageView(context) {
    init {
        setBackgroundColor(if (dark) pageSurface else Color.WHITE)
        addSettingsToolbar("算法公示", onBack = onBack)
        val paragraphs = context.assets.open("legal/algorithm_disclosure.md").bufferedReader().use {
            it.readText().trim().split("\n\n")
        }
        val document = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(20), dp(15), dp(20), dp(28))
            paragraphs.forEachIndexed { index, paragraph ->
                val heading = paragraph.startsWith("## ")
                if (heading && index > 0) {
                    addView(View(context).apply {
                        setBackgroundColor(if (dark) surfaceOutline else 0xffe4eaf4.toInt())
                    }, LayoutParams(LayoutParams.MATCH_PARENT, 1).apply { topMargin = dp(5) })
                }
                val label = TextView(context).apply {
                    text = if (heading) paragraph.removePrefix("## ") else emphasizeLabel(paragraph)
                    textSize = if (heading) 18f else 14f
                    setTextColor(ink)
                    typeface = AppTypography.face(context, if (heading) 700 else 400)
                    setLineSpacing(dp(6).toFloat(), 1f)
                    includeFontPadding = false
                    ViewCompat.setAccessibilityHeading(this, heading)
                }
                addView(label, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    topMargin = if (heading && index > 0) dp(21) else 0
                    bottomMargin = dp(if (heading) 16 else 14)
                })
            }
        }
        val scroll = ScrollView(context).apply {
            id = R.id.algorithm_disclosure_scroll
            isFillViewport = true
            overScrollMode = OVER_SCROLL_NEVER
            addView(document, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    private fun emphasizeLabel(paragraph: String): CharSequence {
        if (!paragraph.startsWith("**")) return paragraph
        val end = paragraph.indexOf("**", startIndex = 2)
        if (end < 0) return paragraph
        val label = paragraph.substring(2, end)
        return SpannableString(label + paragraph.substring(end + 2)).apply {
            setSpan(StyleSpan(Typeface.BOLD), 0, label.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}
