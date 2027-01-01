#!/usr/bin/env node
// Measures Recite & review on real recitation, with the real model:
//
//   cd web-app/tools/recite-engine
//   npm ci --ignore-scripts
//   node bench.mjs               # both models, four reciters; prints the tables
//   node bench.mjs --tune        # also searches the judge's thresholds, on the tuning ayahs only
//   node bench.mjs --live        # the same clips as the app hears them, piece by piece: what it does
//   node bench.mjs --runs        # ayah after ayah with hardly a breath between, as in a revision
//   node bench.mjs --export DIR  # the reported clips as sound, with this computer's marks (`lite`), for
//                                # the Android app's bench (android-app-quran-player/tools/recite-bench)
//
//   --tiers lite,full   --reciters MAHER_AL_MUAIQLY,AL_HUSARY,…   --ayahs 36   --jobs 4
//
// It downloads the reciters' public audio from everyayah.com and the models from Tilawa's GitHub release into
// .cache/ (ignored by git; never commit either). What the model heard is kept there too, so a change
// to the judge is measured again in seconds. Delete .cache/heard to listen afresh.
//
// How the clips are made. Each ayah's recording is played to the model once. The model's own times
// for the sounds it heard, lined up with the ayah, say where each word begins and ends, and the clip
// is cut at the quietest moment in between. (The app's word_timings_*.json are not used: they
// describe highlighting, and some start well before the voice.) From the pieces it makes the KINDS
// below. Ayahs in which the reciter repeats a phrase are left out, and counted.
//
// Tuning and scoring are kept apart: every other ayah is for choosing TUNING in
// core/reciteJudge.js, and the results are read off the rest. Words planted as mistakes come from
// other ayahs of the same half.
//
// What it cannot show: how the model hears learners, children or a poor microphone. These are
// professional reciters in quiet rooms, and Tilawa's training data includes everyayah.com
// recordings, so expect worse in use.

import { spawn } from 'node:child_process';
import { existsSync, mkdirSync, readFileSync, renameSync, writeFileSync } from 'node:fs';
import { availableParallelism } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { parseArgs } from 'node:util';
import { TUNING, WordResult, check, judge, saidBefore, whatNow, wordsOf } from '../../static/js/core/reciteJudge.js';
import { ENGINE_VERSION, MODELS, UNAVAILABLE } from '../../static/js/core/reciteEngine.js';
import { RECITERS, REMOTE } from '../../static/js/core/reciters.js';

const HERE = dirname(fileURLToPath(import.meta.url));
const CACHE = join(HERE, '.cache');
const RECIPE = 1; // raise when the clips change, so that old results are not reused
const FRAME_MS = 40;
const ENGINE = { cacheDir: join(CACHE, 'models'), telemetry: false, wordVerifier: false, recordEvidence: true, threads: 1 };

const { values: args } = parseArgs({
  options: {
    tiers: { type: 'string', default: 'full,lite' },
    reciters: { type: 'string', default: 'MAHER_AL_MUAIQLY,AL_HUSARY,AL_MINSHAWI,AL_AFASY' },
    ayahs: { type: 'string', default: '36' },
    jobs: { type: 'string', default: String(Math.max(1, availableParallelism())) },
    tune: { type: 'boolean', default: false },
    live: { type: 'boolean', default: false },
    runs: { type: 'boolean', default: false },
    export: { type: 'string' },
    run: { type: 'string' },
    listen: { type: 'string' }, // internal: "tier reciter part parts"
  },
});

/** planted: the word at `k` really is wrong. Otherwise nothing is, and any "mistake" is false. */
const KINDS = {
  clean: { label: 'Clean ayah' },
  swapped: { label: 'Swapped word', planted: true },
  missing: { label: 'Missing word', planted: true },
  wrongLast: { label: 'Wrong last word', planted: true },
  stopped: { label: 'Stopped early, between words' },
  stoppedInside: { label: 'Stopped early, inside a word' },
  repeat: { label: 'Phrase repeated' },
  restart: { label: 'Restarted from the beginning' },
  corrected: { label: 'Wrong word, then corrected' },
  istiadhah: { label: "Isti'adhah first" },
  basmalah: { label: 'Basmalah first' },
  resumed: { label: 'Resumed from a word' },
};

// -- which ayahs ------------------------------------------------------------------------------

const reference = JSON.parse(readFileSync(join(HERE, '../../static/js/lib/recite/ref-v3.json'), 'utf8'));
const REF = new Map(reference.ayahs.map((a) => [`${a.s}:${a.a}`, a]));

/** Known repeats of a phrase in these recordings, besides those found by listening. */
const REPEATS = { MAHER_AL_MUAIQLY: ['2:8', '3:26', '3:31', '3:55', '3:102'] };

function random(seed) {
  let x = seed >>> 0;
  return () => {
    x = (x + 0x6d2b79f5) >>> 0;
    let t = Math.imul(x ^ (x >>> 15), 1 | x);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

/** 6 to 14 words, from all over the Qur'an; the same for every reciter and model. */
function pickAyahs(count) {
  const rnd = random(20261222);
  const pool = reference.ayahs.filter((a) => a.w.length >= 6 && a.w.length <= 14 && a.a > 1 && !UNAVAILABLE.includes(`${a.s}:${a.a}`));
  const picked = [];
  while (picked.length < count) picked.push(...pool.splice(Math.floor(rnd() * pool.length), 1));
  return picked.map((a, i) => ({ ref: `${a.s}:${a.a}`, half: i % 2 ? 'report' : 'tune' }));
}

// -- sound ------------------------------------------------------------------------------------

const RATE = 16000;
const ms = (n) => Math.round((n / 1000) * RATE);
const silence = (n) => new Float32Array(ms(n));

function join16(parts) {
  const out = new Float32Array(parts.reduce((n, p) => n + p.length, 0));
  let at = 0;
  for (const p of parts) { out.set(p, at); at += p.length; }
  return out;
}

/** A piece with 8 ms fades, so that a cut does not click. */
function piece(pcm, from, to) {
  const out = pcm.slice(ms(Math.max(0, from)), ms(to));
  const fade = Math.min(ms(8), out.length >> 1);
  for (let i = 0; i < fade; i++) { out[i] *= i / fade; out[out.length - 1 - i] *= i / fade; }
  return out;
}

/** The quietest 10 ms between two times. */
function quietest(pcm, from, to) {
  let best = (from + to) / 2;
  let low = Infinity;
  for (let t = from; t + 10 <= to; t += 5) {
    let sum = 0;
    for (let i = ms(t); i < ms(t + 10); i++) sum += pcm[i] ** 2;
    if (sum < low) { low = sum; best = t + 5; }
  }
  return best;
}

async function download(url, path) {
  if (existsSync(path)) return;
  mkdirSync(dirname(path), { recursive: true });
  for (let attempt = 1; ; attempt++) {
    try {
      const res = await fetch(url);
      if (!res.ok) throw new Error(`${res.status} ${url}`);
      writeFileSync(`${path}.${process.pid}`, Buffer.from(await res.arrayBuffer()));
      renameSync(`${path}.${process.pid}`, path);
      return;
    } catch (err) {
      if (attempt === 4) throw err;
      await new Promise((r) => setTimeout(r, 1000 * 2 ** attempt));
    }
  }
}

const pad3 = (n) => String(n).padStart(3, '0');
const file = (ref) => `${ref.split(':').map(pad3).join('')}.mp3`;
const audioPath = (folder, name) => join(CACHE, 'audio', folder, name);

/** MP3 to 16 kHz mono: averaged over each output sample's span, enough of a filter for speech. */
async function decode(path) {
  const { MPEGDecoder } = await import('mpg123-decoder');
  const decoder = new MPEGDecoder();
  await decoder.ready;
  const { channelData, samplesDecoded, sampleRate } = decoder.decode(readFileSync(path));
  decoder.free();
  const mono = new Float32Array(samplesDecoded);
  for (const channel of channelData) for (let i = 0; i < samplesDecoded; i++) mono[i] += channel[i] / channelData.length;
  const step = sampleRate / RATE;
  const out = new Float32Array(Math.floor(samplesDecoded / step));
  for (let i = 0; i < out.length; i++) {
    const a = Math.floor(i * step);
    const b = Math.max(a + 1, Math.floor((i + 1) * step));
    let sum = 0;
    for (let k = a; k < b; k++) sum += mono[k];
    out[i] = sum / (b - a);
  }
  return out;
}

// -- listening --------------------------------------------------------------------------------

/** Where each word begins and ends (ms), by lining the heard sounds up with the expected; or null. */
function wordTimes(heard, words) {
  const h = heard.filter((x) => x.p !== '|');
  const target = words.flatMap((w, k) => [...w.p].map((c) => [c, k]));
  const n = h.length;
  const m = target.length;
  const D = Array.from({ length: n + 1 }, (_, i) => Array.from({ length: m + 1 }, (_, j) => (i && j ? 0 : i + j)));
  for (let i = 1; i <= n; i++) for (let j = 1; j <= m; j++) D[i][j] = Math.min(D[i - 1][j - 1] + (h[i - 1].p !== target[j - 1][0]), D[i - 1][j] + 1, D[i][j - 1] + 1);
  const hits = words.map(() => []);
  for (let i = n, j = m; i && j;) {
    const same = h[i - 1].p === target[j - 1][0];
    if (D[i][j] === D[i - 1][j - 1] + !same) { i--; j--; if (same) hits[target[j][1]].unshift(h[i]); } else if (D[i][j] === D[i - 1][j] + 1) i--;
    else j--;
  }
  if (hits.some((x, k) => x.length < words[k].p.length * 0.6)) return null;
  return hits.map((x) => ({ from: x[0].start * FRAME_MS, to: (x.at(-1).end + 1) * FRAME_MS }));
}

/** Much more was heard than the ayah holds: the reciter went back over a phrase. */
const repeats = (heard, words) => heard.filter((x) => x.p !== '|').length > words.reduce((n, w) => n + w.p.length, 0) * 1.12 + 2;

function editDistance(a, b) {
  let row = Array.from({ length: b.length + 1 }, (_, j) => j);
  for (let i = 1; i <= a.length; i++) {
    const next = [i];
    for (let j = 1; j <= b.length; j++) next[j] = Math.min(row[j - 1] + (a[i - 1] !== b[j - 1]), row[j] + 1, next[j - 1] + 1);
    row = next;
  }
  return row[b.length];
}
/** Different enough that saying one for the other is plainly a mistake. */
const unlike = (a, b) => editDistance([...a], [...b]) / Math.max(a.length, b.length) >= 0.6;

/** Some clips are kept as sound too, for browser.mjs to play into Chromium's microphone. */
const SAMPLES = join(CACHE, 'samples');

function saveSample(name, pcm) {
  const buf = Buffer.alloc(44 + pcm.length * 2);
  buf.write('RIFF', 0); buf.writeUInt32LE(36 + pcm.length * 2, 4); buf.write('WAVEfmt ', 8);
  buf.writeUInt32LE(16, 16); buf.writeUInt16LE(1, 20); buf.writeUInt16LE(1, 22);
  buf.writeUInt32LE(RATE, 24); buf.writeUInt32LE(RATE * 2, 28); buf.writeUInt16LE(2, 32); buf.writeUInt16LE(16, 34);
  buf.write('data', 36); buf.writeUInt32LE(pcm.length * 2, 40);
  pcm.forEach((x, i) => buf.writeInt16LE(Math.round(Math.max(-1, Math.min(1, x)) * 32767), 44 + i * 2));
  mkdirSync(SAMPLES, { recursive: true });
  writeFileSync(join(SAMPLES, `${name}.wav`), buf);
}

/** One process: one model, one reciter, one part of the ayahs. */
async function listen(tier, reciter, part, parts) {
  const { folder } = RECITERS.find((r) => r.key === reciter);
  const tilawa = args.export ? null : await (await import('@tilawa/core/node')).createTilawa({ ...ENGINE, tier });

  async function hear(pcm, ref) {
    if (args.export) return { pcm }; // only the sound is wanted
    const [surah, ayah] = ref.split(':').map(Number);
    const session = tilawa.startMemorization({ surah, fromAyah: ayah, toAyah: ayah });
    const padded = join16([silence(300), pcm, silence(1000)]);
    // In the microphone's blocks, as the app sends them.
    for (let i = 0; i < padded.length; i += 1365) await session.pushAudio(padded.slice(i, i + 1365), RATE);
    await session.end();
    const heard = session.evidence().flatMap((e) => e.phonemes).map(({ p, start, end, conf }) => ({ p, start, end, conf: Math.round(conf * 1000) / 1000 }));
    const own = [...new Set(session.mistakes().filter((e) => e.location?.surah === surah && e.location.ayah === ayah).map((e) => e.location.word - 1))];
    session.dispose();
    return { heard, own };
  }

  // The whole list, so that both halves draw their planted words from their own ayahs.
  const all = pickAyahs(Number(args.ayahs));
  const ready = new Map();
  const cleanPath = join(CACHE, 'heard', tier, folder, 'clean.json');
  const clean = existsSync(cleanPath) ? JSON.parse(readFileSync(cleanPath, 'utf8')) : null;
  const mine = all.filter((_, i) => i % parts === part);
  if (!clean) {
    const out = {};
    for (const { ref } of mine) out[ref] = await hear(await decode(audioPath(folder, file(ref))), ref);
    return out;
  }
  for (const { ref, half } of all) {
    const words = wordsOf(REF.get(ref));
    const { heard } = clean[ref];
    if (REPEATS[reciter]?.includes(ref) || repeats(heard, words)) continue;
    const times = wordTimes(heard, words)?.map((t) => ({ from: t.from - 300, to: t.to - 300 })); // the silence hear() adds
    if (!times) continue;
    const pcm = await decode(audioPath(folder, file(ref)));
    // cuts[k]: where word k begins; cuts[count]: the end of the recording.
    const cuts = [0, ...times.slice(1).map((t, i) => quietest(pcm, times[i].to - 20, Math.max(times[i].to + 20, t.from + 20))), (pcm.length / RATE) * 1000];
    ready.set(ref, { half, words, pcm, cuts, times });
  }

  const audhu = await decode(audioPath('.', 'audhubillah.mp3'));
  const basmalah = await decode(audioPath(folder, '001001.mp3'));
  const clips = [];
  const sample = reciter === 'MAHER_AL_MUAIQLY' && [...ready].find(([, x]) => x.half === 'report')?.[0];
  for (const { ref, half } of mine) {
    const skipped = REPEATS[reciter]?.includes(ref) || repeats(clean[ref].heard, wordsOf(REF.get(ref)));
    if (!skipped) clips.push({ kind: 'clean', ref, half, ...clean[ref] });
    const a = ready.get(ref);
    if (!a) { clips.push({ kind: skipped ? 'leftOutRepeat' : 'leftOutUnclear', ref, half }); continue; }
    const { words, pcm, cuts } = a;
    const count = words.length;
    const rnd = random(REF.get(ref).s * 1000 + REF.get(ref).a);
    const between = (lo, hi) => lo + Math.floor(rnd() * (hi - lo + 1));
    const cut = (x, from, to) => piece(x.pcm, x.cuts[from], x.cuts[to]);
    /** A word of another ayah in this half, unlike the one it takes the place of. */
    const donor = (k, last) => {
      const from = [...ready.values()].filter((x) => x !== a && x.half === half).flatMap((x) => x.words.map((w, i) => ({ x, i, p: w.p, last: i === x.words.length - 1 })))
        .filter((d) => d.last === last && d.p.length >= 4 && d.p.length <= 12 && unlike(d.p, words[k].p));
      return from[Math.floor(rnd() * from.length)];
    };
    // An inner word of at least three sounds.
    const inner = Array.from({ length: count - 2 }, (_, i) => i + 1).filter((i) => words[i].p.length >= 3);
    const k = inner[Math.floor(rnd() * inner.length)];
    const add = async (kind, parts16, more = {}) => {
      const sound = join16(parts16);
      if (sample === ref) saveSample([kind, ref.replace(':', '-'), more.k ?? ''].join('_'), sound);
      clips.push({ kind, ref, half, ...more, ...(await hear(sound, ref)) });
    };
    if (sample === ref) saveSample(`clean_${ref.replace(':', '-')}_`, pcm);

    const other = donor(k, false);
    await add('swapped', [cut(a, 0, k), cut(other.x, other.i, other.i + 1), cut(a, k + 1, count)], { k });
    await add('missing', [cut(a, 0, k), cut(a, k + 1, count)], { k });
    const wrong = donor(count - 1, true);
    await add('wrongLast', [cut(a, 0, count - 1), cut(wrong.x, wrong.i, wrong.i + 1)], { k: count - 1 });
    await add('stopped', [cut(a, 0, count - between(1, 2))]);
    const at = between(2, count - 1);
    await add('stoppedInside', [piece(pcm, 0, (a.times[at].from + a.times[at].to) / 2)]);
    const to = between(3, count);
    await add('repeat', [cut(a, 0, to), silence(300), cut(a, Math.max(0, to - between(2, 3)), count)]);
    await add('restart', [cut(a, 0, between(2, count - 2)), silence(500), cut(a, 0, count)]);
    const back = Math.max(0, k - between(0, 1));
    await add('corrected', [cut(a, 0, k), cut(other.x, other.i, other.i + 1), silence(400), cut(a, back, count)]);
    await add('istiadhah', [audhu, silence(400), cut(a, 0, count)]);
    await add('basmalah', [basmalah, silence(400), cut(a, 0, count)]);
    const from = between(2, count - 3);
    await add('resumed', [cut(a, from, count)], { from });
  }
  return clips;
}

// -- running it -------------------------------------------------------------------------------

/** Runs `jobs` (functions returning promises) `width` at a time. */
async function pool(jobs, width) {
  const out = [];
  let next = 0;
  await Promise.all(Array.from({ length: Math.min(width, jobs.length) }, async () => {
    while (next < jobs.length) { const i = next++; out[i] = await jobs[i](); }
  }));
  return out;
}

const child = (what) => new Promise((resolve, reject) => {
  const proc = spawn(process.execPath, [fileURLToPath(import.meta.url), '--ayahs', args.ayahs, ...what], { stdio: ['ignore', 'pipe', 'inherit'] });
  let text = '';
  proc.stdout.on('data', (d) => { text += d; });
  proc.on('close', (code) => (code ? reject(new Error(`listening failed: ${what.join(' ')}`)) : resolve(JSON.parse(text))));
});

async function hearEverything(tiers, reciters) {
  const refs = [...pickAyahs(Number(args.ayahs)).map((a) => a.ref), '1:1'];
  const files = [
    [`${REMOTE.everyayah}/audhubillah.mp3`, audioPath('.', 'audhubillah.mp3')],
    ...reciters.flatMap((r) => refs.map((ref) => [`${REMOTE.everyayah}/${r.folder}/${file(ref)}`, audioPath(r.folder, file(ref))])),
  ];
  console.error(`Audio: ${files.length} files`);
  await pool(files.map(([url, path]) => () => download(url, path)), 6);
  const { createTilawa } = await import('@tilawa/core/node');
  for (const tier of tiers) {
    console.error(`Model: ${tier}`);
    // From Tilawa's release: its own site only has its newest model. Kept where the engine looks for it.
    const [id, version] = MODELS[tier].path.split('/').slice(1, 3);
    await download(`https://github.com/yazinsai/tilawa/releases/download/models-v3/${id}-${version}.onnx`, join(ENGINE.cacheDir, `${id}@${version}`, 'model.onnx'));
    const tilawa = await createTilawa({ ...ENGINE, tier }); // downloads it once, before the processes share it
    await tilawa.dispose?.();
  }

  const width = Number(args.jobs);
  const stamp = JSON.stringify({ ENGINE_VERSION, RECIPE, ayahs: args.ayahs });
  const results = {};
  for (const step of ['clean', 'clips']) {
    const jobs = [];
    for (const tier of tiers) {
      for (const r of reciters) {
        const dir = join(CACHE, 'heard', tier, r.folder);
        const path = join(dir, `${step}.json`);
        const marker = join(dir, `${step}.stamp`);
        if (existsSync(path) && existsSync(marker) && readFileSync(marker, 'utf8') === stamp) continue;
        mkdirSync(dir, { recursive: true });
        if (step === 'clean' && existsSync(path)) renameSync(path, `${path}.old`);
        const parts = [];
        for (let part = 0; part < 3; part++) {
          jobs.push(async () => {
            parts[part] = await child(['--listen', `${tier} ${r.key} ${part} 3`]);
            console.error(`${step}: ${tier} ${r.displayName} ${part + 1}/3`);
            if (parts.filter(Boolean).length < 3) return;
            writeFileSync(path, JSON.stringify(step === 'clean' ? Object.assign({}, ...parts) : parts.flat()));
            writeFileSync(marker, stamp);
          });
        }
      }
    }
    await pool(jobs, width);
  }
  for (const tier of tiers) results[tier] = reciters.flatMap((r) => JSON.parse(readFileSync(join(CACHE, 'heard', tier, r.folder, 'clips.json'), 'utf8')).map((c) => ({ ...c, reciter: r.displayName })));
  return results;
}

// -- scoring ----------------------------------------------------------------------------------

const wordCache = new Map();
const wordsFor = (ref) => wordCache.get(ref) ?? wordCache.set(ref, wordsOf(REF.get(ref))).get(ref);
/** The sounds of the ayah that comes before, as the worker gives them to the judge. */
const preceding = (ref) => {
  const [surah, ayah] = ref.split(':').map(Number);
  return ayah > 1 ? wordsFor(`${surah}:${ayah - 1}`).map((w) => w.p).join('') : '';
};

/** What our judge says about one clip. */
function score(clip, tuning) {
  const words = wordsFor(clip.ref);
  const judged = judge(clip.heard, words, { from: clip.from ?? 0, preceding: preceding(clip.ref), tuning }).words;
  const mistakes = judged.flatMap((w, k) => (w?.result === WordResult.MISTAKE ? [k] : []));
  return {
    caught: mistakes.includes(clip.k),
    shownCorrect: judged[clip.k]?.result === WordResult.CORRECT,
    falseMistake: mistakes.some((k) => k !== clip.k),
    unsure: judged.filter((w, k) => w?.result === WordResult.NOT_SURE && k !== clip.k).length,
    judgedWords: judged.filter((w) => w && w.result !== WordResult.NOT_REACHED).length,
  };
}

/** … what the alignment it started from says … */
function scoreFirst(clip) {
  const from = clip.from ?? 0;
  const [wrong] = check(clip.heard.map((x) => x.p), wordsFor(clip.ref).slice(from).map((w) => w.p));
  const mistakes = wrong.map((b) => b - 1 + from);
  return { caught: mistakes.includes(clip.k), falseMistake: mistakes.some((k) => k !== clip.k) };
}

/** … and what Tilawa's own checker says. */
const scoreOwn = (clip) => ({ caught: clip.own.includes(clip.k), falseMistake: clip.own.some((k) => k !== clip.k) });

const of = (list, test) => `${list.filter(test).length}/${list.length}`;
// -- as it happens ----------------------------------------------------------------------------

/** What the app does first with a clip: the engine reports in steps, about half a second late. */
function live(clip) {
  const words = wordsFor(clip.ref);
  const end = clip.heard.filter((x) => x.p !== '|').at(-1).end;
  for (let now = 16; now <= end + 60; now += 8) {
    const heard = clip.heard.filter((x) => x.end <= now - 12);
    const last = heard.findLast((x) => x.p !== '|');
    if (!last) continue;
    const did = whatNow(judge(heard, words, { from: clip.from ?? 0, preceding: preceding(clip.ref) }), { heardAny: true, silenceMs: (now - last.end - 1) * 40, elapsedMs: now * 40 });
    if (did) return did;
  }
  return { type: 'waits' };
}

function liveReport(clips) {
  const rows = [['Clip', 'Played the planted word', 'Played another word', 'Went on to the next ayah', 'Kept waiting']];
  for (const [kind, { label, planted }] of Object.entries(KINDS)) {
    const mine = clips.filter((c) => c.kind === kind).map((c) => ({ ...live(c), k: c.k }));
    const count = (test) => `${mine.filter(test).length}/${mine.length}`;
    rows.push([label, planted ? count((d) => d.type === 'mistake' && d.word === d.k) : '', count((d) => d.type === 'mistake' && d.word !== d.k), count((d) => d.type === 'next'), count((d) => d.type === 'waits')]);
  }
  return table(rows);
}

/** Whole passages, [surah, first, last], the silence between their ayahs in ms, and how often they are recited over. */
const RUNS = [[74, 1, 25, 100], [83, 1, 20, 100], [19, 1, 12, 700], [89, 1, 20, 0], [112, 1, 4, 100, 8], [83, 1, 1, 100, 15], [67, 1, 2, 700, 6]];
const ayahsOf = ([, first, last, , times = 1]) => Array.from({ length: times }, () => Array.from({ length: last - first + 1 }, (_, i) => first + i)).flat();

/** The recordings joined up, with the silence at their ends cut away, and when each ayah ends. */
async function joined(reciter, passage) {
  const [surah, , , gap] = passage;
  const { folder } = RECITERS.find((r) => r.key === reciter);
  const parts = [silence(500)];
  const ends = [];
  for (const ayah of ayahsOf(passage)) {
    const path = audioPath(folder, file(`${surah}:${ayah}`));
    await download(`${REMOTE.everyayah}/${folder}/${file(`${surah}:${ayah}`)}`, path);
    const pcm = await decode(path);
    const floor = pcm.reduce((m, x) => Math.max(m, Math.abs(x)), 0) * 0.03;
    parts.push(pcm.slice(Math.max(0, pcm.findIndex((x) => Math.abs(x) > floor) - 400), pcm.findLastIndex((x) => Math.abs(x) > floor) + 400));
    ends.push((parts.reduce((n, p) => n + p.length, 0) / RATE) * 1000);
    parts.push(silence(gap));
  }
  return { audio: join16([...parts, silence(3000)]), ends };
}

/** Such a passage, through the worker's own steps. */
async function run(tier, reciter, passage) {
  const [surah, first, last] = passage;
  const { createTilawa } = await import('@tilawa/core/node');
  const { audio, ends } = await joined(reciter, passage);
  const session = (await createTilawa({ ...ENGINE, tier })).startMemorization({ surah, fromAyah: first, toAyah: Math.min(last, first + 9) });
  const ayahs = ayahsOf(passage);
  const out = { ayahs: ayahs.length, done: 0, unsure: 0, late: [], stopped: null };
  let ayah = ayahs[0];
  let since = -1;
  let previous = '';
  for (let i = 0; i < audio.length && out.done < ayahs.length; i += 1365) {
    await session.pushAudio(audio.slice(i, i + 1365), RATE);
    const heard = session.evidence().flatMap((e) => e.phonemes).filter((x) => x.start > since);
    const final = heard.findLast((x) => x.p !== '|');
    if (!final) continue;
    const words = wordsFor(`${surah}:${ayah}`);
    const judged = judge(heard, words, { previous, preceding: preceding(`${surah}:${ayah}`), gap: heard.find((x) => x.p !== '|').start - since });
    const did = whatNow(judged, { heardAny: true, silenceMs: session.now() - (final.end + 1) * 40, elapsedMs: session.now() - (since + 1) * 40 });
    if (!did) continue;
    if (did.type !== 'next') { out.stopped = `${surah}:${ayah} ${did.type}${did.word === undefined ? '' : ` at word ${did.word + 1}`}`; break; }
    out.done++;
    out.unsure += judged.words.filter((w) => w.result !== WordResult.CORRECT).length;
    out.late.push(session.now() - ends[out.done - 1]);
    since = judged.endFrame;
    previous = saidBefore(words, ayahs[out.done] === ayah);
    ayah = ayahs[out.done];
  }
  return out;
}

/** 16-bit samples with the silence hear() adds, as the Android bench plays them. */
function savePcm(path, pcm) {
  const buf = Buffer.alloc(pcm.length * 2);
  pcm.forEach((x, i) => buf.writeInt16LE(Math.round(Math.max(-1, Math.min(1, x)) * 32767), i * 2));
  writeFileSync(path, buf);
}

const LETTER = { [WordResult.CORRECT]: 'C', [WordResult.MISTAKE]: 'M', [WordResult.NOT_REACHED]: '.', [WordResult.NOT_SURE]: '?' };

/** Every reported clip as sound, and plan.json with what this computer says of each. */
async function exportClips(dir, reciters) {
  const heard = (await hearEverything(['lite'], reciters)).lite.filter((c) => c.half === 'report' && KINDS[c.kind]);
  mkdirSync(dir, { recursive: true });
  const clips = [];
  for (const { key, displayName, folder } of reciters) {
    const sounds = await listen('lite', key, 0, 1);
    for (const c of heard.filter((x) => x.reciter === displayName)) {
      const pcm = c.kind === 'clean' ? await decode(audioPath(folder, file(c.ref))) : sounds.find((x) => x.kind === c.kind && x.ref === c.ref).pcm;
      const name = `${c.kind}_${c.ref.replace(':', '-')}_${key}`;
      savePcm(join(dir, `${name}.pcm`), join16([silence(300), pcm, silence(1000)]));
      const [surah, ayah] = c.ref.split(':').map(Number);
      const marks = judge(c.heard, wordsFor(c.ref), { from: c.from ?? 0, preceding: preceding(c.ref) }).words.map((w) => (w ? LETTER[w.result] : '-')).join('');
      clips.push({ name, kind: c.kind, file: `${name}.pcm`, surah, ayah, from: c.from ?? 0, k: c.k, marks });
    }
  }
  const { audio } = await joined(reciters[0].key, RUNS[1]);
  savePcm(join(dir, 'run.pcm'), audio);
  const [surah, first, last] = RUNS[1];
  writeFileSync(join(dir, 'plan.json'), JSON.stringify({ engine: ENGINE_VERSION, clips, run: { name: `run_${surah}-${first}-${last}`, file: 'run.pcm', surah, ayah: first, lastAyah: last, from: 0, pace: 'live' } }));
  console.error(`${clips.length} clips and a run of ${last - first + 1} ayahs in ${dir}`);
}

const table = (rows) => rows.map((r, i) => `| ${r.join(' | ')} |${i ? '' : `\n|${r.map(() => '---|').join('')}`}`).join('\n');

function report(clips, tuning = TUNING) {
  const planted = [['Planted mistake', 'Exact word caught', 'Not caught, but not shown as correct', 'Shown as correct', 'Another word wrongly flagged', 'First alignment: caught', "Tilawa's checker: caught"]];
  const fine = [['Nothing wrong', 'Clips with a false "mistake"', 'Words "not sure"', 'First alignment: false', "Tilawa's checker: false"]];
  for (const [kind, { label, planted: isPlanted }] of Object.entries(KINDS)) {
    const list = clips.filter((c) => c.kind === kind).map((c) => ({ ours: score(c, tuning), first: scoreFirst(c), own: scoreOwn(c) }));
    if (!list.length) continue;
    if (isPlanted) {
      planted.push([label, of(list, (x) => x.ours.caught), of(list, (x) => !x.ours.caught && !x.ours.shownCorrect), of(list, (x) => x.ours.shownCorrect), of(list, (x) => x.ours.falseMistake), of(list, (x) => x.first.caught), of(list, (x) => x.own.caught)]);
    } else {
      const sum = (f) => list.reduce((n, x) => n + x.ours[f], 0);
      fine.push([label, of(list, (x) => x.ours.falseMistake), `${sum('unsure')}/${sum('judgedWords')}`, of(list, (x) => x.first.falseMistake), of(list, (x) => x.own.falseMistake)]);
    }
  }
  return `${table(planted)}\n\n${table(fine)}`;
}

// A word wrongly called a mistake costs a student's trust most; then a wrong word shown as
// correct; then a wrong word only doubted; then doubt about a right word.
function cost(clips, tuning) {
  let total = 0;
  for (const clip of clips) {
    const s = score(clip, tuning);
    total += (s.falseMistake ? 4 : 0) + s.unsure * 0.25;
    if (KINDS[clip.kind].planted) total += s.shownCorrect ? 3 : s.caught ? 0 : 1;
  }
  return total;
}

const GRID = {
  match: [0, 0.1, 0.2, 0.3, 0.4], bad: [0.45, 0.5, 0.55, 0.6], doubt: [0.2, 0.25, 0.3, 0.35, 0.4], stop: [0.5, 1, 1.5, 2, 3],
  skipOpen: [0.5, 1, 1.5, 2], skip: [0.4, 0.5, 0.6, 0.7, 0.8], lastDoubt: [0.15, 0.2, 0.25, 0.3], minConf: [0.3, 0.4, 0.5, 0.6, 0.7], trail: [8, 12, 16], tear: [0, 0.25, 0.5, 1], repeat: [0.3, 0.35, 0.4, 0.5],
};

/** One value at a time, twice over: coarse on purpose, so that it cannot chase single clips. */
function tune(clips) {
  let best = { ...TUNING };
  let low = cost(clips, best);
  console.log(`\nTuning on ${clips.length} clips. Cost now: ${low}`);
  for (let round = 0; round < 2; round++) {
    for (const [name, values] of Object.entries(GRID)) {
      for (const value of values) {
        const now = cost(clips, { ...best, [name]: value });
        if (now < low - 1) { low = now; best = { ...best, [name]: value }; console.log(`  ${name} = ${value}: ${now}`); }
      }
    }
  }
  const changed = Object.entries(best).filter(([k, v]) => TUNING[k] !== v);
  console.log(changed.length ? `Better on the tuning ayahs: ${JSON.stringify(Object.fromEntries(changed))}. Change TUNING in core/reciteJudge.js to use it.` : 'Nothing better found: TUNING stays.');
}

if (args.run) {
  const [tier, reciter, n] = args.run.split(' ');
  const result = await run(tier, reciter, RUNS[Number(n)]);
  process.stdout.write(JSON.stringify(result), () => process.exit(0));
} else if (args.runs) {
  const jobs = args.tiers.split(',').flatMap((tier) => args.reciters.split(',').flatMap((reciter) => RUNS.map((_, n) => ({ tier, reciter, n }))));
  const done = await pool(jobs.map(({ tier, reciter, n }) => () => child(['--run', `${tier} ${reciter} ${n}`])), Number(args.jobs));
  const rows = [['Model', 'Passage', 'Silence between ayahs', 'Ayahs gone through', 'Words "not sure"', 'On to the next, after the ayah ended (median, latest)', 'Stopped at']];
  for (const tier of args.tiers.split(',')) {
    RUNS.forEach(([surah, first, last, gap, times = 1], n) => {
      const mine = done.filter((_, i) => jobs[i].tier === tier && jobs[i].n === n);
      const sum = (key) => mine.reduce((t, d) => t + d[key], 0);
      const late = mine.flatMap((d) => d.late).sort((a, b) => a - b);
      rows.push([tier, `${surah}:${first}-${last}${times > 1 ? `, ${times} times` : ''}`, `${gap / 1000} s`, `${sum('done')}/${sum('ayahs')}`, sum('unsure'), `${(late[late.length >> 1] / 1000).toFixed(1)} s, ${(late.at(-1) / 1000).toFixed(1)} s`, mine.flatMap((d, i) => (d.stopped ? [`${d.stopped} (${args.reciters.split(',')[i]})`] : [])).join(', ') || '-']);
    });
  }
  console.log(table(rows));
} else if (args.listen) {
  const [tier, reciter, part, parts] = args.listen.split(' ');
  const result = await listen(tier, reciter, Number(part), Number(parts));
  process.stdout.write(JSON.stringify(result), () => process.exit(0));
} else if (args.export) {
  await exportClips(args.export, args.reciters.split(',').map((key) => RECITERS.find((r) => r.key === key)));
  process.exit(0);
} else {
  const tiers = args.tiers.split(',');
  const reciters = args.reciters.split(',').map((key) => RECITERS.find((r) => r.key === key) ?? (() => { throw new Error(`Unknown reciter ${key}`); })());
  const results = await hearEverything(tiers, reciters);
  const kept = (list, half) => list.filter((c) => c.half === half && KINDS[c.kind]);
  if (args.tune) tune(tiers.flatMap((tier) => kept(results[tier], 'tune')));
  for (const tier of tiers) {
    const all = results[tier];
    if (args.live) { console.log(`\n## ${tier} model, as it happens · reporting ayahs only\n\n${liveReport(kept(all, 'report'))}`); continue; }
    const left = (kind) => all.filter((c) => c.kind === kind).map((c) => `${c.reciter} ${c.ref}`);
    console.log(`\n## ${tier} model · ${reciters.length} reciters · reporting ayahs only\n\n${report(kept(all, 'report'))}`);
    console.log(`\nLeft out, a phrase is repeated: ${left('leftOutRepeat').join(', ') || 'none'}. Clean clip only, words not heard clearly enough to cut: ${left('leftOutUnclear').join(', ') || 'none'}.`);
    console.log(`\nBy reciter (reporting ayahs): ${reciters.map((r) => {
      const mine = kept(all, 'report').filter((c) => c.reciter === r.displayName);
      const planted = mine.filter((c) => KINDS[c.kind].planted);
      const fine = mine.filter((c) => !KINDS[c.kind].planted);
      return `${r.displayName} caught ${of(planted, (c) => score(c, TUNING).caught)}, false ${of(fine, (c) => score(c, TUNING).falseMistake)}`;
    }).join('; ')}.`);
  }
}
