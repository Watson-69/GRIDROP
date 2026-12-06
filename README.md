<div align="center">

<img src="docs/assets/hero-banner.svg" alt="GripDrop Animated Header" width="100%" />

<br/>

![Android](https://img.shields.io/badge/Android-Jetpack_Compose-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![Windows](https://img.shields.io/badge/Windows-.NET_8_WPF-0078D4?style=for-the-badge&logo=windows&logoColor=white)
![macOS](https://img.shields.io/badge/macOS-Avalonia_arm64-000000?style=for-the-badge&logo=apple&logoColor=white)
![Website](https://img.shields.io/badge/Website-React_19_+_Vite-61DAFB?style=for-the-badge&logo=react&logoColor=black)
![Encryption](https://img.shields.io/badge/Crypto-AES--256--GCM-8AB4F8?style=for-the-badge&logo=letsencrypt&logoColor=white)

</div>

---

## What Is GripDrop?

**GripDrop** (`v1.0.0`) is a **100% local-network peer-to-peer** file-transfer application for **Android**, **Windows**, and **macOS**, paired with a **React + TypeScript + Vite** project download website (`website/` -> `docs/`).

Drop files into your **Drop Workspace**, pair with a nearby device via **Common Wi-Fi** or **QR Code**, and stream directly over your LAN with **end-to-end AES-256-GCM encryption** — no cloud, no accounts, and no internet connection required.

### Core Capabilities

- **Cross-Platform & Symmetric:** Any device (Android, Windows, macOS) can **Host** or **Join**, **Send** or **Receive**.
- **Familiar Drop Workspace:** Drag-and-drop or multi-file pickers, queue controls (**Open**, **Show in Explorer / Reveal in Finder**, **Remove**, **Previous / Next**), and 4 unified themes (`Graphite`, `Mist`, `Sandstone`, `Sage`).
- **Effortless LAN Pairing:**
  - **Common Wi-Fi Quick Pair:** Discovers nearby peers on the same subnet (`UDP 52820`) with a mutual **Confirm-Tap** check.
  - **QR Code / Link Pairing:** Scan the Host QR code on Android or paste `gripdrop://pair?...` on desktop (`16`-digit code, `10`-minute TTL, lockout after `10` bad attempts).
- **Resilient 4-Stream Transport:** `512 KB` chunking across `4` parallel streams on `TCP 52821`, sliding-window acknowledgments, offset resume, and full **SHA-256** verification before atomic rename to Downloads.
- **Optional Hand Gestures:** Powered locally by **MediaPipe HandLandmarker** (CameraX GPU on Android; localhost WebSocket Python sidecar on `127.0.0.1:52822` on desktop). Raw camera frames stay strictly in local RAM.

---

## Animated Transfer & Gesture Flows

<div align="center">
  <img src="docs/assets/transfer-flow.svg" alt="Animated 4-Stream LAN Transfer Pipeline" width="100%" />
</div>

> Traditional buttons and drag-and-drop always remain available; hand gestures are off by default.

<div align="center">
  <img src="docs/assets/gesture-handoff.svg" alt="Animated Hand Gesture Handoff" width="100%" />
</div>

---

## Platform Comparison

| Feature | Android (Jetpack Compose) | Windows (.NET 8 WPF) | macOS (.NET 8 Avalonia) |
| :--- | :--- | :--- | :--- |
| **Workspace** | Touch-first single-column queue | 2-column desk + drag-and-drop | Sidebar + Finder drag-and-drop |
| **Pairing** | Common Wi-Fi & Camera QR Scanner | Common Wi-Fi & QR Link | Common Wi-Fi & QR Link |
| **Shortcuts** | Touch targets (`40dp–54dp`) | `Ctrl+O`, `Ctrl+Enter`, `Del`, `Ctrl+1..6`, `Ctrl+R` | `⌘O`, `⌘↩`, `⌫`, `⌘1..6` |
| **Hand Gestures** | CameraX `1.4.0` + MediaPipe `0.10.18` | Python sidecar (`windows/GestureSidecar/`) | Python sidecar (`MACBUILD/setup_camera_mac.sh`) |
| **Min Runtime** | Android 8.0 (`minSdk 26`, `targetSdk 34`) | Windows 10/11 64-bit (`.NET 8` self-contained) | Apple Silicon (`osx-arm64`) |

---

## Quick Start & Packaged Builds

- **Website:** Serve the repo root (`python -m http.server 8080 --bind 127.0.0.1`) and open `http://127.0.0.1:8080/` (redirects to [`docs/index.html`](docs/index.html)).
- **Android:** Install [`ANDROIDBUILD/gripdrop-release.apk`](ANDROIDBUILD/gripdrop-release.apk) (`62.0 MB`) or [`ANDROIDBUILD/gripdrop-debug.apk`](ANDROIDBUILD/gripdrop-debug.apk) (`72.3 MB`).
- **Windows:** Publish or run `GRIDROPwindows/GripDrop.exe` (`69.5 MB`, standalone `.NET 8` single-file executable; see [Local Development, Building & Testing](DEVELOPMENT.md)).
- **macOS:** Build via [`.github/workflows/macos-dmg.yml`](.github/workflows/macos-dmg.yml) or [`MACBUILD/package_dmg.sh`](MACBUILD/package_dmg.sh).

For prerequisites, dev servers, unit tests, binary builds, and checksum updates, see **[Local Development, Building & Testing](DEVELOPMENT.md)**. For system design and directory details, see **[Technical Architecture](ARCHITECTURE.md)**.

---

## Security & LAN Boundaries

- **No Server / Zero Relay:** Transfers stay strictly on your local Wi-Fi subnet (`UDP 52820` discovery, `TCP 52821` encrypted data).
- **Session Crypto:** `16`-digit pairing code (`~53` bits entropy) + random salts -> `HKDF-SHA256` -> `AES-256-GCM` with monotonic nonce counters (`REPLAY_DETECTED`). Designed for casual local-network transfers rather than state secrets.
- **Host & Receive Protections:** Single active pairing (`PEER_BUSY`), `10`-minute TTL, lockout after `10` failed attempts, disk pre-check (`size + 10 MB`), filename sanitization, and `SHA-256` verification before atomic save.

---

## Deploying the Website to Vercel

Repository configuration lives in [`vercel.json`](vercel.json) and [`.vercelignore`](.vercelignore):

- **Framework Preset:** `vite` | **Root Directory:** `.` | **Install:** `npm --prefix website ci` | **Build:** `npm --prefix website run build` | **Output:** `docs`
- **Routing:** Hash-based (`#/firewall`, `#/troubleshooting`, `#/readme`), so no server-side path rewrites are needed.
- **Binary Downloads on Vercel:** Since Vercel serves `docs/` cleanly without `ANDROIDBUILD/` or untracked `GRIDROPwindows/`, download buttons automatically link to GitHub Releases unless you set `VITE_ANDROID_APK_URL`, `VITE_ANDROID_DEBUG_APK_URL`, `VITE_WINDOWS_EXE_URL`, or `VITE_RELEASES_URL` (documented in [`website/.env.example`](website/.env.example)).

### Manual Vercel Dashboard Checklist

1. Import `https://github.com/Watson-69/GRIDROP` in Vercel and leave **Root Directory** as `.`.
2. Select your production branch (for example, `main`).
3. Optionally configure `VITE_*` release URL environment variables under **Settings → Environment Variables** and redeploy.
4. Optionally attach a custom domain under **Settings → Domains**.

---

## Documentation Guides

- [Local Development, Building & Testing](DEVELOPMENT.md)
- [Technical Architecture](ARCHITECTURE.md)
- [Firewall & Port Setup](docs/firewall.md)
- [Troubleshooting & Failure Modes](docs/failure-modes.md)
- [Demo Walkthrough](docs/DEMO.md)
- [UI/UX Design Notes](docs/UI_UX_DESIGN.md)
- [Changelog](CHANGELOG.md)
