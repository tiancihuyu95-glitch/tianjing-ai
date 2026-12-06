package com.fantui.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

internal object InboxNotifications {
    const val MESSAGE = "profile.inbox.message"
    const val ACCOUNT = "profile.inbox.account"
    private const val CHANNEL = "account_messages"
    private const val TAG = "tianjing_inbox"

    private fun manager(c: Context) = c.getSystemService(NotificationManager::class.java)
    private val soundAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private var foregroundTone: Ringtone? = null

    @androidx.annotation.RequiresApi(26)
    private fun channel(c: Context): NotificationChannel {
        val manager = manager(c)
        manager.getNotificationChannel(CHANNEL)?.let { return it }
        val channel = NotificationChannel(CHANNEL, "消息通知", NotificationManager.IMPORTANCE_DEFAULT).apply {
            setSound(Settings.System.DEFAULT_NOTIFICATION_URI, soundAttributes)
        }
        manager.createNotificationChannel(channel)
        return manager.getNotificationChannel(CHANNEL)
    }

    fun playForegroundSound(c: Context) {
        val audio = c.getSystemService(AudioManager::class.java)
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL ||
            audio.getStreamVolume(AudioManager.STREAM_NOTIFICATION) == 0 ||
            manager(c).currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) return

        val sound = if (Build.VERSION.SDK_INT >= 26) {
            val configured = channel(c)
            if (configured.importance < NotificationManager.IMPORTANCE_DEFAULT) return
            configured.sound ?: return
        } else Settings.System.DEFAULT_NOTIFICATION_URI
        if (sound == Settings.System.DEFAULT_NOTIFICATION_URI &&
            RingtoneManager.getActualDefaultRingtoneUri(c, RingtoneManager.TYPE_NOTIFICATION) == null) return
        if (foregroundTone?.isPlaying == true) return
        foregroundTone = RingtoneManager.getRingtone(c, sound)?.apply {
            audioAttributes = soundAttributes
            if (Build.VERSION.SDK_INT >= 28) isLooping = false
            play()
        }
    }

    fun show(c: Context, message: ProfileMessage) {
        if (!NotificationManagerCompat.from(c).areNotificationsEnabled()) {
            playForegroundSound(c)
            return
        }
        if (Build.VERSION.SDK_INT >= 26 && channel(c).importance == NotificationManager.IMPORTANCE_NONE) return
        val user = AccountApi.profile(c).optString("userId")
        if (user.isEmpty()) return
        val id = message.id.hashCode()
        val open = Intent(c, KuiklyRenderActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MESSAGE, message.id).putExtra(ACCOUNT, user)
        val tap = PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_inbox_notification)
            .setContentTitle(message.title).setContentText(message.content).setContentIntent(tap)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setAutoCancel(true).apply {
                if (Build.VERSION.SDK_INT < 26) setSound(Settings.System.DEFAULT_NOTIFICATION_URI)
            }.build()
        manager(c).notify(TAG, id, notification)
    }
    fun clear(c: Context) {
        manager(c).activeNotifications.filter { it.tag == TAG }.forEach { manager(c).cancel(TAG, it.id) }
    }
}
