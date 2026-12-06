package com.fantui.app

import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatSendDiagnosticsTest {
    @Test fun transportErrorsAreReadableInChinese() {
        val pipe = IOException("write failed", SocketException("sendto failed: EPIPE (Broken pipe)"))
        assertEquals("broken_pipe", chatFailureReason(pipe))
        assertEquals("网络连接中断", chatFailureText(pipe))
        assertEquals("网络连接超时", chatFailureText(SocketTimeoutException()))
        assertEquals("暂时连不上服务器，请检查网络", chatFailureText(UnknownHostException()))
        assertEquals("服务繁忙", chatFailureText(AppApi.ApiError(503, "服务繁忙")))
        assertEquals("网络连接中断（排查编号 01234567-1234）",
            chatFailureText(ChatSendFailure("网络连接中断（排查编号 01234567-1234）", pipe)))
    }
}
