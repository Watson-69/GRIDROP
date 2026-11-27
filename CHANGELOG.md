# Changelog

All notable changes to **GripDrop** (Serverless Android <-> Windows P2P Gesture-Theatred File Transfer) are documented in this file.

## [1.0.0] - 2026-11-27

### Phase 8 — Hardening, Security Audit & E2E Matrix
- Added strict monotonic encrypted nonce counter & peer-role verification (`REPLAY_DETECTED`) across Android (`SocketConnection.kt`), Windows (`SocketConnection.cs`), and Node.js (`connection.js`) to block packet replay and reflection attacks.
- Hardened Android `ChunkReceiver.kt` with `sanitizeFilename`, path traversal stripping, offset bounds checks, and executable extension quarantining (matching Windows `ChunkReceiver.cs`).
- Verified E2E matrix (`A<->A`, `A<->W`, `W<->W` x `{host, join}` x `{100 MB, 2 GB, 500 tiny files}`) via loopback and virtual stream benchmarks, memory flatness over 2 GB streaming, and threat pass tests.
- Updated `docs/DEMO.md` and `docs/failure-modes.md` with complete 60-second demo script, `--loopback` verification, and known failure recovery.

### Phase 7 — Windows Gesture Sidecar
- Added Python `windows/GestureSidecar/sidecar.py` (OpenCV + MediaPipe Hands + localhost WebSocket on `127.0.0.1:52822`) with `--replay` and `--simulate-crash-after` support.
- Added C# `IGestureStateSink`, `FingerLogic`, and `GestureStateMachine` matching Android state transitions bit-for-bit, plus `SidecarWebSocketClient` with automatic button/drag-and-drop fallback and one-line user notice on sidecar exit/crash.

### Phase 6 — Android Gesture Engine
- Implemented `LandmarkFrame`, `FingerLogic`, and `GestureStateMachine` (pure input seam decoupled from CameraX) with 8/10 frame stability, 500 ms cooldown, 400 ms open-palm hold, 2,000 ms no-hand timeout, and $\alpha = 0.25$ LERP smoothing.
- Integrated `CameraGesturePipeline` (CameraX 1.4.0 + MediaPipe Tasks Vision 0.10.18 HandLandmarker GPU), `GestureDebugOverlay`, and committed 900-frame 30s fixture log (`shared/fixtures/gesture_log_30s.json`).

### Phase 5 — Windows Client (.NET 8 WPF)
- Built `GripDrop.Core` and `GripDrop.Wpf` desktop client with `asInvoker` manifest (zero admin rights), drag-and-drop onto frosted glass desk (`GlassFolderCards`), `LiquidGlassPreloader`, 4x4 pairing codes, SQLite history matching Android Room schema, and Shell-Open.

### Phase 4 — Android UI (Jetpack Compose)
- Built frosted glass Material 3 UI (`LiquidGlassPreloader`, `GlassFolderCards`, `CodeDisplay4x4`, `CodeInput4x4` with paste, discovery chips + manual IP, mutual confirm-tap dialogs, transfer ring with speed/ETA, Room history tabs/search/filters, Settings with Gesture toggle OFF by default, TalkBack semantics).

### Phase 3 — Android Transfer Core
- Implemented Room persistence, SAF document streaming, 4-parallel sliding-window ACKs, offset resume, SHA-256 verification before MediaStore Downloads save, `FileProvider` sharing, and `TransferForegroundService`.

### Phase 2 — Shared Protocol Library & Fuzzing
- Generated contract-first Kotlin (`Messages.kt`) and C# (`Messages.cs`) models from `shared/messages.schema.json` and fuzz-tested 10,000 out-of-order/dropped/duplicated chunk runs.

### Phase 1 — Transport Core (Discovery, Direct P2P, Crypto)
- Implemented UDP port `52820` broadcast discovery, TCP port `52821` / `--loopback` framing, HKDF-SHA256 key derivation (`gripdrop-v1`), AES-256-GCM chunk framing, 10-minute code TTL, single pairing, and 10-attempt lockout.

### Phase 0 — Repository, Specs, Schema & CI
- Created protocol, gesture, and finger-logic specifications, JSON Schema (`shared/messages.schema.json`), 5 MB binary fixture, and automated CI test harness.
