// Temporary: pictures of the built surah list. Never merged.
import { launchBrowser, openApp, startServer } from './harness.js';

const OUT = process.env.SHOTS;
const server = await startServer();
const browser = await launchBrowser();
const SIZES = { small: [320, 568, 2], phone: [390, 844, 2], laptop: [1280, 800, 1.5] };
const some = [[1, 1, 7], [2, 255, 257], [18, 1, 10], [36, 1, 12], [67, 1, 30], [105, 1, 5], [106, 1, 4], [107, 1, 7], [108, 1, 3], [109, 1, 6], [110, 1, 3], [111, 1, 5], [112, 1, 4], [113, 1, 5], [114, 1, 6]];
const many = [[1, 1, 7], [2, 1, 190], [2, 255, 286], [3, 1, 60], [18, 1, 110], [36, 1, 83], [67, 1, 30], [112, 1, 4]];

async function go({ size, list, at, theme = 'LIGHT', locale = 'en-GB', tab, name, act }) {
  const [width, height, scale] = SIZES[size];
  const context = await browser.newContext({ serviceWorkers: 'block', locale, viewport: { width, height }, deviceScaleFactor: scale, reducedMotion: 'reduce' });
  await context.addInitScript((t) => { if (!localStorage.getItem('la:v1:guest')) localStorage.setItem('la:v1:guest', JSON.stringify({ learned: [], bookmarks: [], settings: { theme: t, seenIntro: true, seenStartTip: true, seenReciteTip: true }, progress: {} })); }, theme);
  const { page, errors } = await openApp(browser, server, { path: 'player', query: '?test', context });
  await page.waitForFunction(() => window.__app);
  if (list) await page.evaluate(async ([l, a]) => {
    const q = await import('./js/core/quran.js');
    window.__app.store.setLearnedIds(l.flatMap(([s, x, y]) => Array.from({ length: y - x + 1 }, (_, i) => q.surahAyahToGlobal(s, x + i))));
    window.__app.store.toggleBookmark(q.surahAyahToGlobal(2, 255));
    window.__app.store.toggleBookmark(q.surahAyahToGlobal(36, 9));
    window.__app.engine.goTo(q.surahAyahToGlobal(...a), 'REVISE');
  }, [list, at]);
  await page.waitForTimeout(500);
  const t0 = Date.now();
  await page.click('[data-testid=open-surah-panel]');
  await page.waitForSelector('.panel [role=tablist]');
  const opened = Date.now() - t0;
  if (tab) await page.click(`[data-testid=panel-tab-${tab}]`);
  if (act) await act(page);
  await page.waitForTimeout(350);
  await page.screenshot({ path: `${OUT}/${name}.png` });
  const sideways = await page.evaluate(() => { const b = document.querySelector('.panel-body'); return [b.scrollWidth - b.clientWidth, document.documentElement.scrollWidth - document.documentElement.clientWidth]; });
  console.log(name, `opened in ${opened} ms`, 'sideways', sideways, errors.length ? errors : '');
  await context.close();
}
for (const size of Object.keys(SIZES)) {
  await go({ size, name: `built-nothing-${size}` });
  await go({ size, tab: 'learned', name: `built-nothing-learned-${size}` });
  await go({ size, list: some, at: [67, 12], name: `built-some-${size}` });
  await go({ size, list: some, at: [67, 12], tab: 'all', name: `built-some-all-${size}` });
  await go({ size, list: some, at: [67, 12], tab: 'bookmarks', name: `built-bookmarks-${size}` });
  await go({ size, list: many, at: [2, 142], name: `built-baqarah-${size}` });
  await go({ size, list: many, at: [2, 142], tab: 'all', name: `built-baqarah-all-${size}` });
  await go({ size, list: many, at: [2, 142], tab: 'all', theme: 'DARK', name: `built-baqarah-dark-${size}` });
  await go({ size, list: many, at: [2, 142], locale: 'ur-PK', name: `built-baqarah-ur-${size}` });
  await go({ size, list: some, at: [67, 12], locale: 'ar-EG', tab: 'all', name: `built-some-ar-${size}` });
  await go({ size, list: some, at: [67, 12], locale: 'id-ID', name: `built-some-id-${size}` });
  await go({ size, list: some, at: [67, 12], tab: 'all', name: `built-search-${size}`, act: (p) => p.fill('[data-testid=panel-search]', '2:255') });
}
await browser.close();
await server.stop();
