package com.fantui.app

import java.net.SocketException
import org.junit.Assert.*
import org.junit.Test

class ResumableChatVideoTest {
    @Test fun acceptsExactly29MiBAndRejectsTheNextByte() {
        val limit = 29L * 1024 * 1024
        ChatMediaKind.VIDEO.checkUploadSize(limit)
        try {
            ChatMediaKind.VIDEO.checkUploadSize(limit + 1)
            org.junit.Assert.fail("oversized video accepted")
        } catch (e: AppApi.ApiError) {
            assertEquals(413, e.status)
            org.junit.Assert.assertTrue(e.message.orEmpty().contains("29 MB"))
        }
    }

    @Test fun requiresKnownDurationAndAcceptsExactlyFiveMinutes() {
        checkChatVideoDuration(300_000)
        checkChatVideoDuration(1)
        assertEquals(413, assertThrows(AppApi.ApiError::class.java) { checkChatVideoDuration(300_001) }.status)
        assertEquals(400, assertThrows(AppApi.ApiError::class.java) { checkChatVideoDuration(0) }.status)
    }

    @Test fun resumesAtServerOffsetWhenAPartOrAnAcknowledgementIsLost() {
        val original = ByteArray(4568508) { (it % 251).toByte() }
        val stored = java.io.ByteArrayOutputStream()
        stored.write(original, 0, 32768)
        var calls = 0
        val confirmed = mutableListOf<Long>()
        val delays = mutableListOf<Long>()
        uploadVideoParts(original.size.toLong(), 32768L,
            read = { offset, length -> original.copyOfRange(offset.toInt(), offset.toInt() + length) },
            send = { offset, part ->
                calls++
                if (calls == 1) throw SocketException("Broken pipe")
                if (offset == stored.size().toLong()) stored.write(part)
                if (calls == 2) throw SocketException("Connection reset")
                stored.size().toLong()
            }, progress = { confirmed += it }, wait = { delays += it }, clock = { 0L })
        assertArrayEquals(original, stored.toByteArray())
        assertTrue(confirmed.zipWithNext().all { it.first < it.second })
        assertEquals(original.size.toLong(), confirmed.last())
        assertEquals(listOf(400L, 800L), delays)
    }

    @Test fun stopsAfterBoundedRetriesAndPreservesBusinessErrors() {
        fun attempts(failure: java.io.IOException, expected: Int) {
            var calls = 0
            try {
                uploadVideoParts(50000L, 0, { _, n -> ByteArray(n) },
                    { _, _ -> calls++; throw failure }, { fail("unconfirmed progress") }, {})
                fail("must propagate failure")
            } catch (e: java.io.IOException) { assertSame(failure, e) }
            assertEquals(expected, calls)
        }
        attempts(SocketException("Broken pipe"), 5)
        attempts(AppApi.ApiError(403, "请开通会员"), 1)
    }
}
