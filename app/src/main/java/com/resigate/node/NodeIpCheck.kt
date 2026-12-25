package com.resigate.node

import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket

data class NodeIpInfo(
    val ip: String,
    val country: String,
    val region: String,
    val city: String,
    val isp: String,
    val asn: String,
    val mobile: Boolean,
    val proxy: Boolean,
    val hosting: Boolean
) {
    fun verdict(): String = when {
        hosting -> "🏢 Datacenter / hosting IP"
        proxy && !hosting -> "🕵 Flagged as proxy"
        mobile -> "📱 Mobile carrier IP (residential-grade)"
        else -> "🏠 Clean residential IP"
    }

    fun line(): String = "$ip · $city, $country · $isp ($asn)\n${verdict()}"
}

/** Shows this device's own public IP — the IP all node traffic will exit from. */
object NodeIpCheck {

    private const val FIELDS = "status,message,query,country,regionName,city,isp,as,proxy,hosting,mobile"

    fun check(): NodeIpInfo? {
        return try {
            val s = Socket()
            s.connect(InetSocketAddress("ip-api.com", 80), 8000)
            s.soTimeout = 15000
            val req = "GET /json/?fields=$FIELDS HTTP/1.1\r\n" +
                    "Host: ip-api.com\r\n" +
                    "User-Agent: ResiGateNode/1.0\r\n" +
                    "Connection: close\r\n\r\n"
            s.getOutputStream().write(req.toByteArray())
            s.getOutputStream().flush()
            val resp = s.getInputStream().readBytes().toString(Charsets.UTF_8)
            s.close()
            val o = JSONObject(resp.substringAfter("\r\n\r\n", "").trim())
            if (o.optString("status") != "success") return null
            NodeIpInfo(
                ip = o.optString("query"),
                country = o.optString("country"),
                region = o.optString("regionName"),
                city = o.optString("city"),
                isp = o.optString("isp"),
                asn = o.optString("as"),
                mobile = o.optBoolean("mobile", false),
                proxy = o.optBoolean("proxy", false),
                hosting = o.optBoolean("hosting", false)
            )
        } catch (_: Exception) {
            null
        }
    }
}
