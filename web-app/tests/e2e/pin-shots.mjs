// Temporary: pictures of the pins. Never merged.
import { launchBrowser, openApp, startServer } from './harness.js';

const OUT = process.env.SHOTS;
const server = await startServer();
const browser = await launchBrowser();
const SIZES = { small: [320, 568, 2], phone: [390, 844, 2], laptop: [1280, 800, 1.5], side: [740, 360, 2] };
const learned = [[1, 1, 7], [2, 255, 257], [18, 1, 10], [36, 1, 12], [67, 1, 30], [112, 1, 4]];
const NAMES = { en: ['Morning', 'Evening'], ur: ['صبح کا سبق', 'شام کا سبق'], ar: ['ورد الصباح', 'ورد المساء'], id: ['Pagi', 'Sore'] };

async function go({ size, lang = 'en', theme = 'LIGHT', path = 'player', shots }) {
  const [width, height, scale] = SIZES[size];
  const context = await browser.newContext({ serviceWorkers: 'block', viewport: { width, height }, deviceScaleFactor: scale, reducedMotion: 'reduce', hasTouch: size !== 'laptop' });
  await context.addInitScript(([t, l]) => {
    localStorage.setItem('la.uiLanguage', l);
    if (!localStorage.getItem('la:v1:guest')) localStorage.setItem('la:v1:guest', JSON.stringify({ v: 2, learned: [], bookmarks: [], settings: { theme: t, seenIntro: true, seenStartTip: true, seenReciteTip: true }, progress: {} }));
  }, [theme, lang]);
  const { page, errors } = await openApp(browser, server, { path, query: '?test', context });
  await page.waitForFunction(() => window.__app);
  await page.evaluate(async (l) => {
    const q = await import('./js/core/quran.js');
    window.__g = q.surahAyahToGlobal;
    window.__app.store.setLearnedIds(l.flatMap(([s, x, y]) => Array.from({ length: y - x + 1 }, (_, i) => q.surahAyahToGlobal(s, x + i))));
    if (location.hash.includes('player')) window.__app.engine.goTo(q.surahAyahToGlobal(67, 12), 'REVISE');
  }, learned);
  await page.waitForTimeout(500);
  const shot = async (name) => {
    await page.waitForTimeout(350);
    await page.screenshot({ path: `${OUT}/${size}-${lang}-${theme === 'DARK' ? 'dark-' : ''}${name}.png` });
  };
  const tools = {
    page, shot, names: NAMES[lang],
    pins: (names) => page.evaluate(([a, b]) => { const { store } = window.__app; store.addPin(window.__g(36, 9)); store.addPin(window.__g(2, 255), a); store.addPin(window.__g(18, 10), b); }, names),
    at: (s, a) => page.evaluate(([x, y]) => window.__app.engine.goTo(window.__g(x, y), 'REVISE'), [s, a]),
  };
  await shots(tools);
  const sideways = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
  console.log(size, lang, theme, path, 'sideways', sideways, errors.length ? errors : '');
  await context.close();
}

const flow = async ({ page, shot, names, pins, at }) => {
  await shot('1-player');
  await page.click('[data-testid=open-actions-menu]');
  await shot('1b-menu');
  await page.click('[data-testid=pin-ayah]');
  await shot('2-pinned');
  await page.click('[data-testid=pin-name-it]');
  await page.fill('[data-testid=pin-name]', names[0]);
  await shot('3-name');
  await page.click('.dialog .btn.primary');
  await shot('3b-after');
  await at(67, 20);
  await page.click('[data-testid=open-actions-menu]');
  await page.click('[data-testid=pin-ayah]');
  await shot('4-card-one');
  await page.click('[data-testid=pin-move]');
  await shot('5-moved');
  await page.evaluate(() => window.__app.store.setPins({}));
  await pins(names);
  await at(67, 12);
  await page.click('[data-testid=open-actions-menu]');
  await page.click('[data-testid=pin-ayah]');
  await shot('6-card-many');
  await page.click('[data-testid=open-surah-panel]');
  await page.click('[data-testid=panel-tab-pinned]');
  await shot('7-tab');
  await page.click('.panel [data-edit] >> nth=1');
  await shot('8-edit');
  await page.click('.dialog .btn.danger');
  await shot('9-removed');
};
for (const size of ['small', 'phone', 'laptop', 'side']) await go({ size, shots: flow });
for (const lang of ['ur', 'ar', 'id']) for (const size of ['small', 'phone']) await go({ size, lang, shots: flow });
await go({ size: 'phone', theme: 'DARK', shots: flow });
await go({ size: 'laptop', theme: 'DARK', shots: flow });
await go({ size: 'phone', path: 'surah/67', shots: async ({ page, shot }) => { await page.waitForSelector('[data-testid=pin-2]'); await page.click('[data-testid=pin-2]'); await shot('surah'); } });
await go({ size: 'laptop', path: 'surah/67', shots: async ({ page, shot }) => { await page.waitForSelector('[data-testid=pin-2]'); await page.click('[data-testid=pin-2]'); await shot('surah'); } });
await browser.close();
await server.stop();
