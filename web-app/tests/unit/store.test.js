// Two devices on one account (state/store.js), against a stand-in for server.py's /api/data.

import assert from 'node:assert/strict';
import { beforeEach, test } from 'node:test';

const account = { learned: [], bookmarks: [], settings: {}, progress: {}, revision: 0, updatedAt: null };
let server;
let online;
let signedOut; // the session has ended on the server
let user; // who signs in
let oldServer; // from before the pins
let storages;

/** As save_data in server.py (tests/test_server.py holds it to the same answers). */
function put(body) {
  const { changes = {}, ...whole } = body;
  const { bookmarks, ...fields } = structuredClone(whole);
  Object.assign(server, fields);
  const { add = [], remove = [] } = changes.learned ?? {};
  server.learned = [...new Set([...server.learned.filter((id) => !remove.includes(id)), ...add])].sort((a, b) => a - b);
  let pins = matchBookmarks(server.pins ?? {}, bookmarks ?? server.bookmarks);
  if (changes.bookmarks) pins = followBookmarks(pins, changes.bookmarks);
  if (changes.pins && !oldServer) pins = applyPinChanges(pins, changes.pins);
  server.bookmarks = pinnedAyahs(pins);
  if (!oldServer) server.pins = pins;
  Object.assign(server.settings, changes.settings);
  server.revision += 1;
  server.updatedAt = 'now';
}

globalThis.fetch = async (url, { method, body }) => {
  if (!online) throw new TypeError('offline');
  if (signedOut && url === 'api/data') return { ok: false, status: 401, json: async () => ({ error: 'not_authenticated' }) };
  if (signedOut && url === 'api/auth/me') return { ok: true, status: 200, json: async () => ({ user: null, registrationOpen: false }) };
  if (url === 'api/data' && method === 'PUT') put(JSON.parse(body));
  const answer = url === 'api/data' ? structuredClone(server) : { user, registrationOpen: false };
  await new Promise((resolve) => { setTimeout(resolve, 5); });
  return { ok: true, status: 200, json: async () => answer };
};

const { applyPinChanges, followBookmarks, matchBookmarks, pinnedAyahs } = await import('../../static/js/core/pins.js');
const { Store } = await import('../../static/js/state/store.js');
const { emailAuth } = await import('../../static/js/services/emailAuth.js');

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
  // Each device has its own storage, whichever of them was opened last.
  for (const name of ['persistLocal', 'loadLocal', 'takeInSaved', 'writeProfile']) {
    const method = store[name]?.bind(store);
    if (method) store[name] = (...args) => { use(); return method(...args); };
  }
  store.scheduleSave = () => {}; // the tests say when
  await store.init({ available: true, reachable: online });
  return store;
}

/** A pin put on an ayah, or every pin taken off it. */
const toggleBookmark = (store, ayah) => {
  const here = store.listPins(ayah);
  if (here.length) here.forEach((pin) => store.removePin(pin.id));
  else store.addPin(ayah);
};
const ids = (set) => [...set].sort((a, b) => a - b);

beforeEach(() => {
  server = { ...structuredClone(account), learned: [1, 2, 3], bookmarks: [7], revision: 1, updatedAt: 'then' };
  online = true;
  signedOut = false;
  oldServer = false;
  user = { id: 1, displayName: 'A' };
  storages = {};
});

test('marks and unmarks made on two devices at once all survive', async () => {
  const a = await device('a');
  const b = await device('b');
  a.toggleLearned(10);
  a.toggleLearned(1);
  toggleBookmark(a, 8);
  a.setSetting('theme', 'LIGHT');
  b.toggleLearned(20);
  b.toggleLearned(2);
  toggleBookmark(b, 7);
  b.setSetting('wordView', true);
  await a.flush();
  await b.flush();
  await a.pull();
  for (const s of [a, b]) {
    assert.deepEqual(ids(s.learned), [3, 10, 20]);
    assert.deepEqual(pinnedAyahs(s.pins), [8]);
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

// -- tabs of one browser: one storage, a copy of it in each -----------------------------------

const GUEST = 'la:v1:guest';

/** One browser. `asleep` tabs hear nothing of the others' writes, as a page the phone has frozen. */
function oneBrowser(profile = {}) {
  const data = new Map([[GUEST, JSON.stringify({ v: 2, ...profile })]]);
  const tabs = [];
  globalThis.localStorage = {
    getItem: (k) => data.get(k) ?? null,
    setItem: (k, v) => {
      if (data.get(k) === v) return; // as a browser: no event for the same value
      data.set(k, v);
      const from = globalThis.localStorage.writer;
      for (const tab of tabs) if (tab !== from && !tab.asleep) tab.waiting.push(k);
    },
    removeItem: (k) => data.delete(k),
  };
  return {
    data,
    async open({ asleep = false, server: at = { available: false } } = {}) {
      const store = new Store();
      Object.assign(store, { asleep, waiting: [], heard: [], scheduleSave: () => {} });
      store.on((what) => store.heard.push(what));
      await store.init(at);
      store.heard.length = 0;
      tabs.push(store);
      return store;
    },
    /** What `tab` does, and then the others hearing of it. */
    act(tab, fn) {
      globalThis.localStorage.writer = tab;
      fn(tab);
      globalThis.localStorage.writer = null;
      for (const other of tabs) for (const key of other.waiting.splice(0)) other.catchUp?.(key);
    },
  };
}

for (const asleep of [false, true]) {
  const how = asleep ? 'asleep meanwhile' : 'awake';
  test(`a tab opened earlier does not undo what a newer one marked (${how})`, async () => {
    const browser = oneBrowser();
    const older = await browser.open({ asleep });
    const newer = await browser.open();
    browser.act(newer, (s) => s.addLearned([1, 2, 3, 4, 5, 6, 7]));
    browser.act(newer, (s) => toggleBookmark(s, 9));
    browser.act(older, (s) => s.setLastGlobalId(50)); // it only moved to its next ayah
    for (const s of [older, await browser.open()]) {
      assert.deepEqual(ids(s.learned), [1, 2, 3, 4, 5, 6, 7]);
      assert.deepEqual(pinnedAyahs(s.pins), [9]);
    }
  });

  test(`marks, unmarks, bookmarks and settings from two tabs all hold (${how})`, async () => {
    const browser = oneBrowser({ learned: [1, 2, 3], bookmarks: [7, 8] });
    const a = await browser.open({ asleep });
    const b = await browser.open({ asleep });
    browser.act(a, (s) => s.toggleLearned(1));
    browser.act(a, (s) => toggleBookmark(s, 7));
    browser.act(b, (s) => s.toggleLearned(20));
    browser.act(b, (s) => s.removeLearned([2]));
    browser.act(b, (s) => toggleBookmark(s, 9));
    browser.act(b, (s) => s.setSetting('theme', 'DARK'));
    browser.act(a, (s) => s.toggleLearned(10));
    browser.act(a, (s) => s.setSetting('tapToAdvance', false));
    browser.act(b, (s) => s.setLastGlobalId(50));
    const again = await browser.open();
    assert.deepEqual(ids(again.learned), [3, 10, 20]);
    assert.deepEqual(pinnedAyahs(again.pins), [8, 9]);
    assert.equal(again.settings.theme, 'DARK');
    assert.equal(again.settings.tapToAdvance, false);
  });

  test(`a list cleared in one tab is not brought back by another (${how})`, async () => {
    const browser = oneBrowser({ learned: [1, 2, 3], bookmarks: [7] });
    const older = await browser.open({ asleep });
    const newer = await browser.open();
    browser.act(newer, (s) => s.setLearnedIds([]));
    browser.act(newer, (s) => toggleBookmark(s, 7));
    browser.act(older, (s) => s.setLastGlobalId(50));
    const again = await browser.open();
    assert.deepEqual([ids(again.learned), pinnedAyahs(again.pins)], [[], []]);
  });
}

test('a tab shows what another marked at once, and is not disturbed by its place in the Qur\'an', async () => {
  const browser = oneBrowser();
  const a = await browser.open();
  const b = await browser.open();
  browser.act(a, (s) => s.addLearned([5]));
  assert.ok(b.isLearned(5));
  assert.deepEqual(b.heard, ['all']);
  b.heard.length = 0;
  browser.act(a, (s) => s.setLastGlobalId(60));
  assert.deepEqual(b.heard, []);
});

test('a page from before the tabs worked together, still open, unmarks nothing', async () => {
  const browser = oneBrowser();
  const tab = await browser.open();
  browser.act(tab, (s) => s.addLearned([1, 2, 3]));
  // That page writes its whole old copy, with the one mark made in it.
  browser.act(null, () => globalThis.localStorage.setItem(GUEST, JSON.stringify({ learned: [9], bookmarks: [], settings: {}, progress: {} })));
  for (const s of [tab, await browser.open()]) assert.deepEqual(ids(s.learned), [1, 2, 3, 9]);
});

test('someone who comes back with a list saved before the tabs worked together can take ayahs off it at once', async () => {
  const old = { learned: [1, 2, 3, 4], bookmarks: [7, 8], settings: { theme: 'DARK' }, progress: { lastGlobalId: 3 } };
  const cases = [
    [(s) => s.toggleLearned(2), [1, 3, 4], [7, 8]],
    [(s) => s.removeLearned([1, 2]), [3, 4], [7, 8]],
    [(s) => s.setLearnedIds([]), [], [7, 8]],
    [(s) => toggleBookmark(s, 7), [1, 2, 3, 4], [8]],
  ];
  for (const full of [false, true]) {
    for (const [change, learned, bookmarks] of cases) {
      const browser = oneBrowser({ ...old, v: undefined });
      const tab = await browser.open();
      const { setItem } = globalThis.localStorage;
      if (full) globalThis.localStorage.setItem = () => { throw new Error('QuotaExceededError'); };
      browser.act(tab, change);
      browser.act(tab, (s) => s.setLastGlobalId(50));
      assert.deepEqual([ids(tab.learned), pinnedAyahs(tab.pins)], [learned, bookmarks], `${change}, storage full: ${full}`);
      globalThis.localStorage.setItem = setItem;
      browser.act(tab, (s) => s.setLastGlobalId(51));
      const again = await browser.open();
      assert.deepEqual([ids(again.learned), pinnedAyahs(again.pins), again.settings.theme], [learned, bookmarks, 'DARK']);
    }
  }
});

test('two tabs on one account keep and send each other\'s changes, and undo nothing done elsewhere', async () => {
  const browser = oneBrowser();
  const at = { available: true, reachable: true };
  const a = await browser.open({ asleep: true, server: at });
  const b = await browser.open({ asleep: true, server: at });
  a.toggleLearned(10);
  await a.flush();
  server.learned = [1, 2, 3]; // 10 is unmarked on the phone
  b.setLastGlobalId(50);
  await b.flush();
  assert.deepEqual(server.learned, [1, 2, 3], 'the older tab did not mark it again');
  assert.deepEqual(ids(b.learned), [1, 2, 3]);
  online = false;
  a.toggleLearned(11);
  b.toggleLearned(1);
  await a.flush();
  online = true;
  await b.flush(); // for both of them: the other may be closed by now
  assert.deepEqual(server.learned, [2, 3, 11]);
  await a.pull();
  assert.deepEqual(ids(a.learned), [2, 3, 11]);
  assert.equal(a.dirty.size, 0);
});

test('storage that is full loses nothing marked in this visit', async () => {
  const browser = oneBrowser({ learned: [1] });
  const tab = await browser.open();
  const { setItem } = globalThis.localStorage;
  globalThis.localStorage.setItem = () => { throw new Error('QuotaExceededError'); };
  tab.toggleLearned(2);
  tab.toggleLearned(1);
  tab.toggleLearned(3);
  assert.deepEqual(ids(tab.learned), [2, 3]);
  globalThis.localStorage.setItem = setItem;
  tab.setLastGlobalId(50);
  assert.deepEqual(ids((await browser.open()).learned), [2, 3]);
});

test('a tab still open does not write back the copy that signing out in another removed', async () => {
  const browser = oneBrowser();
  const at = { available: true, reachable: true };
  const a = await browser.open({ server: at });
  const b = await browser.open({ server: at });
  a.toggleLearned(10);
  assert.ok(browser.data.has('la:v1:user:1'));
  await a.signOut();
  b.catchUp('la:v1:user:1');
  assert.equal(browser.data.has('la:v1:user:1'), false);
});

// -- a session that ends by itself -------------------------------------------------------------

test('what was marked offline outlives a session that ended meanwhile, and goes to the account at the next sign-in', async () => {
  const a = await device('a');
  online = false;
  a.toggleLearned(10);
  a.toggleLearned(1);
  toggleBookmark(a, 8);
  a.noteMistake({ id: 3, word: 0, kind: 'missed' });
  await a.flush();
  online = true;
  signedOut = true;
  const heard = [];
  a.on((what) => heard.push(what));
  await a.reconnect();
  assert.equal(a.user, null);
  assert.ok(heard.includes('ended'), 'the app can say so');
  assert.deepEqual(ids(a.learned), [], 'the account\'s list is not left for the next person');
  assert.equal(storages.a.has('la:v1:user:1'), false);
  server.learned = [1, 2, 3, 30]; // marked on another device meanwhile
  signedOut = false;
  await a.signIn('a', 'b');
  assert.deepEqual(server.learned, [2, 3, 10, 30]);
  assert.deepEqual(ids(a.learned), [2, 3, 10, 30]);
  assert.deepEqual(server.bookmarks, [7, 8]);
  assert.equal(a.mistakes.length, 1);
  assert.equal(storages.a.has('la:v1:unsaved:user:1'), false);
  assert.equal(a.syncState, 'synced');
});

test('the same when the app was closed, and the session had ended by the next start', async () => {
  const a = await device('a');
  online = false;
  a.toggleLearned(10);
  online = true;
  signedOut = true;
  const again = await device('a');
  assert.equal(again.user, null);
  signedOut = false;
  await again.signIn('a', 'b');
  assert.deepEqual(server.learned, [1, 2, 3, 10]);
});

test('two sessions that ended, one after the other, leave the later choice', async () => {
  const a = await device('a');
  const endsAfter = async (...marks) => {
    marks.forEach((id) => a.toggleLearned(id));
    signedOut = true;
    await a.flush();
    signedOut = false;
    await a.signIn('a', 'b');
  };
  await endsAfter(10, 1);
  await endsAfter(10, 20);
  assert.deepEqual(server.learned, [2, 3, 20]);
  // Both before anything reached the account: the second is put on top of the first.
  storages.a.set('la:v1:unsaved:user:1', JSON.stringify({ learned: { add: [50, 51], remove: [2] } }));
  a.toggleLearned(51);
  a.toggleLearned(51);
  a.toggleLearned(3);
  signedOut = true;
  await a.flush();
  assert.deepEqual(JSON.parse(storages.a.get('la:v1:unsaved:user:1')).learned, { add: [50, 51], remove: [2, 3] });
  signedOut = false;
  await a.signIn('a', 'b');
  assert.deepEqual(server.learned, [20, 50, 51]);
});

test('signing out after the session had ended leaves the guest\'s own list alone', async () => {
  storages.a = new Map([['la:v1:guest', JSON.stringify({ v: 2, learned: [40, 41] })]]);
  const a = await device('a');
  a.toggleLearned(10);
  signedOut = true;
  await a.signOut();
  assert.equal(a.user, null);
  assert.deepEqual(ids(a.learned), [40, 41]);
  assert.deepEqual(ids((await device('a')).learned), [40, 41]);
});

test('signing out on purpose leaves nothing of the account on the device', async () => {
  const a = await device('a');
  online = false;
  a.toggleLearned(10);
  a.noteMistake({ id: 3, word: 0, kind: 'missed' });
  await a.signOut();
  assert.deepEqual([...storages.a.keys()].filter((key) => /user:/.test(key)), []);
});

test('signing in where another tab is signed in to the same account keeps what that tab has not saved', async () => {
  const browser = oneBrowser();
  const guest = await browser.open();
  const other = await browser.open({ server: { available: true, reachable: true } });
  other.toggleLearned(10);
  await guest.signIn('a', 'b');
  assert.deepEqual(server.learned, [1, 2, 3, 10]);
  await other.flush();
  assert.deepEqual([server.learned, ids(other.learned)], [[1, 2, 3, 10], [1, 2, 3, 10]]);
});

test('the next person to make an account on this browser is asked about the list the last one started from', async () => {
  const browser = oneBrowser({ learned: [5, 6], bookmarks: [9] });
  const page = await browser.open();
  server = structuredClone(account);
  let result = await page.signIn('a', 'b');
  assert.deepEqual([result.accountIsNew, server.learned, server.bookmarks], [true, [5, 6], [9]]);
  await page.signOut();
  assert.deepEqual(ids(page.learned), [5, 6], 'the guest keeps it');
  const first = server;
  server = structuredClone(account);
  user = { id: 2, displayName: 'B' };
  result = await page.signIn('b', 'b');
  assert.deepEqual([ids(page.learned), pinnedAyahs(page.pins), server.learned, server.bookmarks], [[], [], [], []]);
  assert.deepEqual([result.accountIsNew, ids(result.guestLearned)], [false, [5, 6]], 'so the page asks');
  assert.deepEqual(first.learned, [5, 6]);
});

test('moving through the Qur\'an saves now and then, not at every ayah; a mark still saves at once', async (t) => {
  const a = await device('a');
  delete a.scheduleSave; // the real one
  t.mock.timers.enable({ apis: ['setTimeout'] });
  let saves = 0;
  a.flush = async () => { saves++; };
  for (let id = 1; id <= 20; id++) {
    a.setLastGlobalId(id + 100);
    t.mock.timers.tick(9000); // 180 seconds in all
  }
  assert.ok(saves >= 4 && saves <= 6, `${saves} saves`);
  a.setLastGlobalId(200);
  a.toggleLearned(50);
  const before = saves;
  t.mock.timers.tick(600);
  assert.equal(saves, before + 1);
});

// -- signing in by email: what a page that closes, or a second tab, must not lose ------------------

const EMAIL = { available: true, reachable: true, accounts: { kind: 'email', region: 'r', clientId: 'c' } };
const TOKENS = 'la:v1:tokens';
const tokens = (id = 'x') => JSON.stringify({ id, email: `${id}@example.com`, access: 'a', refresh: 'r', until: Date.now() + 3600_000 });
const tick = (ms = 20) => new Promise((resolve) => { setTimeout(resolve, ms); });

test('a sign-in whose page closed before the list came is finished by the next start', async () => {
  const browser = oneBrowser({ learned: [5, 6] });
  browser.data.set(TOKENS, tokens());
  browser.data.set('la:v1:unsaved:user:x', JSON.stringify({ learned: { add: [9], remove: [1] } })); // marked offline, before the last session ended
  const page = await browser.open({ server: EMAIL });
  assert.equal(page.user.id, 'x');
  assert.deepEqual(ids(page.learned), [2, 3, 9]);
  assert.deepEqual(server.learned, [2, 3, 9]);
  assert.deepEqual([ids(page.arrival.guestLearned), page.arrival.accountIsNew], [[5, 6], false], 'to be offered, as after any sign-in');
  assert.equal((await browser.open({ server: EMAIL })).arrival, null, 'once');
});

test('a new account finished that way starts from what the browser had', async () => {
  server = structuredClone(account);
  const browser = oneBrowser({ learned: [5, 6] });
  browser.data.set(TOKENS, tokens());
  const page = await browser.open({ server: EMAIL });
  assert.deepEqual([ids(page.learned), server.learned, page.arrival.accountIsNew], [[5, 6], [5, 6], true]);
});

test('while the server cannot be reached the page stays the guest\'s, and still signed in for next time', async () => {
  const browser = oneBrowser({ learned: [5, 6] });
  browser.data.set(TOKENS, tokens());
  online = false;
  const page = await browser.open({ server: EMAIL });
  assert.deepEqual([page.user, ids(page.learned), browser.data.has(TOKENS)], [null, [5, 6], true]);
  online = true;
  assert.equal((await browser.open({ server: EMAIL })).user.id, 'x');
});

test('an ayah marked while that start is still waiting is offered too', async () => {
  const browser = oneBrowser({ learned: [5] });
  browser.data.set(TOKENS, tokens());
  const page = new Store();
  page.scheduleSave = () => {};
  page.server = EMAIL;
  emailAuth.use(EMAIL.accounts);
  page.loadLocal();
  const finishing = page.finishSignIn(emailAuth.user());
  page.toggleLearned(77);
  page.addPin(5, 'Morning');
  await finishing;
  assert.deepEqual(ids(page.arrival.guestLearned), [5, 77]);
  assert.deepEqual(page.arrival.guestPins, [{ ayah: 5, name: 'Morning' }], 'and pins');
});

test('a second tab follows when somebody signs in in the first', async () => {
  const browser = oneBrowser({ learned: [5] });
  const first = await browser.open({ server: EMAIL });
  const second = await browser.open({ server: EMAIL });
  browser.data.set(TOKENS, tokens());
  second.catchUp(TOKENS);
  await tick();
  assert.equal(second.user, null, 'not before the first tab is done');
  await first.enter({ id: 'x' });
  second.catchUp('la:v1:user:x');
  await tick();
  assert.equal(second.user.id, 'x');
  second.toggleLearned(20);
  await second.flush();
  assert.deepEqual(server.learned, [1, 2, 3, 20]);
  assert.deepEqual(JSON.parse(browser.data.get(GUEST)).learned, [5]);
});

test('a start shows this device\'s copy when the account\'s answer is slow, and takes the answer in later', async () => {
  const browser = oneBrowser();
  browser.data.set(TOKENS, tokens());
  await browser.open({ server: EMAIL });
  server.learned.push(30);
  const { fetch } = globalThis;
  let answer;
  globalThis.fetch = async (...args) => { await new Promise((resolve) => { answer = resolve; }); return fetch(...args); };
  try {
    const page = new Store();
    page.scheduleSave = () => {};
    const before = Date.now();
    await page.init(EMAIL);
    assert.ok(Date.now() - before < 3000);
    assert.deepEqual(ids(page.learned), [1, 2, 3]);
    page.toggleLearned(40); // meanwhile
    server.progress = { lastGlobalId: 5000 }; // from another device
    const heard = [];
    page.on((what) => heard.push(what));
    answer();
    await tick(50);
    assert.equal(page.progress.lastGlobalId, 5000);
    assert.equal(heard.at(-1), 'late', 'for the player to go there');
    assert.deepEqual(ids(page.learned), [1, 2, 3, 30, 40]);
  } finally {
    globalThis.fetch = fetch;
  }
});

test('the lists of Recite & review come along into an account started from this browser', async () => {
  server = structuredClone(account);
  const browser = oneBrowser({ learned: [5] });
  const page = await browser.open({ server: EMAIL });
  page.noteMistake({ id: 5, word: 1, kind: 'missed' });
  page.noteCheck({ id: 6, word: 0, kind: 'unclear' });
  browser.data.set(TOKENS, tokens());
  await page.enter(emailAuth.user());
  assert.deepEqual([page.mistakes.length, page.checks.length], [1, 1]);
  assert.ok(browser.data.has('la:v1:mistakes:user:x'));
});

// -- pins ------------------------------------------------------------------------------------

test('names and moves of pins from two devices meet in the account', async () => {
  const a = await device('a');
  const b = await device('b');
  const [{ id }] = a.listPins(); // the old bookmark, the same pin on both
  a.editPin(id, { name: 'Morning' });
  b.editPin(id, { ayah: 50 });
  const own = b.addPin(50, 'With Ali'); // a second one on that ayah
  await a.flush();
  await b.flush();
  await a.pull();
  for (const s of [a, b]) {
    assert.deepEqual([s.pins[id].ayah, s.pins[id].name, s.pins[own].name], [50, 'Morning', 'With Ali']);
    assert.equal(s.dirty.size, 0);
  }
  assert.deepEqual(server.bookmarks, [50]);
  a.removePin(id);
  b.editPin(id, { name: 'Too late' });
  await a.flush();
  await b.flush();
  assert.deepEqual(Object.keys(b.pins), [own]);
});

test('a device whose app knows only bookmarks keeps the names, and its own changes count', async () => {
  const a = await device('a');
  a.editPin('b7', { name: 'Morning', ayah: 60 });
  a.addPin(61, 'Evening');
  await a.flush();
  assert.deepEqual(server.bookmarks, [60, 61]);
  put({ changes: { bookmarks: { add: [7], remove: [61] } } });
  await a.pull();
  assert.deepEqual(a.listPins().map((p) => [p.ayah, p.name]), [[7, ''], [60, 'Morning']]);
});

test('a server from before the pins takes nothing away, and gets them once it knows them', async () => {
  oldServer = true;
  const a = await device('a');
  a.addPin(9, 'Morning');
  await a.flush();
  await a.pull();
  assert.deepEqual(a.listPins().map((p) => [p.ayah, p.name]), [[7, ''], [9, 'Morning']]);
  oldServer = false;
  await a.flush();
  assert.deepEqual(server.bookmarks, [7, 9]);
  assert.equal(a.dirty.size, 0);
});

test('a session that ended by itself keeps the pins of that time for the next sign-in', async () => {
  const a = await device('a');
  const id = a.addPin(9, 'Morning');
  signedOut = true;
  await a.flush();
  assert.deepEqual([a.user, a.pins], [null, {}]);
  signedOut = false;
  await a.signIn('a', 'b');
  assert.deepEqual(a.pins[id].name, 'Morning');
  assert.equal(server.pins[id].name, 'Morning');
});

test('a tab hears of a new name given in another', async () => {
  const browser = oneBrowser({ bookmarks: [7] });
  const a = await browser.open();
  const b = await browser.open();
  browser.act(a, (s) => s.editPin('b7', { name: 'Morning' }));
  assert.equal(b.pins.b7.name, 'Morning');
  assert.deepEqual(b.heard, ['all']);
});

test('a page from before the pins, still open, loses no name and still adds and removes', async () => {
  const browser = oneBrowser({ bookmarks: [7, 8] });
  const tab = await browser.open();
  browser.act(tab, (s) => s.editPin('b7', { name: 'Morning', ayah: 20 }));
  const oldPage = (change) => {
    const { pins, ...copy } = JSON.parse(browser.data.get(GUEST));
    change?.(copy);
    browser.act(null, () => globalThis.localStorage.setItem(GUEST, JSON.stringify(copy)));
  };
  const names = (s) => s.listPins().map((p) => [p.ayah, p.name]);
  oldPage(); // it only moved to its next ayah
  for (const s of [tab, await browser.open()]) assert.deepEqual(names(s), [[8, ''], [20, 'Morning']]);
  oldPage((copy) => { copy.bookmarks = [20, 30]; });
  for (const s of [tab, await browser.open()]) assert.deepEqual(names(s), [[20, 'Morning'], [30, '']]);
  browser.act(tab, (s) => s.removePin('b7'));
  oldPage((copy) => { delete copy.v; copy.bookmarks = []; }); // older still: it writes a list of its own, and removes nothing by it
  for (const s of [tab, await browser.open()]) assert.deepEqual(names(s), [[30, '']]);
});

test('undo puts pins back as they were, and an import adds only what is not there', async () => {
  const browser = oneBrowser({ bookmarks: [7] });
  const s = await browser.open();
  browser.act(s, () => {
    s.editPin('b7', { name: 'Morning' });
    const were = { b7: s.pins.b7 };
    s.removePin('b7');
    s.restorePins(were);
    s.addPins([{ ayah: 7, name: 'Morning' }, { ayah: 7, name: '' }, { ayah: 7, name: 'Evening' }, { ayah: 9, name: '' }, { ayah: 0, name: 'x' }]);
    s.addPins([{ ayah: 9 }, { ayah: 7, name: 'Evening' }]);
  });
  assert.deepEqual(s.listPins().map((p) => [p.ayah, p.name]), [[7, 'Morning'], [7, 'Evening'], [9, '']]);
});
