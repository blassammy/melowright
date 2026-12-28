package com.versucher.melowright

import android.content.SharedPreferences

fun stripSp(p: SharedPreferences): Int =
    p.getInt("tfont", Math.round(13f * p.getInt("th", 34) / 34f).coerceIn(9, 22))

fun menuSp(p: SharedPreferences): Float =
    (if (p.getBoolean("msame", true)) stripSp(p) else p.getInt("mfont", stripSp(p))).toFloat()
