# GripDrop

> Gesture-theatred, fully-local file transfer between Android and Windows.

GripDrop allows users to send files across the local area network using intuitive hand gestures: open your palm to open the file tray, close your fist over a file card to grab it, carry it to a peer target chip, and open your hand to release and send.

Traditional buttons and drag-and-drop are fully supported at all times and are never removed.

---

## What It Is
- **100% Peer-to-Peer (P2P):** Direct socket connection over the local Wi-Fi / Ethernet network.
- **Symmetric Architecture:** Both Android and Windows devices can act as host or joiner, sender or receiver.
- **On-Device Vision:** MediaPipe HandLandmarker extracts 21 hand landmarks locally on the device (GPU-accelerated on Android, local sidecar on Windows). Raw camera frames never leave the device, are never logged, and are never transmitted.
- **Fast Resilient Transport:** 512 KB chunking, 4 parallel streams, sliding-window acknowledgments, and resume-by-offset.
- **Verified Integrity:** Chunks write to temporary files; full SHA-256 validation occurs before atomic rename to destination.
- **Authenticated & Encrypted:** 16-digit pairing code generates a 256-bit symmetric key via HKDF-SHA256 with mutual peer salts, encrypting chunks with AES-256-GCM (12-byte unique nonces).

---

## What It Is NOT
- **NO Cloud Server:** There is no central server, no relay server, no signaling VPS, and no cloud infrastructure.
- **NO Internet Relay:** GripDrop does not perform NAT traversal, STUN/TURN, or relaying outside the local network. Both devices must be on the same LAN or reachable via direct IP.
- **NO User Accounts:** No sign-ins, no phone numbers, no cloud identity, and no telemetry.
- **NO Cloud Storage:** Files are streamed directly from device storage to device storage.

---

## LAN-Only & Security Limits
> [!WARNING]
> **Security Boundaries & Entropy Notice**
> - **Entropy:** The 16-digit pairing code provides approximately $\approx 53.15\text{ bits}$ of entropy ($\log_2(10^{16}) \approx 53.151$).
> - **Intended Environment:** GripDrop is intended for casual, direct file transfers between trusted personal devices on a local area network. It is **not** intended for high-threat scenarios or state secrets.
> - **Network Scope:** LAN-only. Because there is no relay server, if either device leaves the local network, file transfers cannot initiate or continue.
> - **Brute-Force Protection:** Hosts enforce a 10-minute code time-to-live (TTL), rate-limiting on join attempts, and a permanent lockout after 10 failed code attempts until application restart.

---

## Architecture Overview

```
                      +-----------------------------+
                      |       GripDrop Host         |
                      | (Generates 16-digit code)   |
                      +--------------+--------------+
                                     ^
                                     |  LAN (UDP Broadcast / mDNS)
                                     v  or Manual IP Fallback
                      +--------------+--------------+
                      |       GripDrop Joiner       |
                      |   (Inputs 16-digit code)    |
                      +--------------+--------------+
                                     |
               Direct TCP/TLS or WebSocket Connection (P2P)
                                     |
      [Hello / Salt] <---------------+---------------> [Welcome / Salt]
                                     |
           Both derive AES-256-GCM session key via HKDF-SHA256
                                     |
      [Offer File]   <---------------+---------------> [Accept / Reject]
                                     |
      [4x 512KB Stream Chunks] ------> Sliding Window Acks
                                     |
      [Verify SHA-256] --------------> Atomic Rename to Downloads Folder
```

---

## Repository Layout
```
gripdrop/
  prompt.txt             # Master build prompt and non-negotiable constraints
  plan.md                # Technical design and multi-phase implementation roadmap
  PROGRESS.md            # Active build phase, gates, decisions log, and stubs
  spec/
    protocol.md          # Full wire protocol message specifications and tables
    gestures.md          # Gesture state machine, timing, and anti-flicker spec
    fingerlogic.md       # MediaPipe 21 landmark vector geometry and math rules
    messages.schema.json # JSON Schema (Contract-first source of truth)
  shared/
    generated/           # Generated Kotlin and C# message data models
    fixtures/            # 5 MB test fixture and verified SHA-256 digest
  android/               # Kotlin Jetpack Compose Android client (minSdk 26)
    data/transport/      # UDP/mDNS discovery, socket client/server, crypto
    data/transfer/       # 4-stream chunk pipeline, SAF, MediaStore, Room DB
    gesture/             # CameraX + MediaPipe Tasks Vision (GPU)
    ui/                  # Compose UI (join, tray, history, transfer)
  windows/               # .NET 8 WPF desktop client
    GripDrop.Wpf/        # WPF UI, SQLite history, P2P socket engine
    GestureSidecar/      # Python MediaPipe landmark streaming sidecar
  docs/
    DEMO.md              # 60-second walkthrough script
    failure-modes.md     # Error codes and edge-case handling
    firewall.md          # Windows Firewall and LAN port configuration
```

---

## Running Acceptance Tests (Phase 0)

Ensure Node.js is installed, then run:

```bash
npm test
```

This verifies:
1. `shared/messages.schema.json` is a valid schema and complies with JSON Schema standards.
2. Sample `offer` message strictly validates against the schema.
3. All 16 protocol message definitions validate with sample payloads.
4. Schema rejects invalid and corrupted message shapes (failing-by-design tests).
5. Simulation harness executes an empty transfer sequence (`offer` -> `accept` -> `done`).
6. Binary test fixture `shared/fixtures/5mb.bin` integrity matches `shared/fixtures/sha256.txt`.
