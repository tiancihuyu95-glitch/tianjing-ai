package com.fantui.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.os.Handler
import android.os.HandlerThread
import android.view.Gravity
import android.view.MotionEvent
import android.view.TextureView
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class MembershipFeature(
    @StringRes val label: Int,
    @StringRes val description: Int,
    @DrawableRes val poster: Int,
    @RawRes val video: Int = 0,
) {
    DRAMA(R.string.membership_drama, R.string.membership_drama_description,
        R.drawable.membership_poster_drama, R.raw.membership_drama),
    SALES(R.string.membership_sales, R.string.membership_sales_description,
        R.drawable.membership_poster_sales, R.raw.membership_sales),
    STORE(R.string.membership_store, R.string.membership_store_description,
        R.drawable.membership_poster_store, R.raw.membership_store),
    NOVEL(R.string.membership_novel, R.string.membership_novel_description,
        R.drawable.membership_poster_novel, R.raw.membership_novel),
    AVATAR(R.string.membership_avatar, R.string.membership_avatar_description,
        R.drawable.membership_poster_avatar, R.raw.membership_avatar),
    VIDEO(R.string.membership_video, R.string.membership_video_description,
        R.drawable.membership_poster_video, R.raw.membership_video),
    EFFECTS(R.string.membership_effects, R.string.membership_effects_description,
        R.drawable.membership_poster_effects, R.raw.membership_effects),
    IMAGE(R.string.membership_image, R.string.membership_image_description,
        R.drawable.membership_poster_image),
    LIP_SYNC(R.string.membership_lip_sync, R.string.membership_lip_sync_description,
        R.drawable.membership_poster_lip_sync, R.raw.membership_lip_sync),
    WRITING(R.string.membership_writing, R.string.membership_writing_description,
        R.drawable.membership_poster_writing),
    DEEPSEEK(R.string.membership_deepseek, R.string.membership_deepseek_description,
        R.drawable.membership_poster_deepseek),
    MUSIC(R.string.membership_music, R.string.membership_music_description,
        R.drawable.membership_poster_music, R.raw.membership_music),
}

internal class MembershipVideoHero(context: Context, private val contentOverlap: Int) :
    FrameLayout(context), TextureView.SurfaceTextureListener {
    private var feature = MembershipFeature.DRAMA
    private val preview = FrameLayout(context)
    private val video = TextureView(context).apply {
        surfaceTextureListener = this@MembershipVideoHero
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val images = Glide.with(context)
    private val poster = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
        .build()
    private val heading = label(feature.label, 24f, Color.WHITE, 750)
    private val summary = label(feature.description, 12f, 0xfffafafa.toInt(), 500).apply {
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
        setShadowLayer(dp(2).toFloat(), 0f, dp(1).toFloat(), 0xaa000000.toInt())
    }
    private val pageDots = object : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            val size = dp(3).toFloat()
            val radius = size / 2f
            val top = (height - size) / 2f
            var x = 0f
            for (item in MembershipFeature.entries) {
                val selected = item == feature
                val right = x + if (selected) dp(10).toFloat() else size
                paint.color = if (selected) Color.WHITE else 0x88ffffff.toInt()
                canvas.drawRoundRect(x, top, right, top + size, radius, radius, paint)
                x = right + size
            }
        }
    }.apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    private val captions = LinearLayout(context)
    private var texture: SurfaceTexture? = null
    private var playback: LoopingVideoPlayback? = null
    private var mediaHandler: Handler? = null
    private var active = false
    private var failed = false
    val showingTimedPoster get() = feature.video == 0 || failed
    var onInteractionChanged: ((Boolean) -> Unit)? = null
    var onPlaybackFinished: (() -> Unit)? = null
    var onPlaybackError: (() -> Unit)? = null

    init {
        setBackgroundColor(0xff0b1832.toInt())
        addView(preview, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        preview.addView(video, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        preview.addView(poster, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        preview.addView(View(context).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                // Leave the subject visible, with stronger contrast behind the bottom captions.
                intArrayOf(0x66000000, 0x25000000, 0x12000000, 0x28000000,
                    0x88000000.toInt(), 0x97000000.toInt(), 0x56000000))
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        preview.addView(captions.apply {
            orientation = LinearLayout.VERTICAL
            addView(heading)
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(summary, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                val dotWidth = dp(10) + 2 * (MembershipFeature.entries.size - 1) * dp(3)
                addView(pageDots, LinearLayout.LayoutParams(dotWidth, dp(16)).apply {
                    marginStart = dp(6)
                })
            }, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(5)
            })
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
            marginStart = dp(16)
            marginEnd = dp(16)
            bottomMargin = dp(52) + contentOverlap
        })
    }

    private fun posterRequest(item: MembershipFeature) = images.asBitmap().load(item.poster)
        .dontTransform().dontAnimate().diskCacheStrategy(DiskCacheStrategy.NONE).apply {
            // Video placeholders come from 720px clips. Let ImageView handle the final crop.
            if (item.video != 0) override(width.coerceAtMost(720), height.coerceAtMost(610))
            else override(width, height)
        }

    private val preloadNeighbors = Runnable {
        val items = MembershipFeature.entries
        posterRequest(items[(feature.ordinal + 1) % items.size]).preload()
        posterRequest(items[(feature.ordinal + items.size - 1) % items.size]).preload()
    }

    private fun loadPosters() {
        if (width <= 0 || height <= 0 || !isAttachedToWindow) return
        posterRequest(feature).into(poster)
        removeCallbacks(preloadNeighbors)
        postOnAnimationDelayed(preloadNeighbors, 64L)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        loadPosters()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        loadPosters()
    }

    fun setCategoryPicker(picker: View) {
        val bandHeight = dp(38)
        addView(View(context).apply {
            setBackgroundColor(0x70000000)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(LayoutParams.MATCH_PARENT, bandHeight + contentOverlap, Gravity.BOTTOM))
        addView(picker, LayoutParams(LayoutParams.MATCH_PARENT, bandHeight, Gravity.BOTTOM).apply {
            bottomMargin = contentOverlap
        })
    }

    fun handlePreviewSwipe(onStep: (Int) -> Unit) {
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        var startX = 0f
        var startY = 0f
        var captured = false
        setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    captions.animate().cancel()
                    captions.translationX = 0f
                    startX = event.x
                    startY = event.y
                    captured = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val horizontal = abs(event.x - startX)
                    val vertical = abs(event.y - startY)
                    if (!captured && horizontal > slop && horizontal > vertical * 1.35f) {
                        captured = true
                        parent.requestDisallowInterceptTouchEvent(true)
                    }
                    if (captured) {
                        val limit = dp(18).toFloat()
                        captions.translationX = ((event.x - startX) * 0.12f).coerceIn(-limit, limit)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val delta = event.x - startX
                    if (captured && abs(delta) > dp(34)) onStep(if (delta < 0) 1 else -1)
                    else settleCaptions()
                }
                MotionEvent.ACTION_CANCEL -> settleCaptions()
            }
            true
        }
    }

    private fun settleCaptions() {
        if (captions.translationX != 0f) {
            captions.animate().translationX(0f).setDuration(150).setInterpolator(DecelerateInterpolator()).start()
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> onInteractionChanged?.invoke(true)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> onInteractionChanged?.invoke(false)
        }
        return super.dispatchTouchEvent(event)
    }

    fun showFeature(selection: MembershipFeature, direction: Int) {
        if (feature == selection) return
        feature = selection
        pageDots.invalidate()
        heading.setText(selection.label)
        summary.setText(selection.description)
        loadPosters()
        releasePlayback()
        failed = false
        syncPlayback()
        captions.animate().cancel()
        captions.translationX = direction * dp(18).toFloat()
        settleCaptions()
    }

    fun setActive(value: Boolean) {
        if (active == value) return
        active = value
        if (value) failed = false
        syncPlayback()
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        texture = surface
        fitVideo(width, height)
        syncPlayback()
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) =
        fitVideo(width, height)

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        texture = null
        releasePlayback()
        return true
    }

    override fun onDetachedFromWindow() {
        texture = null
        releasePlayback()
        mediaHandler?.looper?.quitSafely()
        mediaHandler = null
        removeCallbacks(preloadNeighbors)
        images.clear(poster)
        super.onDetachedFromWindow()
    }

    private fun syncPlayback() {
        playback?.let {
            it.update(active, audible = false)
            return
        }
        val target = texture ?: return
        if (!active || failed || feature.video == 0) return
        val handler = mediaHandler ?: Handler(HandlerThread("membership-video").apply { start() }.looper)
            .also { mediaHandler = it }
        val next = LoopingVideoPlayback(
            resources, feature.video, audioAttributes,
            onReady = { if (playback === it) fitVideo(width, height) },
            onFrame = { if (playback === it) poster.visibility = INVISIBLE },
            onError = {
                if (playback === it) {
                    failed = true
                    releasePlayback()
                    onPlaybackError?.invoke()
                }
            },
            onCompleted = { if (playback === it) onPlaybackFinished?.invoke() },
            mediaHandler = handler,
        )
        playback = next
        next.prepare(target, startActive = true)
    }

    private fun releasePlayback() {
        poster.visibility = VISIBLE
        // Closing the previous decoder and preparing its successor run in order on the same queue.
        playback?.close()
        playback = null
    }

    private fun fitVideo(width: Int, height: Int) {
        if (width == 0 || height == 0) return
        val viewAspect = width.toFloat() / height
        val videoAspect = playback?.aspectRatio ?: return
        video.setTransform(Matrix().apply {
            setScale(
                (videoAspect / viewAspect).coerceAtLeast(1f),
                (viewAspect / videoAspect).coerceAtLeast(1f),
                width / 2f,
                height / 2f,
            )
        })
    }

    private fun label(@StringRes title: Int, size: Float, color: Int, weight: Int) = TextView(context).apply {
        setText(title)
        textSize = size
        typeface = AppTypography.face(context, weight)
        setTextColor(color)
        includeFontPadding = false
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
}
