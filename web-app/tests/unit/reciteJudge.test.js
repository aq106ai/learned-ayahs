// The judge behind Recite & review: the ported alignment against its Python original, then
// every case the app must get right. Sounds are ref-v3's; the engine and audio are not involved.

import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { TUNING, check, confirmed, judge, nextToShow, saidAround, saidBefore, whatNow, wordsOf } from '../../static/js/core/reciteJudge.js';
import { ENGINE_VERSION, MODELS, UNAVAILABLE } from '../../static/js/core/reciteEngine.js';
import { quranText } from './helpers.js';

const file = (path) => JSON.parse(readFileSync(new URL(path, import.meta.url), 'utf8'));
const reference = file('../../static/js/lib/recite/ref-v3.json');
const ayahs = new Map(reference.ayahs.map((a) => [`${a.s}:${a.a}`, a]));
const wordsFor = (ref) => wordsOf(ayahs.get(ref));

/** What the engine would report for `sounds` ("|" and spaces are ignored), all at one confidence. */
/** As the engine reports it: a "|" after each word. */
const hear = (sounds, conf = 0.95) => [...`${sounds.replace(/ /g, '')}|`].map((p, i) => ({ p, conf, start: i, end: i }));
const said = (words, conf) => hear(words.map((w) => w.p).join('|'), conf);
const results = (j) => j.words.map((w) => (w ? { correct: '✓', mistake: '✗', notReached: '·', notSure: '?' }[w.result] : '-')).join('');

const ISTIADHAH = 'ءaعUذuبiلAهiمiنaشaيطAنiرaجIم';
const BASMALAH = 'بiسمiلAهiرaحمAنiرaحIم';

test('check() gives the same answers as the Python it was ported from', () => {
  const cases = file('fixtures/recite_check.json');
  assert.equal(cases.length, 300);
  for (const c of cases) assert.deepEqual(check(c.heard, c.words), [c.bad, c.reached], c.heard);
});

test('an ayah that comes round again is judged as strictly, and as kindly, as the first time', () => {
  for (const ref of ['74:46', '112:1', '67:1', '55:13']) {
    const words = wordsFor(ref);
    const again = { previous: saidBefore(words, true), gap: 5 };
    const marks = (list) => results(judge(said(list), words, again));
    assert.equal(marks(words), '✓'.repeat(words.length), ref);
    assert.ok(marks(words.filter((_, i) => i !== 1)).includes('✗'), `${ref} without its second word`);
    assert.equal(marks([words.at(-1), ...words]), '✓'.repeat(words.length), `${ref} after its last word once more`);
    assert.equal(marks([...words.slice(0, 2), ...words]), '✓'.repeat(words.length), `${ref} begun twice`);
    assert.ok(!marks([words.at(-1)]).includes('✗'), `${ref}: its last word once more, and a pause`);
  }
});

test('after another ayah, saying all of that one again first is no mistake', () => {
  const [before, words] = [wordsFor('112:1'), wordsFor('112:2')];
  assert.equal(saidBefore(before, false), before.map((w) => w.p).join(''));
  assert.equal(results(judge(said([...before, ...words]), words, { previous: saidBefore(before, false), gap: 30 })), '✓'.repeat(words.length));
});

test('a clean recitation is correct throughout', () => {
  for (const ref of ['112:1', '1:7', '2:2', '3:26', '3:27', '2:255', '103:3']) {
    const words = wordsFor(ref);
    const j = judge(said(words), words);
    assert.equal(results(j), '✓'.repeat(words.length), ref);
    assert.equal(j.complete, true);
  }
});

test('stopping for breath on any word is not a mistake', () => {
  const words = wordsFor('3:26');
  words.forEach((w, k) => {
    const stopped = words.map((x, i) => (i === k ? x.forms[1] ?? x.p : x.p)).join('');
    assert.equal(results(judge(hear(stopped), words)), '✓'.repeat(words.length), `stopped on word ${k + 1}`);
  });
});

test('a swapped word is a mistake, and only that word', () => {
  const words = wordsFor('3:26');
  const swapped = said([...words.slice(0, 8), { p: 'خuبضIش' }, ...words.slice(9)]);
  const j = judge(swapped, words);
  assert.equal(results(j), '✓✓✓✓✓✓✓✓✗✓✓✓✓✓✓✓✓✓✓✓✓✓✓✓✓');
  assert.equal(j.words[8].reason, 'different');
});

test('another word that ends like the right one is not taken for it', () => {
  const words = wordsFor('112:1'); // the third is لAهu
  const other = judge(hear('قuل|هuوa|عaبDلAهu|ءaحaد'), words);
  assert.notEqual(other.words[2].result, 'correct');
  assert.equal(results(other).replace(/./g, (c, i) => (i === 2 ? '' : c)), '✓✓✓');
  // The same extra sounds as a word of their own are only something said on the way.
  assert.equal(results(judge(hear('قuل|هuوa|عaبDa|لAهu|ءaحaد'), words)), '✓✓✓✓');
  // … and so they are after a pause, marked or not.
  const paused = hear('قuل|هuوaعaبDلAهu|ءaحaد').filter((x, i) => i !== 7 || x.p !== '|');
  paused.forEach((x, i) => { if (i >= paused.findIndex((y) => y.p === 'ل' && paused.indexOf(y) > 5)) { x.start += 50; x.end += 50; } });
  assert.equal(judge(paused, words).words[2].result, 'correct');
});

test('a skipped word is a mistake with nothing heard in its place', () => {
  const words = wordsFor('1:7');
  const j = judge(said(words.filter((_, i) => i !== 5)), words);
  assert.equal(results(j), '✓✓✓✓✓✗✓✓✓');
  assert.equal(j.words[5].reason, 'missed');
});

test('a skipped phrase is a mistake, and what follows is still heard', () => {
  const words = wordsFor('3:26');
  assert.equal(results(judge(said([...words.slice(0, 5), ...words.slice(8)]), words)), `✓✓✓✓✓✗✗✗${'✓'.repeat(17)}`);
  const kursi = wordsFor('2:255');
  const j = judge(said([...kursi.slice(0, 22), ...kursi.slice(30)]), kursi);
  assert.equal(results(j), '✓'.repeat(22) + '✗'.repeat(8) + '✓'.repeat(20));
});

test('a wrong last word is a mistake', () => {
  const words = wordsFor('3:26');
  const j = judge(said([...words.slice(0, 24), { p: 'عaلIم' }]), words);
  assert.equal(results(j), `${'✓'.repeat(24)}✗`);
});

test('a doubtful last word is "not sure", never correct', () => {
  const words = wordsFor('3:26'); // … قَدِير
  // Two of its five sounds are different: neither a clear match nor a clear mistake.
  const j = judge(said([...words.slice(0, 24), { p: 'خaدIل' }]), words);
  assert.equal(j.words[24].result, 'notSure');
});

test('stopping early is never a mistake, at any word', () => {
  for (const ref of ['112:1', '1:7', '3:26', '2:255']) {
    const words = wordsFor(ref);
    for (let n = 1; n < words.length; n++) {
      const j = judge(said(words.slice(0, n)), words);
      assert.equal(results(j), '✓'.repeat(n) + '·'.repeat(words.length - n), `${ref} after ${n}`);
      assert.equal(j.reached, n);
      assert.equal(j.complete, false);
    }
  }
});

test('stopping partway through a word is never a mistake', () => {
  for (const ref of ['112:1', '1:7', '3:26', '2:255']) {
    const words = wordsFor(ref);
    for (let n = 0; n < words.length; n++) {
      for (let cut = 1; cut < words[n].p.length; cut++) {
        const j = judge([...said(words.slice(0, n)), ...hear(words[n].p.slice(0, cut))], words);
        assert.ok(!results(j).includes('✗'), `${ref} word ${n + 1} cut after ${cut}: ${results(j)}`);
        assert.equal(results(j).slice(n + 1).replaceAll('·', ''), '', `${ref} nothing after the cut word`);
      }
    }
  }
});

test('repeating a phrase, going back and starting again are not mistakes', () => {
  const words = wordsFor('3:26');
  const all = '✓'.repeat(25);
  const repeat = [...words.slice(0, 12), ...words.slice(8)];
  const restart = [...words.slice(0, 10), ...words];
  const twice = [...words, ...words];
  for (const [name, w] of Object.entries({ repeat, restart, twice })) assert.equal(results(judge(said(w), words)), all, name);
  // Going over the last words again and then stopping: the word after them was not attempted.
  const j = judge(said([...words.slice(0, 12), ...words.slice(9, 12)]), words);
  assert.equal(results(j), '✓'.repeat(12) + '·'.repeat(13));
});

test('stopping inside a word whose beginning was not heard is not a mistake', () => {
  const words = wordsFor('29:55'); // … وaيaقUلu …
  const j = judge([...said(words.slice(0, 8)), ...hear('aقUل')], words);
  assert.equal(results(j).slice(0, 8), '✓'.repeat(8));
  assert.ok(!j.words.some((w) => w.result === 'mistake'), results(j));
});

test('going back over a phrase and then stopping is not a mistake', () => {
  for (const [ref, from, to] of [['43:20', 8, 11], ['29:13', 2, 3], ['44:51', 0, 4]]) {
    const words = wordsFor(ref);
    const j = judge(said([...words.slice(0, to), ...words.slice(from, to)]), words);
    assert.ok(!j.words.some((w) => w.result === 'mistake'), `${ref} ${results(j)}`);
    assert.equal(results(j).slice(0, to), '✓'.repeat(to));
  }
});

test('a self-correction is not a mistake', () => {
  const words = wordsFor('3:26');
  const wrongThenRight = said([...words.slice(0, 8), { p: 'كaذaبU' }, ...words.slice(8)]);
  assert.equal(results(judge(wrongThenRight, words)), '✓'.repeat(25));
  const backTwoWords = said([...words.slice(0, 8), { p: 'كaذaبU' }, ...words.slice(6)]);
  assert.equal(results(judge(backTwoWords, words)), '✓'.repeat(25));
});

test("isti'adhah and basmalah before the ayah are not mistakes", () => {
  for (const ref of ['112:1', '1:2', '3:26', '2:255', '1:1']) {
    const words = wordsFor(ref);
    for (const opening of [ISTIADHAH, BASMALAH, ISTIADHAH + BASMALAH]) {
      if (ref === '1:1' && opening !== ISTIADHAH) continue;
      assert.equal(results(judge([...hear(opening), ...said(words)], words)), '✓'.repeat(words.length), ref);
    }
  }
});

test('the basmalah is the ayah itself in 1:1', () => {
  const words = wordsFor('1:1');
  assert.equal(results(judge(hear(BASMALAH), words)), '✓✓✓✓');
  assert.equal(results(judge(hear('بiسمiلAهi'), words)), '✓✓··');
});

test("only the isti'adhah or basmalah so far has not started the ayah", () => {
  for (const opening of [ISTIADHAH, ISTIADHAH + BASMALAH, BASMALAH.slice(0, 14)]) {
    assert.equal(results(judge(hear(opening), wordsFor('3:27'))), '·'.repeat(21));
  }
  assert.equal(results(judge(hear(ISTIADHAH), wordsFor('1:1'))), '····');
});

test('low confidence is "not sure", whether the sounds match or not', () => {
  const words = wordsFor('1:7');
  const faint = [...said(words.slice(0, 3)), ...said(words.slice(3, 4), 0.3), ...said(words.slice(4))];
  const j = judge(faint, words);
  assert.equal(results(j), '✓✓✓?✓✓✓✓✓');
  assert.equal(j.words[3].reason, 'unclear');
  const faintWrong = [...said(words.slice(0, 5)), ...hear('طaبIخi', 0.3), ...said(words.slice(6))];
  assert.notEqual(judge(faintWrong, words).words[5].result, 'correct');
});

test('a borderline word is "not sure"', () => {
  const words = wordsFor('1:7');
  // أَنْعَمْتَ with three of its eight sounds different.
  const j = judge(said([...words.slice(0, 2), { p: 'ءaخرaصتa' }, ...words.slice(3)]), words);
  assert.equal(j.words[2].result, 'notSure');
  assert.equal(results(j).replace('?', ''), '✓'.repeat(8));
});

test('one sound out in a two-sound word is "not sure", not a mistake', () => {
  const words = wordsFor('2:255'); // word 14 is مَا
  const j = judge(said([...words.slice(0, 13), { p: 'مi' }, ...words.slice(14)]), words);
  assert.equal(j.words[13].result, 'notSure');
});

test('the very first word not being heard is "not sure"; two are a mistake', () => {
  const words = wordsFor('3:26');
  assert.equal(results(judge(said(words.slice(1)), words)), `?${'✓'.repeat(24)}`);
  assert.equal(judge(said(words.slice(1)), words).words[0].reason, 'opening');
  assert.ok(results(judge(said(words.slice(3)), words)).includes('✗'));
});

test('resuming from a word judges from that word on', () => {
  const words = wordsFor('3:26');
  const j = judge(said(words.slice(10)), words, { from: 10 });
  assert.equal(results(j), '-'.repeat(10) + '✓'.repeat(15));
  assert.equal(j.from, 10);
  // A mistake after resuming, and a skipped first word, are still found.
  assert.equal(results(judge(said([...words.slice(10, 14), ...words.slice(15)]), words, { from: 10 })), `${'-'.repeat(10)}✓✓✓✓✗${'✓'.repeat(10)}`);
});

test('resuming, but starting again from the beginning, is just as good', () => {
  const words = wordsFor('3:26');
  const j = judge(said(words), words, { from: 10 });
  assert.equal(results(j), '✓'.repeat(25));
  assert.equal(j.from, 0);
  assert.equal(results(judge(said(words.filter((_, i) => i !== 4)), words, { from: 10 })), `✓✓✓✓✗${'✓'.repeat(20)}`);
});

test('nothing heard reaches nothing', () => {
  const words = wordsFor('112:1');
  assert.equal(results(judge([], words)), '····');
  assert.equal(results(judge([], words, { from: 2 })), '--··');
  assert.equal(judge(hear('|'), words).complete, false);
});

test('a word is uncovered only once later speech confirms it', () => {
  const words = wordsFor('112:1');
  assert.deepEqual(confirmed(judge(said(words.slice(0, 1)), words)), []);
  assert.deepEqual(confirmed(judge(said(words.slice(0, 3)), words)), [0, 1]);
  assert.deepEqual(confirmed(judge(said(words), words)), [0, 1, 2]);
  assert.deepEqual(confirmed(judge(said(words), words), { settled: true }), [0, 1, 2, 3]);
  // A word passed over stays covered.
  assert.deepEqual(confirmed(judge(said(words.filter((_, i) => i !== 1)), words), { settled: true }), [0, 2, 3]);
});

test('goes on after an ayah with no mistake, and stops for a long pause or silence from the start', () => {
  const words = wordsFor('112:1');
  const all = judge(said(words), words);
  const part = judge(said(words.slice(0, 2)), words);
  const heard = { heardAny: true, elapsedMs: 9000 };
  assert.equal(whatNow(all, { ...heard, silenceMs: 300 }), null);
  assert.equal(whatNow(all, { ...heard, silenceMs: 800 }).type, 'next');
  assert.equal(whatNow(part, { ...heard, silenceMs: 1500 }), null);
  assert.equal(whatNow(part, { ...heard, silenceMs: 8000 }).type, 'paused');
  assert.equal(whatNow(null, { heardAny: false, silenceMs: 9000, elapsedMs: 9000 }), null);
  assert.equal(whatNow(null, { heardAny: false, silenceMs: 21000, elapsedMs: 21000 }).type, 'nothing');
  // A word in doubt gets a little longer, in case more of it is on its way.
  const doubt = judge(said(words).map((x, i) => (i < 4 ? { ...x, conf: 0.1 } : x)), words);
  assert.equal(doubt.words[0].result, 'notSure');
  assert.equal(whatNow(doubt, { ...heard, silenceMs: 800 }), null);
  assert.equal(whatNow(doubt, { ...heard, silenceMs: 1300 }).type, 'next');
});

test('a last word is not over until its final sound is heard, however long its vowel', () => {
  const words = wordsFor('67:1'); // … قaدIر
  const whole = said(words);
  const held = whole.slice(0, whole.findLastIndex((x) => x.p === 'ر'));
  const at = (heard, silenceMs) => whatNow(judge(heard, words), { heardAny: true, elapsedMs: 20000, silenceMs });
  assert.equal(at(held, 1500), null);
  assert.equal(at(held, 2100).type, 'next');
  assert.equal(at(whole, 800).type, 'next');
});

test('an ayah recited straight on into the next is over, and says where', () => {
  const words = wordsFor('112:1');
  const own = said(words);
  const both = said([...words, ...wordsFor('112:2')]);
  const j = judge(both, words);
  assert.deepEqual(j.words.map((w) => w.result), Array(4).fill('correct'));
  assert.equal(j.endFrame, own.filter((x) => x.p !== '|').at(-1).end);
  assert.ok(j.after >= 4);
  assert.equal(whatNow(j, { heardAny: true, silenceMs: 0, elapsedMs: 9000 }).type, 'next');
  assert.equal(judge(said(words.slice(0, 2)), words).endFrame, null);
});

test('a wrong word is only called out once it is not being put right', () => {
  const words = wordsFor('3:26');
  const live = { heardAny: true, elapsedMs: 9000, silenceMs: 100 };
  const skipping = (to) => judge(said([...words.slice(0, 4), ...words.slice(5, to)]), words);
  assert.equal(whatNow(skipping(6), live), null, 'one word on: too soon');
  assert.deepEqual(whatNow(skipping(9), live), { type: 'mistake', word: 4 });
  assert.deepEqual(whatNow(skipping(6), { ...live, silenceMs: 2500 }), { type: 'mistake', word: 4 }, 'or after a pause');
  // Put right at once, it is never called out, however far it has got.
  const put = said([...words.slice(0, 8), { p: 'كaذaبU' }, ...words.slice(8)]);
  for (let n = 1; n <= put.length; n++) assert.notEqual(whatNow(judge(put.slice(0, n), words), live)?.type, 'mistake', `after ${n} sounds`);
});

test('saying the ayah before again is not a mistake in this one', () => {
  const words = wordsFor('112:2');
  const before = wordsFor('112:1');
  const previous = before.map((w) => w.p).join('');
  const again = judge(said(before.slice(2)), words, { previous });
  assert.equal(results(again), '··');
  assert.equal(results(judge(said([...before.slice(2), ...words]), words, { previous })), '✓✓');
});

test('the join between two ayahs is not held against the first word', () => {
  const words = wordsFor('112:2'); // … ءaحaدun-iلAهu …
  const previous = wordsFor('112:1').map((w) => w.p).join('');
  assert.equal(results(judge(hear('iنiلAهu|صaمaد'), words, { previous })), '✓✓');
});

test('recited straight on, a first word whose beginning was lost is a doubt, another word a mistake', () => {
  const words = wordsFor('88:26'); // ثuمa …
  const previous = wordsFor('88:25').map((w) => w.p).join('');
  const rest = words.slice(1).map((w) => w.p).join('|');
  assert.equal(judge(hear(`مa|${rest}`), words, { previous }).words[0].result, 'notSure');
  assert.equal(judge(hear(`قIل|${rest}`), words, { previous }).words[0].result, 'mistake');
  assert.equal(judge(hear(`قIل|${rest}`), words).words[0].result, 'mistake', 'also where listening begins');
});

test('a word resumed from, and then only half said, is partly heard, not an opening word', () => {
  const words = wordsFor('100:7');
  const half = words[1].p.slice(0, 2);
  const [, word] = judge(hear([half, ...words.slice(2).map((w) => w.p)].join('|')), words, { from: 1 }).words;
  assert.notEqual(word.result, 'correct');
  assert.notEqual(word.reason, 'opening');
});

test('the first word of a turn, cut as listening began, is a doubt; another word there is a mistake', () => {
  const words = wordsFor('100:7'); // وaءiنaهU …
  const rest = words.slice(1).map((w) => w.p).join('|');
  for (const cut of ['نaهU', 'هU', 'لi']) {
    const [first, ...others] = judge(hear(`${cut}|${rest}`), words).words;
    assert.deepEqual([first.result, first.reason], ['notSure', 'opening'], cut);
    assert.ok(others.every((w) => w.result === 'correct'));
  }
  assert.equal(judge(hear(`لaقaدكA|${rest}`), words).words[0].result, 'mistake');
  // The same where a word is said again: from there on, listening starts afresh.
  const from = 2;
  const again = [words[from].p.slice(-3), ...words.slice(from + 1).map((w) => w.p)].join('|');
  assert.equal(judge(hear(again), words, { from }).words[from].result, 'notSure');
});

test('going back, run straight on into the next word, is not part of that word', () => {
  const words = wordsFor('1:7');
  const p = words.map((w) => w.p);
  // The third word again, with no boundary heard before the fourth.
  const j = judge(hear([p[0], p[1], p[2], p[2] + p[3], ...p.slice(4)].join('|')), words);
  assert.equal(results(j), '✓'.repeat(9));
});

test('a first word joined to the ayah before may lose its hamza', () => {
  const words = wordsFor('1:3'); // ٱلرحمن
  assert.equal(results(judge(hear('رaحمAنi|رaحIم'), words)), '✓✓');
});

test('the judge does not change what it is given', () => {
  const words = wordsFor('112:1');
  const heard = said(words);
  const before = JSON.stringify([heard, words]);
  judge(heard, words, { from: 1 });
  assert.equal(JSON.stringify([heard, words]), before);
  assert.ok(Object.isFrozen(TUNING));
});

test("the reference divides every ayah into this app's words, except those not offered", () => {
  const text = quranText();
  assert.equal(reference.ayahs.length, 6236);
  const differ = reference.ayahs.filter((a) => {
    const n = text[`${a.s}:${a.a}`].words.filter((w) => w.char_type !== 'end').length;
    return n !== a.w.length || n !== wordsOf(a).length;
  }).map((a) => `${a.s}:${a.a}`);
  assert.deepEqual(differ, ['2:181', '8:6', '13:37', '37:130']);
  assert.deepEqual([...UNAVAILABLE], differ);
  assert.ok(reference.ayahs.every((a) => wordsOf(a).every((w) => w.p.length && w.forms.every(Boolean))));
});

test('the engine and models are the pinned ones', () => {
  assert.equal(ENGINE_VERSION, '2.5.1+ort1.30.0');
  assert.deepEqual(Object.keys(MODELS).sort(), ['full', 'lite']);
  for (const m of Object.values(MODELS)) assert.match(m.sha256, /^[0-9a-f]{64}$/);
});

// -- found in review --------------------------------------------------------------------------

test('resumed from a word, only a real restart is judged from the beginning', () => {
  const words = wordsFor('3:8');
  const p = words.map((w) => w.p);
  const wrong = judge(hear('لءAخiرi'), words, { from: 7 });
  assert.equal(wrong.from, 7);
  assert.equal(wrong.words[7].result, 'mistake');
  const again = judge(hear(p.slice(0, 5).join('|')), words, { from: 7 });
  assert.equal(again.from, 0);
  assert.deepEqual(again.words.slice(0, 5).map((w) => w.result), new Array(5).fill('correct'));
});

test('after a pause, the first word of the next ayah gets no allowance for having been joined', () => {
  const words = wordsFor('88:26');
  const previous = wordsFor('88:25').map((w) => w.p).join('');
  const rest = words.slice(1).map((w) => w.p).join('|');
  assert.equal(judge(hear(`مa|${rest}`), words, { previous, gap: 10 }).words[0].result, 'notSure');
  assert.equal(judge(hear(`مa|${rest}`), words, { previous, gap: 90 }).words[0].result, 'mistake');
  // Left out altogether: a short word can also vanish in the join, but not after a pause.
  assert.equal(judge(hear(rest), words, { previous, gap: 10 }).words[0].result, 'notSure');
  assert.equal(judge(hear(rest), words, { previous, gap: 90 }).words[0].result, 'mistake');
  assert.equal(judge(hear(rest), words).words[0].result, 'notSure', 'or perhaps said before listening began');
});

test('another ayah in place of this one is noticed without waiting for a pause', () => {
  const words = wordsFor('78:2');
  const now = (heard, more = {}) => whatNow(judge(hear(heard), words, { previous: wordsFor('78:1').map((w) => w.p).join('') }), { heardAny: true, silenceMs: 0, elapsedMs: 9000, ...more });
  const other = [3, 4, 5].map((n) => wordsFor(`78:${n}`).map((w) => w.p).join('|')).join('|');
  assert.deepEqual(now(other), { type: 'mistake', word: 0 });
  // Going back over the same words again and again is not another ayah.
  const own = words.slice(0, 2).map((w) => w.p).join('|');
  assert.equal(now(new Array(6).fill(own).join('|')), null);
});

test('a run-up from the ayah before is not a mistake, nor being lost', () => {
  const words = wordsFor('67:2');
  const before = wordsFor('67:1').map((w) => w.p).join('|');
  const own = words.map((w) => w.p).join('|');
  const preceding = before.replaceAll('|', '');
  for (const from of [0, 5]) {
    for (const heard of [before, `${before}|${own}`]) {
      const sounds = hear(heard);
      for (let n = 1; n <= sounds.length; n++) {
        const now = whatNow(judge(sounds.slice(0, n), words, { from, preceding }), { heardAny: true, silenceMs: 0, elapsedMs: 9000 });
        assert.notEqual(now?.type, 'mistake', `from ${from}, after ${n} sounds`);
      }
    }
  }
  assert.ok(judge(hear(`${before}|${own}`), words, { preceding }).words.every((w) => w.result === 'correct'));
});

test('run on, only a short first word can have vanished in the join', () => {
  const first = (ref, previous) => {
    const words = wordsFor(ref);
    const heard = hear(words.slice(1).map((w) => w.p).join('|'));
    return judge(heard, words, { previous: wordsFor(previous).map((w) => w.p).join(''), gap: 10 }).words[0].result;
  };
  assert.equal(first('88:10', '88:9'), 'notSure'); // fī
  assert.equal(first('110:2', '110:1'), 'mistake'); // wa-ra'ayta
});

test('stuck: after seven seconds, which word comes next', () => {
  const words = wordsFor('112:1');
  const p = words.map((w) => w.p);
  const now = (heard, silenceMs) => whatNow(judge(hear(heard), words), { heardAny: true, silenceMs, elapsedMs: 9000 });
  assert.equal(now(p.slice(0, 2).join('|'), 6900), null);
  assert.deepEqual(now(p.slice(0, 2).join('|'), 7000), { type: 'paused', word: 2 });
  // The last word was said, but not clearly: it is the one after it that the student is stuck on.
  const w = (result, share = 0) => ({ result, share });
  const stuck = { words: [w('correct'), w('correct'), w('notSure', 0.2), w('notReached')], from: 0, reached: 3, complete: false, ended: true, after: 0, lost: 0 };
  assert.deepEqual(whatNow(stuck, { heardAny: true, silenceMs: 7000, elapsedMs: 9000 }), { type: 'paused', word: 3 });
  const silent = (more) => whatNow(judge([], words, { from: 2 }), { heardAny: false, silenceMs: 7000, elapsedMs: 7000, ...more });
  assert.equal(silent({}), null, 'the microphone may only just have opened');
  assert.deepEqual(silent({ underWay: true }), { type: 'paused', word: 2 });
});

test('the next word to show passes over one that was said but not clear, not one that was something else', () => {
  const w = (result, share = 0) => ({ result, share });
  const [C, N] = [w('correct'), w('notReached')];
  assert.equal(nextToShow({ from: 0, words: [C, C, N, N] }), 2);
  assert.equal(nextToShow({ from: 0, words: [C, w('notSure', 0.3), N, N] }), 2);
  assert.equal(nextToShow({ from: 0, words: [C, w('notSure', 1), N, N] }), 1);
  assert.equal(nextToShow({ from: 0, words: [C, w('mistake', 1), N, N] }), 1);
  assert.equal(nextToShow({ from: 2, words: [null, null, N, N] }), 2);
  assert.equal(nextToShow({ from: 0, words: [C, w('notSure', 0.3)] }), 2);
});

test('what was said for a word runs from the word before to the word after', () => {
  const words = wordsFor('112:1');
  const p = words.map((w) => w.p);
  const heard = hear([p[0], p[1], p[3]].join('|'));
  const judged = judge(heard, words);
  assert.equal(judged.words[2].result, 'mistake');
  assert.equal(judged.spans[2], null);
  assert.deepEqual(saidAround(judged, 2), [judged.spans[1][0], judged.spans[3][1]]);
});

test('another word said in place of the first of a turn is in what is played back', () => {
  const words = wordsFor('3:8');
  const p = words.map((w) => w.p);
  for (const from of [0, 4]) {
    const heard = hear(['لءAخiرi', ...p.slice(from + 1, from + 4)].join('|'));
    const judged = judge(heard, words, { from });
    assert.equal(judged.words[from].result, 'mistake');
    assert.equal(saidAround(judged, from)[0], heard[0].start);
  }
});

test('a long stretch played back keeps what was wrong, not the tries that came after it', () => {
  const spans = (list) => ({ spans: list, firstFrame: 0, lastFrame: 1000 });
  // Another word at once, in no span, then a long search before the ayah went on.
  assert.deepEqual(saidAround(spans([[0, 20], [25, 40], null, [500, 520]]), 2), [25, 325]);
  // The word before was very long: its end is enough.
  assert.deepEqual(saidAround(spans([[0, 200], null, [320, 340]]), 1), [150, 340]);
  // Where the word itself was heard is known.
  assert.deepEqual(saidAround(spans([[0, 20], [600, 620], [900, 920]]), 1), [550, 850]);
  // Nothing before it: the isti'adhah may come first, so what is nearest to the next word.
  assert.deepEqual(saidAround(spans([null, [500, 520]]), 0), [220, 520]);
  // Short enough: from the word before to the word after, whole.
  assert.deepEqual(saidAround(spans([[0, 20], null, [100, 300]]), 1), [0, 300]);
});
