package com.versucher.melowright

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.concurrent.thread

object Reserve {
    // Measured by StripService while "Auto height" is on: height in px, and true for the top edge.
    @Volatile var auto: Pair<Int, Boolean>? = null

    fun send(prefs: SharedPreferences, done: (Boolean) -> Unit) {
        val on = prefs.getBoolean("reson", false)
        val a = if (on && prefs.getBoolean("resauto", false)) auto else null
        val h = if (!on) 0 else a?.first ?: prefs.getInt("resh", 300)
        val pos = if (a?.second ?: prefs.getBoolean("restop", false)) "TOP" else "BOTTOM"
        thread {
            val ok = try {
                Socket().use { s ->
                    s.connect(InetSocketAddress("127.0.0.1", 47811), 500)
                    s.soTimeout = 1500
                    s.getOutputStream().write("SET $h $pos\n".toByteArray())
                    s.getInputStream().bufferedReader().readLine()?.startsWith("OK") == true
                }
            } catch (e: Exception) { false }
            Handler(Looper.getMainLooper()).post { done(ok) }
        }
    }

    fun box(c: Context, prefs: SharedPreferences, mk: (String) -> TextView): Pair<LinearLayout, () -> Unit> {
        val d = c.resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        val status = mk("Status: ...")
        val value = mk(prefs.getInt("resh", 300).toString())
        fun refresh() {
            send(prefs) { ok ->
                status.text = "Status: " + if (!ok) "not running"
                    else if (prefs.getBoolean("reson", false)) "active" else "off"
            }
        }
        val bar = SeekBar(c)
        bar.max = 55
        bar.progress = (prefs.getInt("resh", 300) - 50) / 10
        bar.progressTintList = android.content.res.ColorStateList.valueOf(Accent.color)
        bar.thumbTintList = android.content.res.ColorStateList.valueOf(Accent.color)
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) { value.text = (50 + p * 10).toString() }
            override fun onStartTrackingTouch(s: SeekBar) { s.parent.requestDisallowInterceptTouchEvent(true) }
            override fun onStopTrackingTouch(s: SeekBar) {
                prefs.edit().putInt("resh", 50 + s.progress * 10).apply()
                refresh()
            }
        })
        val row = LinearLayout(c)
        row.gravity = Gravity.CENTER_VERTICAL
        row.addView(mk("Height"), LinearLayout.LayoutParams(-2, px(34)))
        row.addView(bar, LinearLayout.LayoutParams(0, px(34), 1f))
        row.addView(value, LinearLayout.LayoutParams(-2, -2))
        val all = LinearLayout(c)
        all.orientation = LinearLayout.VERTICAL
        all.addView(row)
        all.addView(status)
        all.addView(mk("Pair").apply { setOnClickListener { PairReceiver.show(c, "Type: port code") } })
        refresh()
        all.addView(mk("Start").apply { setOnClickListener { status.text = "Starting..."; Starter.start(c) { m -> status.text = m; if (m == "Started") refresh() } } })
        val gest = mk("Gestures: " + if (prefs.getBoolean("gest", false)) "On" else "Off")
        gest.setOnClickListener {
            val s = SnapService.inst
            if (s == null) gest.text = "Turn on melowright snap in Accessibility"
            else {
                val on = !prefs.getBoolean("gest", false)
                prefs.edit().putBoolean("gest", on).apply()
                s.gest.apply()
                gest.text = "Gestures: " + if (on) "On" else "Off"
            }
        }
        all.addView(gest)
        return Pair(all, { refresh() })
    }
}
