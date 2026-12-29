package com.versucher.melowright

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration

// Settings in KEYS are stored separately for landscape, with an "_l" suffix.
class OPrefs(private val p: SharedPreferences, private val land: () -> Boolean) : SharedPreferences by p {
    private fun k(key: String?): String? = if (key != null && key in KEYS && land()) key + "_l" else key

    override fun getString(key: String?, def: String?): String? = p.getString(k(key), def)
    override fun getStringSet(key: String?, def: MutableSet<String>?): MutableSet<String>? = p.getStringSet(k(key), def)
    override fun getInt(key: String?, def: Int): Int = p.getInt(k(key), def)
    override fun getLong(key: String?, def: Long): Long = p.getLong(k(key), def)
    override fun getFloat(key: String?, def: Float): Float = p.getFloat(k(key), def)
    override fun getBoolean(key: String?, def: Boolean): Boolean = p.getBoolean(k(key), def)
    override fun contains(key: String?): Boolean = p.contains(k(key))
    override fun edit(): SharedPreferences.Editor = Ed(p.edit())

    private inner class Ed(private val e: SharedPreferences.Editor) : SharedPreferences.Editor {
        override fun putString(key: String?, v: String?): SharedPreferences.Editor { e.putString(k(key), v); return this }
        override fun putStringSet(key: String?, v: MutableSet<String>?): SharedPreferences.Editor { e.putStringSet(k(key), v); return this }
        override fun putInt(key: String?, v: Int): SharedPreferences.Editor { e.putInt(k(key), v); return this }
        override fun putLong(key: String?, v: Long): SharedPreferences.Editor { e.putLong(k(key), v); return this }
        override fun putFloat(key: String?, v: Float): SharedPreferences.Editor { e.putFloat(k(key), v); return this }
        override fun putBoolean(key: String?, v: Boolean): SharedPreferences.Editor { e.putBoolean(k(key), v); return this }
        override fun remove(key: String?): SharedPreferences.Editor { e.remove(k(key)); return this }
        override fun clear(): SharedPreferences.Editor { e.clear(); return this }
        override fun commit(): Boolean = e.commit()
        override fun apply() = e.apply()
    }

    companion object {
        private val KEYS = setOf(
            "ttheme", "tcolor", "thue", "tsat", "tval", "tfg", "tfghue", "tfgsat", "tfgval", "glevel", "tradius",
            "trows", "th", "tgap", "tcenter", "reson", "resh", "restop", "tsnap",
            "ticker", "tbottom", "ttext", "tfont", "bheart", "bplus", "bshuf", "bloop", "bspot", "bsearch", "blist", "blyr",
            "tprog", "tbarh", "tfill",
            "tlyr", "tlyrn", "tlyrh", "tlyrfont", "tlyrbg", "tlyrfg", "tlyrradius", "ticon", "ticonkeep", "tprogfg",
            "sfont", "lfont", "tbsize", "resauto", "thtext", "thbtn", "torder")

        // Once: landscape starts as a copy of the existing values.
        fun of(p: SharedPreferences, land: () -> Boolean): SharedPreferences {
            if (!p.getBoolean("seed_l", false)) {
                val e = p.edit()
                for ((key, v) in p.all) {
                    if (key !in KEYS || p.contains(key + "_l")) continue
                    when (v) {
                        is Boolean -> e.putBoolean(key + "_l", v)
                        is Int -> e.putInt(key + "_l", v)
                        is Long -> e.putLong(key + "_l", v)
                        is Float -> e.putFloat(key + "_l", v)
                        is String -> e.putString(key + "_l", v)
                    }
                }
                e.putBoolean("seed_l", true).apply()
            }
            return OPrefs(p, land)
        }
    }
}

fun Context.orientedPrefs(): SharedPreferences {
    val r = resources
    return OPrefs.of(getSharedPreferences("p", Context.MODE_PRIVATE)) {
        r.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    }
}
