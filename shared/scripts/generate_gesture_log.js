'use strict';

const fs = require('node:fs');
const path = require('node:path');

/**
 * Generates a realistic 30-second (900 frames @ 30 fps) MediaPipe 21-landmark log
 * for deterministic Phase 6 (Android) & Phase 7 (Windows) gesture state machine replay.
 *
 * Timeline:
 *  - 0.0s .. 1.0s  (frames 0..29)   : No hand (IDLE)
 *  - 1.0s .. 3.0s  (frames 30..89)  : Open palm facing camera at (0.50, 0.72) -> TRAY_OPEN
 *  - 3.0s .. 6.0s  (frames 90..179) : Closed fist on card at (0.50, 0.72) -> HOLDING
 *  - 6.0s .. 14.0s (frames 180..419): Closed fist moving upward (0.72 -> 0.54) -> stays HOLDING (lerped)
 *  - 14.0s .. 19.0s(frames 420..569): Closed fist enters send zone (0.54 -> 0.28) -> ARMED
 *  - 19.0s .. 29.5s(frames 570..884): Open palm inside send zone (0.28) -> SENDING
 *  - 29.5s (transferCompleteAtMs)   : SENDING -> DONE
 *  - 29.5s .. 30.0s(frames 885..899): Hand held steady -> finishes in DONE
 */

function makeOpenPalm(cx, cy) {
  const wY = cy + 0.08;
  const mcpY = cy - 0.04;
  return [
    { x: cx, y: wY, z: 0.0 },                    // 0 Wrist
    { x: cx + 0.04, y: cy + 0.03, z: 0.0 },      // 1 Thumb CMC
    { x: cx + 0.07, y: cy - 0.01, z: 0.0 },      // 2 Thumb MCP
    { x: cx + 0.09, y: cy - 0.05, z: 0.0 },      // 3 Thumb IP
    { x: cx + 0.13, y: cy - 0.09, z: 0.0 },      // 4 Thumb Tip
    { x: cx + 0.06, y: mcpY, z: 0.0 },           // 5 Index MCP
    { x: cx + 0.06, y: mcpY - 0.06, z: 0.0 },    // 6 Index PIP
    { x: cx + 0.06, y: mcpY - 0.11, z: 0.0 },    // 7 Index DIP
    { x: cx + 0.06, y: mcpY - 0.15, z: 0.0 },    // 8 Index Tip
    { x: cx + 0.02, y: mcpY - 0.01, z: 0.0 },    // 9 Middle MCP
    { x: cx + 0.02, y: mcpY - 0.08, z: 0.0 },    // 10 Middle PIP
    { x: cx + 0.02, y: mcpY - 0.13, z: 0.0 },    // 11 Middle DIP
    { x: cx + 0.02, y: mcpY - 0.18, z: 0.0 },    // 12 Middle Tip
    { x: cx - 0.02, y: mcpY, z: 0.0 },           // 13 Ring MCP
    { x: cx - 0.02, y: mcpY - 0.06, z: 0.0 },    // 14 Ring PIP
    { x: cx - 0.02, y: mcpY - 0.11, z: 0.0 },    // 15 Ring DIP
    { x: cx - 0.02, y: mcpY - 0.15, z: 0.0 },    // 16 Ring Tip
    { x: cx - 0.06, y: mcpY + 0.01, z: 0.0 },    // 17 Pinky MCP
    { x: cx - 0.06, y: mcpY - 0.05, z: 0.0 },    // 18 Pinky PIP
    { x: cx - 0.06, y: mcpY - 0.09, z: 0.0 },    // 19 Pinky DIP
    { x: cx - 0.06, y: mcpY - 0.12, z: 0.0 },    // 20 Pinky Tip
  ];
}

function makeClosedFist(cx, cy) {
  const wY = cy + 0.08;
  const mcpY = cy - 0.04;
  return [
    { x: cx, y: wY, z: 0.0 },                    // 0 Wrist
    { x: cx + 0.04, y: cy + 0.03, z: 0.0 },      // 1 Thumb CMC
    { x: cx + 0.05, y: mcpY, z: 0.0 },           // 2 Thumb MCP
    { x: cx + 0.04, y: mcpY - 0.04, z: 0.0 },    // 3 Thumb IP
    { x: cx + 0.03, y: mcpY - 0.05, z: 0.0 },    // 4 Thumb Tip (close to Index/Middle PIP)
    { x: cx + 0.06, y: mcpY, z: 0.0 },           // 5 Index MCP
    { x: cx + 0.06, y: mcpY - 0.06, z: 0.0 },    // 6 Index PIP
    { x: cx + 0.06, y: mcpY - 0.01, z: 0.0 },    // 7 Index DIP
    { x: cx + 0.06, y: mcpY + 0.03, z: 0.0 },    // 8 Index Tip (curled)
    { x: cx + 0.02, y: mcpY - 0.01, z: 0.0 },    // 9 Middle MCP
    { x: cx + 0.02, y: mcpY - 0.07, z: 0.0 },    // 10 Middle PIP
    { x: cx + 0.02, y: mcpY - 0.01, z: 0.0 },    // 11 Middle DIP
    { x: cx + 0.02, y: mcpY + 0.03, z: 0.0 },    // 12 Middle Tip (curled)
    { x: cx - 0.02, y: mcpY, z: 0.0 },           // 13 Ring MCP
    { x: cx - 0.02, y: mcpY - 0.06, z: 0.0 },    // 14 Ring PIP
    { x: cx - 0.02, y: mcpY - 0.01, z: 0.0 },    // 15 Ring DIP
    { x: cx - 0.02, y: mcpY + 0.03, z: 0.0 },    // 16 Ring Tip (curled)
    { x: cx - 0.06, y: mcpY + 0.01, z: 0.0 },    // 17 Pinky MCP
    { x: cx - 0.06, y: mcpY - 0.05, z: 0.0 },    // 18 Pinky PIP
    { x: cx - 0.06, y: mcpY, z: 0.0 },           // 19 Pinky DIP
    { x: cx - 0.06, y: mcpY + 0.03, z: 0.0 },    // 20 Pinky Tip (curled)
  ];
}

const frames = [];
const totalFrames = 900; // 30s at 30 fps
const frameIntervalMs = 33; // ~30 fps

for (let i = 0; i < totalFrames; i++) {
  const ts = i * frameIntervalMs;
  let landmarks = [];

  if (i < 30) {
    // IDLE (no hand)
    landmarks = [];
  } else if (i < 90) {
    // Open palm facing camera -> TRAY_OPEN
    landmarks = makeOpenPalm(0.50, 0.72);
  } else if (i < 180) {
    // Close fist on card -> HOLDING
    landmarks = makeClosedFist(0.50, 0.72);
  } else if (i < 420) {
    // Move upward slowly inside bottom half (0.72 -> 0.56) -> stays HOLDING
    const t = (i - 180) / (420 - 180);
    const y = 0.72 - t * (0.72 - 0.56);
    landmarks = makeClosedFist(0.50, y);
  } else if (i < 570) {
    // Cross into Send Zone (0.56 -> 0.28) -> ARMED
    const t = (i - 420) / (570 - 420);
    const y = 0.56 - t * (0.56 - 0.28);
    landmarks = makeClosedFist(0.50, y);
  } else {
    // Open palm in Send Zone -> SENDING -> DONE (at transferCompleteAtMs)
    landmarks = makeOpenPalm(0.50, 0.28);
  }

  frames.push({
    timestampMs: ts,
    handedness: 'Right',
    landmarks: landmarks.map(p => ({
      x: Number(p.x.toFixed(5)),
      y: Number(p.y.toFixed(5)),
      z: Number(p.z.toFixed(5)),
    })),
  });
}

const output = {
  version: '1.0',
  fps: 30,
  durationMs: totalFrames * frameIntervalMs,
  transferCompleteAtMs: 29500,
  frames,
};

const fixtureOut = path.resolve(__dirname, '../fixtures/gesture_log_30s.json');
fs.writeFileSync(fixtureOut, JSON.stringify(output, null, 2));

const assetsDir = path.resolve(__dirname, '../../android/app/src/main/assets');
fs.mkdirSync(assetsDir, { recursive: true });
fs.writeFileSync(path.join(assetsDir, 'gesture_log_30s.json'), JSON.stringify(output));

console.log(`Generated ${frames.length} frames -> ${fixtureOut}`);
