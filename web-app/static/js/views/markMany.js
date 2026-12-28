// Marking a lot at once: the page "Mark many ayahs at once", reached from "Manage learned ayahs", and
// "Something else" in the welcome, which is the same (`waysToMark`; port of ui/home/MarkMany.kt) but for the
// whole Qur'an, a choice of its own there. Only ever what the reader asks for.

import { confirmDialog, dialog, h, icon, toast } from '../lib/dom.js';
import { TOTAL_AYAHS, juzIds } from '../core/quran.js';
import { exportFlow, importFlow, learnedCountsBySurah } from './common.js';
import { tx } from '../core/i18n.js';

const everyAyah = () => Array.from({ length: TOTAL_AYAHS }, (_, i) => i + 1);

/** Thirty buttons, one a juz. A partly marked juz is completed, as a surah is; a full one is cleared. */
export function juzPicker(store, onPicked = () => {}) {
  const grid = h('div', { class: 'juz-grid', 'data-testid': 'juz-picker' });
  const el = h('div', { class: 'stack' }, grid, h('p', { class: 'tiny muted', style: { margin: 0 } }, tx('Juz are divided as in the Madinah mushaf; other mushafs can differ by a few ayahs.')));
  const chips = Array.from({ length: 30 }, (_, i) => {
    const ids = juzIds(i + 1);
    const chip = h('button', {
      class: 'chip', type: 'button', 'data-testid': `juz-${i + 1}`,
      onClick: () => {
        if (ids.every((id) => store.learned.has(id))) store.removeLearned(ids);
        else store.addLearned(ids);
        draw();
        onPicked();
      },
    }, String(i + 1));
    return { chip, ids, juz: i + 1 };
  });
  function draw() {
    for (const { chip, ids, juz } of chips) {
      const learned = ids.reduce((n, id) => n + (store.learned.has(id) ? 1 : 0), 0);
      const some = learned > 0 && learned < ids.length;
      chip.setAttribute('aria-pressed', String(learned === ids.length));
      chip.setAttribute('aria-label', tx('Juz {n}', { n: juz }) + (some ? `, ${tx('{n} of {total} learned', { n: learned, total: ids.length })}` : ''));
      chip.classList.toggle('partial', some);
      chip.style.setProperty('--part', learned / ids.length);
    }
  }
  draw();
  grid.append(...chips.map((c) => c.chip));
  return { el, draw };
}

/**
 * Every way to mark a lot: the whole Qur'an as one row with a circle, like a surah, the thirty juz, a
 * typed list (`onType`) and a file (`onImport`). With nothing marked one tap marks everything, with
 * Undo; a list that already holds something is asked about first, because Undo goes with the page.
 * In the welcome (`onMyself` given) the first row leads to the surah list instead, since the whole Qur'an has
 * been offered already. Returns {el, draw}.
 */
export function waysToMark(store, { onType, onImport, onMyself = null }) {
  const welcome = Boolean(onMyself);
  let before = null; // what "the whole Qur'an" added, for Undo: another device may change the rest meanwhile
  const whole = h('div', { 'aria-live': 'polite' });
  const juz = juzPicker(store, () => { before = null; draw(); });
  let button;
  let drawn = null;
  function draw(focus = false) {
    juz.draw();
    const all = store.learned.size === TOTAL_AYAHS;
    // Only when it says something else: a screen reader reads this out each time.
    const state = `${all} ${before !== null}`;
    if (state !== drawn) drawRow(all);
    drawn = state;
    if (focus) button.focus();
  }
  function drawRow(all) {
    const small = (label, testid, onClick) => h('button', { class: 'btn small', type: 'button', 'data-testid': testid, onClick }, label);
    button = !all
      ? h('button', { class: 'mark-row', type: 'button', role: 'checkbox', 'aria-checked': 'false', 'data-testid': 'whole-quran', onClick: markAll },
        h('span', { class: 'mark-icon' }, icon('book')),
        h('span', { class: 'meta' }, h('span', { class: 'name' }, tx("Mark the whole Qur'an")),
          h('span', { class: 'sub' }, tx('{n} ayahs', { n: TOTAL_AYAHS }))),
        h('span', { class: 'check-btn', 'aria-hidden': 'true' }, icon('check')))
      : before ? small(tx('Undo'), 'whole-quran-undo', () => { const added = before; before = null; store.removeLearned(added); draw(true); })
        : small(tx('Unmark all'), 'unmark-all', async () => { if (await unmarkEverything(store)) draw(true); });
    whole.replaceChildren(all
      ? h('div', { class: 'mark-row' }, h('span', { class: 'check-btn', 'aria-hidden': 'true', 'aria-pressed': 'true' }, icon('check')), h('span', { class: 'meta', 'data-testid': 'whole-quran-done' }, tx('Every ayah is marked as learned.')), button)
      : button);
  }
  async function markAll() {
    if (store.learned.size && !(await askToMarkAll())) return;
    before = everyAyah().filter((id) => !store.learned.has(id));
    store.addLearned(everyAyah());
    draw(true);
  }
  draw();
  // Thirty buttons would push the other ways off a small screen, so they come up when asked for.
  const juzArea = h('div', { class: 'card stack', id: 'juz-area', hidden: true },
    h('p', { class: 'small muted', style: { margin: 0 } }, tx('Tap each juz you know. Tap it again to unmark it.')), juz.el);
  const juzRow = h('button', {
    class: 'mark-row', type: 'button', 'aria-expanded': 'false', 'aria-controls': 'juz-area', 'data-testid': 'mark-by-juz',
    onClick: () => {
      juzArea.hidden = !juzArea.hidden;
      juzRow.setAttribute('aria-expanded', String(!juzArea.hidden));
      juzRow.lastElementChild.replaceWith(icon(juzArea.hidden ? 'chevronDown' : 'chevronUp'));
      if (!juzArea.hidden) juzPart.scrollIntoView({ block: 'nearest' });
    },
  },
  h('span', { class: 'mark-icon' }, icon('grid')),
  h('span', { class: 'meta' }, h('span', { class: 'name' }, tx('Mark by juz')), h('span', { class: 'sub' }, tx('Choose from the 30 juz'))),
  icon('chevronDown'));
  const juzPart = h('div', { class: 'stack juz-part' }, juzRow, juzArea);
  const row = (name, sub, iconName, testid, onClick) => h('button', { class: 'mark-row', type: 'button', 'data-testid': testid, onClick },
    h('span', { class: 'mark-icon' }, icon(iconName)),
    h('span', { class: 'meta' }, h('span', { class: 'name' }, name), h('span', { class: 'sub' }, sub)),
    icon('chevronRight'));
  return {
    el: h('div', { class: 'stack' }, welcome ? null : whole,
      welcome ? row(tx('Mark surahs and ayahs myself'), tx('Choose them in the surah list'), 'list', 'mark-myself', onMyself) : null,
      juzPart,
      row(tx('Type the ayahs you know'), tx('For example: 36, 2:255, 78-114'), 'edit', 'add-by-description', onType),
      row(tx('Import learned ayahs'), tx('Importing adds to what you have already marked; nothing is removed.'), 'upload', 'import', onImport)),
    draw,
  };
}

/** Asked before everything is marked in a list already in use: what confirmDialog takes. */
export const ALL_MARKED_WARNING = () => [tx("Mark the whole Qur'an as learned?"), tx("This marks all 6236 ayahs. If you know only part of the Qur'an, mark by juz or surah instead."), { confirm: tx('Mark all learned') }];
const askToMarkAll = () => confirmDialog(...ALL_MARKED_WARNING());

/** Asks first, and offers the export it speaks of. True if everything was cleared. */
export async function unmarkEverything(store) {
  const one = store.learned.size === 1;
  const message = store.user
    ? one ? tx('This clears the 1 learned ayah in your account. Export first if you might want it back.') : tx('This clears all {n} learned ayahs from your account. Export first if you might want them back.', { n: store.learned.size })
    : one ? tx('This clears the 1 learned ayah in this browser. Export first if you might want it back.') : tx('This clears all {n} learned ayahs in this browser. Export first if you might want them back.', { n: store.learned.size });
  const yes = await dialog({
    title: tx('Unmark every ayah?'),
    content: h('p', { class: 'muted' }, message),
    actions: [
      { label: tx('Export'), onClick: () => { exportFlow(store); return false; } },
      { label: tx('Cancel'), value: false },
      { label: tx('Unmark all'), value: true, danger: true },
    ],
  });
  if (!yes) return false;
  store.setLearnedIds([]);
  toast(tx('All ayahs unmarked.'));
  return true;
}

/** "Mark many ayahs at once": the whole Qur'an, juz by juz, a typed list, or a file. */
export function markManyView({ store, go }) {
  const summary = learnedSummary(store);
  const parts = waysToMark(store, { onType: () => go('/add'), onImport: () => importFlow(store) });
  const el = h('div', { class: 'page page-narrow' },
    h('a', { class: 'btn ghost small back', href: '#/surahs' }, icon('chevronLeft'), tx('Surahs')),
    h('h1', { style: { margin: '12px 0 8px' } }, tx('Mark many ayahs at once')),
    summary.el,
    parts.el);
  const off = store.on((what) => {
    if (what !== 'learned' && what !== 'all') return;
    summary.draw();
    parts.draw();
  });
  return { el, destroy: off, title: tx('Mark many ayahs at once') };
}

/** How much is marked, and the way to revise it; nothing at all until something is. */
export function learnedSummary(store) {
  const count = h('div', { class: 'count', 'data-testid': 'learned-count' });
  const label = h('div', { class: 'muted small' });
  const el = h('div', { class: 'learned-summary' }, h('div', { role: 'status' }, count, label),
    h('a', { class: 'btn primary', href: '#/player', 'data-testid': 'revise' }, tx('Start revising')));
  function draw() {
    const n = store.learned.size;
    const surahs = learnedCountsBySurah(store.learned).size;
    count.textContent = String(n);
    label.textContent = n === 1 ? tx('ayah marked learned') : surahs === 1 ? tx('ayahs marked learned, in 1 surah') : tx('ayahs marked learned, in {n} surahs', { n: surahs });
    el.hidden = n === 0;
  }
  draw();
  return { el, draw };
}
