<div align="center">

<img src="docs/assets/hero-banner.svg" alt="GripDrop Animated Header" width="100%" />

<br/>

![Android](https://img.shields.io/badge/Android-Jetpack_Compose-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![Windows](https://img.shields.io/badge/Windows-.NET_8_WPF-0078D4?style=for-the-badge&logo=windows&logoColor=white)
![macOS](https://img.shields.io/badge/macOS-Avalonia_arm64-000000?style=for-the-badge&logo=apple&logoColor=white)
![Encryption](https://img.shields.io/badge/Crypto-AES--256--GCM-8AB4F8?style=for-the-badge&logo=letsencrypt&logoColor=white)

</div>

---

## ✨ What Is GripDrop?

**GripDrop** is a fast, **100% local-network peer-to-peer** file-transfer app for **Android**, **Windows**, and **macOS**.  
Drop files into your **Drop Workspace**, connect to a nearby device via **Common Wi-Fi** or **QR Code**, and stream directly over your LAN with **end-to-end AES-256-GCM encryption** — **no cloud, no accounts, no internet required**.

### Core Highlights
- **🌐 Cross-Platform & Symmetric:** Any device (Android, Windows, macOS) can **Host** or **Join**, **Send** or **Receive**.
- **⚡ Familiar, Intuitive Workspace:** Drag-and-drop or multi-file picker, static file preview, readable queue with **Open**, **Show in Explorer / Reveal in Finder**, **Remove**, and **Previous / Next** controls.
- **🔗 Effortless Pairing:**
  - **Common Wi-Fi Quick Pair:** Auto-discovers nearby devices on the same Wi-Fi (`UDP 52820`) with a mutual **Confirm-Tap** check.
  - **Instant QR Code / QR Link:** Scan the Host's QR code on Android or paste the `gripdrop://pair?...` link on desktop.
- **🚀 High-Speed Resilient Transport:** `4` parallel streams, `512 KB` chunking, sliding-window acknowledgments, resume-by-offset, and full **SHA-256** verification before atomic save.
- **🖐️ Optional Hand Gestures:** Powered locally by **MediaPipe HandLandmarker** (on-device GPU on Android, localhost Python sidecar on Windows & macOS). **Raw camera frames never leave your device.**

---

## 🔄 Animated Transfer Pipeline

<div align="center">
  <img src="docs/assets/transfer-flow.svg" alt="Animated 4-Stream LAN Transfer Pipeline" width="100%" />
</div>

---

## 🖥️ Platform Experience

| Feature | 📱 Android | 💻 Windows (WPF) | 🍎 macOS (Avalonia) |
| :--- | :--- | :--- | :--- |
| **Drop Workspace** | Touch-first vertical flow, multi-file picker, thumbnail queue strip | 2-column desktop workspace, drag-and-drop, Show in Explorer | Mac-native sidebar + pane hierarchy, Finder drag-and-drop, Reveal in Finder |
| **Pairing** | **Common Wi-Fi** & **Camera QR Scanner** | **Common Wi-Fi** & **QR Link** | **Common Wi-Fi** & **QR Link** |
| **Shortcuts** | One-handed `40dp–54dp` touch targets | `Ctrl+O` Add, `Ctrl+Enter` Send, `Del` Remove, `Ctrl+1..6` Views | `⌘O` Add, `⌘↩` Send, `⌫` Remove, `⌘1..6` Views |
| **Hand Gestures** | CameraX + MediaPipe GPU (`CAM` toggle) | Local Python MediaPipe Sidecar | Local Python MediaPipe Sidecar (`./setup_camera_mac.sh`) |
| **Themes** | Graphite • Mist • Sandstone • Sage | Graphite • Mist • Sandstone • Sage | Graphite • Mist • Sandstone • Sage |

---

## 🖐️ Optional Hand Gesture Handoff

> Traditional buttons and drag-and-drop are **always** available; hand gestures are completely optional and stay out of your way when turned off.

<div align="center">
  <img src="docs/assets/gesture-handoff.svg" alt="Animated Hand Gesture Handoff" width="100%" />
</div>

---

## 🚀 Quick Start & Packaged Builds

Ready-to-run builds and the project website live right in the repository:

- **Download Website:** Open [`docs/index.html`](docs/index.html) (or serve repo root locally with `python -m http.server 8080` and visit `http://localhost:8080/docs/`).
- **Repository:** [github.com/Watson-69/GRIDROP](https://github.com/Watson-69/GRIDROP)
- **Windows:** Run [`GRIDROPwindows/GripDrop.exe`](GRIDROPwindows/GripDrop.exe) (standalone single-file `.NET 8` executable + `GestureSidecar`).
- **macOS:** Open [`MACBUILD/GripDrop.app`](MACBUILD/GripDrop.app) (arm64 self-contained bundle). Run `./setup_camera_mac.sh` inside `MACBUILD/` once if you want camera gestures.
- **Android:** Install [`ANDROIDBUILD/gripdrop-release.apk`](ANDROIDBUILD/gripdrop-release.apk) (or [`ANDROIDBUILD/gripdrop-debug.apk`](ANDROIDBUILD/gripdrop-debug.apk)).

---

## 🔒 Privacy & LAN-Only Boundaries

- **Zero Cloud / Zero Relay:** Transfers never leave your local network (`UDP 52820` discovery, `TCP 52821` encrypted data).
- **Zero Telemetry / Accounts:** No sign-ins, no servers, no analytics.
- **On-Device Vision:** Camera frames are processed strictly in RAM for 21-landmark coordinates and immediately discarded.
- **Host Protections:** QR pairing tokens expire after **10 minutes** (`TTL`), with rate-limiting and lockout protection against repeated failed attempts.

---

<details>
<summary><b>📁 Repository Layout &amp; Developer Commands (Click to expand)</b></summary>

```text
GRIPDROP/
├── android/               # Kotlin Jetpack Compose Android app (minSdk 26)
├── windows/
│   ├── GripDrop.Core/     # Shared .NET 8 protocol, crypto, transfer & gesture engine
│   ├── GripDrop.Core.Tests/
│   ├── GripDrop.Wpf/      # Windows desktop UI
│   └── GestureSidecar/    # Python MediaPipe HandLandmarker WebSocket sidecar
├── macos/
│   └── GripDrop.Mac/      # Avalonia macOS desktop UI (shares GripDrop.Core)
├── shared/                # JSON Schema, generated models, and 30s gesture fixture
├── spec/                  # Protocol, gesture state machine, and finger math specs
├── docs/assets/           # Animated SVG diagrams and icons
├── GRIDROPwindows/        # Packaged Windows executable
├── MACBUILD/              # Packaged macOS .app bundle
└── ANDROIDBUILD/          # Packaged Android APKs
```

### Running Tests
```bash
# .NET Core & Gesture Suite (51 tests)
dotnet test ./windows/GripDrop.sln -m:1 -- xUnit.ParallelizeTestCollections=false

# Android Unit Tests & APKs
cd android && ./gradlew testDebugUnitTest assembleDebug assembleRelease
```

</details>
