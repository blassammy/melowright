package com.versucher.melowright

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlin.concurrent.thread

class PairReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val text = RemoteInput.getResultsFromIntent(i)?.getCharSequence("t")?.toString() ?: return
        val done = goAsync()
        thread {
            val msg = try {
                val p = text.trim().split(Regex("\\s+"))
                if (Adb.get(c).pair("127.0.0.1", p[0].toInt(), p[1])) "Paired" else "Failed"
            } catch (e: Throwable) { "Failed: $e" }
            show(c, msg)
            done.finish()
        }
    }

    companion object {
        fun show(c: Context, msg: String) {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("pair", "Pairing", NotificationManager.IMPORTANCE_HIGH))
            val pi = PendingIntent.getBroadcast(c, 0, Intent(c, PairReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or (if (android.os.Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0))
            val action = Notification.Action.Builder(null, "Enter", pi)
                .addRemoteInput(RemoteInput.Builder("t").setLabel("port code").build()).build()
            nm.notify(77, Notification.Builder(c, "pair")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("ADB pairing")
                .setContentText(msg)
                .addAction(action).build())
        }
    }
}
