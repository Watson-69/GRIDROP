'use strict';

const { test, describe, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');

const { verifySchemaAndTypes } = require('../shared/scripts/generate_types');
const {
  CHUNK_SIZE,
  getChunkOffset,
  getChunkLength,
  getTotalChunks,
  BufferReassembler,
  FileReassembler,
} = require('../shared/reassembly/chunk_reassembler');

describe('Phase 2: Shared Protocol Lib & Fuzz Reassembly', () => {
  const testOutDir = path.resolve(__dirname, '../temp_phase2_downloads');
  const fixtureBin = path.resolve(__dirname, '../shared/fixtures/5mb.bin');
  const fixtureHash = fs.readFileSync(path.resolve(__dirname, '../shared/fixtures/sha256.txt'), 'utf8').trim();

  before(async () => {
    await fs.promises.mkdir(testOutDir, { recursive: true });
  });

  after(async () => {
    await fs.promises.rm(testOutDir, { recursive: true, force: true }).catch(() => {});
  });

  test('Contract parity: Schema, Kotlin, and C# types match 100%', () => {
    assert.equal(verifySchemaAndTypes(), true, 'Schema and generated types must match');
  });

  test('Offset math, length, and chunk count boundary calculations', () => {
    assert.equal(getChunkOffset(0), 0);
    assert.equal(getChunkOffset(1), 524288);
    assert.equal(getChunkOffset(2), 1048576);

    // Boundary file sizes
    assert.equal(getTotalChunks(0), 0);
    assert.equal(getTotalChunks(1), 1);
    assert.equal(getTotalChunks(524288), 1);
    assert.equal(getTotalChunks(524289), 2);
    assert.equal(getTotalChunks(5 * 1024 * 1024), 10);

    // Chunk lengths
    assert.equal(getChunkLength(0, 524289), 524288);
    assert.equal(getChunkLength(1, 524289), 1);
    assert.equal(getChunkLength(2, 524289), 0);
  });

  test('One corrupted byte -> HASH_MISMATCH and nothing written to target', async () => {
    const originalData = Buffer.from('CRITICAL_SECURE_PAYLOAD_CONTENT_DATA_STRING');
    const sourceHash = crypto.createHash('sha256').update(originalData).digest('hex');
    const corruptedData = Buffer.from(originalData);
    corruptedData[7] ^= 0xff; // Flip one byte

    // 1. In-memory BufferReassembler check
    const memReassembler = new BufferReassembler({
      size: originalData.length,
      sha256: sourceHash,
    });

    memReassembler.ingest(0, 0, corruptedData);
    const memResult = memReassembler.finalize();

    assert.equal(memResult.valid, false);
    assert.equal(memResult.error, 'HASH_MISMATCH');
    assert.equal(memResult.buffer, null);
    assert.equal(memReassembler.isCorrupted, true);

    // 2. FileReassembler disk check: target file must NOT be written
    const targetFile = path.join(testOutDir, 'corrupted_test_target.bin');
    const fileReassembler = new FileReassembler({
      size: originalData.length,
      sha256: sourceHash,
      outPath: targetFile,
    });

    await fileReassembler.init();
    await fileReassembler.ingest(0, 0, corruptedData);
    const fileResult = await fileReassembler.finalize();

    assert.equal(fileResult.valid, false);
    assert.equal(fileResult.error, 'HASH_MISMATCH');
    assert.equal(fs.existsSync(targetFile), false, 'Target file must NOT exist when hash mismatch occurs');
    assert.equal(fs.existsSync(fileReassembler.tmpPath), false, 'Temporary file must be purged');
  });

  test('10k shuffled/dropped/duplicated chunk runs -> byte-identical file on both targets', { timeout: 60000 }, () => {
    const TOTAL_RUNS = 10000;

    // A small seeded PRNG (mulberry32) for deterministic, fast property testing
    let seed = 0x12345678;
    const rand = () => {
      seed = (seed + 0x6d2b79f5) | 0;
      let t = Math.imul(seed ^ (seed >>> 15), 1 | seed);
      t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
      return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
    };

    // Pre-generate a master random payload buffer
    const masterBuf = crypto.randomBytes(64 * 1024); // 64 KB pool

    for (let run = 1; run <= TOTAL_RUNS; run++) {
      // Pick random test size between 1 byte and 32 KB
      const runSize = 1 + Math.floor(rand() * 32768);
      const testData = masterBuf.subarray(0, runSize);
      const expectedSha = crypto.createHash('sha256').update(testData).digest('hex');

      // Use dynamic sub-chunk size so we have between 3 and 10 chunks per run
      const subChunkSize = Math.max(1, Math.floor(runSize / (3 + Math.floor(rand() * 6))));
      const chunkCount = Math.ceil(runSize / subChunkSize);

      // Create chunks
      const chunks = [];
      for (let seq = 0; seq < chunkCount; seq++) {
        const offset = seq * subChunkSize;
        const len = Math.min(subChunkSize, runSize - offset);
        chunks.push({
          seq,
          offset,
          data: testData.subarray(offset, offset + len),
        });
      }

      // Chaotic permutations:
      // 1. Drops: randomly mark some chunks as dropped
      const droppedIndices = new Set();
      for (let i = 0; i < chunks.length; i++) {
        if (rand() < 0.35) {
          droppedIndices.add(i);
        }
      }

      // 2. Transmit stream starts with non-dropped chunks
      const wireStream = chunks.filter((_, idx) => !droppedIndices.has(idx));

      // 3. Duplications: inject duplicated chunks randomly
      const numDuplicates = Math.floor(rand() * 4);
      for (let d = 0; d < numDuplicates; d++) {
        if (chunks.length > 0) {
          const dupChunk = chunks[Math.floor(rand() * chunks.length)];
          wireStream.push(dupChunk);
        }
      }

      // 4. Shuffle: complete Fisher-Yates permutation
      for (let i = wireStream.length - 1; i > 0; i--) {
        const j = Math.floor(rand() * (i + 1));
        const temp = wireStream[i];
        wireStream[i] = wireStream[j];
        wireStream[j] = temp;
      }

      // Target 1 & Target 2 (both symmetric peers)
      const target1 = new BufferReassembler({
        size: runSize,
        sha256: expectedSha,
        chunkSize: subChunkSize,
        chunks: chunkCount,
      });
      const target2 = new BufferReassembler({
        size: runSize,
        sha256: expectedSha,
        chunkSize: subChunkSize,
        chunks: chunkCount,
      });

      // Ingest chaotic wire stream into both targets
      for (const chunk of wireStream) {
        target1.ingest(chunk.seq, chunk.offset, chunk.data);
        target2.ingest(chunk.seq, chunk.offset, chunk.data);
      }

      // 5. Gap detection & Retransmission for dropped chunks
      const gaps1 = target1.getGaps();
      for (const missingSeq of gaps1) {
        const missingChunk = chunks[missingSeq];
        target1.ingest(missingChunk.seq, missingChunk.offset, missingChunk.data);
        target2.ingest(missingChunk.seq, missingChunk.offset, missingChunk.data);
      }

      const res1 = target1.finalize();
      const res2 = target2.finalize();

      assert.equal(res1.valid, true, `Run ${run}: Target 1 must be valid`);
      assert.equal(res2.valid, true, `Run ${run}: Target 2 must be valid`);
      assert.equal(res1.sha256, expectedSha, `Run ${run}: Target 1 hash must match expected`);
      assert.equal(res2.sha256, expectedSha, `Run ${run}: Target 2 hash must match expected`);
      assert.equal(res1.buffer.equals(res2.buffer), true, `Run ${run}: Both targets must be byte-identical`);
    }
  });

  test('5 MB fixture full chunking reassembly test (10 chunks of 512 KB)', () => {
    const fixtureData = fs.readFileSync(fixtureBin);
    const totalSize = fixtureData.length;
    assert.equal(totalSize, 5 * 1024 * 1024);

    const chunkCount = getTotalChunks(totalSize);
    assert.equal(chunkCount, 10);

    const chunks = [];
    for (let seq = 0; seq < chunkCount; seq++) {
      const offset = getChunkOffset(seq);
      const len = getChunkLength(seq, totalSize);
      chunks.push({
        seq,
        offset,
        data: fixtureData.subarray(offset, offset + len),
      });
    }

    // Shuffle chunks out-of-order
    const shuffled = [...chunks].reverse();

    const reassembler = new BufferReassembler({
      size: totalSize,
      sha256: fixtureHash,
    });

    for (const chunk of shuffled) {
      const res = reassembler.ingest(chunk.seq, chunk.offset, chunk.data);
      assert.equal(res.status, 'ACCEPTED');
    }

    // Test duplicate injection
    const dupRes = reassembler.ingest(shuffled[0].seq, shuffled[0].offset, shuffled[0].data);
    assert.equal(dupRes.status, 'DUPLICATE');

    const result = reassembler.finalize();
    assert.equal(result.valid, true);
    assert.equal(result.sha256.toLowerCase(), fixtureHash.toLowerCase());
    assert.equal(result.buffer.equals(fixtureData), true, 'Reassembled buffer must be byte-identical to 5mb.bin');
  });
});
