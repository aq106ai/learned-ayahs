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

test('first run: the welcome sets the theme and background, with the sources a tap away and no agreement asked', async () => {
  const { page, context, errors } = await openApp(browser, server, { seenIntro: false, query: '?test' });
  await page.waitForSelector('[data-testid=intro]');
  assert.equal(await page.locator('[data-testid=terms]').count(), 0);
  assert.match(await page.textContent('[data-testid=intro]'), /Keep refreshing your knowledge/);
  await page.click('[data-testid=intro-next]');
  await page.waitForSelector('[data-testid=intro-look]');
  // Someone new starts in Light, and the welcome shows it as chosen.
  assert.equal(await page.getAttribute('html', 'data-theme'), 'light');
  assert.equal(await page.getAttribute('[data-testid=intro-theme-LIGHT]', 'aria-pressed'), 'true');
  // Picked here, applied at once, behind the dialog.
  await page.click('[data-testid=intro-theme-DARK]');
  assert.equal(await page.getAttribute('html', 'data-theme'), 'dark');
  assert.equal(await page.locator('[data-testid=intro-backdrop]').isVisible(), false);
  await page.click('[data-testid=intro-background-matched]');
  // The scene shows behind the welcome at once, and the app takes its colours.
  await page.waitForFunction(() => {
    const c = document.querySelector('[data-testid=intro-backdrop]');
    if (!c || c.hidden || !c.width) return false;
    return c.getContext('2d').getImageData(Math.floor(c.width / 2), Math.floor(c.height / 2), 1, 1).data[3] > 0;
  });
  await page.waitForFunction(() => document.documentElement.style.getPropertyValue('--panel'));
  await page.click('[data-testid=intro-next]');
  await page.waitForSelector('[data-testid=intro-content] [data-testid=content-translation]');
  await page.click('[data-testid=intro-next]');
  await page.click('[data-testid=intro-sources]');
  const sources = await page.textContent('[data-testid=sources-dialog]');
  assert.match(sources, /EveryAyah/);
  assert.match(sources, /Tanzil/);
  assert.match(sources, /Wikimedia Commons/);
  assert.match(sources, /Recite & review \(MIT License\): Tilawa/);
  assert.match(sources, /ONNX Runtime/);
  await page.click('[data-testid=sources-close]');
  await page.click('[data-testid=intro-next]');
  await page.waitForSelector('[data-testid=intro-recite] [data-testid=recite-demo]');
  await page.click('[data-testid=intro-next]');
  await page.waitForSelector('[data-testid=intro-mark]');
  await page.click('[data-testid=intro-next]'); // "Begin"
  await page.waitForSelector('[data-testid=intro]', { state: 'detached' });
  await page.reload();
  await page.waitForSelector('#view > :not(.boot)');
  assert.equal(await page.locator('[data-testid=intro]').count(), 0);
  const settings = await page.evaluate(() => window.__app.store.settings);
  assert.equal(settings.theme, 'DARK');
  assert.equal(settings.playerBackground, 'matched');
  assert.equal(settings.showAyahTranslation, true);
  assert.equal(await page.getAttribute('html', 'data-theme'), 'dark');
  assert.deepEqual(errors, []);
  await context.close();
});

test('first run shows the welcome, then lands on the surah list; it is not shown again', async () => {
  const { page, context, errors } = await openApp(browser, server, { seenIntro: false, query: '?test' });
  await page.waitForSelector('[data-testid=intro]');
  for (let i = 0; i < 6; i++) await page.click('[data-testid=intro-next]'); // the last is "Begin"
  await page.waitForSelector('[data-testid=intro]', { state: 'detached' });
  assert.equal(new URL(page.url()).hash, '#/surahs');
  // Left as they were: plain, and the default theme.
  assert.equal(await page.evaluate(() => window.__app.store.settings.playerBackground), 'plain');
  await page.reload();
  await page.waitForSelector('#view > :not(.boot)');
  assert.equal(await page.locator('[data-testid=intro]').count(), 0);
  assert.deepEqual(errors, []);
  await context.close();
});

test('a hafiz marks the whole Qur\'an in the welcome; Undo puts back what was there; a juz is one tap', async () => {
  const { page, context, errors } = await openApp(browser, server, { seenIntro: false, query: '?test' });
  await page.waitForSelector('[data-testid=intro]');
  await page.evaluate(() => window.__app.store.setLearnedIds([1, 2, 3]));
  for (let i = 0; i < 5; i++) await page.click('[data-testid=intro-next]');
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

test('the welcome shows how Recite & review works, without a microphone or a download; Settings opens the guide again', async () => {
  const { page, context, errors } = await openApp(browser, server, { path: 'settings', query: '?test' });
  await page.evaluate(() => { navigator.mediaDevices.getUserMedia = () => { throw new Error('the guide asked for the microphone'); }; });
  await page.click('[data-testid=show-intro]');
  // Choosing a language reloads the page; the guide is still open after it.
  await page.click('[data-testid=intro-next]');
  await Promise.all([page.waitForEvent('load'), page.click('[data-testid=intro] [data-testid=ui-language-en]')]);
  await page.waitForSelector('[data-testid=intro]');
  await page.evaluate(() => { navigator.mediaDevices.getUserMedia = () => { throw new Error('the guide asked for the microphone'); }; });
  for (let i = 0; i < 3; i++) await page.click('[data-testid=intro-next]');
  const covered = () => page.locator('[data-testid=recite-demo] .word.covered').count();
  assert.equal(await covered(), 4);
  await page.waitForSelector('[data-testid=recite-demo] .word.fixing', { timeout: 10000 });
  await page.waitForSelector('[data-testid=recite-demo][data-step="5"]', { timeout: 10000 });
  assert.equal(await covered(), 0);
  await page.click('[data-testid=recite-demo-again]');
  assert.equal(await covered(), 4);
  await page.click('[data-testid=intro-next]');
  await page.click('[data-testid=intro-next]');
  await page.waitForSelector('[data-testid=intro]', { state: 'detached' });
  assert.equal(await page.evaluate(() => document.querySelectorAll('audio').length), 0);
  assert.deepEqual(errors, []);
  await context.close();
});

test('marking many at once: a juz, then everything once asked, plays all of it, and asks before clearing it', async () => {
  const { page, context, errors } = await openApp(browser, server, { path: 'surahs', query: '?test' });
  assert.equal(await page.isVisible('[data-testid=revise]'), false);
  assert.equal(await page.isVisible('[data-testid=surah-hint]'), true);
  // A search has the page to itself.
  await page.fill('.search input', 'ikhlas');
  assert.equal(await page.isVisible('[data-testid=mark-many]'), false);
  await page.fill('.search input', '');
  await page.click('[data-testid=mark-many]');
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
