// The player's one list: the ayahs you have learned, all 114 surahs, and your pins once there are any, a tab each.
// Which tab an ayah is chosen from is also what plays on from it: your learned ayahs, or the full surah.

import { h, icon } from '../lib/dom.js';
import { tx } from '../core/i18n.js';
import { parseRefs } from '../core/ayahRef.js';
import { learnedSections } from '../core/ayahSections.js';
import { PlaybackMode, VERSE_COUNTS, globalToSurahAyah, surahAyahToGlobal, surahLabel, surahName, trackTitle } from '../core/quran.js';
import { matchSurahs } from './common.js';
import { editPin, pinLabel, placeOf } from './pins.js';

/** Al-Baqarah's 286 numbers at once are a long way to scroll on a phone: past LONG they come BLOCK at a time. */
const LONG = 60;
const BLOCK = 50;

const blockOf = (ayah) => Math.floor((ayah - 1) / BLOCK);

/**
 * @returns {{tabs: HTMLElement, find: HTMLElement, body: HTMLElement, foot: HTMLElement, opened: () => void, follow: () => void, pinsChanged: () => void}} `opened` is
 *   for once it is on the page (it scrolls to the ayah the player is on), `follow` for each new ayah.
 */
export function surahPanel({ engine, store, close, openSections, chooseKnown, onPinned = false }) {
  /** learned: the ayahs marked in each surah, in order. */
  const learned = new Map();
  for (const id of [...store.learned].sort((a, b) => a - b)) {
    const [surah, ayah] = globalToSurahAyah(id);
    if (!learned.has(surah)) learned.set(surah, []);
    learned.get(surah).push(ayah);
  }

  const shownTabs = () => ['learned', 'all', ...(store.listPins().length ? ['pinned'] : [])];
  let tab = onPinned ? 'pinned' : engine.mode === PlaybackMode.REVISE && learned.size ? 'learned' : 'all';
  let query = '';

  const go = (globalId) => {
    close();
    engine.goTo(globalId, tab === 'learned' ? PlaybackMode.REVISE : PlaybackMode.FULL_SURAH);
  };

  // -- a surah, and its ayahs once it is unfolded --------------------------------------------

  /** By surah: `open(ayah)` unfolds it, at the block of numbers that ayah is in. */
  const rows = new Map();

  function ayahGrid(surah, ayahs, start) {
    const known = new Set(learned.get(surah));
    const grid = h('div', { class: 'ayah-grid' });
    const show = (some) => {
      grid.replaceChildren(...some.map((ayah) => {
        const id = surahAyahToGlobal(surah, ayah);
        const marked = known.has(ayah);
        const label = tx('Ayah {n}', { n: ayah });
        return h('button', {
          class: `ayah-cell${marked ? ' learned' : ''}`,
          type: 'button',
          'data-ayah': String(id),
          // Every number in the Learned tab is a learned one, so only the other tab says so.
          'aria-label': marked && tab === 'all' ? `${label}, ${tx('Learned')}` : label,
          onClick: () => go(id),
        }, String(ayah));
      }));
      markCurrent();
    };
    if (ayahs.length <= LONG) {
      show(ayahs);
      return { el: grid, reach() {} };
    }
    const blocks = [...new Set(ayahs.map(blockOf))];
    let at = null;
    const pick = (block) => {
      if (block === at) return;
      at = block;
      for (const chip of chips.children) chip.setAttribute('aria-pressed', String(Number(chip.dataset.block) === block));
      show(ayahs.filter((ayah) => blockOf(ayah) === block));
    };
    const chips = h('div', { class: 'chips ayah-blocks', role: 'group', 'aria-label': surahName(surah) }, ...blocks.map((block) => {
      const from = block * BLOCK + 1;
      const to = Math.min(from + BLOCK - 1, VERSE_COUNTS[surah - 1]);
      return h('button', {
        class: 'chip', type: 'button', 'data-block': String(block), 'aria-label': tx('Ayahs {from}–{to}', { from, to }), onClick: () => pick(block),
      }, h('bdi', { dir: 'ltr' }, `${from}–${to}`));
    }));
    const reach = (ayah) => pick(blocks.includes(blockOf(ayah)) ? blockOf(ayah) : blocks[0]);
    reach(start);
    return { el: h('div', {}, chips, grid), reach };
  }

  function surahRow(surah) {
    const total = VERSE_COUNTS[surah - 1];
    const known = learned.get(surah) ?? [];
    const ayahs = tab === 'learned' ? known : Array.from({ length: total }, (_, i) => i + 1);
    const label = surahLabel(surah);
    const holder = h('div', { class: 'surah-ayahs', hidden: true });
    let shown = null;
    const unfold = (open, ayah = ayahs[0]) => {
      holder.hidden = !open;
      el.classList.toggle('unfolded', open);
      more.setAttribute('aria-expanded', String(open));
      if (!open) return;
      if (shown) shown.reach(ayah);
      else {
        shown = ayahGrid(surah, ayahs, ayah);
        holder.replaceChildren(shown.el);
      }
      markCurrent();
    };
    const more = h('button', {
      class: 'btn ghost icon-only surah-more', type: 'button', 'aria-expanded': 'false',
      'aria-label': tx('Ayahs of {surah}', { surah: surahName(surah) }), 'data-testid': `ayahs-${surah}`,
      onClick: () => unfold(holder.hidden, engine.track?.surah === surah ? engine.track.ayah : ayahs[0]),
    }, icon('chevronDown'));
    const el = h('div', { class: 'surah-row', 'data-surah': String(surah) },
      h('div', { class: 'surah-line' },
        h('button', { class: 'list-row', type: 'button', onClick: () => go(surahAyahToGlobal(surah, ayahs[0])) },
          h('span', {}, label),
          h('span', { class: 'sub' }, known.length ? tx('{n} of {total} learned', { n: known.length, total }) : tx('{n} ayahs', { n: total }))),
        more),
      holder);
    rows.set(surah, { el, open: (ayah) => unfold(true, ayah) });
    return el;
  }

  // -- the tabs ------------------------------------------------------------------------------

  const list = h('div', { 'data-testid': 'panel-surahs' });
  const search = h('input', {
    class: 'input', type: 'search', placeholder: tx('Surah name or 2:255'), 'aria-label': tx('Search surah'), 'data-testid': 'panel-search',
    onInput: (e) => { query = e.target.value; renderList(); pane.closest('.panel-body').scrollTop = 0; },
  });

  // One section is the whole learned list in one stretch: nothing to pick between.
  const sections = learnedSections(store.learned).length > 1
    ? h('button', { class: 'btn', type: 'button', 'data-testid': 'open-sections', title: tx('Revise by Section'), 'aria-label': tx('Revise by Section'), onClick: () => { close(); openSections(); } }, tx('Sections'))
    : null;
  /** Above the list, which opens far down it. */
  const find = h('div', { class: 'panel-find' });

  function renderList() {
    rows.clear();
    const inTab = (id) => tab === 'all' || store.learned.has(id);
    // "2:255" or "Baqarah 255" is one ayah; a surah's name alone is all of its ayahs, and has its row below.
    const typed = query.trim() ? [...parseRefs(query).ids] : [];
    const one = typed.length === 1 && inTab(typed[0]) ? typed[0] : null;
    const surahs = matchSurahs(query).filter((surah) => tab === 'all' || learned.has(surah));
    list.replaceChildren();
    if (one) list.append(h('button', { class: 'list-row', type: 'button', 'data-testid': 'panel-ayah', onClick: () => go(one) }, trackTitle(...globalToSurahAyah(one))));
    list.append(...surahs.map(surahRow));
    if (!one && !surahs.length) {
      list.append(h('p', { class: 'muted' }, tx('No surah matches that search.')));
      // It may only be one that is not marked.
      if (tab === 'learned') list.append(h('button', { class: 'btn', type: 'button', 'data-testid': 'search-all', onClick: () => choose('all') }, tx('Search all surahs')));
    }
    markCurrent();
  }

  function learnedTab() {
    if (!learned.size) {
      return [
        h('p', { 'data-testid': 'panel-empty' }, tx('No ayahs marked yet.')),
        h('p', { class: 'muted' }, tx('Mark the ayahs you have memorised. Your revision plays exactly these.')),
        h('button', { class: 'btn primary', type: 'button', 'data-testid': 'panel-choose', onClick: () => { close(); chooseKnown(); } }, tx('Choose what you know')),
      ];
    }
    return [list];
  }

  function pinnedTab() {
    const now = engine.track;
    return [
      now && !store.isPinned(now.globalId) ? h('button', {
        class: 'btn', type: 'button', 'data-testid': 'pin-now',
        onClick: () => { const id = store.addPin(now.globalId); focusPin(id); },
      }, icon('pin'), tx('Pin this ayah')) : null,
      h('div', {}, ...store.listPins().map((pin) => h('div', { class: 'surah-line pin-line' },
        h('button', { class: 'list-row', type: 'button', 'data-ayah': String(pin.ayah), 'data-pin': pin.id, onClick: () => { close(); engine.goToPin(pin.ayah); } },
          h('span', { class: 'pin-text' },
            pin.name ? h('strong', { dir: 'auto' }, pin.name) : null,
            h('span', { class: pin.name ? 'small muted' : '' }, placeOf(pin.ayah)))),
        h('button', {
          class: 'btn ghost icon-only', type: 'button', 'data-edit': pin.id, 'aria-label': tx('Edit {0}', { 0: pinLabel(pin) }), title: tx('Edit pin'),
          onClick: () => editPin(store, pin.id, engine.track?.globalId).then(() => focusPin(pin.id)),
        }, icon('edit'))))),
    ].filter(Boolean);
  }

  /** The list is drawn anew with every change, so the one just used is given the focus back. */
  function focusPin(id) {
    (pane.querySelector(`[data-edit="${id}"]`) ?? pane.querySelector('[data-edit]') ?? tabs.querySelector('[aria-selected=true]'))?.focus();
  }

  const pane = h('div', { class: 'stack', role: 'tabpanel', id: 'surah-panel-pane' });
  const tabs = h('div', { class: 'panel-tabs', role: 'tablist', 'aria-label': tx('Surahs') }, ...[
    { id: 'learned', label: tx('Learned') },
    { id: 'all', label: tx('All surahs') },
    { id: 'pinned', label: [icon('pin'), tx('Pinned')] },
  ].map(({ id, label }) => h('button', {
    type: 'button', role: 'tab', id: `panel-tab-${id}`, 'data-testid': `panel-tab-${id}`, 'aria-controls': 'surah-panel-pane', onClick: () => choose(id),
  }, label)));
  tabs.addEventListener('keydown', (e) => {
    const rtl = document.documentElement.dir === 'rtl';
    const shown = shownTabs();
    const at = shown.indexOf(tab);
    const to = { ArrowRight: at + (rtl ? -1 : 1), ArrowLeft: at + (rtl ? 1 : -1), Home: 0, End: shown.length - 1 }[e.key];
    if (to === undefined) return;
    e.preventDefault();
    choose(shown[(to + shown.length) % shown.length]);
    tabs.querySelector('[aria-selected=true]').focus();
  });
  const foot = h('div', { class: 'panel-foot' },
    h('a', { class: 'btn', href: '#/surahs', 'data-testid': 'panel-mark', onClick: close }, icon('edit'), tx('Mark what you know')));

  function renderTab() {
    const shown = shownTabs();
    if (!shown.includes(tab)) tab = learned.size ? 'learned' : 'all'; // the last pin is gone
    for (const el of tabs.children) {
      el.hidden = !shown.includes(el.id.replace('panel-tab-', ''));
      const on = el.id === `panel-tab-${tab}`;
      el.setAttribute('aria-selected', String(on));
      el.tabIndex = on ? 0 : -1;
    }
    pane.setAttribute('aria-labelledby', `panel-tab-${tab}`);
    const empty = tab === 'learned' && !learned.size;
    foot.hidden = empty; // that tab has the button already
    find.hidden = empty || tab === 'pinned';
    find.replaceChildren(...[search, tab === 'learned' ? sections : null].filter(Boolean));
    pane.replaceChildren(...(tab === 'pinned' ? pinnedTab() : tab === 'learned' ? learnedTab() : [list]));
    if (tab === 'pinned') markCurrent();
    else renderList();
  }

  function choose(id) {
    tab = id;
    renderTab();
    toCurrent();
  }

  // -- where the player is -------------------------------------------------------------------

  const cell = () => pane.querySelector('[data-ayah].current');

  function markCurrent() {
    const now = engine.track;
    for (const el of pane.querySelectorAll('.current')) {
      el.classList.remove('current');
      el.removeAttribute('aria-current');
    }
    if (!now) return;
    rows.get(now.surah)?.el.classList.add('current');
    for (const el of pane.querySelectorAll(`[data-ayah="${now.globalId}"]`)) {
      el.classList.add('current');
      el.setAttribute('aria-current', 'true');
    }
  }

  /** Unfolds the player's surah and brings the ayah into sight; a search is left as it is. */
  function toCurrent() {
    const now = engine.track;
    const view = pane.closest('.panel-body');
    if (view) view.scrollTop = 0;
    if (!now || tab === 'pinned' || query.trim()) return;
    rows.get(now.surah)?.open(now.ayah);
    if (view) center(cell() ?? rows.get(now.surah)?.el);
  }

  /** scrollIntoView would move the page behind a panel too. */
  function center(el) {
    const view = pane.closest('.panel-body');
    if (!el || !view) return;
    const box = el.getBoundingClientRect();
    const in_ = view.getBoundingClientRect();
    if (box.top >= in_.top && box.bottom <= in_.bottom) return;
    view.scrollTop += box.top - in_.top - (in_.height - box.height) / 2;
  }

  renderTab();
  return {
    body: pane,
    tabs,
    find,
    foot,
    opened: toCurrent,
    /** A pin was added, changed or removed, here or on another device. */
    pinsChanged() {
      const was = tab;
      const focused = pane.contains(document.activeElement);
      if (tab === 'pinned') renderTab();
      else for (const el of tabs.children) el.hidden = !shownTabs().includes(el.id.replace('panel-tab-', ''));
      if (tab !== was) toCurrent();
      if (focused && !pane.contains(document.activeElement)) tabs.querySelector('[aria-selected=true]').focus();
    },
    follow() {
      // Followed only while the ayah is on screen: someone who has scrolled off to another surah
      // is looking for something, and must not be pulled back.
      const was = cell();
      const view = pane.closest('.panel-body')?.getBoundingClientRect();
      const box = was?.getBoundingClientRect();
      const watching = Boolean(box && view && box.bottom > view.top && box.top < view.bottom);
      if (tab === 'pinned') { // "Pin this ayah" is about the new one
        const focused = pane.contains(document.activeElement) ? document.activeElement : null;
        renderTab();
        if (focused) (focused.dataset.pin ? pane.querySelector(`[data-pin="${focused.dataset.pin}"]`)?.focus() : focusPin(focused.dataset.edit));
      }
      else if (watching) {
        rows.get(engine.track?.surah)?.open(engine.track.ayah);
        markCurrent();
        center(cell());
      } else markCurrent();
    },
  };
}
