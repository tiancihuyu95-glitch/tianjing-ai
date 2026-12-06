package com.fantui.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.Shader
import android.graphics.SurfaceTexture
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.TextureView
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.Insets
import kotlin.math.roundToInt

internal class ModelsPageView(
    context: Context,
    onStartCreation: () -> Unit,
    onCreateConversation: (ModelTemplate, onChatVisible: () -> Unit) -> Unit,
    onOpenTemplateSearch: () -> Unit,
    private val onHeaderVisibilityChanged: () -> Unit,
    private val onViewportScrolling: (Boolean) -> Unit,
) : PullRefreshLayout(context) {
    private val scroll = ScrollView(context).apply {
        isFillViewport = true
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
    }
    private val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
    }
    private val header = FrameLayout(context)
    private val banner = FrameLayout(context).apply {
        setBackgroundColor(if (context.isDarkTheme) context.getColor(R.color.page_background) else 0xffeef5ff.toInt())
    }
    private val preview = ModelsHeaderVideo(context, ::showSoundControl, ::refreshGlass)
    private val soundButton = ImageButton(context).apply {
        scaleType = ImageView.ScaleType.CENTER
        background = InsetDrawable(
            RippleDrawable(ColorStateList.valueOf(0x40ffffff), videoGlass(this, 12), null),
            dp(12),
        )
        setPadding(0, 0, 0, 0)
        setOnClickListener { preview.toggleSound() }
    }
    private val statusShade = View(context).apply {
        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xe8f6faff.toInt(), 0x00f6faff),
        )
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val bottomFade = ModelsVideoFade(context)
    private val activityNotice = CreationBarrageView(context).apply { background = videoGlass(this, 24) }
    private val createButton = creationButton(onStartCreation)
    private val catalog = ModelTemplateCatalogView(context, onOpenTemplateSearch, onCreateConversation)
    private val toolbarInk = if (context.isDarkTheme) 0xfff0f0f0.toInt() else 0xff152443.toInt()
    private val fixedSearch = ImageButton(context).apply {
        contentDescription = "搜索模板"
        scaleType = ImageView.ScaleType.CENTER
        setImageDrawable(ProfileIcon.SEARCH.drawable(toolbarInk, dp(20)))
        setPadding(0, 0, 0, 0)
        background = RippleDrawable(
            ColorStateList.valueOf(if (context.isDarkTheme) 0x30ffffff else 0x204285f4),
            null,
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
            },
        )
        setOnClickListener { onOpenTemplateSearch() }
    }
    private val fixedToolbar = FrameLayout(context).apply {
        setBackgroundColor(context.getColor(R.color.page_background))
        visibility = INVISIBLE
        alpha = 0f
        val title = TextView(context).apply {
            text = "大模型"
            gravity = Gravity.CENTER
            textSize = 14f
            typeface = AppTypography.face(context, 700)
            includeFontPadding = false
            setTextColor(toolbarInk)
        }
        addView(title, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            marginStart = dp(52)
            marginEnd = dp(52)
        })
        addView(fixedSearch, LayoutParams(dp(46), LayoutParams.MATCH_PARENT, Gravity.END).apply {
            marginEnd = dp(10)
        })
    }
    private val soundLayout = LayoutParams(dp(48), dp(48), Gravity.TOP or Gravity.END)
    private val noticeLayout = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START)
    private val createLayout = LayoutParams(0, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
    private val catalogLayout = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        .apply { topMargin = dp(16) }
    private var safeArea: Insets? = null
    private var active = false
    private var fadeTop = 0
    private var lastStatusBarVideo: Boolean? = null
    private var scrolling = false
    private val scrollSettled = Runnable { setViewportScrolling(false) }
    val showsVideoBehindStatusBar: Boolean
        get() = !pullCoversStatusBar && (banner.height == 0 ||
            (fixedToolbar.alpha < 0.5f && scroll.scrollY + (safeArea?.top ?: 0) < fadeTop))

    init {
        banner.addView(preview, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        banner.addView(statusShade, LayoutParams(LayoutParams.MATCH_PARENT, 0, Gravity.TOP))
        banner.addView(bottomFade, LayoutParams(LayoutParams.MATCH_PARENT, 0, Gravity.BOTTOM))
        banner.addView(soundButton, soundLayout)
        banner.addView(activityNotice, noticeLayout)
        header.addView(banner, LayoutParams(LayoutParams.MATCH_PARENT, 0, Gravity.TOP))
        header.addView(createButton, createLayout)
        content.addView(header, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        content.addView(catalog, catalogLayout)
        scroll.addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        pageContent.addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        pageContent.addView(fixedToolbar, LayoutParams(LayoutParams.MATCH_PARENT, dp(FIXED_TOOLBAR_HEIGHT), Gravity.TOP))
        bindPullRefresh(scroll, "刷新模板", canRefresh = { active }, onRefresh = {
            catalog.refreshTemplates()
            activityNotice.refresh()
        })
        scroll.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            if (active) {
                setViewportScrolling(true)
                removeCallbacks(scrollSettled)
                postDelayed(scrollSettled, 140L)
            }
            alignViewportFades()
            updateFixedToolbar(scrollY)
            updateViewport()
        }
        showSoundControl(false)
        applyInsets(Insets.NONE)
    }

    fun applyInsets(insets: Insets) {
        if (safeArea == insets) return
        safeArea = insets
        setRefreshTopInset(insets.top)
        soundLayout.topMargin = insets.top + dp(5)
        soundLayout.marginEnd = insets.right
        soundButton.layoutParams = soundLayout
        noticeLayout.marginStart = insets.left + dp(15)
        noticeLayout.bottomMargin = dp(23)
        activityNotice.layoutParams = noticeLayout
        statusShade.layoutParams = statusShade.layoutParams.apply { height = insets.top + dp(11) }
        content.setPadding(0, 0, 0, insets.bottom + dp(78))
        fixedToolbar.setPadding(insets.left, insets.top, insets.right, 0)
        fixedToolbar.layoutParams = fixedToolbar.layoutParams.apply {
            height = insets.top + dp(FIXED_TOOLBAR_HEIGHT)
        }
        updateFixedToolbar(scroll.scrollY)
    }

    fun checkTemplateUpdates() = catalog.checkTemplateUpdates()

    fun setPreviewActive(active: Boolean) {
        if (this.active == active) return
        this.active = active
        activityNotice.setPageActive(active)
        if (!active) {
            removeCallbacks(scrollSettled)
            setViewportScrolling(false)
            resetPullRefresh()
        }
        updateViewport()
    }

    override fun onPullOffsetChanged(statusBarCoverageChanged: Boolean) {
        alignViewportFades()
        if (statusBarCoverageChanged) reportStatusBar()
    }

    fun showTemplateDetails(template: ModelTemplate, source: View) {
        catalog.showDetails(template, source)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val heightLimit = (height * 0.66f).roundToInt()
        val videoWidth = minOf(width, (heightLimit / 0.58f).roundToInt())
        val bannerHeight = (videoWidth * 0.58f).roundToInt()
        val fadeHeight = minOf(dp(65), bannerHeight)
        banner.layoutParams.height = bannerHeight
        preview.layoutParams.width = videoWidth
        preview.layoutParams.height = (videoWidth * (2f / 3f)).roundToInt()
        bottomFade.layoutParams.height = fadeHeight
        fadeTop = bannerHeight - fadeHeight
        if (fadeTop + fadeHeight - scroll.scrollY + pullOffset > 0) {
            bottomFade.alignToPage(width, height, fadeTop - scroll.scrollY + pullOffset)
        }
        val insets = safeArea ?: Insets.NONE
        createLayout.width = minOf(videoWidth, width - insets.left - insets.right)
            .minus(dp(36)).coerceIn(0, dp(440))
        createLayout.leftMargin = insets.left
        createLayout.rightMargin = insets.right
        createLayout.topMargin = (bannerHeight - dp(4)).coerceAtLeast(0)
        catalogLayout.width = (width - insets.left - insets.right).coerceIn(0, dp(476))
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        alignViewportFades()
        updateFixedToolbar(scroll.scrollY)
        updateViewport()
    }

    private fun updateFixedToolbar(scrollY: Int) {
        val revealStart = (banner.height - fixedToolbar.layoutParams.height - dp(16)).coerceAtLeast(dp(12))
        val position = ((scrollY - revealStart).toFloat() / dp(40)).coerceIn(0f, 1f)
        fixedToolbar.alpha = position * position * (3f - 2f * position)
        fixedToolbar.visibility = if (position > 0f) VISIBLE else INVISIBLE
        fixedToolbar.importantForAccessibility = if (position >= 0.5f) {
            IMPORTANT_FOR_ACCESSIBILITY_AUTO
        } else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        fixedSearch.isEnabled = position >= 0.5f
    }

    private fun updateViewport() {
        preview.setActive(active && (banner.height == 0 || scroll.scrollY < banner.height))
        catalog.setActive(active && (scroll.height == 0 ||
            catalog.top < scroll.scrollY + scroll.height && catalog.bottom > scroll.scrollY))
        reportStatusBar()
    }

    private fun reportStatusBar() {
        val playingBehindStatus = showsVideoBehindStatusBar
        if (lastStatusBarVideo == playingBehindStatus) return
        lastStatusBarVideo = playingBehindStatus
        onHeaderVisibilityChanged()
    }

    private fun alignViewportFades() {
        val top = fadeTop - scroll.scrollY + pullOffset
        if (top + bottomFade.height > 0) bottomFade.alignToPage(width, height, top)
        val bandHeight = (safeArea?.bottom ?: 0) + dp(HOME_DOCK_TOP_ABOVE_NAV_BAR_DP + 16)
        catalog.alignDockScrim(height + scroll.scrollY - pullOffset - catalog.top, bandHeight)
    }

    private fun setViewportScrolling(value: Boolean) {
        if (scrolling == value) return
        scrolling = value
        preview.setBackdropSamplingPaused(value)
        catalog.setViewportScrolling(value)
        onViewportScrolling(value)
    }

    private fun showSoundControl(enabled: Boolean) {
        soundButton.contentDescription = if (enabled) "静音视频" else "开启视频声音"
        val icon = if (enabled) ProfileIcon.VOLUME_ON else ProfileIcon.VOLUME_OFF
        soundButton.setImageDrawable(icon.drawable(Color.WHITE, dp(13)))
    }

    private fun creationButton(onClick: () -> Unit) = object : FrameLayout(context) {
        override fun getAccessibilityClassName(): CharSequence = Button::class.java.name
    }.apply {
        minimumHeight = dp(48)
        setPaddingRelative(dp(12), dp(10), dp(12), dp(10))
        contentDescription = "开始创作"
        isFocusable = true
        background = RippleDrawable(
            ColorStateList.valueOf(0x40ffffff),
            GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xff1c56d4.toInt(), 0xff2a6de1.toInt(), 0xff4285f4.toInt()),
            ).apply { cornerRadius = dp(48).toFloat() },
            null,
        )
        val label = TextView(context).apply {
            text = "开始创作"
            textSize = 15f
            typeface = AppTypography.face(context, 650)
            setTextColor(Color.WHITE)
            includeFontPadding = false
            gravity = Gravity.CENTER
            setCompoundDrawablesRelativeWithIntrinsicBounds(
                ProfileIcon.CREATIVE_STARS.drawable(Color.WHITE, dp(18)), null, null, null,
            )
            compoundDrawablePadding = dp(8)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        addView(label, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        setOnClickListener { onClick() }
    }

    private fun refreshGlass() {
        soundButton.invalidate()
        activityNotice.invalidate()
    }

    private fun videoGlass(control: View, radius: Int): Drawable = object : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val placement = Matrix()
        private val corner = dp(radius).toFloat()
        private val tint = if (context.isDarkTheme) context.getColor(R.color.page_background) else 0xff717f91.toInt()
        private var alpha = 255

        override fun draw(canvas: Canvas) {
            val left = bounds.left.toFloat()
            val top = bounds.top.toFloat()
            val right = bounds.right.toFloat()
            val bottom = bounds.bottom.toFloat()
            val sampledVideo = preview.glassShader
            if (sampledVideo != null) {
                preview.placeGlassSample(placement, control.left, control.top)
                sampledVideo.setLocalMatrix(placement)
                paint.shader = sampledVideo
                paint.alpha = alpha * 86 / 100
                canvas.drawRoundRect(left, top, right, bottom, corner, corner, paint)
                paint.shader = null
            }
            paint.color = tint
            paint.alpha = alpha * 36 / 100
            canvas.drawRoundRect(left, top, right, bottom, corner, corner, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = resources.displayMetrics.density * 0.5f
            paint.color = Color.WHITE
            paint.alpha = alpha * 36 / 100
            val inset = paint.strokeWidth / 2f
            canvas.drawRoundRect(left + inset, top + inset, right - inset, bottom - inset, corner, corner, paint)
            paint.style = Paint.Style.FILL
        }

        override fun setAlpha(alpha: Int) { this.alpha = alpha }
        override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
        @Deprecated("Deprecated in Android")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private companion object {
        const val FIXED_TOOLBAR_HEIGHT = 38
    }
}

private class ModelsVideoFade(context: Context) : View(context) {
    private val page = checkNotNull(context.getDrawable(R.drawable.page_background)).mutate()
    private val flatColor = if (Color.alpha(context.getColor(R.color.page_accent_start)) == 0) {
        context.getColor(R.color.page_background)
    } else null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val placement = Matrix()
    private var pageSample: BitmapShader? = null
    private var fade: LinearGradient? = null
    private var pageTop = 0

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    fun alignToPage(pageWidth: Int, pageHeight: Int, top: Int) {
        if (flatColor != null || pageWidth <= 0 || pageHeight <= 0) return
        if (page.bounds.width() != pageWidth || page.bounds.height() != pageHeight) {
            // The background contains only solid fills and broad, soft gradients.
            val width = (pageWidth / 4).coerceAtLeast(1)
            val height = (pageHeight / 4).coerceAtLeast(1)
            val sample = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(sample)
            canvas.scale(width.toFloat() / pageWidth, height.toFloat() / pageHeight)
            page.setBounds(0, 0, pageWidth, pageHeight)
            page.draw(canvas)
            pageSample = BitmapShader(sample, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            placement.setScale(pageWidth.toFloat() / width, pageHeight.toFloat() / height)
        } else if (pageTop == top) return
        pageTop = top
        updatePaint()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val color = (flatColor ?: Color.WHITE) and 0x00ffffff
        val ramp = LinearGradient(
            0f, 0f, 0f, h.coerceAtLeast(1).toFloat(),
            intArrayOf(color, 0x44000000 or color, 0xdf000000.toInt() or color, 0xff000000.toInt() or color),
            floatArrayOf(0f, 0.43f, 0.78f, 0.98f),
            Shader.TileMode.CLAMP,
        )
        fade = ramp
        if (flatColor != null) paint.shader = ramp else updatePaint()
    }

    private fun updatePaint() {
        val sampledPage = pageSample ?: return
        val alphaRamp = fade ?: return
        placement.postTranslate(0f, -pageTop.toFloat())
        sampledPage.setLocalMatrix(placement)
        placement.postTranslate(0f, pageTop.toFloat())
        // Blend the fade in one pass so a scaled layer edge cannot darken the video.
        paint.shader = ComposeShader(sampledPage, alphaRamp, PorterDuff.Mode.DST_IN)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (paint.shader != null) canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
}

private class ModelsHeaderVideo(
    context: Context,
    private val onSoundChanged: (Boolean) -> Unit,
    private val onGlassFrame: () -> Unit,
) : FrameLayout(context), TextureView.SurfaceTextureListener {
    private val video = TextureView(context).apply {
        surfaceTextureListener = this@ModelsHeaderVideo
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        visibility = INVISIBLE
    }
    private val poster = ImageView(context).apply {
        setImageResource(R.drawable.models_header_poster)
        scaleType = ImageView.ScaleType.FIT_XY
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private var surfaceTexture: SurfaceTexture? = null
    private var player: LoopingVideoPlayback? = null
    private var active = false
    private var ready = false
    private var failed = false
    private var backdropSamplingPaused = false
    private val revealVideo = Runnable { if (active) video.visibility = VISIBLE }
    // Sampling at this size softens video detail behind the overlay controls with one shared readback.
    private val glassFrame = Bitmap.createBitmap(48, 32, Bitmap.Config.ARGB_8888)
    private val glassSample = BitmapShader(glassFrame, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    private var hasGlassFrame = false
    private var lastGlassSample = 0L
    val glassShader: BitmapShader? get() = glassSample.takeIf { hasGlassFrame }
    private val sampleFrame = Runnable {
        if (active && ready && !backdropSamplingPaused && video.isAvailable) {
            try {
                video.getBitmap(glassFrame)
                hasGlassFrame = true
                onGlassFrame()
            } catch (_: IllegalStateException) {
                // Keep the most recent frame during surface recreation.
            }
        }
    }

    private var soundRequested = false
    private var holdsAudioFocus = false
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
        .build()
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change < 0 && soundRequested) {
            soundRequested = false
            onSoundChanged(false)
            syncPlayback()
        }
    }
    private val focusRequest = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(audioAttributes)
            .setOnAudioFocusChangeListener(focusListener)
            .build()
    } else null

    init {
        addView(video, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(poster, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun setActive(value: Boolean) {
        if (active == value) return
        active = value
        if (active) failed = false
        syncPlayback()
    }

    fun toggleSound() {
        soundRequested = !soundRequested
        onSoundChanged(soundRequested)
        syncPlayback()
    }

    fun setBackdropSamplingPaused(paused: Boolean) {
        backdropSamplingPaused = paused
        if (paused) removeCallbacks(sampleFrame)
    }

    fun placeGlassSample(matrix: Matrix, controlLeft: Int, controlTop: Int) {
        matrix.setScale(width.toFloat() / glassFrame.width, height.toFloat() / glassFrame.height)
        matrix.postTranslate((left - controlLeft).toFloat(), (top - controlTop).toFloat())
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        surfaceTexture = texture
        syncPlayback()
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
        val now = SystemClock.uptimeMillis()
        if (active && ready && !backdropSamplingPaused && now - lastGlassSample >= 125L) {
            lastGlassSample = now
            post(sampleFrame)
        }
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        releaseVideo()
        return true
    }

    override fun onDetachedFromWindow() {
        releaseVideo()
        super.onDetachedFromWindow()
    }

    private fun syncPlayback() {
        val current = player
        val audible = syncAudioFocus()
        if (current == null) {
            removeCallbacks(revealVideo)
            if (!active || failed) return
            val texture = surfaceTexture
            if (texture != null) {
                prepareVideo(texture)
            } else if (video.visibility != VISIBLE) {
                // Draw the poster and controls before allocating a TextureView surface.
                postDelayed(revealVideo, 110L)
            }
        } else current.update(active, audible)
    }

    private fun prepareVideo(target: SurfaceTexture) {
        val next = LoopingVideoPlayback(
            resources, R.raw.models_header_video, audioAttributes,
            onReady = {
                if (player === it) {
                    ready = true
                    syncPlayback()
                }
            },
            onFrame = { if (player === it) poster.visibility = INVISIBLE },
            onError = { if (player === it) showFallback() },
        )
        player = next
        next.prepare(target, active)
    }

    private fun syncAudioFocus(): Boolean {
        val audible = active && ready && soundRequested
        if (audible && !holdsAudioFocus) {
            holdsAudioFocus = requestAudioFocus()
            if (!holdsAudioFocus) {
                soundRequested = false
                onSoundChanged(false)
            }
        } else if (!audible) {
            abandonAudioFocus()
        }
        return audible && holdsAudioFocus
    }

    @Suppress("DEPRECATION")
    private fun requestAudioFocus(): Boolean {
        val status = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager?.requestAudioFocus(it) }
        } else {
            audioManager?.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
        return status == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    @Suppress("DEPRECATION")
    private fun abandonAudioFocus() {
        if (!holdsAudioFocus) return
        holdsAudioFocus = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
        } else {
            audioManager?.abandonAudioFocus(focusListener)
        }
    }

    private fun showFallback() {
        failed = true
        releasePlayer()
    }

    private fun releaseVideo() {
        releasePlayer()
        surfaceTexture = null
    }

    private fun releasePlayer() {
        removeCallbacks(revealVideo)
        removeCallbacks(sampleFrame)
        if (hasGlassFrame) {
            hasGlassFrame = false
            onGlassFrame()
        }
        abandonAudioFocus()
        player?.close()
        player = null
        ready = false
        poster.visibility = VISIBLE
    }
}
