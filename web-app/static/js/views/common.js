// Shared view helpers: import/export flows, surah search, learned counts.

import { dialog, downloadText, h, pickFile, toast } from '../lib/dom.js';
import { exportLearned, parseImport, suggestedFileName } from '../core/learnedExport.js';
import { arabicLetters, formatRefs, normaliseArabic, plain } from '../core/ayahRef.js';
import { SURAH_COUNT, globalToSurahAyah, surahName, surahNameArabic, surahNameLatin } from '../core/quran.js';

import { tx } from '../core/i18n.js';
export function learnedCountsBySurah(ids) {
  const counts = new Map();
  for (const id of ids) {
    const [s] = globalToSurahAyah(id);
    counts.set(s, (counts.get(s) ?? 0) + 1);
  }
  return counts;
}

const nameKey = (s) => s.toLowerCase().replace(/[^a-z0-9]/g, '');

export function matchSurahs(typed) {
  const query = plain(typed);
  const q = nameKey(query.trim());
  const all = Array.from({ length: SURAH_COUNT }, (_, i) => i + 1);
  if (!q && /[\u0621-\u06d3]/.test(query)) {
    const name = normaliseArabic(query);
    const soFar = arabicLetters(query).replace(/^سوره/, ''); // "الب" is on its way to "البقرة"
    return all.filter((s) => normaliseArabic(surahNameArabic(s)).includes(name) || arabicLetters(surahNameArabic(s)).includes(soFar));
  }
  if (!q) return all;
  return all.filter((s) => String(s) === q || String(s).startsWith(q) || nameKey(surahName(s)).includes(q) || nameKey(surahNameLatin(s)).includes(q));
}

export function exportFlow(store) {
  downloadText(suggestedFileName(), exportLearned(store.learned, { bookmarks: store.bookmarks }));
  toast(store.learned.size === 1 ? tx('Exported 1 ayah.') : tx('Exported {n} ayahs.', { n: store.learned.size }));
}

/** Import an Android/web export, a quran_library export, or a plain list. Adds; never removes.
 *  True once ayahs from a file were added (or were all marked already). */
export async function importFlow(store) {
  const file = await pickFile();
  if (!file) return false;
  const parsed = parseImport(file.text);
  const ids = parsed.learned.ids;
  if (!ids.size && !parsed.bookmarks?.size) {
    toast(tx("No ayahs found in that file. Is it a Learned Ayahs export?"), { error: true });
    return false;
  }
  const fresh = [...ids].filter((id) => !store.learned.has(id)).length;
  const name = file.name;
  const what = {
    'learned-ayahs': () => tx('{name} is a Learned Ayahs export.', { name }),
    'quran-library': () => tx('{name} is a Qur’an app library export (its "Every Learned Ayah" folders).', { name }),
    json: () => tx('{name} is a JSON list.', { name }),
    list: () => tx('{name} is a list of ayahs.', { name }),
    text: () => tx('{name} is a list of references.', { name }),
  }[parsed.kind];
  const ignored = parsed.learned.unparsed;
  const content = h(
    'div',
    { class: 'stack' },
    h('p', {}, what()),
    h('p', { class: 'muted' }, ids.size !== 1
      ? tx('{n} ayahs, {fresh} of them not marked yet.', { n: ids.size, fresh })
      : fresh ? tx('1 ayah, not marked yet.') : tx('1 ayah, already marked.')),
    parsed.bookmarks?.size ? h('p', { class: 'muted' }, parsed.bookmarks.size === 1 ? tx('Plus 1 bookmark.') : tx('Plus {n} bookmarks.', { n: parsed.bookmarks.size })) : null,
    ignored.length ? h('p', { class: 'notice' }, tx('Ignored: {0}', { 0: `${ignored.slice(0, 12).join(', ')}${ignored.length > 12 ? '…' : ''}` })) : null,
    h('p', { class: 'tiny muted' }, tx('Importing adds to what you have already marked; nothing is removed.')),
  );
  const ok = await dialog({
    title: tx('Import learned ayahs'),
    content,
    actions: [
      { label: tx('Cancel'), value: false },
      { label: fresh === 1 ? tx('Add 1 ayah') : tx('Add {n} ayahs', { n: fresh }), value: true, primary: true },
    ],
  });
  if (!ok) return false;
  const added = store.addLearned(ids);
  if (parsed.bookmarks?.size) store.addBookmarks(parsed.bookmarks);
  toast(addedText(added));
  return ids.size > 0;
}

export const addedText = (n) => (n === 1 ? tx('Added 1 ayah.') : tx('Added {n} ayahs.', { n }));

export function refsSummary(ids, max = 40) {
  const refs = formatRefs(ids);
  return refs.length > max ? `${refs.slice(0, max).join(', ')} … (+${refs.length - max} more)` : refs.join(', ');
}
