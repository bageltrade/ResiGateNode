package com.resigate.node

import android.content.Context
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicLong

/**
 * The exit node's brain: config, stats, event log, server + beacon lifecycle.
 * This device's own internet connection IS the exit — a real residential IP
 * that belongs to the owner.
 */
object NodeCore {

    @Volatile
    var running = false
        private set

    var httpServer: NodeHttpServer? = null
    var socksServer: NodeSocksServer? = null
    var beacon: Beacon? = null

    val connections = AtomicLong(0)
    val active = AtomicLong(0)
    val bytesUp = AtomicLong(0)
    val bytesDown = AtomicLong(0)

    @Volatile
    var startedAt: Long = 0

    @Volatile
    var lastClient: String = "—"

    private val logLock = Any()
    private val logs = ArrayDeque<String>()

    fun log(msg: String) {
        synchronized(logLock) {
            val t = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)
                .format(java.util.Date())
            logs.addLast("$t  $msg")
            while (logs.size > 200) logs.removeFirst()
        }
    }

    fun logText(): String = synchronized(logLock) { logs.joinToString("\n") }
    fun clearLog() = synchronized(logLock) { logs.clear() }

    // ---------- config ----------

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("resigate_node", Context.MODE_PRIVATE)

    private const val CHARS = "abcdefghjkmnpqrstuvwxyz23456789"

    private fun randomString(n: Int): String {
        val rnd = SecureRandom()
        val sb = StringBuilder()
        repeat(n) { sb.append(CHARS[rnd.nextInt(CHARS.length)]) }
        return sb.toString()
    }

    fun name(ctx: Context): String {
        var v = sp(ctx).getString("name", "") ?: ""
        if (v.isBlank()) {
            v = "Node-" + randomString(4)
            sp(ctx).edit().putString("name", v).apply()
        }
        return v
    }

    fun setName(ctx: Context, v: String) = sp(ctx).edit().putString("name", v.trim()).apply()

    fun user(ctx: Context): String {
        var v = sp(ctx).getString("user", "") ?: ""
        if (v.isBlank()) {
            v = "rg" + randomString(4)
            sp(ctx).edit().putString("user", v).apply()
        }
        return v
    }

    fun setUser(ctx: Context, v: String) = sp(ctx).edit().putString("user", v.trim()).apply()

    fun pass(ctx: Context): String {
        var v = sp(ctx).getString("pass", "") ?: ""
        if (v.isBlank()) {
            v = randomString(10)
            sp(ctx).edit().putString("pass", v).apply()
        }
        return v
    }

    fun setPass(ctx: Context, v: String) = sp(ctx).edit().putString("pass", v.trim()).apply()

    fun httpPort(ctx: Context): Int = sp(ctx).getInt("http_port", 9000)
    fun setHttpPort(ctx: Context, v: Int) = sp(ctx).edit().putInt("http_port", v).apply()

    fun socksPort(ctx: Context): Int = sp(ctx).getInt("socks_port", 9001)
    fun setSocksPort(ctx: Context, v: Int) = sp(ctx).edit().putInt("socks_port", v).apply()

    fun beaconOn(ctx: Context): Boolean = sp(ctx).getBoolean("beacon", true)
    fun setBeaconOn(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("beacon", v).apply()

    fun autostart(ctx: Context): Boolean = sp(ctx).getBoolean("autostart", false)
    fun setAutostart(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("autostart", v).apply()

    fun authHeaderOk(ctx: Context, header: String?): Boolean {
        if (header == null) return false
        val expect = NetNode.basicAuth(user(ctx), pass(ctx))
        return header.trim() == expect
    }

    // ---------- lifecycle ----------

    fun start(ctx: Context): String? {
        if (running) return null
        val app = ctx.applicationContext
        val hp = httpPort(app)
        val sp2 = socksPort(app)

        val h = NodeHttpServer(app, hp)
        val err = h.start()
        if (err != null) return err
        httpServer = h

        val s = NodeSocksServer(app, sp2)
        val err2 = s.start()
        if (err2 != null) log("⚠ $err2 (HTTP proxy still running)") else socksServer = s

        if (beaconOn(app)) {
            beacon = Beacon(app)
            beacon?.start()
        }

        connections.set(0); bytesUp.set(0); bytesDown.set(0)
        lastClient = "—"
        startedAt = System.currentTimeMillis()
        running = true
        log("✓ Exit node online — HTTP :$hp · SOCKS5 :$sp2")
        return null
    }

    fun stop() {
        try { httpServer?.stop() } catch (_: Exception) {}
        try { socksServer?.stop() } catch (_: Exception) {}
        try { beacon?.stop() } catch (_: Exception) {}
        httpServer = null; socksServer = null; beacon = null
        if (running) log("■ Exit node stopped")
        running = false
    }

    fun shareUrl(ctx: Context): String {
        val ip = NetNode.lanIp() ?: "127.0.0.1"
        return "http://${user(ctx)}:${pass(ctx)}@$ip:${httpPort(ctx)}"
    }

    fun socksUrl(ctx: Context): String {
        val ip = NetNode.lanIp() ?: "127.0.0.1"
        return "socks5://${user(ctx)}:${pass(ctx)}@$ip:${socksPort(ctx)}"
    }

    fun fmt(b: Long): String = when {
        b < 1024 -> "${b}B"
        b < 1024 * 1024 -> "${b / 1024}KB"
        b < 1024L * 1024 * 1024 -> "${b / (1024 * 1024)}MB"
        else -> "${b / (1024L * 1024 * 1024)}GB"
    }

    fun uptime(sec: Long): String = when {
        sec < 60 -> "${sec}s"
        sec < 3600 -> "${sec / 60}m ${sec % 60}s"
        else -> "${sec / 3600}h ${(sec % 3600) / 60}m"
    }

    fun summary(): String {
        val up = (System.currentTimeMillis() - startedAt) / 1000
        return "conns ${connections.get()} · active ${active.get()} · ↑${fmt(bytesUp.get())} ↓${fmt(bytesDown.get())} · ${uptime(up)}"
    }
}
