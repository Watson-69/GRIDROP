# GripDrop 60-Second Demo Walkthrough

## Setup & Pre-conditions
- Device A: Android Phone (connected to local Wi-Fi).
- Device B: Windows 11 PC (connected to the same Wi-Fi or Ethernet router).
- No internet access required. No cloud login. No server.

---

## 60-Second Script

### 00:00 - 00:10 | Launch & Code Generation
1. Launch GripDrop on Windows PC. Click **Host Session**.
2. Windows displays a 16-digit code in 4x4 bold blocks:
   ```
   [ 4 8 2 1 ]   [ 9 0 3 4 ]
   [ 1 1 5 8 ]   [ 7 6 2 3 ]
   ```
3. Windows begins advertising presence via UDP broadcast on port `52820`.

### 00:10 - 00:25 | Discovery & Handshake
4. Open GripDrop on Android.
5. Android automatically discovers "Windows-Studio-PC" via LAN broadcast and shows a device chip.
6. User taps the "Windows-Studio-PC" chip.
7. Both screens show a mutual confirm prompt:
   - Android shows: *"Connect to Windows-Studio-PC?"* -> Tap **Confirm**.
   - Windows shows: *"Pixel 8 Pro requests connection"* -> Tap **Confirm**.
8. Android displays a 4x4 digit keypad. User enters `4821 9034 1158 7623`.
9. Both devices derive the 256-bit AES-GCM session key via HKDF-SHA256. A green padlock icon confirms pairing.

### 00:25 - 00:45 | Gesture Transfer (Android -> Windows)
10. Android user raises their hand facing the front camera.
11. **Open Palm (held 400ms):** File tray slides up (`TRAY_OPEN`).
12. **Close Fist:** User closes fist over a photo card (`HOLDING`). The card highlights and tracks the hand cursor smoothly.
13. **Carry to Peer:** User moves hand to top half of screen over the "Windows-Studio-PC" chip (`ARMED`). The chip pulses.
14. **Open Hand:** User opens palm (`SENDING`).
15. The photo launches across the wire in 512 KB encrypted chunks over 4 parallel streams. Progress ring reaches 100%.

### 00:45 - 01:00 | Arrival & Verification
16. Windows streams incoming chunks into `<Downloads>/.gripdrop_<id>.tmp`.
17. Full SHA-256 verification completes in $< 10\text{ ms}$.
18. Atomic rename moves the file to `<Downloads>/photo.jpg`.
19. Windows rings a local chime and displays the file card in History. User clicks **Open Folder** to reveal the verified file.

---

## Developer Loopback Demo (No Wi-Fi / Single Machine)
- Run Windows Host in loopback mode: `GripDrop.exe --loopback --port 52821`
- Run Windows Joiner or CLI peer (`node shared/transport/cli.js --loopback ...`) targeting `127.0.0.1:52821`.
- Click **Replay 30s Log** inside the Tray Debug panel on either Android or Windows to preview the full `IDLE -> TRAY_OPEN -> HOLDING -> ARMED -> SENDING -> DONE` gesture flight without a webcam.

---

## Known Failure Modes & Quick Recovery
| Symptom | Cause | User Action |
| :--- | :--- | :--- |
| Peer chip not appearing | AP Client Isolation / UDP 52820 blocked | Switch to **Manual IP** tab and enter Peer IP + `52821`. |
| `CODE_MISMATCH` / Lockout | 10 failed 16-digit pairing attempts | Restart the Host app to clear lockout and generate a fresh 16-digit code. |
| `HASH_MISMATCH` | Corrupted payload or bit-flip on wire | `.tmp`/`.part` file is purged automatically; re-initiate transfer. |
| `DISK_FULL` | Free space $< \text{size} + 10\text{ MB}$ | Free storage space on receiver before retrying. |
| `PEER_LEFT` | App backgrounded or Wi-Fi switched mid-transfer | Reconnect & confirm-tap; transfer resumes from last verified chunk offset. |
| Sidecar crash notice on Windows | Missing webcam / MediaPipe crash | Use window Drag-and-Drop & buttons directly (always active). |

See [failure-modes.md](failure-modes.md) and [firewall.md](firewall.md) for deep diagnostics.
