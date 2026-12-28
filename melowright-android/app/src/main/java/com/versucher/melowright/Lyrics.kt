package com.versucher.melowright

import android.content.Context
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object Lyrics {
    class Data(val times: LongArray, val lines: Array<String>)
    class Out(val state: String, val data: Data?)

    fun load(ctx: Context, title: String, artist: String, durMs: Long): Out {
        if (durMs <= 0L || title.isEmpty()) return Out("none", null)
        val dir = File(ctx.cacheDir, "lyrics")
        dir.mkdirs()
        val f = File(dir, ("$title|$artist|${durMs / 1000}").hashCode().toString(16) + ".lrc")
        try {
            if (f.exists()) {
                val txt = f.readText()
                if (txt == "NO") {
                    if (System.currentTimeMillis() - f.lastModified() < 7L * 24 * 3600 * 1000) return Out("none", null)
                } else {
                    val d = parse(txt)
                    if (d != null) return Out("found", d)
                }
            }
        } catch (e: Exception) {}
        val first = artist.split(Regex("\\s*[,;]\\s*")).firstOrNull()?.trim() ?: artist
        val clean = title.replace(Regex("\\s+[-–]\\s+.*$"), "").replace(Regex("\\s*[(\\[].*$"), "").trim()
        val tries = ArrayList<Pair<String, String>>()
        tries.add(title to artist)
        if (first.isNotEmpty() && first != artist) tries.add(title to first)
        if (clean.isNotEmpty() && clean != title) tries.add(clean to first)
        var net = false
        for ((t, a) in tries) {
            try {
                val lrc = query(t, a, durMs)
                if (lrc != null) {
                    try { f.writeText(lrc) } catch (e: Exception) {}
                    return Out("found", parse(lrc))
                }
            } catch (e: Exception) { net = true }
        }
        if (net) return Out("net", null)
        try { f.writeText("NO") } catch (e: Exception) {}
        return Out("none", null)
    }

    private fun query(title: String, artist: String, durMs: Long): String? {
        val u = "https://lrclib.net/api/search?track_name=" + URLEncoder.encode(title, "UTF-8") +
            "&artist_name=" + URLEncoder.encode(artist, "UTF-8")
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "melowright/1.0")
        try {
            val code = c.responseCode
            if (code == 429 || code >= 500) throw IOException("http $code")
            if (code != 200) return null
            val arr = JSONArray(c.inputStream.bufferedReader().use { it.readText() })
            var best: String? = null
            var bestD = Long.MAX_VALUE
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.isNull("syncedLyrics")) continue
                val lrc = o.getString("syncedLyrics")
                if (lrc.isBlank()) continue
                val d = Math.abs(Math.round(o.optDouble("duration", 0.0) * 1000) - durMs)
                if (d <= 3000L && d < bestD && parse(lrc) != null) { bestD = d; best = lrc }
            }
            return best
        } finally {
            c.disconnect()
        }
    }

    fun parse(txt: String): Data? {
        val ts = ArrayList<Long>()
        val ls = ArrayList<String>()
        val re = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?\\]")
        for (raw in txt.lineSequence()) {
            val ms = re.findAll(raw).toList()
            if (ms.isEmpty()) continue
            val text = raw.substring(ms.last().range.last + 1).trim()
            for (m in ms) {
                val mm = m.groupValues[1].toLong()
                val ss = m.groupValues[2].toLong()
                val fr = m.groupValues[3]
                val frac = if (fr.isEmpty()) 0L else fr.padEnd(3, '0').take(3).toLong()
                ts.add((mm * 60 + ss) * 1000 + frac)
                ls.add(text)
            }
        }
        if (ts.isEmpty()) return null
        val idx = ts.indices.sortedBy { ts[it] }
        return Data(LongArray(idx.size) { ts[idx[it]] }, Array(idx.size) { ls[idx[it]] })
    }
}
