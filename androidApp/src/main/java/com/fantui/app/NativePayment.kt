package com.fantui.app

import android.content.Context
import com.tencent.mm.opensdk.modelpay.PayReq
import com.tencent.mm.opensdk.openapi.WXAPIFactory
import org.json.JSONObject

internal object NativePayment {
    fun wechat(context: Context, data: JSONObject) {
        val id = data.getString("appId")
        val api = WXAPIFactory.createWXAPI(context.applicationContext, id, true)
        try {
            if (!api.isWXAppInstalled) throw AppApi.ApiError(0, "请先安装微信")
            context.getSharedPreferences("wechat_payment", Context.MODE_PRIVATE).edit().putString("appId", id).apply()
            val request = PayReq().apply {
                appId = id
                partnerId = data.getString("partnerId")
                prepayId = data.getString("prepayId")
                packageValue = data.getString("packageValue")
                nonceStr = data.getString("nonceStr")
                timeStamp = data.getString("timeStamp")
                sign = data.getString("sign")
            }
            if (!api.registerApp(id) || !api.sendReq(request)) throw AppApi.ApiError(0, "暂时无法打开微信支付")
        } finally { api.detach() }
    }
}
