package com.fantui.app

internal sealed interface ReplyChunk {
    data class Body(val text: String) : ReplyChunk
    data class Scene(val text: String) : ReplyChunk
    object Commit : ReplyChunk
}

// Verified scenes can arrive before the overview that precedes them in the saved
// draft. Keep the scene readable until the final, identically worded copy arrives.
internal class LiveFilmReply {
    private val body = StringBuilder()
    private var preview: StringBuilder? = null
    private var awaitingCanonicalScenes = false
    var revision = 0
        private set
    val visible: CharSequence get() = preview ?: body

    fun accept(chunk: ReplyChunk) {
        when (chunk) {
            is ReplyChunk.Body -> {
                body.append(chunk.text)
                if (awaitingCanonicalScenes) {
                    preview = null
                    awaitingCanonicalScenes = false
                    revision++
                }
            }
            is ReplyChunk.Scene -> previewBuffer().append(chunk.text)
            ReplyChunk.Commit -> awaitingCanonicalScenes = preview != null
        }
    }

    private fun previewBuffer(): StringBuilder {
        preview?.let { return it }
        val combined = StringBuilder(body)
        if (combined.isNotEmpty()) {
            if (body.lineSequence().count { it.trimStart().startsWith("```") } % 2 == 1) {
                combined.append("\n```")
            }
            combined.append("\n\n")
        }
        preview = combined
        return combined
    }
}
