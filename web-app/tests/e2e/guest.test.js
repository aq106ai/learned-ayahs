// Guest (no account) flows: first run, marking ayahs, add by description, Android import/export,
// settings. Everything stays in the browser.

import { after, before, test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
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

const learnedIds = (page) => page.evaluate(() => [...window.__app.store.learned].sort((a, b) => a - b));

test('first run asks for no agreement; the sources, and why to revise, are in About and nowhere else', async () => {
  const { page, context, errors } = await openApp(browser, server, { seenIntro: false, query: '?test' });
  await page.waitForSelector('[data-testid=intro]');
  assert.equal(await page.locator('[data-testid=terms]').count(), 0);
  // Someone new starts in Light.
  assert.equal(await page.getAttribute('html', 'data-theme'), 'light');
  await page.click('[data-testid=intro-skip]');
  await page.waitForSelector('[data-testid=intro]', { state: 'detached' });
  await page.click('#nav [data-testid=nav-about]');
  await page.waitForSelector('[data-testid=about-page]');
  assert.equal(await page.getAttribute('#nav [data-testid=nav-about]', 'aria-current'), 'page');
  const sources = await page.textContent('[data-testid=sources]');
  assert.match(sources, /EveryAyah/);
  assert.match(sources, /Tanzil/);
  assert.match(sources, /Wikimedia Commons/);
  assert.match(sources, /Recite & review \(MIT License\): Tilawa/);
  assert.match(sources, /ONNX Runtime/);
  assert.match(await page.textContent('[data-testid=hadith]'), /Keep refreshing your knowledge.*Sahih al-Bukhari 5033/);
  assert.equal(await page.getAttribute('[data-testid=about-privacy]', 'href'), 'https://github.com/aq106ai/learned-ayahs/blob/main/PRIVACY.md');
  // On a phone the tab bar has no item for it; Settings has, and keeps nothing of it.
  await page.setViewportSize({ width: 390, height: 844 });
  assert.equal(await page.locator('#tabbar [data-testid=nav-about]').count(), 0);
  assert.equal(await page.getAttribute('#tabbar [data-testid=nav-settings]', 'aria-current'), 'page');
  await page.click('#tabbar [data-testid=nav-settings]');
  await page.waitForSelector('[data-testid=settings-about]');
  assert.equal(await page.locator('[data-testid=sources], [data-testid=hadith], [data-testid=show-intro]').count(), 0);
  await page.click('[data-testid=settings-about]');
  await page.waitForSelector('[data-testid=about-page]');
  assert.deepEqual(errors, []);
  await context.close();
});

test('"Mark many ayahs at once" can mark the whole Qur\'an; Undo puts back what was there; a juz is one tap', async () => {
  const { page, context, errors } = await openApp(browser, server, { path: 'many', query: '?test', learned: [1, 2, 3] });
  // Undo goes with the page, so a list already in use is asked about first.
  await page.click('[data-testid=whole-quran]');
  assert.deepEqual(await learnedIds(page), [1, 2, 3]);
  await page.click('.dialog .btn.primary:has-text("Mark all learned")');
  await page.waitForSelector('[data-testid=whole-quran-undo]');
  assert.equal((await learnedIds(page)).length, 6236);
  // The juz are out of the way until they are asked for.
  assert.equal(await page.isVisible('[data-testid=juz-picker]'), false);
  assert.equal(await page.getAttribute('[data-testid=mark-by-juz]', 'aria-expanded'), 'false');
  await page.click('[data-testid=mark-by-juz]');
  assert.equal(await page.getAttribute('[data-testid=mark-by-juz]', 'aria-expanded'), 'true');
  assert.equal(await page.isVisible('[data-testid=juz-picker]'), true);
  assert.equal(await page.getAttribute('[data-testid=juz-17]', 'aria-pressed'), 'true');
  await page.click('[data-testid=whole-quran-undo]');
  assert.deepEqual(await learnedIds(page), [1, 2, 3]);
  assert.equal(await page.getAttribute('[data-testid=juz-1]', 'aria-label'), 'Juz 1, 3 of 148 learned');
  await page.click('[data-testid=juz-30]');
  assert.equal((await learnedIds(page)).length, 567);
  await page.click('[data-testid=juz-30]');
  assert.deepEqual(await learnedIds(page), [1, 2, 3]);
  // With nothing marked, one tap does it.
  await page.evaluate(() => window.__app.store.setLearnedIds([]));
  await page.click('[data-testid=whole-quran]');
  assert.equal((await learnedIds(page)).length, 6236);
  assert.deepEqual(errors, []);
  await context.close();
});

test('with nothing marked, the surah list and the player lead with one thing to do', async () => {
  const { page, context, errors } = await openApp(browser, server, { path: 'surahs', query: '?test' });
  assert.equal(await page.isVisible('[data-testid=choose-known]'), true);
  assert.equal(await page.isVisible('[data-testid=mark-many]'), false);
  await page.click('[data-testid=nav-player]');
  await page.click('[data-testid=open-actions-menu]');
  await page.click('[data-testid=mode-REVISE]');
  await page.click('[data-testid=tip-learned] [data-testid=tip-choose]');
  // Straight to the question, which has no Back here; Close goes back to the player.
  await page.waitForSelector('[data-testid=intro][data-page=know]');
  assert.equal(await page.isVisible('[data-testid=intro-back]'), false);
  await page.click('[data-testid=know-last10]');
  await page.click('[data-testid=intro-skip]');
  await page.waitForSelector('[data-testid=intro]', { state: 'detached' });
  assert.equal(await page.evaluate(() => location.hash), '#/player');
  assert.equal(await page.locator('.start-tip').count(), 0);
  await page.click('[data-testid=nav-surahs]');
  await page.waitForSelector('[data-testid=revise]');
  assert.equal(await page.isVisible('[data-testid=choose-known]'), false);
  assert.equal(await page.isVisible('[data-testid=mark-many]'), true);
  assert.equal(await page.textContent('[data-testid=revise]'), 'Start revising');
  assert.deepEqual(errors, []);
  await context.close();
});

test('marking many at once: a juz, then everything once asked, plays all of it, and asks before clearing it', async () => {
  const { page, context, errors } = await openApp(browser, server, { path: 'surahs', query: '?test' });
  assert.equal(await page.isVisible('[data-testid=revise]'), false);
  assert.equal(await page.isVisible('[data-testid=surah-hint]'), true);
  // A search has the page to itself.
  await page.fill('.search input', 'ikhlas');
  assert.equal(await page.isVisible('[data-testid=choose-known]'), false);
  await page.goto(`${server.url}?test#/many`);
  await page.click('[data-testid=mark-by-juz]');
  await page.click('[data-testid=juz-1]');
  assert.equal((await learnedIds(page)).length, 148);
  assert.equal(await page.textContent('[data-testid=learned-count]'), '148');
  await page.click('[data-testid=whole-quran]');
  await page.click('.dialog .btn:has-text("Cancel")');
  assert.equal((await learnedIds(page)).length, 148);
  await page.click('[data-testid=whole-quran]');
  await page.click('.dialog .btn.primary');
  await page.waitForFunction(() => window.__app.store.learned.size === 6236);
  // An empty list had started the player in Full Surah Mode; the first marks end that at once.
  assert.equal(await page.evaluate(() => window.__app.engine.mode), 'REVISE');
  await page.waitForFunction(() => window.__app?.engine.queue.length === 6236);
  // Undo goes with the page. After that everything can be unmarked, with an export offered first.
  await page.waitForSelector('[data-testid=whole-quran-undo]');
  await page.click('.btn.ghost:has-text("Surahs")');
  assert.equal(await page.isVisible('[data-testid=surah-hint]'), false);
  await page.click('[data-testid=mark-many]');
  await page.click('[data-testid=unmark-all]');
  const saved = page.waitForEvent('download');
  await page.click('.dialog .btn:has-text("Export")');
  await saved;
  await page.click('.dialog .btn.danger');
  await page.waitForFunction(() => window.__app.store.learned.size === 0);
  assert.equal(await page.evaluate(() => window.__app.engine.mode), 'FULL_SURAH');
  // A surah already being listened to is left to play; the marks count once it is paused (player.test.js).
  const during = await page.evaluate(() => {
    const { engine, store } = window.__app;
    engine.playSurahFrom(2, 1);
    store.addLearned([1, 2, 3]);
    const now = [engine.mode, engine.queue.length, store.settings.playbackMode];
    engine.pause();
    return now;
  });
  assert.deepEqual(during, ['FULL_SURAH', 286, 'REVISE']);
  // Full Surah chosen with ayahs already marked is a choice, and marking more keeps it.
  const chosen = await page.evaluate(() => {
    const { engine, store } = window.__app;
    engine.setMode('FULL_SURAH');
    store.addLearned([4]);
    return [engine.mode, store.settings.playbackMode];
  });
  assert.equal(chosen[0], 'FULL_SURAH');
  assert.deepEqual(errors, []);
  await context.close();
});

test('the sidebar folds to its icons and stays folded; over a player background it goes translucent', async () => {
  const { page, context, errors } = await openApp(browser, server, { path: 'surahs', query: '?test' });
  assert.equal(await page.evaluate(() => document.getElementById('app').classList.contains('collapsed')), false);
  await page.click('[data-testid=sidebar-toggle]');
  assert.equal(await page.evaluate(() => document.getElementById('app').classList.contains('collapsed')), true);
  assert.ok((await page.locator('.sidebar').boundingBox()).width < 100);
  await page.reload();
  await page.waitForSelector('#view > :not(.boot)');
  assert.equal(await page.evaluate(() => document.getElementById('app').classList.contains('collapsed')), true);
  await page.click('[data-testid=sidebar-toggle]');
  assert.ok((await page.locator('.sidebar').boundingBox()).width > 200);

  await page.evaluate(() => window.__app.store.setSetting('playerBackground', 'matched'));
  await page.click('[data-testid=nav-player]');
  await page.waitForSelector('[data-testid=player-background]');
  assert.equal(await page.evaluate(() => document.getElementById('app').classList.contains('scene')), true);
  // The scene fills the window, under the sidebar.
  const bg = await page.locator('[data-testid=player-background]').boundingBox();
  assert.equal(bg.x, 0);
  await page.click('[data-testid=nav-surahs]');
  await page.waitForFunction(() => location.hash === '#/surahs' && !document.querySelector('[data-testid=player-background]'));
  assert.equal(await page.evaluate(() => document.getElementById('app').classList.contains('scene')), false);
  assert.deepEqual(errors, []);
  await context.close();
});

test('marking ayahs in a surah persists and shows in the surah list', async () => {
  const { page, context, errors } = await openApp(browser, server, { path: 'surah/112', query: '?test' });
  await page.click('[data-testid=learn-1]');
  await page.click('[data-testid=learn-3]');
  assert.deepEqual(await learnedIds(page), await ids(page, [[112, 1], [112, 3]]));
  await page.goto(`${server.url}?test#/surahs`);
  await page.waitForSelector('[data-testid=surah-112]');
  assert.match(await page.textContent('[data-testid=surah-112]'), /2 learned/);
  // Survives a reload (saved in this browser).
  await page.reload();
  await page.waitForSelector('[data-testid=surah-112]');
  assert.deepEqual(await learnedIds(page), await ids(page, [[112, 1], [112, 3]]));
  // The surah list's check marks a whole surah.
  await page.click('[data-testid=surah-113] .check-btn');
  assert.equal((await learnedIds(page)).length, 2 + 5);
  assert.deepEqual(errors, []);
  await context.close();
});

test('add by description marks references and surah names', async () => {
  const { page, context, errors } = await openApp(browser, server, { path: 'add', query: '?test' });
  await page.fill('[data-testid=description-field]', '2:255, Al-Ikhlas, 114:1-3, nonsense');
  assert.match(await page.textContent('[data-testid=description-preview]'), /Will mark 8 ayahs · 8 new/);
  await page.click('[data-testid=description-apply]');
  assert.deepEqual(await learnedIds(page), await ids(page, [[2, 255], [112, 1], [112, 2], [112, 3], [112, 4], [114, 1], [114, 2], [114, 3]]));
  assert.match(await page.textContent('[data-testid=current-selection]'), /8 ayahs in 3 surahs/);
  assert.deepEqual(errors, []);
  await context.close();
});

test('imports a file exported by the Android app, and exports one the Android app can read', async () => {
  const { page, context, errors } = await openApp(browser, server, { path: 'many', query: '?test' });
  // Exactly what LearnedAyahsExport.kt writes.
  const android = JSON.stringify({ format: 'learned-ayahs', version: 1, exportedAt: '2026-07-17T06:00:00Z', count: 12, ayahs: ['1', '2:255', '112:1-4'] });
  const chooser = page.waitForEvent('filechooser');
  await page.click('[data-testid=import]');
  await (await chooser).setFiles({ name: 'learned-ayahs-2026-07-17.json', mimeType: 'application/json', buffer: Buffer.from(android) });
  const dialog = page.locator('.dialog');
  await dialog.waitFor();
  assert.match(await dialog.textContent(), /a Learned Ayahs export/);
  assert.match(await dialog.textContent(), /12 ayahs, 12 of them not marked yet/);
  await dialog.locator('button', { hasText: 'Add 12 ayahs' }).click();
  const expected = await ids(page, [[1, 1], [1, 2], [1, 3], [1, 4], [1, 5], [1, 6], [1, 7], [2, 255], [112, 1], [112, 2], [112, 3], [112, 4]]);
  assert.deepEqual(await learnedIds(page), expected);

  await page.click('[data-testid=nav-settings]');
  const download = page.waitForEvent('download');
  await page.click('[data-testid=export]');
  const file = await download;
  assert.match(file.suggestedFilename(), /^LearnedAyahs-\d{4}-\d{2}-\d{2}\.json$/);
  const exported = JSON.parse(readFileSync(await file.path(), 'utf8'));
  assert.equal(exported.format, 'learned-ayahs');
  assert.equal(exported.version, 1);
  assert.equal(exported.count, 12);
  assert.deepEqual(exported.ayahs, ['1', '2:255', '112']);
  assert.deepEqual(errors, []);
  await context.close();
});

test('theme and reciter are chosen in the player, apply immediately and persist', async () => {
  // The theme is chosen with the background, from the three-dot menu; the reciter in the controls.
  const { page, context, errors } = await openApp(browser, server, { path: 'player', query: '?test' });
  await page.click('[data-testid=open-actions-menu]');
  await page.click('[data-testid=open-background]');
  await page.click('[data-testid=theme-DARK]');
  assert.equal(await page.getAttribute('html', 'data-theme'), 'dark');
  await page.click('.dialog .btn.primary');
  await page.click('[data-testid=expand-controls]');
  await page.selectOption('[data-testid=player-reciter]', 'AL_HUSARY');
  assert.equal(await page.evaluate(() => window.__app.store.settings.reciter), 'AL_HUSARY');
  await page.click('[data-testid=nav-settings]');
  await page.waitForFunction(() => document.title.startsWith('Settings'));
  assert.equal(await page.locator('[data-testid=theme-DARK]').count(), 0);
  assert.equal(await page.locator('[data-testid=reciter-AL_HUSARY]').count(), 0);
  await page.reload();
  await page.waitForFunction(() => window.__app?.store);
  assert.equal(await page.getAttribute('html', 'data-theme'), 'dark');
  assert.equal(await page.evaluate(() => window.__app.store.settings.reciter), 'AL_HUSARY');
  assert.deepEqual(errors, []);
  await context.close();
});

test('Light is the default only for someone new: a saved Dark stays dark', async () => {
  const fresh = await openApp(browser, server, { path: 'player', query: '?test' });
  assert.equal(await fresh.page.getAttribute('html', 'data-theme'), 'light');
  assert.equal(await fresh.page.evaluate(() => window.__app.store.settings.theme), 'LIGHT');
  assert.deepEqual(fresh.errors, []);
  await fresh.context.close();
  // A visitor from before the change has Dark saved with their other settings, chosen or not.
  const { page, context, errors } = await openApp(browser, server, { path: 'player', query: '?test', settings: { theme: 'DARK' } });
  assert.equal(await page.getAttribute('html', 'data-theme'), 'dark');
  assert.deepEqual(errors, []);
  await context.close();
});

test('a saved Dark is on the page before the app starts, so it never flashes light', async () => {
  for (const [theme, expected] of [['DARK', 'dark'], ['LIGHT', 'light']]) {
    const context = await browser.newContext({ serviceWorkers: 'block' });
    // main.js never arrives: what shows is index.html and the theme script alone.
    await context.route('**/js/main.js', (route) => route.abort());
    await context.addInitScript((t) => {
      localStorage.setItem('la:v1:guest', JSON.stringify({ learned: [], bookmarks: [], settings: { seenIntro: true, theme: t }, progress: {} }));
    }, theme);
    const page = await context.newPage();
    await page.goto(`${server.url}#/`);
    assert.equal(await page.getAttribute('html', 'data-theme'), expected, theme);
    if (expected === 'dark') assert.equal(await page.getAttribute('meta[name="theme-color"]', 'content'), '#0A1710');
    await context.close();
  }
});

test('unknown routes fall back to the surah list when nothing is marked', async () => {
  const { page, context } = await openApp(browser, server, { path: 'nowhere' });
  assert.equal(new URL(page.url()).hash, '#/surahs');
  await context.close();
});
