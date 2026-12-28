package com.versucher.melowright

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

object Starter {
    @Volatile private var busy = false

    fun ensure(c: Context) {
        val app = c.applicationContext
        val p = app.getSharedPreferences("p", 0)
        thread {
            for (n in 1..8) {
                if (!p.getBoolean("reson", false)) break
                try { Socket("127.0.0.1", 47811).close(); Reserve.send(p) {}; break }
                catch (e: Exception) { }
                start(app) { m -> android.util.Log.i("SStrip", "starter $n: $m") }
                Thread.sleep(30000)
            }
        }
    }

    private fun connect(c: Context, a: Adb) {
        val nsd = c.getSystemService(NsdManager::class.java)
        val found = LinkedBlockingQueue<NsdServiceInfo>()
        val l = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(i: NsdServiceInfo) { found.add(i) }
            override fun onServiceLost(i: NsdServiceInfo) {}
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, e: Int) {}
            override fun onStopDiscoveryFailed(t: String, e: Int) {}
        }
        nsd.discoverServices("_adb-tls-connect._tcp", NsdManager.PROTOCOL_DNS_SD, l)
        var last = "no mDNS service"
        try {
            val end = System.currentTimeMillis() + 15000
            while (true) {
                val info = found.poll(end - System.currentTimeMillis(), TimeUnit.MILLISECONDS) ?: break
                val q = LinkedBlockingQueue<Int>()
                nsd.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(i: NsdServiceInfo, e: Int) { q.add(0) }
                    override fun onServiceResolved(i: NsdServiceInfo) { q.add(i.port) }
                })
                val port = q.poll(3, TimeUnit.SECONDS) ?: 0
                if (port == 0) { last = "resolve failed"; continue }
                try {
                    if (a.connect("127.0.0.1", port)) return
                    last = "port $port refused"
                } catch (e: Exception) { last = "port $port: $e" }
            }
        } finally { nsd.stopServiceDiscovery(l) }
        throw Exception(last)
    }

    fun start(c: Context, done: (String) -> Unit) {
        if (busy) { done("Busy"); return }
        busy = true
        thread {
            val cr = c.contentResolver
            var opened = false
            val msg = try {
                opened = Settings.Global.getInt(cr, "adb_wifi_enabled", 0) == 0
                Settings.Global.putInt(cr, "adb_wifi_enabled", 0)
                Thread.sleep(1000)
                Settings.Global.putInt(cr, "adb_wifi_enabled", 1)
                Thread.sleep(3000)
                val a = Adb.get(c)
                try { a.disconnect() } catch (e: Exception) { }
                connect(c, a)
                try { Socket("127.0.0.1", 47811).use { it.getOutputStream().write("QUIT\n".toByteArray()) } } catch (e: Exception) { }
                Thread.sleep(700)
                val s = a.openStream("shell:CLASSPATH='${c.applicationInfo.sourceDir}' setsid nohup app_process / com.versucher.melowright.AreaDaemon >/data/local/tmp/area.log 2>&1 & sleep 2")
                try { s.openInputStream().readBytes() } catch (e: Exception) { }
                Socket("127.0.0.1", 47811).close()
                try { a.disconnect() } catch (e: Exception) { }
                "Started"
            } catch (e: Throwable) { "Failed: $e adb_wifi=" + Settings.Global.getInt(cr, "adb_wifi_enabled", -1) }
            if (opened) try { Settings.Global.putInt(cr, "adb_wifi_enabled", 0) } catch (e: Exception) { }
            busy = false
            Handler(Looper.getMainLooper()).post { done(msg) }
        }
    }
}
