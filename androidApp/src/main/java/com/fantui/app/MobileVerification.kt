package com.fantui.app

import androidx.appcompat.app.AppCompatActivity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import cn.fly.verify.PreVerifyCallback
import cn.fly.verify.FlyVerify
import cn.fly.verify.VerifyCallback
import cn.fly.verify.common.exception.VerifyException
import cn.fly.verify.datatype.VerifyResult

internal object MobileVerification {
    private const val TAG = "TianjingCarrier"
    private val main = Handler(Looper.getMainLooper())
    private var phoneKey = ""
    private var preparing: CarrierDataLine? = null
    private var displayedLineCheck: ((Boolean) -> Boolean)? = null
    private var authorizing = false
    private var pendingAuthorization: (() -> Boolean)? = null
    private val listeners = mutableListOf<(Result<Unit>) -> Unit>()

    private fun configure(context: Context, done: (Result<Unit>) -> Unit) {
        val app = context.applicationContext
        if (!PrivacyConsent.hasAccepted(app)) {
            done(Result.failure(IllegalStateException("请先阅读并同意隐私政策")))
            return
        }
        Log.i(TAG, "phone config requested")
        AccountApi.async({ AccountApi.carrierAppKey() }) { result ->
            result.fold({ key ->
                Log.i(TAG, "phone config received")
                done(runCatching {
                    check(key.isNotBlank()) { "本机号码登录尚未启用" }
                    if (phoneKey != key) {
                        FlyVerify.init(app, key, null)
                        FlyVerify.submitPolicyGrantResult(true)
                        phoneKey = key
                    }
                })
            }, {
                Log.w(TAG, "phone config failed type=${it.javaClass.simpleName} http=${(it as? AppApi.ApiError)?.status}")
                done(Result.failure(IllegalStateException("登录配置获取失败，请检查网络后重试")))
            })
        }
    }

    fun checkDisplayedLine(focused: Boolean) = displayedLineCheck?.invoke(focused) == true
    val isAuthorizing get() = authorizing

    private fun sdkFailure(stage: String, error: VerifyException?): IllegalStateException {
        val code = error?.code
        // Some carrier plugins put their result code in the nested exception text.
        // Only retain the numeric service code. The raw response may contain identifiers.
        val causes = generateSequence<Throwable>(error) { it.cause }.take(5).toList()
        val details = causes.mapNotNull { it.message } + listOfNotNull(error?.extraDesc, error?.inner?.message)
        val responseCode = Regex("""(?i)(?:resultCode|errorCode|errCode|code|错误码)[^a-zA-Z0-9]{1,12}(-?[0-9]{3,8})(?![0-9])""")
        val carrierCode = details.asSequence().flatMap { responseCode.findAll(it) }
            .map { it.groupValues[1] }.firstOrNull { it != code.toString() }
            ?: error?.inner?.code?.toString()
            ?: details.asSequence().mapNotNull { Regex("""(?<![0-9a-zA-Z])(10[0-9]{4}|20[0-9]{4})(?![0-9a-zA-Z])""").find(it)?.value }.firstOrNull()
        Log.w(TAG, "$stage failed code=$code carrier=$carrierCode causes=${causes.joinToString { it.javaClass.simpleName }}")
        // A carrier can supply a description without a second numeric code.
        val diagnosticTerms = listOf("签名", "包名", "未配置", "未开通", "未授权", "无权限", "初始化",
            "参数", "超时", "流量", "网络", "网关", "证书", "未找到", "无法访问", "切换", "频繁",
            "appid", "appkey", "signature", "timeout", "not found", "network", "carrier config", "permission",
            "UnknownHostException", "SocketTimeoutException", "SSLHandshakeException", "NoClassDefFoundError")
        val matches = diagnosticTerms.filter { term -> details.any { it.contains(term, ignoreCase = true) } }
        if (matches.isNotEmpty()) Log.i(TAG, "carrier diagnostic terms: ${matches.joinToString()}")
        val reason = when (code) {
            6119002 -> "设备未识别到可用 SIM 卡"
            6119004 -> "运营商未检测到可用的移动数据通道"
            6119005 -> "秒验服务未收到隐私授权"
            6119127 -> "中国移动预取号失败"
            6119128 -> "中国联通预取号失败"
            6119129 -> "中国电信预取号失败"
            6119170 -> "秒验应用审核或包名签名校验未通过"
            else -> stage + "失败"
        }
        val codes = listOfNotNull(code?.toString(), carrierCode).joinToString(" / ")
        return IllegalStateException(if (codes.isEmpty()) reason else "$reason（$codes）")
    }

    fun prepare(context: Context, ready: ((Result<Unit>) -> Unit)? = null) {
        val line = CarrierDataLine.read(context)
        line.issue?.let { ready?.invoke(Result.failure(IllegalStateException(it))); return }
        val pendingLine = preparing
        if (pendingLine != null) {
            if (ready != null) listeners.add { result ->
                if (pendingLine == line && line == CarrierDataLine.read(context)) ready(result)
                else prepare(context, ready)
            }
            return
        }
        if (ready != null) listeners.add(ready)
        preparing = line
        val start = SystemClock.elapsedRealtime()
        var completed = false
        var timeout: Runnable? = null
        fun finish(result: Result<Unit>) {
            if (completed) return
            completed = true
            timeout?.let(main::removeCallbacks)
            preparing = null
            Log.i(TAG, "preparation success=${result.isSuccess} elapsedMs=${SystemClock.elapsedRealtime() - start}")
            val callbacks = listeners.toList()
            listeners.clear()
            callbacks.forEach { it(result) }
        }
        configure(context) { configured ->
            if (configured.isFailure) { finish(configured); return@configure }
            if (CarrierDataLine.read(context) != line) {
                finish(Result.failure(IllegalStateException("流量卡状态已改变")))
                return@configure
            }
            timeout = Runnable {
                Log.w(TAG, "carrier prefetch timed out")
                finish(Result.failure(IllegalStateException("运营商取号超时，请稍后重试")))
            }.also { main.postDelayed(it, 15_000) }
            Log.i(TAG, "carrier prefetch started")
            runCatching {
                FlyVerify.preVerify(object : PreVerifyCallback() {
                    override fun onComplete(data: Void?) { main.post { finish(Result.success(Unit)) } }
                    override fun onFailure(error: VerifyException?) { main.post {
                        finish(Result.failure(sdkFailure("运营商预取号", error)))
                    } }
                })
            }.onFailure {
                Log.w(TAG, "prefetch invocation failed type=${it.javaClass.simpleName}")
                finish(Result.failure(IllegalStateException("秒验服务暂时无法启动")))
            }
        }
    }

    fun cancelPendingAuthorization(isActive: () -> Boolean) {
        if (pendingAuthorization !== isActive) return
        pendingAuthorization = null
        authorizing = false
    }

    fun authorize(activity: AppCompatActivity, isActive: () -> Boolean, onManual: () -> Unit,
                  onDataDisabled: () -> Unit, onCancel: () -> Unit, onError: (String) -> Unit, onLogin: (releaseCarrierPage: () -> Unit) -> Unit,
                  beforeNavigation: (proceed: () -> Unit) -> Unit = { proceed -> proceed() }) {
        if (authorizing) return
        authorizing = true
        fun reportCarrierError(line: CarrierDataLine, reason: String) {
            if (line.dataDisabled) onDataDisabled() else onError(reason)
        }
        val requestedLine = CarrierDataLine.read(activity)
        pendingAuthorization = isActive
        fun handlePreparation(prepared: Result<Unit>) {
            if (pendingAuthorization !== isActive) return
            pendingAuthorization = null
            if (!isActive()) { authorizing = false; return }
            val liveLine = CarrierDataLine.read(activity)
            if (liveLine != requestedLine && liveLine.issue == null) {
                authorizing = false
                authorize(activity, isActive, onManual, onDataDisabled, onCancel, onError, onLogin, beforeNavigation)
                return
            }
            if (prepared.isFailure || liveLine.issue != null) {
                authorizing = false
                reportCarrierError(liveLine, liveLine.issue ?: prepared.exceptionOrNull()?.localizedMessage ?: "获取本机号码失败")
                return
            }

            var finished = false
            var exchanging = false
            var invalidated = false
            fun finish(onHostGone: () -> Unit = {}, action: () -> Unit) {
                if (finished) return
                finished = true
                displayedLineCheck = null
                main.post {
                    authorizing = false
                    if (!activity.isFinishing && !activity.isDestroyed) action() else onHostGone()
                }
            }
            fun checkLine(focused: Boolean): Boolean {
                val current = CarrierDataLine.read(activity)
                if (current != requestedLine) invalidated = true
                if (invalidated && focused && !finished) {
                    finish {
                        activity.whenCarrierHostFocused {
                            val line = CarrierDataLine.read(activity)
                            val issue = line.issue
                            if (issue != null) reportCarrierError(line, issue)
                            else authorize(activity, isActive, onManual, onDataDisabled, onCancel, onError, onLogin)
                        }
                    }
                    FlyVerify.finishOAuthPage()
                }
                return !invalidated
            }
            displayedLineCheck = ::checkLine
            runCatching {
                CarrierLoginAppearance.apply(activity)
                FlyVerify.otherLoginAutoFinishOAuthPage(true)
                FlyVerify.autoFinishOAuthPage(false)
                FlyVerify.verify(object : VerifyCallback() {
                    override fun onOtherLogin() { main.post { if (!exchanging) finish(action = onManual) } }
                    override fun onUserCanceled() { main.post { if (!exchanging) finish(action = onCancel) } }
                    override fun onFailure(error: VerifyException?) {
                        main.post {
                            if (!exchanging) finish {
                                FlyVerify.finishOAuthPage()
                                reportCarrierError(CarrierDataLine.read(activity), sdkFailure("运营商授权", error).message.orEmpty())
                            }
                        }
                    }
                    override fun onComplete(data: VerifyResult) {
                        main.post {
                            if (finished || exchanging || !checkLine(true)) return@post
                            exchanging = true
                            // Stop observing once the operator has authorized this specific line.
                            displayedLineCheck = null
                            Log.i(TAG, "carrier authorization complete; exchanging token")
                            val handoff = CarrierLoginHandoff(activity, FlyVerify.getAuthPageActivity(), FlyVerify::finishOAuthPage)
                            AccountApi.async({ AccountApi.loginByCarrier(activity.applicationContext, data.token, data.opToken, data.operator) }) { result ->
                                Log.i(TAG, "server login success=${result.isSuccess} http=${(result.exceptionOrNull() as? AppApi.ApiError)?.status}")
                                handoff.whenRequestEnds {
                                    finish(onHostGone = handoff::close) {
                                        result.fold({ onLogin(handoff::close) }, { error ->
                                            handoff.close()
                                            onError(error.localizedMessage ?: "登录失败，请重试")
                                        })
                                    }
                                }
                            }
                        }
                    }
                })
            }.onFailure { finish {
                FlyVerify.finishOAuthPage()
                reportCarrierError(CarrierDataLine.read(activity), "暂时无法打开本机号码登录")
            } }
        }
        prepare(activity) { result ->
            if (pendingAuthorization !== isActive) return@prepare
            // The mobile-data notice provides its own reading time before opening SMS login.
            if (requestedLine.dataDisabled) handlePreparation(result)
            else beforeNavigation { handlePreparation(result) }
        }
    }
}
