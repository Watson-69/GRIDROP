'use strict';

const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const EventEmitter = require('node:events');

const CHUNK_SIZE = 512 * 1024; // 524,288 bytes (512 KB)
const PARALLEL_STREAMS = 4; // 4 in-flight streams

class FileSender extends EventEmitter {
  constructor(connection, filePath) {
    super();
    this.connection = connection;
    this.filePath = path.resolve(filePath);
    this.fileId = `f-${crypto.randomUUID()}`;
    this.fileSize = 0;
    this.fileSha256 = null;
    this.totalChunks = 0;
    this.fileName = path.basename(filePath);

    this.ackedChunks = new Set();
    this.inFlightSeq = new Set();
    this.isCancelled = false;
    this.isPaused = false;
    this.resumeOffset = 0;
  }

  async prepare() {
    const stats = await fs.promises.stat(this.filePath);
    this.fileSize = stats.size;
    this.totalChunks = Math.ceil(this.fileSize / CHUNK_SIZE);

    // Compute SHA-256 digest
    const hash = crypto.createHash('sha256');
    const stream = fs.createReadStream(this.filePath);
    for await (const chunk of stream) {
      hash.update(chunk);
    }
    this.fileSha256 = hash.digest('hex');

    return {
      fileId: this.fileId,
      name: this.fileName,
      size: this.fileSize,
      mime: 'application/octet-stream',
      sha256: this.fileSha256,
      chunks: this.totalChunks,
    };
  }

  async start(resumeOffset = 0) {
    this.resumeOffset = resumeOffset;
    await this.prepare();

    return new Promise((resolve, reject) => {
      const onMessage = (msg) => {
        if (msg.fileId !== this.fileId) return;

        if (msg.type === 'accept') {
          this._streamChunks(this.resumeOffset)
            .then(() => {
              // Chunks sent and acked, send done
              this.connection.sendEncrypted({
                type: 'done',
                fileId: this.fileId,
                sha256: this.fileSha256,
              });
              this.connection.off('message', onMessage);
              resolve({ fileId: this.fileId, sha256: this.fileSha256 });
            })
            .catch((err) => {
              this.connection.off('message', onMessage);
              reject(err);
            });
        } else if (msg.type === 'reject') {
          this.connection.off('message', onMessage);
          reject(new Error(`Offer rejected: ${msg.reason || 'declined'}`));
        } else if (msg.type === 'ack') {
          this.ackedChunks.add(msg.seq);
          this.inFlightSeq.delete(msg.seq);
          const pct = (this.ackedChunks.size / Math.max(1, this.totalChunks)) * 100;
          this.emit('progress', { pct, seq: msg.seq, offset: msg.offset });
        } else if (msg.type === 'error') {
          this.connection.off('message', onMessage);
          reject(new Error(`Transfer error: ${msg.code}`));
        }
      };

      this.connection.on('message', onMessage);

      // 1. Send encrypted offer message
      this.connection.sendEncrypted({
        type: 'offer',
        fileId: this.fileId,
        name: this.fileName,
        size: this.fileSize,
        mime: 'application/octet-stream',
        sha256: this.fileSha256,
        chunks: this.totalChunks,
      });
    });
  }

  async _streamChunks(startOffset = 0) {
    const fd = await fs.promises.open(this.filePath, 'r');
    try {
      const startSeq = Math.floor(startOffset / CHUNK_SIZE);
      let nextSeq = startSeq;

      while (this.ackedChunks.size < this.totalChunks && !this.isCancelled && !this.isPaused) {
        // Dispatch up to PARALLEL_STREAMS in-flight
        while (
          this.inFlightSeq.size < PARALLEL_STREAMS &&
          nextSeq < this.totalChunks &&
          !this.isCancelled &&
          !this.isPaused
        ) {
          const seq = nextSeq++;
          const offset = seq * CHUNK_SIZE;
          const length = Math.min(CHUNK_SIZE, this.fileSize - offset);
          const buffer = Buffer.alloc(length);

          await fd.read(buffer, 0, length, offset);

          this.inFlightSeq.add(seq);
          this.connection.sendEncrypted({
            type: 'chunk',
            fileId: this.fileId,
            seq,
            offset,
            bytes: buffer.toString('base64'),
          });
        }

        if (this.ackedChunks.size === this.totalChunks) break;

        // Brief delay to allow acks to return
        await new Promise((r) => setTimeout(r, 2));
      }
    } finally {
      await fd.close();
    }
  }

  pause() {
    this.isPaused = true;
    this.connection.sendEncrypted({ type: 'pause', fileId: this.fileId });
  }

  cancel() {
    this.isCancelled = true;
    this.connection.sendEncrypted({ type: 'cancel', fileId: this.fileId, reason: 'user_aborted' });
  }
}

class FileReceiver extends EventEmitter {
  constructor(connection, downloadDir) {
    super();
    this.connection = connection;
    this.downloadDir = path.resolve(downloadDir);
    this.activeTransfers = new Map(); // fileId -> state
    this._setupListeners();
  }

  _sanitizeFileName(rawName) {
    const base = path.basename(rawName).replace(/[<>:"/\\|?*\x00-\x1f]/g, '_');
    return base.slice(0, 255) || 'download.bin';
  }

  _setupListeners() {
    this.connection.on('message', async (msg) => {
      try {
        if (msg.type === 'offer') {
          await this._handleOffer(msg);
        } else if (msg.type === 'chunk') {
          await this._handleChunk(msg);
        } else if (msg.type === 'done') {
          await this._handleDone(msg);
        } else if (msg.type === 'resume') {
          await this._handleResume(msg);
        }
      } catch (err) {
        this.emit('error', err);
      }
    });
  }

  async _handleOffer(offer) {
    const safeName = this._sanitizeFileName(offer.name);
    const tmpPath = path.join(this.downloadDir, `.gripdrop_${offer.fileId}.tmp`);
    const finalPath = path.join(this.downloadDir, safeName);

    // Pre-create download directory if not existing
    await fs.promises.mkdir(this.downloadDir, { recursive: true });

    // Open file handle for random-access chunk writing
    const fd = await fs.promises.open(tmpPath, 'w+');

    this.activeTransfers.set(offer.fileId, {
      fileId: offer.fileId,
      name: safeName,
      size: offer.size,
      sha256: offer.sha256,
      chunks: offer.chunks,
      tmpPath,
      finalPath,
      fd,
      writePromise: Promise.resolve(),
      receivedBytes: 0,
      receivedChunks: new Set(),
    });

    // Accept offer
    this.connection.sendEncrypted({
      type: 'accept',
      fileId: offer.fileId,
    });

    this.emit('offer_accepted', offer);
  }

  async _handleChunk(chunkMsg) {
    const transfer = this.activeTransfers.get(chunkMsg.fileId);
    if (!transfer) return;

    const data = Buffer.from(chunkMsg.bytes, 'base64');
    
    transfer.writePromise = transfer.writePromise.then(async () => {
      await transfer.fd.write(data, 0, data.length, chunkMsg.offset);
      transfer.receivedChunks.add(chunkMsg.seq);
      transfer.receivedBytes += data.length;
    });

    await transfer.writePromise;

    // Send acknowledgment
    this.connection.sendEncrypted({
      type: 'ack',
      fileId: chunkMsg.fileId,
      seq: chunkMsg.seq,
      offset: chunkMsg.offset,
    });

    const pct = (transfer.receivedChunks.size / Math.max(1, transfer.chunks)) * 100;
    this.emit('progress', { fileId: chunkMsg.fileId, pct, receivedBytes: transfer.receivedBytes });
  }

  async _handleDone(doneMsg) {
    const transfer = this.activeTransfers.get(doneMsg.fileId);
    if (!transfer) return;

    await transfer.writePromise;
    await transfer.fd.close();

    // Verify SHA-256
    const hash = crypto.createHash('sha256');
    const stream = fs.createReadStream(transfer.tmpPath);
    for await (const chunk of stream) {
      hash.update(chunk);
    }
    const computedHash = hash.digest('hex');

    if (computedHash.toLowerCase() !== doneMsg.sha256.toLowerCase()) {
      // Purge temp file immediately
      await fs.promises.unlink(transfer.tmpPath).catch(() => {});
      this.activeTransfers.delete(doneMsg.fileId);

      this.connection.sendEncrypted({
        type: 'error',
        code: 'HASH_MISMATCH',
        detail: `Expected ${doneMsg.sha256}, got ${computedHash}`,
      });
      this.emit('hash_mismatch', { fileId: doneMsg.fileId });
      return;
    }

    // Atomic rename to destination
    await fs.promises.rename(transfer.tmpPath, transfer.finalPath);
    this.activeTransfers.delete(doneMsg.fileId);

    this.emit('file_received', {
      fileId: doneMsg.fileId,
      name: transfer.name,
      path: transfer.finalPath,
      sha256: computedHash,
      size: transfer.size,
    });
  }

  async _handleResume(resumeMsg) {
    this.emit('resume_requested', resumeMsg);
  }
}

module.exports = {
  CHUNK_SIZE,
  PARALLEL_STREAMS,
  FileSender,
  FileReceiver,
};
