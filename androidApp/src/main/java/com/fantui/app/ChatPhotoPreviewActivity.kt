package com.fantui.app

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.bumptech.glide.Glide
import com.luck.picture.lib.photoview.PhotoView
import kotlin.math.roundToInt

internal class ChatPhotoPreviewActivity : AppCompatActivity() {
    private lateinit var backNavigation: PageBackNavigation

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val source = intent.data
        if (source == null) {
            finish()
            return
        }
        window.styleChatPreview()

        val photo = PhotoView(this).apply {
            contentDescription = intent.getStringExtra(Intent.EXTRA_TITLE) ?: "图片预览"
            scaleType = ImageView.ScaleType.FIT_CENTER
            setZoomable(true)
            setScaleLevels(1f, 2f, 4f)
        }
        val toolbar = FrameLayout(this).apply {
            addView(TextView(context).apply {
                gravity = Gravity.CENTER
                text = "1/1"
                textSize = 16f
                setTextColor(Color.WHITE)
                typeface = AppTypography.face(context, 650)
            }, FrameLayout.LayoutParams(MATCH, dp(46)))
            addView(ImageButton(context).apply {
                contentDescription = "返回聊天"
                scaleType = ImageView.ScaleType.CENTER
                setPadding(0, 0, 0, 0)
                setImageDrawable(ProfileIcon.BACK.drawable(Color.WHITE, dp(23)))
                background = RippleDrawable(ColorStateList.valueOf(0x33ffffff), null, GradientDrawable().apply {
                    cornerRadius = dp(22).toFloat()
                    setColor(Color.WHITE)
                })
                setOnClickListener { backNavigation.close() }
            }, FrameLayout.LayoutParams(dp(46), dp(46), Gravity.START))
        }
        val page = FrameLayout(this).apply {
            setBackgroundColor(0xff151515.toInt())
            addView(photo, FrameLayout.LayoutParams(MATCH, MATCH))
            addChatPreviewEdgeShades { safe -> toolbar.setPadding(safe.left, safe.top, safe.right, 0) }
            addView(toolbar, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))
        }
        backNavigation = PageBackNavigation(this, page)
        setContentView(page)
        Glide.with(this).load(source).error(android.R.drawable.ic_menu_report_image).into(photo)
    }

    override fun onDestroy() {
        if (::backNavigation.isInitialized) backNavigation.dispose()
        super.onDestroy()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        private const val MATCH = FrameLayout.LayoutParams.MATCH_PARENT
        private const val WRAP = FrameLayout.LayoutParams.WRAP_CONTENT

        fun open(context: Context, attachment: ChatAttachment) {
            context.startActivity(Intent(context, ChatPhotoPreviewActivity::class.java)
                .setData(attachment.uri).putExtra(Intent.EXTRA_TITLE, attachment.name))
        }
    }
}
