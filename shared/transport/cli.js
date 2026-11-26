#!/usr/bin/env node
'use strict';

const path = require('node:path');
const { GripDropHost } = require('./host');
const { GripDropJoiner } = require('./joiner');
const { FileSender, FileReceiver } = require('./transfer');

function parseArgs(argv) {
  const args = {};
  for (let i = 2; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--loopback') {
      args.loopback = true;
    } else if (arg === '--host') {
      args.mode = 'host';
    } else if (arg === '--join') {
      args.mode = 'join';
    } else if (arg.startsWith('--')) {
      const key = arg.slice(2);
      const next = argv[i + 1];
      if (next && !next.startsWith('--')) {
        args[key] = next;
        i++;
      } else {
        args[key] = true;
      }
    }
  }
  return args;
}

async function main() {
  const args = parseArgs(process.argv);

  const loopback = args.loopback || false;
  const mode = args.mode || (args.host ? 'host' : args.join ? 'join' : 'host');
  const port = parseInt(args.port || (mode === 'host' ? 52821 : 52822), 10);
  const targetPort = parseInt(args['target-port'] || 52821, 10);
  const code = args.code || undefined;
  const filePath = args.file ? path.resolve(args.file) : null;
  const outDir = args['out-dir'] ? path.resolve(args['out-dir']) : path.resolve('./downloads');

  if (mode === 'host') {
    const host = new GripDropHost({
      port,
      code,
      loopback,
      autoConfirm: true,
    });

    await host.start();
    console.log(`HOST_READY: port=${port} code=${host.code}`);

    host.on('paired', async ({ connection }) => {
      console.log('HOST_PAIRED: session established');

      if (filePath) {
        // Host is sender
        const sender = new FileSender(connection, filePath);
        sender.on('progress', (p) => {
          console.log(`SEND_PROGRESS: ${p.pct.toFixed(1)}%`);
        });
        const res = await sender.start();
        console.log(`TRANSFER_COMPLETE: sha256=${res.sha256}`);
        setTimeout(() => process.exit(0), 100);
      } else {
        // Host is receiver
        const receiver = new FileReceiver(connection, outDir);
        receiver.on('file_received', (res) => {
          console.log(`TRANSFER_COMPLETE: sha256=${res.sha256} path=${res.path}`);
          setTimeout(() => process.exit(0), 100);
        });
        receiver.on('hash_mismatch', () => {
          console.error('ERROR: HASH_MISMATCH');
          process.exit(1);
        });
      }
    });

    host.on('locked_out', () => {
      console.error('ERROR: LOCKED_OUT');
      process.exit(2);
    });

    host.on('bad_code_attempt', (info) => {
      console.log(`BAD_CODE_ATTEMPT: attempt ${info.attempts} of ${info.max}`);
    });
  } else if (mode === 'join') {
    if (!code) {
      console.error('ERROR: --code <16-digits> is required for join mode');
      process.exit(1);
    }

    const joiner = new GripDropJoiner({
      hostIp: '127.0.0.1',
      hostPort: targetPort,
      code,
    });

    try {
      const { connection } = await joiner.connect();
      console.log('JOINER_CONNECTED');
      console.log('JOINER_PAIRED: session established');

      if (filePath) {
        // Joiner is sender
        const sender = new FileSender(connection, filePath);
        sender.on('progress', (p) => {
          console.log(`SEND_PROGRESS: ${p.pct.toFixed(1)}%`);
        });
        const res = await sender.start();
        console.log(`TRANSFER_COMPLETE: sha256=${res.sha256}`);
        setTimeout(() => process.exit(0), 100);
      } else {
        // Joiner is receiver
        const receiver = new FileReceiver(connection, outDir);
        receiver.on('file_received', (res) => {
          console.log(`TRANSFER_COMPLETE: sha256=${res.sha256} path=${res.path}`);
          setTimeout(() => process.exit(0), 100);
        });
        receiver.on('hash_mismatch', () => {
          console.error('ERROR: HASH_MISMATCH');
          process.exit(1);
        });
      }
    } catch (err) {
      console.error(`ERROR: ${err.message}`);
      process.exit(1);
    }
  }
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
