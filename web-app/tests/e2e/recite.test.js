// Recite & review, with a stub in the engine's place (stubs/tilawa.js) and Chromium's fake
// microphone: no network and no model. What the real engine hears is measured by
// tools/recite-engine/bench.mjs instead.

import { after, afterEach, before, test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { ids, launchBrowser, openApp, startServer } from './harness.js';

const here = (path) => new URL(path, import.meta.url);
const STUB = readFileSync(here('stubs/tilawa.js'), 'utf8');
const REF = new Map(JSON.parse(readFileSync(here('../../static/js/lib/recite/ref-v3.json'), 'utf8')).ayahs.map((a) => [`${a.s}:${a.a}`, a]));
const MODEL = '**/recite-models/**';
const FAKE_MIC = ['--use-fake-device-for-media-stream', '--use-fake-ui-for-media-stream'];

/** The sounds of some words (0-based) of an ayah, as the engine reports them. */
const sounds = (ref, from = 0, to = undefined) => REF.get(ref).p.split('|').slice(from, to).flatMap((w) => [...w, '|']);

let server;
let browser;
let open = null;

before(async () => {
  server = await startServer();
  browser = await launchBrowser({ args: FAKE_MIC });
});

after(async () => {
  await browser?.close();
  await server?.stop();
});

afterEach(async () => {
  await open?.context.close();
  open = null;
});

/** Al-Ikhlas in the player. `requests` lists what was asked for beyond the app. */
async function player({ settings = {}, cached = true, model, on = browser, stub = true, refs = [[112, 1], [112, 2]], init, permission = true } = {}) {
  const requests = [];
  open = await openApp(on, server, {
    path: 'player',
    query: '?test',
    settings,
    setup: async (context) => {
      if (permission) await context.grantPermissions(['microphone']);
      context.on('request', (r) => { if (/lib\/recite|recite-models|tilawa|github|reciteWorker|reciteMic/.test(r.url())) requests.push(r.url()); });
      if (stub) await context.route('**/js/lib/recite/tilawa.js', (r) => r.fulfill({ contentType: 'text/javascript', body: STUB }));
      await context.route(MODEL, model ?? ((r) => r.fulfill({ body: 'x'.repeat(1000), headers: { 'access-control-allow-origin': '*' } })));
      await context.addInitScript(() => {
        window.__stub = { samples: 0, sessions: [], options: null };
        window.__channel = new BroadcastChannel('recite-stub');
        window.__channel.onmessage = ({ data }) => {
          if (data.samples) window.__stub.samples += data.samples;
          if (data.session) window.__stub.sessions.push(data.session);
          if (data.options) window.__stub.options = data.options;
        };
        // Every microphone track the page ever opens, to see that each is let go.
        window.__tracks = [];
        const devices = navigator.mediaDevices;
        const ask = devices?.getUserMedia.bind(devices);
        if (ask) devices.getUserMedia = async (c) => { const s = await ask(c); window.__tracks.push(...s.getTracks()); return s; };
      });
      if (init) await context.addInitScript(init);
    },
  });
  const { page } = open;
  const learned = await ids(page, refs);
  await page.evaluate((list) => { window.__app.store.setLearnedIds(list); window.__app.engine.restore(); }, learned);
  await page.waitForSelector('[data-testid=recite]:visible');
  if (cached) await page.evaluate(async () => { (await caches.open('la-recite-v1')).put('https://tilawa.models/tilawa-v3-full-c16-l256-int8@1/model.onnx', new Response('x')); });
  return { ...open, requests };
}

const panel = (page) => page.locator('[data-testid=recite-panel]');
const phase = (page, name) => page.waitForSelector(`[data-testid=recite-panel][data-phase=${name}]`);
const problem = (page, code) => page.waitForSelector(`[data-testid=recite-panel][data-problem=${code}]`);
const say = (page, heard, pause = 0) => page.evaluate((m) => window.__channel.postMessage(m), { say: heard, pause });
const covered = (page) => page.$$eval('[data-testid=ayah-text] [data-index]', (els) => els.map((el) => el.classList.contains('covered')));
const results = (page) => page.$$eval('[data-testid=ayah-text] [data-index]', (els) => els.map((el) => el.dataset.result ?? null));
const micOpen = (page) => page.evaluate(() => window.__tracks.some((t) => t.readyState === 'live'));
/** Tapping any covered word shows the next one. */
const tapCovered = (page) => page.locator('[data-testid=ayah-text] .covered').last().click();
/** In the results' two buttons a tap counts only once they have been there a moment. */
const choose = async (page, testid) => { await page.waitForTimeout(650); await page.click(`[data-testid=${testid}]`); };
const learnedCount = (page) => page.evaluate(() => window.__app.store.learned.size);

/** Listening, and the engine has begun this turn: what the stub is told before then is dropped. */
async function listening(page) {
  await phase(page, 'listening');
  await page.waitForFunction(() => window.__stub.sessions.at(-1) === 'start');
}

async function listen(page) {
  await page.click('[data-testid=recite]');
  await listening(page);
}

test('nothing of it is fetched until its button is pressed, and Settings hides the button', async () => {
  const { page, context } = open = await openApp(browser, server, {
    path: 'player',
    query: '?test',
    setup: async (c) => { c.asked = []; c.on('request', (r) => c.asked.push(r.url())); },
  });
  const learned = await ids(page, [[112, 1]]);
  await page.evaluate((list) => { window.__app.store.setLearnedIds(list); window.__app.engine.restore(); }, learned);
  await page.waitForFunction(() => window.__app.engine.track?.surah === 112);
  await page.waitForSelector('[data-testid=recite]:visible');
  assert.deepEqual(context.asked.filter((u) => /lib\/recite|recite-models|tilawa|github|reciteWorker|reciteMic/.test(u)), []);

  await page.click('[data-testid=nav-settings]');
  await page.click('[data-testid=setting-recite]');
  await page.click('[data-testid=nav-player]');
  await page.waitForSelector('[data-testid=ayah-text]');
  assert.equal(await page.isVisible('[data-testid=recite]'), false);
  assert.deepEqual(context.asked.filter((u) => /lib\/recite|recite-models|tilawa|github|reciteWorker|reciteMic/.test(u)), []);
});

test('asks before the first download, shows progress, and is then ready', async () => {
  let release;
  const gate = new Promise((r) => { release = r; });
  const { page, requests } = await player({ cached: false, model: async (r) => { await gate; await r.fulfill({ body: 'x'.repeat(2_000_000), headers: { 'access-control-allow-origin': '*' } }); } });
  await page.click('[data-testid=recite]');
  const consent = await page.locator('[data-testid=recite-consent]').textContent();
  assert.match(consent, /up to 91 MB/);
  assert.match(consent, /stays on this device/);
  assert.deepEqual(requests, [], 'nothing is fetched before the student agrees');
  assert.equal(await micOpen(page), false);
  await page.click('.dialog .btn.primary');
  await phase(page, 'loading');
  assert.equal(await page.isVisible('[data-testid=recite-cancel]'), true);
  release();
  await phase(page, 'ready');
  assert.match(await panel(page).textContent(), /covered while you recite/);
  assert.equal(await micOpen(page), false, 'the microphone opens on the next tap, not before');
  await page.click('[data-testid=recite-start]');
  await phase(page, 'listening');
  assert.deepEqual(await page.evaluate(() => window.__stub.options), { tier: 'full', telemetry: false, wordVerifier: false, recordEvidence: true });
  assert.deepEqual(open.errors, []);
});

test('saying no to the download closes it', async () => {
  const { page, requests } = await player({ cached: false });
  await page.click('[data-testid=recite]');
  await page.click('.dialog .btn:not(.primary)');
  await page.waitForSelector('[data-testid=recite-panel]', { state: 'detached' });
  assert.deepEqual(requests, []);
  assert.equal(await page.isVisible('[data-testid=play]'), true);
});

test('a download can be cancelled, and a failed one retried', async () => {
  let mode = 'hang';
  const { page } = await player({
    cached: false,
    model: (r) => {
      if (mode === 'hang') return undefined;
      if (mode === 'fail') return r.abort();
      return r.fulfill({ body: 'x'.repeat(1000), headers: { 'access-control-allow-origin': '*' } });
    },
  });
  await page.click('[data-testid=recite]');
  await page.click('.dialog .btn.primary');
  await phase(page, 'loading');
  await page.click('[data-testid=recite-cancel]');
  await page.waitForSelector('[data-testid=recite-panel]', { state: 'detached' });
  assert.equal(await page.evaluate(async () => (await (await caches.open('la-recite-v1')).keys()).length), 0);

  mode = 'fail';
  await page.click('[data-testid=recite]');
  await page.click('.dialog .btn.primary');
  await problem(page, 'network');
  mode = 'work';
  await choose(page, 'recite-retry');
  await page.click('.dialog .btn.primary');
  await phase(page, 'ready');
});

test('says so when offline before the model is here', async () => {
  const { page, context } = await player({ cached: false });
  await context.setOffline(true);
  await page.click('[data-testid=recite]');
  await problem(page, 'offline');
  await context.setOffline(false);
});

test('covers the ayah without moving it, and uncovers words in order as they are heard', async () => {
  const { page } = await player({ settings: { showWordTranslations: true, showAyahTranslation: true }, refs: [[112, 1]] });
  await page.waitForSelector('[data-testid=ayah-text]');
  const boxes = () => page.$$eval('[data-testid=ayah-text] [data-index]', (els) => els.map((el) => { const b = el.getBoundingClientRect(); const o = el.parentElement.getBoundingClientRect(); return [b.x - o.x, b.y - o.y, b.width, b.height].map(Math.round); }));
  await listen(page);
  const before = await boxes();
  assert.deepEqual(await covered(page), [true, true, true, true]);
  assert.equal(await page.isVisible('[data-testid=ayah-text] .ar >> nth=0'), false);
  assert.equal(await page.isVisible('[data-testid=ayah-translation]'), false, 'the translation would give it away');

  // A position event only marks the place; it uncovers nothing.
  await page.evaluate(() => window.__channel.postMessage({ at: { surah: 112, ayah: 1, word: 3 } }));
  await page.waitForSelector('[data-index="2"].here');
  assert.deepEqual(await covered(page), [true, true, true, true]);

  await say(page, sounds('112:1', 0, 3));
  await page.waitForSelector('[data-index="0"]:not(.covered)');
  assert.deepEqual(await covered(page), [false, false, true, true], 'the latest word waits for the next one');
  await say(page, sounds('112:1'), 1500);
  await phase(page, 'results');
  assert.deepEqual(await results(page), ['correct', 'correct', 'correct', 'correct']);
  assert.deepEqual(await boxes(), before, 'nothing moved');
  assert.match(await page.textContent('[data-testid=recite-status]'), /Every word was heard as expected/);
  assert.equal(await micOpen(page), false, 'the microphone is off once the result shows');
  assert.equal(await learnedCount(page), 1, 'the learned list is untouched');
  assert.deepEqual(open.errors, []);
});

test('a skipped word is a mistake, with the reason and its audio', async () => {
  const { page } = await player();
  await listen(page);
  await say(page, [...sounds('112:1', 0, 2), ...sounds('112:1', 3)]);
  await page.waitForTimeout(300);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  const marks = await results(page);
  assert.equal(marks[2], 'mistake');
  assert.equal(marks[0], 'correct');
  assert.match(await page.textContent('[data-testid=recite-why]'), /was not heard/);
  const clip = page.waitForRequest(/112_001_003\.mp3/);
  await page.click('[data-testid=recite-hear]');
  await clip;

  // Any word can be chosen, by keyboard too.
  await page.focus('[data-index="0"]');
  await page.keyboard.press('Enter');
  assert.match(await page.textContent('[data-testid=recite-why]'), /as expected/);
  assert.equal(await learnedCount(page), 2);
});

test('stopping early is not a mistake', async () => {
  const { page } = await player();
  await listen(page);
  await say(page, sounds('112:1', 0, 2));
  await page.waitForSelector('[data-index="0"]:not(.covered)');
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  const marks = await results(page);
  assert.deepEqual(marks.slice(2), ['notReached', 'notReached']);
  assert.ok(!marks.includes('mistake'), marks.join());
  assert.match(await page.textContent('[data-testid=recite-status]'), /stopped before the end/);
});

/** The nth time the engine starts listening afresh. */
const started = async (page, n) => {
  await page.waitForFunction((k) => window.__stub.sessions.filter((s) => s === 'start').length === k, n);
  await phase(page, 'listening');
};

test('stuck for seven seconds, the next word is played, twice at most, and noted if it helped', async () => {
  const { page } = await player();
  await listen(page);
  await say(page, sounds('112:1', 0, 2), 6500);
  await page.waitForTimeout(400);
  assert.equal(await panel(page).getAttribute('data-phase'), 'listening');
  const clip = page.waitForRequest(/112_001_003\.mp3/);
  await say(page, sounds('112:1', 0, 2), 7200);
  await clip;
  await started(page, 2);
  assert.deepEqual(await covered(page), [false, false, false, true]);
  await say(page, sounds('112:1', 2), 800);
  await ayah(page, 2);
  assert.match(await page.textContent('[data-testid=recite-note]'), /Ayah 1: No mistakes were found. You were reminded of a word/);
  assert.deepEqual(await page.evaluate(() => window.__app.store.mistakes.map((m) => [m.word, m.kind])), [[2, 'forgotten']]);
});

test('a student who has stopped partway is reminded twice, then shown the marks', async () => {
  const { page } = await player();
  await listen(page);
  await say(page, sounds('112:1', 0, 2), 8000);
  await started(page, 2);
  await say(page, [], 8000);
  await started(page, 3);
  await say(page, [], 8000);
  await phase(page, 'results');
  assert.deepEqual(await results(page), ['correct', 'correct', 'notReached', 'notReached']);
  assert.equal(await page.evaluate(() => window.__app.store.mistakes.length), 0, 'stopping is not forgetting');
  assert.equal(await micOpen(page), false);
});

test('mistakes are kept to review: heard, recited again, and cleared', async () => {
  const { page } = await player();
  await listen(page);
  await page.waitForFunction(() => window.__stub.samples > 48000);
  await say(page, [...sounds('112:1', 0, 2), ...sounds('112:1', 3)], 2500);
  await started(page, 2);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  // The student's own voice, played from memory.
  await page.evaluate(() => { const make = URL.createObjectURL.bind(URL); URL.createObjectURL = (b) => { window.__blob = { type: b.type, size: b.size }; return make(b); }; });
  await page.click('[data-testid=recite-own]');
  assert.equal(await page.evaluate(() => window.__blob.type), 'audio/wav');
  assert.ok(await page.evaluate(() => window.__blob.size) > 10000);

  // A small card offers the list as the session ends, and goes once it is answered.
  assert.match(await page.textContent('[data-testid=review-popup]'), /Mistakes to review \(1\)/);
  await choose(page, 'review-now');
  assert.equal(await page.locator('[data-testid=review-popup]').count(), 0);
  const row = page.locator('[data-mistake="112:1:3"]');
  assert.match(await row.textContent(), /Ayah 1.*was not heard/);
  await row.locator('[data-testid=mistake-own]').click();
  await row.locator('[data-testid=mistake-recite]').click();
  await started(page, 3);
  assert.equal(await page.locator('[data-testid=review-popup]').count(), 0, 'not while reciting');
  assert.equal(await learnedCount(page), 2);
  await page.click('[data-testid=recite]');
  // Closed without results: the card still comes, and × sends it away.
  await choose(page, 'review-later');
  assert.equal(await page.locator('[data-testid=review-popup]').count(), 0);
  assert.equal(await micOpen(page), false);

  // It outlives the page; the voice does not.
  assert.equal(await page.evaluate(() => JSON.parse(localStorage.getItem('la:v1:mistakes:guest')).length), 1);
  await page.reload();
  await page.click('[data-testid=open-actions-menu]');
  await page.click('[data-testid=open-mistakes]');
  await row.waitFor();
  assert.equal(await row.locator('[data-testid=mistake-own]').count(), 0);
  await row.locator('[data-testid=mistake-remove]').click();
  await page.waitForSelector('text=Nothing to review.');
  assert.equal(await page.evaluate(() => localStorage.getItem('la:v1:mistakes:guest')), null);
  assert.deepEqual(open.errors, []);
});

test('Hear yourself plays the recording of the mistake, not a later one', async () => {
  // Every recording is played in full: its size tells which it is.
  const { page } = await player({ init: () => {
    window.__own = [];
    const make = URL.createObjectURL.bind(URL);
    URL.createObjectURL = (b) => { if (b.type === 'audio/wav') window.__own.push(b.size); return make(b); };
  } });
  const plays = async (testid) => {
    await page.click(`[data-testid=${testid}]`);
    return page.evaluate(() => window.__own.at(-1));
  };
  const enough = async () => { const from = await page.evaluate(() => window.__stub.samples); await page.waitForFunction((n) => window.__stub.samples > n + 4.5 * 48000, from); };
  const reviewing = async (act) => { await page.click('[data-testid=recite-mistakes]'); const got = await act(); await page.click('.panel-head button'); return got; };
  const list = () => page.evaluate(() => window.__app.store.mistakes.map((m) => [m.word, m.kind, m.times]));
  /** In place of the third word: a short other word, or two of them. */
  const short = sounds('112:3', 0, 1);
  const long = sounds('113:3', 1, 3);

  await listen(page);
  await enough();
  await say(page, [...sounds('112:1', 0, 2), ...short, ...sounds('112:1', 3)], 2500);
  // Wrong again, or misheard again, both times that the word has been played.
  for (const n of [2, 3]) {
    await started(page, n);
    await enough();
    await say(page, [...long, ...sounds('112:1', 3)], 2500);
  }
  await phase(page, 'results');
  assert.deepEqual(await list(), [[2, 'partly', 1]]);
  const first = await plays('recite-own');
  // The words around it and a quarter of a second on each side: 48 frames of 40 ms, 16-bit at 16 kHz.
  assert.ok(Math.abs(first - (48 * 40 + 500) * 32) < 2000, `the first recording: ${first}`);
  assert.equal(await reviewing(() => plays('mistake-own')), first, 'the same in the list');

  // Another attempt at the ayah: its results play it, and the list keeps the first until it is Done.
  await choose(page, 'recite-again');
  await started(page, 4);
  await enough();
  await say(page, [...sounds('112:1', 0, 2), ...long, ...sounds('112:1', 3)]);
  await page.waitForTimeout(400);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  const second = await plays('recite-own');
  assert.ok(second > first + 20000, 'this attempt');
  assert.equal(await reviewing(() => plays('mistake-own')), first);
  assert.deepEqual(await list(), [[2, 'partly', 2]], 'and what it says goes with what it plays');

  await reviewing(() => page.click('[data-testid=mistake-remove]'));
  await page.click('[data-testid=recite-from]');
  await started(page, 5);
  await enough();
  await say(page, [...long, ...sounds('112:1', 3)]);
  await page.waitForTimeout(400);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  assert.notEqual(await reviewing(() => plays('mistake-own')), first, 'after Done, the new one');
  assert.deepEqual(await list(), [[2, 'different', 1]]);
  assert.deepEqual(open.errors, []);
});

test('a word that was not heard gives way to a wrong one, and says what its recording holds', async () => {
  const { page } = await player();
  await listen(page);
  await page.waitForFunction(() => window.__stub.samples > 3 * 48000);
  await say(page, [...sounds('112:1', 0, 2), ...sounds('112:1', 3)], 2500);
  await started(page, 2);
  const kinds = () => page.evaluate(() => window.__app.store.mistakes.map((m) => [m.word, m.kind, m.times]));
  assert.deepEqual(await kinds(), [[2, 'missed', 1]]);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  assert.match(await page.textContent('[data-testid=recite-why]'), /was not heard.*plays the words around it/);
  await choose(page, 'recite-again');
  await started(page, 3);
  await say(page, [...sounds('112:1', 0, 2), ...sounds('112:1', 3)], 2500);
  await started(page, 4);
  await say(page, [...sounds('113:3', 1, 3), ...sounds('112:1', 3)], 2500);
  await started(page, 5);
  assert.deepEqual(await kinds(), [[2, 'different', 2]], 'counted once for each recitation');
});

test('every mistake in the results is in the list, and the count follows it', async () => {
  const { page } = await player({ refs: [[67, 2]] });
  await listen(page);
  await say(page, [...sounds('67:2', 0, 2), ...sounds('67:2', 3, 5), ...sounds('67:2', 6, 8)], 2500);
  await started(page, 2);
  await say(page, sounds('67:2', 2, 4));
  await page.waitForTimeout(400);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  const wrong = (await results(page)).filter((r) => r === 'mistake').length;
  assert.equal(wrong, 1);
  assert.match(await page.textContent('[data-testid=recite-mistakes]'), /\(2\)/);
  await page.click('[data-testid=recite-mistakes]');
  await page.click('[data-testid=mistakes-clear]');
  await page.click('.panel-head button');
  assert.equal(await page.locator('[data-testid=recite-mistakes]').count(), 0);
  // Left alone, the card goes by itself.
  await page.evaluate(() => window.__app.store.noteMistake({ id: 5243, word: 1, kind: 'missed' }));
  await choose(page, 'recite-again');
  await started(page, 3);
  await page.click('[data-testid=recite]');
  await page.waitForSelector('[data-testid=review-popup]');
  await page.waitForSelector('[data-testid=review-popup]', { state: 'detached', timeout: 15000 });
  await page.evaluate(() => window.__app.store.clearMistakes());
  await page.click('[data-testid=recite]');
  await started(page, 4);
  await page.click('[data-testid=recite]');
  // With nothing to review, a session ends without the card.
  assert.equal(await page.locator('[data-testid=review-popup]').count(), 0);
});

test('the card to review them hides neither the microphone nor the results, and answers no stray press', async () => {
  const { page } = await player();
  const clear = () => page.evaluate(() => {
    const box = (s) => document.querySelector(s).getBoundingClientRect();
    const card = box('[data-testid=review-popup]');
    const apart = (b) => b.bottom <= card.top || b.top >= card.bottom || b.right <= card.left || b.left >= card.right;
    return ['[data-testid=recite]', '[data-testid=open-actions-menu]', '[data-testid=recite-panel]'].filter((s) => document.querySelector(s) && !apart(box(s)));
  });
  for (const [width, height] of [[390, 844], [320, 568], [740, 360]]) {
    await page.setViewportSize({ width, height });
    await page.evaluate(() => window.__app.store.noteMistake({ id: window.__app.engine.track.globalId, word: 1, kind: 'missed' }));
    // Left without results: the next press on the microphone still reaches it.
    await page.click('[data-testid=recite]');
    await listening(page);
    await page.click('[data-testid=recite]');
    await page.waitForSelector('[data-testid=review-popup]');
    assert.deepEqual(await clear(), [], `${width}x${height}, left`);
    // Pressed as it comes up, it does nothing (both presses in the page, so that no slow machine is late).
    await choose(page, 'review-later');
    await page.click('[data-testid=recite]');
    await listening(page);
    await page.evaluate(() => {
      window.__stray = null;
      new MutationObserver((_, seen) => {
        const now = document.querySelector('[data-testid=review-now]');
        if (!now) return;
        seen.disconnect();
        now.click();
        document.querySelector('[data-testid=review-later]').click();
        window.__stray = Boolean(document.querySelector('[data-testid=review-popup]')) && !document.querySelector('[data-testid=mistakes-clear]');
      }).observe(document.body, { childList: true, subtree: true });
    });
    await say(page, [...sounds('112:1', 0, 1), ...sounds('112:1', 2)]);
    await page.waitForTimeout(300);
    await choose(page, 'recite-stop');
    await phase(page, 'results');
    assert.equal(await page.evaluate(() => window.__stray), true, 'a stray press is no answer');
    assert.deepEqual(await clear(), [], `${width}x${height}, results`);
    await choose(page, 'review-later');
    await page.click('[data-testid=recite-close]');
    await page.waitForSelector('[data-testid=recite-panel]', { state: 'detached' });
  }
  // Not taken from under the keyboard.
  await page.click('[data-testid=recite]');
  await listening(page);
  await page.click('[data-testid=recite]');
  await page.focus('[data-testid=review-now]');
  await page.waitForTimeout(10500);
  assert.equal(await page.locator('[data-testid=review-popup]').count(), 1);
  await page.focus('[data-testid=recite]');
  await page.waitForSelector('[data-testid=review-popup]', { state: 'detached', timeout: 5000 });
});

test('covered words can be seen on a light page, plain or over a scene', async () => {
  for (const playerBackground of ['plain', 'matched']) {
    const { page, context } = await player({ settings: { theme: 'LIGHT', playerBackground } });
    await listen(page);
    const contrast = await page.evaluate(() => {
      const ctx = Object.assign(document.createElement('canvas'), { width: 1, height: 1 }).getContext('2d');
      const word = document.querySelector('.word.covered');
      const paint = (...colours) => {
        for (const c of colours) { ctx.fillStyle = c; ctx.fillRect(0, 0, 1, 1); }
        const [r, g, b] = [...ctx.getImageData(0, 0, 1, 1).data].map((v) => { const x = v / 255; return x <= 0.03928 ? x / 12.92 : ((x + 0.055) / 1.055) ** 2.4; });
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
      };
      const [page, line] = getComputedStyle(word).boxShadow.match(/(?:rgba?|color)\([^)]*\)/g);
      const a = paint(page);
      const b = paint(page, line);
      return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    });
    assert.ok(contrast >= 3, `${playerBackground}: ${contrast}`);
    await context.close();
  }
});

test('reciting from a later word does not bring back a mistake already dealt with', async () => {
  const { page } = await player({ refs: [[67, 2]] });
  const list = () => page.evaluate(() => window.__app.store.mistakes.map((m) => [m.word, m.times]));
  await listen(page);
  await say(page, [...sounds('67:2', 0, 1), ...sounds('67:2', 2, 8)]);
  await page.waitForTimeout(300);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  assert.deepEqual(await list(), [[1, 1]]);
  await page.evaluate(() => window.__app.store.clearMistakes());
  await page.locator('.word').nth(5).click();
  await page.click('[data-testid=recite-from]');
  await phase(page, 'listening');
  await say(page, sounds('67:2', 5, 8));
  await page.waitForTimeout(400);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  assert.equal((await results(page))[1], 'mistake', 'still marked in the results');
  assert.deepEqual(await list(), []);
});

test('a mistake dealt with does not come back by reciting from it, unless it is made again', async () => {
  const { page } = await player({ refs: [[67, 2]] });
  const list = () => page.evaluate(() => window.__app.store.mistakes.map((m) => [m.word, m.times]));
  const wrong = () => say(page, [...sounds('67:2', 0, 1), ...sounds('67:2', 2, 8)]);
  await listen(page);
  await wrong();
  await page.waitForTimeout(300);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  await page.evaluate(() => window.__app.store.clearMistakes());
  await page.locator('.word').nth(1).click();
  await page.click('[data-testid=recite-from]');
  await phase(page, 'listening');
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  assert.equal((await results(page))[1], 'mistake', 'still marked in the results');
  assert.deepEqual(await list(), []);
  await page.click('[data-testid=recite-from]');
  await phase(page, 'listening');
  await wrong();
  await page.waitForTimeout(300);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  assert.deepEqual(await list(), [[1, 1]]);
});

test('only the ayah before, then stopping, is not called a microphone fault', async () => {
  const { page } = await player({ refs: [[67, 1], [67, 2]] });
  await page.evaluate(() => window.__app.engine.stepAyah(1, { resume: false }));
  await listen(page);
  await say(page, sounds('67:1'));
  await page.waitForTimeout(400);
  await choose(page, 'recite-stop');
  await problem(page, 'other');
});

test('a mistake further on is kept when an earlier word is put right', async () => {
  const { page } = await player({ refs: [[67, 2]] });
  const but = (k) => [...sounds('67:2', 0, k), ...sounds('67:2', k + 1, k + 3)];
  await listen(page);
  await say(page, but(5), 2500);
  await started(page, 2);
  await say(page, but(2), 2500);
  await started(page, 3);
  await say(page, sounds('67:2', 2, 4));
  await page.waitForTimeout(400);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  assert.equal((await results(page))[5], 'mistake');
  assert.match(await page.textContent('[data-testid=recite-status]'), /may need another look/);
});

test('reciting again from a word keeps the earlier results', async () => {
  const { page } = await player({ refs: [[112, 1]] });
  await listen(page);
  await say(page, [...sounds('112:1', 0, 2), ...sounds('112:1', 3)]);
  await page.waitForTimeout(300);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  await page.click('[data-testid=recite-from]');
  await listening(page);
  assert.deepEqual(await covered(page), [false, false, true, true]);
  await say(page, sounds('112:1', 2), 1500);
  await phase(page, 'results');
  assert.deepEqual(await results(page), ['correct', 'correct', 'correct', 'correct']);
});

test('a long ayah scrolls along with the student, and to the word to look at', async () => {
  const { page } = await player({ refs: [[2, 255]] });
  await page.setViewportSize({ width: 390, height: 700 });
  const inSight = (i) => page.waitForFunction((n) => {
    const w = document.querySelector(`[data-index="${n}"]`).getBoundingClientRect();
    const r = document.querySelector('[data-testid=reader]').getBoundingClientRect();
    return w.top >= r.top && w.bottom <= r.bottom;
  }, i);
  await listen(page);
  await say(page, sounds('2:255', 0, 30));
  await inSight(29);
  await say(page, [...sounds('2:255', 0, 2), ...sounds('2:255', 3, 30)]);
  await page.waitForTimeout(300);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  assert.equal((await results(page))[2], 'mistake');
  await inSight(2);
});

test('a word that was not clear does not stop a long ayah from scrolling, and is shown as not sure', async () => {
  const { page } = await player({ refs: [[2, 255]] });
  await page.setViewportSize({ width: 390, height: 700 });
  await listen(page);
  await say(page, sounds('2:255', 1, 30)); // the first word may have been said before listening began
  await page.waitForFunction(() => {
    const w = document.querySelector('[data-index="29"]').getBoundingClientRect();
    const r = document.querySelector('[data-testid=reader]').getBoundingClientRect();
    return w.top >= r.top && w.bottom <= r.bottom;
  });
  assert.equal(await page.$eval('[data-index="0"]', (el) => el.className.includes('unsure') && !el.classList.contains('covered')), true);
  assert.equal((await covered(page))[30], true);
});

/** Whether it says how to see the next word. */
const tip = async (page) => page.locator('[data-testid=recite-tip]').isVisible();

test('how to see the next word is said three times, then no more', async () => {
  const { page } = await player();
  for (const said of [true, true, true, false]) {
    await listen(page);
    assert.equal(await tip(page), said);
    await page.reload();
    await page.waitForSelector('[data-testid=recite]:visible');
  }
});

test('leaving while reciting shows the marks first, and leaves when pressed again', async () => {
  const { page } = await player();
  const gone = () => panel(page).waitFor({ state: 'detached' });
  assert.equal(await page.locator('[data-testid=recite-close]').count(), 0);
  for (const leave of [() => page.keyboard.press('Escape'), () => page.click('[data-testid=recite]')]) {
    await listen(page);
    assert.equal(await page.isVisible('[data-testid=recite-close]'), false, 'only Finish, while reciting');
    // The last thing said is wrong, and the student leaves before the app has acted on it.
    await say(page, [...sounds('112:1', 0, 2), ...sounds('112:1', 3)]);
    await page.waitForSelector('[data-index="0"]:not(.covered)');
    await leave();
    await phase(page, 'results');
    assert.equal((await results(page))[2], 'mistake');
    assert.equal(await page.evaluate(() => window.__app.store.mistakes.some((m) => m.word === 2)), true);
    assert.equal(await micOpen(page), false);
    await leave();
    await gone();
  }
  // Pressed again before the marks have come: the mistake is kept all the same.
  await page.evaluate(() => window.__app.store.clearMistakes());
  await listen(page);
  assert.equal(await page.getAttribute('[data-testid=open-actions-menu]', 'aria-disabled'), 'true');
  await say(page, [...sounds('112:1', 0, 2), ...sounds('112:1', 3)]);
  await page.waitForSelector('[data-index="0"]:not(.covered)');
  await page.evaluate(() => { for (let i = 0; i < 2; i++) document.body.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true })); });
  await gone();
  assert.deepEqual(await page.evaluate(() => window.__app.store.mistakes.map((m) => m.word)), [2]);
  assert.equal(await page.getAttribute('[data-testid=open-actions-menu]', 'aria-disabled'), 'false');
  // Nothing recited, though a word was looked at: out at once.
  await listen(page);
  await tapCovered(page);
  await page.keyboard.press('Escape');
  await gone();
});

test('Finish stays in its place, and tapping it twice chooses nothing in the results', async () => {
  const { page } = await player({ init: () => { window.Audio = class extends Audio { play() { return new Promise(() => {}); } }; } });
  await listen(page);
  const middle = () => page.locator('[data-testid=recite-stop]').boundingBox().then((b) => Math.round(b.x + b.width / 2));
  const at = await middle();
  await say(page, [...sounds('112:1', 0, 2), ...sounds('112:1', 3)], 2500);
  await phase(page, 'correcting');
  assert.equal(await middle(), at);
  const before = await covered(page);
  await page.locator('[data-testid=ayah-text] .covered').first().click();
  assert.deepEqual(await covered(page), before, 'tapping waits until the word has played');
  // The second tap lands on whatever has come up: in the page, because on a slow machine a click sent from
  // here can come after the moment in which it is ignored, and is then a choice.
  await page.evaluate(() => {
    window.__stray = 0;
    new MutationObserver((_, seen) => {
      const buttons = ['recite-again', 'recite-next'].map((id) => document.querySelector(`[data-testid=${id}]`));
      if (!buttons.every(Boolean)) return;
      seen.disconnect();
      for (const b of buttons) { b.click(); window.__stray++; }
    }).observe(document.body, { childList: true, subtree: true });
  });
  // Finish too is ignored for a moment after it comes up.
  await page.waitForTimeout(650);
  await page.dblclick('[data-testid=recite-stop]');
  await phase(page, 'results');
  assert.equal(await page.evaluate(() => window.__stray), 2);
  await page.waitForTimeout(100);
  assert.equal(await panel(page).getAttribute('data-phase'), 'results');
  await choose(page, 'recite-again');
  await phase(page, 'listening');
});

test('a look at the next word shows it, keeps listening, and puts it in the list', async () => {
  const { page } = await player();
  await listen(page);
  await say(page, sounds('112:1', 0, 2), 300);
  await page.waitForSelector('[data-index="0"]:not(.covered)');
  assert.equal(await tip(page), true);
  await tapCovered(page);
  assert.equal(await tip(page), false, 'not said again once it is done');
  assert.equal((await covered(page))[2], false);
  assert.equal((await covered(page))[3], true);
  assert.equal(await panel(page).getAttribute('data-phase'), 'listening');
  assert.match(await page.textContent('[data-testid=recite-status]'), /added to your mistakes to review/);
  assert.deepEqual(await page.evaluate(() => window.__app.store.mistakes.map((m) => [m.word, m.kind])), [[2, 'peeked']]);
  assert.equal(await page.evaluate(() => window.__stub.sessions.filter((s) => s === 'start').length), 1, 'the same turn goes on');
  await say(page, sounds('112:1'), 800);
  await ayah(page, 2);
  assert.match(await page.textContent('[data-testid=recite-note]'), /You were reminded of a word/);
  // At the start of an ayah, the first word, whichever is tapped, and one for a double tap; then one more.
  await page.waitForTimeout(900);
  await page.locator('[data-index="1"]').dblclick();
  assert.deepEqual(await covered(page), [false, true]);
  await page.waitForTimeout(900);
  // Without touch: a button that only a keyboard or a screen reader comes to.
  await page.focus('[data-testid=recite-peek]');
  await page.keyboard.press('Enter');
  assert.deepEqual(await covered(page), [false, false]);
  await page.waitForTimeout(900);
  await page.keyboard.press('Enter');
  assert.equal(await page.evaluate(() => window.__app.store.mistakes.length), 3);
});

test('a word looked at and then recited wrongly is noted as wrong, once, with the voice', async () => {
  const { page } = await player();
  await listen(page);
  await say(page, sounds('112:1', 0, 2), 300);
  await page.waitForSelector('[data-index="0"]:not(.covered)');
  await tapCovered(page);
  await say(page, [...sounds('112:1', 0, 2), ...sounds('112:3', 0, 1), ...sounds('112:1', 3)], 8000);
  await page.waitForFunction(() => window.__app.store.mistakes[0].kind !== 'peeked');
  assert.deepEqual(await page.evaluate(() => window.__app.store.mistakes.map((m) => [m.word, m.times])), [[2, 1]]);
});

const listed = (page) => page.evaluate(() => { const { mistakes, checks } = window.__app.store; return [mistakes, checks].map((l) => l.map((m) => [m.word, m.kind, m.times])); });
/** An-Nas 1 with the first sound of its last word another one: not clear, and no mistake. */
const unclearLast = [...sounds('114:1', 0, 3), 'ز', 'A', 'س', '|'];

test('a word that was not clear interrupts nothing, and is listed apart from the mistakes', async () => {
  const { page } = await player({ refs: [[114, 1], [114, 2]] });
  await listen(page);
  await page.waitForFunction(() => window.__stub.samples > 3 * 48000);
  await say(page, unclearLast, 1300);
  await ayah(page, 2);
  assert.deepEqual(await listed(page), [[], [[3, 'partly', 1]]]);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  assert.equal(await page.locator('[data-testid=review-popup]').count(), 0, 'the card is for mistakes');
  assert.match(await page.textContent('[data-testid=recite-mistakes]'), /Words to check \(1\)/);
  await page.click('[data-testid=recite-mistakes]');
  assert.equal(await page.textContent('.panel-head h2'), 'Words to check');
  const row = page.locator('[data-check="114:1:4"]');
  const text = await page.textContent('.panel-body');
  assert.match(text, /The app was not sure it heard these\. They may be fine\./);
  assert.match(await row.textContent(), /not enough to call it a mistake/);
  const clip = page.waitForRequest(/114_001_004\.mp3/);
  await row.locator('[data-testid=check-hear]').click();
  await clip;
  await row.locator('[data-testid=check-own]').click();

  // Recited from that word alone: the words before it were not asked for, and are in no doubt.
  await row.locator('[data-testid=check-recite]').click();
  await started(page, 2);
  assert.deepEqual(await covered(page), [false, false, false, true]);
  await say(page, sounds('114:1', 3));
  await page.waitForTimeout(400);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  assert.deepEqual(await results(page), [null, null, null, 'correct']);
  assert.match(await page.textContent('[data-testid=recite-status]'), /Every word was heard as expected/);
  assert.deepEqual(await listed(page), [[], [[3, 'partly', 1]]], 'it stays until Done');

  // It outlives the page, on this device only; the voice does not.
  await page.click('[data-testid=recite-close]');
  await page.reload();
  await page.click('[data-testid=open-actions-menu]');
  assert.match(await page.textContent('[data-testid=open-mistakes]'), /Words to check \(1\)/);
  await page.click('[data-testid=open-mistakes]');
  await row.waitFor();
  assert.equal(await row.locator('[data-testid=check-own]').count(), 0);
  await row.locator('[data-testid=check-remove]').click();
  await page.waitForSelector('text=Nothing to review.');
  assert.equal(await page.evaluate(() => localStorage.getItem('la:v1:checks:guest')), null);
  assert.deepEqual(open.errors, []);
});

test('mistakes and words to check share the panel, and a word is in one of them only', async () => {
  const { page } = await player({ refs: [[114, 1], [114, 2]] });
  await listen(page);
  // The second word is left out, and the last is not clear.
  await say(page, [...sounds('114:1', 0, 1), ...sounds('114:1', 2, 3), 'ز', 'A', 'س', '|']);
  await page.waitForTimeout(400);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  assert.deepEqual(await listed(page), [[[1, 'missed', 1]], [[3, 'partly', 1]]]);
  assert.match(await page.textContent('[data-testid=review-popup]'), /Mistakes to review \(1\)/, 'only the mistake is counted');
  await choose(page, 'review-now');
  assert.equal(await page.textContent('.panel-head h2'), 'Mistakes to review');
  const order = await page.$$eval('[data-mistake], [data-check]', (els) => els.map((el) => el.dataset.mistake ?? `check ${el.dataset.check}`));
  assert.deepEqual(order, ['114:1:2', 'check 114:1:4']);
  assert.equal(await page.textContent('[data-testid=checks] h3'), 'Words to check');
  // Clearing one leaves the other, and its recording.
  await page.click('[data-testid=mistakes-clear]');
  assert.equal(await page.locator('[data-check]').count(), 1);
  assert.equal(await page.locator('[data-testid=check-own]').count(), 1);
  await page.click('.panel-head button');

  // Not clear again, it counts; wrong, it is a mistake and no longer a word to check; and then stays one.
  const attempt = async (heard, n) => {
    await choose(page, 'recite-again');
    await started(page, n);
    await say(page, heard);
    await page.waitForTimeout(400);
    await choose(page, 'recite-stop');
    await phase(page, 'results');
    return listed(page);
  };
  assert.deepEqual(await attempt(unclearLast, 2), [[], [[3, 'partly', 2]]]);
  assert.deepEqual(await attempt([...sounds('114:1', 0, 3), ...sounds('113:3', 1, 3)], 3), [[[3, 'different', 1]], []]);
  assert.deepEqual(await attempt(unclearLast, 4), [[[3, 'different', 1]], []]);
});

test('a last word cut short by stopping, and a first one said as listening began, are not listed', async () => {
  const { page } = await player({ refs: [[67, 2]] });
  await listen(page);
  await say(page, [...sounds('67:2', 1, 5), ...sounds('67:2', 5, 6).slice(0, 3)]);
  await page.waitForTimeout(400);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  assert.equal((await results(page))[0], 'notSure');
  assert.deepEqual(await listed(page), [[], []]);
});

test('nothing heard is said plainly, not marked', async () => {
  const { page } = await player();
  await listen(page);
  await page.click('[data-testid=recite-stop]');
  assert.equal(await panel(page).getAttribute('data-phase'), 'listening', 'a second tap on what began it does not finish it');
  await choose(page, 'recite-stop');
  await problem(page, 'nothing');
  assert.deepEqual(await results(page), [null, null, null, null]);
  await choose(page, 'recite-retry');
  await phase(page, 'listening');
});

test('Next ayah goes on to the next one; at the end of the list it says so', async () => {
  const { page } = await player({ settings: { repeatMode: 'OFF' } });
  await listen(page);
  await say(page, sounds('112:1', 0, 2));
  await page.waitForSelector('[data-index="0"]:not(.covered)');
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  await choose(page, 'recite-next');
  await listening(page);
  assert.match(await page.textContent('.ayah-caption'), /Ayah 2/);
  assert.equal(await page.evaluate(() => window.__app.engine.playing), false);
  assert.equal(await page.evaluate(() => window.__tracks.filter((t) => t.readyState === 'live').length), 1);
  await say(page, sounds('112:2'), 1500);
  await phase(page, 'results');
  assert.deepEqual(await results(page), ['correct', 'correct']);
});

const ayah = (page, n) => page.waitForFunction((a) => window.__app.engine.track.ayah === a && document.querySelector('.ayah-caption')?.textContent.includes(`Ayah ${a}`), n);

/** Al-Ikhlas with every ayah of the surah in the player, but only `learned` of it in the learned list. */
async function wholeSurah(learned, options = {}) {
  const got = await player({ refs: learned, ...options });
  await got.page.evaluate(async () => { await window.__app.engine.setMode('FULL_SURAH'); });
  return got;
}
const goTo = async (page, n) => {
  await page.evaluate(async (a) => { const { surahAyahToGlobal } = await import('./js/core/quran.js'); window.__app.engine.playGlobal(surahAyahToGlobal(112, a), { autoplay: false }); }, n);
  await ayah(page, n);
};
const toRead = (page) => page.$$eval('[data-testid=ayah-text] [data-index]', (els) => els.map((el) => el.classList.contains('to-read')));

test('an ayah that is not learned is not covered: it is read aloud, and checked all the same', async () => {
  const { page } = await wholeSurah([[112, 1], [112, 3]], { settings: { showAyahTranslation: true } });
  await goTo(page, 1);
  await listen(page);
  assert.deepEqual(await covered(page), [true, true, true, true], 'learned');
  assert.equal(await tip(page), true);
  await say(page, sounds('112:1'), 800);
  await ayah(page, 2);
  // Not learned: in sight, for a screen reader too, and nothing to uncover.
  assert.deepEqual(await covered(page), [false, false]);
  assert.deepEqual(await toRead(page), [true, true]);
  assert.equal(await page.isVisible('[data-testid=ayah-text] .ar >> nth=0'), true);
  assert.equal(await page.isVisible('[data-testid=ayah-translation]'), true);
  assert.match(await page.textContent('[data-testid=recite-status]'), /Ayah 2 · Listening\. Read this ayah aloud\./);
  assert.equal(await page.locator('[data-testid=recite-tip]').count(), 0);
  assert.equal(await page.locator('[data-testid=recite-peek]').count(), 0);
  await page.waitForTimeout(800);
  await page.locator('[data-index="1"]').click();
  assert.equal(await page.evaluate(() => window.__app.store.mistakes.length), 0, 'a tap notes nothing');
  // Stuck: the word is played, and nobody forgot it.
  const heard = sounds('112:1');
  const clip = page.waitForRequest(/112_002_002\.mp3/);
  await say(page, [...heard, ...sounds('112:2', 0, 1)], 7200);
  await clip;
  await started(page, 2);
  assert.deepEqual(await toRead(page), [false, false], 'the first was recited, and the second is marked');
  await say(page, sounds('112:2', 1), 800);
  await ayah(page, 3);
  assert.match(await page.textContent('[data-testid=recite-note]'), /Ayah 2: Every word was heard as expected/);
  assert.equal(await page.evaluate(() => window.__app.store.mistakes.length), 0);
  // Learned again: covered again.
  assert.deepEqual(await covered(page), [true, true, true, true]);
  assert.deepEqual(await toRead(page), [false, false, false, false]);
  assert.equal(await page.isVisible('[data-testid=ayah-translation]'), false);
  assert.equal(await learnedCount(page), 2);
  assert.deepEqual(open.errors, []);
});

test('a mistake in an ayah that is not learned is played, listed and marked', async () => {
  const { page } = await wholeSurah([[112, 1]]);
  await goTo(page, 4);
  await listen(page);
  assert.equal(await page.locator('[data-testid=recite-tip]').count(), 0);
  await say(page, sounds('112:4', 0, 3));
  await page.waitForSelector('[data-index="1"]:not(.to-read)');
  assert.deepEqual(await toRead(page), [false, false, true, true, true], 'bright once recited');
  const clip = page.waitForRequest(/112_004_002\.mp3/);
  await say(page, [...sounds('112:4', 0, 1), ...sounds('112:4', 2, 4)], 2500);
  await clip;
  await started(page, 2);
  await say(page, sounds('112:4', 1, 3));
  await page.waitForTimeout(300);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  assert.deepEqual(await toRead(page), [false, false, false, false, false]);
  assert.deepEqual(await page.evaluate(() => window.__app.store.mistakes.map((m) => m.word)), [1]);
  // Marked as learned meanwhile, it is covered the next time.
  await page.evaluate(() => { const { store, engine } = window.__app; store.setLearnedIds([...store.learned, engine.track.globalId]); });
  await choose(page, 'recite-again');
  await started(page, 3);
  assert.deepEqual(await covered(page), [true, true, true, true, true]);
});

test('dimmed words are readable on light, dark and pictured pages, and plainly dimmer', async () => {
  for (const theme of ['LIGHT', 'DARK']) {
    for (const playerBackground of ['plain', 'matched', 'mercy', 'oneness']) {
      const { page, context } = await wholeSurah([[112, 1]], { settings: { theme, playerBackground } });
      await goTo(page, 2);
      await listen(page);
      await page.waitForTimeout(1200); // the colours ease in
      const [dim, bright] = await page.evaluate(() => {
        const ctx = Object.assign(document.createElement('canvas'), { width: 1, height: 1 }).getContext('2d');
        const light = (colour) => {
          ctx.fillStyle = colour;
          ctx.fillRect(0, 0, 1, 1);
          const [r, g, b, a] = [...ctx.getImageData(0, 0, 1, 1).data].map((v) => { const x = v / 255; return x <= 0.03928 ? x / 12.92 : ((x + 0.055) / 1.055) ** 2.4; });
          return a < 1 ? NaN : 0.2126 * r + 0.7152 * g + 0.0722 * b;
        };
        const word = document.querySelector('.word.to-read');
        const under = light(getComputedStyle(word).backgroundColor);
        const contrast = (c) => { const l = light(c); return (Math.max(l, under) + 0.05) / (Math.min(l, under) + 0.05); };
        return [contrast(getComputedStyle(word.querySelector('.ar')).color), contrast(getComputedStyle(word).color)];
      });
      assert.ok(dim >= 4.5, `${theme} ${playerBackground}: ${dim}`);
      assert.ok(bright > dim * 1.4, `${theme} ${playerBackground}: ${dim} is hardly dimmer than ${bright}`);
      await context.close();
    }
  }
});

test('a word given at the very end is noted when the student recites straight on', async () => {
  const { page } = await player();
  await listen(page);
  const clip = page.waitForRequest(/112_001_004\.mp3/);
  await say(page, sounds('112:1', 0, 3), 7200);
  await clip;
  await started(page, 2);
  await say(page, sounds('112:1', 3), 800);
  await ayah(page, 2);
  assert.deepEqual(await page.evaluate(() => window.__app.store.mistakes.map((m) => [m.word, m.kind])), [[3, 'forgotten']]);
});

test('mistakes already heard are kept however it ends, but not the last word heard', async () => {
  const ways = {
    'another ayah': (page) => page.evaluate(() => window.__app.engine.playGlobal(window.__app.engine.track.globalId + 1)),
    'another page': (page) => page.click('[data-testid=nav-settings]'),
    'the engine failing': (page) => page.evaluate(() => window.__channel.postMessage({ crash: true })),
  };
  for (const [name, end] of Object.entries(ways)) {
    const { page, context } = await player();
    await listen(page);
    // The second word is left out; the last heard ends in the middle, so it is not judged.
    await say(page, [...sounds('112:1', 0, 1), ...sounds('112:1', 2, 3), ...sounds('112:1', 3).slice(0, 1)]);
    await page.waitForTimeout(500);
    assert.deepEqual(await page.evaluate(() => window.__app.store.mistakes), [], `${name}: heard, and nothing done about it yet`);
    await end(page);
    await page.waitForFunction(() => window.__app.store.mistakes.length, null, { timeout: 5000 }).catch(() => assert.fail(`${name}: nothing was kept`));
    await page.waitForTimeout(300);
    assert.deepEqual(await page.evaluate(() => window.__app.store.mistakes.map((m) => [m.word, m.kind])), [[1, 'missed']], name);
    await context.close();
  }
});

test('goes on by itself, listening all the while, until the end of the list', async () => {
  const { page } = await player({ refs: [[112, 1], [112, 2], [112, 3]] });
  await listen(page);
  await say(page, sounds('112:1'), 800);
  await ayah(page, 2);
  assert.equal(await panel(page).getAttribute('data-phase'), 'listening');
  assert.deepEqual(await covered(page), [true, true], 'the next ayah is covered from the start');
  assert.match(await page.textContent('[data-testid=recite-note]'), /Ayah 1: Every word was heard as expected/);

  // Straight on into the third, without a pause: none of it is lost.
  await say(page, [...sounds('112:1'), ...sounds('112:2'), ...sounds('112:3', 0, 3)]);
  await ayah(page, 3);
  await page.waitForSelector('[data-index="1"]:not(.covered)');
  assert.deepEqual(await covered(page), [false, false, true, true]);
  assert.deepEqual(await page.evaluate(() => [window.__stub.sessions, window.__tracks.length]), [['start'], 1], 'one session and one microphone throughout');

  await say(page, [...sounds('112:1'), ...sounds('112:2'), ...sounds('112:3')], 800);
  await phase(page, 'results');
  assert.deepEqual(await results(page), ['correct', 'correct', 'correct', 'correct']);
  assert.equal(await micOpen(page), false);
  assert.equal(await learnedCount(page), 3);
  assert.deepEqual(open.errors, []);
});

test('goes on past a word that was not clear, and says so', async () => {
  const { page } = await player();
  await listen(page);
  await say(page, sounds('112:1', 1), 1300); // the first word may have been said before listening began
  await ayah(page, 2);
  assert.match(await page.textContent('[data-testid=recite-note]'), /Ayah 1: No mistakes were found, but some words were not clear/);
});

test('stops by itself when the student has gone', async () => {
  const { page } = await player();
  await listen(page);
  await say(page, sounds('112:1'), 800);
  await ayah(page, 2);
  // Perhaps the beginning of this ayah was forgotten: it is played, twice.
  await say(page, sounds('112:1'), 8000);
  for (const n of [2, 3]) {
    await started(page, n);
    await say(page, [], 8000);
  }
  await problem(page, 'idle');
  assert.equal(await micOpen(page), false);
});

test('plays a wrong word and listens again from it', async () => {
  const { page } = await player();
  const skipping = [...sounds('112:1', 0, 2), ...sounds('112:1', 3)];
  await listen(page);
  // The clip keeps us waiting, so that there is time to look; then it fails, and we listen again.
  let release;
  const held = new Promise((r) => { release = r; });
  await open.context.route(/112_001_003\.mp3/, async (r) => { await held; await r.abort(); });
  const clip = page.waitForRequest(/112_001_003\.mp3/);
  await say(page, skipping, 2500);
  await clip;
  await phase(page, 'correcting');
  assert.match(await page.textContent('[data-testid=recite-why]'), /was not heard/);
  assert.deepEqual(await covered(page), [false, false, false, true], 'the word is shown while it plays');
  release();
  await phase(page, 'listening');
  await page.waitForFunction(() => window.__stub.sessions.filter((s) => s === 'start').length === 2);
  assert.equal(await page.evaluate(() => window.__tracks.length), 1, 'the microphone was never closed');
  assert.match(await page.textContent('[data-testid=recite-status]'), /from the marked word/);
  await say(page, sounds('112:1', 2), 800);
  await ayah(page, 2);
  assert.match(await page.textContent('[data-testid=recite-note]'), /Ayah 1: Mistakes were found and corrected/);
  assert.deepEqual(open.errors, []);
});

test('a word that stays wrong is played twice, and then the student decides', async () => {
  const { page } = await player();
  const starts = (n) => page.waitForFunction((k) => document.querySelector('[data-testid=recite-panel]').dataset.phase === 'listening' && window.__stub.sessions.filter((s) => s === 'start').length === k, n);
  await listen(page);
  for (let n = 1; n <= 3; n++) {
    await starts(n);
    await say(page, [...sounds('112:1', 0, 2), ...sounds('112:1', 3)], 2500);
  }
  await phase(page, 'results');
  assert.deepEqual(await results(page), ['correct', 'correct', 'mistake', 'correct']);
  assert.equal(await micOpen(page), false);
});

const option = async (page, ...ids) => {
  await page.click('[data-testid=recite-options]');
  for (const id of ids) await page.click(`[data-testid="${id}"]`);
  await page.click('[data-testid=recite-options-done]');
};
const starts = (page) => page.evaluate(() => window.__stub.sessions.filter((s) => s === 'start').length);
/**
 * The third word left out, then put right: a try with a mistake in it. `before`: what this session has
 * heard already. Returns that for the next try.
 */
async function correctedTry(page, before = []) {
  const n = await starts(page);
  await say(page, [...before, ...sounds('112:1', 0, 2), ...sounds('112:1', 3)], 2500);
  await started(page, n + 1);
  await say(page, sounds('112:1', 2), 800);
  return sounds('112:1', 2);
}

test('while the options are open nothing is listened to, and it goes on from the same word', async () => {
  const { page } = await player();
  await listen(page);
  await say(page, sounds('112:1', 0, 3));
  await page.waitForSelector('[data-index="1"]:not(.covered)');
  await page.click('[data-testid=recite-options]');
  assert.equal(await page.isVisible('[data-testid=recite-stop]'), false);
  assert.equal(await page.isVisible('[data-testid=reciteUntil-STOP]'), false, 'only asked with a repeat on');
  await page.waitForTimeout(400); // what was on its way to the engine
  const samples = await page.evaluate(() => window.__stub.samples);
  await say(page, sounds('112:1', 0, 3), 9000);
  await page.waitForTimeout(1200);
  assert.equal(await page.evaluate(() => window.__stub.samples), samples);
  assert.equal(await panel(page).getAttribute('data-phase'), 'listening');
  await page.click('[data-testid=ayah-text] .covered >> nth=0');
  assert.deepEqual(await covered(page), [false, false, true, true], 'a tap shows nothing meanwhile');

  // Escape leaves them, and not the reciting.
  await say(page, sounds('112:1', 0, 3));
  await page.keyboard.press('Escape');
  await page.waitForSelector('[data-testid=recite-stop]');
  assert.equal(await panel(page).getAttribute('data-phase'), 'listening');
  assert.match(await page.textContent('[data-testid=recite-status]'), /^Listening/);
  await say(page, sounds('112:1'), 800);
  await ayah(page, 2);
  assert.deepEqual(await page.evaluate(() => [window.__stub.sessions, window.__tracks.length]), [['start'], 1]);
  assert.deepEqual(open.errors, []);
});

test('options left open do not keep the microphone, and a second tap on Done is not Finish', async () => {
  const { page } = await player({ init: () => { const real = window.setTimeout; window.setTimeout = (f, ms, ...a) => real(f, ms === 120_000 ? 2500 : ms, ...a); } });
  await listen(page);
  await say(page, sounds('112:1', 0, 3));
  await page.waitForSelector('[data-index="1"]:not(.covered)');
  await page.click('[data-testid=recite-options]');
  const done = await page.locator('[data-testid=recite-options-done]').boundingBox();
  await page.click('[data-testid=recite-options-done]');
  const finish = await page.locator('[data-testid=recite-stop]').boundingBox();
  const x = Math.max(done.x, finish.x) + 10; // where both are
  assert.ok(x < Math.min(done.x + done.width, finish.x + finish.width));
  await page.mouse.click(x, finish.y + finish.height / 2);
  await page.waitForTimeout(300);
  assert.equal(await panel(page).getAttribute('data-phase'), 'listening');
  await page.waitForTimeout(2600);
  assert.equal(await panel(page).getAttribute('data-phase'), 'listening', 'closed in time');
  await page.click('[data-testid=recite-options]');
  await phase(page, 'results');
  assert.equal(await micOpen(page), false);
});

test('the words can stay in sight, with the translation, and the choice is remembered', async () => {
  const { page } = await player({ settings: { showAyahTranslation: true } });
  await listen(page);
  assert.equal(await page.isVisible('[data-testid=ayah-translation]'), false);
  await page.click('[data-testid=recite-options]');
  await page.click('[data-testid=reciteWords-DIMMED]');
  await page.waitForSelector('[data-index="0"].to-read');
  assert.deepEqual(await covered(page), [false, false, false, false]);
  assert.equal(await page.isVisible('[data-testid=ayah-translation]'), true);
  assert.equal(await page.getAttribute('[data-testid=reciteWords-DIMMED]', 'aria-pressed'), 'true');
  await page.click('[data-testid=recite-options-done]');
  await say(page, sounds('112:1', 0, 3));
  await page.waitForSelector('[data-index="1"]:not(.to-read)');
  await say(page, [...sounds('112:1', 0, 2), ...sounds('112:1', 3)], 2500);
  await started(page, 2);
  assert.equal(await page.evaluate(() => window.__app.store.mistakes.length), 1, 'mistakes are kept as before');
  await page.reload();
  await page.waitForSelector('[data-testid=recite]:visible');
  await listen(page);
  assert.deepEqual(await covered(page), [false, false, false, false]);
  await option(page, 'reciteWords-HIDDEN');
  assert.deepEqual(await covered(page), [true, true, true, true]);
});

test('an ayah repeats in one session until Finish', async () => {
  const { page } = await player();
  await listen(page);
  await option(page, 'reciteRepeat-AYAH');
  let heard = [];
  for (let n = 1; n <= 4; n++) {
    heard = [...heard, ...sounds('112:1')];
    await say(page, heard, 800);
    await page.waitForFunction(() => document.querySelector('[data-testid=recite-note]') && document.querySelectorAll('[data-testid=ayah-text] .covered').length === 4);
    await say(page, [...heard, ...sounds('112:1', 0, 3)]);
    await page.waitForSelector('[data-index="1"]:not(.covered)');
  }
  assert.match(await page.textContent('[data-testid=recite-status]'), /Ayah 1, once more/);
  assert.equal(await page.isVisible('[data-testid=recite-onward]'), false);
  assert.deepEqual(await page.evaluate(() => [window.__stub.sessions, window.__tracks.length, window.__app.engine.track.ayah]), [['start'], 1, 1]);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  assert.equal(await micOpen(page), false);
});

test('until no mistakes: again after one that was corrected, on after a clean one, and a way on after three tries', async () => {
  const { page } = await player({ settings: { reciteRepeat: 'AYAH', reciteUntil: 'CLEAN' } });
  await listen(page);
  let heard = [];
  for (let n = 1; n <= 3; n++) {
    assert.equal(await page.isVisible('[data-testid=recite-onward]'), false);
    heard = await correctedTry(page, heard);
    await page.waitForFunction(() => /once more/.test(document.querySelector('[data-testid=recite-status]').textContent) && document.querySelectorAll('[data-testid=ayah-text] .covered').length === 4);
    assert.equal(await page.evaluate(() => window.__app.engine.track.ayah), 1);
  }
  assert.match(await page.textContent('[data-testid=recite-tries]'), /recited this ayah 3 times/);
  await choose(page, 'recite-onward');
  await ayah(page, 2);
  await listening(page);
  assert.equal(await page.isVisible('[data-testid=recite-onward]'), false);
  assert.equal(await page.evaluate(() => window.__tracks.filter((t) => t.readyState === 'live').length), 1);
  await say(page, sounds('112:2'), 800);
  await phase(page, 'results'); // clean, and the end of the list
  assert.deepEqual(open.errors, []);
});

test('a surah on repeat goes round its learned ayahs, and past one that cannot be recited', async () => {
  const { page } = await player({ refs: [[8, 5], [8, 6], [8, 7], [112, 1]], settings: { reciteRepeat: 'SURAH' } });
  await page.evaluate(() => window.__app.engine.loadIndex(0));
  await listen(page);
  const at = (n) => page.waitForFunction((a) => window.__app.engine.track.ayah === a && document.querySelector('[data-testid=recite-panel]').dataset.phase === 'listening', n);
  let heard = sounds('8:5');
  await say(page, heard, 1500);
  await at(7);
  heard = [...heard, ...sounds('8:7')];
  await say(page, heard, 1500);
  await at(5);
  assert.equal(await page.evaluate(() => window.__tracks.length), 1);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  assert.equal(await page.evaluate(() => window.__app.engine.track.ayah), 7, 'stopped before it was begun: the marks of the one before');
});

test('stopping while a word is played shows the marks so far, and lets go of the microphone', async () => {
  // A clip that never arrives: the word stays up.
  const { page } = await player({ init: () => { window.Audio = class extends Audio { play() { return new Promise(() => {}); } }; } });
  await listen(page);
  await say(page, [...sounds('112:1', 0, 2), ...sounds('112:1', 3)], 2500);
  await phase(page, 'correcting');
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  assert.equal((await results(page))[2], 'mistake');
  assert.equal(await micOpen(page), false);
});

test('does not listen while the app itself is playing', async () => {
  const { page } = await player();
  await listen(page);
  await page.waitForFunction(() => window.__stub.samples > 0);
  await page.evaluate(() => { const { engine } = window.__app; const a = window.__other = engine.elements.find((x) => x !== engine.audio); a.src = engine.audio.src; a.loop = true; return a.play(); });
  await page.waitForSelector('[data-testid=recite-panel].muted-mic');
  const during = await page.evaluate(() => window.__stub.samples);
  await page.waitForTimeout(600);
  assert.equal(await page.evaluate(() => window.__stub.samples), during, 'no sample reaches the engine');
  await page.evaluate(() => window.__other.pause());
  await page.waitForFunction((n) => window.__stub.samples > n, during);
});

test('playing something ends the reciting', async () => {
  const { page } = await player();
  await listen(page);
  await page.evaluate(() => { const { engine } = window.__app; engine.audio.loop = true; return engine.play(); });
  await panel(page).waitFor({ state: 'detached', timeout: 5000 });
  await ayah(page, 1); // not because it played on into the next
  assert.equal(await micOpen(page), false);
});

test('tapping twice opens one microphone, and it is let go', async () => {
  const { page } = await player({ init: () => {
    // Slow enough for the second tap to come in between.
    const list = navigator.mediaDevices.enumerateDevices.bind(navigator.mediaDevices);
    navigator.mediaDevices.enumerateDevices = async () => { await new Promise((r) => { setTimeout(r, 150); }); return list(); };
  } });
  await listen(page);
  await say(page, sounds('112:1', 0, 2));
  await page.waitForSelector('[data-index="0"]:not(.covered)');
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  await page.waitForTimeout(650);
  await page.dblclick('[data-testid=recite-again]');
  await listening(page);
  assert.equal(await page.evaluate(() => window.__tracks.length), 2, 'one for each time it listened');
  await page.click('[data-testid=recite]');
  assert.equal(await micOpen(page), false);
});

test('a word wrong again is that word, not the first of the ayah', async () => {
  const { page } = await player({ refs: [[3, 8]] });
  await listen(page);
  const wrong = [...'لءAخiرi', '|']; // fits the beginning of the ayah no worse
  await say(page, [...sounds('3:8', 0, 7), ...wrong], 2500);
  await page.waitForFunction(() => window.__stub.sessions.filter((s) => s === 'start').length === 2);
  await listening(page);
  await say(page, wrong, 2500);
  await page.waitForFunction(() => window.__stub.sessions.filter((s) => s === 'start').length === 3);
  await listening(page);
  assert.deepEqual((await covered(page)).slice(0, 9), [...new Array(8).fill(false), true], 'what was right stays uncovered');
  await say(page, wrong, 2500);
  await phase(page, 'results');
  assert.deepEqual((await results(page)).slice(0, 9), [...new Array(7).fill('correct'), 'mistake', 'notReached']);
});

test('stopping just after an ayah shows the marks of that ayah', async () => {
  const { page } = await player();
  await listen(page);
  await say(page, sounds('112:1', 1), 1300);
  await ayah(page, 2);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  await ayah(page, 1);
  assert.deepEqual(await results(page), ['notSure', 'correct', 'correct', 'correct']);
  assert.equal(await micOpen(page), false);
  await choose(page, 'recite-next');
  await ayah(page, 2);
  await listening(page);
});

test('a run-up from the ayah before is not interrupted', async () => {
  const { page } = await player({ refs: [[67, 1], [67, 2], [67, 3]] });
  await page.evaluate(() => window.__app.engine.stepAyah(1, { resume: false }));
  await listen(page);
  await say(page, sounds('67:1'));
  await page.waitForTimeout(600);
  assert.equal(await panel(page).getAttribute('data-phase'), 'listening');
  await say(page, [...sounds('67:1'), ...sounds('67:2')], 1300);
  await ayah(page, 3);
  assert.match(await page.textContent('[data-testid=recite-note]'), /Ayah 2: Every word was heard as expected/);
});

test('a mistake left standing is not reported as none', async () => {
  const { page } = await player();
  await listen(page);
  await say(page, [...sounds('112:1', 0, 2), ...sounds('112:1', 3)]);
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  assert.equal((await results(page))[2], 'mistake');
  await page.click('[data-index="3"]');
  await page.click('[data-testid=recite-from]');
  await listening(page);
  await page.waitForFunction(() => window.__stub.sessions.filter((s) => s === 'start').length === 2);
  await say(page, sounds('112:1', 3), 1300);
  await ayah(page, 2);
  assert.match(await page.textContent('[data-testid=recite-note]'), /Ayah 1: Some words may need another look/);
});

test('in the results of a long ayah, the word tapped stays in sight', async () => {
  const { page } = await player({ refs: [[2, 282]], settings: { ayahOverflowMode: 'FIT_TO_SCREEN' } });
  await page.setViewportSize({ width: 412, height: 915 });
  await listen(page);
  await say(page, sounds('2:282', 0, 60));
  await page.waitForSelector('[data-index="58"]:not(.covered)');
  await choose(page, 'recite-stop');
  await phase(page, 'results');
  await page.locator('[data-index="120"]').click();
  await page.waitForTimeout(700);
  const seen = () => page.evaluate(() => { const r = document.querySelector('[data-index="120"]').getBoundingClientRect(); const p = document.querySelector('[data-testid=recite-panel]').getBoundingClientRect(); return r.top >= 0 && r.bottom <= p.top + 1; });
  assert.ok(await seen());
  // Drawn again, as when word meanings arrive.
  await page.evaluate(() => window.__app.engine.emit('track'));
  await page.waitForTimeout(300);
  assert.ok(await seen());
});

test('sound taken away by the system ends the turn', async () => {
  const { page } = await player({ init: () => {
    const Real = window.AudioContext;
    window.AudioContext = class extends Real { constructor(...a) { super(...a); window.__context = this; } };
  } });
  await listen(page);
  await say(page, sounds('112:1', 0, 2));
  await page.waitForSelector('[data-index="0"]:not(.covered)');
  await page.evaluate(() => window.__context.suspend());
  await phase(page, 'results');
  assert.equal(await micOpen(page), false);
});

test('a tab nobody is looking at does not start listening', async () => {
  const { page } = await player({ init: () => {
    Object.defineProperty(document, 'visibilityState', { get: () => window.__hidden ?? 'visible' });
    const ask = navigator.mediaDevices.getUserMedia.bind(navigator.mediaDevices);
    navigator.mediaDevices.getUserMedia = async (c) => { const s = await ask(c); window.__hidden = 'hidden'; return s; };
  } });
  await page.click('[data-testid=recite]');
  await phase(page, 'ready');
  assert.equal(await micOpen(page), false);
});

test('fitting a long ayah to the screen keeps the word to look at in sight', async () => {
  const { page } = await player({ refs: [[2, 282]], settings: { ayahOverflowMode: 'FIT_TO_SCREEN' } });
  await page.setViewportSize({ width: 390, height: 700 });
  await listen(page);
  await say(page, [...sounds('2:282', 0, 70), ...sounds('2:282', 71, 76)]);
  await page.waitForFunction(() => document.querySelector('[data-index="70"]').dataset.result || window.__stub.sessions.filter((s) => s === 'start').length === 2);
  await page.waitForTimeout(500);
  const seen = await page.evaluate(() => { const r = document.querySelector('[data-index="70"]').getBoundingClientRect(); const p = document.querySelector('[data-testid=recite-panel]').getBoundingClientRect(); return r.top >= 0 && r.bottom <= p.top + 1; });
  assert.ok(seen);
});

test('starting pauses playback', async () => {
  const { page } = await player();
  await page.click('[data-testid=play]');
  await page.waitForFunction(() => window.__app.engine.playing);
  await listen(page);
  assert.equal(await page.evaluate(() => window.__app.engine.elements.every((a) => a.paused)), true);
});

test('leaving, closing or changing ayah lets go of the microphone', async () => {
  const { page } = await player();
  const released = () => page.waitForFunction(() => window.__tracks.length && window.__tracks.every((t) => t.readyState === 'ended'));
  await listen(page);
  assert.equal(await micOpen(page), true);
  await page.keyboard.press('Escape');
  await released();
  await page.waitForSelector('[data-testid=recite-panel]', { state: 'detached' });
  assert.deepEqual(await covered(page).then((c) => c.filter(Boolean)), []);

  await listen(page);
  await page.evaluate(() => window.__app.engine.stepAyah(1));
  await released();
  await page.waitForSelector('[data-testid=recite-panel]', { state: 'detached' });

  await listen(page);
  await page.click('[data-testid=nav-settings]');
  await released();
  assert.deepEqual(open.errors, []);
});

test('a stray Space, arrow or tap does not play or leave the ayah', async () => {
  const { page } = await player({ settings: { tapToAdvance: true } });
  await listen(page);
  const at = () => page.evaluate(() => [window.__app.engine.track.ayah, window.__app.engine.isActive]);
  const before = await at();
  await page.locator('body').press('Space');
  await page.locator('body').press('ArrowRight');
  await tapCovered(page);
  assert.deepEqual(await at(), before);
  await phase(page, 'listening');
});

test('a failure while listening offers another try, with a fresh engine', async () => {
  const { page } = await player();
  await listen(page);
  await page.evaluate(() => window.__channel.postMessage({ crash: true }));
  await problem(page, 'stopped');
  assert.equal(await micOpen(page), false);
  await choose(page, 'recite-retry');
  await phase(page, 'listening');
});

test('microphone: denied, missing, insecure page, unsupported browser', async (t) => {
  const cases = {
    denied: () => { navigator.mediaDevices.getUserMedia = () => Promise.reject(new DOMException('no', 'NotAllowedError')); },
    missing: () => { navigator.mediaDevices.enumerateDevices = async () => [{ kind: 'audiooutput' }]; },
    insecure: () => { Object.defineProperty(window, 'isSecureContext', { value: false }); },
    unsupported: () => { delete window.AudioWorkletNode; },
  };
  for (const [code, init] of Object.entries(cases)) {
    await t.test(code, async () => {
      const { page, context } = await player({ init });
      await page.click('[data-testid=recite]');
      await problem(page, code);
      assert.equal(await page.isVisible('[data-testid=recite-close]'), true);
      assert.equal(await micOpen(page), false);
      await context.close();
    });
  }
});

test('not offered where the reference and the app divide the ayah differently', async () => {
  const { page } = await player();
  const learned = await ids(page, [[8, 6]]);
  await page.evaluate((list) => { window.__app.store.setLearnedIds(list); window.__app.engine.restore(); }, learned);
  await page.waitForFunction(() => window.__app.engine.track?.surah === 8);
  assert.equal(await page.isVisible('[data-testid=recite]'), false);
});

test('the word view shows the whole ayah while reciting, and comes back', async () => {
  const { page } = await player({ settings: { wordView: true } });
  assert.equal(await page.locator('[data-testid=ayah-text]').count(), 0);
  await listen(page);
  assert.deepEqual(await covered(page), [true, true, true, true]);
  await page.keyboard.press('Escape');
  await page.waitForSelector('[data-testid=ayah-text]', { state: 'detached' });
});

test('the real engine loads under the page\'s policy, and a damaged model is refused', async () => {
  const { page, requests, errors } = await player({ stub: false, cached: false });
  await page.click('[data-testid=recite]');
  await page.click('.dialog .btn.primary');
  await problem(page, 'integrity');
  assert.ok(requests.some((u) => u.startsWith(new URL('recite-models/models/', server.url).href)));
  assert.deepEqual(requests.filter((u) => !u.startsWith(server.url)), [], 'and nowhere else');
  assert.equal(await page.evaluate(async () => (await (await caches.open('la-recite-v1')).keys()).length), 0);
  // The WebAssembly itself compiles, and evaluating JavaScript text stays forbidden.
  const policy = await page.evaluate(async () => {
    await WebAssembly.compileStreaming(fetch('js/lib/recite/ort-wasm-simd-threaded.wasm'));
    try { return new Function('return 1')(); } catch (err) { return err.name; }
  });
  assert.equal(policy, 'EvalError');
  assert.deepEqual(errors.filter((e) => !/unsafe-eval/.test(e)), []);
});

test('Settings removes the model', async () => {
  const { page } = await player();
  await page.click('[data-testid=nav-settings]');
  await page.click('[data-testid=recite-remove]');
  await page.waitForSelector('.toast:has-text("was removed")');
  assert.equal(await page.evaluate(() => caches.has('la-recite-v1')), false);
});

for (const [name, view] of Object.entries({ phone: { width: 390, height: 844 }, 'small phone': { width: 320, height: 568 }, landscape: { width: 740, height: 360 } })) {
  test(`fits a ${name}, left to right and right to left`, async () => {
    const { page } = await player();
    await page.setViewportSize(view);
    for (const [lang, zoom] of [['en', '100%'], ['ur', '100%'], ['id', '100%'], ['id', '200%']].filter(([, z]) => z === '100%' || view.width >= 390)) {
      await page.evaluate((l) => localStorage.setItem('la.uiLanguage', l), lang);
      await page.reload();
      await page.waitForSelector('[data-testid=recite]:visible');
      assert.equal(await page.evaluate(() => document.documentElement.dir || 'ltr'), lang === 'ur' ? 'rtl' : 'ltr');
      await listen(page);
      // Letters as wide as some systems' own font has (Linux, say), which this computer's may not have.
      if (zoom !== '100%') await page.addStyleTag({ content: 'body { letter-spacing: 0.06em; }' });
      await page.evaluate((z) => { document.querySelector('[data-testid=recite-panel]').closest('.controls').style.fontSize = z; document.documentElement.style.fontSize = z; }, zoom);
      const fits = () => page.evaluate(() => {
        const inside = (el) => { const b = el.getBoundingClientRect(); return b.left >= 0 && b.right <= innerWidth && b.bottom <= innerHeight; };
        // The way on is in sight, with nothing cut off, and large enough to press.
        const buttons = [...document.querySelectorAll('.recite-foot .btn:not(.recite-peek), .recite-word-actions .btn')];
        return document.documentElement.scrollWidth <= innerWidth && inside(document.querySelector('[data-testid=recite-panel]'))
          && [...document.querySelectorAll('.recite-foot .btn:not(.recite-peek)')].every(inside)
          && buttons.every((b) => b.offsetHeight >= 48 && b.scrollWidth <= b.clientWidth + 1);
      });
      assert.equal(await fits(), true, `${lang} ${zoom} listening`);
      await say(page, [...sounds('112:1', 0, 2), ...sounds('112:1', 3)]);
      await page.waitForTimeout(300);
      await choose(page, 'recite-stop');
      await phase(page, 'results');
      assert.equal(await fits(), true, `${lang} ${zoom} results`);
      assert.ok(await page.evaluate(() => document.querySelector('[data-testid=reader]').clientHeight > 90) || zoom !== '100%', `${lang}: the ayah still has room`);
    }
  });
}
