// What the app shows beside the Arabic, chosen in the intro and changeable in Settings: the
// translation (language, then edition), the style (word meanings, the whole ayah, or both), the
// word-meaning language, an optional tafsir, and (in the intro) the reciter.
// Port of ui/settings/ContentChoices.kt. Every choice is saved as a catalog id.

import { append, h } from '../lib/dom.js';
import {
  TRANSLATION_STYLES, isRtl, languageName, styleOf, switchesFor, tafsirById, tafsirsFor,
  translationById, translationLanguages, translationsIn, wordMeaningsById,
} from '../core/catalog.js';
import { quranFace } from '../core/quranCoding.js';
import { RECITERS } from '../core/reciters.js';
import { loadCatalog, prepareEdition } from '../services/content.js';
import { quranSample } from './quranText.js';

import { tx } from '../core/i18n.js';
const STYLES = [
  [TRANSLATION_STYLES.WORDS, tx('Word meanings'), tx('Under each Arabic word')],
  [TRANSLATION_STYLES.AYAH, tx('Full translation'), tx('The whole ayah, under the Arabic')],
  [TRANSLATION_STYLES.BOTH, tx('Both'), tx('Word meanings and the whole ayah')],
];

const editionLabel = (t) => (t.author && t.author !== t.name && !t.name.includes(t.author) ? `${t.name} — ${t.author}` : t.name);

function select(testid, label, options, value, onChange, { dir } = {}) {
  const el = h('select', { class: 'select', 'data-testid': testid, 'aria-label': label, dir, onChange: (e) => onChange(e.target.value) },
    options.map(([v, text, attrs]) => h('option', { value: v, selected: v === value, ...(attrs ?? {}) }, text)));
  return h('label', { class: 'field' }, h('span', { class: 'small muted' }, label), el);
}

/**
 * The choices as one block. [reciter] adds the reciter picker (the intro has no other place for
 * it; Settings keeps its own card). Re-renders itself as choices change.
 */
export function contentChoices(store, { reciter = false, style: offerStyle = true } = {}) {
  const el = h('div', { class: 'stack content-choices', 'data-testid': 'content-choices' }, h('p', { class: 'small muted' }, tx('Loading…')));
  const status = h('p', { class: 'tiny muted', 'data-testid': 'content-status', 'aria-live': 'polite' });
  let catalog = null;
  let lastPrepared = null;

  function prepare(edition) {
    if (edition.bundled) {
      status.textContent = tx('Included with the app — works offline.');
      return;
    }
    if (lastPrepared === edition.id) return;
    lastPrepared = edition.id;
    status.textContent = tx('Downloading {0}…', { 0: edition.name });
    prepareEdition(edition.id)
      .then(() => { if (lastPrepared === edition.id) status.textContent = tx('{name} is saved for offline use.', { name: edition.name }); })
      .catch((err) => {
        if (lastPrepared !== edition.id) return;
        lastPrepared = null;
        status.textContent = `${err.message} ${tx('Saheeh International is shown until it downloads.')}`;
      });
  }

  function set(key, value) {
    store.setSetting(key, value);
    draw();
  }

  function draw() {
    const s = store.settings;
    const edition = translationById(catalog, s.translationEdition);
    const lang = edition.language;
    const style = styleOf(s);
    const words = wordMeaningsById(catalog, s.wordMeaningLanguage);
    const tafsir = tafsirById(catalog, s.tafsirEdition);

    const languageOptions = translationLanguages(catalog).map((code) => [code, languageName(catalog, code, { native: true })]);
    const editionOptions = translationsIn(catalog, lang).map((t) => [t.id, `${editionLabel(t)}${t.bundled ? tx(' (offline)') : ''}`]);
    const wordOptions = catalog.wordMeanings.map((w) => [w.id, languageName(catalog, w.language, { native: true })]);
    const tafsirOptions = [['', tx('None')], ...tafsirsFor(catalog, lang).map((t) => [t.id, `${languageName(catalog, t.language)} · ${editionLabel(t)}`])];

    const styles = catalog.mushafStyles ?? [];
    const chosenStyle = (styles.find((m) => m.id === s.mushafStyle))?.id ?? catalog.defaults.mushafStyle;
    el.replaceChildren();
    append(el, [
      styles.length > 1 ? h('div', { class: 'small muted' }, tx('Mushaf style')) : null,
      styles.length > 1 ? h('div', { class: 'theme-row mushaf-row', role: 'radiogroup', 'aria-label': tx('Mushaf style') }, styles.map((m) => h('button', {
        class: `theme-tile mushaf-tile${m.id === chosenStyle ? ' selected' : ''}`, type: 'button', role: 'radio',
        'aria-checked': String(m.id === chosenStyle), 'aria-pressed': String(m.id === chosenStyle), title: `${m.name} — ${m.author}, ${m.licence}`,
        'data-testid': `content-mushaf-${m.id}`, onClick: () => set('mushafStyle', m.id),
      }, quranSample({ class: 'arabic mushaf-sample', lang: 'ar' }, 'بِسْمِ ٱللَّهِ ٱلرَّحْمَـٰنِ ٱلرَّحِيمِ', quranFace(catalog, m.id)),
      h('span', { class: 'theme-name' }, m.name.split('· ').pop())))) : null,
      select('content-translation-language', tx('Translation language'), languageOptions, lang, (code) => {
        const first = translationsIn(catalog, code)[0];
        if (!first) return;
        // Word meanings follow the language where Quran.com has them in it.
        if (catalog.wordMeanings.some((w) => w.id === code)) store.setSetting('wordMeaningLanguage', code);
        set('translationEdition', first.id);
      }),
      select('content-translation', tx('Translation'), editionOptions, edition.id, (id) => set('translationEdition', id), { dir: isRtl(catalog, lang) ? 'rtl' : 'auto' }),
      status,
      // What is shown under the Arabic is a player switch, in its three-dot menu: Settings
      // would be a second place to set the same thing. The intro has no player to open yet.
      offerStyle ? h('div', { class: 'small muted' }, tx('Show')) : null,
      offerStyle ? h('div', { class: 'chips', role: 'radiogroup', 'aria-label': tx('Translation style') }, STYLES.map(([value, label, sub]) => h('button', {
        class: 'chip', type: 'button', role: 'radio', title: sub,
        'aria-checked': String(style === value), 'aria-pressed': String(style === value),
        'data-testid': `content-style-${value}`,
        onClick: () => {
          const sw = switchesFor(value);
          store.setSetting('showWordTranslations', sw.showWordTranslations);
          set('showAyahTranslation', sw.showAyahTranslation);
        },
      }, label))) : null,
      style !== TRANSLATION_STYLES.AYAH
        ? select('content-word-language', tx('Word meanings in'), wordOptions, words.id, (id) => set('wordMeaningLanguage', id))
        : null,
      select('content-tafsir', tx('Tafsir (optional)'), tafsirOptions, tafsir?.id ?? '', (id) => set('tafsirEdition', id)),
      h('p', { class: 'tiny muted', style: { margin: 0 } },
        tafsir ? tx('{name} by {author}, from {source}. Opens from the Tafsir button in the player.', { name: tafsir.name, author: tafsir.author, source: tafsir.source }) : tx('Commentary on the current ayah, from the Tafsir button in the player.')),
      reciter
        ? h('div', { class: 'stack' },
          h('div', { class: 'small muted' }, tx('Reciter')),
          h('div', { class: 'chips', role: 'radiogroup', 'aria-label': tx('Reciter') }, RECITERS.map((r) => h('button', {
            class: 'chip', type: 'button', role: 'radio',
            'aria-checked': String(s.reciter === r.key), 'aria-pressed': String(s.reciter === r.key),
            'data-testid': `content-reciter-${r.key}`,
            onClick: () => set('reciter', r.key),
          }, r.displayName))),
          h('p', { class: 'tiny muted', style: { margin: 0 } }, tx('Every reciter here has checked word timings, so each word lights up as it is recited.')))
        : null,
    ]);
    prepare(edition);
  }

  loadCatalog().then((c) => { catalog = c; draw(); }).catch(() => {
    el.replaceChildren(h('p', { class: 'small muted' }, tx('The list of translations could not be loaded. Saheeh International is used for now.')));
  });
  return el;
}
