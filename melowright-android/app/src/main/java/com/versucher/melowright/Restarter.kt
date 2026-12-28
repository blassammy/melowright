package com.versucher.melowright

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class Restarter : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent?) {
        schedule(c, 600000L)
        Starter.ensure(c)
        try { c.startForegroundService(Intent(c, StripService::class.java)) }
        catch (e: Exception) { android.util.Log.e("SStrip", "restart fail: " + e) }
    }

    companion object {
        fun cancel(c: Context) {
            val am = c.getSystemService(AlarmManager::class.java)
            val pi = PendingIntent.getBroadcast(
                c, 0, Intent(c, Restarter::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            am.cancel(pi)
            pi.cancel()
        }

        fun schedule(c: Context, delay: Long) {
            val am = c.getSystemService(AlarmManager::class.java)
            val pi = PendingIntent.getBroadcast(
                c, 0, Intent(c, Restarter::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val at = System.currentTimeMillis() + delay
            try { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
            catch (e: SecurityException) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
        }
    }
}
