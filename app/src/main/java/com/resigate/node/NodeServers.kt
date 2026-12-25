package com.resigate.node

import android.content.Context
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

/**
 * The exit node's proxy servers. Everything leaves DIRECTLY through this
 * device's own internet connection — that is the whole point: the exit IP is
 * this device's real home/mobile residential IP. Password is ALWAYS required.
 */

class NodeHttpServer(private val app: Context, private val port: Int) {

    @Volatile
    private var alive = false
    private var server: ServerSocket? = null
    private val pool = Executors.newFixedThreadPool(200)

    fun start(): String? {
        return try {
            val s = ServerSocket()
            s.reuseAddress = true
            s.bind(InetSocketAddress("0.0.0.0", port), 128)
            server = s
            alive = true
            Thread({
                while (alive) {
                    try {
                        val client = s.accept()
                        pool.execute { handle(client) }
                    } catch (_: Exception) {
                        if (!alive) break
                    }
                }
            }, "node-http").start()
            null
        } catch (e: Exception) {
            "HTTP port $port: ${e.message}"
        }
    }

    fun stop() {
        alive = false
        try { server?.close() } catch (_: Exception) {}
        try { pool.shutdownNow() } catch (_: Exception) {}
    }

    private fun handle(client: Socket) {
        NodeCore.connections.incrementAndGet()
        NodeCore.active.incrementAndGet()
        try {
            NodeCore.lastClient = client.inetAddress?.hostAddress ?: "?"
            client.soTimeout = NetNode.HANDSHAKE_TIMEOUT
            val input = client.getInputStream()
            val out = client.getOutputStream()

            val head = NetNode.readHttpHead(input)
            if (head == null) { client.close(); return }
            val lines = head.split("\r\n")
            val requestLine = lines.firstOrNull().orEmpty()
            val parts = requestLine.split(" ")
            if (parts.size < 3) { client.close(); return }
            val method = parts[0]
            val target = parts[1]

            // password ALWAYS required on an exit node
            val hdr = lines.drop(1).firstOrNull { it.startsWith("Proxy-Authorization:", true) }
                ?.substringAfter(":")?.trim()
            if (!NodeCore.authHeaderOk(app, hdr)) {
                out.write(("HTTP/1.1 407 Proxy Authentication Required\r\n" +
                        "Proxy-Authenticate: Basic realm=\"ResiGate Node\"\r\n" +
                        "Content-Length: 0\r\n\r\n").toByteArray())
                out.flush(); client.close()
                NodeCore.log("🔒 Rejected client ${NodeCore.lastClient} (bad password)")
                return
            }

            if (method.equals("CONNECT", true)) {
                val (host, tPort) = NetNode.parseAuthority(target, 443)
                val up = directConnect(host, tPort)
                if (up == null) {
                    out.write("HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\n\r\n".toByteArray())
                    out.flush(); client.close(); return
                }
                out.write("HTTP/1.1 200 Connection established\r\n\r\n".toByteArray())
                out.flush()
                client.soTimeout = 0
                NodeCore.log("⇄ CONNECT $host:$tPort ← ${NodeCore.lastClient}")
                relay(client, up)
            } else {
                forward(client, out, method, target, lines.drop(1))
            }
        } catch (_: Exception) {
        } finally {
            NodeCore.active.decrementAndGet()
            try { client.close() } catch (_: Exception) {}
        }
    }

    private fun forward(
        client: Socket, out: OutputStream,
        method: String, target: String,
        headerLines: List<String>
    ) {
        var host: String
        var port: Int
        var path: String
        if (target.startsWith("http://", true)) {
            val rest = target.substring(7)
            val slash = rest.indexOf('/')
            val authority = if (slash >= 0) rest.substring(0, slash) else rest
            path = if (slash >= 0) rest.substring(slash) else "/"
            val hp = NetNode.parseAuthority(authority, 80)
            host = hp.first; port = hp.second
        } else {
            val hostHdr = headerLines.firstOrNull { it.startsWith("Host:", true) }
                ?.substringAfter(":")?.trim().orEmpty()
            val hp = NetNode.parseAuthority(hostHdr, 80)
            host = hp.first; port = hp.second
            path = target
        }
        val up = directConnect(host, port)
        if (up == null) {
            out.write("HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\n\r\n".toByteArray())
            out.flush(); client.close(); return
        }
        val sb = StringBuilder()
        sb.append("$method $path HTTP/1.1\r\n")
        var sawHost = false
        for (h in headerLines) {
            if (h.isBlank()) continue
            val n = h.substringBefore(":").trim().lowercase()
            if (n == "proxy-authorization" || n == "proxy-connection" || n == "connection") continue
            if (n == "host") sawHost = true
            sb.append(h).append("\r\n")
        }
        if (!sawHost) sb.append("Host: $host\r\n")
        sb.append("Connection: close\r\n\r\n")
        up.getOutputStream().write(sb.toString().toByteArray(Charsets.ISO_8859_1))
        up.getOutputStream().flush()
        NodeCore.log("⇄ $method $host ← ${NodeCore.lastClient}")
        NetNode.pipe(up.getInputStream(), out, NodeCore.bytesDown)
        try { up.close() } catch (_: Exception) {}
        try { client.close() } catch (_: Exception) {}
    }

    private fun directConnect(host: String, port: Int): Socket? {
        return try {
            val s = Socket()
            s.connect(InetSocketAddress(host, port), NetNode.CONNECT_TIMEOUT)
            s
        } catch (e: Exception) {
            NodeCore.log("✗ $host:$port — ${e.message}")
            null
        }
    }

    private fun relay(client: Socket, up: Socket) {
        val t = Thread({
            NetNode.pipe(up.getInputStream(), client.getOutputStream(), NodeCore.bytesDown)
            try { client.close() } catch (_: Exception) {}
        }, "node-dn")
        t.start()
        NetNode.pipe(client.getInputStream(), up.getOutputStream(), NodeCore.bytesUp)
        try { up.close() } catch (_: Exception) {}
        t.join(5000)
    }
}

class NodeSocksServer(private val app: Context, private val port: Int) {

    @Volatile
    private var alive = false
    private var server: ServerSocket? = null
    private val pool = Executors.newFixedThreadPool(200)

    fun start(): String? {
        return try {
            val s = ServerSocket()
            s.reuseAddress = true
            s.bind(InetSocketAddress("0.0.0.0", port), 128)
            server = s
            alive = true
            Thread({
                while (alive) {
                    try {
                        val client = s.accept()
                        pool.execute { handle(client) }
                    } catch (_: Exception) {
                        if (!alive) break
                    }
                }
            }, "node-socks").start()
            null
        } catch (e: Exception) {
            "SOCKS5 port $port: ${e.message}"
        }
    }

    fun stop() {
        alive = false
        try { server?.close() } catch (_: Exception) {}
        try { pool.shutdownNow() } catch (_: Exception) {}
    }

    private fun handle(client: Socket) {
        NodeCore.connections.incrementAndGet()
        NodeCore.active.incrementAndGet()
        try {
            NodeCore.lastClient = client.inetAddress?.hostAddress ?: "?"
            client.soTimeout = NetNode.HANDSHAKE_TIMEOUT
            val input = client.getInputStream()
            val out = client.getOutputStream()

            val greet = readExact(input, 2) ?: run { client.close(); return }
            if (greet[0] != 5.toByte()) { client.close(); return }
            val nMethods = greet[1].toInt() and 0xFF
            val methods = readExact(input, nMethods) ?: run { client.close(); return }

            // username/password ALWAYS required
            if (methods.none { it == 2.toByte() }) {
                out.write(byteArrayOf(5, 0xFF.toByte())); out.flush(); client.close(); return
            }
            out.write(byteArrayOf(5, 2)); out.flush()
            if (!checkUserPass(input, out)) {
                NodeCore.log("🔒 Rejected SOCKS client ${NodeCore.lastClient} (bad password)")
                client.close(); return
            }

            val req = readExact(input, 4) ?: run { client.close(); return }
            if (req[0] != 5.toByte() || req[1] != 1.toByte()) {
                out.write(byteArrayOf(5, 7, 0, 1, 0, 0, 0, 0, 0, 0)); out.flush(); client.close(); return
            }
            val host: String = when (req[3].toInt()) {
                1 -> {
                    val a = readExact(input, 4) ?: run { client.close(); return }
                    "${a[0].toInt() and 0xFF}.${a[1].toInt() and 0xFF}.${a[2].toInt() and 0xFF}.${a[3].toInt() and 0xFF}"
                }
                3 -> {
                    val l = readExact(input, 1) ?: run { client.close(); return }
                    val d = readExact(input, l[0].toInt() and 0xFF) ?: run { client.close(); return }
                    String(d)
                }
                4 -> {
                    val a = readExact(input, 16) ?: run { client.close(); return }
                    try {
                        java.net.InetAddress.getByAddress(a).hostAddress ?: run { client.close(); return }
                    } catch (_: Exception) { client.close(); return }
                }
                else -> {
                    out.write(byteArrayOf(5, 8, 0, 1, 0, 0, 0, 0, 0, 0)); out.flush(); client.close(); return
                }
            }
            val pb = readExact(input, 2) ?: run { client.close(); return }
            val tPort = ((pb[0].toInt() and 0xFF) shl 8) or (pb[1].toInt() and 0xFF)

            val up = try {
                val s = Socket()
                s.connect(InetSocketAddress(host, tPort), NetNode.CONNECT_TIMEOUT)
                s
            } catch (e: Exception) {
                NodeCore.log("✗ $host:$tPort — ${e.message}")
                null
            }
            if (up == null) {
                out.write(byteArrayOf(5, 5, 0, 1, 0, 0, 0, 0, 0, 0)); out.flush(); client.close(); return
            }
            out.write(byteArrayOf(5, 0, 0, 1, 0, 0, 0, 0, 0, 0))
            out.flush()
            client.soTimeout = 0
            NodeCore.log("⇄ SOCKS5 $host:$tPort ← ${NodeCore.lastClient}")

            val t = Thread({
                NetNode.pipe(up.getInputStream(), out, NodeCore.bytesDown)
                try { client.close() } catch (_: Exception) {}
            }, "node-sd")
            t.start()
            NetNode.pipe(input, up.getOutputStream(), NodeCore.bytesUp)
            try { up.close() } catch (_: Exception) {}
            t.join(5000)
        } catch (_: Exception) {
        } finally {
            NodeCore.active.decrementAndGet()
            try { client.close() } catch (_: Exception) {}
        }
    }

    private fun checkUserPass(input: InputStream, out: OutputStream): Boolean {
        val head = readExact(input, 2) ?: return false
        val ulen = head[1].toInt() and 0xFF
        val ub = readExact(input, ulen) ?: return false
        val pl = readExact(input, 1) ?: return false
        val pb = readExact(input, pl[0].toInt() and 0xFF) ?: return false
        val ok = String(ub) == NodeCore.user(app) && String(pb) == NodeCore.pass(app)
        out.write(byteArrayOf(1, if (ok) 0 else 1)); out.flush()
        return ok
    }

    private fun readExact(input: InputStream, n: Int): ByteArray? {
        val b = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = try { input.read(b, off, n - off) } catch (_: Exception) { -1 }
            if (r <= 0) return null
            off += r
        }
        return b
    }
}
