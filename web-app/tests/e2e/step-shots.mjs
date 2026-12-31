// Temporary: pictures of the first steps. Never merged.
import { launchBrowser, openApp, startServer } from './harness.js';

const OUT = process.env.SHOTS;
const server = await startServer();
const browser = await launchBrowser();
const SIZES = { small: [320, 568, 2], phone: [390, 844, 2], laptop: [1280, 800, 1.5], side: [740, 360, 2] };

async function go({ size, lang = 'en', theme = 'LIGHT', background = 'plain' }) {
  const [width, height, scale] = SIZES[size];
  const touch = size !== 'laptop';
  const context = await browser.newContext({ serviceWorkers: 'block', viewport: { width, height }, deviceScaleFactor: scale, reducedMotion: 'reduce', hasTouch: touch, isMobile: touch });
  await context.addInitScript(([t, l, b]) => {
    localStorage.setItem('la.uiLanguage', l);
    if (!localStorage.getItem('la:v1:guest')) localStorage.setItem('la:v1:guest', JSON.stringify({ v: 2, learned: [], bookmarks: [], settings: { theme: t, playerBackground: b }, progress: {} }));
  }, [theme, lang, background]);
  const { page, errors } = await openApp(browser, server, { query: '?test', context });
  const shot = async (name) => {
    await page.waitForTimeout(400);
    await page.screenshot({ path: `${OUT}/${size}-${lang}-${theme === 'DARK' ? 'dark-' : ''}${background === 'plain' ? '' : 'scene-'}${name}.png` });
  };
  await page.click('[data-testid=intro-skip]');
  await page.waitForSelector('[data-testid=tip-recite-here]');
  await shot('1-recite');
  await page.click('[data-testid=first-tip-close]');
  await page.waitForSelector('[data-testid=tip-mark-here]');
  await shot('2-mark');
  await page.click('[data-testid=first-tip-close]');
  await page.waitForTimeout(200);
  await shot('3-swipe');
  if (await page.locator('[data-testid=first-tip-close]').count()) await page.click('[data-testid=first-tip-close]');
  const r = await page.locator('[data-testid=reader]').boundingBox();
  await page.mouse.click(r.x + r.width / 2, r.y + r.height * 0.7);
  await page.waitForSelector('[data-testid=tap-menu]');
  await shot('4-tap');
  await page.keyboard.press('Escape');
  if (!touch) await page.mouse.click(r.x + r.width * 0.4, r.y + r.height * 0.5, { button: 'right' });
  else await page.click('[data-testid=open-actions-menu]');
  await shot('5-dots');
  await page.keyboard.press('Escape');
  await page.click('[data-testid=expand-controls]');
  const words = page.locator('[data-testid=word-clips]');
  await words.scrollIntoViewIfNeeded();
  await shot('6-words-off');
  await words.check();
  await page.locator('[data-testid=word-clips]').scrollIntoViewIfNeeded();
  await shot('7-words-on');
  const sideways = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
  console.log(size, lang, theme, background, 'sideways', sideways, errors.length ? errors : '');
  await context.close();
}
let failed = 0;
for (const one of [
  ...['small', 'phone', 'laptop'].flatMap((size) => ['en', 'ur', 'ar', 'id'].map((lang) => ({ size, lang }))),
  { size: 'phone', theme: 'DARK' }, { size: 'laptop', theme: 'DARK' }, { size: 'side' }, { size: 'laptop', background: 'matched' },
]) await go(one).catch((e) => { failed++; console.error(JSON.stringify(one), e); });
await browser.close();
await server.stop();
process.exitCode = failed ? 1 : 0;
