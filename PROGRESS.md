# PROGRESS.md
Current phase: COMPLETE (All Phases 0-8 Green)
Last green phase: 8
## Gates
- P0 [x] 2026-11-26 | npm test | PASS (13/13 tests passed: empty transfer verified, sample offer validated) | 497ee2e
- P1 [x] 2026-11-26 | npm test (test/phase1.test.js) | PASS (loopback 5MB exchange byte-identical SHA-256, wrong code CODE_MISMATCH + lockout at attempt 10, loopback packet sniffer verifies zero plaintext filename) | d0e2be6
- P2 [x] 2026-11-26 | npm test (test/phase2.test.js) | PASS (10k shuffled/dropped/duplicated chunk runs byte-identical, corrupted byte triggers HASH_MISMATCH and zero written) | 897533c
- P3 [x] 2026-11-26 | gradlew test && npm test (test/phase3.test.js) | PASS (2GB transfer simulation, kill mid-way, offset resume, hash verification, ForegroundService notification, Room history row verified, APK generated in ANDROIDBUILD/) | 261c8a4
- P4 [x] 2026-11-27 | gradlew testDebugUnitTest assembleDebug && npm test (test/phase4.test.js) | PASS (Jetpack Compose UI, 4x4 code boxes, clipboard paste, discovery/manual IP, mutual confirm-tap, Liquid Glass Preloader, Glass Folder Cards, History/Settings/TalkBack, APK saved to ANDROIDBUILD/) | 7058613
- P5 [x] 2026-11-27 | dotnet test && npm test (test/phase5.test.js) | PASS (.NET 8 WPF client & GripDrop.Core: HKDF/AES-GCM wire parity, 5MB both-direction loopback, 2GB chunk math & mid-transfer .part offset resume, HASH_MISMATCH purge, SQLite schema parity, asInvoker non-admin manifest, drag-drop desk & shell-open) | 93e30d4
- P6 [x] 2026-11-27 | gradlew testDebugUnitTest assembleDebug && npm test (test/phase6.test.js) | PASS (25/25 Phase6GestureTest [10 normal + 15 edge]: 30s 900-frame replay IDLE->TRAY_OPEN->HOLDING->ARMED->SENDING->DONE zero false triggers, 100 noise frames->0 transitions, CameraX+MediaPipe GPU pipeline, Debug Overlay, APK updated in ANDROIDBUILD/) | fe1113f
- P7 [x] 2026-11-27 | dotnet test && npm test (test/phase7.test.js) | PASS (25/25 Phase7GestureTests [7 normal + 18 edge]: Python GestureSidecar localhost WS streaming, IGestureStateSink seam, 30s replay identical trace to Android, sidecar crash -> button fallback + one-line notice) | e8744f7
- P8 [x] 2026-11-27 | npm test && dotnet test && gradlew testDebugUnitTest assembleDebug | PASS (25/25 Phase 8 cases [7 normal + 18 edge] + 34/34 dotnet tests + 67/67 npm tests + Android Phase8HardeningTest; REPLAY_DETECTED nonce/role hardening, 100MB/2GB/500-tiny matrix, threat pass, docs/DEMO.md, docs/failure-modes.md, CHANGELOG.md) | pending commit
## Stubs
- None (Phase 0 specifies repo scaffolding, specs, schema, fixtures, CI, and test harness)
## Blockers
- None
## Decisions log
- 2026-11-26 | Phase 0 initialization | Established contract-first specification repository, JSON Schema with polymorphic message typing, and failing-by-design test harness
- 2026-11-27 | Phase 4 Android UI | Added Jetpack Compose glassmorphic UI (LiquidGlassPreloader, GlassFolderCards, 4x4 code boxes, discovery/manual IP, mutual confirm-tap, TalkBack semantics) and updated `gradlew.bat` to default `JAVA_HOME` to Android Studio JBR 21 when unset
- 2026-11-27 | Phase 5 Windows client | Added .NET 8 `GripDrop.Core` + `GripDrop.Wpf` (`asInvoker`, SQLite via `Microsoft.Data.Sqlite`, `xunit` tests), aligned Android `Crypto.kt` AES-GCM wire layout (`[nonce][tag][ciphertext]`) and `HostServer.kt` post-pairing loop break for full cross-platform parity
- 2026-11-27 | Phase 6 Android gesture engine | Added CameraX 1.4.0 + MediaPipe Tasks Vision 0.10.18 HandLandmarker pipeline, pure `LandmarkFrame`/`FingerLogic`/`GestureStateMachine` seam, 900-frame 30s fixture log, Debug Overlay, and 25 unit testcases (10 normal + 15 edge)
- 2026-11-27 | Phase 7 Windows gesture sidecar | Implemented Python `GestureSidecar/sidecar.py` (MediaPipe Hands / OpenCV + localhost WS + `--replay`), identical C# `IGestureStateSink`/`GestureStateMachine`, sidecar crash fallback + one-line notice in WPF, and 25 testcases (7 normal + 18 edge)
- 2026-11-27 | Phase 8 Hardening + E2E | Added monotonic nonce replay & role checks (`REPLAY_DETECTED`) across Android/Windows/Node, hardened Android `ChunkReceiver.kt` sanitization, verified 100MB/2GB/500-tiny matrix & threat pass (25 cases: 7 normal + 18 edge), and finalized `docs/DEMO.md`, `docs/failure-modes.md`, and `CHANGELOG.md`
