// The welcome (port of ui/home/WelcomeGuide.kt): three full-screen steps. What the app does, shown
// (guideDemo.js); what do you know by heart, as four big choices with every other way of marking behind
// "Something else"; and revising it, by listening or by reciting. A tap outside does nothing, Back goes one
// step back, and so does the browser's own Back. How the app looks and what is read beside the Arabic are
// chosen in the player and in Settings, where the guide can be opened again.

import { confirmDialog, h, icon } from '../lib/dom.js';
import { TOTAL_AYAHS, surahName } from '../core/quran.js';
import { downloadMegabytes, modelTier } from '../services/recite.js';
import { uiLanguagePicker } from './uiLanguage.js';
import { addByDescription } from './addByDescription.js';
import { importFlow } from './common.js';
import { ALL_MARKED_WARNING, waysToMark } from './markMany.js';
import { guideDemo } from './guideDemo.js';
import { BACK, CHOICES, STEPS, STEP_OF, skipEnd, tapChoice } from '../core/welcome.js';
import { tx } from '../core/i18n.js';

/** Step 1. The languages come first: each is named in its own script, for whoever cannot read this one. */
function whatPage() {
  const does = (iconName, name, text) => h('div', { class: 'guide-does' },
    h('span', { class: 'mark-icon' }, icon(iconName)),
    h('div', {}, h('strong', {}, name), h('p', { class: 'small muted' }, text)));
  return [
    h('div', { class: 'guide-languages', 'data-testid': 'intro-languages' }, uiLanguagePicker({ browser: false })),
    heading(tx("Mark what you've memorised, and this app will help you revise it.")),
    guideDemo(),
    does('headphones', tx('Listen'), tx('Repeat an ayah, go word by word, or follow along.')),
    does('mic', tx('Recite'), tx('Say it from memory while the app listens. It helps when you forget.')),
  ];
}

const heading = (text) => h('h1', { tabindex: '-1', 'data-testid': 'intro-heading' }, text);

/** Step 2. `taps` remembers what each choice added, so that a second tap takes just that away. */
function knowPage(store, { had, taps, go }) {
  const names = {
    fatiha: [surahName(1), tx('{n} ayahs', { n: CHOICES.fatiha.length })],
    last10: [tx('The last 10 surahs'), tx('{from} to {to}', { from: surahName(105), to: surahName(114) })],
    juz30: [tx('Juz {n}', { n: 30 }), tx('{from} to {to}', { from: surahName(78), to: surahName(114) })],
    whole: [tx("The whole Qur'an"), tx("I'm a hafiz")],
  };
  const tap = async (key) => {
    const ids = CHOICES[key];
    const state = { learned: store.learned, had, mine: taps.get(key) };
    const { add, remove, mine } = tapChoice(ids, state);
    // A list from before the guide is asked about first, as in "Mark many ayahs at once".
    if (key === 'whole' && add.length && had.size && !(await confirmDialog(...ALL_MARKED_WARNING()))) return;
    taps.set(key, mine);
    if (add.length) store.addLearned(add);
    if (remove.length) store.removeLearned(remove);
  };
  const rows = Object.entries(names).map(([key, [name, sub]]) => {
    const circle = h('span', { class: 'check-btn', 'aria-hidden': 'true' }, icon('check'));
    const row = h('button', { class: 'mark-row', type: 'button', role: 'checkbox', 'data-testid': `know-${key}`, onClick: () => tap(key) },
      h('span', { class: 'meta' }, h('span', { class: 'name' }, name), h('span', { class: 'sub' }, sub)), circle);
    return { key, row, circle };
  });
  const refresh = () => {
    for (const { key, row, circle } of rows) {
      const known = CHOICES[key].filter((id) => store.learned.has(id)).length;
      const all = known === CHOICES[key].length;
      row.setAttribute('aria-checked', String(all));
      circle.setAttribute('aria-pressed', String(all));
      circle.classList.toggle('partial', known > 0 && !all);
    }
  };
  refresh();
  return {
    refresh,
    parts: [
      heading(tx('What do you know by heart?')),
      h('p', { class: 'muted' }, tx('Choose all that apply. You can add more as you learn.')),
      h('div', { class: 'stack guide-choices' }, rows.map((r) => r.row),
        h('button', { class: 'mark-row', type: 'button', 'data-testid': 'know-more', onClick: () => go('more') },
          h('span', { class: 'meta' }, h('span', { class: 'name' }, tx('Something else')), h('span', { class: 'sub' }, tx('By surah, by juz, a typed list or a file'))),
          icon('chevronRight'))),
    ],
  };
}

/** Behind "Something else": the ways of "Mark many ayahs at once", and the surah list. */
function morePage(store, { go, finish }) {
  const ways = waysToMark(store, {
    onMyself: () => finish('surahs'),
    onType: () => go('type'),
    onImport: async () => { if (await importFlow(store)) go('start', { replace: true }); },
  });
  return {
    refresh: () => ways.draw(),
    parts: [heading(tx('Mark what you know')), h('p', { class: 'muted' }, tx('One surah or many, mark what you know. You can add more as you learn.')), ways.el],
  };
}

function typePage(store, { go }) {
  const form = addByDescription(store, { level: 2, onAdded: () => go('start', { replace: true }) });
  return { destroy: () => form.destroy(), parts: [heading(tx('Type the ayahs you know')), h('div', { 'data-testid': 'intro-type' }, form.el)] };
}

/** Step 3. The microphone and the download are named here, and still asked about by Recite & review. */
function startPage(store, { finish }) {
  const way = (iconName, name, text, to) => h('button', { class: 'guide-way', type: 'button', 'data-testid': `start-${to}`, onClick: () => finish(to) },
    h('span', { class: 'mark-icon' }, icon(iconName)),
    h('span', { class: 'meta' }, h('span', { class: 'name' }, name), h('span', { class: 'sub' }, text)),
    icon('chevronRight'));
  return {
    parts: [
      heading(tx('How would you like to revise?')),
      h('p', { class: 'muted' }, tx('You can switch between the two at any time.')),
      way('headphones', tx('Listen'), tx('Your ayahs are recited in order. Repeat one as often as you like.'), 'listen'),
      way('mic', tx('Recite'), tx('The ayah is covered while you say it from memory. If you get stuck, you hear the next word.'), 'recite'),
      h('p', { class: 'small muted', 'data-testid': 'start-notice' },
        tx('Reciting uses the microphone and needs a one-time download of up to {n} MB. The app asks you first. Your voice stays on this device.', { n: downloadMegabytes(modelTier()) })),
      h('p', { class: 'small muted' }, tx('This is a practice aid. It misses some mistakes and does not judge tajweed. It does not replace reciting to a teacher.')),
    ],
  };
}

const PAGES = { what: () => ({ parts: whatPage() }), know: knowPage, more: morePage, type: typePage, start: startPage };

// Kept while the guide is open, with its page and what was marked before it: choosing a language
// reloads the page, and the guide opens again where it was.
const OPEN_KEY = 'la.guideOpen';
const session = (fn) => { try { return fn(sessionStorage); } catch { return null; } };
const keptOpen = () => session((s) => JSON.parse(s.getItem(OPEN_KEY)));
/** On screen now. `la:intro` on window says that this has changed. */
export const introIsOpen = () => Boolean(document.querySelector('.welcome'));
const changed = () => window.dispatchEvent(new Event('la:intro'));
export const introWasOpen = () => keptOpen() != null;

/**
 * Opens the guide at `from`, a page of STEP_OF; that page has no Back. `onDone` is told where to go: 'listen',
 * 'recite', 'player', 'fatiha', 'surahs', or null to stay (core/welcome.js). It is called within the tap,
 * because a browser lets a page make a sound only from one. Opened by a tap, and not `atStart`, the browser's own
 * Back closes it.
 */
export function showIntro(store, onDone, { from: opened = 'what', atStart = false } = {}) {
  const app = document.getElementById('app');
  const kept = keptOpen();
  const from = kept?.from in PAGES ? kept.from : opened;
  const had = new Set(kept?.had ?? store.learned);
  const firstRun = !store.settings.seenIntro;
  const taps = new Map();
  let page = kept?.page in PAGES ? kept.page : from;
  let shown = null;

  const step = h('div', { class: 'guide-steps', role: 'img' });
  const skip = h('button', { class: 'btn ghost', type: 'button', 'data-testid': 'intro-skip', onClick: () => finish(skipEnd({ firstRun, learned: store.learned })) }, firstRun ? tx('Skip') : tx('Close'));
  const body = h('div', { class: 'guide-body' });
  const count = h('p', { class: 'small muted guide-count', role: 'status', 'data-testid': 'intro-count' });
  const back = h('button', { class: 'btn back', type: 'button', 'data-testid': 'intro-back', onClick: () => goBack() }, icon('chevronLeft'), tx('Back'));
  const next = h('button', { class: 'btn primary', type: 'button', 'data-testid': 'intro-next', onClick: () => go(page === 'what' ? 'know' : 'start') }, tx('Next'));
  const wrap = h('div', { class: 'welcome', role: 'dialog', 'aria-modal': 'true', 'aria-label': tx('Welcome'), 'data-testid': 'intro' },
    h('div', { class: 'guide-head' }, step, skip),
    body,
    h('div', { class: 'guide-foot' }, count, h('div', { class: 'guide-buttons' }, back, next)));

  function refresh() {
    shown.refresh?.();
    const marking = page === 'know' || page === 'more';
    const n = store.learned.size;
    count.hidden = !marking;
    if (marking) count.textContent = n === 0 ? tx('Choose at least one to go on.') : n === 1 ? tx('1 ayah marked') : tx('{n} ayahs marked', { n });
    next.disabled = marking && n === 0;
  }

  function draw(to) {
    page = to;
    shown?.destroy?.();
    shown = PAGES[page](store, { had, taps, go, finish });
    session((s) => s.setItem(OPEN_KEY, JSON.stringify({ page, from, had: [...had] })));
    wrap.dataset.page = page;
    body.replaceChildren(h('div', { class: 'guide-page' }, shown.parts));
    body.scrollTop = 0;
    wrap.scrollTop = 0; // on a short screen it is the whole guide that scrolls
    step.setAttribute('aria-label', tx('Step {n} of {total}', { n: STEP_OF[page], total: STEPS }));
    step.replaceChildren(...Array.from({ length: STEPS }, (_, i) => h('span', { class: i < STEP_OF[page] ? 'done' : '' })));
    back.hidden = page === from || !BACK[page];
    next.hidden = page === 'type' || page === 'start';
    refresh();
    if (wrap.isConnected) body.querySelector('h1').focus({ preventScroll: true }); // read out, as a new page is
  }

  // Each step is an entry in the browser's history, so that a phone's own Back goes one step back too. The
  // address stays the same, so the router hears nothing of it.
  const depth = () => history.state?.guideDepth ?? 0;
  /** Whether the page that the guide was opened from has an entry of its own below the guide's. */
  const over = kept ? Boolean(history.state?.guideOver) : !atStart;
  const entry = (to, deep) => ({ guide: to, guideDepth: deep, guideOver: over });
  function go(to, { replace = false } = {}) {
    if (!wrap.isConnected) return; // a file chosen in the guide can arrive after it was closed
    if (replace) history.replaceState(entry(to, depth()), '');
    else history.pushState(entry(to, depth() + 1), '');
    draw(to);
  }
  function goBack() {
    if (history.state?.guide === page && depth() > 0) { history.back(); return; }
    const to = BACK[page];
    history.replaceState(entry(to, 0), '');
    draw(to);
  }
  const onPop = (e) => {
    if (e.state?.guide in PAGES) draw(e.state.guide);
    else if (over) finish(null);
  };

  function finish(to) {
    if (!wrap.isConnected) return;
    off();
    window.removeEventListener('popstate', onPop);
    shown?.destroy?.();
    wrap.remove();
    if (app) app.inert = false;
    changed();
    session((s) => s.removeItem(OPEN_KEY));
    // Staying, its steps are taken out of the history again. Otherwise the page it leads to replaces the last.
    const steps = depth() + (over && history.state?.guide ? 1 : 0);
    if (!to && steps > 0) history.go(-steps);
    onDone(to);
  }

  const off = store.on((what) => { if (what === 'learned' || what === 'all') refresh(); });
  if (over && !kept) {
    history.replaceState(null, ''); // it may be left from an earlier guide
    history.pushState(entry(page, 0), '');
  } else if (history.state?.guide !== page) {
    history.replaceState(entry(page, 0), '');
  }
  window.addEventListener('popstate', onPop);
  draw(page);
  document.body.append(wrap);
  if (app) app.inert = true; // Tab stays in the guide
  changed();
  body.querySelector('h1').focus({ preventScroll: true });
}
