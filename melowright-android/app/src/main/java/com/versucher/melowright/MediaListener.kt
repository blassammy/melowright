package com.versucher.melowright

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class MediaListener : NotificationListenerService() {
    override fun onListenerConnected() { live = this; sweep() }
    override fun onListenerDisconnected() { live = null }
    override fun onNotificationPosted(sbn: StatusBarNotification) { hide(sbn) }

    private fun sweep() {
        try { activeNotifications?.forEach { hide(it) } } catch (e: Exception) { android.util.Log.e("SStrip", "sweep: $e") }
    }

    private fun hide(s: StatusBarNotification) {
        if (s.packageName != "com.spotify.music") return
        if (!s.notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return
        if (!getSharedPreferences("p", Context.MODE_PRIVATE).getBoolean("hidecard", true)) return
        try { snoozeNotification(s.key, 3600000L) } catch (e: Exception) { android.util.Log.e("SStrip", "snooze: $e") }
    }

    companion object {
        @Volatile private var live: MediaListener? = null
        fun hideNow() { live?.sweep() }
    }
}
