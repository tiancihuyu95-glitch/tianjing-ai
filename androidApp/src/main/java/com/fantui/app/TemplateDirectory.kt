package com.fantui.app

import android.content.Context
import android.util.AtomicFile
import androidx.core.util.readText
import androidx.core.util.writeText
import org.json.JSONObject
import java.io.File
import java.io.IOException

internal data class TemplateSection(val key: String, val title: String, val templates: List<ModelTemplate>)

internal object TemplateDirectory {
    val builtIn = ModelTemplateCategory.entries.map { TemplateSection(it.name, it.title, it.templates) }

    const val OVERVIEW = "overview"
    data class SearchEntry(val template: ModelTemplate, val keywords: String, val groupId: String)

    class Snapshot(val data: JSONObject) {
        private val groups = data.getJSONArray("groups").objects()
        val entries = data.getJSONArray("items").objects().map { row ->
            val template = parseTemplate(row)
            val keywords = buildList {
                add(template.title)
                add(template.description)
                add(template.format)
                add(template.groupName)
                row.optJSONArray("badges")?.objects()?.forEach { add(it.optString("label")) }
            }.joinToString(" ")
            SearchEntry(template, keywords, if (row.isNull("groupId")) "" else row.getString("groupId"))
        }
        val sections: List<TemplateSection>

        init {
            val templates = entries.map { it.template }
            val byGroup = entries.groupBy({ it.groupId }, { it.template })
            val names = linkedMapOf<String, String>()
            groups.forEach { names[it.getString("id")] = it.getString("name") }
            byGroup.forEach { (id, rows) -> names.putIfAbsent(id, rows.first().groupName) }
            val trend = names.entries.firstOrNull { it.value == "趋势爆款" || it.value == "趋势" }
            sections = buildList {
                add(TemplateSection(OVERVIEW, trend?.value ?: "趋势", templates))
                names.forEach { (id, title) ->
                    if (id != trend?.key) add(TemplateSection(id, title, byGroup[id].orEmpty()))
                }
            }
        }
    }

    private data class Listener(val cached: (Snapshot) -> Unit, val done: (Result<Snapshot>) -> Unit)
    private val listeners = mutableListOf<Listener>()
    private var current: Snapshot? = null

    // All listeners are attached and notified on the main thread. One refresh serves list and search together.
    fun load(context: Context, cached: (Snapshot) -> Unit, done: (Result<Snapshot>) -> Unit) {
        val loading = listeners.isNotEmpty()
        listeners += Listener(cached, done)
        val previous = current
        previous?.let(cached)
        if (loading) return
        val file = AtomicFile(File(context.cacheDir, "template-catalog-v1-${AppApi.url("").hashCode()}.json"))
        if (previous != null) {
            refresh(file, previous)
            return
        }
        AccountApi.async({ Snapshot(JSONObject(file.readText())) }) { result ->
            current = result.getOrNull()
            current?.let { snapshot -> listeners.toList().forEach { it.cached(snapshot) } }
            refresh(file, current)
        }
    }

    private fun refresh(file: AtomicFile, previous: Snapshot?) {
        AccountApi.async({
            val old = previous?.data
            val groups = AppApi.checkedList(AppApi.templateGroups, old?.optString("groupTag"))
            val items = AppApi.checkedList(AppApi.templates, old?.optString("itemTag"))
            if (groups == null && items == null) return@async checkNotNull(previous)
            val data = JSONObject()
                .put("groups", groups?.rows ?: old!!.getJSONArray("groups"))
                .put("items", items?.rows ?: old!!.getJSONArray("items"))
                .put("groupTag", groups?.etag ?: old!!.optString("groupTag"))
                .put("itemTag", items?.etag ?: old!!.optString("itemTag"))
            val encoded = data.toString()
            if (previous != null && encoded == previous.data.toString()) return@async previous
            Snapshot(data).also {
                try {
                    file.writeText(encoded)
                } catch (_: IOException) {
                    // Keep serving the fresh snapshot from memory if disk storage is full.
                }
            }
        }) { result ->
            result.onSuccess { current = it }
            val waiting = listeners.toList()
            listeners.clear()
            waiting.forEach { it.done(result) }
        }
    }

    fun detail(template: ModelTemplate): ModelTemplate = if (template.videoReverseId.isNotEmpty()) {
        VideoReverseDirectory.detail(template.videoReverseId)
    } else parseTemplate(AppApi.request("${AppApi.templates}/${template.id}"))

    private fun parseTemplate(row: JSONObject): ModelTemplate {
        val assets = row.optJSONArray("assets")
        val cover = (0 until (assets?.length() ?: 0)).map { assets!!.getJSONObject(it) }
            .firstOrNull { it.optString("role") == "cover" }?.optString("url").orEmpty()
        val badge = row.optJSONArray("badges")?.optJSONObject(0)
        val models = row.modelDisplayInfo() ?: row.optJSONArray("models")?.let { ids ->
            List(ids.length()) { TemplateModelInfo(ids.getString(it)) }
        }.orEmpty()
        return ModelTemplate(R.drawable.model_cover_01, row.getString("title"),
            row.optString("cornerLabel"), row.optString("subtitle"),
            badge?.optString("label").orEmpty(),
            row.getString("id"), if (cover.startsWith("/")) AppApi.url(cover) else cover,
            row.optString("cornerColor", "#BD4D0B"), badge?.optString("color", "#FFEFC7") ?: "#FFEFC7",
            if (row.isNull("groupName")) "未分组" else row.getString("groupName"),
            row.optString("templateVersion", "1.0"), models)
    }
}


internal fun JSONObject.modelDisplayInfo(): List<TemplateModelInfo>? = optJSONArray("modelDetails")?.objects()?.map {
    val id = it.getString("modelId")
    TemplateModelInfo(id, it.optString("displayName").ifBlank { id }, it.optString("iconUrl"), it.optString("sourceName"))
}
