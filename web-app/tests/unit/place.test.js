// Where someone was is kept: links, pins outside the learned list, a slow account (player/engine.js with state/store.js).
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import path from 'node:path';
import { beforeEach, test } from 'node:test';
import { ASSETS } from './helpers.js';

const kept = new Map();
globalThis.localStorage = { getItem: (k) => kept.get(k) ?? null, setItem: (k, v) => kept.set(k, v), removeItem: (k) => kept.delete(k) };
globalThis.Audio = class extends EventTarget {
  dataset = {}; paused = true; ended = false; currentTime = 0; duration = NaN; readyState = 1; error = null;
  play() { this.paused = false; this.dispatchEvent(new Event('playing')); return Promise.resolve(); }
  pause() { this.paused = true; this.dispatchEvent(new Event('pause')); }
  load() {}
};
globalThis.requestAnimationFrame = () => 0;
globalThis.document = { visibilityState: 'visible', baseURI: 'http://x/', documentElement: {} };
let account; // what the server has
let answer; // GET api/data waits for it
globalThis.fetch = async (url, { method, body } = {}) => {
  const json = (data) => new Response(JSON.stringify(data));
  if (String(url).startsWith('data/')) return new Response(readFileSync(path.join(ASSETS, String(url).slice(5))));
  if (url === 'api/auth/me') return json({ user: { id: 7 } });
  if (url === 'api/data' && method === 'PUT') {
    account = { ...account, ...JSON.parse(body), revision: account.revision + 1 };
    return json(account);
  }
  if (url === 'api/data') { await answer; return json(account); }
  throw new TypeError('offline');
};

const { Store } = await import('../../static/js/state/store.js');
const { PlayerEngine } = await import('../../static/js/player/engine.js');
const { PlaybackMode, RepeatMode, surahAyahToGlobal: id } = await import('../../static/js/core/quran.js');

const list = Array.from({ length: 21 }, (_, i) => id(2, 90 + i));
const saved = (learned, at, settings = {}) => ({ learned, bookmarks: [], settings, progress: { lastGlobalId: at } });
const seed = (...args) => kept.set('la:v1:guest', JSON.stringify(saved(...args)));
/** The page opened, or reloaded. */
function open(store = new Store()) {
  store.scheduleSave = () => {};
  if (!store.user) store.loadLocal();
  const engine = new PlayerEngine(store, { proxy: false });
  engine.restore();
  return { store, engine, get at() { return engine.track?.globalId; }, get place() { return store.progress.lastGlobalId; } };
}

beforeEach(() => kept.clear());

test('one word at a time, a list of one ayah that repeats begins again after its last word, and late meanings turn no page', async () => {
  const { wordReader } = await import('../../static/js/views/wordReader.js');
  globalThis.Node = class extends EventTarget {
    children = []; style = {}; dataset = {}; classList = { add() {}, remove() {}, toggle() {} };
    setAttribute() {}
    append() {}
    replaceChildren(...to) { this.children = to; }
  };
  const node = () => new Node();
  Object.assign(document, { createElement: node, createElementNS: node, createTextNode: node });
  seed([id(1, 1)], id(1, 1), { repeatMode: RepeatMode.SURAH });
  const { engine } = open();
  await engine.loadAyahData(engine.track);
  const reader = wordReader({ engine, store: engine.store });
  const steps = (delta) => Array.from({ length: 5 }, () => { reader.step(delta); return reader.word + 1; });
  assert.deepEqual(steps(1), [2, 3, 4, 1, 2]);
  engine.emit('track');
  assert.equal(reader.word + 1, 2);
  assert.deepEqual(steps(-1), [1, 4, 3, 2, 1]);
});

test('a pin or a surah outside the learned list does not take the place in it', () => {
  for (const go of [(e) => e.goToPin(id(67, 12)), (e) => e.reviseSurah(67), (e) => e.playGlobal(id(67, 12), { autoplay: false })]) {
    seed(list, id(2, 100));
    const page = open();
    go(page.engine);
    assert.equal(page.engine.surah, 67);
    page.engine.stepAyah(1);
    assert.equal(open().at, id(2, 100), 'a reload');
    page.engine.setMode(PlaybackMode.REVISE);
    assert.equal(page.at, id(2, 100), 'back to revising');
  }
});

test('a full surah chosen while at such a pin is the place from then on', () => {
  seed(list, id(2, 100));
  const page = open();
  page.engine.goToPin(id(67, 12));
  page.engine.setMode(PlaybackMode.FULL_SURAH);
  assert.equal(open().at, id(67, 12));
});

test('a pin on a learned ayah is a place in the list', () => {
  seed(list, id(2, 100));
  open().engine.goToPin(id(2, 95));
  assert.equal(open().at, id(2, 95));
});

test('a learned ayah opened after a link, as a mistake to review is, leaves the choice to revise', () => {
  seed(list, id(2, 100));
  const page = open();
  page.engine.openLink(67, 12);
  page.engine.playGlobal(id(2, 95), { autoplay: false });
  assert.equal(page.at, id(2, 95));
  assert.equal(page.store.settings.playbackMode, PlaybackMode.REVISE);
  const again = open();
  assert.deepEqual([again.at, again.engine.mode], [id(2, 95), PlaybackMode.REVISE]);
});

test('back to revising from the surah of a learned pin goes to the last learned ayah heard', () => {
  seed(list, id(2, 100));
  const page = open();
  page.engine.goToPin(id(67, 12));
  page.engine.goToPin(id(2, 109));
  for (let i = 0; i < 3; i++) page.engine.stepAyah(1);
  assert.equal(page.at, id(2, 112));
  assert.equal(open().at, id(2, 110), 'a reload');
  page.engine.setMode(PlaybackMode.REVISE);
  assert.equal(page.at, id(2, 110));
});

test('the first ayahs marked at a link are where they are now', () => {
  seed([], id(18, 30));
  const page = open();
  page.engine.openLink(67, 1);
  assert.equal(open().at, id(18, 30), 'only a visit so far');
  page.store.addLearned(Array.from({ length: 10 }, (_, i) => id(67, i + 1)));
  assert.equal(page.place, id(67, 1));
  page.engine.stepAyah(1);
  assert.equal(open().at, id(67, 2));
});

test('Repeat: Surah goes to another surah when the last ayah of this one is unmarked', () => {
  seed([id(1, 1), ...list], id(1, 1), { repeatMode: RepeatMode.SURAH });
  const page = open();
  page.store.toggleLearned(id(1, 1));
  assert.equal(page.at, id(2, 90));
});

test('Repeat: Surah has a queue after a surah with nothing learned', () => {
  seed(list, id(67, 12), { repeatMode: RepeatMode.SURAH, playbackMode: PlaybackMode.FULL_SURAH });
  const page = open();
  page.engine.setMode(PlaybackMode.REVISE);
  assert.equal(page.at, id(2, 90));
});

test('an account that answers late keeps its place, here and on the server', async () => {
  const local = (learned, at) => { const data = saved(learned, at); return { ...data, base: structuredClone(data), revision: 2 }; };
  for (const [what, copy, link] of [
    ['no copy here', null], ['no copy, and a link', null, [67, 12]], ['a copy without marks', local([], 1)], ['the ayah unmarked elsewhere', local([1, 2, 3, ...list], 3)],
  ]) {
    kept.clear();
    if (copy) kept.set('la:v1:user:7', JSON.stringify(copy));
    account = { ...saved(list, id(2, 100)), pins: {}, revision: 5, updatedAt: 'then' };
    let send;
    answer = new Promise((resolve) => { send = resolve; });
    const store = new Store();
    await store.init({ available: true, reachable: true });
    const page = open(store);
    if (link) page.engine.openLink(...link);
    send();
    await store.starting;
    assert.equal(page.place, id(2, 100), what);
    if (link) assert.equal(page.at, id(...link), what);
    await store.flush();
    assert.equal(account.progress.lastGlobalId, id(2, 100), what);
  }
});

test('a page from before, still open, does not write its old list over a new one', () => {
  seed([1, 2, 3], 1);
  const { store } = open();
  store.addLearned([100, 101]);
  kept.set('la:v1:guest', JSON.stringify(saved([1, 2, 3], 2))); // the old page moves on
  const learned = open().store.learned;
  assert.ok(learned.has(100) && learned.has(101));
});
