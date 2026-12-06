package com.tianjing.ai.wxapi

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.tencent.mm.opensdk.modelbase.BaseReq
import com.tencent.mm.opensdk.modelbase.BaseResp
import com.tencent.mm.opensdk.openapi.IWXAPIEventHandler
import com.tencent.mm.opensdk.openapi.WXAPIFactory

class WXPayEntryActivity : Activity(), IWXAPIEventHandler {
    override fun onCreate(state: Bundle?) { super.onCreate(state); handle(intent) }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); handle(intent) }
    private fun handle(intent: Intent) {
        val id = getSharedPreferences("wechat_payment", MODE_PRIVATE).getString("appId", null)
        if (id.isNullOrBlank()) { finish(); return }
        val api = WXAPIFactory.createWXAPI(this, id, true)
        try { api.handleIntent(intent, this) } finally { api.detach(); finish() }
    }
    override fun onReq(req: BaseReq?) = Unit
    override fun onResp(resp: BaseResp?) = Unit // Checkout confirms the order with the server on return.
}
