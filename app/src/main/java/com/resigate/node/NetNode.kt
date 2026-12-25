package com.resigate.node

import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.atomic.AtomicLong

object NetNode {

    const val CONNECT_TIMEOUT = 20_000
    const val HANDSHAKE_TIMEOUT = 30_000

    fun pipe(input: InputStream, output: OutputStream, counter: AtomicLong) {
        val buf = ByteArray(16 * 1024)
        try {
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                output.write(buf, 0, n)
                output.flush()
                counter.addAndGet(n.toLong())
            }
        } catch (_: Exception) {
        }
        try { output.flush() } catch (_: Exception) {}
    }

    fun readHttpHead(input: InputStream): String? {
        val sb = StringBuilder()
        try {
            while (true) {
                val c = input.read()
                if (c == -1) return if (sb.isEmpty()) null else sb.toString()
                sb.append(c.toChar())
                if (sb.length > 64 * 1024) return null
                if (sb.length >= 4) {
                    val l = sb.length
                    if (sb[l - 4] == '\r' && sb[l - 3] == '\n' && sb[l - 2] == '\r' && sb[l - 1] == '\n') {
                        return sb.toString()
                    }
                }
            }
        } catch (_: Exception) {
            return null
        }
    }

    fun parseAuthority(authority: String, defaultPort: Int): Pair<String, Int> {
        val a = authority.trim()
        val colon = a.lastIndexOf(':')
        if (colon > 0) {
            val port = a.substring(colon + 1).toIntOrNull()
            if (port != null && port in 1..65535) return a.substring(0, colon) to port
        }
        return a to defaultPort
    }

    fun lanIp(): String? {
        return try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
            for (iface in ifaces) {
                if (!iface.isUp || iface.isLoopback) continue
                for (addr in iface.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) return ip
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    fun basicAuth(user: String, pass: String): String =
        "Basic " + android.util.Base64.encodeToString("$user:$pass".toByteArray(), android.util.Base64.NO_WRAP)
}
