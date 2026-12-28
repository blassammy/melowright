package com.versucher.melowright

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.view.Display
import android.graphics.Point
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/** Finds the top line of the bottom bar of the app on screen. Reads positions only, not text. */
class SnapService : AccessibilityService() {
    companion object {
        var running = false
        var inst: SnapService? = null
        var line = -1
        var onLine: () -> Unit = {}
    }

    private val h = Handler(Looper.getMainLooper())
    private var queued = false
    val gest by lazy { Gestures(this) }
    private var cur = ""
    private var lowSig = ""
    private val seen = HashMap<String, Int>()
    private val scan = Runnable {
        queued = false
        try { find() } catch (e: Exception) { android.util.Log.e("SStrip", "snap: " + e) }
    }

    override fun onServiceConnected() { running = true; inst = this; gest.apply(); queue() }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) { queue() }
    override fun onInterrupt() {}
    override fun onDestroy() {
        gest.off()
        inst = null
        running = false
        h.removeCallbacks(scan)
        line = -1
        onLine()
        super.onDestroy()
    }

    private fun queue() { if (!queued) { queued = true; h.postDelayed(scan, 250) } }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun find() {
        if (!getSharedPreferences("p", MODE_PRIVATE).getBoolean("tsnap", false)) return
        val root = rootInActiveWindow ?: return
        if (root.packageName == packageName) return
        val size = Point()
        getSystemService(WindowManager::class.java).defaultDisplay.getRealSize(size)
        var floor = size.y
        val r = Rect()
        windows.forEach { w ->
            if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                w.getBoundsInScreen(r)
                if (r.top > size.y / 3 && r.height() > dp(100)) floor = r.top
            }
        }
        val id = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        val tol = (if (id > 0) resources.getDimensionPixelSize(id) else dp(47)) + dp(16)
        val found = ArrayList<Rect>()
        val info = ArrayList<String>()
        val slim = ArrayList<Rect>()
        val todo = java.util.ArrayDeque<AccessibilityNodeInfo>()
        todo.add(root)
        var n = 0
        while (todo.isNotEmpty() && n++ < 800) {
            val x = todo.poll() ?: break
            if (!x.isVisibleToUser) continue
            val c = x.className?.toString() ?: ""
            if (c.endsWith("RecyclerView") && !paged(x)) continue
            if (c.endsWith("ListView") ||
                (c.endsWith("ScrollView") && !c.endsWith("HorizontalScrollView"))) continue
            val b = Rect()
            x.getBoundsInScreen(b)
            if (b.width() >= size.x * 6 / 10 && b.width() < size.x * 99 / 100 && b.height() >= dp(24) &&
                b.top > size.y / 3 && b.top < floor - dp(24)) slim.add(b)
            if (b.width() >= size.x * 8 / 10 && b.height() >= dp(24) && b.height() <= size.y * 15 / 100 &&
                b.top > size.y / 3 && b.top < floor - dp(24) && b.bottom >= floor - tol) {
                found.add(b)
                info.add("y=${b.top}..${b.bottom} x=${b.left}..${b.right} $c ${x.viewIdResourceName}")
            }
            for (i in 0 until x.childCount) x.getChild(i)?.let { todo.add(it) }
        }
        var top = found.minOfOrNull { it.top } ?: -1
        val full = found.any { it.top == top && it.width() >= size.x * 99 / 100 }
        var inset = top >= 0 && !full
        if (full) slim.filter { it.top > top && it.top <= top + dp(12) }
            .minOfOrNull { it.top }?.let { top = it; inset = true }
        val key = root.packageName.toString() + ":" + top
        cur = key
        val shown = if (inset || top < 0) top else seen[key] ?: top
        if (shown != line) {
            line = shown
            android.util.Log.e("SStrip", "snap: " + root.packageName + " line=" + shown + " floor=" + floor)
            info.forEach { android.util.Log.e("SStrip", "snap:   " + it) }
            onLine()
            val t = top
            if (!inset && t >= 0 && seen[key] == null) h.postDelayed({ measure(key, t) }, 400)
        }
    }

    private fun paged(list: AccessibilityNodeInfo): Boolean {
        val box = Rect()
        list.getBoundsInScreen(box)
        val q = Rect()
        for (i in 0 until list.childCount) {
            val k = list.getChild(i) ?: continue
            if (!k.isVisibleToUser) continue
            k.getBoundsInScreen(q)
            if (q.width() >= box.width() * 9 / 10 && q.height() >= box.height() * 8 / 10) return true
        }
        return false
    }


    private fun measure(key: String, top: Int) {
        if (key != cur || Build.VERSION.SDK_INT < 30) return
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
            override fun onSuccess(s: AccessibilityService.ScreenshotResult) {
                val buf = s.hardwareBuffer
                val bmp = Bitmap.wrapHardwareBuffer(buf, s.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                buf.close()
                if (bmp == null || key != cur) return
                val y = edge(bmp, top)
                bmp.recycle()
                android.util.Log.e("SStrip", "snap: measured node=" + top + " visible=" + y)
                if (y > 0) { seen[key] = y; line = y; onLine() }
            }
            override fun onFailure(code: Int) { android.util.Log.e("SStrip", "snap: shot failed " + code) }
        })
    }

    private fun edge(b: Bitmap, top: Int): Int {
        for (y in top + 1..minOf(top + dp(12), b.height - 1)) {
            var hit = 0
            var all = 0
            var x = b.width * 15 / 100
            while (x < b.width * 85 / 100) {
                val a = b.getPixel(x, y - 1)
                val c = b.getPixel(x, y)
                if (Math.abs(Color.red(a) - Color.red(c)) + Math.abs(Color.green(a) - Color.green(c)) +
                    Math.abs(Color.blue(a) - Color.blue(c)) > 12) hit++
                all++
                x += 12
            }
            if (hit * 100 >= all * 85) return y
        }
        return -1
    }
}
