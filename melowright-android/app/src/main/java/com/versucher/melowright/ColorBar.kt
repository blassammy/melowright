package com.versucher.melowright

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View

class ColorBar(context: Context, private val name: String) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density
    private val tf = try { android.graphics.Typeface.createFromAsset(context.assets, "fonts/manrope-bold.ttf") } catch (e: Exception) { android.graphics.Typeface.DEFAULT }
    var value = 0f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    var colors = intArrayOf(Color.BLACK, Color.WHITE)
        set(v) { field = v; invalidate() }
    var onChange: (Float) -> Unit = {}

    private val left get() = 10 * d
    private val right get() = width - 10 * d

    private fun labelBase(): Float {
        p.typeface = tf
        p.textSize = menuSp(context.orientedPrefs()) * d
        return 2 * d - p.fontMetrics.ascent
    }

    override fun onMeasure(w: Int, h: Int) {
        val base = labelBase()
        setMeasuredDimension(MeasureSpec.getSize(w), (base + p.fontMetrics.descent + 24 * d).toInt())
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action != MotionEvent.ACTION_CANCEL) {
            value = (e.x - left) / (right - left)
            onChange(value)
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        p.shader = null
        p.style = Paint.Style.FILL
        p.color = 0xFFA4A19D.toInt()
        c.drawText(name, 0f, labelBase(), p)
        val y = height - 12 * d
        p.shader = LinearGradient(left, y, right, y, colors, null, Shader.TileMode.CLAMP)
        c.drawRoundRect(left, y - 4 * d, right, y + 4 * d, 4 * d, 4 * d, p)
        p.shader = null
        val tx = left + value * (right - left)
        p.style = Paint.Style.FILL
        p.color = 0xFFF1ECE3.toInt()
        c.drawCircle(tx, y, 8 * d, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2.5f * d
        p.color = Accent.color
        c.drawCircle(tx, y, 8 * d, p)
    }
}
