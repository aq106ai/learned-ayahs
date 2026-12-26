// The Madinah mushaf font writes the marks its own way (core/quranCoding.js). These tests hold what
// we draw with it to Quran.com's text in that coding, word by word, for the whole Qur'an.

import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { readFileSync, readdirSync } from 'node:fs';
import { DEFAULT_SETTINGS } from '../../static/js/state/store.js';
import { codeText, plainFace, quranFace } from '../../static/js/core/quranCoding.js';

const APP = new URL('../../../android-app-quran-player/app/src/', import.meta.url);
const read = (path) => readFileSync(new URL(path, APP));
const json = (path) => JSON.parse(read(path));
const catalog = json('main/assets/content_catalog.json');
const text = json('main/assets/quran_text.json');
const reference = json('test/resources/kfgqpc_hafs_reference.json');
const sha256 = (data) => createHash('sha256').update(data).digest('hex');
const face = quranFace(catalog, 'uthmani-madinah');

test('every word is drawn as Quran.com writes it for the font, but for the differences listed', () => {
  // The reference has the words that differ and a hash of all of them. With those put in the place of
  // ours the hash is right only if every other word is the same, letter by letter and mark by mark.
  const theirs = [];
  const kinds = { pause: 0, sajdaLine: 0, sajdaSpace: 0, other: [] };
  for (const [key, { words }] of Object.entries(text)) {
    words.forEach((w, i) => {
      if (w.char_type === 'end') return assert.equal(face.draw(w.text), w.text);
      const place = `${key}:${i + 1}`;
      const ours = face.draw(w.text);
      const listed = reference.theirs[place];
      theirs.push(listed ?? ours);
      if (listed == null) return undefined;
      assert.notEqual(listed, ours, place);
      const noPauses = (t) => t.replace(/[\u06D6-\u06DB]/g, '');
      if (noPauses(listed) === noPauses(ours)) kinds.pause++;
      else if (listed.replace('\u06E4', '') === ours) kinds.sajdaLine++;
      else if (listed.replace('\u06E4', '').replace('\u06E9', ' \u06E9') === ours) kinds.sajdaSpace++;
      else kinds.other.push(place);
      return undefined;
    });
    // Whole ayahs are drawn from their words joined by spaces.
    assert.equal(face.draw(words.map((w) => w.text).join(' ')), words.map((w) => face.draw(w.text)).join(' '), key);
  }
  assert.equal(theirs.length, reference.words);
  assert.equal(sha256(theirs.join('\n')), reference.sha256);
  assert.deepEqual(kinds, { pause: 352, sajdaLine: 25, sajdaSpace: 6, other: [] });
  // Slips in Quran.com's text_uthmani, put right after the Complex's text (.setup/fix_quran_text.py).
  assert.equal(text['11:13'].words[2].text, text['10:38'].words[2].text);
});

test('our own pause marks are kept', () => {
  const marks = (t) => t.replace(/[^\u06D6-\u06DB]/g, '');
  for (const [key, { words }] of Object.entries(text)) for (const w of words) assert.equal(marks(face.draw(w.text)), marks(w.text), key);
});

test('the font is the file its owner published, byte for byte', () => {
  // Its licence allows no change to it.
  assert.equal(sha256(read('main/res/font/kfgqpc_hafs.ttf')), reference.fontSha256);
});

test('the other styles draw the text as it is, and so does anything unknown', () => {
  assert.deepEqual(quranFace(catalog, 'uthmani-amiri'), { family: 'Amiri Quran', draw: null });
  assert.deepEqual(quranFace(catalog, 'gone'), { family: 'Scheherazade New', draw: null });
  assert.deepEqual(plainFace(catalog), { family: 'Scheherazade New', draw: null });
  assert.deepEqual(quranFace(null, 'uthmani-madinah'), { family: 'Scheherazade New', draw: null });
  const newer = { mushafStyles: [catalog.mushafStyles[0], { id: 'x', family: 'X', coding: 'later' }], codings: {} };
  assert.deepEqual(quranFace(newer, 'x'), { family: 'Scheherazade New', draw: null });
  assert.equal(codeText([], 'قُلْ'), 'قُلْ');
});

test('both apps start with the catalog\'s default, and the Madinah font is drawn as large as it', () => {
  assert.equal(DEFAULT_SETTINGS.mushafStyle, catalog.defaults.mushafStyle);
  assert.deepEqual(catalog.mushafStyles.map((m) => m.id), ['uthmani-madinah', 'uthmani-scheherazade', 'uthmani-amiri']);
  const css = readFileSync(new URL('../../static/css/app.css', import.meta.url), 'utf8');
  const adjust = css.match(/kfgqpc_hafs\.ttf[^}]*size-adjust: (\d+)%/)[1];
  assert.equal(Number(adjust), Math.round(catalog.mushafStyles[0].scale * 100));
});

test('no view puts words of the Qur\'an in the page by itself', () => {
  const dir = new URL('../../static/js/views/', import.meta.url);
  for (const file of readdirSync(dir)) {
    if (!file.endsWith('.js') || file === 'quranText.js') continue;
    const code = readFileSync(new URL(file, dir), 'utf8');
    code.split('\n').forEach((line, i) => {
      if (/(contentWords|\bws\[i\]|\bw)\S*\.text\b/.test(line) && !/setQuran|quranText|aria-label/.test(line)) assert.fail(`${file}:${i + 1} shows a word without quranText`);
    });
  }
});
