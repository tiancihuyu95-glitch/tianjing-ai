package com.fantui.app

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

internal const val AGREEMENT_BAR_DP = 36

internal class AgreementActivity : AppCompatActivity() {
    companion object {
        fun intent(context: Context, privacy: Boolean, body: String) =
            Intent(context, AgreementActivity::class.java)
                .putExtra("privacy", privacy).putExtra("body", body)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        val title = if (intent.getBooleanExtra("privacy", false)) "隐私协议" else "用户协议"
        val page = object : ProfileSubpageView(this@AgreementActivity) {
            private val scroller = ScrollView(context)

            override fun applyInsets(insets: androidx.core.graphics.Insets) {
                setPadding(insets.left, insets.top, insets.right, 0)
                scroller.setPadding(0, 0, 0, insets.bottom)
            }

            init {
                setBackgroundColor(pageSurface)
                addToolbar(title, 0, { finish() }, titleSizeSp = 15f, contentBottomInset = dp(6), heightDp = AGREEMENT_BAR_DP)
                addView(scroller.apply {
                    clipToPadding = false
                    id = android.R.id.list
                    addView(TextView(context).apply {
                        text = intent.getStringExtra("body").orEmpty().ifBlank { "协议内容暂未发布" }
                        setTextColor(ink)
                        textSize = 15f
                        setTextIsSelectable(true)
                        setLineSpacing(dp(5).toFloat(), 1f)
                        setPadding(dp(22), dp(5), dp(22), dp(28))
                    })
                }, LayoutParams(MATCH_PARENT, 0, 1f))
            }
        }
        setContentView(page)
        window.styleNavigationBar(isDarkTheme)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !isDarkTheme
        ViewCompat.setOnApplyWindowInsetsListener(page) { _, insets ->
            page.applyInsets(insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()))
            insets
        }
        ViewCompat.requestApplyInsets(page)
    }
}
