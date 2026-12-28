package com.versucher.melowright

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

object Spotify {
    private const val REDIRECT = "melowright://callback"
    private const val API = "https://api.spotify.com/v1"
    private const val FORM = "application/x-www-form-urlencoded"

    private fun p(c: Context) = c.getSharedPreferences("p", Context.MODE_PRIVATE)
    private fun lg(m: String) { android.util.Log.e("SStrip", m) }
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun b64(b: ByteArray) =
        Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun http(method: String, url: String, token: String?, body: String?,
                     type: String = "application/json"): Pair<Int, String> {
        val h = URL(url).openConnection() as HttpURLConnection
        try {
            h.requestMethod = method
            h.connectTimeout = 8000
            h.readTimeout = 8000
            if (token != null) h.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                h.doOutput = true
                h.setRequestProperty("Content-Type", type)
                h.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = h.responseCode
            val st = if (code < 400) h.inputStream else h.errorStream
            return code to (st?.bufferedReader()?.use { it.readText() } ?: "")
        } finally {
        }
    }

    fun login(c: Context, cid: String): Intent {
        val v = b64(ByteArray(48).also { SecureRandom().nextBytes(it) })
        p(c).edit().putString("cid", cid).putString("verifier", v).apply()
        val ch = b64(MessageDigest.getInstance("SHA-256").digest(v.toByteArray()))
        val url = "https://accounts.spotify.com/authorize?response_type=code" +
            "&client_id=" + enc(cid) + "&redirect_uri=" + enc(REDIRECT) +
            "&scope=" + enc("user-modify-playback-state user-read-playback-state playlist-read-private " +
                "playlist-read-collaborative playlist-modify-private playlist-modify-public " +
                "user-library-read user-library-modify") +
            "&code_challenge_method=S256&code_challenge=" + ch
        return Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun token(c: Context, form: String): String? {
        val r = http("POST", "https://accounts.spotify.com/api/token", null,
            form + "&client_id=" + enc(p(c).getString("cid", "")!!), FORM)
        if (r.first != 200) { lg("token err ${r.first}: ${r.second}"); return null }
        val j = JSONObject(r.second)
        val e = p(c).edit()
            .putString("access", j.getString("access_token"))
            .putLong("exp", System.currentTimeMillis() + (j.getLong("expires_in") - 60) * 1000)
        if (j.has("refresh_token")) e.putString("refresh", j.getString("refresh_token"))
        e.apply()
        return j.getString("access_token")
    }

    fun exchange(c: Context, code: String) {
        try {
            val t = token(c, "grant_type=authorization_code&code=" + enc(code) +
                "&redirect_uri=" + enc(REDIRECT) +
                "&code_verifier=" + enc(p(c).getString("verifier", "")!!))
            if (t != null) lg("auth ok")
        } catch (e: Exception) { lg("auth err: $e") }
    }

    @Synchronized private fun access(c: Context): String? {
        val a = p(c).getString("access", null)
        if (a != null && System.currentTimeMillis() < p(c).getLong("exp", 0)) return a
        val r = p(c).getString("refresh", null)
        if (r == null) { lg("not logged in"); return null }
        return token(c, "grant_type=refresh_token&refresh_token=" + enc(r))
    }

    private fun queries(s: String): List<Pair<String, String?>> {
        val w = s.split(" ")
        val re = Regex("^(.*?)(['’]?)(dan|den|tan|ten)$", RegexOption.IGNORE_CASE)
        val hits = (0 until w.size - 1).mapNotNull { i -> re.find(w[i])?.let { i to it } }
        val apo = hits.firstOrNull { it.second.groupValues[2].isNotEmpty() }
        val hit = apo ?: hits.firstOrNull() ?: return listOf(s to null)
        val (i, m) = hit
        val artist = (w.take(i) + m.groupValues[1]).filter { it.isNotEmpty() }.joinToString(" ")
        if (artist.isEmpty()) return listOf(s to null)
        val track = w.drop(i + 1).joinToString(" ")
        val split = listOf("track:$track artist:$artist" to artist, "$artist $track" to artist)
        return split + (s to artist)
    }

    private fun search(t: String, q: String, artist: String?): String? {
        val r = http("GET", "$API/search?type=track&limit=1&q=" + enc(q), t, null)
        if (r.first != 200) { lg("search err ${r.first}: ${r.second}"); return null }
        val items = JSONObject(r.second).getJSONObject("tracks").getJSONArray("items")
        if (items.length() == 0) return null
        val o = items.getJSONObject(0)
        if (artist != null) {
            val ar = o.getJSONArray("artists"); var ok = false
            for (i in 0 until ar.length()) if (ar.getJSONObject(i).getString("name").lowercase().contains(artist.lowercase().take(4))) ok = true
            if (!ok) { lg("skip (artist): " + o.getString("name") + " q=$q"); return null }
        }
        lg("found: " + o.getJSONArray("artists").getJSONObject(0).getString("name") +
            " - " + o.getString("name") + " (q=$q)")
        return o.getString("uri")
    }

    private fun phone(t: String): String? {
        val r = http("GET", "$API/me/player/devices", t, null)
        if (r.first != 200) { lg("devices err ${r.first}: ${r.second}"); return null }
        val a = JSONObject(r.second).getJSONArray("devices")
        for (i in 0 until a.length()) {
            val d = a.getJSONObject(i)
            if (d.getString("type").equals("Smartphone", true)) return d.getString("id")
        }
        return null
    }

    private var browser: android.media.browse.MediaBrowser? = null

    fun wake(c: Context) {
        val app = c.applicationContext
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            try {
                val pm = app.packageManager
                val pkg = "com.spotify.music"
                val rc = pm.queryBroadcastReceivers(Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(pkg), 0)
                    .firstOrNull()?.activityInfo
                if (rc != null) for (act in listOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP))
                    app.sendBroadcast(Intent(Intent.ACTION_MEDIA_BUTTON).setClassName(rc.packageName, rc.name)
                        .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                        .putExtra(Intent.EXTRA_KEY_EVENT, android.view.KeyEvent(act, android.view.KeyEvent.KEYCODE_MEDIA_PLAY)))
                val sv = pm.queryIntentServices(Intent("android.media.browse.MediaBrowserService").setPackage(pkg), 0)
                    .firstOrNull()?.serviceInfo
                lg("wake: receiver=${rc?.name} service=${sv?.name}")
                if (sv != null) {
                    browser?.disconnect()
                    browser = android.media.browse.MediaBrowser(app,
                        android.content.ComponentName(sv.packageName, sv.name),
                        object : android.media.browse.MediaBrowser.ConnectionCallback() {
                            override fun onConnected() {
                                val b = browser ?: return
                                android.media.session.MediaController(app, b.sessionToken).transportControls.play()
                                lg("wake: browser ok")
                            }
                            override fun onConnectionFailed() { lg("wake: browser refused") }
                        }, null).also { it.connect() }
                }
            } catch (e: Exception) { lg("wake err: $e") }
        }
    }

    private fun wakeAndFind(c: Context, t: String): String? {
        wake(c)
        for (i in 1..8) {
            Thread.sleep(1000)
            phone(t)?.let { return it }
        }
        return null
    }

    @Volatile var smartOn = false
    private var smartRaw = ""

    fun cycleRepeat(c: Context, device: String?): String? {
        val t = access(c) ?: return null
        val r = call(c, "GET", "/me/player") ?: return null
        var cur = "off"
        var id = device
        if (r.first == 200) {
            val j = JSONObject(r.second)
            cur = j.optString("repeat_state", "off")
            if (id == null) id = j.optJSONObject("device")?.optString("id")
        }
        if (id == null) id = phone(t)
        if (id == null) return null
        val n = when (cur) { "off" -> "context"; "context" -> "track"; else -> "off" }
        lg("repeat $cur -> $n")
        return if (ok(call(c, "PUT", "/me/player/repeat?state=$n&device_id=" + enc(id)))) n else null
    }

    private fun lev(a: String, b: String): Int {
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var pr = d[0]; d[0] = i
            for (j in 1..b.length) {
                val tmp = d[j]
                d[j] = minOf(d[j] + 1, d[j - 1] + 1, pr + if (a[i - 1] == b[j - 1]) 0 else 1)
                pr = tmp
            }
        }
        return d[b.length]
    }

    private fun fixArtist(t: String, phrase: String): String? {
        val (_, a0) = queries(phrase).firstOrNull() ?: return null
        if (a0 == null) return null
        val r = http("GET", "$API/search?type=artist&limit=10&q=" + enc(a0), t, null)
        if (r.first != 200) return null
        val items = JSONObject(r.second).getJSONObject("artists").getJSONArray("items")
        var best: String? = null
        var bd = 1.0
        val x = a0.lowercase()
        for (i in 0 until items.length()) {
            val n = items.getJSONObject(i).getString("name")
            val d = lev(x, n.lowercase()).toDouble() / maxOf(x.length, n.length, 1)
            if (d < bd) { bd = d; best = n }
        }
        lg("artist fuzzy: '$a0' -> '$best' d=$bd")
        return if (bd <= 0.4) best else null
    }

    private fun fuzzy(t: String, phrase: String, artistOverride: String? = null): String? {
        val (q0, a0) = queries(phrase).firstOrNull() ?: return null
        if (a0 == null || !q0.startsWith("track:")) return null
        val artist = artistOverride ?: a0
        val track = q0.removePrefix("track:").substringBefore(" artist:").lowercase()
        var best: String? = null
        var bd = 1.0
        val qs = listOf("artist:$artist") + track.split(" ").filter { it.length >= 4 }.map { "artist:$artist $it" }
        for (qq in qs) for (off in listOf(0, 10, 20)) {
            val r = http("GET", "$API/search?type=track&limit=10&offset=$off&q=" + enc(qq), t, null)
            if (r.first != 200) break
            val items = JSONObject(r.second).getJSONObject("tracks").getJSONArray("items")
            if (items.length() == 0) break
            for (i in 0 until items.length()) {
                val o = items.getJSONObject(i)
                val ar = o.getJSONArray("artists")
                var ok = false
                for (k in 0 until ar.length())
                    if (ar.getJSONObject(k).getString("name").lowercase().contains(artist.lowercase().take(4))) ok = true
                if (!ok) continue
                val n = o.getString("name").lowercase().substringBefore(" (").substringBefore(" - ")
                val dist = lev(track, n).toDouble() / maxOf(track.length, n.length, 1)
                if (dist < bd) { bd = dist; best = o.getString("uri") }
            }
        }
        lg("fuzzy: best=$bd track='$track' artist=$artist")
        return if (bd <= 0.6) best else null
    }

    fun play(c: Context, phrases: List<String>, device: String? = null): Boolean {
        try {
            val t = access(c) ?: return false
            val uri = phrases.asSequence().flatMap { queries(it).asSequence() }
                .mapNotNull { (q, a) -> search(t, q, a) }.firstOrNull()
                ?: phrases.asSequence().mapNotNull { fuzzy(t, it) }.firstOrNull()
                ?: phrases.asSequence().mapNotNull { ph ->
                    val ra = fixArtist(t, ph) ?: return@mapNotNull null
                    val tr = queries(ph).first().first.removePrefix("track:").substringBefore(" artist:")
                    search(t, "track:$tr artist:$ra", ra) ?: fuzzy(t, ph, ra)
                }.firstOrNull()
            if (uri == null) { lg("no match: $phrases"); return false }
            var id = device ?: phone(t)
            if (id == null) {
                id = wakeAndFind(c, t)
            }
            if (id == null) { lg("no phone device"); return false }
            val body = JSONObject().put("uris", JSONArray().put(uri)).toString()
            var r = http("PUT", "$API/me/player/play?device_id=" + enc(id), t, body)
            lg("play dev=$id remote=${device != null} -> ${r.first}")
            if (r.first == 404 && device != null) {
                val pid = phone(t)
                if (pid != null && pid != id) {
                    r = http("PUT", "$API/me/player/play?device_id=" + enc(pid), t, body)
                    lg("retry phone=$pid -> ${r.first}")
                }
            }
            if (r.first >= 300) lg("play err ${r.first}: ${r.second}")
            return r.first < 300
        } catch (e: Exception) {
            lg("play err: $e")
            return false
        }
    }

    data class Item(val name: String, val sub: String, val uri: String, val id: String,
                    val mine: Boolean = false, val total: Int = 0)
    data class Source(val name: String, val context: String?, val tracks: List<Item>, val current: String, val kind: String = "", val owner: String = "", val next: Int = -1, val path: String = "", val total: Int = 0)
    data class State(val playing: Boolean, val title: String, val artist: String, val uri: String,
                     val shuffle: Boolean, val repeat: String, val liked: Boolean,
                     val volume: Int = -1, val pos: Long = 0, val dur: Long = 0, val at: Long = 0)

    @Volatile private var likedUri = ""
    @Volatile private var likedVal = false

    private fun call(c: Context, method: String, path: String, body: String? = null): Pair<Int, String>? {
        return try {
            val t = access(c) ?: return null
            val b = body ?: if (method == "GET") null else ""
            val r = http(method, API + path, t, b)
            if (r.first >= 300) lg("api $method $path -> ${r.first}: ${r.second}")
            r
        } catch (e: Exception) { lg("api $path: $e"); null }
    }

    fun cover(c: Context): android.graphics.Bitmap? = try {
        val r = call(c, "GET", "/me/player")
        val uri = JSONObject(r!!.second).getJSONObject("context").getString("uri")
        val id = uri.substringAfter(":playlist:", "")
        if (id.isEmpty()) null else {
            val i = call(c, "GET", "/playlists/$id/images")!!
            val url = org.json.JSONArray(i.second).getJSONObject(0).getString("url")
            java.net.URL(url).openStream().use { android.graphics.BitmapFactory.decodeStream(it) }
        }
    } catch (e: Exception) { lg("cover: $e"); null }

    private fun ok(r: Pair<Int, String>?) = r != null && r.first < 300

    fun send(c: Context, method: String, path: String, device: String): Boolean {
        val sep = if (path.contains("?")) "&" else "?"
        return ok(call(c, method, path + sep + "device_id=" + enc(device)))
    }

    fun find(c: Context, type: String, q: String): List<Item>? {
        val r = call(c, "GET", "/search?type=$type&limit=10&q=" + enc(q)) ?: return null
        if (r.first != 200) return null
        val a = JSONObject(r.second).getJSONObject(type + "s").getJSONArray("items")
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { o ->
            val sub = when (type) {
                "track", "album" -> o.optJSONArray("artists")?.optJSONObject(0)?.optString("name") ?: ""
                "playlist" -> o.optJSONObject("owner")?.optString("display_name") ?: ""
                else -> ""
            }
            Item(o.optString("name"), sub, o.optString("uri"), o.optString("id"))
        }
    }

    private fun startOn(c: Context, t: String, device: String?, body: String): Boolean {
        val id = device ?: phone(t) ?: wakeAndFind(c, t)
        if (id == null) { lg("no phone device"); return false }
        var r = call(c, "PUT", "/me/player/play?device_id=" + enc(id), body)
        lg("start remote=${device != null} -> ${r?.first}")
        if (r?.first == 404 && device == null) {
            val pid = wakeAndFind(c, t)
            if (pid != null) {
                r = call(c, "PUT", "/me/player/play?device_id=" + enc(pid), body)
                lg("start retry -> ${r?.first}")
            }
        }
        return ok(r)
    }

    fun playItem(c: Context, type: String, uri: String, device: String?): Boolean {
        val t = access(c) ?: return false
        val body = if (type == "track") JSONObject().put("uris", JSONArray().put(uri))
            else JSONObject().put("context_uri", uri)
        return startOn(c, t, device, body.toString())
    }

    private val mem = java.util.concurrent.ConcurrentHashMap<String, Any>()

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> cached(key: String, load: () -> T?): T? {
        val old = mem[key] as T? ?: return load()?.also { mem[key] = it }
        Thread { try { load()?.let { mem[key] = it } } catch (e: Exception) { lg("refresh $key: $e") } }.start()
        return old
    }

    private fun allItems(c: Context, path: String, cap: Int = 500): List<JSONObject>? {
        fun page(offset: Int): JSONObject? {
            val r = call(c, "GET", "$path?limit=50&offset=$offset") ?: return null
            return if (r.first == 200) JSONObject(r.second) else null
        }
        val first = page(0) ?: return null
        val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
        try {
            val rest = (50 until minOf(first.optInt("total"), cap) step 50)
                .map { o -> pool.submit(java.util.concurrent.Callable { page(o) }) }
            val pages = listOf(first) + rest.map { it.get() ?: return null }
            return pages.flatMap { j ->
                val a = j.getJSONArray("items")
                (0 until a.length()).mapNotNull { a.optJSONObject(it) }
            }
        } finally { pool.shutdown() }
    }

    fun playlists(c: Context, ownOnly: Boolean): List<Item>? = cached("pl$ownOnly") { loadPlaylists(c, ownOnly) }

    private fun loadPlaylists(c: Context, ownOnly: Boolean): List<Item>? {
        val mine = cached("me") {
            call(c, "GET", "/me")?.takeIf { it.first == 200 }?.let { JSONObject(it.second).optString("id") }
        } ?: ""
        val all = allItems(c, "/me/playlists") ?: return null
        val out = all.filter { !ownOnly || mine.isEmpty() || it.optBoolean("collaborative") ||
            it.optJSONObject("owner")?.optString("id") == mine }
        lg("playlists: total=${all.size} shown=${out.size}")
        return out.map { Item(it.optString("name"),
            it.optJSONObject("owner")?.optString("display_name") ?: "",
            it.optString("uri"), it.optString("id"),
            mine.isEmpty() || it.optJSONObject("owner")?.optString("id") == mine,
            (it.optJSONObject("items") ?: it.optJSONObject("tracks"))?.optInt("total") ?: 0) }
    }

    fun addToPlaylist(c: Context, playlist: String, uri: String): Boolean =
        ok(call(c, "POST", "/playlists/$playlist/items",
            JSONObject().put("uris", JSONArray().put(uri)).toString()))

    fun devices(c: Context): List<Item>? {
        val r = call(c, "GET", "/me/player/devices") ?: return null
        if (r.first != 200) return null
        val a = JSONObject(r.second).getJSONArray("devices")
        return (0 until a.length()).map { a.getJSONObject(it) }
            .map { Item(it.optString("name"), it.optString("type"), "", it.optString("id")) }
    }

    fun state(c: Context): State? {
        val r = call(c, "GET", "/me/player") ?: return null
        if (r.first == 204) return State(false, "", "", "", false, "off", false)
        if (r.first != 200) return null
        val j = JSONObject(r.second)
        val o = j.optJSONObject("item")
        val uri = o?.optString("uri") ?: ""
        if (uri.isNotEmpty() && uri != likedUri) {
            val l = call(c, "GET", "/me/library/contains?uris=" + enc(uri))
            if (l?.first == 200) { likedVal = JSONArray(l.second).optBoolean(0); likedUri = uri }
        }
        val sm = j.opt("smart_shuffle").toString()
        if (sm != smartRaw) { smartRaw = sm; lg("smart_shuffle=" + sm) }
        smartOn = j.optBoolean("smart_shuffle", false)
        return State(j.optBoolean("is_playing"), o?.optString("name") ?: "",
            o?.optJSONArray("artists")?.optJSONObject(0)?.optString("name") ?: "", uri,
            j.optBoolean("shuffle_state"), j.optString("repeat_state", "off"),
            uri == likedUri && likedVal,
            j.optJSONObject("device")?.optInt("volume_percent", -1) ?: -1,
            j.optLong("progress_ms"), o?.optLong("duration_ms") ?: 0L,
            android.os.SystemClock.elapsedRealtime())
    }

    private fun track(o: JSONObject) = Item(o.optString("name"),
        o.optJSONArray("artists")?.optJSONObject(0)?.optString("name") ?: "",
        o.optString("uri"), o.optString("id"))

    private fun pages(c: Context, path: String): List<Item>? = cached("tr$path") {
        allItems(c, path)?.mapNotNull { w ->
            val o = w.optJSONObject("item") ?: w.optJSONObject("track") ?: w
            if (o.optString("uri").isNotEmpty()) track(o) else null
        }
    }

    private fun chunk(c: Context, path: String, offset: Int): Pair<List<Item>, Int>? = cached("ch$path@$offset") {
        val r = call(c, "GET", "$path?limit=50&offset=$offset")
        if (r == null || r.first != 200) { lg("chunk $path@$offset -> ${r?.first}"); null } else {
            val j = JSONObject(r.second)
            val a = j.getJSONArray("items")
            val out = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { w ->
                val o = w.optJSONObject("item") ?: w.optJSONObject("track") ?: w
                if (o.optString("uri").isNotEmpty()) track(o) else null
            }
            val n = offset + a.length()
            Pair(out, if (a.length() == 0 || n >= j.optInt("total")) -1 else n)
        }
    }

    fun playlistChunk(c: Context, id: String, offset: Int) = chunk(c, "/playlists/$id/items", offset)

    fun moreChunk(c: Context, path: String, offset: Int) = chunk(c, path, offset)

    fun albumChunk(c: Context, id: String, offset: Int) = chunk(c, "/albums/$id/tracks", offset)

    fun playlistsChunk(c: Context, offset: Int): Pair<List<Item>, Int>? = cached("plch$offset") {
        val mine: String = cached("me") {
            call(c, "GET", "/me")?.takeIf { it.first == 200 }?.let { JSONObject(it.second).optString("id") }
        } ?: ""
        val r = call(c, "GET", "/me/playlists?limit=50&offset=$offset")
        if (r == null || r.first != 200) { lg("playlists@$offset -> ${r?.first}"); null } else {
            val j = JSONObject(r.second)
            val a = j.getJSONArray("items")
            val out = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map {
                Item(it.optString("name"),
                    it.optJSONObject("owner")?.optString("display_name") ?: "",
                    it.optString("uri"), it.optString("id"),
                    mine.isEmpty() || it.optJSONObject("owner")?.optString("id") == mine || it.optBoolean("collaborative"),
                    (it.optJSONObject("items") ?: it.optJSONObject("tracks"))?.optInt("total") ?: 0)
            }
            val n = offset + a.length()
            Pair(out, if (a.length() == 0 || n >= j.optInt("total")) -1 else n)
        }
    }

    fun source(c: Context, lazy: Boolean = false): Source? {
        val r = call(c, "GET", "/me/player") ?: return null
        if (r.first == 204) return Source("Nothing playing", null, emptyList(), "")
        if (r.first != 200) return null
        val j = JSONObject(r.second)
        val current = j.optJSONObject("item")?.optString("uri") ?: ""
        val ctx = j.optJSONObject("context")
        val type = ctx?.optString("type") ?: ""
        val uri = ctx?.optString("uri") ?: ""
        val id = uri.substringAfterLast(':')
        var name = ""
        var kind = ""
        var owner = ""
        var context: String? = uri
        var path = ""
        var total = 0
        var nx = -1
        fun head(p: String): List<Item>? {
            if (!lazy) return pages(c, p)
            path = p
            val h = chunk(c, p, 0)
            nx = h?.second ?: -1
            return h?.first
        }
        val list = when (type) {
            "playlist" -> {
                val nb = cached("pl3$id") {
                    call(c, "GET", "/playlists/$id")?.takeIf { it.first == 200 }
                        ?.let { r2 ->
                            val o = JSONObject(r2.second)
                            o.optString("name") + "\u0001" + (o.optJSONObject("owner")?.let { w -> w.optString("display_name").ifEmpty { w.optString("id") } } ?: "") + "\u0001" + ((o.optJSONObject("items") ?: o.optJSONObject("tracks"))?.optInt("total") ?: 0)
                        }
                } ?: ""
                name = nb.substringBefore('\u0001')
                owner = nb.substringAfter('\u0001', "").substringBefore('\u0001')
                total = nb.substringAfterLast('\u0001').toIntOrNull() ?: 0
                kind = "playlist"
                head("/playlists/$id/items")
            }
            "album" -> {
                name = j.optJSONObject("item")?.optJSONObject("album")?.optString("name") ?: "Album"
                kind = "album"
                total = j.optJSONObject("item")?.optJSONObject("album")?.optInt("total_tracks") ?: 0
                owner = j.optJSONObject("item")?.optJSONObject("album")?.optJSONArray("artists")?.optJSONObject(0)?.optString("name") ?: ""
                head("/albums/$id/tracks")
            }
            "collection" -> { name = "Liked Songs"; context = null; if (lazy) total = call(c, "GET", "/me/tracks?limit=1")?.takeIf { it.first == 200 }?.let { JSONObject(it.second).optInt("total") } ?: 0; head("/me/tracks") }
            else -> null
        }
        if (list != null && list.isNotEmpty()) return Source(name, context, list, current, kind, owner, nx, path, total)
        val q = call(c, "GET", "/me/player/queue") ?: return null
        if (q.first != 200) return null
        val o = JSONObject(q.second)
        val next = ArrayList<Item>()
        o.optJSONObject("currently_playing")?.let { next.add(track(it)) }
        val a = o.optJSONArray("queue") ?: JSONArray()
        for (i in 0 until a.length()) a.optJSONObject(i)?.let { next.add(track(it)) }
        return Source(if (name.isEmpty()) "Up next" else "$name (up next)", null, next, current)
    }

    fun playFrom(c: Context, context: String?, uris: List<String>, index: Int, device: String?): Boolean {
        val t = access(c) ?: return false
        val body = if (context != null)
            JSONObject().put("context_uri", context).put("offset", JSONObject().put("uri", uris[index]))
        else JSONObject().put("uris", JSONArray(uris.drop(index).take(50)))
        return startOn(c, t, device, body.toString())
    }

    fun setLiked(c: Context, uri: String, on: Boolean): Boolean {
        val done = ok(call(c, if (on) "PUT" else "DELETE", "/me/library?uris=" + enc(uri)))
        if (done) { likedUri = uri; likedVal = on; mem.remove("likedAll") }
        return done
    }

    data class Artist(val id: String, val name: String, val uri: String)

    fun nowArtist(c: Context): Artist? {
        val r = call(c, "GET", "/me/player") ?: return null
        if (r.first != 200) return null
        val a = JSONObject(r.second).optJSONObject("item")?.optJSONArray("artists")?.optJSONObject(0) ?: return null
        val id = a.optString("id")
        if (id.isEmpty()) return null
        return Artist(id, a.optString("name"), a.optString("uri"))
    }

    fun playlistTracks(c: Context, id: String): List<Item>? = pages(c, "/playlists/$id/items")

    fun albumTracks(c: Context, id: String): List<Item>? = pages(c, "/albums/$id/tracks")

    fun artistTop(c: Context, a: Artist): List<Item>? = cached("top" + a.id) { loadTop(c, a) }

    private fun loadTop(c: Context, a: Artist): List<Item>? {
        val r = call(c, "GET", "/artists/" + a.id + "/top-tracks?market=from_token")
        if (r != null && r.first == 200) {
            val arr = JSONObject(r.second).optJSONArray("tracks")
            if (arr != null && arr.length() > 0) {
                lg("artistTop: top-tracks ok")
                return (0 until minOf(5, arr.length())).mapNotNull { arr.optJSONObject(it) }.map { track(it) }
            }
        }
        lg("artistTop: top-tracks unavailable (" + r?.first + "), using search")
        val s = call(c, "GET", "/search?type=track&limit=10&q=" + enc("artist:\"" + a.name + "\""))
        if (s == null || s.first != 200) return null
        val arr = JSONObject(s.second).optJSONObject("tracks")?.optJSONArray("items") ?: return null
        val out = ArrayList<Item>()
        val seen = HashSet<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val ar = o.optJSONArray("artists") ?: continue
            if ((0 until ar.length()).none { ar.optJSONObject(it)?.optString("id") == a.id }) continue
            if (seen.add(o.optString("name").lowercase())) out.add(track(o))
            if (out.size == 5) break
        }
        return out
    }

    fun artistAlbums(c: Context, artistId: String): List<Item>? = cached("alb" + artistId) { loadAlbums(c, artistId) }

    private fun loadAlbums(c: Context, artistId: String): List<Item>? {
        val out = ArrayList<Item>()
        var offset = 0
        while (offset < 200) {
            val r = call(c, "GET", "/artists/" + artistId + "/albums?include_groups=album,single&limit=10&offset=" + offset) ?: return null
            if (r.first != 200) return null
            val j = JSONObject(r.second)
            val a = j.optJSONArray("items") ?: break
            if (a.length() == 0) break
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                val yr = o.optString("release_date").take(4)
                val kind = if (o.optString("album_type") == "single") "Single" else "Album"
                out.add(Item(o.optString("name"), if (yr.isEmpty()) kind else kind + " · " + yr, o.optString("uri"), o.optString("id")))
            }
            offset += 10
            if (offset >= j.optInt("total")) break
        }
        return out.distinctBy { it.name.lowercase() }
    }

    private class Liked(val artists: List<String>, val item: Item)

    private fun loadLiked(c: Context): List<Liked>? {
        val rows = allItems(c, "/me/tracks", 2000) ?: return null
        val out = rows.mapNotNull { w ->
            val o = w.optJSONObject("track") ?: w.optJSONObject("item") ?: w
            if (o.optString("uri").isEmpty()) return@mapNotNull null
            val ar = o.optJSONArray("artists") ?: JSONArray()
            val keys = ArrayList<String>()
            for (i in 0 until ar.length()) {
                val a = ar.optJSONObject(i) ?: continue
                a.optString("id").takeIf { it.isNotEmpty() }?.let { keys.add(it) }
                a.optString("name").takeIf { it.isNotEmpty() }?.let { keys.add("n:" + it.lowercase()) }
            }
            Liked(keys, track(o))
        }
        lg("liked: rows=${rows.size} usable=${out.size}")
        return out
    }

    fun artistLiked(c: Context, artistId: String, artistName: String = ""): List<Item>? {
        val all = cached("likedAll") { loadLiked(c) } ?: return null
        val nk = "n:" + artistName.lowercase()
        val res = all.filter { artistId in it.artists || (artistName.isNotEmpty() && nk in it.artists) }.map { it.item }
        lg("artistLiked: id=$artistId name=$artistName total=${all.size} matched=${res.size}")
        return res
    }

    private val plSpans = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Long>>()

    private fun addedAt(c: Context, id: String, offset: Int): Long {
        for (p in listOf("/playlists/$id/items", "/playlists/$id/tracks")) {
            val r = call(c, "GET", "$p?limit=1&offset=$offset") ?: return 0L
            if (r.first != 200) continue
            val a = JSONObject(r.second).optJSONArray("items") ?: return 0L
            val s = a.optJSONObject(0)?.optString("added_at") ?: return 0L
            return try { java.time.Instant.parse(s).toEpochMilli() } catch (e: Exception) { 0L }
        }
        return 0L
    }

    // (ilk eklenme, son eklenme) epoch ms; API olusturma/guncelleme tarihi vermiyor
    fun playlistSpans(c: Context, pls: List<Item>): Map<String, Pair<Long, Long>> {
        val todo = pls.filter { !plSpans.containsKey(it.id) && it.total > 0 }
        if (todo.isNotEmpty()) {
            val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
            try {
                todo.map { pl ->
                    pool.submit(java.util.concurrent.Callable {
                        plSpans[pl.id] = Pair(addedAt(c, pl.id, 0), addedAt(c, pl.id, pl.total - 1))
                        0
                    })
                }.forEach { it.get() }
            } finally { pool.shutdown() }
        }
        return plSpans
    }
}
