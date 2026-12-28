package com.versucher.melowright

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings

class MainActivity : Activity() {
    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        setIntent(i)
    }

    override fun onResume() {
        super.onResume()
        val d = intent?.data
        if (d?.scheme == "melowright") {
            intent.data = null
            val code = d.getQueryParameter("code")
            val app = applicationContext
            if (code != null) Thread { Spotify.exchange(app, code) }.start()
            else android.util.Log.e("SStrip", "auth denied: " + d.getQueryParameter("error"))
        }
        val cid = intent?.getStringExtra("cid")?.trim()
        if (!cid.isNullOrEmpty()) {
            intent.removeExtra("cid")
            startForegroundService(Intent(this, StripService::class.java))
            startActivity(Spotify.login(this, cid))
            finish()
            return
        }
        val nl = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?.contains(packageName) == true
        when {
            !Settings.canDrawOverlays(this) -> startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            !nl -> startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            else -> {
                startForegroundService(Intent(this, StripService::class.java).putExtra("fresh", true))
                startActivity(Intent(this, SettingsActivity::class.java))
                finish()
            }
        }
    }
}
