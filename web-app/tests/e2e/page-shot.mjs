import { launchBrowser } from './harness.js';
const b = await launchBrowser();
for (const [n, w, s] of [['wide', 1280, 'light'], ['chat', 720, 'dark'], ['phone', 380, 'light']]) {
  const p = await b.newPage({ viewport: { width: w, height: 800 }, colorScheme: s });
  p.on('pageerror', (e) => console.log('ERR', e.message));
  await p.goto('file://' + process.cwd() + '/page/index.html');
  await p.evaluate(async () => { for (const i of document.images) { i.loading = 'eager'; } await Promise.all([...document.images].filter((i) => i.src && !i.complete).map((i) => new Promise((r) => { i.onload = i.onerror = r; }))); });
  await p.waitForTimeout(500);
  console.log(n, await p.evaluate(() => document.documentElement.scrollWidth - innerWidth), await p.evaluate(() => [...document.images].filter((i) => i.src && !i.naturalWidth).length));
  await p.screenshot({ path: `${process.env.SHOTS}/page-${n}.png`, fullPage: true });
}
await b.close();
