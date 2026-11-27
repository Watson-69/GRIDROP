'use strict';

const EventEmitter = require('node:events');
const {
  packPlainFrame,
  packEncryptedFrame,
  unpackEncryptedFrame,
  ROLE_HOST,
  ROLE_JOINER,
} = require('./crypto');

/**
 * Manages length-prefixed stream framing, encryption, and dispatch over a net.Socket.
 */
class SecurePeerConnection extends EventEmitter {
  constructor(socket, role = ROLE_JOINER) {
    super();
    this.socket = socket;
    this.role = role;
    this.sessionKey = null;
    this.sendCounter = 1n;
    this.lastRecvCounter = 0n;
    this.receiveBuffer = Buffer.alloc(0);
    this.isClosed = false;

    this._setupSocketListeners();
  }

  _setupSocketListeners() {
    this.socket.on('data', (chunk) => {
      this.receiveBuffer = Buffer.concat([this.receiveBuffer, chunk]);
      this._processBuffer();
    });

    this.socket.on('error', (err) => {
      if (err.code === 'ECONNRESET' || err.code === 'EPIPE' || err.code === 'ECONNABORTED') {
        // Normal socket reset on peer disconnect
        return;
      }
      this.emit('error', err);
    });

    this.socket.on('close', (hadError) => {
      this.isClosed = true;
      this.emit('close', hadError);
    });
  }

  _processBuffer() {
    while (this.receiveBuffer.length >= 4) {
      const payloadLen = this.receiveBuffer.readUInt32BE(0);
      const totalFrameLen = 4 + payloadLen;

      if (this.receiveBuffer.length < totalFrameLen) {
        // Need more data from socket
        break;
      }

      const framePayload = this.receiveBuffer.subarray(4, totalFrameLen);
      this.receiveBuffer = this.receiveBuffer.subarray(totalFrameLen);

      try {
        let msg;
        // If the frame payload begins with '{' (0x7B), it's plaintext JSON (e.g. handshake or unauthenticated error)
        if (framePayload.length > 0 && framePayload[0] === 0x7B) {
          msg = JSON.parse(framePayload.toString('utf8'));
        } else if (this.sessionKey) {
          // Enforce monotonic counter & peer role prefix to thwart replay attacks
          if (framePayload.length < 28) {
            throw new Error('Encrypted frame too short');
          }
          const senderRole = framePayload.readUInt32BE(0);
          const counter = framePayload.readBigUInt64BE(4);
          const expectedPeerRole = this.role === ROLE_HOST ? ROLE_JOINER : ROLE_HOST;
          if (senderRole !== expectedPeerRole || counter <= this.lastRecvCounter) {
            throw new Error('REPLAY_DETECTED: Invalid nonce role or non-monotonic counter');
          }
          // Encrypted frame: unpack and decrypt
          const decrypted = unpackEncryptedFrame(framePayload, this.sessionKey);
          this.lastRecvCounter = counter;
          msg = JSON.parse(decrypted.toString('utf8'));
        } else {
          // Plain frame
          msg = JSON.parse(framePayload.toString('utf8'));
        }
        this.emit('message', msg);
      } catch (err) {
        this.emit('protocol_error', err);
      }
    }
  }

  setSessionKey(key) {
    this.sessionKey = key;
  }

  sendPlain(msg) {
    if (this.isClosed) throw new Error('Cannot send on closed connection');
    const frame = packPlainFrame(msg);
    this.socket.write(frame);
  }

  sendEncrypted(msg) {
    if (this.isClosed) throw new Error('Cannot send on closed connection');
    if (!this.sessionKey) throw new Error('Session key not established for encrypted send');

    const jsonStr = typeof msg === 'string' ? msg : JSON.stringify(msg);
    const frame = packEncryptedFrame(jsonStr, this.sessionKey, this.role, this.sendCounter);
    this.sendCounter += 1n;
    this.socket.write(frame);
  }

  close() {
    if (!this.isClosed) {
      this.isClosed = true;
      this.socket.end();
    }
  }

  destroy() {
    this.isClosed = true;
    this.socket.destroy();
  }
}

module.exports = {
  SecurePeerConnection,
};
