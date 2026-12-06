package com.fantui.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.roundToInt

class GlassPreviewActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        WindowCompat.getInsetsController(window, window.decorView)?.apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        setContentView(R.layout.activity_hr)
        val content = findViewById<FrameLayout>(android.R.id.content)
        val scene = findViewById<FrameLayout>(R.id.hr_scene)
        val backdrop = findViewById<FrameLayout>(R.id.hr_page_backdrop)
        val header = label("玻璃效果测试", 28f, INK, Typeface.BOLD)
        val hint = label("上下滚动列表，横向拖动底栏", 14f, SECONDARY_INK)
        val list = ScrollView(this).apply {
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            isFillViewport = true
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(header, columnParams(bottom = 6))
                addView(hint, columnParams(bottom = 22))
                repeat(24) { index -> addView(sampleRow(index), columnParams(bottom = 9)) }
            }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        findViewById<FrameLayout>(R.id.hr_container).addView(list, fillFrame())

        val navigation = LiquidGlassNavigation(this, scene, backdrop, HomeTab.RECENT,
            onOpenVideoReverse = { hint.text = "打开视频反推对话" },
        ) { tab ->
            hint.text = "当前选中  ${tab.label}"
        }
        content.addView(navigation, fillFrame())
        ViewCompat.setOnApplyWindowInsetsListener(content) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            list.setPadding(bars.left + dp(18), bars.top + dp(22), bars.right + dp(18), bars.bottom + dp(84))
            navigation.applyWindowInsets(insets)
            insets
        }
        ViewCompat.requestApplyInsets(content)
    }

    private fun sampleRow(index: Int): View {
        val color = SAMPLE_COLORS[index % SAMPLE_COLORS.size]
        return LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(11), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(CARD)
                setStroke(dp(1), BORDER)
            }
            addView(SampleSwatch(context, color, index % 2 == 0), LinearLayout.LayoutParams(dp(54), dp(54)))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                addView(label(SAMPLE_NAMES[index % SAMPLE_NAMES.size], 16f, INK, Typeface.BOLD))
                addView(label("边线 · 文字 · 色块", 12f, SECONDARY_INK), columnParams(top = 5))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(12)
            })
            addView(label((index + 1).toString().padStart(2, '0'), 19f, color, Typeface.BOLD).apply {
                typeface = Typeface.create("monospace", Typeface.BOLD)
            })
        }
    }

    private fun label(value: String, size: Float, color: Int, weight: Int = Typeface.NORMAL) =
        TextView(this).apply {
            text = value
            textSize = size
            includeFontPadding = false
            typeface = Typeface.create("sans-serif", weight)
            setTextColor(ColorStateList.valueOf(color))
        }

    private fun columnParams(top: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(top)
            bottomMargin = dp(bottom)
        }

    private fun fillFrame() = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)

    private class SampleSwatch(context: Context, color: Int, rising: Boolean) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.WHITE
            strokeWidth = dp(2).toFloat()
            strokeCap = Paint.Cap.ROUND
        }
        private val direction = if (rising) -1f else 1f

        init {
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(color)
            }
            clipToOutline = true
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        override fun onDraw(canvas: Canvas) {
            for (index in -1..4) {
                val y = index * height / 3.8f
                canvas.drawLine(0f, y, width.toFloat(), y + direction * height * 0.55f, paint)
            }
        }
    }

    private companion object {
        val INK = 0xff182b3d.toInt()
        val SECONDARY_INK = 0xff546677.toInt()
        val CARD = 0xfff5f8fb.toInt()
        val BORDER = 0xffe1e8ef.toInt()
        val SAMPLE_COLORS = intArrayOf(0xff345b91.toInt(), 0xff267e72.toInt(), 0xff8b557b.toInt(), 0xff9e5c36.toInt())
        val SAMPLE_NAMES = listOf("平行线条", "边缘色散", "细节文字", "明暗边界", "斜向色纹", "色块过渡")
    }
}

private fun Context.dp(dp: Int) = (dp * resources.displayMetrics.density).roundToInt()
private fun View.dp(dp: Int) = context.dp(dp)
