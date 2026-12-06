package com.fantui.app

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveFilmReplyTest {
    @Test fun rendersFirstSceneBeforeLaterSectionsAndCommitsItExactlyOnce() {
        val reply = LiveFilmReply()
        val opening = "### 基本信息\n```text\n开头\n```"
        val overview = "\n\n### 剧情结构\n```text\n转折\n```"
        val scene = "### 第01段\n```text\n当时说的话\n```"
        reply.accept(ReplyChunk.Body(opening))
        scene.chunked(3).forEach { reply.accept(ReplyChunk.Scene(it)) }
        assertEquals(opening + "\n\n" + scene, reply.visible.toString())
        reply.accept(ReplyChunk.Body(overview))
        reply.accept(ReplyChunk.Commit)
        assertEquals(opening + "\n\n" + scene, reply.visible.toString())
        reply.accept(ReplyChunk.Body("\n\n" + scene))
        assertEquals(opening + overview + "\n\n" + scene, reply.visible.toString())
        assertEquals(1, reply.revision)
    }

    @Test fun plainChatStreamsOnlyResultText() {
        val reply = LiveFilmReply()
        reply.accept(ReplyChunk.Body("正文"))
        reply.accept(ReplyChunk.Body("继续"))
        assertEquals("正文继续", reply.visible.toString())
    }
}
