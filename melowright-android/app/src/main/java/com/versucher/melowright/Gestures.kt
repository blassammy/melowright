package com.versucher.melowright

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager

class Gestures(private val s: AccessibilityService) {
    private val wm = s.getSystemService(WindowManager::class.java)
    private val views = ArrayList<View>()
    private val h = Handler(Looper.getMainLooper())
    private val on get() = s.getSharedPreferences("p", 0).getBoolean("gest", false)
    private fun px(v: Int) = (v * s.resources.displayMetrics.density).toInt()

    private fun bar(hide: Boolean) {
        try { Settings.Global.putInt(s.contentResolver, "force_fsg_nav_bar", if (hide) 1 else 0) }
        catch (e: Exception) { android.util.Log.e("SStrip", "gest: $e") }
    }

    private fun clear() {
        views.forEach { try { wm.removeView(it) } catch (e: Exception) { } }
        views.clear()
    }

    fun apply() {
        clear()
        if (on) {
            add(px(16), -1, Gravity.LEFT, side(1))
            add(px(16), -1, Gravity.RIGHT, side(-1))
            add(-1, px(16), Gravity.BOTTOM, bottom())
        }
        bar(on)
    }

    fun off() {
        clear()
        if (on) bar(false)
    }

    private fun add(w: Int, ht: Int, g: Int, t: View.OnTouchListener) {
        val v = View(s)
        v.setOnTouchListener(t)
        val p = WindowManager.LayoutParams(w, ht, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT)
        p.gravity = g
        wm.addView(v, p)
        views.add(v)
    }

    private fun side(dir: Int): View.OnTouchListener {
        var x = 0f
        return View.OnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN) x = e.rawX
            if (e.actionMasked == MotionEvent.ACTION_UP && (e.rawX - x) * dir > px(40))
                s.performGlobalAction(GLOBAL_ACTION_BACK)
            true
        }
    }

    private fun bottom(): View.OnTouchListener {
        var y = 0f
        var lx = 0f
        var ly = 0f
        var armed = false
        var fired = false
        val hold = Runnable { fired = true; s.performGlobalAction(GLOBAL_ACTION_RECENTS) }
        return View.OnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { y = e.rawY; armed = false; fired = false }
                MotionEvent.ACTION_MOVE -> if (!fired && y - e.rawY > px(40) &&
                    (!armed || Math.hypot((e.rawX - lx).toDouble(), (e.rawY - ly).toDouble()) > px(8))) {
                    armed = true
                    lx = e.rawX
                    ly = e.rawY
                    h.removeCallbacks(hold)
                    h.postDelayed(hold, 350)
                }
                MotionEvent.ACTION_UP -> {
                    h.removeCallbacks(hold)
                    if (!fired && y - e.rawY > px(40)) s.performGlobalAction(GLOBAL_ACTION_HOME)
                }
                MotionEvent.ACTION_CANCEL -> h.removeCallbacks(hold)
            }
            true
        }
    }
}
