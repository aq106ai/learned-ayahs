// Temporary: pictures of today's panels and of three sketches, drawn with the app's own styles. Never merged.
import { launchBrowser, openApp, startServer } from './harness.js';

const OUT = process.env.SHOTS;
const server = await startServer();
const browser = await launchBrowser();
const some = [[1, 1, 7], [2, 255, 257], [18, 1, 10], [36, 1, 12], [67, 1, 30], [105, 1, 5], [106, 1, 4], [107, 1, 7], [108, 1, 3], [109, 1, 6], [110, 1, 3], [111, 1, 5], [112, 1, 4], [113, 1, 5], [114, 1, 6]];

async function open({ marked, phone, path = 'player' }) {
  const context = await browser.newContext({ serviceWorkers: 'block', viewport: phone ? { width: 390, height: 844 } : { width: 1280, height: 800 }, deviceScaleFactor: phone ? 2 : 1.5, reducedMotion: 'reduce' });
  await context.addInitScript(() => { if (!localStorage.getItem('la:v1:guest')) localStorage.setItem('la:v1:guest', JSON.stringify({ learned: [], bookmarks: [], settings: { seenIntro: true, seenStartTip: true, seenReciteTip: true }, progress: {} })); });
  const { page, errors } = await openApp(browser, server, { path, query: '?test', context });
  await page.waitForFunction(() => window.__app);
  if (marked) {
    await page.evaluate(async (list) => {
      const q = await import('./js/core/quran.js');
      const ids = list.flatMap(([s, a, b]) => Array.from({ length: b - a + 1 }, (_, i) => q.surahAyahToGlobal(s, a + i)));
      window.__app.store.setLearnedIds(ids);
      window.__app.store.toggleBookmark(q.surahAyahToGlobal(2, 255));
      window.__app.store.toggleBookmark(q.surahAyahToGlobal(36, 9));
      window.__app.engine.setMode('REVISE');
      window.__app.engine.playGlobal(q.surahAyahToGlobal(67, 12), { autoplay: false });
    }, some);
  }
  await page.waitForTimeout(700);
  return { page, errors, done: async () => { if (errors.length) console.log('ERRORS', errors); await context.close(); } };
}
const shot = async (page, name) => { await page.waitForTimeout(350); await page.screenshot({ path: `${OUT}/${name}.png` }); console.log(name); };

// The sketches. They run in the page, on top of the real app.
const sketch = async (page, design, opts) => page.evaluate(async ([kind, o]) => {
  const { h, icon } = await import('./js/lib/dom.js');
  const { surahName, VERSE_COUNTS, globalToSurahAyah } = await import('./js/core/quran.js');
  const { store, engine } = window.__app;
  const phone = innerWidth < 860;
  document.querySelector('#sketch')?.remove();
  document.head.append(h('style', { id: 'sketch' }, `
    .sk-tabs{display:flex;gap:4px;padding:4px;border-radius:12px;background:var(--panel-3);margin-bottom:12px}
    .sk-tabs span{flex:1;text-align:center;padding:8px 6px;border-radius:9px;font-weight:600;font-size:.9rem;color:var(--muted);white-space:nowrap}
    .sk-tabs .on{background:var(--panel);color:var(--accent-2);box-shadow:var(--shadow)}
    .sk-row{display:flex;align-items:center;gap:10px;padding:9px 8px;border-radius:12px}
    .sk-row.on{background:var(--highlight)}
    .sk-row .surah-num{width:32px;height:32px;font-size:.82rem;border-radius:9px}
    .sk-row .n{font-weight:600;line-height:1.25}.sk-row .m{flex:1;min-width:0}.sk-row .s{font-size:.8rem;color:var(--muted)}
    .sk-row .icon{width:18px;height:18px;color:var(--muted);flex:none}.sk-row.on .n,.sk-row.on .s{color:var(--accent-2)}
    .sk-ayahs{display:flex;flex-wrap:wrap;gap:6px;padding:4px 8px 12px 50px}
    .sk-ayahs span{min-width:36px;height:34px;padding:0 6px;display:grid;place-items:center;border:1px solid var(--border);border-radius:9px;font-size:.88rem;font-variant-numeric:tabular-nums}
    .sk-ayahs .on{background:var(--accent);border-color:var(--accent);color:var(--on-accent,#fff);font-weight:700}
    .sk-foot{border-top:1px solid var(--border);padding:10px 16px;display:flex;gap:10px;align-items:center;justify-content:space-between}
    .sk-foot .btn{flex:1}
    .sk-search{margin-bottom:8px}
    .panel.sk{z-index:41}
  `));
  const learned = new Map();
  for (const id of store.learned) { const [s, a] = globalToSurahAyah(id); learned.set(s, [...(learned.get(s) ?? []), a]); }
  const t = engine.track;
  const row = (s, { sub, end, on = t?.surah === s } = {}) => h('div', { class: `sk-row${on ? ' on' : ''}` },
    h('span', { class: 'surah-num' }, String(s)),
    h('div', { class: 'm' }, h('div', { class: 'n' }, surahName(s)), h('div', { class: 's' }, sub)), end ?? icon('chevronDown'));
  const ayahs = (list) => h('div', { class: 'sk-ayahs' }, list.map((a) => h('span', { class: a === t?.ayah ? 'on' : '' }, String(a))));
  const mine = (s) => { const n = learned.get(s).length; return n === VERSE_COUNTS[s - 1] ? `All ${n} ayahs` : `${n} of ${VERSE_COUNTS[s - 1]} ayahs`; };
  const all = (s) => `${VERSE_COUNTS[s - 1]} ayahs${learned.has(s) ? ` · ${learned.get(s).length} marked` : ''}`;
  const search = () => h('input', { class: 'input sk-search', type: 'search', placeholder: 'Search surah' });
  const myList = () => [...learned.keys()].sort((a, b) => a - b).flatMap((s) => [row(s, { sub: mine(s) }), t?.surah === s ? ayahs(learned.get(s)) : null]).filter(Boolean);
  const allList = (n = 16) => Array.from({ length: n }, (_, i) => i + 1).flatMap((s) => [row(s, { sub: all(s) }), t?.surah === s ? ayahs(Array.from({ length: Math.min(VERSE_COUNTS[s - 1], 30) }, (_, i) => i + 1)) : null]).filter(Boolean);
  const tabs = (names, on) => h('div', { class: 'sk-tabs' }, names.map((n) => h('span', { class: n === on ? 'on' : '' }, n)));
  const head = (title) => h('div', { class: 'panel-head' }, h('h2', {}, title), h('button', { class: 'btn ghost icon-only' }, icon('x')));
  const panel = (side, title, body, foot) => {
    const el = h('aside', { class: `panel sk ${side}`, role: 'dialog' }, head(title), h('div', { class: 'panel-body' }, body), foot);
    // Beside the app's own menu, which stays in sight, instead of over it.
    const scrim = h('div', { class: 'scrim' });
    if (!phone && side === 'start') { el.style.left = '248px'; scrim.style.left = '248px'; }
    document.body.append(scrim, el);
  };
  const rename = (from, to) => { for (const s of document.querySelectorAll('.nav a span, .tabbar a span')) if (s.textContent === from) s.textContent = to; };
  const dropQueue = () => document.querySelector('[data-testid=open-playlist]')?.remove();
  const markFoot = () => h('div', { class: 'sk-foot' }, h('button', { class: 'btn' }, icon('edit'), 'Mark ayahs you know'));

  if (kind === 'A') {
    dropQueue(); rename('Manage', 'Mark');
    const names = ['My ayahs', 'All surahs', 'Bookmarks'];
    if (o.tab === 'mine') panel('start', 'Choose what to play', h('div', {}, tabs(names, names[0]),
      h('div', { class: 'row', style: { justifyContent: 'space-between', margin: '0 4px 6px' } }, h('span', { class: 'small muted' }, `${store.learned.size} ayahs in ${learned.size} surahs`), h('button', { class: 'btn small ghost' }, icon('layers'), 'By section')),
      myList()), markFoot());
    if (o.tab === 'all') panel('start', 'Choose what to play', h('div', {}, tabs(names, names[1]), search(), allList()), markFoot());
    if (o.tab === 'empty') panel('start', 'Choose what to play', h('div', {}, tabs(names, names[0]),
      h('div', { class: 'empty', style: { padding: '40px 10px', textAlign: 'center' } }, h('h2', {}, 'No ayahs marked yet.'), h('p', { class: 'muted' }, 'Mark the ayahs you have memorised. Your revision plays exactly these.'), h('button', { class: 'btn primary' }, 'Choose what you know'))), null);
  }
  if (kind === 'B') {
    if (o.side === 'left') panel('start', 'Go to a surah', h('div', {}, search(), allList()), null);
    else panel('end', 'Playing now', h('div', {},
      h('div', { class: 'section-title', style: { margin: '4px 4px 6px' } }, 'This surah'), row(t.surah, { sub: learned.size ? mine(t.surah) : all(t.surah), end: h('span') }), ayahs(learned.get(t.surah) ?? [1, 2, 3, 4, 5, 6, 7]),
      learned.size ? [h('div', { class: 'section-title', style: { margin: '14px 4px 6px' } }, 'Next'), [...learned.keys()].sort((a, b) => a - b).filter((s) => s > t.surah).slice(0, 4).map((s) => row(s, { sub: mine(s), end: h('span') }))] : null,
      learned.size ? [h('div', { class: 'section-title', style: { margin: '14px 4px 6px' } }, 'Bookmarks'), h('div', { class: 'list-row' }, 'Al-Baqarah 255'), h('div', { class: 'list-row' }, 'Ya-Sin 9')] : null), null);
  }
  if (kind === 'C') {
    dropQueue(); rename('Manage', 'Surahs');
    const circle = (s) => { const n = learned.get(s)?.length ?? 0; const full = n === VERSE_COUNTS[s - 1]; return h('span', { class: `check-btn${n && !full ? ' partial' : ''}`, 'aria-pressed': String(full) }, icon('check')); };
    const list = Array.from({ length: 18 }, (_, i) => i + 1).map((s) => row(s, { sub: all(s), end: circle(s) }));
    const chips = h('div', { class: 'chips', style: { marginBottom: '8px' } }, h('button', { class: 'chip', 'aria-pressed': 'true' }, 'All'), h('button', { class: 'chip', 'aria-pressed': 'false' }, 'Marked'), h('button', { class: 'chip', 'aria-pressed': 'false' }, 'Bookmarks'));
    const help = h('p', { class: 'small muted', style: { margin: '0 4px 8px' } }, 'Tap a surah to play it. Tap a circle to mark it.');
    if (phone) {
      const view = document.getElementById('view');
      view.replaceChildren(h('div', { class: 'page', style: { padding: '18px 14px 90px' } }, h('h1', {}, 'Surahs'), search(), chips, help, list));
      for (const a of document.querySelectorAll('.tabbar a')) { if (a.textContent === 'Surahs') a.setAttribute('aria-current', 'page'); else a.removeAttribute('aria-current'); }
    } else {
      const view = document.getElementById('view');
      const col = h('div', { style: { borderInlineEnd: '1px solid var(--border)', background: 'var(--panel)', padding: '14px 12px', height: '100vh', overflow: 'hidden' } }, h('h2', { style: { margin: '0 4px 10px' } }, 'Surahs'), search(), chips, help, list);
      view.style.display = 'grid'; view.style.gridTemplateColumns = '340px 1fr';
      view.prepend(col);
      document.querySelector('[data-testid=open-surah-panel]').remove();
      for (const a of document.querySelectorAll('.nav a')) if (a.textContent === 'Surahs') a.remove();
      dispatchEvent(new Event('resize'));
    }
  }
}, [design, opts]);

for (const phone of [false, true]) {
  const on = phone ? 'phone' : 'laptop';
  for (const marked of [false, true]) {
    const state = marked ? 'some' : 'nothing';
    const a = await open({ marked, phone });
    await shot(a.page, `today-player-${state}-${on}`);
    await a.page.click('[data-testid=open-surah-panel]');
    await shot(a.page, `today-left-${state}-${on}`);
    await a.page.keyboard.press('Escape');
    await a.page.click('[data-testid=open-playlist]');
    await shot(a.page, `today-right-${state}-${on}`);
    await a.done();
    const m = await open({ marked, phone, path: 'surahs' });
    await shot(m.page, `today-manage-${state}-${on}`);
    await m.done();
    const plans = marked ? [['A', { tab: 'mine' }, 'A-mine'], ['A', { tab: 'all' }, 'A-all'], ['B', { side: 'left' }, 'B-left'], ['B', { side: 'right' }, 'B-right'], ['C', {}, 'C']]
      : [['A', { tab: 'all' }, 'A-all'], ['A', { tab: 'empty' }, 'A-mine'], ['B', { side: 'left' }, 'B-left'], ['B', { side: 'right' }, 'B-right'], ['C', {}, 'C']];
    for (const [design, opts, name] of plans) {
      const p = await open({ marked, phone });
      await sketch(p.page, design, opts);
      await shot(p.page, `${name}-${state}-${on}`);
      await p.done();
    }
  }
  const about = await open({ marked: false, phone, path: 'about' });
  await shot(about.page, `about-${on}`);
  await about.page.screenshot({ path: `${OUT}/about-full-${on}.png`, fullPage: true });
  await about.done();
  const settings = await open({ marked: false, phone, path: 'settings' });
  await settings.page.locator('[data-testid=settings-about]').scrollIntoViewIfNeeded();
  await shot(settings.page, `settings-${on}`);
  await settings.done();
}
for (const locale of ['ur-PK', 'ar-EG', 'id-ID']) {
  const context = await browser.newContext({ serviceWorkers: 'block', locale, viewport: { width: 390, height: 844 }, deviceScaleFactor: 1 });
  const { page } = await openApp(browser, server, { path: 'about', query: '?test', context });
  await page.evaluate(() => document.querySelector('[data-testid=intro]')?.remove());
  await page.waitForTimeout(500);
  await page.screenshot({ path: `${OUT}/about-full-${locale}.png`, fullPage: true });
  await context.close();
}
await browser.close();
await server.stop();
