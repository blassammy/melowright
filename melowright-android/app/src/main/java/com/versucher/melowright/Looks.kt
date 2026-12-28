package com.versucher.melowright

import android.graphics.Bitmap
import android.graphics.Color

class Look(val name: String, val bg: Int, val fg: Int, val bar: Int)

object Looks {
    const val CUSTOM = "Custom"
    const val GLASS = "Rain on the Glass"
    const val SLEEVE = "Borrowed from the Album"
    const val SHELF = "Borrowed from the Playlist"
    private fun t(n: String, bg: Long, fg: Long, bar: Long) = Look(n, bg.toInt(), fg.toInt(), bar.toInt())
    val fixed = listOf(
        t("Ink Before Dawn", 0xFF121316, 0xFFE8E6E1, 0xFF8FA3BF),
        t("Paper at Noon", 0xFFF4F1EA, 0xFF22211F, 0xFF9A5B3C),
        t("Lamp Left On", 0xFF2A1F17, 0xFFE9CFA3, 0xFFD08A45),
        t("Ash on the Sill", 0xFF3A3A3A, 0xFFEDEDED, 0xFFA8A8A8),
        t("Moss After Rain", 0xFF1F2A22, 0xFFDCE5D3, 0xFF8DAF7A),
        t("Wine Gone Cold", 0xFF2B161B, 0xFFEFDADC, 0xFFB9616F),
        t("Salt on the Table", 0xFFE6ECEF, 0xFF1E2A32, 0xFF3D6E8C),
        t("Coal Still Warm", 0xFF0B0A09, 0xFFE5DED6, 0xFFD9603B),
        t(GLASS, 0x66202833, 0xFFFFFFFF, 0xFFFFFFFF))
    val names = listOf(CUSTOM) + fixed.map { it.name } + listOf(SLEEVE, SHELF)

    fun from(src: Bitmap): Look {
        val soft = src.copy(Bitmap.Config.ARGB_8888, false)
        val small = Bitmap.createScaledBitmap(soft, 32, 32, true)
        val px = IntArray(32 * 32)
        small.getPixels(px, 0, 32, 0, 0, 32, 32)
        val top = px.toList().groupBy { it and 0x00E0E0E0 }.values.maxByOrNull { it.size }!!
        val bg = Color.rgb(top.sumOf { Color.red(it) } / top.size,
            top.sumOf { Color.green(it) } / top.size, top.sumOf { Color.blue(it) } / top.size)
        val fg = if (Color.luminance(bg) > 0.179f) 0xFF111111.toInt() else 0xFFF7F7F7.toInt()
        return Look("auto", bg, fg, fg)
    }
}

class LookPreview(ctx: android.content.Context, first: Look?) : android.view.View(ctx) {
    var look: Look? = first
        set(v) { field = v; invalidate() }
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: android.graphics.Canvas) {
        val d = resources.displayMetrics.density
        val w = width.toFloat()
        val h = height.toFloat()
        val t = look
        p.style = android.graphics.Paint.Style.FILL
        p.color = t?.bg ?: 0xFF444444.toInt()
        c.drawRoundRect(0f, 0f, w, h, 8 * d, 8 * d, p)
        p.color = t?.fg ?: Color.LTGRAY
        p.textSize = 12 * d
        c.drawText("♪ Aa  ▶", 10 * d, 17 * d, p)
        p.color = t?.bar ?: Color.GRAY
        c.drawRoundRect(10 * d, h - 8 * d, w - 10 * d, h - 5 * d, 2 * d, 2 * d, p)
        p.style = android.graphics.Paint.Style.STROKE
        p.strokeWidth = d
        p.color = 0x55FFFFFF
        c.drawRoundRect(0f, 0f, w, h, 8 * d, 8 * d, p)
    }
}
