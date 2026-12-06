package com.fantui.app

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.transition.ChangeBounds
import android.transition.TransitionManager
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import com.bumptech.glide.Glide
import java.io.IOException
import kotlin.math.roundToInt

internal class ChatVideoPreviewActivity : AppCompatActivity(), TextureView.SurfaceTextureListener {
    private lateinit var uri: Uri
    private lateinit var video: TextureView
    private lateinit var poster: ImageView
    private lateinit var play: ImageButton
    private lateinit var seek: SeekBar
    private lateinit var playbackTime: TextView
    private lateinit var error: TextView
    private lateinit var backNavigation: PageBackNavigation
    private var surface: Surface? = null
    private var player: MediaPlayer? = null
    private val readyPlayer get() = player.takeIf { prepared }
    private var prepared = false
    private var started = false
    private var resumed = false
    private var playRequested = false
    private var dragging = false
    private var seeking = false
    private var queuedSeek: Int? = null
    private var position = 0
    private var duration = 0
    private var videoWidth = 0
    private var videoHeight = 0
    private var holdsAudioFocus = false
    private var controlsExpanded = true

    private val tick = object : Runnable {
        override fun run() {
            val ready = readyPlayer ?: return
            if (!resumed || !playRequested || dragging || seeking) return
            position = ready.currentPosition
            showPosition(position)
            seek.postDelayed(this, 160)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val source = intent.data
        if (source == null) {
            finish()
            return
        }
        uri = source
        position = savedInstanceState?.getInt(PLAY_POSITION) ?: 0
        playRequested = savedInstanceState?.getBoolean(PLAY_REQUESTED, true) ?: true
        controlsExpanded = savedInstanceState?.getBoolean(CONTROLS_EXPANDED, true) ?: true
        window.styleChatPreview()
        val page = buildPage(intent.getStringExtra(VIDEO_NAME).orEmpty().ifBlank { "视频预览" })
        backNavigation = PageBackNavigation(this, page)
        setContentView(page)
    }

    override fun onStart() {
        super.onStart()
        started = true
        if (!::video.isInitialized) return
        if (video.isAvailable) video.surfaceTexture?.let(::prepareVideo)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (::video.isInitialized) syncPlayback()
    }

    override fun onPause() {
        resumed = false
        if (::video.isInitialized) {
            savePlaybackPosition()
            dragging = false
            syncPlayback()
        }
        super.onPause()
    }

    override fun onStop() {
        started = false
        if (::video.isInitialized) releasePlayer()
        super.onStop()
    }

    override fun onDestroy() {
        if (::backNavigation.isInitialized) backNavigation.dispose()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        savePlaybackPosition()
        outState.putInt(PLAY_POSITION, position)
        outState.putBoolean(PLAY_REQUESTED, playRequested)
        outState.putBoolean(CONTROLS_EXPANDED, controlsExpanded)
        super.onSaveInstanceState(outState)
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        if (started) prepareVideo(texture)
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = fitVideo()

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
        if (prepared && (playRequested || position > 0)) poster.isVisible = false
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        savePlaybackPosition()
        releasePlayer()
        return true
    }

    private fun prepareVideo(texture: SurfaceTexture) {
        poster.isVisible = true
        error.isVisible = false
        try {
            val target = Surface(texture).also { surface = it }
            val next = MediaPlayer().also { player = it }
            next.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
            next.setSurface(target)
            next.setDataSource(this, uri)
            next.setOnPreparedListener { if (player === it) onVideoPrepared(it) }
            next.setOnVideoSizeChangedListener { source, width, height ->
                if (player === source) {
                    videoWidth = width
                    videoHeight = height
                    fitVideo()
                }
            }
            next.setOnCompletionListener {
                if (player === it) {
                    playRequested = false
                    position = duration
                    showPosition(position)
                    syncPlayback()
                }
            }
            next.setOnErrorListener { source, _, _ ->
                if (player === source) showPlaybackError()
                true
            }
            next.prepareAsync()
        } catch (_: IOException) {
            showPlaybackError()
        } catch (_: RuntimeException) {
            showPlaybackError()
        }
    }

    private fun fitVideo() {
        if (videoWidth <= 0 || videoHeight <= 0 || video.width <= 0 || video.height <= 0) return
        val scale = minOf(video.width.toFloat() / videoWidth, video.height.toFloat() / videoHeight)
        video.setTransform(Matrix().apply {
            setScale(videoWidth * scale / video.width, videoHeight * scale / video.height,
                video.width / 2f, video.height / 2f)
        })
    }

    private fun savePlaybackPosition() {
        if (!seeking && !dragging) readyPlayer?.let { position = it.currentPosition }
    }

    @Suppress("DEPRECATION")
    private fun releasePlayer() {
        seek.removeCallbacks(tick)
        player?.release()
        player = null
        surface?.release()
        surface = null
        prepared = false
        seeking = false
        queuedSeek = null
        seek.isEnabled = false
        play.isEnabled = false
        if (holdsAudioFocus) {
            getSystemService(AudioManager::class.java).abandonAudioFocus(null)
            holdsAudioFocus = false
        }
    }

    private fun showPlaybackError() {
        releasePlayer()
        playRequested = false
        poster.isVisible = true
        error.isVisible = true
        syncPlayback()
    }

    private fun onVideoPrepared(ready: MediaPlayer) {
        prepared = true
        videoWidth = ready.videoWidth
        videoHeight = ready.videoHeight
        fitVideo()
        duration = ready.duration.coerceAtLeast(0)
        seek.max = duration.coerceAtLeast(1)
        seek.isEnabled = duration > 0
        ready.setOnSeekCompleteListener { source ->
            if (source !== player) return@setOnSeekCompleteListener
            seeking = false
            val next = queuedSeek
            queuedSeek = null
            if (next != null) {
                seekTo(next)
            } else {
                syncPlayback()
            }
        }
        position = position.coerceIn(0, duration)
        showPosition(position)
        if (position > 0) seekTo(position)
        syncPlayback()
    }

    private fun togglePlayback() {
        if (readyPlayer == null) return
        if (!playRequested && duration > 0 && position >= duration) seekTo(0)
        playRequested = !playRequested
        syncPlayback()
    }

    private fun seekTo(value: Int) {
        val ready = readyPlayer ?: return
        position = value.coerceIn(0, duration)
        showPosition(position)
        if (seeking) {
            queuedSeek = position
            return
        }
        seeking = true
        syncPlayback()
        if (Build.VERSION.SDK_INT >= 26) ready.seekTo(position.toLong(), MediaPlayer.SEEK_CLOSEST)
        else ready.seekTo(position)
    }

    @Suppress("DEPRECATION")
    private fun syncPlayback() {
        val ready = readyPlayer
        val shouldPlay = ready != null && resumed && playRequested && !dragging && !seeking
        if (ready != null) {
            if (shouldPlay && !ready.isPlaying) {
                if (!holdsAudioFocus) {
                    val audio = getSystemService(AudioManager::class.java)
                    holdsAudioFocus = audio.requestAudioFocus(null, AudioManager.STREAM_MUSIC,
                        AudioManager.AUDIOFOCUS_GAIN) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                }
                ready.start()
            } else if (!shouldPlay && ready.isPlaying) {
                ready.pause()
            }
        }
        play.isEnabled = ready != null
        play.contentDescription = if (playRequested && ready != null) "暂停" else "播放"
        val icon = if (playRequested && ready != null) ProfileIcon.PAUSE else ProfileIcon.PLAY
        play.setImageDrawable(icon.drawable(Color.WHITE, dp(19)))
        seek.removeCallbacks(tick)
        if (shouldPlay) seek.post(tick)
    }

    private fun showPosition(value: Int) {
        seek.progress = value
        showTime(value)
    }

    private fun showTime(value: Int) {
        val text = "${timeLabel(value)} / ${timeLabel(duration)}"
        if (playbackTime.text != text) playbackTime.text = text
    }

    private fun buildPage(name: String) = FrameLayout(this).apply {
        setBackgroundColor(0xff151515.toInt())
        // A texture is composited with the controls as the preview scales and fades.
        video = TextureView(context).apply {
            isOpaque = false
            surfaceTextureListener = this@ChatVideoPreviewActivity
        }
        poster = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            Glide.with(this@ChatVideoPreviewActivity).load(uri).fitCenter().into(this)
        }
        error = label("无法播放此视频", 14f).apply {
            gravity = Gravity.CENTER
            isVisible = false
        }
        addView(video, FrameLayout.LayoutParams(MATCH, MATCH))
        addView(poster, FrameLayout.LayoutParams(MATCH, MATCH))
        addView(error, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER))

        val toolbar = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(iconButton("返回聊天", ProfileIcon.BACK) { backNavigation.close() }, LayoutParams(dp(46), dp(46)))
            addView(label(name, 14f, 650).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
                setPaddingRelative(dp(2), 0, dp(14), 0)
            }, LayoutParams(0, WRAP, 1f))
        }
        val controls = buildControls()
        addChatPreviewEdgeShades { safe ->
            toolbar.setPadding(safe.left, safe.top, safe.right, 0)
            controls.updateLayoutParams<FrameLayout.LayoutParams> {
                leftMargin = safe.left + dp(14)
                rightMargin = safe.right + dp(14)
                bottomMargin = safe.bottom + dp(10)
            }
        }
        addView(toolbar, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))
        addView(controls, FrameLayout.LayoutParams(MATCH, dp(44), Gravity.BOTTOM))
    }

    private fun buildControls() = FrameLayout(this).apply {
        val capsule = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, dp(10), 0)
            background = transportBackground()
        }
        playbackTime = label("", 11f).apply { isSingleLine = true }
        showTime(position)
        seek = buildSeekBar()
        fun toggleTitle() = if (controlsExpanded) "收起播放进度" else "展开播放进度"
        fun toggleRotation() = if (controlsExpanded) 0f else 180f
        val toggle = iconButton(toggleTitle(), ProfileIcon.CHEVRON_DOWN, size = 17)
        toggle.rotation = toggleRotation()
        toggle.setOnClickListener {
            TransitionManager.beginDelayedTransition(this, ChangeBounds().apply { duration = 190L })
            controlsExpanded = !controlsExpanded
            capsule.updateLayoutParams<FrameLayout.LayoutParams> { width = if (controlsExpanded) MATCH else WRAP }
            seek.isVisible = controlsExpanded
            toggle.contentDescription = toggleTitle()
            toggle.animate().rotation(toggleRotation()).setDuration(190L).start()
        }
        seek.isVisible = controlsExpanded
        capsule.addView(toggle, LayoutParams(dp(40), MATCH))
        capsule.addView(playbackTime, LayoutParams(WRAP, WRAP))
        capsule.addView(seek, LayoutParams(0, MATCH, 1f))
        addView(capsule, FrameLayout.LayoutParams(if (controlsExpanded) MATCH else WRAP, MATCH, Gravity.LEFT).apply {
            rightMargin = dp(54)
        })

        play = iconButton("播放", ProfileIcon.PLAY, size = 19, action = ::togglePlayback).apply {
            isEnabled = false
            background = RippleDrawable(ColorStateList.valueOf(0x33ffffff), transportBackground(), null)
        }
        addView(play, FrameLayout.LayoutParams(dp(44), MATCH, Gravity.RIGHT))
    }

    private fun buildSeekBar() = SeekBar(this).apply {
        contentDescription = "播放进度"
        isEnabled = false
        progressTintList = ColorStateList.valueOf(0xff8abdff.toInt())
        thumbTintList = ColorStateList.valueOf(Color.WHITE)
        progressBackgroundTintList = ColorStateList.valueOf(0xff535861.toInt())
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(seekBar: SeekBar) {
                dragging = true
                syncPlayback()
            }

            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                if (dragging) showTime(progress) else seekTo(progress)
            }

            override fun onStopTrackingTouch(seekBar: SeekBar) {
                dragging = false
                seekTo(seekBar.progress)
            }
        })
    }

    private fun transportBackground() = GradientDrawable().apply {
        cornerRadius = dp(22).toFloat()
        setColor(0xb0000000.toInt())
        setStroke(dp(1), 0x24ffffff)
    }

    private fun iconButton(title: String, icon: ProfileIcon, size: Int = 23, action: (() -> Unit)? = null) = ImageButton(this).apply {
        contentDescription = title
        scaleType = ImageView.ScaleType.CENTER
        setImageDrawable(icon.drawable(Color.WHITE, dp(size)))
        setPadding(0, 0, 0, 0)
        background = RippleDrawable(ColorStateList.valueOf(0x33ffffff), null, GradientDrawable().apply {
            cornerRadius = dp(22).toFloat()
            setColor(Color.WHITE)
        })
        if (action != null) setOnClickListener { action() }
    }

    private fun label(value: String, size: Float, weight: Int = 500) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(Color.WHITE)
        typeface = AppTypography.face(context, weight)
        includeFontPadding = false
    }

    private fun timeLabel(milliseconds: Int): String {
        val seconds = milliseconds.coerceAtLeast(0) / 1_000
        val minutes = seconds / 60
        val remainder = (seconds % 60).toString().padStart(2, '0')
        return if (minutes < 60) "$minutes:$remainder"
        else (minutes / 60).toString() + ":" + (minutes % 60).toString().padStart(2, '0') + ":" + remainder
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        private const val VIDEO_NAME = "videoName"
        private const val PLAY_POSITION = "playPosition"
        private const val PLAY_REQUESTED = "playRequested"
        private const val CONTROLS_EXPANDED = "controlsExpanded"
        private const val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
        private const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT

        fun open(context: Context, attachment: ChatAttachment) {
            context.startActivity(Intent(context, ChatVideoPreviewActivity::class.java)
                .setData(attachment.uri).putExtra(VIDEO_NAME, attachment.name))
        }
    }
}
