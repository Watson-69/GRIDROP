<div align="center">

<!-- Animated Wave & Typing Header -->
<img src="https://capsule-render.vercel.app/api?type=waving&color=0:16181D,50:212938,100:8AB4F8&height=170&section=header&text=GRIPDROP%C2%AE&fontSize=48&fontColor=E4E7EC&animation=fadeIn&fontAlignY=38&desc=Direct%20LAN%20P2P%20File%20Transfer%20%E2%80%A2%20Android%20%E2%80%A2%20Windows%20%E2%80%A2%20macOS&descAlignY=58&descSize=15" alt="GripDrop Banner" width="100%" />

[![Typing SVG](https://readme-typing-svg.demolab.com?font=JetBrains+Mono&weight=600&size=16&duration=3000&pause=1000&color=8AB4F8&center=true&vCenter=true&width=640&lines=Zero+Cloud.+Zero+Accounts.+100%25+Local+Wi-Fi.;Common+Wi-Fi+Quick+Pair+%26+Instant+QR+Code.;4-Stream+512KB+Chunks+%2B+End-to-End+AES-256-GCM.;Optional+Hand+Gestures%3A+Palm+%E2%86%92+Fist+%E2%86%92+Carry+%E2%86%92+Release.)](https://github.com/mauliksharma/gripdrop)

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
- **⚡ Simple, Familiar Workspace:** Drag-and-drop or multi-file picker, static file preview, readable queue with **Open**, **Show in Explorer / Reveal in Finder**, **Remove**, and **Previous / Next** controls.
- **🔗 Effortless Pairing:**
  - **Common Wi-Fi Quick Pair:** Auto-discovers nearby devices on the same Wi-Fi (`UDP 52820`) with a mutual **Confirm-Tap** check.
  - **Instant QR Code / QR Link:** Scan the Host's QR code on Android or paste the `gripdrop://pair?...` link on desktop.
- **🚀 High-Speed Resilient Transport:** `4` parallel streams, `512 KB` chunking, sliding-window acknowledgments, resume-by-offset, and full **SHA-256** verification before atomic save.
- **🖐️ Optional Hand Gestures (Air-Grab & Drop):** Powered locally by **MediaPipe HandLandmarker** (on-device GPU on Android, localhost Python sidecar on Windows & macOS). **Raw camera frames never leave your device.**

---

## 🖥️ Platform Experience

| Feature | 📱 Android | 💻 Windows (WPF) | 🍎 macOS (Avalonia) |
| :--- | :--- | :--- | :--- |
| **Drop Workspace** | One-handed touch layout, multi-file picker, thumbnail queue strip | 2-column desktop workspace, drag-and-drop, Show in Explorer | Mac-native sidebar + pane hierarchy, Finder drag-and-drop, Reveal in Finder |
| **Pairing** | **Common Wi-Fi** & **Camera QR Scanner** | **Common Wi-Fi** & **QR Link** | **Common Wi-Fi** & **QR Link** |
| **Keyboard Shortcuts** | Touch-first controls | `Ctrl+O` Add, `Ctrl+Enter` Send, `Del` Remove, `Ctrl+1..6` Views | `⌘O` Add, `⌘↩` Send, `⌫` Remove, `⌘1..6` Views |
| **Hand Gestures** | CameraX + MediaPipe GPU (`CAM` toggle) | Local Python MediaPipe Sidecar | Local Python MediaPipe Sidecar (`./setup_camera_mac.sh`) |
| **Themes** | Graphite • Mist • Sandstone • Sage | Graphite • Mist • Sandstone • Sage | Graphite • Mist • Sandstone • Sage |

---

## 🔄 How It Works

```mermaid
flowchart LR
    A["1. Select Files<br/>Drop or Add to Queue"] --> B{"2. Connect Device<br/>Same LAN"}
    B -->|"Common Wi-Fi"| C["Mutual Confirm-Tap"]
    B -->|"QR Code / Link"| C
    C --> D["3. ECDH + HKDF-SHA256<br/>AES-256-GCM Session"]
    D --> E["4. 4x 512KB Streams<br/>SHA-256 Verified"]
    E --> F["Saved to Downloads"]
```

### 🖐️ Optional Cross-Device Hand Gesture Flow
> Traditional buttons and drag-and-drop are **always** available; hand gestures are completely optional.

```mermaid
sequenceDiagram
    participant S as Sender Camera
    participant P as Peer Connection
    participant R as Receiver Camera
    Note over S: 1. Open Palm → Close Fist
    S->>P: grab_hold (file metadata)
    P->>R: Show "Catch Ready" banner
    Note over R: 2. Bring Fist → Open Palm
    R->>P: grab_drop
    P->>S: Trigger 4-stream encrypted send
```

---

## 🚀 Quick Start & Deliverables

Pre-built, ready-to-run builds live right in the repository:

- **Windows:** Run [`GRIDROPwindows/GripDrop.exe`](GRIDROPwindows/GripDrop.exe) (standalone single-file `.NET 8` build + `GestureSidecar`).
- **macOS:** Open [`MACBUILD/GripDrop.app`](MACBUILD/GripDrop.app) (arm64 self-contained bundle). Run `./setup_camera_mac.sh` inside `MACBUILD/` once if you want camera gestures.
- **Android:** Install [`ANDROIDBUILD/gripdrop-release.apk`](ANDROIDBUILD/gripdrop-release.apk) (or `gripdrop-debug.apk`).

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
