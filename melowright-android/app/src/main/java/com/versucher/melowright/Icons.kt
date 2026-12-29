package com.versucher.melowright

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.View

class IconView(context: Context, private var kind: String) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var color = Color.WHITE
    var zoom = 0.5f
    var loading = false
        set(v) { field = v; invalidate() }

    var eq = false
    var beat = false
        set(v) { if (v != field) { field = v; invalidate() } }

    private var glow = 0f
    private var fade: android.animation.ValueAnimator? = null

    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        if (isClickable && !eq) when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                fade?.cancel(); glow = 1f; invalidate()
                animate().scaleX(0.72f).scaleY(0.72f).setDuration(70).setInterpolator(null).start()
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                animate().scaleX(1f).scaleY(1f).setDuration(220)
                    .setInterpolator(android.view.animation.OvershootInterpolator(3f)).start()
                fade = android.animation.ValueAnimator.ofFloat(1f, 0f).apply {
                    duration = 350
                    addUpdateListener { glow = it.animatedValue as Float; invalidate() }
                    start()
                }
            }
        }
        return super.onTouchEvent(e)
    }

    fun icon(k: String) { if (k != kind) { kind = k; invalidate() } }
    fun tint(c: Int) { if (c != color) { color = c; invalidate() } }

    private fun path(vararg v: Float): Path {
        val q = Path()
        q.moveTo(v[0], v[1])
        var i = 2
        while (i < v.size) { q.lineTo(v[i], v[i + 1]); i += 2 }
        return q
    }

    private fun fill(c: Canvas, q: Path) { p.style = Paint.Style.FILL; c.drawPath(q, p) }
    private fun line(c: Canvas, q: Path) { p.style = Paint.Style.STROKE; c.drawPath(q, p) }
    private fun bar(c: Canvas, l: Float, r: Float) { p.style = Paint.Style.FILL; c.drawRect(l, 5f, r, 19f, p) }

    private fun soft(c: Canvas, q: Path) { p.style = Paint.Style.FILL_AND_STROKE; c.drawPath(q, p) }

    private fun loopArrows(c: Canvas) {
        val q = Path()
        q.moveTo(4f, 12f); q.lineTo(4f, 10f); q.arcTo(RectF(4f, 7f, 10f, 13f), 180f, 90f); q.lineTo(20f, 7f)
        q.moveTo(20f, 12f); q.lineTo(20f, 14f); q.arcTo(RectF(14f, 11f, 20f, 17f), 0f, 90f); q.lineTo(4f, 17f)
        line(c, q)
        line(c, path(17f, 4f, 20f, 7f, 17f, 10f))
        line(c, path(7f, 14f, 4f, 17f, 7f, 20f))
    }

    private fun heartPath(): Path {
        val q = Path()
        q.moveTo(12f, 20f)
        q.cubicTo(5f, 15.5f, 2.5f, 12f, 2.5f, 8.5f)
        q.cubicTo(2.5f, 5.5f, 4.8f, 3.5f, 7.3f, 3.5f)
        q.cubicTo(9.3f, 3.5f, 11f, 4.7f, 12f, 6.5f)
        q.cubicTo(13f, 4.7f, 14.7f, 3.5f, 16.7f, 3.5f)
        q.cubicTo(19.2f, 3.5f, 21.5f, 5.5f, 21.5f, 8.5f)
        q.cubicTo(21.5f, 12f, 19f, 15.5f, 12f, 20f)
        q.close()
        return q
    }

    override fun onDraw(c: Canvas) {
        val side = minOf(width, height).toFloat()
        val s = side * zoom / 24f
        if (glow > 0f) {
            p.style = Paint.Style.FILL
            p.color = color
            p.alpha = (70 * glow).toInt()
            c.drawCircle(width / 2f, height / 2f, side * 0.48f, p)
        }
        p.color = color
        p.strokeWidth = 2f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        if (eq) {
            val u = width / 20f
            val now = SystemClock.uptimeMillis()
            p.style = Paint.Style.FILL
            for (i in 0..2) {
                val v = if (beat) 0.3f + 0.7f * Math.abs(Math.sin(now / (170.0 + 60 * i) + i)).toFloat()
                        else floatArrayOf(0.5f, 1f, 0.7f)[i]
                val x = width / 2f + (i - 1) * 4.5f * u
                c.drawRect(x - 1.5f * u, 26f * u - 16f * u * v, x + 1.5f * u, 26f * u, p)
            }
            if (beat) postInvalidateDelayed(80)
        }
        c.save()
        c.translate((width - 24 * s) / 2, (height - 24 * s) / 2)
        c.scale(s, s)
        val t = (SystemClock.uptimeMillis() % 900) / 900f
        if (loading) {
            val k = 1f + 0.18f * Math.sin(Math.PI * minOf(1f, t * 2f)).toFloat()
            c.scale(k, k, 12f, 12f)
        }
        when (kind) {
            "note" -> {
                p.style = Paint.Style.FILL
                c.drawCircle(8.5f, 17f, 3.5f, p)
                line(c, path(12f, 17f, 12f, 4f, 18f, 7f))
            }
            "play" -> soft(c, path(8f, 5.5f, 18.5f, 12f, 8f, 18.5f, 8f, 5.5f))
            "pause" -> {
                soft(c, path(7f, 6f, 9.5f, 6f, 9.5f, 18f, 7f, 18f, 7f, 6f))
                soft(c, path(14.5f, 6f, 17f, 6f, 17f, 18f, 14.5f, 18f, 14.5f, 6f))
            }
            "next" -> { soft(c, path(6f, 6.5f, 14.5f, 12f, 6f, 17.5f, 6f, 6.5f)); line(c, path(18f, 6f, 18f, 18f)) }
            "prev" -> { soft(c, path(18f, 6.5f, 9.5f, 12f, 18f, 17.5f, 18f, 6.5f)); line(c, path(6f, 6f, 6f, 18f)) }
            "shuffle" -> {
                val q = Path()
                q.moveTo(3f, 7f); q.lineTo(6f, 7f); q.cubicTo(11f, 7f, 13f, 17f, 18f, 17f); q.lineTo(21f, 17f)
                q.moveTo(3f, 17f); q.lineTo(6f, 17f); q.cubicTo(11f, 17f, 13f, 7f, 18f, 7f); q.lineTo(21f, 7f)
                line(c, q)
                line(c, path(18f, 4f, 21f, 7f, 18f, 10f))
                line(c, path(18f, 14f, 21f, 17f, 18f, 20f))
            }
            "smartShuffle" -> {
                line(c, path(3f, 15.2f, 7f, 15.2f, 16f, 20.8f, 20f, 20.8f))
                line(c, path(3f, 20.8f, 7f, 20.8f, 16f, 15.2f, 20f, 15.2f))
                line(c, path(18f, 13.5f, 21f, 15.2f, 18f, 16.9f))
                line(c, path(18f, 19.1f, 21f, 20.8f, 18f, 22.5f))
                fill(c, path(12f, 0.5f, 13.8f, 4.7f, 18f, 6.5f, 13.8f, 8.3f, 12f, 12.5f, 10.2f, 8.3f, 6f, 6.5f, 10.2f, 4.7f))
            }
            "loop" -> loopArrows(c)
            "heart" -> line(c, heartPath())
            "heartFull" -> fill(c, heartPath())
            "list" -> {
                for (y in listOf(7f, 12f, 17f)) {
                    line(c, path(9f, y, 20f, y))
                    line(c, path(4f, y, 4.1f, y))
                }
            }
            "plus" -> { line(c, path(12f, 5f, 12f, 19f)); line(c, path(5f, 12f, 19f, 12f)) }
            "search" -> {
                p.style = Paint.Style.STROKE
                c.drawCircle(10.5f, 10.5f, 6f, p)
                line(c, path(15f, 15f, 20f, 20f))
            }
            "device" -> {
                line(c, path(4f, 5f, 20f, 5f, 20f, 16f, 4f, 16f, 4f, 5f))
                line(c, path(8f, 20f, 16f, 20f))
                line(c, path(12f, 16f, 12f, 20f))
            }
            "loopOne" -> {
                loopArrows(c)
                p.style = Paint.Style.FILL
                p.textSize = 8f
                p.textAlign = Paint.Align.CENTER
                p.isFakeBoldText = true
                c.drawText("1", 12f, 15f, p)
            }
            "mic" -> {
                p.style = Paint.Style.FILL
                c.drawRoundRect(RectF(9f, 3f, 15f, 14f), 3f, 3f, p)
                p.style = Paint.Style.STROKE
                c.drawArc(RectF(6f, 6f, 18f, 17f), 0f, 180f, false, p)
                c.drawLine(12f, 17f, 12f, 21f, p)
            }
            "bt" -> line(c, path(7f, 8f, 17f, 16f, 12f, 20f, 12f, 4f, 17f, 8f, 7f, 16f))
            "close" -> { line(c, path(6f, 6f, 18f, 18f)); line(c, path(18f, 6f, 6f, 18f)) }
            "widen" -> line(c, path(15f, 5f, 8f, 12f, 15f, 19f))
            "narrow" -> line(c, path(9f, 5f, 16f, 12f, 9f, 19f))
            "lock" -> {
                p.style = Paint.Style.STROKE
                c.drawRoundRect(RectF(6f, 11f, 18f, 20f), 2f, 2f, p)
                line(c, path(9f, 11f, 9f, 8f, 10.5f, 5.5f, 13.5f, 5.5f, 15f, 8f, 15f, 11f))
            }
            "monitorOff" -> {
                p.style = Paint.Style.STROKE
                c.drawRoundRect(RectF(3f, 4f, 21f, 16f), 2f, 2f, p)
                line(c, path(12f, 16f, 12f, 20f)); line(c, path(8f, 20f, 16f, 20f))
                line(c, path(4f, 3f, 20f, 21f))
            }
            "moon" -> {
                val a = Path(); a.addCircle(12f, 12f, 8f, Path.Direction.CW)
                val b = Path(); b.addCircle(16f, 9f, 7f, Path.Direction.CW)
                a.op(b, Path.Op.DIFFERENCE)
                fill(c, a)
            }
            "sun" -> {
                p.style = Paint.Style.STROKE
                c.drawCircle(12f, 12f, 4f, p)
                for (i in 0..7) {
                    val an = i * Math.PI / 4
                    val ca = Math.cos(an).toFloat(); val sa = Math.sin(an).toFloat()
                    c.drawLine(12f + 7f * ca, 12f + 7f * sa, 12f + 10f * ca, 12f + 10f * sa, p)
                }
            }
            "camera" -> {
                p.style = Paint.Style.STROKE
                c.drawRoundRect(RectF(3f, 7f, 21f, 19f), 2f, 2f, p)
                c.drawCircle(12f, 13f, 3.5f, p)
                line(c, path(8.5f, 7f, 9.5f, 5f, 14.5f, 5f, 15.5f, 7f))
            }
            "clipboard" -> {
                p.style = Paint.Style.STROKE
                c.drawRoundRect(RectF(5f, 5f, 19f, 21f), 2f, 2f, p)
                c.drawRoundRect(RectF(9f, 3f, 15f, 7f), 1.5f, 1.5f, p)
                line(c, path(8.5f, 12f, 15.5f, 12f)); line(c, path(8.5f, 16f, 15.5f, 16f))
            }
            "volDown" -> {
                fill(c, path(4f, 9f, 8f, 9f, 13f, 5f, 13f, 19f, 8f, 15f, 4f, 15f))
                p.style = Paint.Style.STROKE
                c.drawArc(RectF(10f, 8f, 18f, 16f), -50f, 100f, false, p)
            }
            "volUp" -> {
                fill(c, path(4f, 9f, 8f, 9f, 13f, 5f, 13f, 19f, 8f, 15f, 4f, 15f))
                p.style = Paint.Style.STROKE
                c.drawArc(RectF(10f, 8f, 18f, 16f), -50f, 100f, false, p)
                c.drawArc(RectF(6f, 4f, 22f, 20f), -50f, 100f, false, p)
            }
            "timer" -> {
                p.style = Paint.Style.STROKE
                c.drawCircle(12f, 13f, 8f, p)
                line(c, path(12f, 9f, 12f, 13f, 15f, 15f)); line(c, path(10f, 3f, 14f, 3f))
            }
            "timerOff" -> {
                p.style = Paint.Style.STROKE
                c.drawCircle(12f, 13f, 8f, p)
                line(c, path(12f, 9f, 12f, 13f, 15f, 15f)); line(c, path(10f, 3f, 14f, 3f))
                line(c, path(4f, 4f, 20f, 22f))
            }
            "power" -> {
                p.style = Paint.Style.STROKE
                c.drawArc(RectF(5f, 5f, 19f, 19f), -60f, 300f, false, p)
                line(c, path(12f, 3f, 12f, 12f))
            }
            "playpause" -> {
                fill(c, path(3f, 5f, 11f, 12f, 3f, 19f))
                c.drawRect(13f, 5f, 16f, 19f, p); c.drawRect(18f, 5f, 21f, 19f, p)
            }
        }
        if (loading) {
            c.save()
            c.scale(1f + 0.4f * t, 1f + 0.4f * t, 12f, 12f)
            p.style = Paint.Style.STROKE
            p.color = color
            p.alpha = (170 * (1f - t)).toInt()
            c.drawPath(heartPath(), p)
            p.color = color
            c.restore()
            postInvalidateOnAnimation()
        }
        c.restore()
    }
}

class Slider(context: Context, private val vertical: Boolean, private val name: String) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var dragging = false
        private set
    var value = 0f
        set(v) { val n = v.coerceIn(0f, 1f); if (n != field) { field = n; invalidate() } }
    var left = ""
        set(v) { if (v != field) { field = v; invalidate() } }
    var right = ""
        set(v) { if (v != field) { field = v; invalidate() } }
    var onChange: ((Float, Boolean) -> Unit)? = null
    var seekColor = 0xFF1DB954.toInt()
        set(v) { if (v != field) { field = v; invalidate() } }
    private val d = resources.displayMetrics.density
    private val pad = 10 * d

    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        if (e.action == android.view.MotionEvent.ACTION_CANCEL) { dragging = false; return true }
        value = if (vertical) (height - 2 * pad - e.y) / (height - 3 * pad)
                else (e.x - pad) / (width - 2 * pad)
        val up = e.action == android.view.MotionEvent.ACTION_UP
        dragging = !up
        onChange?.invoke(value, up)
        return true
    }

    private fun seg(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, color: Int) {
        p.color = color
        p.strokeWidth = 5 * d
        p.strokeCap = Paint.Cap.ROUND
        c.drawLine(x1, y1, x2, y2, p)
    }

    override fun onDraw(c: Canvas) {
        p.style = Paint.Style.FILL
        p.textSize = 10 * d
        val seekBar = name.isEmpty()
        val back = if (seekBar) 0xFF444444.toInt() else 0xFF2B2F37.toInt()
        val green = if (seekBar) seekColor else Accent.color
        val knob = if (seekBar) Color.WHITE else 0xFFF1ECE3.toInt()
        if (vertical) {
            val x = width / 2f
            val bottom = height - 2 * pad
            val y = bottom - value * (height - 3 * pad)
            seg(c, x, pad, x, bottom, back)
            seg(c, x, y, x, bottom, green)
            p.color = knob
            c.drawCircle(x, y, 6 * d, p)
            p.textAlign = Paint.Align.CENTER
            c.drawText(name, x, height - 3 * d, p)
        } else {
            val y = pad
            val x = pad + value * (width - 2 * pad)
            seg(c, pad, y, width - pad, y, back)
            seg(c, pad, y, x, y, green)
            p.color = knob
            c.drawCircle(x, y, 6 * d, p)
            p.color = if (seekBar) 0xFFAAAAAA.toInt() else 0xFFA4A19D.toInt()
            p.textAlign = Paint.Align.LEFT
            c.drawText(left, pad, height - 3 * d, p)
            p.textAlign = Paint.Align.RIGHT
            c.drawText(right, width - pad, height - 3 * d, p)
        }
    }
}
