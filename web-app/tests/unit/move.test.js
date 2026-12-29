// The link that takes a list from the old address to the new one (core/move.js).
import test from 'node:test';
import assert from 'node:assert/strict';
import { BRING, isOldAddress, moveUrl, readBrought } from '../../static/js/core/move.js';
import { TOTAL_AYAHS } from '../../static/js/core/quran.js';

const NEW = 'https://learnedayahs.com/';
const pin = (ayah, name = '') => ({ ayah, name });
const all = Array.from({ length: TOTAL_AYAHS }, (_, i) => i + 1);
/** What the new address's router makes of the link (main.js, parseHash). */
const arrive = (url) => {
  const [route, ...params] = new URL(url).hash.replace(/^#\/?/, '').split('/').filter(Boolean).map(decodeURIComponent);
  assert.equal(route, BRING);
  const { learned, pins } = readBrought(params);
  return [[...learned], pins];
};

test('only the first address is the old one', () => {
  assert.equal(isOldAddress('aq106ai.github.io'), true);
  for (const host of ['learnedayahs.com', 'localhost', '127.0.0.1', 'someone.github.io', '']) assert.equal(isOldAddress(host), false, host);
});

test('every list arrives as it left', () => {
  const scattered = all.filter((id) => id % 2);
  for (const [learned, pinned] of [
    [[1, 2, 3, 262, 6222], [262]], [[], [262, 300]], [[6236], []], [all, []], [scattered, scattered],
  ]) assert.deepEqual(arrive(moveUrl({ learned: new Set(learned), pins: pinned.map((ayah) => pin(ayah)) })), [learned, pinned.map((ayah) => pin(ayah))]);
  const named = [pin(5, 'Fajr, 100% / "mine" = here'), pin(5, 'صبح کا سبق'), pin(300, 'A'), pin(262)];
  assert.deepEqual(arrive(moveUrl({ learned: new Set([1]), pins: named })), [[1], named]);
  assert.ok(moveUrl({ learned: new Set(scattered), pins: [] }).length < 32000, 'short enough for every browser');
});

test('the list is after the #, which no server sees; without one the link is plain', () => {
  const url = new URL(moveUrl({ learned: new Set([1]), pins: [pin(2, 'A')] }));
  assert.deepEqual([url.origin + url.pathname, url.search], [NEW, '']);
  assert.equal(moveUrl({ learned: new Set(), pins: [] }), NEW);
});

test('a link that someone made up brings nothing but real ayahs', () => {
  for (const params of [undefined, [], ['-', '-'], ['<b>x</b>', '999:1'], ['0', '115'], ['-', '-', '9:999=x,=y,z'], ['-', '-', '%=']]) {
    const { learned, pins } = readBrought(params);
    assert.deepEqual([learned.size, pins.length], [0, 0], JSON.stringify(params));
  }
});
