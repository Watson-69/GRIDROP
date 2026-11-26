'use strict';

const net = require('node:net');
const EventEmitter = require('node:events');
const {
  generateCode,
  generateSalt,
  deriveSessionKey,
  ROLE_HOST,
} = require('./crypto');
const { SecurePeerConnection } = require('./connection');

const CODE_TTL_SEC = 600; // 10 minutes
const MAX_BAD_ATTEMPTS = 10;
const RATE_LIMIT_WINDOW_MS = 10000;
const MAX_ATTEMPTS_PER_WINDOW = 30;

class GripDropHost extends EventEmitter {
  constructor(options = {}) {
    super();
    this.name = options.name || 'GripDrop-Host';
    this.devId = options.devId || 'host-device-01';
    this.port = options.port || 52821;
    this.code = options.code || generateCode();
    this.codeCreatedAt = Date.now();
    this.salt = generateSalt();

    this.server = null;
    this.activeConnection = null;
    this.isPaired = false;
    this.badCodeAttempts = 0;
    this.isLockedOut = false;
    this.rateLimitMap = new Map(); // ip -> [timestamps]

    this.autoConfirm = options.autoConfirm !== undefined ? options.autoConfirm : true;
  }

  isCodeValid() {
    const elapsedSec = (Date.now() - this.codeCreatedAt) / 1000;
    return elapsedSec < CODE_TTL_SEC;
  }

  _checkRateLimit(ip) {
    const now = Date.now();
    const attempts = this.rateLimitMap.get(ip) || [];
    const validAttempts = attempts.filter((t) => now - t < RATE_LIMIT_WINDOW_MS);
    if (validAttempts.length >= MAX_ATTEMPTS_PER_WINDOW) {
      return false;
    }
    validAttempts.push(now);
    this.rateLimitMap.set(ip, validAttempts);
    return true;
  }

  start() {
    return new Promise((resolve, reject) => {
      this.server = net.createServer((socket) => {
        this._handleIncomingConnection(socket);
      });

      this.server.on('error', (err) => {
        this.emit('error', err);
        reject(err);
      });

      this.server.listen(this.port, '0.0.0.0', () => {
        this.emit('listening', { port: this.port, code: this.code });
        resolve({ port: this.port, code: this.code });
      });
    });
  }

  _handleIncomingConnection(socket) {
    const clientIp = socket.remoteAddress;

    // 1. Permanent lockout check
    if (this.isLockedOut) {
      const conn = new SecurePeerConnection(socket, ROLE_HOST);
      conn.on('error', () => {});
      conn.sendPlain({
        type: 'error',
        code: 'RATE_LIMITED',
        detail: 'Host is permanently locked out after 10 failed attempts until application restart.',
      });
      setTimeout(() => socket.destroy(), 100);
      return;
    }

    // 2. Rate limiting check
    if (!this._checkRateLimit(clientIp)) {
      const conn = new SecurePeerConnection(socket, ROLE_HOST);
      conn.on('error', () => {});
      conn.sendPlain({
        type: 'error',
        code: 'RATE_LIMITED',
        detail: 'Too many connection attempts. Please wait.',
      });
      setTimeout(() => socket.destroy(), 100);
      return;
    }

    // 3. Single pairing check
    if (this.isPaired || this.activeConnection) {
      const conn = new SecurePeerConnection(socket, ROLE_HOST);
      conn.on('error', () => {});
      conn.sendPlain({
        type: 'error',
        code: 'PEER_BUSY',
        detail: 'Host is actively paired with another peer.',
      });
      setTimeout(() => socket.destroy(), 100);
      return;
    }

    const peerConn = new SecurePeerConnection(socket, ROLE_HOST);
    peerConn.on('error', () => {});
    this.activeConnection = peerConn;
    let peerSalt = null;
    let peerDevId = null;
    let peerName = null;

    peerConn.on('message', (msg) => {
      if (msg.type === 'hello') {
        // Check code TTL
        if (!this.isCodeValid()) {
          peerConn.sendPlain({
            type: 'error',
            code: 'CODE_MISMATCH',
            detail: 'Host 16-digit code has expired.',
          });
          peerConn.close();
          this.activeConnection = null;
          return;
        }

        peerDevId = msg.devId;
        peerName = msg.name;
        peerSalt = msg.salt;

        const remainingTtl = Math.max(1, Math.floor(CODE_TTL_SEC - (Date.now() - this.codeCreatedAt) / 1000));

        // Respond with welcome
        peerConn.sendPlain({
          type: 'welcome',
          devId: this.devId,
          name: this.name,
          salt: this.salt,
          codeTtlSec: remainingTtl,
        });

        this.emit('peer_requested', {
          devId: peerDevId,
          name: peerName,
          confirm: () => this._completeHandshake(peerConn, peerSalt),
        });

        if (this.autoConfirm) {
          this._completeHandshake(peerConn, peerSalt);
        }
      } else if (msg.type === 'auth_verify') {
        // Verify code validation
        if (msg.code !== this.code) {
          this.badCodeAttempts += 1;
          this.emit('bad_code_attempt', { attempts: this.badCodeAttempts, max: MAX_BAD_ATTEMPTS });

          if (this.badCodeAttempts >= MAX_BAD_ATTEMPTS) {
            this.isLockedOut = true;
            this.emit('locked_out');
            peerConn.sendPlain({
              type: 'error',
              code: 'CODE_MISMATCH',
              detail: `Code mismatch. Maximum attempts (${MAX_BAD_ATTEMPTS}) reached. Permanent lockout.`,
            });
            peerConn.close();
            this.activeConnection = null;
            return;
          }

          peerConn.sendPlain({
            type: 'error',
            code: 'CODE_MISMATCH',
            detail: `Code mismatch. Attempt ${this.badCodeAttempts} of ${MAX_BAD_ATTEMPTS}.`,
          });
          peerConn.close();
          this.activeConnection = null;
          return;
        }

        // Code matches: Derive key and secure connection
        const sessionKey = deriveSessionKey(this.code, this.salt, peerSalt);
        peerConn.setSessionKey(sessionKey);
        this.isPaired = true;
        this.badCodeAttempts = 0; // reset on successful pairing

        // Send encrypted verification
        peerConn.sendEncrypted({
          type: 'heartbeat_ack',
        });

        this.emit('paired', { connection: peerConn, sessionKey });
      } else {
        // Forward message to active transfer handler
        this.emit('message', msg);
      }
    });

    peerConn.on('close', () => {
      if (this.activeConnection === peerConn) {
        this.activeConnection = null;
        this.isPaired = false;
        this.emit('peer_left');
      }
    });
  }

  _completeHandshake(peerConn, peerSalt) {
    // Ready for code verification
    this.emit('ready_for_code');
  }

  stop() {
    if (this.activeConnection) {
      try {
        this.activeConnection.close();
      } catch {}
      this.activeConnection = null;
    }
    if (this.server) {
      return new Promise((resolve) => {
        this.server.close(() => {
          this.server = null;
          resolve();
        });
      });
    }
    return Promise.resolve();
  }
}

module.exports = {
  GripDropHost,
  CODE_TTL_SEC,
  MAX_BAD_ATTEMPTS,
};
