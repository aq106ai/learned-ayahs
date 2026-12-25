// Where the welcome guide leads (core/welcome.js); the same cases as MarkingPageTest.kt.
import test from 'node:test';
import assert from 'node:assert/strict';
import { guideEnd } from '../../static/js/core/welcome.js';

test('the guide leads to the player only when there is something new to revise', () => {
  const none = new Set();
  const some = new Set([1, 2, 3]);
  assert.equal(guideEnd({ firstRun: true, had: none, learned: none }), 'surahs');
  assert.equal(guideEnd({ firstRun: true, had: none, learned: some }), 'player');
  assert.equal(guideEnd({ firstRun: true, had: some, learned: some }), 'player');
  // Opened again from Settings.
  assert.equal(guideEnd({ firstRun: false, had: none, learned: none }), null);
  assert.equal(guideEnd({ firstRun: false, had: some, learned: some }), null);
  assert.equal(guideEnd({ firstRun: false, had: some, learned: new Set([1]) }), null);
  assert.equal(guideEnd({ firstRun: false, had: some, learned: new Set([1, 2, 3, 4]) }), 'player');
});
