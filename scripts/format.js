// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
'use strict';
// "npm run format" lays out all the sources, "npm run format:check" only names the files that are laid out in another way.

const fs = require('fs');
const os = require('os');
const path = require('path');
const { spawnSync } = require('child_process');

const root = path.join(__dirname, '..');
const check = process.argv.includes('--check');

function jar(tool, pattern) {
  const lib = path.join(root, 'node_modules', tool, 'lib');
  const name = fs.existsSync(lib) && fs.readdirSync(lib).find((file) => pattern.test(file));
  if (!name) throw new Error('the formatters are not there yet, run "npm install" first');
  return path.join(lib, name);
}

/** The Java that start.sh or start.ps1 has downloaded, or the one of the system. */
function java() {
  const program = process.platform === 'win32' ? 'java.exe' : 'java';
  const own = path.join(root, '.jdk');
  const homes = fs.existsSync(own) ? fs.readdirSync(own).flatMap((d) => [path.join(own, d), path.join(own, d, 'Contents/Home')]) : [];
  if (process.env.JAVA_HOME) homes.unshift(process.env.JAVA_HOME);
  return homes.map((home) => path.join(home, 'bin', program)).find((file) => fs.existsSync(file)) || program;
}

function sources(extension) {
  const found = [];
  const walk = (dir) => {
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
      const file = path.join(dir, entry.name);
      if (entry.isDirectory()) walk(file);
      else if (file.endsWith(extension)) found.push(path.relative(root, file));
    }
  };
  walk(path.join(root, 'src'));
  return found;
}

/** The names of the files go through a file: a command line of Windows is too short for them. They have no spaces, which would cut them. */
function run(jvm, options, extension) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'yuphy-format-'));
  const list = path.join(dir, 'files.txt');
  try {
    fs.writeFileSync(list, [...options, ...sources(extension)].join('\n'));
    const result = spawnSync(java(), [...jvm, `@${list}`], { encoding: 'utf8', cwd: root, maxBuffer: 64 * 1024 * 1024 });
    if (result.error) throw result.error;
    const said = `${result.stdout}\n${result.stderr}`.split(/\r?\n/).filter((line) => line && !/^(Done formatting|Picked up)/.test(line));
    if (said.length) console.log(said.join('\n'));
    return result.status === 0;
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
}

const compiler = ['api', 'code', 'file', 'parser', 'tree', 'util'].map((name) => `--add-exports=jdk.compiler/com.sun.tools.javac.${name}=ALL-UNNAMED`);
const onlyCheck = ['--dry-run', '--set-exit-if-changed'];

const javaIsFine = run([...compiler, '-jar', jar('google-java-format', /all-deps\.jar$/)], ['--aosp', ...(check ? onlyCheck : ['--replace'])], '.java');
const kotlinIsFine = run(['-jar', jar('ktfmt', /^ktfmt.*\.jar$/)], ['--kotlinlang-style', ...(check ? onlyCheck : [])], '.kt');
if (!javaIsFine || !kotlinIsFine) {
  if (check) console.error('These files are laid out in another way: run "npm run format".');
  process.exitCode = 1;
}
