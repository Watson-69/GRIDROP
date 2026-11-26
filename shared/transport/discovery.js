'use strict';

const dgram = require('node:dgram');
const os = require('node:os');
const crypto = require('node:crypto');
const EventEmitter = require('node:events');

const DEFAULT_DISCOVERY_PORT = 52820;
const BROADCAST_INTERVAL_MS = 2000;

function getLocalIpAddresses() {
  const interfaces = os.networkInterfaces();
  const addresses = [];
  for (const name of Object.keys(interfaces)) {
    for (const iface of interfaces[name]) {
      if (iface.family === 'IPv4' && !iface.internal) {
        addresses.push(iface.address);
      }
    }
  }
  return addresses.length > 0 ? addresses : ['127.0.0.1'];
}

class PeerDiscovery extends EventEmitter {
  constructor(options = {}) {
    super();
    this.name = options.name || `GripDrop-${os.hostname().slice(0, 8)}`;
    this.port = options.port || 52821;
    this.discoveryPort = options.discoveryPort || DEFAULT_DISCOVERY_PORT;
    this.fingerprint = options.fingerprint || crypto.randomBytes(8).toString('hex');
    this.loopback = options.loopback || false;
    this.socket = null;
    this.broadcastTimer = null;
    this.discoveredPeers = new Map();
  }

  start() {
    if (this.loopback) {
      // Loopback mode: broadcast disabled per specification
      return;
    }

    this.socket = dgram.createSocket({ type: 'udp4', reuseAddr: true });

    this.socket.on('error', (err) => {
      this.emit('error', err);
    });

    this.socket.on('message', (msg, rinfo) => {
      try {
        const data = JSON.parse(msg.toString('utf8'));
        if (data.fingerprint && data.fingerprint !== this.fingerprint && data.port) {
          const peer = {
            name: data.name || 'Unknown Peer',
            ip: data.ip || rinfo.address,
            port: data.port,
            fingerprint: data.fingerprint,
            lastSeen: Date.now(),
          };
          const key = `${peer.ip}:${peer.port}`;
          this.discoveredPeers.set(key, peer);
          this.emit('peer', peer);
        }
      } catch {
        // Ignore malformed broadcast messages
      }
    });

    this.socket.bind(this.discoveryPort, () => {
      try {
        this.socket.setBroadcast(true);
      } catch (e) {
        // Broadcast set error handled gracefully
      }
      this._startBroadcasting();
    });
  }

  _startBroadcasting() {
    const broadcast = () => {
      if (!this.socket) return;
      const localIps = getLocalIpAddresses();
      const payload = Buffer.from(
        JSON.stringify({
          name: this.name,
          ip: localIps[0],
          port: this.port,
          fingerprint: this.fingerprint,
        }),
        'utf8'
      );

      this.socket.send(payload, 0, payload.length, this.discoveryPort, '255.255.255.255', (err) => {
        if (err && err.code !== 'ENETUNREACH') {
          // Suppress network unreachable warnings on disconnected adapters
        }
      });
    };

    broadcast();
    this.broadcastTimer = setInterval(broadcast, BROADCAST_INTERVAL_MS);
  }

  stop() {
    if (this.broadcastTimer) {
      clearInterval(this.broadcastTimer);
      this.broadcastTimer = null;
    }
    if (this.socket) {
      try {
        this.socket.close();
      } catch {}
      this.socket = null;
    }
  }

  /**
   * Manual IP entry fallback when broadcast is blocked by network.
   *
   * @param {string} ip Target peer IP address
   * @param {number} port Target peer port
   * @returns {object} Peer descriptor
   */
  connectManual(ip, port) {
    return {
      name: `Manual-${ip}:${port}`,
      ip,
      port: Number(port),
      fingerprint: 'manual',
    };
  }
}

module.exports = {
  PeerDiscovery,
  DEFAULT_DISCOVERY_PORT,
  getLocalIpAddresses,
};
