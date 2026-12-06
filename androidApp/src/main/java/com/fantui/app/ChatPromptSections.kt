package com.fantui.app

/** Incremental reader shared by live replies, saved messages and conversation previews. */
internal class ChatPromptSections(
    private val heading: (String) -> Unit,
    private val body: (String) -> Unit,
) {
    companion object {
        private val markdownHeading = Regex("""^#{1,6}\s+(.+)$""")
        private const val numbers = "一二三四五六七八九十百零〇两"
        private val numberedHeading = Regex("""^[$numbers]+[、：:.．]\s*\S.*$""")
        private val fence = Regex("""^(`{3,}|~{3,})\s*([\w.+#-]*)$""")
        private val textFormats = setOf("", "text", "txt", "plaintext", "markdown", "md")
        private const val shortHeading = 64

        fun plainText(text: String): String = buildString {
            var afterTitle = false
            val reader = ChatPromptSections({ title ->
                if (isNotEmpty()) append("\n\n")
                append(title)
                afterTitle = true
            }, { piece ->
                if (piece.isNotEmpty()) {
                    if (afterTitle) append('\n')
                    append(piece)
                    afterTitle = false
                }
            })
            reader.append(text)
            reader.finish()
        }

        fun preview(text: String): Pair<String, String> {
            var firstHeading = ""
            val content = StringBuilder()
            val reader = ChatPromptSections({ title ->
                if (firstHeading.isEmpty()) firstHeading = title
                if (content.isNotEmpty()) content.append('\n')
            }, { content.append(it) })
            reader.append(text)
            reader.finish()
            val lines = content.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
            val filmTitle = lines.firstOrNull()?.takeIf { it.startsWith("片名：") || it.startsWith("片名:") }
                ?.drop(3)?.trim().orEmpty()
            return if (filmTitle.isNotEmpty()) {
                filmTitle to lines.getOrNull(1).orEmpty()
            } else {
                firstHeading to lines.firstOrNull().orEmpty()
            }
        }

        private fun titleOf(line: String, explicitSections: Boolean): String? {
            val marked = markdownHeading.matchEntire(line)
            if (explicitSections && (marked == null || line.takeWhile { it == '#' }.length != 3)) return null
            val label = (marked?.groupValues?.get(1) ?: line).removeSurrounding("**").trim()
            return when {
                label.startsWith("标题：") || label.startsWith("标题:") -> label.drop(3).trim()
                marked != null -> label
                label.length > shortHeading -> null
                label.startsWith('【') && label.endsWith('】') -> label.substring(1, label.lastIndex)
                label.isNotBlank() && line.startsWith("**") && line.endsWith("**") -> label
                numberedHeading.matches(label) && label.none { it in "。！？；" } -> label
                else -> null
            }?.takeIf { it.isNotBlank() }
        }
    }

    private val prefix = StringBuilder()
    private var writing = false
    private var pendingBreaks = 0
    private var hasBody = false
    private var allowLanguageEcho = false
    // With explicit sections only a top-level ### starts another panel. Older replies
    // used Chinese outline headings instead, sometimes inside one outer text fence.
    private var explicitSections = false
    private var literalFence: String? = null

    fun append(chunk: String) {
        var offset = 0
        while (offset < chunk.length) {
            val lf = chunk.indexOf('\n', offset)
            val end = if (lf < 0) chunk.length else lf
            val part = chunk.substring(offset, end).replace("\r", "")
            if (writing) {
                if (part.isNotEmpty()) body(part)
            } else {
                prefix.append(part)
                if (lf < 0 && !couldBeMarker()) flushBody()
            }
            if (lf < 0) return
            endLine()
            offset = lf + 1
        }
    }

    fun finish() {
        if (prefix.isNotEmpty()) endLine()
    }

    // Ordinary prose streams immediately. Only a possible heading or delimiter waits for its newline.
    private fun couldBeMarker(): Boolean {
        val s = prefix.toString().trimStart(' ', '\t', '\uFEFF')
        if (s.isEmpty()) return true
        if (s[0] == '`' || s[0] == '~') return s.length <= 128
        if (allowLanguageEcho && "text".startsWith(s.trimEnd(), ignoreCase = true)) return true
        if (literalFence != null) return false
        if (s[0] == '#') {
            val level = s.takeWhile { it == '#' }.length
            if (explicitSections) return level <= 3 && (level == s.length || level == 3 && s[level].isWhitespace())
            return level <= 6 && (level == s.length || s[level].isWhitespace())
        }
        if (explicitSections) return false
        if ("标题：".startsWith(s) || "标题:".startsWith(s) || s.startsWith("标题：") || s.startsWith("标题:")) return true
        if (s.trimEnd().length > shortHeading && !s.startsWith("**标题")) return false
        if (s[0] in numbers) {
            val tail = s.dropWhile { it in numbers }
            return tail.isEmpty() || tail.first() in "、：:.．"
        }
        return s.startsWith('【') || "**".startsWith(s) || s.startsWith("**")
    }

    private fun endLine() {
        if (!writing) {
            val line = prefix.toString().trim().trimStart('\uFEFF').trimStart()
            val marker = fence.matchEntire(line)
            val literal = literalFence
            when {
                literal != null && marker != null && marker.groupValues[2].isEmpty() &&
                    marker.groupValues[1].startsWith(literal) -> literalFence = null
                allowLanguageEcho && line.equals("text", ignoreCase = true) -> allowLanguageEcho = false
                literal != null -> flushBody()
                marker != null -> {
                    val language = marker.groupValues[2].lowercase()
                    if (language !in textFormats || (explicitSections && !hasBody)) literalFence = marker.groupValues[1]
                    allowLanguageEcho = language in textFormats && !hasBody
                }
                line.isEmpty() -> if (hasBody) pendingBreaks++
                else -> {
                    val title = titleOf(line, explicitSections)
                    if (title == null) flushBody() else {
                        if (line.startsWith("### ") || line.startsWith("###\t")) explicitSections = true
                        heading(title)
                        pendingBreaks = 0
                        hasBody = false
                        allowLanguageEcho = true
                    }
                }
            }
        }
        if (writing) pendingBreaks = 1
        writing = false
        prefix.clear()
    }

    private fun flushBody() {
        if (pendingBreaks > 0) body("\n".repeat(pendingBreaks))
        body(prefix.toString())
        prefix.clear()
        pendingBreaks = 0
        hasBody = true
        allowLanguageEcho = false
        writing = true
    }
}
