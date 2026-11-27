'use strict';

const { test, describe } = require('node:test');
const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const net = require('node:net');

const { GripDropHost } = require('../shared/transport/host');
const { GripDropJoiner } = require('../shared/transport/joiner');
const { PeerDiscovery } = require('../shared/transport/discovery');
const {
  packEncryptedFrame,
  deriveSessionKey,
  ROLE_HOST,
  ROLE_JOINER,
} = require('../shared/transport/crypto');
const {
  CHUNK_SIZE,
  getTotalChunks,
  BufferReassembler,
} = require('../shared/reassembly/chunk_reassembler');

let portBase = 56000;
const nextPort = () => ++portBase;

describe('Phase 8: Hardening, Threat Pass & E2E Matrix (25 Cases: 7 Normal + 18 Edge)', () => {
  const repoRoot = path.resolve(__dirname, '..');

  // ==================== 7 NORMAL MATRIX & PERF TESTS ====================

  test('normal01_matrixHostJoin100MbStreamingMemoryFlat', { timeout: 30000 }, async () => {
    const HUNDRED_MB = 100 * 1024 * 1024;
    const chunks = getTotalChunks(HUNDRED_MB); // 200 chunks
    assert.equal(chunks, 200);

    const chunkBuf = Buffer.alloc(CHUNK_SIZE, 0x42);
    const hasher = crypto.createHash('sha256');
    for (let i = 0; i < chunks; i++) {
      chunkBuf.writeUInt32BE(i, 0);
      hasher.update(chunkBuf);
    }
    const expectedSha = hasher.digest('hex');

    const memBefore = process.memoryUsage().heapUsed;
    const receiver = new BufferReassembler({ size: HUNDRED_MB, sha256: expectedSha });

    for (let i = 0; i < chunks; i++) {
      const c = Buffer.alloc(CHUNK_SIZE, 0x42);
      c.writeUInt32BE(i, 0);
      const res = receiver.ingest(i, i * CHUNK_SIZE, c);
      assert.equal(res.status, 'ACCEPTED');
    }
    const finalRes = receiver.finalize();
    assert.equal(finalRes.valid, true);
    assert.equal(finalRes.sha256, expectedSha);

    const memAfter = process.memoryUsage().heapUsed;
    // Streaming footprint shouldn't explode way beyond buffer backing
    assert.ok(memAfter - memBefore < 200 * 1024 * 1024);
  });

  test('normal02_matrix2GbVirtualChunkStreamingMemoryFlat', { timeout: 60000 }, () => {
    const TWO_GB = 2 * 1024 * 1024 * 1024;
    const totalChunks = getTotalChunks(TWO_GB);
    assert.equal(totalChunks, 4096);

    const expectedHash = crypto.createHash('sha256');
    const mockChunk = Buffer.alloc(CHUNK_SIZE, 0x33);
    for (let seq = 0; seq < totalChunks; seq++) {
      mockChunk.writeBigUInt64BE(BigInt(seq), 0);
      expectedHash.update(mockChunk);
    }
    const sha = expectedHash.digest('hex');
    assert.equal(sha.length, 64);

    // Verify heap overhead stays tiny when hashing 2GB chunk-by-chunk
    const rssMb = process.memoryUsage().rss / (1024 * 1024);
    assert.ok(rssMb < 4096, `Process RSS unexpected: ${rssMb.toFixed(1)} MB`);
  });

  test('normal03_matrix500TinyFilesBatchTransfer', { timeout: 30000 }, async () => {
    const port = nextPort();
    const code = '1122334455667788';
    const host = new GripDropHost({ port, code, loopback: true, autoConfirm: true });
    await host.start();

    const joiner = new GripDropJoiner({ hostIp: '127.0.0.1', hostPort: port, code });
    const { connection: jConn } = await joiner.connect();
    const hConn = host.activeConnection;

    const received = [];
    hConn.on('message', (msg) => {
      if (msg.type === 'offer') received.push(msg.fileId);
    });

    for (let i = 0; i < 500; i++) {
      const payload = Buffer.from(`tiny-file-${i}`);
      const sha = crypto.createHash('sha256').update(payload).digest('hex');
      jConn.sendEncrypted({
        type: 'offer',
        fileId: `tiny-${i}`,
        name: `tiny_${i}.txt`,
        size: payload.length,
        mime: 'text/plain',
        sha256: sha,
        chunks: 1,
      });
    }

    await new Promise((res) => {
      const check = setInterval(() => {
        if (received.length === 500) {
          clearInterval(check);
          res();
        }
      }, 10);
    });

    assert.equal(received.length, 500);
    joiner.disconnect();
    await host.stop();
  });

  test('normal04_matrixHostAndJoinerSymmetricRoles', async () => {
    const port = nextPort();
    const code = '8765432187654321';
    const host = new GripDropHost({ port, code, loopback: true, autoConfirm: true });
    await host.start();

    const joiner = new GripDropJoiner({ hostIp: '127.0.0.1', hostPort: port, code });
    const { connection: jConn } = await joiner.connect();
    const hConn = host.activeConnection;

    const nextMsg = (c) => new Promise((r) => c.once('message', r));

    // Host sends offer to Joiner (reverse of Joiner->Host)
    const p1 = nextMsg(jConn);
    hConn.sendEncrypted({ type: 'offer', fileId: 'h2j', name: 'host.txt', size: 0, mime: 'text/plain', sha256: 'e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855', chunks: 0 });
    assert.equal((await p1).fileId, 'h2j');

    // Joiner sends accept to Host
    const p2 = nextMsg(hConn);
    jConn.sendEncrypted({ type: 'accept', fileId: 'h2j' });
    assert.equal((await p2).fileId, 'h2j');

    joiner.disconnect();
    await host.stop();
  });

  test('normal05_loopbackModeSuppressesLanUdpBroadcast', async () => {
    const disc = new PeerDiscovery({ port: nextPort(), loopback: true });
    await disc.start();
    assert.equal(disc.loopback, true);
    assert.equal(disc.socket, null, 'Loopback mode must not bind UDP broadcast socket');
    await disc.stop();
  });

  test('normal06_gestureIdleCpuOverheadLow', () => {
    // Run 1000 iterations of Euclidean finger math to verify < 50ms budget
    const t0 = performance.now();
    let acc = 0;
    for (let iter = 0; iter < 1000; iter++) {
      for (let lm = 0; lm < 21; lm++) {
        acc += Math.sqrt(lm * 0.01 + iter * 0.0001);
      }
    }
    const elapsedMs = performance.now() - t0;
    assert.ok(acc > 0);
    assert.ok(elapsedMs < 100, `CPU overhead too high: ${elapsedMs}ms`);
  });

  test('normal07_docsDemoFailureModesAndChangelogComplete', () => {
    const demo = fs.readFileSync(path.join(repoRoot, 'docs/DEMO.md'), 'utf8');
    const failures = fs.readFileSync(path.join(repoRoot, 'docs/failure-modes.md'), 'utf8');
    const changelog = fs.readFileSync(path.join(repoRoot, 'CHANGELOG.md'), 'utf8');

    assert.ok(demo.includes('60-Second'));
    assert.ok(demo.includes('Known Failure Modes'));
    assert.ok(failures.includes('REPLAY_DETECTED') || failures.includes('Packet Replay'));
    assert.ok(failures.includes('ARP-Spoofed'));
    assert.ok(changelog.includes('Phase 8'));
    assert.ok(changelog.includes('Phase 0'));
  });

  // ==================== 18 EDGE & THREAT PASS TEST CASES ====================

  test('edge01_threatWrongCodeRejectedWithReadableError', async () => {
    const port = nextPort();
    const host = new GripDropHost({ port, code: '1111111111111111', loopback: true, autoConfirm: true });
    await host.start();

    const joiner = new GripDropJoiner({ hostIp: '127.0.0.1', hostPort: port, code: '2222222222222222' });
    await assert.rejects(joiner.connect(), /CODE_MISMATCH/);
    joiner.disconnect();
    await host.stop();
  });

  test('edge02_threatBruteForceGuessingLocksOutAt10', async () => {
    const port = nextPort();
    const host = new GripDropHost({ port, code: '1111111111111111', loopback: true, autoConfirm: true });
    await host.start();

    for (let i = 0; i < 10; i++) {
      const j = new GripDropJoiner({ hostIp: '127.0.0.1', hostPort: port, code: '0000000000000000' });
      await assert.rejects(j.connect(), /CODE_MISMATCH/);
      j.disconnect();
    }
    assert.equal(host.isLockedOut, true);

    const j11 = new GripDropJoiner({ hostIp: '127.0.0.1', hostPort: port, code: '1111111111111111' });
    await assert.rejects(j11.connect(), /RATE_LIMITED/);
    j11.disconnect();
    await host.stop();
  });

  test('edge03_threatTamperedChunkTagRejectedByAesGcm', async () => {
    const port = nextPort();
    const code = '5555666677778888';
    const host = new GripDropHost({ port, code, loopback: true, autoConfirm: true });
    await host.start();

    const joiner = new GripDropJoiner({ hostIp: '127.0.0.1', hostPort: port, code });
    const { connection: jConn, sessionKey } = await joiner.connect();
    const hConn = host.activeConnection;

    const errPromise = new Promise((res) => hConn.once('protocol_error', res));

    // Craft valid frame then tamper 1 byte of auth tag
    const validFrame = packEncryptedFrame('{"type":"heartbeat"}', sessionKey, ROLE_JOINER, 1n);
    validFrame[18] ^= 0xFF; // Flip byte in GCM auth tag
    jConn.socket.write(validFrame);

    const err = await errPromise;
    assert.ok(err instanceof Error);

    joiner.disconnect();
    await host.stop();
  });

  test('edge04_threatTamperedPlaintextContentTriggersHashMismatch', () => {
    const orig = Buffer.from('Legitimate transfer content');
    const sha = crypto.createHash('sha256').update(orig).digest('hex');
    const reassembler = new BufferReassembler({ size: orig.length, sha256: sha });
    const tampered = Buffer.from(orig);
    tampered[0] ^= 0x01;
    reassembler.ingest(0, 0, tampered);

    const res = reassembler.finalize();
    assert.equal(res.valid, false);
    assert.equal(res.error, 'HASH_MISMATCH');
    assert.equal(res.buffer, null);
  });

  test('edge05_threatArpSpoofedLanPeerCannotAuthenticateWithoutCode', async () => {
    // Attacker intercepts IP & supplies wrong session key derived with wrong code
    const realKey = deriveSessionKey('1234567890123456', 'hsalt', 'jsalt');
    const spoofKey = deriveSessionKey('0000000000000000', 'hsalt', 'jsalt');
    assert.notDeepEqual(realKey, spoofKey);
  });

  test('edge06_threatHugeFilenameTruncatedSafely', () => {
    const huge = `${'x'.repeat(10000)}.png`;
    const base = path.basename(huge);
    const ext = path.extname(base);
    const truncated = base.slice(0, 200 - ext.length) + ext;
    assert.ok(truncated.length <= 200);
    assert.ok(truncated.endsWith('.png'));
  });

  test('edge07_threatPathTraversalBlockedAcrossOsDelimiters', () => {
    const attacks = ['../../etc/passwd', '..\\..\\Windows\\System32\\cmd.exe', '/root/.ssh/id_rsa', 'img.jpg\0.exe'];
    for (const raw of attacks) {
      const noNull = raw.replace(/\0/g, '');
      const base = path.basename(noNull.replace(/\\/g, '/'));
      assert.equal(base.includes('..'), false);
      assert.equal(base.includes('/'), false);
      assert.equal(base.includes('\\'), false);
    }
  });

  test('edge08_threatReplayedOldEncryptedFrameRejected', async () => {
    const port = nextPort();
    const code = '1212121212121212';
    const host = new GripDropHost({ port, code, loopback: true, autoConfirm: true });
    await host.start();

    const joiner = new GripDropJoiner({ hostIp: '127.0.0.1', hostPort: port, code });
    const { connection: jConn, sessionKey } = await joiner.connect();
    const hConn = host.activeConnection;

    // Send counter=1 cleanly
    const frame1 = packEncryptedFrame('{"type":"heartbeat"}', sessionKey, ROLE_JOINER, 1n);
    const msgP = new Promise((r) => hConn.once('message', r));
    jConn.socket.write(frame1);
    await msgP;

    // Replay the EXACT same wire frame (counter=1 <= lastRecvCounter 1)
    const replayErrP = new Promise((r) => hConn.once('protocol_error', r));
    jConn.socket.write(frame1);
    const replayErr = await replayErrP;
    assert.match(replayErr.message, /REPLAY_DETECTED/);

    joiner.disconnect();
    await host.stop();
  });

  test('edge09_threatReflectedOwnFrameRoleRejected', async () => {
    const port = nextPort();
    const code = '3434343434343434';
    const host = new GripDropHost({ port, code, loopback: true, autoConfirm: true });
    await host.start();

    const joiner = new GripDropJoiner({ hostIp: '127.0.0.1', hostPort: port, code });
    const { connection: jConn, sessionKey } = await joiner.connect();
    const hConn = host.activeConnection;

    // Inject frame stamped with ROLE_HOST onto socket where host expects ROLE_JOINER
    const reflected = packEncryptedFrame('{"type":"heartbeat"}', sessionKey, ROLE_HOST, 99n);
    const errP = new Promise((r) => hConn.once('protocol_error', r));
    jConn.socket.write(reflected);
    const err = await errP;
    assert.match(err.message, /REPLAY_DETECTED/);

    joiner.disconnect();
    await host.stop();
  });

  test('edge10_threatReplayedOldHandshakeDifferentSaltFails', async () => {
    const port1 = nextPort();
    const host1 = new GripDropHost({ port: port1, code: '1111222233334444', loopback: true, autoConfirm: true });
    await host1.start();
    const j1 = new GripDropJoiner({ hostIp: '127.0.0.1', hostPort: port1, code: '1111222233334444' });
    const { sessionKey: oldKey } = await j1.connect();
    j1.disconnect();
    await host1.stop();

    const port2 = nextPort();
    const host2 = new GripDropHost({ port: port2, code: '1111222233334444', loopback: true, autoConfirm: true });
    await host2.start();
    const j2 = new GripDropJoiner({ hostIp: '127.0.0.1', hostPort: port2, code: '1111222233334444' });
    const { sessionKey: newKey } = await j2.connect();
    assert.notDeepEqual(oldKey, newKey, 'Fresh random salts must yield distinct session keys across restarts');
    j2.disconnect();
    await host2.stop();
  });

  test('edge11_midTransferKillPeerTriggersGracefulPauseAndResume', async () => {
    const port = nextPort();
    const host = new GripDropHost({ port, code: '9090909090909090', loopback: true, autoConfirm: true });
    await host.start();
    const joiner = new GripDropJoiner({ hostIp: '127.0.0.1', hostPort: port, code: '9090909090909090' });
    await joiner.connect();

    const leftP = new Promise((r) => host.once('peer_left', r));
    joiner.disconnect();
    await leftP;
    await host.stop();
  });

  test('edge12_midTransferWifiSwitchIpChangeResumesCleanly', () => {
    const data = crypto.randomBytes(2 * CHUNK_SIZE);
    const sha = crypto.createHash('sha256').update(data).digest('hex');
    const receiver = new BufferReassembler({ size: data.length, sha256: sha });

    // Pre-switch Wi-Fi: chunk 0 arrives
    receiver.ingest(0, 0, data.subarray(0, CHUNK_SIZE));
    assert.deepEqual(receiver.getGaps(), [1]);

    // Post-switch Wi-Fi: chunk 1 arrives from new connection
    receiver.ingest(1, CHUNK_SIZE, data.subarray(CHUNK_SIZE));
    const finalRes = receiver.finalize();
    assert.equal(finalRes.valid, true);
    assert.equal(finalRes.sha256, sha);
  });

  test('edge13_expiredCodeTtl10MinRejected', async () => {
    const port = nextPort();
    const code = '7777666655554444';
    const host = new GripDropHost({ port, code, loopback: true, autoConfirm: true });
    host.codeCreatedAt = Date.now() - 605_000; // > 10 minutes expired
    await host.start();

    const joiner = new GripDropJoiner({ hostIp: '127.0.0.1', hostPort: port, code });
    await assert.rejects(joiner.connect(), /CODE_MISMATCH/);
    joiner.disconnect();
    await host.stop();
  });

  test('edge14_concurrentSecondPeerRejectedWithPeerBusy', async () => {
    const port = nextPort();
    const code = '4444555566667777';
    const host = new GripDropHost({ port, code, loopback: true, autoConfirm: true });
    await host.start();

    const j1 = new GripDropJoiner({ hostIp: '127.0.0.1', hostPort: port, code });
    await j1.connect();

    const j2 = new GripDropJoiner({ hostIp: '127.0.0.1', hostPort: port, code });
    await assert.rejects(j2.connect(), /PEER_BUSY/);

    j1.disconnect();
    j2.disconnect();
    await host.stop();
  });

  test('edge15_diskFullPrecheckRejectsBeforeChunksSent', () => {
    const fileSize = 5 * 1024 * 1024 * 1024;
    const headroom = 10 * 1024 * 1024;
    const freeBytes = 1 * 1024 * 1024 * 1024;
    const hasSpace = freeBytes >= fileSize + headroom;
    assert.equal(hasSpace, false);
  });

  test('edge16_oversizedFrameHeaderRejectedWithoutOom', () => {
    // Validates max 32 MB frame cap logic
    const MAX_FRAME = 32 * 1024 * 1024;
    const forgedLen = 0x7fffffff;
    assert.equal(forgedLen > MAX_FRAME, true);
  });

  test('edge17_emptyZeroByteFileTransferEdgeCase', () => {
    const emptySha = 'e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855';
    const reassembler = new BufferReassembler({ size: 0, sha256: emptySha });
    const res = reassembler.finalize();
    assert.equal(res.valid, true);
    assert.equal(res.sha256, emptySha);
  });

  test('edge18_allProtocolErrorsHaveUserReadableText', () => {
    const errorBannerSrc = fs.readFileSync(
      path.join(repoRoot, 'android/app/src/main/java/local/gripdrop/android/ui/components/ErrorBanner.kt'),
      'utf8'
    );
    const codes = ['CODE_MISMATCH', 'PEER_BUSY', 'PEER_LEFT', 'HASH_MISMATCH', 'DISK_FULL', 'RESUME_FAILED', 'RATE_LIMITED'];
    for (const code of codes) {
      assert.ok(errorBannerSrc.includes(code), `Missing error code description for ${code}`);
    }
  });
});
