# ZeeBrowser

**ZeeBrowser (v3.3.0)** is a lightweight (~19.8 MB), zero-bloat, privacy-first Android browser built with **Kotlin**, **Jetpack Compose**, and the **Android System WebView (Chromium)** engine. Designed for fast everyday browsing, powerful multi-stream downloading, hardware-backed credential security, and zero background battery drain.

---

## General & Productivity Features

- **Clean Solid UI & Themes:** Matte solid design (no translucent clutter) with 4 accent themes (**Cyan Aurora**, **Emerald Matrix**, **Crimson Stealth**, **Royal Gold**), **OLED True Black** mode, and optional **Bottom Address Bar**.
- **Tab Management & Battery Saver:** Multi-tab gallery with live page previews, swipe-on-address-bar tab switching, and automatic hibernation for inactive tabs.
- **Zen Reader & Page Export:** Distraction-free **Reader Mode** extraction with one-tap **Save / Print to PDF**.
- **Media & Playback Controls:** Picture-in-Picture (**PiP**), optional background audio toggle, and touch **Video Gestures** (double-tap left/right to seek ±10s, swipe up/down for volume & brightness, press & hold for `2.0x` playback speed).
- **Custom UserScripts:** Supports `.user.js` scripts with URL pattern matching (`@match` / `@include`) across web pages.
- **Built-in Browsing Tools:** Find in Page, Dark Web Pages mode, Back-history long-press jump menu, Bookmarks, and History search.
- **1-Tap Compatibility & Network Escalation (`L0 → L1 → L2 → L3`):**
  - **L0:** Standard Mobile Chromium browsing.
  - **L1:** Compatibility mode (per-site Ad-Shield pause + third-party media cookie compatibility + overlay dismissal).
  - **L2:** Desktop Mode view + **Smart DNS-over-HTTPS (DoH)** routing (Cloudflare / AdGuard / Quad9 / NextDNS with multi-endpoint fallback when system DNS is blocked or sinkholed).
  - **L3:** Desktop View + Smart DoH + optional browser-only HTTP proxy / **Orbot** tunnel (`127.0.0.1:8118` when active).

---

## Parallel Download & Media Engine

- **Up to 16 Parallel Streams:** Automatically probes HTTP `Range` support and downloads large files concurrently across multiple threads into a resumable temporary `.part` file via `RandomAccessFile` — with real-time per-segment progress, speed, and ETA.
- **Built-in Media Grabber:** Detects MP4, WebM, audio, downloadable archives/APKs, and **HLS (`.m3u8`)** adaptive streams on web pages (with quality selection, AES-128 segment decryption, parallel segment download, and automatic chunk stitching & cleanup).
- **Resumable & Clean Storage:** Paused or interrupted downloads keep resumable progress safely inside app-private `files/dl_tmp/`, while canceling or finishing removes all temporary segment chunks immediately.
- **Permanent File Deletion:** Deleting a download removes both the list record and the physical file from Android's `MediaStore` / `Downloads/ZeeBrowser/` storage (or zero-overwrites Private Vault files).
- **Wi-Fi-Only Option:** Optional toggle to hold downloads automatically until connected to Wi-Fi or Ethernet.

---

## Privacy & Security Architecture

- **Built-in Ad & Redirect Shield:** Blocks ad networks, tracking pixels, and cross-domain pop-under/redirect hijacks, plus support for **Custom Hosts / Blocklist URLs** (up to 25,000 domains), **Per-Site Rules**, and an interactive **Element Zapper**.
- **Universal Stay-in-Browser Gatekeeper:** Intercepts `intent://` and custom app-URI schemes so websites cannot silently kick you out into external apps unless you allow it (*Stay in Browser*, *Open Once*, or *Always Allow*).
- **Hardware-Encrypted Password Vault:**
  - Credentials are encrypted on-device with **AES-256-GCM** using a hardware-backed key stored inside **`AndroidKeyStore`**.
  - Protected behind your phone's **Fingerprint / Face / Device PIN** via `BiometricPrompt` for auto-fill and viewing.
  - Zero cloud telemetry or third-party sync — supports manual **Chrome-compatible CSV** export/import and **passphrase-encrypted `.zeebackup` archive** export/import.
- **Biometric Private Vault:**
  - Dedicated `.nomedia` sandboxed folder hidden from Android's Gallery and system media scanners, with 1-click move from regular Downloads.
  - Built-in video player with playback speed controls that **automatically stops & locks** whenever the screen turns off or the app goes to the background.
  - **Zero-Trace Delete** overwrites the first 64 KB of Vault files with zeros before unlinking.
- **Ghost Mode & Tracking Protection:** Routes searches through DuckDuckGo, sends an academic decoy referer, auto-shreds session cookies on exit, strips tracking parameters (`utm_*`, `fbclid`, `gclid`, `igshid`, `si`), sends `DNT: 1`, and applies **Anti-Fingerprinting** protections (`hardwareConcurrency`, `deviceMemory`, Battery API, Canvas noise).
- **Screen Privacy & Auto-Wipe:** `FLAG_SECURE` blacks out Recents app thumbnails for Incognito tabs and locked Vaults, plus optional auto-wipe of Incognito tabs on screen off.
- **3-Level Emergency 🔥 Burn:** Instantly accessible from the address bar, home screen, and menu (single tap confirms, press & hold burns immediately for Modes 1 & 2):
  1. **Current Tab & History:** Closes active tab and wipes its site cookies & history.
  2. **All Tabs & History (Default):** Closes all tabs and wipes cookies, cache, WebStorage, and browsing/search history.
  3. **Factory Clean Slate:** Resets all preferences, deletes the `AndroidKeyStore` password key, clears all database tables, and zero-trace wipes all normal & Vault downloads.
- **Zero Background Battery Drain:** Explicit **`Exit (0% Battery)`** tears down all WebViews, clears temporary session caches, and pauses WebView timers completely.
- **Diagnostic JSON Log Collector (`Settings → Logs & Debug`):** Locally records navigation modes, network/DoH fallbacks, JavaScript console errors, Vault/download operations, and uncaught crash stack traces into structured JSON that you can inspect, copy, or share.

---

## Install APK

Download the signed Release APK (**`ZeeBrowser-v3.3.0.apk`**, `versionCode 10`, Android 7.0+ / API 24–35) directly from:

- **[GitHub Releases (Latest Signed APK)](https://github.com/alizeeshansolangi/zeebrowser/releases/latest)**
- Or directly in the repo root: **[`ZeeBrowser-v3.3.0.apk`](./ZeeBrowser-v3.3.0.apk)**

---

## Build from Source

Requires **JDK 17**, **Android SDK (API 35)**, and **Gradle 8.9+**:

```bash
cd zeebrowser-app
gradle assembleRelease testDebugUnitTest lintDebug --no-daemon
```

