import { test } from 'node:test';
import assert from 'node:assert/strict';
import { afterAyah, reciteOptions, wayOn } from '../../static/js/core/reciteOptions.js';

// Android has the same cases: recite/ReciteOptionsTest.kt.
const t = (surah, ayah) => ({ surah, ayah, globalId: surah * 1000 + ayah });
const surah = [t(8, 4), t(8, 5), t(8, 6), t(8, 7)];
const beyond = t(9, 1);
const offers = (x) => !(x.surah === 8 && x.ayah === 6);
const around = (i, more = {}) => ({ surah, following: surah[i + 1] ?? beyond, beyond, ...more });
const go = (options, i, { clean = true, pass = { whole: true, clean: true }, more } = {}) => afterAyah({ repeat: 'OFF', until: 'STOP', ...options }, surah[i], around(i, more), { clean, pass, offers })?.ayah ?? null;

test('left alone, or saved by something else, they are what it always did', () => {
  const plain = { words: 'HIDDEN', repeat: 'OFF', until: 'STOP' };
  assert.deepEqual(reciteOptions({}), plain);
  assert.deepEqual(reciteOptions({ reciteWords: 'x', reciteRepeat: 'WORD', reciteUntil: '' }), plain);
  assert.deepEqual(reciteOptions({ reciteWords: 'DIMMED', reciteRepeat: 'AYAH', reciteUntil: 'CLEAN' }), { words: 'DIMMED', repeat: 'AYAH', until: 'CLEAN' });
});

test('no repeat: on to the next, and an end at an ayah that is not offered', () => {
  assert.equal(go({}, 0), 5);
  assert.equal(go({}, 0, { clean: false }), 5);
  assert.equal(go({}, 1), null);
  assert.equal(go({}, 3, { more: { following: null } }), null);
});

test('an ayah again: until stopped, or until it had no mistake', () => {
  assert.equal(go({ repeat: 'AYAH' }, 0), 4);
  assert.equal(go({ repeat: 'AYAH', until: 'CLEAN' }, 0, { clean: false }), 4);
  assert.equal(go({ repeat: 'AYAH', until: 'CLEAN' }, 0), 5);
});

test('a surah again: past an ayah that is not offered, and round until a whole pass is clean', () => {
  const s = { repeat: 'SURAH' };
  assert.equal(go(s, 1), 7);
  assert.equal(go(s, 3), 4);
  const clean = { repeat: 'SURAH', until: 'CLEAN' };
  assert.equal(go(clean, 0, { clean: false, pass: { whole: true, clean: false } }), 5, 'a mistake does not hold the surah up');
  assert.equal(go(clean, 3, { pass: { whole: true, clean: false } }), 4);
  assert.equal(go(clean, 3, { pass: { whole: false, clean: true } }), 4, 'begun partway: not a whole surah');
  assert.equal(go(clean, 3), 1);
  assert.equal(go(clean, 3, { more: { beyond: null } }), null);
});

test('a way on is offered after three tries with a mistake, not to someone who repeats until they stop', () => {
  const on = (options, tries, i = 0, more) => wayOn({ words: 'HIDDEN', ...options }, around(i, more), { tries, offers })?.ayah ?? null;
  assert.equal(on({ repeat: 'AYAH', until: 'CLEAN' }, 2), null);
  assert.equal(on({ repeat: 'AYAH', until: 'CLEAN' }, 3), 5);
  assert.equal(on({ repeat: 'AYAH', until: 'CLEAN' }, 3, 1), null, 'the next one cannot be recited');
  assert.equal(on({ repeat: 'SURAH', until: 'CLEAN' }, 3), 1);
  assert.equal(on({ repeat: 'SURAH', until: 'CLEAN' }, 3, 0, { beyond: null }), null);
  assert.equal(on({ repeat: 'AYAH', until: 'STOP' }, 9), null);
  assert.equal(on({ repeat: 'OFF', until: 'CLEAN' }, 9), null);
});
