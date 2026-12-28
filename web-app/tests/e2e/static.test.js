// The static build (server.py --export-static) on a plain web server: no accounts, everything
// kept in the browser, audio straight from its sources.

import { after, before, test } from 'node:test';
import assert from 'node:assert/strict';
import { spawn, spawnSync } from 'node:child_process';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { ids, launchBrowser, openApp, wav } from './harness.js';

const WEB_APP = join(dirname(fileURLToPath(import.meta.url)), '..', '..');
// Python's own static server, with a longer queue than its 5: a browser asks for all the app's modules
// at once, and on Windows the connections past the queue are refused, so the app now and then never starts.
const SERVE = [
  'import functools, http.server, sys',
  'http.server.ThreadingHTTPServer.request_queue_size = 128',
  "http.server.test(functools.partial(http.server.SimpleHTTPRequestHandler, directory=sys.argv[1]), http.server.ThreadingHTTPServer, port=0, bind='127.0.0.1')",
].join('\n');

let dir;
let proc;
let site;
let browser;

before(async () => {
  dir = mkdtempSync(join(tmpdir(), 'la-static-'));
  const out = join(dir, 'site');
  const res = spawnSync((process.env.PYTHON || (process.platform === 'win32' ? 'python' : 'python3')), ['server.py', '--export-static', out, '--recite-models', '/site/recite-models/'], { cwd: WEB_APP, encoding: 'utf8' });
  assert.equal(res.status, 0, res.stderr);
  // -u: unbuffered, or the "Serving HTTP on … port N" line never reaches the pipe.
  proc = spawn((process.env.PYTHON || (process.platform === 'win32' ? 'python' : 'python3')), ['-u', '-c', SERVE, dir], { stdio: ['ignore', 'pipe', 'pipe'] });
  const port = await new Promise((resolve, reject) => {
    let text = '';
    const timer = setTimeout(() => reject(new Error(`http.server did not start: ${text}`)), 15000);
    const onData = (d) => {
      text += d;
      const m = text.match(/port (\d+)/);
      if (m) {
        clearTimeout(timer);
        resolve(m[1]);
      }
    };
    proc.stdout.on('data', onData);
    proc.stderr.on('data', onData);
    proc.on('exit', (code) => reject(new Error(`http.server exited (${code}): ${text}`)));
  });
  site = { url: `http://127.0.0.1:${port}/site/` }; // under a sub-path, as on GitHub Pages
  browser = await launchBrowser({ args: ['--use-fake-device-for-media-stream', '--use-fake-ui-for-media-stream'] });
});

after(async () => {
  await browser?.close();
  proc?.kill();
  if (dir) rmSync(dir, { recursive: true, force: true });
});

test('the static build runs as a browser-only app', async () => {
  const { page, context, errors } = await openApp(browser, site, { path: 'surah/112', query: '?test' });
  assert.equal(await page.evaluate(() => window.__app.server.available), false);
  assert.equal(await page.locator('[data-testid=nav-account]').count(), 0, 'no accounts without the server');
  await page.click('[data-testid=learn-1]');
  assert.equal(await page.evaluate(() => window.__app.store.learned.size), 1);
  // Audio comes straight from everyayah.com, not a server cache.
  assert.match(await page.evaluate(() => window.__app.engine.urls.audhu()), /^https:\/\/everyayah\.com\//);
  await page.goto(`${site.url}?test#/account`);
  await page.waitForSelector('#view > :not(.boot)');
  assert.equal(new URL(page.url()).hash, '#/account');
  assert.match(await page.textContent('#view'), /This browser only/);
  // The static server answers /api/* with 404s; those are how the app knows it is alone.
  assert.deepEqual(errors.filter((e) => !/404/.test(e)), []);
  await context.close();
});

test('Recite & review finds its engine under the sub-path', async () => {
  const seen = [];
  const { page, context, errors } = await openApp(browser, site, {
    path: 'player',
    query: '?test',
    setup: async (c) => {
      c.on('response', (r) => { if (/recite/i.test(r.url())) seen.push([r.status(), new URL(r.url()).pathname, r.headers()['content-type']]); });
      await c.route('**/recite-models/**', (r) => r.fulfill({ body: 'not a model', headers: { 'access-control-allow-origin': '*' } }));
    },
  });
  await page.evaluate(() => { window.__app.store.setLearnedIds([6222]); window.__app.engine.restore(); });
  await page.click('[data-testid=recite]');
  await page.click('.dialog .btn.primary');
  // The real engine ran, as far as checking the model it was given.
  await page.waitForSelector('[data-testid=recite-panel][data-problem=integrity]');
  const paths = seen.map(([, path]) => path);
  for (const file of ['js/services/reciteWorker.js', 'js/lib/recite/tilawa.js', 'js/lib/recite/ref-v3.json']) assert.ok(paths.includes(`/site/${file}`), file);
  assert.deepEqual(seen.filter(([status]) => status !== 200), []);
  // The microphone's worklet and the WebAssembly are there too, with the type browsers insist on.
  const wasm = await page.evaluate(async () => {
    const context = new AudioContext();
    await context.audioWorklet.addModule('js/services/reciteMic.js');
    const res = await fetch('js/lib/recite/ort-wasm-simd-threaded.wasm');
    const type = res.headers.get('content-type');
    await WebAssembly.compileStreaming(res);
    return type;
  });
  assert.equal(wasm, 'application/wasm');
  assert.deepEqual(errors.filter((e) => !/404/.test(e)), []);
  await context.close();
});

test('audio saved for offline plays without a connection, straight from everyayah.com as here', async () => {
  const context = await browser.newContext({ serviceWorkers: 'allow' });
  await context.addInitScript(() => {
    if (!localStorage.getItem('la:v1:guest')) localStorage.setItem('la:v1:guest', JSON.stringify({ settings: { seenIntro: true } }));
  });
  const { page, errors } = await openApp(browser, site, { path: 'surahs', query: '?test', context });
  await page.evaluate(() => navigator.serviceWorker.ready);
  await page.evaluate(async (l) => window.__app.store.setLearnedIds(l), await ids(page, [[112, 1], [112, 2]]));
  await page.reload(); // now under the service worker
  await page.waitForSelector('#view > :not(.boot)');
  // What "Save learned ayahs for offline" leaves (services/offline.js), without asking everyayah.com for it.
  await page.evaluate(async (bytes) => {
    const { engine } = window.__app;
    const cache = await caches.open('la-audio-v1');
    const urls = [engine.urls.audhu(), engine.urls.bismillah(), ...engine.queue.map((t) => engine.ayahUrl(t))];
    for (const url of urls) await cache.put(url, new Response(new Uint8Array(bytes), { headers: { 'Content-Type': 'audio/wav' } }));
  }, [...wav(1.2)]);
  await context.setOffline(true);
  await page.reload();
  await page.waitForSelector('#view > :not(.boot)');
  await page.click('[data-testid=nav-player]');
  await page.waitForSelector('[data-testid=reader]');
  await page.click('[data-testid=play]');
  await page.waitForFunction(() => window.__app.engine.error || (window.__app.engine.playing && !window.__app.engine.intro), null, { timeout: 15000 });
  const e = await page.evaluate(() => ({ src: window.__app.engine.audio.dataset.src, error: window.__app.engine.error }));
  assert.equal(e.error, null);
  assert.match(e.src, /^https:\/\/everyayah\.com\/data\/MaherAlMuaiqly128kbps\/112/);
  // A saved ayah can be moved about in, which asks for a part of the file.
  const answer = await page.evaluate(async (url) => {
    const res = await fetch(url, { headers: { Range: 'bytes=10-19' } });
    return [res.status, (await res.arrayBuffer()).byteLength];
  }, e.src);
  assert.deepEqual(answer, [206, 10]);
  assert.deepEqual(errors.filter((x) => !/404/.test(x)), []);
  await context.close();
});

test('a tab opened earlier keeps what a newer one marks, and shows it', async () => {
  const { page: older, context } = await openApp(browser, site, { path: 'surah/112', query: '?test' });
  const { page: newer } = await openApp(browser, site, { path: 'surah/112', query: '?test', context });
  await newer.click('[data-testid=learn-1]');
  await older.waitForFunction(() => window.__app.store.learned.size === 1);
  await older.evaluate(() => window.__app.store.setLastGlobalId(50)); // it moves on to another ayah
  await newer.reload();
  await newer.waitForSelector('#view > :not(.boot)');
  assert.equal(await newer.evaluate(() => window.__app.store.learned.size), 1);
  await context.close();
});
