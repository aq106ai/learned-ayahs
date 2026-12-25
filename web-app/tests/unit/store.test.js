// Two devices on one account (state/store.js), against a stand-in for server.py's /api/data.

import assert from 'node:assert/strict';
import { beforeEach, test } from 'node:test';

const account = { learned: [], bookmarks: [], settings: {}, progress: {}, revision: 0, updatedAt: null };
let server;
let online;
let storages;

/** As save_data in server.py (tests/test_server.py holds it to the same answers). */
function put(body) {
  const { changes = {}, ...whole } = body;
  Object.assign(server, structuredClone(whole));
  for (const field of ['learned', 'bookmarks']) {
    const { add = [], remove = [] } = changes[field] ?? {};
    server[field] = [...new Set([...server[field].filter((id) => !remove.includes(id)), ...add])].sort((a, b) => a - b);
  }
  Object.assign(server.settings, changes.settings);
  server.revision += 1;
  server.updatedAt = 'now';
}

globalThis.fetch = async (url, { method, body }) => {
  if (!online) throw new TypeError('offline');
  if (url === 'api/data' && method === 'PUT') put(JSON.parse(body));
  const answer = url === 'api/data' ? structuredClone(server) : { user: { id: 1, displayName: 'A' }, registrationOpen: false };
  await new Promise((resolve) => { setTimeout(resolve, 5); });
  return { ok: true, status: 200, json: async () => answer };
};

const { Store } = await import('../../static/js/state/store.js');

/** A page on one of the devices; the same device again is that browser restarted. */
async function device(name) {
  storages[name] ??= new Map();
  const data = storages[name];
  const use = () => {
    globalThis.localStorage = { getItem: (k) => data.get(k) ?? null, setItem: (k, v) => data.set(k, v), removeItem: (k) => data.delete(k) };
  };
  use();
  const store = new Store();
  store.use = use;
  store.scheduleSave = () => {}; // the tests say when
  await store.init({ available: true, reachable: online });
  return store;
}

const ids = (set) => [...set].sort((a, b) => a - b);

beforeEach(() => {
  server = { ...structuredClone(account), learned: [1, 2, 3], bookmarks: [7], revision: 1, updatedAt: 'then' };
  online = true;
  storages = {};
});

test('marks and unmarks made on two devices at once all survive', async () => {
  const a = await device('a');
  const b = await device('b');
  a.toggleLearned(10);
  a.toggleLearned(1);
  a.toggleBookmark(8);
  a.setSetting('theme', 'LIGHT');
  b.toggleLearned(20);
  b.toggleLearned(2);
  b.toggleBookmark(7);
  b.setSetting('wordView', true);
  await a.flush();
  await b.flush();
  await a.pull();
  for (const s of [a, b]) {
    assert.deepEqual(ids(s.learned), [3, 10, 20]);
    assert.deepEqual(ids(s.bookmarks), [8]);
    assert.equal(s.settings.theme, 'LIGHT');
    assert.equal(s.settings.wordView, true);
    assert.equal(s.dirty.size, 0);
  }
  assert.deepEqual(server.learned, [3, 10, 20]);
});

test('changes made offline are kept over a restart, and added to those made elsewhere', async () => {
  await device('a');
  online = false;
  const a = await device('a');
  a.toggleLearned(10);
  a.toggleLearned(1);
  await a.flush();
  assert.equal(a.syncState, 'offline');
  online = true;
  const b = await device('b');
  b.toggleLearned(20);
  await b.flush();
  const again = await device('a'); // restarted before it could save
  assert.deepEqual(ids(again.learned), [2, 3, 10, 20]);
  assert.ok(again.dirty.has('learned'));
  await again.flush();
  assert.deepEqual(server.learned, [2, 3, 10, 20]);
});

test('a mark made while a save or a refresh is under way is not lost', async () => {
  const a = await device('a');
  a.toggleLearned(10);
  const saving = a.flush();
  a.toggleLearned(11);
  a.toggleLearned(2);
  await saving;
  assert.deepEqual(ids(a.learned), [1, 3, 10, 11]);
  await a.flush();
  assert.deepEqual(server.learned, [1, 3, 10, 11]);
  server.learned.push(30);
  const refreshing = a.pull();
  a.toggleLearned(12);
  await refreshing;
  await a.flush();
  assert.deepEqual(server.learned, [1, 3, 10, 11, 12, 30]);
  assert.deepEqual(ids(a.learned), server.learned);
});

test('the app hears of what another device changed when its own save brings it back', async () => {
  const a = await device('a');
  const heard = [];
  a.on((what) => heard.push(what));
  server.learned.push(30);
  a.setLastGlobalId(5);
  await a.flush();
  assert.ok(a.isLearned(30));
  assert.ok(heard.includes('all'));
});

test('an account nothing was saved to gets everything this browser had', async () => {
  server = structuredClone(account);
  globalThis.localStorage = { getItem: () => null, setItem: () => {}, removeItem: () => {} };
  const store = new Store();
  store.addLearned([5, 6]);
  store.setSetting('theme', 'LIGHT');
  const { accountIsNew } = await store.signIn('a', 'b');
  assert.equal(accountIsNew, true);
  assert.deepEqual(server.learned, [5, 6]);
  assert.equal(server.settings.theme, 'LIGHT');
  assert.equal(server.settings.reciter, 'MAHER_AL_MUAIQLY');
});

test('words to check are a list of their own, on this device only, and an old list of mistakes still loads', async () => {
  storages.a = new Map([['la:v1:mistakes:user:1', JSON.stringify([{ id: 5, word: 1, kind: 'missed' }, { id: 6, word: 0, kind: 'peeked', times: 3 }])]]);
  const a = await device('a');
  assert.deepEqual(a.mistakes.map((m) => [m.id, m.times]), [[5, 1], [6, 3]]);
  assert.deepEqual(a.checks, []);
  a.noteCheck({ id: 7, word: 2, kind: 'unclear' });
  a.noteCheck({ id: 7, word: 2, kind: 'partly' });
  a.noteCheck({ id: 5, word: 1, kind: 'partly' });
  assert.deepEqual(a.checks, [{ id: 7, word: 2, kind: 'partly', times: 2 }], 'one among the mistakes stays there');
  a.noteMistake({ id: 7, word: 2, kind: 'different' });
  assert.deepEqual([a.mistakes.length, a.checks.length], [3, 0], 'a mistake is no longer a word to check');
  for (let id = 100; id < 305; id++) a.noteCheck({ id, word: 0, kind: 'unclear' });
  assert.equal(a.checks.length, 200);
  assert.equal(a.mistakes.length, 3);
  await a.flush();
  assert.doesNotMatch(JSON.stringify(server), /unclear|checks|mistakes/);
  assert.equal((await device('a')).checks.length, 200, 'kept for the next time');
  a.use();
  a.clearChecks();
  assert.equal(storages.a.has('la:v1:checks:user:1'), false);
});
