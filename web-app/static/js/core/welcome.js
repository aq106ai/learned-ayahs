// The rules of the welcome guide, apart from its screens (views/intro.js). Android's are in
// ui/home/WelcomeGuide.kt; change both.

import { TOTAL_AYAHS, juzIds, surahAyahToGlobal } from './quran.js';

/** The guide's pages, and which of its three steps each belongs to. */
export const STEP_OF = Object.freeze({ what: 1, know: 2, more: 2, type: 2, start: 3 });
export const STEPS = 3;
/** Where Back leads. The first page has none. */
export const BACK = Object.freeze({ know: 'what', more: 'know', type: 'more', start: 'know' });

const through = (from, to) => Array.from({ length: to - from + 1 }, (_, i) => from + i);

/** "What do you know by heart?": the four big choices. */
export const CHOICES = Object.freeze({
  fatiha: through(1, 7),
  last10: through(surahAyahToGlobal(105, 1), TOTAL_AYAHS),
  juz30: juzIds(30),
  whole: through(1, TOTAL_AYAHS),
});

/**
 * What a tap on a choice does. It adds what is missing of it, and tapped again takes away what that tap
 * had added, so that ayahs marked in another way stay. `mine` is what earlier taps on it added, or
 * undefined. A choice that is full because of other marks is cleared, but never of what was marked before
 * the guide was opened (`had`): then there is nothing to do.
 * @returns {{add: number[], remove: number[], mine: number[] | undefined}}
 */
export function tapChoice(ids, { learned, had, mine }) {
  const missing = ids.filter((id) => !learned.has(id));
  if (missing.length) return { add: missing, remove: [], mine: [...(mine ?? []), ...missing] };
  return { add: [], remove: mine ?? ids.filter((id) => !had.has(id)), mine: undefined };
}

/**
 * Where Skip leads, or Close in a guide opened again. On a first run: 'player' with something to revise (a
 * list can come with an account), else 'sample', Al-Fatihah recited with nothing marked, so that whoever
 * skips still hears what the app does. Opened again, it stays where it was (null).
 */
export function skipEnd({ firstRun, learned }) {
  if (!firstRun) return null;
  return learned.size ? 'player' : 'sample';
}
