package com.fantui.app

import android.app.Dialog
import android.content.ContentValues
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.RequiresApi
import java.io.File
import kotlin.math.roundToInt

internal class InvitePoster(
    private val owner: View,
    private val saveWithDocumentPicker: (File) -> Unit,
) {
    private val context = owner.context
    private val main = Handler(Looper.getMainLooper())
    private val dark = context.isDarkTheme
    private val surface = context.getColor(R.color.card_background)
    private val ink = if (dark) 0xffeef2fa.toInt() else 0xff162742.toInt()
    private val pale = if (dark) 0xff434343.toInt() else 0xffedf2fa.toInt()
    private var loading: Dialog? = null
    private var preview: Dialog? = null

    fun show(nickname: String, code: String, qr: Bitmap, avatar: Bitmap?) {
        if (loading?.isShowing == true || preview?.isShowing == true) return
        val shownAt = SystemClock.uptimeMillis()
        val spinner = showLoading()
        Thread({
            val result = runCatching { createPoster(nickname, code, qr, avatar) }
            main.postAtTime({
                if (loading === spinner && spinner.isShowing && owner.isAttachedToWindow) {
                    spinner.dismiss()
                    result.onSuccess { (image, file) ->
                        showPreview(image, file)
                    }.onFailure {
                        notify("海报生成失败，请重试")
                    }
                } else result.getOrNull()?.second?.delete()
            }, shownAt + PREVIEW_DELAY_MS)
        }, "invite-poster").start()
    }

    fun dismiss() {
        loading?.dismiss()
        preview?.dismiss()
    }

    private fun createPoster(nickname: String, code: String, qr: Bitmap, avatar: Bitmap?): Pair<Bitmap, File> {
        val watermark = AppWatermark.load(context)
        val image = drawInvitePoster(context, nickname, code, qr, avatar)
        watermark?.draw(Canvas(image), image.width, image.height)
        val directory = File(context.cacheDir, "invite-posters")
        check(directory.isDirectory || directory.mkdirs())
        val output = File.createTempFile("tianjing-ai-invite-", ".png", directory)
        try {
            output.outputStream().buffered().use {
                check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } catch (failure: Exception) {
            output.delete()
            throw failure
        }
        return image to output
    }

    private fun showLoading(): Dialog {
        val content = FrameLayout(context).apply {
            background = rounded(18, 0xbc000000.toInt())
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                addView(BanterLoaderView(context), LinearLayout.LayoutParams(dp(47), dp(47)))
                addView(TextView(context).apply {
                    text = "海报生成中"
                    textSize = 13f
                    setTextColor(Color.WHITE)
                    typeface = AppTypography.face(context, 650)
                    includeFontPadding = false
                    gravity = Gravity.CENTER
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
            }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT))
        }
        return prepareDialog(content).also { dialog ->
            loading = dialog
            dialog.setOnDismissListener { if (loading === dialog) loading = null }
            dialog.show()
            dialog.window?.setLayout(dp(114), dp(114))
        }
    }

    private fun showPreview(image: Bitmap, file: File) {
        val sheet = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(sheet, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            ))
        }
        val dialog = prepareDialog(scroll)
        val art = ImageView(context).apply {
            setImageBitmap(image)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = rounded(19, surface)
            clipToOutline = true
            contentDescription = "天境AI 邀请海报预览"
        }
        sheet.addView(art, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        ))
        val save = action("保存海报", Color.WHITE, 0xff2469dc.toInt())
        save.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) saveToAlbum(file, save)
            else saveWithDocumentPicker(file)
        }
        sheet.addView(LinearLayout(context).apply {
            setPaddingRelative(dp(12), 0, dp(12), 0)
            addView(action("关闭", ink, pale).apply { setOnClickListener { dialog.dismiss() } },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(save, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(12)
            })
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(14)
        })
        preview = dialog
        dialog.setOnDismissListener { if (preview === dialog) preview = null }
        dialog.show()
        val width = (context.resources.configuration.screenWidthDp - 36).coerceIn(1, 366)
        dialog.window?.setLayout(dp(width), WindowManager.LayoutParams.WRAP_CONTENT)
    }

    private fun prepareDialog(content: View) = Dialog(context).apply {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.42f)
            styleNavigationBar(dark)
        }
        setContentView(content)
    }

    @RequiresApi(29)
    private fun saveToAlbum(file: File, button: Button) {
        button.isEnabled = false
        Thread({
            val saved = runCatching {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, invitePosterFileName())
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/天境AI")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val destination = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
                try {
                    writePosterToUri(context, file, destination)
                    val published = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                    check(resolver.update(destination, published, null, null) == 1)
                } catch (failure: Exception) {
                    resolver.delete(destination, null, null)
                    throw failure
                }
            }.isSuccess
            main.post {
                if (saved) button.text = "已保存"
                else button.isEnabled = true
                notify(if (saved) "海报已保存到相册" else "海报保存失败，请重试")
            }
        }, "invite-poster-save").start()
    }

    private fun action(title: String, color: Int, fill: Int) = Button(context).apply {
        text = title
        isAllCaps = false
        textSize = 14f
        typeface = AppTypography.face(context, 700)
        setTextColor(color)
        stateListAnimator = null
        minimumHeight = dp(44)
        setPadding(dp(6), dp(8), dp(6), dp(8))
        background = RippleDrawable(ColorStateList.valueOf(0x30246be2), rounded(100, fill), null)
    }

    private fun rounded(radius: Int, color: Int) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(color)
    }

    private fun notify(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()

    private companion object {
        const val PREVIEW_DELAY_MS = 4_000L
    }
}

internal fun invitePosterFileName() = "天境AI-邀请海报-${System.currentTimeMillis()}.png"

internal fun writePosterToUri(context: Context, file: File, destination: Uri) {
    checkNotNull(context.contentResolver.openOutputStream(destination)).buffered().use { output ->
        file.inputStream().buffered().use { input -> input.copyTo(output) }
    }
}
private fun drawInvitePoster(context: Context, nickname: String, code: String, qr: Bitmap, avatar: Bitmap?): Bitmap {
    val image = Bitmap.createBitmap(1080, 1536, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val type = TextPaint(Paint.ANTI_ALIAS_FLAG)
    val ink = 0xff162742.toInt()
    val secondary = 0xff4c5e79.toInt()
    fun drawable(resource: Int, left: Int, top: Int, right: Int, bottom: Int, tint: Int? = null) {
        val art = checkNotNull(context.getDrawable(resource)).mutate()
        tint?.let(art::setTint)
        art.setBounds(left, top, right, bottom)
        art.draw(canvas)
    }
    fun label(value: String, x: Float, baseline: Float, size: Float, weight: Int, color: Int, width: Float) {
        type.color = color
        type.typeface = AppTypography.face(context, weight)
        type.textSize = size
        canvas.drawText(TextUtils.ellipsize(value, type, width, TextUtils.TruncateAt.END).toString(), x, baseline, type)
    }

    paint.shader = LinearGradient(
        0f, 0f, 1080f, 1536f, intArrayOf(0xffdce5ee.toInt(), 0xffcbd9e8.toInt(), 0xffeef4ff.toInt()),
        null, Shader.TileMode.CLAMP,
    )
    canvas.drawRect(0f, 0f, 1080f, 1536f, paint)
    paint.shader = null
    label(context.getString(R.string.app_name), 208f, 130f, 62f, 800, ink, 270f)
    label(context.getString(R.string.invite_brand_english), 210f, 168f, 28f, 750, ink, 270f)
    paint.color = 0xff9aaabe.toInt()
    canvas.drawRect(483f, 83f, 486f, 177f, paint)
    drawable(R.drawable.invite_campaign_mark, 532, 67, 866, 193, tint = ink)
    drawable(R.drawable.invite_retro_airplane, 20, 230, 1060, 923)

    paint.color = Color.WHITE
    canvas.drawRoundRect(64f, 897f, 1016f, 1455f, 49f, 49f, paint)
    paint.color = 0xffeaf2fd.toInt()
    canvas.drawCircle(174f, 1002f, 53f, paint)
    val restore = canvas.save()
    canvas.clipPath(Path().apply { addCircle(174f, 1002f, 53f, Path.Direction.CW) })
    if (avatar != null) canvas.drawBitmap(avatar, null, android.graphics.Rect(121, 949, 227, 1055), null)
    else drawable(R.drawable.profile_avatar_thumbnail, 121, 949, 227, 1055)
    canvas.restoreToCount(restore)
    label(nickname, 252f, 998f, 44f, 750, ink, 700f)
    label("邀请码  $code", 252f, 1045f, 30f, 500, secondary, 700f)
    paint.color = 0xffe2e9f4.toInt()
    canvas.drawRect(119f, 1095f, 961f, 1097f, paint)
    label(context.getString(R.string.invite_heading), 120f, 1216f, 47f, 750, ink, 552f)
    val description = context.getString(R.string.invite_description)
    type.color = secondary
    type.typeface = AppTypography.face(context, 500)
    type.textSize = 31f
    val descriptionLayout = StaticLayout.Builder.obtain(description, 0, description.length, type, 552)
        .setIncludePad(false)
        .setLineSpacing(6f, 1f)
        .build()
    canvas.save()
    canvas.translate(120f, 1241f)
    descriptionLayout.draw(canvas)
    canvas.restore()
    canvas.drawBitmap(qr, null, android.graphics.Rect(680, 1113, 960, 1393), null)
    label(context.getString(R.string.invite_scan_caption), 703f, 1413f, 26f, 500, secondary, 255f)
    return image
}
