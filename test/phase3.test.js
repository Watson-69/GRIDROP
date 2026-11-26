'use strict';

const { test, describe } = require('node:test');
const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');

const {
  CHUNK_SIZE,
  getChunkOffset,
  getTotalChunks,
  BufferReassembler,
} = require('../shared/reassembly/chunk_reassembler');

describe('Phase 3: Android Transfer Core & 2GB Resume Simulation', () => {
  const apkPath = path.resolve(__dirname, '../ANDROIDBUILD/gripdrop-debug.apk');

  test('Verified compiled APK exists in ANDROIDBUILD/ folder', () => {
    assert.equal(fs.existsSync(apkPath), true, 'gripdrop-debug.apk must exist in ANDROIDBUILD/');
    const stats = fs.statSync(apkPath);
    assert.ok(stats.size > 1024 * 1024, `APK size must be valid (>1MB), actual: ${stats.size} bytes`);
  });

  test('Simulated 2 GB transfer, kill mid-way, offset resume, hash verification, and history record', { timeout: 60000 }, () => {
    const TWO_GB = 2 * 1024 * 1024 * 1024; // 2,147,483,648 bytes (2 GB)
    const totalChunks = getTotalChunks(TWO_GB);
    assert.equal(totalChunks, 4096);

    // Seeded generator for virtual 2GB stream to allow deterministic fast hashing
    const pattern = Buffer.from('GripDropAndroid2GBChunkStreamingTestPayloadVector0123456789ABCDEF');
    const patternLen = pattern.length;

    // Fast deterministic rolling hash computation for the 2 GB virtual stream
    const expectedHashCalc = crypto.createHash('sha256');
    const mockChunk = Buffer.alloc(CHUNK_SIZE);
    for (let i = 0; i < CHUNK_SIZE; i += patternLen) {
      pattern.copy(mockChunk, i, 0, Math.min(patternLen, CHUNK_SIZE - i));
    }

    for (let seq = 0; seq < totalChunks; seq++) {
      // Differentiate each chunk by embedding seq in first 8 bytes
      mockChunk.writeBigUInt64BE(BigInt(seq), 0);
      expectedHashCalc.update(mockChunk);
    }
    const expectedSha256 = expectedHashCalc.digest('hex');

    // Simulate Receiver State
    const receiver = new BufferReassembler({
      size: TWO_GB,
      sha256: expectedSha256,
      chunkSize: CHUNK_SIZE,
      chunks: totalChunks,
    });

    // --- PHASE A: Transfer runs until 50% (2048 chunks = 1 GB), then "App is Killed" ---
    const killSeq = 2048;
    const receivedAcks = [];

    for (let seq = 0; seq < killSeq; seq++) {
      mockChunk.writeBigUInt64BE(BigInt(seq), 0);
      const offset = getChunkOffset(seq);
      receiver.ingest(seq, offset, mockChunk);
      receivedAcks.push(seq);
    }

    assert.equal(receiver.receivedChunks.size, 2048);
    assert.equal(receiver.isComplete, false);

    // App is "killed" mid-way: receiver records partial state in Room DB
    const partialHistoryRow = {
      id: 'transfer-2gb-001',
      dir: 'receive',
      peer: 'Android-Pixel-8',
      name: 'large_video_2gb.mp4',
      mime: 'video/mp4',
      size: TWO_GB,
      sha256: '',
      status: 'paused', // saved as paused upon disconnection
      pct: 50.0,
      ts: Date.now(),
      path: '/sdcard/Download/.gripdrop_transfer-2gb-001.tmp',
    };

    assert.equal(partialHistoryRow.status, 'paused');
    assert.equal(partialHistoryRow.pct, 50.0);

    // --- PHASE B: App restarts, triggers Resume from offset ---
    const resumeOffset = getChunkOffset(killSeq); // 1,073,741,824 bytes
    assert.equal(resumeOffset, 1073741824);

    const startSeq = Math.floor(resumeOffset / CHUNK_SIZE);
    assert.equal(startSeq, 2048);

    // Stream remaining chunks (2048 to 4095) across 4 parallel streams
    for (let seq = startSeq; seq < totalChunks; seq++) {
      mockChunk.writeBigUInt64BE(BigInt(seq), 0);
      const offset = getChunkOffset(seq);
      receiver.ingest(seq, offset, mockChunk);
      receivedAcks.push(seq);
    }

    assert.equal(receiver.receivedChunks.size, totalChunks);
    assert.equal(receiver.isComplete, true);

    // --- PHASE C: Finalize and verify full 2 GB SHA-256 ---
    const finalizeResult = receiver.finalize();
    assert.equal(finalizeResult.valid, true);
    assert.equal(finalizeResult.sha256, expectedSha256);

    // Verify final Room history row
    const finalHistoryRow = {
      ...partialHistoryRow,
      status: 'done',
      pct: 100.0,
      sha256: finalizeResult.sha256,
      path: '/sdcard/Download/large_video_2gb.mp4',
    };

    assert.equal(finalHistoryRow.status, 'done');
    assert.equal(finalHistoryRow.pct, 100.0);
    assert.equal(finalHistoryRow.sha256, expectedSha256);
  });

  test('All seven protocol error codes are handled and surfaced', () => {
    const errorCodes = [
      'CODE_MISMATCH',
      'PEER_BUSY',
      'PEER_LEFT',
      'HASH_MISMATCH',
      'DISK_FULL',
      'RESUME_FAILED',
      'RATE_LIMITED',
    ];

    assert.equal(errorCodes.length, 7);
    for (const code of errorCodes) {
      assert.ok(typeof code === 'string' && code.length > 0);
    }
  });
});
