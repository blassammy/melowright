package com.versucher.melowright

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View

/** Full screen settings as a normal app screen. StripService builds the page. */
class SettingsActivity : Activity() {
    private var page: View? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = 0xFF0B0C0E.toInt()
        window.navigationBarColor = 0xFF0B0C0E.toInt()
        attach(0)
    }

    private fun attach(n: Int) {
        val s = StripService.inst
        if (s != null) {
            val v = s.fullPage { finish() }
            page = v
            setContentView(v)
            return
        }
        if (n == 0) startForegroundService(Intent(this, StripService::class.java))
        if (n < 30) window.decorView.postDelayed({ if (!isDestroyed && !isFinishing) attach(n + 1) }, 100)
        else finish()
    }

    override fun onResume() {
        super.onResume()
        StripService.inst?.fullResume()
    }

    override fun onDestroy() {
        page?.let { StripService.inst?.fullClosed(it) }
        super.onDestroy()
    }
}
