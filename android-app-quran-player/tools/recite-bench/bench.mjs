#!/usr/bin/env node
// Plays recorded recitation through the real Recite & review engine on a device, and compares its marks
// with the web benchmark's `lite` marks for the same clips. How to run it: README.md, beside this file.

import { execFileSync } from 'node:child_process';
import { existsSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { parseArgs } from 'node:util';

const HERE = dirname(fileURLToPath(import.meta.url));
const WEB = join(HERE, '../../../web-app/tools/recite-engine');
const MODEL = 'models/tilawa-v3-lite-c16-l256-int8/1/model.onnx';
const PKG = 'com.quran.learnedayahs.preview';
const DIR = `/sdcard/Android/data/${PKG}/files/bench`;

const { values: args } = parseArgs({
  options: {
    serial: { type: 'string' },
    adb: { type: 'string', default: 'adb' },
    reciters: { type: 'string', default: 'MAHER_AL_MUAIQLY' },
    ayahs: { type: 'string', default: '99' }, // the first so many of each reciter's reported ayahs
  },
});
if (!args.serial) throw new Error('Say which device: --serial <from `adb devices`>');
const adb = (...what) => execFileSync(args.adb, ['-s', args.serial, ...what], { encoding: 'utf8', maxBuffer: 1 << 26 });

const work = mkdtempSync(join(tmpdir(), 'recite-bench-'));
try {
  execFileSync(process.execPath, [join(WEB, 'bench.mjs'), '--export', work, '--reciters', args.reciters], { stdio: 'inherit' });
  const plan = JSON.parse(readFileSync(join(work, 'plan.json'), 'utf8'));
  const refs = {};
  const clips = plan.clips.filter((c) => {
    const reciter = c.name.split('_').slice(2).join('_');
    const mine = (refs[reciter] ??= new Set());
    if (mine.size < Number(args.ayahs)) mine.add(`${c.surah}:${c.ayah}`);
    return mine.has(`${c.surah}:${c.ayah}`);
  });
  writeFileSync(join(work, 'plan.json'), JSON.stringify({ clips: [...clips, plan.run] }));

  adb('shell', 'am', 'force-stop', PKG);
  adb('shell', 'rm', '-rf', DIR);
  adb('shell', 'mkdir', '-p', `${DIR}/models/${dirname(MODEL)}`);
  const model = join(WEB, '.cache/models/tilawa-v3-lite-c16-l256-int8@1/model.onnx');
  if (!existsSync(model)) throw new Error(`No model at ${model}`);
  adb('push', model, `${DIR}/models/${MODEL}`);
  adb('push', ...['plan.json', ...clips.map((c) => c.file), plan.run.file].map((f) => join(work, f)), DIR);
  adb('shell', 'am', 'start', '-n', `${PKG}/com.quran.learnedplayer.recite.ReciteBenchActivity`, '--es', 'plan', 'plan.json');

  let lines = [];
  for (let quiet = 0; ;) {
    await new Promise((r) => setTimeout(r, 5000));
    let text = '';
    try { text = adb('shell', 'cat', `${DIR}/results.jsonl`); } catch { /* not written yet */ }
    const now = text.split('\n').filter((l) => l.trim().endsWith('}')).map((l) => JSON.parse(l));
    quiet = now.length > lines.length ? 0 : quiet + 1;
    lines = now;
    process.stderr.write(`\r${lines.filter((l) => l.event === 'clip').length}/${clips.length + 1}`);
    if (lines.some((l) => l.event === 'finished' || l.event === 'error')) break;
    if (lines.some((l) => l.event === 'webview' && l.missing !== 'nothing')) break;
    if (quiet > 40) throw new Error('Nothing new for 200 s. Is the screen on and the app in front?');
  }
  process.stderr.write('\n');
  report(clips, lines);
} finally {
  try { adb('shell', 'am', 'force-stop', PKG); adb('shell', 'rm', '-rf', DIR); } catch { /* the device has gone */ }
  rmSync(work, { recursive: true, force: true });
}

function report(clips, lines) {
  const webview = lines.find((l) => l.event === 'webview');
  const loaded = lines.find((l) => l.event === 'loaded');
  const error = lines.find((l) => l.event === 'error');
  console.log(`WebView ${webview?.version}, missing: ${webview?.missing}. Engine ready in ${((loaded?.totalMs ?? NaN) / 1000).toFixed(1)} s.${error ? ` ERROR: ${error.message}` : ''}\n`);
  const got = new Map(lines.filter((l) => l.event === 'clip').map((l) => [l.name, l]));
  const kinds = [...new Set(clips.map((c) => c.kind))];
  const rows = [['Clip', 'Played', 'Same marks as the web', 'Planted mistake caught', 'False mistakes']];
  const other = [];
  for (const kind of kinds) {
    const mine = clips.filter((c) => c.kind === kind && got.has(c.name));
    const marks = (c) => got.get(c.name).marks;
    const same = mine.filter((c) => marks(c) === c.marks);
    other.push(...mine.filter((c) => marks(c) !== c.marks).map((c) => `${c.name}: web ${c.marks}, device ${marks(c)}`));
    const planted = mine[0]?.k !== undefined;
    rows.push([kind, `${mine.length}/${clips.filter((c) => c.kind === kind).length}`, `${same.length}/${mine.length}`, planted ? `${mine.filter((c) => marks(c)[c.k] === 'M').length}/${mine.length}` : '', `${mine.filter((c) => [...marks(c)].some((m, i) => m === 'M' && i !== c.k)).length}/${mine.length}`]);
  }
  console.log(rows.map((r, i) => `| ${r.join(' | ')} |${i ? '' : `\n|${r.map(() => '---|').join('')}`}`).join('\n'));
  if (other.length) console.log(`\nDifferent:\n${other.map((x) => `- ${x}`).join('\n')}`);
  const fast = [...got.values()].filter((l) => l.pace === 'fast');
  const sum = (key) => fast.reduce((n, l) => n + l[key], 0);
  console.log(`\nSpeed: ${(sum('audioMs') / sum('wallMs')).toFixed(2)} times real time over ${(sum('audioMs') / 1000).toFixed(0)} s of sound.`);
  const run = [...got.values()].find((l) => l.pace === 'live');
  if (run) console.log(`At the pace of speech, ${run.name}: went on ${run.moves.length} times, ${run.stoppedAt ? `stopped at ${run.stoppedAt}` : 'never stopped'}; behind the voice by ${run.lateP50} ms (median), ${run.lateP95} ms (95%), ${run.lateMax} ms (most).`);
}
