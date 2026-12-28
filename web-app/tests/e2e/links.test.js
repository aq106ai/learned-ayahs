// Links to a surah or an ayah, and the one-time tips for someone who has marked nothing yet.

import { after, afterEach, before, test } from 'node:test';
import assert from 'node:assert/strict';
import { launchBrowser, openApp, startServer } from './harness.js';

let server;
let browser;
let open = null;

before(async () => {
  server = await startServer();
  browser = await launchBrowser();
});

after(async () => {
  await browser?.close();
  await server?.stop();
});

afterEach(async () => {
  assert.deepEqual(open?.errors ?? [], []);
  await open?.context.close();
  open = null;
});

const START = '[data-testid=tip-start]';
const INTRO = '[data-testid=intro]';
const now = (page) => page.evaluate(() => {
  const { engine, store } = window.__app;
  return [engine.track.surah, engine.track.ayah, engine.mode, engine.isActive, store.settings.playbackMode];
});

/** Opens the address as someone would, at the server's own path. */
async function visit(address, options = {}) {
  open = await openApp(browser, server, { query: '?test', ...options });
  const { page } = open;
  await page.goto(`${server.url}${address}`);
  // The redirect drops ?test, and the page's handle with it: ask for both.
  await page.waitForFunction(() => location.hash === '#/player' || location.hash === '#/surahs');
  return page;
}

/** The same through the address the server makes of it, with the test's handle. */
async function follow(hash, options = {}) {
  open = await openApp(browser, server, { path: hash, query: '?test', ...options });
  return open.page;
}

test('/67/12 is ayah 12 of Al-Mulk and /12 is Surah Yusuf', async () => {
  const page = await visit('67/12');
  assert.equal(new URL(page.url()).pathname, '/');
  assert.match(await page.textContent('[data-testid=player-meta]'), /Al-Mulk · Ayah 12 · 12 of 30/);
  await page.goto(`${server.url}12`);
  await page.waitForFunction(() => /Yusuf · Ayah 1 · 1 of 111/.test(document.querySelector('[data-testid=player-meta]')?.textContent));
});

test('someone new goes straight to the ayah, in Full Surah Mode, with one tip that closes for good', async () => {
  const page = await follow('112/3', { seenIntro: false });
  await page.waitForSelector(START);
  assert.equal(await page.locator(INTRO).count(), 0);
  assert.deepEqual(await now(page), [112, 3, 'FULL_SURAH', false, 'REVISE']);
  // The tip covers neither the ayah nor a button.
  const [tip, reader] = await Promise.all([page.locator('.start-tip').boundingBox(), page.locator('[data-testid=reader]').boundingBox()]);
  assert.ok(tip.y + tip.height <= reader.y);
  await page.click('[data-testid=tip-close]');
  assert.equal(await page.locator('.start-tip').count(), 0);
  await page.click('[data-testid=play]');
  await page.waitForFunction(() => window.__app.engine.playing);
  // A reload is the same visit. The site itself, opened later, begins with the welcome.
  await page.reload();
  await page.waitForSelector('[data-testid=player-meta]');
  assert.deepEqual([await page.locator(INTRO).count(), await page.locator('.start-tip').count()], [0, 0]);
  await page.goto('about:blank');
  await page.goto(`${server.url}?test`);
  await page.waitForSelector(INTRO);
});

test('a link does not change the mode of someone who revises', async () => {
  const page = await follow('67/12', { learned: [1, 2, 3] });
  assert.deepEqual(await now(page), [67, 12, 'FULL_SURAH', false, 'REVISE']);
  assert.equal(await page.locator('.start-tip').count(), 0);
  await page.click('[data-testid=open-actions-menu]');
  await page.click('[data-testid=mode-REVISE]');
  assert.deepEqual((await now(page)).slice(0, 3), [1, 1, 'REVISE']);
});

test('wrong numbers are said: an ayah too far opens the surah, a surah too far the usual page', async () => {
  let page = await follow('67/99');
  assert.deepEqual((await now(page)).slice(0, 2), [67, 1]);
  assert.match(await page.textContent('#toasts'), /has 30 ayahs/);
  await open.context.close();
  page = await follow('115');
  await page.waitForFunction(() => location.hash === '#/surahs');
  assert.match(await page.textContent('#toasts'), /no surah 115/);
});

test('revising with nothing marked says why it cannot, and the surah goes on', async () => {
  const page = await follow('112');
  await page.click('[data-testid=tip-close]');
  await page.click('[data-testid=play]');
  await page.waitForFunction(() => window.__app.engine.playing);
  await page.click('[data-testid=open-actions-menu]');
  await page.click('[data-testid=mode-REVISE]');
  assert.match(await page.textContent('[data-testid=tip-learned]'), /only the ayahs you have marked/);
  const [surah, , mode, active] = await now(page);
  assert.deepEqual([surah, mode, active], [112, 'FULL_SURAH', true]);
  await page.click('[data-testid=tip-choose]');
  await page.waitForSelector('[data-testid=intro][data-page=know]');
});

test('Recite & review says once how to have the words hidden', async () => {
  const page = await follow('112');
  await page.click('[data-testid=recite]');
  await page.waitForSelector('[data-testid=recite-consent]');
  await page.click('.dialog .btn:has-text("Not now")');
  assert.match(await page.textContent('[data-testid=tip-recite]'), /To hide the words and recite from memory, mark the ayahs you know/);
  await page.locator('[data-testid=tip-close]').focus();
  await page.keyboard.press('Escape');
  assert.equal(await page.locator('.start-tip').count(), 0);
  await page.click('[data-testid=recite]');
  await page.click('.dialog .btn:has-text("Not now")');
  assert.equal(await page.locator('.start-tip').count(), 0);
});

test('pictures', async () => {
  for (const [name, address] of [['yusuf', '12'], ['mulk-12', '67/12'], ['too-far', '67/99']]) {
    const context = await browser.newContext({ serviceWorkers: 'block', viewport: { width: 390, height: 780 }, deviceScaleFactor: 2 });
    const page = await context.newPage();
    await page.goto(`${server.url}${address}`);
    await page.waitForSelector(START);
    await page.waitForTimeout(700);
    await page.screenshot({ path: `${process.env.SHOTS}/link-${name}.png` });
    await context.close();
  }
});
