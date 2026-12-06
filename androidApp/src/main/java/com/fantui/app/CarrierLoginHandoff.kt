package com.fantui.app

import android.app.Activity
import androidx.appcompat.app.AppCompatActivity

/** Keep the home screen covered until the account destination has taken over. */
internal class CarrierLoginHandoff(
    private val host: AppCompatActivity,
    carrierPage: Activity?,
    private val closeCarrierPage: () -> Unit,
) {
    private val hostCover = AccountProgressLayer(host, R.string.account_logging_in).apply {
        id = R.id.account_request_progress
        background = LoginBackdrop(host.isDarkTheme)
        attachForRequest()
    }
    private val carrierProgress = carrierPage?.takeIf { it !== host && !it.isFinishing && !it.isDestroyed }?.let {
        AccountProgressLayer(it, R.string.account_logging_in).apply { attachForRequest() }
    }

    fun whenRequestEnds(action: () -> Unit) {
        (carrierProgress?.takeIf { it.hasWindowFocus() } ?: hostCover).whenRequestEnds(action)
    }

    fun close() {
        carrierProgress?.dismiss()
        closeCarrierPage()
        hostCover.dismiss()
    }
}
