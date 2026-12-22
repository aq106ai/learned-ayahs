// The service worker is a classic script with no imports, so it repeats two names that
// core/reciteEngine.js decides. A mismatch would delete the student's model on every update, or
// keep serving an old engine after a new one ships.

import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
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
