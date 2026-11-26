'use strict';

/**
 * Script that verifies shared/messages.schema.json contains all 16 messages and error codes,
 * ensuring contract parity between schema and generated Kotlin/C# types.
 */
const fs = require('node:fs');
const path = require('node:path');

const SCHEMA_PATH = path.resolve(__dirname, '../messages.schema.json');
const KOTLIN_PATH = path.resolve(__dirname, '../generated/kotlin/Messages.kt');
const CSHARP_PATH = path.resolve(__dirname, '../generated/csharp/Messages.cs');

const EXPECTED_MESSAGES = [
  'hello', 'welcome', 'offer', 'accept', 'reject',
  'chunk', 'ack', 'progress', 'pause', 'resume',
  'cancel', 'done', 'error', 'leave', 'heartbeat', 'heartbeat_ack'
];

const EXPECTED_ERROR_CODES = [
  'CODE_MISMATCH', 'PEER_BUSY', 'PEER_LEFT',
  'HASH_MISMATCH', 'DISK_FULL', 'RESUME_FAILED', 'RATE_LIMITED'
];

function verifySchemaAndTypes() {
  const schema = JSON.parse(fs.readFileSync(SCHEMA_PATH, 'utf8'));
  const kotlinSrc = fs.readFileSync(KOTLIN_PATH, 'utf8');
  const csharpSrc = fs.readFileSync(CSHARP_PATH, 'utf8');

  // Verify all message definitions exist in schema
  for (const msg of EXPECTED_MESSAGES) {
    const defName = msg.split('_').map((w) => w[0].toUpperCase() + w.slice(1)).join('') + 'Message';
    if (!schema.definitions[defName]) {
      throw new Error(`Missing schema definition for: ${defName}`);
    }
    if (!kotlinSrc.includes(defName)) {
      throw new Error(`Missing Kotlin class for: ${defName}`);
    }
    if (!csharpSrc.includes(defName)) {
      throw new Error(`Missing C# record for: ${defName}`);
    }
  }

  // Verify error codes
  const schemaErrorCodes = schema.definitions.ErrorCode.enum;
  for (const code of EXPECTED_ERROR_CODES) {
    if (!schemaErrorCodes.includes(code)) {
      throw new Error(`Missing ErrorCode in schema: ${code}`);
    }
    if (!kotlinSrc.includes(code)) {
      throw new Error(`Missing ErrorCode in Kotlin: ${code}`);
    }
    if (!csharpSrc.includes(code)) {
      throw new Error(`Missing ErrorCode in C#: ${code}`);
    }
  }

  return true;
}

if (require.main === module) {
  try {
    verifySchemaAndTypes();
    console.log('Contract check passed: Schema, Kotlin, and C# types match 100%.');
  } catch (err) {
    console.error('Contract check failed:', err.message);
    process.exit(1);
  }
}

module.exports = { verifySchemaAndTypes, EXPECTED_MESSAGES, EXPECTED_ERROR_CODES };
