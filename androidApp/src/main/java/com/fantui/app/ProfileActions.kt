package com.fantui.app

import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import com.fantui.app.ConfirmationDialog.Action
import java.util.Locale

internal class ProfileActions(
    private val owner: View,
    private val onModalChanged: () -> Unit,
) {
    private val context = owner.context
    private var active: Dialog? = null
    private var supportRequest = 0
    private var agreementLoading: AccountProgressLayer? = null
    val isModalOpen get() = active != null
    val isRedemptionOpen get() = active is RedemptionTicketDialog
    val accountId get() = AccountApi.profile(context).optString("userId")
    val hasAccount get() = AccountApi.token(context).isNotEmpty()
    val ipRegion get() = appRegionLabel(AccountApi.profile(context).optString("region"))
    val nickname: String get() = if (hasAccount) {
        AccountApi.profile(context).optString("name").ifBlank { "我的账号" }
    } else {
        context.getString(R.string.profile_login_now)
    }

    fun support() {
        val request = ++supportRequest
        AccountApi.async(SupportContact::load) { result ->
            if (request != supportRequest || !owner.isShown || !owner.isAttachedToWindow) return@async
            val contact = result.getOrElse {
                Toast.makeText(context, it.accountMessage(), Toast.LENGTH_SHORT).show()
                return@async
            }
            when {
                contact.mode == "thirdParty" && contact.url.isNotBlank() ->
                    if (!openActivity(Intent(Intent.ACTION_VIEW, Uri.parse(contact.url)))) info("联系客服", contact.url)
                contact.qr.isNotBlank() || contact.detail.isNotBlank() -> show(SupportCodeDialog(context, false, contact))
                else -> show(ConfirmationDialog(context, "联系客服\n可以在这里提交遇到的问题。",
                    primary = Action("填写反馈") { dialog -> dialog.dismiss(); owner.post { feedback() } },
                    secondary = Action("关闭")))
            }
        }
    }

    fun feedback() {
        context.startActivity(Intent(context, FeedbackActivity::class.java))
    }

    fun shareApp() {
        val name = context.getString(R.string.app_name)
        share("分享应用", "$name · 你的 AI 创作助手")
    }

    fun openAppPermissions() {
        openAppDetails("系统权限管理")
    }

    fun openNotificationSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val settings = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            if (openActivity(settings)) return
        }
        openAppDetails("推送通知设置")
    }

    fun info(title: String, message: String) {
        show(ConfirmationDialog(context, "$title\n$message", primary = Action("完成")))
    }

    fun confirm(message: String, button: String, onConfirmed: () -> Unit) {
        show(ConfirmationDialog(context, message, primary = Action("取消"),
            secondary = Action(button) { dialog ->
                dialog.dismiss()
                onConfirmed()
            }))
    }

    fun openAgreement(privacy: Boolean) {
        val activity = context as? androidx.appcompat.app.AppCompatActivity ?: return
        if (agreementLoading != null || !owner.isAttachedToWindow) return
        val layer = AccountProgressLayer(activity, R.string.membership_loading)
        agreementLoading = layer
        layer.attachForNavigation(::cancelAgreement)
        AccountApi.async({ AccountApi.agreement(privacy) }) { response ->
            if (agreementLoading !== layer) return@async
            layer.whenRequestEnds {
                if (agreementLoading !== layer) return@whenRequestEnds
                cancelAgreement()
                if (!owner.isAttachedToWindow || activity.isDestroyed || activity.isFinishing ||
                    !activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return@whenRequestEnds
                response.onSuccess { body ->
                    activity.startActivity(AgreementActivity.intent(activity, privacy, body))
                }.onFailure { Toast.makeText(activity, it.accountMessage(), Toast.LENGTH_SHORT).show() }
            }
        }
    }

    private fun cancelAgreement() {
        agreementLoading?.dismiss()
        agreementLoading = null
    }

    fun dismiss() {
        supportRequest++
        cancelAgreement()
        active?.dismiss()
    }

    fun redeemCode(onRedeemed: () -> Unit) {
        show(RedemptionTicketDialog(context, onRedeemed), dimAmount = 0.58f)
    }

    private fun share(title: String, text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        if (!openActivity(Intent.createChooser(send, title))) info(title, "当前设备没有可用的分享应用。")
    }

    private fun openAppDetails(title: String) {
        val settings = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null))
        if (!openActivity(settings)) {
            val name = context.getString(R.string.app_name)
            info(title, "请在系统设置的应用管理中选择$name。")
        }
    }

    private fun openActivity(intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

    private fun show(dialog: Dialog, dimAmount: Float? = null) {
        active?.dismiss()
        dialog.window?.apply {
            styleNavigationBar(context.isDarkTheme)
            if (dimAmount != null) setDimAmount(dimAmount)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        }
        active = dialog
        dialog.setOnDismissListener {
            if (active === dialog) {
                active = null
                onModalChanged()
            }
        }
        onModalChanged()
        dialog.show()
    }
}

// The API also supplies the full location to the admin user list. Format only the App label.
internal fun appRegionLabel(raw: String): String {
    val location = raw.trim()
    if (location.isEmpty()) return ""
    val area = location.removePrefix("中国 ").substringBefore(' ')
    if (area.endsWith("省") || area.endsWith("自治区") || area.endsWith("特别行政区") ||
        area in setOf("北京市", "上海市", "天津市", "重庆市")) return area
    if (location == "中国" || location.startsWith("中国 ")) return "中国"
    // Country names in the XDB can contain spaces, e.g. "United States California …".
    val country = regionCountries.firstOrNull { location == it || location.startsWith("$it ") }
    return country ?: "海外"
}

private val regionCountries by lazy {
    Locale.getISOCountries().map { Locale("", it).getDisplayCountry(Locale.ENGLISH) }
        .sortedByDescending { it.length }
}
