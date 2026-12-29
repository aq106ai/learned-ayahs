// core/pins.js: pins, and the bookmarks they came from.

import assert from 'node:assert/strict';
import { test } from 'node:test';
import {
  MAX_NAME, applyPinChanges, bothPinChanges, cleanName, cleanPins, followBookmarks, listPins, matchBookmarks, newPinId, pinChanges, pinnedAyahs,
} from '../../static/js/core/pins.js';

const pin = (ayah, name = '', made = 5) => ({ ayah, name, made });

test('a bookmark becomes the same pin wherever it is made one', () => {
  assert.deepEqual(matchBookmarks({}, [262, 5]), { b5: pin(5, '', 0), b262: pin(262, '', 0) });
  // One that was moved away keeps its id, and the ayah bookmarked again gets another.
  assert.deepEqual(followBookmarks({ b5: pin(9, 'Mine', 0) }, { add: [5] }), { b5: pin(9, 'Mine', 0), 'b5-2': pin(5, '', 0) });
});

test('what a page that knows only bookmarks does to them is done to the pins, and names stay', () => {
  const pins = { p1: pin(5, 'Morning'), p2: pin(5, 'With Ali'), p3: pin(9) };
  assert.deepEqual(pinnedAyahs(pins), [5, 9]);
  assert.deepEqual(matchBookmarks(pins, [9, 5]), pins);
  assert.deepEqual(matchBookmarks(pins, [5, 12]), { p1: pins.p1, p2: pins.p2, b12: pin(12, '', 0) });
  assert.deepEqual(matchBookmarks(pins, []), {});
});

test('a rename and a move of one pin on two devices both hold; removed is removed', () => {
  const was = { p1: pin(5, 'Morning'), p2: pin(6) };
  const renamed = pinChanges(was, { ...was, p1: pin(5, 'Fajr') });
  const moved = pinChanges(was, { ...was, p1: pin(77, 'Morning') });
  assert.deepEqual([renamed, moved], [{ set: { p1: { name: 'Fajr' } }, remove: [] }, { set: { p1: { ayah: 77 } }, remove: [] }]);
  assert.deepEqual(applyPinChanges(applyPinChanges(was, renamed), moved).p1, pin(77, 'Fajr'));
  const removed = pinChanges(was, { p2: was.p2 });
  assert.deepEqual(applyPinChanges(applyPinChanges(was, removed), moved), { p2: was.p2 });
  assert.equal(pinChanges(was, { p2: pin(6), p1: pin(5, 'Morning') }), null);
});

test('changes one after the other are as good as both', () => {
  const start = { p1: pin(1), p2: pin(2) };
  const steps = [
    { p1: pin(1, 'A'), p2: pin(2), p3: pin(3) },
    { p1: pin(8, 'A'), p3: pin(3, 'C') },
    { p1: pin(8, 'B') },
    { p1: pin(8, 'B'), p2: pin(2) },
  ];
  let before = start;
  let all = { set: {}, remove: [] };
  for (const after of steps) {
    all = bothPinChanges(all, pinChanges(before, after));
    assert.deepEqual(applyPinChanges(start, all), after);
    before = after;
  }
});

test('nothing but real pins is let in', () => {
  const raw = { p1: { ayah: 5, name: '  Two\n lines  ', made: 1, other: 1 }, p2: { ayah: 0, made: 1 }, p3: { ayah: 5 }, constructor: pin(5), X1: pin(5), p4: pin(5, 7), p5: null };
  assert.deepEqual(cleanPins(raw), { p1: pin(5, 'Two lines', 1), p4: pin(5) });
  for (const bad of [null, 'x', 3, []]) assert.deepEqual(cleanPins(bad), {});
  assert.deepEqual(applyPinChanges({}, { set: { constructor: pin(5), p1: { name: 'x' } } }), {});
  assert.equal(cleanName('آ'.repeat(60)), 'آ'.repeat(MAX_NAME));
  assert.equal([...cleanName('😀'.repeat(60))].length, MAX_NAME);
  assert.match(newPinId(), /^p[0-9a-z]{10}$/);
});

test('pins are listed in the order of the Qur\'an, the older first on one ayah', () => {
  const pins = { p9: pin(9), p2: pin(5, 'later', 9), p1: pin(5, 'sooner', 3) };
  assert.deepEqual(listPins(pins).map((p) => p.id), ['p1', 'p2', 'p9']);
});
