package com.fantui.app

import android.content.Context
import android.util.AtomicFile
import androidx.core.util.readText
import androidx.core.util.writeText
import org.json.JSONObject
import java.io.File
import java.io.IOException

internal data class AgentModelKey(val source: String, val id: String)

private fun publisher(raw: String) = when (raw.trim().lowercase()) {
    "qwen", "qwen-domain-model" -> "Qwen"
    "deepseek-ai", "deepseek" -> "DeepSeek"
    "zai", "zhipu-ai", "thudm" -> "智谱 AI"
    "moonshot-ai", "moonshotai" -> "Moonshot AI"
    "minimaxai", "mini-max", "minimax" -> "MiniMax"
    "openai" -> "OpenAI"
    "google gemini" -> "Google"
    "claude" -> "Anthropic"
    else -> raw.trim().ifBlank { "其他厂商" }
}

// Some compatible gateways publish only an identifier. Explicit capability metadata wins.
private fun directoryKind(raw: String, id: String): String {
    if (raw.isNotBlank()) return raw
    val name = id.substringAfterLast('/').lowercase().removePrefix("[p]")
    return when {
        "embedding" in name -> "embedding"
        "rerank" in name -> "reranker"
        "image" in name || "nano-banana" in name -> "text-to-image"
        "video" in name -> "text-to-video"
        name.startsWith("claude-") || name.startsWith("deepseek-v") || name.startsWith("gemini-") ||
            name.startsWith("gpt-") || name.startsWith("grok-") -> "chat"
        else -> ""
    }
}

internal data class AgentDirectoryModel(val key: AgentModelKey, val title: String, val vendor: String,
    val source: String, val description: String, val icon: String, val kind: String,
    val tags: List<String>, val successRate: Int?, val modelCalls: Long, val channelRate: Int?, val channelChecks: Long) {
    private val capabilities = (tags + kind).joinToString(" ").lowercase()
    fun matchesCategory(category: String): Boolean = when (category) {
        "聊天" -> listOf("chat","llm","text-generation","multimodal","vision","对话","文本生成").any(capabilities::contains) || kind == "text"
        "图片" -> listOf("image","vision","图片","视觉","图像").any(capabilities::contains)
        "视频" -> listOf("video","视频").any(capabilities::contains)
        "音频" -> listOf("audio","speech","voice","音频","语音","音乐").any(capabilities::contains)
        else -> true
    }
    val typeLabel = when (kind.lowercase()) {
        "chat", "llm", "text-generation", "text" -> "对话"
        "text-to-image" -> "图像生成"
        "text-to-video" -> "视频生成"
        "text-to-speech" -> "语音合成"
        "speech-to-text" -> "语音识别"
        "embedding" -> "向量模型"
        "reranker" -> "重排序"
        "decision" -> "语义判断"
        else -> kind
    }
    val summary = description.ifBlank { (listOf(vendor,typeLabel,source) + tags).filter(String::isNotBlank).distinct().joinToString(" · ").ifBlank { key.id } }
    val searchable = (listOf(key.id, title, vendor, source, description, kind, typeLabel) + tags).joinToString(" ")
}

internal object AgentModelDirectory {
    private data class Snapshot(val etag: String, val models: List<AgentDirectoryModel>)
    private data class Listener(val cached: (List<AgentDirectoryModel>) -> Unit, val done: (Result<List<AgentDirectoryModel>>) -> Unit)
    private val listeners = mutableListOf<Listener>()
    private var current: Snapshot? = null

    private fun parse(data: JSONObject): Snapshot = Snapshot(data.optString("etag"), data.getJSONArray("items").objects().map { m ->
        val tags = m.optJSONArray("tags")
        AgentDirectoryModel(AgentModelKey(m.getString("providerId"), m.getString("modelId")), m.getString("name"),
            publisher(m.optString("vendor")), m.optString("source"), m.optString("description"), m.optString("icon"),
            directoryKind(m.optString("kind"), m.getString("modelId")), List(tags?.length() ?: 0) { tags!!.getString(it) }, if (m.isNull("successRate")) null else m.getInt("successRate"), m.optLong("modelCalls"),
            if (m.isNull("channelSuccessRate")) null else m.getInt("channelSuccessRate"), m.optLong("channelChecks"))
    })

    fun load(context: Context, cached: (List<AgentDirectoryModel>) -> Unit, done: (Result<List<AgentDirectoryModel>>) -> Unit) {
        listeners += Listener(cached, done)
        current?.models?.let(cached)
        if (listeners.size > 1) return
        val file = AtomicFile(File(context.cacheDir, "agent-models-${AppApi.url("").hashCode()}.json"))
        fun refresh() {
            val previous = current
            AccountApi.async({
                val latest = AppApi.checkedList(AppApi.agentModels, previous?.etag)
                if (latest == null) checkNotNull(previous) else {
                    val data = JSONObject().put("etag", latest.etag).put("items", latest.rows)
                    parse(data).also { try { file.writeText(data.toString()) } catch (_: IOException) { } }
                }
            }) { result ->
                result.onSuccess { current = it }
                val callbacks = listeners.toList()
                listeners.clear()
                callbacks.forEach { it.done(result.map(Snapshot::models)) }
            }
        }
        if (current != null) refresh() else AccountApi.async({ parse(JSONObject(file.readText())) }) { disk ->
            disk.onSuccess { current = it; listeners.toList().forEach { l -> l.cached(it.models) } }
            refresh()
        }
    }
}
