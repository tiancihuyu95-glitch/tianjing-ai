package com.fantui.app

import android.app.Application
import android.app.Activity
import android.os.Bundle

class KRApplication : Application(), Application.ActivityLifecycleCallbacks {
    internal val messageInbox by lazy { ProfileMessageInbox(this) }
    private var startedActivities = 0

    init {
        application = this
    }

    override fun onCreate() {
        super.onCreate()
        AppAppearance.restore(this)
        AccountApi.restore(this)
        ChatReceiptJob.schedule(this)
        registerActivityLifecycleCallbacks(this)
        val announcements = AnnouncementPopups(this)
        registerActivityLifecycleCallbacks(announcements)
        registerActivityLifecycleCallbacks(AndroidUpdatePrompts(this, announcements::pauseForUpdate))
    }

    override fun onActivityStarted(activity: Activity) {
        if (startedActivities++ == 0) ChatMembershipCheck.foreground()
    }
    override fun onActivityResumed(activity: Activity) {
        AccountRestriction.resumed(activity)
        ChatReplyTasks.resumed(activity)
        if (activity !is AccountBanActivity && PrivacyConsent.hasAccepted(this)) {
            ChatReceiptJob.resumed(this)
            ChatSendDiagnostics.resume(this)
            messageInbox.start()
            if (AccountApi.token(this).isEmpty()) GuestFeedbackReceipts.start() else GuestFeedbackReceipts.stop()
        }
    }
    override fun onActivityStopped(activity: Activity) {
        if (--startedActivities == 0) {messageInbox.stop();GuestFeedbackReceipts.stop()}
    }
    override fun onActivityCreated(activity: Activity, state: Bundle?) {}
    override fun onActivityPaused(activity: Activity) {
        ChatReplyTasks.paused(activity)
        AccountRestriction.paused(activity)
    }
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}

    companion object {
        lateinit var application: Application
    }
}
