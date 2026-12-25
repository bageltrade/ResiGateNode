package com.resigate.node

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class NodeMainActivity : Activity() {

    private val C_BG = Color.parseColor("#0A1014")
    private val C_CARD = Color.parseColor("#121B22")
    private val C_ACC = Color.parseColor("#22D3EE")
    private val C_TXT = Color.parseColor("#E8F4F0")
    private val C_MUT = Color.parseColor("#7E9AA6")
    private val C_BAD = Color.parseColor("#F87171")

    private lateinit var root: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var statsText: TextView
    private lateinit var addrText: TextView
    private lateinit var ipText: TextView
    private lateinit var logText: TextView
    private lateinit var startBtn: Button
    private lateinit var nameIn: EditText
    private lateinit var userIn: EditText
    private lateinit var passIn: EditText
    private lateinit var httpPortIn: EditText
    private lateinit var socksPortIn: EditText
    private lateinit var beaconCheck: CheckBox
    private lateinit var autostartCheck: CheckBox

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val crash = getSharedPreferences("resigate_node", Context.MODE_PRIVATE).getString("last_crash", null)
        if (crash != null) {
            getSharedPreferences("resigate_node", Context.MODE_PRIVATE).edit().remove("last_crash").apply()
            AlertDialog.Builder(this)
                .setTitle("ResiGate Node recovered from a crash")
                .setMessage(crash.take(1500))
                .setPositiveButton("OK", null)
                .show()
        }

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(C_BG)
        root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(14), dp(18), dp(14), dp(30))
        scroll.addView(root)
        setContentView(scroll)

        buildUi()
        refresh()
        handler.post(poll)
    }

    override fun onDestroy() {
        handler.removeCallbacks(poll)
        super.onDestroy()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun text(t: String, size: Float, color: Int, bold: Boolean = false): TextView {
        val tv = TextView(this)
        tv.text = t; tv.textSize = size; tv.setTextColor(color)
        if (bold) tv.typeface = Typeface.DEFAULT_BOLD
        tv.setPadding(0, dp(2), 0, dp(2))
        return tv
    }

    private fun card(title: String): LinearLayout {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        val bg = android.graphics.drawable.GradientDrawable()
        bg.setColor(C_CARD)
        bg.cornerRadius = dp(16).toFloat()
        bg.setStroke(dp(1), Color.parseColor("#1E22D3EE"))
        box.background = bg
        box.setPadding(dp(14), dp(12), dp(14), dp(14))
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(0, dp(8), 0, dp(6))
        box.layoutParams = lp
        if (title.isNotBlank()) box.addView(text(title, 15f, C_ACC, true))
        root.addView(box)
        return box
    }

    private fun btn(label: String, color: Int = C_ACC, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = label; b.textSize = 13f
        b.setTextColor(if (color == C_ACC) Color.BLACK else C_TXT)
        val bg = android.graphics.drawable.GradientDrawable()
        bg.setColor(color); bg.cornerRadius = dp(12).toFloat()
        b.background = bg
        b.setPadding(dp(10), dp(6), dp(10), dp(6))
        b.setOnClickListener { onClick() }
        return b
    }

    private fun input(hint: String, value: String, number: Boolean = false): EditText {
        val e = EditText(this)
        e.hint = hint; e.setHintTextColor(C_MUT); e.setTextColor(C_TXT)
        e.setText(value); e.textSize = 14f; e.setSingleLine(true)
        if (number) e.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        return e
    }

    private fun hrow(vararg views: View): LinearLayout {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.HORIZONTAL
        l.gravity = Gravity.CENTER_VERTICAL
        for (v in views) {
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            lp.setMargins(dp(2), dp(2), dp(2), dp(2))
            v.layoutParams = lp
            l.addView(v)
        }
        return l
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    private fun copyToClipboard(label: String, value: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, value))
        toast("Copied")
    }

    private fun buildUi() {
        root.addView(text("🚪 ResiGate Node", 26f, C_ACC, true))
        root.addView(text("Turns THIS device's internet into your own exit node — a real residential IP that is yours", 12f, C_MUT))

        val c1 = card("")
        statusText = text("● Offline", 16f, C_BAD, true)
        c1.addView(statusText)
        statsText = text("", 12f, C_MUT)
        c1.addView(statsText)
        startBtn = btn("▶  GO ONLINE") { toggle() }
        c1.addView(startBtn)

        val c2 = card("🔑 How others connect to this node")
        addrText = text("", 13f, C_TXT)
        addrText.setTextIsSelectable(true)
        c2.addView(addrText)
        c2.addView(hrow(
            btn("📋 Copy HTTP URL") { copyToClipboard("node", NodeCore.shareUrl(this)) },
            btn("📋 Copy SOCKS5 URL") { copyToClipboard("node", NodeCore.socksUrl(this)) }
        ))
        c2.addView(text(
            "Any device that supports a proxy can use this node directly with those URLs — " +
            "the ResiGate gateway app finds it automatically on the same Wi-Fi (🔎 Find nodes). " +
            "Password is always required, so only people you share it with can use it.",
            11.5f, C_MUT))

        val c3 = card("🌍 This node's public IP — the exit IP")
        ipText = text("Press check to see the residential IP your traffic exits from.", 13f, C_TXT)
        c3.addView(ipText)
        c3.addView(btn("🔎 Check public IP") { checkIp() })

        val c4 = card("⚙️ Node settings")
        nameIn = input("Node name", NodeCore.name(this))
        userIn = input("Access username", NodeCore.user(this))
        passIn = input("Access password", NodeCore.pass(this))
        httpPortIn = input("HTTP port", NodeCore.httpPort(this).toString(), true)
        socksPortIn = input("SOCKS5 port", NodeCore.socksPort(this).toString(), true)
        c4.addView(nameIn)
        c4.addView(hrow(userIn, passIn))
        c4.addView(hrow(httpPortIn, socksPortIn))
        beaconCheck = CheckBox(this)
        beaconCheck.text = "📶 Beacon — let ResiGate gateways find this node on Wi-Fi automatically"
        beaconCheck.setTextColor(C_TXT)
        beaconCheck.isChecked = NodeCore.beaconOn(this)
        c4.addView(beaconCheck)
        autostartCheck = CheckBox(this)
        autostartCheck.text = "🔁 Start automatically after reboot"
        autostartCheck.setTextColor(C_TXT)
        autostartCheck.isChecked = NodeCore.autostart(this)
        c4.addView(autostartCheck)
        c4.addView(btn("💾 Save settings") { save() })
        c4.addView(text(
            "⚠ The beacon announces the name, ports and password on your local Wi-Fi for automatic " +
            "pairing — turn it off on networks you don't trust (then add the node by IP manually).",
            11f, C_MUT))

        val c5 = card("📜 Live log")
        logText = text("", 10.5f, C_MUT)
        logText.typeface = Typeface.MONOSPACE
        c5.addView(logText)
        c5.addView(btn("Clear log", Color.parseColor("#334155")) {
            NodeCore.clearLog(); refresh()
        })

        val c6 = card("❓ Where this works")
        c6.addView(text(
            "• Same Wi-Fi / hotspot — works instantly: the ResiGate gateway discovers this node " +
            "automatically. No configuration.\n" +
            "• Mobile data — put a spare phone on mobile data and it becomes a clean 4G/5G " +
            "residential exit.\n" +
            "• From anywhere in the world — install Tailscale (free) on this device and on the " +
            "device running the gateway; use the Tailscale IP (100.x.y.z) as the node address. " +
            "Or forward the port on your home router.\n\n" +
            "⚖️ This node is private and password-protected. Only share access with people you " +
            "trust, and only route traffic you are authorised to route.",
            12f, C_MUT))
    }

    private fun toggle() {
        if (NodeCore.running) {
            NodeService.stop(this)
            NodeCore.stop()
        } else {
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 10)
            }
            NodeService.start(this)
        }
        handler.postDelayed({ refresh() }, 600)
    }

    private fun save() {
        NodeCore.setName(this, nameIn.text.toString().ifBlank { "Node" })
        NodeCore.setUser(this, userIn.text.toString().ifBlank { "user" })
        NodeCore.setPass(this, passIn.text.toString().ifBlank { "pass" })
        NodeCore.setHttpPort(this, httpPortIn.text.toString().toIntOrNull() ?: 9000)
        NodeCore.setSocksPort(this, socksPortIn.text.toString().toIntOrNull() ?: 9001)
        NodeCore.setBeaconOn(this, beaconCheck.isChecked)
        NodeCore.setAutostart(this, autostartCheck.isChecked)
        toast("✓ Saved — restart the node to apply new ports/password")
        refresh()
    }

    private fun checkIp() {
        ipText.text = "Checking…"
        Thread {
            val info = NodeIpCheck.check()
            runOnUiThread {
                ipText.text = info?.line() ?: "✗ Could not check (no internet?)"
            }
        }.start()
    }

    private fun refresh() {
        if (NodeCore.running) {
            statusText.text = "● Online — you are an exit node"
            statusText.setTextColor(C_ACC)
            statsText.text = NodeCore.summary() + "\nLast client: ${NodeCore.lastClient}"
            startBtn.text = "■  GO OFFLINE"
        } else {
            statusText.text = "● Offline"
            statusText.setTextColor(C_BAD)
            statsText.text = ""
            startBtn.text = "▶  GO ONLINE"
        }
        val ip = NetNode.lanIp() ?: "(no Wi-Fi/LAN — connect to a network)"
        addrText.text =
            "Node name: ${NodeCore.name(this)}\n" +
            "Address:   $ip\n" +
            "HTTP(S):   ${NodeCore.shareUrl(this)}\n" +
            "SOCKS5:    ${NodeCore.socksUrl(this)}"
        val t = NodeCore.logText()
        logText.text = if (t.isBlank()) "Nothing yet." else t.takeLast(4000)
    }

    private val poll = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1500)
        }
    }
}
