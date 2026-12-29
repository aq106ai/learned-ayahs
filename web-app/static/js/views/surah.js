// One surah: mark ayahs learned (the circle), pin them (the pin), or listen from any ayah.
// Port of ui/surah/SurahDetailScreen.kt.

import { h, icon } from '../lib/dom.js';
import { VERSE_COUNTS, surahAyahToGlobal, surahName } from '../core/quran.js';
import * as quran from '../services/quranData.js';
import { ensureMeanings } from '../services/content.js';
import { editPin } from './pins.js';
import { quranText } from './quranText.js';

import { tx } from '../core/i18n.js';
export function surahView({ store, engine, go, params }) {
  const surah = Math.min(Math.max(Number(params[0]) || 1, 1), 114);
  const total = VERSE_COUNTS[surah - 1];
  const ids = Array.from({ length: total }, (_, i) => surahAyahToGlobal(surah, i + 1));
  const summary = h('p', { class: 'muted' });
  const markAll = h('button', { class: 'btn', type: 'button', 'data-testid': 'mark-all' });
  const rows = new Map();
  const showTranslation = store.settings.showWordTranslations;

  markAll.addEventListener('click', () => {
    const all = ids.every((id) => store.learned.has(id));
    if (all) store.removeLearned(ids);
    else store.addLearned(ids);
  });

  const list = h('div', { class: 'ayah-list', 'data-testid': 'ayah-list' });

  const meaningOf = (words) => words.filter((w) => !w.isEnd).map((w) => w.translation).filter(Boolean).join(' ');

  function ayahRow(ayah, words) {
    const id = surahAyahToGlobal(surah, ayah);
    const learnedBtn = h('button', {
      class: 'check-btn',
      type: 'button',
      'data-testid': `learn-${ayah}`,
      onClick: () => store.toggleLearned(id),
    }, icon('check'));
    const pin = h('button', {
      class: 'pin-btn',
      type: 'button',
      'data-testid': `pin-${ayah}`,
      onClick: () => {
        const [own] = store.listPins(id);
        if (own) editPin(store, own.id);
        else store.addPin(id);
      },
    }, icon('pin'));
    const listen = h('button', {
      class: 'btn ghost small',
      type: 'button',
      title: tx('Listen from this ayah'),
      'aria-label': tx('Listen from ayah {n}', { n: ayah }),
      onClick: () => {
        engine.playSurahFrom(surah, ayah);
        go('/player');
      },
    }, icon('play'));
    const meaning = showTranslation ? h('div', { class: 'small muted' }, meaningOf(words)) : null;
    const row = h(
      'article',
      { class: 'ayah-row', style: { contentVisibility: 'auto', containIntrinsicSize: '0 140px' } },
      h('div', { class: 'ayah-no' }, String(ayah)),
      h(
        'div',
        {},
        quranText('div', { class: 'arabic', lang: 'ar' }, words.map((w) => w.text).join(' ')),
        meaning,
      ),
      h('div', { class: 'actions' }, learnedBtn, pin, listen),
    );
    rows.set(id, { row, learnedBtn, pin, ayah, meaning });
    return row;
  }

  function refresh() {
    let learned = 0;
    const pinned = new Set(store.listPins().map((pin) => pin.ayah));
    for (const [id, r] of rows) {
      const isLearned = store.learned.has(id);
      if (isLearned) learned++;
      r.row.classList.toggle('learned', isLearned);
      r.learnedBtn.setAttribute('aria-pressed', String(isLearned));
      r.learnedBtn.setAttribute('aria-label', isLearned ? tx('Marked learned') : tx('Mark learned'));
      const marked = pinned.has(id);
      r.pin.setAttribute('aria-pressed', String(marked));
      r.pin.setAttribute('aria-label', marked ? tx('Edit pin') : tx('Pin this ayah'));
      r.pin.title = r.pin.getAttribute('aria-label');
    }
    if (!rows.size) learned = ids.filter((id) => store.learned.has(id)).length;
    summary.textContent = tx('{n} ayahs · {learned} learned', { n: total, learned });
    const all = learned === total;
    markAll.replaceChildren(icon('check'), all ? tx('Unmark all ayahs') : tx('Mark all ayahs learned'));
  }

  async function load() {
    list.append(h('div', { class: 'boot' }, h('div', { class: 'spinner' })));
    await quran.loadText();
    if (showTranslation) await quran.loadTranslations().catch(() => {});
    list.replaceChildren(...Array.from({ length: total }, (_, i) => ayahRow(i + 1, quran.wordsSync(surah, i + 1))));
    refresh();
    // Meanings in another language may have to be fetched: the ayahs do not wait for them.
    if (!showTranslation) return;
    await ensureMeanings(surah).catch(() => {});
    for (const { ayah, meaning } of rows.values()) meaning.textContent = meaningOf(quran.wordsSync(surah, ayah));
  }

  const nav = h(
    'div',
    { class: 'row' },
    surah > 1 ? h('a', { class: 'btn ghost small', href: `#/surah/${surah - 1}` }, tx('‹ Previous surah')) : null,
    h('span', { class: 'spacer' }),
    surah < 114 ? h('a', { class: 'btn ghost small', href: `#/surah/${surah + 1}` }, tx('Next surah ›')) : null,
  );

  const el = h(
    'div',
    { class: 'page' },
    h('a', { class: 'btn ghost small', href: '#/surahs' }, icon('chevronLeft'), tx('All surahs')),
    h(
      'header',
      { class: 'page-head', style: { marginTop: '12px' } },
      h('div', {}, h('h1', {}, `${surah} · ${surahName(surah)}`), summary),
      h(
        'div',
        { class: 'row wrap' },
        markAll,
        h('button', {
          class: 'btn primary',
          type: 'button',
          'data-testid': 'revise-surah',
          onClick: () => {
            engine.reviseSurah(surah);
            go('/player');
          },
        }, icon('book'), tx('Revise')),
      ),
    ),
    list,
    h('div', { style: { marginTop: '18px' } }, nav),
  );

  refresh();
  load();
  const off = store.on((what) => {
    if (['learned', 'pins', 'all'].includes(what)) refresh();
  });
  return { el, destroy: off, title: surahName(surah) };
}
