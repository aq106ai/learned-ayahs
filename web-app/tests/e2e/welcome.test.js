// The welcome: three full-screen steps, from what the app does to revising by listening or reciting. Its rules
// are tested in tests/unit/welcome.test.js.

import { after, afterEach, before, test } from 'node:test';
import assert from 'node:assert/strict';
import { ids, launchBrowser, openApp, startServer } from './harness.js';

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

const NEXT = '[data-testid=intro-next]';
const BACK = '[data-testid=intro-back]';
const SKIP = '[data-testid=intro-skip]';
const know = (key) => `[data-testid=know-${key}]`;
const at = (page, name) => page.waitForSelector(`[data-testid=intro][data-page=${name}]`);
const count = (page) => page.evaluate(() => window.__app.store.learned.size);

/** A first run, at the welcome's first step. */
async function firstRun(options = {}) {
  open = await openApp(browser, server, { seenIntro: false, query: '?test', ...options });
  await at(open.page, 'what');
  return open.page;
}
async function toStart(page, ...keys) {
  await page.click(NEXT);
  await at(page, 'know');
  for (const key of keys) await page.click(know(key));
  await page.click(NEXT);
  await at(page, 'start');
}
/** The guide is over and the player is on screen, with exactly these ayahs to play. */
async function assertRevising(page, size) {
  await page.waitForFunction(() => location.hash === '#/player' && !document.querySelector('[data-testid=intro]'));
  const now = await page.evaluate(() => {
    const { engine, store } = window.__app;
    return [store.learned.size, engine.mode, engine.master.length, store.learned.has(engine.track.globalId), store.settings.seenIntro];
  });
  assert.deepEqual(now, [size, 'REVISE', size, true, true]);
}
const playing = (page) => page.waitForFunction(() => window.__app.engine.playing);

test('three steps to listening: the last ten surahs play from the first of them', async () => {
  const page = await firstRun();
  assert.match(await page.textContent('[data-testid=intro-heading]'), /Mark what you've memorised, and this app will help you revise it/);
  assert.equal(await page.isVisible(BACK), false);
  await page.click(NEXT);
  await at(page, 'know');
  // Nothing is chosen for anyone, and there is no way on without a choice.
  assert.equal(await count(page), 0);
  assert.equal(await page.isDisabled(NEXT), true);
  await page.click(know('last10'));
  assert.equal(await page.getAttribute(know('last10'), 'aria-checked'), 'true');
  assert.equal(await page.textContent('[data-testid=intro-count]'), '48 ayahs marked');
  await page.click(NEXT);
  await at(page, 'start');
  assert.match(await page.textContent('[data-testid=start-notice]'), /microphone.*up to \d+ MB.*asks you first/);
  await page.click('[data-testid=start-listen]');
  await assertRevising(page, 48);
  await playing(page);
  assert.deepEqual(await page.evaluate(() => [window.__app.engine.track.surah, window.__app.engine.track.ayah]), [105, 1]);
  // It does not come back.
  await page.reload();
  await page.waitForSelector('#view > :not(.boot)');
  assert.equal(await page.locator('[data-testid=intro]').count(), 0);
});

test('Recite opens Recite & review, which asks before it downloads anything or opens the microphone', async () => {
  const page = await firstRun({
    setup: (context) => context.addInitScript(() => {
      window.__asked = 0;
      navigator.mediaDevices.getUserMedia = () => { window.__asked++; return Promise.reject(new DOMException('no', 'NotAllowedError')); };
      navigator.mediaDevices.enumerateDevices = async () => [{ kind: 'audioinput', deviceId: 'x' }];
    }),
  });
  const model = [];
  page.on('request', (r) => { if (/recite-models/.test(r.url())) model.push(r.url()); });
  await toStart(page, 'fatiha');
  await page.click('[data-testid=start-recite]');
  await assertRevising(page, 7);
  await page.waitForSelector('.player.reciting');
  await page.waitForSelector('[data-testid=recite-consent]');
  assert.equal(await page.evaluate(() => window.__app.engine.isActive), false);
  await page.click('.dialog .btn:has-text("Not now")');
  await page.waitForSelector('.player.reciting', { state: 'detached' });
  assert.deepEqual([model, await page.evaluate(() => window.__asked)], [[], 0]);
  // Listening still works.
  await page.click('[data-testid=play]');
  await playing(page);
});

test('Skip opens the surah list with nothing playing and nothing marked, and the player says what to do next', async () => {
  const page = await firstRun();
  await page.click(SKIP);
  await page.waitForFunction(() => location.hash === '#/surahs' && !document.querySelector('[data-testid=intro]'));
  await page.waitForTimeout(300); // a sound would begin a moment later
  assert.deepEqual(await page.evaluate(() => {
    const { engine, store } = window.__app;
    return [engine.isActive, store.learned.size, store.settings.seenIntro, store.settings.playbackMode, document.getElementById('mini-player').hidden];
  }), [false, 0, true, 'REVISE', true]);
  assert.equal(await page.isVisible('[data-testid=choose-known]'), true);
  assert.equal(await page.locator('.start-tip').count(), 0);
  // A surah heard from the list: the player's first tip comes with it.
  await page.click('[data-testid=surah-1]');
  await page.click('[data-testid=revise-surah]');
  await page.waitForFunction(() => location.hash === '#/player');
  await playing(page);
  assert.equal(await count(page), 0);
  await page.click('[data-testid=tip-start] [data-testid=tip-choose]');
  await at(page, 'know');
  assert.equal(await page.evaluate(() => window.__app.engine.isActive), false, 'the surah waits meanwhile');
  await page.click(know('juz30'));
  await page.click(NEXT);
  await page.click('[data-testid=start-listen]');
  await assertRevising(page, 564);
  await playing(page);
  assert.equal(await page.evaluate(() => window.__app.engine.surah), 78);
});

test('Skip after a choice opens the player on it, without a sound', async () => {
  const page = await firstRun();
  await page.click(NEXT);
  await page.click(know('fatiha'));
  await page.click(SKIP);
  await assertRevising(page, 7);
  assert.equal(await page.evaluate(() => window.__app.engine.isActive), false);
});

test('opened from a page, the browser\'s own Back closes the guide and leaves that page on screen; so does Close', async () => {
  open = await openApp(browser, server, { path: 'surahs', query: '?test' });
  const { page } = open;
  const left = async () => {
    await page.waitForFunction(() => !document.querySelector('[data-testid=intro]'));
    await page.waitForTimeout(100); // the history moves on its own time
    assert.deepEqual(await page.evaluate(() => [location.hash, history.state?.guide ?? null, document.getElementById('app').inert]), ['#/surahs', null, false]);
  };
  const choose = async () => {
    await page.click('[data-testid=choose-known]');
    await at(page, 'know');
  };
  await choose();
  await page.goBack();
  await left();
  await choose();
  await page.click('[data-testid=know-more]');
  await at(page, 'more');
  await page.goBack();
  await at(page, 'know');
  await page.goBack();
  await left();
  await choose();
  await page.click('[data-testid=know-more]');
  await at(page, 'more');
  await page.click(SKIP);
  await left();
});

test('on a short screen every step opens at its top', async () => {
  const page = await firstRun();
  await page.setViewportSize({ width: 740, height: 360 });
  await page.locator(NEXT).scrollIntoViewIfNeeded();
  assert.ok(await page.evaluate(() => document.querySelector('[data-testid=intro]').scrollTop) > 0);
  await page.click(NEXT);
  await at(page, 'know');
  assert.equal(await page.evaluate(() => document.querySelector('[data-testid=intro]').scrollTop), 0);
});

test('a tap outside does nothing, Escape neither; Back goes one step back, the browser\'s own too, and keeps the marks', async () => {
  const page = await firstRun();
  await page.mouse.click(5, 400);
  await page.keyboard.press('Escape');
  await at(page, 'what');
  await toStart(page, 'fatiha', 'juz30');
  assert.equal(await page.evaluate(() => document.getElementById('app').inert), true);
  await page.click(BACK);
  await at(page, 'know');
  assert.equal(await page.getAttribute(know('fatiha'), 'aria-checked'), 'true');
  assert.equal(await page.getAttribute(know('last10'), 'aria-checked'), 'true', 'part of Juz 30');
  await page.click(know('juz30'));
  assert.equal(await count(page), 7);
  await page.click(NEXT);
  await at(page, 'start');
  await page.goBack();
  await at(page, 'know');
  await page.goBack();
  await at(page, 'what');
  assert.equal(await page.isVisible(BACK), false);
  await page.goForward();
  await at(page, 'know');
  await page.click(NEXT);
  await page.click('[data-testid=start-listen]');
  await assertRevising(page, 7);
  // The guide is not in the way of the browser's Back afterwards.
  await page.goBack();
  assert.equal(await page.locator('[data-testid=intro]').count(), 0);
});

test('the languages are on the first step, in their own scripts; choosing one keeps the guide where it was', async () => {
  const page = await firstRun();
  assert.deepEqual(await page.$$eval('[data-testid=intro-languages] button', (els) => els.map((e) => e.textContent)), ['English', 'اردو', 'العربية', 'Bahasa Indonesia']);
  assert.equal(await page.getAttribute('[data-testid=ui-language-en]', 'aria-checked'), 'true');
  await Promise.all([page.waitForEvent('load'), page.click('[data-testid=ui-language-ur]')]);
  await at(page, 'what');
  assert.equal(await page.getAttribute('html', 'dir'), 'rtl');
  await toStart(page, 'fatiha');
  // Loaded again, it is still at its step.
  await page.reload();
  await at(page, 'start');
  await page.click(BACK);
  await at(page, 'know');
  await page.click(BACK);
  await at(page, 'what');
});

test('every other way of marking is behind "Something else", and leads on to the last step', async () => {
  const page = await firstRun();
  await page.click(NEXT);
  await page.click('[data-testid=know-more]');
  await at(page, 'more');
  assert.equal(await page.isVisible('[data-testid=whole-quran]'), false, 'a choice of its own already');
  await page.click('[data-testid=add-by-description]');
  await at(page, 'type');
  assert.equal(await page.isVisible(NEXT), false);
  await page.fill('[data-testid=description-field]', '112');
  await page.click(BACK);
  await at(page, 'more');
  assert.equal(await count(page), 0);
  await page.click('[data-testid=mark-by-juz]');
  await page.click('[data-testid=juz-1]');
  assert.equal(await page.isDisabled(NEXT), false);
  await page.click('[data-testid=add-by-description]');
  await page.fill('[data-testid=description-field]', '112, 2:255');
  await page.click('[data-testid=description-apply]');
  await at(page, 'start');
  assert.equal(await count(page), 153);
  await page.click(BACK);
  await at(page, 'more');
  await page.click(BACK);
  await at(page, 'know');
  assert.equal(await page.getAttribute(know('fatiha'), 'aria-checked'), 'true', 'part of Juz 1');
});

test('an imported file leads on to the last step; one turned down leaves the guide where it was', async () => {
  const page = await firstRun();
  await page.click(NEXT);
  await page.click('[data-testid=know-more]');
  const file = { name: 'learned.json', mimeType: 'application/json', buffer: Buffer.from(JSON.stringify({ format: 'learned-ayahs', version: 1, ayahs: ['112', '2:255'] })) };
  for (const answer of ['Cancel', 'Add 5 ayahs']) {
    const chooser = page.waitForEvent('filechooser');
    await page.click('[data-testid=import]');
    await (await chooser).setFiles(file);
    await page.click(`.dialog .btn:has-text("${answer}")`);
    if (answer === 'Cancel') assert.equal(await page.isDisabled(NEXT), true);
  }
  await at(page, 'start');
  await page.click('[data-testid=start-listen]');
  await assertRevising(page, 5);
});

test('marking by oneself leads to the surah list', async () => {
  const page = await firstRun();
  await page.click(NEXT);
  await page.click('[data-testid=know-more]');
  await page.click('[data-testid=mark-myself]');
  await page.waitForFunction(() => location.hash === '#/surahs' && !document.querySelector('[data-testid=intro]'));
  assert.equal(await page.evaluate(() => window.__app.store.settings.seenIntro), true);
});

test('opened again from About it can be closed where it was, and never takes away an older mark', async () => {
  const setup = await openApp(browser, server, { query: '?test' });
  const learned = await ids(setup.page, [[112, 1], [112, 2]]);
  await setup.context.close();
  open = await openApp(browser, server, { path: 'about', query: '?test', learned });
  const { page } = open;
  await page.click('[data-testid=show-intro]');
  await at(page, 'what');
  assert.equal(await page.textContent(SKIP), 'Close');
  await toStart(page);
  await page.click(SKIP);
  await page.waitForSelector('[data-testid=intro]', { state: 'detached' });
  assert.equal(await page.evaluate(() => location.hash), '#/about');
  assert.equal(await page.evaluate(() => document.activeElement.dataset.testid), 'show-intro');
  assert.equal(await page.evaluate(() => window.__app.engine.isActive), false);

  await page.click('[data-testid=show-intro]');
  await page.click(NEXT);
  // A list already in use is asked about before all of it is marked.
  await page.click(know('whole'));
  await page.click('.dialog .btn:has-text("Cancel")');
  assert.equal(await count(page), 2);
  await page.click(know('whole'));
  await page.click('.dialog .btn.primary');
  await page.waitForFunction(() => window.__app.store.learned.size === 6236);
  await page.click(know('whole'));
  assert.equal(await count(page), 2);
  await page.click(know('last10'));
  // Whatever mode was on, revising is the learned ayahs.
  await page.evaluate(() => window.__app.engine.setMode('FULL_SURAH'));
  await page.click(NEXT);
  await page.click('[data-testid=start-listen]');
  await assertRevising(page, 48);
});

test('whoever has seen the old guide does not get the new one', async () => {
  open = await openApp(browser, server, { path: 'player', query: '?test', settings: { seenIntro: true } });
  await open.page.waitForTimeout(300);
  assert.equal(await open.page.locator('[data-testid=intro]').count(), 0);
});

test('the showing goes through listening and reciting by itself, silently, and can be seen again', async () => {
  const page = await firstRun({
    setup: (context) => context.addInitScript(() => { navigator.mediaDevices.getUserMedia = () => { throw new Error('the guide asked for the microphone'); }; }),
  });
  const words = (state) => page.locator(`[data-testid=guide-demo] .word.${state}`).count();
  await page.waitForSelector('[data-testid=guide-demo] .word.active');
  assert.equal(await words('covered'), 0);
  await page.waitForSelector('[data-testid=guide-demo][data-step="5"]', { timeout: 10000 });
  assert.equal(await words('covered'), 4);
  await page.waitForSelector('[data-testid=guide-demo] .word.fixing', { timeout: 10000 });
  await page.waitForSelector('[data-testid=guide-demo][data-step="10"]', { timeout: 10000 });
  assert.equal(await words('covered'), 0);
  await page.click('[data-testid=guide-demo-again]');
  await page.waitForSelector('[data-testid=guide-demo] .word.active');
  assert.equal(await page.evaluate(() => window.__app.engine.isActive), false);
});

test('every step fits small, sideways and enlarged screens, in every language and theme', async () => {
  for (const [locale, width, height, scale, theme] of [
    ['en-GB', 390, 844, 1, 'LIGHT'], ['en-GB', 390, 844, 1, 'DARK'], ['ur-PK', 390, 844, 1, 'LIGHT'], ['ar-EG', 390, 844, 1, 'LIGHT'],
    ['en-GB', 320, 568, 1, 'DARK'], ['ur-PK', 320, 568, 2, 'LIGHT'], ['ar-EG', 320, 568, 1, 'DARK'],
    ['id-ID', 320, 568, 2, 'LIGHT'], ['ar-EG', 667, 320, 1, 'LIGHT'], ['en-GB', 667, 320, 2, 'DARK'],
  ]) {
    const where = `${locale} ${width}x${height} x${scale} ${theme}`;
    const context = await browser.newContext({ serviceWorkers: 'block', locale, viewport: { width, height }, reducedMotion: 'reduce' });
    const { page, errors } = await openApp(browser, server, { seenIntro: false, query: '?test', context });
    await at(page, 'what');
    // The system font differs: Verdana stands in for the widest.
    if (scale === 2) await page.addStyleTag({ content: 'body, button { font-family: Verdana, "DejaVu Sans", sans-serif !important; }' });
    await page.evaluate(([s, t]) => {
      document.documentElement.style.fontSize = `${s * 100}%`;
      window.__app.store.setSetting('theme', t);
    }, [scale, theme]);
    const check = async (step) => {
      const wide = await page.evaluate(() => {
        const box = document.querySelector('.welcome');
        return {
          page: document.documentElement.scrollWidth - innerWidth,
          out: [...box.querySelectorAll('*')].filter((e) => {
            const b = e.getBoundingClientRect();
            return b.width > 1 && (b.left < -1 || b.right > innerWidth + 1) && !e.closest('.sr-only');
          }).map((e) => e.outerHTML.slice(0, 80)),
        };
      });
      assert.deepEqual(wide, { page: 0, out: [] }, `${where}, ${step}`);
      // The way on is in sight without scrolling, but where the whole page scrolls.
      if (height > 420) {
        const foot = await page.locator('.guide-foot').boundingBox();
        assert.ok(foot.y + foot.height <= height + 1, `${where}, ${step}: the buttons are in sight`);
      }
      if (process.env.SHOTS) await page.screenshot({ path: `${process.env.SHOTS}/${step}-${locale}-${width}x${height}-${scale}-${theme}.png` });
    };
    await check('1-what');
    await page.click(NEXT);
    await check('2-know-empty');
    await page.click(know('fatiha'));
    await page.click(know('last10'));
    await check('2-know');
    await page.click('[data-testid=know-more]');
    await page.click('[data-testid=mark-by-juz]');
    await check('2-more');
    await page.click('[data-testid=add-by-description]');
    await check('2-type');
    await page.click(BACK);
    await page.click(BACK);
    await at(page, 'know');
    await page.click(NEXT);
    await check('3-start');
    await page.click('[data-testid=start-listen]');
    await assertRevising(page, 55);
    assert.deepEqual(errors, [], where);
    await context.close();
  }
});

test('the surah list and the player with nothing marked fit a small phone', async () => {
  for (const [locale, width] of [['en-GB', 390], ['ur-PK', 320], ['id-ID', 320]]) {
    const context = await browser.newContext({ serviceWorkers: 'block', locale, viewport: { width, height: 700 } });
    const { page } = await openApp(browser, server, { seenIntro: false, query: '?test', context });
    await page.click(SKIP);
    await page.waitForSelector('[data-testid=choose-known]');
    await page.evaluate(() => { location.hash = '#/player'; });
    await page.waitForSelector('[data-testid=tip-start]');
    const fits = () => page.evaluate(() => document.documentElement.scrollWidth - innerWidth);
    assert.equal(await fits(), 0, `${locale}, the player`);
    if (process.env.SHOTS) await page.screenshot({ path: `${process.env.SHOTS}/player-empty-list-${locale}.png` });
    // Its text says more in the other two tips.
    await page.click('[data-testid=open-actions-menu]');
    await page.click('[data-testid=mode-REVISE]');
    await page.waitForSelector('[data-testid=tip-learned]');
    assert.equal(await fits(), 0, `${locale}, nothing to revise`);
    if (process.env.SHOTS) await page.screenshot({ path: `${process.env.SHOTS}/tip-learned-${locale}.png` });
    await page.click('[data-testid=recite]');
    await page.click('.dialog .btn:not(.primary)');
    await page.waitForSelector('[data-testid=tip-recite]');
    assert.equal(await fits(), 0, `${locale}, reciting`);
    if (process.env.SHOTS) await page.screenshot({ path: `${process.env.SHOTS}/tip-recite-${locale}.png` });
    await page.evaluate(() => { location.hash = '#/surahs'; });
    await page.waitForSelector('[data-testid=choose-known]');
    assert.equal(await fits(), 0, `${locale}, the surah list`);
    if (process.env.SHOTS) await page.screenshot({ path: `${process.env.SHOTS}/surahs-empty-${locale}.png` });
    await context.close();
  }
});
