# GripDrop Architecture

This document describes the verified implementation currently in the repository across the **download website** (`website/` -> `docs/`) and the **GripDrop P2P clients** (`android/`, `windows/`, `macos/`, `shared/`).

---

## 1. Repository Map

| Path | Role | Runtime / Stack |
| :--- | :--- | :--- |
| `website/` | Download & documentation website source | React `19`, TypeScript `5.8`, Vite `6.3.5`, `lucide-react` |
| `docs/` | Built static site (`index.html`, `web-assets/`, `assets/`) + Markdown guides | Static HTML/CSS/JS + SVG + Markdown |
| `index.html` | Root redirect page (`./` -> `./docs/`) for local/repo-root HTTP servers | Static HTML + inline script |
| `vercel.json` | Vercel build instructions (`npm --prefix website ci`, `build`, `outputDirectory: "docs"`) | Vercel JSON config |
| `.vercelignore` | Excludes native app sources, tests, and heavy binary directories from Vercel uploads | Vercel ignore rules |
| `android/` | Android peer client with CameraX + MediaPipe GPU hand tracking | Kotlin, Jetpack Compose, Room, ZXing |
| `windows/` | `.NET 8` shared Core, 51 xUnit tests, WPF desktop UI, Python MediaPipe sidecar | C# (`.NET 8`), Python `3.x` |
| `macos/` | macOS desktop UI sharing `GripDrop.Core` | C# (`.NET 8`), Avalonia UI (`osx-arm64`) |
| `shared/` | Single-source protocol schema (`messages.schema.json`), generated Kotlin/C# types, Node reference modules & test fixtures | JSON Schema, Node.js |
| `spec/` | Wire protocol, gesture state machine, and finger geometry specifications | Markdown |
| `test/` | Cross-phase verification & schema harness (`node --test test/*.test.js`) | Node test runner + `ajv` |
| `ANDROIDBUILD/` | Packaged Android release and debug APKs tracked in Git | `.apk` binaries |
| `GRIDROPwindows/` | Published single-file `GripDrop.exe` (`69.5 MB`) + `GestureSidecar` tracked in Git | `.exe` + Python sidecar + `.task` model |
| `MACBUILD/` | Shell scripts for macOS `.dmg` creation & camera venv setup (+ local `.app` output) | Bash scripts |

---

## 2. Website Architecture (`website/` -> `docs/`)

### Entry Points & Build Pipeline

1. **HTML Entry:** [`website/index.html`](website/index.html) loads `/src/main.tsx`.
2. **React Mount:** [`website/src/main.tsx`](website/src/main.tsx) mounts `<App />` inside React `StrictMode` into `#root` and imports `./index.css`.
3. **Vite Build:** [`website/vite.config.ts`](website/vite.config.ts) sets:
   - `base: './'` (relative asset URLs so the built site works under `/docs/`, repo root, or Vercel root)
   - `build.outDir: '../docs'`
   - `build.assetsDir: 'web-assets'`
   - `build.emptyOutDir: false` (preserves `docs/assets/hero-banner.svg` and Markdown files in `docs/`)
4. **Public Assets:** [`website/public/assets/`](website/public/assets/) contains `gripdrop-icon.svg`, `transfer-flow.svg`, and `gesture-handoff.svg` so Vite serves `./assets/*.svg` during `vite dev` and copies them into `docs/assets/` during `vite build`.

### Routing & Navigation

Routing in [`website/src/App.tsx`](website/src/App.tsx) uses client-side **hash routes** parsed by `parseHashRoute(window.location.hash)`:

| Hash | Route State | Rendered View |
| :--- | :--- | :--- |
| `#/` or empty | `home` | `Hero`, `Features`, `Downloads` |
| `#overview`, `#features`, `#downloads` | `home` + anchor scroll | Smooth scroll to matching section ID |
| `#/firewall` | `firewall` | `DocPages` (`Firewall & Wi-Fi Setup`, port table, PowerShell script) |
| `#/troubleshooting` | `troubleshooting` | `DocPages` (`Troubleshooting & Error Recovery`) |
| `#/readme` | `readme` | `DocPages` (`GripDrop Architecture & Specs`) |

Because all client routes use hashes (`#/...`), Vercel and static hosts do **not** require server-side URL rewrite rules.

### Component Responsibilities

- **`Preloader` ([`Preloader.tsx`](website/src/components/Preloader.tsx)):** Full-screen `10×6` (60-tile) staggered pixel-grid overlay with ambient radial glow, emblem, and `1.15s` animated progress hairline (`HOLD_BEFORE_PEEL_MS = 1150ms`, `PEEL_CLEANUP_MS = 740ms`). Supports `Escape`/click instant dismiss (`220ms`), footer replay via `replayKey`, and automatic skip when `prefers-reduced-motion: reduce` matches.
- **`Header` ([`Header.tsx`](website/src/components/Header.tsx)):** Sticky blurred header driven by a single `NAV_ITEMS` table for both desktop links and the collapsible mobile menu.
- **`Hero` ([`Hero.tsx`](website/src/components/Hero.tsx)):** Introduces GripDrop, links primary Android/Windows CTAs, and renders an interactive FLIP-animated Drop Workspace preview switching between `Mobile`, `Laptop`, and `macOS` layouts (`useLayoutEffect` + Web Animations API).
- **`Features` ([`Features.tsx`](website/src/components/Features.tsx)):** 4-card architectural grid backed by `FEATURES` plus an expandable MediaPipe gesture workflow disclosure panel.
- **`Downloads` ([`Downloads.tsx`](website/src/components/Downloads.tsx)):** Renders platform cards from `ARTIFACTS` showing exact version, requirements, byte sizes, copyable SHA-256 digests (via shared [`useCopyFeedback`](website/src/hooks/useCopyFeedback.ts) hook), installation steps, and honest fallback to GitHub Releases when a binary is absent on the current host.
- **`DocPages` ([`DocPages.tsx`](website/src/components/DocPages.tsx)):** Renders `/firewall`, `/troubleshooting`, and `/readme` views with copyable Windows Firewall PowerShell commands.
- **`SpotlightCard` ([`SpotlightCard.tsx`](website/src/components/SpotlightCard.tsx)) & `Footer` ([`Footer.tsx`](website/src/components/Footer.tsx)):** Pointer-tracking CSS custom-property card glow (`--mx`, `--my`) and compact footer with intro replay and doc links.

### Styling

All styles live in [`website/src/index.css`](website/src/index.css) using CSS custom properties (`--bg: #111317`, `--surface: #171a21`, `--elevated: #1e222b`, `--accent: #8ab4f8`), mobile-first breakpoints (`720px`, `980px`), GPU-composited preloader tiles (`will-change: opacity, transform`), and a `@media (prefers-reduced-motion: reduce)` override.

### Request & Download Resolution Flow

```text
Visitor opens http://localhost:8080/          ──▶ Root index.html redirects to ./docs/
Visitor opens Vercel deployment root (/)      ──▶ Vercel serves docs/index.html directly

On load in App.tsx:
  1. Checks protocol: non-HTTP file:// defaults availability to 'local'.
  2. For each entry in ARTIFACTS (website/src/data/artifacts.ts):
     ├─ If primaryHref starts with http(s):// (via VITE_* env override):
     │    marks 'local' directly (avoids cross-origin HEAD/CORS failure).
     └─ If primaryHref is a relative path (../ANDROIDBUILD/*.apk, ../GRIDROPwindows/GripDrop.exe):
          sends fetch(primaryHref, { method: 'HEAD' }).
          ├─ 2xx response ──▶ 'local' (serves relative local binary with <a download>)
          └─ 404 / error  ──▶ 'remote' (uses hostedFallbackHref on GitHub raw/main)
```

---

## 3. Application & Protocol Architecture (`android/`, `windows/`, `macos/`, `shared/`)

### Contract-First Wire Schema (`shared/`)

- Message structures live in `shared/messages.schema.json`.
- Code generation (`shared/scripts/generate_types.js`) emits aligned Kotlin (`Messages.kt`) and C# (`Messages.cs`) definitions so Android, Windows, and macOS share one wire contract.
- Node reference implementations in `shared/transport/` (`discovery.js`, `host.js`, `joiner.js`, `crypto.js`, `connection.js`, `transfer.js`) mirror the production clients and back the root `npm test` suite.

### Direct LAN Transport & Cryptography

- **Symmetric Peers:** No backend server, relay, or cloud service exists. Every client can Host or Join.
- **Discovery (`UDP 52820`):** Broadcast/mDNS peer announcements carrying device metadata (`name`, `ip`, `port`, `fingerprint`), with Manual IP fallback when routers enforce AP Client Isolation.
- **Data & Control (`TCP 52821`):** Direct peer connection carrying control frames and encrypted `512 KB` file chunks across `4` parallel streams with sliding-window ACKs and byte-offset resume.
- **Encryption:** Pairing exchanges a `16`-digit code (`10`-minute TTL, `10`-attempt permanent lockout per session) and per-device random salts, deriving an `AES-256-GCM` session key via `HKDF-SHA256` (`info="gripdrop-v1"`). Frames carry monotonic 64-bit counters per peer role to reject replay/reflection (`REPLAY_DETECTED`).
- **Integrity:** Incoming files write to temporary files with filename sanitization and disk pre-checks (`size + 10 MB`), verifying full `SHA-256` digests prior to atomic move into OS Downloads.

### Native Client Structure

- **Windows (`windows/`):**
  - `GripDrop.Core`: Shared `.NET 8` library containing crypto, discovery, transfer, SQLite history, and the `GestureStateMachine` (`IGestureStateSink` seam).
  - `GripDrop.Wpf`: WPF UI running under `asInvoker` (non-admin), featuring `LiquidGlassPreloader` and drag-and-drop workspace controls.
  - `GestureSidecar`: Optional Python OpenCV + MediaPipe WebSocket server (`127.0.0.1:52822`) with clean UI notice fallback if offline.
- **macOS (`macos/GripDrop.Mac/`):**
  - Avalonia desktop client (`osx-arm64`) referencing `GripDrop.Core` and reusing the same protocol, crypto, and sidecar contract.
- **Android (`android/`):**
  - Kotlin + Jetpack Compose (`minSdk 26`, `targetSdk 34`) using Room persistence, `TransferForegroundService`, CameraX + MediaPipe GPU (`LiquidGlassPreloader` overlaid over pre-composed `Scaffold` in `MainActivity.kt`), and ZXing QR scanning.

---

## 4. Boundaries & Conventions to Preserve

1. **Zero Server Boundary:** Never introduce external APIs, analytics beacons, or cloud relays into the P2P transfer clients.
2. **Non-Admin Desktop Execution:** Preserve `asInvoker` in `windows/GripDrop.Wpf/app.manifest`; firewall elevation remains manual/user-approved.
3. **Optional Vision / Local RAM Only:** Camera landmarks remain strictly in memory (`LandmarkFrame` seam); manual buttons and drag-and-drop must always remain complete without a camera.
4. **Honest Artifact Availability:** Keep `ARTIFACTS` byte sizes and `SHA-256` hashes synchronized with the real built binaries, and preserve fallback links when static hosts do not serve the binaries locally.
5. **Hash Routing & Relative `base: './'`:** Preserve `base: './'` in `website/vite.config.ts` and hash routing (`#/...`) unless server-side rewrites are deliberately added for both GitHub Pages (`docs/`) and Vercel.
