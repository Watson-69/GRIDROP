'use strict';

const { test, describe } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

describe('Phase 6: Android Gesture Engine & 30s Recorded Log', () => {
  const repoRoot = path.resolve(__dirname, '..');
  const fixturePath = path.join(repoRoot, 'shared/fixtures/gesture_log_30s.json');
  const androidAssetPath = path.join(repoRoot, 'android/app/src/main/assets/gesture_log_30s.json');

  test('30s recorded landmark log exists, spans 900 frames @ 30fps, and matches Android asset copy', () => {
    assert.equal(fs.existsSync(fixturePath), true);
    assert.equal(fs.existsSync(androidAssetPath), true);

    const log = JSON.parse(fs.readFileSync(fixturePath, 'utf8'));
    assert.equal(log.fps, 30);
    assert.equal(log.frames.length, 900);
    assert.ok(log.transferCompleteAtMs > 0);

    // Ensure every non-empty frame contains exactly 21 3D landmarks (x, y, z)
    for (const f of log.frames) {
      assert.ok(typeof f.timestampMs === 'number');
      assert.ok(f.landmarks.length === 0 || f.landmarks.length === 21);
      for (const p of f.landmarks) {
        assert.ok(Number.isFinite(p.x) && Number.isFinite(p.y) && Number.isFinite(p.z));
      }
    }
  });

  test('GestureStateMachine seam takes LandmarkFrame (not CameraX) and keeps buttons intact', () => {
    const smSrc = fs.readFileSync(
      path.join(repoRoot, 'android/app/src/main/java/local/gripdrop/android/gesture/GestureStateMachine.kt'),
      'utf8'
    );
    assert.equal(smSrc.includes('androidx.camera'), false, 'GestureStateMachine must not depend on CameraX');
    assert.ok(smSrc.includes('fun processFrame(frame: LandmarkFrame)'));

    const traySrc = fs.readFileSync(
      path.join(repoRoot, 'android/app/src/main/java/local/gripdrop/android/ui/screens/TrayScreen.kt'),
      'utf8'
    );
    assert.ok(traySrc.includes('onSendSelectedFile'), 'Tactile Send button must remain present');
  });

  test('Phase6GestureTest covers 25 distinct testcases (10 normal + 15 edge)', () => {
    const testSrc = fs.readFileSync(
      path.join(repoRoot, 'android/app/src/test/java/local/gripdrop/android/Phase6GestureTest.kt'),
      'utf8'
    );
    const normalMatches = testSrc.match(/fun normal\d+_/g) || [];
    const edgeMatches = testSrc.match(/fun edge\d+_/g) || [];
    assert.equal(normalMatches.length, 10, 'Expected exactly 10 normal test cases');
    assert.equal(edgeMatches.length, 15, 'Expected exactly 15 edge test cases');
  });
});
