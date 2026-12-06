package com.fantui.app

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

internal data class CheckoutOption(val id: String, val title: String, val checked: Boolean = false)

internal class CheckoutSheet(context: Context, title: String, private val amount: Long?, private val select: (String) -> Unit) :
    Dialog(context, R.style.CreationSheetTheme) {
    private val dark = context.isDarkTheme
    private val ink = if (dark) 0xfff2f3f5.toInt() else 0xff202329.toInt()
    private val muted = if (dark) 0xffadb0b6.toInt() else 0xff626872.toInt()
    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    private fun dp(n: Int) = context.loginDp(n)
    private fun text(value: String, size: Int, weight: Int, tint: Int = ink) = TextView(context).apply {
        text = value
        textSize = size.toFloat()
        typeface = AppTypography.face(context, weight)
        setTextColor(tint)
        includeFontPadding = false
    }

    init {
        val root = FrameLayout(context)
        root.setOnClickListener { dismiss() }
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            background = GradientDrawable().apply {
                setColor(if (dark) 0xff212327.toInt() else Color.WHITE)
                val radius = dp(18).toFloat()
                cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
            }
        }
        root.addView(panel, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
        val heading = FrameLayout(context)
        heading.addView(text(title, 20, 650).apply {
            gravity = Gravity.CENTER
            setPadding(dp(48), dp(6), dp(48), dp(6))
            minimumHeight = dp(48)
            ViewCompat.setAccessibilityHeading(this, true)
        }, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER))
        heading.addView(ImageButton(context).apply {
            contentDescription = "关闭"
            setBackgroundColor(Color.TRANSPARENT)
            setImageDrawable(ProfileIcon.CLOSE.drawable(muted, dp(18)))
            setOnClickListener { dismiss() }
        }, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.END or Gravity.CENTER_VERTICAL))
        panel.addView(heading)
        if (amount != null) panel.addView(text("本单实付  ¥${yuan(amount)}", 14, 500, muted).apply {
            gravity = Gravity.CENTER
        })
        panel.addView(ScrollView(context).apply { addView(content) },
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f).apply { topMargin = dp(12) })
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            root.setPadding(0, safe.top + dp(32), 0, 0)
            panel.setPadding(safe.left + dp(20), dp(12), safe.right + dp(20), safe.bottom + dp(16))
            insets
        }
        setContentView(root)
        window?.apply {
            styleLoginBars(dark)
            WindowCompat.getInsetsController(this, decorView).isAppearanceLightStatusBars = false
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(.38f)
            setWindowAnimations(android.R.style.Animation_InputMethod)
            setLayout(MATCH_PARENT, MATCH_PARENT)
        }
    }

    fun loading() {
        content.removeAllViews()
        content.addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(64)
            addView(ProgressBar(context), dp(20), dp(20))
            addView(text("正在读取支付方式…", 14, 450, muted), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = dp(10) })
        })
    }

    fun retry(message: String, retry: () -> Unit) {
        content.removeAllViews()
        content.addView(text(message, 14, 450, muted).apply { setPadding(0, dp(12), 0, dp(4)) })
        content.addView(text("重新加载", 15, 550, if (dark) 0xff91b1ff.toInt() else 0xff245edb.toInt()).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            isFocusable = true
            setOnClickListener { retry() }
        })
    }

    fun methods(ids: List<String>) = choices(ids.map { CheckoutOption(it, if (it == "wechat") "微信支付" else "支付宝") })

    fun choices(rows: List<CheckoutOption>) {
        content.removeAllViews()
        rows.forEachIndexed { index, item ->
            if (index > 0) content.addView(View(context).apply { setBackgroundColor(if (dark) 0xff36383d.toInt() else 0xffe9eaed.toInt()) }, MATCH_PARENT, 1)
            content.addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(56)
                isFocusable = true
                setOnClickListener {
                    if (isShowing) { dismiss(); select(item.id) }
                }
                if (amount != null) {
                    val badge: View = if (item.id == "wechat") ImageView(context).apply {
                        setImageResource(R.drawable.about_channel_wechat)
                    } else text("支", 19, 650, Color.WHITE).apply {
                        gravity = Gravity.CENTER
                        background = GradientDrawable().apply { setColor(0xff1677ff.toInt()); cornerRadius = dp(7).toFloat() }
                    }
                    badge.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    addView(badge, LinearLayout.LayoutParams(dp(30), dp(30)).apply { rightMargin = dp(12) })
                }
                addView(text(item.title, 16, 500), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                if (amount != null || item.checked) addView(ImageView(context).apply {
                    val symbol = if (item.checked) ProfileIcon.CHECK else ProfileIcon.CHEVRON
                    setImageDrawable(symbol.drawable(if (item.checked) 0xff3679ed.toInt() else muted, dp(15)))
                    contentDescription = if (item.checked) "已选" else null
                    scaleType = ImageView.ScaleType.CENTER
                }, dp(28), dp(32))
            })
        }
    }
}
