'use strict';

const net = require('node:net');
const EventEmitter = require('node:events');
const {
  generateSalt,
  deriveSessionKey,
  ROLE_JOINER,
} = require('./crypto');
const { SecurePeerConnection } = require('./connection');

class GripDropJoiner extends EventEmitter {
  constructor(options = {}) {
    super();
    this.name = options.name || 'GripDrop-Joiner';
    this.devId = options.devId || 'joiner-device-02';
    this.hostIp = options.hostIp || '127.0.0.1';
    this.hostPort = options.hostPort || 52821;
    this.code = options.code || null;
    this.salt = generateSalt();

    this.connection = null;
    this.hostSalt = null;
    this.sessionKey = null;
    this.isPaired = false;
  }

  connect() {
    return new Promise((resolve, reject) => {
      const socket = net.createConnection({ host: this.hostIp, port: this.hostPort }, () => {
        this.connection = new SecurePeerConnection(socket, ROLE_JOINER);
        this.connection.on('error', () => {});
        this._setupListeners(resolve, reject);
        
        // Send initial hello handshake
        this.connection.sendPlain({
          type: 'hello',
          devId: this.devId,
          name: this.name,
          salt: this.salt,
        });
      });

      socket.on('error', (err) => {
        this.emit('error', err);
        reject(err);
      });
    });
  }

  _setupListeners(resolve, reject) {
    this.connection.on('message', async (msg) => {
      if (msg.type === 'welcome') {
        this.hostSalt = msg.salt;
        this.emit('welcome_received', {
          devId: msg.devId,
          name: msg.name,
          codeTtlSec: msg.codeTtlSec,
        });

        if (this.code) {
          try {
            const pairedInfo = await this.submitCode(this.code);
            resolve(pairedInfo);
          } catch (err) {
            reject(err);
          }
        }
      } else if (msg.type === 'heartbeat_ack' && !this.isPaired) {
        this.isPaired = true;
        this.emit('paired', { connection: this.connection, sessionKey: this.sessionKey });
      } else if (msg.type === 'error') {
        this.emit('protocol_error', msg);
        if (msg.code === 'CODE_MISMATCH' || msg.code === 'PEER_BUSY' || msg.code === 'RATE_LIMITED') {
          reject(new Error(`Server error: ${msg.code} - ${msg.detail || ''}`));
        }
      } else {
        this.emit('message', msg);
      }
    });

    this.connection.on('close', () => {
      this.isPaired = false;
      this.emit('close');
    });
  }

  submitCode(code) {
    return new Promise((resolve, reject) => {
      if (!this.hostSalt) {
        return reject(new Error('Cannot submit code before receiving welcome handshake'));
      }
      this.code = code;

      // Prepare derived key
      try {
        this.sessionKey = deriveSessionKey(this.code, this.hostSalt, this.salt);
        this.connection.setSessionKey(this.sessionKey);
      } catch (err) {
        return reject(err);
      }

      const onPaired = (info) => {
        this.connection.off('protocol_error', onErr);
        resolve(info);
      };
      const onErr = (err) => {
        this.off('paired', onPaired);
        reject(err instanceof Error ? err : new Error(err.code || 'AUTH_FAILED'));
      };

      this.once('paired', onPaired);
      this.connection.once('protocol_error', onErr);

      // Send auth verification frame with code
      this.connection.sendPlain({
        type: 'auth_verify',
        code: this.code,
      });
    });
  }

  disconnect() {
    if (this.connection) {
      try {
        this.connection.close();
      } catch {}
      this.connection = null;
    }
  }
}

module.exports = {
  GripDropJoiner,
};
