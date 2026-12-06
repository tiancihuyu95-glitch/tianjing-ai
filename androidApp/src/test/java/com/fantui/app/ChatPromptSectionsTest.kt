package com.fantui.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatPromptSectionsTest {
    private fun sections(chunks: List<String>): List<Pair<String, String>> {
        val sections = mutableListOf<Pair<String, StringBuilder>>()
        val reader = ChatPromptSections({ sections.add(it to StringBuilder()) }, {
            if (sections.isEmpty()) sections.add("" to StringBuilder())
            sections.last().second.append(it)
        })
        chunks.forEach(reader::append)
        reader.finish()
        return sections.map { (title, body) -> title to body.toString() }
    }

    private fun checkLiveAndSaved(reply: String, expected: List<Pair<String, String>>) {
        for (size in listOf(1, 2, 7, 19, reply.length)) assertEquals(expected, sections(reply.chunked(size)))
    }

    @Test fun oneFenceCanContainSeveralChapters() {
        val reply = "```text\r\n一、基本信息\r\n片名：雨过天晴\r\n类型：短片\r\n\r\n二、分段要求\r\n第一段 10 秒\r\n三、角色设定\r\n两位演员\r\n四、剧情结构\r\n相遇\r\n五、完整分段剧情与顺序对白\r\n甲：你好\r\n```"
        checkLiveAndSaved(reply, listOf(
            "一、基本信息" to "片名：雨过天晴\n类型：短片", "二、分段要求" to "第一段 10 秒",
            "三、角色设定" to "两位演员", "四、剧情结构" to "相遇", "五、完整分段剧情与顺序对白" to "甲：你好"
        ))
        assertEquals("雨过天晴" to "类型：短片", ChatPromptSections.preview(reply))
    }

    @Test fun headingsAfterPreambleAndSeparateFences() {
        val reply = "开场说明。\n\n### **角色参考图**\n```text\ntext\n第一行\n\n第二行\n```\n\n### 0–10秒\n```text\n推镜\n```"
        checkLiveAndSaved(reply, listOf("" to "开场说明。", "角色参考图" to "第一行\n\n第二行", "0–10秒" to "推镜"))
    }

    @Test fun onlyTripleHashHeadingsStartPanelsInExplicitReplies() {
        val reference = "1. 红色风筝\n2. 蓝色风筝"
        val segment = "【时间线与动作】\n一、起飞\n**镜头参数**\n标题：风过麦田\n## 镜头笔记\n#### 镜头编号\n人物与关系：两位放风筝的人"
        val end = "对白和音色：远处传来一声呼喊。"
        val parts = listOf("合并人物参考图提示词" to reference, "0–6秒｜本段6秒" to segment, "6–9秒｜本段3秒" to end)
        for (fenced in listOf(true, false)) {
            val reply = parts.joinToString("\n\n") { (heading, body) ->
                "### $heading\n\n" + if (fenced) "```text\n$body\n```" else body
            }
            checkLiveAndSaved(reply, parts)
        }
        checkLiveAndSaved("### 示例\n```text\n### 正文引用的标记\n```\n### 续段\n结束",
            listOf("示例" to "### 正文引用的标记", "续段" to "结束"))
    }

    @Test fun preservesUntitledBodyAndLiteralCode() {
        checkLiveAndSaved("普通回复", listOf("" to "普通回复"))
        checkLiveAndSaved("text", listOf("" to "text"))
        checkLiveAndSaved("标题：示例\n```python\n# comment\nprint('text')\n```", listOf("示例" to "# comment\nprint('text')"))
    }

    @Test fun handlesBracketsAndWrappedMarkdown() {
        checkLiveAndSaved("\uFEFF\n```markdown\n【基本信息】\n```text\n片名：示例\n```\n**剧情结构**\n```text\n动作\n```\n```",
            listOf("基本信息" to "片名：示例", "剧情结构" to "动作"))
    }

    @Test fun copiesAllTitlesAndBodiesInOrderAsPlainText() {
        val reply = "开场\n### 参考图\n```text\n一号风筝\n\n二号风筝\n```\n### 0–6秒\n镜头上移"
        assertEquals("开场\n\n参考图\n一号风筝\n\n二号风筝\n\n0–6秒\n镜头上移", ChatPromptSections.plainText(reply))
        assertEquals("一、资料\n风筝\n\n二、分镜\n远景", ChatPromptSections.plainText("```text\n一、资料\n风筝\n二、分镜\n远景\n```"))
        assertEquals("无标题的回复", ChatPromptSections.plainText("无标题的回复"))
    }

    @Test fun streamsBodyBeforeNewlineOrClosingFence() {
        val body = StringBuilder()
        val reader = ChatPromptSections({}, { body.append(it) })
        reader.append("```text\n一、基本信息\n片")
        assertEquals("片", body.toString())
        reader.append("名：示例\n``")
        assertEquals("片名：示例", body.toString())
        reader.append("`")
        reader.finish()
        assertEquals("片名：示例", body.toString())
    }
}
