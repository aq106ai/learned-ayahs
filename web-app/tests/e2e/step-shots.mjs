// Temporary: pictures of the menus, the setting and the long-ayah button. Never merged.
import { launchBrowser, openApp, startServer } from './harness.js';

const OUT = process.env.SHOTS;
const BEFORE = Boolean(process.env.BEFORE);
const server = await startServer();
const browser = await launchBrowser();
const SIZES = { small: [320, 568, 2], phone: [390, 844, 2], laptop: [1280, 800, 1.5], side: [740, 360, 2] };

async function go({ size, lang = 'en', theme = 'LIGHT', background = 'plain' }) {
  const [width, height, scale] = SIZES[size];
  const touch = size !== 'laptop';
  const context = await browser.newContext({ serviceWorkers: 'block', viewport: { width, height }, deviceScaleFactor: scale, reducedMotion: 'reduce', hasTouch: touch, isMobile: touch });
  await context.addInitScript(([t, l, b]) => {
    localStorage.setItem('la.uiLanguage', l);
    if (localStorage.getItem('la:v1:guest')) return;
    localStorage.setItem('la.contentLanguage', JSON.stringify({ language: null, hidden: null }));
    localStorage.setItem('la:v1:guest', JSON.stringify({ v: 2, learned: [], bookmarks: [], settings: { theme: t, playerBackground: b, seenIntro: true, seenStartTip: true, seenSwipeTip: true, showAyahTranslation: true }, progress: {} }));
  }, [theme, lang, background]);
  const { page, errors } = await openApp(browser, server, { path: '112/1', query: '?test', context });
  await page.waitForSelector('.word .ar');
  await page.waitForTimeout(2500); // the translation, from Quran.com
  const shot = async (name) => {
    await page.waitForTimeout(400);
    await page.screenshot({ path: `${OUT}/${BEFORE ? 'before-' : ''}${size}-${lang}-${theme === 'DARK' ? 'dark-' : ''}${background === 'plain' ? '' : 'scene-'}${name}.png` });
  };
  await shot('0-ayah');
  const r = await page.locator('[data-testid=reader]').boundingBox();
  const dots = async (name) => { await page.click('[data-testid=open-actions-menu]'); await shot(name); await page.keyboard.press('Escape'); };
  await page.mouse.click(r.x + r.width / 2, r.y + r.height * 0.3);
  await page.waitForSelector('[data-testid=tap-menu]');
  await shot('1-tap');
  await page.keyboard.press('Escape');
  await dots('2-dots');
  await page.evaluate(() => window.__app.store.setSetting('wordView', true));
  await page.click('[data-testid=word-reader]');
  await page.click('[data-testid=tap-next]');
  await shot('8-word');
  await page.click('[data-testid=word-reader]');
  await page.waitForSelector('[data-testid=tap-menu]');
  await shot('9-word-tap');
  await page.keyboard.press('Escape');
  await page.evaluate(() => window.__app.store.setSetting('wordView', false));
  await page.evaluate(() => window.__app.store.setSetting('tapAsks', false));
  await dots('3-dots-next');
  await page.evaluate(() => { const { store, engine } = window.__app; engine.openAyah(2, 255); store.addPin(262); });
  await page.waitForTimeout(800);
  await shot('4-long');
  if (!BEFORE) {
    await page.click('[data-testid=fit-ayah]');
    await shot('5-long-fit');
  }
  await page.evaluate(() => { window.__app.store.setSetting('tapAsks', true); location.hash = '#/settings'; });
  await page.waitForSelector('[data-testid=content-translation]');
  await shot('6-language');
  await page.locator('[data-testid=setting-swipeToNavigate]').evaluate((el) => el.closest('.card').scrollIntoView({ block: 'center' }));
  await shot('7-gestures');
  const sideways = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
  console.log(size, lang, theme, background, 'sideways', sideways, errors.length ? errors : '');
  await context.close();
}
let failed = 0;
const all = BEFORE ? [{ size: 'phone' }, { size: 'laptop' }] : [
  ...['small', 'phone', 'laptop'].flatMap((size) => ['en', 'ur', 'ar', 'id'].map((lang) => ({ size, lang }))),
  { size: 'phone', theme: 'DARK' }, { size: 'side' }, { size: 'laptop', background: 'matched' },
];
await Promise.all([0, 1, 2].map(async (n) => {
  for (const one of all.filter((_, i) => i % 3 === n)) await go(one).catch((e) => { failed++; console.error(JSON.stringify(one), e); });
}));
await browser.close();
await server.stop();
process.exitCode = failed ? 1 : 0;
