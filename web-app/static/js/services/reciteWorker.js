// Recite & review (beta), off the page's thread: runs the engine (lib/recite) on the microphone's
// samples and the judge (core/reciteJudge.js) on what it heard, so the page stays responsive.
//
// In:  load {tier, base} · start {id, surah, ayah, from} · audio {id, samples, rate} · stop {id} · drop {id}
// Out: progress {loaded, total} · ready · failed {code} · update {id, …} · done {id, judged} · error {id}
//
// Nothing here sends audio anywhere. The engine's own usage counts are switched off (telemetry).

import { cacheStorage, createTilawa } from '../lib/recite/tilawa.js';
import { confirmed, judge, wordsOf } from '../core/reciteJudge.js';
import { MODEL_CACHE } from '../core/reciteEngine.js';

const asset = (name) => new URL(`../lib/recite/${name}`, import.meta.url).href;
const FRAME_MS = 40;

let tilawa = null;
let ayahs = null;
let turn = null;

/** The browser's cache, except that a full disk costs a new download next time, not this recitation. */
function modelStorage() {
  const cache = cacheStorage(MODEL_CACHE);
  return { ...cache, put: (key, bytes) => cache.put(key, bytes).catch(() => {}) };
}

function failureCode(err) {
  const chain = [err, err?.cause, err?.cause?.cause].filter(Boolean);
  if (chain.some((e) => /integrity/i.test(e.name) || /checksum|truncated|larger than/i.test(e.message))) return 'integrity';
  if (chain.some((e) => e instanceof TypeError || /fetching|network|failed to fetch/i.test(e.message))) return 'network';
  return 'engine';
}

async function load({ tier, base }) {
  try {
    const res = await fetch(asset('ref-v3.json'));
    if (!res.ok) throw new Error(`${res.status} fetching the reference`);
    const reference = await res.json();
    tilawa = await createTilawa({
      tier,
      assetBase: base,
      reference,
      storage: modelStorage(),
      wasmPaths: { wasm: asset('ort-wasm-simd-threaded.wasm') },
      wordVerifier: false,
      telemetry: false,
      recordEvidence: true,
      onProgress: (p) => { if (p.stage === 'model') postMessage({ type: 'progress', loaded: p.loaded, total: p.total }); },
    });
    ayahs = new Map(reference.ayahs.map((a) => [`${a.s}:${a.a}`, a]));
    postMessage({ type: 'ready' });
  } catch (err) {
    postMessage({ type: 'failed', code: failureCode(err), message: String(err?.message ?? err) });
  }
}

const heardSoFar = (session) => session.evidence().flatMap((e) => e.phonemes);

function start({ id, surah, ayah, from }) {
  drop();
  const words = wordsOf(ayahs.get(`${surah}:${ayah}`));
  const session = tilawa.startMemorization({ surah, fromAyah: ayah, toAyah: ayah });
  turn = { id, session, words, from, hint: -1, count: -1 };
  const mine = turn;
  // Where the engine's tracker thinks the student is. It shows skipped words as recited, so it
  // only ever says which covered word to mark as "about here".
  session.subscribe((e) => {
    if (e.type !== 'position' || e.state !== 'locked') return;
    const at = e.observed?.[0]?.word;
    if (at?.surah === surah && at.ayah === ayah) mine.hint = at.word - 1;
  });
}

async function audio({ id, samples, rate }) {
  const mine = turn;
  if (mine?.id !== id) return;
  try {
    await mine.session.pushAudio(samples, rate);
    if (turn === mine) report(mine);
  } catch (err) {
    if (turn === mine) fail(mine, err);
  }
}

function report(mine) {
  const heard = heardSoFar(mine.session);
  const elapsedMs = mine.session.now();
  const sounds = heard.filter((x) => x.p !== '|');
  const silenceMs = sounds.length ? elapsedMs - (sounds.at(-1).end + 1) * FRAME_MS : elapsedMs;
  if (sounds.length !== mine.count) {
    mine.count = sounds.length;
    mine.judged = judge(heard, mine.words, { from: mine.from });
  }
  postMessage({
    type: 'update',
    id: mine.id,
    confirmed: confirmed(mine.judged, { settled: silenceMs >= 600 }),
    judged: mine.judged,
    hint: mine.hint,
    heardAny: sounds.length > 0,
    silenceMs,
    elapsedMs,
  });
}

async function stop({ id }) {
  const mine = turn;
  if (mine?.id !== id) return;
  try {
    await mine.session.end(); // whatever is still queued or half-heard
    if (turn !== mine) return;
    const heard = heardSoFar(mine.session);
    postMessage({ type: 'done', id, heardAny: heard.some((x) => x.p !== '|'), judged: judge(heard, mine.words, { from: mine.from }) });
    drop();
  } catch (err) {
    if (turn === mine) fail(mine, err);
  }
}

function fail(mine, err) {
  postMessage({ type: 'error', id: mine.id, message: String(err?.message ?? err) });
  drop();
}

function drop() {
  turn?.session.dispose();
  turn = null;
}

const handlers = { load, start, audio, stop, drop: ({ id }) => { if (turn?.id === id) drop(); } };
addEventListener('message', ({ data }) => handlers[data.type]?.(data));
