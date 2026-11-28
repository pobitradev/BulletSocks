> ## BulletSocks — maintained by Pobitradev1
>
> **Lossless security. Minimal design.**
>
> BulletSocks is a fork of [SocksDroid by bndeff](https://github.com/bndeff/socksdroid) (itself based on SocksDroid by PeterCxy), published publicly so anyone can check the code and use the app. The VPN core — `SocksVpnService`, DNS handling and routing — is upstream SocksDroid 1.0.4, byte-for-byte untouched: all traffic, DNS lookups included, goes through your SOCKS5 proxy.
>
> **What BulletSocks adds (version 1.0):**
>
> - **Liquid-glass interface** — a deep-blue glass home screen with a big connect button (red glow when disconnected, green when connected), a rich proxy card (tap to edit), and bottom tabs: Home / Profiles / IP Details / Settings. Every action lives in exactly one place.
> - **One-tap Paste proxy** — paste a proxy string (even extracted from messy forwarded text) and server / port / username / password fill in automatically.
> - **QR code scanner** — scan a Shadowrocket QR or any proxy QR code and the proxy is imported for you.
> - **"Apps without proxy" picker** — a searchable installed-app list; selected apps bypass the proxy.
> - **IP Details tab** — checks your current proxy through the [ProxyPulse](https://proxypulse-alpha.vercel.app) backend and shows the real exit IP with its fraud score, location and ISP.
> - **Restart button** — one tap in the header stops the VPN and relaunches the app fresh.
> - **Profiles tab** — Shadowrocket-style profile list with quick switching.
>
> Licensed under GPLv3 (see `LICENSE`) — full credit to the original project and its authors.
>
> **Release build:** `BulletSocks-v1.0.apk` (version **1.0**), attached to the `v1.0` release and signed with the BulletSocks release key. **Install note:** if you have the original SocksDroid installed, uninstall it first — different signature. BulletSocks builds install over each other, so future updates keep your profiles and settings.
>
> **Building from source:** two binary inputs are not stored in git. `build-manual.sh` fetches the ZXing core jar (`app/libs/core-3.5.3.jar`, Apache-2.0, used for QR decoding) from Maven Central with a pinned SHA-256. The launcher icons are regenerated with `tools/gen_launcher_icon.py`, and the in-app icon assets with `tools/gen_qr_icon.py` / `tools/gen_home_icons.py` (python3 + Pillow).

---

SocksDroid
==========

## SOCKS5 client for Android 5.0+ using VpnService

This is an updated version of [SocksDroid by PeterCxy](https://github.com/PeterCxy/SocksDroid) to support modern Android devices.

The project is in maintenance mode: no new features are planned, only bug fixes and compatibility upgrades.

[<img src="https://play.google.com/intl/en_us/badges/images/generic/en_badge_web_generic.png" width="200">](https://play.google.com/store/apps/details?id=net.typeblog.socks)
