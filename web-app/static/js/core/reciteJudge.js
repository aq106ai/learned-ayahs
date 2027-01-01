// Recite & review: decides, word by word, how a recitation compares with the ayah.
//
// Tilawa (static/js/lib/recite) is only the ear: it reports the sounds it heard. This module is
// the judge. It lines those sounds up with the ayah's expected sounds and looks at what is left.
// Pure: no DOM, no engine, no audio. tests/unit/reciteJudge.test.js covers it, and
// tools/recite-engine/bench.mjs measures it on real recitation.
//
// Two layers:
//   check(heard, words)  the original alignment, ported line for line from the Python that was
//                        measured first (tests/unit/fixtures/recite_check.py). Kept as the
//                        reference the rest is compared with. The app does not call it.
//   judge(...)           what the app uses: the same alignment, which may also stop early and may
//                        start from the word being resumed, and which answers "not sure".
//
// What it cannot do: if the engine reports the expected word although the student said something
// else, nothing here can know. It also does not mark words that were added.

// -- the original -----------------------------------------------------------------------------

const OPEN = 1.0; // starting a stretch of extra speech between two words …
const EXT = 0.15; // … and each sound in it
const BAD = 0.5; // a word is wrong when at least this share of its sounds is
const BOUNDARY = '|';

/** @returns {[number[], number]} the wrong words (1-based) and how many words were reached. */
export function check(heard, words) {
  const h = [...heard].filter((p) => p !== BOUNDARY);
  const r = words.flatMap((w, i) => [...w].map((c) => [c, i]));
  const n = h.length;
  const m = r.length;
  const INF = 1e9;
  const brk = Array.from({ length: m + 1 }, (_, j) => j === 0 || j === m || r[j - 1][1] !== r[j][1]);
  const grid = () => Array.from({ length: n + 1 }, () => new Array(m + 1).fill(INF));
  const D = grid();
  const G = grid();
  const FD = grid();
  const FG = grid();
  D[0][0] = 0;
  for (let i = 0; i <= n; i++) {
    for (let j = 0; j <= m; j++) {
      if (brk[j] && i) {
        const a = D[i - 1][j] + OPEN + EXT;
        const b = G[i - 1][j] + EXT;
        G[i][j] = Math.min(a, b);
        FG[i][j] = a <= b ? 'D' : 'G';
      }
      let best = D[i][j];
      let mv = null;
      if (i && j) {
        const c = D[i - 1][j - 1] + (h[i - 1] !== r[j - 1][0] ? 1 : 0);
        if (c < best) { best = c; mv = 's'; }
      }
      if (j && D[i][j - 1] + 1 < best) { best = D[i][j - 1] + 1; mv = 'd'; }
      if (i && D[i - 1][j] + 1 < best) { best = D[i - 1][j] + 1; mv = 'i'; }
      if (G[i][j] < best) { best = G[i][j]; mv = 'g'; }
      D[i][j] = best;
      FD[i][j] = mv;
    }
  }
  const err = new Array(words.length).fill(0);
  const ok = new Array(words.length).fill(0);
  const extra = new Array(words.length + 1).fill(0);
  let i = n;
  let j = m;
  let s = 'D';
  while (i || j) {
    if (s === 'G') {
      extra[j < m ? r[j][1] : words.length]++;
      const t = FG[i][j];
      i--;
      s = t;
      continue;
    }
    const mv = FD[i][j];
    if (mv === 'g') { s = 'G'; continue; }
    if (mv === 's') {
      i--; j--;
      if (h[i] !== r[j][0]) err[r[j][1]]++;
      else ok[r[j][1]]++;
    } else if (mv === 'd') { j--; err[r[j][1]]++; } else { i--; err[r[Math.min(j, m - 1)][1]]++; }
  }
  const bad = words.map((_, k) => k).filter((k) => err[k] / [...words[k]].length >= BAD);
  let end = words.length;
  while (end && ok[end - 1] === 0 && bad.includes(end - 1)) end--;
  if (end < words.length && extra[words.length] + extra[end] < 3) return [bad.filter((b) => b < end).map((b) => b + 1), end];
  return [bad.map((b) => b + 1), words.length];
}

// -- the judge the app uses -------------------------------------------------------------------

export const WordResult = Object.freeze({
  CORRECT: 'correct',
  MISTAKE: 'mistake',
  NOT_REACHED: 'notReached',
  NOT_SURE: 'notSure',
});

/** Why a word is not simply correct; views/recite.js says each in plain words. */
export const Reason = Object.freeze({
  MISSED: 'missed', // nothing was heard where the word belongs
  DIFFERENT: 'different', // something else was heard there
  PARTLY: 'partly', // the word was heard, with some sounds different
  UNCLEAR: 'unclear', // the engine was not confident of what it heard
  OPENING: 'opening', // the very first word was not heard: skipped, or said as listening began
  LAST: 'last', // the last word said, with nothing after it to confirm it
  ENDING: 'ending', // the same, by so little that it is only not shown as right: never listed
});

/**
 * Chosen on the tuning ayahs of tools/recite-engine/bench.mjs and reported on the others. Change
 * them there first; never to rescue one clip.
 */
export const TUNING = Object.freeze({
  open: OPEN,
  ext: EXT,
  bad: BAD,
  match: 0.1, // credit for a sound that matches: words said in order outweigh "extra speech"
  skipOpen: 1, // leaving out whole words costs this …
  skip: 0.5, // … and this for each of their sounds
  stop: 1, // ending before the ayah does costs this much, once
  doubt: 0.3, // from this share of wrong sounds up to `bad` a word is "not sure"
  partly: 0.75, // a mistake below this is a word partly said, not another word
  lastDoubt: 0.1, // stricter for the last word said: nothing follows to confirm it
  lastCheck: 0.25, // from this share of wrong sounds it is also worth listing to look at later
  minConf: 0.5, // below this mean confidence a word is "not sure", right or wrong
  soft: 0.75, // a vowel heard shorter or longer than expected is this much of a wrong sound
  tear: 0.5, // extra speech that begins or ends inside a heard word, not at its edge
  pause: 8, // frames (40 ms) without a sound that end a heard word, whether or not marked
  trail: 12, // at most this many stray sounds after the last one lined up
  inPlace: 3, // this many sounds after the last word heard are an attempt at the next one
  preamble: 0.15, // all but this share is isti'adhah or basmalah: the ayah has not begun
  repeat: 0.35, // extra speech this close to words already recited is a repeat
  runOn: 50, // frames after the ayah before, within which a first word may have been joined to it
  piece: 10, // speech that fits nowhere is looked for in pieces of this many sounds
  stub: 2, // a turn's first word heard as at most this many sounds was cut as listening began
  lead: 5, // from this many sounds run on into a word, a repeat of what came before is not part of it
  short: 4, // a first word of at most this many sounds can vanish altogether in such a join
  restart: 2, // words right from the beginning that make it a restart, not a wrong word
});

// Said around a recitation, in the engine's sounds (its phrases-v1.json): never a mistake.
const ISTIADHAH = [...'ءaعUذuبiلAهiمiنaشaيطAنiرaجIم'];
const BASMALAH = [...'بiسمiلAهiرaحمAنiرaحIم'];

const LENGTH_PAIRS = new Set(['aA', 'Aa', 'iI', 'Ii', 'uU', 'Uu', 'نں', 'ںن']);

/** Splits one ref-v3 ayah into the judge's words: each expected form, joined and at a stop. */
export function wordsOf(ayah) {
  const last = ayah.w.length - 1;
  return ayah.p.split(BOUNDARY).map((p, i) => ({
    p,
    // Run on from the ayah before, a first word that begins with a joining alef loses its hamza.
    ...(i === 0 && ayah.w[0].startsWith('ٱ') && p.startsWith('ء') ? { joined: p.slice(2) } : {}),
    // What the ayah's last word may end on: until that is heard, it is still being said.
    ...(i === last ? { endings: [...new Set([p, ...(ayah.waqf?.[i] ?? [])].map((f) => f.at(-1)))] } : {}),
    // Stopping on a word for breath, or starting from it, changes its ends; both are correct.
    forms: [...new Set([p, ...(ayah.waqf?.[i] ?? []), ...(ayah.iso?.[i] ?? []), ...(i === last && ayah.we ? [ayah.we] : [])])],
  }));
}

const soundCost = (a, b, soft) => (a === b ? 0 : LENGTH_PAIRS.has(a + b) ? soft : 1);

function distance(a, b, soft) {
  let row = Array.from({ length: b.length + 1 }, (_, j) => j);
  for (let i = 1; i <= a.length; i++) {
    const next = [i];
    for (let j = 1; j <= b.length; j++) next[j] = Math.min(row[j - 1] + soundCost(a[i - 1], b[j - 1], soft), row[j] + 1, next[j - 1] + 1);
    row = next;
  }
  return row[b.length];
}

/** Share of `part` that differs from the closest stretch of `whole`. */
function strayShare(part, whole, soft) {
  if (!part.length) return 1;
  let row = new Array(whole.length + 1).fill(0);
  for (let i = 1; i <= part.length; i++) {
    const next = [i];
    for (let j = 1; j <= whole.length; j++) next[j] = Math.min(row[j - 1] + soundCost(part[i - 1], whole[j - 1], soft), row[j] + 1, next[j - 1] + 1);
    row = next;
  }
  return Math.min(...row) / part.length;
}

/** Whether `part` is `whole` with nothing but sounds left out, at least one remaining. */
function isPartOf(part, whole, soft) {
  let at = 0;
  for (const [i, c] of [...part].entries()) {
    if (i && LENGTH_PAIRS.has(part[i - 1] + c)) continue; // one vowel, reported as short and then long
    while (at < whole.length && soundCost(c, whole[at], soft) === 1) at++;
    if (at++ >= whole.length) return false;
  }
  return part.length > 0;
}

const START = 0;
const SAME = 1; // a heard sound against an expected one
const SKIP = 2; // an expected sound that was not heard
const STRAY = 3; // one heard sound that belongs nowhere
const EXTRA = 4; // in a stretch of extra speech
const LEAP = 5; // over whole words that were not said

/**
 * What may still be heard of the ayah recited just before, once the next one's turn has begun (judge's `previous`).
 * All of it, because a student may say it again first. Of the same ayah once more only its last word: with all of
 * it, a word left out would look like the ayah before, and going back a word like an ayah not begun. With less,
 * saying that last word again and then pausing would be a mistake in the first.
 */
export const saidBefore = (words, again) => (again ? words.slice(-1) : words).map((w) => w.p).join('');

/**
 * @param {{p: string, conf?: number}[]} heard the engine's sounds in order ("|" is ignored)
 * @param {{p: string, forms?: string[]}[]} words the ayah's expected words (wordsOf)
 * @param {{from?: number, previous?: string, gap?: number, preceding?: string}} options from: the word the student
 *   resumed from (0-based). Going back to the beginning of the ayah instead is just as good.
 *   previous: the sounds of the ayah recited just before; saying them again first is not a mistake
 *   in this one. gap: the frames between that ayah's end and the first sound here. preceding: the
 *   sounds of the ayah that comes before, recited or not: a student may take a run-up from it.
 * @returns {{words: ({result: string, reason: string|null, share: number}|null)[], from: number,
 *   reached: number, complete: boolean}} one entry per word (null before the word started from),
 *   `reached`: how many words were got to, `complete`: whether the whole ayah was recited. Then
 *   `endFrame` is when its last word ended, `ended` whether its final sound was heard, and `after`
 *   how many sounds came later. `spans`: the first and last frame of each word heard. `lost`: how many sounds since the last correct word fit nowhere.
 */
export function judge(heard, words, options = {}) {
  const { from = 0, tuning = TUNING } = options;
  const { total, ...asWritten } = align(heard, words, options);
  if (from && asWritten.from === 0) {
    // A wrong word fits the beginning no worse than the word resumed from. Only words that were
    // right there make it a restart; without them the first word would take the blame.
    const right = asWritten.words.slice(0, from).filter((w) => w.result === WordResult.CORRECT).length;
    if (right < Math.min(tuning.restart, from)) {
      const { total: _, ...resumed } = align(heard, words, { ...options, restart: false });
      return resumed;
    }
  }
  if (!options.previous || !words[0].joined || (options.gap ?? 0) > tuning.runOn) return asWritten;
  const [first, ...rest] = words;
  const { total: joinedTotal, ...asJoined } = align(heard, [{ ...first, p: first.joined, forms: [first.joined, ...first.forms] }, ...rest], options);
  return joinedTotal < total ? asJoined : asWritten;
}

function align(heard, words, { from = 0, previous = '', gap = 0, preceding = '', restart = true, tuning = TUNING }) {
  const T = tuning;
  // Which heard word each sound belongs to: the engine marks boundaries, and a pause is one too.
  const heardWord = new Map();
  let group = 0;
  let before = null;
  for (const x of heard) {
    if (x.p === BOUNDARY || (before && x.start - before.end > T.pause)) group++;
    if (x.p === BOUNDARY) { before = null; continue; }
    heardWord.set(x, group);
    before = x;
  }
  const sounds = [...heardWord.keys()];
  const h = sounds.map((x) => x.p);
  const plain = (list) => list.map((x) => x.p);
  const count = words.length;
  const target = [];
  const wordOf = [];
  const startOf = [];
  words.forEach((w, k) => {
    startOf.push(target.length);
    for (const c of w.p) { target.push(c); wordOf.push(k); }
  });
  const n = h.length;
  const m = target.length;
  const notReached = () => ({ result: WordResult.NOT_REACHED, reason: null, share: 0 });
  // Only the isti'adhah or the basmalah so far: the ayah has not begun. In Al-Fatihah 1:1 (and
  // within 27:30) the basmalah is the ayah itself.
  const openings = [...ISTIADHAH, ...(strayShare(BASMALAH, target, T.soft) === 0 ? [] : BASMALAH), ...previous];
  const runUp = [...openings, ...preceding];
  const opening = n > 0 && strayShare(h, runUp, T.soft);
  const preamble = n > 0 && opening <= T.preamble && opening < strayShare(h, target, T.soft);
  if (!n || preamble) return { words: words.map((_, k) => (k < from ? null : notReached())), from, reached: from, complete: false, endFrame: null, ended: false, after: 0, spans: words.map(() => null), firstFrame: n ? sounds[0].start : 0, lastFrame: n ? sounds.at(-1).end : 0, lost: 0, total: 0 };

  // Extra speech (a repeat, a correction, the isti'adhah) may only sit between words.
  const between = new Uint8Array(m + 1);
  between[m] = 1;
  for (const j of startOf) between[j] = 1;
  const resumeAt = startOf[from] ?? 0;
  const runOn = Boolean(previous) && gap <= T.runOn;

  const W = m + 1;
  const D = new Float64Array((n + 1) * W).fill(1e9);
  const G = new Float64Array((n + 1) * W).fill(1e9);
  const L = new Float64Array((n + 1) * W).fill(1e9);
  const move = new Uint8Array((n + 1) * W);
  const opened = new Uint8Array((n + 1) * W);
  const leapt = new Uint8Array((n + 1) * W);
  /** The cost of cutting between sounds `i - 1` and `i` when they were heard as one word. */
  const torn = (i) => (i > 0 && i < n && heardWord.get(sounds[i - 1]) === heardWord.get(sounds[i]) ? T.tear : 0);
  const lineUp = (a, b) => (a === b ? -T.match : soundCost(a, b, T.soft));
  for (let i = 0; i <= n; i++) {
    for (let j = 0; j <= m; j++) {
      const at = i * W + j;
      if (between[j] && i) {
        const a = D[at - W] + T.open + T.ext + torn(i - 1);
        const b = G[at - W] + T.ext;
        G[at] = Math.min(a, b);
        opened[at] = a <= b ? 1 : 0;
      }
      if (j) {
        const a = between[j - 1] ? D[at - 1] + T.skipOpen + T.skip : 1e9;
        const b = L[at - 1] + T.skip;
        L[at] = Math.min(a, b);
        leapt[at] = a <= b ? 1 : 0;
      }
      let best = 1e9;
      let mv = START;
      if (!i && ((j === 0 && restart) || j === resumeAt)) best = 0;
      if (i && j) {
        const c = D[at - W - 1] + lineUp(h[i - 1], target[j - 1]);
        if (c < best) { best = c; mv = SAME; }
      }
      if (j && D[at - 1] + 1 < best) { best = D[at - 1] + 1; mv = SKIP; }
      if (i && D[at - W] + 1 < best) { best = D[at - W] + 1; mv = STRAY; }
      if (between[j] && L[at] < best) { best = L[at]; mv = LEAP; }
      if (G[at] + torn(i) < best) { best = G[at] + torn(i); mv = EXTRA; }
      D[at] = best;
      move[at] = mv;
    }
  }

  // The recitation may end anywhere: a student who stops has not got the rest wrong. It must end
  // on a sound that was lined up with the ayah, though, give or take a few strays; if a stretch of
  // extra speech could come last, everything after a skipped word would pass for one.
  let end = m;
  let last = n;
  let total = D[n * W + m];
  for (let trail = 0; trail <= Math.min(T.trail, n - 1); trail++) {
    const row = n - trail;
    for (let q = m - 1; q > 0; q--) {
      const c = D[(row - 1) * W + q - 1] + lineUp(h[row - 1], target[q - 1]) + trail + T.stop;
      if (c < total) { total = c; end = q; last = row; }
    }
  }

  const slice = words.map(() => []); // the heard sounds that fell on each word
  const matched = new Array(count).fill(0);
  const extra = Array.from({ length: count + 1 }, () => []); // … and before each word
  let i = last;
  let j = end;
  let inExtra = false;
  let inLeap = false;
  if (end < m) { // the last sound, as chosen above
    i--; j--;
    slice[wordOf[j]].unshift(sounds[i]);
    if (soundCost(h[i], target[j], T.soft) < 1) matched[wordOf[j]]++;
  }
  for (;;) {
    const at = i * W + j;
    const k = j < m ? wordOf[j] : count;
    if (inExtra) {
      extra[k].unshift(sounds[i - 1]);
      inExtra = !opened[at];
      i--;
      continue;
    }
    if (inLeap) {
      inLeap = !leapt[at];
      j--;
      continue;
    }
    const mv = move[at];
    if (mv === LEAP) { inLeap = true; continue; }
    if (mv === EXTRA) { inExtra = true; continue; }
    if (mv === START) break;
    if (mv === SAME) {
      i--; j--;
      slice[wordOf[j]].unshift(sounds[i]);
      if (soundCost(h[i], target[j], T.soft) < 1) matched[wordOf[j]]++;
    } else if (mv === SKIP) j--;
    else {
      // Inside a word it is part of that word; between two it is nobody's.
      if (!between[j]) slice[k].unshift(sounds[i - 1]);
      else extra[k].unshift(sounds[i - 1]);
      i--;
    }
  }
  const startWord = j < m ? wordOf[j] : 0;

  // Words with any sound at or before the end. The one the ending cuts through was not finished.
  let reached = end === m ? count : wordOf[end];
  // Trailing words matched only by skipping them were not got to either.
  while (reached > startWord && !matched[reached - 1] && !slice[reached - 1].length) reached--;

  const shareFor = (k, got) => {
    if (!got.length) return 1;
    return Math.min(1, ...(words[k].forms ?? [words[k].p]).map((f) => distance(plain(got), [...f], T.soft) / f.length));
  };
  const shareOf = (k) => shareFor(k, slice[k]);
  // "Extra speech" said in one breath with a word, with no boundary heard between, is part of what
  // was said for it: another word that happens to begin or end the same.
  const joined = (k) => {
    if (!slice[k].length) return slice[k];
    // One stray sound over a boundary does not join two words.
    const said = slice[k].map((x) => heardWord.get(x));
    const same = (x) => said.filter((g) => g === heardWord.get(x)).length >= Math.min(2, said.length);
    let lead = extra[k].filter(same);
    // Going back, or the basmalah, run straight on into this word is not part of it.
    if (lead.length >= T.lead && strayShare(plain(lead), [...runUp, ...target.slice(0, startOf[k])], T.soft) <= T.repeat) lead = [];
    // Run on from the ayah before, the end of its last word joins this one's first: at most a vowel,
    // the noon of a tanween and the vowel that carries it over (112:1-2).
    return [...(k === 0 && runOn && lead.length <= 3 ? [] : lead), ...slice[k], ...extra[k + 1].filter(same)];
  };
  /** Without the few sounds that a pause sets apart at the front: the end of the ayah before. */
  const sinceJoin = (list) => {
    const own = list.filter((x) => heardWord.get(x) === heardWord.get(list.at(-1)));
    return list.length - own.length <= 3 ? own : list;
  };
  // Stopping on a word drops its last vowel, which looks like stopping just inside it.
  if (reached < count && shareOf(reached) < T.doubt) reached++;

  // Speech after the last word heard, with words still to come, is an attempt at the next one.
  // The beginning of the right word and then nothing is not: that is stopping partway.
  const confidence = (list) => (list.length ? list.reduce((a, x) => a + (x.conf ?? 1), 0) / list.length : 1);
  let attempt = null;
  let attemptSure = false;
  if (reached < count) {
    const after = [...extra[reached], ...slice[reached], ...extra.slice(reached + 1).flat(), ...sounds.slice(last)];
    const next = [...words[reached].p];
    const isCut = Math.min(...next.map((_, c) => distance(plain(after), next.slice(0, c + 1), T.soft))) <= after.length * T.repeat;
    if (after.length >= T.inPlace && !isCut) {
      attempt = after;
      // Like something said before (or the opening words), it may be the student going back; like the
      // middle of the word expected, it may be that word, cut at both ends.
      attemptSure = strayShare(plain(after), next, T.soft) > T.repeat && strayShare(plain(after), [...openings, ...target.slice(0, startOf[reached])], T.soft) > T.repeat
        && confidence(after) >= T.minConf && after.length >= Math.min(next.length, 6) / 2;
    }
  }

  const out = words.map((w, k) => {
    if (k < startWord) return null;
    if (k > reached || (k === reached && !attempt)) return notReached();
    if (k === reached) {
      // Something else was said here, and then nothing more.
      return { result: attemptSure ? WordResult.MISTAKE : WordResult.NOT_SURE, reason: attemptSure ? Reason.DIFFERENT : Reason.LAST, share: 1 };
    }
    const got = slice[k];
    const own = shareOf(k);
    const whole = shareFor(k, joined(k));
    // Heard cleanly inside something longer is a doubt; heard poorly there, it is another word.
    if (own < T.doubt && whole >= T.bad) return { result: WordResult.NOT_SURE, reason: Reason.PARTLY, share: whole };
    const share = Math.max(own, whole);
    const conf = confidence(slice[k]);
    const isLast = k === reached - 1 && !attempt;
    if (share >= T.bad) {
      const replaced = [...extra[k], ...extra[k + 1]].length >= T.inPlace;
      const reason = matched[k] && share < T.partly ? Reason.PARTLY : got.length || replaced ? Reason.DIFFERENT : Reason.MISSED;
      // A turn's first word is easily cut by the start of listening. A few sounds of it, or a part of
      // it, do not show that something else was said.
      const turnStart = k === startWord && !(k === 0 && previous);
      const cut = k ? Reason.PARTLY : Reason.OPENING; // only an ayah's first word can be said as listening began
      if (turnStart && reason === Reason.DIFFERENT && [...extra[k], ...got, ...extra[k + 1]].length <= T.stub) return { result: WordResult.NOT_SURE, reason: cut, share };
      if (turnStart && got.length && got.length < w.p.length && isPartOf(plain(joined(k)), w.p, T.soft)) return { result: WordResult.NOT_SURE, reason: cut, share };
      if (k === 0 && from === 0 && !previous && reason === Reason.MISSED) return { result: WordResult.NOT_SURE, reason: Reason.OPENING, share };
      // Run on from the ayah before, some of a first word is easily lost in the join, or all of a
      // short one. What is left still belongs to it; other sounds make it another word.
      if (k === 0 && runOn && reason === Reason.MISSED && w.p.length <= T.short) return { result: WordResult.NOT_SURE, reason: Reason.UNCLEAR, share };
      if (k === 0 && runOn && isPartOf(plain(sinceJoin(joined(0))), w.p, T.soft)) return { result: WordResult.NOT_SURE, reason: Reason.PARTLY, share };
      if (conf < T.minConf) return { result: WordResult.NOT_SURE, reason: Reason.UNCLEAR, share };
      // One sound out in a two-sound word is half the word, and still only one sound.
      if (share * w.p.length <= 1) return { result: WordResult.NOT_SURE, reason: Reason.PARTLY, share };
      return { result: WordResult.MISTAKE, reason, share };
    }
    if (share >= T.doubt) return { result: WordResult.NOT_SURE, reason: Reason.PARTLY, share };
    if (conf < T.minConf) return { result: WordResult.NOT_SURE, reason: Reason.UNCLEAR, share };
    if (isLast && share >= T.lastDoubt) return { result: WordResult.NOT_SURE, reason: share >= T.lastCheck ? Reason.LAST : Reason.ENDING, share };
    return { result: WordResult.CORRECT, reason: null, share };
  });
  // Going back over a phrase and then stopping leaves it lined up with the words that come next.
  // When everything after the last correct word was recited before, that is what it may be.
  const settled = out.findLastIndex((w) => w?.result === WordResult.CORRECT);
  if (settled >= startWord && settled < count - 1) {
    const tail = sounds.slice(sounds.indexOf(slice[settled].at(-1)) + 1);
    if (tail.length && strayShare(plain(tail), target.slice(0, startOf[settled + 1]), T.soft) <= T.repeat) {
      out.forEach((w, k) => { if (k > settled && w.result === WordResult.MISTAKE) out[k] = { ...w, result: WordResult.NOT_SURE, reason: Reason.LAST }; });
    }
  }
  const upTo = out.findLastIndex((w) => w?.result === WordResult.CORRECT);
  const since = upTo < 0 ? sounds : sounds.slice(sounds.indexOf(slice[upTo].at(-1)) + 1);
  // In pieces, because a student may go back more than once.
  let lost = 0;
  for (let at = 0; at + T.piece <= since.length; at += T.piece) {
    if (strayShare(plain(since.slice(at, at + T.piece)), [...runUp, ...target], T.soft) > T.repeat) lost += T.piece;
  }
  const complete = reached === count;
  const final = complete ? slice[count - 1].at(-1) : null;
  return {
    words: out,
    from: startWord,
    reached: attempt ? reached + 1 : reached,
    complete,
    endFrame: final?.end ?? null,
    ended: Boolean(final) && (words[count - 1].endings ?? [words[count - 1].p.at(-1)]).some((e) => soundCost(final.p, e, T.soft) < 1),
    after: final ? n - 1 - sounds.indexOf(final) : 0,
    spans: slice.map((s) => (s.length ? [s[0].start, s.at(-1).end] : null)),
    firstFrame: sounds[0].start,
    lastFrame: sounds.at(-1).end,
    lost,
    total,
  };
}

const LONGEST_SAID = 300; // frames: twelve seconds of the student's own voice at most …
const RUN_IN = 50; // … of which up to two lead up to what was wrong

/** The frames to play to hear what was said for word `k`: from the word before it to the one after. */
export function saidAround({ spans, firstFrame, lastFrame }, k) {
  const before = spans.slice(0, k).findLast(Boolean);
  const after = spans.slice(k + 1).find(Boolean);
  const to = after?.[1] ?? lastFrame;
  // What was said instead of a word is in no span: with none before it, begin at the beginning.
  const from = before?.[0] ?? firstFrame;
  if (to - from <= LONGEST_SAID) return [from, to];
  // Too long to hear again. What must stay in is what was wrong: where the word was heard, or else what
  // came straight after the word before (the later tries are nearer to right), or else what came just
  // before the word after, because an ayah may begin with the isti'adhah.
  if (!spans[k] && !before) return [to - LONGEST_SAID, to];
  const start = Math.max(from, (spans[k]?.[0] ?? before[1]) - RUN_IN);
  return [start, Math.min(to, start + LONGEST_SAID)];
}

// -- while listening --------------------------------------------------------------------------

/**
 * The words that may be uncovered so far: judged correct, and followed by speech that belongs to
 * a later word (or, for the ayah's last word, by `settled`: a moment of silence).
 */
export function confirmed(judged, { settled = false } = {}) {
  const out = [];
  judged.words.forEach((w, k) => {
    if (w?.result !== WordResult.CORRECT) return;
    const followed = k < judged.reached - 1;
    if (followed || (settled && judged.complete && k === judged.words.length - 1)) out.push(k);
  });
  return out;
}

/**
 * The word to show a student who asks for the next one: after the last word that was right. A last
 * word said but not clear was said, so it is passed over; sounds that were not that word are not.
 */
export function nextToShow({ words, from }) {
  let i = Math.max(from, words.findLastIndex((w) => w?.result === WordResult.CORRECT) + 1);
  while (words[i]?.result === WordResult.NOT_SURE && words[i].share < BAD) i++;
  return i;
}

export const NEXT_SILENCE_MS = 700; // after an ayah with every word right: on to the next
export const FINISH_SILENCE_MS = 1200; // after an ayah with a word in doubt
export const MISTAKE_SILENCE_MS = 2000; // after a wrong word, or one cut short: time to finish it or put it right
export const PAUSE_SILENCE_MS = 7000; // stuck partway: long enough to think
export const NOTHING_HEARD_MS = 20000; // never started
export const MOVED_ON = 2; // words right after a wrong one: it was not going to be put right
export const RUN_ON = 4; // sounds after the ayah's last word: the next one has begun
export const LOST = 30; // sounds, some five seconds, that fit nowhere: another ayah, or a passage left out

/**
 * What to do now, by the audio's own clock:
 *   {type: 'next'}           the ayah is over and no word of it was wrong
 *   {type: 'mistake', word}  a word was wrong and is not being put right, or the student has gone on
 *                            to something else from here
 *   {type: 'paused', word}   stuck: that is the word that should come next
 *   {type: 'nothing'}        never started · null: go on listening
 * `underWay`: the student was already reciting before this turn, so silence is being stuck too.
 */
export function whatNow(judged, { silenceMs, elapsedMs, heardAny, underWay = false }, { movedOn = MOVED_ON } = {}) {
  if (!heardAny && underWay) return elapsedMs >= PAUSE_SILENCE_MS ? { type: 'paused', word: judged.from } : null;
  if (!heardAny) return elapsedMs >= NOTHING_HEARD_MS ? { type: 'nothing' } : null;
  const { words, complete, ended, after, lost } = judged;
  const wrong = words.findIndex((w) => w?.result === WordResult.MISTAKE);
  if (wrong >= 0) {
    // The last word heard may still be under way, so it does not count as gone on to.
    const since = words.slice(wrong + 1, complete ? undefined : Math.max(judged.reached - 1, 0)).filter((w) => w?.result === WordResult.CORRECT).length;
    if (since >= movedOn || silenceMs >= MISTAKE_SILENCE_MS || (complete && after >= RUN_ON)) return { type: 'mistake', word: wrong };
    return lost >= LOST ? { type: 'mistake', word: wrong } : null;
  }
  const next = words.findLastIndex((w) => w === null || w.result === WordResult.CORRECT) + 1;
  if (!complete && lost >= LOST) return { type: 'mistake', word: next };
  if (complete) {
    const sure = words.every((w) => !w || w.result === WordResult.CORRECT);
    // A long last vowel is not silence: without the sound that closes it, the word is not over.
    const enough = !ended ? MISTAKE_SILENCE_MS : sure ? NEXT_SILENCE_MS : FINISH_SILENCE_MS;
    if (after >= RUN_ON || silenceMs >= enough) return { type: 'next' };
  }
  // One said but not clear is not what a student is stuck on: the same rule as for a look.
  return silenceMs >= PAUSE_SILENCE_MS ? { type: 'paused', word: nextToShow(judged) } : null;
}
