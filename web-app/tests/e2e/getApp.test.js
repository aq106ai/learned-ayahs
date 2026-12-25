// Getting the Android app: the menu's item, the page with the steps, and the card on Android devices.

import { after, before, test } from 'node:test';
import assert from 'node:assert/strict';
import { launchBrowser, openApp, startServer } from './harness.js';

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

const ANDROID = 'Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36';
const CARD = '[data-testid=get-app-card]';
const count = (page, selector = CARD) => page.locator(selector).count();
/** A phone with a list already marked, as `openApp` would seed it. */
async function onPhone({ userAgent = ANDROID, width = 390, height = 844, locale = 'en-GB', seenIntro = true, learned = [6222, 6223, 6224, 6225], setup, ...options } = {}) {
  const context = await browser.newContext({ serviceWorkers: 'block', userAgent, locale, viewport: { width, height }, isMobile: true, hasTouch: true });
  await context.addInitScript((p) => {
    if (!localStorage.getItem('la:v1:guest')) localStorage.setItem('la:v1:guest', JSON.stringify(p));
  }, { learned, bookmarks: [], settings: { seenIntro }, progress: {} });
  if (setup) await setup(context);
  return openApp(browser, server, { path: 'player', query: '?test', ...options, context });
}

test('the side panel leads to the page, with its steps and links', async () => {
  const { page, context, errors } = await openApp(browser, server, { path: 'surahs', query: '?test' });
  assert.equal(await count(page), 0, 'no card on a computer');
  await page.click('.sidebar [data-testid=nav-android]');
  await page.waitForSelector('[data-testid=get-app-page]');
  assert.equal(new URL(page.url()).hash, '#/android');
  assert.match(await page.title(), /^Get the Android app/);
  assert.equal(await page.getAttribute('.sidebar [data-testid=nav-android]', 'aria-current'), 'page');
  assert.equal(await count(page, '.steps > li'), 3);
  for (const [id, url] of [['android-group', 'https://groups.google.com/g/linkedinhelpers'], ['android-play', 'https://play.google.com/apps/testing/com.quran.learnedayahs']]) {
    const link = page.locator(`[data-testid=${id}]`);
    assert.deepEqual([await link.getAttribute('href'), await link.getAttribute('target'), await link.getAttribute('rel')], [url, '_blank', 'noopener']);
  }
  await page.click('[data-testid=android-export]');
  await page.waitForFunction(() => document.activeElement?.dataset.testid === 'export');
  const box = await page.locator('[data-testid=export]').boundingBox();
  assert.ok(box.y >= 0 && box.y + box.height <= 860, 'Export is on screen');
  assert.deepEqual(errors, []);
  await context.close();
});

test('on an Android phone a card offers the app without covering anything or taking the focus', async () => {
  const { page, context, errors } = await onPhone();
  await page.waitForSelector(CARD);
  await page.waitForTimeout(400); // its entrance
  assert.equal(await page.evaluate(() => document.querySelector('#get-app').contains(document.activeElement)), false);
  const at = await page.evaluate(() => {
    const box = (s) => document.querySelector(s).getBoundingClientRect();
    return { card: box('[data-testid=get-app-card]').bottom, head: box('.player-head').top, controls: box('.controls').bottom, tabs: box('#tabbar').top, tall: document.documentElement.scrollHeight - innerHeight };
  });
  assert.ok(at.card <= at.head, JSON.stringify(at));
  assert.ok(Math.abs(at.controls - at.tabs) <= 8 && at.tall <= 1, `the controls are still on screen: ${JSON.stringify(at)}`);
  // The tab bar has no item for it; Settings has.
  assert.equal(await count(page, '#tabbar [data-testid=nav-android]'), 0);
  // Pressed, it opens the page, where it is not shown, and it never comes back.
  await page.click('[data-testid=get-app-open]');
  await page.waitForSelector('[data-testid=get-app-page]');
  assert.equal(await count(page), 0);
  assert.equal(await page.getAttribute('#tabbar [data-testid=nav-settings]', 'aria-current'), 'page');
  await page.click('#tabbar [data-testid=nav-settings]');
  await page.click('[data-testid=settings-android]');
  await page.waitForSelector('[data-testid=get-app-page]');
  await page.evaluate(() => { const now = Date.now(); Date.now = () => now + 400 * 864e5; location.hash = '#/player'; });
  await page.waitForSelector('.player');
  assert.equal(await count(page), 0);
  assert.deepEqual(errors, []);
  await context.close();
});

test('closed by keyboard, it stays away for thirty days', async () => {
  const { page, context, errors } = await onPhone({ path: 'surahs' });
  await page.focus('[data-testid=get-app-close]');
  await page.keyboard.press('Enter');
  assert.equal(await count(page), 0);
  assert.equal(await page.evaluate(() => document.activeElement.id), 'view', 'the focus is not lost');
  await page.reload();
  await page.waitForSelector('#view > :not(.boot)');
  await page.waitForFunction(() => window.__app);
  assert.equal(await count(page), 0);
  await page.evaluate((ago) => localStorage.setItem('la.getApp', String(Date.now() - ago)), 31 * 864e5);
  await page.reload();
  await page.waitForSelector(CARD);
  assert.deepEqual(errors, []);
  await context.close();
});

test('it waits for the welcome, and gives way to playing and reciting', async () => {
  const { page, context, errors } = await onPhone({ seenIntro: false });
  await page.waitForSelector('[data-testid=intro]');
  assert.equal(await count(page), 0);
  await page.click('[data-testid=intro-skip]');
  await page.waitForSelector(CARD);
  // The guide opened again from Settings.
  await page.evaluate(() => { location.hash = '#/settings'; });
  await page.click('[data-testid=show-intro]');
  await page.waitForSelector('[data-testid=intro]');
  assert.equal(await count(page), 0);
  await page.click('[data-testid=intro-skip]');
  await page.waitForSelector(CARD);
  await page.evaluate(() => { location.hash = '#/player'; });
  await page.click('[data-testid=play]');
  await page.waitForFunction(() => window.__app.engine.playing);
  assert.equal(await count(page), 0);
  // Not at every pause.
  await page.click('[data-testid=play]');
  await page.waitForFunction(() => !window.__app.engine.isActive);
  assert.equal(await count(page), 0);

  await page.reload();
  await page.waitForSelector(CARD);
  await page.click('[data-testid=recite]');
  await page.waitForSelector('.player.reciting');
  await page.waitForSelector(CARD, { state: 'detached' });
  assert.deepEqual(errors, []);
  await context.close();
});

test('absent on an iPhone, in a WebView and in the installed web app; no storage is no harm', async () => {
  const absent = async (options) => {
    const { page, context, errors } = await onPhone(options);
    await page.waitForFunction(() => window.__app);
    await page.waitForTimeout(100);
    assert.equal(await count(page), 0);
    assert.deepEqual(errors, []);
    await context.close();
  };
  await absent({ userAgent: 'Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1' });
  await absent({ userAgent: ANDROID.replace('; K)', '; K; wv)') });
  await absent({ setup: (context) => context.addInitScript(() => {
    const real = window.matchMedia.bind(window);
    window.matchMedia = (q) => (q === '(display-mode: standalone)' ? { ...real(q), matches: true } : real(q));
  }) });
  const { page, context, errors } = await onPhone({ setup: (c) => c.addInitScript(() => {
    for (const name of ['getItem', 'setItem']) {
      const real = Storage.prototype[name];
      Storage.prototype[name] = function (key, ...rest) { if (key === 'la.getApp') throw new Error('refused'); return real.call(this, key, ...rest); };
    }
  }) });
  await page.click('[data-testid=get-app-close]');
  await page.evaluate(() => { location.hash = '#/surahs'; });
  await page.waitForFunction(() => !document.querySelector('.player'));
  assert.equal(await count(page), 0);
  assert.deepEqual(errors, []);
  await context.close();
});

test('the card and the page fit small and enlarged screens, in every language and theme', async () => {
  for (const [locale, width, height, scale, theme] of [
    ['en-GB', 320, 568, 1, 'DARK'], ['en-GB', 320, 568, 2, 'LIGHT'], ['ur-PK', 320, 568, 2, 'DARK'],
    ['ar-EG', 390, 844, 1, 'LIGHT'], ['id-ID', 320, 568, 2, 'LIGHT'], ['ar-EG', 1000, 700, 1, 'DARK'],
  ]) {
    const { page, context, errors } = await onPhone({ locale, width, height });
    await page.evaluate(([s, t]) => {
      document.documentElement.style.fontSize = `${s * 100}%`;
      window.__app.store.setSetting('theme', t);
    }, [scale, theme]);
    await page.waitForSelector(CARD);
    await page.waitForTimeout(400);
    const where = `${locale} ${width} x${scale}`;
    const shot = async (name) => { if (process.env.SHOTS) await page.screenshot({ path: `${process.env.SHOTS}/${name}-${locale}-${width}-${scale}.png` }); };
    const fits = (root) => page.evaluate((r) => {
      const box = document.querySelector(r);
      const wide = [...box.querySelectorAll('*')].filter((e) => {
        const b = e.getBoundingClientRect();
        return b.width > 1 && (b.left < -1 || b.right > innerWidth + 1 || (e.matches('.btn') && e.scrollWidth > e.clientWidth + 1));
      }).map((e) => e.outerHTML.slice(0, 80));
      return { page: document.documentElement.scrollWidth - innerWidth, wide };
    }, root);
    assert.deepEqual(await fits('#get-app'), { page: 0, wide: [] }, `${where}, card`);
    const apart = await page.evaluate(() => {
      const [x, ...others] = ['.icon-only', '.text', '.primary'].map((s) => document.querySelector(`.get-app-card ${s}`).getBoundingClientRect());
      const card = document.querySelector('.get-app-card').getBoundingClientRect();
      return others.every((o) => o.right <= x.left || o.left >= x.right || o.top >= x.bottom) && card.bottom <= document.querySelector('.player-head').getBoundingClientRect().top;
    });
    assert.ok(apart, `${where}: nothing overlaps`);
    if (scale === 1) {
      const [play, below] = await page.evaluate(() => [document.querySelector('[data-testid=play]').getBoundingClientRect().bottom, document.querySelector('#tabbar').getBoundingClientRect().top || innerHeight]);
      assert.ok(play <= below, `${where}: Play is on screen`);
    }
    await shot('card');
    await page.evaluate(() => { location.hash = '#/android'; });
    await page.waitForSelector('[data-testid=get-app-page]');
    assert.deepEqual(await fits('#view'), { page: 0, wide: [] }, `${where}, page`);
    await shot('page');
    assert.deepEqual(errors, [], where);
    await context.close();
  }
});
