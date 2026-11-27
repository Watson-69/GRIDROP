# GripDrop Failure Modes & Error Recovery

This document details all recognized failure modes, corresponding wire error codes, and the deterministic recovery path for each.

---

## 1. Handshake & Pairing Failures

### Bad Pairing Code
- **Trigger:** Joiner enters a code that does not match the Host's 16-digit code.
- **Wire Code:** `CODE_MISMATCH`
- **Host Action:** Increments bad code counter for that session.
  - Attempts 1–9: Rejects join with `CODE_MISMATCH` and remaining attempt count.
  - Attempt 10: Permanent lockout triggered. Host ceases accepting incoming handshakes until application is restarted.
- **Joiner Action:** Prompts user that code was incorrect with attempts remaining.

### Code TTL Expired
- **Trigger:** 10 minutes pass after code generation without successful pairing.
- **Action:** Host invalidates the code and generates a new 16-digit code. Any joiners attempting with expired code receive `CODE_MISMATCH`.

### Unconfirmed Peer
- **Trigger:** Either Host or Joiner does not tap the mandatory Confirm button within 30 seconds of discovery.
- **Action:** Handshake is dropped. Connection returns to `IDLE`.

---

## 2. Network & Transport Failures

### Mid-Transfer Disconnection / Peer Drop
- **Trigger:** Wi-Fi drops, app is background-killed, or cable unplugged.
- **Wire Code:** `PEER_LEFT` or socket timeout.
- **Behavior:**
  - Sender stops dispatching chunks and marks transfer status as `paused`.
  - Receiver keeps `.tmp` file and flushes current byte offset to local database.
- **Recovery:** Upon reconnection, Joiner/Host triggers `resume {fileId, offset}`. Sender skips already acknowledged chunks and resumes streaming at `offset`.

### UDP Broadcast Blocked (Corporate Wi-Fi / Guest VLAN)
- **Trigger:** Router isolates clients (AP Client Isolation) or blocks UDP multicast/broadcast.
- **Symptom:** Peer chip does not appear in discovery list.
- **Fallback:** User switches to **Manual IP Entry** tab, types receiver's local IP (e.g., `192.168.1.45:52821`), and connects directly over TCP.

---

## 3. Storage & Integrity Failures

### SHA-256 Mismatch
- **Trigger:** Bit flip, corrupted chunk, or payload tampering.
- **Wire Code:** `HASH_MISMATCH`
- **Receiver Action:**
  - The `.tmp` file is purged immediately.
  - File is NEVER renamed or moved to user's Downloads directory.
  - Receiver sends `error { code: "HASH_MISMATCH" }`.
- **Sender Action:** Flags transfer as `failed` with error reason.

### Insufficient Storage Space
- **Trigger:** Receiver disk free space $< \text{offer.size} + 10\text{ MB}$.
- **Wire Code:** `DISK_FULL`
- **Action:** Receiver automatically sends `reject { fileId, reason: "DISK_FULL" }`. No chunks are transmitted.

### Malicious Filename / Path Traversal
- **Trigger:** Offer containing paths like `../../etc/passwd` or `..\System32\cmd.exe` or filenames $> 255$ chars.
- **Receiver Defense:** Filename is sanitized to `Path.GetFileName(name)`, stripped of path delimiters, length truncated to 200 chars, blocked executable extensions quarantined, and checked against illegal Windows/Android characters.

---

## 4. Security Threat Defenses & Gesture Fallbacks

### Replayed Old Handshake / Packet Replay
- **Trigger:** An attacker on the LAN replays captured `hello`/`auth_verify` packets or duplicates an encrypted frame.
- **Defense:**
  - Every Host and Joiner generates a fresh 32-byte random salt per session, invalidating prior derived HKDF session keys.
  - Encrypted frames enforce monotonically increasing 64-bit counters per role prefix (`REPLAY_DETECTED`); replayed or reflected packets are dropped immediately and the socket closes.

### ARP-Spoofed LAN Peer
- **Trigger:** A rogue device on the same subnet spoofs the Host IP address.
- **Defense:** The rogue peer lacks the 16-digit secret code, fails HKDF-SHA256 / AES-256-GCM mutual verification (`CODE_MISMATCH`), and cannot bypass the mandatory confirm-tap prompt displaying peer device identity.

### Windows Gesture Sidecar Crash / Missing Webcam
- **Trigger:** Python webcam sidecar exits unexpectedly, crashes mid-stream, or `opencv-python`/`mediapipe` is absent.
- **Behavior:** C# catches process exit / WebSocket disconnect cleanly, shows a one-line notice banner (`Gesture sidecar unavailable — switched to button & drag-and-drop fallback`), and keeps all drag-and-drop and button controls 100% functional.
