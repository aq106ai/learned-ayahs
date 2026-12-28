// Short links to a surah or an ayah: learnedayahs.com/12 is Surah Yusuf, learnedayahs.com/67/12 is ayah 12
// of Al-Mulk. The page itself only knows addresses after the "#", because its files are found next to it:
// server.py, sw.js and the site's host turn /67/12 into /#/67/12 (web-app/README.md, "Links to an ayah").

import { VERSE_COUNTS } from './quran.js';

/**
 * The surah and ayah of the address's parts, ['67', '12'], or null when they are no such link. A number the
 * Qur'an does not have is said in `wrong`: 'surah' leads nowhere, 'ayah' to the surah's beginning.
 * @returns {{surah: number, ayah: number, wrong: null | 'surah' | 'ayah'} | null}
 */
export function parseAyahLink([first, second] = []) {
  if (!/^\d+$/.test(first ?? '')) return null;
  const surah = Number(first);
  if (surah < 1 || surah > VERSE_COUNTS.length) return { surah, ayah: 1, wrong: 'surah' };
  if (second === undefined) return { surah, ayah: 1, wrong: null };
  const ayah = /^\d+$/.test(second) ? Number(second) : 0;
  if (ayah < 1 || ayah > VERSE_COUNTS[surah - 1]) return { surah, ayah: 1, wrong: 'ayah' };
  return { surah, ayah, wrong: null };
}
