package com.resigate.node

import android.content.Context
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * LAN beacon: announces this node so ResiGate gateways can find it without
 * typing anything. Broadcasts every 3s AND answers discovery probes directly
 * (some Wi-Fi networks filter broadcasts, unicast replies still work).
 *
 * Format: RESGATE1|name|httpPort|socksPort|user|pass   on UDP 47777.
 * Turn the beacon off on networks you don't trust — the broadcast includes
 * this node's access password so pairing is automatic.
 */
class Beacon(private val app: Context) {

    @Volatile
    private var alive = false
    private var sock: DatagramSocket? = null
    private var listener: DatagramSocket? = null

    private fun beaconText(): String =
        "RESGATE1|${NodeCore.name(app)}|${NodeCore.httpPort(app)}|${NodeCore.socksPort(app)}|${NodeCore.user(app)}|${NodeCore.pass(app)}"

    fun start() {
        alive = true
        // responder
        Thread({
            try {
                val l = DatagramSocket(null)
                l.reuseAddress = true
                l.bind(java.net.InetSocketAddress(47777))
                listener = l
                val buf = ByteArray(512)
                while (alive) {
                    try {
                        val pkt = DatagramPacket(buf, buf.size)
                        l.receive(pkt)
                        val text = String(pkt.data, 0, pkt.length)
                        if (text.startsWith("RESGATE-DISCOVER")) {
                            val reply = beaconText().toByteArray()
                            l.send(DatagramPacket(reply, reply.size, pkt.address, pkt.port))
                        }
                    } catch (_: java.net.SocketTimeoutException) {
                    } catch (_: Exception) {
                        if (!alive) break
                    }
                }
            } catch (_: Exception) {
            }
        }, "node-beacon-rx").start()

        // broadcaster
        Thread({
            try {
                val s = DatagramSocket()
                s.broadcast = true
                sock = s
                val target = InetAddress.getByName("255.255.255.255")
                while (alive) {
                    try {
                        val b = beaconText().toByteArray()
                        s.send(DatagramPacket(b, b.size, target, 47777))
                    } catch (_: Exception) {
                    }
                    try { Thread.sleep(3000) } catch (_: Exception) { break }
                }
                s.close()
            } catch (_: Exception) {
            }
        }, "node-beacon-tx").start()
    }

    fun stop() {
        alive = false
        try { sock?.close() } catch (_: Exception) {}
        try { listener?.close() } catch (_: Exception) {}
    }
}
