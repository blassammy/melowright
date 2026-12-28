package com.versucher.melowright

import android.content.Context
import android.graphics.Color

object Accent {
    val DEF = 0xFFA61736.toInt()
    @Volatile var color = DEF
    fun load(c: Context) { color = c.getSharedPreferences("p", Context.MODE_PRIVATE).getInt("accent", DEF) }
    fun set(c: Context, v: Int) {
        color = v
        c.getSharedPreferences("p", Context.MODE_PRIVATE).edit().putInt("accent", v).apply()
    }
    fun reset(c: Context) = set(c, DEF)
    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(x: Int, y: Int) = (x + (y - x) * t).toInt()
        return Color.argb(255, ch(Color.red(a), Color.red(b)), ch(Color.green(a), Color.green(b)), ch(Color.blue(a), Color.blue(b)))
    }
    fun hover(): Int = mix(color, Color.WHITE, 0.3f)
    fun soft(): Int = (color and 0x00FFFFFF) or 0x24000000
    fun edge(): Int = (color and 0x00FFFFFF) or 0x66000000
    fun alpha(a: Int): Int = (color and 0x00FFFFFF) or (a shl 24)
}
