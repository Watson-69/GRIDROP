'use strict';

const { test, describe } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

describe('Phase 7: Windows Gesture Sidecar & Cross-Platform Trace Parity', () => {
  const repoRoot = path.resolve(__dirname, '..');

  test('Python GestureSidecar exists with requirements.txt and localhost WS streaming', () => {
    const sidecarPath = path.join(repoRoot, 'windows/GestureSidecar/sidecar.py');
    const reqPath = path.join(repoRoot, 'windows/GestureSidecar/requirements.txt');
    assert.equal(fs.existsSync(sidecarPath), true);
    assert.equal(fs.existsSync(reqPath), true);

    const src = fs.readFileSync(sidecarPath, 'utf8');
    assert.ok(src.includes('127.0.0.1'));
    assert.ok(src.includes('--replay'));
  });

  test('C# consumes landmarks through IGestureStateSink seam with crash fallback', () => {
    const wsClient = fs.readFileSync(
      path.join(repoRoot, 'windows/GripDrop.Core/Gesture/SidecarWebSocketClient.cs'),
      'utf8'
    );
    assert.ok(wsClient.includes('IGestureStateSink'));
    assert.ok(wsClient.includes('SidecarCrashed'));
  });

  test('Phase7GestureTests covers 25 testcases (7 normal + 18 edge)', () => {
    const testSrc = fs.readFileSync(
      path.join(repoRoot, 'windows/GripDrop.Core.Tests/Phase7GestureTests.cs'),
      'utf8'
    );
    const normalMatches = testSrc.match(/public (?:async Task|void) Normal\d+_/g) || [];
    const edgeMatches = testSrc.match(/public (?:async Task|void) Edge\d+_/g) || [];
    assert.equal(normalMatches.length, 7, 'Expected 7 normal test cases');
    assert.equal(edgeMatches.length, 18, 'Expected 18 edge test cases');
  });
});
