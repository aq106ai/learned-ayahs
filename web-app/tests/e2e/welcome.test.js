// The welcome guide's last page and where it leads: to the player once anything is marked in it, by
// whichever way, and to the surah list otherwise.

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

const NEXT = '[data-testid=intro-next]';
const toMarking = async (page) => {
  await page.waitForSelector('[data-testid=intro]');
  for (let i = 0; i < 5; i++) await page.click(NEXT);
  await page.waitForSelector('[data-testid=intro-mark]');
};
const firstRun = async (options = {}) => {
  const opened = await openApp(browser, server, { seenIntro: false, query: '?test', ...options });
  await toMarking(opened.page);
  return opened;
};
/** The guide is over and the player is on screen, with exactly these ayahs to play. */
const assertRevising = async (page, count) => {
  await page.waitForFunction(() => location.hash === '#/player' && !document.querySelector('[data-testid=intro]'));
  const now = await page.evaluate(() => {
    const { engine, store } = window.__app;
    return [store.learned.size, engine.mode, engine.master.length, store.learned.has(engine.track.globalId), store.settings.seenIntro];
  });
  assert.deepEqual(now, [count, 'REVISE', count, true, true]);
};
const closed = (page, hash) => page.waitForFunction((h) => location.hash === h && !document.querySelector('[data-testid=intro]'), hash);

test('a hafiz marks everything in one tap and goes straight to the player; Undo takes that away again', async () => {
  const { page, context, errors } = await firstRun();
  assert.match(await page.textContent('[data-testid=whole-quran]'), /I'm a hafiz/);
  assert.equal(await page.textContent(NEXT), 'Begin');
  await page.click('[data-testid=whole-quran]');
  assert.equal(await page.textContent(NEXT), 'Start revising');
  await page.click('[data-testid=whole-quran-undo]');
  assert.equal(await page.textContent(NEXT), 'Begin');
  // By keyboard: the focus went back to the button that Undo restored.
  await page.keyboard.press('Enter');
  await page.waitForSelector('[data-testid=whole-quran-undo]');
  await page.focus(NEXT);
  await page.keyboard.press('Enter');
  await assertRevising(page, 6236);
  // The guide does not come back.
  await page.reload();
  await page.waitForSelector('#view > :not(.boot)');
  assert.equal(await page.locator('[data-testid=intro]').count(), 0);
  assert.deepEqual(errors, []);
  await context.close();
});

test('a marked juz leads to the player', async () => {
  const { page, context, errors } = await firstRun();
  await page.click('[data-testid=mark-by-juz]');
  await page.click('[data-testid=juz-30]');
  await page.click(NEXT);
  await assertRevising(page, 564);
  assert.equal(await page.evaluate(() => window.__app.engine.surah), 78);
  assert.deepEqual(errors, []);
  await context.close();
});

test('typing the ayahs is a step of the guide: back returns to it, adding leads to the player', async () => {
  const { page, context, errors } = await firstRun();
  await page.click('[data-testid=add-by-description]');
  await page.waitForSelector('[data-testid=intro-type] [data-testid=copy-llm-prompt]');
  assert.equal(await page.isVisible(NEXT), false);
  await page.fill('[data-testid=description-field]', '112');
  await page.click('[data-testid=intro-type-back]');
  await page.waitForSelector('[data-testid=mark-by-juz]');
  assert.equal(await page.isVisible(NEXT), true);
  assert.equal(await page.evaluate(() => document.activeElement.dataset.testid), 'add-by-description');
  assert.equal(await page.evaluate(() => window.__app.store.learned.size), 0);
  await page.click('[data-testid=add-by-description]');
  await page.fill('[data-testid=description-field]', '112, 2:255');
  await page.click('[data-testid=description-apply]');
  await assertRevising(page, 5);
  assert.deepEqual(errors, []);
  await context.close();
});

test('an imported file leads to the player; one turned down leaves the guide open', async () => {
  const { page, context, errors } = await firstRun();
  const file = { name: 'learned.json', mimeType: 'application/json', buffer: Buffer.from(JSON.stringify({ format: 'learned-ayahs', version: 1, ayahs: ['112', '2:255'] })) };
  for (const answer of ['Cancel', 'Add 5 ayahs']) {
    const chooser = page.waitForEvent('filechooser');
    await page.click('[data-testid=import]');
    await (await chooser).setFiles(file);
    await page.click(`.dialog .btn:has-text("${answer}")`);
    if (answer === 'Cancel') assert.equal(await page.textContent(NEXT), 'Begin');
  }
  await assertRevising(page, 5);
  assert.deepEqual(errors, []);
  await context.close();
});

test('marking by oneself, or marking nothing, leads to the surah list', async () => {
  for (const leave of [
    (page) => page.click('[data-testid=mark-myself]'),
    (page) => page.click(NEXT),
  ]) {
    const { page, context, errors } = await firstRun();
    await leave(page);
    await closed(page, '#/surahs');
    assert.equal(await page.evaluate(() => window.__app.store.settings.seenIntro), true);
    assert.deepEqual(errors, []);
    await context.close();
  }
  const { page, context } = await openApp(browser, server, { seenIntro: false, query: '?test' });
  await page.click('[data-testid=intro-skip]');
  await closed(page, '#/surahs');
  await context.close();
});

test('opened again from Settings, it goes to the player only if something was marked in it', async () => {
  const learned = await (async () => {
    const { page, context } = await openApp(browser, server, { query: '?test' });
    const list = await ids(page, [[112, 1], [112, 2]]);
    await context.close();
    return list;
  })();
  const { page, context, errors } = await openApp(browser, server, { path: 'settings', query: '?test', learned });
  await page.click('[data-testid=show-intro]');
  await page.click(NEXT);
  // Choosing a language reloads the page; the guide is where it was, and still knows what was marked before it.
  await Promise.all([page.waitForEvent('load'), page.click('[data-testid=intro] [data-testid=ui-language-en]')]);
  await page.waitForSelector('[data-testid=intro-look]');
  for (let i = 0; i < 4; i++) await page.click(NEXT);
  assert.equal(await page.textContent(NEXT), 'Close');
  await page.click(NEXT);
  await closed(page, '#/settings');

  await page.click('[data-testid=show-intro]');
  await toMarking(page);
  await page.click('[data-testid=mark-by-juz]');
  await page.click('[data-testid=juz-1]');
  // Marked in the guide, then the page is loaded again: that still counts.
  await page.reload();
  await page.waitForSelector('[data-testid=intro-mark]');
  assert.equal(await page.textContent(NEXT), 'Start revising');
  // Marked on another device meanwhile, it shows; and Undo takes back only what the tap here added.
  await page.evaluate(() => window.__app.store.addLearned([6236]));
  await page.click('[data-testid=whole-quran]');
  await page.getByRole('button', { name: 'Mark all learned' }).click();
  await page.evaluate(() => window.__app.store.removeLearned([6236]));
  assert.equal(await page.locator('[data-testid=whole-quran]').count(), 1, 'no longer every ayah');
  // Whatever mode was on, "Start revising" is the learned ayahs. Behind the guide nothing takes the focus.
  await page.evaluate(() => { const { store, engine } = window.__app; store.setLearnedIds([...store.learned].filter((id) => id <= 148 || id === 6222 || id === 6223)); engine.setMode('FULL_SURAH'); });
  assert.equal(await page.evaluate(() => document.getElementById('app').inert), true);
  await page.click(NEXT);
  await assertRevising(page, 150);
  assert.equal(await page.evaluate(() => document.getElementById('app').inert), false);

  await page.goto(`${server.url}?test#/settings`);
  await page.click('[data-testid=show-intro]');
  await toMarking(page);
  await page.click('[data-testid=mark-myself]');
  await closed(page, '#/surahs');
  assert.deepEqual(errors, []);
  await context.close();
});

test('no page of the welcome is wider than a small phone in large text, whatever its font', async () => {
  const context = await browser.newContext({ serviceWorkers: 'block', locale: 'id-ID', viewport: { width: 320, height: 568 } });
  const { page } = await openApp(browser, server, { seenIntro: false, query: '?test', context });
  // The system font differs: Verdana stands in for the widest.
  await page.addStyleTag({ content: 'body, button { font-family: Verdana, "DejaVu Sans", sans-serif !important; } html { font-size: 200% !important; }' });
  for (let n = 1; n <= 6; n++) {
    if (n > 1) await page.click(NEXT);
    assert.equal(await page.$eval('.intro-body', (el) => el.scrollWidth - el.clientWidth), 0, `page ${n}`);
  }
  await page.click('[data-testid=whole-quran]');
  await page.waitForSelector('[data-testid=whole-quran-undo]');
  assert.equal(await page.$eval('.intro-body', (el) => el.scrollWidth - el.clientWidth), 0, 'all marked');
  if (process.env.SHOTS) await page.screenshot({ path: `${process.env.SHOTS}/all-marked.png` });
  await context.close();
});

test('the marking page fits small, sideways and enlarged screens, in every language and theme', async () => {
  for (const [locale, width, height, scale, theme] of [
    ['en-GB', 320, 568, 1, 'DARK'], ['ur-PK', 320, 568, 2, 'LIGHT'], ['ar-EG', 320, 568, 1, 'DARK'],
    ['id-ID', 320, 568, 2, 'LIGHT'], ['ar-EG', 667, 320, 1, 'LIGHT'], ['en-GB', 667, 320, 2, 'DARK'],
  ]) {
    const context = await browser.newContext({ serviceWorkers: 'block', locale, viewport: { width, height } });
    const { page, errors } = await openApp(browser, server, { seenIntro: false, query: '?test', context });
    await page.evaluate(([s, t]) => {
      document.documentElement.style.fontSize = `${s * 100}%`;
      window.__app.store.setSetting('theme', t);
    }, [scale, theme]);
    await toMarking(page);
    const where = `${locale} ${width}x${height} x${scale}`;
    const fits = () => page.evaluate(() => {
      const box = document.querySelector('.dialog.intro');
      const r = box.getBoundingClientRect();
      const wide = [...box.querySelectorAll('*')].filter((e) => {
        const b = e.getBoundingClientRect();
        return b.width > 1 && (b.left < r.left - 1 || b.right > r.right + 1) && !e.closest('.sr-only');
      }).map((e) => e.outerHTML.slice(0, 80));
      return { page: document.documentElement.scrollWidth - innerWidth, body: document.querySelector('.intro-body').scrollWidth - document.querySelector('.intro-body').clientWidth, wide };
    });
    assert.deepEqual(await fits(), { page: 0, body: 0, wide: [] }, where);
    assert.equal(await page.evaluate(() => document.querySelector('.dialog.intro').scrollTop), 0, `${where}: starts at its top`);
    if (process.env.SHOTS) await page.screenshot({ path: `${process.env.SHOTS}/mark-${locale}-${width}-${scale}.png` });
    await page.click('[data-testid=mark-by-juz]');
    assert.deepEqual(await fits(), { page: 0, body: 0, wide: [] }, `${where}, the juz`);
    if (process.env.SHOTS) await page.screenshot({ path: `${process.env.SHOTS}/juz-${locale}-${width}-${scale}.png` });
    await page.click('[data-testid=whole-quran]');
    assert.deepEqual(await fits(), { page: 0, body: 0, wide: [] }, `${where}, all marked`);
    await page.click('[data-testid=add-by-description]');
    assert.deepEqual(await fits(), { page: 0, body: 0, wide: [] }, `${where}, typing`);
    if (process.env.SHOTS) await page.screenshot({ path: `${process.env.SHOTS}/type-${locale}-${width}-${scale}.png` });
    await page.click('[data-testid=intro-type-back]');
    // The way on can always be reached.
    await page.click(NEXT);
    await assertRevising(page, 6236);
    assert.deepEqual(errors, [], where);
    await context.close();
  }
});
