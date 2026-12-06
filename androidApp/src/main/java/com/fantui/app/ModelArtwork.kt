package com.fantui.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.LruCache
import android.widget.ImageView
import com.bumptech.glide.Glide
import com.caverock.androidsvg.SVG
import java.lang.ref.WeakReference

internal object ModelArtwork {
    private val cache = LruCache<String, Bitmap>(72)
    private val pending = mutableMapOf<String, MutableList<WeakReference<ImageView>>>()

    fun bind(view: ImageView, modelId: String, url: String, size: Int, tint: Int) {
        val context = view.context
        val fallback = when {
            modelId.contains("qwen", true) -> context.getDrawable(R.drawable.template_model_qwen)
            modelId.contains("deepseek", true) -> context.getDrawable(R.drawable.agent_send_deepseek)
            else -> ProfileIcon.CUBE.drawable(tint, size)
        }
        Glide.with(view).clear(view)
        val key = "$size|$url"
        view.tag = key
        view.setImageDrawable(fallback)
        if (!url.startsWith("https://", true)) return
        if (!url.substringBefore('?').endsWith(".svg", true)) {
            Glide.with(view).load(url).override(size).placeholder(fallback).error(fallback).into(view)
            return
        }
        cache.get(key)?.let { view.setImageBitmap(it); return }
        val waiting = pending.getOrPut(key) { mutableListOf() }
        waiting += WeakReference(view)
        if (waiting.size > 1) return
        val app = context.applicationContext
        AccountApi.async({
            val glide = Glide.with(app)
            val target = glide.downloadOnly().load(url).submit()
            try {
                val file = target.get()
                require(file.length() in 1..524288)
                SVG.setInternalEntitiesEnabled(false)
                val svg = file.inputStream().use { SVG.getFromInputStream(it) }
                svg.documentWidth = size.toFloat()
                svg.documentHeight = size.toFloat()
                Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { svg.renderToCanvas(Canvas(it)) }
            } finally { glide.clear(target) }
        }) { result ->
            val views = pending.remove(key).orEmpty()
            result.onSuccess { bitmap ->
                cache.put(key, bitmap)
                for (ref in views) ref.get()?.takeIf { it.tag == key }?.setImageBitmap(bitmap)
            }
        }
    }
}
