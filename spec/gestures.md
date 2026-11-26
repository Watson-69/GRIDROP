# GripDrop Gesture State Machine Specification

## 1. Overview
The GripDrop gesture engine is a local, on-device vision pipeline driven by 21 MediaPipe hand landmarks. It provides a natural, tactile spatial interaction for selecting, holding, carrying, and releasing files.

Camera frames are processed entirely on-device (via GPU on Android and via a local Python sidecar on Windows). Raw camera frames never touch disk, network, or inter-process pipes; only 3D landmark coordinates are emitted.

Traditional touch and drag-and-drop interactions remain fully functional in parallel at all times.

---

## 2. State Machine Diagram

```
       +-------------------------------------------------------------+
       |                            IDLE                             |
       +-------------------------------------------------------------+
                                      |
               Palm open facing camera, held for 400ms (stable 8/10)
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
              |                               |
          Hand moves               Enters send zone (top half)
              |                               v
       (lerp card pos)             +---------------------+
              |                    |        ARMED        |
              +------------------> +---------------------+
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

  * Global Timeout: If no hand is detected for 2,000 ms from ANY state -> Return to IDLE.
  * Stability Requirement: 8 of 10 consecutive frames must match gesture condition.
  * Cooldown: 500 ms refractory period after every accepted state transition.
```

---

## 3. State Definitions & Transitions

### `IDLE`
- **Description:** Default quiescent state. File tray is collapsed or in standard list view.
- **Exit Condition to `TRAY_OPEN`:**
  - Hand detected with palm open facing camera.
  - Position held stable for $\ge 400\text{ ms}$.
  - Landmark stability check satisfied (8 of last 10 frames classified as open palm).

### `TRAY_OPEN`
- **Description:** File tray expands smoothly into interactive grid / card view.
- **Exit Condition to `HOLDING`:**
  - Hand transitions from open palm to a closed fist over a file card boundary.
  - File card selected becomes the active grab target.
- **Exit Condition to `IDLE`:**
  - No hand detected for 2,000 ms, or explicit tap on background.

### `HOLDING`
- **Description:** Selected file card is attached to the hand anchor position.
- **Behavior:**
  - Hand coordinates are smoothed using linear interpolation (LERP with factor $\alpha = 0.25$ per frame) to prevent jitter.
  - File card follows the hand anchor point across the screen.
- **Exit Condition to `ARMED`:**
  - Hand position crosses into the "Send Zone" (top 50% of the screen or bounding box of a peer device chip).
- **Exit Condition to `IDLE`:**
  - Fist released outside the send zone drops card back into tray.
  - No hand detected for 2,000 ms.

### `ARMED`
- **Description:** File card is hovering inside the Send Zone / Peer Chip target. Visual styling pulses or indicates drop readiness.
- **Exit Condition to `SENDING`:**
  - Hand opens into an open palm while remaining in the Send Zone.
- **Exit Condition to `HOLDING`:**
  - Hand moves back below the Send Zone threshold while maintaining a fist.

### `SENDING`
- **Description:** Gesture release triggers the transfer handshake (`offer` message dispatched).
- **Behavior:**
  - File card visually animates towards the peer chip with a fly-out curve.
  - UI displays transfer progress ring.
- **Exit Condition to `DONE`:**
  - Transfer completes successfully (peer validates SHA-256 and acknowledges).

### `DONE`
- **Description:** Visual checkmark confirmation.
- **Exit Condition to `IDLE`:**
  - Returns to `IDLE` after 1,000 ms animation.

---

## 4. Anti-Flicker & Stability Filter
To eliminate erratic state transitions caused by video noise or hand occlusion:
1. **Sliding Window Filter:** A sliding history of the last 10 frames is maintained. A gesture condition is only recognized if at least **8 of the last 10 frames** evaluate to that gesture.
2. **Refractory Cooldown:** After any state change is committed, a **500 ms cooldown** timer is started. No gesture transitions are accepted during cooldown.
3. **List Scroll Isolation:** Hand gestures never trigger vertical scrolling of lists. Touch/mouse wheel must be used for scrolling.
4. **Transition & Mis-Trigger Logging:**
   - Every valid transition is logged to an in-app debug buffer:
     `{ "from": State, "to": State, "ts": Timestamp, "frames": ConsecutiveCount }`
   - Filter-rejected candidate gestures (mis-triggers) are logged separately for diagnostics:
     `{ "candidate": Gesture, "matchedFrames": Int, "required": 8, "ts": Timestamp }`
