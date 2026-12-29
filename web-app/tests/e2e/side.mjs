// Temporary: the surah list on the right and, from the build before, on the left. Never merged.
import { launchBrowser, openApp, startServer } from './harness.js';
const { SHOTS: OUT, SIDE } = process.env;
const server = await startServer();
const browser = await launchBrowser();
const SIZES = { small: [320, 568, 2], phone: [390, 844, 2], laptop: [1280, 800, 1.5] };
const some = [[1, 1, 7], [2, 255, 257], [18, 1, 10], [36, 1, 12], [67, 1, 30], [112, 1, 4], [113, 1, 5], [114, 1, 6]];
async function go({ size, locale = 'en-GB', theme = 'LIGHT', tab, closed, collapsed, name }) {
  const [width, height, scale] = SIZES[size];
  const context = await browser.newContext({ serviceWorkers: 'block', locale, viewport: { width, height }, deviceScaleFactor: scale, reducedMotion: 'reduce' });
  await context.addInitScript((t) => { if (!localStorage.getItem('la:v1:guest')) localStorage.setItem('la:v1:guest', JSON.stringify({ learned: [], bookmarks: [], settings: { theme: t, seenIntro: true, seenStartTip: true, seenReciteTip: true }, progress: {} })); }, theme);
  const { page, errors } = await openApp(browser, server, { path: 'player', query: '?test', context });
  await page.evaluate(async (l) => {
    const q = await import('./js/core/quran.js');
    window.__app.store.setLearnedIds(l.flatMap(([s, x, y]) => Array.from({ length: y - x + 1 }, (_, i) => q.surahAyahToGlobal(s, x + i))));
    window.__app.engine.goTo(q.surahAyahToGlobal(67, 12), 'REVISE');
  }, some);
  if (collapsed) await page.click('.sidebar-toggle');
  await page.waitForTimeout(600);
  if (!closed) {
    await page.click('[data-testid=open-surah-panel]');
    await page.waitForSelector('.panel [role=tablist]');
    if (tab) await page.click(`[data-testid=panel-tab-${tab}]`);
  }
  await page.waitForTimeout(350);
  await page.screenshot({ path: `${OUT}/${SIDE}-${name}.png` });
  const info = await page.evaluate(() => { const p = document.querySelector('.panel'); const t = [...document.querySelectorAll('.panel [role=tab]')].map((e) => { const b = e.getBoundingClientRect(); return `${Math.round(b.width)}x${Math.round(b.height)}`; }); return [p?.scrollWidth - p?.clientWidth, t.join(' ')]; });
  console.log(SIDE, name, info, errors.length ? errors : '');
  await context.close();
}
await go({ size: 'laptop', name: 'laptop' });
await go({ size: 'laptop', collapsed: true, name: 'laptop-collapsed' });
await go({ size: 'laptop', closed: true, name: 'laptop-closed' });
await go({ size: 'laptop', locale: 'ur-PK', name: 'laptop-ur' });
await go({ size: 'phone', name: 'phone' });
await go({ size: 'phone', closed: true, name: 'phone-closed' });
await go({ size: 'phone', theme: 'DARK', tab: 'all', name: 'phone-dark' });
await go({ size: 'phone', locale: 'ur-PK', name: 'phone-ur' });
for (const [l, code] of [['en-GB', 'en'], ['ur-PK', 'ur'], ['ar-EG', 'ar'], ['id-ID', 'id']]) await go({ size: 'small', locale: l, name: `small-${code}` });
await browser.close();
await server.stop();
