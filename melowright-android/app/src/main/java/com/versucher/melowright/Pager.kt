package com.versucher.melowright

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout

/** Two pages, swipe left/right to switch (not endless). Sliders and color bars keep their own drags. */
class Pager(context: Context) : FrameLayout(context) {
    var page = 0
        private set
    var onPage: (Int) -> Unit = {}
    private val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var armed = false
    private var taken = false
    private var done = false

    fun go(p: Int) {
        val n = p.coerceIn(0, maxOf(0, childCount - 1))
        page = n
        for (i in 0 until childCount) getChildAt(i).visibility = if (i == n) View.VISIBLE else View.GONE
        onPage(n)
    }

    private fun blocked(g: ViewGroup, x: Float, y: Float): Boolean {
        for (i in g.childCount - 1 downTo 0) {
            val c = g.getChildAt(i)
            if (c.visibility != View.VISIBLE) continue
            val cx = x + g.scrollX - c.left
            val cy = y + g.scrollY - c.top
            if (cx < 0 || cy < 0 || cx >= c.width || cy >= c.height) continue
            if (c is Slider || c is ColorBar) return true
            return if (c is ViewGroup) blocked(c, cx, cy) else false
        }
        return false
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            downX = e.x; downY = e.y
            armed = !blocked(this, e.x, e.y)
            taken = false; done = false
        } else if (e.actionMasked == MotionEvent.ACTION_MOVE && armed && !taken) {
            val dx = e.x - downX
            val dy = e.y - downY
            if (Math.abs(dx) > slop * 2 && Math.abs(dx) > Math.abs(dy) * 1.5f) taken = true
        }
        return taken
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_MOVE && taken && !done) {
            val dx = e.x - downX
            if (Math.abs(dx) > 48 * resources.displayMetrics.density) {
                done = true
                if (dx < 0) go(page + 1) else go(page - 1)
            }
        }
        return true
    }
}
