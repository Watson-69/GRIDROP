'use strict';

const { test, describe } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

describe('Phase 5: Windows .NET 8 WPF Client & Protocol Parity', () => {
  const repoRoot = path.resolve(__dirname, '..');

  test('Windows solution, Core library, WPF app, and Unit Tests exist', () => {
    assert.equal(fs.existsSync(path.join(repoRoot, 'windows/GripDrop.sln')), true);
    assert.equal(fs.existsSync(path.join(repoRoot, 'windows/GripDrop.Core/GripDrop.Core.csproj')), true);
    assert.equal(fs.existsSync(path.join(repoRoot, 'windows/GripDrop.Wpf/GripDrop.Wpf.csproj')), true);
    assert.equal(fs.existsSync(path.join(repoRoot, 'windows/GripDrop.Core.Tests/GripDrop.Core.Tests.csproj')), true);
  });

  test('WPF manifest enforces standard user execution (no admin rights)', () => {
    const manifest = fs.readFileSync(path.join(repoRoot, 'windows/GripDrop.Wpf/app.manifest'), 'utf8');
    assert.ok(manifest.includes('level="asInvoker"'), 'WPF must run asInvoker without admin elevation');
  });

  test('Windows firewall documentation specifies LAN ports 52820/52821 and non-admin behavior', () => {
    const firewallDoc = fs.readFileSync(path.join(repoRoot, 'docs/firewall.md'), 'utf8');
    assert.ok(firewallDoc.includes('52820'));
    assert.ok(firewallDoc.includes('52821'));
    assert.ok(firewallDoc.includes('asInvoker') || firewallDoc.includes('no administrator rights'));
  });

  test('Windows TransferRecord & HistoryRepository match Android Room TransferEntity columns', () => {
    const historyRepo = fs.readFileSync(path.join(repoRoot, 'windows/GripDrop.Core/Storage/HistoryRepository.cs'), 'utf8');
    const expectedColumns = ['id', 'dir', 'peer', 'name', 'mime', 'size', 'sha256', 'status', 'pct', 'ts', 'path'];
    for (const col of expectedColumns) {
      assert.ok(historyRepo.includes(col), `SQLite transfers table missing column ${col}`);
    }
  });

  test('Windows Core references shared generated Messages.cs single source of truth', () => {
    const coreCsproj = fs.readFileSync(path.join(repoRoot, 'windows/GripDrop.Core/GripDrop.Core.csproj'), 'utf8');
    assert.ok(coreCsproj.includes('shared\\generated\\csharp\\Messages.cs'));
  });

  test('WPF Settings defaults Gesture Sidecar toggle to OFF', () => {
    const mainXaml = fs.readFileSync(path.join(repoRoot, 'windows/GripDrop.Wpf/MainWindow.xaml'), 'utf8');
    assert.ok(mainXaml.includes('GestureToggleCheckBox') && mainXaml.includes('IsChecked="False"'));
  });
});
