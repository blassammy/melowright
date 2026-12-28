package com.versucher.melowright

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View

/** Progress line for the now playing strip; touch to seek. */
class TickBar(c: Context) : View(c) {
    var frac = 0f
    var thick = 3
        set(v) { field = v; requestLayout(); invalidate() }
    var track = 0x44FFFFFF
    var fill = 0xFF1DB954.toInt()
    var dragging = false
    var onSeek: (Float, Boolean) -> Unit = { _, _ -> }
    private val p = Paint()
    private fun at(x: Float) = (x / maxOf(1, width)).coerceIn(0f, 1f)
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> { dragging = true; frac = at(e.x); onSeek(frac, false); invalidate() }
            MotionEvent.ACTION_UP -> { dragging = false; frac = at(e.x); onSeek(frac, true); invalidate() }
            MotionEvent.ACTION_CANCEL -> { dragging = false; invalidate() }
        }
        return true
    }
    override fun onMeasure(w: Int, h: Int) {
        super.onMeasure(w, h)
        val need = (thick * resources.displayMetrics.density).toInt()
        setMeasuredDimension(measuredWidth, maxOf(measuredHeight, need))
    }
    override fun onDraw(cv: Canvas) {
        val t = minOf(height.toFloat(), thick * resources.displayMetrics.density)
        val top = (height - t) / 2f
        p.color = track
        cv.drawRect(0f, top, width.toFloat(), top + t, p)
        p.color = fill
        cv.drawRect(0f, top, width * frac, top + t, p)
    }
}
