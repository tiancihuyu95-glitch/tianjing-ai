package com.fantui.app

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import org.json.JSONArray
import org.json.JSONObject

// A guest has no account inbox. Only keep the opaque lookup keys for this installation.
internal object GuestFeedbackReceipts {
    private fun prefs(c: Context) = c.getSharedPreferences("guest_feedback", Context.MODE_PRIVATE)
    private fun keys(c: Context): List<String> {
        val a=JSONArray(prefs(c).getString("keys","[]"))
        return List(a.length()){ a.getString(it) }
    }
    @Synchronized fun remember(c:Context,key:String) {
        val list=(listOf(key)+keys(c)).distinct().take(100)
        prefs(c).edit().putString("keys",JSONArray(list).toString()).apply()
        main.post { main.removeCallbacks(check); sync() }
    }
    private fun read(c:Context):JSONArray {
        val list=keys(c)
        if(list.isEmpty()) return JSONArray()
        return AppApi.request(AppApi.feedback+"/receipts",JSONObject().put("keys",JSONArray(list))).getJSONArray("items")
    }
    fun open(activity:Activity) {
        AccountApi.async({read(activity.applicationContext)}) { response ->
            if(activity.isDestroyed || activity.isFinishing) return@async
            response.onSuccess { items ->
                val entries=List(items.length()){ i ->
                    val row=items.getJSONObject(i)
                    val reply=row.optString("reply").ifBlank { "待处理" }
                    row.getString("content")+"\n处理结果："+reply
                }
                AlertDialog.Builder(activity).setTitle("本机反馈记录").setMessage(entries.joinToString("\n\n").ifEmpty{"暂无反馈"}).setPositiveButton("完成",null).show()
            }.onFailure{Toast.makeText(activity,it.accountMessage(),Toast.LENGTH_SHORT).show()}
        }
    }

    private val main=Handler(Looper.getMainLooper())
    private var foreground=false
    private var pending=false
    private val check=Runnable { sync() }
    fun start(){ if(!foreground){ foreground=true;sync() } }
    fun stop(){ foreground=false;main.removeCallbacks(check) }
    private fun sync(){
        val app=KRApplication.application
        if(!foreground || pending || keys(app).isEmpty()) return
        pending=true
        AccountApi.async({read(app)}) { result ->
            pending=false
            if(!foreground) return@async
            result.onSuccess { items ->
                val handled=(0 until items.length()).map {items.getJSONObject(it)}.filter{!it.isNull("handledAt")}
                val newest=handled.maxOfOrNull {it.getString("handledAt")} ?: ""
                if(newest.isNotEmpty() && newest!=prefs(app).getString("lastNotice","")){
                    prefs(app).edit().putString("lastNotice",newest).apply()
                    Toast.makeText(app,"你的反馈已有回复，可在一键反馈中查看",Toast.LENGTH_LONG).show()
                }
            }
            main.removeCallbacks(check);main.postDelayed(check,60000L)
        }
    }
}
