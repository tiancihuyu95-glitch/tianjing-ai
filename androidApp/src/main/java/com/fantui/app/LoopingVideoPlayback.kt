package com.fantui.app

import android.content.res.Resources
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Surface
import androidx.annotation.RawRes
import java.io.IOException

/** Owns a video decoder and its callbacks on one media thread. */
internal class LoopingVideoPlayback(
    private val resources: Resources,
    @RawRes private val videoResource: Int,
    private val audioAttributes: AudioAttributes,
    private val onReady: (LoopingVideoPlayback) -> Unit,
    private val onFrame: (LoopingVideoPlayback) -> Unit,
    private val onError: (LoopingVideoPlayback) -> Unit,
    private val onCompleted: ((LoopingVideoPlayback) -> Unit)? = null,
    mediaHandler: Handler? = null,
) {
    private val ownedThread = if (mediaHandler == null) HandlerThread("header-video").apply { start() } else null
    private val work = mediaHandler ?: Handler(checkNotNull(ownedThread).looper)
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var closing = false
    @Volatile var aspectRatio: Float? = null
        private set
    private var surface: Surface? = null
    private var player: MediaPlayer? = null
    private var active = false
    private var audible = false
    private var ready = false
    private var playing = false
    private var completed = false
    private var volume = 0f

    fun prepare(texture: SurfaceTexture, startActive: Boolean) {
        work.post {
            if (closing) return@post
            active = startActive
            try {
                val target = Surface(texture).also { surface = it }
                val next = MediaPlayer().also { player = it }
                next.setOnPreparedListener {
                    if (closing || player !== it) return@setOnPreparedListener
                    if (it.videoHeight > 0 && it.videoWidth > 0) aspectRatio = it.videoWidth.toFloat() / it.videoHeight
                    ready = true
                    applyPlayback()
                    if (player === it) notifyMain(onReady)
                }
                next.setOnInfoListener { source, what, _ ->
                    if (!closing && player === source && what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                        notifyMain(onFrame)
                        true
                    } else false
                }
                next.setOnErrorListener { source, _, _ ->
                    if (!closing && player === source) fail()
                    true
                }
                onCompleted?.let { callback ->
                    next.setOnCompletionListener { source ->
                        if (!closing && player === source) {
                            completed = true
                            playing = false
                            notifyMain(callback)
                        }
                    }
                }
                checkNotNull(resources.openRawResourceFd(videoResource)).use {
                    next.setDataSource(it.fileDescriptor, it.startOffset, it.length)
                }
                next.setAudioAttributes(audioAttributes)
                next.setSurface(target)
                next.isLooping = onCompleted == null
                next.setVolume(0f, 0f)
                next.prepareAsync()
            } catch (_: IOException) {
                fail()
            } catch (_: RuntimeException) {
                fail()
            }
        }
    }

    fun update(active: Boolean, audible: Boolean) {
        work.post {
            if (closing) return@post
            this.active = active
            this.audible = audible
            applyPlayback()
        }
    }

    fun close() {
        if (closing) return
        closing = true
        work.post {
            try {
                release()
            } finally {
                ownedThread?.quitSafely()
            }
        }
    }

    private fun applyPlayback() {
        val current = player ?: return
        if (!ready || completed) return
        try {
            val targetVolume = if (active && audible) 1f else 0f
            if (volume != targetVolume) {
                current.setVolume(targetVolume, targetVolume)
                volume = targetVolume
            }
            if (playing != active) {
                if (active) current.start() else current.pause()
                playing = active
            }
        } catch (_: IllegalStateException) {
            fail()
        }
    }

    private fun fail() {
        release()
        notifyMain(onError)
    }

    private fun release() {
        player?.release()
        player = null
        surface?.release()
        surface = null
    }

    private fun notifyMain(callback: (LoopingVideoPlayback) -> Unit) {
        main.post { if (!closing) callback(this) }
    }
}
