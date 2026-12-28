package com.versucher.melowright

import android.graphics.*
import android.graphics.drawable.GradientDrawable

class StripShape(private val d: Float) : GradientDrawable() {
    var glass = 0f
    var frac = -1f
    var prog = 0
    var fillFrom = -1f
    var fillTo = -1f
    private var edge = 0
    private var corner = 15 * d
    fun round(px: Float) { corner = px; cornerRadius = px }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    override fun setStroke(width: Int, color: Int) { edge = width; super.setStroke(width, color) }
    private fun white(a: Float) = Color.argb((a * glass).toInt(), 255, 255, 255)
    override fun draw(canvas: Canvas) {
        super.draw(canvas)
        val r = RectF(bounds)
        r.inset(edge.toFloat(), edge.toFloat())
        val rad = maxOf(0f, corner - edge)
        p.style = Paint.Style.FILL
        p.shader = null
        if (frac >= 0f) {
            path.reset()
            path.addRoundRect(r, rad, rad, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(path)
            p.color = prog
            val x0 = if (fillFrom >= 0f && fillTo > fillFrom) bounds.left + fillFrom else r.left
            val x1 = if (fillFrom >= 0f && fillTo > fillFrom) bounds.left + fillTo else r.right
            canvas.drawRect(x0, r.top, x0 + (x1 - x0) * frac, r.bottom, p)
            canvas.restore()
        }
        if (glass <= 0f) return
        p.color = Color.WHITE
        p.shader = LinearGradient(0f, r.top, 0f, r.bottom,
            intArrayOf(white(110f), white(20f), white(0f), white(55f)),
            floatArrayOf(0f, 0.4f, 0.7f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(r, rad, rad, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.5f * d
        p.shader = LinearGradient(r.left, r.top, r.right, r.bottom,
            intArrayOf(white(230f), white(40f), white(40f), white(180f)),
            floatArrayOf(0f, 0.3f, 0.7f, 1f), Shader.TileMode.CLAMP)
        r.inset(d, d)
        canvas.drawRoundRect(r, maxOf(0f, rad - d), maxOf(0f, rad - d), p)
        p.shader = null
    }
}
