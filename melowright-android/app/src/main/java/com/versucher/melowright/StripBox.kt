package com.versucher.melowright

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout

/** Now playing strip: hold 1 s to move or resize, locks again after 1 s without touch. */
class StripBox(context: Context, private val wm: WindowManager, private val lp: WindowManager.LayoutParams,
               private val column: View, private val minW: Int) : FrameLayout(context) {
    var onDown: (Long) -> Unit = {}
    var onBuzz: () -> Unit = {}
    var onSave: (Int, Int, Int) -> Unit = { _, _, _ -> }
    var lockX: () -> Boolean = { false }
    var protect: () -> Boolean = { false }
    var scrubbing: () -> Boolean = { false }
    var onTriple: () -> Unit = {}
    var isBtn: (Int, Int) -> Boolean = { _, _ -> false }

    private val d = resources.displayMetrics.density
    private val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var editing = false
    val busy: Boolean get() = editing
    private var resizing = false
    private var moved = false
    private var downBtn = false
    private var taps = 0
    private var lastTap = 0L
    private var downX = 0f
    private var downY = 0f
    private var localX = 0f
    private var startX = 0
    private var startY = 0
    private var startW = 0
    private val idle = Runnable { endEdit() }
    private val hold = Runnable { startEdit() }

    private fun grab() {
        startX = lp.x; startY = lp.y; startW = column.width
        resizing = localX > width - 32 * d
    }

    private fun cancelChildren() {
        val now = SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        super.dispatchTouchEvent(e)
        e.recycle()
    }

    private fun startEdit() {
        cancelChildren()
        editing = true
        onBuzz()
        val at = IntArray(2)
        getLocationOnScreen(at)
        val lock = lockX()
        lp.gravity = Gravity.TOP or (if (lock) Gravity.CENTER_HORIZONTAL else Gravity.LEFT)
        lp.x = if (lock) 0 else at[0]; lp.y = at[1]
        wm.updateViewLayout(this, lp)
        (background as GradientDrawable).setStroke((2 * d).toInt(), 0xFFFFD400.toInt())
        grab()
        invalidate()
    }

    private fun endEdit() {
        editing = false
        (background as GradientDrawable).setStroke(0, Color.TRANSPARENT)
        invalidate()
        val at = IntArray(2)
        getLocationOnScreen(at)
        onSave(maxOf(0, at[0]), maxOf(0, at[1]), column.width)
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (!editing && e.actionMasked != MotionEvent.ACTION_DOWN && scrubbing()) return super.dispatchTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                onDown(e.downTime)
                removeCallbacks(idle)
                downX = e.rawX; downY = e.rawY; localX = e.x
                moved = false
                downBtn = isBtn(e.rawX.toInt(), e.rawY.toInt())
                if (editing) grab()
                else { postDelayed(hold, 500); super.dispatchTouchEvent(e); if (protect()) removeCallbacks(hold) }
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.rawX - downX
                val dy = e.rawY - downY
                if (editing) {
                    val pt = android.graphics.Point()
                    wm.defaultDisplay.getRealSize(pt)
                    val screen = pt.x
                    if (resizing) {
                        val max = maxOf(minW, screen - startX)
                        column.layoutParams.width = (startW + dx.toInt()).coerceIn(minW, max)
                        column.requestLayout()
                    } else {
                        lp.x = if (lockX()) 0 else (startX + dx.toInt()).coerceIn(0, maxOf(0, screen - width))
                        lp.y = (startY + dy.toInt()).coerceIn(0, maxOf(0, pt.y - height))
                        wm.updateViewLayout(this, lp)
                    }
                } else if (!moved) {
                    if (protect()) super.dispatchTouchEvent(e)
                    else if (Math.abs(dx) > slop || Math.abs(dy) > slop) {
                        moved = true
                        removeCallbacks(hold)
                        cancelChildren()
                    } else super.dispatchTouchEvent(e)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(hold)
                if (editing) postDelayed(idle, 1000)
                else if (!moved) {
                    super.dispatchTouchEvent(e)
                    if (e.actionMasked == MotionEvent.ACTION_UP && !downBtn && e.eventTime - e.downTime < 300) {
                        if (e.eventTime - lastTap > 500) taps = 0
                        taps++
                        lastTap = e.eventTime
                        if (taps >= 3) { taps = 0; onTriple() }
                    } else taps = 0
                }
            }
        }
        return true
    }

    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c)
        if (!editing) return
        paint.color = 0xFFFFD400.toInt()
        val x = width - 6 * d
        c.drawRoundRect(x - 5 * d, height / 2f - 18 * d, x, height / 2f + 18 * d, 3 * d, 3 * d, paint)
    }
}
