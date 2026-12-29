// The search of the surah list (views/common.js) and the styles of what opens over a page.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import './helpers.js';
import { surahNameArabic } from '../../static/js/core/quran.js';

globalThis.document ??= { documentElement: {}, createElement: () => ({}), addEventListener() {} };
const { matchSurahs } = await import('../../static/js/views/common.js');

test('a surah typed in Arabic script is found from its first letters on', () => {
  for (let surah = 1; surah <= 114; surah++) {
    const name = surahNameArabic(surah);
    for (let n = 1; n <= name.length; n++) {
      assert.ok(matchSurahs(name.slice(0, n)).includes(surah), `${surah}: ${name.slice(0, n)}`);
      assert.ok(matchSurahs(`سورة ${name.slice(0, n)}`).includes(surah), `${surah}: with the word surah, ${name.slice(0, n)}`);
    }
  }
  assert.deepEqual(matchSurahs('البقرہ'), [2]);
  assert.deepEqual(matchSurahs('سورة البقرة'), [2]);
});

test('digits and spellings of Arabic and Urdu keyboards are read', () => {
  assert.deepEqual(matchSurahs('٣٦'), [36]);
  assert.deepEqual(matchSurahs('۳۶'), [36]);
  assert.deepEqual(matchSurahs('الرحمٰن'), [55]);
  assert.deepEqual(matchSurahs('یٰس'), [36]);
  assert.equal(matchSurahs(' ').length, 114);
});

test('every animation that app.css uses is there', () => {
  const css = readFileSync(new URL('../../static/css/app.css', import.meta.url), 'utf8').replace(/\/\*[\s\S]*?\*\//g, '');
  let depth = 0;
  const defined = new Set();
  for (const [token, name] of css.matchAll(/@keyframes\s+([\w-]+)|[{}]/g)) {
    if (name) { assert.equal(depth, 0, name); defined.add(name); }
    else depth += token === '{' ? 1 : -1;
    assert.ok(depth >= 0, 'a brace too many');
  }
  assert.equal(depth, 0);
  const used = [...css.matchAll(/animation(?:-name)?:\s*([\w-]+)/g)].map((m) => m[1]).filter((n) => n !== 'none');
  assert.deepEqual(used.filter((n) => !defined.has(n)), []);
});
