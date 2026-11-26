const { test, describe } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const Ajv = require('ajv');

describe('GripDrop JSON Schema Verification', () => {
  const schemaPath = path.resolve(__dirname, '../shared/messages.schema.json');
  const schemaContent = JSON.parse(fs.readFileSync(schemaPath, 'utf-8'));
  const ajv = new Ajv({ allErrors: true });
  const validate = ajv.compile(schemaContent);

  test('Schema compiles successfully without errors', () => {
    assert.equal(typeof validate, 'function');
  });

  test('Schema validates a sample offer message', () => {
    const sampleOffer = {
      type: 'offer',
      fileId: 'f-9b21a8cd-0145-4a67-b890-123456789abc',
      name: 'archive-2026.zip',
      size: 104857600,
      mime: 'application/zip',
      sha256: 'e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855',
      chunks: 200
    };

    const valid = validate(sampleOffer);
    assert.equal(valid, true, JSON.stringify(validate.errors));
  });

  test('Schema validates all 16 protocol message types with valid payloads', () => {
    const validMessages = [
      {
        type: 'hello',
        devId: 'and-98b7-4a12',
        name: 'Pixel 8 Pro',
        salt: 'd3b07384d113edec49eaa6238ad5ff00b7e289f8d55a6d0c4fa48d61f8876c4a'
      },
      {
        type: 'welcome',
        devId: 'win-5c8e-7f31',
        name: 'Studio-PC',
        salt: '2c70e12b7a0640b9ec6e2e98a72c1c1f4e1f727abac613b5ef21e6462725dd78',
        codeTtlSec: 600
      },
      {
        type: 'offer',
        fileId: 'f-123',
        name: 'photo.jpg',
        size: 204800,
        mime: 'image/jpeg',
        sha256: '9f327ec25ea4e6999159298b1cade68225c7dbda1958158b72dbd98d8705611e',
        chunks: 1
      },
      {
        type: 'accept',
        fileId: 'f-123'
      },
      {
        type: 'reject',
        fileId: 'f-123',
        reason: 'user_declined'
      },
      {
        type: 'chunk',
        fileId: 'f-123',
        seq: 0,
        offset: 0,
        bytes: 'AQIDBAU='
      },
      {
        type: 'ack',
        fileId: 'f-123',
        seq: 0,
        offset: 0
      },
      {
        type: 'progress',
        fileId: 'f-123',
        pct: 50.0,
        bps: 10485760
      },
      {
        type: 'pause',
        fileId: 'f-123'
      },
      {
        type: 'resume',
        fileId: 'f-123',
        offset: 524288
      },
      {
        type: 'cancel',
        fileId: 'f-123',
        reason: 'user_aborted'
      },
      {
        type: 'done',
        fileId: 'f-123',
        sha256: '9f327ec25ea4e6999159298b1cade68225c7dbda1958158b72dbd98d8705611e'
      },
      {
        type: 'error',
        code: 'CODE_MISMATCH',
        detail: 'Invalid 16-digit code attempt 1 of 10'
      },
      {
        type: 'leave',
        reason: 'user_closed_app'
      },
      {
        type: 'heartbeat'
      },
      {
        type: 'heartbeat_ack'
      }
    ];

    for (const msg of validMessages) {
      const valid = validate(msg);
      assert.equal(valid, true, `Expected message of type '${msg.type}' to be valid, errors: ${JSON.stringify(validate.errors)}`);
    }
  });

  describe('Failing-by-design negative tests', () => {
    test('Rejects offer message missing required fileId', () => {
      const invalidOffer = {
        type: 'offer',
        name: 'test.bin',
        size: 100,
        mime: 'application/octet-stream',
        sha256: '9f327ec25ea4e6999159298b1cade68225c7dbda1958158b72dbd98d8705611e',
        chunks: 1
      };
      assert.equal(validate(invalidOffer), false);
    });

    test('Rejects offer message with negative size', () => {
      const invalidOffer = {
        type: 'offer',
        fileId: 'f-1',
        name: 'test.bin',
        size: -5,
        mime: 'application/octet-stream',
        sha256: '9f327ec25ea4e6999159298b1cade68225c7dbda1958158b72dbd98d8705611e',
        chunks: 1
      };
      assert.equal(validate(invalidOffer), false);
    });

    test('Rejects offer message with invalid sha256 (not 64 hex characters)', () => {
      const invalidOffer = {
        type: 'offer',
        fileId: 'f-1',
        name: 'test.bin',
        size: 100,
        mime: 'application/octet-stream',
        sha256: 'not-a-valid-sha256-hash',
        chunks: 1
      };
      assert.equal(validate(invalidOffer), false);
    });

    test('Rejects error message with undefined error code', () => {
      const invalidError = {
        type: 'error',
        code: 'SOME_NONEXISTENT_ERROR_CODE'
      };
      assert.equal(validate(invalidError), false);
    });

    test('Rejects chunk message with negative offset', () => {
      const invalidChunk = {
        type: 'chunk',
        fileId: 'f-1',
        seq: 0,
        offset: -1,
        bytes: 'AAAA'
      };
      assert.equal(validate(invalidChunk), false);
    });

    test('Rejects messages with unrecognized message type', () => {
      const unknownMsg = {
        type: 'unrecognized_type',
        foo: 'bar'
      };
      assert.equal(validate(unknownMsg), false);
    });

    test('Rejects messages with extraneous properties (additionalProperties: false)', () => {
      const contaminatedOffer = {
        type: 'offer',
        fileId: 'f-1',
        name: 'test.bin',
        size: 100,
        mime: 'application/octet-stream',
        sha256: '9f327ec25ea4e6999159298b1cade68225c7dbda1958158b72dbd98d8705611e',
        chunks: 1,
        maliciousExtraField: 'should_fail'
      };
      assert.equal(validate(contaminatedOffer), false);
    });
  });
});
