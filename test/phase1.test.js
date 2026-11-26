'use strict';

const { test, describe, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const net = require('node:net');
const { spawn } = require('node:child_process');

const { GripDropHost } = require('../shared/transport/host');
const { GripDropJoiner } = require('../shared/transport/joiner');
const { FileSender, FileReceiver } = require('../shared/transport/transfer');

let portCounter = 54000;
function getPort() {
  return ++portCounter;
}

describe('Phase 1 Acceptance Suite', () => {
  const fixturePath = path.resolve(__dirname, '../shared/fixtures/5mb.bin');
  const expectedHash = fs.readFileSync(path.resolve(__dirname, '../shared/fixtures/sha256.txt'), 'utf8').trim();
  const testOutDir = path.resolve(__dirname, '../temp_test_downloads');

  before(async () => {
    await fs.promises.mkdir(testOutDir, { recursive: true });
  });

  after(async () => {
    await fs.promises.rm(testOutDir, { recursive: true, force: true }).catch(() => {});
  });

  test('Two processes on one machine via --loopback exchange a file and print byte-identical SHA-256', { timeout: 30000 }, async () => {
    const loopbackPort = getPort();
    const cliPath = path.resolve(__dirname, '../shared/transport/cli.js');
    const pairCode = '1234567890123456';

    // 1. Spawn Host Process in loopback mode (as Receiver)
    const hostProcess = spawn(process.execPath, [
      cliPath,
      '--loopback',
      '--host',
      '--port', String(loopbackPort),
      '--code', pairCode,
      '--out-dir', testOutDir,
    ]);

    let hostSha256 = null;
    let hostReady = false;

    hostProcess.stdout.on('data', (d) => {
      const text = d.toString();
      if (text.includes('HOST_READY')) hostReady = true;
      const match = text.match(/TRANSFER_COMPLETE: sha256=([0-9a-fA-F]{64})/);
      if (match) hostSha256 = match[1];
    });

    hostProcess.stderr.on('data', (d) => {
      console.error('Host stderr:', d.toString());
    });

    // Wait for host ready
    const startWait = Date.now();
    while (!hostReady && Date.now() - startWait < 5000) {
      await new Promise((r) => setTimeout(r, 50));
    }
    assert.equal(hostReady, true, 'Host process must become ready within 5s');

    // 2. Spawn Joiner Process in loopback mode (as Sender)
    const joinerProcess = spawn(process.execPath, [
      cliPath,
      '--loopback',
      '--join',
      '--target-port', String(loopbackPort),
      '--code', pairCode,
      '--file', fixturePath,
    ]);

    let joinerSha256 = null;
    joinerProcess.stdout.on('data', (d) => {
      const text = d.toString();
      const match = text.match(/TRANSFER_COMPLETE: sha256=([0-9a-fA-F]{64})/);
      if (match) joinerSha256 = match[1];
    });

    joinerProcess.stderr.on('data', (d) => {
      console.error('Joiner stderr:', d.toString());
    });

    // Wait for both processes to complete transfer
    await Promise.all([
      new Promise((res) => hostProcess.on('exit', res)),
      new Promise((res) => joinerProcess.on('exit', res)),
    ]);

    assert.ok(hostSha256, 'Host must output transfer complete SHA-256');
    assert.ok(joinerSha256, 'Joiner must output transfer complete SHA-256');
    assert.equal(hostSha256.toLowerCase(), expectedHash.toLowerCase(), 'Host received file must match fixture hash');
    assert.equal(joinerSha256.toLowerCase(), expectedHash.toLowerCase(), 'Joiner sent file must match fixture hash');
    assert.equal(hostSha256.toLowerCase(), joinerSha256.toLowerCase(), 'Both processes must print byte-identical SHA-256');
  });

  test('Wrong code -> CODE_MISMATCH and lockout at attempt 10', { timeout: 30000 }, async () => {
    const hostPort = getPort();
    const realCode = '9999888877776666';
    const badCode = '1111222233334444';

    const host = new GripDropHost({
      port: hostPort,
      code: realCode,
      loopback: true,
      autoConfirm: true,
    });
    await host.start();

    // Perform 9 wrong attempts -> CODE_MISMATCH
    for (let attempt = 1; attempt <= 9; attempt++) {
      const joiner = new GripDropJoiner({
        hostIp: '127.0.0.1',
        hostPort,
        code: badCode,
      });

      await assert.rejects(
        joiner.connect(),
        (err) => err.message.includes('CODE_MISMATCH'),
        `Attempt ${attempt} must fail with CODE_MISMATCH`
      );
      assert.equal(host.badCodeAttempts, attempt);
      assert.equal(host.isLockedOut, false);
      joiner.disconnect();
    }

    // 10th attempt -> triggers lockout
    const joiner10 = new GripDropJoiner({
      hostIp: '127.0.0.1',
      hostPort,
      code: badCode,
    });

    await assert.rejects(
      joiner10.connect(),
      (err) => err.message.includes('CODE_MISMATCH'),
      'Attempt 10 must fail with CODE_MISMATCH'
    );
    assert.equal(host.badCodeAttempts, 10);
    assert.equal(host.isLockedOut, true, 'Host must be permanently locked out at attempt 10');
    joiner10.disconnect();

    // Subsequent connection after lockout is rejected
    const joinerPostLockout = new GripDropJoiner({
      hostIp: '127.0.0.1',
      hostPort,
      code: realCode, // even with right code
    });

    await assert.rejects(
      joinerPostLockout.connect(),
      (err) => err.message.includes('RATE_LIMITED'),
      'Locked out host must reject subsequent connections'
    );
    joinerPostLockout.disconnect();

    await host.stop();
  });

  test('Wireshark/tcpdump packet inspection on loopback shows no plaintext filename', { timeout: 30000 }, async () => {
    // Intercept all raw TCP stream bytes passing between peer sockets
    const testSecretFileName = 'super_confidential_financial_report_2026.pdf';
    const secretFilePath = path.join(testOutDir, testSecretFileName);
    fs.writeFileSync(secretFilePath, Buffer.from('Confidential payload content to verify wire encryption'));

    const proxyPort = getPort();
    const realHostPort = getPort();
    const pairCode = '5555444433332222';

    // Start host
    const host = new GripDropHost({
      port: realHostPort,
      code: pairCode,
      loopback: true,
      autoConfirm: true,
    });
    await host.start();

    // Set up transparent TCP sniffer proxy on loopback
    const capturedWireChunks = [];
    const proxyServer = net.createServer((clientSocket) => {
      const serverSocket = net.createConnection({ host: '127.0.0.1', port: realHostPort });

      clientSocket.on('data', (buf) => {
        capturedWireChunks.push(Buffer.from(buf));
        serverSocket.write(buf);
      });

      serverSocket.on('data', (buf) => {
        capturedWireChunks.push(Buffer.from(buf));
        clientSocket.write(buf);
      });

      clientSocket.on('close', () => serverSocket.destroy());
      serverSocket.on('close', () => clientSocket.destroy());
    });

    await new Promise((r) => proxyServer.listen(proxyPort, '127.0.0.1', r));

    // Connect receiver on host side
    let receiverPromise;
    host.on('paired', ({ connection }) => {
      const receiver = new FileReceiver(connection, testOutDir);
      receiverPromise = new Promise((resolve) => {
        receiver.on('file_received', resolve);
      });
    });

    // Joiner connects through proxy and sends file
    const joiner = new GripDropJoiner({
      hostIp: '127.0.0.1',
      hostPort: proxyPort,
      code: pairCode,
    });
    await joiner.connect();

    const sender = new FileSender(joiner.connection, secretFilePath);
    await sender.start();
    await receiverPromise;

    // Analyze all captured wire traffic
    const totalCapturedBytes = Buffer.concat(capturedWireChunks);
    const wireStringAscii = totalCapturedBytes.toString('ascii');
    const wireStringUtf8 = totalCapturedBytes.toString('utf8');

    // Assert secret filename is NOT present in any packet
    assert.equal(
      wireStringAscii.includes(testSecretFileName),
      false,
      'Wire packets must NOT contain the plaintext filename (ASCII scan)'
    );
    assert.equal(
      wireStringUtf8.includes(testSecretFileName),
      false,
      'Wire packets must NOT contain the plaintext filename (UTF-8 scan)'
    );

    // Also assert parts of secret filename are not leaked
    assert.equal(wireStringUtf8.includes('super_confidential'), false);
    assert.equal(wireStringUtf8.includes('financial_report'), false);

    joiner.disconnect();
    await host.stop();
    await new Promise((r) => proxyServer.close(r));
    fs.unlinkSync(secretFilePath);
  });

  test('Single pairing enforcement: rejects concurrent second peer with PEER_BUSY', { timeout: 30000 }, async () => {
    const hostPort = getPort();
    const pairCode = '7777888899990000';

    const host = new GripDropHost({
      port: hostPort,
      code: pairCode,
      loopback: true,
      autoConfirm: true,
    });
    await host.start();

    // First peer connects
    const joiner1 = new GripDropJoiner({
      hostIp: '127.0.0.1',
      hostPort,
      code: pairCode,
    });
    await joiner1.connect();
    assert.equal(joiner1.isPaired, true);

    // Second peer attempts to connect concurrently
    const joiner2 = new GripDropJoiner({
      hostIp: '127.0.0.1',
      hostPort,
      code: pairCode,
    });

    await assert.rejects(
      joiner2.connect(),
      (err) => err.message.includes('PEER_BUSY'),
      'Second concurrent peer must be rejected with PEER_BUSY'
    );

    joiner1.disconnect();
    joiner2.disconnect();
    await host.stop();
  });
});
