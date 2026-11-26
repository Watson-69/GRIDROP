'use strict';

const crypto = require('node:crypto');

const HKDF_INFO = Buffer.from('gripdrop-v1', 'utf8');
const KEY_LEN = 32; // 256 bits for AES-256-GCM
const NONCE_LEN = 12; // 96 bits for AES-GCM
const TAG_LEN = 16; // 128-bit authentication tag

const ROLE_HOST = 0x01;
const ROLE_JOINER = 0x02;

/**
 * Derives a 256-bit symmetric key from a 16-digit code and mutual peer salts.
 * key = HKDF-SHA256(ikm=16-digit code, salt=SHA256(hostSalt || joinerSalt), info="gripdrop-v1")
 *
 * @param {string} code 16-digit pairing code
 * @param {string} hostSalt Hex or raw string salt from host
 * @param {string} joinerSalt Hex or raw string salt from joiner
 * @returns {Buffer} 32-byte derived AES-256 key
 */
function deriveSessionKey(code, hostSalt, joinerSalt) {
  if (typeof code !== 'string' || !/^\d{16}$/.test(code)) {
    throw new Error('Pairing code must be exactly 16 decimal digits');
  }

  // Combine mutual peer salts
  const combinedSalt = crypto.createHash('sha256')
    .update(hostSalt, 'utf8')
    .update(joinerSalt, 'utf8')
    .digest();

  const ikm = Buffer.from(code, 'utf8');

  // HKDF-Extract + HKDF-Expand (RFC 5869)
  const prk = crypto.createHmac('sha256', combinedSalt).update(ikm).digest();
  
  // Expand with info="gripdrop-v1" for 32 bytes
  const hmac = crypto.createHmac('sha256', prk);
  hmac.update(HKDF_INFO);
  hmac.update(Buffer.from([0x01]));
  return hmac.digest().subarray(0, KEY_LEN);
}

/**
 * Creates a unique 12-byte nonce using role prefix and a 64-bit monotonically increasing counter.
 * Nonces are never reused.
 *
 * @param {number} role 1 for Host, 2 for Joiner
 * @param {bigint|number} counter Monotonic message counter
 * @returns {Buffer} 12-byte nonce
 */
function createNonce(role, counter) {
  const nonce = Buffer.alloc(NONCE_LEN);
  nonce.writeUInt32BE(role, 0);
  const bigCounter = BigInt(counter);
  nonce.writeBigUInt64BE(bigCounter, 4);
  return nonce;
}

/**
 * Encrypts a plaintext payload using AES-256-GCM.
 *
 * @param {Buffer|string} plaintext Data to encrypt
 * @param {Buffer} key 32-byte AES key
 * @param {Buffer} nonce 12-byte unique nonce
 * @returns {{ ciphertext: Buffer, tag: Buffer }}
 */
function encryptPayload(plaintext, key, nonce) {
  const data = Buffer.isBuffer(plaintext) ? plaintext : Buffer.from(plaintext, 'utf8');
  const cipher = crypto.createCipheriv('aes-256-gcm', key, nonce);
  const ciphertext = Buffer.concat([cipher.update(data), cipher.final()]);
  const tag = cipher.getAuthTag();
  return { ciphertext, tag };
}

/**
 * Decrypts an AES-256-GCM ciphertext.
 *
 * @param {Buffer} ciphertext Encrypted data
 * @param {Buffer} key 32-byte AES key
 * @param {Buffer} nonce 12-byte nonce used during encryption
 * @param {Buffer} tag 16-byte authentication tag
 * @returns {Buffer} Decrypted plaintext buffer
 */
function decryptPayload(ciphertext, key, nonce, tag) {
  const decipher = crypto.createDecipheriv('aes-256-gcm', key, nonce);
  decipher.setAuthTag(tag);
  return Buffer.concat([decipher.update(ciphertext), decipher.final()]);
}

/**
 * Packages an encrypted frame with framing header:
 * [4-byte total length][12-byte nonce][16-byte tag][N-byte ciphertext]
 *
 * @param {Buffer|string} plaintext Data to frame and encrypt
 * @param {Buffer} key 32-byte AES key
 * @param {number} role Role ID (ROLE_HOST or ROLE_JOINER)
 * @param {bigint|number} counter Monotonic counter
 * @returns {Buffer} Complete encrypted wire frame
 */
function packEncryptedFrame(plaintext, key, role, counter) {
  const nonce = createNonce(role, counter);
  const { ciphertext, tag } = encryptPayload(plaintext, key, nonce);
  
  const payloadLen = NONCE_LEN + TAG_LEN + ciphertext.length;
  const frame = Buffer.alloc(4 + payloadLen);
  frame.writeUInt32BE(payloadLen, 0);
  nonce.copy(frame, 4);
  tag.copy(frame, 4 + NONCE_LEN);
  ciphertext.copy(frame, 4 + NONCE_LEN + TAG_LEN);
  return frame;
}

/**
 * Unpacks an encrypted wire frame:
 *
 * @param {Buffer} framePayload Buffer containing [12-byte nonce][16-byte tag][N-byte ciphertext]
 * @param {Buffer} key 32-byte AES key
 * @returns {Buffer} Decrypted plaintext buffer
 */
function unpackEncryptedFrame(framePayload, key) {
  if (framePayload.length < NONCE_LEN + TAG_LEN) {
    throw new Error('Frame payload too short for AES-GCM headers');
  }
  const nonce = framePayload.subarray(0, NONCE_LEN);
  const tag = framePayload.subarray(NONCE_LEN, NONCE_LEN + TAG_LEN);
  const ciphertext = framePayload.subarray(NONCE_LEN + TAG_LEN);
  return decryptPayload(ciphertext, key, nonce, tag);
}

/**
 * Packs an unencrypted framing packet (used only for initial hello/welcome handshake per Rule 5).
 * [4-byte total length][JSON payload]
 *
 * @param {object} obj JSON object to frame
 * @returns {Buffer}
 */
function packPlainFrame(obj) {
  const jsonBuf = Buffer.from(JSON.stringify(obj), 'utf8');
  const frame = Buffer.alloc(4 + jsonBuf.length);
  frame.writeUInt32BE(jsonBuf.length, 0);
  jsonBuf.copy(frame, 4);
  return frame;
}

/**
 * Generates a cryptographically random 32-byte salt as a hex string.
 *
 * @returns {string} 64-char hex string
 */
function generateSalt() {
  return crypto.randomBytes(32).toString('hex');
}

/**
 * Generates a 16-decimal-digit pairing code.
 *
 * @returns {string} 16-digit string
 */
function generateCode() {
  let code = '';
  const bytes = crypto.randomBytes(16);
  for (let i = 0; i < 16; i++) {
    code += (bytes[i] % 10).toString();
  }
  return code;
}

module.exports = {
  HKDF_INFO,
  KEY_LEN,
  NONCE_LEN,
  TAG_LEN,
  ROLE_HOST,
  ROLE_JOINER,
  deriveSessionKey,
  createNonce,
  encryptPayload,
  decryptPayload,
  packEncryptedFrame,
  unpackEncryptedFrame,
  packPlainFrame,
  generateSalt,
  generateCode,
};
