// What someone new meets in the player: the tips, what a tap on the ayah asks, and the three dots from the ayah.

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

const RECITE = '[data-testid=tip-recite-here]';
const MARK = '[data-testid=tip-mark-here]';
const SWIPE = '[data-testid=tip-swipe]';
const CLOSE = '[data-testid=first-tip-close]';
const MENU = '[data-testid=tap-menu]';
const DOTS = '.player-menu[open]';

/** Al-Ikhlas from `ayah`, silent, by a link. */
async function player(options = {}) {
  const { settings = {}, learned = [], ...rest } = options;
  const context = await browser.newContext({
    serviceWorkers: 'block', locale: rest.dir === 'rtl' ? 'ar-EG' : 'en-GB',
    ...(rest.phone ? { viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true } : { viewport: { width: 1280, height: 860 } }),
  });
  await context.addInitScript((p) => {
    if (!localStorage.getItem('la:v1:guest')) localStorage.setItem('la:v1:guest', JSON.stringify(p));
  }, { learned, bookmarks: [], settings: { seenIntro: true, seenStartTip: true, seenSwipeTip: true, tapAsks: false, ...settings }, progress: {} });
  open = await openApp(browser, server, { path: `112/${rest.ayah ?? 2}`, query: '?test', context });
  await open.page.waitForSelector('.word .ar, [data-testid=word-reader]');
  return open.page;
}
const now = (page) => page.evaluate(() => {
  const { engine } = window.__app;
  return [engine.track.surah, engine.track.ayah];
});
const setting = (page, key) => page.evaluate((k) => window.__app.store.settings[k], key);
const box = (page, selector) => page.locator(selector).boundingBox();
/** In the reader and beside every word: the free ground of the page. */
async function ground(page) {
  const reader = await box(page, '[data-testid=reader]');
  return { x: Math.round(reader.x + reader.width / 2), y: Math.round(reader.y + reader.height - 24) };
}
async function tapGround(page) {
  const { x, y } = await ground(page);
  await page.mouse.click(x, y);
}

test('Skip leads to three tips in turn, at the microphone, at Mark and about swiping, each gone at one tap', async () => {
  open = await openApp(browser, server, { seenIntro: false, query: '?test' });
  const { page } = open;
  await page.emulateMedia({ reducedMotion: 'reduce' }); // a tip is measured where it comes to rest
  await page.click('[data-testid=intro-skip]');
  await page.waitForSelector(RECITE);
  const [tip, mic] = [await box(page, RECITE), await box(page, '[data-testid=recite]')];
  assert.ok(tip.y >= mic.y + mic.height && tip.x <= mic.x + mic.width, 'under the microphone');
  assert.equal(await page.locator('.point-tip').count(), 1);
  await page.click(CLOSE);
  await page.waitForSelector(MARK);
  const [second, mark] = [await box(page, MARK), await box(page, '#nav [data-testid=nav-surahs]')];
  assert.ok(second.x >= mark.x + mark.width, 'beside Mark');
  assert.ok(Math.abs(second.y + second.height / 2 - mark.y - mark.height / 2) < 4);
  // The side panel folds: the tip goes along.
  await page.click('[data-testid=sidebar-toggle]');
  await page.waitForFunction(([sel, x]) => document.querySelector(sel).getBoundingClientRect().left < x, [MARK, second.x - 50]);
  await page.click(CLOSE);
  await page.waitForSelector(SWIPE);
  const [third, words] = [await box(page, SWIPE), await box(page, '.reader-inner')];
  assert.ok(third.y >= words.y + words.height, 'below the ayah');
  await page.click(CLOSE);
  assert.equal(await page.locator('.point-tip, .swipe-tip').count(), 0);
  await page.reload();
  await page.waitForSelector('.word .ar');
  await page.waitForTimeout(300);
  assert.equal(await page.locator('.point-tip, .swipe-tip').count(), 0, 'once only');
});

test('the tips leave by themselves, and are over once the microphone is used', async () => {
  const context = await browser.newContext({ serviceWorkers: 'block' });
  await context.clock.install();
  open = await openApp(browser, server, { path: '112/2', query: '?test', context });
  const { page } = open;
  await context.clock.runFor(200);
  await page.waitForSelector(RECITE);
  await context.clock.runFor(8500);
  await page.waitForSelector(MARK);
  await context.clock.runFor(8500);
  await page.waitForSelector(SWIPE);
  await context.clock.runFor(8500);
  assert.equal(await page.locator('.point-tip, .swipe-tip').count(), 0);
});

test('reciting ends the tips, and nobody who has marked something gets the first two', async () => {
  let page = await player({ settings: { seenStartTip: false } });
  await page.waitForSelector(RECITE);
  await page.click('[data-testid=recite]');
  await page.click('.dialog .btn:has-text("Not now")');
  assert.equal(await page.locator('.point-tip').count(), 0);
  await open.context.close();
  page = await player({ learned: [6222], settings: { seenStartTip: false, seenSwipeTip: false } });
  await page.waitForSelector(SWIPE);
  assert.equal(await page.locator('.point-tip').count(), 0);
});

test('on a phone the second tip stands over the tab bar, and all fit in Arabic too', async () => {
  for (const dir of ['ltr', 'rtl']) {
    const page = await player({ phone: true, dir, settings: { seenStartTip: false, seenSwipeTip: false } });
    const inside = async (selector) => {
      await page.waitForSelector(selector);
      await page.waitForTimeout(50);
      const b = await box(page, selector);
      assert.ok(b.x >= 0 && b.x + b.width <= 390 && b.y >= 0, `${dir} ${selector}`);
      return b;
    };
    await inside(RECITE);
    await page.click(CLOSE);
    const [tip, bar] = [await inside(MARK), await box(page, '#tabbar')];
    assert.ok(tip.y + tip.height <= bar.y + 8, dir);
    await page.click(CLOSE);
    await inside(SWIPE);
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth - innerWidth), 0);
    await open.context.close();
  }
  open = null;
});

test('on a phone one tap on a tip closes it, and the next one still comes', async () => {
  const page = await player({ phone: true, settings: { seenStartTip: false, seenSwipeTip: false } });
  for (const tip of [RECITE, MARK, SWIPE]) {
    await page.waitForSelector(tip);
    await page.tap(`${tip} p`);
    await page.waitForFunction((s) => !document.querySelector(s), tip);
  }
  await page.tap('[data-testid=play]');
  await page.waitForFunction(() => window.__app.engine.playing);
});

test('the swipe tip waits for an ayah that leaves room for it', async () => {
  const page = await player({ phone: true, settings: { seenSwipeTip: false } });
  await page.waitForSelector(SWIPE);
  await page.evaluate(() => window.__app.engine.openAyah(2, 282));
  await page.waitForFunction((s) => !document.querySelector(s), SWIPE);
  await open.context.close();
  const long = await player({ phone: true, settings: { seenSwipeTip: false } });
  await long.evaluate(() => { window.__app.store.setSetting('seenSwipeTip', true); window.__app.engine.openAyah(2, 282); });
  await long.waitForTimeout(100);
  await long.evaluate(() => window.__app.store.setSetting('seenSwipeTip', false));
  await long.waitForTimeout(300);
  assert.equal(await long.locator(SWIPE).count(), 0);
  assert.equal(await setting(long, 'seenSwipeTip'), false, 'still to be told');
  await long.evaluate(() => window.__app.engine.openAyah(112, 1));
  await long.waitForSelector(SWIPE);
});

test('a tap shows the options until "on every tap" is chosen, and a tap outside does nothing', async () => {
  const page = await player({ settings: { tapAsks: true } });
  await tapGround(page);
  await page.waitForSelector(MENU);
  assert.deepEqual(await page.locator(`${MENU} [role=menuitem]`).allTextContents(), [
    'Next ayah', 'Play & Repeat', 'Tafsir', 'Word by Word', 'Share', 'Pin this ayah', 'Next ayah on every tap',
  ]);
  assert.match(await page.textContent(`${MENU} p`), /Ayah 2/);
  const [menu, view] = [await box(page, MENU), page.viewportSize()];
  assert.ok(menu.y >= 0 && menu.y + menu.height <= view.height);
  await page.mouse.click(5, 5);
  assert.equal(await page.locator(MENU).count(), 0);
  assert.deepEqual(await now(page), [112, 2]);

  await tapGround(page);
  await page.click('[data-testid=tap-next]');
  assert.deepEqual(await now(page), [112, 3]);
  await tapGround(page); // once is not always
  await page.click('[data-testid=tap-always]');
  assert.deepEqual(await now(page), [112, 4]);
  await tapGround(page);
  assert.equal(await page.locator(MENU).count(), 0);
  assert.deepEqual(await now(page), [113, 1]);
  assert.equal(await setting(page, 'tapAsks'), false);
});

test('a double click at the foot of the ayah opens the menu and chooses nothing', async () => {
  const page = await player({ settings: { tapAsks: true } });
  const { x, y } = await ground(page);
  await page.mouse.dblclick(x, y);
  await page.waitForTimeout(100);
  assert.deepEqual(await page.evaluate(() => [window.__app.engine.repeat, window.__app.engine.isActive]), ['OFF', false]);
  assert.deepEqual(await now(page), [112, 2]);
});

test('from the options: the ayah on repeat and off again, tafsir, share, a pin and word by word', async () => {
  const page = await player({ settings: { tapAsks: true } });
  const choose = async (id) => { await tapGround(page); await page.click(`[data-testid=${id}]`); };
  const state = () => page.evaluate(() => [window.__app.engine.repeat, window.__app.engine.track.ayah]);
  await choose('tap-repeat');
  await page.waitForFunction(() => window.__app.engine.playing);
  assert.deepEqual(await state(), ['AYAH', 2]);
  await tapGround(page);
  assert.equal(await page.textContent('[data-testid=tap-repeat]'), 'Stop repeating');
  await page.click('[data-testid=tap-repeat]');
  assert.equal((await state())[0], 'OFF');
  await page.evaluate(() => window.__app.engine.pause());
  await choose('tap-tafsir');
  await page.waitForSelector('.dialog');
  await page.keyboard.press('Escape');
  await choose('tap-share');
  await page.waitForSelector('[data-testid=share-dialog]');
  await page.keyboard.press('Escape');
  await choose('tap-pin');
  await page.waitForSelector('.pin-card'); // over the foot of the ayah
  const reader = await box(page, '[data-testid=reader]');
  await page.mouse.click(Math.round(reader.x + reader.width / 2), Math.round(reader.y + 24));
  assert.equal(await page.textContent('[data-testid=tap-pin]'), 'Edit pin');
  await page.click('[data-testid=tap-word-by-word]');
  await page.waitForSelector('[data-testid=word-reader]');
});

/** The three dots' items, in order. */
async function dots(page) {
  await page.click('[data-testid=open-actions-menu]');
  const items = await page.locator('.player-menu-items [role=menuitem]').allTextContents();
  await page.keyboard.press('Escape');
  return items;
}
const ABOUT_THE_AYAH = ['Word by Word', 'Pin this ayah', 'Tafsir', 'Share'];

test('what is about the ayah is in its options, and in the three dots whenever a tap does something else', async () => {
  const page = await player({ settings: { tapAsks: true } });
  assert.deepEqual(await dots(page), ['Ayah options', 'Revise Learned Ayahs', 'Show Translation', 'Hide Word Meanings', 'Theme', 'Settings']);
  const all = ['Revise Learned Ayahs', 'Word by Word', 'Show Translation', 'Hide Word Meanings', 'Pin this ayah', 'Tafsir', 'Share', 'Theme', 'Settings'];
  await tapGround(page);
  await page.click('[data-testid=tap-always]');
  assert.deepEqual(await dots(page), all, 'a tap moves on');
  await page.evaluate(() => window.__app.store.setSetting('tapToAdvance', false));
  assert.deepEqual(await dots(page), all, 'a tap does nothing');
  // One word at a time it is the same.
  await page.evaluate(() => window.__app.store.setSetting('wordView', true));
  assert.deepEqual(await dots(page), all.map((item) => (item === 'Word by Word' ? 'View Full Ayah' : item)));
  await page.evaluate(() => { const { store } = window.__app; store.setSetting('tapToAdvance', true); store.setSetting('tapAsks', true); });
  const words = await dots(page);
  assert.equal(words[0], 'Ayah options');
  for (const item of [...ABOUT_THE_AYAH, 'View Full Ayah']) assert.ok(!words.includes(item), item);
});

const counter = (page) => page.textContent('[data-testid=word-counter]');
const WORDS = '[data-testid=word-reader]';

test('one word at a time a tap shows the options too, about the word', async () => {
  for (const phone of [false, true]) {
    const page = await player({ phone, ayah: 1, settings: { tapAsks: true, wordView: true } });
    const tap = () => (phone ? page.tap(WORDS) : page.click(WORDS));
    const choose = (id) => (phone ? page.tap(`[data-testid=${id}]`) : page.click(`[data-testid=${id}]`));
    await tap();
    await page.waitForSelector(MENU);
    assert.deepEqual(await page.locator(`${MENU} [role=menuitem]`).allTextContents(), [
      'Next word', 'Play & Repeat', 'Tafsir', 'View Full Ayah', 'Share', 'Pin this ayah', 'Next word on every tap',
    ]);
    assert.match(await page.textContent(`${MENU} p`), /Ayah 1 · word 1$/);
    assert.equal(await counter(page), '1 / 4');
    await choose('tap-next');
    assert.equal(await counter(page), '2 / 4');
    await tap();
    await choose('tap-always');
    assert.equal(await counter(page), '3 / 4', 'on from the word that was there');
    await tap();
    assert.equal(await page.locator(MENU).count(), 0);
    assert.equal(await counter(page), '4 / 4');
    await page.evaluate(() => window.__app.store.setSetting('tapAsks', true));
    assert.equal(await counter(page), '4 / 4', 'a setting does not turn the page');
    await page.click('[data-testid=open-actions-menu]');
    await page.click('[data-testid=ayah-options]');
    await choose('tap-full-ayah');
    await page.waitForSelector('.word .ar');
    await open.context.close();
  }
  open = null;
});

test('Play & Repeat one word at a time plays the word that was tapped, again and again, until it is stopped', async () => {
  const page = await player({ ayah: 1, settings: { tapAsks: true, wordView: true } });
  const choose = async (id) => { await page.click(WORDS); await page.click(`[data-testid=${id}]`); };
  await choose('tap-next');
  await choose('tap-next');
  assert.equal(await counter(page), '3 / 4');
  await page.evaluate(() => { window.starts = 0; window.__app.engine.on('word', () => { window.starts += 1; }); });
  await choose('tap-repeat');
  await page.waitForFunction(() => window.__app.engine.playing && window.__app.engine.wordIndex === 2);
  const heard = await page.evaluate(() => window.starts);
  await page.waitForFunction((n) => window.starts >= n + 2, heard);
  assert.equal(await counter(page), '3 / 4');
  assert.deepEqual([await setting(page, 'repeatWord'), await setting(page, 'repeatMode')], [true, 'OFF']);
  await page.click(WORDS);
  assert.equal(await page.textContent('[data-testid=tap-repeat]'), 'Stop repeating');
  await page.evaluate(() => window.__app.engine.pause());
  await page.click('[data-testid=tap-repeat]');
  assert.equal(await setting(page, 'repeatWord'), false);
  await page.waitForTimeout(100);
  assert.equal(await counter(page), '3 / 4', 'still at the word');
  // The whole ayah's is about the ayah, also after a word's.
  await choose('tap-repeat');
  await page.waitForFunction(() => window.__app.engine.repeatWord && window.__app.engine.playing);
  await choose('tap-full-ayah');
  await page.waitForSelector('.word .ar');
  await tapGround(page);
  assert.equal(await page.textContent('[data-testid=tap-repeat]'), 'Play & Repeat');
  await page.click('[data-testid=tap-repeat]');
  await page.waitForFunction(() => window.__app.engine.playing);
  assert.deepEqual([await setting(page, 'repeatWord'), await setting(page, 'repeatMode'), await now(page)], [false, 'AYAH', [112, 1]]);
});

test('an open menu stays while the sound goes on to other words and ayahs', async () => {
  for (const wordView of [false, true]) {
    const page = await player({ ayah: 1, settings: { tapAsks: true, wordView } });
    await page.click('[data-testid=play]');
    await page.waitForFunction(() => window.__app.engine.playing);
    if (wordView) await page.click(WORDS);
    else await tapGround(page);
    await page.waitForSelector(MENU);
    await page.waitForFunction(() => window.__app.engine.track.ayah >= 3, null, { timeout: 20000 });
    assert.equal(await page.locator(MENU).count(), 1, `word view ${wordView}`);
    assert.match(await page.textContent(`${MENU} p`), /Ayah 1/);
    await page.keyboard.press('Escape');
    await page.click('[data-testid=open-actions-menu]');
    await page.waitForFunction(() => window.__app.engine.track.surah === 113, null, { timeout: 20000 });
    assert.equal(await page.locator(DOTS).count(), 1);
    await open.context.close();
  }
  open = null;
});

test('the options by keyboard alone, from the three dots', async () => {
  const page = await player({ settings: { tapAsks: true } });
  await page.focus('[data-testid=open-actions-menu]');
  await page.keyboard.press('Enter');
  await page.keyboard.press('Tab');
  await page.keyboard.press('Enter');
  await page.waitForSelector(MENU);
  const focused = () => page.evaluate(() => document.activeElement.dataset.testid);
  assert.equal(await focused(), 'tap-next');
  assert.equal(await page.locator(DOTS).count(), 0);
  await page.keyboard.press('Escape');
  assert.equal(await focused(), 'open-actions-menu');
});

test('only an ayah too long for the screen has the button to fit it, and keeps it once it fits', async () => {
  const FIT = '[data-testid=fit-ayah]';
  const page = await player({ phone: true });
  await page.waitForTimeout(100);
  const shown = () => page.locator(FIT).isVisible();
  const scrolls = () => page.evaluate(() => { const r = document.querySelector('.reader'); return r.scrollHeight > r.clientHeight + 1; });
  const at = async (surah, ayah) => { await page.evaluate(([s, a]) => window.__app.engine.openAyah(s, a), [surah, ayah]); await page.waitForTimeout(150); };
  assert.equal(await shown(), false);
  await at(2, 20);
  assert.deepEqual([await shown(), await scrolls(), await page.getAttribute(FIT, 'aria-label')], [true, true, 'Fit to screen']);
  await page.tap(FIT);
  await page.waitForTimeout(150);
  assert.deepEqual([await shown(), await scrolls(), await page.getAttribute(FIT, 'aria-label')], [true, false, 'Auto scroll']);
  assert.deepEqual(await now(page), [2, 20], 'it is not a tap on the ayah');
  const [button, reader] = [await box(page, FIT), await box(page, '[data-testid=reader]')];
  assert.ok(button.y >= reader.y + reader.height - 1, 'never over the ayah');
  // A window it fits in at its usual size, and back.
  await page.setViewportSize({ width: 1600, height: 1400 });
  await page.waitForTimeout(150);
  assert.equal(await shown(), false);
  await page.setViewportSize({ width: 390, height: 844 });
  await page.waitForTimeout(150);
  assert.equal(await shown(), true);
  await at(112, 1);
  assert.equal(await shown(), false);
  await page.evaluate(() => window.__app.store.setSetting('wordView', true));
  await at(2, 20);
  assert.equal(await shown(), false, 'one word at a time always fits');
  await page.evaluate(() => window.__app.store.setSetting('wordView', false));
  await page.waitForTimeout(150);
  assert.equal(await shown(), true);
  await page.tap(FIT);
  await page.waitForTimeout(150);
  assert.deepEqual([await scrolls(), await setting(page, 'ayahOverflowMode')], [true, 'AUTO_SCROLL']);
});

test('the choice is about the ayah that was tapped, though the sound has gone on', async () => {
  const page = await player({ ayah: 1, settings: { tapAsks: true } });
  await tapGround(page);
  await page.waitForSelector(MENU);
  await page.evaluate(() => window.__app.engine.stepAyah(1));
  await page.click('[data-testid=tap-next]');
  assert.deepEqual(await now(page), [112, 2], 'already there');
  await tapGround(page);
  await page.evaluate(() => window.__app.engine.stepAyah(1));
  await page.click('[data-testid=tap-repeat]');
  await page.waitForFunction(() => window.__app.engine.playing);
  assert.deepEqual([await now(page), await page.evaluate(() => window.__app.engine.repeat)], [[112, 2], 'AYAH']);
});

test('the menu by keyboard, and the player\'s own keys stay out of it', async () => {
  const page = await player({ settings: { tapAsks: true } });
  await tapGround(page);
  await page.waitForSelector(MENU);
  const focused = () => page.evaluate(() => document.activeElement.dataset.testid);
  assert.equal(await focused(), 'tap-next');
  await page.keyboard.press('ArrowUp');
  assert.equal(await focused(), 'tap-always');
  await page.keyboard.press('ArrowLeft');
  assert.deepEqual(await now(page), [112, 2]);
  await page.keyboard.press('Escape');
  assert.equal(await page.locator(MENU).count(), 0);
  await page.keyboard.press('ArrowLeft');
  assert.deepEqual(await now(page), [112, 3], 'and the arrows work again');
});

test('swipes and the buttons bring up no options, and Settings has all three answers to a tap', async () => {
  const page = await player({ settings: { tapAsks: true } });
  const { x, y } = await ground(page);
  await page.mouse.move(x, y);
  await page.mouse.down();
  await page.mouse.move(x + 120, y, { steps: 5 });
  await page.mouse.up();
  assert.deepEqual(await now(page), [112, 3]);
  await page.click('[data-testid=next]');
  assert.deepEqual(await now(page), [112, 4]);
  assert.equal(await page.locator(MENU).count(), 0);
  await page.click('[data-testid=nav-settings]');
  const chosen = () => page.getAttribute('[data-testid^=tap-choice][aria-checked=true]', 'data-testid');
  assert.equal(await chosen(), 'tap-choice-options');
  await page.click('[data-testid=tap-choice-nothing]');
  await page.click('[data-testid=nav-player]');
  await page.waitForSelector('.word .ar');
  await tapGround(page);
  assert.equal(await page.locator(MENU).count(), 0);
  assert.deepEqual(await now(page), [112, 4], 'off is off');
  await page.click('[data-testid=nav-settings]');
  assert.equal(await chosen(), 'tap-choice-nothing');
  // Always the next ayah, then off, and the options are still to be had again.
  await page.click('[data-testid=tap-choice-next]');
  assert.deepEqual([await setting(page, 'tapToAdvance'), await setting(page, 'tapAsks')], [true, false]);
  await page.click('[data-testid=tap-choice-nothing]');
  await page.click('[data-testid=tap-choice-options]');
  await page.click('[data-testid=nav-player]');
  await page.waitForSelector('.word .ar');
  await tapGround(page);
  await page.waitForSelector(MENU);
});

test('a right-click opens the three dots where it is, and a tap beside them only closes them', async () => {
  const page = await player();
  const { x, y } = await ground(page);
  await page.mouse.click(x, y, { button: 'right' });
  await page.waitForSelector(DOTS);
  const items = await box(page, '.player-menu-items');
  const view = page.viewportSize();
  assert.ok(items.x >= 0 && items.x + items.width <= view.width && items.y >= 0 && items.y + items.height <= view.height);
  assert.ok(Math.abs(items.x - x) < 4, 'at the pointer');
  await page.mouse.click(Math.round((await box(page, '[data-testid=reader]')).x + 12), y);
  assert.equal(await page.locator(DOTS).count(), 0);
  assert.deepEqual(await now(page), [112, 2]);
  // From its own button it is where it was.
  await page.click('[data-testid=open-actions-menu]');
  const [menu, button] = [await box(page, '.player-menu-items'), await box(page, '[data-testid=open-actions-menu]')];
  assert.ok(menu.y >= button.y + button.height && Math.abs(menu.x + menu.width - button.x - button.width) < 4);
  await page.keyboard.press('Escape');
  assert.equal(await page.locator(DOTS).count(), 0);
});

/** A finger, held for `ms`, that moves by `dx` before it is let go. */
async function hold(page, selector, { ms = 700, dx = 0 } = {}) {
  const b = await box(page, selector);
  const [x, y] = [b.x + b.width / 2, b.y + b.height - 24];
  const cdp = await page.context().newCDPSession(page);
  await cdp.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x, y }] });
  if (dx) for (let i = 1; i <= 4; i++) await cdp.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: [{ x: x + (dx * i) / 4, y }] });
  await page.waitForTimeout(ms);
  await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
  await page.waitForTimeout(100);
}

test('press and hold opens the three dots, and letting go is not a tap; in the word reader too', async () => {
  for (const wordView of [false, true]) {
    const page = await player({ phone: true, settings: { wordView } });
    const on = wordView ? '[data-testid=word-reader]' : '[data-testid=reader]';
    const place = () => page.evaluate(() => `${window.__app.engine.track.ayah} ${document.querySelector('[data-testid=word-counter]')?.textContent ?? ''}`);
    const before = await place();
    await hold(page, on);
    assert.equal(await page.locator(DOTS).count(), 1, `word view ${wordView}`);
    assert.equal(await place(), before);
    await page.keyboard.press('Escape');
    // A short touch is still a tap, and one that moves away a swipe.
    await hold(page, on, { ms: 60 });
    assert.equal(await page.locator(DOTS).count(), 0);
    assert.notEqual(await place(), before);
    await open.context.close();
  }
  open = null;
});

test('while reciting, a right-click brings up no menu of ours', async () => {
  const page = await player();
  await page.click('[data-testid=recite]');
  await page.waitForSelector('[data-testid=recite-consent]');
  await page.click('.dialog .btn:has-text("Not now")');
  const stopped = await page.evaluate(() => {
    const e = new MouseEvent('contextmenu', { bubbles: true, cancelable: true, clientX: 300, clientY: 300 });
    document.querySelector('.reader-inner').dispatchEvent(e);
    return e.defaultPrevented;
  });
  const reciting = await page.locator('.player.reciting').count();
  assert.equal(stopped, reciting === 0);
});
