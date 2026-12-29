// Whether the site has a server (services/api.js), as accounts on AWS answer it, and the theme before main.js.

import assert from 'node:assert/strict';
import { beforeEach, test } from 'node:test';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

const stored = new Map();
globalThis.localStorage = { getItem: (k) => stored.get(k) ?? null, setItem: (k, v) => stored.set(k, v), removeItem: (k) => stored.delete(k) };
const HEALTH = { ok: true, accounts: { kind: 'email', region: 'us-east-1', clientId: 'c' } };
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
const known = () => stored.set('la:v1:server', JSON.stringify(HEALTH));
const signedIn = () => { known(); stored.set('la:v1:tokens', JSON.stringify({ id: 'x' })); };

beforeEach(() => stored.clear());

test('someone signed in stays so whatever the server says while it is out of order or too busy', async () => {
  for (const status of [404, 403, 429, 500, 503]) {
    signedIn();
    answer = says(status);
    const { available, reachable, accounts } = await probeServer();
    assert.deepEqual([available, reachable, accounts?.kind], [true, false, 'email'], String(status));
  }
});

test('a guest does not wait for the server once it is known, and the next visit hears if its accounts are gone', async () => {
  known();
  answer = () => new Promise(() => {}); // never
  assert.equal((await probeServer()).available, true);
  answer = says(404);
  await probeServer();
  await new Promise((resolve) => { setImmediate(resolve); });
  assert.equal(stored.has('la:v1:server'), false);
  assert.deepEqual(await probeServer(), { available: false, reachable: false });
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

test('the page opens in the saved theme of whoever is on this device, signed in by email too', () => {
  const code = readFileSync(new URL('../../static/js/themeFirst.js', import.meta.url), 'utf8');
  const opens = () => {
    const document = { documentElement: { dataset: {} }, querySelector: () => null };
    vm.runInNewContext(code, { document, localStorage: globalThis.localStorage, JSON, matchMedia: () => ({ matches: false }) });
    return document.documentElement.dataset.theme;
  };
  const dark = JSON.stringify({ settings: { theme: 'DARK' } });
  assert.equal(opens(), 'light');
  stored.set('la:v1:user:x', dark);
  stored.set('la:v1:tokens', JSON.stringify({ id: 'x' }));
  assert.equal(opens(), 'dark');
  stored.clear();
  stored.set('la:v1:guest', dark);
  assert.equal(opens(), 'dark');
});

test('someone signed in starts from their own copy when the server is slow to answer', async () => {
  signedIn();
  answer = () => new Promise(() => {}); // never
  const before = Date.now();
  const { available, accounts } = await probeServer();
  assert.ok(Date.now() - before < 3000);
  assert.deepEqual([available, accounts.kind], [true, 'email']);
});
