// Links to a surah or an ayah (core/ayahLink.js): learnedayahs.com/12 and /67/12.
import test from 'node:test';
import assert from 'node:assert/strict';
import { parseAyahLink } from '../../static/js/core/ayahLink.js';

const link = (address) => parseAyahLink(address.split('/').filter(Boolean));

test('a surah, or an ayah of it', () => {
  assert.deepEqual(link('/12'), { surah: 12, ayah: 1, wrong: null });
  assert.deepEqual(link('/67/12'), { surah: 67, ayah: 12, wrong: null });
  assert.deepEqual(link('/067/012/'), { surah: 67, ayah: 12, wrong: null });
  assert.deepEqual(link('/2/286'), { surah: 2, ayah: 286, wrong: null });
  assert.deepEqual(link('/114/6'), { surah: 114, ayah: 6, wrong: null });
});

test('a number the Qur\'an does not have is said, and an ayah too far leads to the surah', () => {
  for (const address of ['/0', '/115', '/99999/1']) assert.equal(link(address).wrong, 'surah', address);
  for (const address of ['/67/0', '/67/31', '/67/x', '/67/-1']) assert.deepEqual(link(address), { surah: 67, ayah: 1, wrong: 'ayah' }, address);
});

test('the app\'s own addresses are no such links', () => {
  for (const address of ['', '/player', '/surah/36', '/12a', '/-1']) assert.equal(link(address), null, address);
});
