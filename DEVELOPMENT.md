# Local Development, Building & Testing

This guide covers setting up, running, building, and testing every part of the **GripDrop** monorepo locally: the **download website** (`website/` -> `docs/`), **Windows (.NET 8 WPF + Python sidecar)**, **Android (Kotlin + Jetpack Compose)**, **macOS (.NET 8 Avalonia)**, and the **shared protocol/test harness** (`shared/`, `test/`).

---

## Prerequisites

| Component | Required Toolchain / Runtime |
| :--- | :--- |
| **Website & Root Tests** | Node.js `20+` and `npm` (preserving existing `package-lock.json` lockfiles) |
| **Windows & macOS Core/UI** | `.NET 8 SDK` (`8.0.x`) |
| **Android App** | Android SDK (`compileSdk 34`, `minSdk 26`, `targetSdk 34`), Java `17` (or Android Studio JBR used by `gradlew.bat`) |
| **Desktop Hand Gestures (Optional)** | Python `3.10+` with `mediapipe>=0.10.14`, `opencv-python>=4.9.0`, `websockets>=12.0` (`windows/GestureSidecar/requirements.txt`) |
| **macOS Packaging** | macOS host + `hdiutil` (`MACBUILD/package_dmg.sh` or `.github/workflows/macos-dmg.yml`) |

---

## 1. Website (`website/` -> `docs/`)

The download site is built with **React 19**, **TypeScript 5.8**, and **Vite 6.3.5** (`website/`), outputting into `docs/` (`base: './'`, `assetsDir: 'web-assets'`).

### Install & Run Locally

```bash
# Install dependencies cleanly from website/package-lock.json
npm --prefix website ci

# Start Vite dev server (serves SVG assets from website/public/assets/)
npm --prefix website run dev
```

### Type-Check & Production Build

```bash
# Type-check strict TypeScript without emitting JS
npm --prefix website run typecheck

# Clean stale hashed assets (optional on local rebuilds) and build into docs/
npm --prefix website run build

# Preview production build via Vite
npm --prefix website run preview
```

### Full Local Download Verification (`docs/` + `ANDROIDBUILD/` + `GRIDROPwindows/`)

Because the website links to `../ANDROIDBUILD/gripdrop-release.apk`, `../ANDROIDBUILD/gripdrop-debug.apk`, and `../GRIDROPwindows/GripDrop.exe` relative to `docs/`, serve the **repository root** to verify both the site and binary downloads together:

```bash
python -m http.server 8080 --bind 127.0.0.1
```

Then open `http://127.0.0.1:8080/` (root `index.html` redirects to `./docs/`).

### Environment Variables (Optional)

Copy [`website/.env.example`](website/.env.example) to `website/.env.local` (gitignored) only if testing hosted release URL overrides:

- `VITE_ANDROID_APK_URL`
- `VITE_ANDROID_DEBUG_APK_URL`
- `VITE_WINDOWS_EXE_URL`
- `VITE_RELEASES_URL`

---

## 2. Windows Client & .NET 8 Core (`windows/`)

The Windows desktop client (`GripDrop.Wpf`, `net8.0-windows`, `asInvoker` manifest) and shared library (`GripDrop.Core`, `net8.0`) live in [`windows/GripDrop.sln`](windows/GripDrop.sln).

### Run Unit Tests (`51` xUnit tests)

```powershell
# Note: omit --no-restore after running an RID-specific dotnet publish
dotnet test ./windows/GripDrop.sln -m:1 -- xUnit.ParallelizeTestCollections=false
```

### Run WPF App from Source

```powershell
dotnet run --project ./windows/GripDrop.Wpf/GripDrop.Wpf.csproj
```

### Publish Standalone Windows Single-File EXE

`GripDrop.Wpf.csproj` packs the .NET 8 WPF app as a single file while keeping `GestureSidecar/sidecar.py` and `hand_landmarker.task` external (`ExcludeFromSingleFile=true`):

```powershell
$stage = "windows\GripDrop.Wpf\bin\pub_win"
dotnet publish .\windows\GripDrop.Wpf\GripDrop.Wpf.csproj `
  -c Release -r win-x64 --self-contained true `
  -p:PublishSingleFile=true -p:IncludeNativeLibrariesForSelfExtract=true `
  -p:EnableCompressionInSingleFile=true -m:1 -o $stage

Copy-Item "$stage\*" .\GRIDROPwindows\ -Force
Remove-Item ".\GRIDROPwindows\*.pdb" -Force -ErrorAction SilentlyContinue
Remove-Item -Recurse -Force $stage
```

### Optional Windows Python Gesture Sidecar

Desktop camera gestures run out-of-process over `127.0.0.1:52822` (if absent or offline, WPF falls back cleanly to drag-and-drop and buttons):

```powershell
python -m venv windows/GestureSidecar/.venv
windows/GestureSidecar/.venv/Scripts/pip install -r windows/GestureSidecar/requirements.txt
```

---

## 3. Android App (`android/`)

The Android client (`local.gripdrop.android`, `minSdk 26`, `targetSdk 34`, `versionName 1.0.0`) uses Kotlin, Jetpack Compose, Room, CameraX `1.4.0`, MediaPipe `tasks-vision:0.10.18`, and ZXing `3.5.3`.

### Run Unit Tests & Build APKs

```bash
cd android
./gradlew testDebugUnitTest assembleDebug assembleRelease
```

On Windows PowerShell:

```powershell
Push-Location android
.\gradlew.bat testDebugUnitTest assembleDebug assembleRelease
Pop-Location
```

### Sync Packaged APKs to `ANDROIDBUILD/`

```powershell
Copy-Item .\android\app\build\outputs\apk\debug\app-debug.apk .\ANDROIDBUILD\gripdrop-debug.apk -Force
Copy-Item .\android\app\build\outputs\apk\release\app-release.apk .\ANDROIDBUILD\gripdrop-release.apk -Force
```

> Note: `release` in [`android/app/build.gradle.kts`](android/app/build.gradle.kts) uses `signingConfigs.getByName("debug")` so local builds can be sideloaded directly without committing release keystores.

---

## 4. macOS Client (`macos/` & `MACBUILD/`)

[`macos/GripDrop.Mac/GripDrop.Mac.csproj`](macos/GripDrop.Mac/GripDrop.Mac.csproj) uses **Avalonia `11.2.2`** on `.NET 8` and shares `windows/GripDrop.Core`.

### Build Apple Silicon Bundle (`osx-arm64`)

```bash
dotnet publish macos/GripDrop.Mac/GripDrop.Mac.csproj -c Release -r osx-arm64 --self-contained true -o out/arm64
mkdir -p MACBUILD/GripDrop.app/Contents/MacOS MACBUILD/GripDrop.app/Contents/Resources
cp -R out/arm64/* MACBUILD/GripDrop.app/Contents/MacOS/
cp macos/GripDrop.Mac/Info.plist MACBUILD/GripDrop.app/Contents/Info.plist
chmod +x MACBUILD/GripDrop.app/Contents/MacOS/GripDrop
codesign --force --deep --sign - MACBUILD/GripDrop.app
```

Package `.dmg` on macOS:

```bash
./MACBUILD/package_dmg.sh
```

Set up optional macOS gesture Python dependencies (`$HOME/Library/Application Support/GripDrop/venv`):

```bash
./MACBUILD/setup_camera_mac.sh
```

*(GitHub Actions automates this bundle/DMG build on macOS runners via [`.github/workflows/macos-dmg.yml`](.github/workflows/macos-dmg.yml).)*

---

## 5. Shared Protocol Schema & Node Test Harness (`shared/`, `test/`)

The root [`package.json`](package.json) runs schema, fixture, loopback transport, reassembly, and hardening verification (`ajv` + Node test runner).

### Run Root Tests

```bash
npm install
npm test
```

*(Runs `node --test test/*.test.js` across 12 suites / 67 tests. Note: [`test/phase6.test.js`](test/phase6.test.js) currently has one pre-existing signature-string mismatch against `GestureStateMachine.kt`, which now accepts `isMirroredSelfie: Boolean = false`.)*

### Regenerate Kotlin & C# Wire Models

If you modify [`shared/messages.schema.json`](shared/messages.schema.json), regenerate typed models before committing:

```bash
node shared/scripts/generate_types.js
```

---

## 6. Updating Website Artifact Checksums & Metadata

Whenever you rebuild `ANDROIDBUILD/gripdrop-release.apk`, `ANDROIDBUILD/gripdrop-debug.apk`, or `GRIDROPwindows/GripDrop.exe`:

1. Recompute byte sizes and `SHA-256` digests:

```powershell
$files = @('ANDROIDBUILD\gripdrop-release.apk', 'ANDROIDBUILD\gripdrop-debug.apk', 'GRIDROPwindows\GripDrop.exe')
foreach ($f in $files) {
  $item = Get-Item $f
  $hash = (Get-FileHash $f -Algorithm SHA256).Hash
  "$f | bytes=$($item.Length) | sha256=$hash"
}
```

2. Update `sizeBytesLabel`, `sizeShort`, `secondaryLabel`, and `sha256` in [`website/src/data/artifacts.ts`](website/src/data/artifacts.ts).
3. Run `npm --prefix website run typecheck` and `npm --prefix website run build` to refresh `docs/`.
