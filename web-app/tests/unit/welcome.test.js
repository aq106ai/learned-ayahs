// The rules of the welcome guide: Android's WelcomeRulesTest has the same cases.

import { test } from 'node:test';
import assert from 'node:assert/strict';
import { BACK, CHOICES, STEP_OF, skipEnd, tapChoice } from '../../static/js/core/welcome.js';
import { globalToSurahAyah } from '../../static/js/core/quran.js';

/** Taps `key` as the guide does, on `state` {learned, had, taps}. */
function tap(state, key) {
  const { add, remove, mine } = tapChoice(CHOICES[key], { ...state, mine: state.taps.get(key) });
  state.taps.set(key, mine);
  add.forEach((id) => state.learned.add(id));
  remove.forEach((id) => state.learned.delete(id));
  return state.learned.size;
}
const opened = (...ids) => ({ learned: new Set(ids), had: new Set(ids), taps: new Map() });

test('the four choices are the ayahs they are named for', () => {
  const ends = (ids) => [globalToSurahAyah(ids[0]), globalToSurahAyah(ids.at(-1)), ids.length];
  assert.deepEqual(ends(CHOICES.fatiha), [[1, 1], [1, 7], 7]);
  assert.deepEqual(ends(CHOICES.last10), [[105, 1], [114, 6], 48]);
  assert.deepEqual(ends(CHOICES.juz30), [[78, 1], [114, 6], 564]);
  assert.deepEqual(ends(CHOICES.whole), [[1, 1], [114, 6], 6236]);
});

test('a second tap takes back what the first added, and nothing else', () => {
  const s = opened();
  assert.equal(tap(s, 'fatiha'), 7);
  assert.equal(tap(s, 'last10'), 55);
  assert.equal(tap(s, 'juz30'), 571);
  assert.equal(tap(s, 'whole'), 6236);
  assert.equal(tap(s, 'whole'), 571);
  assert.equal(tap(s, 'juz30'), 55, 'the last ten were a choice of their own');
  assert.equal(tap(s, 'fatiha'), 48);
  assert.equal(tap(s, 'last10'), 0);
});

test('a choice that is full because of another can be taken out of it, and put back', () => {
  const s = opened();
  tap(s, 'juz30');
  assert.equal(tap(s, 'last10'), 516);
  assert.equal(tap(s, 'last10'), 564);
  // Completed again after a part was taken out, it still knows all that it added.
  tap(s, 'last10');
  assert.equal(tap(s, 'juz30'), 564);
  assert.equal(tap(s, 'juz30'), 0);
});

test('what was marked before the guide was opened is never taken away', () => {
  const s = opened(1, 2, 6236);
  assert.equal(tap(s, 'fatiha'), 8);
  assert.equal(tap(s, 'fatiha'), 3);
  assert.equal(tap(s, 'whole'), 6236);
  assert.equal(tap(s, 'whole'), 3);
  const known = opened(...CHOICES.fatiha);
  assert.equal(tap(known, 'fatiha'), 7);
});

test('Skip plays a sample with nothing marked, opens the player with something, and stays in a guide opened again', () => {
  assert.equal(skipEnd({ firstRun: true, learned: new Set() }), 'sample');
  assert.equal(skipEnd({ firstRun: true, learned: new Set([3]) }), 'player');
  assert.equal(skipEnd({ firstRun: false, learned: new Set() }), null);
  assert.equal(skipEnd({ firstRun: false, learned: new Set([3]) }), null);
});

test('Back leads from every page to the first', () => {
  for (let page of Object.keys(STEP_OF)) {
    let steps = 0;
    while (page !== 'what') {
      assert.ok(STEP_OF[BACK[page]] <= STEP_OF[page]);
      page = BACK[page];
      assert.ok(++steps < 5);
    }
  }
});
