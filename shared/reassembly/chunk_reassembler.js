'use strict';

const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');

const CHUNK_SIZE = 512 * 1024; // 524,288 bytes (512 KB)

/**
 * Calculates byte offset for a given zero-based sequence number.
 */
function getChunkOffset(seq) {
  if (seq < 0 || !Number.isInteger(seq)) {
    throw new Error(`Invalid sequence number: ${seq}`);
  }
  return seq * CHUNK_SIZE;
}

/**
 * Calculates byte length for a chunk at the given sequence index.
 */
function getChunkLength(seq, totalFileSize) {
  if (totalFileSize <= 0) return 0;
  const offset = getChunkOffset(seq);
  if (offset >= totalFileSize) return 0;
  return Math.min(CHUNK_SIZE, totalFileSize - offset);
}

/**
 * Calculates total number of chunks for a file size.
 */
function getTotalChunks(totalFileSize) {
  if (totalFileSize <= 0) return 0;
  return Math.ceil(totalFileSize / CHUNK_SIZE);
}

/**
 * In-memory high-performance chunk reassembler for fast streaming, gap detection,
 * out-of-order sliding windows, and property testing.
 */
class BufferReassembler {
  constructor(options = {}) {
    this.fileId = options.fileId || `f-${crypto.randomUUID()}`;
    this.totalSize = options.size !== undefined ? options.size : 0;
    this.expectedSha256 = options.sha256 ? options.sha256.toLowerCase() : null;
    this.chunkSize = options.chunkSize || CHUNK_SIZE;
    this.totalChunks = options.chunks || (this.totalSize <= 0 ? 0 : Math.ceil(this.totalSize / this.chunkSize));

    this.receivedChunks = new Set();
    this.buffer = Buffer.alloc(this.totalSize);
    this.isComplete = this.totalSize === 0;
    this.isCorrupted = false;
  }

  /**
   * Identifies missing chunk sequence numbers up to the highest sequence observed or end of file.
   *
   * @param {number} [upToSeq] Maximum sequence number to check
   * @returns {number[]} Array of missing sequence numbers
   */
  getGaps(upToSeq = null) {
    const limit = upToSeq !== null ? Math.min(upToSeq, this.totalChunks) : this.totalChunks;
    const gaps = [];
    for (let seq = 0; seq < limit; seq++) {
      if (!this.receivedChunks.has(seq)) {
        gaps.push(seq);
      }
    }
    return gaps;
  }

  /**
   * Ingests a chunk into the reassembly buffer.
   * Handles out-of-order arrival, duplicates, and bounds validation.
   *
   * @param {number} seq Chunk sequence number
   * @param {number} offset Byte offset
   * @param {Buffer|Uint8Array} data Chunk data bytes
   * @returns {{ status: 'ACCEPTED'|'DUPLICATE'|'OUT_OF_BOUNDS', seq: number }}
   */
  ingest(seq, offset, data) {
    // Sequence bounds check
    if (seq < 0 || seq >= this.totalChunks) {
      return { status: 'OUT_OF_BOUNDS', seq };
    }

    const expectedOffset = seq * this.chunkSize;
    if (offset !== expectedOffset) {
      return { status: 'OUT_OF_BOUNDS', seq };
    }

    const expectedLen = Math.min(this.chunkSize, this.totalSize - offset);
    if (data.length !== expectedLen) {
      return { status: 'OUT_OF_BOUNDS', seq };
    }

    // Duplicate detection
    if (this.receivedChunks.has(seq)) {
      return { status: 'DUPLICATE', seq };
    }

    // Copy chunk directly into destination offset
    data.copy(this.buffer, offset);
    this.receivedChunks.add(seq);

    if (this.receivedChunks.size === this.totalChunks) {
      this.isComplete = true;
    }

    return { status: 'ACCEPTED', seq };
  }

  /**
   * Verifies the SHA-256 digest of the assembled buffer against expected hash.
   * If hash matches, returns the verified buffer.
   * If mismatch, marks corrupted, zeroes the buffer, and returns null.
   *
   * @returns {{ valid: boolean, sha256: string, buffer: Buffer|null }}
   */
  finalize() {
    if (!this.isComplete) {
      return { valid: false, sha256: null, buffer: null, error: 'INCOMPLETE' };
    }

    const hash = crypto.createHash('sha256');
    const HASH_SLICE = 32 * 1024 * 1024; // 32 MB slices to prevent V8 Hash.update 2GB overflow
    for (let offset = 0; offset < this.buffer.length; offset += HASH_SLICE) {
      const end = Math.min(offset + HASH_SLICE, this.buffer.length);
      hash.update(this.buffer.subarray(offset, end));
    }
    const computed = hash.digest('hex');
    if (this.expectedSha256 && computed.toLowerCase() !== this.expectedSha256) {
      this.isCorrupted = true;
      this.buffer.fill(0); // Zero out corrupted buffer: nothing written
      return { valid: false, sha256: computed, buffer: null, error: 'HASH_MISMATCH' };
    }

    return { valid: true, sha256: computed, buffer: this.buffer, error: null };
  }
}

/**
 * File-based chunk reassembler writing directly to temp file with atomic rename upon verification.
 */
class FileReassembler {
  constructor(options = {}) {
    this.fileId = options.fileId || `f-${crypto.randomUUID()}`;
    this.totalSize = options.size || 0;
    this.expectedSha256 = options.sha256 ? options.sha256.toLowerCase() : null;
    this.totalChunks = getTotalChunks(this.totalSize);
    this.outPath = path.resolve(options.outPath);
    this.tmpPath = path.resolve(`${this.outPath}.tmp_${this.fileId}`);

    this.fd = null;
    this.receivedChunks = new Set();
    this.writeChain = Promise.resolve();
  }

  async init() {
    await fs.promises.mkdir(path.dirname(this.outPath), { recursive: true });
    this.fd = await fs.promises.open(this.tmpPath, 'w+');
  }

  getGaps() {
    const gaps = [];
    for (let seq = 0; seq < this.totalChunks; seq++) {
      if (!this.receivedChunks.has(seq)) {
        gaps.push(seq);
      }
    }
    return gaps;
  }

  async ingest(seq, offset, data) {
    if (seq < 0 || seq >= this.totalChunks) {
      return { status: 'OUT_OF_BOUNDS', seq };
    }

    const expectedOffset = getChunkOffset(seq);
    if (offset !== expectedOffset) {
      return { status: 'OUT_OF_BOUNDS', seq };
    }

    if (this.receivedChunks.has(seq)) {
      return { status: 'DUPLICATE', seq };
    }

    const buf = Buffer.isBuffer(data) ? data : Buffer.from(data);
    this.writeChain = this.writeChain.then(async () => {
      await this.fd.write(buf, 0, buf.length, offset);
      this.receivedChunks.add(seq);
    });

    await this.writeChain;
    return { status: 'ACCEPTED', seq };
  }

  async finalize() {
    await this.writeChain;
    if (this.fd) {
      await this.fd.close();
      this.fd = null;
    }

    if (this.receivedChunks.size !== this.totalChunks) {
      await fs.promises.unlink(this.tmpPath).catch(() => {});
      return { valid: false, error: 'INCOMPLETE' };
    }

    // Verify SHA-256
    const hash = crypto.createHash('sha256');
    const stream = fs.createReadStream(this.tmpPath);
    for await (const chunk of stream) {
      hash.update(chunk);
    }
    const computed = hash.digest('hex');

    if (this.expectedSha256 && computed.toLowerCase() !== this.expectedSha256) {
      // Immediate purge: nothing written to target
      await fs.promises.unlink(this.tmpPath).catch(() => {});
      return { valid: false, error: 'HASH_MISMATCH', sha256: computed };
    }

    // Atomic rename
    await fs.promises.rename(this.tmpPath, this.outPath);
    return { valid: true, error: null, sha256: computed, path: this.outPath };
  }
}

module.exports = {
  CHUNK_SIZE,
  getChunkOffset,
  getChunkLength,
  getTotalChunks,
  BufferReassembler,
  FileReassembler,
};
