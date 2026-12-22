#!/usr/bin/env node
// Runs the whole feature once in Chromium with the real model, playing recorded clips into the
// browser's (fake) microphone:
//
//   node bench.mjs               # first: it downloads the audio and cuts the clips
//   node browser.mjs             # the full model on a desktop page, the lite one on a phone page
//
// Prints what each word was marked, how long the page was ever blocked, and how far the engine
// lagged. Needs the web app's own dev dependencies (npm ci in web-app/, and a Chromium; PW_CHROMIUM
// names an installed one). The model comes from the configured model host, as for a student.

import { existsSync, readdirSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { ids, launchBrowser, openApp, startServer } from '../../tests/e2e/harness.js';

const SAMPLES = join(dirname(fileURLToPath(import.meta.url)), '.cache', 'samples');
if (!existsSync(SAMPLES)) throw new Error('Run bench.mjs first: it makes the clips.');
// Chromium does not read the usual variable itself. (It never proxies localhost.)
const PROXY = process.env.HTTPS_PROXY ? [`--proxy-server=${process.env.HTTPS_PROXY}`] : [];
const PAGES = {
  full: { viewport: { width: 1280, height: 860 } },
  lite: { viewport: { width: 412, height: 839 }, isMobile: true, hasTouch: true, userAgent: 'Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36' },
};
const only = process.argv[3]; // one tier
const wanted = process.argv[2]?.split(',') ?? ['clean', 'swapped', 'missing', 'wrongLast', 'stopped', 'corrected', 'istiadhah'];

const server = await startServer();
try {
  for (const [tier, options] of Object.entries(PAGES)) {
    if (only && only !== tier) continue;
    for (const kind of wanted) {
      const name = readdirSync(SAMPLES).find((f) => f.startsWith(`${kind}_`));
      if (!name) { console.log(`${tier} ${kind}: no clip`); continue; }
      const [, ref, k] = name.replace('.wav', '').split('_');
      // The clip is a launch flag, so each one gets its own browser (and downloads the model again).
      const browser = await launchBrowser({ args: ['--use-fake-ui-for-media-stream', '--use-fake-device-for-media-stream', `--use-file-for-fake-audio-capture=${join(SAMPLES, name)}%noloop`, ...PROXY] });
      const context = await browser.newContext({ serviceWorkers: 'block', permissions: ['microphone'], ...options });
      await context.addInitScript(() => localStorage.setItem('la:v1:guest', JSON.stringify({ learned: [], bookmarks: [], settings: { seenIntro: true, reciteBeta: true }, progress: {} })));
      const { page, errors } = await openApp(browser, server, { path: 'player', query: '?test', context });
      const learned = await ids(page, [ref.split('-').map(Number)]);
      await page.evaluate((l) => { window.__app.store.setLearnedIds(l); window.__app.engine.restore(); }, learned);
      await page.click('[data-testid=recite]');
      await page.click('.dialog .btn.primary');
      const began = Date.now();
      await page.waitForSelector('[data-phase=ready], [data-phase=message]', { timeout: 300000 });
      const loaded = Date.now() - began;
      if (await page.isVisible('[data-testid=recite-start]')) {
        await page.evaluate(() => {
          window.__blocked = 0;
          let last = performance.now();
          setInterval(() => { const now = performance.now(); window.__blocked = Math.max(window.__blocked, now - last - 20); last = now; }, 20);
        });
        await page.click('[data-testid=recite-start]');
        // Words uncovered by the voice, sampled only while it listens.
        let uncovered = 0;
        while (!(await page.$('[data-phase=results], [data-phase=message]'))) {
          uncovered = (await page.evaluate(() => (document.querySelector('[data-phase=listening]') ? document.querySelectorAll('[data-index]:not(.covered)').length : null))) ?? uncovered;
          await page.waitForTimeout(100);
        }
        const marks = await page.$$eval('[data-index]', (els) => els.map((el) => el.dataset.result ?? '-'));
        const short = { correct: '✓', mistake: '✗', notSure: '?', notReached: '·', '-': '-' };
        const late = await page.evaluate(() => Math.round(window.__blocked));
        console.log(`${tier} ${kind} ${ref.replace('-', ':')}${k ? ` (word ${Number(k) + 1} planted)` : ''}: ${marks.map((m) => short[m]).join(' ')}  · "${await page.textContent('[data-testid=recite-status]')}" · ready in ${(loaded / 1000).toFixed(1)} s · uncovered while listening ${uncovered}/${marks.length} · longest page block ${late} ms${errors.length ? ` · ${errors.join('; ')}` : ''}`);
      } else console.log(`${tier} ${kind}: ${await page.textContent('[data-testid=recite-status]')}`);
      await browser.close();
    }
  }
} finally {
  await server.stop();
}
