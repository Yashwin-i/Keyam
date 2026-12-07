# Keyam

Turn any Android phone (Android 9+) into a zero-install **Bluetooth Mouse, Trackpad, Air Mouse, Keyboard, and Media Remote** for Windows, macOS, and Linux desktops.

Keyam uses Android's native `BluetoothHidDevice` API—**no companion app, server, or script is required on your PC.**

## Features
- **Zero PC Setup:** Emulates a standard combo USB/Bluetooth HID Mouse + Keyboard + Consumer Media device.
- **Multi-Touch Trackpad:** 1-finger move & tap-to-click, 2-finger natural scroll & right-click, double-tap & hold to drag, plus a finger-following glow trail.
- **Gyro Air Mouse:** Point your phone like a remote with a hold-to-pause clutch for wrist recentering.
- **Drag Lock:** One-tap Drag/Drop button for effortless text selection, window dragging, and screenshots.
- **3 Shortcut Packs:** Switch between **Main** (`All`, `Copy`, `Paste`, `Undo`, `Save`, `Snip`, `⇧Enter`), **Browser** (`NewTab`, `Close`, `Reopen`, `Reload`, `Full`, `AltTab`, `Back`, `Fwd`, `Desk`, `Lock`), and **Media / Nav** (`Play/Pause`, `Next/Prev`, `Mute`, `Vol+/-`, Arrow keys, `PgUp/PgDn`).
- **Hardware Volume Control:** Phone volume buttons control your PC's volume while connected.
- **Customizable DPI:** Live sensitivity slider saved locally, with subtle haptic feedback and screen-awake lock.

## First-Time Pairing (Important)
PCs cache a phone's Bluetooth services when they first pair. If your phone was paired to your laptop before installing Keyam, **unpair it on both devices once**:

1. Open **Keyam** on your phone and wait until the status says `HID Ready`.
2. Tap **Pair** in Keyam (keeps your phone discoverable while the HID profile is active).
3. On your laptop/desktop, open Bluetooth Settings → **Add device** and pair with your phone.
4. Back in Keyam, pick your PC from the dropdown and tap **Connect**.

> **Tip:** Next time you open Keyam, your last PC is pre-selected—just tap **Connect**.

## Build from Source
Requirements: JDK 17, Android SDK (API 36), Gradle 8.11+.

```bash
# Install debug build to a USB-connected Android phone
./gradlew installDebug

# Build release APK
./gradlew assembleRelease