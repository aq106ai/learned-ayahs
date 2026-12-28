// The service worker is a classic script with no imports, so it repeats two names that
// core/reciteEngine.js decides. A mismatch would delete the student's model on every update, or
// keep serving an old engine after a new one ships.

import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { REMOTE } from '../../static/js/core/reciters.js';
import { ENGINE_BYTES, ENGINE_VERSION, MODELS, MODEL_CACHE } from '../../static/js/core/reciteEngine.js';

const read = (path) => readFileSync(new URL(`../../static/${path}`, import.meta.url));
const sw = read('sw.js').toString();
const constant = (name) => sw.match(new RegExp(`const ${name} = '([^']+)'`))?.[1];

test('the service worker names the same engine and model cache as the app', () => {
  assert.equal(constant('ENGINE'), ENGINE_VERSION);
  assert.equal(constant('RECITE_CACHE'), MODEL_CACHE);
});

/** Runs sw.js against a fake Cache Storage and returns the caches left after `activate`. */
async function keptAfterUpdate(names) {
  const listeners = {};
  const left = new Set(names);
  const self = { addEventListener: (type, fn) => { listeners[type] = fn; }, clients: { claim: async () => {} }, location: { origin: 'https://app' } };
  const caches = { keys: async () => [...left], delete: async (name) => left.delete(name) };
  new Function('self', 'caches', sw)(self, caches);
  let work;
  listeners.activate({ waitUntil: (p) => { work = p; } });
  await work;
  return [...left];
}

test('an update keeps the downloaded model and drops an older engine', async () => {
  const kept = await keptAfterUpdate([MODEL_CACHE, 'la-recite-engine-old', `la-recite-engine-${ENGINE_VERSION}`, 'la-content-v1', 'la-shell-v0']);
  assert.deepEqual(kept.sort(), ['la-content-v1', `la-recite-engine-${ENGINE_VERSION}`, MODEL_CACHE].sort());
});

test('what the student is told about the download matches the files', () => {
  const files = ['tilawa.js', 'ort-wasm-simd-threaded.wasm', 'ref-v3.json'];
  assert.equal(files.reduce((n, f) => n + read(`js/lib/recite/${f}`).length, 0), ENGINE_BYTES);
  for (const m of Object.values(MODELS)) {
    assert.match(m.sha256, /^[0-9a-f]{64}$/);
    assert.ok(m.bytes > 20e6);
  }
});

// -- audio saved for offline --------------------------------------------------------------------

/** Asks sw.js for `url` while offline, with `saved` in the audio cache; null when it leaves the request alone. */
async function offlineAnswer(url, { saved = {}, range, mode = 'no-cors', scope = 'https://learnedayahs.com/' } = {}) {
  const listeners = {};
  const self = { addEventListener: (type, fn) => { listeners[type] = fn; }, location: { origin: 'https://learnedayahs.com', href: `${scope}sw.js` } };
  const cache = { match: async (key) => (saved[key] ? new Response(saved[key], { headers: { 'Content-Type': 'audio/mpeg' } }) : undefined) };
  const caches = { open: async (name) => (name === 'la-audio-v1' ? cache : { match: async () => undefined }), match: async () => undefined };
  const fetch = async () => { throw new TypeError('offline'); };
  new Function('self', 'caches', 'fetch', sw)(self, caches, fetch);
  let answer = null;
  const request = { url, method: 'GET', mode, headers: new Headers(range ? { Range: range } : {}) };
  listeners.fetch({ request, respondWith: (p) => { answer = p; } });
  return answer;
}

test('the service worker knows every site the audio comes from', () => {
  const sites = [...sw.match(/const AUDIO_SITES = \[([^\]]+)\]/)[1].matchAll(/'([^']+)'/g)].map((m) => m[1]);
  assert.deepEqual(sites.sort(), Object.values(REMOTE).map((url) => new URL(url).origin).sort());
});

const recitation = 'https://everyayah.com/data/MaherAlMuaiqly128kbps/112001.mp3';
const wordClip = 'https://audio.qurancdn.com/wbw/112_001_001.mp3';
const own = 'https://learnedayahs.com/audio/everyayah/MaherAlMuaiqly128kbps/112001.mp3';

for (const url of [recitation, wordClip, own]) {
  test(`saved audio is played offline: ${new URL(url).host}`, async () => {
    const saved = { [url]: '0123456789' };
    const whole = await offlineAnswer(url, { saved });
    assert.equal(whole?.status, 200, 'answered from what was saved');
    assert.equal(await whole.text(), '0123456789');
    // Browsers ask for audio in parts; Safari begins with two bytes.
    for (const [range, body, contentRange] of [
      ['bytes=0-', '0123456789', 'bytes 0-9/10'],
      ['bytes=0-1', '01', 'bytes 0-1/10'],
      ['bytes=4-6', '456', 'bytes 4-6/10'],
      ['bytes=7-99', '789', 'bytes 7-9/10'],
      ['bytes=-3', '789', 'bytes 7-9/10'],
    ]) {
      const part = await offlineAnswer(url, { saved, range });
      assert.deepEqual([part.status, await part.text(), part.headers.get('Content-Range')], [206, body, contentRange], range);
      assert.equal(part.headers.get('Content-Type'), 'audio/mpeg');
    }
    const past = await offlineAnswer(url, { saved, range: 'bytes=10-' });
    assert.deepEqual([past.status, past.headers.get('Content-Range')], [416, 'bytes */10']);
  });
}

test('audio that was not saved, and every other site, is left to the network', async () => {
  await assert.rejects(offlineAnswer(recitation), /offline/);
  for (const url of ['https://api.quran.com/api/v4/x', 'https://everyayah.com.example/data/a.mp3', 'https://raw.githubusercontent.com/a.jpg']) {
    assert.equal(await offlineAnswer(url), null, url);
  }
});

test('a link to an ayah opens the app there, also offline and below another address', async () => {
  const opens = async (url, options) => (await offlineAnswer(url, { mode: 'navigate', ...options }))?.headers.get('Location') ?? null;
  assert.equal(await opens('https://learnedayahs.com/67/12'), 'https://learnedayahs.com/#/67/12');
  assert.equal(await opens('https://learnedayahs.com/12/'), 'https://learnedayahs.com/#/12');
  const scope = 'https://learnedayahs.com/app/';
  assert.equal(await opens('https://learnedayahs.com/app/12?a=1', { scope }), 'https://learnedayahs.com/app/#/12');
  // Only the page itself, and only these addresses.
  assert.notEqual((await offlineAnswer('https://learnedayahs.com/12')).status, 302);
  for (const path of ['', 'surah/36', '12a', 'js/12']) assert.equal((await offlineAnswer(`https://learnedayahs.com/${path}`, { mode: 'navigate' }))?.status === 302, false, path);
});
