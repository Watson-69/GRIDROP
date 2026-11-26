const { test, describe } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');

describe('GripDrop Test Fixtures Verification', () => {
  const fixtureBinPath = path.resolve(__dirname, '../shared/fixtures/5mb.bin');
  const fixtureHashPath = path.resolve(__dirname, '../shared/fixtures/sha256.txt');

  test('5mb.bin fixture exists and has exact size of 5,242,880 bytes (5 MB)', () => {
    assert.equal(fs.existsSync(fixtureBinPath), true, 'shared/fixtures/5mb.bin must exist');
    const stats = fs.statSync(fixtureBinPath);
    assert.equal(stats.size, 5 * 1024 * 1024, 'Size must be exactly 5,242,880 bytes');
  });

  test('5mb.bin SHA-256 matches sha256.txt exactly', () => {
    assert.equal(fs.existsSync(fixtureHashPath), true, 'shared/fixtures/sha256.txt must exist');
    const expectedHash = fs.readFileSync(fixtureHashPath, 'utf-8').trim();

    const fileBuffer = fs.readFileSync(fixtureBinPath);
    const actualHash = crypto.createHash('sha256').update(fileBuffer).digest('hex');

    assert.equal(actualHash, expectedHash, 'Computed hash of 5mb.bin must match sha256.txt');
  });
});
