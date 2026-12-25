#!/usr/bin/env node
// Does "Hear yourself" play the mistake? Plants a wrong word in real recitation, lets the app's own steps
// find it (the worker's, core/recording.js, saidAround), cuts the recording the button would play, and
// listens to that recording afresh to see whether the wrong word is in it.
//
//   cd web-app/tools/recite-engine
//   npm ci --ignore-scripts
//   node own-voice.mjs --tier lite --reciter MAHER_AL_MUAIQLY --cache SOME_TEMP_FOLDER [--ayahs 24]
//
// SOME_TEMP_FOLDER/models/<id>@<version>/model.onnx is the listening model, as bench.mjs keeps it (its
// .cache/ will do). The reciter's public audio is downloaded there: never commit it.
//
// What it plants, one word an ayah:
//   swapped    another word in its place, and the ayah goes on
//   last       another word in place of the last one
//   missing    the word left out
//   stuttered  another word, said twice, before the ayah goes on without the right one
//   putRight   after a swapped word was played, the student recites on from it, rightly this time

import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { parseArgs } from 'node:util';
import { MPEGDecoder } from 'mpg123-decoder';
import { createTilawa } from '@tilawa/core/node';
import { WordResult, judge, saidAround, whatNow, wordsOf } from '../../static/js/core/reciteJudge.js';
import { UNAVAILABLE } from '../../static/js/core/reciteEngine.js';
import { RECITERS, REMOTE } from '../../static/js/core/reciters.js';
import { Recording } from '../../static/js/core/recording.js';

const HERE = dirname(fileURLToPath(import.meta.url));
const { values: args } = parseArgs({
  options: { tier: { type: 'string', default: 'lite' }, reciter: { type: 'string', default: 'MAHER_AL_MUAIQLY' }, ayahs: { type: 'string', default: '24' }, cache: { type: 'string', default: join(HERE, '.cache') }, verbose: { type: 'boolean', default: false } },
});
const RATE = 16000;
const BLOCK = 1365;
const FRAME_MS = 40;
const MARGIN_MS = 250; // as in views/recite.js
const ms = (n) => Math.round((n / 1000) * RATE);
const silence = (n) => new Float32Array(ms(n));

const reference = JSON.parse(readFileSync(join(HERE, '../../static/js/lib/recite/ref-v3.json'), 'utf8'));
const REF = new Map(reference.ayahs.map((a) => [`${a.s}:${a.a}`, a]));
const soundsOf = (ref) => (REF.get(ref)?.p ?? '').replaceAll('|', '');

/** Spread over the Qur'an, 6 to 14 words each; always the same. */
function pickAyahs(count) {
  const pool = reference.ayahs.filter((a) => a.w.length >= 6 && a.w.length <= 14 && a.a > 1 && !UNAVAILABLE.includes(`${a.s}:${a.a}`));
  return Array.from({ length: count }, (_, i) => pool[Math.floor(((i + 0.5) / count) * pool.length)]).map((a) => `${a.s}:${a.a}`);
}

const joined = (parts) => {
  const out = new Float32Array(parts.reduce((n, p) => n + p.length, 0));
  let at = 0;
  for (const p of parts) { out.set(p, at); at += p.length; }
  return out;
};

const reciter = RECITERS.find((r) => r.key === args.reciter);

async function recitationOf(ref) {
  const name = `${ref.split(':').map((n) => n.padStart(3, '0')).join('')}.mp3`;
  const path = join(args.cache, 'audio', reciter.folder, name);
  if (!existsSync(path)) {
    const res = await fetch(`${REMOTE.everyayah}/${reciter.folder}/${name}`);
    if (!res.ok) throw new Error(`${res.status} ${name}`);
    mkdirSync(dirname(path), { recursive: true });
    writeFileSync(path, Buffer.from(await res.arrayBuffer()));
  }
  const decoder = new MPEGDecoder();
  await decoder.ready;
  const { channelData, samplesDecoded, sampleRate } = decoder.decode(readFileSync(path));
  decoder.free();
  const step = sampleRate / RATE;
  return Float32Array.from({ length: Math.floor(samplesDecoded / step) }, (_, i) => {
    let sum = 0;
    const a = Math.floor(i * step);
    const b = Math.max(a + 1, Math.floor((i + 1) * step));
    for (let k = a; k < b; k++) for (const c of channelData) sum += c[k] / channelData.length;
    return sum / (b - a);
  });
}

const tilawa = await createTilawa({ cacheDir: join(args.cache, 'models'), telemetry: false, wordVerifier: false, recordEvidence: true, threads: 1, tier: args.tier });

/** Every sound heard in it, from a session of its own. */
async function hear(pcm, ref) {
  const [surah, ayah] = ref.split(':').map(Number);
  const session = tilawa.startMemorization({ surah, fromAyah: ayah, toAyah: ayah });
  const all = joined([silence(300), pcm, silence(1000)]);
  for (let i = 0; i < all.length; i += BLOCK) await session.pushAudio(all.slice(i, i + BLOCK), RATE);
  await session.end();
  const heard = session.evidence().flatMap((e) => e.phonemes);
  session.dispose();
  return heard.filter((x) => x.p !== '|');
}

/** The app's turn: what it decides, and the recording at the word it found wrong. */
async function turn(pcm, ref, from = 0) {
  const [surah, ayah] = ref.split(':').map(Number);
  const words = wordsOf(REF.get(ref));
  const session = tilawa.startMemorization({ surah, fromAyah: ayah, toAyah: ayah });
  const recording = new Recording();
  const all = joined([pcm, silence(9000)]);
  try {
    for (let i = 0; i < all.length; i += BLOCK) {
      const block = all.slice(i, i + BLOCK);
      recording.push(block, RATE);
      await session.pushAudio(block, RATE);
      const heard = session.evidence().flatMap((e) => e.phonemes);
      const last = heard.findLast((x) => x.p !== '|');
      if (!last) continue;
      const judged = judge(heard, words, { from, preceding: soundsOf(`${surah}:${ayah - 1}`) });
      const now = whatNow(judged, { heardAny: true, silenceMs: session.now() - (last.end + 1) * FRAME_MS, elapsedMs: session.now(), underWay: from > 0 });
      if (!now) continue;
      const marked = now.type === 'mistake' && judged.words[now.word]?.result === WordResult.MISTAKE;
      if (!marked) return { ...now, type: now.type === 'mistake' ? 'unmarked' : now.type };
      const [a, b] = saidAround(judged, now.word);
      const range = [Math.max(0, a * FRAME_MS - MARGIN_MS), (b + 1) * FRAME_MS + MARGIN_MS];
      const wav = recording.wav(...range);
      return { ...now, reason: judged.words[now.word].reason, range, clip: wav && Float32Array.from(new Int16Array(wav.buffer, 44), (x) => x / 32768) };
    }
  } finally { session.dispose(); }
  return { type: 'waits' };
}

/** When each word was said, from the judge's own alignment of the whole ayah; null if any was in doubt. */
async function timesOf(pcm, ref) {
  const heard = await hear(pcm, ref);
  const { words, spans } = judge(heard, wordsOf(REF.get(ref)));
  if (words.some((w) => w.result !== WordResult.CORRECT) || heard.length > soundsOf(ref).length * 1.12 + 2) return null;
  return spans.map(([a, b]) => [a * FRAME_MS - 300, (b + 1) * FRAME_MS - 300]);
}

/** Share of `part` not found, in order, in the closest stretch of `whole`. */
function missingShare(part, whole) {
  let row = new Array(whole.length + 1).fill(0);
  for (let i = 1; i <= part.length; i++) {
    const next = [i];
    for (let j = 1; j <= whole.length; j++) next[j] = Math.min(row[j - 1] + (part[i - 1].toLowerCase() !== whole[j - 1].toLowerCase()), row[j] + 1, next[j - 1] + 1);
    row = next;
  }
  return Math.min(...row) / part.length;
}

const ready = [];
for (const ref of pickAyahs(Number(args.ayahs))) {
  const pcm = await recitationOf(ref);
  const times = await timesOf(pcm, ref);
  if (!times) continue;
  const cuts = [0, ...times.slice(1).map(([from], i) => (times[i][1] + from) / 2), (pcm.length / RATE) * 1000];
  ready.push({ ref, words: REF.get(ref).p.split('|'), part: (from, to) => pcm.slice(ms(cuts[from]), ms(cuts[to])) });
}

const tally = {};
const count = (kind, what) => { tally[kind] ??= {}; tally[kind][what] = (tally[kind][what] ?? 0) + 1; };
for (const [n, a] of ready.entries()) {
  const last = a.words.length - 1;
  const other = ready[(n + 1) % ready.length];
  const unlike = (k, from) => from.words.findIndex((w, i) => i > 0 && i < from.words.length - 1 && w.length >= 5 && missingShare([...w], [...a.words[k]]) >= 0.6);
  const k = 2 + (n % (last - 3));
  const plant = async (kind, at, before, wrong, rest) => {
    count(kind, 'planted');
    const pcm = joined([before, ...wrong, rest]);
    const start = (before.length / RATE) * 1000;
    const end = start + (joined(wrong).length / RATE) * 1000;
    const did = await turn(pcm, a.ref);
    if (did.type !== 'mistake' || did.word !== at.k) { count(kind, did.type === 'mistake' ? 'another word was called wrong' : 'not caught'); return null; }
    count(kind, 'caught');
    count(kind, `… as ${did.reason}`);
    if (!did.clip) { count(kind, 'no recording'); return did; }
    if (wrong.length) {
      const covers = Math.max(0, Math.min(end, did.range[1]) - Math.max(start, did.range[0])) / (end - start);
      const heard = (await hear(did.clip, a.ref)).map((x) => x.p);
      const isIn = missingShare([...at.said], heard) <= 0.4;
      count(kind, covers >= 0.9 ? 'the wrong word is in the recording (by time)' : 'CUT OFF (by time)');
      count(kind, isIn ? 'the wrong word is heard in it' : 'NOT heard in it');
      if (args.verbose && (covers < 0.9 || !isIn)) console.error(kind, a.ref, at, { covers, start, end, range: did.range, heard: heard.join('') });
    } else {
      const heard = (await hear(did.clip, a.ref)).map((x) => x.p);
      count(kind, missingShare([...a.words[at.k]], heard) > 0.4 ? 'the word is indeed not in the recording' : 'the word is in the recording');
      if (missingShare([...a.words[at.k - 1]], heard) <= 0.4) count(kind, 'only right words are in it');
    }
    count(kind, `seconds: ${Math.round((did.range[1] - did.range[0]) / 2000) * 2}`);
    return did;
  };
  const i = unlike(k, other);
  if (i > 0) {
    const wrong = other.part(i, i + 1);
    const did = await plant('swapped', { k, said: other.words[i] }, a.part(0, k), [wrong], a.part(k + 1, last + 1));
    await plant('stuttered', { k, said: other.words[i] }, a.part(0, k), [wrong, silence(700), wrong, silence(700)], a.part(k + 1, last + 1));
    if (did) {
      count('putRight', 'recited rightly');
      const second = await turn(joined([silence(500), a.part(k, last + 1)]), a.ref, k);
      if (second.type === 'mistake' && second.word === k) count('putRight', 'the same word FALSELY called wrong again');
      else if (second.type === 'mistake') count('putRight', 'another word FALSELY called wrong');
    }
  }
  const j = unlike(last, other);
  if (j > 0) await plant('last', { k: last, said: other.words[j] }, a.part(0, last), [other.part(j, j + 1)], silence(10));
  await plant('missing', { k }, a.part(0, k), [], a.part(k + 1, last + 1));
}
console.log(JSON.stringify({ tier: args.tier, reciter: args.reciter, ayahs: ready.length, tally }, null, 1));
process.exit(0);
