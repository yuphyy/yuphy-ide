// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
'use strict';

const { test } = require('node:test');
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { plan } = require('./ci-plan');

const repository = 'owner/project';
const sha = '1'.repeat(40);
const tree = '2'.repeat(40);
const base = '3'.repeat(40);
const head = '4'.repeat(40);
const label = `PR #7 ${base} ${tree}`;
const success = { status: 'completed', conclusion: 'success' };
const full = { reuse: false };
const reuse = { reuse: true, id: 42 };

function platform(name, ...steps) {
  return {
    ...success, name, head_sha: head, run_id: 42,
    steps: [label, 'Compile test classes', 'Tests', 'Program', 'Archive', ...steps].map(name => ({ name, ...success })),
  };
}

function fixture() {
  const context = {
    event: 'push', ref: 'refs/heads/main', repository, sha, before: base,
    revision: [sha, tree, base, head].join(' '),
  };
  const pull = {
    number: 7, state: 'closed', merged_at: '2026-01-02T00:00:00Z', merge_commit_sha: sha,
    head: { sha: head, repo: { full_name: repository } },
    base: { sha: base, repo: { full_name: repository }, ref: 'main' },
  };
  const run = {
    ...success, id: 42, event: 'pull_request', path: '.github/workflows/build.yml',
    head_sha: head, repository: { full_name: repository }, head_repository: { full_name: repository },
    updated_at: '2026-01-01T00:00:00Z',
  };
  const jobs = [
    platform('build (ubuntu-22.04, linux-x64)', 'The window opens (Linux)', 'Format'),
    platform('build (macos-latest, mac-arm64)', 'The window opens (macOS)'),
    platform('build (windows-latest, windows-x64)', 'The window opens (Windows)', 'One exe'),
  ];
  const responses = new Map([
    [`commits/${sha}/pulls`, [pull]],
    [`actions/workflows/build.yml/runs?event=pull_request&head_sha=${head}&per_page=1`, { workflow_runs: [run] }],
    ['actions/runs/42/jobs?per_page=100', { jobs, total_count: 3 }],
  ]);
  return { context, pull, run, jobs, api: path => responses.get(path) };
}

test('exact merge on main and its tag can reuse all three platforms', () => {
  const { context, api } = fixture();
  assert.deepEqual(plan(context, api), reuse);
  assert.deepEqual(plan({ ...context, ref: 'refs/tags/v1.2.3', before: '0'.repeat(40) }, api), reuse);
});

test('PRs, manual runs, direct pushes and changed targets require full checks', () => {
  const { context, api } = fixture();
  for (const change of [
    { event: 'pull_request' }, { event: 'workflow_dispatch' },
    { event: 'workflow_dispatch', ref: 'refs/tags/v1.2.3' }, { ref: 'refs/heads/master' },
    { sha: head }, { before: head }, { revision: [sha, tree, base].join(' ') },
    { revision: context.revision + ' ' + tree }, { revision: [sha, base, tree, head].join(' ') },
    { revision: [sha, head, base, head].join(' ') },
  ]) assert.deepEqual(plan({ ...context, ...change }, api), full, JSON.stringify(change));
});

test('reject unrelated, stale or unsuccessful PRs and workflows', () => {
  for (const change of [
    f => f.pull.number++, f => f.pull.head.sha = base, f => f.pull.base.sha = head,
    f => f.pull.merge_commit_sha = head, f => f.pull.merged_at = null,
    f => f.pull.head.repo.full_name = 'fork/project', f => f.pull.base.repo = null,
    f => f.run.path = 'other.yml', f => f.run.event = 'push', f => f.run.head_sha = sha,
    f => f.run.head_repository.full_name = 'fork/project', f => f.run.repository.full_name = 'other/repo',
    f => f.run.updated_at = '2026-01-03T00:00:00Z', f => f.run.status = 'queued',
    f => f.run.conclusion = 'cancelled', f => f.run.conclusion = 'failure',
  ]) {
    const f = fixture();
    change(f);
    assert.deepEqual(plan(f.context, f.api), full, String(change));
  }
});

test('a green workflow cannot hide a missing runner or an unverified step', () => {
  for (const change of [
    jobs => jobs.pop(), jobs => jobs[1] = jobs[0], jobs => jobs[2].conclusion = 'skipped',
    jobs => jobs[0].run_id++, jobs => jobs[1].head_sha = sha,
    jobs => jobs[1].steps[0].name = 'PR #7 ' + head + ' ' + tree,
  ]) {
    const { context, api, jobs } = fixture();
    change(jobs);
    assert.deepEqual(plan(context, api), full, String(change));
  }
  const { context, api, jobs } = fixture();
  for (const job of jobs) {
    for (const step of job.steps) {
      step.conclusion = 'skipped';
      assert.deepEqual(plan(context, api), full, step.name);
      step.conclusion = 'success';
    }
  }
});

test('API failures and incomplete history fall back to a full run', () => {
  const { context, api } = fixture();
  assert.deepEqual(plan(context, () => { throw Error('timeout'); }), full);
  assert.deepEqual(plan(context, () => []), full);
  assert.deepEqual(plan({ ...context, get revision() { throw Error('no git'); } }, api), full);
});

test('a missing compile step cannot qualify for reuse and every OS runs the full parallel suite', () => {
  const { context, api, jobs } = fixture();
  jobs[2].steps = jobs[2].steps.filter(step => step.name !== 'Compile test classes');
  assert.deepEqual(plan(context, api), full);
  const workflow = readFileSync('.github/workflows/build.yml', 'utf8');
  for (const [name, command] of [
    ['Compile test classes', './gradlew testClasses'],
    ['Tests', './gradlew selfTest -PparallelDesktop=true'],
  ]) {
    const step = workflow.split('- name: ' + name + '\n')[1].split('- name:')[0];
    assert.equal(step.match(/^ +if: (.*)$/m)?.[1], "needs.plan.outputs.reuse != 'true'");
    assert.equal(step.match(/^ +run: (.*)$/m)?.[1], command);
    assert.ok(!step.includes('continue-on-error'));
  }
});

test('tags rebuild packages, and only successful tag pushes publish', () => {
  const workflow = readFileSync('.github/workflows/build.yml', 'utf8');
  assert.match(workflow, /cancel-in-progress: \$\{\{ github.event_name == 'pull_request' \}\}/);
  assert.ok(workflow.includes("if: needs.plan.outputs.reuse != 'true' || startsWith(github.ref, 'refs/tags/')"));
  assert.ok(workflow.includes("if: github.event_name == 'push' && startsWith(github.ref, 'refs/tags/v') && needs.build.result == 'success'"));
  assert.match(workflow, /- name: Program\s+run: .\/gradlew createDistributable/);
  assert.match(workflow, /- name: Archive\s+shell: bash/);
  assert.ok(workflow.includes('bash scripts/release-checksums.sh'));
});
