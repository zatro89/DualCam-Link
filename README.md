# DualCam Link

![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)
![CameraX](https://img.shields.io/badge/CameraX-1.5.0-3DDC84?style=flat-square&logo=android&logoColor=black)
![Min SDK](https://img.shields.io/badge/Android-API%2024%2B-3DDC84?style=flat-square&logo=android&logoColor=black)
![Offline Local Wi-Fi](https://img.shields.io/badge/Network-Local%20Wi--Fi%20Only-00E5A3?style=flat-square)
![License: MIT](https://img.shields.io/badge/License-MIT-FFB800?style=flat-square)

**DualCam Link** is a native Android app (Kotlin + Jetpack Compose) that turns any two Android phones into a wireless **Camera Phone** and **Controller Phone** studio over local Wi-Fi—completely offline, with no internet connection, cloud account, or external native SDKs required.

Install the same app on both devices, pick each phone's role on launch, pair over local Wi-Fi with a 4-digit PIN, and monitor, frame, focus, and record up to 4K/60fps directly to `DCIM/Camera`.

---

## Key Features

### Camera Phone (Tripod Unit)
- **Smart Resolution & Frame Rate Support**: Dynamically probes Camera2/MediaCodec hardware capabilities and defaults to **1080p 60fps** (falling back to 1080p 30fps when unsupported). Supports **4K (UHD) at max hardware FPS (up to 60fps)**, **4K 30fps**, **1080p 60fps**, and **1080p 30fps**, exposing only modes the device actually supports.
- **On-Screen Local Controls**: Adjust Resolution/FPS and Orientation Lock by tapping the top HUD pills, or switch lenses, adjust smooth zoom, and toggle the torch directly on the Camera Phone—all synced in real time with any paired Controller Phone.
- **3-State Orientation Lock (`Auto` / `16:9` / `9:16`)**: Tracks physical rotation via `OrientationEventListener` when set to `Auto`, or pins `VideoCapture` and `ImageAnalysis` to Landscape `16:9` or Portrait `9:16`. Automatically freezes orientation during active recording.
- **Direct `DCIM/Camera` Storage**: Saves MP4 recordings directly to the device's standard camera gallery folder using `MediaStoreOutputOptions` with zero post-recording playback interruption.
- **Disconnect Recording Failsafe**: If Wi-Fi drops or the Controller disconnects mid-take, the Camera Phone continues recording uninterrupted until stopped locally or after reconnecting.
- **OLED Battery Saver**: Keeps the screen awake during a session and offers a one-tap **Dim Screen** curtain (controllable locally or remotely; double-tap to wake).

### Controller Phone (Handheld Remote Monitor)
- **Zero-Internet Discovery & Pairing**: Automatically discovers Camera Phones on the same Wi-Fi network via Android **NSD / mDNS** (`_dualcam._tcp.`), with a built-in **Manual IP + Port** fallback for networks that block mDNS. Protected by a session **4-digit pairing code**.
- **Low-Latency Adaptive Live Preview**: Full-screen MJPEG preview that dynamically animates between `16:9` and `9:16` to match the Camera Phone's active recording orientation, with an optional **Rule of Thirds** grid overlay.
- **One-Handed Dark Cinema Control Deck**:
  - **Tap-to-Focus**: Tap anywhere on the live preview to translate normalized coordinates (accounting for active orientation and front-camera mirroring) into a CameraX AF/AE `MeteringPoint`.
  - **Recording & Synchronized Countdown**: Large cinema shutter button with live duration timecode and synchronized `Off` / `3s` / `5s` / `10s` countdown timer.
  - **Camera Controls**: Orientation Lock toggle (locked while recording), hardware-verified Resolution & FPS picker, multi-lens switcher (`0.5x UW`, `1x Main`, `Tele`, `Front`), smooth Zoom slider with presets, Exposure Compensation (EV) slider with zero-reset, Torch toggle, and remote Camera Dim toggle.
- **Live Telemetry Bar**: Displays real-time Camera Phone battery percentage (and charging state), remaining free storage space (in GB), active orientation state, and link status with one-tap reconnect.

---

## Quick-Start Dual-Phone Pairing Guide

1. **Connect Both Phones to the Same Local Network**
   - Connect both Android phones to the same Wi-Fi router **or** turn on a mobile hotspot on one phone and connect the other phone to it. Internet access is not needed.
2. **Start Camera Phone Mode (Tripod Device)**
   - Open **DualCam Link** and tap **Camera Phone**.
   - Grant Camera, Microphone, and Nearby Wi-Fi permissions when prompted.
   - Mount the phone on your tripod. The top HUD displays your **4-digit pairing code**, local **IP:Port**, active **Resolution/FPS** (defaults to `1080p 60fps`), and **Orientation** pill.
3. **Pair the Controller Phone (Handheld Device)**
   - Open **DualCam Link** on the second phone and tap **Controller Phone**.
   - Tap your Camera Phone in the automatic mDNS discovery list and enter the **4-digit pairing code**.
   - *Fallback*: If your router isolates mDNS traffic, enter the Camera Phone's `IP`, `Port` (default `8765`), and `4-digit code` in the **Manual IP Connection** card.
4. **Frame & Record**
   - Adjust orientation lock (`Auto` / `16:9` / `9:16`), resolution/FPS, lens, zoom, exposure, and tap-to-focus right from the Controller Phone.
   - Press the red shutter button to start/stop recording. Videos save immediately to `DCIM/Camera` on the Camera Phone with a non-blocking confirmation toast.

---

## Architecture & Local Wi-Fi Protocol

DualCam Link uses a modular single-APK architecture split into `camera`, `network`, and `ui` packages, with a lightweight pure-Kotlin embedded server on the Camera Phone (no third-party server or native streaming SDKs).

```
┌──────────────────────────────────┐            Local Wi-Fi / Hotspot             ┌──────────────────────────────────┐
│     Camera Phone (Tripod)        │                                              │    Controller Phone (Remote)     │
│                                  │  1. mDNS Advertise (_dualcam._tcp.)          │                                  │
│  • CameraX + Camera2Interop      │ ───────────────────────────────────────────▶ │  • Android NSD Scanner +         │
│    (Preview, VideoCapture,       │                                              │    Manual IP:Port Fallback       │
│     ImageAnalysis)               │  2. WebSocket (/ws) + 4-Digit PIN Auth       │  • OkHttp WebSocket Client       │
│  • Local HUD Controls & Dimming  │ ◀──────────────────────────────────────────▶ │  • Live MJPEG Stream Decoder     │
│  • Embedded Local Server (:8765) │                                              │  • Aspect-Adaptive Preview       │
│    - RFC 6455 JSON Control/Sync  │  3. Multipart MJPEG (/stream?token=...)      │    (16:9 / 9:16 + Tap-to-Focus)  │
│    - Low-Latency MJPEG Stream    │ ───────────────────────────────────────────▶ │  • Telemetry & One-Handed Deck   │
│  • MediaStore -> DCIM/Camera     │     + X-Frame-Orientation / Width / Height   │                                  │
│  • Disconnect Recording Failsafe │                                              │                                  │
└──────────────────────────────────┘                                              └──────────────────────────────────┘
```

### Local Server Endpoints (Camera Phone)

| Endpoint | Protocol | Auth | Purpose |
| :--- | :--- | :--- | :--- |
| `GET /ws` | RFC 6455 WebSocket | 4-digit pairing code (`auth` message) | Bi-directional JSON control commands, live telemetry broadcasts, focus ACKs, and `Saved to DCIM/Camera` notifications. |
| `GET /stream?token=...` | HTTP `multipart/x-mixed-replace` | Session token from `/ws` auth | Real-time JPEG frames (~20 fps, ~640px long edge) with `X-Frame-Orientation`, `X-Frame-Width`, and `X-Frame-Height` headers per frame. |
| `GET /ping` | HTTP JSON | None | Lightweight local health check returning server status and bound port. |

### WebSocket Message Summary

- **Controller -> Camera (`RemoteCommand`)**: `auth`, `start_record` (`countdownSec`), `stop_record`, `cancel_countdown`, `set_orientation_lock` (`AUTO` / `LOCK_16_9` / `LOCK_9_16`), `set_video_profile`, `set_lens`, `set_zoom`, `tap_focus` (`x`, `y`), `set_exposure`, `set_torch`, `set_dim_screen`, `ping`.
- **Camera -> Controller (`ServerEvent`)**: `auth_result` (returns `sessionToken`), `telemetry` (full camera state, supported profiles/lenses, battery, storage, recording duration, orientation), `recording_saved`, `focus_ack`, `error`, `pong`.

---

## Tech Stack & Permissions

### Tech Stack
- **Language & Concurrency**: Kotlin, Kotlin Coroutines & `StateFlow` / `SharedFlow`
- **UI**: Jetpack Compose, Material 3, Navigation Compose, Edge-to-Edge insets, custom bundled Google Fonts (`Space Grotesk`, `Inter`, `JetBrains Mono`)
- **Camera Engine**: AndroidX CameraX `1.5.0` (`camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-view`, `camera-video`) with `Camera2Interop` for granular AE FPS targeting
- **Networking**: Embedded pure-Kotlin `ServerSocket` HTTP / RFC 6455 WebSocket / MJPEG server on Camera Phone; OkHttp `4.10.0` WebSocket & HTTP streaming client on Controller Phone; Android `NsdManager` + `WifiManager.MulticastLock` for local mDNS discovery

### Android Permissions

| Permission | Scope | Why It's Used |
| :--- | :--- | :--- |
| `CAMERA` | Camera Phone (Runtime) | Live preview, MJPEG streaming frames, and MP4 video capture. |
| `RECORD_AUDIO` | Camera Phone (Runtime) | Synchronized audio capture in recorded MP4 videos. |
| `NEARBY_WIFI_DEVICES` (`neverForLocation`) | Android 13+ (Runtime) | Local Wi-Fi mDNS service advertisement and discovery without requesting location access. |
| `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE` | Both Roles (Normal) | Local LAN WebSocket/MJPEG communication and mDNS multicast reception. |
| `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion="28"`) | Android 7–9 only | Legacy MediaStore fallback; Android 10+ writes directly to `DCIM/Camera` with zero storage permissions. |

---

## Building from Source

### Prerequisites
- **Android Studio** (Meerkat / Narwhal or newer with AGP 9.x support)
- **JDK 11+**
- **Android SDK 36** (`minSdk = 24`, `targetSdk = 36`)
- No API keys, Firebase config, or external native toolchains are required.

### Build & Run

```bash
# Clone the repository
git clone https://github.com/<your-username>/dualcam-link.git
cd dualcam-link

# Build a debug APK
./gradlew assembleDebug

# Install on a connected device via ADB
./gradlew installDebug

# Build a release APK (requires keystore env vars configured in app/build.gradle.kts)
./gradlew assembleRelease
```

Install the resulting APK on two Android devices connected to the same Wi-Fi network or mobile hotspot to test end-to-end wireless pairing and recording.

---

## License

This project is licensed under the **MIT License**.

```text
MIT License

Copyright (c) 2026 DualCam Link Contributors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```
