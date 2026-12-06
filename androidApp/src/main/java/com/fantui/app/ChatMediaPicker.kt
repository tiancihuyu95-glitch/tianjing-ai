package com.fantui.app

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.result.ActivityResultLauncher
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.exifinterface.media.ExifInterface
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.luck.picture.lib.basic.IBridgeViewLifecycle
import com.luck.picture.lib.basic.PictureSelector
import com.luck.picture.lib.config.PictureMimeType
import com.luck.picture.lib.config.SelectMimeType
import com.luck.picture.lib.config.SelectModeConfig
import com.luck.picture.lib.engine.ImageEngine
import com.luck.picture.lib.language.LanguageConfig
import com.luck.picture.lib.photoview.PhotoView
import com.luck.picture.lib.style.AlbumWindowStyle
import com.luck.picture.lib.style.PictureSelectorStyle
import com.luck.picture.lib.style.SelectMainStyle
import com.luck.picture.lib.style.TitleBarStyle
import kotlin.math.roundToInt

internal enum class ChatMediaKind(val label: String, val selectorMode: Int) {
    IMAGE("图片", SelectMimeType.ofImage()),
    VIDEO("视频", SelectMimeType.ofVideo()),
}

internal data class ChatAttachment(
    val uri: Uri,
    val name: String,
    val kind: ChatMediaKind,
    val durationMillis: Long = 0,
    val mimeType: String? = null,
    val displaySize: Size? = null,
    val byteSize: Long? = null,
    val hasAudio: Boolean? = null,
) {
    fun thumbnailSizeDp(): Size {
        val video = kind == ChatMediaKind.VIDEO
        val size = displaySize ?: return Size(158, if (video) 106 else 140)
        val scale = minOf(158.0 / size.width, 210.0 / size.height)
        val minimumSide = if (video) 64 else 1
        return Size((size.width * scale).roundToInt().coerceAtLeast(minimumSide),
            (size.height * scale).roundToInt().coerceAtLeast(minimumSide))
    }
}

internal const val maxChatVideoBytes = 29L * 1024 * 1024
private const val maxChatImageBytes = 5L * 1024 * 1024

internal fun ChatMediaKind.checkUploadSize(size: Long) {
    val limit = if (this == ChatMediaKind.VIDEO) maxChatVideoBytes else maxChatImageBytes
    if (size > limit) throw AppApi.ApiError(413, if (this == ChatMediaKind.VIDEO)
        "视频不能超过 29 MB，请选择较小的视频" else "图片不能超过 5 MB，请选择较小的图片")
}

internal fun ChatAttachment.checkSelectionSize(context: Context) {
    byteSize?.let { kind.checkUploadSize(it); return }
    val descriptor = context.contentResolver.openAssetFileDescriptor(uri, "r") ?: throw java.io.FileNotFoundException()
    descriptor.use {
        if (it.length >= 0) {
            kind.checkUploadSize(it.length)
        } else {
            it.createInputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                var size = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    size += n
                    kind.checkUploadSize(size)
                }
            }
        }
    }
}

internal fun checkChatVideoDuration(durationMillis: Long) {
    if (durationMillis <= 0) throw AppApi.ApiError(400, "无法读取视频时长，请重新选择")
    if (durationMillis > 5 * 60_000L) throw AppApi.ApiError(413, "视频不能超过 5 分钟，请裁剪后再上传")
}

internal fun ChatAttachment.prepareForUpload(context: Context): ChatAttachment {
    checkSelectionSize(context)
    if (kind == ChatMediaKind.VIDEO) return readVideoMetadata(context)
    val size = runCatching { imageSize(context, uri) }.getOrNull()
    return copy(displaySize = size ?: displaySize)
}

/** Check the selected source again at send time in case the provider changed it. */
internal fun ChatAttachment.readVideoMetadata(context: Context): ChatAttachment {
    val metadata = MediaMetadataRetriever()
    val measured = try {
        metadata.setDataSource(context, uri)
        val duration = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        val width = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        val height = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        val rotation = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        copy(durationMillis = duration?.takeIf { it > 0 } ?: durationMillis,
            displaySize = displaySize(width, height, rotation) ?: displaySize,
            hasAudio = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)?.let { it == "yes" })
    } catch (_: RuntimeException) {
        this
    } finally {
        metadata.release()
    }
    checkChatVideoDuration(measured.durationMillis)
    return measured
}

private fun imageSize(context: Context, uri: Uri): Size? {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    val rotation = runCatching {
        resolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees }
    }.getOrNull() ?: 0
    return displaySize(bounds.outWidth, bounds.outHeight, rotation)
}

private fun displaySize(width: Int, height: Int, rotation: Int): Size? {
    if (width <= 0 || height <= 0) return null
    return if (rotation % 180 != 0) Size(height, width) else Size(width, height)
}

internal object ChatMediaPicker {
    fun open(activity: AppCompatActivity, kind: ChatMediaKind, result: ActivityResultLauncher<Intent>) {
        PictureSelector.create(activity).openGallery(kind.selectorMode)
            .setImageEngine(GlideImageEngine)
            .setLanguage(LanguageConfig.CHINESE)
            .setSelectorUIStyle(style(activity, kind))
            .setAttachViewLifecycle(EdgeToEdgeGallery(activity.isDarkTheme))
            .setImageSpanCount(if (kind == ChatMediaKind.IMAGE) 4 else 3)
            .setSelectionMode(SelectModeConfig.SINGLE)
            .isDirectReturnSingle(true)
            .isDisplayCamera(false)
            .isFilterSizeDuration(false)
            .isGif(true)
            .forResult(result)
    }

    fun attachment(data: Intent?): ChatAttachment? {
        val media = PictureSelector.obtainSelectorList(data).firstOrNull() ?: return null
        val kind = when {
            PictureMimeType.isHasVideo(media.mimeType) -> ChatMediaKind.VIDEO
            PictureMimeType.isHasImage(media.mimeType) -> ChatMediaKind.IMAGE
            else -> return null
        }
        val collection = if (kind == ChatMediaKind.VIDEO) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val path = Uri.parse(media.path.orEmpty())
        val uri = when {
            path.scheme == ContentResolver.SCHEME_CONTENT -> path
            media.id > 0 -> ContentUris.withAppendedId(collection, media.id)
            else -> return null
        }
        return ChatAttachment(uri, media.fileName.orEmpty().ifBlank { kind.label }, kind, media.duration, media.mimeType,
            displaySize(media.width, media.height, 0), media.size.takeIf { it > 0 })
    }

    private fun style(context: Context, kind: ChatMediaKind) = PictureSelectorStyle().apply {
        val dark = context.isDarkTheme
        val page = context.getColor(R.color.page_background)
        val surface = context.getColor(R.color.card_background)
        val ink = if (dark) Color.WHITE else 0xff202735.toInt()
        selectMainStyle = SelectMainStyle().apply {
            statusBarColor = surface
            navigationBarColor = page
            mainListBackgroundColor = page
            isDarkStatusBarBlack = !dark
        }
        titleBarStyle = TitleBarStyle().apply {
            titleDefaultText = if (kind == ChatMediaKind.IMAGE) "全部照片" else "全部视频"
            titleBackgroundColor = surface
            titleTextColor = ink
            titleCancelTextColor = ink
            if (!dark) {
                titleLeftBackResource = com.luck.picture.lib.R.drawable.ps_ic_black_back
                titleDrawableRightResource = com.luck.picture.lib.R.drawable.ps_ic_grey_arrow
            }
        }
        albumWindowStyle = AlbumWindowStyle().apply {
            albumAdapterItemBackground = R.color.card_background
            albumAdapterItemTitleColor = ink
        }
    }

    private class EdgeToEdgeGallery(private val dark: Boolean) : IBridgeViewLifecycle {
        override fun onViewCreated(fragment: Fragment, view: View, savedInstanceState: Bundle?) {
            val window = fragment.requireActivity().window
            val grid = view.findViewById<RecyclerView>(com.luck.picture.lib.R.id.recycler)
            grid?.clipToPadding = false
            ViewCompat.setOnApplyWindowInsetsListener(view) { root, insets ->
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
                // PictureSelector already reserves the status-bar space in its title layout.
                root.setPadding(bars.left, 0, bars.right, 0)
                grid?.setPadding(0, 0, 0, bars.bottom)
                insets
            }
            view.doOnPreDraw {
                // Apply after PictureSelector finishes setting its window flags.
                WindowCompat.setDecorFitsSystemWindows(window, false)
                window.styleNavigationBar(dark)
                ViewCompat.requestApplyInsets(view)
            }
        }

        override fun onDestroy(fragment: Fragment) = Unit
    }

    private object GlideImageEngine : ImageEngine {
        override fun loadImage(context: Context, url: String, imageView: ImageView) {
            enableZoom(imageView)
            Glide.with(imageView).load(url).into(imageView)
        }

        override fun loadImage(context: Context, imageView: ImageView, url: String, maxWidth: Int, maxHeight: Int) {
            enableZoom(imageView)
            Glide.with(imageView).load(url).override(maxWidth, maxHeight).into(imageView)
        }

        private fun enableZoom(imageView: ImageView) {
            if (imageView is PhotoView) {
                imageView.setZoomable(true)
                imageView.setScaleLevels(1f, 2f, 4f)
            }
        }

        override fun loadAlbumCover(context: Context, url: String, imageView: ImageView) {
            loadGridImage(context, url, imageView)
        }

        override fun loadGridImage(context: Context, url: String, imageView: ImageView) {
            Glide.with(imageView).load(url).centerCrop().into(imageView)
        }

        override fun pauseRequests(context: Context) = Glide.with(context).pauseRequests()

        override fun resumeRequests(context: Context) = Glide.with(context).resumeRequests()
    }
}

internal class ChatMediaThumbnail(context: Context) : FrameLayout(context) {
    private val image = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
    private val imageRequests = Glide.with(context)
    private val duration = TextView(context).apply {
        setTextColor(Color.WHITE)
        typeface = AppTypography.face(context, 650)
        textSize = 10f
        setPaddingRelative(dp(6), dp(4), dp(6), dp(4))
        background = shaped(0xbb000000.toInt(), dp(6))
    }
    private var videoPlayButton: ImageButton? = null
    private val importLabel by lazy {
        TextView(context).apply {
            gravity = Gravity.CENTER
            textSize = 11f
            setTextColor(Color.WHITE)
            typeface = AppTypography.face(context, 650)
            text = "添加失败，点按重试"
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = shaped(0xc2000000.toInt(), dp(12))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }
    private val importProgress by lazy { ChatVideoProgressView(context) }
    private var importOverlay: FrameLayout? = null
    private var previewDescription = ""

    private fun progressOverlay(): FrameLayout = importOverlay ?: FrameLayout(context).also {
        it.addView(importProgress, LayoutParams(dp(52), dp(52), Gravity.CENTER))
        it.addView(importLabel, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        importOverlay = it
    }

    init {
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, dp(10).toFloat())
            }
        }
        clipToOutline = true
        addView(image, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(duration, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
            setMargins(dp(6), dp(6), dp(6), dp(6))
        })
    }

    fun bind(media: ChatAttachment, description: String, videoStatus: ChatVideoImport.Status?, onClick: () -> Unit) {
        val video = media.kind == ChatMediaKind.VIDEO
        previewDescription = description
        duration.isVisible = video && media.durationMillis > 0
        loadThumbnail(media.uri)
        setOnClickListener { onClick() }
        if (video) {
            val seconds = (media.durationMillis / 1_000).coerceAtLeast(0)
            duration.text = (seconds / 60).toString() + ":" + (seconds % 60).toString().padStart(2, '0')
            val button = videoPlayButton ?: createPlayButton().also { videoPlayButton = it }
            button.contentDescription = description
            button.setOnClickListener { onClick() }
            showVideoImport(videoStatus)
        } else {
            videoPlayButton?.isVisible = false
            hideVideoImport()
            contentDescription = description
        }
    }

    fun clear() {
        imageRequests.clear(image)
        hideVideoImport()
        videoPlayButton?.apply {
            isVisible = false
            setOnClickListener(null)
            contentDescription = null
        }
        setOnClickListener(null)
        isClickable = false
        contentDescription = null
    }

    fun showVideoImport(update: ChatVideoImport.Status?) {
        val ready = update == null || update is ChatVideoImport.Status.Ready
        videoPlayButton?.isVisible = ready
        isClickable = ready || update == ChatVideoImport.Status.Failed
        if (ready) {
            hideVideoImport()
            contentDescription = null
            if (update is ChatVideoImport.Status.Ready && image.drawable == null) loadThumbnail(update.attachment.uri)
            return
        }
        progressOverlay().isVisible = true
        importLabel.isVisible = update == ChatVideoImport.Status.Failed
        if (update is ChatVideoImport.Status.Copying) {
            importProgress.update(update.percent)
            contentDescription = update.percent?.let { "添加视频 ${it}%" } ?: "正在添加视频"
        } else {
            importProgress.hide()
            contentDescription = importLabel.text
        }
    }

    fun finishUpload(video: Boolean) {
        if (importOverlay?.isVisible != true) return
        hideVideoImport()
        videoPlayButton?.isVisible = video
        isClickable = true
        contentDescription = if (video) null else previewDescription
    }

    fun showUpload(percent: Int?) {
        videoPlayButton?.isVisible = false
        isClickable = false
        progressOverlay().isVisible = true
        importLabel.isVisible = false
        importProgress.update(percent)
        contentDescription = percent?.let { "上传中 $it%" } ?: "正在上传附件"
    }

    private fun loadThumbnail(uri: Uri) {
        imageRequests.asBitmap().load(uri)
            .override(layoutParams.width, layoutParams.height).fitCenter().into(image)
    }

    private fun createPlayButton() = ImageButton(context).apply {
        scaleType = ImageView.ScaleType.CENTER
        setPadding(0, 0, 0, 0)
        setImageDrawable(ProfileIcon.PLAY.drawable(Color.WHITE, dp(13)))
        background = RippleDrawable(ColorStateList.valueOf(0x33ffffff), shaped(0xa6000000.toInt(), dp(13)), null)
        addView(this, LayoutParams(dp(26), dp(26), Gravity.CENTER))
    }

    private fun hideVideoImport() {
        importOverlay?.let {
            importProgress.hide()
            it.isVisible = false
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
}

private fun shaped(fill: Int, radiusPx: Int) = GradientDrawable().apply {
    cornerRadius = radiusPx.toFloat()
    setColor(fill)
}
