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

## Security & LAN Boundaries

- **No Server / Zero Relay:** Transfers never leave the local Wi-Fi subnet (`UDP 52820` discovery, `TCP 52821` encrypted data). There is no relay if you leave the LAN.
- **Session Crypto:** `16`-digit code (`~53` bits entropy) + random per-device salts -> `HKDF-SHA256` (`info="gripdrop-v1"`) -> `AES-256-GCM` with monotonic 64-bit nonce counters (`REPLAY_DETECTED`). Designed for casual local-network use rather than state secrets.
- **Host Protections:** Single active pairing (`PEER_BUSY`), `10`-minute pairing TTL, rate limiting, and permanent lockout after `10` bad attempts until Host restart.
- **Receive-Side Safety:** Disk pre-check (`fileSize + 10 MB`), filename sanitization against path traversal, executable extension quarantine, and `.tmp` SHA-256 verification before atomic save.

---

## Repository Layout

```text
GRIPDROP/
├── website/                 # Download site source (React 19, TypeScript 5.8, Vite 6)
│   ├── public/assets/       # SVG diagrams & icon served in dev and copied on build
│   ├── src/
│   │   ├── components/      # Preloader, Header, Hero, Features, Downloads, DocPages, Footer
│   │   ├── data/artifacts.ts# Build versions, sizes, SHA-256 digests & env overrides
│   │   └── hooks/           # Shared UI hooks (useCopyFeedback)
│   └── .env.example         # Optional external release URL overrides for static hosts
├── docs/                    # Built static website output (index.html, web-assets/) + guides
├── index.html               # Root redirect entry (./ -> ./docs/) for repo-root HTTP servers
├── vercel.json              # Vercel build/output configuration (Vite -> docs/)
├── .vercelignore            # Excludes heavy native/binary folders from Vercel uploads
├── android/                 # Kotlin Jetpack Compose Android app
├── windows/                 # .NET 8 solution (GripDrop.Core, GripDrop.Core.Tests, GripDrop.Wpf, GestureSidecar)
├── macos/                   # .NET 8 Avalonia macOS app (shares GripDrop.Core)
├── shared/                  # JSON Schema (messages.schema.json), generated Kotlin/C# types, Node CLI & fixtures
├── spec/                    # Protocol, gesture state machine, and finger-math specs
├── test/                    # Node test runner suites validating schema, fixtures & protocol parity
├── ANDROIDBUILD/            # Compiled Android APKs (release & debug, tracked in Git)
├── GRIDROPwindows/          # Local published Windows single-file EXE + GestureSidecar (untracked by Git)
└── MACBUILD/                # macOS DMG/camera helper scripts (+ local GripDrop.app output)
```

---

## Prerequisites

- **Website (`website/`) & Root Test Harness (`test/`):** Node.js `20+` and `npm`
- **Windows Desktop (`windows/`):** `.NET 8 SDK` (`8.0.x`), optional Python `3.10+` with packages in [`windows/GestureSidecar/requirements.txt`](windows/GestureSidecar/requirements.txt) for desktop hand tracking
- **Android (`android/`):** Android SDK (`compileSdk 34`, `minSdk 26`), Java `17` (or Android Studio JBR configured via `gradlew.bat`)
- **macOS (`macos/`):** `.NET 8 SDK` (`osx-arm64`), Apple Xcode Command Line Tools / `hdiutil` for `.dmg` packaging

---

## Local Development, Building & Testing

### 1. Website (`website/` -> `docs/`)

```bash
# Install website dependencies using the existing lockfile
npm --prefix website ci

# Start local Vite dev server (serves website/public/assets/)
npm --prefix website run dev

# Type-check TypeScript
npm --prefix website run typecheck

# Production build (runs tsc -b && vite build -> outputs into docs/)
npm --prefix website run build

# Preview production build
npm --prefix website run preview
```

To test the built `docs/` output together with local `ANDROIDBUILD/` and `GRIDROPwindows/` downloads from the repository root:

```bash
python -m http.server 8080 --bind 127.0.0.1
# Open http://127.0.0.1:8080/ (redirects to /docs/)
```

### 2. .NET Core & Windows Executable

```powershell
# Run all 51 Core + Gesture xUnit tests
dotnet test ./windows/GripDrop.sln -m:1 -- xUnit.ParallelizeTestCollections=false

# Publish standalone self-contained single-file Windows EXE into GRIDROPwindows/
dotnet publish ./windows/GripDrop.Wpf/GripDrop.Wpf.csproj `
  -c Release -r win-x64 --self-contained true `
  -p:PublishSingleFile=true -p:IncludeNativeLibrariesForSelfExtract=true `
  -p:EnableCompressionInSingleFile=true -m:1 -o ./GRIDROPwindows
```

### 3. Android Unit Tests & APKs

```bash
cd android
./gradlew testDebugUnitTest assembleDebug assembleRelease
# Windows PowerShell: .\gradlew.bat testDebugUnitTest assembleDebug assembleRelease
```

Copy outputs to [`ANDROIDBUILD/`](ANDROIDBUILD/) when updating packaged binaries:
- `android/app/build/outputs/apk/release/app-release.apk` -> `ANDROIDBUILD/gripdrop-release.apk`
- `android/app/build/outputs/apk/debug/app-debug.apk` -> `ANDROIDBUILD/gripdrop-debug.apk`

> Note: `release` currently uses `signingConfigs.getByName("debug")` in [`android/app/build.gradle.kts`](android/app/build.gradle.kts) for direct sideloading without committing release keystores.

### 4. Root Schema & Harness Tests

```bash
npm install
npm test
```

> Note: [`test/phase6.test.js`](test/phase6.test.js) currently has one pre-existing assertion mismatch against `GestureStateMachine.kt` (`processFrame` now takes an optional `isMirroredSelfie: Boolean = false` parameter). All other 66/67 Node tests pass.

---

## Release Artifacts & Updating Download Metadata

The website reads artifact metadata (`version`, byte size labels, `SHA-256` digests, and default hrefs) from [`website/src/data/artifacts.ts`](website/src/data/artifacts.ts):

- **Default local paths:**
  - Android Release APK: `../ANDROIDBUILD/gripdrop-release.apk` (`65,022,402` bytes / `62.0 MB`)
  - Android Debug APK: `../ANDROIDBUILD/gripdrop-debug.apk` (`75,864,084` bytes / `72.3 MB`)
  - Windows x64 EXE: `../GRIDROPwindows/GripDrop.exe` (`72,833,949` bytes / `69.5 MB`)
- **Updating metadata after rebuilding binaries:**
  ```powershell
  Get-FileHash .\ANDROIDBUILD\gripdrop-release.apk, .\ANDROIDBUILD\gripdrop-debug.apk, .\GRIDROPwindows\GripDrop.exe -Algorithm SHA256
  Get-Item .\ANDROIDBUILD\gripdrop-release.apk, .\ANDROIDBUILD\gripdrop-debug.apk, .\GRIDROPwindows\GripDrop.exe | Select-Object Name, Length
  ```
  Update the matching byte counts, MB labels, and `sha256` fields in [`website/src/data/artifacts.ts`](website/src/data/artifacts.ts), then rebuild with `npm --prefix website run build`.

### Optional Environment Variables (`website/.env.example`)

All variables are **optional** and client-safe (no secrets). When unset, download buttons resolve against local relative paths (`../ANDROIDBUILD/...`, `../GRIDROPwindows/GripDrop.exe`):

| Variable | Purpose |
| :--- | :--- |
| `VITE_ANDROID_APK_URL` | Hosted URL for `GripDrop-1.0.0-android.apk` (for example, GitHub Releases) |
| `VITE_ANDROID_DEBUG_APK_URL` | Hosted URL for `GripDrop-1.0.0-android-debug.apk` |
| `VITE_WINDOWS_EXE_URL` | Hosted URL for `GripDrop-1.0.0-win-x64.exe` |
| `VITE_RELEASES_URL` | Fallback Releases page URL (defaults to `https://github.com/Watson-69/GRIDROP/releases`) |

---

## Deploying the Website to Vercel

Repository-level config is already provided in [`vercel.json`](vercel.json) and [`.vercelignore`](.vercelignore):

- **Framework Preset:** `vite`
- **Root Directory:** `.` (repository root)
- **Install Command:** `npm --prefix website ci`
- **Build Command:** `npm --prefix website run build`
- **Output Directory:** `docs`
- **Routing:** Hash-based (`#/firewall`, `#/troubleshooting`, `#/readme`), so no server-side path rewrites are needed.

### Important Note on Binaries (`ANDROIDBUILD/` & `GRIDROPwindows/`)

Because Vercel deploys only the `docs/` output directory (and `GripDrop.exe` at `69.5 MB` + APKs at `62–72 MB` exceed practical static website bundle handling, while `GRIDROPwindows/` is not tracked in Git), relative `../ANDROIDBUILD/...` and `../GRIDROPwindows/GripDrop.exe` paths return `404` on Vercel unless overridden. When hosted without overrides, the site automatically switches primary CTAs to link to GitHub Releases instead of broken file paths.

To serve direct APK/EXE downloads from Vercel:
1. Upload the APK and EXE artifacts to a **GitHub Release** on `Watson-69/GRIDROP` (or external object storage).
2. In the **Vercel Dashboard → Project → Settings → Environment Variables**, set `VITE_ANDROID_APK_URL`, `VITE_ANDROID_DEBUG_APK_URL`, and `VITE_WINDOWS_EXE_URL` to those asset URLs (see [`website/.env.example`](website/.env.example)).
3. Trigger a redeploy so Vite bakes those URLs into `docs/`.

### Manual Vercel Dashboard Checklist

1. Import `https://github.com/Watson-69/GRIDROP` in the Vercel Dashboard.
2. Leave **Root Directory** as `.` (repository root) so [`vercel.json`](vercel.json) applies automatically.
3. Choose your production branch (for example, `main`).
4. Optionally add `VITE_*` release URL environment variables under **Settings → Environment Variables**.
5. Optionally attach your custom domain under **Settings → Domains**.

---

## Documentation Guides

- [Local Development, Building & Testing](DEVELOPMENT.md)
- [Technical Architecture](ARCHITECTURE.md)
- [Firewall & Port Setup](docs/firewall.md)
- [Troubleshooting & Failure Modes](docs/failure-modes.md)
- [Demo Walkthrough](docs/DEMO.md)
- [UI/UX Design Notes](docs/UI_UX_DESIGN.md)
- [Changelog](CHANGELOG.md)
