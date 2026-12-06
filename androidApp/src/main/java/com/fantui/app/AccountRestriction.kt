package com.fantui.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

internal object AccountRestriction {
    private val main = Handler(Looper.getMainLooper())
    private val app get() = KRApplication.application
    private val prefs get() = app.getSharedPreferences("app_session", Context.MODE_PRIVATE)
    private var host: Activity? = null
    private var opening = false
    private var loginBan: JSONObject? = null
    val authenticated get() = AccountApi.token(app).isNotEmpty()

    fun current(): JSONObject? = if (authenticated)
        prefs.getString("accountBan", null)?.let { JSONObject(it) } else loginBan

    fun report(token: String, ban: JSONObject, login: Boolean = false) {
        main.post {
            if (token.isNotEmpty() && token == AccountApi.token(app)) {
                prefs.edit().putString("accountBan", ban.toString()).apply()
            } else if (login && !authenticated && (host is LoginActivity || host is AccountBanActivity)) {
                loginBan = ban
            } else return@post
            present()
        }
    }

    fun resumed(activity: Activity) {
        host = activity
        opening = false
        if (!authenticated && activity !is LoginActivity && activity !is AccountBanActivity) loginBan = null
        present()
    }
    fun paused(activity: Activity) { if (host === activity) host = null }
    fun forgetLogin() { loginBan = null }
    fun verified(token: String) {
        if (token == AccountApi.token(app)) prefs.edit().remove("accountBan").apply()
    }
    private fun present() {
        val activity = host ?: return
        val ban = current() ?: return
        if (activity is AccountBanActivity) { activity.display(ban); return }
        if (opening || activity.isFinishing || activity.isDestroyed) return
        opening = true
        activity.startActivity(Intent(activity, AccountBanActivity::class.java))
    }
}

internal class AccountBanActivity : AppCompatActivity() {
    private val main = Handler(Looper.getMainLooper())
    private val poll = Runnable { verify(false) }
    private lateinit var summary: TextView
    private lateinit var reason: TextView
    private lateinit var ends: TextView
    private var pending = false
    private val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).apply { timeZone = TimeZone.getTimeZone("Asia/Shanghai") }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ban = AccountRestriction.current() ?: run { finish(); return }
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(.55f)
        val dark = isDarkTheme
        val ink = if (dark) Color.WHITE else 0xff232329.toInt()
        val muted = if (dark) 0xffbcb5af.toInt() else 0xff716861.toInt()
        fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()
        fun rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
        fun label(size: Float, color: Int, weight: Int = 450) = TextView(this).apply {
            textSize=size; setTextColor(color); typeface=AppTypography.face(context, weight); includeFontPadding=false
        }
        fun row(top: Int = 0) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin=dp(top) }
        val card = LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(22),dp(18),dp(22),dp(18))
            background=rounded(if(dark) 0xff252425.toInt() else Color.WHITE,18)
        }
        card.addView(ImageView(this).apply {setImageResource(R.drawable.account_pause_badge); importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO},LinearLayout.LayoutParams(dp(70),dp(70)).apply { gravity=Gravity.CENTER_HORIZONTAL })
        card.addView(label(21f,ink,700).apply {text="账号已封禁";gravity=Gravity.CENTER},row(5))
        summary=label(13f,muted).apply {gravity=Gravity.CENTER}
        card.addView(summary,row(5))
        val panel=LinearLayout(this).apply {orientation=LinearLayout.VERTICAL;setPadding(dp(14),dp(14),dp(14),dp(14));background=rounded(if(dark) 0xff323030.toInt() else 0xfff8f5f2.toInt(),10)}
        panel.addView(label(11f,muted).apply{text="封禁原因"},row())
        reason=label(15f,ink);panel.addView(reason,row(4))
        panel.addView(label(11f,muted).apply{text="解封时间（北京时间）"},row(14))
        ends=label(15f,ink,650);panel.addView(ends,row(4))
        card.addView(panel,row(17))
        val signed=AccountRestriction.authenticated
        card.addView(label(15f,if(dark) Color.BLACK else Color.WHITE,650).apply {
            gravity=Gravity.CENTER; text=if(signed) "检查账号状态" else "返回登录"
            background=rounded(if(dark) 0xfff5ede7.toInt() else 0xff2c2927.toInt(),10)
            isFocusable=true;setOnClickListener { if(signed) verify(true) else leave() }
        }, LinearLayout.LayoutParams(MATCH_PARENT,dp(46)).apply {topMargin=dp(17)})
        if (signed) card.addView(label(13f,muted).apply {gravity=Gravity.CENTER;text="退出应用";isFocusable=true;setOnClickListener{leave()}},LinearLayout.LayoutParams(MATCH_PARENT,dp(42)))
        val scroll=ScrollView(this).apply { isVerticalScrollBarEnabled=false;addView(card) }
        val width=(resources.displayMetrics.widthPixels-dp(40)).coerceAtMost(dp(368))
        setContentView(FrameLayout(this).apply { setPadding(0,dp(20),0,dp(20));addView(scroll,FrameLayout.LayoutParams(width,WRAP_CONTENT,Gravity.CENTER)) })
        onBackPressedDispatcher.addCallback(this,object:OnBackPressedCallback(true){override fun handleOnBackPressed()=leave()})
        display(ban)
    }

    fun display(ban: JSONObject) {
        if (!::summary.isInitialized) return
        val days=ban.getInt("days")
        summary.text=(if(days==0) "永久封禁" else "封禁 ${days} 天")+"  ·  第 ${ban.getInt("sequence")} 次封禁"
        reason.text=ban.getString("reason")
        ends.text=if(days==0) "永久封禁，无自动解封时间" else format.format(Date(ban.getLong("endsAtMs")))
    }

    override fun onResume(){super.onResume(); if(AccountRestriction.authenticated) verify(false)}
    override fun onPause(){main.removeCallbacks(poll);super.onPause()}
    private fun verify(manual:Boolean) {
        val token=AccountApi.token(this)
        if (pending || token.isEmpty() || isFinishing) return
        pending=true
        AccountApi.async({AccountApi.request(applicationContext,token,AppApi.accountStatus,null)}) { response ->
            pending=false
            if(isDestroyed || isFinishing) return@async
            if(response.isSuccess || AccountApi.token(this)!=token) {
                AccountRestriction.verified(token);finish();return@async
            }
            if(manual) Toast.makeText(this,if ((response.exceptionOrNull() as? AppApi.ApiError)?.status==403) "账号仍在封禁中" else "状态查询失败，请重试",Toast.LENGTH_SHORT).show()
            if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                val until=AccountRestriction.current()?.optLong("endsAtMs") ?: 0
                val remaining=until-System.currentTimeMillis()
                main.removeCallbacks(poll);main.postDelayed(poll,if(remaining>0) remaining.coerceIn(1000L,30000L) else 30000L)
            }
        }
    }
    private fun leave(){ if(AccountRestriction.authenticated) finishAffinity() else {AccountRestriction.forgetLogin();finish()} }
}
