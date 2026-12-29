package com.versucher.melowright

import android.app.*
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import java.util.Locale

class StripService : Service() {
    companion object { var inst: StripService? = null }

    private lateinit var wm: WindowManager
    private lateinit var root: LinearLayout
    private lateinit var handle: View
    private lateinit var narrow: LinearLayout
    private lateinit var wide: LinearLayout
    private lateinit var title: TextView
    private lateinit var artist: TextView
    private lateinit var bt: IconView
    private val hearts = ArrayList<IconView>()
    private val plays = ArrayList<IconView>()
    private val mics = ArrayList<IconView>()
    private var open = false
    private lateinit var panel: LinearLayout
    private lateinit var lp: WindowManager.LayoutParams
    private lateinit var device: IconView
    private val shuffles = ArrayList<IconView>()
    private val loops = ArrayList<IconView>()
    private var panelOpen = false
    private var sticky = false
    private lateinit var ticker: StripBox
    private var tickerDownAt = 0L
    private lateinit var tcol: LinearLayout
    private lateinit var tline: LinearLayout
    private lateinit var trow: LinearLayout
    private lateinit var tickHeart: IconView
    private lateinit var tickBar: TickBar
    private val tbtns = ArrayList<IconView>()
    private var autoW = 0
    private var lastSw = 0
    private var settingsSync: () -> Unit = {}
    private var fullView: LinearLayout? = null
    private var fullScroll: android.widget.ScrollView? = null

    private var fullStale = false
    private var fullTab = 0
    private var smallDns: () -> Unit = {}

    private val sysHost = arrayOfNulls<LinearLayout>(2)
    private val sysCards = arrayOfNulls<LinearLayout>(2)

    private fun mountSys(i: Int) {
        val c = sysCards[i] ?: return
        val host = sysHost[i] ?: return
        (c.parent as? android.view.ViewGroup)?.removeView(c)
        host.removeAllViews()
        host.addView(c, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }

    private fun sysCard(host: LinearLayout, name: String, tint: Long, body: LinearLayout) {
        body.background = null
        body.setPadding(dp(4), 0, 0, dp(8))
        body.visibility = View.GONE
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val bar = View(this).apply {
            background = GradientDrawable().apply { setColor(tint.toInt()); cornerRadius = dp(3).toFloat() }
        }
        val ttl = TextView(this).apply {
            text = name; textSize = 17f; setTextColor(0xFFF1ECE3.toInt()); gravity = Gravity.CENTER_VERTICAL; asHead()
        }
        val chev = TextView(this).apply {
            text = "\u203A"; textSize = 22f; gravity = Gravity.CENTER; setTextColor(0xFFA4A19D.toInt())
        }
        top.addView(bar, LinearLayout.LayoutParams(dp(5), dp(24)).apply { rightMargin = dp(10) })
        top.addView(ttl, LinearLayout.LayoutParams(0, dp(46), 1f))
        top.addView(chev, LinearLayout.LayoutParams(dp(28), dp(46)))
        top.setOnClickListener {
            val closed = body.visibility == View.GONE
            body.visibility = if (closed) View.VISIBLE else View.GONE
            chev.animate().rotation(if (closed) 90f else 0f).setDuration(160).start()
            arm()
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(10), 0)
            background = GradientDrawable().apply { setColor(0xFF1A1D22.toInt()); cornerRadius = dp(14).toFloat() }
        }
        card.addView(top, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46)))
        card.addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        host.addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8); leftMargin = dp(8); rightMargin = dp(8)
        })
    }

    private fun sysPage(i: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(6), 0, dp(16))
        val host = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        sysHost[i] = host
        addView(host, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        mountSys(i)
        sysCard(this, "Network", 0xFFE58A7B, utilPage().apply { removeViewAt(0) })
        sysCard(this, "KDE", 0xFF9A86D6, kdePage())
    }

    fun fullPage(onClose: () -> Unit): View {
        show(false)
        val v = LinearLayout(this)
        v.orientation = LinearLayout.VERTICAL
        v.setPadding(dp(12), dp(8), dp(12), dp(8))
        v.setBackgroundColor(0xFF0B0C0E.toInt())
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val name = TextView(this).apply {
            text = "Settings"; textSize = 20f; setTextColor(0xFFF1ECE3.toInt()); asHead()
            setPadding(dp(8), 0, 0, 0)
        }
        val close = TextView(this).apply {
            text = "\u2715"; textSize = 20f; gravity = Gravity.CENTER; setTextColor(0xFFF1ECE3.toInt())
            setOnClickListener { onClose() }
        }
        head.addView(name, LinearLayout.LayoutParams(0, dp(48), 1f))
        head.addView(close, LinearLayout.LayoutParams(dp(48), dp(48)))
        name.gravity = Gravity.CENTER_VERTICAL
        v.addView(head)
        val sc = android.widget.ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        sc.addView(tickerSettings(true))
        val sys = android.widget.ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        sys.addView(sysPage(1))
        val fullDns = dnsRefresh
        dnsRefresh = { smallDns(); fullDns() }
        val pg = Pager(this)
        pg.addView(sc)
        pg.addView(sys)
        val tabs = LinearLayout(this).apply { setPadding(0, dp(2), 0, dp(8)) }
        val tabViews = listOf("Strip", "System").map { n -> label(14f, Color.WHITE).apply { text = n; gravity = Gravity.CENTER } }
        tabViews.forEachIndexed { i, t ->
            t.setOnClickListener { pg.go(i) }
            tabs.addView(t, LinearLayout.LayoutParams(0, dp(36), 1f).apply { leftMargin = dp(3); rightMargin = dp(3) })
        }
        pg.onPage = { p ->
            fullTab = p
            tabViews.forEachIndexed { i, t ->
                t.setTextColor(if (i == p) Accent.hover() else 0xFFA4A19D.toInt())
                t.background = GradientDrawable().apply {
                    setColor(if (i == p) Accent.soft() else Color.TRANSPARENT)
                    cornerRadius = dp(8).toFloat()
                }
            }
        }
        pg.go(fullTab)
        v.addView(tabs)
        v.addView(pg, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        fullView = v
        fullScroll = sc
        fullStale = false
        return v
    }

    // The small window took over the sync hooks meanwhile: rebuild the full page.
    fun fullResume() {
        dnsRefresh()
        if (!fullStale) return
        fullStale = false
        fullScroll?.let { it.removeAllViews(); it.addView(tickerSettings(true)) }
    }

    fun fullClosed(v: View) {
        if (v !== fullView) return
        fullView = null
        fullScroll = null
        dnsRefresh = smallDns
        pageScroll?.let { it.removeAllViews(); it.addView(tickerSettings()) }
    }

    private fun openFull() {
        show(false)
        startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    private var pageScroll: android.widget.ScrollView? = null
    private var kdeScroll: android.widget.ScrollView? = null
    private lateinit var tickPlus: IconView
    private lateinit var tickGear: TextView
    private lateinit var tickSpot: IconView
    private lateinit var tickSearch: IconView
    private lateinit var tickList: IconView
    private lateinit var tickLyr: TextView
    private var spView: LinearLayout? = null
    private var spClosedAt = 0L
    private var cellW = 0
    private var cellGap = 0
    private var snapY = -1
    private var snapHome = 0
    private var resSeen: Pair<Int, Boolean>? = null
    private var resLast: Pair<Int, Boolean>? = null
    private val resLoop: Runnable = object : Runnable {
        override fun run() { resSync(false); h.postDelayed(this, 700) }
    }

    // Outer edge of the strip (plus the lyrics box) measured from the nearest screen edge.
    private fun resMeasure(): Pair<Int, Boolean>? {
        if (!prefs.getBoolean("reson", false) || !prefs.getBoolean("resauto", false)) return null
        if (ticker.visibility != View.VISIBLE) return Pair(0, false)
        if (ticker.busy || ticker.height <= 0) return resSeen
        val loc = IntArray(2)
        ticker.getLocationOnScreen(loc)
        val y = if (snapY >= 0 && Math.abs(loc[1] - snapY) <= 3) snapHome else loc[1]
        val (top, bot) = lyrSpan(y, y + ticker.height)
        val sh = screenH()
        return if ((top + bot) / 2 < sh / 2) Pair(bot, true) else Pair(sh - top, false)
    }

    // Sends only after two equal readings, so animations do not resize apps repeatedly.
    private fun resSync(now: Boolean) {
        if (!::ticker.isInitialized) return
        val m = resMeasure()
        val stable = now || m == resSeen
        resSeen = m
        if (!stable) return
        Reserve.auto = m
        if (m == resLast) return
        resLast = m
        if (prefs.getBoolean("reson", false)) Reserve.send(prefs) { }
    }
    private var tickWasOpen = false
    private var pagerRef: Pager? = null
    private var setScroll: android.widget.ScrollView? = null
    private var dnsRefresh: () -> Unit = {}
    private var quitting = false
    private lateinit var tickText: TextView
    private lateinit var tlp: WindowManager.LayoutParams
    private var lyrBox: LinearLayout? = null
    private var lyrEq: EqBars? = null
    private var lyrGap: View? = null
    private lateinit var llp: WindowManager.LayoutParams
    private var lyrAdded = false
    private val lyrRows = ArrayList<TextView>()
    private var lyrData: Lyrics.Data? = null
    private var lyrKey = ""
    private var lyrIdx = -2
    private var lyrState = "off"
    private var lyrStatusTv: TextView? = null
    private var repeatMode: String? = null
    private lateinit var vol: Slider
    private lateinit var light: Slider
    private lateinit var seek: Slider
    private var gen = 0
    private var remoteId: String? = null
    private var remoteName = ""
    private var rs: Spotify.State? = null
    private var lastPoll = 0L
    private var polling = false
    private var lastMode = ""
    private var notice = ""
    private var noticeUntil = 0L
    private val h = Handler(Looper.getMainLooper())
    private val collapse = Runnable { show(false) }
    private val prefs by lazy { OPrefs.of(getSharedPreferences("p", MODE_PRIVATE)) { screenW() > screenH() } }
    private var model: Model? = null
    private var speech: SpeechService? = null
    private var loading = false
    private var armedUntil = 0L
    private var sr: android.speech.SpeechRecognizer? = null
    private var asking = false
    private val askLater = Runnable { ask() }

    private fun lg(m: String) { android.util.Log.e("SStrip", m) }
    private fun wake(): String = prefs.getString("wake", "asistan") ?: "asistan"
    private fun on(): Boolean = prefs.getBoolean("on", true)

    override fun onBind(i: Intent?): IBinder? = null

    override fun onConfigurationChanged(c: android.content.res.Configuration) {
        super.onConfigurationChanged(c)
        h.postDelayed({ onRotate() }, 200)
    }

    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int {
        val w = i?.getStringExtra("wake")?.lowercase(Locale("tr"))?.replace(Regex("[^\\p{L}]"), "")
        if (!w.isNullOrEmpty()) {
            prefs.edit().putString("wake", w).apply()
            lg("wake=" + w)
            stopListen()
            if (on()) startListen()
        }
        if (i?.getBooleanExtra("fresh", false) == true && speech != null) {
            stopListen(); startListen()
        }
        i?.getStringExtra("act")?.let { noteAct(it) }
        i?.getStringExtra("fkey")?.let { k -> prefs.edit().putString(k, i.getStringExtra("fval")).apply(); fontCache.clear(); fontsChanged() }
        if (!quitting) Restarter.schedule(this, 600000L)
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!quitting) Restarter.schedule(this, 1000L)
        super.onTaskRemoved(rootIntent)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun ctl(): MediaController? = try {
        val l = getSystemService(MediaSessionManager::class.java)
            .getActiveSessions(ComponentName(this, MediaListener::class.java))
        l.firstOrNull { it.packageName == "com.spotify.music" }
    } catch (e: SecurityException) { null }

    private fun fg() {
        val n = buildNote()
        if (Build.VERSION.SDK_INT >= 34) {
            val sp = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            try {
                startForeground(1, n, sp or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } catch (e: SecurityException) {
                lg("fg mic denied: " + e.message)
                startForeground(1, n, sp)
            }
        } else startForeground(1, n)
    }

    private fun stopListen() {
        h.removeCallbacks(askLater)
        speech?.let { it.cancel(); it.shutdown() }
        speech = null
        mics.forEach { it.tint(Color.WHITE) }
    }

    private fun retry() {
        h.postDelayed({ if (on()) startListen() }, 5000)
    }

    private fun grammar(): String =
        "[\"" + (listOf(wake()) + groups.values.flatten()).joinToString("\", \"") + "\", \"[unk]\"]"

    private fun startListen() {
        if (asking || speech != null) return
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            lg("no RECORD_AUDIO"); return
        }
        val m = model
        if (m == null) {
            if (loading) return
            loading = true
            StorageService.unpack(this, "model", "model",
                { mm -> loading = false; model = mm; if (on()) startListen() },
                { e -> loading = false; lg("model err: " + e.message); retry() })
            return
        }
        try {
            fg()
            val rec = try { Recognizer(m, 16000f, grammar()) } catch (e: Exception) { Recognizer(m, 16000f) }
            speech = SpeechService(rec, 16000f).also {
                it.startListening(object : RecognitionListener {
                    override fun onPartialResult(r: String?) {
                        val part = try { JSONObject(r ?: "{}").optString("partial") } catch (e: Exception) { "" }
                        if (part.split(" ").any { cmd(it) != null }) h.removeCallbacks(askLater)
                    }
                    override fun onResult(r: String?) { onHeard(r) }
                    override fun onFinalResult(r: String?) {}
                    override fun onError(e: Exception?) { lg("rec err: " + e?.message); stopListen(); retry() }
                    override fun onTimeout() { stopListen(); retry() }
                })
            }
            mics.forEach { it.tint(0xFFFFD400.toInt()) }
        } catch (e: Exception) {
            lg("start err: " + e); stopListen(); retry()
        }
    }

    private val groups = mapOf(
        0 to listOf("beğen", "kalp", "favori"),
        1 to listOf("geri", "önceki"),
        2 to listOf("durdur", "oynat", "duraklat"),
        3 to listOf("sonraki", "ileri", "atla", "geç", "değiştir", "devam"),
        4 to listOf("döngü", "döngüye")
    )

    private var liked = false
    private var loopOn = false
    private var shuffleOn = false
    private val stopSpin = Runnable { hearts.forEach { it.loading = false } }

    private fun <T> bg(work: () -> T?, done: (T?) -> Unit) {
        Thread {
            val r = try { work() } catch (e: Exception) { lg("net: " + e); null }
            h.post { done(r) }
        }.start()
    }

    private var seenTitle = ""

    private fun curState(): Spotify.State? {
        val st = rs ?: return null
        if (remoteId != null) return st
        val t = ctl()?.metadata?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE)
        return if (st.title == t) st else null
    }

    private class FaceSpan(private val tf: android.graphics.Typeface) : android.text.style.MetricAffectingSpan() {
        override fun updateDrawState(p: android.text.TextPaint) { p.typeface = tf }
        override fun updateMeasureState(p: android.text.TextPaint) { p.typeface = tf }
    }

    private var tickLineKey = ""

    private fun styledLine(t: String, a: String, line: String): CharSequence {
        if (t.isEmpty() || a.isEmpty()) return line
        val s = android.text.SpannableString(line)
        val from = t.length + 3
        val fl = android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        s.setSpan(FaceSpan(songFace(1)), from, s.length, fl)
        
        s.setSpan(android.text.style.ForegroundColorSpan((tickFg() and 0x00FFFFFF) or 0xB3000000.toInt()), from, s.length, fl)
        return s
    }

    private fun isLiked(): Boolean = curState()?.liked == true

    private fun btOn(): Boolean = try {
        getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter?.isEnabled == true
    } catch (e: SecurityException) { false }

    private fun poll() {
        if (polling || (!open && !(tickerOn() && getSystemService(android.os.PowerManager::class.java).isInteractive))) return
        val every = if (remoteId != null) 3000 else if (open) 8000 else 15000
        if (SystemClock.elapsedRealtime() - lastPoll < every) return
        polling = true
        val app = applicationContext
        bg({ Spotify.state(app) }) { st ->
            polling = false
            lastPoll = SystemClock.elapsedRealtime()
            if (st != null) { rs = st; repeatMode = st.repeat; refresh() }
        }
    }

    private fun refresh() {
        var playing = false
        var shuf = false
        var mode = "off"
        var t = ""
        var a = ""
        if (remoteId == null) {
            val c = ctl()
            playing = c?.playbackState?.state == PlaybackState.STATE_PLAYING
            val ids = c?.playbackState?.customActions?.map { it.action } ?: emptyList()
            shuf = "TURN_SHUFFLE_OFF" in ids
            if ("TURN_REPEAT_ONE_OFF" in ids) mode = "track"
            else if ("TURN_REPEAT_ONE_ON" in ids) mode = "context"
            val md = c?.metadata
            t = md?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE) ?: ""
            a = md?.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST) ?: ""
            if (t != seenTitle) {
                seenTitle = t; lastPoll = 0
                h.postDelayed({ lastPoll = 0; refresh() }, 1500)
            }
            poll()
            mode = repeatMode ?: mode
        } else {
            poll()
            val st = rs
            if (st != null) { playing = st.playing; shuf = st.shuffle; mode = st.repeat; t = st.title; a = st.artist }
            a = if (a.isEmpty()) remoteName else a + " · " + remoteName
        }
        (handle as? IconView)?.beat = playing
        if (open) sliders()
        val l = isLiked()
        if (l != liked) { liked = l; h.removeCallbacks(stopSpin); stopSpin.run() }
        val green = 0xFF1DB954.toInt()
        hearts.forEach { it.icon(if (l) "heartFull" else "heart"); it.tint(if (l) 0xFFFF4D5A.toInt() else offTint(it)) }
        (handle as? IconView)?.icon(if (l) "heartFull" else "none")
        plays.forEach { it.icon(if (playing) "pause" else "play") }
        shuffles.forEach { it.icon(if (Spotify.smartOn) "smartShuffle" else "shuffle") }
        shuffles.forEach { it.tint(if (shuf || Spotify.smartOn) (if (Spotify.smartOn) Accent.hover() else green) else offTint(it)) }
        loops.forEach {
            it.icon(if (mode == "track") "loopOne" else "loop")
            it.tint(if (mode == "off") offTint(it) else green)
        }
        val now = SystemClock.elapsedRealtime()
        if (mode != lastMode) {
            if (lastMode.isNotEmpty() && open) {
                notice = when (mode) { "track" -> "Repeat: this song"; "context" -> "Repeat: playlist"; else -> "Repeat: off" }
                noticeUntil = now + 1500
            }
            lastMode = mode
        }
        val name = if (now < noticeUntil) notice else t.ifEmpty { "Spotify" }
        if (title.text.toString() != name) title.text = name
        val line = if (t.isEmpty()) "Spotify" else if (a.isEmpty()) t else "$t · $a"
        val lk = line + "|" + tickFg()
        if (lk != tickLineKey) { tickLineKey = lk; tickText.text = styledLine(t, a, line); if (::tcol.isInitialized) applyTickerWidth() }
        if (artist.text.toString() != a) artist.text = a
        if (artist.textSize != title.textSize) artist.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, title.textSize)
        device.tint(if (remoteId != null) green else Color.WHITE)
        bt.tint(if (btOn()) 0xFF2D8CFF.toInt() else 0xFF777777.toInt())
        tickProg()
        tickTint()
        lyrBtnTint()
        noteSync(t.ifEmpty { "Spotify" }, a, playing, shuf, mode, l)
    }

    private fun time(ms: Long) = String.format(Locale.US, "%d:%02d", ms / 60000, ms / 1000 % 60)

    private fun progress(): Pair<Long, Long> {
        if (remoteId != null) {
            val st = rs ?: return 0L to 0L
            val extra = if (st.playing) SystemClock.elapsedRealtime() - st.at else 0L
            return minOf(st.pos + extra, st.dur) to st.dur
        }
        val c = ctl() ?: return 0L to 0L
        val dur = c.metadata?.getLong(android.media.MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val ps = c.playbackState ?: return 0L to dur
        var pos = ps.position
        if (ps.state == PlaybackState.STATE_PLAYING)
            pos += ((SystemClock.elapsedRealtime() - ps.lastPositionUpdateTime) * ps.playbackSpeed).toLong()
        return pos.coerceIn(0L, maxOf(dur, 0L)) to dur
    }

    private fun maxLight(): Int {
        val id = resources.getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android")
        val m = if (id != 0) resources.getInteger(id) else 255
        return maxOf(m, android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, 0))
    }

    private fun sliders() {
        if (!seek.dragging) {
            val (pos, dur) = progress()
            seek.value = if (dur > 0) pos.toFloat() / dur else 0f
            seek.left = time(pos); seek.right = time(dur)
        }
        if (!vol.dragging) {
            val am = getSystemService(android.media.AudioManager::class.java)
            val s = android.media.AudioManager.STREAM_MUSIC
            if (remoteId == null) vol.value = am.getStreamVolume(s).toFloat() / am.getStreamMaxVolume(s)
            else rs?.let { if (it.volume >= 0) vol.value = it.volume / 100f }
        }
        if (!light.dragging) {
            val b = android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, 128)
            light.value = Math.sqrt(b.toDouble() / maxLight()).toFloat()
        }
    }

    private fun setVolume(v: Float, up: Boolean) {
        if (remoteId == null) {
            val am = getSystemService(android.media.AudioManager::class.java)
            val s = android.media.AudioManager.STREAM_MUSIC
            try { am.setStreamVolume(s, Math.round(v * am.getStreamMaxVolume(s)), 0) }
            catch (e: SecurityException) { lg("volume: " + e) }
        } else if (up) {
            val n = Math.round(v * 100)
            rs = rs?.copy(volume = n)
            remote("PUT", "/me/player/volume?volume_percent=" + n)
        }
    }

    private fun setLight(v: Float, up: Boolean) {
        if (!android.provider.Settings.System.canWrite(this)) {
            if (up) {
                show(false)
                startActivity(Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    android.net.Uri.parse("package:" + packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return
        }
        val cr = contentResolver
        val max = maxLight()
        android.provider.Settings.System.putInt(cr, android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE,
            android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        android.provider.Settings.System.putInt(cr, android.provider.Settings.System.SCREEN_BRIGHTNESS,
            Math.round(v * v * max).coerceAtLeast(1))
    }

    private fun seekTo(v: Float, up: Boolean) {
        val dur = progress().second
        if (dur <= 0) return
        val ms = (v * dur).toLong()
        seek.left = time(ms)
        if (!up) return
        if (remoteId != null) {
            rs = rs?.copy(pos = ms, at = SystemClock.elapsedRealtime())
            remote("PUT", "/me/player/seek?position_ms=" + ms)
        } else ctl()?.transportControls?.seekTo(ms)
    }

    private fun tick() {
        refresh()
        val sw = screenW()
        if (sw != lastSw) { lastSw = sw; onRotate() }
        h.postDelayed({ tick() }, if (open || (tickerOn() && prefs.getBoolean("tprog", false))) 500L else 2000L)
    }

    private data class Snap(val st: Int?, val id: String, val acts: String, val pos: Long)
    private fun snap(): Snap? {
        val c = ctl() ?: return null
        val ps = c.playbackState
        val pos = if (ps == null) 0L else ps.position +
            ((SystemClock.elapsedRealtime() - ps.lastPositionUpdateTime) * ps.playbackSpeed).toLong()
        val md = c.metadata
        val id = (md?.getString(android.media.MediaMetadata.METADATA_KEY_MEDIA_ID) ?: "") + "|" +
            (md?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE) ?: "")
        return Snap(ps?.state, id, ps?.customActions?.joinToString(",") { it.name.toString() } ?: "", pos)
    }
    private fun reacted(b: Snap?, a: Snap?, i: Int): Boolean {
        if (b == null || a == null) return false
        return b.st != a.st || b.id != a.id || b.acts != a.acts || (i == 1 && a.pos < b.pos - 1500)
    }

    private fun loop(c: MediaController) {
        val a = c.playbackState?.customActions
            ?.firstOrNull { it.action.contains("REPEAT", true) }
        if (a != null) c.transportControls.sendCustomAction(a, null)
        else {
            loopOn = !loopOn
            val b = android.os.Bundle()
            b.putInt("android.support.v4.media.session.argument.REPEAT_MODE", if (loopOn) 1 else 0)
            c.transportControls.sendCustomAction("android.support.v4.media.session.action.SET_REPEAT_MODE", b)
        }
    }

    private fun remote(method: String, path: String) {
        val id = remoteId ?: return
        val app = applicationContext
        bg({ Spotify.send(app, method, path, id) }) { ok ->
            if (ok != true) flash(0xFFFF6D00.toInt(), 3)
            h.postDelayed({ lastPoll = 0; refresh() }, 600)
        }
    }

    private fun repeatToggle(feedback: Boolean = false) {
        val app = applicationContext
        val dev = remoteId
        bg({ Spotify.cycleRepeat(app, dev) }) { m ->
            if (m == null) flash(0xFFFF6D00.toInt(), 3)
            else {
                repeatMode = m
                rs = rs?.copy(repeat = m)
                lastPoll = SystemClock.elapsedRealtime()
                if (feedback) flash(0xFF00E5FF.toInt(), 2)
                refresh()
            }
        }
    }

    private fun shuffle() {
        if (remoteId != null) {
            remote("PUT", "/me/player/shuffle?state=" + (rs?.shuffle != true))
            return
        }
        val c = ctl() ?: return flash(0xFFFF6D00.toInt(), 3)
        val a = c.playbackState?.customActions?.firstOrNull { it.action.contains("shuffle", true) }
        if (a != null) c.transportControls.sendCustomAction(a, null)
        else {
            shuffleOn = !shuffleOn
            val b = android.os.Bundle()
            b.putInt("android.support.v4.media.session.argument.SHUFFLE_MODE", if (shuffleOn) 1 else 0)
            c.transportControls.sendCustomAction("android.support.v4.media.session.action.SET_SHUFFLE_MODE", b)
        }
    }

    private fun spin() {
        hearts.forEach { it.loading = true }
        h.removeCallbacks(stopSpin)
        h.postDelayed(stopSpin, 3000)
    }

    private fun like() {
        hearts.forEach { v ->
            v.animate().scaleX(1.35f).scaleY(1.35f).setDuration(120).withEndAction {
                v.animate().scaleX(1f).scaleY(1f).setDuration(160).start()
            }.start()
        }
        val st = curState()
        if (st == null || st.uri.isEmpty()) { flash(0xFFFF6D00.toInt(), 3); lastPoll = 0; refresh(); return }
        spin()
        val app = applicationContext
        bg({ Spotify.setLiked(app, st.uri, !st.liked) }) { ok ->
            if (ok == true) rs = rs?.let { if (it.uri == st.uri) it.copy(liked = !st.liked) else it }
            else flash(0xFFFF6D00.toInt(), 3)
            lastPoll = 0; refresh()
        }
    }

    private fun prev() {
        if (remoteId != null) { remote("POST", "/me/player/previous"); return }
        val c = ctl() ?: return
        c.transportControls.skipToPrevious()
        val ps = c.playbackState
        val pos = if (ps == null) 0L else ps.position +
            ((SystemClock.elapsedRealtime() - ps.lastPositionUpdateTime) * ps.playbackSpeed).toLong()
        if (pos > 3000L) h.postDelayed({ c.transportControls.skipToPrevious() }, 300)
    }

    private fun playPause() {
        toggleAt = SystemClock.elapsedRealtime()
        lg("TANI playPause: " + Throwable().stackTrace.drop(1).take(6).joinToString(" < ") { it.methodName + ":" + it.lineNumber })
        if (remoteId != null) {
            remote("PUT", if (rs?.playing == true) "/me/player/pause" else "/me/player/play")
            return
        }
        val c = ctl() ?: return startSpotify()
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause()
        else c.transportControls.play()
    }

    private fun next() {
        if (remoteId != null) remote("POST", "/me/player/next")
        else ctl()?.transportControls?.skipToNext()
    }

    private fun bluetooth() {
        val granted = Build.VERSION.SDK_INT < 31 ||
            checkSelfPermission("android.permission.BLUETOOTH_CONNECT") == PackageManager.PERMISSION_GRANTED
        val action = when {
            !granted -> android.provider.Settings.ACTION_BLUETOOTH_SETTINGS
            btOn() -> "android.bluetooth.adapter.action.REQUEST_DISABLE"
            else -> "android.bluetooth.adapter.action.REQUEST_ENABLE"
        }
        try { startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Exception) { lg("bt err: " + e); flash(0xFFFF6D00.toInt(), 3) }
    }

    private fun startSpotify() {
        lg("spotify closed, starting")
        flash(0xFFFFFFFF.toInt(), 2); buzz()
        val am = getSystemService(android.media.AudioManager::class.java)
        am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PLAY))
        am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PLAY))
        Spotify.wake(this)
        var n = 0
        val p = object : Runnable {
            override fun run() {
                n++
                val c = ctl()
                if (c != null && c.packageName == "com.spotify.music") {
                    if (c.playbackState?.state != PlaybackState.STATE_PLAYING) c.transportControls.play()
                    flash(0xFF00E5FF.toInt(), 2)
                } else if (n < 20) h.postDelayed(this, 500)
                else flash(0xFFFF6D00.toInt(), 3)
            }
        }
        h.postDelayed(p, 1000)
    }

    private fun doCmd(i: Int) {
        if (remoteId != null) {
            if (i == 0 && isLiked()) { flash(0xFF00E5FF.toInt(), 3); return }
            flash(0xFFFFFFFF.toInt(), 2); buzz()
            when (i) { 0 -> like(); 1 -> prev(); 2 -> playPause(); 3 -> next(); 4 -> repeatToggle(true) }
            return
        }
        val c = ctl()
        if (c == null) { if (i == 2) startSpotify() else flash(0xFFFF6D00.toInt(), 3); return }
        if (i == 0 && isLiked()) { flash(0xFF00E5FF.toInt(), 3); return }
        flash(0xFFFFFFFF.toInt(), 2); buzz()
        if (i == 4) { repeatToggle(true); return }
        if (i == 0) { like(); return }
        val b = snap()
        when (i) { 0 -> like(); 1 -> prev(); 2 -> playPause(); 3 -> next() }
        h.postDelayed({
            flash(if (reacted(b, snap(), i)) 0xFF00E5FF.toInt() else 0xFFFF6D00.toInt(), 2)
        }, 1400)
    }
    private fun cmd(s: String): Int? = groups.entries.firstOrNull { s in it.value }?.key

    private var hold: Int? = null
    private fun base() = hold ?: (if (open) 0xEE0B0C0E.toInt() else 0xFF454B54.toInt())
    private var autoLook: Look? = null
    private var appliedName = ""
    private var coverKey = ""
    private fun lookName(): String = (prefs.getString("ttheme", Looks.CUSTOM) ?: Looks.CUSTOM)
        .replace("the Sleeve", "the Album").replace("the Shelf", "the Playlist")
    private fun look(): Look? {
        val n = lookName()
        return if (n == Looks.SLEEVE || n == Looks.SHELF) autoLook else Looks.fixed.firstOrNull { it.name == n }
    }
    private fun applyLook() {
        if (!::ticker.isInitialized) return
        val t = look()
        appliedName = lookName()
        tickBar.fill = if (prefs.contains("tprogfg")) progFg() else t?.bar ?: 0xFF1DB954.toInt()
        if (::seek.isInitialized) seek.seekColor = seekFg()
        tickBar.track = if (t == null) 0x44FFFFFF else (t.fg and 0x00FFFFFF) or 0x44000000
        tickBar.invalidate()
        tickText.setShadowLayer(if (t == null || t.name == Looks.GLASS) 4f else 0f, 0f, 1f, Color.BLACK)
        paint()
        tickTint()
        h.removeCallbacks(fillLoop)
        h.post(fillLoop)
    }
    private fun pickLook(n: String) {
        autoLook = null
        coverKey = ""
        prefs.edit().putString("ttheme", n).apply()
        refreshAuto()
        applyLook()
    }
    private fun previewLook(n: String): Look? {
        if (n == Looks.CUSTOM) return Look(n, prefs.getInt("tcolor", 0xCC121212.toInt()),
            prefs.getInt("tfg", Color.WHITE), 0xFF1DB954.toInt())
        if (n == Looks.SLEEVE || n == Looks.SHELF) {
            val md = ctl()?.metadata
            val art = md?.getBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: md?.getBitmap(android.media.MediaMetadata.METADATA_KEY_ART)
            return art?.let { Looks.from(it) }
        }
        return Looks.fixed.firstOrNull { it.name == n }
    }
    private fun mix(a: Int, b: Int, f: Float): Int = Color.argb(maxOf(Color.alpha(a), 90),
        (Color.red(a) + (Color.red(b) - Color.red(a)) * f).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * f).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f).toInt())
    private fun styleStrip() {
        if (!::ticker.isInitialized) return
        val s = ticker.background as? StripShape ?: return
        val glass = lookName() == Looks.GLASS
        val l = prefs.getInt("glevel", 50) / 100f
        s.round(dp(prefs.getInt("tradius", 15)).toFloat())
        s.glass = if (glass) 0.15f + 0.85f * l else 0f
        if (glass && hold == null) s.setColor(Color.argb(((0.8f - 0.62f * l) * 255).toInt(), 0x20, 0x28, 0x33))
        s.prog = mix(if (glass) 0x66202833 else tickColor(), tickFg(), 0.22f)
        s.invalidateSelf()
    }
    private val fillLoop: Runnable = object : Runnable {
        override fun run() {
            if (!::ticker.isInitialized) return
            val s = ticker.background as? StripShape ?: return
            if (!fillOn()) { s.frac = -1f; s.invalidateSelf(); return }
            val (pos, dur) = progress()
            val fr = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
            s.frac = fr
            if (::tickBar.isInitialized && tickBar.visibility == View.VISIBLE && tickBar.width > 0) {
                val ta = IntArray(2)
                val tb = IntArray(2)
                tickBar.getLocationOnScreen(ta)
                ticker.getLocationOnScreen(tb)
                s.fillFrom = (ta[0] - tb[0]).toFloat()
                s.fillTo = (ta[0] - tb[0] + tickBar.width).toFloat()
                if (!tickBar.dragging) { tickBar.frac = fr; tickBar.invalidate() }
            } else { s.fillFrom = -1f; s.fillTo = -1f }
            s.invalidateSelf()
            h.postDelayed(this, 500)
        }
    }
    private fun refreshAuto() {
        val n = lookName()
        if (n != Looks.SLEEVE && n != Looks.SHELF) return
        val md = ctl()?.metadata ?: return
        val art = md.getBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md.getBitmap(android.media.MediaMetadata.METADATA_KEY_ART)
        if (n == Looks.SLEEVE) {
            val t = Looks.from(art ?: return)
            if (t.bg != autoLook?.bg) { autoLook = t; applyLook() }
            return
        }
        val key = md.getString(android.media.MediaMetadata.METADATA_KEY_TITLE) + "|" +
            md.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST)
        if (key == coverKey) return
        coverKey = key
        Thread {
            val pic = Spotify.cover(this) ?: art
            if (pic != null) {
                val t = Looks.from(pic)
                h.post { if (lookName() == Looks.SHELF && coverKey == key) { autoLook = t; applyLook() } }
            }
        }.start()
    }
    private val lookLoop: Runnable = object : Runnable {
        override fun run() {
            if (lookName() != appliedName) applyLook()
            refreshAuto()
            h.postDelayed(this, 1500)
        }
    }
    private fun tickColor() = look()?.bg ?: prefs.getInt("tcolor", 0xFF454B54.toInt())
    private fun paint() {
        (root.background as GradientDrawable).setColor(base())
        if (::ticker.isInitialized) (ticker.background as GradientDrawable).setColor(hold ?: tickColor())
        styleStrip()
    }
    private fun flash(c: Int, n: Int) {
        for (k in 0 until n) {
            h.postDelayed({
                (root.background as GradientDrawable).setColor(c)
                (ticker.background as GradientDrawable).setColor(c)
            }, k * 250L)
            h.postDelayed({ paint() }, k * 250L + 120)
        }
    }
    private fun buzz() {
        try {
            (getSystemService(android.content.Context.VIBRATOR_SERVICE) as android.os.Vibrator)
                .vibrate(android.os.VibrationEffect.createOneShot(40, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (e: Exception) {}
    }

    private fun onHeard(j: String?) {
        val t = try { JSONObject(j ?: return).optString("text") } catch (e: Exception) { return }
        if (t.isBlank()) return
        lg("heard: " + t)
        val w = t.split(" ").filter { it.isNotEmpty() }
        val now = SystemClock.elapsedRealtime()
        val wi = w.indexOf(wake())
        val after: List<String> = if (wi >= 0) {
            armedUntil = now + 5000
            flash(0xFFFFD400.toInt(), 1)
            w.drop(wi + 1)
        } else if (now < armedUntil) w else return
        val i = after.mapNotNull { cmd(it) }.firstOrNull()
        if (i == null) {
            if (wi >= 0) {
                h.removeCallbacks(askLater)
                if (after.isEmpty()) h.postDelayed(askLater, 2000)
                else { armedUntil = 0; h.post { ask() } }
            }
            return
        }
        armedUntil = 0
        h.removeCallbacks(askLater)
        h.post { doCmd(i) }
    }

    private fun ask() {
        if (asking) return
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) {
            lg("no recognizer"); flash(0xFFFF6D00.toInt(), 3); return
        }
        asking = true
        stopListen()
        val am = getSystemService(android.media.AudioManager::class.java)
        val focus = android.media.AudioFocusRequest.Builder(
            android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).build()
        am.requestAudioFocus(focus)
        var done = false
        fun end(alts: List<String>, bad: Boolean = false) {
            if (done) return
            done = true
            am.abandonAudioFocusRequest(focus)
            sr?.destroy(); sr = null
            asking = false
            hold = null; paint()
            if (alts.isEmpty()) flash(if (bad) 0xFFFF1744.toInt() else 0xFFFF6D00.toInt(), 3) else act(alts)
            h.postDelayed({ if (on()) startListen() }, 400)
        }
        val ri = android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH
        val q = Intent(ri)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            .putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        if (Build.VERSION.SDK_INT >= 34) {
            val langs = arrayListOf("tr-TR", "en-US")
            q.putExtra(android.speech.RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
            q.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES, langs)
            q.putExtra(android.speech.RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH,
                android.speech.RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
            q.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, langs)
        }
        sr = android.speech.SpeechRecognizer.createSpeechRecognizer(this)
        sr?.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onReadyForSpeech(p: android.os.Bundle?) { hold = 0xFFFFD400.toInt(); paint(); buzz() }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(e: Int) { lg("google err: " + e); end(emptyList(), e != 7 && e != 6) }
            override fun onResults(r: android.os.Bundle?) {
                end(r?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION) ?: emptyList<String>())
            }
            override fun onPartialResults(p: android.os.Bundle?) {}
            override fun onEvent(t: Int, p: android.os.Bundle?) {}
        })
        sr?.startListening(q)
        h.postDelayed({ end(emptyList()) }, 12000)
    }

    private fun act(alts: List<String>) {
        lg("google: " + alts)
        val tr = Locale("tr")
        val verbs = listOf("çal", "aç", "oynat")
        val filler = setOf("şarkı", "şarkıyı", "şarkısını", "parça", "parçayı", "parçasını")
        fun words(t: String) = t.split(" ").filter { it.isNotEmpty() && it.lowercase(tr) != wake() }
        val w = words(alts[0]).map { it.lowercase(tr) }
        val play = w.size > 1 && w.last() in verbs
        val rest = (if (play) w.dropLast(1) else w).filter { it !in filler }
        if (!play || rest.all { cmd(it) != null }) {
            val c = rest.mapNotNull { cmd(it) }.firstOrNull() ?: w.mapNotNull { cmd(it) }.firstOrNull()
            if (c != null) doCmd(c) else flash(0xFFFF6D00.toInt(), 3)
            return
        }
        val phrases = alts.map { a ->
            val x = words(a)
            (if (x.isNotEmpty() && x.last().lowercase(tr) in verbs) x.dropLast(1) else x)
                .filter { it.lowercase(tr) !in filler }.joinToString(" ")
        }.filter { it.isNotBlank() }
        flash(0xFFFFFFFF.toInt(), 2); buzz()
        val app = applicationContext
        Thread {
            val ok = Spotify.play(app, phrases, remoteId)
            h.post { flash(if (ok) 0xFF00E5FF.toInt() else 0xFFFF6D00.toInt(), if (ok) 2 else 3) }
        }.start()
    }

    private fun isWide() = prefs.getBoolean("wide", true)

    private fun arm() { h.removeCallbacks(collapse) }

    private fun window(flags: Int, top: Boolean) {
        // The settings window sits where the song window opens.
        val home = !top && open && isWide() && !panelOpen && ::ticker.isInitialized &&
            ticker.visibility == View.VISIBLE && ticker.height > 0
        lp.flags = if (home) flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN else flags
        lp.gravity = if (home) Gravity.TOP or Gravity.CENTER_HORIZONTAL
            else Gravity.END or (if (top) Gravity.TOP else Gravity.CENTER_VERTICAL)
        lp.y = if (home) homeTop() else if (top) dp(40) else 0
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            lp.fitInsetsTypes = if (home) 0 else android.view.WindowInsets.Type.systemBars()
        }
        val r = dp(14).toFloat()
        val right = if (home) r else 0f
        (root.background as GradientDrawable).cornerRadii = floatArrayOf(r, r, right, right, right, right, r, r)
        wm.updateViewLayout(root, lp)
    }

    // Same placement rule as the song window (spOpen).
    private fun homeTop(): Int {
        val panelH = dp(372)
        val at = IntArray(2)
        ticker.getLocationOnScreen(at)
        val (blkT, blkB) = lyrSpan(at[1], at[1] + ticker.height)
        val gap = dp(6)
        val roomBelow = screenH() - blkB - gap
        val roomAbove = blkT - gap - dp(24)
        val belowY = blkB + gap
        val aboveY = blkT - panelH - gap
        val below = if ((blkT + blkB) / 2 < screenH() / 2) roomBelow >= panelH || roomBelow >= roomAbove
            else !(roomAbove >= panelH || roomAbove >= roomBelow)
        return (if (below) belowY else aboveY).coerceIn(dp(24), maxOf(dp(24), screenH() - panelH - dp(8)))
    }

    private fun hidePanel() {
        if (!panelOpen) return
        panelOpen = false
        sticky = false
        gen++
        getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            .hideSoftInputFromWindow(root.windowToken, 0)
        panel.removeAllViews()
        panel.visibility = View.GONE
        window(idleFlags(), false)
    }

    private fun idleFlags(): Int =
        (if (open) WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH

    private fun closePanel() { hidePanel(); show(true) }

    private fun show(on: Boolean) {
        if (on && fullView != null) {
            fullStale = true
            pageScroll?.let { it.removeAllViews(); it.addView(tickerSettings()) }
        }
        if (!on) hidePanel()
        open = on
        handle.visibility = if (on) View.GONE else View.VISIBLE
        narrow.visibility = if (on && !isWide()) View.VISIBLE else View.GONE
        wide.visibility = if (on && isWide()) View.VISIBLE else View.GONE
        paint()
        applyTicker()
        if (!panelOpen) window(idleFlags(), false)
        if (on) { lastPoll = 0; fitPages(); settingsSync(); refresh(); arm() } else h.removeCallbacks(collapse)
    }

    private fun setWide(w: Boolean) {
        prefs.edit().putBoolean("wide", w).apply()
        show(true)
    }

    private fun tickerOn() = prefs.getBoolean("ticker", false)

    private fun applyTicker() {
        val gone = prefs.getBoolean("tgone", false)
        ticker.visibility = if (tickerOn() && !gone) View.VISIBLE else View.GONE
        ticker.post { reSnap() }
        root.visibility = if (!open && tickerOn() && !gone) View.GONE else View.VISIBLE
    }

    private fun realSize(): android.graphics.Point {
        val p = android.graphics.Point()
        wm.defaultDisplay.getRealSize(p)
        return p
    }
    private fun screenW() = realSize().x
    private fun screenH() = realSize().y

    private fun placeTicker() {
        val fx = prefs.getFloat(kk("tfx"), -1f)
        val bottom = prefs.getBoolean("tbottom", false)
        if (fx >= 0f) {
            val ready = ::ticker.isInitialized && ticker.width > 0
            val w = if (ready) ticker.width else if (autoW > 0) autoW else tickWidth()
            val hh = if (ready && ticker.height > 0) ticker.height else dp(70)
            val center = prefs.getBoolean("tcenter", false)
            tlp.gravity = Gravity.TOP or (if (center) Gravity.CENTER_HORIZONTAL else Gravity.LEFT)
            tlp.x = if (center) 0 else (fx * maxOf(0, screenW() - w)).toInt()
            tlp.y = (prefs.getFloat(kk("tfy"), 0f) * maxOf(0, screenH() - hh)).toInt()
        } else {
            tlp.gravity = (if (bottom) Gravity.BOTTOM else Gravity.TOP) or Gravity.CENTER_HORIZONTAL
            tlp.x = 0
            tlp.y = if (bottom) navBarH() else dp(36)
        }
        snapPlace()
    }

    private fun snapPlace() {
        snapY = -1
        if (!prefs.getBoolean("tsnap", false) || !::ticker.isInitialized || ticker.height <= 0) return
        val line = SnapService.line
        val hh = ticker.height
        val top = if ((tlp.gravity and Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM) screenH() - tlp.y - hh else tlp.y
        if (line < hh || top < screenH() / 2 || top + hh <= line - dp(16) || top + hh == line) return
        tlp.gravity = (tlp.gravity and Gravity.HORIZONTAL_GRAVITY_MASK) or Gravity.TOP
        tlp.y = line - hh
        snapY = tlp.y
        snapHome = top
    }

    private var snapAnim: android.animation.ValueAnimator? = null

    private fun reSnap() {
        if (!::ticker.isInitialized || ticker.visibility != View.VISIBLE || ticker.busy) return
        snapAnim?.cancel()
        snapAnim = null
        val hh = ticker.height
        val y = tlp.y
        val g = tlp.gravity
        val oldTop = if ((g and Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM) screenH() - y - hh else y
        placeTicker()
        val fy = tlp.y
        val fg = tlp.gravity
        if (y == fy && g == fg) return
        val newTop = if ((fg and Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM) screenH() - fy - hh else fy
        if (hh <= 0 || oldTop == newTop) {
            try { wm.updateViewLayout(ticker, tlp) } catch (e: Exception) {}
            return
        }
        tlp.gravity = (fg and Gravity.HORIZONTAL_GRAVITY_MASK) or Gravity.TOP
        tlp.y = oldTop
        try { wm.updateViewLayout(ticker, tlp) } catch (e: Exception) {}
        var dead = false
        snapAnim = android.animation.ValueAnimator.ofInt(oldTop, newTop).apply {
            duration = 200
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener {
                if (dead || ticker.busy) { cancel(); return@addUpdateListener }
                tlp.y = it.animatedValue as Int
                try { wm.updateViewLayout(ticker, tlp) } catch (e: Exception) {}
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationCancel(an: android.animation.Animator) { dead = true }
                override fun onAnimationEnd(an: android.animation.Animator) {
                    if (dead || ticker.busy) return
                    tlp.gravity = fg
                    tlp.y = fy
                    try { wm.updateViewLayout(ticker, tlp) } catch (e: Exception) {}
                }
            })
            start()
        }
    }

    private fun navBarH(): Int {
        val id = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(47)
    }

    private fun kk(k: String) = if (screenW() > screenH()) k + "_l" else k

    private fun minTick() = dp(180)
    private fun tickWidth() = prefs.getInt(kk("tw"), dp(280))
        .coerceIn(minTick(), maxOf(minTick(), screenW()))

    private fun fitPages() {
        val hgt = minOf(dp(294), screenH() - dp(150))
        pagerRef?.let { pg -> val p = pg.layoutParams; if (p != null && p.height != hgt) { p.height = hgt; pg.layoutParams = p } }
        for (sc in listOf(pageScroll, kdeScroll, setScroll)) {
            if (sc == null) continue
            val p = sc.layoutParams
            if (p != null && p.height != hgt) { p.height = hgt; sc.layoutParams = p }
        }
    }

    private var lastLand: Boolean? = null

    // Portrait and landscape have separate settings: reapply them after a flip.
    private fun swapOrientation() {
        val land = screenW() > screenH()
        val old = lastLand
        lastLand = land
        if (old == null || old == land) return
        autoLook = null
        pageScroll?.let { it.removeAllViews(); it.addView(tickerSettings()) }
        fullScroll?.let { it.removeAllViews(); it.addView(tickerSettings(true)) }
        applyLook()
        applyTicker()
        tickProg()
        lyrChanged()
        lyrLayout()
        Reserve.send(prefs) { }
    }

    private fun onRotate() {
        if (!::ticker.isInitialized) return
        lastSw = screenW()
        fitPages()
        swapOrientation()
        layoutTicker()
        placeTicker()
        try { wm.updateViewLayout(ticker, tlp) } catch (e: Exception) {}
        ticker.post {
            placeTicker()
            try { wm.updateViewLayout(ticker, tlp) } catch (e: Exception) {}
            if (open && !panelOpen) window(idleFlags(), false)
        }
    }

    private var textDown = false
    private var textArmed = false
    private var textMoved = false
    private var textX = 0f
    private var textY = 0f
    private var textFrac = 0f
    private var textShown = ""
    private var textSaved: CharSequence = ""
    private var textClip: android.graphics.drawable.ClipDrawable? = null

    private val textArm = Runnable {
        textArmed = true
        tickText.isPressed = false
        tickText.cancelLongPress()
        textSaved = tickText.text
        val (pos, dur) = progress()
        textFrac = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
        buzz()
        textShow()
    }

    private val textLoop: Runnable = object : Runnable {
        override fun run() {
            val c = textClip ?: return
            if (!textArmed) {
                val (pos, dur) = progress()
                c.level = if (dur > 0) (pos.toFloat() / dur * 10000).toInt().coerceIn(0, 10000) else 0
            }
            h.postDelayed(this, 500)
        }
    }

    private fun textShow() {
        val dur = progress().second
        textClip?.level = (textFrac * 10000).toInt()
        textShown = time((textFrac * dur).toLong()) + " / " + time(dur)
        tickText.text = textShown
    }

    private fun textBar(on: Boolean) {
        h.removeCallbacks(textLoop)
        if (!on) { textClip = null; tickText.background = null; return }
        fun box(c: Int) = android.graphics.drawable.GradientDrawable().apply { setColor(c); cornerRadius = dp(8).toFloat() }
        val bar = progFg()
        val clip = android.graphics.drawable.ClipDrawable(box((bar and 0x00FFFFFF) or 0x66000000),
            Gravity.LEFT, android.graphics.drawable.ClipDrawable.HORIZONTAL)
        textClip = clip
        tickText.background = android.graphics.drawable.LayerDrawable(
            arrayOf<android.graphics.drawable.Drawable>(box(0x22FFFFFF), clip))
        textLoop.run()
    }

    private fun textScrub() {
        tickText.setOnTouchListener { v, e ->
            var used = false
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    textDown = textClip != null && progress().second > 0
                    textArmed = false; textMoved = false
                    textX = e.rawX; textY = e.rawY
                    if (textDown) h.postDelayed(textArm, 1000)
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val slop = dp(12)
                    if (textArmed) {
                        if (Math.abs(e.rawX - textX) > slop) textMoved = true
                        if (textMoved) { textFrac = (e.x / v.width).coerceIn(0f, 1f); textShow() }
                        used = true
                    } else if (Math.abs(e.rawX - textX) > slop || Math.abs(e.rawY - textY) > slop) {
                        h.removeCallbacks(textArm)
                    }
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    h.removeCallbacks(textArm)
                    if (textArmed) {
                        used = true
                        textArmed = false
                        if (textMoved && e.actionMasked == android.view.MotionEvent.ACTION_UP) tickSeek(textFrac, true)
                        if (tickText.text.toString() == textShown) tickText.text = textSaved
                    }
                    textDown = false
                }
            }
            used
        }
    }

    private fun tickSeek(v: Float, up: Boolean) {
        if (!up) return
        val dur = progress().second
        if (dur <= 0) return
        val ms = (v * dur).toLong()
        if (remoteId != null) {
            rs = rs?.copy(pos = ms, at = SystemClock.elapsedRealtime())
            remote("PUT", "/me/player/seek?position_ms=" + ms)
        } else ctl()?.transportControls?.seekTo(ms)
    }

    private fun tickProg() {
        if (!::tickBar.isInitialized) return
        val on = prefs.getBoolean("tprog", false)
        tickBar.visibility = if (on) View.VISIBLE else View.GONE
        val thick = prefs.getInt("tbarh", 3)
        if (tickBar.thick != thick) tickBar.thick = thick
        if (!on || !::ticker.isInitialized || ticker.visibility != View.VISIBLE) return
        if (tickBar.dragging) return
        val (pos, dur) = progress()
        tickBar.frac = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
        tickBar.invalidate()
    }

    private fun applyTickerWidth() {
        val sw = screenW()
        val w: Int
        if (prefs.getBoolean(kk("tauto"), true)) {
            val one = prefs.getInt("trows", 2) == 1
            val side = leftBtns().size + 1
            val mid = midBtns().size
            val txt = if (tickTextOn()) tickText.paint.measureText(tickText.text.toString()).toInt() else 0
            val need = if (one) (side + mid) * cellW + (mid - 1) * cellGap + txt + dp(18)
                else maxOf((side + mid) * cellW + (side + mid - 1) * cellGap, txt + dp(8))
            w = (need + dp(24)).coerceIn(minOf(minTick(), sw), sw)
            autoW = w
        } else w = tickWidth()
        val p = tcol.layoutParams
        if (p != null && p.width != w) { p.width = w; tcol.layoutParams = p }
    }

    private fun tickFg() = look()?.fg ?: prefs.getInt("tfg", Color.WHITE)
    private fun tickIcon() = if (prefs.contains("ticon")) prefs.getInt("ticon", Color.WHITE) else if (look() == null) prefs.getInt("ticonkeep", tickFg()) else tickFg()
    private fun progFg(): Int = if (prefs.contains("tprogfg")) prefs.getInt("tprogfg", 0) else look()?.bar ?: 0xFF1DB954.toInt()
    private fun seekFg(): Int = if (prefs.contains("tprogfg")) prefs.getInt("tprogfg", 0) else 0xFF1DB954.toInt()
    private fun paintExtra() {
        if (::tickBar.isInitialized) { tickBar.fill = progFg(); tickBar.invalidate() }
        if (::seek.isInitialized) seek.seekColor = seekFg()
        if (textClip != null) textBar(true)
        tickTint(); lyrBtnTint(); refresh()
    }
    private fun fillOn() = prefs.getBoolean("tfill", false) && !prefs.getBoolean("tprog", false) && prefs.getInt("trows", 2) == 1
    private fun tickTextOn() = prefs.getBoolean("ttext", true)
    private fun offTint(v: View): Int =
        if (v === tickHeart || v === tickPlus || tbtns.any { it === v }) tickIcon() else Color.WHITE

    private fun tickTint() {
        if (!::tickHeart.isInitialized || !::tickGear.isInitialized) return
        val fg = tickIcon()
        tickHeart.tint(if (liked) 0xFFFF4D5A.toInt() else fg)
        tickPlus.tint(fg)
        if (::tickSpot.isInitialized) tickSpot.tint(fg)
        tbtns.forEachIndexed { i, v -> if (i in 1..3) v.tint(fg) }
        tickGear.setTextColor(fg)
        tickText.setTextColor(tickFg())
    }

    private fun stripAction(a: () -> Unit) {
        if (tickWasOpen && !sticky) return
        if (!open) show(true)
        a()
    }

    private fun has(k: String) = prefs.getBoolean(k, true)

    private fun fontSize(): Int {
        val base = prefs.getInt("th", 34)
        val ph = prefs.getInt(if (prefs.getInt("trows", 2) == 1) "thbtn" else "thtext", base)
        return prefs.getInt("tfont", Math.round(13f * ph / 34f).coerceIn(9, 22))
    }

    private fun leftBtns(): List<View> =
        listOfNotNull(tickHeart.takeIf { has("bheart") }, tickPlus.takeIf { has("bplus") })

    private fun midBtns(): List<View> {
        val l = ArrayList<View>()
        tbtns.forEachIndexed { i, v -> if ((i != 0 || has("bshuf")) && (i != 4 || has("bloop"))) l.add(v) }
        if (has("bspot")) l.add(tickSpot)
        if (prefs.getBoolean("bsearch", false)) l.add(tickSearch)
        if (prefs.getBoolean("blist", false)) l.add(tickList)
        if (prefs.getBoolean("blyr", false)) l.add(tickLyr)
        return l
    }

    private fun lyrBtnTint() {
        if (!::tickLyr.isInitialized) return
        tickLyr.setTextColor(if (prefs.getBoolean("tlyr", false)) Accent.hover() else tickIcon())
        if (::tickSearch.isInitialized) tickSearch.tint(tickIcon())
        if (::tickList.isInitialized) tickList.tint(tickIcon())
    }

    private fun collapseStrip() {
        spClose()
        prefs.edit().putBoolean("tgone", true).apply()
        buzz()
        applyTicker()
    }

    private fun trGen(n: String): String {
        val l = n.lowercase(java.util.Locale("tr", "TR"))
        val vow = "aıoueiöü"
        val last = l.lastOrNull { it in vow } ?: 'e'
        val sv = when (last) {
            'a', 'ı' -> "ı"
            'o', 'u' -> "u"
            'ö', 'ü' -> "ü"
            else -> "i"
        }
        val endsVowel = l.isNotEmpty() && l.last() in vow
        return n + "'" + (if (endsVowel) "n" else "") + sv
    }

    private fun spClose() {
        val v = spView ?: return
        spView = null
        spClosedAt = SystemClock.elapsedRealtime()
        try { getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(v.windowToken, 0) } catch (e: Exception) {}
        try { wm.removeView(v) } catch (e: Exception) {}
    }

    private fun spToggle(search: Boolean) {
        if (spView != null) { spClose(); return }
        if (SystemClock.elapsedRealtime() - spClosedAt < 600) return
        spOpen(search)
    }

    private fun spOpen(startSearch: Boolean) {
        val app = applicationContext
        val cream = 0xFFF1ECE3.toInt()
        val soft = 0xFFA4A19D.toInt()
        val purple = Accent.hover()
        val imm = android.view.inputmethod.InputMethodManager::class.java
        val fs = menuSp(prefs)
        val w = minOf(dp(360), screenW() - dp(16))
        val mw = LinearLayout.LayoutParams.MATCH_PARENT
        val wc = LinearLayout.LayoutParams.WRAP_CONTENT
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(8))
            background = GradientDrawable().apply { setColor(0xEE0B0C0E.toInt()); setStroke(dp(1), 0x24F1ECE3); cornerRadius = dp(14).toFloat() }
        }
        val at = IntArray(2)
        ticker.getLocationOnScreen(at)
        val panelH = dp(372)
        val tkT = at[1]
        val tkB = at[1] + ticker.height
        val (blkT, blkB) = lyrSpan(tkT, tkB)
        val gap = dp(6)
        val roomBelow = screenH() - blkB - gap
        val roomAbove = blkT - gap - dp(24)
        val belowY = blkB + gap
        val aboveY = blkT - panelH - gap
        val preferBelow = (blkT + blkB) / 2 < screenH() / 2
        val rawY = if (preferBelow) { if (roomBelow >= panelH || roomBelow >= roomAbove) belowY else aboveY }
            else { if (roomAbove >= panelH || roomAbove >= roomBelow) aboveY else belowY }
        val homeY = rawY.coerceIn(dp(24), maxOf(dp(24), screenH() - panelH - dp(8)))
        val plp = WindowManager.LayoutParams(w, wc,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT)
        plp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        plp.y = homeY
        plp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            plp.fitInsetsTypes = 0
            plp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        fun focus(on: Boolean) {
            plp.flags = (if (on) WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            plp.y = homeY
            try { wm.updateViewLayout(box, plp) } catch (e: Exception) {}
        }

        var page = "now"
        var curArt: Spotify.Artist? = null

        if (android.os.Build.VERSION.SDK_INT >= 30) {
            box.setOnApplyWindowInsetsListener { v, ins ->
                if (page == "search") {
                    val ime = android.view.WindowInsets.Type.ime()
                    val vis = ins.isVisible(ime)
                    val ov = ins.getInsets(ime).bottom
                    if (vis && ov > 0) {
                        val loc = IntArray(2)
                        v.getLocationOnScreen(loc)
                        val ny = maxOf(dp(8), loc[1] - ov)
                        if (ny != plp.y) { plp.y = ny; v.post { try { wm.updateViewLayout(box, plp) } catch (e: Exception) {} } }
                    } else if (!vis && plp.y != homeY) {
                        plp.y = homeY
                        v.post { try { wm.updateViewLayout(box, plp) } catch (e: Exception) {} }
                    }
                }
                ins
            }
        }

        val searchIcon = object : View(this) {
            val pt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(cv: android.graphics.Canvas) {
                pt.style = android.graphics.Paint.Style.STROKE
                pt.strokeCap = android.graphics.Paint.Cap.ROUND
                pt.strokeWidth = dp(2).toFloat()
                pt.color = if (page == "search") purple else soft
                val cx = width / 2f - dp(1)
                val cy = height / 2f - dp(1)
                val r = dp(6).toFloat()
                cv.drawCircle(cx, cy, r, pt)
                cv.drawLine(cx + r * 0.7f, cy + r * 0.7f, cx + r + dp(4), cy + r + dp(4), pt)
            }
        }
        val tabKeys = listOf("now", "playlists", "artist")
        val tabLabels = listOf("Now playing", "Playlists", "Artist")
        val tabTexts = tabLabels.map { l ->
            TextView(this).apply {
                text = l; textSize = fs; asMenu(1); setTextColor(soft)
                setPadding(0, dp(8), 0, dp(7))
            }
        }
        val tabBars = tabLabels.map { View(this) }
        val tabCells = tabKeys.indices.map { i ->
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(tabTexts[i], LinearLayout.LayoutParams(wc, wc))
                addView(tabBars[i], LinearLayout.LayoutParams(mw, dp(2)))
            }
        }
        val topRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        tabCells.forEachIndexed { i, c -> topRow.addView(c, LinearLayout.LayoutParams(wc, wc).apply { if (i > 0) leftMargin = dp(18) }) }
        topRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        topRow.addView(searchIcon, LinearLayout.LayoutParams(dp(30), dp(30)))
        box.addView(topRow, LinearLayout.LayoutParams(mw, wc))
        box.addView(View(this).apply { setBackgroundColor(0x1AF1ECE3) }, LinearLayout.LayoutParams(mw, 1))
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(body, LinearLayout.LayoutParams(mw, dp(312)))
        box.setOnTouchListener { _, ev ->
            if (ev.action == android.view.MotionEvent.ACTION_OUTSIDE) spClose()
            false
        }

        fun scroller(list: LinearLayout) = android.widget.ScrollView(this).apply {
            isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; addView(list)
        }
        fun vlist() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun hd(t: String) = TextView(this).apply {
            text = t; textSize = 21f; setTextColor(cream); asHead()
            setSingleLine(true); ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(4), dp(8), dp(4), dp(2))
        }
        fun sb(t: String) = TextView(this).apply {
            text = t; textSize = fs * 0.9f; setTextColor(soft); asMenu(0)
            setSingleLine(true); ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(4), 0, dp(4), dp(8))
        }
        fun pill(t: String) = TextView(this).apply {
            text = t; textSize = fs * 0.92f; asMenu(1); gravity = Gravity.CENTER
            setPadding(dp(10), dp(5), dp(10), dp(5))
        }
        fun markPill(v: TextView, sel: Boolean) {
            v.setTextColor(if (sel) purple else soft)
            v.background = GradientDrawable().apply { setColor(if (sel) Accent.soft() else Color.TRANSPARENT); cornerRadius = dp(8).toFloat() }
        }
        fun msg(list: LinearLayout, t: String) {
            list.addView(TextView(this).apply {
                text = t; textSize = fs; setTextColor(soft); asMenu(0)
                setPadding(dp(10), dp(10), dp(10), dp(10))
            })
        }
        fun row(list: LinearLayout, num: String?, main: String, sub: String, cur: Boolean, chev: Boolean, a: (() -> Unit)?) {
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(9), dp(6), dp(9))
                if (a != null) {
                    background = android.graphics.drawable.RippleDrawable(
                        android.content.res.ColorStateList.valueOf(0x22F1ECE3), null,
                        android.graphics.drawable.ColorDrawable(Color.WHITE))
                    setOnClickListener { a() }
                }
            }
            r.addView(View(this).apply { setBackgroundColor(if (cur) purple else Color.TRANSPARENT) }, LinearLayout.LayoutParams(dp(2), mw))
            if (num != null) {
                r.addView(TextView(this).apply {
                    text = num; textSize = fs * 0.85f; setTextColor(soft); asMenu(0); gravity = Gravity.END
                }, LinearLayout.LayoutParams(dp(26), wc))
            } else r.addView(View(this), LinearLayout.LayoutParams(dp(8), 1))
            r.addView(TextView(this).apply {
                text = main; textSize = fs; setTextColor(if (cur) purple else cream); asMenu(1)
                setSingleLine(true); ellipsize = android.text.TextUtils.TruncateAt.END; includeFontPadding = false
            }, LinearLayout.LayoutParams(0, wc, 1f).apply { leftMargin = dp(10) })
            if (sub.isNotEmpty()) {
                r.addView(TextView(this).apply {
                    text = sub; textSize = fs * 0.85f; setTextColor(soft); asMenu(0)
                    setSingleLine(true); ellipsize = android.text.TextUtils.TruncateAt.END; maxWidth = dp(120); includeFontPadding = false
                }, LinearLayout.LayoutParams(wc, wc).apply { leftMargin = dp(8) })
            }
            if (chev) {
                r.addView(TextView(this).apply { text = "›"; textSize = fs * 1.3f; setTextColor(soft) },
                    LinearLayout.LayoutParams(wc, wc).apply { leftMargin = dp(8) })
            }
            val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            wrap.addView(r, LinearLayout.LayoutParams(mw, wc))
            wrap.addView(View(this).apply { setBackgroundColor(0x14F1ECE3) }, LinearLayout.LayoutParams(mw, 1))
            list.addView(wrap, LinearLayout.LayoutParams(mw, wc))
        }
        fun enter(key: String) {
            page = key
            tabTexts.forEachIndexed { i, t ->
                val on = tabKeys[i] == key
                t.setTextColor(if (on) cream else soft)
                tabBars[i].setBackgroundColor(if (on) purple else Color.TRANSPARENT)
            }
            searchIcon.invalidate()
            focus(key == "search")
            try { getSystemService(imm).hideSoftInputFromWindow(box.windowToken, 0) } catch (e: Exception) {}
            body.removeAllViews()
        }
        fun playList(items: List<Spotify.Item>, i: Int) {
            spClose()
            val dev = remoteId
            val uris = items.map { it.uri }
            bg({ Spotify.playFrom(app, null, uris, i, dev) }) { done(it) }
        }

        fun trackView(parent: String, title: String, sub: String, rowSub: Boolean, ctx: String?,
                      load: (Int) -> Pair<List<Spotify.Item>, Int>?, onBack: () -> Unit) {
            enter(parent)
            body.addView(TextView(this).apply {
                text = "‹  Back"; textSize = fs * 0.92f; asMenu(1); setTextColor(soft)
                setPadding(dp(4), dp(6), dp(4), 0)
                setOnClickListener { onBack() }
            }, LinearLayout.LayoutParams(wc, wc))
            body.addView(hd(title), LinearLayout.LayoutParams(mw, wc))
            body.addView(sb(sub), LinearLayout.LayoutParams(mw, wc))
            val list = vlist()
            val scroll = scroller(list)
            body.addView(scroll, LinearLayout.LayoutParams(mw, 0, 1f))
            msg(list, "Loading…")
            val items = ArrayList<Spotify.Item>()
            var shown = 0
            var next = 0
            var busy = false
            var started = false
            var retryAt = 0L
            fun more() {
                if (spView !== box || page != parent || busy) return
                if (shown < items.size) {
                    val end = minOf(shown + 10, items.size)
                    for (i in shown until end) {
                        val tr = items[i]
                        row(list, (i + 1).toString(), tr.name, if (rowSub) tr.sub else "", false, false) {
                            spClose()
                            val dev = remoteId
                            val uris = items.map { it.uri }
                            bg({ Spotify.playFrom(app, ctx, uris, i, dev) }) { done(it) }
                        }
                    }
                    shown = end
                    list.post { if (list.height <= scroll.height) more() }
                    return
                }
                if (next < 0 || android.os.SystemClock.elapsedRealtime() < retryAt) return
                busy = true
                val offset = next
                bg({ load(offset) }) { res ->
                    busy = false
                    if (spView !== box || page != parent) return@bg
                    if (res == null) {
                        retryAt = android.os.SystemClock.elapsedRealtime() + 5000
                        if (!started) { list.removeAllViews(); msg(list, "Could not load tracks") }
                        return@bg
                    }
                    items.addAll(res.first)
                    next = res.second
                    if (!started) {
                        list.removeAllViews()
                        if (items.isEmpty() && next < 0) { msg(list, "No tracks"); return@bg }
                        started = true
                        if (ctx != null) {
                            row(list, "▶", "Play from start", "", false, false) {
                                spClose()
                                val dev = remoteId
                                bg({ Spotify.playItem(app, "playlist", ctx, dev) }) { done(it) }
                            }
                        }
                    }
                    list.post { more() }
                }
            }
            scroll.setOnScrollChangeListener { _, _, y, _, _ -> if (y + scroll.height >= list.height - dp(120)) more() }
            more()
        }

        fun pageNow() {
            enter("now")
            val hdr = hd("Now playing")
            val sub = sb(" ")
            body.addView(hdr, LinearLayout.LayoutParams(mw, wc))
            body.addView(sub, LinearLayout.LayoutParams(mw, wc))
            val list = vlist()
            val scroll = scroller(list)
            body.addView(scroll, LinearLayout.LayoutParams(mw, 0, 1f))
            msg(list, "Loading…")
            bg({ Spotify.source(app, true) }) { src ->
                if (spView !== box || page != "now") return@bg
                list.removeAllViews()
                if (src == null) { msg(list, "Can't list this source"); return@bg }
                hdr.text = src.name
                val kindTxt = when (src.kind) {
                    "playlist" -> if (src.owner.isEmpty()) "Playlist" else src.owner + "'s playlist"
                    "album" -> if (src.owner.isEmpty()) "Album" else src.owner + "'s album"
                    else -> ""
                }
                val count = if (src.path.isEmpty()) src.tracks.size else src.total
                val cnt = if (count == 0) "" else count.toString() + " songs"
                sub.text = listOf(kindTxt, cnt).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { " " }
                val subOn = src.kind != "album"
                val items = ArrayList(src.tracks)
                var next = src.next
                var shown = 0
                var busy = false
                var retryAt = 0L
                if (items.isNotEmpty()) msg(list, "Loading…")
                fun more() {
                    if (spView !== box || page != "now" || busy) return
                    val at = items.indexOfFirst { it.uri == src.current }
                    val want = if (shown == 0 && at >= 0) at + 10 else shown + 10
                    val seek = shown == 0 && at < 0
                    val ahead = src.context == null && items.size < want + 50
                    if (next >= 0 && items.size < 500 && (seek || ahead || items.size < want) &&
                        android.os.SystemClock.elapsedRealtime() >= retryAt) {
                        busy = true
                        val offset = next
                        bg({ Spotify.moreChunk(app, src.path, offset) }) { res ->
                            busy = false
                            if (spView !== box || page != "now") return@bg
                            if (res == null) retryAt = android.os.SystemClock.elapsedRealtime() + 5000
                            else { items.addAll(res.first); next = res.second }
                            more()
                        }
                        return
                    }
                    val end = minOf(want, items.size)
                    if (end <= shown) return
                    val first = shown == 0
                    if (first) list.removeAllViews()
                    for (i in shown until end) {
                        val tr = items[i]
                        row(list, (i + 1).toString(), tr.name, if (subOn) tr.sub else "", tr.uri == src.current, false) {
                            spClose()
                            val dev = remoteId
                            val uris = items.map { it.uri }
                            bg({ Spotify.playFrom(app, src.context, uris, i, dev) }) { done(it) }
                        }
                    }
                    shown = end
                    list.post {
                        if (first && at > 0) list.getChildAt(at)?.let { scroll.scrollTo(0, it.top) }
                        else if (list.height <= scroll.height) more()
                    }
                }
                scroll.setOnScrollChangeListener { _, _, y, _, _ -> if (y + scroll.height >= list.height - dp(120)) more() }
                more()
            }
        }

        fun pagePlaylists(mine: Boolean = true) {
            enter("playlists")
            body.addView(hd("Playlists"), LinearLayout.LayoutParams(mw, wc))
            val own = pill("My playlists")
            val fol = pill("Following")
            markPill(own, mine); markPill(fol, !mine)
            own.setOnClickListener { pagePlaylists(true) }
            fol.setOnClickListener { pagePlaylists(false) }
            val sortKeys = listOf("sp", "az", "za")
            val sortNames = listOf("Spotify order", "A-Z", "Z-A")
            var sk = prefs.getString("plsort2", "sp") ?: "sp"
            if (sk !in sortKeys) sk = "sp"
            val sortPill = pill("")
            markPill(sortPill, false)
            fun sortLabel() { sortPill.text = sortNames[sortKeys.indexOf(sk)] + " ▾" }
            val pr = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            pr.addView(own, LinearLayout.LayoutParams(wc, wc))
            pr.addView(fol, LinearLayout.LayoutParams(wc, wc).apply { leftMargin = dp(4) })
            if (mine) {
                pr.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
                pr.addView(sortPill, LinearLayout.LayoutParams(wc, wc))
            }
            body.addView(pr, LinearLayout.LayoutParams(mw, wc).apply { bottomMargin = dp(4) })
            val menuBox = vlist()
            menuBox.visibility = View.GONE
            body.addView(menuBox, LinearLayout.LayoutParams(mw, wc).apply { bottomMargin = dp(4) })
            val list = vlist()
            val scroll = scroller(list)
            body.addView(scroll, LinearLayout.LayoutParams(mw, 0, 1f))
            val all = ArrayList<Spotify.Item>()
            var next = 0
            var drawn = 0
            var busy = false
            var retryAt = 0L
            fun visible(): List<Spotify.Item> {
                val s = all.filter { it.mine == mine }
                return if (mine && sk == "az") s.sortedBy { it.name.lowercase() }
                    else if (mine && sk == "za") s.sortedByDescending { it.name.lowercase() }
                    else s
            }
            fun more() {
                if (spView !== box || page != "playlists" || busy) return
                if (!(mine && sk != "sp") || next < 0) {
                    val s = visible()
                    if (drawn < s.size) {
                        if (drawn == 0) list.removeAllViews()
                        val end = minOf(drawn + 10, s.size)
                        for (i in drawn until end) {
                            val pl = s[i]
                            row(list, null, pl.name, if (mine) "" else pl.sub, false, true) {
                                val who = if (mine || pl.sub.isEmpty()) "Playlist" else pl.sub + "'s playlist"
                                trackView("playlists", pl.name, who, true, pl.uri, { o -> Spotify.playlistChunk(app, pl.id, o) }, { pagePlaylists(mine) })
                            }
                        }
                        drawn = end
                        list.post { if (list.height <= scroll.height) more() }
                        return
                    }
                    if (next < 0) {
                        if (s.isEmpty()) { list.removeAllViews(); msg(list, "No playlists") }
                        return
                    }
                }
                if (android.os.SystemClock.elapsedRealtime() < retryAt) return
                busy = true
                val offset = next
                bg({ Spotify.playlistsChunk(app, offset) }) { res ->
                    busy = false
                    if (spView !== box || page != "playlists" || !list.isAttachedToWindow) return@bg
                    if (res == null) {
                        retryAt = android.os.SystemClock.elapsedRealtime() + 5000
                        if (drawn == 0) { list.removeAllViews(); msg(list, "Could not load playlists") }
                        return@bg
                    }
                    all.addAll(res.first)
                    next = res.second
                    list.post { more() }
                }
            }
            fun render() {
                drawn = 0
                list.removeAllViews()
                msg(list, "Loading…")
                more()
            }
            scroll.setOnScrollChangeListener { _, _, y, _, _ -> if (y + scroll.height >= list.height - dp(120)) more() }
            fun markMenu() {
                for (i in 0 until menuBox.childCount) markPill(menuBox.getChildAt(i) as TextView, sortKeys[i] == sk)
            }
            sortKeys.forEachIndexed { i, key ->
                val t = pill(sortNames[i])
                t.gravity = Gravity.START or Gravity.CENTER_VERTICAL
                t.setOnClickListener {
                    sk = key
                    prefs.edit().putString("plsort2", key).apply()
                    menuBox.visibility = View.GONE
                    sortLabel()
                    render()
                }
                menuBox.addView(t, LinearLayout.LayoutParams(mw, wc))
            }
            markMenu()
            sortLabel()
            sortPill.setOnClickListener {
                if (menuBox.visibility == View.GONE) { markMenu(); menuBox.visibility = View.VISIBLE }
                else menuBox.visibility = View.GONE
            }
            render()
        }

        fun pageArtist(sel: Int = 0) {
            enter("artist")
            val title = hd("Artist")
            body.addView(title, LinearLayout.LayoutParams(mw, wc))
            val tA = pill("Top songs")
            val tB = pill("Albums")
            val tC = pill("Liked")
            val pr = LinearLayout(this)
            listOf(tA, tB, tC).forEachIndexed { i, v ->
                markPill(v, i == sel)
                pr.addView(v, LinearLayout.LayoutParams(wc, wc).apply { if (i > 0) leftMargin = dp(4) })
            }
            tA.setOnClickListener { pageArtist(0) }
            tB.setOnClickListener { pageArtist(1) }
            tC.setOnClickListener { pageArtist(2) }
            body.addView(pr, LinearLayout.LayoutParams(mw, wc).apply { bottomMargin = dp(4) })
            val list = vlist()
            body.addView(scroller(list), LinearLayout.LayoutParams(mw, 0, 1f))
            msg(list, "Loading…")
            fun load(art: Spotify.Artist) {
                title.text = art.name
                when (sel) {
                    0 -> bg({ Spotify.artistTop(app, art) }) { res ->
                        if (spView !== box || page != "artist") return@bg
                        list.removeAllViews()
                        if (res.isNullOrEmpty()) msg(list, "No top songs found")
                        else res.forEachIndexed { i, tr -> row(list, (i + 1).toString(), tr.name, "", false, false) { playList(res, i) } }
                    }
                    1 -> bg({ Spotify.artistAlbums(app, art.id) }) { res ->
                        if (spView !== box || page != "artist") return@bg
                        list.removeAllViews()
                        if (res == null) msg(list, "Could not load albums")
                        else if (res.isEmpty()) msg(list, "No albums")
                        else res.forEach { al ->
                            row(list, null, al.name, al.sub, false, true) {
                                trackView("artist", al.name, art.name + "'s album", false, al.uri,
                                    { o -> Spotify.albumChunk(app, al.id, o) }, { pageArtist(1) })
                            }
                        }
                    }
                    else -> bg({ Spotify.artistLiked(app, art.id, art.name) }) { res ->
                        if (spView !== box || page != "artist") return@bg
                        list.removeAllViews()
                        if (res == null) msg(list, "Could not load liked songs")
                        else if (res.isEmpty()) msg(list, "No liked songs by " + art.name)
                        else res.forEachIndexed { i, tr -> row(list, (i + 1).toString(), tr.name, "", false, false) { playList(res, i) } }
                    }
                }
            }
            val known = curArt
            if (known != null) load(known)
            else bg({ Spotify.nowArtist(app) }) { art ->
                if (spView !== box || page != "artist") return@bg
                list.removeAllViews()
                if (art == null) { msg(list, "No artist playing"); return@bg }
                curArt = art
                load(art)
            }
        }

        fun pageSearch() {
            enter("search")
            var type = "track"
            val input = android.widget.EditText(this).apply {
                hint = "Search…"; setTextColor(Color.WHITE); setHintTextColor(soft)
                setSingleLine(true); textSize = fs; asMenu(0)
                background = GradientDrawable().apply { setColor(0xFF23272F.toInt()); cornerRadius = dp(10).toFloat(); setStroke(dp(1), 0x24F1ECE3) }
                setPadding(dp(14), dp(8), dp(14), dp(8))
                imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            }
            val names = listOf("track" to "Songs", "playlist" to "Playlists", "artist" to "Artists", "album" to "Albums")
            val chipViews = names.map { p -> pill(p.second).also { it.setPadding(dp(7), dp(5), dp(7), dp(5)); it.textSize = fs * 0.85f } }
            fun markType() { names.forEachIndexed { i, p -> markPill(chipViews[i], p.first == type) } }
            val list = vlist()
            fun go() {
                val q = input.text.toString().trim()
                if (q.isEmpty()) return
                list.removeAllViews()
                msg(list, "Searching…")
                val t = type
                bg({ Spotify.find(app, t, q) }) { res ->
                    if (spView !== box || page != "search") return@bg
                    list.removeAllViews()
                    try { getSystemService(imm).hideSoftInputFromWindow(box.windowToken, 0) } catch (e: Exception) {}
                    if (res == null) msg(list, "Search failed")
                    else if (res.isEmpty()) msg(list, "No results")
                    else res.forEach { r ->
                        row(list, null, r.name, r.sub, false, false) {
                            spClose()
                            val dev = remoteId
                            bg({ Spotify.playItem(app, t, r.uri, dev) }) { done(it) }
                        }
                    }
                }
            }
            val chips = LinearLayout(this)
            chipViews.forEachIndexed { i, v ->
                v.setOnClickListener { type = names[i].first; markType(); go() }
                chips.addView(v, LinearLayout.LayoutParams(wc, wc).apply { if (i > 0) leftMargin = dp(4) })
            }
            markType()
            input.setOnEditorActionListener { _, _, _ -> go(); true }
            body.addView(input, LinearLayout.LayoutParams(mw, wc).apply { topMargin = dp(8); bottomMargin = dp(6) })
            body.addView(chips, LinearLayout.LayoutParams(mw, wc).apply { bottomMargin = dp(6) })
            body.addView(scroller(list), LinearLayout.LayoutParams(mw, 0, 1f))
            input.requestFocus()
            h.postDelayed({
                try { getSystemService(imm).showSoftInput(input, 0) } catch (e: Exception) {}
            }, 250)
        }

        fun goPage(k: String) {
            when (k) {
                "now" -> pageNow()
                "playlists" -> pagePlaylists()
                "artist" -> pageArtist()
                else -> pageSearch()
            }
        }
        tabCells.forEachIndexed { i, c -> c.setOnClickListener { goPage(tabKeys[i]) } }
        searchIcon.setOnClickListener { pageSearch() }
        wm.addView(box, plp)
        spView = box
        if (startSearch) pageSearch() else pageNow()
    }

    private fun openSpotify() {
        val i = packageManager.getLaunchIntentForPackage("com.spotify.music")
            ?: return flash(0xFFFF6D00.toInt(), 3)
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Exception) { lg("open: " + e) }
    }

    private fun layoutTicker() {
        val one = prefs.getInt("trows", 2) == 1
        val ph = prefs.getInt("th", 34)
        val btnH = prefs.getInt("thbtn", ph)
        val textH = if (one) btnH else prefs.getInt("thtext", ph)
        val th = dp(btnH)
        val low = minOf(textH, btnH) < 28
        val bsz = prefs.getInt("tbsize", btnH)
        val z = bsz / 36f
        fun zm(base: Float) = if (bsz >= 34) base * z else base * (34f / 36f) + (34 - bsz) * 0.01f
        val showText = tickTextOn()
        val left = leftBtns()
        val mid = midBtns()
        val n = left.size + mid.size + 1
        val room = (if (prefs.getBoolean(kk("tauto"), true)) screenW() else tickWidth()) - dp(24) -
            (if (one && showText) dp(72) else 0)
        val bw = minOf(maxOf(dp(24), (dp(36) * z).toInt()), maxOf(1, room / n))
        val gap = minOf(dp(prefs.getInt("tgap", 14)), maxOf(0, (room - n * bw) / maxOf(1, n - 1)))
        cellW = bw
        cellGap = gap
        tickHeart.zoom = zm(0.65f)
        tickPlus.zoom = zm(0.65f)
        tickSpot.zoom = zm(0.65f)
        tickSearch.zoom = zm(0.65f)
        tickList.zoom = zm(0.65f)
        tickLyr.textSize = (18f * bsz / 34f).coerceIn(9f, 28f)
        tbtns.forEach { it.zoom = zm(0.6f) }
        tickText.textSize = fontSize().toFloat(); refont(root)
        tickText.typeface = songFace(2); tickLineKey = ""
        tickGear.textSize = (18f * bsz / 34f).coerceIn(9f, 28f)
        tline.removeAllViews(); trow.removeAllViews(); tcol.removeAllViews()
        val mw = LinearLayout.LayoutParams.MATCH_PARENT
        val wc = LinearLayout.LayoutParams.WRAP_CONTENT
        fun cell(m: Int) = LinearLayout.LayoutParams(bw, th).apply { leftMargin = m }
        if (one) {
            left.forEach { tline.addView(it, cell(0)) }
            if (showText) {
                tickText.setPadding(dp(6), 0, dp(6), 0)
                textBar(false)
                tline.addView(tickText, LinearLayout.LayoutParams(0, th, 1f))
            } else tline.addView(View(this), LinearLayout.LayoutParams(0, th, 1f))
            mid.forEachIndexed { i, v -> tline.addView(v, cell(if (i == 0) 0 else gap)) }
            tline.addView(tickGear, cell(0))
            tcol.addView(tline, LinearLayout.LayoutParams(mw, wc))
        } else {
            if (showText) {
                tickText.setPadding(dp(4), 0, dp(4), 0)
                textBar(true)
                tline.addView(tickText, LinearLayout.LayoutParams(0, dp(textH), 1f))
                tcol.addView(tline, LinearLayout.LayoutParams(mw, wc))
            }
            (left + mid + tickGear).forEachIndexed { i, v -> trow.addView(v, cell(if (i == 0) 0 else gap)) }
            tcol.addView(trow, LinearLayout.LayoutParams(mw, wc))
        }
        val vp = dp(if (low) 0 else 2)
        tcol.setPadding(dp(12), vp, dp(12), vp)
        tcol.addView(tickBar, LinearLayout.LayoutParams(mw, dp(if (low) 8 else 14)))
        lyrGap = null
        val rows = rowOrder().mapNotNull { k ->
            when (k) {
                "title" -> if (!one && showText) tline else null
                "btn" -> if (one) tline else trow
                "bar" -> tickBar
                else -> if (prefs.getBoolean("tlyr", false) && lyrSlot() == 0) View(this).also {
                    it.layoutParams = LinearLayout.LayoutParams(mw, lyrHeight())
                    it.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> lyrFollow() }
                    lyrGap = it
                } else null
            }
        }
        tcol.removeAllViews()
        rows.forEach { tcol.addView(it) }
        tbtns.forEach { it.invalidate() }
        tickHeart.invalidate(); tickPlus.invalidate(); tickSpot.invalidate()
        applyTickerWidth()
        tickProg()
        tickTint()
    }

    private fun buildTicker() {
        val shape = StripShape(resources.displayMetrics.density).apply { setColor(tickColor()); cornerRadius = dp(15).toFloat() }
        tlp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT)
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            tlp.fitInsetsTypes = 0
            tlp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        placeTicker()

        tcol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(2), dp(12), dp(2))
        }
        tline = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        trow = LinearLayout(this).apply { gravity = Gravity.CENTER_HORIZONTAL }
        tickHeart = IconView(this, "heart").apply { setOnClickListener { like() } }
        hearts.add(tickHeart)
        tickPlus = IconView(this, "plus").apply { setOnClickListener { stripAction { playlistMenu() } } }
        tickGear = TextView(this).apply {
            text = "⚙"; gravity = Gravity.CENTER; setTextColor(tickFg())
            setOnClickListener {
                if (!tickWasOpen) {
                    if (isWide()) show(true) else setWide(true)
                    pagerRef?.go(1)
                }
            }
        }
        tickText = TextView(this).apply {
            text = "Spotify"; textSize = 13f; setTextColor(Color.WHITE)
            setShadowLayer(4f, 0f, 1f, Color.BLACK)
            setSingleLine(true); ellipsize = android.text.TextUtils.TruncateAt.MARQUEE
            marqueeRepeatLimit = -1; isSelected = true
            gravity = Gravity.CENTER
        }
        tickText.setOnClickListener { spToggle(false) }
        textScrub()
        tickText.includeFontPadding = false
        tickText.typeface = face("manrope-bold")
        tickGear.includeFontPadding = false
        tickSpot = IconView(this, "note").apply { setOnClickListener { openSpotify() } }
        tickSearch = IconView(this, "search").apply { setOnClickListener { spToggle(true) } }
        tickList = IconView(this, "list").apply { setOnClickListener { spToggle(false) } }
        tickLyr = TextView(this).apply {
            text = "♫"; gravity = Gravity.CENTER; includeFontPadding = false; setTextColor(tickFg())
            setOnClickListener {
                prefs.edit().putBoolean("tlyr", !prefs.getBoolean("tlyr", false)).apply()
                lyrChanged(); lyrBtnTint()
            }
        }
        tickBar = TickBar(this)
        tickBar.onSeek = { v, up -> tickSeek(v, up) }
        fun add(kind: String, a: () -> Unit): IconView {
            val v = btn(trow, kind, a)
            tbtns.add(v)
            return v
        }
        shuffles.add(add("shuffle") { shuffle() })
        add("prev") { prev() }
        plays.add(add("play") { playPause() })
        add("next") { next() }
        loops.add(add("loop") { repeatToggle() })

        ticker = StripBox(this, wm, tlp, tcol, minTick())
        ticker.background = shape
        ticker.addView(tcol, android.widget.FrameLayout.LayoutParams(tickWidth(), android.widget.FrameLayout.LayoutParams.WRAP_CONTENT))
        ticker.onDown = { t ->
            tickerDownAt = t
            tickWasOpen = open
            if (open && !sticky) show(false)
        }
        ticker.onBuzz = { buzz() }
        ticker.protect = { tickBar.dragging || textDown }
        ticker.scrubbing = { textArmed }
        ticker.onTriple = { collapseStrip() }
        ticker.isBtn = { x, y ->
            (leftBtns() + midBtns() + listOf<View>(tickGear, tickBar)).any { v ->
                if (v.parent == null || v.visibility != View.VISIBLE) false
                else {
                    val p = IntArray(2)
                    v.getLocationOnScreen(p)
                    x >= p[0] && x < p[0] + v.width && y >= p[1] && y < p[1] + v.height
                }
            }
        }
        ticker.lockX = { prefs.getBoolean("tcenter", false) }
        ticker.onSave = { x, y, w ->
            val sw = screenW()
            val sh = screenH()
            val e = prefs.edit()
            if (!(prefs.getBoolean(kk("tauto"), true) && Math.abs(w - autoW) < 4)) e.putInt(kk("tw"), w).putBoolean(kk("tauto"), false)
            val fw = sw - ticker.width
            val fh = sh - ticker.height
            e.putFloat(kk("tfx"), if (fw > 0) (x.toFloat() / fw).coerceIn(0f, 1f) else 0f)
            val sy = if (snapY >= 0 && Math.abs(y - snapY) <= 3) snapHome else y
            e.putFloat(kk("tfy"), if (fh > 0) (sy.toFloat() / fh).coerceIn(0f, 1f) else 0f)
            e.apply()
            if (prefs.getBoolean("tcenter", false)) {
                placeTicker()
                try { wm.updateViewLayout(ticker, tlp) } catch (ex: Exception) {}
            }
            layoutTicker()
            settingsSync()
            ticker.post { reSnap() }
        }
        layoutTicker()
        wm.addView(ticker, tlp)
        h.removeCallbacks(lyrLoop)
        h.post(lyrLoop)
        h.removeCallbacks(resLoop)
        h.post(resLoop)
        applyLook()
        h.removeCallbacks(lookLoop)
        h.post(lookLoop)
        h.postDelayed({ onRotate() }, 300)
    }

    private fun tickerSettings(full: Boolean = false): LinearLayout {
        lastLand = screenW() > screenH()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        val sysCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), 0, dp(8), 0) }
        val syncs = ArrayList<() -> Unit>()
        val twins = ArrayList<() -> Unit>()
        fun mirror() { twins.toList().forEach { it() } }
        val mw = LinearLayout.LayoutParams.MATCH_PARENT
        val wc = LinearLayout.LayoutParams.WRAP_CONTENT
        fun ll(w: Int, hh: Int, wt: Float = 0f) = LinearLayout.LayoutParams(w, hh, wt)
        fun text(t: String) = TextView(this).apply {
            text = t; textSize = menuSp(prefs); setTextColor(0xFFF1ECE3.toInt()); gravity = Gravity.CENTER_VERTICAL; asMenu(2)
        }
        fun again() { layoutTicker(); onRotate() }
        fun flip(k: String, def: Boolean) { prefs.edit().putBoolean(k, !prefs.getBoolean(k, def)).apply() }
        if (!full) box.addView(text("Full screen").apply { setPadding(dp(12), 0, 0, 0); setOnClickListener { openFull() } }, ll(mw, dp(38)))

        fun section(name: String, tint: Long, host: LinearLayout = box): LinearLayout {
            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; visibility = View.GONE
                setPadding(dp(4), 0, 0, dp(8))
            }
            val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            val ttl = text(name).apply { textSize = 17f; asHead() }
            val chev = text("›").apply { textSize = 22f; gravity = Gravity.CENTER; setTextColor(0xFFA4A19D.toInt()) }
            val bar = View(this).apply {
                background = GradientDrawable().apply { setColor(tint.toInt()); cornerRadius = dp(3).toFloat() }
            }
            top.addView(bar, ll(dp(5), dp(24)).apply { rightMargin = dp(10) })
            top.addView(ttl, ll(0, dp(46), 1f))
            top.addView(chev, ll(dp(28), dp(46)))
            top.setOnClickListener {
                val closed = body.visibility == View.GONE
                body.visibility = if (closed) View.VISIBLE else View.GONE
                chev.animate().rotation(if (closed) 90f else 0f).setDuration(160).start()
                arm()
            }
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(10), 0)
                background = GradientDrawable().apply { setColor(0xFF1A1D22.toInt()); cornerRadius = dp(14).toFloat() }
            }
            card.addView(top, ll(mw, dp(46)))
            card.addView(body, ll(mw, wc))
            host.addView(card, ll(mw, wc).apply { topMargin = dp(8) })
            return body
        }

        fun checkRow(parent: LinearLayout, label: String, read: () -> Boolean, toggle: () -> Unit) {
            val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            val sw = object : View(this@StripService) {
                val pt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                override fun onDraw(c: android.graphics.Canvas) {
                    val on = read()
                    val w = width.toFloat()
                    val hg = height.toFloat()
                    pt.color = if (on) Accent.color else 0xFF23272F.toInt()
                    c.drawRoundRect(0f, 0f, w, hg, hg / 2, hg / 2, pt)
                    pt.color = if (on) 0xFFFFFFFF.toInt() else 0x99F1ECE3.toInt()
                    c.drawCircle(if (on) w - hg / 2 else hg / 2, hg / 2, hg / 2 - dp(3), pt)
                }
            }
            fun mark() { sw.invalidate() }
            r.addView(text(label), ll(0, dp(34), 1f))
            r.addView(sw, ll(dp(38), dp(20)).apply { rightMargin = dp(6) })
            r.setOnClickListener { toggle(); mark() }
            syncs.add { mark() }
            parent.addView(r, ll(mw, dp(34)))
        }

        fun pills(label: String, names: List<String>, read: () -> Int, write: (Int) -> Unit): LinearLayout {
            val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            r.addView(text(label), ll(0, dp(34), 1f))
            val tv = names.map { text(it).apply { gravity = Gravity.CENTER } }
            fun mark() {
                tv.forEachIndexed { i, t ->
                    val on = i == read()
                    t.setTextColor(if (on) Accent.hover() else 0xFFA4A19D.toInt())
                    t.background = GradientDrawable().apply {
                        setColor(if (on) Accent.soft() else Color.TRANSPARENT)
                        cornerRadius = dp(8).toFloat()
                    }
                }
            }
            tv.forEachIndexed { i, t ->
                t.setOnClickListener { write(i); mark() }
                r.addView(t, ll(dp(58), dp(30)).apply { leftMargin = dp(4) })
            }
            mark(); syncs.add { mark() }
            return r
        }

        fun stepper(label: String, read: () -> Int, write: (Int) -> Unit, min: Int, max: Int, step: Int): LinearLayout {
            val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            val lbl = text(label)
            val span = (max - min).toFloat()
            val dots = object : View(this@StripService) {
                val pt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                override fun onDraw(c: android.graphics.Canvas) {
                    val n = 7
                    val w = width.toFloat()
                    val cy = height / 2f
                    val f = ((read() - min) / span).coerceIn(0f, 1f)
                    val act = Math.round(f * (n - 1))
                    for (i in 0 until n) {
                        val x = dp(6) + (w - dp(12)) * i / (n - 1)
                        if (i == act) { pt.color = Accent.color; c.drawCircle(x, cy, dp(5).toFloat(), pt) }
                        else { pt.color = 0x66F1ECE3; c.drawCircle(x, cy, dp(2).toFloat(), pt) }
                    }
                }
            }
            fun mark() { lbl.text = label + "  " + read(); dots.invalidate() }
            fun bump(d: Int) { write((read() + d).coerceIn(min, max)); mark(); mirror() }
            fun circ(t: String) = text(t).apply {
                textSize = 18f; gravity = Gravity.CENTER
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF23272F.toInt()) }
            }
            val minus = circ("−")
            val plus = circ("+")
            minus.setOnClickListener { bump(-step) }
            plus.setOnClickListener { bump(step) }
            dots.setOnTouchListener { v, e ->
                v.parent?.requestDisallowInterceptTouchEvent(true)
                if (e.action == android.view.MotionEvent.ACTION_DOWN || e.action == android.view.MotionEvent.ACTION_MOVE) {
                    val f = ((e.x - dp(6)) / (v.width - dp(12))).coerceIn(0f, 1f)
                    val sv = (min + Math.round(f * span / step) * step).coerceIn(min, max)
                    if (sv != read()) { write(sv); mark(); mirror() }
                }
                true
            }
            r.addView(lbl, ll(0, dp(34), 1f))
            r.addView(minus, ll(dp(30), dp(30)))
            r.addView(dots, ll(dp(72), dp(34)))
            r.addView(plus, ll(dp(30), dp(30)))
            mark(); syncs.add { mark() }; twins.add { mark() }
            return r
        }

        val allColors = section("All colors", 0xFFEFEAE2)
        val allFonts = section("All fonts", 0xFFEFEAE2)

        val secLook = section("Theme", 0xFFE0768C)
        val secLayout = section("Layout", 0xFF7FB2F0)
        val secTitle = section("Title", 0xFFE9C46A)
        val secBtn = section("Buttons", 0xFF7FD1AE)
        val secProgress = section("Progress", 0xFFC3A0F0)
        val secLyr = section("Lyrics", 0xFFF0A070)
        val secSpace = section("Screen space", 0xFF7FB2F0, sysCol)
        val secPhone = section("Phone", 0xFF7FD1AE, sysCol)
        val secMenus = section("Menus", 0xFFE9C46A, sysCol)

        // Look
        fun themeRows(host: LinearLayout) {
        val lookHead = text(lookName()).apply {
            setTextColor(0xFFA4A19D.toInt()); gravity = Gravity.CENTER_VERTICAL or Gravity.END
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; maxWidth = dp(150)
        }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val gbar = stepper("Glass", { prefs.getInt("glevel", 50) },
            { v -> prefs.edit().putInt("glevel", v).apply(); paint() }, 0, 100, 10)
        fun glassMark() { gbar.visibility = if (lookName() == Looks.GLASS) View.VISIBLE else View.GONE }
        glassMark(); syncs.add { glassMark() }; twins.add { lookHead.text = lookName(); glassMark() }
        fun fillLooks() {
            list.removeAllViews()
            val mpf = android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            val rows = ArrayList<LinearLayout>()
            Looks.names.forEachIndexed { idx, n ->
                if (idx % 3 == 0) { val nr = LinearLayout(this); rows.add(nr); list.addView(nr, ll(mw, wc)) }
                val sel = n == lookName()
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; setPadding(dp(3), dp(3), dp(3), dp(3))
                }
                val pv = LookPreview(this, previewLook(n))
                val frame = android.widget.FrameLayout(this).apply {
                    setPadding(dp(3), dp(3), dp(3), dp(3))
                    background = GradientDrawable().apply {
                        setColor(Color.TRANSPARENT); cornerRadius = dp(10).toFloat()
                        setStroke(dp(2), if (sel) Accent.color else 0x24F1ECE3)
                    }
                }
                frame.addView(pv, android.widget.FrameLayout.LayoutParams(mpf, dp(40)))
                val nm = text(n).apply {
                    textSize = menuSp(prefs); gravity = Gravity.CENTER; maxLines = 2
                    setTextColor(if (sel) Accent.hover() else 0xFFA4A19D.toInt())
                }
                cell.addView(frame, ll(mw, wc))
                cell.addView(nm, ll(mw, wc))
                cell.setOnClickListener { pickLook(n); list.visibility = View.GONE; mirror() }
                rows.last().addView(cell, ll(0, wc, 1f))
                if (n == Looks.SHELF) Thread {
                    val pic = Spotify.cover(this)
                    if (pic != null) { val t = Looks.from(pic); h.post { pv.look = t } }
                }.start()
            }
            val lastRow = rows.lastOrNull()
            if (lastRow != null) while (lastRow.childCount < 3) lastRow.addView(View(this), ll(0, dp(1), 1f))
        }
        val themeRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        themeRow.addView(text("Theme"), ll(0, dp(34), 1f))
        themeRow.addView(lookHead, ll(wc, dp(34)))
        themeRow.addView(text("›").apply { textSize = 20f; gravity = Gravity.CENTER; setTextColor(0xFFA4A19D.toInt()) }, ll(dp(24), dp(34)))
        themeRow.setOnClickListener {
            if (list.visibility == View.GONE) { fillLooks(); list.visibility = View.VISIBLE }
            else list.visibility = View.GONE
        }
        host.addView(themeRow, ll(mw, dp(34)))
        host.addView(list, ll(mw, wc))
        host.addView(gbar, ll(mw, dp(36)))
        glassMark()
        }

        fun hexRow(head: LinearLayout, pick: LinearLayout, cur: () -> Int, set: (Int) -> Unit): () -> Unit {
            fun hex(c: Int) = String.format(Locale.ROOT, "#%06X", c and 0xFFFFFF)
            fun parse(t: String): Int? {
                val x = t.trim().removePrefix("#")
                return if (x.length == 6 && x.all { Character.digit(it, 16) >= 0 }) x.toInt(16) else null
            }
            val code = text("").apply { textSize = menuSp(prefs); setTextColor(0xFFA4A19D.toInt()); setPadding(0, 0, dp(8), 0) }
            head.addView(code, 1, ll(wc, wc))
            val input = android.widget.EditText(this).apply {
                setTextColor(Color.WHITE); setSingleLine(true); textSize = menuSp(prefs); asMenu(2)
                background = GradientDrawable().apply { setColor(0xFF23272F.toInt()); cornerRadius = dp(10).toFloat(); setStroke(dp(1), 0x24F1ECE3) }
                setPadding(dp(12), dp(6), dp(12), dp(6))
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
                    android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                filters = arrayOf<android.text.InputFilter>(android.text.InputFilter.LengthFilter(7))
                setSelectAllOnFocus(true)
            }
            fun sync() {
                val c = cur()
                code.text = hex(c)
                val typed = parse(input.text.toString())
                if (!input.hasFocus() || (typed != null && typed != (c and 0xFFFFFF))) input.setText(hex(c))
            }
            input.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(e: android.text.Editable?) {
                    val v = parse(e.toString()) ?: return
                    if (input.hasFocus() && v != (cur() and 0xFFFFFF)) set(v or (0xFF shl 24))
                }
            })
            input.setOnEditorActionListener { _, _, _ ->
                getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                    .hideSoftInputFromWindow(input.windowToken, 0)
                input.clearFocus()
                sync()
                true
            }
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(text("Hex code").apply { textSize = menuSp(prefs); setTextColor(0xFFA4A19D.toInt()) }, ll(dp(76), wc))
            row.addView(input, ll(0, wc, 1f))
            pick.addView(row, 0, ll(mw, wc))
            sync()
            twins.add { sync() }
            return { sync() }
        }

        val hsv = FloatArray(3)
        Color.colorToHSV(tickColor(), hsv)
        hsv[0] = prefs.getFloat("thue", hsv[0])
        hsv[1] = prefs.getFloat("tsat", hsv[1])
        hsv[2] = prefs.getFloat("tval", hsv[2])
        var alpha = Color.alpha(tickColor()) / 255f
        val acHsv = FloatArray(3).also { Color.colorToHSV(Accent.color, it) }
        fun acRows(host: LinearLayout) {
        val acHead = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val acDot = View(this).apply {
            background = GradientDrawable().apply { cornerRadius = dp(6).toFloat(); setColor(Accent.color); setStroke(dp(1), 0x66F1ECE3) }
        }
        val acMore = text("▾").apply { gravity = Gravity.CENTER }
        acHead.addView(text("Accent color"), ll(0, dp(34), 1f))
        acHead.addView(acDot, ll(dp(24), dp(24)))
        acHead.addView(acMore, ll(dp(36), dp(34)))
        host.addView(acHead)
        val acPicker = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val acBars = listOf("Hue", "Saturation", "Brightness").map { ColorBar(this, it) }
        fun acSync() {
            acBars[0].value = acHsv[0] / 360f
            acBars[1].value = acHsv[1]
            acBars[2].value = acHsv[2]
            acBars[0].colors = IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f)) }
            acBars[1].colors = intArrayOf(Color.HSVToColor(floatArrayOf(acHsv[0], 0f, acHsv[2])),
                Color.HSVToColor(floatArrayOf(acHsv[0], 1f, acHsv[2])))
            acBars[2].colors = intArrayOf(Color.BLACK, Color.HSVToColor(floatArrayOf(acHsv[0], acHsv[1], 1f)))
        }
        fun acPaint() { (acDot.background as GradientDrawable).setColor(Accent.color) }
        acBars.forEachIndexed { i, bar ->
            bar.onChange = { v ->
                if (i == 0) acHsv[0] = v * 359.9f else acHsv[i] = v
                Accent.set(this@StripService, Color.HSVToColor(acHsv))
                mirror()
                acPaint()
                acSync()
            }
            acPicker.addView(bar, ll(mw, dp(34)))
        }
        val acReset = text("Reset to default").apply { textSize = menuSp(prefs); setTextColor(0xFFA4A19D.toInt()) }
        acReset.setOnClickListener { Accent.reset(this@StripService); Color.colorToHSV(Accent.color, acHsv); mirror() }
        acPicker.addView(acReset, ll(mw, dp(30)))
        acHead.setOnClickListener {
            val closed = acPicker.visibility == View.GONE
            acPicker.visibility = if (closed) View.VISIBLE else View.GONE
            acMore.text = if (closed) "▴" else "▾"
            if (closed) acSync()
        }
        host.addView(acPicker)
        twins.add { acPaint(); acSync() }
        hexRow(acHead, acPicker, { Accent.color }) { c ->
            Color.colorToHSV(c, acHsv)
            Accent.set(this@StripService, c)
            mirror()
        }
        }
        fun bgRows(host: LinearLayout) {
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val swatch = View(this)
        fun showColor() {
            swatch.background = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setColor(tickColor())
                setStroke(dp(1), 0x66F1ECE3)
            }
        }
        showColor()
        val more = text("▾").apply { gravity = Gravity.CENTER }
        head.addView(text("Background color"), ll(0, dp(34), 1f))
        head.addView(swatch, ll(dp(24), dp(24)))
        head.addView(more, ll(dp(36), dp(34)))
        host.addView(head)
        val picker = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val bars = listOf("Hue", "Saturation", "Brightness", "Opacity").map { ColorBar(this, it) }
        fun sync() {
            bars[0].value = hsv[0] / 360f
            bars[1].value = hsv[1]
            bars[2].value = hsv[2]
            bars[3].value = alpha
            bars[0].colors = IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f)) }
            bars[1].colors = intArrayOf(Color.HSVToColor(floatArrayOf(hsv[0], 0f, hsv[2])),
                Color.HSVToColor(floatArrayOf(hsv[0], 1f, hsv[2])))
            bars[2].colors = intArrayOf(Color.BLACK, Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], 1f)))
            bars[3].colors = intArrayOf(Color.TRANSPARENT, Color.HSVToColor(hsv))
        }
        bars.forEachIndexed { i, bar ->
            bar.onChange = { v ->
                if (i == 0) hsv[0] = v * 359.9f else if (i < 3) hsv[i] = v else alpha = v
                if (i < 3 && alpha == 0f) alpha = 1f
                prefs.edit().putString("ttheme", Looks.CUSTOM).putInt("tcolor", Color.HSVToColor(Math.round(alpha * 255), hsv))
                    .putFloat("thue", hsv[0]).putFloat("tsat", hsv[1]).putFloat("tval", hsv[2]).apply()
                mirror(); paint()
            }
            picker.addView(bar, ll(mw, dp(30)))
        }
        sync()
        host.addView(picker)
        head.setOnClickListener {
            val closed = picker.visibility == View.GONE
            picker.visibility = if (closed) View.VISIBLE else View.GONE
            more.text = if (closed) "▴" else "▾"
        }

        twins.add { showColor(); sync() }
        hexRow(head, picker, { tickColor() }) { c ->
            Color.colorToHSV(c, hsv)
            if (alpha == 0f) alpha = 1f
            prefs.edit().putString("ttheme", Looks.CUSTOM).putInt("tcolor", (c and 0xFFFFFF) or (Math.round(alpha * 255) shl 24))
                .putFloat("thue", hsv[0]).putFloat("tsat", hsv[1]).putFloat("tval", hsv[2]).apply()
            mirror(); paint()
        }
        }
        val fh = FloatArray(3)
        Color.colorToHSV(tickFg(), fh)
        fh[0] = prefs.getFloat("tfghue", fh[0])
        fh[1] = prefs.getFloat("tfgsat", fh[1])
        fh[2] = prefs.getFloat("tfgval", fh[2])
        fun fgRows(host: LinearLayout) {
        val fhead = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val fswatch = View(this)
        fun fshow() {
            fswatch.background = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setColor(tickFg())
                setStroke(dp(1), 0x66F1ECE3)
            }
        }
        fshow()
        val fmore = text("▾").apply { gravity = Gravity.CENTER }
        fhead.addView(text("Text color"), ll(0, dp(34), 1f))
        fhead.addView(fswatch, ll(dp(24), dp(24)))
        fhead.addView(fmore, ll(dp(36), dp(34)))
        host.addView(fhead)
        val fpicker = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val fbars = listOf("Hue", "Saturation", "Brightness").map { ColorBar(this, it) }
        fun fsync() {
            fbars[0].value = fh[0] / 360f
            fbars[1].value = fh[1]
            fbars[2].value = fh[2]
            fbars[0].colors = IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f)) }
            fbars[1].colors = intArrayOf(Color.HSVToColor(floatArrayOf(fh[0], 0f, fh[2])),
                Color.HSVToColor(floatArrayOf(fh[0], 1f, fh[2])))
            fbars[2].colors = intArrayOf(Color.BLACK, Color.HSVToColor(floatArrayOf(fh[0], fh[1], 1f)))
        }
        fbars.forEachIndexed { i, bar ->
            bar.onChange = { v ->
                if (i == 0) fh[0] = v * 359.9f else fh[i] = v
                if (!prefs.contains("ticon")) prefs.edit().putInt("ticonkeep", tickIcon()).apply()
                prefs.edit().putString("ttheme", Looks.CUSTOM).putInt("tfg", Color.HSVToColor(fh))
                    .putFloat("tfghue", fh[0]).putFloat("tfgsat", fh[1]).putFloat("tfgval", fh[2]).apply()
                mirror(); tickTint(); refresh()
            }
            fpicker.addView(bar, ll(mw, dp(30)))
        }
        fsync()
        host.addView(fpicker)
        fhead.setOnClickListener {
            val closed = fpicker.visibility == View.GONE
            fpicker.visibility = if (closed) View.VISIBLE else View.GONE
            fmore.text = if (closed) "▴" else "▾"
        }
        twins.add { fshow(); fsync() }
        hexRow(fhead, fpicker, { tickFg() }) { c ->
            Color.colorToHSV(c, fh)
            if (!prefs.contains("ticon")) prefs.edit().putInt("ticonkeep", tickIcon()).apply()
            prefs.edit().putString("ttheme", Looks.CUSTOM).putInt("tfg", c)
                .putFloat("tfghue", fh[0]).putFloat("tfgsat", fh[1]).putFloat("tfgval", fh[2]).apply()
            mirror(); tickTint(); refresh()
        }
        }
        themeRows(secLook); acRows(secLook); bgRows(secLook); fgRows(secLook)
        secMenus.addView(menuFontBox(::stepper, twins))
        secMenus.addView(menuFaceBox("Menu font", "mface", "manrope", twins), ll(mw, wc).apply { topMargin = dp(8) })
        secMenus.addView(menuFaceBox("Heading font", "hface", "literata", twins), ll(mw, wc).apply { topMargin = dp(8) })
        secLook.addView(stepper("Corner radius", { prefs.getInt("tradius", 15) },
            { v -> prefs.edit().putInt("tradius", v).apply(); paint() }, 0, 15, 1), ll(mw, dp(34)))

        // Layout
        secLayout.addView(pills("Rows", listOf("1", "2"),
            { prefs.getInt("trows", 2) - 1 },
            { i -> prefs.edit().putInt("trows", i + 1).apply(); again(); applyLook(); settingsSync() }), ll(mw, dp(34)))
        secLayout.addView(stepper("All heights", { prefs.getInt("th", 34) },
            { v ->
                prefs.edit().putInt("th", v).remove("thtext").remove("thbtn").putInt("tlyrh", maxOf(20, v)).apply()
                again(); lyrLayout(); settingsSync()
            }, 16, 64, 2), ll(mw, dp(34)))
        secLayout.addView(text("Row order").apply { setTextColor(0xFFA4A19D.toInt()) }, ll(mw, dp(30)))
        val orderBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun orderMark() {
            orderBox.removeAllViews()
            val one = prefs.getInt("trows", 2) == 1
            val keys = rowOrder().filter {
                when (it) {
                    "lyr" -> prefs.getBoolean("tlyr", false)
                    "title" -> !one && tickTextOn()
                    "bar" -> prefs.getBoolean("tprog", false)
                    else -> true
                }
            }
            val slot = dp(44)
            val boxes = ArrayList<View>()
            keys.forEachIndexed { i, k ->
                val name = when (k) {
                    "lyr" -> "Lyrics"
                    "title" -> "Title"
                    "bar" -> "Progress bar"
                    else -> if (one) "Title + buttons" else "Buttons"
                }
                val r = LinearLayout(this).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    background = GradientDrawable().apply {
                        setColor(0xFF23272F.toInt()); setStroke(dp(1), 0x24F1ECE3); cornerRadius = dp(10).toFloat()
                    }
                }
                val grip = text("≡").apply { textSize = 20f; gravity = Gravity.CENTER }
                r.addView(grip, ll(dp(48), dp(40)))
                r.addView(text(name), ll(0, dp(40), 1f))
                var startY = 0f
                var dest = i
                grip.setOnTouchListener { v, e ->
                    when (e.actionMasked) {
                        android.view.MotionEvent.ACTION_DOWN -> {
                            v.parent.requestDisallowInterceptTouchEvent(true)
                            startY = e.rawY; dest = i; r.elevation = dp(6).toFloat()
                        }
                        android.view.MotionEvent.ACTION_MOVE -> {
                            val dy = (e.rawY - startY).coerceIn((-i * slot).toFloat(), ((keys.size - 1 - i) * slot).toFloat())
                            r.translationY = dy
                            dest = i + Math.round(dy / slot)
                            boxes.forEachIndexed { n, box ->
                                if (n != i) box.translationY =
                                    if (n > i && n <= dest) -slot.toFloat() else if (n < i && n >= dest) slot.toFloat() else 0f
                            }
                        }
                        android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                            if (e.actionMasked == android.view.MotionEvent.ACTION_UP && dest != i) {
                                val l = keys.toMutableList()
                                l.add(dest, l.removeAt(i))
                                val next = l.iterator()
                                val full = rowOrder().joinToString(",") { if (it in keys) next.next() else it }
                                prefs.edit().putString("torder", full).apply()
                                again(); lyrFollow()
                            }
                            orderBox.post { orderMark() }
                        }
                    }
                    true
                }
                boxes.add(r)
                orderBox.addView(r, ll(mw, dp(40)).apply { bottomMargin = dp(4) })
            }
        }
        orderMark(); syncs.add { orderMark() }
        secLayout.addView(orderBox, ll(mw, wc))
        secLayout.addView(pills("Width", listOf("Auto", "Manual"),
            { if (prefs.getBoolean(kk("tauto"), true)) 0 else 1 },
            { i ->
                val e = prefs.edit()
                if (i == 1 && prefs.getBoolean(kk("tauto"), true) && autoW > 0) e.putInt(kk("tw"), autoW)
                e.putBoolean(kk("tauto"), i == 0).apply()
                again(); settingsSync()
            }), ll(mw, dp(34)))
        secLayout.addView(stepper("Width (dp)",
            { ((if (prefs.getBoolean(kk("tauto"), true)) autoW else tickWidth()) / resources.displayMetrics.density).toInt() },
            { v -> prefs.edit().putInt(kk("tw"), dp(v)).putBoolean(kk("tauto"), false).apply(); again(); settingsSync() },
            180, 900, 10), ll(mw, dp(34)))
        secLayout.addView(stepper("Item spacing", { prefs.getInt("tgap", 14) },
            { v -> prefs.edit().putInt("tgap", v).apply(); again() }, 0, 40, 2), ll(mw, dp(34)))
        checkRow(secLayout, "Center & lock", { prefs.getBoolean("tcenter", false) }) {
            flip("tcenter", false)
            if (::ticker.isInitialized) {
                placeTicker()
                try { wm.updateViewLayout(ticker, tlp) } catch (e: Exception) {}
            }
            settingsSync()
        }

        val rsv = Reserve.box(this, prefs, ::stepper) { t -> text(t) }
        checkRow(secSpace, "Reserve space", { prefs.getBoolean("reson", false) }) {
            flip("reson", false)
            rsv.second()
        }
        checkRow(secSpace, "Auto height (follow strip)", { prefs.getBoolean("resauto", false) }) {
            flip("resauto", false)
            resSync(true)
        }
        secSpace.addView(pills("Position", listOf("Top", "Bottom"),
            { if (prefs.getBoolean("restop", false)) 0 else 1 },
            { i -> prefs.edit().putBoolean("restop", i == 0).apply(); rsv.second() }), ll(mw, dp(34)))
        secSpace.addView(rsv.first, ll(mw, wc))

        // Gestures, Reserve kutusunun son satiri: Phone kartina tasinir.
        val gestRow = rsv.first.getChildAt(rsv.first.childCount - 1)
        rsv.first.removeView(gestRow)
        secPhone.addView(gestRow, ll(mw, wc))
        checkRow(secLayout, "Snap to lines", { prefs.getBoolean("tsnap", false) }) {
            flip("tsnap", false)
            if (prefs.getBoolean("tsnap", false) && !SnapService.running) {
                utilToast("Turn on melowright snap in Accessibility")
                show(false)
                startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            reSnap()
        }

        // Content
        fun place() = if (prefs.getFloat(kk("tfx"), -1f) >= 0f) "Custom ▾"
            else if (prefs.getBoolean("tbottom", false)) "Bottom ▾" else "Top ▾"
        val srow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val pos = text(place())
        val check = object : TextView(this@StripService) {
            val pt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(c: android.graphics.Canvas) {
                val on = tickerOn()
                val w = width.toFloat()
                val hg = height.toFloat()
                pt.color = if (on) Accent.color else 0xFF23272F.toInt()
                c.drawRoundRect(0f, 0f, w, hg, hg / 2, hg / 2, pt)
                pt.color = if (on) 0xFFFFFFFF.toInt() else 0x99F1ECE3.toInt()
                c.drawCircle(if (on) w - hg / 2 else hg / 2, hg / 2, hg / 2 - dp(3), pt)
            }
        }
        fun smark() { check.invalidate() }
        smark()
        srow.addView(text("Show song on screen"), ll(0, dp(34), 1f))
        srow.addView(pos, ll(dp(76), dp(34)))
        srow.addView(check, ll(dp(38), dp(20)).apply { rightMargin = dp(6) })
        srow.setOnClickListener { flip("ticker", false); prefs.edit().putBoolean("tgone", false).apply(); smark(); applyTicker() }
        secLayout.addView(srow, 0)
        val drop = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        listOf(false to "Top of screen", true to "Bottom of screen").forEach { (bottom, name) ->
            val o = text(name).apply { setPadding(dp(12), 0, 0, 0) }
            o.setOnClickListener {
                prefs.edit().putBoolean("tbottom", bottom).remove(kk("tfx")).remove(kk("tfy")).apply()
                placeTicker()
                wm.updateViewLayout(ticker, tlp)
                pos.text = place()
                drop.visibility = View.GONE
            }
            drop.addView(o, ll(mw, dp(34)))
        }
        secLayout.addView(drop, 1)
        pos.setOnClickListener {
            pos.text = place()
            drop.visibility = if (drop.visibility == View.GONE) View.VISIBLE else View.GONE
        }
        syncs.add { smark(); pos.text = place() }
        checkRow(secTitle, "Song & artist name", { tickTextOn() }) { flip("ttext", true); again(); settingsSync() }
        secTitle.addView(stepper("Font size", { fontSize() },
            { v -> prefs.edit().putInt("tfont", v).apply(); again() }, 9, 24, 1), ll(mw, dp(34)))
        secTitle.addView(menuFaceBox("Song font", "sfont", "manrope", twins), ll(mw, wc).apply { topMargin = dp(8) })
        secTitle.addView(stepper("Title row height", { prefs.getInt("thtext", prefs.getInt("th", 34)) },
            { v -> prefs.edit().putInt("thtext", v).apply(); again(); settingsSync() }, 16, 64, 2), ll(mw, dp(34)))
        secBtn.addView(stepper("Button row height", { prefs.getInt("thbtn", prefs.getInt("th", 34)) },
            { v -> prefs.edit().putInt("thbtn", v).apply(); again(); settingsSync() }, 16, 64, 2), ll(mw, dp(34)))
        secBtn.addView(stepper("Button size", { prefs.getInt("tbsize", prefs.getInt("thbtn", prefs.getInt("th", 34))) },
            { v -> prefs.edit().putInt("tbsize", v).apply(); again() }, 24, 56, 2), ll(mw, dp(34)))
        for ((k, n) in listOf("bheart" to "Heart", "bplus" to "Add to playlist", "bshuf" to "Shuffle",
                "bloop" to "Loop", "bspot" to "Open Spotify")) {
            checkRow(secBtn, n, { has(k) }) { flip(k, true); again() }
        }
        for ((k, n) in listOf("bsearch" to "Search", "blist" to "Playlists", "blyr" to "Lyrics")) {
            checkRow(secBtn, n, { prefs.getBoolean(k, false) }) { prefs.edit().putBoolean(k, !prefs.getBoolean(k, false)).apply(); again() }
        }

        // Progress
        checkRow(secProgress, "Progress bar", { prefs.getBoolean("tprog", false) }) { flip("tprog", false); if (prefs.getBoolean("tprog", false)) prefs.edit().putBoolean("tfill", false).apply(); again(); applyLook(); settingsSync() }
        secProgress.addView(stepper("Bar thickness", { prefs.getInt("tbarh", 3) },
            { v -> prefs.edit().putInt("tbarh", v).apply(); tickProg() }, 2, 12, 1), ll(mw, wc))
        checkRow(secProgress, "Strip as progress", { fillOn() }) {
            val on = !fillOn()
            prefs.edit().putBoolean("tfill", on).apply()
            if (on) prefs.edit().putBoolean("tprog", false).apply()
            again(); applyLook(); settingsSync()
        }
        val fillRow = secProgress.getChildAt(secProgress.childCount - 1)
        fun fillShow() { fillRow.visibility = if (prefs.getInt("trows", 2) == 1) View.VISIBLE else View.GONE }
        fillShow()
        syncs.add { fillShow() }

        // System
        checkRow(secPhone, "Hide Spotify card", { prefs.getBoolean("hidecard", true) }) {
            flip("hidecard", true)
            if (prefs.getBoolean("hidecard", true)) MediaListener.hideNow()
        }

        // Lyrics
        checkRow(secLyr, "Show lyrics", { prefs.getBoolean("tlyr", false) }) { flip("tlyr", false); lyrChanged() }
        val lyrSt = text("Status: " + lyrStatusText()).apply { setTextColor(0xFFA4A19D.toInt()); textSize = menuSp(prefs) }
        lyrStatusTv = lyrSt
        secLyr.addView(lyrSt, ll(mw, dp(26)))
        syncs.add { lyrStatusTv?.text = "Status: " + lyrStatusText() }
        secLyr.addView(pills("Lines", listOf("1", "2", "3"), { lyrN() - 1 },
            { i -> prefs.edit().putInt("tlyrn", i + 1).apply(); lyrLayout() }), ll(mw, dp(34)))
        secLyr.addView(stepper("Lyrics height", { prefs.getInt("tlyrh", 30) },
            { v -> prefs.edit().putInt("tlyrh", v).apply(); lyrLayout(); settingsSync() }, 20, 120, 2), ll(mw, dp(34)))
        secLyr.addView(stepper("Font size", { lyrFont() },
            { v -> prefs.edit().putInt("tlyrfont", v).apply(); lyrLayout() }, 9, 24, 1), ll(mw, dp(34)))
        secLyr.addView(menuFaceBox("Lyrics font", "lfont", prefs.getString("mface", "manrope") ?: "manrope", twins), ll(mw, wc).apply { topMargin = dp(8) })
        secLyr.addView(text("Idle text").apply { textSize = menuSp(prefs) }, ll(mw, wc).apply { topMargin = dp(8) })
        val idleIn = android.widget.EditText(this).apply {
            setText(prefs.getString("tidle", ""))
            hint = "Empty = off"
            setSingleLine(true)
            textSize = menuSp(prefs)
            setTextColor(Color.WHITE)
            setHintTextColor(0xFFA4A19D.toInt())
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply { setColor(0xFF0E1013.toInt()); cornerRadius = dp(10).toFloat(); setStroke(dp(1), Accent.edge()) }
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(c: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun onTextChanged(c: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun afterTextChanged(e: android.text.Editable?) { prefs.edit().putString("tidle", e?.toString() ?: "").apply() }
            })
        }
        secLyr.addView(idleIn, ll(mw, wc).apply { topMargin = dp(4) })
        secLyr.addView(stepper("Show after (min)", { prefs.getInt("tidlemin", 2) },
            { v -> prefs.edit().putInt("tidlemin", v).apply() }, 1, 60, 1), ll(mw, dp(34)))
        fun lyrColor(host: LinearLayout, label: String, key: String, cur: () -> Int, opacity: Boolean, after: () -> Unit = { lyrLayout() }) {
            val hsv = FloatArray(3)
            var alpha = 1f
            var last: Int? = null
            val sw = View(this)
            val more = text("\u25BE").apply { gravity = Gravity.CENTER }
            val pick = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
            val names = if (opacity) listOf("Hue", "Saturation", "Brightness", "Opacity") else listOf("Hue", "Saturation", "Brightness")
            val bars = names.map { ColorBar(this, it) }
            fun sync() {
                val c = cur()
                if (c != last) { Color.colorToHSV(c, hsv); alpha = Color.alpha(c) / 255f; last = c }
                sw.background = GradientDrawable().apply { cornerRadius = dp(6).toFloat(); setColor(c); setStroke(dp(1), 0x66F1ECE3) }
                bars[0].value = hsv[0] / 360f
                bars[1].value = hsv[1]
                bars[2].value = hsv[2]
                bars[0].colors = IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f)) }
                bars[1].colors = intArrayOf(Color.HSVToColor(floatArrayOf(hsv[0], 0f, hsv[2])),
                    Color.HSVToColor(floatArrayOf(hsv[0], 1f, hsv[2])))
                bars[2].colors = intArrayOf(Color.BLACK, Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], 1f)))
                if (opacity) { bars[3].value = alpha; bars[3].colors = intArrayOf(Color.TRANSPARENT, Color.HSVToColor(hsv)) }
            }
            bars.forEachIndexed { i, bar ->
                bar.onChange = { v ->
                    if (i == 0) hsv[0] = v * 359.9f else if (i < 3) hsv[i] = v else alpha = v
                    if (i < 3 && alpha == 0f) alpha = 1f
                    val c = Color.HSVToColor(Math.round(alpha * 255), hsv)
                    last = c
                    prefs.edit().putInt(key, c).apply()
                    mirror(); after()
                }
                pick.addView(bar, ll(mw, dp(30)))
            }
            val reset = text("Reset to default").apply { textSize = menuSp(prefs); setTextColor(0xFFA4A19D.toInt()) }
            reset.setOnClickListener { prefs.edit().remove(key).apply(); if (key == "ticon") prefs.edit().remove("ticonkeep").apply(); last = null; mirror(); after() }
            pick.addView(reset, ll(mw, dp(30)))
            val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            head.addView(text(label), ll(0, dp(34), 1f))
            head.addView(sw, ll(dp(24), dp(24)))
            head.addView(more, ll(dp(36), dp(34)))
            head.setOnClickListener {
                val closed = pick.visibility == View.GONE
                pick.visibility = if (closed) View.VISIBLE else View.GONE
                more.text = if (closed) "\u25B4" else "\u25BE"
            }
            sync(); syncs.add { sync() }; twins.add { sync() }
            val hx = hexRow(head, pick, cur) { c ->
                val a = if (opacity && Color.alpha(cur()) > 0) Color.alpha(cur()) else 255
                prefs.edit().putInt(key, (c and 0xFFFFFF) or (a shl 24)).apply()
                mirror(); after()
            }
            syncs.add { hx() }
            host.addView(head)
            host.addView(pick)
        }
        lyrColor(secLyr, "Background color", "tlyrbg", { lyrBg() }, true)
        lyrColor(secLyr, "Text color", "tlyrfg", { lyrFg() }, false)
        lyrColor(secProgress, "Progress bar color", "tprogfg", { progFg() }, false) { paintExtra() }
        lyrColor(secLook, "Icon color", "ticon", { tickIcon() }, false) { paintExtra() }
        secLyr.addView(stepper("Corner radius", { prefs.getInt("tlyrradius", prefs.getInt("tradius", 15)) },
            { v -> prefs.edit().putInt("tlyrradius", v).apply(); lyrLayout() }, 0, 20, 1), ll(mw, dp(34)))

        themeRows(allColors); acRows(allColors); bgRows(allColors); fgRows(allColors)
        lyrColor(allColors, "Lyrics background", "tlyrbg", { lyrBg() }, true)
        lyrColor(allColors, "Lyrics text", "tlyrfg", { lyrFg() }, false)
        lyrColor(allColors, "Progress bar color", "tprogfg", { progFg() }, false) { paintExtra() }
        lyrColor(allColors, "Icon color", "ticon", { tickIcon() }, false) { paintExtra() }
        fun gap() = ll(mw, wc).apply { topMargin = dp(8) }
        allFonts.addView(menuFaceBox("Song font", "sfont", "manrope", twins), gap())
        allFonts.addView(stepper("Song font size", { fontSize() },
            { v -> prefs.edit().putInt("tfont", v).apply(); again() }, 9, 24, 1), ll(mw, dp(34)))
        allFonts.addView(menuFaceBox("Lyrics font", "lfont", prefs.getString("mface", "manrope") ?: "manrope", twins), gap())
        allFonts.addView(stepper("Lyrics font size", { lyrFont() },
            { v -> prefs.edit().putInt("tlyrfont", v).apply(); lyrLayout() }, 9, 24, 1), ll(mw, dp(34)))
        allFonts.addView(menuFontBox(::stepper, twins), gap())
        allFonts.addView(menuFaceBox("Menu font", "mface", "manrope", twins), gap())
        allFonts.addView(menuFaceBox("Heading font", "hface", "literata", twins), gap())

        sysCards[if (full) 1 else 0] = sysCol
        mountSys(if (full) 1 else 0)
        settingsSync = { syncs.forEach { it() } }
        return box
    }

    private fun btn(parent: LinearLayout, kind: String, a: () -> Unit): IconView {
        val v = IconView(this, kind)
        v.setOnClickListener { a(); if (open) arm(); h.postDelayed({ refresh() }, 300) }
        parent.addView(v, LinearLayout.LayoutParams(dp(48), dp(46)))
        return v
    }

    private val kdePc: String get() = prefs.getString("kdepc", "_422650c9_20c3_4225_bc8d_473e7d283925_") ?: "_422650c9_20c3_4225_bc8d_473e7d283925_"

    private fun kdeRun(key: String) {
        try {
            val i = android.content.Intent(android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse("kdeconnect://runcommand/" + kdePc + "/" + key))
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION or
                android.content.Intent.FLAG_ACTIVITY_NO_HISTORY or
                android.content.Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
            startActivity(i, android.app.ActivityOptions.makeCustomAnimation(this, 0, 0).toBundle())
        } catch (e: Exception) {
            android.util.Log.e("SStrip", "kde: " + e)
            android.widget.Toast.makeText(this, "KDE Connect not available", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private fun kdeButton(icon: String, name: String, key: String, danger: Boolean = false, center: Boolean = false): View {
        val fg = if (danger) 0xFFFF7A6E.toInt() else 0xFFF1ECE3.toInt()
        val fill = View(this).apply {
            setBackgroundColor(0x44FF7A6E)
            pivotX = 0f; scaleX = 0f
        }
        val ic = IconView(this, icon).apply { zoom = 0.62f; tint(fg) }
        val tv = TextView(this).apply {
            text = name; textSize = menuSp(prefs); setTextColor(fg); asMenu(2)
            setSingleLine(true); ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val content = LinearLayout(this).apply {
            gravity = if (center) Gravity.CENTER else Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(8), 0)
            addView(ic, LinearLayout.LayoutParams(dp(34), dp(34)))
            addView(tv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val box = android.widget.FrameLayout(this)
        box.background = GradientDrawable().apply {
            setColor(0xFF23272F.toInt()); cornerRadius = dp(10).toFloat()
            setStroke(dp(1), if (danger) 0x66FF7A6E else 0x24F1ECE3)
        }
        box.clipToOutline = true
        val mp = android.widget.FrameLayout.LayoutParams.MATCH_PARENT
        if (danger) box.addView(fill, android.widget.FrameLayout.LayoutParams(mp, mp))
        box.addView(content, android.widget.FrameLayout.LayoutParams(mp, mp))
        var armed = false
        fun reset() { armed = false; fill.animate().cancel(); fill.scaleX = 0f; tv.text = name }
        box.setOnClickListener {
            arm()
            if (!danger) { kdeRun(key); return@setOnClickListener }
            if (armed) { reset(); kdeRun(key); return@setOnClickListener }
            armed = true; tv.text = "Tap again"
            fill.scaleX = 0f
            fill.animate().scaleX(1f).setDuration(3000)
                .setInterpolator(android.view.animation.LinearInterpolator())
                .withEndAction { reset() }.start()
        }
        return box
    }

    private fun utilToast(m: String) = android.widget.Toast.makeText(this, m, android.widget.Toast.LENGTH_LONG).show()

    private fun dnsIsOn() = android.provider.Settings.Global.getString(contentResolver, "private_dns_mode") == "hostname"

    private fun topPkg(): String? {
        val usm = getSystemService(android.app.usage.UsageStatsManager::class.java)
        val now = System.currentTimeMillis()
        val ev = usm.queryEvents(now - 12 * 3600_000L, now)
        val e = android.app.usage.UsageEvents.Event()
        val home = packageManager.resolveActivity(
            android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME), 0
        )?.activityInfo?.packageName
        var cur: String? = null
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e)
            // Full screen settings are in front: keep the app used before them.
            if (e.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND &&
                !(fullView != null && e.packageName == packageName)) cur = e.packageName
        }
        return if (cur == null || cur == packageName || cur == home || cur == "com.android.systemui") null else cur
    }

    private fun restartTop(flipDns: Boolean = false) {
        val aom = getSystemService(android.app.AppOpsManager::class.java)
        val ok = aom.checkOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(), packageName) == android.app.AppOpsManager.MODE_ALLOWED
        if (!ok) {
            utilToast("Allow Usage access for melowright")
            startActivity(android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        val pkg = topPkg()
        lg("restartTop pkg=" + pkg + " me=" + packageName)
        if (pkg == null) { utilToast("No app found"); return }
        val launch = packageManager.getLaunchIntentForPackage(pkg)
        if (launch == null) { utilToast("Can't launch " + pkg); return }
        if (flipDns) {
            try {
                android.provider.Settings.Global.putString(contentResolver, "private_dns_mode", if (dnsIsOn()) "off" else "hostname")
            } catch (e: Exception) { utilToast("Grant WRITE_SECURE_SETTINGS via adb first"); return }
            dnsRefresh()
        }
        show(false)
        startActivity(android.content.Intent(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_HOME).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        val am = getSystemService(android.app.ActivityManager::class.java)
        h.postDelayed({ lg("restartTop kill " + pkg); am.killBackgroundProcesses(pkg) }, 800)
        h.postDelayed({
            startActivity(launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK))
        }, 1600)
    }

    private fun quitApp() {
        lg("quit after restartTop")
        quitting = true
        Restarter.cancel(this)
        try { stopForeground(android.app.Service.STOP_FOREGROUND_REMOVE) } catch (e: Exception) {}
        stopSelf()
    }

    private fun utilPage(): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = GradientDrawable().apply { setColor(0xFF1A1D22.toInt()); cornerRadius = dp(14).toFloat(); setStroke(dp(1), 0x24F1ECE3) }
        }
        val mw = LinearLayout.LayoutParams.MATCH_PARENT
        box.addView(TextView(this).apply {
            text = "Network"; textSize = 15f; setTextColor(0xFFF1ECE3.toInt()); asHead()
            setPadding(dp(4), dp(16), 0, dp(6))
        })
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val name = TextView(this).apply {
            text = "Private DNS"; textSize = menuSp(prefs); setTextColor(Color.WHITE); gravity = Gravity.CENTER_VERTICAL; asMenu(2)
        }
        val check = object : View(this@StripService) {
            val pt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(cv: android.graphics.Canvas) {
                val on = dnsIsOn()
                val w = width.toFloat()
                val hg = height.toFloat()
                pt.color = if (on) Accent.color else 0xFF23272F.toInt()
                cv.drawRoundRect(0f, 0f, w, hg, hg / 2, hg / 2, pt)
                pt.color = if (on) 0xFFFFFFFF.toInt() else 0x99F1ECE3.toInt()
                cv.drawCircle(if (on) w - hg / 2 else hg / 2, hg / 2, hg / 2 - dp(3), pt)
            }
        }
        fun mark() { check.invalidate() }
        mark()
        dnsRefresh = { mark() }
        check.setOnClickListener {
            try {
                android.provider.Settings.Global.putString(contentResolver, "private_dns_mode", if (dnsIsOn()) "off" else "hostname")
            } catch (e: Exception) { utilToast("Grant WRITE_SECURE_SETTINGS via adb first") }
            dnsRefresh()
        }
        row.setOnClickListener { check.performClick() }
        row.addView(name, LinearLayout.LayoutParams(0, dp(40), 1f))
        row.addView(check, LinearLayout.LayoutParams(dp(38), dp(20)).apply { rightMargin = dp(6) })
        box.addView(row, LinearLayout.LayoutParams(mw, LinearLayout.LayoutParams.WRAP_CONTENT))
        val btn = TextView(this).apply {
            text = "Restart front app"; textSize = menuSp(prefs); setTextColor(Accent.hover()); gravity = Gravity.CENTER; asMenu(2)
            background = GradientDrawable().apply { setColor(Accent.soft()); cornerRadius = dp(10).toFloat(); setStroke(dp(1), Accent.edge()) }
            setOnClickListener { restartTop() }
        }
        box.addView(btn, LinearLayout.LayoutParams(mw, dp(44)).apply { topMargin = dp(10) })
        val btn2 = TextView(this).apply {
            textSize = menuSp(prefs); setTextColor(Accent.hover()); gravity = Gravity.CENTER; asMenu(2)
            setPadding(dp(8), dp(6), dp(8), dp(6)); minHeight = dp(44); maxLines = 2
            background = GradientDrawable().apply { setColor(Accent.soft()); cornerRadius = dp(10).toFloat(); setStroke(dp(1), Accent.edge()) }
            setOnClickListener { restartTop(true) }
        }
        fun relabel() {
            btn2.text = if (dnsIsOn()) "Turn off Private DNS and restart front app" else "Turn on Private DNS and restart front app"
        }
        relabel()
        box.addView(btn2, LinearLayout.LayoutParams(mw, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        dnsRefresh = { mark(); relabel() }
        return box
    }

    private fun kdePage(): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = GradientDrawable().apply { setColor(0xFF1A1D22.toInt()); cornerRadius = dp(14).toFloat(); setStroke(dp(1), 0x24F1ECE3) }
        }
        val mw = LinearLayout.LayoutParams.MATCH_PARENT
        fun head(t: String) = box.addView(TextView(this).apply {
            text = t; textSize = 15f; setTextColor(0xFFF1ECE3.toInt()); asHead()
            setPadding(dp(4), dp(16), 0, dp(6))
        })
        fun row(vararg v: View) {
            val r = LinearLayout(this)
            v.forEachIndexed { i, b ->
                r.addView(b, LinearLayout.LayoutParams(0, dp(44), 1f).apply { if (i > 0) leftMargin = dp(8) })
            }
            box.addView(r, LinearLayout.LayoutParams(mw, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        }
        head("Sound")
        row(kdeButton("prev", "", "_a048dcf2_9ea6_417d_9f07_9c7b69210291_", center = true),
            kdeButton("playpause", "", "_29dafd05_92af_46df_a3d2_005188aa9a80_", center = true),
            kdeButton("next", "", "_ce4a4938_03f0_4146_be66_19def068aaba_", center = true))
        val volLbl = TextView(this).apply { textSize = 12f; setTextColor(0xFFF1ECE3.toInt()); asMenu(1); gravity = Gravity.CENTER }
        val volBar = android.widget.SeekBar(this).apply {
            max = 10
            progress = prefs.getInt("kdevol", 5)
            val c = android.content.res.ColorStateList.valueOf(0xFF9A86D6.toInt())
            progressTintList = c; thumbTintList = c
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: android.widget.SeekBar, p: Int, u: Boolean) { volLbl.text = (p * 10).toString() + "%" }
                override fun onStartTrackingTouch(sb: android.widget.SeekBar) {}
                override fun onStopTrackingTouch(sb: android.widget.SeekBar) {
                    prefs.edit().putInt("kdevol", sb.progress).apply()
                    arm()
                    kdeRun("_7e5a0000_0000_4000_8000_0000000000" + String.format("%02d", sb.progress) + "_")
                }
            })
        }
        volLbl.text = (volBar.progress * 10).toString() + "%"
        val volRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(volBar, LinearLayout.LayoutParams(0, dp(40), 1f))
            addView(volLbl, LinearLayout.LayoutParams(dp(44), LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        box.addView(volRow, LinearLayout.LayoutParams(mw, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        head("Screen")
        row(kdeButton("lock", "Lock screen", "_70990ae1_ebb7_4ca3_a1d5_db6ed5083982_"),
            kdeButton("monitorOff", "Monitor off", "_67a8e6b8_8180_4059_8ca7_876fd32ebd42_"))
        row(kdeButton("moon", "Night mode on", "_94e6b51a_7420_4020_95e1_675c8caa49d7_"),
            kdeButton("sun", "Night mode off", "_8284f398_f374_4857_8336_86efb309919a_"))
        row(kdeButton("camera", "Screenshot", "_94571a15_91f3_439a_8a1d_b8901bdbe0bb_"),
            kdeButton("clipboard", "Paste from phone", "_2a289cbd_b3f8_461a_8d08_4d46277767c1_"))
        head("Power")
        row(kdeButton("timer", "Suspend timer +10", "_37fa68fb_1d4b_4773_8878_7c311c947478_"),
            kdeButton("timerOff", "Cancel timer", "_dd6cb60a_4685_4458_bfc8_667a34251d16_"))
        row(kdeButton("pause", "Suspend", "_d88238df_ac61_49e9_b7ba_94a8ecfd0fdf_", danger = true),
            kdeButton("power", "Shutdown", "_dfac4cd3_d890_42a2_a584_2f42e5685a2e_", danger = true))
        head("PC ID")
        val idBox = android.widget.EditText(this).apply {
            setText(kdePc); setTextColor(Color.WHITE); setSingleLine(true); textSize = 12f; asMenu(0)
            background = GradientDrawable().apply { setColor(0xFF23272F.toInt()); cornerRadius = dp(10).toFloat(); setStroke(dp(1), 0x24F1ECE3) }
            setPadding(dp(14), dp(8), dp(14), dp(8))
        }
        box.addView(idBox, LinearLayout.LayoutParams(mw, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        val saveId = TextView(this).apply {
            text = "Save PC ID"; gravity = android.view.Gravity.CENTER; setTextColor(Color.WHITE); textSize = 14f; asMenu(1)
            background = GradientDrawable().apply { setColor(0xFF5B4B8A.toInt()); cornerRadius = dp(10).toFloat() }
            setOnClickListener {
                var v = idBox.text.toString().trim().replace("-", "_")
                if (v.isEmpty()) return@setOnClickListener
                if (v.startsWith("_").not()) v = "_" + v + "_"
                prefs.edit().putString("kdepc", v).apply()
                idBox.setText(v)
                android.widget.Toast.makeText(this@StripService, "PC ID saved", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        box.addView(saveId, LinearLayout.LayoutParams(mw, dp(44)))
        return box
    }

    private val fontCache = HashMap<String, android.graphics.Typeface>()
    private fun faceOr(n: String): android.graphics.Typeface? {
        fontCache[n]?.let { return it }
        if (n.startsWith("file:")) {
            val file = java.io.File(java.io.File(filesDir, "fonts"), n.removePrefix("file:").substringBeforeLast('-'))
            return if (file.isFile) try { android.graphics.Typeface.createFromFile(file).also { fontCache[n] = it } } catch (e: Exception) { null } else null
        }
        return try { android.graphics.Typeface.createFromAsset(assets, "fonts/$n.ttf").also { fontCache[n] = it } } catch (e: Exception) { null }
    }

    // 0 regular, 1 medium, 2 bold; seçili ailede ağırlık yoksa en yakın olana düşer
    private fun uiFace(w: Int): android.graphics.Typeface {
        val fam = prefs.getString("mface", "manrope") ?: "manrope"
        val tries = when (w) { 2 -> listOf("bold", "medium", "regular"); 1 -> listOf("medium", "regular"); else -> listOf("regular") }
        for (t in tries) { val f = faceOr("$fam-$t"); if (f != null) return f }
        return face(listOf("manrope-regular", "manrope-medium", "manrope-bold")[w])
    }

    private fun famFace(fam: String, w: Int): android.graphics.Typeface {
        val tries = when (w) { 2 -> listOf("bold", "medium", "regular"); 1 -> listOf("medium", "regular", "bold"); else -> listOf("regular") }
        for (t in tries) { val f = faceOr("$fam-$t"); if (f != null) return f }
        return face(listOf("manrope-regular", "manrope-medium", "manrope-bold")[w])
    }
    private fun songFace(w: Int) = famFace(prefs.getString("sfont", "manrope") ?: "manrope", w)
    private fun lyrFace() = famFace(prefs.getString("lfont", null) ?: prefs.getString("mface", "manrope") ?: "manrope", 2)

    private fun rowFace(medium: Boolean): android.graphics.Typeface = uiFace(if (medium) 1 else 0)

    private val roles = java.util.WeakHashMap<TextView, Int>()
    private fun TextView.asMenu(w: Int) { roles[this] = w; typeface = uiFace(w) }
    private fun TextView.asHead() { roles[this] = 10; typeface = hdFace() }
    private fun hdFace(): android.graphics.Typeface {
        val fam = prefs.getString("hface", "literata") ?: "literata"
        for (t in listOf("medium", "regular", "bold")) { val f = faceOr("$fam-$t"); if (f != null) return f }
        return face("literata-medium")
    }
    private fun fontsChanged() { refont(root); refont(panel); refont(wide); fullView?.let { refont(it) }; wKey = ""; tickLineKey = ""; if (::tickText.isInitialized) tickText.typeface = songFace(2); lyrLayout(); refresh() }

    private fun face(n: String): android.graphics.Typeface = fontCache.getOrPut(n) {
        try { android.graphics.Typeface.createFromAsset(assets, "fonts/$n.ttf") } catch (e: Exception) { android.graphics.Typeface.DEFAULT }
    }

    private fun label(size: Float, color: Int) = TextView(this).apply {
        asMenu(2)
        textSize = menuSp(prefs); setTextColor(color); gravity = Gravity.CENTER
        setSingleLine(true); ellipsize = android.text.TextUtils.TruncateAt.END
        setPadding(dp(8), dp(2), dp(8), 0)
    }

    private fun item(list: LinearLayout, main: String, sub: String, a: (() -> Unit)?) {
        val v = TextView(this).apply {
            text = if (sub.isEmpty()) main else android.text.SpannableString(main + "\n" + sub).apply {
                setSpan(android.text.style.ForegroundColorSpan(0xFFA4A19D.toInt()), main.length + 1, length, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            textSize = menuSp(prefs); setTextColor(0xFFF1ECE3.toInt()); asMenu(1); maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply { setColor(0xFF23272F.toInt()); cornerRadius = dp(10).toFloat(); setStroke(dp(1), 0x24F1ECE3) }
            if (a != null) setOnClickListener { a() }
        }
        list.addView(v, LinearLayout.LayoutParams(dp(240), LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })
    }

    private fun badge(v: TextView, fg: Int, back: Int) {
        v.setTextColor(fg)
        v.asMenu(2)
        v.background = GradientDrawable().apply { setColor(back); cornerRadius = dp(10).toFloat() }
    }

    private fun startPanel(head: String, input: View?): LinearLayout {
        hidePanel()
        h.removeCallbacks(collapse)
        panelOpen = true
        gen++
        wide.visibility = View.GONE
        panel.visibility = View.VISIBLE
        val top = LinearLayout(this)
        top.gravity = Gravity.CENTER_VERTICAL
        top.addView(label(17f, 0xFFF1ECE3.toInt()).apply { text = head; textSize = 17f; asHead(); gravity = Gravity.START or Gravity.CENTER_VERTICAL }, LinearLayout.LayoutParams(dp(192), LinearLayout.LayoutParams.WRAP_CONTENT))
        btn(top, "close") { closePanel() }
        panel.addView(top)
        if (input != null) panel.addView(input, LinearLayout.LayoutParams(dp(240), LinearLayout.LayoutParams.WRAP_CONTENT))
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = android.widget.ScrollView(this)
        scroll.addView(list)
        panel.addView(scroll, LinearLayout.LayoutParams(dp(240), dp(220)))
        if (input == null) window(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH, false)
        else window(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH, true)
        return list
    }

    private fun done(ok: Boolean?) {
        flash(if (ok == true) 0xFF00E5FF.toInt() else 0xFFFF6D00.toInt(), if (ok == true) 2 else 3)
        lastPoll = 0
    }

    private fun searchMenu() {
        val list = startPanel("Search", null)
        sticky = true
        listOf("track" to "Search song", "playlist" to "Search playlist", "artist" to "Search artist")
            .forEach { (type, name) -> item(list, name, "") { searchBox(type, name) } }
    }

    private fun searchBox(type: String, name: String) {
        val input = android.widget.EditText(this).apply {
            hint = name; setTextColor(Color.WHITE); setHintTextColor(0xFFA4A19D.toInt())
            setSingleLine(true); textSize = menuSp(prefs); asMenu(2)
            background = GradientDrawable().apply { setColor(0xFF23272F.toInt()); cornerRadius = dp(10).toFloat(); setStroke(dp(1), 0x24F1ECE3) }
            setPadding(dp(14), dp(8), dp(14), dp(8))
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        }
        val list = startPanel(name, input)
        sticky = true
        input.setOnEditorActionListener { _, _, _ ->
            val q = input.text.toString().trim()
            if (q.isNotEmpty()) {
                list.removeAllViews()
                item(list, "Searching…", "", null)
                val g = gen
                val app = applicationContext
                bg({ Spotify.find(app, type, q) }) { res ->
                    if (g != gen) return@bg
                    list.removeAllViews()
                    getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                        .hideSoftInputFromWindow(root.windowToken, 0)
                    if (res == null) item(list, "Search failed", "", null)
                    else if (res.isEmpty()) item(list, "No results", "", null)
                    else res.forEach { r ->
                        item(list, r.name, r.sub) {
                            closePanel()
                            val dev = remoteId
                            bg({ Spotify.playItem(app, type, r.uri, dev) }) { done(it) }
                        }
                    }
                }
            }
            true
        }
        input.requestFocus()
        h.postDelayed({
            getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(input, 0)
        }, 200)
    }

    private fun playlistMenu() {
        val input = android.widget.EditText(this).apply {
            hint = "Search my playlists"; setTextColor(Color.WHITE); setHintTextColor(0xFFA4A19D.toInt())
            setSingleLine(true); textSize = menuSp(prefs); asMenu(2)
            background = GradientDrawable().apply { setColor(0xFF23272F.toInt()); cornerRadius = dp(10).toFloat(); setStroke(dp(1), 0x24F1ECE3) }
            setPadding(dp(14), dp(8), dp(14), dp(8))
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        }
        val list = startPanel("Add to playlist", input)
        item(list, "Loading…", "", null)
        val g = gen
        val app = applicationContext
        bg({ (Spotify.state(app)?.uri ?: "") to Spotify.playlists(app, true) }) { res ->
            if (g != gen) return@bg
            list.removeAllViews()
            val uri = res?.first ?: ""
            val all = res?.second
            if (all == null) { item(list, "Could not load playlists", "", null); return@bg }
            if (uri.isEmpty()) { item(list, "Nothing playing", "", null); return@bg }
            fun key(s: String) = s.replace('İ', 'i').lowercase(Locale.ROOT).replace('ı', 'i')
            fun fill(q: String) {
                list.removeAllViews()
                val shown = all.filter { key(q) in key(it.name) }
                if (shown.isEmpty()) item(list, "No match", "", null)
                shown.forEach { pl ->
                    item(list, pl.name, "") {
                        closePanel()
                        bg({ Spotify.addToPlaylist(app, pl.id, uri) }) { done(it) }
                    }
                }
            }
            input.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { fill(s.toString().trim()) }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
            fill(input.text.toString().trim())
        }
    }

    private fun myPlaylists() {
        val list = startPanel("Playlists", null)
        item(list, "Loading…", "", null)
        val g = gen
        val app = applicationContext
        bg({ Spotify.playlists(app, false) }) { res ->
            if (g != gen) return@bg
            list.removeAllViews()
            if (res == null) { item(list, "Could not load playlists", "", null); return@bg }
            val tabs = LinearLayout(this)
            val own = label(14f, Color.WHITE).apply { text = "MY PLAYLISTS"; setPadding(0, dp(8), 0, dp(8)) }
            val other = label(14f, Color.WHITE).apply { text = "FOLLOWING"; setPadding(0, dp(8), 0, dp(8)) }
            fun fill(mine: Boolean) {
                val green = 0xFF1DB954.toInt()
                val gray = 0xFF333333.toInt()
                badge(own, if (mine) Color.BLACK else Color.WHITE, if (mine) green else gray)
                badge(other, if (mine) Color.WHITE else Color.BLACK, if (mine) gray else green)
                list.removeAllViews()
                val shown = res.filter { it.mine == mine }
                if (shown.isEmpty()) item(list, "No playlists", "", null)
                shown.forEach { pl ->
                    item(list, pl.name, if (mine) "" else pl.sub) {
                        closePanel()
                        val dev = remoteId
                        bg({ Spotify.playItem(app, "playlist", pl.uri, dev) }) { done(it) }
                    }
                }
            }
            own.setOnClickListener { fill(true) }
            other.setOnClickListener { fill(false) }
            tabs.addView(own, LinearLayout.LayoutParams(dp(120), LinearLayout.LayoutParams.WRAP_CONTENT))
            tabs.addView(other, LinearLayout.LayoutParams(dp(120), LinearLayout.LayoutParams.WRAP_CONTENT))
            panel.addView(tabs, 1)
            fill(true)
        }
    }

    private fun sourceMenu() {
        val list = startPanel("Playing from", null)
        item(list, "Loading…", "", null)
        val g = gen
        val app = applicationContext
        bg({ Spotify.source(app) }) { src ->
            if (g != gen) return@bg
            list.removeAllViews()
            if (src == null) { item(list, "Can't list this source", "", null); return@bg }
            val head = label(17f, Color.BLACK).apply { text = src.name.uppercase(Locale.getDefault()); setPadding(dp(8), dp(8), dp(8), dp(8)) }
            badge(head, Color.BLACK, 0xFF1DB954.toInt())
            list.addView(head, LinearLayout.LayoutParams(dp(240), LinearLayout.LayoutParams.WRAP_CONTENT))
            val uris = src.tracks.map { it.uri }
            src.tracks.forEachIndexed { i, tr ->
                item(list, (if (tr.uri == src.current) "▶ " else "") + tr.name, tr.sub) {
                    closePanel()
                    val dev = remoteId
                    bg({ Spotify.playFrom(app, src.context, uris, i, dev) }) { done(it) }
                }
            }
            val at = uris.indexOf(src.current)
            if (at > 0) list.post {
                (list.parent as android.widget.ScrollView).scrollTo(0, list.getChildAt(at + 1).top)
            }
        }
    }

    private fun pickDevice(id: String?, name: String) {
        remoteId = id; remoteName = name; rs = null; lastPoll = 0
        closePanel()
    }

    private fun deviceMenu() {
        val list = startPanel("Control", null)
        item(list, (if (remoteId == null) "✓ " else "") + "This phone", "") { pickDevice(null, "") }
        val g = gen
        val app = applicationContext
        bg({ Spotify.devices(app) }) { res ->
            if (g != gen) return@bg
            val others = res?.filter { !it.sub.equals("Smartphone", true) }
            if (others == null) item(list, "Could not load devices", "", null)
            else if (others.isEmpty()) item(list, "No other device", "Open Spotify on your PC", null)
            else others.forEach { d ->
                item(list, (if (remoteId == d.id) "✓ " else "") + d.name, d.sub) { pickDevice(d.id, d.name) }
            }
        }
    }

    private fun toggleMic() {
        val start = speech == null
        prefs.edit().putBoolean("on", start).apply()
        if (start) startListen() else stopListen()
    }

    override fun onCreate() {
        inst = this
        Accent.load(this)
        super.onCreate()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("g2", "melowright controls", NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null); enableVibration(false); setShowBadge(false) })
        fg()

        wm = getSystemService(WindowManager::class.java)
        val r = dp(14).toFloat()
        root = object : LinearLayout(this@StripService) {
            override fun dispatchKeyEvent(e: android.view.KeyEvent): Boolean {
                if (e.keyCode == android.view.KeyEvent.KEYCODE_BACK && this@StripService.open) {
                    if (e.action == android.view.KeyEvent.ACTION_UP) this@StripService.show(false)
                    return true
                }
                return super.dispatchKeyEvent(e)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(0xEE0B0C0E.toInt())
                setStroke(dp(1), 0x24F1ECE3)
                cornerRadii = floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
            }
        }
        root.setOnTouchListener { _, e ->
            if (e.action == android.view.MotionEvent.ACTION_OUTSIDE && open && !sticky) {
                val at = e.downTime
                h.postDelayed({ if (Math.abs(tickerDownAt - at) > 50 && open && !sticky) show(false) }, 80)
            }
            false
        }
        handle = IconView(this, "none").apply {
            zoom = 0.7f
            eq = true
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(120))
            setOnClickListener {
                if (prefs.getBoolean("tgone", false) && tickerOn()) { prefs.edit().putBoolean("tgone", false).apply(); applyTicker() }
                else show(true)
            }
        }
        root.addView(handle)

        narrow = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        hearts.add(btn(narrow, "heart") { like() })
        btn(narrow, "prev") { prev() }
        plays.add(btn(narrow, "play") { playPause() })
        btn(narrow, "next") { next() }
        mics.add(btn(narrow, "mic") { toggleMic() })
        btn(narrow, "widen") { setWide(true) }
        btn(narrow, "close") { show(false) }
        root.addView(narrow)

        wide = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(4), dp(6), dp(4), dp(4)) }
        title = label(15f, Color.WHITE)
        artist = label(12f, 0xFFAAAAAA.toInt()); artist.typeface = face("manrope-medium")
        title.setOnClickListener { sourceMenu() }
        artist.setOnClickListener { sourceMenu() }
        wide.addView(title, LinearLayout.LayoutParams(dp(240), LinearLayout.LayoutParams.WRAP_CONTENT))
        wide.addView(artist, LinearLayout.LayoutParams(dp(240), LinearLayout.LayoutParams.WRAP_CONTENT))
        val row1 = LinearLayout(this)
        shuffles.add(btn(row1, "shuffle") { shuffle() })
        btn(row1, "prev") { prev() }
        plays.add(btn(row1, "play") { playPause() })
        btn(row1, "next") { next() }
        loops.add(btn(row1, "loop") { repeatToggle() })
        wide.addView(row1)
        val row2 = LinearLayout(this)
        hearts.add(btn(row2, "heart") { like() })
        btn(row2, "plus") { playlistMenu() }
        btn(row2, "search") { searchMenu() }
        device = btn(row2, "device") { deviceMenu() }
        bt = btn(row2, "bt") { bluetooth() }
        wide.addView(row2)
        val row3 = LinearLayout(this).apply { gravity = Gravity.CENTER }
        btn(row3, "list") { myPlaylists() }
        mics.add(btn(row3, "mic") { toggleMic() })
        btn(row3, "narrow") { setWide(false) }
        btn(row3, "close") { show(false) }
        wide.addView(row3, LinearLayout.LayoutParams(dp(240), LinearLayout.LayoutParams.WRAP_CONTENT))
        val column = wide
        vol = Slider(this, true, "VOL").apply { onChange = { v, up -> setVolume(v, up) } }
        light = Slider(this, true, "BRT").apply { onChange = { v, up -> setLight(v, up) } }
        seek = Slider(this, false, "").apply { seekColor = seekFg(); onChange = { v, up -> seekTo(v, up) } }
        val middle = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        middle.addView(light, LinearLayout.LayoutParams(dp(32), dp(180)))
        middle.addView(column)
        middle.addView(vol, LinearLayout.LayoutParams(dp(32), dp(180)))
        wide = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        middle.gravity = Gravity.CENTER
        val pager = Pager(this)
        pagerRef = pager
        val tabs = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(6), dp(2), dp(6), dp(2)) }
        val tabViews = listOf("Player", "Strip", "System").map { n -> label(13f, Color.WHITE).apply { text = n } }
        fun markTabs(p: Int) {
            tabViews.forEachIndexed { i, t ->
                t.setTextColor(if (i == p) Accent.hover() else 0xFFA4A19D.toInt())
                t.background = GradientDrawable().apply {
                    setColor(if (i == p) Accent.soft() else Color.TRANSPARENT)
                    cornerRadius = dp(8).toFloat()
                }
            }
        }
        tabViews.forEachIndexed { i, t ->
            t.setOnClickListener { pager.go(i) }
            tabs.addView(t, LinearLayout.LayoutParams(0, dp(30), 1f).apply { leftMargin = dp(3); rightMargin = dp(3) })
        }
        pager.addView(middle, android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.MATCH_PARENT))
        val sv = android.widget.ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        sv.addView(tickerSettings())
        pageScroll = sv
        pager.addView(sv, android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT, dp(300)))
        val kv = android.widget.ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val sysBox = sysPage(0)
        smallDns = dnsRefresh
        kv.addView(sysBox)
        kdeScroll = kv
        setScroll = kv
        pager.addView(kv, android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT, dp(300)))
        pager.onPage = { p -> markTabs(p); dnsRefresh(); settingsSync(); arm() }
        pager.go(0)
        val winW = minOf(dp(360), screenW() - dp(16))
        wide.addView(tabs, LinearLayout.LayoutParams(winW, LinearLayout.LayoutParams.WRAP_CONTENT))
        wide.addView(pager, LinearLayout.LayoutParams(winW, dp(294)))
        wide.addView(seek, LinearLayout.LayoutParams(winW, dp(36)))
        root.addView(wide)

        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
            setPadding(dp(4), dp(6), dp(4), dp(4))
        }
        root.addView(panel)

        lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        wm.addView(root, lp)
        buildTicker()
        SnapService.onLine = { reSnap() }
        show(false)
        tick()
        val app = applicationContext
        bg({ Spotify.playlists(app, false); Spotify.playlists(app, true) }) {}
        if (on()) startListen()
    }

    private var noteKey = ""
    private var noteTitle = "Spotify"
    private var noteArtist = ""
    private var notePlaying = false
    private var noteShuf = false
    private var noteMode = "off"
    private var noteLiked = false

    private fun noteIntent(act: String): android.app.PendingIntent = android.app.PendingIntent.getService(
        this, act.hashCode(),
        Intent(this, StripService::class.java).setAction("com.versucher.melowright.NOTE_" + act).putExtra("act", act),
        android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)

    private fun night() = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
        android.content.res.Configuration.UI_MODE_NIGHT_YES

    private fun put(rv: android.widget.RemoteViews, id: Int, t: String, act: String, color: Int) {
        rv.setTextViewText(id, t)
        rv.setTextColor(id, color)
        rv.setOnClickPendingIntent(id, noteIntent(act))
    }

    private fun glyph(kind: String, color: Int): android.graphics.Bitmap {
        val sz = dp(48)
        val v = IconView(this, kind)
        v.tint(color)
        val spec = View.MeasureSpec.makeMeasureSpec(sz, View.MeasureSpec.EXACTLY)
        v.measure(spec, spec)
        v.layout(0, 0, sz, sz)
        val bmp = android.graphics.Bitmap.createBitmap(sz, sz, android.graphics.Bitmap.Config.ARGB_8888)
        v.draw(android.graphics.Canvas(bmp))
        return bmp
    }

    private fun img(rv: android.widget.RemoteViews, id: Int, kind: String, act: String, color: Int) {
        rv.setImageViewBitmap(id, glyph(kind, color))
        rv.setOnClickPendingIntent(id, noteIntent(act))
    }

    private fun volFrac(): Float {
        if (remoteId == null) {
            val am = getSystemService(android.media.AudioManager::class.java)
            val s = android.media.AudioManager.STREAM_MUSIC
            return am.getStreamVolume(s).toFloat() / am.getStreamMaxVolume(s)
        }
        val v = rs?.volume ?: 0
        return if (v < 0) 0f else v / 100f
    }

    private fun lightFrac(): Float {
        val b = android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, 128)
        return Math.sqrt(b.toDouble() / maxLight()).toFloat().coerceIn(0f, 1f)
    }

    private val session: android.media.session.MediaSession by lazy {
        android.media.session.MediaSession(this, "melowright").apply {
            setCallback(object : android.media.session.MediaSession.Callback() {
                override fun onPlay() { if (fromCard("onPlay")) cardToggle() }
                override fun onPause() { fromCard("onPause") /* yok sayilir */ }
                override fun onSkipToNext() { lg("TANI card onSkipToNext"); noteAct("next") }
                override fun onSkipToPrevious() { lg("TANI card onSkipToPrevious"); noteAct("prev") }
                override fun onSeekTo(pos: Long) {
                    lg("TANI card seek " + pos)
                    val (x, y) = progress()
                    val d = maxOf(x, y)
                    if (d <= 0) return
                    seekTo((pos.toFloat() / d).coerceIn(0f, 1f), true)
                    h.postDelayed({ refresh() }, 800)
                }
                override fun onCustomAction(action: String, extras: android.os.Bundle?) { if (action == "playpause") cardToggle() else noteAct(action) }
            }, h)
            setPlaybackToRemote(object : android.media.VolumeProvider(VOLUME_CONTROL_ABSOLUTE, 15, Math.round(volFrac() * 15)) {
                override fun onSetVolumeTo(volume: Int) {
                    currentVolume = volume.coerceIn(0, 15)
                    setVolume(currentVolume / 15f, true)
                }
                override fun onAdjustVolume(direction: Int) {
                    if (direction == 0) return
                    currentVolume = (Math.round(volFrac() * 15) + Integer.signum(direction)).coerceIn(0, 15)
                    setVolume(currentVolume / 15f, true)
                }
            })
            isActive = false 
        }
    }

    private fun fromCard(what: String): Boolean {
        val p = if (Build.VERSION.SDK_INT >= 28) session.currentControllerInfo.packageName else "com.android.systemui"
        lg("TANI card " + what + " from " + p)
        return p == "com.android.systemui"
    }

    private var cardPlayAt = 0L

    private fun cardPlay() {
        cardPlayAt = SystemClock.elapsedRealtime()
        val c = if (remoteId == null) ctl() else null
        if (c != null) c.transportControls.play() else if (!notePlaying) noteAct("play")
        h.postDelayed({ refresh() }, 600)
    }

    private var tgAt = 0L

    private fun cardToggle() {
        val now = SystemClock.elapsedRealtime()
        if (now - tgAt < 800) return
        tgAt = now
        val c = if (remoteId == null) ctl() else null
        if (c != null) {
            if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause() else c.transportControls.play()
        } else noteAct("play")
        h.postDelayed({ refresh() }, 600)
    }

    private fun ind(): String = if (notePlaying) "\u25B6 " else "\u23F8 "

    private var toggleAt = 0L

    private fun cardPause() {
        val now = SystemClock.elapsedRealtime()
        val c = if (remoteId == null) ctl() else null
        val st = c?.playbackState
        val age = if (st != null) now - st.lastPositionUpdateTime else -1L
        lg("TANI pause: state=" + st?.state + " age=" + age + " toggle=" + (now - toggleAt))
        if (now - toggleAt < 2000 || now - cardPlayAt < 2000) return
        if (c != null) {
            if (st?.state != PlaybackState.STATE_PLAYING || age < 2000) return
            c.transportControls.pause()
        } else if (notePlaying) noteAct("play")
        h.postDelayed({ refresh() }, 600)
    }

    private fun sessionSync() {
        val (x, y) = progress()
        val pos = minOf(x, y)
        val dur = maxOf(x, y)
        sentPos = pos; sentDur = dur; sentAt = SystemClock.elapsedRealtime(); sentPlaying = notePlaying
        val md = android.media.MediaMetadata.Builder()
            .putString(android.media.MediaMetadata.METADATA_KEY_TITLE, noteTitle)
            .putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, ind() + noteArtist)
            .putLong(android.media.MediaMetadata.METADATA_KEY_DURATION, dur)
        art?.let { md.putBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART, it) }
        session.setMetadata(md.build())
        val shufIcon = if (Spotify.smartOn) R.drawable.m_shuf_smart else if (noteShuf) R.drawable.m_shuf_on else R.drawable.m_shuf
        val ppIcon = if (notePlaying) R.drawable.m_pause else R.drawable.m_play
        val loopIcon = if (noteMode == "track") R.drawable.m_loop_one else if (noteMode == "off") R.drawable.m_loop else R.drawable.m_loop_on
        session.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or 
                PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO)
            .addCustomAction(PlaybackState.CustomAction.Builder("shuffle", "Shuffle", shufIcon).build())
            .addCustomAction(PlaybackState.CustomAction.Builder("loop", "Loop", loopIcon).build())
            .setState(PlaybackState.STATE_PAUSED, pos, 0f)
            .build())
    }

    private var sentPos = 0L
    private var sentDur = 0L
    private var sentAt = 0L
    private var sentPlaying = false

    private fun posSync() {
        val (x, y) = progress()
        val expected = sentPos + if (sentPlaying) SystemClock.elapsedRealtime() - sentAt else 0L
        if (maxOf(x, y) != sentDur || sentPlaying != notePlaying || Math.abs(minOf(x, y) - expected) > 2000 || (notePlaying && SystemClock.elapsedRealtime() - sentAt > 1500)) sessionSync()
    }

    private var art: android.graphics.Bitmap? = null
    private var artGen = 0
    private var artSong = ""
    private var artLoaded = false

    private fun setArt(b: android.graphics.Bitmap) {
        art = b; artGen++
        try {
            java.io.File(filesDir, "art.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        } catch (e: Exception) { lg("art: " + e) }
    }

    private fun artSync(song: String) {
        if (!artLoaded) {
            artLoaded = true
            art = android.graphics.BitmapFactory.decodeFile(java.io.File(filesDir, "art.png").path)
        }
        if (remoteId == null) {
            val md = ctl()?.metadata ?: return
            val b = md.getBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: md.getBitmap(android.media.MediaMetadata.METADATA_KEY_ART) ?: return
            if (art?.sameAs(b) != true) setArt(b)
        } else if (song != artSong) {
            artSong = song
            val app = applicationContext
            bg({ Spotify.cover(app) }) { b -> if (b != null) { setArt(b); noteKey = ""; refresh() } }
        }
    }

    private fun buildNote(): Notification {
        sessionSync()
        session.isActive = true
        val n = Notification.Builder(this, "g2")
            .setSmallIcon(if (notePlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
            .setContentTitle(noteTitle).setContentText(ind() + noteArtist)
            .setLargeIcon(art)
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true).setShowWhen(false).setOnlyAlertOnce(true)
            .setDeleteIntent(noteIntent("renote"))
            .build()
        n.flags = n.flags or Notification.FLAG_NO_CLEAR or Notification.FLAG_ONGOING_EVENT
        return n
    }

    private fun buildExtra(): Notification {
        val dark = night()
        val fg = if (dark) 0xFFFFFFFF.toInt() else 0xFF202020.toInt()
        val sub = if (dark) 0xFFB5B5B5.toInt() else 0xFF5F5F5F.toInt()
        val off = if (dark) 0xFF8A8A8A.toInt() else 0xFF8F8F8F.toInt()
        val green = 0xFF1DB954.toInt()
        val small = android.widget.RemoteViews(packageName, R.layout.note_extra_small)
        val big = android.widget.RemoteViews(packageName, R.layout.note_extra_big)
        for (rv in listOf(small, big)) {
            img(rv, R.id.n_heart, if (noteLiked) "heartFull" else "heart", "like", if (noteLiked) 0xFFFF4D5A.toInt() else off)
            img(rv, R.id.n_mic, "mic", "mic", if (on()) green else off)
            img(rv, R.id.n_bt, "bt", "bt", if (btOn()) 0xFF2D8CFF.toInt() else off)
        }
        put(big, R.id.n_vm, "\u2212", "vm", fg)
        put(big, R.id.n_vp, "+", "vp", fg)
        big.setTextViewText(R.id.n_vl, "Volume " + Math.round(volFrac() * 100) + "%")
        big.setTextColor(R.id.n_vl, sub)
        put(big, R.id.n_bm, "\u2212", "bm", fg)
        put(big, R.id.n_bp, "+", "bp", fg)
        big.setTextViewText(R.id.n_bl, "Brightness " + Math.round(lightFrac() * 100) + "%")
        big.setTextColor(R.id.n_bl, sub)
        val n = Notification.Builder(this, "g2")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setStyle(Notification.DecoratedCustomViewStyle())
            .setCustomContentView(small).setCustomBigContentView(big)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setOngoing(true).setShowWhen(false).setOnlyAlertOnce(true)
            .setDeleteIntent(noteIntent("renote"))
            .build()
        n.flags = n.flags or Notification.FLAG_NO_CLEAR or Notification.FLAG_ONGOING_EVENT
        return n
    }

    private fun notePush() {
        try { getSystemService(NotificationManager::class.java).let { it.notify(1, buildNote()); it.cancel(2) } }
        catch (e: Exception) { lg("note: " + e) }
    }

    private fun noteSync(t: String, a: String, p: Boolean, s: Boolean, m: String, l: Boolean) {
        var st = t; var sa = a
        if (t == "Spotify" && a.isEmpty()) {
            st = prefs.getString("lastT", "Spotify") ?: "Spotify"
            sa = prefs.getString("lastA", "") ?: ""
        }
        artSync("$st|$sa")
        val key = "$artGen|$st|$sa|$p|$s|$m|$l|${Spotify.smartOn}|${on()}|${btOn()}|${Math.round(volFrac() * 100)}|${Math.round(lightFrac() * 100)}"
        val wk = "$key|${permille() / 5}|${menuSp(prefs)}|${Spotify.smartOn}"
        noteTitle = st; noteArtist = sa; notePlaying = p; noteShuf = s; noteMode = m; noteLiked = l
        if (key != noteKey) {
            noteKey = key
            if (st != "Spotify") prefs.edit().putString("lastT", st).putString("lastA", sa).apply()
            notePush()
        }
        if (wk != wKey) { wKey = wk; wPush() }
        posSync()
    }

    private var wKey = ""

    private fun permille(): Int {
        val (x, y) = progress()
        val d = maxOf(x, y)
        return if (d > 0) (minOf(x, y) * 1000 / d).toInt() else 0
    }

    private fun wPush() {
        try {
            val rv = android.widget.RemoteViews(packageName, R.layout.widget)
            val cream = 0xFFF1ECE3.toInt()
            val soft = 0xFFA4A19D.toInt()
            val green = 0xFF1DB954.toInt()
            rv.setTextViewText(R.id.w_title, noteTitle)
            rv.setTextViewText(R.id.w_artist, noteArtist)
            for (id in listOf(R.id.w_title, R.id.w_artist, R.id.w_t0, R.id.w_t1, R.id.w_t2, R.id.w_t3))
                rv.setTextViewTextSize(id, android.util.TypedValue.COMPLEX_UNIT_SP, menuSp(prefs))
            img(rv, R.id.w_shuf, if (Spotify.smartOn) "smartShuffle" else "shuffle", "shuffle",
                if (Spotify.smartOn) Accent.hover() else if (noteShuf) green else soft)
            img(rv, R.id.w_prev, "prev", "prev", cream)
            img(rv, R.id.w_play, if (notePlaying) "pause" else "play", "play", cream)
            img(rv, R.id.w_next, "next", "next", cream)
            img(rv, R.id.w_loop, if (noteMode == "track") "loopOne" else "loop", "loop", if (noteMode == "off") soft else green)
            img(rv, R.id.w_heart, if (noteLiked) "heartFull" else "heart", "like", if (noteLiked) 0xFFFF4D5A.toInt() else soft)
            img(rv, R.id.w_add, "plus", "w_add", cream)
            img(rv, R.id.w_search, "search", "w_search", cream)
            img(rv, R.id.w_dev, "device", "w_dev", if (remoteId != null) green else cream)
            img(rv, R.id.w_bt, "bt", "bt", if (btOn()) 0xFF2D8CFF.toInt() else soft)
            img(rv, R.id.w_list, "list", "w_list", cream)
            img(rv, R.id.w_mic, "mic", "mic", if (on()) green else soft)
            put(rv, R.id.w_bp, "+", "bp", cream)
            put(rv, R.id.w_bm, "\u2212", "bm", cream)
            put(rv, R.id.w_vp, "+", "vp", cream)
            put(rv, R.id.w_vm, "\u2212", "vm", cream)
            rv.setTextViewText(R.id.w_bl, "BRT\n" + Math.round(lightFrac() * 100))
            rv.setTextViewText(R.id.w_vl, "VOL\n" + Math.round(volFrac() * 100))
            put(rv, R.id.w_t0, "General", "tab0", Accent.hover())
            put(rv, R.id.w_t1, "Strip", "tab1", soft)
            put(rv, R.id.w_t2, "kde", "tab2", soft)
            put(rv, R.id.w_t3, "Settings", "tab3", soft)
            rv.setProgressBar(R.id.w_prog, 1000, permille(), false)
            android.appwidget.AppWidgetManager.getInstance(this)
                .updateAppWidget(ComponentName(this, Widget::class.java), rv)
        } catch (e: Exception) { lg("widget: " + e) }
    }

    private fun refont(v: View) {
        if (v is android.view.ViewGroup) { for (i in 0 until v.childCount) refont(v.getChildAt(i)) }
        else if (v is TextView) {
            val r = roles[v]
            val oldBold = v.typeface == face("manrope-bold")
            if (r == 10) v.typeface = hdFace() else if (r != null) v.typeface = uiFace(r)
            if (!(::tickText.isInitialized && v === tickText) && (v === artist || r == 2 || oldBold)) {
                val s = v.text.toString()
                if (s != "\u203A" && s != "\u2212" && s != "+") v.textSize = menuSp(prefs)
            }
        }
    }

    private fun menuFaceBox(title: String = "Menu font", key: String = "mface", def: String = "manrope", twins: ArrayList<() -> Unit>? = null): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(8))
            background = GradientDrawable().apply { setColor(0xFF1A1D22.toInt()); cornerRadius = dp(14).toFloat(); setStroke(dp(1), 0x24F1ECE3) }
        }
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(6), dp(4), dp(4)) }
        val name = TextView(this).apply {
            text = title; textSize = menuSp(prefs); setTextColor(Color.WHITE); asMenu(2)
        }
        val value = TextView(this).apply {
            textSize = menuSp(prefs); setTextColor(Accent.hover()); gravity = Gravity.END
            setSingleLine(true); ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val chev = TextView(this).apply { text = "▾"; textSize = 16f; setTextColor(0xFFA4A19D.toInt()); gravity = Gravity.END }
        head.addView(name, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(value, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(chev, LinearLayout.LayoutParams(dp(24), LinearLayout.LayoutParams.WRAP_CONTENT))
        box.addView(head, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38)))
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        head.setOnClickListener {
            val closed = body.visibility == View.GONE
            body.visibility = if (closed) View.VISIBLE else View.GONE
            chev.text = if (closed) "▴" else "▾"
        }
        body.addView(TextView(this).apply {
            text = "Add font file\u2026"; textSize = menuSp(prefs); setTextColor(Accent.hover()); gravity = Gravity.CENTER; asMenu(1)
            setPadding(dp(8), dp(9), dp(8), dp(9))
            setOnClickListener { startActivity(Intent(this@StripService, FontPick::class.java).putExtra("key", key).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        })
        val names = listOf("manrope" to "Manrope", "literata" to "Literata", "headland" to "Headland One", "dmmono" to "DM Mono", "manufacturing" to "Manufacturing Consent") + (java.io.File(filesDir, "fonts").listFiles() ?: emptyArray()).sortedBy { it.name }.map { "file:" + it.name to it.nameWithoutExtension }
        val views = names.map { n ->
            TextView(this).apply {
                text = n.second; textSize = menuSp(prefs); gravity = Gravity.CENTER
                typeface = faceOr(n.first + "-medium") ?: faceOr(n.first + "-regular") ?: face("manrope-medium")
                setPadding(dp(8), dp(9), dp(8), dp(9))
            }
        }
        fun mark() {
            val cur = prefs.getString(key, def).let { c -> if (names.any { it.first == c }) c else if (names.any { it.first == def }) def else "manrope" } ?: def
            val sel = names.indexOfFirst { it.first == cur }
            if (sel >= 0) { value.text = names[sel].second; value.typeface = views[sel].typeface }
            names.forEachIndexed { i, n ->
                val on = cur == n.first
                views[i].setTextColor(if (on) Accent.hover() else 0xFFA4A19D.toInt())
                views[i].background = GradientDrawable().apply {
                    setColor(if (on) Accent.soft() else Color.TRANSPARENT); cornerRadius = dp(10).toFloat()
                    if (on) setStroke(dp(1), Accent.edge())
                }
            }
        }
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var rowV: LinearLayout? = null
        views.forEachIndexed { i, v ->
            v.setOnClickListener { prefs.edit().putString(key, names[i].first).apply(); mark(); fontsChanged(); twins?.forEach { it() } }
            if (i % 2 == 0) {
                val r = LinearLayout(this)
                grid.addView(r, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { if (i > 0) topMargin = dp(6) })
                rowV = r
            }
            rowV!!.addView(v, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { if (i % 2 == 1) leftMargin = dp(8) })
        }
        if (views.size % 2 == 1) rowV!!.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { leftMargin = dp(8) })
        mark()
        twins?.add { mark() }
        body.addView(grid, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        box.addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        return box
    }

    private fun menuFontBox(step: (String, () -> Int, (Int) -> Unit, Int, Int, Int) -> LinearLayout, twins: ArrayList<() -> Unit>): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(8), dp(8), dp(8)) }
        fun txt(t: String) = TextView(this).apply {
            text = t; asMenu(2); textSize = menuSp(prefs)
            setTextColor(0xFFF1ECE3.toInt()); gravity = Gravity.CENTER_VERTICAL
        }
        val sw = object : View(this@StripService) {
            val pt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(c: android.graphics.Canvas) {
                val same = prefs.getBoolean("msame", true)
                val w = width.toFloat(); val hg = height.toFloat()
                pt.color = if (same) Accent.color else 0xFF23272F.toInt()
                c.drawRoundRect(0f, 0f, w, hg, hg / 2, hg / 2, pt)
                pt.color = if (same) 0xFFFFFFFF.toInt() else 0x99F1ECE3.toInt()
                c.drawCircle(if (same) w - hg / 2 else hg / 2, hg / 2, hg / 2 - dp(3), pt)
            }
        }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(txt("Menu font size: same as strip"), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(sw, LinearLayout.LayoutParams(dp(38), dp(20)))
        val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var redo: () -> Unit = {}
        fun fill() {
            row.removeAllViews()
            row.addView(step("Menu font size", { menuSp(prefs).toInt() },
                { v -> prefs.edit().putInt("mfont", v).apply(); redo() }, 9, 22, 1),
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34)))
        }
        fun mark() {
            row.visibility = if (prefs.getBoolean("msame", true)) View.GONE else View.VISIBLE
            sw.invalidate()
        }
        fun apply() { mark(); twins.toList().forEach { it() }; refont(root); wKey = ""; refresh() }
        twins.add { mark() }
        redo = { apply() }
        fill()
        top.setOnClickListener { prefs.edit().putBoolean("msame", !prefs.getBoolean("msame", true)).apply(); apply() }
        box.addView(top, LinearLayout.LayoutParams(dp(280), dp(40)))
        box.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        mark()
        return box
    }

    private fun noteAct(a: String) {
        lg("TANI noteAct " + a)
        when (a) {
            "like" -> like()
            "prev" -> prev()
            "play" -> playPause()
            "next" -> next()
            "shuffle" -> shuffle()
            "loop" -> repeatToggle()
            "mic" -> toggleMic()
            "bt" -> bluetooth()
            "vm" -> setVolume((volFrac() - 0.1f).coerceIn(0f, 1f), true)
            "vp" -> setVolume((volFrac() + 0.1f).coerceIn(0f, 1f), true)
            "bm" -> setLight((lightFrac() - 0.1f).coerceIn(0.03f, 1f), true)
            "bp" -> setLight((lightFrac() + 0.1f).coerceIn(0.03f, 1f), true)
            "renote" -> { noteKey = ""; wKey = ""; notePush() }
            "w_add" -> { setWide(true); playlistMenu() }
            "w_search" -> { setWide(true); searchMenu() }
            "w_list" -> { setWide(true); myPlaylists() }
            "w_dev" -> { setWide(true); deviceMenu() }
            "tab0", "tab1", "tab2", "tab3" -> { setWide(true); pagerRef?.go(a.last() - '0') }
        }
        h.postDelayed({ refresh() }, 600)
    }

    // ---- Lyrics ----
    private val lyrLoop: Runnable = object : Runnable {
        var n = 0
        override fun run() {
            try { lyrStep(n++) } catch (e: Exception) { android.util.Log.e("SStrip", "lyr: $e") }
            h.postDelayed(this, 150)
        }
    }

    private fun lyrN() = prefs.getInt("tlyrn", 1).coerceIn(1, 3)
    private fun lyrFont() = prefs.getInt("tlyrfont", fontSize()).coerceIn(9, 24)
    private fun lyrBg() = if (prefs.contains("tlyrbg")) prefs.getInt("tlyrbg", 0) else tickColor()
    private fun lyrFg() = if (prefs.contains("tlyrfg")) prefs.getInt("tlyrfg", Color.WHITE) else tickFg()
    private fun rowOrder(): List<String> {
        val all = listOf("lyr", "title", "btn", "bar")
        val l = (prefs.getString("torder", null) ?: "").split(",").filter { it in all }.distinct()
        return l + all.filter { it !in l }
    }

    // -1: lyrics above the strip, 0: inside it (also when last, so it never jumps to the top).
    private fun lyrSlot(): Int {
        val one = prefs.getInt("trows", 2) == 1
        val s = rowOrder().filter {
            when (it) {
                "title" -> !one && tickTextOn()
                "bar" -> prefs.getBoolean("tprog", false)
                else -> true
            }
        }
        val i = s.indexOf("lyr")
        return if (i == 0) -1 else 0
    }

    // Top and bottom of the strip including a lyrics box outside it.
    private fun lyrSpan(top: Int, bot: Int): Pair<Int, Int> {
        if (!prefs.getBoolean("tlyr", false)) return Pair(top, bot)
        val slot = lyrSlot()
        if (slot == 0) return Pair(top, bot)
        val lh = lyrHeight()
        val above = if (slot < 0) top - lh >= 0 else bot + lh > screenH()
        return if (above) Pair(top - lh, bot) else Pair(top, bot + lh)
    }

    private fun lyrHeight(): Int {
        val need = dp(Math.round(lyrN() * lyrFont() * 1.5f) + 10)
        return maxOf(dp(prefs.getInt("tlyrh", 30)), need)
    }

    private fun lyrStatusText() = when (lyrState) {
        "search" -> "Searching"
        "found" -> "Found"
        "none" -> "Not found"
        "net" -> "No internet"
        else -> "Off"
    }

    private fun lyrSetState(s: String) {
        lyrState = s
        lyrStatusTv?.text = "Status: " + lyrStatusText()
    }

    private fun lyrChanged() {
        lyrKey = ""
        lyrData = null
        if (!prefs.getBoolean("tlyr", false)) lyrSetState("off")
        if (::ticker.isInitialized) layoutTicker()
        settingsSync()
    }

    private fun lyrEnsure() {
        if (lyrAdded) return
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(2), dp(12), dp(2))
        }
        llp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT)
        llp.gravity = Gravity.TOP or Gravity.LEFT
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            llp.fitInsetsTypes = 0
            llp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        box.visibility = View.GONE
        lyrBox = box
        lyrAdded = true
        lyrLayout()
        wm.addView(box, llp)
    }

    private fun lyrLayout() {
        lyrGap?.let { g ->
            val p = g.layoutParams
            if (p != null && p.height != lyrHeight()) { p.height = lyrHeight(); g.layoutParams = p }
        }
        val box = lyrBox ?: return
        box.removeAllViews()
        lyrRows.clear()
        val f = lyrFont()
        val fg = lyrFg()
        box.background = GradientDrawable().apply {
            setColor(lyrBg())
            cornerRadius = dp(prefs.getInt("tlyrradius", prefs.getInt("tradius", 15))).toFloat()
        }
        for (k in 0 until lyrN()) {
            val tv = TextView(this).apply {
                setTextColor(fg)
                textSize = if (k == 0) f.toFloat() else f * 0.85f
                alpha = if (k == 0) 1f else 0.5f
                setSingleLine(true)
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                includeFontPadding = false
                typeface = lyrFace()
            }
            box.addView(tv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            lyrRows.add(tv)
        }
        lyrEq = EqBars(this, fg) { ctl()?.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING }
            .also { it.visibility = View.GONE; box.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT)) }
        lyrIdx = -2
        lyrFollow()
    }

    private fun lyrFollow() {
        val box = lyrBox ?: return
        if (!::llp.isInitialized || !::ticker.isInitialized) return
        val tw = ticker.width
        val th = ticker.height
        if (tw <= 0 || th <= 0) return
        val loc = IntArray(2)
        ticker.getLocationOnScreen(loc)
        val lh = lyrHeight()
        var x = loc[0]
        var w = tw
        val span = lyrSpan(loc[1], loc[1] + th)
        var y = if (span.first < loc[1]) span.first else loc[1] + th
        val g = lyrGap
        if (g != null && g.width > 0) {
            val at = IntArray(2)
            g.getLocationOnScreen(at)
            x = at[0]; y = at[1]; w = g.width
        }
        if (llp.x != x || llp.y != y || llp.width != w || llp.height != lh) {
            llp.x = x; llp.y = y; llp.width = w; llp.height = lh
            try { wm.updateViewLayout(box, llp) } catch (e: Exception) {}
        }
    }

    private fun lyrBars(on: Boolean) {
        lyrRows.forEach { it.visibility = if (on) View.GONE else View.VISIBLE }
        lyrEq?.visibility = if (on) View.VISIBLE else View.GONE
    }

    private fun lyrFill(anim: Boolean) {
        val d = lyrData ?: return
        val line = d.lines.getOrNull(lyrIdx)
        lyrBars(lyrIdx < 0 || line == "" || line == "♪")
        for ((k, tv) in lyrRows.withIndex()) {
            val j = lyrIdx + k
            val s = if (j < 0) (if (k == 0) "♪" else "")
                else if (j < d.lines.size) d.lines[j].ifEmpty { "♪" } else ""
            tv.text = s
            if (anim) {
                tv.translationY = dp(10).toFloat()
                tv.animate().translationY(0f).setDuration(200).start()
            }
        }
    }

    private fun lyrShow(v: Boolean) {
        if (v) lyrEnsure()
        val box = lyrBox ?: return
        val want = if (v) View.VISIBLE else View.GONE
        if (box.visibility != want) {
            box.visibility = want
            if (v) lyrFollow()
        }
    }

    private fun lyrCheckSong() {
        val md = ctl()?.metadata
        val t = md?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE) ?: ""
        val a = md?.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST) ?: ""
        val d = md?.getLong(android.media.MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        if (t.isEmpty()) {
            lyrKey = ""; lyrData = null
            if (lyrState != "none") lyrSetState("none")
            return
        }
        val key = t + "|" + a + "|" + (d / 1000)
        if (key == lyrKey) return
        lyrKey = key
        lyrData = null
        lyrIdx = -2
        lyrSetState("search")
        Thread {
            val r = Lyrics.load(this@StripService, t, a, d)
            h.post {
                if (lyrKey == key) {
                    lyrData = r.data
                    lyrIdx = -2
                    lyrSetState(r.state)
                    if (r.state == "net") {
                        h.postDelayed({ if (lyrKey == key && lyrState == "net") { lyrKey = "" } }, 20000)
                    }
                }
            }
        }.start()
    }

    private var idleSince = 0L

    private fun lyrIdle(msg: String) {
        lyrEq?.visibility = View.GONE
        lyrRows.forEachIndexed { k, tv ->
            val v = if (k == 0) View.VISIBLE else View.GONE
            if (tv.visibility != v) tv.visibility = v
        }
        val first = lyrRows.firstOrNull() ?: return
        if (first.text.toString() != msg) first.text = msg
        lyrIdx = -2
    }

    private fun lyrStep(n: Int) {
        val on = prefs.getBoolean("tlyr", false) && ::ticker.isInitialized && tickerOn() &&
            ticker.visibility == View.VISIBLE && remoteId == null
        if (!on) {
            if (lyrState != "off") { lyrKey = ""; lyrData = null; lyrSetState("off") }
            lyrShow(false)
            return
        }
        if (lyrState == "off" || n % 4 == 0) lyrCheckSong()
        val idle = prefs.getString("tidle", "")?.trim() ?: ""
        val clock = SystemClock.elapsedRealtime()
        if (ctl()?.playbackState?.state == PlaybackState.STATE_PLAYING) idleSince = 0L
        else if (idleSince == 0L) idleSince = clock
        if (idle.isNotEmpty() && idleSince != 0L && clock - idleSince >= prefs.getInt("tidlemin", 2) * 60000L) {
            lyrShow(true)
            lyrIdle(idle)
            lyrFollow()
            return
        }
        val d = lyrData
        if (d == null || d.times.isEmpty()) {
            val none = lyrState == "none" && lyrKey.isNotEmpty()
            lyrShow(none)
            if (none) { lyrBars(true); lyrFollow() }
            return
        }
        lyrShow(true)
        val pos = progress().first
        var i = java.util.Arrays.binarySearch(d.times, pos)
        if (i < 0) i = -i - 2
        if (i != lyrIdx) { lyrIdx = i; lyrFill(true) }
        lyrFollow()
    }

    override fun onDestroy() {
        session.release(); getSystemService(NotificationManager::class.java).cancel(2)
        if (!quitting) Restarter.schedule(this, 1000L)
        h.removeCallbacksAndMessages(null)
        SnapService.onLine = {}
        speech?.let { it.cancel(); it.shutdown() }
        speech = null
        sr?.destroy(); sr = null
        try { wm.removeView(root) } catch (e: Exception) {}
        inst = null
        try { wm.removeView(ticker) } catch (e: Exception) {}
        h.removeCallbacks(resLoop)
        lyrBox?.let { try { wm.removeView(it) } catch (e: Exception) {} }
        super.onDestroy()
        if (quitting) android.os.Process.killProcess(android.os.Process.myPid())
    }
}
