package com.fantui.app

import com.fantui.app.base.BasePager
import com.tencent.kuikly.core.annotations.Page
import com.tencent.kuikly.core.base.Color
import com.tencent.kuikly.core.base.ViewBuilder
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import com.tencent.kuikly.core.reactive.handler.observable
import com.tencent.kuikly.core.views.Text

enum class HomeTab(val label: String) {
    RECENT("最近对话"),
    VIDEO("视频反推"),
    MODELS("大模型"),
    COURSES("智能体"),
    PROFILE("我的"),
}

const val HOME_TAB_KEY = "homeTab"
const val HOME_TAB_SELECTED_EVENT = "homeTabSelected"

@Page("home", supportInLocal = true)
internal class HomePage : BasePager() {
    private var selectedTab by observable<HomeTab?>(null)

    override fun created() {
        super.created()
        selectedTab = HomeTab.entries.firstOrNull { it.name == pageData.params.optString(HOME_TAB_KEY) }
    }

    override fun onReceivePagerEvent(pagerEvent: String, eventData: JSONObject) {
        super.onReceivePagerEvent(pagerEvent, eventData)
        if (pagerEvent == HOME_TAB_SELECTED_EVENT) {
            HomeTab.entries.firstOrNull { it.name == eventData.optString(HOME_TAB_KEY) }?.let {
                selectedTab = it
            }
        }
    }

    override fun body(): ViewBuilder = {
        attr {
            backgroundColor(if (pagerData.isAndroid) Color.TRANSPARENT else Color(0xfff5f8fe))
            paddingTop(pagerData.statusBarHeight + 24f)
            paddingLeft(24f)
            paddingRight(24f)
        }
        Text {
            attr {
                text(this@HomePage.selectedTab?.label.orEmpty())
                fontSize(28f)
                fontWeightSemiBold()
                if (pagerData.isAndroid) fontFamily("AlimamaFangYuanTi")
                color(if (pagerData.isAndroid && this@HomePage.isNightMode()) Color(0xffe5efff) else Color(0xff172638))
            }
        }
    }
}
