// Sources and disclaimer (port of ui/common/SourcesAndDisclaimer.kt; keep the two in step).
// Always in Settings, and a tap away from the welcome's revising page; nobody is asked to agree to it
// before using the app (the licences need the sources credited, not accepted).

import { h } from '../lib/dom.js';
import { RECITERS } from '../core/reciters.js';

import { tx } from '../core/i18n.js';
const SOURCES = [
  [tx('Qur\'an text (Uthmani script) and English word-by-word meanings'), tx('Quran.com'), 'https://quran.com'],
  [tx('Ayah recitations by {names}', { names: RECITERS.map((r) => r.displayName).join(', ') }), 'EveryAyah', 'https://everyayah.com'],
  [tx('Single-word recitations'), tx('Quran.com'), 'https://quran.com'],
  [tx('English translation of whole ayahs (player and shared videos)'), tx('Saheeh International, via Tanzil.net'), 'https://tanzil.net'],
  [tx('Other translations, word meanings in other languages, and tafsir (downloaded when you choose them, each named where it is shown)'), tx('Quran.com'), 'https://quran.com'],
  [tx('Nature photos for backgrounds (CC0)'), tx('Wikimedia Commons'), 'https://commons.wikimedia.org'],
  [tx('Word timings used to highlight each word'), tx('Quranic Universal Library (QUL) by Tarteel'), 'https://qul.tarteel.ai'],
  [tx('Listening engine and model of Recite & review (MIT License)'), tx('Tilawa'), 'https://github.com/yazinsai/tilawa'],
  [tx('Software that runs the listening model (MIT License)'), tx('ONNX Runtime, Microsoft'), 'https://github.com/microsoft/onnxruntime'],
  [tx('Arabic font of the Madinah mushaf (KFGQPC HAFS Uthmanic Script, the "Madinah King Fahd" style)'), tx('King Fahd Glorious Qur\'an Printing Complex, Madinah'), 'https://fonts.qurancomplex.gov.sa/'],
  [tx('Arabic font Scheherazade New'), tx('SIL International'), 'https://software.sil.org/scheherazade/'],
  [tx('Arabic font Amiri Quran (the "Classical Amiri" mushaf style)'), tx('The Amiri Project, Khaled Hosny'), 'https://github.com/aliftype/amiri'],
];

const INTRO = tx('Learned Ayahs is a free tool that makes it easier to revise what you have memorised. It does not author any of the Qur\'an text, meanings or recitations it shows and plays: it gives you access to these public online sources.');

const POINTS = [
  tx('If you notice a mistake in the text, a meaning or a recitation, please report it to the source it comes from, listed above. Problems with the app itself can be reported at github.com/aq106ai/learned-ayahs/issues.'),
  tx('Word meanings are a study aid, not a translation of the Qur\'an. Word highlighting is approximate.'),
  tx('Always confirm your memorisation and recitation with a qualified teacher.'),
  tx('The app is provided free and "as is", without warranty of any kind. To the extent the law allows, its developers are not responsible for the content of these sources or for any loss arising from using the app.'),
];

/** The sources and the disclaimer, for the dialog and for Settings. */
export function sourcesAndDisclaimer() {
  return h('div', { class: 'stack', 'data-testid': 'sources' },
    h('p', { style: { margin: 0 } }, INTRO),
    h('ul', { class: 'stack', style: { paddingInlineStart: '18px', margin: 0 } },
      SOURCES.map(([what, who, url]) => h('li', {}, `${what}: `,
        h('a', { href: url, target: '_blank', rel: 'noopener' }, who)))),
    h('ul', { class: 'stack small muted', style: { paddingInlineStart: '18px', margin: 0 } },
      POINTS.map((p) => h('li', {}, p))));
}

/** The sources and the disclaimer in a dialog, from the welcome. */
export function showSources() {
  const close = h('button', { class: 'btn primary', type: 'button', 'data-testid': 'sources-close' }, tx('Close'));
  const wrap = h('div', { class: 'dialog-wrap' },
    h('div', { class: 'dialog', role: 'dialog', 'aria-modal': 'true', 'aria-label': tx('Sources and disclaimer'), 'data-testid': 'sources-dialog' },
      h('h2', {}, tx('Sources and disclaimer')),
      h('div', { style: { maxHeight: '60vh', overflowY: 'auto' } }, sourcesAndDisclaimer()),
      h('div', { class: 'actions' }, h('span', { class: 'spacer' }), close)));
  close.addEventListener('click', () => wrap.remove());
  document.body.append(wrap);
  close.focus();
}
