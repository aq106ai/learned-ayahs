// Marking a lot at once, for someone who knows the whole Qur'an or whole juz: the welcome's marking
// page and "Manage learned ayahs" (port of ui/home/MarkMany.kt). Only ever what the reader asks for.

import { confirmDialog, dialog, h, icon, toast } from '../lib/dom.js';
import { TOTAL_AYAHS, juzIds } from '../core/quran.js';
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
    }
  }
  draw();
  grid.append(...chips.map((c) => c.chip));
  return { el, draw };
}

/**
 * The welcome's marking page: the whole Qur'an in one tap, with Undo, or juz by juz. Undo goes with
 * the page, so a list that already holds something is asked about first, as in the manager.
 */
export function markMany(store) {
  let before = null; // what was marked before "the whole Qur'an", for Undo
  const whole = h('div', { class: 'stack', 'aria-live': 'polite' });
  const juz = juzPicker(store, () => { before = null; draw(); });
  function draw(focus = false) {
    const all = store.learned.size === TOTAL_AYAHS;
    const button = all
      ? before && h('button', { class: 'btn small', type: 'button', 'data-testid': 'whole-quran-undo', onClick: () => { store.setLearnedIds(before); before = null; draw(true); } }, tx('Undo'))
      : h('button', { class: 'btn primary', type: 'button', 'data-testid': 'whole-quran', onClick: async () => {
        const had = [...store.learned];
        if (!had.length) store.addLearned(everyAyah());
        else if (!(await markWholeQuran(store))) return;
        before = had;
        draw(true);
      } }, icon('check'), tx("I know the whole Qur'an by heart"));
    whole.replaceChildren(...[all && h('p', { style: { margin: 0 }, 'data-testid': 'whole-quran-done' }, tx('Every ayah is marked as learned.')), button && h('div', {}, button)].filter(Boolean));
    juz.draw();
    if (focus) button?.focus();
  }
  draw();
  return h('div', { class: 'stack' }, whole, h('p', { class: 'small muted', style: { margin: 0 } }, tx('Or tap each juz you know:')), juz.el);
}

/** Asks first, for a list already in use. True if everything was marked. */
export async function markWholeQuran(store) {
  if (await confirmDialog(tx("Mark the whole Qur'an as learned?"), tx("This marks all 6236 ayahs. If you know only part of the Qur'an, mark by juz or surah instead."), { confirm: tx('Mark all learned') })) {
    store.addLearned(everyAyah());
    return true;
  }
  return false;
}

export async function unmarkEverything(store) {
  const message = store.user
    ? tx('This clears all {n} learned ayahs from your account. Export first if you might want them back.', { n: store.learned.size })
    : tx('This clears all {n} learned ayahs in this browser. Export first if you might want them back.', { n: store.learned.size });
  if (await confirmDialog(tx('Unmark every ayah?'), message, { confirm: tx('Unmark all'), danger: true })) {
    store.setLearnedIds([]);
    toast(tx('All ayahs unmarked.'));
  }
}

export function juzDialog(store) {
  return dialog({
    title: tx('Mark by juz'),
    content: h('div', { class: 'stack' }, h('p', { class: 'muted', style: { margin: 0 } }, tx('Tap each juz you know. Tap it again to unmark it.')), juzPicker(store).el),
    actions: [{ label: tx('Done'), value: true, primary: true }],
  });
}
