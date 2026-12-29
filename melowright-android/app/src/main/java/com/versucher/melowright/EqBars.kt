package com.versucher.melowright

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

class EqBars(context: Context, color: Int, private val playing: () -> Boolean) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private var t = 0.0

    private fun rnd(i: Int, k: Int) = (Math.sin(i * 127.1 + k * 311.7) * 43758.5453).mod(1.0)

    override fun onDraw(c: Canvas) {
        val u = resources.displayMetrics.density
        val n = ((width / u - 8) / 8).toInt().coerceIn(1, 22)
        val x0 = (width - (n * 8 - 4) * u) / 2
        val top = minOf(height * 0.6f, 26 * u)
        for (i in 0 until n) {
            val q = t * (4 + 3 * rnd(i, 7)) + 10 * rnd(i, 3)
            val k = q.toInt()
            val v = (0.15 + 0.85 * (rnd(i, k) * (1 - (q - k)) + rnd(i, k + 1) * (q - k))).toFloat()
            val x = x0 + i * 8 * u
            c.drawRect(x, (height + top) / 2 - top * v, x + 4 * u, (height + top) / 2, p)
        }
        if (playing()) t += 0.07
        postInvalidateDelayed(70)
    }
}
