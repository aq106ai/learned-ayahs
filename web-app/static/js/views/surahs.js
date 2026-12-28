// Browse and mark: how much is marked, the way to mark a lot at once (markMany.js), and all 114
// surahs with search. With nothing marked it leads with one thing to do, "Choose what you know". Export is in Settings. Port of ui/home/SurahListScreen.kt.

import { h, icon } from '../lib/dom.js';
import { VERSE_COUNTS, surahAyahToGlobal, surahName } from '../core/quran.js';
import { learnedSummary } from './markMany.js';
import { learnedCountsBySurah, matchSurahs } from './common.js';

import { tx } from '../core/i18n.js';
export function surahsView({ store, guide }) {
  let query = '';
  const summary = learnedSummary(store);
  const about = h('p', { class: 'muted' }, tx('Mark the ayahs you have memorised. Your revision plays exactly these.'));
  const choose = h('button', { class: 'btn primary block choose-known', type: 'button', 'data-testid': 'choose-known', onClick: () => guide('know') }, tx('Choose what you know'));
  const hint = h('p', { class: 'small muted', 'data-testid': 'surah-hint' }, tx('Tap a circle to mark the whole surah. Open a surah to mark single ayahs.'));
  const many = h('a', { class: 'mark-row accent', href: '#/many', 'data-testid': 'mark-many' },
    h('span', { class: 'mark-icon' }, icon('layers')),
    h('span', { class: 'meta' }, h('span', { class: 'name' }, tx('Mark many ayahs at once')), h('span', { class: 'sub' }, tx("The whole Qur'an, by juz, or a typed list"))),
    icon('chevronRight'));
  const list = h('div', { class: 'surah-list', 'data-testid': 'surah-list' });

  const search = h('input', {
    class: 'input',
    type: 'search',
    placeholder: tx('Search surah by name or number'),
    'aria-label': tx('Search surah'),
    onInput: (e) => {
      query = e.target.value;
      renderCounts();
      renderList();
    },
  });

  /** The introduction gives way to the count; a search has the page to itself. */
  function renderCounts() {
    const searching = Boolean(query.trim());
    summary.draw();
    about.hidden = store.learned.size > 0;
    choose.hidden = store.learned.size > 0 || searching;
    hint.hidden = store.learned.size > 0 || searching;
    many.hidden = searching || store.learned.size === 0; // the welcome's step has the same
  }

  function renderList() {
    const counts = learnedCountsBySurah(store.learned);
    list.replaceChildren(
      ...matchSurahs(query).map((s) => {
        const learned = counts.get(s) ?? 0;
        const total = VERSE_COUNTS[s - 1];
        const all = learned === total;
        const check = h(
          'button',
          {
            class: `check-btn${learned && !all ? ' partial' : ''}`,
            type: 'button',
            'aria-pressed': String(all),
            'aria-label': all ? tx('Unmark all of {surah}', { surah: surahName(s) }) : tx('Mark all of {surah} learned', { surah: surahName(s) }),
            title: all ? tx('Unmark all') : tx('Mark all learned'),
            onClick: (e) => {
              e.preventDefault();
              e.stopPropagation();
              const ids = Array.from({ length: total }, (_, i) => surahAyahToGlobal(s, i + 1));
              if (all) store.removeLearned(ids);
              else store.addLearned(ids);
            },
          },
          icon('check'),
        );
        return h(
          'a',
          { class: `surah-item${learned ? ' has-learned' : ''}`, href: `#/surah/${s}`, 'data-testid': `surah-${s}` },
          h('span', { class: 'surah-num' }, String(s)),
          h(
            'span',
            { class: 'meta' },
            h('div', { class: 'name' }, surahName(s)),
            h('div', { class: 'sub' }, tx('{n} ayahs', { n: total }), learned ? ` · ${tx('{n} learned', { n: learned })}` : ''),
          ),
          check,
        );
      }),
    );
    if (!list.children.length) list.append(h('p', { class: 'muted' }, tx('No surah matches that search.')));
  }

  const el = h(
    'div',
    { class: 'page' },
    h('h1', {}, tx('Manage learned ayahs')),
    about,
    choose,
    summary.el,
    h('div', { class: 'manage-tools' }, many, h('div', { class: 'search' }, icon('search'), search)),
    hint,
    list,
  );

  renderCounts();
  renderList();
  const off = store.on((what) => {
    if (what === 'learned' || what === 'all') {
      renderCounts();
      renderList();
    }
  });
  return { el, destroy: off, title: tx('Manage') };
}
