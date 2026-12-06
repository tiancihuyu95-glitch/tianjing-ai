package com.fantui.app

import androidx.annotation.DrawableRes
import java.util.Calendar

internal data class AboutChannel(
    val title: String, @DrawableRes val icon: Int, val url: String,
)

internal data class AboutConfig(
    val title: String, val content: String, val version: String,
    val copyright: String, val filing: String, val website: String, val channels: List<AboutChannel>,
) {
    val footer get() = listOf(copyright, filing).filter(String::isNotBlank).joinToString(" · ")

    companion object {
        fun load(): AboutConfig {
            val config = AppApi.request(AppApi.config)
            val basic = config.getJSONObject("basic")
            val about = config.getJSONObject("about")
            val name = basic.optString("appName").ifBlank { "天境AI" }
            val channels = listOf(
                AboutChannel("官方Q群", R.drawable.about_channel_qq, about.optString("qqGroupUrl")),
                AboutChannel("公众号", R.drawable.about_channel_wechat, about.optString("wechatArticleUrl")),
                AboutChannel("官方微博", R.drawable.about_channel_weibo, about.optString("weiboUrl")),
                AboutChannel("抖音", R.drawable.about_channel_douyin, about.optString("douyinUrl")),
            )
            return AboutConfig(
                about.optString("title").ifBlank { name },
                about.optString("content").ifBlank { "看懂画面，复刻灵感。" },
                basic.optString("versionName").ifBlank { BuildConfig.VERSION_NAME },
                about.optString("copyright").ifBlank { "© ${Calendar.getInstance().get(Calendar.YEAR)} $name" },
                basic.optString("filingNumber"), about.optString("websiteUrl"), channels,
            )
        }
    }
}
