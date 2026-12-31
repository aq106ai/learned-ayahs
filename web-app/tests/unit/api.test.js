// Whether the site has a server (services/api.js), and the theme before main.js.

import assert from 'node:assert/strict';
import { beforeEach, test } from 'node:test';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

const stored = new Map();
globalThis.localStorage = { getItem: (k) => stored.get(k) ?? null, setItem: (k, v) => stored.set(k, v), removeItem: (k) => stored.delete(k) };
const HEALTH = { ok: true, audioProxy: true };
let answer;
let signal;
let sent;
globalThis.fetch = (url, options) => {
  signal = options.signal;
  sent = options;
  return answer();
};
const says = (status, body) => async () => ({ ok: status < 400, status, json: async () => { if (body === undefined) throw new SyntaxError('html'); return body; } });

const { api, probeServer } = await import('../../static/js/services/api.js');

beforeEach(() => stored.clear());

test('a server known from before is still there while it is out of order or too busy; a 404 is a host without one', async () => {
  for (const [status, here] of [[429, true], [500, true], [503, true], [404, false], [403, false]]) {
    stored.set('la:v1:server', JSON.stringify(HEALTH));
    answer = says(status);
    const { available, reachable } = await probeServer();
    assert.deepEqual([available, reachable], [here, false], String(status));
  }
  stored.clear();
  answer = says(503);
  assert.deepEqual(await probeServer(), { available: false, reachable: false });
});

test('a site without a server asks it once, and nothing else', async () => {
  let asked = 0;
  answer = async () => { asked++; return says(404)(); };
  assert.deepEqual(await probeServer(), { available: false, reachable: false });
  assert.deepEqual([asked, stored.size], [1, 0]);
});

test('the first visit asks, and gives up on a server that hangs', async () => {
  answer = says(200, HEALTH);
  assert.equal((await probeServer()).reachable, true);
  assert.ok(signal instanceof AbortSignal);
  stored.clear();
  answer = async () => { throw new DOMException('timed out', 'TimeoutError'); };
  assert.equal((await probeServer()).available, false);
});

test('a browser too old to give up in time still finds the server', async () => {
  const { timeout } = AbortSignal;
  AbortSignal.timeout = undefined;
  try {
    answer = says(200, HEALTH);
    assert.equal((await probeServer()).reachable, true);
  } finally {
    AbortSignal.timeout = timeout;
  }
});

test('what is saved as the page goes is still sent once it is gone', async () => {
  answer = says(200, {});
  await api('PUT', 'data', { progress: { lastGlobalId: 5 } }, { leaving: true });
  assert.equal(sent.keepalive, true);
  await api('PUT', 'data', { changes: 'x'.repeat(70_000) }, { leaving: true });
  assert.equal(sent.keepalive, undefined, 'too much for that');
  await api('PUT', 'data', {});
  assert.equal(sent.keepalive, undefined);
});

test('the page opens in the saved theme of whoever is on this device', () => {
  const code = readFileSync(new URL('../../static/js/themeFirst.js', import.meta.url), 'utf8');
  const opens = () => {
    const document = { documentElement: { dataset: {} }, querySelector: () => null };
    vm.runInNewContext(code, { document, localStorage: globalThis.localStorage, JSON, matchMedia: () => ({ matches: false }) });
    return document.documentElement.dataset.theme;
  };
  const dark = JSON.stringify({ settings: { theme: 'DARK' } });
  assert.equal(opens(), 'light');
  stored.set('la:v1:user:x', dark);
  stored.set('la:v1:session', JSON.stringify({ id: 'x' }));
  assert.equal(opens(), 'dark');
  stored.clear();
  stored.set('la:v1:guest', dark);
  assert.equal(opens(), 'dark');
});
