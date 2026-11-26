# GripDrop Wire Protocol Specification (v1)

## 1. Overview & Transport
GripDrop is a serverless, symmetric peer-to-peer file transfer protocol operating entirely on a local area network (LAN).
- **Transport:** Direct TCP socket or direct WebSocket connection between two peers.
- **Port:** Default listener binds to port `52821` (discovery broadcast on `52820`).
- **Framing:** Every message on the wire is preceded by a 4-byte big-endian unsigned integer indicating the length of the encrypted JSON payload:
  ```
  +-------------------------------+--------------------------------------------+
  | Length (4 bytes, Big-Endian)  | Encrypted Message Payload (Length bytes)   |
  +-------------------------------+--------------------------------------------+
  ```
- **Encoding:** JSON UTF-8 payload. Binary chunk payloads are base64-encoded.
- **Contract Source of Truth:** `shared/messages.schema.json`.

---

## 2. Complete Message Table

| Message | Field | Type | Required | Description | Example |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **`hello`** | `type` | string | Yes | Message type discriminator (`"hello"`). | `"hello"` |
| | `devId` | string | Yes | Unique persistent or ephemeral peer device UUID. | `"and-98b7-4a12"` |
| | `name` | string | Yes | Human-readable device display name. | `"Pixel 8 Pro"` |
| | `salt` | string | Yes | 32-byte cryptographically random salt (hex string). | `"d3b07384d113edec49eaa6238ad5ff00b7e289f8d55a6d0c4fa48d61f8876c4a"` |
| **`welcome`** | `type` | string | Yes | Message type discriminator (`"welcome"`). | `"welcome"` |
| | `devId` | string | Yes | Unique host device UUID. | `"win-5c8e-7f31"` |
| | `name` | string | Yes | Human-readable host display name. | `"Studio-PC"` |
| | `salt` | string | Yes | 32-byte cryptographically random salt (hex string). | `"2c70e12b7a0640b9ec6e2e98a72c1c1f4e1f727abac613b5ef21e6462725dd78"` |
| | `codeTtlSec` | integer | Yes | Remaining validity time for the 16-digit code in seconds. | `600` |
| **`offer`** | `type` | string | Yes | Message type discriminator (`"offer"`). | `"offer"` |
| | `fileId` | string | Yes | Unique UUID for the file transfer session. | `"f-9b21a8cd-0145"` |
| | `name` | string | Yes | Base filename (validated: no directory traversal). | `"archive.zip"` |
| | `size` | integer | Yes | File size in bytes ($\ge 0$). | `104857600` |
| | `mime` | string | Yes | MIME type of the file. | `"application/zip"` |
| | `sha256` | string | Yes | Expected SHA-256 hash of entire file (64 hex characters). | `"e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"` |
| | `chunks` | integer | Yes | Total number of 512 KB chunks ($\ge 0$). | `200` |
| **`accept`** | `type` | string | Yes | Message type discriminator (`"accept"`). | `"accept"` |
| | `fileId` | string | Yes | File ID matching the offer being accepted. | `"f-9b21a8cd-0145"` |
| **`reject`** | `type` | string | Yes | Message type discriminator (`"reject"`). | `"reject"` |
| | `fileId` | string | Yes | File ID matching the offer being rejected. | `"f-9b21a8cd-0145"` |
| | `reason` | string | No | Optional human-readable or programmatic reason code. | `"user_declined"` |
| **`chunk`** | `type` | string | Yes | Message type discriminator (`"chunk"`). | `"chunk"` |
| | `fileId` | string | Yes | Associated file transfer ID. | `"f-9b21a8cd-0145"` |
| | `seq` | integer | Yes | Zero-based chunk index sequence number. | `0` |
| | `offset` | integer | Yes | Byte offset within the destination file ($\ge 0$). | `0` |
| | `bytes` | string | Yes | Base64-encoded chunk data (max 512 KB unencoded). | `"AQIDBAUGBwgJCgsMDQ4PEA=="` |
| **`ack`** | `type` | string | Yes | Message type discriminator (`"ack"`). | `"ack"` |
| | `fileId` | string | Yes | Associated file transfer ID. | `"f-9b21a8cd-0145"` |
| | `seq` | integer | Yes | Chunk sequence number successfully written to disk. | `0` |
| | `offset` | integer | Yes | Chunk offset successfully written to disk. | `0` |
| **`progress`** | `type` | string | Yes | Message type discriminator (`"progress"`). | `"progress"` |
| | `fileId` | string | Yes | Associated file transfer ID. | `"f-9b21a8cd-0145"` |
| | `pct` | number | Yes | Completion percentage ($0.0 \le \text{pct} \le 100.0$). | `45.5` |
| | `bps` | number | Yes | Current transfer throughput in bytes per second. | `12582912` |
| **`pause`** | `type` | string | Yes | Message type discriminator (`"pause"`). | `"pause"` |
| | `fileId` | string | Yes | File ID of transfer to pause. | `"f-9b21a8cd-0145"` |
| **`resume`** | `type` | string | Yes | Message type discriminator (`"resume"`). | `"resume"` |
| | `fileId` | string | Yes | File ID of transfer to resume. | `"f-9b21a8cd-0145"` |
| | `offset` | integer | Yes | Byte offset from which sender must resume streaming. | `26214400` |
| **`cancel`** | `type` | string | Yes | Message type discriminator (`"cancel"`). | `"cancel"` |
| | `fileId` | string | Yes | File ID of transfer to cancel. | `"f-9b21a8cd-0145"` |
| | `reason` | string | No | Optional cancellation reason. | `"user_cancelled"` |
| **`done`** | `type` | string | Yes | Message type discriminator (`"done"`). | `"done"` |
| | `fileId` | string | Yes | Associated file transfer ID. | `"f-9b21a8cd-0145"` |
| | `sha256` | string | Yes | Computed SHA-256 checksum of received file. | `"e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"` |
| **`error`** | `type` | string | Yes | Message type discriminator (`"error"`). | `"error"` |
| | `code` | string | Yes | Defined error code (see Error Codes enum). | `"CODE_MISMATCH"` |
| | `detail` | string | No | Optional human-readable diagnostic message. | `"Invalid 16-digit code. Attempt 3 of 10."` |
| **`leave`** | `type` | string | Yes | Message type discriminator (`"leave"`). | `"leave"` |
| | `reason` | string | No | Reason peer is departing or shutting down. | `"user_exit"` |
| **`heartbeat`** | `type` | string | Yes | Message type discriminator (`"heartbeat"`). | `"heartbeat"` |
| **`heartbeat_ack`** | `type` | string | Yes | Message type discriminator (`"heartbeat_ack"`). | `"heartbeat_ack"` |

---

## 3. Protocol Error Codes

| Error Code | Description | Peer Action |
| :--- | :--- | :--- |
| `CODE_MISMATCH` | Provided 16-digit pairing code does not match host's code. | Host logs attempt, increments failure counter. If $\ge 10$, triggers permanent lockout until application restarts. |
| `PEER_BUSY` | Target peer is actively in session with another device. | Connection rejected immediately; joiner returns to discovery. |
| `PEER_LEFT` | Graceful or ungraceful departure of connected peer. | Connection cleaned up; incomplete transfers marked as paused. |
| `HASH_MISMATCH` | SHA-256 verification of assembled temporary file failed. | Receiver purges `.tmp` file immediately. Sender notified. |
| `DISK_FULL` | Target receiver has insufficient disk space ($< \text{size} + 10\text{ MB}$). | Offer rejected; transfer terminated before chunking starts. |
| `RESUME_FAILED` | Receiver cannot resume from requested offset. | Sender falls back to offset 0 or prompts user for retry. |
| `RATE_LIMITED` | Peer exceeded maximum handshake or connection rate. | Connection dropped; incoming connections throttled for 60 seconds. |

---

## 4. Handshake, Pairing & Key Derivation

```
Joiner                                              Host
  |                                                  |
  | -------- hello {devId, name, salt} ------------> |  (Handshake Init)
  | <------- welcome {devId, name, salt, ttl} ------ |  (Handshake Ack)
  |                                                  |
  |  [User confirms peer]       [User confirms peer] |  (Mandatory Confirm Tap)
  |                                                  |
  |  [Joiner enters 16 digits displayed on Host]     |
  |                                                  |
  +----------------- Derive Session Key -------------+
```

### Key Derivation Steps
1. **IKM (Input Keying Material):** 16-digit ASCII string (e.g., `"5839201948201948"`).
2. **Salt:** Combined salt computed as:
   $$\text{Salt} = \text{SHA-256}(\text{HostSalt} \mathbin{\Vert} \text{JoinerSalt})$$
3. **HKDF-Extract:**
   $$\text{PRK} = \text{HMAC-SHA256}(\text{Salt}, \text{IKM})$$
4. **HKDF-Expand:**
   $$\text{AES\_KEY} = \text{HKDF-Expand}(\text{PRK}, \text{"gripdrop-v1"}, 32)$$
5. **Cipher & Nonce Management:**
   - Cipher: `AES-256-GCM` with 128-bit authentication tag.
   - Nonce: 12 bytes (96 bits).
   - Nonces are structured as: `[4 bytes peer_role_id][8 bytes counter]`.
   - Host `peer_role_id = 0x01000000`, Joiner `peer_role_id = 0x02000000`.
   - Counter starts at `1` and increments by `1` for each message. **Nonces are never reused.**

---

## 5. Chunk Transfer & Sliding Window Mechanics
- **Chunk Size:** 524,288 bytes (512 KB).
- **Parallelism:** Up to 4 chunks in-flight simultaneously across the stream.
- **Window:** Sender transmits chunks up to `seq + 4` before waiting for `ack`.
- **Acks:** Receiver validates incoming chunk AEAD tag, writes directly to `path.tmp` at `chunk.offset`, and sends `ack {fileId, seq, offset}`.
- **Completion:** Once all chunks are acknowledged, sender sends `done {fileId, sha256}`. Receiver computes full SHA-256 of the `.tmp` file and compares. If equal, file is atomically renamed to destination.
