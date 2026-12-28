// The two checks that keep main for pull requests: .githooks/pre-push (git) and .claude/hooks/protect-main.mjs
// (Claude Code). Needs node and git; everything happens in a temporary folder, and nothing reaches the network.
//
//   node --test .githooks/protect-main.test.mjs
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { chmodSync, copyFileSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { after, test } from 'node:test';
import { fileURLToPath } from 'node:url';
import { check } from '../.claude/hooks/protect-main.mjs';

const here = dirname(fileURLToPath(import.meta.url));
const root = dirname(here);
const work = mkdtempSync(join(tmpdir(), 'protect-main-'));
after(() => rmSync(work, { recursive: true, force: true, maxRetries: 5 }));

// Nobody's own git settings.
for (const name of Object.keys(process.env)) if (name.startsWith('GIT_')) delete process.env[name];
writeFileSync(join(work, 'gitconfig'), '[user]\nname = Test\nemail = test@example.invalid\n[commit]\ngpgsign = false\n');
process.env.GIT_CONFIG_GLOBAL = join(work, 'gitconfig');

function git(cwd, ...args) {
  const { status, stdout, stderr } = spawnSync('git', args, { cwd, encoding: 'utf8' });
  return { ok: status === 0, out: stdout.trim(), err: stderr };
}

/** A clone with main and dev, dev one commit ahead, and a remote that has both. */
function clone(name, { hook = false } = {}) {
  const remote = join(work, `${name}.git`);
  const local = join(work, name);
  git(work, 'init', '-q', '--bare', '-b', 'main', remote);
  git(work, 'init', '-q', '-b', 'main', local);
  git(local, 'remote', 'add', 'origin', remote);
  git(local, 'commit', '-q', '--allow-empty', '-m', 'one');
  git(local, 'branch', 'dev');
  assert.ok(git(local, 'push', '-q', '-u', 'origin', 'main', 'dev').ok);
  git(local, 'switch', '-q', 'dev');
  git(local, 'commit', '-q', '--allow-empty', '-m', 'two');
  if (hook) {
    mkdirSync(join(local, '.git', 'hooks'), { recursive: true });
    copyFileSync(join(here, 'pre-push'), join(local, '.git', 'hooks', 'pre-push'));
    chmodSync(join(local, '.git', 'hooks', 'pre-push'), 0o755);
  }
  return { local, at: (branch) => git(remote, 'rev-parse', '-q', '--verify', `refs/heads/${branch}`).out };
}

// ---- git's own check, with real pushes ----

const pushed = clone('pushed', { hook: true });

for (const args of [
  ['origin', 'dev:main'], ['origin', 'HEAD:main'], ['origin', 'HEAD:refs/heads/main'], ['origin', '+dev:main'],
  ['--force', 'origin', 'dev:main'], ['origin', ':main'], ['origin', '--delete', 'main'],
  ['origin', 'HEAD:master'], ['origin', 'HEAD:prod'], ['origin', 'HEAD:production'],
  ['origin', 'dev', 'dev:main'], ['origin', 'refs/heads/dev:refs/heads/main', '--dry-run'],
]) {
  test(`git stops: git push ${args.join(' ')}`, () => {
    const before = ['main', 'dev', 'master', 'prod', 'production'].map(pushed.at);
    const result = git(pushed.local, 'push', ...args);
    assert.equal(result.ok, false);
    assert.match(result.err, /Stopped, nothing was pushed\. This would change: (main|master|prod|production)/);
    assert.deepEqual(['main', 'dev', 'master', 'prod', 'production'].map(pushed.at), before);
  });
}

for (const args of [['push'], ['push', '--all'], ['push', '--mirror'], ['push', '--force', 'origin']]) {
  test(`git stops, on main: git ${args.join(' ')}`, () => {
    const { local, at } = clone(`on-main-${args.slice(1).join('')}`, { hook: true });
    git(local, 'switch', '-q', 'main');
    git(local, 'commit', '-q', '--allow-empty', '-m', 'straight to main');
    const before = at('main');
    const result = git(local, ...args);
    assert.equal(result.ok, false);
    assert.match(result.err, /This would change: main/);
    assert.equal(at('main'), before);
  });
}

test('git lets other branches and tags through', () => {
  const { local, at } = clone('ordinary', { hook: true });
  const head = git(local, 'rev-parse', 'HEAD').out;
  assert.ok(git(local, 'push').ok);
  assert.equal(at('dev'), head);
  for (const branch of ['feature/main-page', 'main-fix', 'fix/main', 'maintenance']) {
    assert.ok(git(local, 'push', 'origin', `HEAD:refs/heads/${branch}`).ok, branch);
    assert.equal(at(branch), head);
  }
  git(local, 'tag', 'v1');
  assert.ok(git(local, 'push', '--tags').ok);
  assert.ok(git(local, 'push', '--force', 'origin', 'dev').ok);
  assert.ok(git(local, 'push', 'origin', '--delete', 'fix/main').ok);
  assert.equal(at('fix/main'), '');
});

test('git: the line that turns the check on works from PowerShell and from a shell', () => {
  const line = 'cp .githooks/pre-push .git/hooks/pre-push';
  assert.ok(readFileSync(join(here, 'pre-push'), 'utf8').includes(line));
  const shells = [['sh', '-c'], ['powershell', '-NoProfile', '-Command'], ['pwsh', '-NoProfile', '-Command']];
  let tried = 0;
  for (const [shell, ...options] of shells) {
    const { local, at } = clone(`line-${shell}`);
    mkdirSync(join(local, '.githooks'));
    copyFileSync(join(here, 'pre-push'), join(local, '.githooks', 'pre-push'));
    const done = spawnSync(shell, [...options, line], { cwd: local });
    if (done.error?.code === 'ENOENT') continue;
    assert.equal(done.status, 0, shell);
    const before = at('main');
    assert.match(git(local, 'push', 'origin', 'dev:main').err, /This would change: main/, shell);
    assert.equal(at('main'), before);
    tried++;
  }
  assert.ok(tried > 0);
});

test('git: the hook has the line endings that sh needs', () => {
  assert.ok(!readFileSync(join(here, 'pre-push'), 'utf8').includes('\r'));
});

// ---- Claude Code's check ----

const onDev = clone('claude-dev').local;
const onMain = clone('claude-main').local;
git(onMain, 'switch', '-q', 'main');
const tracksMain = clone('claude-tracks-main').local;
git(tracksMain, 'switch', '-q', '-c', 'feature/x', '--track', 'origin/main');
git(tracksMain, 'config', 'push.default', 'upstream');
const asksMatching = clone('claude-matching').local;
git(asksMatching, 'config', 'push.default', 'matching');

const bases = { 1: 'main', 2: 'dev' };
const decide = (command, cwd = onDev, tool = 'Bash') => (
  check({ tool_name: tool, tool_input: { command }, cwd }, (repo, which) => bases[which] ?? '')?.decision ?? 'goes on'
);

const stopped = [
  'git push origin main',
  'git push origin HEAD:main',
  'git push origin HEAD:refs/heads/main',
  'git push origin refs/heads/main',
  'git push origin dev:main',
  'git push origin +dev:main',
  'git push --force origin main',
  'git push -f origin dev main',
  'git push -u origin main',
  'git push origin :main',
  'git push origin --delete main',
  'git push -d origin production',
  'git push origin "HEAD:prod"',
  "git push origin 'master'",
  'git push -o ci.skip origin main',
  'git push https://github.com/someone/something.git main',
  'git push --all',
  'git push origin --mirror',
  'git push origin "refs/heads/*:refs/heads/*"',
  'git push origin :',
  'git push --no-verify origin dev',
  'git -c core.hooksPath=/dev/null push origin dev',
  'git push origin main 2>&1 | tail -3',
  'git push origin main > log.txt',
  'git add -A && git commit -m "x" && git push origin main',
  'git add -A\ngit push origin main',
  'git push origin \\\n  main',
  'FOO=1 git push origin main',
  'sudo git push origin main',
  'timeout 60 git push origin main',
  '/usr/bin/git push origin main',
  'git.exe push origin main',
  '(cd . && git push origin main)',
  'if true; then git push origin main; fi',
  'bash -c "git push origin main"',
  'powershell -Command "git push origin main"',
  'eval "git push origin main"',
  'out=$(git push origin main)',
  'echo "$(git push origin main)"',
  'B=main; git push origin $B',
  'B=main && git push origin "HEAD:${B}"',
  'for b in dev main; do git push origin $b; done',
  'git checkout main && git push',
  'git switch main; git merge dev',
  'git switch main && git pull origin dev',
  'cat > notes.txt <<EOF\nhello\nEOF\ngit push origin main',
  'gh pr merge 1',
  'gh pr merge 1 --squash --auto',
  'gh pr merge -R someone/something --merge 1',
  'gh api -X PUT repos/someone/something/pulls/1/merge -f merge_method=squash',
  'gh api -X PUT repos/{owner}/{repo}/pulls/1/ccr/auto_merge',
  'gh api repos/someone/something/merges -f base=main -f head=dev',
  'gh api -X PATCH repos/someone/something/git/refs/heads/main -f sha=abc',
  'gh api -X DELETE /repos/someone/something/git/refs/heads/main',
  'gh api -X PUT repos/someone/something/contents/a.txt -f branch=main -f message=x',
  'curl -X PUT https://api.github.com/repos/someone/something/pulls/1/merge',
  `curl -XPOST https://api.github.com/repos/someone/something/merges -d '{"base": "main", "head": "dev"}'`,
];
for (const command of stopped) {
  test(`Claude is stopped: ${JSON.stringify(command)}`, () => assert.equal(decide(command), 'deny'));
}

// Which branch it goes into cannot be known here: the person decides.
for (const command of [
  'gh pr merge',
  'gh pr merge 99',
  'gh api -X PUT repos/someone/something/pulls/$N/merge',
  'gh api -X PUT repos/someone/something/contents/a.txt -f message=x',
  "gh api graphql -f query='mutation { mergePullRequest(input: {}) { clientMutationId } }'",
]) {
  test(`Claude has to ask: ${command}`, () => assert.equal(decide(command), 'ask'));
}

const ordinary = [
  'git push',
  'git push origin dev',
  'git push -u origin HEAD',
  'git push -u origin feature/main-page',
  'git push --force-with-lease origin fix/main',
  'git push origin HEAD:refs/heads/feature/x',
  'git push origin main:feature/copy-of-main',
  'git push origin --delete feature/old',
  'git push origin v1.2.0',
  'git push --tags',
  'git push origin dev 2>&1 | tail -3',
  'git push -u origin "$(git branch --show-current)"',
  'B=dev; git push origin $B',
  'git checkout -b feature/y && git push -u origin feature/y',
  'git checkout main && git checkout -b feature/z && git push',
  'git fetch origin main && git merge origin/main',
  'git merge main',
  'git checkout main && git pull origin main',
  'git switch main && git merge --ff-only origin/main',
  'git checkout main && git pull',
  'git checkout main -- README.md && git push',
  'git diff main...HEAD; git log origin/main',
  'git commit -m "Stop git push origin main"',
  'git commit -m "one\n\ngit push origin main"',
  `git commit -m "$(cat <<'EOF'\nIt's done: 1) "git push" to main\ngit push origin main\nEOF\n)" && git push`,
  "cat > notes.md <<'EOF'\ngit push origin main\nEOF\ngit push origin dev",
  'echo git push origin main',
  'grep -rn "git push origin main" . # git push origin main',
  'npm test && ls main',
  'gh pr create --base main --head dev --title "Release" --body "gh pr merge 1"',
  'gh pr create --base dev --fill',
  'gh pr merge 2 --merge',
  'gh api -X PUT repos/someone/something/pulls/2/merge',
  'gh api repos/someone/something/pulls/1/merge',
  'gh api repos/someone/something/pulls -f base=main -f head=dev -f title=Release',
  'gh api repos/someone/something/git/refs/heads/main',
  'gh api repos/someone/something/merges -f base=dev -f head=main',
  'gh api -X DELETE repos/someone/something/git/refs/heads/feature/old',
  'gh pr view 1 --json state',
  'curl -s https://api.github.com/repos/someone/something/pulls/1/merge',
];
for (const command of ordinary) {
  test(`Claude goes on: ${JSON.stringify(command)}`, () => assert.equal(decide(command), 'goes on'));
}

test('Claude, on main: a plain push is stopped, and so is a merge from another branch', () => {
  for (const command of ['git push', 'git push origin', 'git push origin HEAD', 'git push --force', 'git merge dev', 'git pull origin dev',
    'git checkout README.md && git push', 'git push -u origin "$(git branch --show-current)"']) {
    assert.equal(decide(command, onMain), 'deny', command);
  }
  for (const command of ['git push origin dev', 'git pull', 'git merge origin/main', 'git merge --abort', 'git switch -c feature/x && git push',
    'git push origin HEAD:feature/x', 'git push --tags']) {
    assert.equal(decide(command, onMain), 'goes on', command);
  }
  assert.equal(decide(`cd "${onMain.replace(/\\/g, '/')}" && git push`), 'deny');
  assert.equal(decide(`git -C "${onMain.replace(/\\/g, '/')}" push`), 'deny');
  assert.equal(decide(`git -C "${onMain.replace(/\\/g, '/')}" status && git push`), 'goes on');
});

test('Claude: a plain push that this clone would send to main is stopped', () => {
  assert.equal(decide('git push', tracksMain), 'deny');
  assert.equal(decide('git push', asksMatching), 'deny');
});

test('Claude, in PowerShell', () => {
  for (const command of ['git push origin main', '& "C:\\Program Files\\Git\\cmd\\git.exe" push origin main', '$b = "main"; git push origin $b',
    'git switch main; if ($?) { git push }', 'if ($?) {git push origin main}', 'git push origin `\n  main', 'git push origin `\r\n  main']) {
    assert.equal(decide(command, onDev, 'PowerShell'), 'deny', command);
  }
  for (const command of ['git push origin dev', 'if ($?) { git push origin dev }', 'git switch main; if ($?) { git pull --ff-only origin main }',
    "git commit -m @'\nIt's done\ngit push origin main\n'@", 'Set-Location C:\\Work\\; git push origin dev']) {
    assert.equal(decide(command, onDev, 'PowerShell'), 'goes on', command);
  }
});

test("Claude: GitHub's own tools", () => {
  const tool = (name, input) => (
    check({ tool_name: `mcp__github__${name}`, tool_input: { owner: 'someone', repo: 'something', ...input }, cwd: onDev }, (repo, which) => bases[which] ?? '')?.decision ?? 'goes on'
  );
  assert.equal(tool('merge_pull_request', { pullNumber: 1 }), 'deny');
  assert.equal(tool('merge_pull_request', { pullNumber: 2 }), 'goes on');
  assert.equal(tool('merge_pull_request', { pull_number: 99 }), 'ask');
  assert.equal(tool('push_files', { branch: 'main' }), 'deny');
  assert.equal(tool('push_files', { branch: 'dev' }), 'goes on');
  assert.equal(tool('create_or_update_file', { path: 'a.txt' }), 'ask');
});

test('Claude: the settings run the check, and its answer has the form Claude Code reads', () => {
  const settings = JSON.parse(readFileSync(join(root, '.claude', 'settings.json'), 'utf8'));
  const [shells, github] = settings.hooks.PreToolUse;
  assert.equal(shells.matcher, 'Bash|PowerShell');
  assert.match('mcp__github__merge_pull_request', new RegExp(github.matcher));
  assert.doesNotMatch('mcp__github__create_pull_request', new RegExp(github.matcher));
  const { command, args } = shells.hooks[0];
  assert.deepEqual(github.hooks, shells.hooks);
  const answer = (text) => spawnSync(command, args.map((word) => word.replace('${CLAUDE_PROJECT_DIR}', root)), {
    input: JSON.stringify({ tool_name: 'Bash', tool_input: { command: text }, cwd: onDev }), encoding: 'utf8',
  });
  const no = answer('git push origin main');
  assert.equal(no.status, 0, no.stderr);
  assert.equal(JSON.parse(no.stdout).hookSpecificOutput.permissionDecision, 'deny');
  assert.equal(JSON.parse(no.stdout).hookSpecificOutput.hookEventName, 'PreToolUse');
  const yes = answer('git push origin dev');
  assert.equal(yes.status, 0, yes.stderr);
  assert.equal(yes.stdout, '');
});
