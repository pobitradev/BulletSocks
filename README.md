> ## Fork maintained by Pobitradev1
>
> This is a fork of [SocksDroid by bndeff](https://github.com/bndeff/socksdroid), published publicly so anyone can check the code and use the app.
>
> **Modifications in this fork (on top of upstream SocksDroid 1.0.4):**
>
> 1. **One-tap Paste proxy from clipboard** — a styled Paste button at the top of the profile screen auto-fills server / port / username / password, and extracts a proxy even from messy pasted text (e.g. a forwarded message).
> 2. **"Apps without proxy" picker** — a real installed-app list with search, replacing the hand-typed blacklist/whitelist fields; selected apps bypass the proxy.
> 3. **QR code scanner** — a "Scan QR" action at the top-right of the profile screen; scan a Shadowrocket QR or any proxy QR code and the proxy is filled in automatically.
>
> Everything else is upstream SocksDroid 1.0.4. Licensed under GPLv3 (see `LICENSE`) — full credit to the original project and its authors.
>
> **Modified build:** `socksdroid-mod-v2.apk` (version 1.0.4-mod2, debug-signed), attached to the `v1.0.4-mod2` release. Install note: uninstall the original SocksDroid first — this build has a different signature. (mod2 installs over mod1; they share a signature.)
>
> **Building from source:** two binary inputs are not stored in git. `build-manual.sh` fetches the ZXing core jar (`app/libs/core-3.5.3.jar`, Apache-2.0, used for QR decoding) from Maven Central with a pinned SHA-256, and regenerates the Scan QR menu icons with `tools/gen_qr_icon.py` (python3 + Pillow) when they are missing.

---

SocksDroid
==========

## SOCKS5 client for Android 5.0+ using VpnService

This is an updated version of [SocksDroid by PeterCxy](https://github.com/PeterCxy/SocksDroid) to support modern Android devices.

The project is in maintenance mode: no new features are planned, only bug fixes and compatibility upgrades.

[<img src="https://play.google.com/intl/en_us/badges/images/generic/en_badge_web_generic.png" width="200">](https://play.google.com/store/apps/details?id=net.typeblog.socks)
