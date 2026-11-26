# GripDrop — Engineering Architecture & Implementation Plan

## 1. System Philosophy & Decided Defaults
- **100% Serverless Peer-to-Peer:** Absolutely no central relay, cloud server, signaling server, or external service.
- **Symmetric Peers:** Both Android and Windows implement identical protocol state machines. Either peer can host or join, send or receive.
- **Contract-First Source of Truth:** `shared/messages.schema.json` is the sole authority for wire messages. Kotlin and C# models are strictly code-generated or mapped directly from this schema.
- **Decided Constants:**
  - Chunk Size: `524,288 bytes` (512 KB)
  - Parallel Streams: `4`
  - Code Format: `16 decimal digits` (rendered in 4x4 blocks)
  - Code TTL: `600 seconds` (10 minutes)
  - Max Code Attempts: `10` before permanent lockout until restart
  - HKDF Info: `"gripdrop-v1"`
  - Cipher: `AES-256-GCM` with 12-byte nonces incremented deterministically
  - Sliding Window: Acknowledgment by `(seq, offset)` tuple

---

## 2. Component Architecture

### A. Discovery Layer
1. **UDP Broadcast:**
   - Broadcast packet sent on LAN port `52820`
   - Payload: JSON `{ "name": string, "ip": string, "port": number, "fingerprint": string }`
2. **mDNS (ZeroConf):**
   - Service type: `_gripdrop._tcp.local.`
   - TXT records: `name`, `fingerprint`
3. **Manual IP Fallback:**
   - Direct connection to `ip:port` for networks blocking broadcast / multicast.
4. **Dev Loopback Mode:**
   - `--loopback` flag for multi-instance local development on `127.0.0.1` without broadcast.

### B. Security & Cryptography Engine
- **Pairing Code:** 16 decimal digits randomly generated on host.
- **Handshake Exchange:**
  - Joiner sends `hello` with `devId`, `name`, and 32-byte `salt` (hex-encoded).
  - Host returns `welcome` with `devId`, `name`, 32-byte `salt`, and `codeTtlSec`.
  - Both users must tap **Confirm** on their screen to proceed to code entry.
- **Key Derivation:**
  $$\text{IKM} = \text{16-digit ASCII code}$$
  $$\text{Salt} = \text{HostSalt} \oplus \text{JoinerSalt (or SHA-256(HostSalt || JoinerSalt))}$$
  $$\text{PRK} = \text{HKDF-Extract}(\text{Salt}, \text{IKM})$$
  $$\text{Key} = \text{HKDF-Expand}(\text{PRK}, \text{"gripdrop-v1"}, 32)$$
- **Framing & AEAD:**
  - Each chunk or control message on wire is framed with 4-byte length prefix.
  - Chunk payload encrypted using AES-256-GCM with 96-bit nonce derived from counter.

### C. Transfer Pipeline & Storage
- **Sending:**
  - Compute file SHA-256 before or on-the-fly.
  - Divide file into $N$ chunks of 512 KB.
  - Dispatch chunks across 4 concurrent coroutine/task workers.
  - Maintain sliding window buffer of unacknowledged sequence numbers.
- **Receiving:**
  - Validate filename (strip path traversal `../`, check length $< 255$, inspect extension).
  - Ensure disk space exceeds `offer.size + 10MB`.
  - Write incoming chunks directly to `<Downloads>/.gripdrop_<fileId>.tmp` at calculated offsets.
  - Upon receiving all chunks, stream `.tmp` file through SHA-256 digest engine.
  - If digest matches `offer.sha256`, atomically rename to destination filename.
  - If mismatch, discard temporary file and dispatch `error(code="HASH_MISMATCH")`.

### D. Gesture State Machine
```
   +-------------------------------------------------------------+
   |                            IDLE                             |
   +-------------------------------------------------------------+
                                  |
           Palm open facing camera, held for 400ms (stable 8/10 frames)
                                  v
   +-------------------------------------------------------------+
   |                          TRAY_OPEN                          |
   +-------------------------------------------------------------+
                                  |
                 Close fist over target file card
                                  v
   +-------------------------------------------------------------+
   |                           HOLDING                           |
   +-------------------------------------------------------------+
          |                       |
      Hand moves             Enters send zone (top half / peer chip)
          |                       v
   (lerp card position)   +--------------------------------------+
          |               |                ARMED                 |
          +-------------> +--------------------------------------+
                                  |
                              Open palm
                                  v
                          +---------------+
                          |    SENDING    |
                          +---------------+
                                  |
                            Transfer done
                                  v
                          +---------------+
                          |     DONE      |
                          +---------------+
                                  |
                                  v
                          [Return to IDLE]

   * Any state: No hand detected for 2,000 ms -> Return to IDLE
   * 500 ms cooldown after every accepted state transition
```

---

## 3. Database Schema (Room & SQLite)
```sql
CREATE TABLE transfers (
    id TEXT PRIMARY KEY NOT NULL,
    dir TEXT NOT NULL CHECK(dir IN ('send', 'receive')),
    peer TEXT NOT NULL,
    name TEXT NOT NULL,
    mime TEXT NOT NULL,
    size INTEGER NOT NULL,
    sha256 TEXT NOT NULL,
    status TEXT NOT NULL CHECK(status IN ('queued', 'sending', 'paused', 'done', 'failed')),
    pct REAL NOT NULL DEFAULT 0.0,
    ts INTEGER NOT NULL,
    path TEXT NOT NULL
);
```

---

## 4. Phase-by-Phase Roadmap
- **Phase 0 (Current):** Repo structure, protocol & gesture specs, finger logic, JSON schema, test fixtures, test harness, and CI.
- **Phase 1:** Networking core (UDP/mDNS, direct TCP/TLS or WS, manual IP, loopback, HKDF/AES-GCM crypto, rate limiting, lockout).
- **Phase 2:** Shared protocol library, code generation for Kotlin and C#, chunk reassembly math, property-based fuzz tests.
- **Phase 3:** Android transfer engine (SAF OpenDocument, 4-parallel stream worker, sliding window, resume-by-offset, MediaStore, Room, ForegroundService).
- **Phase 4:** Android Jetpack Compose UI (16-digit 4x4 display/input, peer chip list, confirm taps, history, transfer screens, TalkBack accessibility, plus Liquid Glass Reveal preloader & Glass Folder Cards file tray per docs/UI_UX_DESIGN.md).
- **Phase 5:** Windows WPF client (.NET 8, drag-and-drop desk, Downloads integration, SQLite history, firewall notes, plus Liquid Glass Reveal startup & Glass Folder Cards desk tray per docs/UI_UX_DESIGN.md).
- **Phase 6:** Android gesture engine (CameraX -> MediaPipe GPU HandLandmarker, 30fps landmark stream, input seam, 30s recorded replay log).
- **Phase 7:** Windows gesture sidecar (Python webcam sidecar over localhost WS, seam consumer, button fallback).
- **Phase 8:** Hardening, E2E transfer matrix, failure modes, threat modeling, memory/CPU verification, docs/DEMO.md.
