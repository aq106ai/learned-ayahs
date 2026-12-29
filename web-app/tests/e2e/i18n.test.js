// The interface language: chosen in Settings, applied on reload, right to left for Urdu and Arabic.
import { after, before, test } from 'node:test';
import assert from 'node:assert/strict';
import { ids, launchBrowser, openApp, startServer } from './harness.js';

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

const layout = (page) => page.evaluate(() => ({
  lang: document.documentElement.lang,
  dir: document.documentElement.dir,
  overflow: document.documentElement.scrollWidth - document.documentElement.clientWidth,
  nav: [...document.querySelectorAll('#nav a span')].map((s) => s.textContent),
}));

test('choosing Urdu in Settings reloads the app in Urdu, right to left, without sideways scrolling', async () => {
  const { page, context, errors } = await openApp(browser, server, { path: 'settings', query: '?test' });
  assert.equal((await layout(page)).dir, 'ltr');
  await Promise.all([page.waitForEvent('load'), page.click('[data-testid=ui-language-ur]')]);
  await page.waitForSelector('#view > :not(.boot)');
  const l = await layout(page);
  assert.deepEqual([l.lang, l.dir, l.overflow], ['ur', 'rtl', 0]);
  assert.ok(l.nav.includes('سیٹنگز'), l.nav.join(','));
  assert.equal(await page.getAttribute('[data-testid=ui-language-ur]', 'aria-checked'), 'true');
  // Surah names in Arabic script; the reference parser still reads Latin names.
  await page.evaluate(async (l2) => window.__app.store.setLearnedIds(l2), await ids(page, [[112, 1]]));
  await page.click('[data-testid=nav-surahs]');
  await page.waitForFunction(() => document.body.textContent.includes('الإخلاص'));
  // Back to English, and the choice sticks across reloads.
  await page.click('[data-testid=nav-settings]');
  await Promise.all([page.waitForEvent('load'), page.click('[data-testid=ui-language-en]')]);
  await page.waitForSelector('#view > :not(.boot)');
  assert.deepEqual((await layout(page)).dir, 'ltr');
  assert.deepEqual(errors, []);
  await context.close();
});

test('an Indonesian browser gets the app in Indonesian, left to right', async () => {
  const context = await browser.newContext({ serviceWorkers: 'block', locale: 'id-ID', viewport: { width: 360, height: 740 } });
  const { page, errors } = await openApp(browser, server, { path: 'surahs', query: '?test', context });
  const l = await layout(page);
  assert.deepEqual([l.lang, l.dir, l.overflow], ['id', 'ltr', 0]);
  assert.equal(await page.textContent('[data-testid=mark-many] .name'), 'Tandai banyak ayat sekaligus');
  assert.match(await page.textContent('[data-testid=surah-112]'), /Al-Ikhlas.*4 ayat/);
  assert.deepEqual(errors, []);
  await context.close();
});

test('About fits the smallest phone, in any language, large text too', async () => {
  for (const locale of ['en-GB', 'ur-PK', 'ar-EG', 'id-ID']) {
    const context = await browser.newContext({ serviceWorkers: 'block', locale, viewport: { width: 320, height: 568 } });
    const { page, errors } = await openApp(browser, server, { path: 'about', query: '?test', context });
    await page.waitForSelector('[data-testid=sources]');
    await page.addStyleTag({ content: 'body { font-family: Verdana, "DejaVu Sans", sans-serif !important; }' });
    for (const size of ['100%', '200%']) {
      await page.evaluate((s) => { document.documentElement.style.fontSize = s; }, size);
      assert.equal((await layout(page)).overflow, 0, `${locale} ${size}`);
      const out = await page.$$eval('.about *', (els) => els.filter((e) => e.offsetWidth && (e.getBoundingClientRect().right > innerWidth + 1 || e.getBoundingClientRect().left < -1)).map((e) => e.textContent.slice(0, 40)));
      assert.deepEqual(out, [], `${locale} ${size}`);
    }
    assert.deepEqual(errors, []);
    await context.close();
  }
});

test('Settings does not scroll sideways on the smallest phone, in any language', async () => {
  for (const locale of ['en-GB', 'ur-PK', 'ar-EG', 'id-ID']) {
    const context = await browser.newContext({ serviceWorkers: 'block', locale, viewport: { width: 320, height: 568 } });
    const { page } = await openApp(browser, server, { path: 'settings', query: '?test', context });
    await page.waitForSelector('[data-testid=save-offline]');
    // The system font differs: Verdana stands in for the widest.
    await page.addStyleTag({ content: 'body { font-family: Verdana, "DejaVu Sans", sans-serif !important; }' });
    assert.equal((await layout(page)).overflow, 0, locale);
    // Nor is anything cut off, or kept in reach only by a page that hides its overflow.
    const out = await page.$$eval('#view .btn, #view .card', (els) => els.filter((e) => e.offsetWidth && (e.getBoundingClientRect().right > innerWidth || e.getBoundingClientRect().left < 0 || e.scrollWidth > e.clientWidth + 1)).map((e) => e.textContent.slice(0, 40)));
    assert.deepEqual(out, [], locale);
    await page.setViewportSize({ width: 360, height: 740 });
    await page.addStyleTag({ content: 'html { font-size: 200% !important; } body { font-family: inherit; }' });
    const wide = await page.$$eval('[data-testid^=content-mushaf]', (els) => els.map((e) => Math.round(Math.max(0, e.getBoundingClientRect().right - innerWidth, -e.getBoundingClientRect().left))));
    assert.deepEqual(wide, [0, 0, 0], `${locale}, large text`);
    await context.close();
  }
});

test('labels made outside the views are translated too', async () => {
  const context = await browser.newContext({ serviceWorkers: 'block', locale: 'id-ID', viewport: { width: 390, height: 844 } });
  const { page, errors } = await openApp(browser, server, { path: 'settings', query: '?test', context });
  await page.click('[data-testid=intro-skip]'); // the page behind the welcome takes no typing
  await page.waitForFunction(() => location.hash === '#/surahs');
  await page.evaluate(() => { location.hash = '#/settings'; });
  await page.waitForSelector('[data-testid=content-translation]');
  assert.ok(await page.getByLabel('Bahasa terjemahan').count());
  await page.evaluate(() => { location.hash = '#/video/112/1'; });
  assert.match(await page.textContent('[data-testid=video-aspect-SQUARE]'), /Persegi/);
  await page.evaluate(() => { location.hash = '#/add'; });
  await page.fill('[data-testid=description-field]', '112:1, xyz1');
  assert.equal(await page.textContent('[data-testid=description-preview]'), 'Akan menandai 1 ayat.');
  assert.ok(await page.getByText('Diabaikan: xyz1').isVisible());
  assert.deepEqual(errors, []);
  await context.close();
});

test('the browser language is followed until one is chosen, at phone width too', async () => {
  const context = await browser.newContext({ serviceWorkers: 'block', locale: 'ar-EG', viewport: { width: 390, height: 844 } });
  const { page, errors } = await openApp(browser, server, { path: 'player', query: '?test', context: await (async () => {
    await context.addInitScript(() => {
      if (!localStorage.getItem('la:v1:guest')) localStorage.setItem('la:v1:guest', JSON.stringify({ learned: [], bookmarks: [], settings: { seenIntro: true }, progress: {} }));
    });
    return context;
  })() });
  const l = await layout(page);
  assert.deepEqual([l.lang, l.dir, l.overflow], ['ar', 'rtl', 0]);
  assert.equal(await page.locator('[data-testid=ui-language-browser]').count(), 0, 'no picker on the player');
  assert.deepEqual(errors, []);
  await context.close();
});
