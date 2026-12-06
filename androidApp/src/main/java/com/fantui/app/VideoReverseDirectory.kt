package com.fantui.app

import org.json.JSONObject

internal object VideoReverseDirectory {
    // Keep the original shortcut when more agents are added. IDs survive edits and renames.
    fun defaultEntry() = load().minByOrNull { it.videoReverseId.toLong() }

    private fun load() = AppApi.list(AppApi.videoReverse).objects().map(::entry)

    fun detail(id: String): ModelTemplate {
        try {
            return entry(AppApi.request("${AppApi.videoReverse}/$id"))
        } catch (error: AppApi.ApiError) {
            // Older servers publish individual entries through the catalog only.
            if (error.status != 404) throw error
            return load().firstOrNull { it.videoReverseId == id } ?: throw error
        }
    }

    private fun entry(row: JSONObject): ModelTemplate {
        val bindings = row.optJSONArray("models")?.objects() ?: listOfNotNull(row.optJSONObject("model"))
        val models = row.modelDisplayInfo() ?: bindings.map { TemplateModelInfo(it.getString("modelId"), source = it.optString("providerId")) }
        val id = row.getString("id")
        val avatar = AccountApi.versionedImageUrl(row.optString("avatarUrl"), "${AppApi.videoReverse}/$id/avatar")
        return ModelTemplate(
            cover = R.drawable.tab_video_filled, title = row.getString("title"), format = "",
            description = row.getString("message"), badge = "",
            coverUrl = avatar,
            groupName = "视频反推", models = models, videoReverseId = id,
        )
    }
}
