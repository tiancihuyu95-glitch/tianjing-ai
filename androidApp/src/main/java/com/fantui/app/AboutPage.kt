package com.fantui.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat

internal class AboutPage(context: Context, onBack: () -> Unit) : ProfileSubpageView(context) {
    private val navy = if (dark) 0xffc4e4ff.toInt() else 0xff214769.toInt()
    private val secondary = if (dark) 0xffa8bfd1.toInt() else 0xff506982.toInt()
    private val actions = ProfileActions(this) {}
    private val content = LinearLayout(context).apply { orientation = VERTICAL }
    private var loading = false
    private var info: AboutConfig? = null
    private val share = ImageView(context).apply {
        setImageDrawable(ProfileIcon.SHARE.drawable(secondary, dp(20)))
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = "分享应用"
        visibility = INVISIBLE
        setOnClickListener { info?.let { data ->
            val shareText = listOf(data.title, data.content, data.website).filter(String::isNotBlank).joinToString("\n")
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText)
            context.startActivity(Intent.createChooser(send, "分享应用"))
        } }
    }

    init {
        val pattern = BitmapDrawable(resources, BitmapFactory.decodeResource(resources, R.drawable.about_studio_pattern)).apply {
            setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            alpha = if (dark) 32 else 60
        }
        background = LayerDrawable(arrayOf(ColorDrawable(if (dark) 0xff15212e.toInt() else 0xfffafcff.toInt()), pattern))
        val toolbar = addToolbar("关于我们", 0, onBack, navy, titleSizeSp = 15f)
        toolbar.addView(share, FrameLayout.LayoutParams(dp(48), MATCH_PARENT, Gravity.END))
        addView(ScrollView(context).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(content)
        }, LayoutParams(MATCH_PARENT, 0, 1f))
    }

    override fun applyInsets(insets: Insets) {
        setPadding(insets.left, insets.top, insets.right, 0)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (info == null && !loading) load()
    }

    private fun load() {
        loading = true
        content.removeAllViews()
        content.addView(ProgressBar(context), LayoutParams(dp(26), dp(26)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(64)
        })
        AccountApi.async(AboutConfig::load) { result ->
            loading = false
            if (!isAttachedToWindow) return@async
            content.removeAllViews()
            result.onSuccess {
                info = it
                share.visibility = VISIBLE
                render(it)
            }.onFailure {
                content.addView(label("关于我们加载失败", 15f, secondary).apply { gravity = Gravity.CENTER },
                    LayoutParams(MATCH_PARENT, dp(72)))
                content.addView(Button(context).apply { text = "重新加载"; setOnClickListener { load() } },
                    LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { gravity = Gravity.CENTER_HORIZONTAL })
            }
        }
    }

    private fun render(data: AboutConfig) {
        val article = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(26), dp(24), dp(26), 0)
        }
        content.addView(article)
        article.addView(label(data.title, 32f, navy, 700).apply {
            ViewCompat.setAccessibilityHeading(this, true)
        }, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        article.addView(label("V ${data.version}", 13f, secondary), LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(5) })
        article.addView(label(data.content, 16f, navy).apply { setLineSpacing(dp(5).toFloat(), 1f) },
            LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(22) })
        article.addView(LinearLayout(context).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            addView(link("用户协议") { actions.openAgreement(false) })
            addView(link("隐私协议") { actions.openAgreement(true) })
            if (data.website.isNotBlank()) addView(link("官网") { openUrl(data.website) })
        })
        article.addView(LinearLayout(context).apply {
            data.channels.forEach { channel ->
                addView(label(channel.title, 13f, navy).apply {
                    gravity = Gravity.CENTER
                    minimumHeight = dp(64)
                    compoundDrawablePadding = dp(8)
                    setPadding(0, dp(8), 0, dp(8))
                    val icon = context.getDrawable(channel.icon)!!.apply {
                        setBounds(0, 0, dp(28), dp(28))
                    }
                    setCompoundDrawables(null, icon, null, null)
                    isFocusable = true
                    setOnClickListener {
                        if (channel.url.isBlank()) {
                            Toast.makeText(context, "${channel.title}暂未开放", Toast.LENGTH_SHORT).show()
                        } else openUrl(channel.url)
                    }
                }, LayoutParams(0, WRAP_CONTENT, 1f))
            }
        }, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) })
        article.addView(label(data.copyright, 11f, secondary), LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = dp(16)
        })
        content.addView(View(context), LayoutParams(1, 0, 1f))
        content.addView(ImageView(context).apply {
            setImageResource(R.drawable.about_orbit_cloud)
            adjustViewBounds = true
            maxHeight = dp(360)
            scaleType = ImageView.ScaleType.FIT_END
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(14) })
    }

    private fun link(title: String, action: () -> Unit) = label(title, 13f, navy).apply {
        gravity = Gravity.CENTER
        minHeight = dp(48)
        setPadding(0, 0, dp(20), 0)
        isFocusable = true
        setOnClickListener { action() }
    }

    private fun openUrl(value: String) {
        val uri = Uri.parse(value)
        if (uri.scheme !in setOf("https", "http") || uri.host.isNullOrEmpty()) return
        try { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        catch (_: ActivityNotFoundException) { Toast.makeText(context, "无法打开链接", Toast.LENGTH_SHORT).show() }
    }

    private fun label(value: String, size: Float, color: Int, weight: Int = 450) = TextView(context).apply {
        text = value
        textSize = size
        typeface = AppTypography.face(context, weight)
        setTextColor(color)
        includeFontPadding = false
    }

    override fun onDetachedFromWindow() {
        actions.dismiss()
        super.onDetachedFromWindow()
    }
}
