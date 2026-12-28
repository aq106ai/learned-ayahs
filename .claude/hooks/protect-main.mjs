// Claude Code runs this before each command (.claude/settings.json). It stops the ones that would push or
// merge to main, master, prod or production: those change only through a pull request that a person merges.
//
// It reads the command's text, so it can be got round. .githooks/pre-push sees what git really pushes, and a
// GitHub ruleset is the only firm block. Tests: node --test .githooks/protect-main.test.mjs
import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { homedir } from 'node:os';
import { resolve } from 'node:path';

const PROTECTED = /^(refs\/heads\/|heads\/)?(main|master|prod|production)$/;
const RULE = 'main, master, prod and production change only through a pull request that the owner opens and merges.';

class Verdict extends Error {
  constructor(decision, reason) { super(reason); this.decision = decision; }
}
const deny = (why) => { throw new Verdict('deny', `${why} ${RULE}`); };
const ask = (why) => { throw new Verdict('ask', `${why} ${RULE}`); };

function run(program, args, cwd) {
  try {
    return execFileSync(program, args, { cwd, encoding: 'utf8', timeout: 8000, stdio: ['ignore', 'pipe', 'ignore'] }).trim();
  } catch {
    return '';
  }
}

// ---- The command line, cut into simple commands ----

/** Each simple command as its words. Quoted text stays one word, so a commit message is never read as a command. */
export function parse(text, powershell = false) {
  const escape = powershell ? '`' : '\\';
  if (powershell) text = text.replace(/@(['"])\r?\n[\s\S]*?\r?\n\1@/g, "'text'");
  const commands = [[]];
  const inner = []; // what stands in $(…) runs too
  const heredocs = [];
  let word = null;
  const add = (more) => { word = (word ?? '') + more; };
  const endWord = () => { if (word !== null) commands.at(-1).push(word); word = null; };
  const endCommand = () => { endWord(); if (commands.at(-1).length) commands.push([]); };
  const substitution = (start) => {
    const end = closing(text, start + 1);
    inner.push(text.slice(start + 2, end));
    add(text.slice(start, end + 1));
    return end;
  };
  for (let i = 0; i < text.length; i++) {
    const c = text[i];
    const next = text[i + 1] ?? '';
    if (c === escape) {
      const skipped = /^\r?\n/.exec(text.slice(i + 1, i + 3))?.[0];
      if (!skipped) add(next);
      i += skipped?.length ?? 1;
    } else if (c === "'") {
      const end = text.indexOf("'", i + 1);
      add(text.slice(i + 1, end < 0 ? undefined : end));
      i = end < 0 ? text.length : end;
    } else if (c === '"') {
      add('');
      for (i++; i < text.length && text[i] !== '"'; i++) {
        if (text[i] === '$' && text[i + 1] === '(') i = substitution(i);
        else if (text[i] === escape && /["$`\\]/.test(text[i + 1] ?? '')) add(text[++i]);
        else add(text[i]);
      }
    } else if (c === '$' && next === '(') i = substitution(i);
    else if (c === '#' && word === null) {
      while (i + 1 < text.length && text[i + 1] !== '\n') i++;
    } else if (!powershell && c === '<' && HEREDOC.test(text.slice(i))) {
      const [whole, , mark] = HEREDOC.exec(text.slice(i));
      endWord();
      heredocs.push(mark);
      i += whole.length - 1;
    } else if (c === '\n') {
      endCommand();
      for (const mark of heredocs.splice(0)) i = afterHeredoc(text, i + 1, mark) - 1;
    } else if (c === '&' && (text[i - 1] === '>' || next === '>')) add(c); // 2>&1 and &>file
    else if (';|&()'.includes(c)) endCommand();
    else if (/\s/.test(c)) endWord();
    else add(c);
  }
  endCommand();
  return [...commands.filter((words) => words.length), ...inner.flatMap((part) => parse(part, powershell))];
}

const HEREDOC = /^<<-?[ \t]*(['"]?)([\w.-]+)\1/;

/** Where the line after the heredoc that starts at [from] begins. */
function afterHeredoc(text, from, mark) {
  const lines = text.slice(from).split('\n');
  const last = lines.findIndex((line) => line.trim() === mark);
  return last < 0 ? text.length + 1 : from + lines.slice(0, last + 1).join('\n').length + 1;
}

/** Where the bracket opened at [start] closes, past quoted text and heredocs. */
function closing(text, start) {
  let depth = 0;
  for (let i = start; i < text.length; i++) {
    const heredoc = HEREDOC.exec(text.slice(i, i + 80));
    if (heredoc) i = afterHeredoc(text, text.indexOf('\n', i) + 1, heredoc[2]) - 2;
    else if (text[i] === "'" || text[i] === '"') {
      const end = text.indexOf(text[i], i + 1);
      if (end > 0) i = end;
    } else if (text[i] === '(') depth++;
    else if (text[i] === ')' && --depth === 0) return i;
  }
  return text.length;
}

// ---- What each command would do ----

// Words that can stand before the program itself.
const STARTERS = new Set(['sudo', 'command', 'nohup', 'time', 'timeout', 'env', 'export', 'exec', 'xargs', 'if', 'then', 'else', 'while', 'until', 'do', '!', '{']);
const programName = (word) => word.split(/[\\/]/).at(-1).replace(/\.exe$/i, '').toLowerCase();

function checkText(text, state) {
  for (const words of parse(text, state.powershell)) checkCommand(words, state);
}

function checkCommand(words, state) {
  words = words
    .filter((word, i) => !/^\d*(&?>|<)/.test(word) && !/^\d*&?(>>?|<)$/.test(words[i - 1] ?? '')) // no redirections
    .map((word) => (word.includes('}') && !word.includes('{') ? word.replace(/\}+$/, '') : word))
    .map((word, i) => fill(i === 0 && word.length > 1 ? word.replace(/^\{/, '') : word, state))
    .filter((word) => word !== '');
  let assigned;
  while (words.length && ((assigned = /^(\w+)=(.*)$/s.exec(words[0])) || STARTERS.has(words[0]) || /^\d+[smh]?$/.test(words[0]))) {
    if (assigned) state.vars[assigned[1]] = assigned[2];
    words = words.slice(1);
  }
  if (!words.length) return;
  const program = programName(words[0]);
  const args = words.slice(1);
  if (state.powershell && /^\$\w+$/.test(words[0]) && args[0] === '=') state.vars[words[0].slice(1)] = args[1]; // $b = "main"
  else if (['cd', 'pushd', 'set-location', 'sl'].includes(program)) {
    state.cwd = folder(args.find((word) => !word.startsWith('-')) ?? '~', state);
  } else if (program === 'git') checkGit(args, state);
  else if (program === 'gh') checkGh(args, state);
  else if (['curl', 'invoke-restmethod', 'invoke-webrequest', 'irm', 'iwr'].includes(program)) checkApi(args, state);
  else if (['eval', 'iex', 'invoke-expression'].includes(program)) checkText(args.join(' '), state);
  else if (['bash', 'sh', 'zsh', 'cmd', 'powershell', 'pwsh'].includes(program)) {
    const at = args.findIndex((word) => /^(-\w*c|\/c|-command)$/i.test(word));
    if (at >= 0) checkText(args.slice(at + 1).join(' '), { ...state, powershell: /^(powershell|pwsh)$/.test(program) });
  }
}

/** The word with the variables this same command set, and with the usual ways to ask for the current branch. */
function fill(word, state) {
  return word
    .replace(/\$\(\s*git (branch --show-current|rev-parse --abbrev-ref HEAD|symbolic-ref (-q )?--short (-q )?HEAD)\s*\)/g, () => branchOf(state) || '$branch')
    .replace(/\$\{?(\w+)\}?/g, (whole, name) => state.vars[name] ?? whole);
}

function folder(path, state) {
  if (process.platform === 'win32') path = path.replace(/^\/([a-z])(?=\/|$)/i, '$1:/');
  return resolve(state.cwd, path.replace(/^~(?=[\\/]|$)/, () => homedir()));
}

/** The current branch in this folder, as the commands before this one leave it. */
const branchOf = (state) => (state.branches[state.cwd] ??= run('git', ['branch', '--show-current'], state.cwd));

/** The words that are not options, nor the value of one of [valued]. */
const plain = (args, valued = []) => args.filter((word, i) => !word.startsWith('-') && !valued.includes(args[i - 1]));

function checkGit(args, state) {
  state = { ...state }; // -C holds for this one command
  let settings = '';
  while (args[0]?.startsWith('-')) {
    if (args[0] === '-C') state.cwd = folder(args[1] ?? '.', state);
    if (args[0] === '-c') settings += ` ${args[1]}`;
    args = args.slice(['-C', '-c', '--git-dir', '--work-tree', '--namespace'].includes(args[0]) ? 2 : 1);
  }
  const [verb, ...rest] = args;
  if (verb === 'push') checkPush(rest, settings, state);
  else if (verb === 'checkout' || verb === 'switch') followSwitch(rest, state);
  else if (verb === 'merge' || verb === 'pull') {
    const own = branchOf(state);
    if (!PROTECTED.test(own)) return;
    const names = plain(rest, ['-m', '-F', '-s', '-X', '--strategy', '--strategy-option', '--into-name']);
    const others = verb === 'pull' ? names.slice(1).filter((name) => name !== own)
      : names.filter((name) => !['FETCH_HEAD', '@{u}', '@{upstream}'].includes(name) && !name.endsWith(`/${own}`));
    if (others.length) deny(`This would merge ${others.join(' ')} into ${own}.`);
  }
}

function followSwitch(args, state) {
  if (args.includes('--')) return;
  const [name] = plain(args);
  const exists = (ref) => run('git', ['rev-parse', '--verify', '--quiet', ref], state.cwd);
  if (args.includes('-')) state.branches[state.cwd] = '';
  else if (name && (args.some((word) => /^(-[bBcC]|--create|--orphan)$/.test(word)) || PROTECTED.test(name)
    || exists(`refs/heads/${name}`) || exists(`refs/remotes/origin/${name}`))) state.branches[state.cwd] = name;
}

function checkPush(args, settings, state) {
  if (args.includes('--no-verify') || /hookspath/i.test(settings)) deny('This push would skip the check in .githooks/pre-push.');
  if (args.some((word) => ['--all', '--branches', '--mirror'].includes(word))) {
    deny('This pushes every branch, main included. Name the branches to push.');
  }
  const refs = plain(args, ['-o', '--push-option', '--receive-pack', '--exec']);
  if (!args.some((word) => word.startsWith('--repo='))) refs.shift(); // where to
  if (!refs.length) {
    if (args.includes('--tags')) return;
    const own = branchOf(state);
    if (!own) deny('It is not clear which branch this pushes. Write its name, as in: git push origin dev.');
    if (PROTECTED.test(own)) deny(`This would push to ${own}.`);
    const target = run('git', ['rev-parse', '--symbolic-full-name', `${own}@{push}`], state.cwd).replace(/^refs\/remotes\/[^/]+\//, '');
    if (PROTECTED.test(target)) deny(`This would push to ${target}.`);
    if (run('git', ['config', 'push.default'], state.cwd) === 'matching') deny('This pushes every branch. Name the branches to push.');
    return;
  }
  for (const ref of refs) {
    let target = ref.replace(/^\+/, '');
    if (target.includes(':')) target = target.slice(target.lastIndexOf(':') + 1);
    if (target === 'HEAD' || target === '@') target = branchOf(state);
    if (!target || /[$*`]/.test(target)) {
      deny('It is not clear which branch this pushes to. Write its name, as in: git push origin dev.');
    }
    if (PROTECTED.test(target)) deny(`This would push to ${target}.`);
  }
}

function checkGh(args, state) {
  const [group, verb, ...rest] = args;
  if (group === 'pr' && verb === 'merge') {
    const at = rest.findIndex((word) => ['-R', '--repo'].includes(word));
    const repo = at >= 0 ? rest[at + 1] : rest.find((word) => word.startsWith('--repo='))?.slice(7);
    const [which] = plain(rest, ['-t', '--subject', '-b', '--body', '-F', '--body-file', '-R', '--repo', '-A', '--author-email', '--match-head-commit']);
    checkBase(state.lookup(repo, which, state.cwd));
  } else if (group === 'api') checkApi([verb, ...rest], state);
}

/** gh api, curl and the like: the calls of GitHub's API that change a branch. */
function checkApi(args, state) {
  const all = args.join(' ');
  if (/\bgraphql\b/.test(all)) {
    if (/\b(mergePullRequest|enablePullRequestAutoMerge|enqueuePullRequest|mergeBranch|createCommitOnBranch|updateRefs?|deleteRef)\b/.test(all)) {
      ask('This may change a protected branch on GitHub.');
    }
    return;
  }
  const path = args.map((word) => /(?:^|\/)repos\/([^/]+\/[^/]+)\/([^?]+)/.exec(word)).find(Boolean);
  if (!path) return;
  const at = args.findIndex((word) => /^(-X|--request|--method|-Method)$/i.test(word));
  const given = at >= 0 ? args[at + 1] : /(?:^|\s)(?:-X|--(?:request|method)=)(\w+)/.exec(all)?.[1];
  const sends = args.some((word) => /^(-f|-F|-d|--field|--raw-field|--input|--json|--data.*|-Body)(=|$)/i.test(word) || /^-[fFd]./.test(word));
  if ((given ?? (sends ? 'POST' : 'GET')).toUpperCase() === 'GET') return;
  const [, repo, rest] = path;
  const value = (name) => new RegExp(`\\b${name}["']?\\s*[=:]\\s*["']?([^\\s"',}]+)`).exec(all)?.[1];
  let match;
  if ((match = /^pulls\/([^/]+)\/(merge|ccr\/auto_merge)$/.exec(rest))) checkBase(state.lookup(repo, match[1], state.cwd));
  else if (rest === 'merges') checkBase(value('base'));
  else if ((match = /^git\/refs\/(.+)$/.exec(rest)) && PROTECTED.test(match[1])) deny(`This would change ${match[1]} on GitHub.`);
  else if (/^contents\//.test(rest)) checkBase(value('branch'), 'This would commit to');
}

/** The branch that a pull request goes into, asked of GitHub: '' when that cannot be known. */
function baseOnGitHub(repo, which, cwd) {
  const known = repo && !/[{$:]/.test(repo) ? repo : '';
  if (/^\d+$/.test(which ?? '')) {
    const base = run('gh', ['api', `repos/${known || '{owner}/{repo}'}/pulls/${which}`, '--jq', '.base.ref'], cwd);
    if (base) return base;
  }
  return run('gh', ['pr', 'view', ...(which ? [which] : []), ...(known ? ['-R', known] : []), '--json', 'baseRefName', '--jq', '.baseRefName'], cwd);
}

function checkBase(base, doing = 'This would merge into') {
  if (!base || /[$]/.test(base)) ask(`${doing} a branch that could be main.`);
  if (PROTECTED.test(base)) deny(`${doing} ${base}.`);
}

/** GitHub's own tools for Claude (MCP): the same steps under other names. */
function checkTool(name, input, state) {
  const verb = name.split('__').at(-1);
  const number = input.pullNumber ?? input.pull_number;
  if (/merge/.test(verb) && number) checkBase(state.lookup(input.owner && `${input.owner}/${input.repo}`, String(number), state.cwd));
  else if (input.owner && input.repo) checkBase(input.branch ?? input.ref, 'This would change');
}

/** null when the command may go on, or { decision, reason }. */
export function check({ tool_name: tool, tool_input: input = {}, cwd = process.cwd() }, lookup = baseOnGitHub) {
  const state = { cwd, lookup, branches: {}, vars: {}, powershell: tool === 'PowerShell' };
  try {
    if (tool?.startsWith('mcp__')) checkTool(tool, input, state);
    else checkText(String(input.command ?? ''), state);
    return null;
  } catch (stop) {
    if (stop instanceof Verdict) return { decision: stop.decision, reason: stop.message };
    throw stop;
  }
}

if (/protect-main\.mjs$/.test(process.argv[1] ?? '')) {
  const verdict = check(JSON.parse(readFileSync(0, 'utf8')));
  if (verdict) {
    console.log(JSON.stringify({
      hookSpecificOutput: { hookEventName: 'PreToolUse', permissionDecision: verdict.decision, permissionDecisionReason: verdict.reason },
    }));
  }
}
