// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
'use strict';

const assert = require('node:assert/strict');
const { execFileSync } = require('node:child_process');
const { readFileSync, readdirSync, existsSync } = require('node:fs');
const path = require('node:path');
const { test } = require('node:test');

const root = path.resolve(__dirname, '..');
const guides = readdirSync('docs').filter(file => file.endsWith('.md')).map(file => 'docs/' + file);

test('local documentation links and screenshots resolve relative to the document', () => {
  const pages = readdirSync(root).filter(file => file.endsWith('.md')).concat(guides);
  for (const file of pages) {
    const text = readFileSync(file, 'utf8');
    for (const [, target, image] of text.matchAll(/\]\(([^)]+)\)|<img src="([^"]+)"/g)) {
      const link = (target || image).split('#')[0];
      if (!link || /^(?:https?:|mailto:)/.test(link)) continue;
      assert.ok(existsSync(path.resolve(path.dirname(file), link)), file + ' -> ' + link);
    }
  }
});

test('the npm archive contains the complete source launchers and published guides', () => {
  const [pack] = JSON.parse(execFileSync('npm', ['pack', '--ignore-scripts', '--offline', '--dry-run', '--json'],
    { cwd: root, encoding: 'utf8', timeout: 60000, maxBuffer: 4 * 1024 * 1024 }));
  const files = new Set(pack.files.map(file => file.path));
  const screenshots = readdirSync('docs/screenshots').filter(name => name.endsWith('.png')).map(name => 'docs/screenshots/' + name);
  for (const file of [
    'start.sh', 'start.bat', 'start.command', 'launchers/launch-linux.sh', 'launchers/start.sh',
    'launchers/start.ps1', 'launchers/make-exe.bat', 'launchers/windows/Launcher.cs',
    'npm/yuphy.js', 'gradlew', 'gradlew.bat', 'gradle/wrapper/gradle-wrapper.jar',
    'LICENSE', 'NOTICE.md', 'THIRD-PARTY.md', ...screenshots, ...guides,
  ]) assert.ok(files.has(file), file);
});

test('source launchers accept options from outside the checkout', () => {
  for (const name of ['start.sh', 'start.command', 'launchers/start.sh']) {
    const help = execFileSync('bash', [path.join(root, name), '--help'], {
      cwd: path.dirname(root), encoding: 'utf8', timeout: 5000,
    });
    assert.match(help, /--build-only/);
  }
});
