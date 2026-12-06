package com.fantui.app

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONObject
import java.util.UUID

internal class MembershipCheckoutActivity : AppCompatActivity() {
    companion object {
        fun open(context: Context, plan: ProfilePlan) {
            context.startActivity(Intent(context, MembershipCheckoutActivity::class.java)
                .putExtra("id", plan.id).putExtra("section", plan.section.name))
        }
    }
    private val planId by lazy { intent.getStringExtra("id").orEmpty() }
    private val member by lazy { intent.getStringExtra("section") == MembershipSection.PLANS.name }
    private val store by lazy { getSharedPreferences("payment_attempt", MODE_PRIVATE) }
    private lateinit var owner: String
    private lateinit var session: String
    private lateinit var page: CheckoutView
    private var draft: JSONObject? = null
    private var plan: ProfilePlan? = null
    private var coupon = ""
    private var quoted = -1L
    private var coupons = emptyList<String>()
    private var notices = emptyList<PurchaseNotice>()
    private var sheet: Dialog? = null
    private var accountId = ""
    private var busy = false
    private var checkOnReturn = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        session = AccountApi.token(this)
        accountId = AccountApi.profile(this).optString("userId")
        if (session.isEmpty() || accountId.isEmpty()) { finish(); return }
        owner = "$accountId:${intent.getStringExtra("section")}:$planId"
        draft = store.getString(owner, null)?.let(::JSONObject)
        coupon = draft?.optString("coupon") ?: state?.getString("coupon").orEmpty()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.styleLoginBars(isDarkTheme)
        window.setBackgroundDrawable(ColorDrawable(if (isDarkTheme) 0xff0d0e10.toInt() else 0xff3f444c.toInt()))
        page = CheckoutView(this, ::finish)
        setContentView(page)
        ViewCompat.setOnApplyWindowInsetsListener(page) { _, insets ->
            page.applyInsets(insets.getInsets(WindowInsetsCompat.Type.systemBars()))
            insets
        }
        AccountApi.onSignedOut(this) { finish() }
        when {
            draft == null -> loadOptions()
            orderNo.isNotEmpty() -> verify()
            else -> resumeCreation()
        }
    }

    private val orderNo get() = draft?.optString("orderNo").orEmpty()
    private fun persist(value: JSONObject?) {
        draft = value
        store.edit().apply { if (value == null) remove(owner) else putString(owner, value.toString()) }.apply()
    }
    private fun request(path: String, body: JSONObject? = null) = AccountApi.request(this, session, path, body)
    private fun <T> work(message: String, call: () -> T, retry: () -> Unit, success: (T) -> Unit) {
        if (busy) return
        busy = true
        page.status(message)
        AccountApi.async(call) { result ->
            if (isDestroyed || isFinishing || session != AccountApi.token(this)) return@async
            busy = false
            result.onSuccess(success).onFailure { error ->
                if (!member && error is AppApi.ApiError && error.status == 403) {
                    if (orderNo.isEmpty()) persist(null)
                    page.status(error.accountMessage(), "返回会员页", ::finish)
                } else page.status(error.accountMessage(), "重试", retry)
            }
        }
    }
    private data class Options(val catalog: MembershipCatalog, val coupons: List<String>)
    private fun loadOptions() {
        work("正在读取结算信息…", {
            val catalog = MembershipCatalog.load()
            val wallet = if (member) request(AppApi.coupons).getJSONArray("items").objects()
                .filter { it.getBoolean("available") }.map { it.getString("code") } else emptyList()
            Options(catalog, wallet)
        }, ::loadOptions) { options ->
            plan = (if (member) options.catalog.plans else options.catalog.products).find { it.id == planId }
            if (plan == null) { page.status("该商品已下架", "返回", ::finish); return@work }
            coupons = options.coupons
            notices = options.catalog.notices
            if (coupon !in coupons) coupon = ""
            quote()
        }
    }
    private fun quote() {
        if (!member) { quoted = plan!!.priceCents; showOptions(); return }
        work("正在计算价格…", { request(AppApi.quote, JSONObject().put("planId", planId).put("couponCode", coupon)) },
            ::loadOptions) { data ->
            quoted = data.getLong("payableCents")
            plan = plan?.copy(title = data.getString("planName"), days = data.getInt("durationDays"),
                bonus = data.getLong("bonusCredits"), priceCents = data.getLong("originalCents"))
            showOptions()
        }
    }
    private fun showOptions() {
        val product = plan ?: return
        page.order(product.title, product.group, member, product.days, product.bonus, accountId,
            product.features, product.priceCents, quoted)
        if (member && coupons.isNotEmpty()) {
            page.option("优惠码", coupon.ifBlank { "选择优惠码" }) {
                if (sheet?.isShowing == true) return@option
                sheet = page.choiceSheet("选择优惠码", (listOf("") + coupons).map {
                    CheckoutOption(it, it.ifBlank { "不使用优惠码" }, checked = it == coupon)
                }) { selected ->
                    if (selected != coupon) { coupon = selected; quote() }
                }
            }
        }
        if (member && notices.isNotEmpty()) page.option("购买须知", "查看") {
            if (sheet?.isShowing != true) sheet = PurchaseNoticeSheet(this, notices).also { it.show() }
        }
        page.payBar(quoted, if (quoted == 0L) "确认开通" else "确认支付") {
            if (quoted == 0L) beginOrder(product, "")
            else choosePayment(quoted) { method -> beginOrder(product, method) }
        }
    }

    private fun choosePayment(amount: Long, bound: String = "", selected: (String) -> Unit) {
        if (busy || sheet?.isShowing == true) return
        val picker = page.paymentSheet(amount, selected)
        sheet = picker
        fun load() {
            picker.loading()
            AccountApi.async({
                AppApi.list("${AppApi.payments}/providers").objects()
                    .map { it.getString("provider") }.distinct()
                    .filter { (it == "alipay" || it == "wechat") && (bound.isEmpty() || it == bound) }
            }) { result ->
                if (!picker.isShowing || isFinishing || isDestroyed || session != AccountApi.token(this)) return@async
                result.onSuccess { methods ->
                    if (methods.isEmpty()) picker.retry(if (bound.isEmpty()) "暂无可用的支付方式" else "原订单的支付方式暂不可用", ::load)
                    else picker.methods(methods)
                }.onFailure { picker.retry(it.accountMessage(), ::load) }
            }
        }
        load()
    }

    private fun beginOrder(product: ProfilePlan, method: String) {
        if (busy || draft != null) return
        persist(JSONObject().put("requestId", UUID.randomUUID().toString()).put("coupon", coupon)
            .put("provider", method).put("expected", quoted).put("days", product.days).put("credits", product.bonus))
        createOrder()
    }
    private fun resumeCreation() = page.status("上次下单结果待确认", "查询原订单", ::createOrder)
    private fun createOrder() {
        val saved = draft ?: return
        val body = JSONObject().put("requestId", saved.getString("requestId"))
        if (member) body.put("planId", planId).put("couponCode", saved.getString("coupon"))
        else body.put("productId", planId)
        work("正在创建订单…", {
            try { request(if (member) AppApi.membershipOrders else AppApi.rechargeOrders, body) }
            catch (error: AppApi.ApiError) {
                if (error.status in listOf(400,404,409,422)) return@work JSONObject().put("rejected", error.message)
                throw error
            }
        }, ::createOrder) { order ->
            if (order.has("rejected")) {
                persist(null)
                page.status(order.getString("rejected"), "重新选择", ::loadOptions)
                return@work
            }
            val amount = order.getLong("payableCents")
            val expectedDays = saved.optInt("days")
            val expectedCredits = saved.optLong("credits")
            saved.put("orderNo", order.getString("orderNo")).put("amount", amount)
            val days = order.optInt("durationDays")
            val credits = order.getLong(if (member) "bonusCredits" else "credits")
            persist(saved.put("days", days).put("credits", credits))
            if (amount != saved.getLong("expected") || days != expectedDays || credits != expectedCredits) {
                page.status("商品信息已更新，请核对订单", "查看订单", ::verify)
            } else if (order.optString("status") == "paid") settled() else launch()
        }
    }
    private fun launch() {
        val saved = draft ?: return
        val method = if (saved.optLong("amount") == 0L) "" else saved.optString("provider")
        if (method.isEmpty() && saved.optLong("amount") > 0) { verify(); return }
        val number = orderNo
        work("正在发起支付…", { request("${AppApi.payments}/$number/launch", JSONObject().put("provider", method)) },
            ::verify) { data ->
            if (data.getString("status") == "paid") { settled(); return@work }
            page.status("订单待支付", "查询支付结果", ::verify)
            if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return@work
            if (method == "wechat") {
                checkOnReturn = true
                val args = data.getJSONObject("wechat")
                work("正在打开微信…", { NativePayment.wechat(this, args) }, ::verify) {
                    page.status("请在微信中完成支付", "查询支付结果", ::verify)
                    if (!checkOnReturn) verify()
                }
            } else {
                work("正在打开支付宝…", { com.alipay.sdk.app.PayTask(this).payV2(data.getString("orderString"), true) }, ::verify) { verify() }
            }
        }
    }
    private fun verify() {
        val number = orderNo
        if (number.isBlank()) return
        work("正在查询订单…", { request("${AppApi.payments}/$number/refresh", JSONObject()) }, ::verify) { order ->
            when (order.getString("status")) {
                "paid" -> settled()
                "pending" -> showPending(order)
                else -> { persist(null); page.status("订单已结束", "返回套餐", ::finish) }
            }
        }
    }
    private fun showPending(order: JSONObject) {
        val saved = draft ?: return
        val amount = order.getLong("payableCents")
        val bound = order.optString("provider")
        persist(saved.put("amount", amount).put("provider", bound))
        page.order(order.getString("title"), "", member, saved.optInt("days"), order.getLong("credits"),
            accountId, emptyList(), amount, amount)
        page.orderNumber(orderNo)
        page.option("订单状态", "待支付 · 刷新") { verify() }
        page.payBar(amount, if (amount == 0L) "确认开通" else "继续支付") {
            if (amount == 0L) launch() else choosePayment(amount, bound) { method ->
                persist(saved.put("provider", method))
                launch()
            }
        }
    }

    private fun settled() {
        persist(null)
        page.status(if (member) "会员已开通" else "算力已到账", "完成", ::finish)
        AccountApi.async({ AccountApi.refresh(this) }) {}
    }
    override fun onResume() {
        super.onResume()
        if (checkOnReturn) {
            checkOnReturn = false
            if (!busy) verify()
        }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("coupon", coupon)
    }
    override fun onDestroy() {
        sheet?.dismiss()
        super.onDestroy()
    }
}
