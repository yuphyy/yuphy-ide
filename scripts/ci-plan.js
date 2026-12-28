// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
'use strict';

const { execFileSync } = require('node:child_process');
const { readFileSync, appendFileSync } = require('node:fs');

const branches = ['main', 'master'];
const platforms = [
  ['build (ubuntu-22.04, linux-x64)', 'The window opens (Linux)', 'Format'],
  ['build (macos-latest, mac-arm64)', 'The window opens (macOS)'],
  ['build (windows-latest, windows-x64)', 'The window opens (Windows)', 'One exe'],
];

function passed(item) {
  return item.status === 'completed' && item.conclusion === 'success';
}

function checked(jobs, run, label) {
  return platforms.every(([name, ...extra]) => {
    const matches = jobs.filter(job => job.name === name);
    if (matches.length !== 1) return false;
    const job = matches[0];
    if (job.run_id !== run.id || job.head_sha !== run.head_sha || !passed(job)) return false;
    return [label, 'Compile test classes', 'Tests', 'Program', 'Archive', ...extra].every(step => {
      const results = job.steps.filter(result => result.name === step);
      return results.length === 1 && passed(results[0]);
    });
  });
}

// The Actions API reports the PR head even when checkout tested GitHub's temporary
// merge. Bind the successful steps to both parents and the actual tree on each OS.
function verifiedRun({ event, ref, repository, sha, before, revision }, api) {
  if (event !== 'push') return;
  const tag = ref.startsWith('refs/tags/v');
  const [commit, tree, base, head, ...others] = revision.split(' ');
  if (sha !== commit || others.length || ![commit, tree, base, head].every(id => /^[0-9a-f]{40}$/.test(id))) return;
  if (!tag && before !== base) return;

  const pulls = api(`commits/${commit}/pulls`);
  const pull = pulls.find(pr => pr.state === 'closed' && pr.merged_at && pr.merge_commit_sha === commit &&
    pr.head.sha === head && pr.base.sha === base && pr.head.repo?.full_name === repository &&
    pr.base.repo?.full_name === repository && branches.includes(pr.base.ref) &&
    (tag || ref === `refs/heads/${pr.base.ref}`));
  if (!Number.isSafeInteger(pull?.number)) return;

  // Don't filter by success. A newer failed or unfinished run must take precedence.
  const [run] = api(`actions/workflows/build.yml/runs?event=pull_request&head_sha=${head}&per_page=1`).workflow_runs;
  if (!Number.isSafeInteger(run?.id) || run.path !== '.github/workflows/build.yml' ||
      run.event !== 'pull_request' || run.head_sha !== head || !passed(run) ||
      run.repository.full_name !== repository || run.head_repository.full_name !== repository ||
      !(Date.parse(run.updated_at) <= Date.parse(pull.merged_at))) return;

  const { jobs, total_count } = api(`actions/runs/${run.id}/jobs?per_page=100`);
  if (jobs.length === total_count && checked(jobs, run, `PR #${pull.number} ${base} ${tree}`)) return run.id;
}

function plan(context, api) {
  try {
    const id = verifiedRun(context, api);
    if (id) return { reuse: true, id };
  } catch {
    // Metadata can be incomplete or temporarily unavailable. Never skip checks on error.
  }
  return { reuse: false };
}

function command(program, args) {
  return execFileSync(program, args, {
    encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'], timeout: 15000, maxBuffer: 8 * 1024 * 1024,
  }).trim();
}

function main() {
  const repository = process.env.GITHUB_REPOSITORY;
  const ref = process.env.GITHUB_REF;
  const api = path => JSON.parse(command('gh', ['api', `repos/${repository}/${path}`]));
  const result = plan({
    event: process.env.GITHUB_EVENT_NAME, repository, ref, sha: process.env.GITHUB_SHA,
    get before() { return JSON.parse(readFileSync(process.env.GITHUB_EVENT_PATH, 'utf8')).before; },
    get revision() { return command('git', ['show', '-s', '--format=%H %T %P', 'HEAD']); },
  }, api);
  const summary = result.reuse
    ? `Verified all three platforms in [PR run ${result.id}](${process.env.GITHUB_SERVER_URL}/${repository}/actions/runs/${result.id}). ` +
      (ref.startsWith('refs/tags/') ? 'Rebuilding and checking release packages.' : 'No repeat build needed.')
    : 'No matching verified PR run. Running the full build and tests on all three platforms.';
  console.log(summary);
  appendFileSync(process.env.GITHUB_STEP_SUMMARY, summary + '\n');
  appendFileSync(process.env.GITHUB_OUTPUT, `reuse=${result.reuse}\n`);
}

if (require.main === module) main();
module.exports = { plan };
