# Keyam

Turn any Android phone (Android 9+) into a zero-install **Bluetooth Trackpad, Gyro Air Mouse, Keyboard, and Media Remote** for Windows, macOS, and Linux desktops.

Keyam uses Android's native `BluetoothHidDevice` API—**no companion software, server, or Wi-Fi setup is required on your PC.**

<!-- Drop a 15-second demo GIF or screenshot here before sharing:
![Keyam Demo](assets/demo.gif)
-->

## Features
- **Zero PC Setup:** Emulates a standard 3-report Bluetooth HID combo device (Mouse + Keyboard + Media/Consumer Control).
- **Glowing Multi-Touch Trackpad:** 1-finger move and tap-to-click, 2-finger natural scroll and right-click, double-tap & hold to drag, and a finger-following glow trail.
- **Gyro Air Mouse:** Point your phone like a remote with a hold-to-pause clutch to recenter your hand.
- **One-Tap Drag Lock:** Toggle Drag/Drop for easy text selection, window dragging, and screenshots.
- **3 Shortcut Packs:** Switch between **Main** (`All`, `Copy`, `Paste`, `Undo`, `Save`, `Snip`, `⇧Enter`), **Browser** (`NewTab`, `Close`, `Reopen`, `Reload`, `Full`, `AltTab`, `Back`, `Fwd`, `Desk`, `Lock`), and **Media / Nav** (`Play/Pause`, `Next/Prev`, `Mute`, `Vol+/-`, Arrow keys, `PgUp/PgDn`).
- **Hardware Volume Buttons:** Your phone's physical volume keys control PC volume while connected.
- **Saved DPI & Polish:** Live sensitivity slider saved locally, subtle haptic feedback, and screen-awake lock while connected.

## Privacy & Security
- **No `INTERNET` permission** — Keyam never connects to the internet or sends telemetry.
- **No PC server or open ports** — All input travels strictly over standard encrypted Bluetooth HID bonding.

## Download & Install
1. Download the latest **`Keyam-v1.0.apk`** from [GitHub Releases](../../releases/latest) on your Android phone.
2. Tap the APK to install (allow **Install unknown apps** if prompted).

## How to Pair a New PC
1. **Pair normally:** Pair your phone and laptop/desktop via Bluetooth Settings (if they were already paired before installing Keyam, forget the device on both sides and pair fresh—or tap **Pair** inside Keyam to make your phone discoverable).
2. **Select your PC:** Open **Keyam**, grant Bluetooth permission, and choose your PC from the dropdown.
3. **Initialize HID:** Tap the **`↻`** (refresh) button and wait a moment until the status reads **`HID Ready`**.
4. **Connect:** Tap **Connect** — the status dot turns green and you're ready to control your PC.

> **Next time:** Your last PC and DPI setting are remembered automatically—just open Keyam and tap **Connect**.

## Under the Hood
A few engineering details that make Keyam feel like native hardware in a **~2 MB** APK:

- **Custom 3-Report HID Descriptor:** Emulates a single composite Bluetooth HID device combining a Mouse (Report ID 1), Keyboard (Report ID 2), and 16-bit Consumer Media Control (Report ID 3), with full `GET_REPORT` / `SET_REPORT` handshake handling so Windows reconnects reliably.
- **Packet-Safe Live Typing Engine:** Uses an invisible anchor (`\u200B`) with a rolling preview buffer and prefix-diffing so Backspace and mid-word edits stay in sync on both phone and PC—backed by a dedicated single-thread queue with 12 ms press/release spacing so fast typing never drops Bluetooth packets.
- **Filtered Gyro Air Mouse:** Reads raw hardware gyroscope deltas with a resting deadzone (`0.035 rad/s`) to eliminate hand jitter, paired with a hold-to-pause clutch for wrist recentering.
- **Sub-Pixel Trackpad & Reactive Glow:** Accumulates fractional touch deltas against a locally persisted DPI multiplier, flips 2-finger scrolling to natural touchscreen physics, and renders a radial fingertip glow trail whose frame loop shuts down automatically when fingers lift.
- **Lean & Private by Design:** Minified with R8 down to ~2 MB, requests zero `INTERNET` or `LOCATION` permissions, and needs no PC-side server.

## Build from Source
Requirements: JDK 17, Android SDK (API 36), Gradle 8.11+.

```bash
# Install debug build to a USB-connected phone
./gradlew installDebug

# Build minified release APK
./gradlew assembleRelease
