package com.fantui.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.security.MessageDigest

/** Keeps a user-initiated transfer and the live reply connection running while the screen is off. */
internal class ChatTransferService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val count = ChatReplyTasks.count
        val progress = ChatReplyNotifications.progress(this, count)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(PROGRESS_ID, progress, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else startForeground(PROGRESS_ID, progress)
        running = this
        requested = false
        if (count == 0) {
            stopSelfResult(startId)
        } else {
            // Bounded even if a provider stalls. Release as soon as the last transfer settles.
            val lock = wakeLock ?: getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Tianjing:ChatTransfer").also {
                    it.setReferenceCounted(false)
                    wakeLock = it
                }
            lock.acquire(30 * 60_000L)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (running === this) running = null
        wakeLock?.let { if (it.isHeld) it.release() }
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val PROGRESS_ID = 18061
        private var running: ChatTransferService? = null
        private var requested = false

        fun sync(context: Context, count: Int) {
            val service = running
            if (count == 0) {
                // If Android has not yet delivered onStartCommand, let it promote and immediately stop.
                if (service != null) { running = null; service.stopSelf() }
            } else if (service != null) {
                context.getSystemService(NotificationManager::class.java)
                    .notify(PROGRESS_ID, ChatReplyNotifications.progress(context, count))
            } else if (!requested) {
                try {
                    ContextCompat.startForegroundService(context, Intent(context, ChatTransferService::class.java))
                    requested = true
                } catch (_: IllegalStateException) {
                    // A restored history request can finish loading after the user leaves.
                    // Retry promotion on resume; the server still owns an accepted generation.
                }
            }
        }
    }
}

internal object ChatReplyNotifications {
    private const val RUNNING = "chat_transfers"
    private const val REPLIES = "chat_replies"
    const val OWNER = "chat.notification.owner"

    fun ownerKey(token: String): String = MessageDigest.getInstance("SHA-256")
        .digest(token.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    fun progress(c: Context, count: Int): Notification {
        val manager = c.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26)
            manager.createNotificationChannel(NotificationChannel(RUNNING, "对话任务进度", NotificationManager.IMPORTANCE_LOW))
        return NotificationCompat.Builder(c, RUNNING)
            .setSmallIcon(R.drawable.ic_inbox_notification)
            .setContentTitle(if (count > 1) "${count} 个对话任务进行中" else "对话任务进行中")
            .setContentText("上传和生成进度可在最近对话中查看")
            .setPriority(NotificationCompat.PRIORITY_LOW).setOnlyAlertOnce(true)
            .setProgress(0, 0, true).setOngoing(true).setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
    }

    fun complete(c: Context, token: String, template: ModelTemplate, row: RecentChat): Boolean {
        if (AccountApi.token(c) != token || !NotificationManagerCompat.from(c).areNotificationsEnabled()) return false
        val manager = c.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(REPLIES, "对话完成提醒", NotificationManager.IMPORTANCE_DEFAULT))
            if (manager.getNotificationChannel(REPLIES).importance == NotificationManager.IMPORTANCE_NONE) return false
        }
        val owner = ownerKey(token)
        val open = Intent(c, ModelTemplateChatActivity::class.java).apply {
            data = Uri.Builder().scheme("tianjing").authority("reply").appendPath(owner).appendPath(row.id).build()
            putExtra(OWNER, owner)
            putExtra("conversation", row.id)
            putExtra("conversationTitle", row.title.take(160))
            putExtra("template", template.copy(models = emptyList(), description = ""))
        }
        val tap = PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val note = NotificationCompat.Builder(c, REPLIES).setSmallIcon(R.drawable.ic_inbox_notification)
            .setContentTitle(if (template.videoReverseId.isNotEmpty()) "视频反推已完成" else "AI 回复已完成")
            .setContentText(row.title).setContentIntent(tap).setAutoCancel(true).setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
        return try { manager.notify("chat.reply.$owner.${row.id}", 1, note); true }
        catch (_: SecurityException) { false }
    }

    fun clear(c: Context, token: String) {
        val manager = c.getSystemService(NotificationManager::class.java)
        val prefix = "chat.reply.${ownerKey(token)}."
        manager.activeNotifications.filter { it.tag?.startsWith(prefix) == true }.forEach { manager.cancel(it.tag, it.id) }
    }
}
