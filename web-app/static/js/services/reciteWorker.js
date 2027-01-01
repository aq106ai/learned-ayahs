// Recite & review, off the page's thread: runs the engine (lib/recite) on the microphone's
// samples and the judge (core/reciteJudge.js) on what it heard, so the page stays responsive.
//
// In:  load {tier, base, keep} · start {id, surah, ayah, from, after} · audio {id, samples, rate} · stop {id} · drop {id}
// Out: progress {loaded, total} · ready · failed {code} · update {id, …} · done {id, judged} · error {id}
//
// A student who recites on into the next ayah does not wait for us, so `start` with `after` (the
// frame in which the ayah before ended) keeps listening in the same session: what the engine hears
// does not depend on the ayah it was told, and only sounds after that frame belong to the new one.
//
// Nothing here sends audio anywhere. The engine's own usage counts are switched off (telemetry).

import { cacheStorage, createTilawa } from '../lib/recite/tilawa.js';
import { confirmed, judge, saidBefore, wordsOf } from '../core/reciteJudge.js';
import { MODEL_CACHE } from '../core/reciteEngine.js';

const asset = (name) => new URL(`../lib/recite/${name}`, import.meta.url).href;
const FRAME_MS = 40;
/** The session's passage reaches this many ayahs on, so that its tracker can follow the student. */
const AHEAD = 9;

let tilawa = null;
let ayahs = null;
let turn = null;

/** The browser's cache, except that a full disk costs a new download next time, not this recitation. */
function modelStorage() {
  const cache = cacheStorage(MODEL_CACHE);
  return { ...cache, put: (key, bytes) => cache.put(key, bytes).catch(() => {}) };
}

const noStorage = { get: async () => null, put: async () => {}, delete: async () => {}, keys: async () => [] };

function failureCode(err) {
  const chain = [err, err?.cause, err?.cause?.cause].filter(Boolean);
  if (chain.some((e) => /integrity/i.test(e.name) || /checksum|truncated|larger than/i.test(e.message))) return 'integrity';
  if (chain.some((e) => e instanceof TypeError || /fetching|network|failed to fetch/i.test(e.message))) return 'network';
  return 'engine';
}

/** `keep` false: `base` is already on this device (the Android app), so no second copy is stored. */
async function load({ tier, base, keep = true }) {
  try {
    const res = await fetch(asset('ref-v3.json'));
    if (!res.ok) throw new Error(`${res.status} fetching the reference`);
    const reference = await res.json();
    tilawa = await createTilawa({
      tier,
      assetBase: base,
      reference,
      storage: keep ? modelStorage() : noStorage,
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

/** What was heard in this turn. The session's record only grows, so what is settled is skipped. */
function heardSoFar(mine) {
  const record = mine.session.evidence();
  while (mine.past < record.length && record[mine.past].phonemes.every((x) => x.end <= mine.since)) mine.past++;
  return record.slice(mine.past).flatMap((e) => e.phonemes).filter((x) => x.start > mine.since);
}

function judgeTurn(mine, heard) {
  const first = heard.find((x) => x.p !== '|');
  return judge(heard, mine.words, { from: mine.from, previous: mine.previous, preceding: mine.preceding, gap: first ? first.start - mine.since : 0 });
}

function start({ id, surah, ayah, from, after = null }) {
  const words = wordsOf(ayahs.get(`${surah}:${ayah}`));
  const before = after === null ? null : turn;
  if (!before) drop();
  let session = before?.session;
  if (!session) {
    let toAyah = ayah;
    while (toAyah < ayah + AHEAD && ayahs.has(`${surah}:${toAyah + 1}`)) toAyah++;
    session = tilawa.startMemorization({ surah, fromAyah: ayah, toAyah });
    // Where the engine's tracker thinks the student is. It shows skipped words as recited, so it
    // only ever says which covered word to mark as "about here".
    session.subscribe((e) => {
      if (e.type !== 'position' || e.state !== 'locked' || turn?.session !== session) return;
      const at = e.observed?.[0]?.word;
      if (at?.surah === turn.surah && at.ayah === turn.ayah) turn.hint = at.word - 1;
    });
  }
  turn = {
    id, session, surah, ayah, words, from,
    since: before ? after : -1, // the frame this turn comes after
    past: before?.past ?? 0, // how much of the session's record lies before it
    preceding: (ayahs.get(`${surah}:${ayah - 1}`)?.p ?? '').replaceAll('|', ''),
    previous: before ? saidBefore(before.words, before.surah === surah && before.ayah === ayah) : '',
    hint: -1,
    count: -1,
    judged: null,
    judgeAt: 0,
  };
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
  const heard = heardSoFar(mine);
  const clockMs = mine.session.now();
  const elapsedMs = clockMs - (mine.since + 1) * FRAME_MS;
  const sounds = heard.filter((x) => x.p !== '|');
  let silenceMs = sounds.length ? clockMs - (sounds.at(-1).end + 1) * FRAME_MS : elapsedMs;
  if (sounds.length !== mine.count) {
    const now = performance.now();
    // A very long ayah takes a while to judge: leave most of the time for listening. Until it has
    // been judged again, nothing may be decided from the silence.
    if (!mine.judged || now >= mine.judgeAt) {
      mine.count = sounds.length;
      mine.judged = judgeTurn(mine, heard);
      mine.judgeAt = now + (performance.now() - now) * 4;
    } else silenceMs = 0;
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
    clockMs,
  });
}

async function stop({ id }) {
  const mine = turn;
  if (mine?.id !== id) return;
  try {
    await mine.session.end(); // whatever is still queued or half-heard
    if (turn !== mine) return;
    const heard = heardSoFar(mine);
    postMessage({ type: 'done', id, heardAny: heard.some((x) => x.p !== '|'), judged: judgeTurn(mine, heard) });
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
