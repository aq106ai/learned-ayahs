// The move from the GitHub Pages address to learnedayahs.com, on the real names: every request for either
// is answered from the test server, with no api/ behind it, as on both.

import { after, before, test } from 'node:test';
import assert from 'node:assert/strict';
import { launchBrowser, startServer } from './harness.js';

const OLD = 'https://aq106ai.github.io/learned-ayahs/';
const NEW = 'https://learnedayahs.com/';
const ANDROID = 'Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36';
const LEARNED = [1, 2, 3, 4, 5, 6, 7, 6222];
let server;
let browser;

before(async () => {
  server = await startServer();
  browser = await launchBrowser();
});

after(async () => {
  await browser?.close();
  await server?.stop();
});

/** As a browser would ask: server.py refuses some of sixty connections made at once. */
const waiting = [];
let busy = 0;
async function sixAtATime(ask) {
  if (busy >= 6) await new Promise((go) => { waiting.push(go); });
  else busy++;
  try {
    return await ask();
  } finally {
    if (waiting.length) waiting.shift()();
    else busy--;
  }
}

/** A visitor with something saved at each address: `{ old, fresh }`, profiles or nothing. */
async function visitor({ old, fresh, options = {} } = {}) {
  const context = await browser.newContext({ serviceWorkers: 'block', viewport: { width: 1280, height: 860 }, locale: 'en-GB', ...options });
  const asked = [];
  for (const home of [OLD, NEW]) {
    await context.route(`${home}**`, async (route) => {
      const url = route.request().url();
      asked.push(url);
      const path = url.slice(home.length);
      if (path.startsWith('api/')) return route.fulfill({ status: 404, body: '' });
      const answer = await sixAtATime(() => fetch(server.url + path));
      const headers = Object.fromEntries([...answer.headers].filter(([name]) => !/^(content-encoding|content-length|connection)$/.test(name)));
      return route.fulfill({ status: answer.status, headers, body: Buffer.from(await answer.arrayBuffer()) });
    });
  }
  const profile = (p) => p && { learned: [], bookmarks: [], progress: {}, ...p, settings: { seenIntro: true, ...p.settings } };
  await context.addInitScript(([atOld, atNew]) => {
    const mine = location.hostname === 'learnedayahs.com' ? atNew : atOld;
    if (mine && !localStorage.getItem('la:v1:guest')) localStorage.setItem('la:v1:guest', JSON.stringify(mine));
  }, [profile(old), profile(fresh)]);
  const page = await context.newPage();
  const errors = [];
  page.on('pageerror', (err) => errors.push(err.message));
  const open = async (url) => {
    await page.goto(url);
    await page.waitForSelector('#view > :not(.boot)');
  };
  const saved = () => page.evaluate(() => JSON.parse(localStorage.getItem('la:v1:guest')));
  return { context, page, errors, asked, open, saved };
}

const CARD = '[data-testid=move-card]';
const YES = '.dialog .btn.primary';

test('the list goes along: offered at the old address, asked about at the new, and no server sees it', async () => {
  const { context, page, errors, asked, open, saved } = await visitor({ old: { learned: LEARNED, bookmarks: [262] } });
  await open(`${OLD}#/surahs`);
  assert.match(await page.textContent(CARD), /has moved.*learnedayahs\.com.*Take my list with me/s);
  // The link follows the list as it is now.
  await page.evaluate(async () => (await import('./js/state/store.js')).store.toggleLearned(6223));
  await page.click('[data-testid=move-go]');
  await page.waitForSelector('[data-testid=bring]');
  assert.equal(await page.evaluate(() => location.origin + location.pathname), NEW);
  assert.match(await page.textContent('[data-testid=bring]'), /9 ayahs, 9 of them not marked yet\..*Plus 1 bookmark\./s);
  assert.equal(await page.locator('.dialog').count(), 1, 'the welcome is not over or under it');
  assert.doesNotMatch(page.url(), /bring/, 'out of the address bar');
  await page.click(YES);
  await page.waitForSelector('.player');
  const now = await saved();
  assert.deepEqual([now.learned, now.bookmarks, now.settings.seenIntro, now.settings.playbackMode], [[...LEARNED, 6223], [262], true, 'REVISE']);
  assert.equal(await page.locator(CARD).count(), 0, 'no such card at the new address');
  assert.ok(asked.length && asked.every((url) => !/bring|1:1|262/.test(url)), 'the list was in no request');
  await page.reload();
  await page.waitForSelector('.player');
  assert.equal(await page.locator('.dialog').count(), 0, 'a reload does not ask again');
  assert.deepEqual(errors, []);
  await context.close();
});

test('it adds to a list already there, and Cancel adds nothing', async () => {
  const { context, page, errors, open, saved } = await visitor({ fresh: { learned: [1, 100] } });
  await open(`${NEW}#/bring/1/-`);
  const link = `${NEW}#/bring/1,112:1/2:255`;
  await page.waitForSelector('.dialog');
  await page.click('.dialog .btn:not(.primary)');
  assert.deepEqual((await saved()).learned, [1, 100]);
  // With the app open already, the link only changes the hash.
  await page.evaluate((url) => { location.href = url; }, link);
  await page.waitForSelector('[data-testid=bring]');
  assert.match(await page.textContent('[data-testid=bring]'), /8 ayahs, 7 of them not marked yet/);
  await page.click(YES);
  await page.waitForSelector('.player');
  const now = await saved();
  assert.deepEqual([[...now.learned].sort((a, b) => a - b), now.bookmarks], [[1, 2, 3, 4, 5, 6, 7, 100, 6222], [262]]);
  // The same again: nothing left to ask.
  await page.evaluate((url) => { location.href = url; }, link);
  await page.waitForFunction(() => /Your list is here/.test(document.querySelector('#toasts').textContent));
  assert.equal(await page.locator('.dialog').count(), 0);
  assert.deepEqual(errors, []);
  await context.close();
});

test('a new visitor who cancels gets the welcome, and a made-up link asks nothing', async () => {
  const { context, page, errors, open, saved } = await visitor();
  await open(`${NEW}#/bring/112/-`);
  await page.waitForSelector('[data-testid=bring]');
  await page.click('.dialog .btn:not(.primary)');
  await page.waitForSelector('.dialog.intro');
  assert.equal((await saved())?.learned?.length ?? 0, 0);
  await page.goto('about:blank');
  await open(`${NEW}#/bring/%3Cb%3E/999:1`);
  await page.waitForSelector('.dialog.intro');
  assert.equal(await page.locator('[data-testid=bring]').count(), 0);
  assert.deepEqual(errors, []);
  await context.close();
});

test('on a phone the card fits in every language, stands in for the Android one, and closes', async () => {
  for (const [locale, width] of [['en-GB', 390], ['ur', 390], ['ar', 320], ['id', 320]]) {
    const { context, page, errors, open } = await visitor({ old: { learned: LEARNED }, options: { locale, userAgent: ANDROID, viewport: { width, height: 760 }, isMobile: true, hasTouch: true } });
    await open(`${OLD}#/player`);
    await page.waitForSelector(CARD);
    await page.waitForTimeout(400); // its entrance
    assert.equal(await page.locator('[data-testid=get-app-card]').count(), 0);
    const at = await page.evaluate(() => {
      const box = (s) => document.querySelector(s).getBoundingClientRect();
      return { card: box('[data-testid=move-card]').bottom, head: box('.player-head').top, controls: box('.controls').bottom, tabs: box('#tabbar').top, wide: document.documentElement.scrollWidth - innerWidth };
    });
    assert.ok(at.card <= at.head && at.wide <= 0 && at.controls <= at.tabs + 8, `${locale}: ${JSON.stringify(at)}`);
    if (process.env.SHOTS) await page.screenshot({ path: `${process.env.SHOTS}/move-${locale}.png` });
    await page.click('[data-testid=move-close]');
    assert.equal(await page.locator(CARD).count(), 0);
    assert.deepEqual(errors, []);
    await context.close();
  }
});

test('without a list the card is only a link', async () => {
  const { context, page, errors, open } = await visitor({ old: {} });
  await open(OLD);
  assert.equal(await page.getAttribute('[data-testid=move-go]', 'href'), NEW);
  assert.match(await page.textContent(CARD), /Open the new address/);
  assert.deepEqual(errors, []);
  await context.close();
});
