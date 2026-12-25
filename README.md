# ResiGate Node 🚪

**Turn any Android device into your own residential-IP exit node.**

ResiGate Node is the exit half of the [ResiGate](https://github.com/bageltrade/ResiGate) system: install it on a phone that has a real home Wi-Fi or mobile-data connection, and that device becomes a private, password-protected proxy exit. Its public IP — a genuine, clean residential IP that belongs to *you* — is where all routed traffic comes out. No third-party proxy providers, nothing rented, nothing unreliable.

## Features

- **Real residential exit** — traffic leaves directly through the device's own Wi-Fi / 4G / 5G connection
- **HTTP(S) proxy + SOCKS5 proxy** built in (default ports `9000` / `9001`), each with **mandatory password authentication**
- **High concurrency** — 200-thread server pools, live stats (connections, active, bytes ↑↓, uptime, last client)
- **LAN beacon** — announces itself on the local Wi-Fi (UDP 47777) so the ResiGate gateway finds it automatically with zero typing (can be disabled)
- **Any client can use it** — standard proxy URLs: `http://user:pass@ip:9000`, `socks5://user:pass@ip:9001`
- **Foreground service** with live-stats notification, auto-restart on aggressive OEM skins (HiOS/XOS), optional **start on boot**
- **Public-IP check** — shows the node's exit IP, ISP, location and a residential 🏠 / mobile 📱 / datacenter 🏢 verdict
- Crash guard with on-device crash report dialog

## How it fits together

```
[laptop / apps / other phones]
        │  HTTP(S)/SOCKS5
        ▼
[ResiGate gateway app]  ── finds nodes on Wi-Fi / by IP
        │  authenticated CONNECT / SOCKS5
        ▼
[ResiGate Node app — THIS APP]  ── traffic exits via this device's
        │                            real residential IP
        ▼
    internet
```

The ResiGate gateway adds rotation between multiple nodes, sticky sessions, failover, and re-shares the connection on its own LAN ports.

## Reaching the node from anywhere

- **Same Wi-Fi / hotspot** — works instantly, auto-discovered by the gateway
- **Anywhere else** — install [Tailscale](https://tailscale.com) (free) on both devices and use the node's `100.x.y.z` address, or forward the port on your home router

## Building

Standard Android project (Kotlin, no exotic dependencies):

```bash
gradle assembleDebug
# APK at app/build/outputs/apk/debug/
```

- `minSdk 26` / `targetSdk 36`
- AGP 8.13.2, Kotlin 2.1.20, Gradle 8.14.3

Install on Android 13+: App info → ⋮ → **Allow restricted settings**, and set Battery → **Unrestricted** so the node never sleeps.

## Security & responsible use

The node always requires a username/password (randomly generated on first launch). The optional LAN beacon broadcasts the name, ports and password on your local network for automatic pairing — turn it off on networks you don't trust. Only share access with people you trust, and only route traffic you are authorised to route.

## License

MIT
