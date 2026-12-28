#!/usr/bin/env node
// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
'use strict';
// The command "yuphy". The first start gets the program: a ready one from the releases on GitHub, or, when
// there is none for this computer, built from the sources in this package. The next starts open it at once.

const fs = require('fs');
const os = require('os');
const path = require('path');
const crypto = require('crypto');
const { spawn, spawnSync } = require('child_process');

const root = path.join(__dirname, '..');
const pkg = JSON.parse(fs.readFileSync(path.join(root, 'package.json'), 'utf8'));
const home = homeFolder();
const windows = process.platform === 'win32';
const mac = process.platform === 'darwin';
const system = `${windows ? 'windows' : mac ? 'mac' : 'linux'}-${process.arch}`;
const apps = path.join(home, 'app');
const here = path.join(apps, `${pkg.version}-${fingerprint()}-${system}`);
const bundle = path.join(here, mac ? 'yuphy.app' : 'yuphy');
const program = windows ? path.join(bundle, 'yuphy.exe') : mac ? path.join(bundle, 'Contents/MacOS/yuphy') : path.join(bundle, 'bin/yuphy');

const HELP = `yuphy IDE ${pkg.version}

  yuphy            open the program
  yuphy .          open this folder as a project (any other folder works too)
  yuphy --chat     open an ordinary chat, without a project
  yuphy --rebuild  get the program again
  yuphy --version`;

/** Those who come from Digital Agent keep their folder. HomeFolder.kt chooses in the same way. */
function homeFolder() {
  const chosen = process.env.YUPHY_HOME || process.env.DIGITAL_AGENT_HOME;
  if (chosen) return chosen;
  const own = path.join(os.homedir(), '.yuphy');
  const old = path.join(os.homedir(), '.digital-agent');
  const used = (folder) => fs.existsSync(path.join(folder, 'settings.json'));
  return !used(own) && used(old) ? old : own;
}

/** Short name of the sources in this package: a package with other sources gets another program, also when its version is the same. */
function fingerprint() {
  const hash = crypto.createHash('sha256');
  const add = (name) => {
    const file = path.join(root, name);
    if (!fs.existsSync(file)) return;
    if (fs.statSync(file).isDirectory()) return fs.readdirSync(file).sort().forEach((child) => add(`${name}/${child}`));
    hash.update(`${name}\n`).update(fs.readFileSync(file));
  };
  ['src/main', 'icons', 'build.gradle.kts', 'package.json'].forEach(add);
  return hash.digest('hex').slice(0, 8);
}

/** Where ready programs are: from "repository" in package.json, or a mirror in YUPHY_RELEASES. */
function releases() {
  if (process.env.YUPHY_RELEASES) return process.env.YUPHY_RELEASES.replace(/\/+$/, '');
  const repository = typeof pkg.repository === 'string' ? pkg.repository : (pkg.repository && pkg.repository.url) || '';
  const m = /(?:github:|github\.com[/:])([\w.-]+\/[\w.-]+?)(?:\.git)?$/.exec(repository);
  return m ? `https://github.com/${m[1]}/releases/download/v${pkg.version}` : null;
}

function run(command, args, options) {
  const r = spawnSync(command, args, { stdio: 'inherit', ...options });
  if (r.error) throw r.error;
  if (r.status !== 0) throw new Error(`${path.basename(command)} ended with code ${r.status}`);
}

function empty(dir) {
  fs.rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 300 });
  fs.mkdirSync(dir, { recursive: true });
  return dir;
}

/** Puts a finished program in its place: an interrupted start leaves nothing half done. */
function place(from) {
  fs.rmSync(here, { recursive: true, force: true, maxRetries: 10, retryDelay: 300 });
  fs.mkdirSync(apps, { recursive: true });
  for (let i = 0; ; i++) {
    try {
      return fs.renameSync(from, here);
    } catch (e) {
      // an antivirus may still be looking at the new files
      if (i === 20) throw e;
      Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, 500);
    }
  }
}

/** Returns false when there is no ready program for this computer. */
async function download(base) {
  const name = `yuphy-${pkg.version}-${system}${windows ? '.zip' : '.tar.gz'}`;
  const sum = await fetch(`${base}/${name}.sha256`);
  if (sum.status === 404) return false;
  if (!sum.ok) throw new Error(`${base}/${name}.sha256 answered ${sum.status}`);
  const expected = (await sum.text()).trim().split(/\s+/)[0].toLowerCase();
  const answer = await fetch(`${base}/${name}`);
  if (!answer.ok) throw new Error(`${base}/${name} answered ${answer.status}`);
  const size = Number(answer.headers.get('content-length')) || 0;
  const work = empty(path.join(apps, 'download'));
  const file = path.join(work, name);
  const hash = crypto.createHash('sha256');
  const out = fs.createWriteStream(file);
  let got = 0;
  let shown = -1;
  for await (const piece of answer.body) {
    hash.update(piece);
    if (!out.write(piece)) await new Promise((r) => out.once('drain', r));
    got += piece.length;
    const percent = size ? Math.floor((got * 100) / size) : 0;
    if (process.stdout.isTTY && percent !== shown) process.stdout.write(`\rDownloading yuphy IDE: ${(shown = percent)}%`);
  }
  await new Promise((resolve, reject) => out.end((e) => (e ? reject(e) : resolve())));
  if (process.stdout.isTTY) process.stdout.write('\n');
  if (hash.digest('hex') !== expected) throw new Error('the downloaded file is damaged: its checksum is different');
  const unpacked = empty(path.join(apps, 'unpacked'));
  const tar = windows ? path.join(process.env.SystemRoot || 'C:\\Windows', 'System32', 'tar.exe') : 'tar';
  run(tar, ['-xf', file, '-C', unpacked]);
  place(unpacked);
  fs.rmSync(work, { recursive: true, force: true });
  return true;
}

function build() {
  const work = empty(path.join(home, 'build'));
  // the package folder may belong to the administrator, so the build goes on in the user's own folder
  for (const f of fs.readdirSync(root)) if (f !== 'node_modules' && f !== 'build' && !f.startsWith('.')) fs.cpSync(path.join(root, f), path.join(work, f), { recursive: true });
  console.log('Building yuphy IDE on this computer. It happens once and takes several minutes.');
  if (windows) run('powershell.exe', ['-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', path.join(work, 'launchers', 'start.ps1'), '--build-only'], { cwd: work });
  else run('bash', [path.join(work, 'start.sh'), '--build-only'], { cwd: work });
  place(path.join(work, 'build/compose/binaries/main/app'));
  fs.rmSync(work, { recursive: true, force: true, maxRetries: 10, retryDelay: 300 });
}

function removeOld() {
  for (const d of fs.readdirSync(apps)) {
    if (d === path.basename(here)) continue;
    try {
      fs.rmSync(path.join(apps, d), { recursive: true, force: true });
    } catch (e) {
      // it is open now: the next start will remove it
    }
  }
}

async function main() {
  let rebuild = false;
  const rest = [];
  for (const a of process.argv.slice(2)) {
    if (a === '--version' || a === '-v') return console.log(pkg.version);
    if (a === '--help' || a === '-h') return console.log(HELP);
    if (a === '--rebuild') rebuild = true;
    else if (a === '--chat') rest.push(a);
    else if (a.startsWith('-')) throw new Error(`unknown option ${a}\n\n${HELP}`);
    else if (!fs.existsSync(a) || !fs.statSync(a).isDirectory()) throw new Error(`there is no folder ${a}`);
    else rest.push(path.resolve(a));
  }
  if (rebuild || !fs.existsSync(program)) {
    const base = releases();
    let ready = false;
    if (base) {
      try {
        ready = await download(base);
      } catch (e) {
        console.log(`Could not download the ready program: ${e.message}`);
      }
    }
    if (!ready) build();
    removeOld();
  }
  if (mac) return run('open', ['-n', bundle, ...(rest.length ? ['--args', ...rest] : [])]);
  spawn(program, rest, { detached: true, stdio: 'ignore' }).unref();
}

main().catch((e) => {
  console.error(`yuphy: ${e.message}`);
  process.exitCode = 1;
});
