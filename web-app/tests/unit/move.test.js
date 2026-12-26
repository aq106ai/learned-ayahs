// The link that takes a list from the old address to the new one (core/move.js).
import test from 'node:test';
import assert from 'node:assert/strict';
import { BRING, isOldAddress, moveUrl, readBrought } from '../../static/js/core/move.js';
import { TOTAL_AYAHS } from '../../static/js/core/quran.js';

const NEW = 'https://learnedayahs.com/';
const all = Array.from({ length: TOTAL_AYAHS }, (_, i) => i + 1);
/** What the new address's router makes of the link (main.js, parseHash). */
const arrive = (url) => {
  const [route, ...params] = new URL(url).hash.replace(/^#\/?/, '').split('/').filter(Boolean).map(decodeURIComponent);
  assert.equal(route, BRING);
  const { learned, bookmarks } = readBrought(params);
  return [[...learned], [...bookmarks]];
};

test('only the first address is the old one', () => {
  assert.equal(isOldAddress('aq106ai.github.io'), true);
  for (const host of ['learnedayahs.com', 'localhost', '127.0.0.1', 'someone.github.io', '']) assert.equal(isOldAddress(host), false, host);
});

test('every list arrives as it left', () => {
  const scattered = all.filter((id) => id % 2);
  for (const [learned, bookmarks] of [
    [[1, 2, 3, 262, 6222], [262]], [[], [262, 300]], [[6236], []], [all, []], [scattered, scattered],
  ]) assert.deepEqual(arrive(moveUrl({ learned: new Set(learned), bookmarks: new Set(bookmarks) })), [learned, bookmarks]);
  assert.ok(moveUrl({ learned: new Set(scattered), bookmarks: new Set() }).length < 32000, 'short enough for every browser');
});

test('the list is after the #, which no server sees; without one the link is plain', () => {
  const url = new URL(moveUrl({ learned: new Set([1]), bookmarks: new Set([2]) }));
  assert.deepEqual([url.origin + url.pathname, url.search], [NEW, '']);
  assert.equal(moveUrl({ learned: new Set(), bookmarks: new Set() }), NEW);
});

test('a link that someone made up brings nothing but real ayahs', () => {
  for (const params of [undefined, [], ['-', '-'], ['<b>x</b>', '999:1'], ['0', '115']]) {
    const { learned, bookmarks } = readBrought(params);
    assert.deepEqual([learned.size, bookmarks.size], [0, 0], JSON.stringify(params));
  }
});
