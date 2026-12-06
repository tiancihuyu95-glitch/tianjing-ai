package com.fantui.app

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException

/** After Android reclaims the client, observe acknowledged messages without running the model again. */
internal class ChatReceiptJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = CoroutineScope(Dispatchers.Main).launch {
            reconcile(applicationContext)
            jobFinished(params, receipts(this@ChatReceiptJob).all.isNotEmpty())
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return receipts(this).all.isNotEmpty()
    }

    companion object {
        private const val JOB_ID = 18062
        private fun receipts(c: Context) = c.getSharedPreferences("chat_pending_receipts", Context.MODE_PRIVATE)

        private var foregroundCheck: Job? = null

        fun resumed(c: Context) {
            if (foregroundCheck?.isActive == true || receipts(c).all.isEmpty()) return
            foregroundCheck = CoroutineScope(Dispatchers.Main).launch { reconcile(c) }
            schedule(c)
        }

        private suspend fun reconcile(c: Context) {
            val prefs = receipts(c)
            val token = AccountApi.token(c)
            val owner = ChatReplyNotifications.ownerKey(token)
            for ((conversation, raw) in prefs.all) {
                val saved = runCatching { JSONObject(raw as String) }.getOrNull()
                if (token.isEmpty() || saved == null || saved.optString("owner") != owner ||
                    saved.optLong("expires") <= System.currentTimeMillis()) {
                    removeIfSame(c, conversation, raw as? String)
                    continue
                }
                if (ChatReplyTasks.find(token, conversation) != null) continue
                val mid = saved.getLong("message")
                val state = try {
                    withContext(Dispatchers.IO) {
                        val page = AccountApi.request(c, token,
                            "${AppApi.conversations}/$conversation/messages?after=${mid - 1}", null)
                        val message = page.getJSONArray("items").optJSONObject(0)
                        if (message?.optString("id") == mid.toString()) message.getString("replyState") else "gone"
                    }
                } catch (error: IOException) {
                    if (error is AppApi.ApiError && error.status in listOf(401, 403, 404)) "gone" else continue
                } catch (_: org.json.JSONException) { continue }
                if (state !in listOf("complete", "failed", "gone") || prefs.getString(conversation, null) != raw ||
                    token != AccountApi.token(c) || ChatReplyTasks.find(token, conversation) != null) continue
                if (state == "complete") {
                    val template = ModelTemplate(R.drawable.model_cover_01, saved.getString("template"), "", "", "",
                        id = saved.optString("templateId"), videoReverseId = saved.optString("videoReverseId"))
                    val row = RecentChat(conversation, saved.getString("title"), "", "", false, null,
                        template.title, template.id, template.videoReverseId)
                    val delivered = ChatReplyTasks.announce(token, template, row, true, recovering = true)
                    if (!delivered) continue
                }
                removeIfSame(c, conversation, raw as? String)
            }
        }

        fun remember(c: Context, token: String, row: RecentChat, mid: String) {
            val owner = ChatReplyNotifications.ownerKey(token)
            val receipt = JSONObject().put("owner", owner).put("message", mid.toLong()).put("title", row.title.take(160))
                .put("template", row.templateTitle.take(160)).put("templateId", row.templateId)
                .put("videoReverseId", row.videoReverseId).put("expires", System.currentTimeMillis() + 24 * 60 * 60_000L)
            receipts(c).edit().putString(row.id, receipt.toString()).apply()
            schedule(c)
        }

        fun schedule(c: Context) {
            if (receipts(c).all.isEmpty()) return
            val jobs = c.getSystemService(JobScheduler::class.java)
            if (jobs.getPendingJob(JOB_ID) == null) {
                jobs.schedule(JobInfo.Builder(JOB_ID, ComponentName(c, ChatReceiptJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(30_000L)
                    .setBackoffCriteria(30_000L, JobInfo.BACKOFF_POLICY_LINEAR).build())
            }
        }

        fun forget(c: Context, conversation: String) {
            receipts(c).edit().remove(conversation).apply()
            if (receipts(c).all.isEmpty()) c.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
        }

        fun signedOut(c: Context, token: String) {
            val owner = ChatReplyNotifications.ownerKey(token)
            for ((id, raw) in receipts(c).all) {
                if (runCatching { JSONObject(raw as String).optString("owner") }.getOrNull() == owner) forget(c, id)
            }
        }

        private fun removeIfSame(c: Context, conversation: String, raw: String?) {
            val prefs = receipts(c)
            if (prefs.getString(conversation, null) == raw) prefs.edit().remove(conversation).apply()
        }
    }
}
