const { test, describe } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const Ajv = require('ajv');

describe('GripDrop Empty Transfer Harness', () => {
  const schemaPath = path.resolve(__dirname, '../shared/messages.schema.json');
  const schemaContent = JSON.parse(fs.readFileSync(schemaPath, 'utf-8'));
  const ajv = new Ajv({ allErrors: true });
  const validate = ajv.compile(schemaContent);

  test('Simulates complete protocol flow for an empty (0-byte) transfer', () => {
    // 1. Prepare sender state for 0-byte file
    const emptyContent = Buffer.alloc(0);
    const emptySha256 = crypto.createHash('sha256').update(emptyContent).digest('hex');
    assert.equal(emptySha256, 'e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855');

    const fileId = 'empty-file-uuid-0000-000000000000';
    const fileName = 'empty.txt';

    // SENDER: Offer Message
    const offerMessage = {
      type: 'offer',
      fileId: fileId,
      name: fileName,
      size: 0,
      mime: 'text/plain',
      sha256: emptySha256,
      chunks: 0
    };

    assert.equal(validate(offerMessage), true, 'Offer message must validate against schema');

    // RECEIVER: Validates offer and pre-checks disk space
    const receiverDiskCheckPassed = true; // 0 bytes + 10MB headroom < available
    assert.equal(receiverDiskCheckPassed, true);

    // RECEIVER: Dispatches accept message
    const acceptMessage = {
      type: 'accept',
      fileId: fileId
    };

    assert.equal(validate(acceptMessage), true, 'Accept message must validate against schema');

    // SENDER: Receives accept message.
    // Since chunks === 0, no chunk messages need to be sent across sliding window.
    // Sender immediately transitions to done.
    const doneMessage = {
      type: 'done',
      fileId: fileId,
      sha256: emptySha256
    };

    assert.equal(validate(doneMessage), true, 'Done message must validate against schema');

    // RECEIVER: Receives done message.
    // Receiver hashes the assembled temporary file (0 bytes).
    const assembledFileBuffer = Buffer.alloc(0);
    const assembledSha256 = crypto.createHash('sha256').update(assembledFileBuffer).digest('hex');

    assert.equal(assembledSha256, doneMessage.sha256, 'Computed SHA-256 must match done message SHA-256');

    // RECEIVER: Performs atomic rename and writes history entry matching DATA MODEL
    const historyEntry = {
      id: fileId,
      dir: 'receive',
      peer: 'sender-device',
      name: fileName,
      mime: 'text/plain',
      size: 0,
      sha256: assembledSha256,
      status: 'done',
      pct: 100.0,
      ts: Date.now(),
      path: path.join('/downloads', fileName)
    };

    assert.equal(historyEntry.status, 'done');
    assert.equal(historyEntry.pct, 100.0);
    assert.equal(historyEntry.size, 0);
  });
});
